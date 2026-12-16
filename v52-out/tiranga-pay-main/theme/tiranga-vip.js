(() => {
  'use strict';
  if (window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  document.addEventListener('pointerdown', (e) => {
    if (e.button !== 0) return;
    const target = e.target.closest('button, a, .btn, .card, .tab, [role="button"]');
    if (!target) return;
    const wave = document.createElement('span');
    wave.className = 'rp-vip-ripple';
    wave.setAttribute('aria-hidden', 'true');
    wave.style.left = e.clientX + 'px';
    wave.style.top = e.clientY + 'px';
    document.body.appendChild(wave);
    setTimeout(() => wave.remove(), 620);
  }, { passive: true });
})();
