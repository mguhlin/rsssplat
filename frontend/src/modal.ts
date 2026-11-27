// Accessible modal lifecycle: traps Tab focus inside the dialog and restores focus on close.

const FOCUSABLE_SEL =
  'button:not([disabled]), [href], input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])';

export function mountAccessibleModal(
  backdrop: HTMLElement,
  initialFocusSelector?: string,
  onAfterClose?: () => void,
): () => void {
  const previousFocus = document.activeElement instanceof HTMLElement ? document.activeElement : null;
  let closed = false;

  const onKeyDown = (e: KeyboardEvent) => {
    if (e.key === 'Escape') {
      e.preventDefault();
      e.stopPropagation();
      close();
      return;
    }
    if (e.key !== 'Tab') return;
    const focusables = Array.from(backdrop.querySelectorAll<HTMLElement>(FOCUSABLE_SEL)).filter(
      (el) => el.offsetParent !== null,
    );
    if (focusables.length === 0) return;
    const first = focusables[0];
    const last = focusables[focusables.length - 1];
    if (e.shiftKey) {
      if (document.activeElement === first || !backdrop.contains(document.activeElement)) {
        e.preventDefault();
        last.focus();
      }
    } else if (document.activeElement === last || !backdrop.contains(document.activeElement)) {
      e.preventDefault();
      first.focus();
    }
  };

  const close = () => {
    if (closed) return;
    closed = true;
    backdrop.removeEventListener('keydown', onKeyDown, true);
    backdrop.remove();
    if (previousFocus && document.contains(previousFocus)) {
      previousFocus.focus();
    }
    onAfterClose?.();
  };

  backdrop.addEventListener('keydown', onKeyDown, true);
  document.body.appendChild(backdrop);

  const initial =
    (initialFocusSelector ? backdrop.querySelector<HTMLElement>(initialFocusSelector) : null) ||
    backdrop.querySelector<HTMLElement>(FOCUSABLE_SEL);
  initial?.focus();

  return close;
}
