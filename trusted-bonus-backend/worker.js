/**
 * Tiranga Pay — Trusted Fund Bonus Claim Worker (Cloudflare Workers Free Plan)
 * Zero billing / Spark-compatible external trusted backend.
 *
 * Required Cloudflare Worker Secrets (set via `wrangler secret put`, NEVER stored in repo/ZIP):
 *   - FIREBASE_SERVICE_ACCOUNT_JSON : Full JSON string of Firebase Service Account key
 *   - FIREBASE_DATABASE_URL         : e.g. https://tirangapayroyalhub-default-rtdb.firebaseio.com
 *   - ALLOWED_ORIGINS               : Comma-separated origins, e.g. https://tirangapayroyalhub.web.app,https://tirangapayroyalhub.firebaseapp.com
 */

const VALID_FUNDS = ['gaming', 'mix', 'stock', 'political', 'outside', 'allFunds'];
const FIVE_FUNDS = ['gaming', 'mix', 'stock', 'political', 'outside'];
const FUND_LABELS = {
  gaming: 'Gaming Fund',
  mix: 'Mix Fund',
  stock: 'Stock Fund',
  political: 'Political Fund',
  outside: 'Outside Fund',
  allFunds: 'All Funds'
};
const VALID_METHODS = [
  'admin_manual',
  'admin_manual_all_funds',
  'auto_bank_sms_rcs',
  'referral_reward',
  'verified_activation',
  'admin_fallback_bank_verified'
];

let cachedAccessToken = null;
let cachedAccessTokenExp = 0;
let cachedGoogleCerts = null;
let cachedGoogleCertsExp = 0;

function corsHeaders(origin, allowedOriginsEnv) {
  const allowed = String(allowedOriginsEnv || 'https://tirangapayroyalhub.web.app,https://tirangapayroyalhub.firebaseapp.com')
    .split(',')
    .map(s => s.trim())
    .filter(Boolean);
  const allowOrigin = origin && allowed.includes(origin) ? origin : allowed[0] || '*';
  return {
    'Access-Control-Allow-Origin': allowOrigin,
    'Access-Control-Allow-Methods': 'POST, OPTIONS',
    'Access-Control-Allow-Headers': 'Content-Type, Authorization',
    'Vary': 'Origin'
  };
}

function jsonResponse(body, status, origin, allowedOriginsEnv) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      'Content-Type': 'application/json; charset=utf-8',
      ...corsHeaders(origin, allowedOriginsEnv)
    }
  });
}

function base64UrlEncodeBytes(bytes) {
  let bin = '';
  for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
  return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function base64UrlEncodeString(str) {
  return base64UrlEncodeBytes(new TextEncoder().encode(str));
}

function base64UrlDecodeToBytes(b64u) {
  const b64 = b64u.replace(/-/g, '+').replace(/_/g, '/') + '==='.slice((b64u.length + 3) % 4);
  const bin = atob(b64);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

function pemToArrayBuffer(pem) {
  const clean = pem.replace(/-----BEGIN [A-Z ]+-----/g, '').replace(/-----END [A-Z ]+-----/g, '').replace(/\s+/g, '');
  const bin = atob(clean);
  const buf = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) buf[i] = bin.charCodeAt(i);
  return buf.buffer;
}

async function getGoogleAccessToken(serviceAccount) {
  const nowSec = Math.floor(Date.now() / 1000);
  if (cachedAccessToken && cachedAccessTokenExp - 60 > nowSec) {
    return cachedAccessToken;
  }

  const header = { alg: 'RS256', typ: 'JWT' };
  const payload = {
    iss: serviceAccount.client_email,
    scope: 'https://www.googleapis.com/auth/firebase.database https://www.googleapis.com/auth/userinfo.email',
    aud: 'https://oauth2.googleapis.com/token',
    iat: nowSec,
    exp: nowSec + 3600
  };

  const unsigned = `${base64UrlEncodeString(JSON.stringify(header))}.${base64UrlEncodeString(JSON.stringify(payload))}`;
  const key = await crypto.subtle.importKey(
    'pkcs8',
    pemToArrayBuffer(serviceAccount.private_key),
    { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' },
    false,
    ['sign']
  );
  const sig = await crypto.subtle.sign('RSASSA-PKCS1-v1_5', key, new TextEncoder().encode(unsigned));
  const jwt = `${unsigned}.${base64UrlEncodeBytes(new Uint8Array(sig))}`;

  const tokenRes = await fetch('https://oauth2.googleapis.com/token', {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: `grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer&assertion=${encodeURIComponent(jwt)}`
  });
  if (!tokenRes.ok) {
    throw new Error('Failed to obtain Google OAuth2 access token');
  }
  const tokenData = await tokenRes.json();
  cachedAccessToken = tokenData.access_token;
  cachedAccessTokenExp = nowSec + Number(tokenData.expires_in || 3500);
  return cachedAccessToken;
}

async function getGooglePublicJwks() {
  const nowSec = Math.floor(Date.now() / 1000);
  if (cachedGoogleCerts && cachedGoogleCertsExp > nowSec) {
    return cachedGoogleCerts;
  }
  const res = await fetch('https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com');
  if (!res.ok) throw new Error('Unable to fetch Firebase public JWKs');
  const data = await res.json();
  cachedGoogleCerts = data.keys || [];
  cachedGoogleCertsExp = nowSec + 3600;
  return cachedGoogleCerts;
}

async function verifyFirebaseIdToken(idToken, projectId) {
  const parts = String(idToken || '').split('.');
  if (parts.length !== 3) throw new Error('Malformed Firebase ID token');

  const header = JSON.parse(new TextDecoder().decode(base64UrlDecodeToBytes(parts[0])));
  const payload = JSON.parse(new TextDecoder().decode(base64UrlDecodeToBytes(parts[1])));
  const signature = base64UrlDecodeToBytes(parts[2]);

  const nowSec = Math.floor(Date.now() / 1000);
  if (header.alg !== 'RS256' || !header.kid) throw new Error('Invalid token algorithm');
  if (payload.aud !== projectId) throw new Error('Token audience mismatch');
  if (payload.iss !== `https://securetoken.google.com/${projectId}`) throw new Error('Token issuer mismatch');
  if (!payload.sub || typeof payload.sub !== 'string') throw new Error('Token subject missing');
  if (Number(payload.exp || 0) <= nowSec) throw new Error('Firebase ID token expired');
  if (Number(payload.iat || 0) > nowSec + 300) throw new Error('Token issued in the future');

  const jwks = await getGooglePublicJwks();
  const jwk = jwks.find(k => k.kid === header.kid);
  if (!jwk) throw new Error('Signing key not found');

  const cryptoKey = await crypto.subtle.importKey(
    'jwk',
    jwk,
    { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' },
    false,
    ['verify']
  );
  const valid = await crypto.subtle.verify(
    'RSASSA-PKCS1-v1_5',
    cryptoKey,
    signature,
    new TextEncoder().encode(`${parts[0]}.${parts[1]}`)
  );
  if (!valid) throw new Error('Invalid Firebase ID token signature');
  return payload.sub;
}

async function rtdbGet(dbUrl, path, accessToken) {
  const res = await fetch(`${dbUrl.replace(/\/$/, '')}/${path}.json?access_token=${encodeURIComponent(accessToken)}`);
  if (!res.ok) throw new Error(`RTDB GET failed (${res.status}) on ${path}`);
  return res.json();
}

async function rtdbRootAtomicPatch(dbUrl, patchObj, accessToken) {
  const res = await fetch(`${dbUrl.replace(/\/$/, '')}/.json?access_token=${encodeURIComponent(accessToken)}`, {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(patchObj)
  });
  if (!res.ok) {
    const errText = await res.text().catch(() => '');
    throw new Error(`RTDB atomic PATCH failed (${res.status}): ${errText}`);
  }
  return res.json();
}

function isFundVerifiedActive(fundKey, fundActivations, activationPayments) {
  const fa = fundActivations || {};
  const pays = activationPayments ? Object.values(activationPayments) : [];

  const checkSingle = fk => {
    const node = fa[fk];
    if (!node || node.active !== true) return false;
    const paidVerified = pays.some(p =>
      p &&
      String(p.planKey || p.fund || '') === fk &&
      ['approved', 'verified', 'success', 'paid'].includes(String(p.status || '').trim().toLowerCase())
    );
    const method = String(node.activationMethod || '').trim().toLowerCase();
    const by = String(node.activatedBy || '').trim();
    const at = Number(node.activatedAt || 0);
    const authMetaOk = by.length > 0 && at > 0 && VALID_METHODS.includes(method);
    return paidVerified || authMetaOk;
  };

  if (fundKey === 'allFunds') {
    return FIVE_FUNDS.every(checkSingle);
  }
  return checkSingle(fundKey);
}

// Root ETag compare-and-swap: wallet, ledger and claim marker commit together.
async function claimReferral(dbUrl, token, uid, body) {
  const memberUid = String(body.memberUid || '');
  const kind = body.kind;
  const fund = kind === 'act' ? String(body.fundKey || '') : '';
  if (!/^[A-Za-z0-9_-]{1,128}$/.test(memberUid) || memberUid === uid || !['reg','act'].includes(kind) || (kind === 'act' && !FIVE_FUNDS.includes(fund))) throw Error('Invalid referral request');
  const txId = `referral-v56-${kind}-${memberUid}${fund ? '-'+fund : ''}`;
  const url = dbUrl.replace(/\/$/,'')+'/.json?access_token='+encodeURIComponent(token);
  for(let attempt=0;attempt<5;attempt++) {
    const read = await fetch(url,{headers:{'X-Firebase-ETag':'true'}});
    if(!read.ok || !read.headers.get('ETag')) throw Error('Database confirmation unavailable');
    const root = await read.json();
    const user = root?.users?.[uid], member = root?.users?.[memberUid], cfg=root?.settings||{};
    if(!user || user.blocked || !member || member.referredByUid !== uid || !member.registeredAt || root.referralCodes?.[member.userCode] !== memberUid || root.referralStats?.[uid]?.[memberUid]?.registered !== true) throw Error('Referral eligibility not verified');
    const ledger = (root.transactions ||= {} )[uid] ||= {};
    if(ledger[txId]?.source === 'trusted_referral_claim') return {ok:true,txId,alreadyClaimed:true};
    // Legacy ledger entries cannot establish whether the wallet was credited.
    if(Object.values(ledger).some(t=>t && ['referral_registration_claim','referral_activation_claim'].includes(t.source) && (t.referredUid===memberUid || t.memberUserId===member.userCode || !t.referredUid && !t.memberUserId) && (kind==='reg' ? t.source==='referral_registration_claim' : t.source==='referral_activation_claim' && t.fundKey===fund))) throw Error('Legacy ledger requires verified wallet reconciliation before credit');
    let amount;
    if(kind==='reg') amount=Number(cfg.referralPromotionalBonus ?? cfg.registerBonusAmount ?? cfg.registrationBonus ?? 300);
    else {
      if(!isFundVerifiedActive(fund,member.fundActivations,root.activationPayments?.[memberUid])) throw Error('Verified activation required');
      const price=Number(cfg.activationPlans?.[fund]?.amount ?? cfg.fundPrices?.[fund]);
      const pct=Number(cfg.referralActivationPercent ?? cfg.referralRewardPercent ?? 50);
      if(!Number.isFinite(pct)||pct<0||pct>100) throw Error('Invalid reward percentage');
      amount=price*pct/100;
    }
    amount=Math.round(amount*100)/100;
    if(!Number.isFinite(amount)||amount<=0) throw Error('Reward amount not configured');
    const bal=Number(user.balance), wd=Number(user.withdrawableBalance ?? 0);
    if(!Number.isFinite(bal)||!Number.isFinite(wd)||bal<0||wd<0) throw Error('Wallet requires reconciliation');
    const stamp=Date.now(), title=kind==='reg'?'Referral Registration Reward':'Referral Activation Reward';
    user.balance=Math.round((bal+amount)*100)/100;
    user.withdrawableBalance=Math.round((wd+amount)*100)/100;
    ledger[txId]={transactionId:txId,title,type:'bonus',source:'trusted_referral_claim',rewardKind:kind,amount,status:'completed',referredUid:memberUid,memberUsername:String(member.username||''),memberUserId:member.userCode,fundKey:fund,createdAt:stamp,availableAt:stamp};
    const logs=(root.activityLogs ||= {})[uid] ||= {};
    // Replace only matching legacy display records; they are not proof of payment.
    for(const [key,log] of Object.entries(logs)) if(log?.title===title && String(log.message||'').includes('('+member.userCode+')') && (kind==='reg')) delete logs[key];
    logs[txId]={id:txId,type:'bonus',title,message:`${title} • ${member.username||''} (${member.userCode}) • ₹${amount}`,createdAt:stamp};
    const write=await fetch(url,{method:'PUT',headers:{'Content-Type':'application/json','if-match':read.headers.get('ETag')},body:JSON.stringify(root)});
    if(write.status===412) continue;
    if(!write.ok) throw Error('Wallet commit failed');
    return {ok:true,txId,amount};
  }
  throw Error('Concurrent wallet update; retry claim');
}

export default {
  async fetch(request, env) {
    const origin = request.headers.get('Origin') || '';
    if (request.method === 'OPTIONS') {
      return new Response(null, { status: 204, headers: corsHeaders(origin, env.ALLOWED_ORIGINS) });
    }

    const url = new URL(request.url);
    if (request.method !== 'POST' || !['/api/claim-fund-bonus','/api/claim-referral-reward'].includes(url.pathname)) {
      return jsonResponse({ ok: false, error: 'Not found' }, 404, origin, env.ALLOWED_ORIGINS);
    }

    try {
      if (!env.FIREBASE_SERVICE_ACCOUNT_JSON) {
        return jsonResponse({ ok: false, error: 'Server secret FIREBASE_SERVICE_ACCOUNT_JSON is not configured' }, 500, origin, env.ALLOWED_ORIGINS);
      }

      const serviceAccount = JSON.parse(env.FIREBASE_SERVICE_ACCOUNT_JSON);
      const dbUrl = String(env.FIREBASE_DATABASE_URL || 'https://tirangapayroyalhub-default-rtdb.firebaseio.com').trim();

      const authHeader = request.headers.get('Authorization') || '';
      const idToken = authHeader.startsWith('Bearer ') ? authHeader.slice(7).trim() : '';
      if (!idToken) {
        return jsonResponse({ ok: false, error: 'Missing Authorization Bearer token' }, 401, origin, env.ALLOWED_ORIGINS);
      }

      const uid = await verifyFirebaseIdToken(idToken, serviceAccount.project_id);
      const body = await request.json().catch(() => ({}));
      if(url.pathname === '/api/claim-referral-reward') return jsonResponse(await claimReferral(dbUrl, await getGoogleAccessToken(serviceAccount), uid, body),200,origin,env.ALLOWED_ORIGINS);
      const fundKey = String(body.fundKey || '').trim();
      if (!VALID_FUNDS.includes(fundKey)) {
        return jsonResponse({ ok: false, error: 'Invalid fundKey' }, 400, origin, env.ALLOWED_ORIGINS);
      }

      const accessToken = await getGoogleAccessToken(serviceAccount);
      const [userVal, settingsVal, paymentsVal, existingTxVal] = await Promise.all([
        rtdbGet(dbUrl, `users/${uid}`, accessToken),
        rtdbGet(dbUrl, 'settings', accessToken),
        rtdbGet(dbUrl, `activationPayments/${uid}`, accessToken),
        rtdbGet(dbUrl, `transactions/${uid}/fund-bonus-${fundKey}`, accessToken)
      ]);

      if (!userVal || typeof userVal !== 'object') {
        return jsonResponse({ ok: false, error: 'User profile not found' }, 404, origin, env.ALLOWED_ORIGINS);
      }
      if (userVal.blocked === true) {
        return jsonResponse({ ok: false, error: 'Account is blocked' }, 403, origin, env.ALLOWED_ORIGINS);
      }

      const verified = isFundVerifiedActive(fundKey, userVal.fundActivations, paymentsVal);
      if (!verified) {
        return jsonResponse({ ok: false, error: 'Verified fund activation required before claiming bonus' }, 403, origin, env.ALLOWED_ORIGINS);
      }

      const fbEntry = userVal.fundBonuses?.[fundKey] || null;
      const fbCredited = fbEntry?.credited === true;
      const txExists = !!(existingTxVal && typeof existingTxVal === 'object');

      if (fbCredited && txExists) {
        return jsonResponse({
          ok: true,
          credited: true,
          alreadyClaimed: true,
          fundKey,
          amount: Number(fbEntry.amount || existingTxVal.amount || 0)
        }, 200, origin, env.ALLOWED_ORIGINS);
      }
      if ((fbCredited && !txExists) || (!fbCredited && txExists)) {
        return jsonResponse({
          ok: false,
          error: 'record_mismatch_review_required',
          detail: 'Partial bonus record detected; admin review required without duplicate credit'
        }, 409, origin, env.ALLOWED_ORIGINS);
      }

      const configuredAmt = Number(settingsVal?.fundBonusAmounts?.[fundKey]);
      if (!Number.isFinite(configuredAmt) || configuredAmt <= 0) {
        return jsonResponse({ ok: false, error: 'Bonus amount not configured for this fund' }, 400, origin, env.ALLOWED_ORIGINS);
      }

      const bonusAmt = Number(configuredAmt.toFixed(2));
      const stamp = Date.now();
      const fLabel = FUND_LABELS[fundKey] || fundKey;
      const prevBal = Number(userVal.balance || 0);
      const prevWd = Number(userVal.withdrawableBalance);
      const nextBal = Number(((Number.isFinite(prevBal) ? prevBal : 0) + bonusAmt).toFixed(2));
      const nextWd = Number((((Number.isFinite(prevWd) && prevWd >= 0) ? prevWd : 0) + bonusAmt).toFixed(2));
      const actKey = `FBONUS_ACT_${fundKey.toUpperCase()}_${stamp}`;

      const atomicPatch = {};
      atomicPatch[`users/${uid}/balance`] = nextBal;
      atomicPatch[`users/${uid}/withdrawableBalance`] = nextWd;
      atomicPatch[`users/${uid}/fundBonuses/${fundKey}`] = {
        credited: true,
        amount: bonusAmt,
        fundKey,
        fundName: fLabel,
        creditedAt: stamp
      };
      atomicPatch[`transactions/${uid}/fund-bonus-${fundKey}`] = {
        transactionId: `FBONUS-${fundKey.toUpperCase()}-${String(stamp).slice(-8)}`,
        title: `Bonus Received • ${fLabel}`,
        type: 'bonus',
        fundKey,
        fundName: fLabel,
        amount: bonusAmt,
        status: 'completed',
        source: 'trusted_backend_fund_bonus_claim',
        createdAt: stamp,
        availableAt: stamp
      };
      atomicPatch[`activityLogs/${uid}/${actKey}`] = {
        id: actKey,
        type: 'bonus',
        fundKey,
        fundName: fLabel,
        title: 'Bonus Received',
        message: `${fLabel} • ₹${bonusAmt.toLocaleString('en-IN', { maximumFractionDigits: 2 })} • ${new Date(stamp).toLocaleString('en-IN')}`,
        createdAt: stamp
      };

      await rtdbRootAtomicPatch(dbUrl, atomicPatch, accessToken);

      return jsonResponse({
        ok: true,
        credited: true,
        fundKey,
        amount: bonusAmt,
        balance: nextBal,
        withdrawableBalance: nextWd,
        creditedAt: stamp
      }, 200, origin, env.ALLOWED_ORIGINS);
    } catch (err) {
      return jsonResponse({
        ok: false,
        error: err?.message || 'Bonus claim processing failed'
      }, 500, origin, env.ALLOWED_ORIGINS);
    }
  }
};


(function installAutoClaimOnFundActivation() {
  if (window.__tirangaAutoClaimOnFundActivationInstalled) return;
  window.__tirangaAutoClaimOnFundActivationInstalled = true;

  function normalizeFundKey(raw) {
    const s = String(raw || "").toLowerCase();
    if (s.includes("political")) return "political";
    if (s.includes("gaming")) return "gaming";
    if (s.includes("mix")) return "mix";
    if (s.includes("stock")) return "stock";
    if (s.includes("outside")) return "outside";
    if (s.includes("all")) return "all";
    return "";
  }

  function triggerMatchingBonusClaims(fundHint) {
    const targetKey = normalizeFundKey(fundHint);
    const cards = Array.from(document.querySelectorAll("button, [role='button'], .claim-btn, [data-bonus], [data-fund], div, section, li"));
    for (const el of cards) {
      const text = (el.innerText || el.textContent || "").trim();
      if (!text) continue;
      const matchesFund = !targetKey || normalizeFundKey(text) === targetKey;
      if (!matchesFund) continue;

      const btn = el.matches("button, [role='button']") ? el : el.querySelector("button, [role='button']");
      if (!btn) continue;
      const bText = (btn.innerText || btn.textContent || "").trim().toLowerCase();
      const disabled = btn.disabled || btn.getAttribute("aria-disabled") === "true";
      if (!disabled && bText === "claim") {
        btn.dataset.autoClaimedOnce = "1";
        btn.click();
      }
    }
  }

  window.addEventListener("tiranga:fund-activated", (ev) => {
    const detail = ev && ev.detail ? ev.detail : {};
    triggerMatchingBonusClaims(detail.fund || detail.fundName || detail.category || "");
  });

  const origDispatch = EventTarget.prototype.dispatchEvent;
  EventTarget.prototype.dispatchEvent = function(event) {
    if (event && typeof event.type === "string" && event.type.toLowerCase().includes("fund") && event.type.toLowerCase().includes("activ")) {
      setTimeout(() => triggerMatchingBonusClaims(event.detail && (event.detail.fund || event.detail.fundName || "")), 120);
    }
    return origDispatch.call(this, event);
  };
})();
