import { t } from './i18n';

/** A dedicated top-edge drag target preserves article text selection and normal scrolling. */
export function mountPullRefresh(container: HTMLElement, allowed: () => boolean, refresh: () => Promise<void>): void {
  const pane = container.querySelector<HTMLElement>('.article-list-pane, .view-stream, .view-titles, .view-cards, .view-magazine') || container;
  const handle = document.createElement('button');
  handle.type = 'button'; handle.className = 'pull-refresh-handle';
  const idle = () => { handle.textContent = `↓ ${t('Pull down to refresh')}`; handle.style.paddingBlock = ''; };
  idle(); pane.prepend(handle);
  let startX = 0, startY = 0, pointer: number | null = null, distance = 0, moved = false, busy = false, suppressClick = false;
  const run = async () => {
    if (busy || !allowed()) return;
    busy = true; handle.textContent = t('Refreshing…'); handle.setAttribute('aria-busy', 'true');
    try { await refresh(); }
    finally { busy = false; handle.removeAttribute('aria-busy'); idle(); }
  };
  handle.addEventListener('pointerdown', e => {
    suppressClick = false;
    if (pointer !== null) { pointer = null; suppressClick = true; idle(); return; }
    if (!e.isPrimary || e.button !== 0 || pane.scrollTop > 0 || busy || !allowed()) return;
    startX = e.clientX; startY = e.clientY; distance = 0; moved = false; pointer = e.pointerId;
    handle.setPointerCapture(e.pointerId);
  });
  handle.addEventListener('pointermove', e => {
    if (e.pointerId !== pointer) return;
    const dx = Math.abs(e.clientX - startX), dy = e.clientY - startY;
    if (Math.abs(dy) > 8 || dx > 8) moved = true;
    if (dy < -8 || (dx > 8 && dx > Math.abs(dy))) { pointer = null; suppressClick = true; idle(); return; }
    distance = Math.max(0, dy);
    handle.textContent = distance >= 96 ? t('Release to refresh') : `↓ ${t('Pull down to refresh')}`;
    handle.style.paddingBlock = `${Math.min(24, distance / 4)}px`;
  });
  handle.addEventListener('pointerup', e => {
    if (pointer !== e.pointerId) return;
    pointer = null;
    const ready = distance >= 96 && e.clientY - startY >= 96 && pane.scrollTop === 0;
    // A short drag cancels; a tap or keyboard click remains an accessible refresh action.
    if (moved) suppressClick = true;
    idle(); if (ready) void run();
  });
  const cancel = () => { pointer = null; suppressClick = true; idle(); };
  handle.addEventListener('pointercancel', cancel);
  handle.addEventListener('lostpointercapture', () => { if (pointer !== null) cancel(); });
  handle.addEventListener('click', e => {
    if (e.detail > 0 && suppressClick) { e.preventDefault(); return; }
    void run();
  });
}
