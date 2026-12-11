(() => {
  'use strict';
  if (window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  document.addEventListener('pointerdown', (e) => {
    if (e.button !== 0) return;
    const el = e.target.closest('button, a, .btn, .quick-card, .profile-action, .plan-card, .metric, [role="button"]');
    if (!el) return;
    const wave = document.createElement('span');
    wave.className = 'vip-touch-wave';
    wave.setAttribute('aria-hidden', 'true');
    wave.style.left = e.clientX + 'px';
    wave.style.top = e.clientY + 'px';
    document.body.appendChild(wave);
    setTimeout(() => wave.remove(), 640);
  }, { passive: true });
})();
