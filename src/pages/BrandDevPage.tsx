import { useEffect } from 'react';
import { Link, useParams, useSearchParams } from 'react-router-dom';

import { LANDING_CSS, PixelMark } from '@/pages/Index';

/* Export surface for the navbar branding: /dev/brand/<mark|word|lockup>.
   Renders nothing but the mark, the wordmark, or both, on a transparent page
   so a screenshot can be cropped straight to the artwork. Sizes are navbar
   values multiplied by `scale`, which keeps exports in the same proportion as
   the header lockup (26px mark, 11px gap, 17px word). */

const INKS: Record<string, string> = {
  white: '#FFFFFF',
  dark: '#0B0B0B',
  brand: '#FF571A',
};

const CSS = `
html,body,#root{background:transparent!important}
/* The app shell wraps every route in opaque surfaces; flatten all of them so
   the only thing a screenshot can see is the artwork. */
html,body,#root,#root>*,body *{background:transparent!important;background-image:none!important;
  box-shadow:none!important;outline:none!important}
body{margin:0}
#brand-shot{display:inline-block;line-height:0;background:transparent;font-size:0;padding:14px}
.bd-export{--ink:#fff;display:inline-block;padding:0;background:transparent;
  font-family:'Geist Sans',-apple-system,BlinkMacSystemFont,'Segoe UI',sans-serif;
  -webkit-font-smoothing:antialiased;color:var(--ink)}
.bd-export .brand{display:flex;align-items:center;font-weight:600;letter-spacing:-.01em;line-height:1;color:inherit}
.bd-export .brand b{font-weight:600}
.bd-menu{font-family:'Geist Mono',monospace;font-size:13px;color:#8b8b8b;padding:48px;display:flex;flex-direction:column;gap:10px}
.bd-menu a{color:#fff;text-decoration:none}
.bd-menu a:hover{color:#FF571A}
`;

const Num = (raw: string | null, fallback: number) => {
  const value = Number(raw);
  return Number.isFinite(value) && value > 0 ? value : fallback;
};

export default function BrandDevPage() {
  const { kind } = useParams();
  const [params] = useSearchParams();
  const scale = Num(params.get('scale'), 12);
  const ink = INKS[params.get('ink') || 'white'] || INKS.white;
  const markPx = params.get('size') ? Num(params.get('size'), 26 * scale) : 26 * scale;

  useEffect(() => {
    document.title = 'SquidCloud branding export';
    // The app shell paints an opaque background through !important rules, so
    // the export page has to fight back with the same weight.
    for (const el of [document.documentElement, document.body]) {
      el.style.setProperty('background', 'transparent', 'important');
      el.style.setProperty('background-color', 'transparent', 'important');
    }
    const root = document.getElementById('root');
    if (root) {
      root.style.setProperty('background', 'transparent', 'important');
      root.style.setProperty('background-color', 'transparent', 'important');
    }
    const meta = document.createElement('meta');
    meta.name = 'robots';
    meta.content = 'noindex, nofollow';
    document.head.appendChild(meta);
  }, []);

  let shot: JSX.Element | null = null;

  if (kind === 'mark') {
    shot = (
      <span className="bd-export" style={{ lineHeight: 0, color: ink }}>
        <PixelMark size={markPx} color={ink} />
      </span>
    );
  } else if (kind === 'word') {
    shot = (
      <span className="bd-export" style={{ fontSize: `${17 * scale}px`, lineHeight: 1.25, color: ink }}>
        <b className="brand" style={{ display: 'inline-block' }}>
          SquidCloud
        </b>
      </span>
    );
  } else if (kind === 'lockup') {
    shot = (
      <span className="bd-export" style={{ fontSize: `${17 * scale}px`, lineHeight: 1.25, color: ink }}>
        <span className="brand" style={{ gap: `${11 * scale}px` }}>
          <PixelMark size={markPx} color={ink} />
          <b>SquidCloud</b>
        </span>
      </span>
    );
  }

  if (!shot) {
    const variants = ['mark', 'word', 'lockup'];
    return (
      <div style={{ background: 'transparent' }}>
        <style>{CSS}</style>
        <nav className="bd-menu">
          {variants.map((variant) => (
            <Link key={variant} to={`/dev/brand/${variant}`}>
              /dev/brand/{variant}
            </Link>
          ))}
        </nav>
      </div>
    );
  }

  return (
    <div style={{ background: 'transparent', margin: 0 }}>
      <style>{LANDING_CSS}</style>
      <style>{CSS}</style>
      <div id="brand-shot" data-brand-shot>
        {shot}
      </div>
    </div>
  );
}
