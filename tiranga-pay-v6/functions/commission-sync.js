const functions = require("firebase-functions");
const admin = require("firebase-admin");

if (!admin.apps.length) {
  admin.initializeApp();
}

const db = admin.database();

/**
 * Atomically credits verified & eligible commission to withdrawalBalance
 * using a unique txId guard so duplicate calls never double-credit.
 * Never call this from simulated display/feed transactions.
 */
async function creditVerifiedCommissionAtomic({ uid, txId, amount, source = "verified_commission", meta = {} }) {
  const cleanUid = String(uid || "").trim();
  const cleanTxId = String(txId || "").trim();
  const numAmount = Number(amount);

  if (!cleanUid || !cleanTxId || !Number.isFinite(numAmount) || numAmount <= 0) {
    throw new Error("Invalid commission credit parameters");
  }

  const guardRef = db.ref(`commissionCredits/${cleanUid}/${cleanTxId}`);
  const guardResult = await guardRef.transaction((current) => {
    if (current !== null) {
      return; // Already credited -> abort to prevent duplicate credit
    }
    return {
      txId: cleanTxId,
      amount: numAmount,
      source,
      status: "CREDITED",
      creditedAt: admin.database.ServerValue.TIMESTAMP,
      ...meta
    };
  });

  if (!guardResult.committed) {
    return { credited: false, reason: "DUPLICATE_TX_ID", txId: cleanTxId };
  }

  await db.ref(`users/${cleanUid}/withdrawalBalance`).transaction((bal) => {
    const prev = Number(bal || 0);
    return Number((prev + numAmount).toFixed(2));
  });

  await db.ref(`users/${cleanUid}/totalCommission`).transaction((comm) => {
    const prev = Number(comm || 0);
    return Number((prev + numAmount).toFixed(2));
  });

  return { credited: true, txId: cleanTxId, amount: numAmount };
}

/**
 * Callable endpoint to process a verified commission event securely.
 */
exports.processVerifiedCommission = functions.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.HttpsError("unauthenticated", "Authentication required");
  }

  const targetUid = String(data.uid || context.auth.uid).trim();
  const txId = String(data.txId || "").trim();
  const amount = Number(data.amount);
  const source = String(data.source || "verified_commission");

  if (!txId || !Number.isFinite(amount) || amount <= 0) {
    throw new functions.HttpsError("invalid-argument", "Valid txId and positive amount required");
  }

  return await creditVerifiedCommissionAtomic({
    uid: targetUid,
    txId,
    amount,
    source
  });
});

/**
 * Recovers previously earned, verified, and uncredited commission records
 * while skipping simulated transactions and deduplicating via txId.
 */
exports.recoverUncreditedVerifiedCommission = functions.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.HttpsError("unauthenticated", "Authentication required");
  }

  const uid = String(data.uid || context.auth.uid).trim();
  const snap = await db.ref(`verifiedCommissions/${uid}`).once("value");
  const records = snap.val() || {};

  let recoveredCount = 0;
  let recoveredTotal = 0;

  for (const [key, item] of Object.entries(records)) {
    if (!item || item.simulated === true) continue;

    const isVerified =
      item.verified === true ||
      item.status === "VERIFIED" ||
      item.status === "COMPLETED" ||
      item.status === "APPROVED";

    if (!isVerified) continue;

    const txId = String(item.txId || key).trim();
    const amount = Number(item.amount || 0);

    const res = await creditVerifiedCommissionAtomic({
      uid,
      txId,
      amount,
      source: "historical_verified_recovery",
      meta: { recoveredFrom: key }
    });

    if (res.credited) {
      recoveredCount += 1;
      recoveredTotal = Number((recoveredTotal + amount).toFixed(2));
    }
  }

  return { uid, recoveredCount, recoveredTotal };
});

/**
 * Deducts withdrawal amount atomically when a withdrawal request is created/locked.
 */
exports.requestWithdrawalAtomic = functions.https.onCall(async (data, context) => {
  if (!context.auth) {
    throw new functions.HttpsError("unauthenticated", "Authentication required");
  }

  const uid = context.auth.uid;
  const amount = Number(data.amount);
  const channel = String(data.channel || "UNKNOWN");

  if (!Number.isFinite(amount) || amount <= 0) {
    throw new functions.HttpsError("invalid-argument", "Invalid withdrawal amount");
  }

  const balRef = db.ref(`users/${uid}/withdrawalBalance`);
  let previousBalance = 0;

  const txResult = await balRef.transaction((current) => {
    const avail = Number(current || 0);
    previousBalance = avail;
    if (avail < amount) {
      return; // Insufficient withdrawal balance -> abort
    }
    return Number((avail - amount).toFixed(2));
  });

  if (!txResult.committed) {
    throw new functions.HttpsError("failed-precondition", "Insufficient withdrawal balance");
  }

  const withdrawalId = `wd_${Date.now()}_${Math.random().toString(36).slice(2, 8)}`;
  await db.ref(`withdrawals/${uid}/${withdrawalId}`).set({
    withdrawalId,
    uid,
    amount,
    channel,
    status: "PENDING",
    createdAt: admin.database.ServerValue.TIMESTAMP
  });

  return {
    withdrawalId,
    deducted: amount,
    previousBalance,
    newBalance: Number(txResult.snapshot.val() || 0)
  };
});

module.exports.creditVerifiedCommissionAtomic = creditVerifiedCommissionAtomic;
