const {onValueCreated,onValueWritten}=require("firebase-functions/v2/database");
const {onSchedule}=require("firebase-functions/v2/scheduler");
const {onRequest,onCall,HttpsError}=require("firebase-functions/v2/https");
const admin=require("firebase-admin");
admin.initializeApp();

const FUND_ORDER=["gaming","stock","mix","political","outside"];
const PENALTIES=[0,100,300,500,1000];

exports.notifyAdmins=onValueCreated("/adminActivityFeed/{id}",async e=>{
 const x=e.data.val()||{},s=await admin.database().ref("adminFcmTokens").get(),tokens=[];
 s.forEach(a=>a.forEach(t=>{if(t.val()?.token)tokens.push(t.val().token)}));
 if(!tokens.length)return null;
 return admin.messaging().sendEachForMulticast({tokens,notification:{title:x.title||"Tiranga Pay Activity",body:(x.userEmail?x.userEmail+" · ":"")+(x.message||"")},data:{uid:String(x.uid||""),type:String(x.type||"activity")} });
});

function paymentPath(uid,id){return `activationPayments/${uid}/${id}`;}
function now(){return Date.now();}


// Secure fallback receiver for the Ravan Pay SMS/RCS Gateway.
// This is used only when the gateway cannot write directly with Firebase Anonymous Auth.
const GATEWAY_TOKEN = "RP_GATEWAY_8sxz2QDLgGnVZFL4pOz_2gn74vb0LAoLg2RW-tCDTGs";
exports.receiveBankSms=onRequest({region:"us-central1"},async(req,res)=>{
  if(req.method!=="POST") return res.status(405).send("Method Not Allowed");
  if(req.get("X-Ravan-Gateway-Token")!==GATEWAY_TOKEN) return res.status(401).send("Unauthorized");
  try{
    const utr=String(req.body?.utr||"").trim();
    const amount=Number(req.body?.amount);
    const sender=String(req.body?.sender||"");
    const smsBody=String(req.body?.smsBody||"");
    if(!/^[A-Za-z0-9._:-]{8,64}$/.test(utr)) return res.status(400).send("Invalid UTR");
    if(!Number.isFinite(amount)||amount<=0) return res.status(400).send("Invalid amount");
    const db=admin.database();
    const txRef=db.ref(`bankSmsTransactions/${utr}`);
    const existing=await txRef.get();
    if(existing.exists()) return res.status(200).json({ok:true,existing:true});
    await txRef.set({utr,amount,sender,smsBody,receivedAt:now(),source:"ravan-pay-sms-app",used:false,status:"available"});
    return res.status(200).json({ok:true,existing:false});
  }catch(e){
    console.error("receiveBankSms failed",e);
    return res.status(500).send("Receiver failed");
  }
});

async function createVerifiedPayment(db,uid,paymentId,payment,tx){
  const fund=String(payment.planKey||'');
  const stamp=now();
  const updates={};
  updates[paymentPath(uid,paymentId)]={
    id:paymentId,uid,userCode:String(payment.userCode||''),planKey:fund,
    planName:String(payment.planName||fund),baseAmount:Number(payment.baseAmount||0),
    penaltyAtSubmit:Number(payment.penaltyAtSubmit||0),amount:Number(payment.amount||0),
    utr:String(payment.utr||''),status:'verified',createdAt:Number(payment.createdAt||stamp),
    updatedAt:stamp,verifiedAt:stamp,verificationSource:'bank_sms_rcs_hidden_match',
    bankSmsId:String(payment.utr||''),bankTransactionReceivedAt:Number(tx.receivedAt||0)
  };
  const funds=fund==='allFunds'?FUND_ORDER:[fund];
  for(const f of funds){
    updates[`users/${uid}/fundActivations/${f}/active`]=true;
    updates[`users/${uid}/fundActivations/${f}/activatedAt`]=stamp;
    updates[`users/${uid}/fundActivations/${f}/activationMethod`]='auto_bank_sms_rcs';
    updates[`users/${uid}/fundActivations/${f}/activatedBy`]='payment_auto_verify';
    updates[`users/${uid}/fundActivations/${f}/requestId`]=paymentId;
  }
  if(fund==='allFunds'){
    updates[`users/${uid}/fundActivations/allFunds/active`]=true;
    updates[`users/${uid}/fundActivations/allFunds/activatedAt`]=stamp;
    updates[`users/${uid}/fundActivations/allFunds/activationMethod`]='auto_bank_sms_rcs';
    updates[`users/${uid}/fundActivations/allFunds/activatedBy`]='payment_auto_verify';
    updates[`users/${uid}/fundActivations/allFunds/requestId`]=paymentId;
  }
  updates[`users/${uid}/accountStatus`]='running';
  updates[`users/${uid}/activationStatus`]='verified';
  updates[`users/${uid}/paymentVerification`]={paymentId,utr:String(payment.utr||''),amount:Number(payment.amount||0),fund,verifiedAt:stamp,source:'bank_sms_rcs'};
  updates[`paymentLedger/${paymentId}`]={
    id:paymentId,transactionId:String(payment.utr||''),upiReference:String(payment.utr||''),
    userDetail:String(payment.userCode||uid),type:'payment',amount:Number(payment.amount||0),
    paymentMethod:'UPI',status:'success',dateTime:new Date(stamp).toISOString(),
    remark:`Auto verified from bank SMS/RCS • ${fund}`,recordType:'bank_sms_rcs_auto',
    createdAt:stamp,createdBy:'payment_auto_verify',createdByEmail:''
  };
  await db.ref().update(updates);
  await db.ref(`activityLogs/${uid}`).push({type:'activation',title:'Payment Verified',message:`${fund} activated automatically • ₹${payment.amount} • UTR ${payment.utr}`,createdAt:stamp});
}

// User-facing payment submission endpoint. Bank SMS/RCS records stay hidden from the user.
// It accepts a payment only when the submitted UTR AND the exact server-side payable amount
// match one available bank transaction. A mismatch is rejected before any payment request is created.
exports.submitActivationPayment=onCall({region:'us-central1'},async request=>{
  if(!request.auth?.uid) throw new HttpsError('unauthenticated','Sign-in required.');
  const uid=request.auth.uid;
  const fund=String(request.data?.planKey||'');
  const utr=String(request.data?.utr||'').trim().toUpperCase();
  if(!(FUND_ORDER.includes(fund)||fund==='allFunds') || !/^[A-Za-z0-9._:-]{8,64}$/.test(utr)){
    throw new HttpsError('invalid-argument','Payment verification failed.');
  }
  const db=admin.database();
  const userSnap=await db.ref(`users/${uid}`).get();
  const user=userSnap.val()||{};
  if(user?.blocked===true) throw new HttpsError('permission-denied','Payment verification failed.');
  if(fund!=='allFunds' && user?.fundActivations?.[fund]?.active===true){
    throw new HttpsError('failed-precondition','Fund already active.');
  }
  if(fund==='allFunds' && FUND_ORDER.every(f=>user?.fundActivations?.[f]?.active===true)){
    throw new HttpsError('failed-precondition','Funds already active.');
  }
  const settingsSnap=await db.ref('settings').get();
  const settings=settingsSnap.val()||{};
  const plan=settings.activationPlans?.[fund]||{};
  const baseAmount=Number(plan.amount ?? settings.activationFee ?? 1999);
  const penaltyEntry=user?.paymentPenalties?.[fund]||{};
  const penalty=Number(penaltyEntry.penalty||0);
  const amount=Number((baseAmount+penalty).toFixed(2));
  if(!Number.isFinite(baseAmount)||baseAmount<=0||!Number.isFinite(amount)||amount<=0){
    throw new HttpsError('failed-precondition','Payment verification failed.');
  }
  // The server is authoritative: both the exact UTR and the exact payable amount
  // for the selected fund must match the hidden bank-SMS/RCS transaction.
  const txRef=db.ref(`bankSmsTransactions/${utr}`);
  const txSnap=await txRef.get();
  if(!txSnap.exists()) throw new HttpsError('not-found','Payment verification failed.');
  const tx=txSnap.val()||{};
  const txUtr=String(tx.utr||'').trim().toUpperCase();
  const txAmount=Number(tx.amount);
  if(!txUtr || txUtr!==utr || !Number.isFinite(txAmount) || txAmount!==amount || tx.used===true){
    throw new HttpsError('failed-precondition','Payment verification failed.');
  }

  const paymentId=`PAY-${Date.now().toString(36).toUpperCase()}-${Math.random().toString(36).slice(2,7).toUpperCase()}`;
  const payment={id:paymentId,uid,userCode:String(user.userCode||''),planKey:fund,planName:String(plan.name||fund),baseAmount,penaltyAtSubmit:penalty,amount,utr,status:'verified',createdAt:now()};

  // Atomically reserve this exact bank transaction so the same UTR cannot be
  // accepted by another request or another fund.
  const claim=await txRef.transaction(current=>{
    if(!current || current.used===true)return;
    const currentUtr=String(current.utr||'').trim().toUpperCase();
    const currentAmount=Number(current.amount);
    if(currentUtr!==utr || !Number.isFinite(currentAmount) || currentAmount!==amount)return;
    return {...current,used:true,status:'used',usedByPaymentId:paymentId,usedByUid:uid,usedAt:now()};
  });
  if(!claim.committed || !claim.snapshot?.val() || claim.snapshot.val().usedByPaymentId!==paymentId){
    throw new HttpsError('failed-precondition','Payment verification failed.');
  }
  try{
    await createVerifiedPayment(db,uid,paymentId,payment,claim.snapshot.val());
  }catch(err){
    console.error('submitActivationPayment activation write failed',err);
    // Do not leave a failed request permanently consuming the UTR.
    await txRef.transaction(current=>{
      if(current && current.usedByPaymentId===paymentId){
        const restored={...current};
        delete restored.used; delete restored.status; delete restored.usedByPaymentId; delete restored.usedByUid; delete restored.usedAt;
        return {...restored,used:false,status:'available'};
      }
      return current;
    }).catch(()=>{});
    throw new HttpsError('internal','Payment verification failed.');
  }
  return {ok:true,verified:true,activated:true,paymentId};
});

async function addPenalty(db,uid,paymentId,reason){
  const pRef=db.ref(paymentPath(uid,paymentId));
  const pSnap=await pRef.get();
  const p=pSnap.val()||{};
  const fund=String(p.planKey||'');
  if(!FUND_ORDER.includes(fund))return null;

  let result=null;
  await db.ref(`users/${uid}/paymentPenalties/${fund}`).transaction(entry=>{
    const current=entry||{};
    const attempts=Math.min(Number(current.attempts||0)+1,4);
    const penalty=PENALTIES[attempts];
    result={attempts,penalty};
    return {attempts,penalty,updatedAt:now()};
  });

  // Keep legacy top-level counters in sync for older UI/data, but the authoritative
  // penalty for activation is now stored per fund under paymentPenalties/<fund>.
  const legacyUserSnap=await db.ref(`users/${uid}`).get();
  const legacyUser=legacyUserSnap.val()||{};
  await db.ref(`users/${uid}`).update({
    invalidAttempts:Number(legacyUser.invalidAttempts||0)+1,
    penalty:result?.penalty||0,
    penaltyUpdatedAt:now()
  });

  if(p.status==='pending'){
    await pRef.update({status:'rejected',rejectReason:reason||'Invalid / unmatched UTR',penaltyApplied:result?.penalty||0,attempt:result?.attempts||Number(p.attempt||0),updatedAt:now(),reviewedAt:now()});
  }
  await db.ref(`auditLogs/${uid}/PAY-${paymentId}-${now()}`).set({action:'PAYMENT_REJECTED',details:{uid,paymentId,fund,attempt:result?.attempts||0,penalty:result?.penalty||0,reason},createdAt:now()});
  return result;
}
async function activateFromPayment(db,uid,paymentId,payment,bankTx){
  const fund=String(payment.planKey||'');
  if(!FUND_ORDER.includes(fund)) return {ok:false,reason:'Invalid fund'};
  const pRef=db.ref(paymentPath(uid,paymentId));
  const fresh=await pRef.get();
  const current=fresh.val()||{};
  if(current.status==='verified') return {ok:true,already:true};
  if(current.status!=='pending') return {ok:false,reason:'Payment is no longer pending'};

  // Claim the bank transaction by UTR. This prevents the same UTR from being used twice.
  const txRef=db.ref(`bankSmsTransactions/${payment.utr}`);
  const txSnap=await txRef.get();
  if(!txSnap.exists()) return {ok:false,reason:'Bank transaction not received yet',pending:true};
  const tx=txSnap.val()||{};
  if(tx.used===true && tx.usedByPaymentId!==paymentId) return {ok:false,reason:'UTR already used'};
  if(Number(tx.amount||0)!==Number(payment.amount||0)) return {ok:false,reason:`Amount mismatch: bank ₹${tx.amount||0}, required ₹${payment.amount||0}`};

  await txRef.transaction(currentTx=>{
    if(!currentTx)return currentTx;
    if(currentTx.used===true && currentTx.usedByPaymentId!==paymentId)return;
    if(Number(currentTx.amount||0)!==Number(payment.amount||0))return;
    return {...currentTx,used:true,status:'used',usedByPaymentId:paymentId,usedByUid:uid,usedAt:now()};
  });
  const claimed=await txRef.get();
  const claimedVal=claimed.val()||{};
  if(claimedVal.usedByPaymentId!==paymentId)return {ok:false,reason:'UTR already used'};

  const stamp=now();
  const updates={};
  updates[`${paymentPath(uid,paymentId)}/status`]='verified';
  updates[`${paymentPath(uid,paymentId)}/verifiedAt`]=stamp;
  updates[`${paymentPath(uid,paymentId)}/updatedAt`]=stamp;
  updates[`${paymentPath(uid,paymentId)}/bankTransactionAmount`]=Number(tx.amount||0);
  updates[`${paymentPath(uid,paymentId)}/bankTransactionReceivedAt`]=Number(tx.receivedAt||0);
  updates[`users/${uid}/fundActivations/${fund}/active`]=true;
  updates[`users/${uid}/fundActivations/${fund}/activatedAt`]=stamp;
  updates[`users/${uid}/fundActivations/${fund}/activationMethod`]='auto_bank_sms_rcs';
  updates[`users/${uid}/fundActivations/${fund}/activatedBy`]='payment_auto_verify';
  updates[`users/${uid}/fundActivations/${fund}/requestId`]=paymentId;
  updates[`users/${uid}/accountStatus`]='running';
  updates[`users/${uid}/activationStatus`]='verified';
  updates[`users/${uid}/paymentVerification`]={paymentId,utr:payment.utr,amount:Number(payment.amount||0),fund,verifiedAt:stamp,source:'bank_sms_rcs'};
  // Also write the verified bank payment into the existing admin Payment Transaction History.
  // This is created server-side only after the bank transaction UTR + amount have matched.
  updates[`paymentLedger/${paymentId}`]={
    id:paymentId,
    transactionId:String(payment.utr||''),
    upiReference:String(payment.utr||''),
    userDetail:String(payment.userCode||uid),
    type:'payment',
    amount:Number(payment.amount||0),
    paymentMethod:'UPI',
    status:'success',
    dateTime:new Date(stamp).toISOString(),
    remark:`Auto verified from bank SMS/RCS • ${fund}`,
    recordType:'bank_sms_rcs_auto',
    createdAt:stamp,
    createdBy:'payment_auto_verify',
    createdByEmail:''
  };
  await db.ref().update(updates);
    const bonusRes = await creditVerifiedFundBonusOnce(db, uid, fund, {
    paymentId,
    email: String(payment.email || ''),
    activationMethod: 'auto_bank_sms_rcs',
    stamp
  });
  const bonusCredited = !!(bonusRes && bonusRes.credited);
  const bonusAmount = Number(bonusRes?.amount || 0);
  await db.ref(`activityLogs/${uid}`).push({type:'activation',title:'Payment Verified',message:`${fund} activated automatically • ₹${payment.amount} • UTR ${payment.utr}${bonusCredited?` • Bonus ₹${bonusAmount} credited`:''}`,createdAt:stamp});
  return {ok:true,bonusCredited};
}

async function processPayment(uid,paymentId,payment){
  const db=admin.database();
  if(!payment || payment.uid!==uid || payment.status!=='pending')return null;
  const fund=String(payment.planKey||'');
  if(!FUND_ORDER.includes(fund)){
    await addPenalty(db,uid,paymentId,'Invalid fund payment request');
    return null;
  }
  const userSnap=await db.ref(`users/${uid}`).get();
  const user=userSnap.val()||{};
  const settingsSnap=await db.ref('settings').get();
  const settings=settingsSnap.val()||{};
  const globalPlan=settings.activationPlans?.[fund]||{};
  const baseAmount=Number(globalPlan.amount ?? settings.activationFee ?? 1999);
  const submittedPenalty=Number(payment.penaltyAtSubmit||0);
  const penaltyEntry=user?.paymentPenalties?.[fund]||{};
  const currentPenalty=Number(penaltyEntry.penalty||0);
  const submittedAmount=Number(payment.amount||0);
  const expectedAmount=Number((baseAmount+submittedPenalty).toFixed(2));
  const penaltySnapshotValid=[0,100,300,500,1000].includes(submittedPenalty) && submittedPenalty===currentPenalty;
  if(!Number.isFinite(baseAmount)||baseAmount<=0 || !penaltySnapshotValid || submittedAmount!==expectedAmount){
    await addPenalty(db,uid,paymentId,'Payment amount/penalty snapshot mismatch');
    return null;
  }
  if(payment.baseAmount!==undefined && Number(payment.baseAmount)!==baseAmount){
    await addPenalty(db,uid,paymentId,'Activation amount changed or was tampered with');
    return null;
  }
  if(user?.fundActivations?.[fund]?.active===true){
    await db.ref(paymentPath(uid,paymentId)).update({status:'rejected',rejectReason:'Fund already active',updatedAt:now()});
    return null;
  }
  const result=await activateFromPayment(db,uid,paymentId,payment,null);
  if(result.ok||result.pending)return result;
  await addPenalty(db,uid,paymentId,result.reason||'Invalid / unmatched UTR');
  return result;
}

// User submits UTR. If the bank SMS/RCS has already arrived, verify immediately.
// If it has not arrived yet, leave the request pending so a delayed SMS/RCS can still verify it.
exports.processActivationPayment=onValueCreated("/activationPayments/{uid}/{paymentId}",async event=>{
  const payment=event.data.val()||{};
  return processPayment(event.params.uid,event.params.paymentId,payment);
});

// Bank SMS/RCS gateway writes bankSmsTransactions/{utr}. If a user submitted the UTR earlier,
// this trigger picks up the pending payment and verifies it automatically.
exports.matchBankTransactionToPayments=onValueCreated("/bankSmsTransactions/{utr}",async event=>{
  const tx=event.data.val();
  if(!tx || tx.used===true)return null;
  const db=admin.database();
  const all=await db.ref('activationPayments').get();
  if(!all.exists())return null;
  const users=all.val()||{};
  const utr=String(event.params.utr||'');
  const jobs=[];
  for(const [uid,payments] of Object.entries(users)){
    for(const [paymentId,payment] of Object.entries(payments||{})){
      if(payment?.status==='pending' && String(payment.utr||'')===utr){
        jobs.push(processPayment(uid,paymentId,{...payment,id:paymentId}));
      }
    }
  }
  if(jobs.length)await Promise.allSettled(jobs);
  return null;
});

// A UTR that is not present in the bank SMS/RCS feed stays pending first, so a delayed
// bank message can still verify it. After 2 hours without a matching bank transaction,
// it is treated as an invalid submission and the next penalty tier is applied.
exports.expireUnmatchedPayments=onSchedule('every 5 minutes',async()=>{
  const db=admin.database(),cutoff=now()-2*60*60*1000;
  const snap=await db.ref('activationPayments').get();
  const root=snap.val()||{};
  for(const [uid,payments] of Object.entries(root)){
    for(const [paymentId,payment] of Object.entries(payments||{})){
      if(payment?.status!=='pending' || Number(payment.createdAt||0)>cutoff)continue;
      const tx=await db.ref(`bankSmsTransactions/${String(payment.utr||'')}`).get();
      if(tx.exists())continue;
      await addPenalty(db,uid,paymentId,'UTR not found in bank SMS/RCS within verification window');
    }
  }
  return null;
});

exports.processReferralActivation=onValueWritten("/users/{uid}/fundActivations/{fund}/active",async event=>{
  const after=event.data.after.val();
  const before=event.data.before.val();
  if(after!==true || before===true) return null;
  const uid=event.params.uid, fund=event.params.fund;
  const db=admin.database();
  const userSnap=await db.ref(`users/${uid}`).get();
  const user=userSnap.val()||{};
  if(user?.fundActivations?.[fund]?.freeActivation===true) return null;
  const referrerUid=String(user.referredByUid||"");
  if(!referrerUid || referrerUid===uid) return null;
  const statRef=db.ref(`referralStats/${referrerUid}/${uid}`);
  const statSnap=await statRef.get();
  if(!statSnap.exists()) return null;
  const rewardRef=db.ref(`referralRewards/${referrerUid}/${uid}/${fund}`);
  const rewardSnap=await rewardRef.get();
  if(rewardSnap.exists()) return null;
  let activationAmount=0;
  const requestId=String(user.fundActivations?.[fund]?.requestId||"");
  if(requestId){const paymentSnap=await db.ref(`activationPayments/${uid}/${requestId}`).get();activationAmount=Number(paymentSnap.val()?.amount||0);}
  const rewardAmount=Number((activationAmount*0.50).toFixed(2));
  const stamp=now(),updates={};
  updates[`referralStats/${referrerUid}/${uid}/active`]=true;
  updates[`referralStats/${referrerUid}/${uid}/activatedAt`]=stamp;
  updates[`referralStats/${referrerUid}/${uid}/activatedFund`]=fund;
  updates[`referralStats/${referrerUid}/${uid}/activationAmount`]=activationAmount;
  updates[`referralRewards/${referrerUid}/${uid}/${fund}`]={amount:rewardAmount,rate:50,activationAmount,fund,createdAt:stamp,status:"confirmed"};
  if(rewardAmount>0){
    const txId=`REF-${uid.slice(0,8)}-${fund}-${stamp}`;
    updates[`transactions/${referrerUid}/${txId}`]={transactionId:txId,title:`Referral Reward • ${fund}`,type:"commission",amount:rewardAmount,status:"completed",source:"referral_activation",fund,referredUid:uid,createdAt:stamp,availableAt:stamp};
    const refUserSnap=await db.ref(`users/${referrerUid}`).get(),refUser=refUserSnap.val()||{};
    updates[`users/${referrerUid}/commission`]=Number(refUser.commission||0)+rewardAmount;
    updates[`users/${referrerUid}/withdrawableBalance`]=Number(refUser.withdrawableBalance||0)+rewardAmount;
  }
  const allStatsSnap=await db.ref(`referralStats/${referrerUid}`).get(),allStats=allStatsSnap.val()||{};
  let activatedCount=0;Object.values(allStats).forEach(x=>{if(x?.active===true)activatedCount++;});activatedCount=Math.max(activatedCount,1);
  updates[`users/${referrerUid}/referralProgress/activatedCount`]=activatedCount;
  updates[`users/${referrerUid}/referralProgress/requiredCount`]=3;
  await db.ref().update(updates);return null;
});

exports.processReferralRewardClaim=onValueCreated("/referralRewardClaims/{uid}",async event=>{
  const claim=event.data.val()||{},uid=event.params.uid;
  if(claim.status!=="pending" || claim.uid!==uid) return null;
  const fund=String(claim.selectedFund||"");
  if(!FUND_ORDER.includes(fund)) return event.data.ref.parent.update({status:"rejected",updatedAt:now(),rejectionReason:"Invalid fund"});
  const db=admin.database(),statsSnap=await db.ref(`referralStats/${uid}`).get(),stats=statsSnap.val()||{};
  const activeCount=Object.values(stats).filter(x=>x?.active===true).length;
  const userSnap=await db.ref(`users/${uid}`).get(),user=userSnap.val()||{};
  if(activeCount<3)return event.data.ref.parent.update({status:"rejected",updatedAt:now(),rejectionReason:"Three activated referrals not completed"});
  if(user?.fundActivations?.[fund]?.active===true)return event.data.ref.parent.update({status:"rejected",updatedAt:now(),rejectionReason:"Fund already active"});
  const stamp=now(),updates={};
  updates[`referralRewardClaims/${uid}/status`]='approved';updates[`referralRewardClaims/${uid}/approvedAt`]=stamp;updates[`referralRewardClaims/${uid}/updatedAt`]=stamp;
  updates[`users/${uid}/fundActivations/${fund}/active`]=true;updates[`users/${uid}/fundActivations/${fund}/activatedAt`]=stamp;updates[`users/${uid}/fundActivations/${fund}/activationMethod`]='referral_reward';updates[`users/${uid}/fundActivations/${fund}/activatedBy`]='referral_reward_claim';updates[`users/${uid}/fundActivations/${fund}/freeActivation`]=true;updates[`users/${uid}/referralFreeFundClaimed`]=true;updates[`users/${uid}/referralProgress/freeFund`]=fund;updates[`users/${uid}/referralProgress/freeActivatedAt`]=stamp;updates[`users/${uid}/accountStatus`]='running';updates[`users/${uid}/activationStatus`]='verified';
  await db.ref().update(updates);return null;
});


const crypto = require("crypto");

async function isVerifiedAdminUid(uid) {
  if (!uid) return false;
  const adminSnap = await admin.database().ref(`admins/${uid}`).get();
  if (adminSnap.exists() && adminSnap.val() === true) return true;
  const userSnap = await admin.database().ref(`users/${uid}`).get();
  const role = String(userSnap.val()?.role || "").toLowerCase();
  return role === "admin" || role === "superadmin";
}

exports.rotateAdminPortalKey = onCall({ region: "us-central1" }, async (request) => {
  const uid = request.auth?.uid;
  if (!uid) {
    throw new HttpsError("unauthenticated", "Authentication required.");
  }
  const ok = await isVerifiedAdminUid(uid);
  if (!ok) {
    throw new HttpsError("permission-denied", "Admin privileges required.");
  }
  const newSecretKey = "TPADM-" + crypto.randomBytes(18).toString("hex");
  const keyHash = crypto.createHash("sha256").update(newSecretKey).digest("hex");
  const stamp = now();
  await admin.database().ref("adminPortalConfig").set({
    activeKeyHash: keyHash,
    rotatedAt: stamp,
    rotatedBy: uid
  });
  return {
    ok: true,
    privateKey: newSecretKey,
    privatePortalUrl: `https://tirangapay-admin-vault.web.app/?key=${encodeURIComponent(newSecretKey)}`,
    rotatedAt: stamp
  };
});


const BONUS_FUND_LABELS = {
  gaming: "Gaming Fund",
  stock: "Stock Fund",
  mix: "Mix Fund",
  political: "Political Fund",
  outside: "Outside Fund",
  allFunds: "All Funds"
};

function resolveConfiguredFundBonusAmount(settingsVal, fund) {
  const s = settingsVal || {};
  const fundBonusAmounts = s.fundBonusAmounts || {};
  const rawFundAmt = Number(fundBonusAmounts[fund]);
  if (Number.isFinite(rawFundAmt) && rawFundAmt > 0) {
    return Number(rawFundAmt.toFixed(2));
  }
  if (fund === "political" || fund === "outside") {
    const rawGlobal = Number(s.bonusAmount);
    if (Number.isFinite(rawGlobal) && rawGlobal > 0) {
      return Number(rawGlobal.toFixed(2));
    }
  }
  return 0;
}

async function hasVerifiedActivationProof(db, uid, fund, userVal) {
  const u = userVal || {};
  const fa = u.fundActivations || {};
  if (fund === "allFunds") {
    const allFlag = fa.allFunds?.active === true;
    const allFiveActive = FUND_ORDER.every(f => fa[f]?.active === true);
    if (!allFlag && !allFiveActive) return false;
    // Verify each of the 5 funds has verified activation proof
    for (const f of FUND_ORDER) {
      const ok = await hasVerifiedActivationProof(db, uid, f, u);
      if (!ok) return false;
    }
    return true;
  }

  const node = fa[fund];
  if (!node || node.active !== true) return false;

  // Check explicit activation metadata (admin activation, payment auto-verify, or referral activation)
  const hasMethodOrActor = !!(
    String(node.activationMethod || "").trim() ||
    String(node.activatedBy || "").trim() ||
    Number(node.activatedAt || 0) > 0
  );
  if (hasMethodOrActor) return true;

  // Check verified activationPayments or verificationSubmissions for this uid + fund
  const paysSnap = await db.ref(`activationPayments/${uid}`).get();
  if (paysSnap.exists()) {
    const pays = Object.values(paysSnap.val() || {});
    const verifiedPay = pays.some(
      p => p && String(p.planKey || p.fund || "") === fund &&
      ["verified", "approved", "success", "paid"].includes(String(p.status || "").toLowerCase())
    );
    if (verifiedPay) return true;
  }

  const verSnap = await db.ref(`verificationSubmissions/${uid}/${fund}`).get();
  if (verSnap.exists() && verSnap.val()?.verified === true) {
    return true;
  }

  return false;
}

async function creditVerifiedFundBonusOnce(db, uid, fund, opts = {}) {
  const cleanFund = String(fund || "").trim();
  if (!uid || !cleanFund || !BONUS_FUND_LABELS[cleanFund]) {
    return { credited: false, amount: 0 };
  }

  const userSnap = await db.ref(`users/${uid}`).get();
  if (!userSnap.exists()) return { credited: false, amount: 0 };
  const userVal = userSnap.val() || {};

  const verified = await hasVerifiedActivationProof(db, uid, cleanFund, userVal);
  if (!verified) return { credited: false, amount: 0 };

  const settingsSnap = await db.ref("settings").get();
  const settingsVal = settingsSnap.val() || {};
  const bonusAmount = resolveConfiguredFundBonusAmount(settingsVal, cleanFund);
  if (!Number.isFinite(bonusAmount) || bonusAmount <= 0) {
    return { credited: false, amount: 0 };
  }

  const bonusTxId = `fund-bonus-${cleanFund}`;
  const existingTxSnap = await db.ref(`transactions/${uid}/${bonusTxId}`).get();
  if (existingTxSnap.exists()) {
    return { credited: false, amount: 0 };
  }

  const stamp = Number(opts.stamp || 0) > 0 ? Number(opts.stamp) : now();
  const fundLabel = BONUS_FUND_LABELS[cleanFund];
  const userRef = db.ref(`users/${uid}`);

  // Stage 1: Atomically credit balance + withdrawableBalance and mark fundBonuses[cleanFund]
  // only if not already credited.
  let txCommitted = false;
  await userRef.transaction(curr => {
    if (!curr || typeof curr !== "object") return curr;
    curr.fundBonuses = curr.fundBonuses || {};
    if (curr.fundBonuses[cleanFund]?.credited === true) {
      return; // Abort: already credited once
    }
    const prevBal = Number(curr.balance || 0);
    const prevWd = Number(curr.withdrawableBalance);
    curr.balance = Number(((Number.isFinite(prevBal) ? prevBal : 0) + bonusAmount).toFixed(2));
    curr.withdrawableBalance = Number((((Number.isFinite(prevWd) && prevWd >= 0) ? prevWd : 0) + bonusAmount).toFixed(2));
    curr.fundBonuses[cleanFund] = {
      credited: true,
      amount: bonusAmount,
      fundKey: cleanFund,
      fundName: fundLabel,
      paymentId: opts.paymentId ? String(opts.paymentId) : "",
      creditedAt: stamp
    };
    txCommitted = true;
    return curr;
  }, undefined, false);

  if (!txCommitted) {
    return { credited: false, amount: 0 };
  }

  // Stage 2: Write transaction record and activity log atomically. If this fails, roll back
  // the user balance/withdrawable/fundBonuses credit so no partial/inconsistent state remains.
  const actRefKey = db.ref(`activityLogs/${uid}`).push().key;
  const ledgerUpdates = {};
  ledgerUpdates[`transactions/${uid}/${bonusTxId}`] = {
    transactionId: `FBONUS-${cleanFund.toUpperCase()}-${String(stamp).slice(-8)}`,
    title: `Bonus Received • ${fundLabel}`,
    type: "bonus",
    fundKey: cleanFund,
    fundName: fundLabel,
    amount: bonusAmount,
    status: "completed",
    source: "fund_activation_bonus",
    paymentId: opts.paymentId ? String(opts.paymentId) : "",
    createdAt: stamp,
    availableAt: stamp
  };
  if (actRefKey) {
    ledgerUpdates[`activityLogs/${uid}/${actRefKey}`] = {
      id: actRefKey,
      type: "bonus",
      fundKey: cleanFund,
      fundName: fundLabel,
      title: "Bonus Received",
      message: `${fundLabel} • ₹${bonusAmount.toLocaleString("en-IN", { maximumFractionDigits: 2 })} • ${new Date(stamp).toLocaleString("en-IN")}`,
      createdAt: stamp
    };
  }

  try {
    await db.ref().update(ledgerUpdates);
    return { credited: true, amount: bonusAmount, stamp };
  } catch (err) {
    // Roll back user credit on partial failure so balance, bonus record, and tx stay consistent
    await userRef.transaction(curr => {
      if (!curr || typeof curr !== "object") return curr;
      if (curr.fundBonuses?.[cleanFund]?.creditedAt !== stamp) return curr;
      const prevBal = Number(curr.balance || 0);
      const prevWd = Number(curr.withdrawableBalance);
      curr.balance = Math.max(0, Number(((Number.isFinite(prevBal) ? prevBal : 0) - bonusAmount).toFixed(2)));
      if (Number.isFinite(prevWd)) {
        curr.withdrawableBalance = Math.max(0, Number((prevWd - bonusAmount).toFixed(2)));
      }
      delete curr.fundBonuses[cleanFund];
      return curr;
    }, undefined, false).catch(() => {});
    throw err;
  }
}

exports.processFundActivationBonus = onValueWritten("/users/{uid}/fundActivations/{fund}/active", async event => {
  const after = event.data.after.val();
  const before = event.data.before.val();
  if (after !== true || before === true) return null;

  const uid = event.params.uid;
  const fund = String(event.params.fund || "").trim();
  if (!uid || !fund || !BONUS_FUND_LABELS[fund]) return null;

  const db = admin.database();
  await creditVerifiedFundBonusOnce(db, uid, fund, { stamp: now() });
  return null;
});

// Callable/admin recovery helper for existing users with verified active funds whose bonus was not yet credited
exports.reconcileOldUserFundBonuses = onCall({ region: "us-central1" }, async request => {
  const callerUid = request.auth?.uid;
  if (!callerUid) {
    throw new HttpsError("unauthenticated", "Authentication required.");
  }
  const targetUid = String(request.data?.uid || callerUid).trim();
  if (targetUid !== callerUid) {
    const isAdm = await isVerifiedAdminUid(callerUid);
    if (!isAdm) {
      throw new HttpsError("permission-denied", "Admin privileges required to reconcile another user.");
    }
  }

  const db = admin.database();
  const userSnap = await db.ref(`users/${targetUid}`).get();
  if (!userSnap.exists()) {
    throw new HttpsError("not-found", "User record not found.");
  }
  const userVal = userSnap.val() || {};
  const fa = userVal.fundActivations || {};
  const creditedFunds = [];
  let totalRecovered = 0;

  for (const f of FUND_ORDER) {
    if (fa[f]?.active === true) {
      const res = await creditVerifiedFundBonusOnce(db, targetUid, f, { stamp: Number(fa[f]?.activatedAt || now()) });
      if (res.credited) {
        creditedFunds.push({ fund: f, amount: res.amount });
        totalRecovered = Number((totalRecovered + res.amount).toFixed(2));
      }
    }
  }

  const allFlagActive = fa.allFunds?.active === true || FUND_ORDER.every(f => fa[f]?.active === true);
  if (allFlagActive) {
    const resAll = await creditVerifiedFundBonusOnce(db, targetUid, "allFunds", { stamp: Number(fa.allFunds?.activatedAt || now()) });
    if (resAll.credited) {
      creditedFunds.push({ fund: "allFunds", amount: resAll.amount });
      totalRecovered = Number((totalRecovered + resAll.amount).toFixed(2));
    }
  }

  return {
    ok: true,
    uid: targetUid,
    creditedFunds,
    totalRecovered
  };
});
