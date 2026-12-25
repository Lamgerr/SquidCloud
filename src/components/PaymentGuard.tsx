import { useCallback, useEffect, useRef, useState, type ReactNode } from 'react';

/* Best-effort client-side shielding for live payment details. The browser
   cannot truly forbid screen recording, so this layers every lever it does
   expose: the display-capture API is refused, the markup is hidden the moment
   the tab loses focus or a capture shortcut is pressed, and the address cannot
   be selected, dragged or copied out without the explicit Copy button. */

const HIDE_MS = 1400;

function refuseDisplayCapture() {
  const media = navigator.mediaDevices as MediaDevices | undefined;
  if (!media || typeof media.getDisplayMedia !== 'function') return;
  media.getDisplayMedia = () =>
    Promise.reject(new DOMException('Screen capture is disabled on this page.', 'NotAllowedError'));
}

export function usePaymentShield(active: boolean) {
  const [hidden, setHidden] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);
  const timer = useRef<number | null>(null);

  const conceal = useCallback((message?: string) => {
    setHidden(true);
    if (message) setNotice(message);
    if (timer.current) window.clearTimeout(timer.current);
    timer.current = window.setTimeout(() => setHidden(false), HIDE_MS);
  }, []);

  useEffect(() => {
    if (!active) return;
    refuseDisplayCapture();

    const onVisibility = () => {
      if (document.visibilityState !== 'visible') conceal();
    };
    const onBlur = () => conceal();
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'PrintScreen') {
        conceal('Screen capture is blocked on this page.');
        return;
      }
      const printable = event.key.toLowerCase() === 'p' || event.key.toLowerCase() === 's';
      if (printable && (event.metaKey || event.ctrlKey)) {
        event.preventDefault();
        conceal('Printing and saving are disabled on this page.');
      }
    };
    const onBeforePrint = () => setHidden(true);
    const onAfterPrint = () => setHidden(false);

    document.addEventListener('visibilitychange', onVisibility);
    window.addEventListener('blur', onBlur);
    window.addEventListener('keydown', onKeyDown);
    window.addEventListener('beforeprint', onBeforePrint);
    window.addEventListener('afterprint', onAfterPrint);

    return () => {
      document.removeEventListener('visibilitychange', onVisibility);
      window.removeEventListener('blur', onBlur);
      window.removeEventListener('keydown', onKeyDown);
      window.removeEventListener('beforeprint', onBeforePrint);
      window.removeEventListener('afterprint', onAfterPrint);
      if (timer.current) window.clearTimeout(timer.current);
    };
  }, [active, conceal]);

  useEffect(() => {
    if (!notice) return;
    const id = window.setTimeout(() => setNotice(null), 2600);
    return () => window.clearTimeout(id);
  }, [notice]);

  return { hidden, notice, conceal, reveal: () => setHidden(false) };
}

interface PaymentGuardProps {
  active: boolean;
  children: ReactNode;
  hint?: string;
}

export function PaymentGuard({ active, children, hint }: PaymentGuardProps) {
  const { hidden, notice, reveal } = usePaymentShield(active);

  return (
    <div
      className="pg-shield"
      onContextMenu={(event) => event.preventDefault()}
      onCopy={(event) => event.preventDefault()}
      onCut={(event) => event.preventDefault()}
      onDragStart={(event) => event.preventDefault()}
    >
      {children}
      {hidden && (
        <button type="button" className="pg-veil" onClick={reveal} aria-label="Reveal payment details">
          <span>Payment details hidden</span>
          <small>{hint || 'Hidden while the window is unfocused. Click to show them again.'}</small>
        </button>
      )}
      {notice && <p className="pg-notice" role="status">{notice}</p>}
    </div>
  );
}
