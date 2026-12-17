const vm=require('node:vm'), fs=require('node:fs'), assert=require('node:assert/strict');
const s=fs.readFileSync('admin-vault/index.html','utf8');
const src=s.slice(s.indexOf('const paidSources='),s.indexOf('function startAdminSubscriptions'))+
  s.slice(s.indexOf('async function applyAuthorizedFundBonusIfEligible'),s.indexOf('async function tpReconcileUserFundBonuses'));
const FUND_KEYS=['gaming','stock','mix','political','outside'];
const db={admins:{a:{role:'admin'}},settings:{fundBonusAmounts:{stock:3999,political:5999,outside:6999,mix:4999,gaming:2999}},
  users:{u:{balance:7598,withdrawableBalance:7598,fundActivations:{},fundBonuses:{outside:{credited:true,amount:6999}}}},
  transactions:{u:{'fund-bonus-outside':{type:'bonus',fundKey:'outside',amount:6999,status:'completed'}}},
  activationPayments:{u:{}},bankSmsTransactions:{}};
for(const [i,k] of FUND_KEYS.entries()){
 const utr=String(100000000000+i);
 db.users.u.fundActivations[k]={active:true};
 db.activationPayments.u[k]={uid:'u',utr,amount:1999,planKey:k,status:k==='gaming'?'pending':'verified'};
 db.bankSmsTransactions[utr]={used:true,usedByUid:k==='mix'?'another':'u',usedByPaymentId:k,amount:1999};
}
const read=path=>path.split('/').reduce((o,k)=>o?.[k],db);
function write(path,v){
 const parts=path.split('/'), k=parts.pop();
 parts.reduce((o,x)=>o[x]??={},db)[k]=v;
}
let seq=0;
const ctx={...db,db,overrides:{},me:{uid:'a'},auth:{currentUser:{uid:'a'}},FUND_KEYS,now:Date.now,window:{addEventListener(){}},console,
 ref:(_,path)=>path,get:async path=>({val:()=>structuredClone(read(path)),exists:()=>read(path)!=null}),
 runTransaction:async(path,fn)=>{const result=fn(structuredClone(read(path)));if(result) write(path,result);return {committed:!!result}},
 push:()=>({key:'log'+(++seq)}),update:async(_,updates)=>Object.entries(updates).forEach(([k,v])=>write(k,v))};
vm.runInNewContext(src,ctx);
(async()=>{
 await ctx.scanPaidFunds();await ctx.scanPaidFunds();
 assert.equal(db.users.u.balance,17596);assert.equal(db.users.u.withdrawableBalance,17596);
 assert.deepEqual(Object.keys(db.users.u.fundBonuses).sort(),['outside','political','stock']);
 assert.equal(Object.keys(db.transactions.u).length,3);assert.equal(Object.keys(db.activityLogs.u).length,2);
 assert.equal(db.transactions.u['fund-bonus-stock'].amount,3999);
 assert.equal(db.transactions.u['fund-bonus-political'].amount,5999);
 db.activationPayments.u.gaming.status='verified';
 db.transactions.u['fund-bonus-gaming']={type:'bonus',amount:2999};
 await ctx.scanPaidFunds();assert.equal(db.users.u.balance,17596);
 console.log('Admin sync passed: Stock +3999, Political +5999, Outside unchanged, no duplicate or incomplete credit.');
})();
