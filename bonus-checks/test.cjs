const fs=require('fs'), assert=require('assert/strict'),vm=require('vm');
const rules=JSON.parse(fs.readFileSync('database.rules.json')).rules;
const html=fs.readFileSync('user/index.html','utf8');
const cut=(a,b)=>html.slice(html.indexOf(a),html.indexOf(b,html.indexOf(a)));
const uid='u',now=12345,auth={uid,currentUser:{uid}};
const keys=['gaming','stock','mix','political','outside'];
class Snap{
 constructor(db,path=[]){this.db=db;this.path=path}
 child(k){return new Snap(this.db,this.path.concat(k))}
 parent(){return new Snap(this.db,this.path.slice(0,-1))}
 val(){return this.path.reduce((s,k)=>s?.[k],this.db)??null}
 exists(){return this.val()!=null}
 isNumber(){return typeof this.val()==='number'}
 isString(){return typeof this.val()==='string'}
}
function apply(old,patch){
 const db=structuredClone(old);
 for(const [path,v] of Object.entries(patch)){
  const parts=path.split('/'),k=parts.pop(),obj=parts.reduce((s,k)=>s[k]??={},db);
  obj[k]=v.inc?(obj[k]||0)+v.inc:v;
 }
 for(const path of Object.keys(patch)){
  const parts=path.split('/'),k=parts.at(-1);
  const r=parts[0]==='users'?(parts[2]==='fundBonuses'?rules.users.$uid.fundBonuses.$fund:rules.users.$uid[k]):parts[0]==='transactions'?rules.transactions.$uid.$txid:rules.activityLogs.$uid.$id;
  const ctx={auth,$uid:uid,$fund:k,$txid:k,root:new Snap(old),data:new Snap(old,parts),newData:new Snap(db,parts),now};
  assert(vm.runInNewContext("String.prototype.matches=function(re){return re.test(this)};"+r[".write"],ctx),path);
 }
 return db;
}
function setup(plan='stock'){
 const state={user:{balance:100,withdrawableBalance:50,fundActivations:Object.fromEntries((plan==='allFunds'?keys:[plan]).map(k=>[k,{active:true}]))},payments:{p:{uid,utr:'123456789012',planKey:plan,status:'verified',amount:1999}},transactions:{},settings:{fundBonusAmounts:{gaming:2999,stock:3999,mix:4999,political:5999,outside:6999,allFunds:7999}}};
 let db={users:{u:state.user},bankSmsTransactions:{'123456789012':{used:true,usedByUid:uid,usedByPaymentId:'p',amount:1999}},settings:state.settings,activationPayments:{u:state.payments},transactions:{u:state.transactions}};
 const ctx={clearTimeout,setTimeout,state,auth,me:{uid},serverTimestamp:()=>now,now:()=>now,increment:inc=>({inc}),money:String,ref:()=>null,db:null,document:{querySelector:()=>null},window:{addEventListener(){}},isBlocked:()=>false,console,update:async(_,patch)=>{db=apply(db,patch);state.user=db.users.u;state.transactions=db.transactions.u}};
 vm.runInNewContext(cut('const FUND_KEYS =','const v20FundIcons')+cut('function getAdminFundBonusAmount','let cryptoQuote=')+";[1,2,3,4].forEach(x=>bonusReady.add(x));",ctx);
 return {ctx,state,db};
}
(async()=>{
 const {ctx,state,db}=setup();
 const patch=ctx.paidBonusUpdate(uid,'stock','p',3999);
 assert.throws(()=>apply(db,ctx.paidBonusUpdate(uid,'stock','p',9999)));
 assert.throws(()=>apply(db,ctx.paidBonusUpdate(uid,'gaming','p',2999)));
 assert.throws(()=>apply(db,{...patch,'users/u/balance':999999}));
 for(const key in patch){const copy={...patch};delete copy[key];assert.throws(()=>apply(db,copy),key)}
 for(const edit of [d=>d.users.u.blocked=true,d=>d.users.u.fundActivations.stock.active=false,d=>d.activationPayments.u.p.status='pending',d=>d.bankSmsTransactions['123456789012'].usedByUid='other',d=>d.settings.activationFee=2999,d=>d.transactions.u['fund-bonus-stock']={amount:1}]){
 const x=structuredClone(db);edit(x);assert.throws(()=>apply(x,patch));}
 await ctx.syncPaidBonuses();await ctx.syncPaidBonuses();
 assert.equal(state.user.balance,4099);assert.equal(state.user.withdrawableBalance,4049);assert(ctx.isBonusActuallyCredited('stock'));assert.equal(ctx.totalCreditedBonusAmount(),3999);
 assert.throws(()=>apply(apply(db,patch),patch));
 const all=setup('allFunds');await all.ctx.syncPaidBonuses();assert.equal(Object.keys(all.state.transactions).length,6);
 const pol=setup('political');delete pol.state.settings.fundBonusAmounts.political;pol.state.settings.bonusAmount=300;await pol.ctx.syncPaidBonuses();assert.equal(pol.state.user.balance,400);
 console.log('Paid, duplicate, partial, proof, amount, fallback and bundle tests passed');
})()
