/**
 * Single real-time listener for Withdrawal Balance across Bank, UPI, and Crypto tabs.
 * Prevents tab-switch resets or stale local overrides.
 */
(function () {
  const BALANCE_ELEMENT_IDS = [
    "withdrawalBalance",
    "bankWithdrawalBalance",
    "upiWithdrawalBalance",
    "cryptoWithdrawalBalance",
    "withdrawalAvailableBalance"
  ];

  function formatINR(val) {
    const num = Number(val || 0);
    return "₹" + num.toLocaleString("en-IN", {
      minimumFractionDigits: num % 1 === 0 ? 0 : 2,
      maximumFractionDigits: 2
    });
  }

  function applySyncedWithdrawalBalance(rawVal) {
    const bal = Number(rawVal || 0);
    window.syncedWithdrawalBalance = bal;

    const text = formatINR(bal);
    BALANCE_ELEMENT_IDS.forEach((id) => {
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

  window.startWithdrawalBalanceSync = function startWithdrawalBalanceSync(uid) {
    if (!uid || typeof firebase === "undefined" || !firebase.database) return;

    if (window.__withdrawalBalanceRef && window.__withdrawalBalanceCb) {
      window.__withdrawalBalanceRef.off("value", window.__withdrawalBalanceCb);
    }

    const ref = firebase.database().ref(`users/${uid}/withdrawalBalance`);
    const cb = (snap) => {
      applySyncedWithdrawalBalance(snap.val());
    };

    window.__withdrawalBalanceRef = ref;
    window.__withdrawalBalanceCb = cb;
    ref.on("value", cb);
  };

  // Re-apply synced balance whenever Bank / UPI / Crypto tabs are clicked
  document.addEventListener("click", (ev) => {
    const target = ev.target.closest("[data-withdrawal-tab], .withdrawal-tab, .tab-btn");
    if (!target) return;
    if (typeof window.syncedWithdrawalBalance === "number") {
      requestAnimationFrame(() => applySyncedWithdrawalBalance(window.syncedWithdrawalBalance));
    }
  });
})();
