import React from 'react';
import { Link } from 'react-router-dom';
import { Github, ShieldCheck, ArrowUpRight } from 'lucide-react';
import SquidLogo from '@/components/ui/SquidLogo';

/* ════════════════════════════════════════════════════════════════
   SHARED FOOTER — sapphire system. Same routes and labels as before;
   the GitHub mark now points at the real repository.
   ════════════════════════════════════════════════════════════════ */

const REPO = 'https://github.com/Lamgerr/SquidCloud';

const C = {
  canvas: '#05070f',
  hair: 'rgba(255,255,255,0.09)',
  paper: '#eef1fb',
  dim: '#98a2c0',
  faint: '#6b7597',
  sapphire: '#8fa7ff',
  cyan: '#38d9f0',
};

const DISPLAY = { fontFamily: 'Manrope, system-ui, sans-serif' };
const MONO = { fontFamily: "ui-monospace, 'SF Mono', Menlo, Consolas, monospace" };

const footerLinks: { title: string; items: { label: string; href: string }[] }[] = [
  {
    title: 'Product',
    items: [
      { label: 'Dashboard', href: '/dashboard' },
      { label: 'Storage', href: '/storage' },
      { label: 'Extensions', href: '/extensions' },
      { label: 'Pricing', href: '/pricing' },
    ],
  },
  {
    title: 'Developers',
    items: [
      { label: 'Documentation', href: '/help/docs' },
      { label: 'Developer API', href: '/developer-api' },
      { label: 'CLI (squidcloudctl)', href: '/cli' },
      { label: 'Webhooks', href: '/webhooks' },
    ],
  },
  {
    title: 'Company',
    items: [
      { label: 'Support', href: '/support' },
      { label: 'Terms of Service', href: '/terms' },
      { label: 'Privacy Policy', href: '/privacy' },
      { label: 'API Status', href: '/cc/api/status' },
    ],
  },
];

export default function Footer() {
  return (
    <footer
      className="relative overflow-hidden border-t"
      style={{ borderColor: C.hair, background: C.canvas, color: C.paper }}
    >
      <style>{`
        .sqf-glow { position:absolute; inset:auto -20% -70% -20%; height:420px; pointer-events:none;
          background: radial-gradient(closest-side, rgba(79,107,255,.28), transparent 72%); filter: blur(4px); }
        .sqf-pulse { animation: sqf-pulse 2.4s ease-in-out infinite; }
        @keyframes sqf-pulse { 0%,100% { opacity:1; } 50% { opacity:.3; } }
        .sqf-link { color:${C.dim}; transition: color .18s ease, transform .18s ease; display:inline-block; }
        .sqf-link:hover { color:${C.paper}; transform: translateX(2px); }
        .sqf-chip { display:inline-flex; align-items:center; gap:8px; height:34px; padding:0 14px; border-radius:99px;
          border:1px solid ${C.hair}; color:${C.dim}; font-size:12.5px; font-weight:600;
          transition: color .18s ease, border-color .18s ease, background .18s ease; }
        .sqf-chip:hover { color:${C.paper}; border-color: rgba(143,167,255,.45); background: rgba(79,107,255,.12); }
        .sqf-wrap { width:100%; max-width:1180px; margin-inline:auto; padding:56px 24px; }
        .sqf-chips { display:flex; flex-wrap:wrap; align-items:center; gap:8px; }
        .sqf-bottom { display:flex; flex-direction:column; align-items:flex-start; gap:14px;
          margin-top:44px; padding-top:22px; border-top:1px solid ${C.hair}; }
        .sqf-bottom-row { display:flex; align-items:center; gap:22px; font-size:13px; }
        @media (min-width: 768px) {
          .sqf-bottom { flex-direction:row; align-items:center; justify-content:space-between; }
        }
      `}</style>
      <span className="sqf-glow" aria-hidden="true" />

      <div className="relative sqf-wrap">
        <div className="grid gap-10 md:grid-cols-[1.5fr_repeat(3,1fr)]">
          <div className="flex flex-col gap-5">
            <Link to="/" className="flex items-center gap-3" aria-label="SquidCloud home">
              <SquidLogo size={30} />
              <span className="text-[17px] font-bold tracking-[-0.02em]" style={DISPLAY}>SquidCloud</span>
            </Link>
            <p className="max-w-[290px] text-[13.5px] leading-relaxed" style={{ color: C.dim }}>
              Cloud storage that can't read your files. Encrypted on your device, before anything uploads.
            </p>
            <p className="flex items-center gap-2 text-[10px] uppercase tracking-[0.2em]" style={{ ...MONO, color: C.faint }}>
              <span className="sqf-pulse inline-block h-1.5 w-1.5 rounded-full" style={{ background: C.cyan }} />
              Zero-knowledge · server keys: none
            </p>
            <div className="sqf-chips">
              <a href={REPO} target="_blank" rel="noreferrer noopener" className="sqf-chip">
                <Github size={15} /> Source
              </a>
              <Link to="/help/docs" className="sqf-chip">
                <ShieldCheck size={15} /> Security model
              </Link>
            </div>
          </div>

          {footerLinks.map((group) => (
            <div key={group.title} className="flex flex-col gap-4">
              <h4 className="text-[10px] uppercase tracking-[0.24em]" style={{ ...MONO, color: C.faint }}>
                {group.title}
              </h4>
              <ul className="flex flex-col gap-2.5">
                {group.items.map((item) => (
                  <li key={item.href}>
                    <Link to={item.href} className="sqf-link text-[13.5px]">{item.label}</Link>
                  </li>
                ))}
              </ul>
            </div>
          ))}
        </div>

        <div className="sqf-bottom">
          <p className="text-[10px] uppercase tracking-[0.24em]" style={{ ...MONO, color: C.faint }}>
            © {new Date().getFullYear()} SquidCloud · secure · unlimited · yours
          </p>
          <div className="sqf-bottom-row">
            <Link to="/terms" className="sqf-link">Terms</Link>
            <Link to="/privacy" className="sqf-link">Privacy</Link>
            <a href={REPO} target="_blank" rel="noreferrer noopener" className="inline-flex items-center gap-1.5" style={{ color: C.sapphire }}>
              GitHub <ArrowUpRight size={13} />
            </a>
          </div>
        </div>
      </div>
    </footer>
  );
}
