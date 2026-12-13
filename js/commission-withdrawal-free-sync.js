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

  function syncWithdrawalUI(val) {
    const bal = toAmt(val);
    window.lockedWithdrawalBalance = bal;
    const text = fmtINR(bal);

    [
      "withdrawalBalance",
      "bankWithdrawalBalance",
      "upiWithdrawalBalance",
      "cryptoWithdrawalBalance",
      "withdrawalAvailableBalance"
    ].forEach((id) => {
      const el = document.getElementById(id);
      if (el) el.textContent = text;
    });

    document.querySelectorAll("[data-withdrawal-balance-display]").forEach((el) => {
      el.textContent = text;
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
    const cb = (snap) => syncWithdrawalUI(snap.val());
    window.__wdSyncRef = ref;
    window.__wdSyncCb = cb;
    ref.on("value", cb);
  };
})();
