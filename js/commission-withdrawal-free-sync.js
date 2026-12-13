(function () {
  function toAmt(v) {
    const n = Number(v);
    return Number.isFinite(n) ? Number(n.toFixed(2)) : 0;
  }

  function fmtINR(v) {
    const n = toAmt(v);
    return "₹" + n.toLocaleString("en-IN", {
      minimumFractionDigits: n % 1 === 0 ? 0 : 2,
      maximumFractionDigits: 2
    });
  }

  function applyWithdrawalBalanceUI(rawVal) {
    const bal = toAmt(rawVal);
    window.syncedWithdrawalBalance = bal;
    const text = fmtINR(bal);

    [
      "withdrawalBalance",
      "bankWithdrawalBalance",
      "upiWithdrawalBalance",
      "cryptoWithdrawalBalance",
      "withdrawalAvailableBalance"
    ].forEach((id) => {
      const el = document.getElementById(id);
      if (el) {
        el.textContent = text;
        el.dataset.rawBalance = String(bal);
      }
    });

    document.querySelectorAll("[data-withdrawal-balance-display]").forEach((el) => {
      el.textContent = text;
      el.dataset.rawBalance = String(bal);
    });

    document.querySelectorAll("*").forEach((el) => {
      if (el.children.length === 0 && typeof el.textContent === "string" && el.textContent.includes("You can withdraw up to")) {
        el.textContent = `You can withdraw up to ${text}`;
      }
    });
  }

  window.startFreeWithdrawalSync = function (uid) {
    if (!uid || typeof firebase === "undefined" || !firebase.database) return;
    if (window.__wdSyncRef && window.__wdSyncCb) {
      window.__wdSyncRef.off("value", window.__wdSyncCb);
    }
    const ref = firebase.database().ref(`users/${uid}/withdrawalBalance`);
    const cb = (snap) => applyWithdrawalBalanceUI(snap.val());
    window.__wdSyncRef = ref;
    window.__wdSyncCb = cb;
    ref.on("value", cb);
  };

  // Credit verified commission to withdrawalBalance using unique txId (never simulated items)
  window.creditVerifiedCommissionToWithdrawal = async function (params) {
    const uid = String((params && params.uid) || "").trim();
    const txId = String((params && params.txId) || "").trim();
    const amount = toAmt(params && params.amount);
    const isSimulated = Boolean(params && params.simulated);
    const isVerified = Boolean(
      params && (params.verified === true || params.status === "VERIFIED" || params.status === "COMPLETED" || params.status === "APPROVED")
    );

    if (!uid || !txId || amount <= 0 || isSimulated || !isVerified) {
      return { credited: false, reason: "SKIPPED_INVALID_OR_UNVERIFIED", txId };
    }

    const db = firebase.database();
    const guardRef = db.ref(`commissionCredits/${uid}/${txId}`);
    const guardRes = await guardRef.transaction((curr) => {
      if (curr !== null) return;
      return {
        txId,
        amount,
        status: "CREDITED",
        creditedAt: Date.now()
      };
    });

    if (!guardRes.committed) {
      return { credited: false, reason: "DUPLICATE_TX_ID", txId };
    }

    await db.ref(`users/${uid}/withdrawalBalance`).transaction((currBal) => {
      return toAmt(toAmt(currBal) + amount);
    });

    return { credited: true, txId, amount };
  };

  // Recover previously earned, verified, and uncredited commission into withdrawalBalance
  window.recoverVerifiedCommissionToWithdrawal = async function (uid) {
    const cleanUid = String(uid || "").trim();
    if (!cleanUid || typeof firebase === "undefined" || !firebase.database) return null;

    const snap = await firebase.database().ref(`verifiedCommissions/${cleanUid}`).once("value");
    const items = snap.val() || {};
    let recoveredTotal = 0;

    for (const [key, item] of Object.entries(items)) {
      if (!item || item.simulated === true) continue;
      const verified =
        item.verified === true ||
        item.status === "VERIFIED" ||
        item.status === "COMPLETED" ||
        item.status === "APPROVED";
      if (!verified) continue;

      const res = await window.creditVerifiedCommissionToWithdrawal({
        uid: cleanUid,
        txId: String(item.txId || key).trim(),
        amount: toAmt(item.amount),
        verified: true,
        simulated: false
      });

      if (res.credited) {
        recoveredTotal = toAmt(recoveredTotal + toAmt(item.amount));
      }
    }

    return { uid: cleanUid, recoveredTotal };
  };

  // Deduct withdrawal amount atomically on withdrawal request
  window.deductWithdrawalBalanceAtomic = async function (uid, amount) {
    const cleanUid = String(uid || "").trim();
    const ded = toAmt(amount);
    if (!cleanUid || ded <= 0) throw new Error("Invalid withdrawal amount");

    const ref = firebase.database().ref(`users/${cleanUid}/withdrawalBalance`);
    const res = await ref.transaction((curr) => {
      const avail = toAmt(curr);
      if (avail < ded) return;
      return toAmt(avail - ded);
    });

    if (!res.committed) throw new Error("Insufficient withdrawal balance");
    return { deducted: ded, newBalance: toAmt(res.snapshot.val()) };
  };
})();
