/**
 * Free Spark Plan Sync (No Cloud Functions Billing Required):
 * 1. Single real-time listener for withdrawalBalance across Bank, UPI, and Crypto tabs.
 * 2. Atomic RTDB transaction credit for verified & eligible commission using unique txId
 *    (skips simulated transactions and prevents duplicate txId credits).
 * 3. One-time recovery helper for previously earned, verified, and uncredited commission.
 * 4. Atomic withdrawal deduction on request submission.
 */
(function () {
  const BALANCE_IDS = [
    "withdrawalBalance",
    "bankWithdrawalBalance",
    "upiWithdrawalBalance",
    "cryptoWithdrawalBalance",
    "withdrawalAvailableBalance"
  ];

  function toAmount(val) {
    const num = Number(val);
    return Number.isFinite(num) ? Number(num.toFixed(2)) : 0;
  }

  function formatINR(val) {
    const num = toAmount(val);
    return "₹" + num.toLocaleString("en-IN", {
      minimumFractionDigits: num % 1 === 0 ? 0 : 2,
      maximumFractionDigits: 2
    });
  }

  function renderWithdrawalBalance(rawVal) {
    const bal = toAmount(rawVal);
    window.syncedWithdrawalBalance = bal;
    const text = formatINR(bal);

    BALANCE_IDS.forEach((id) => {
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

    document.dispatchEvent(new CustomEvent("tiranga:withdrawalBalanceSynced", {
      detail: { balance: bal, formatted: text }
    }));
  }

  window.startFreeWithdrawalSync = function startFreeWithdrawalSync(uid) {
    if (!uid || typeof firebase === "undefined" || !firebase.database) return;

    if (window.__freeWdRef && window.__freeWdCb) {
      window.__freeWdRef.off("value", window.__freeWdCb);
    }

    const ref = firebase.database().ref("users/" + uid + "/withdrawalBalance");
    const cb = (snap) => renderWithdrawalBalance(snap.val());

    window.__freeWdRef = ref;
    window.__freeWdCb = cb;
    ref.on("value", cb);
  };

  // Re-apply synced balance whenever Bank, UPI, or Crypto tab changes
  document.addEventListener("click", (ev) => {
    const tab = ev.target.closest("[data-withdrawal-tab], .withdrawal-tab, .tab-btn");
    if (!tab) return;
    if (typeof window.syncedWithdrawalBalance === "number") {
      requestAnimationFrame(() => renderWithdrawalBalance(window.syncedWithdrawalBalance));
    }
  });

  /**
   * Atomically credits a verified & eligible commission item using unique txId.
   * Never pass simulated display/feed items here.
   */
  window.creditVerifiedCommissionFree = async function creditVerifiedCommissionFree(params) {
    const uid = String((params && params.uid) || "").trim();
    const txId = String((params && params.txId) || "").trim();
    const amount = toAmount(params && params.amount);
    const isSimulated = Boolean(params && params.simulated);
    const isVerified = Boolean(
      params && (params.verified === true || params.status === "VERIFIED" || params.status === "COMPLETED" || params.status === "APPROVED")
    );

    if (isSimulated || !isVerified) {
      return { credited: false, reason: "NOT_VERIFIED_OR_SIMULATED", txId };
    }
    if (!uid || !txId || amount <= 0) {
      throw new Error("Invalid verified commission payload");
    }

    const db = firebase.database();
    const guardRef = db.ref("commissionCredits/" + uid + "/" + txId);

    const guardRes = await guardRef.transaction((current) => {
      if (current !== null) return; // Already credited -> prevent duplicate
      return {
        txId: txId,
        amount: amount,
        status: "CREDITED",
        creditedAt: Date.now()
      };
    });

    if (!guardRes.committed) {
      return { credited: false, reason: "DUPLICATE_TX_ID", txId };
    }

    await db.ref("users/" + uid + "/withdrawalBalance").transaction((bal) => {
      return toAmount(toAmount(bal) + amount);
    });

    return { credited: true, txId: txId, amount: amount };
  };

  /**
   * Recovers previously earned, verified, and uncredited commission records
   * from verifiedCommissions/{uid} without touching simulated items.
   */
  window.recoverUncreditedCommissionFree = async function recoverUncreditedCommissionFree(uid) {
    const cleanUid = String(uid || "").trim();
    if (!cleanUid || typeof firebase === "undefined" || !firebase.database) {
      throw new Error("Missing uid or Firebase Database");
    }

    const snap = await firebase.database().ref("verifiedCommissions/" + cleanUid).once("value");
    const records = snap.val() || {};

    let recoveredCount = 0;
    let recoveredTotal = 0;

    for (const [key, item] of Object.entries(records)) {
      if (!item || item.simulated === true) continue;
      const verified =
        item.verified === true ||
        item.status === "VERIFIED" ||
        item.status === "COMPLETED" ||
        item.status === "APPROVED";
      if (!verified) continue;

      const txId = String(item.txId || key).trim();
      const amount = toAmount(item.amount);
      const res = await window.creditVerifiedCommissionFree({
        uid: cleanUid,
        txId: txId,
        amount: amount,
        verified: true,
        simulated: false
      });

      if (res.credited) {
        recoveredCount += 1;
        recoveredTotal = toAmount(recoveredTotal + amount);
      }
    }

    return { uid: cleanUid, recoveredCount, recoveredTotal };
  };

  /**
   * Deducts withdrawal amount atomically from withdrawalBalance on request.
   */
  window.deductWithdrawalBalanceFree = async function deductWithdrawalBalanceFree(uid, amount) {
    const cleanUid = String(uid || "").trim();
    const dedAmount = toAmount(amount);
    if (!cleanUid || dedAmount <= 0) {
      throw new Error("Invalid withdrawal deduction parameters");
    }

    const balRef = firebase.database().ref("users/" + cleanUid + "/withdrawalBalance");
    const res = await balRef.transaction((current) => {
      const avail = toAmount(current);
      if (avail < dedAmount) return; // Insufficient balance -> abort
      return toAmount(avail - dedAmount);
    });

    if (!res.committed) {
      throw new Error("Insufficient withdrawal balance");
    }

    return {
      deducted: dedAmount,
      newBalance: toAmount(res.snapshot.val())
    };
  };
})();
