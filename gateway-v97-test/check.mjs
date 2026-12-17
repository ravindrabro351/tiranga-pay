import assert from 'node:assert/strict';
const db='http://127.0.0.1:19000/demoClaims/';
const auth='http://127.0.0.1:19099/identitytoolkit.googleapis.com/v1/accounts:signUp?key=demo-only';
const request=(url,opts)=>fetch(url,{...opts,redirect:'error',signal:AbortSignal.timeout(10000)});
const headers={'Content-Type':'application/json'};
async function login(){
 const r=await request(auth,{method:'POST',headers,body:'{"returnSecureToken":true}'});
 assert.equal(r.status,200);
 const user=await r.json();
 assert.ok(user.idToken && user.localId);
 return user;
}
const key='000000000097';
const url=(user,ref)=>db+ref+'.json?ns=demo-v97-default-rtdb'+(user?'&auth='+encodeURIComponent(user.idToken):'');
async function claim(user,paise=199900,ref=key){
 const res=await request(url(user,ref),{method:'PUT',headers,body:JSON.stringify({owner:user?.localId??'guest',paise})});
 return res.status;
}
const denied=s=>assert.ok([401,403].includes(s),'Expected denial, got '+s);
denied(await claim(null));
const users=await Promise.all([login(),login()]);
assert.notEqual(users[0].localId,users[1].localId);
denied(await claim(users[0],199901));
denied(await claim(users[0],199900,'000000000098'));
const results=await Promise.all(users.map(u=>claim(u)));
assert.equal(results.filter(s=>s===200).length,1);
const win=results.indexOf(200);
denied(results[1-win]);
denied(await claim(users[win]));
const res=await request(url(users[win],key));
assert.equal(res.status,200);
assert.deepEqual(await res.json(),{owner:users[win].localId,paise:199900});
console.log('Demo rules only: authentication, mismatch, concurrent claims and replay passed.');
