import { useEffect, useState } from 'react';
import QRCode from 'qrcode';

/* Rendered locally so the QR always appears, even when the gateway's own
   qrcode.php is unreachable, and so the address never leaves the page. */
export function PaymentQr({ value, size = 186 }: { value: string; size?: number }) {
  const [src, setSrc] = useState<string | null>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let cancelled = false;
    setSrc(null);
    setFailed(false);
    QRCode.toDataURL(value, {
      errorCorrectionLevel: 'M',
      margin: 1,
      width: size * 2,
      color: { dark: '#000000', light: '#ffffff' },
    })
      .then((url) => {
        if (!cancelled) setSrc(url);
      })
      .catch(() => {
        if (!cancelled) setFailed(true);
      });
    return () => {
      cancelled = true;
    };
  }, [value, size]);

  if (failed) {
    return (
      <p className="ck-qr-fallback" role="alert">
        QR unavailable — copy the address instead.
      </p>
    );
  }
  if (!src) return <div className="ck-qr-skel" aria-hidden="true" />;
  return <img src={src} width={size} height={size} alt="Payment address QR code" />;
}
