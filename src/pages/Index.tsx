import { useEffect, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { AnimatePresence, motion, useReducedMotion } from 'framer-motion';
import { useAuth } from '@/contexts/AuthContext';
import SquidLogo from '@/components/ui/SquidLogo';
import Footer from '@/components/custom/Footer';

const CSS = `
@import url('https://fonts.googleapis.com/css2?family=Bricolage+Grotesque:opsz,wght@12..96,600;12..96,800&family=Geist:wght@400;500&family=Geist+Mono&display=swap');
html{scroll-behavior:smooth}
.hx{--d:'Bricolage Grotesque',system-ui,sans-serif;--line:rgba(160,190,255,.14);--mute:#98a3bd;background:#03050b;color:#f5f7ff;font:400 16px/1.6 Geist,system-ui,sans-serif;overflow:clip;-webkit-font-smoothing:antialiased}
.hx *{box-sizing:border-box;margin:0;padding:0}
.hx a{color:inherit;text-decoration:none}
.hx button{font:inherit;color:inherit;background:none;border:0;cursor:pointer}
.hx :focus-visible{outline:2px solid #7cc4ff;outline-offset:3px}
.hx h1,.hx h2,.hx h3{font-family:var(--d);font-weight:800;letter-spacing:-.035em;line-height:1;text-wrap:balance}
.hx h2{font-size:clamp(2.2rem,5vw,4rem);text-align:center;margin-bottom:56px}
.hx section{position:relative;max-width:1240px;margin:0 auto;padding:80px 20px;scroll-margin-top:60px}
.hx .hnav{position:fixed;z-index:20;top:14px;left:50%;translate:-50% 0;width:min(1000px,calc(100% - 24px));display:flex;align-items:center;justify-content:space-between;gap:12px;padding:8px 8px 8px 18px;border:1px solid var(--line);border-radius:99px;background:rgba(8,12,24,.7);backdrop-filter:blur(18px)}
.hx .brand,.hx .hnav div{display:flex;align-items:center;gap:10px;font-weight:500;white-space:nowrap}
.hx .links{display:flex;gap:28px;font-size:14px;color:var(--mute)}
.hx .btn{display:inline-flex;justify-content:center;align-items:center;padding:14px 26px;border-radius:99px;font-weight:500;font-size:15px;line-height:1.2;border:1px solid var(--line);background:rgba(255,255,255,.04);transition:transform .2s,box-shadow .2s}
.hx .btn:hover{transform:translateY(-2px)}
.hx .btn.w{background:#fff;color:#03050b;border-color:#fff;box-shadow:0 0 40px rgba(120,180,255,.35)}
.hx .btn.s{padding:9px 18px;font-size:14px}
.hx section.hero{max-width:none;padding:150px 20px 0;text-align:center;overflow:hidden}
.hx .hero canvas{position:absolute;inset:0;width:100%;height:760px;pointer-events:none}
.hx .hero h1{position:relative;font-size:clamp(2.4rem,8.4vw,7.2rem);line-height:.95}
.hx .hero h1 span{display:block;padding-bottom:.08em;background:linear-gradient(100deg,#fff,#8fd0ff 30%,#3d7bff 55%,#ff9a6b 80%,#fff);background-size:250% 100%;-webkit-background-clip:text;background-clip:text;color:transparent;animation:sheen 9s ease-in-out infinite alternate}
@keyframes sheen{to{background-position:100% 0}}
.hx .lead{position:relative;max-width:620px;margin:26px auto 0;font-size:18px;color:var(--mute)}
.hx .ctas{position:relative;display:flex;flex-wrap:wrap;justify-content:center;gap:12px;margin-top:34px}
.hx .fine{position:relative;margin-top:16px;font-size:13px;color:var(--mute)}
.hx .tag{position:absolute;display:none;padding:7px 14px;border:1px solid var(--line);border-radius:99px;background:#0b1224;font:13px 'Geist Mono',monospace;animation:bob 5s ease-in-out infinite alternate}
.hx .tag:after{content:'';position:absolute;left:50%;top:100%;height:38px;border-left:1px dashed #5b8cff}
@keyframes bob{to{transform:translateY(-10px)}}
@media(min-width:1100px){.hx .tag{display:block}.hx section.hero{padding-top:210px}}
.hx .deep{position:relative;margin-top:70px;padding:0 20px 90px}
.hx .deep:before{content:'';position:absolute;left:50%;top:230px;width:220vw;height:220vw;translate:-50% 0;border-radius:50%;background:#03050b;box-shadow:0 -2px 3px #cfe8ff,0 -18px 50px #3d8bff,0 -60px 160px rgba(35,85,255,.6)}
.hx .dock{position:relative;display:inline-flex;gap:8px;padding:10px;border:1px solid var(--line);border-radius:26px;background:rgba(16,24,48,.75);backdrop-filter:blur(20px);box-shadow:inset 0 1px rgba(255,255,255,.14),0 24px 60px #0008}
.hx .dock button{width:74px;display:grid;justify-items:center;gap:6px;font-size:12px;color:var(--mute)}
.hx .dock i{display:grid;place-items:center;width:54px;height:54px;border-radius:16px;background:linear-gradient(160deg,var(--c),#0b1020 130%);box-shadow:inset 0 1px rgba(255,255,255,.4);transition:transform .35s cubic-bezier(.3,1.6,.5,1),box-shadow .3s;color:#fff}
.hx .dock button[aria-pressed=true]{color:#fff}
.hx .dock button[aria-pressed=true] i{transform:translateY(-16px) scale(1.18);box-shadow:inset 0 1px rgba(255,255,255,.5),0 0 34px var(--c)}
.hx .say{position:relative;min-height:56px;max-width:600px;margin:18px auto 22px;font-size:17px}
.hx .stage{position:relative;max-width:940px;margin:0 auto}
.hx .stage:before,.hx .stage:after{content:'';position:absolute;top:34px;bottom:34px;width:200px;border:1px solid var(--line);border-radius:18px;background:#080d1c;opacity:.6}
.hx .stage:before{left:-120px}.hx .stage:after{right:-120px}
.hx .win{position:relative;z-index:1;text-align:left;border:1px solid var(--line);border-radius:18px;background:#090f20;overflow:hidden;box-shadow:0 40px 100px #000c}
.hx .bar{display:flex;align-items:center;gap:7px;padding:14px 18px;border-bottom:1px solid var(--line);font-size:13px;color:var(--mute)}
.hx .bar i{width:10px;height:10px;border-radius:9px;background:#2a3555}
.hx .bar b{margin-left:12px;font-weight:400}
.hx .rows{min-height:300px;padding:12px}
.hx .row{display:grid;grid-template-columns:1fr auto 96px;gap:16px;align-items:center;padding:19px 14px;border-bottom:1px solid var(--line);font-size:14px}
.hx .row span{color:var(--mute);min-width:0;overflow-wrap:anywhere}
.hx .row em{justify-self:end;font-style:normal;font-size:12px;padding:3px 10px;border-radius:99px;background:#14244a;color:#9fd0ff}
.hx .bento{display:grid;grid-template-columns:repeat(4,1fr);gap:14px}
.hx .cell{display:flex;flex-direction:column;justify-content:space-between;gap:28px;min-height:270px;padding:26px;border:1px solid var(--line);border-radius:26px;background:radial-gradient(120% 90% at 50% 0,#111c3d,#070b17 70%);transition:border-color .3s,transform .3s}
.hx .cell:hover{border-color:#5b8cff;transform:translateY(-4px)}
.hx .cell.big{grid-column:span 2}
.hx .cell h3{font-size:1.5rem;margin-bottom:8px}
.hx .cell p{font-size:14px;color:var(--mute)}
.hx .vis{font:13px/1.9 'Geist Mono',monospace;color:#9fd0ff;white-space:pre-wrap}
.hx .huge{font:800 4.6rem/1 var(--d);color:#fff;display:inline-flex;align-items:baseline;gap:8px}
.hx .huge-plus{color:#5b8cff}
.hx .huge small{font:400 13px 'Geist Mono',monospace;letter-spacing:.06em;text-transform:uppercase;color:var(--mute)}
.hx .vis-roles{display:grid;gap:6px}
.hx .vis-roles>div{display:flex;align-items:center;gap:10px;padding:8px 12px;border:1px solid #ffffff14;border-radius:10px;background:#ffffff08;font-size:13px}
.hx .vis-roles b{min-width:56px;font:500 12px 'Geist Mono',monospace;letter-spacing:.06em;text-transform:uppercase;color:#cfe0ff}
.hx .vis-roles span{color:var(--mute)}
.hx .vis-req{display:grid;justify-items:center;gap:6px}
.hx .vis-req-in{display:flex;gap:6px}
.hx .vis-file{display:grid;place-items:center;width:44px;height:34px;border:1px solid #ffffff1f;border-radius:8px;background:#0d1730;font:500 10px 'Geist Mono',monospace;color:#9fd0ff;letter-spacing:.08em}
.hx .vis-arrow{color:#3d7bff}
.hx .vis-folder{display:inline-flex;align-items:center;gap:7px;padding:7px 12px;border:1px solid #ffffff1f;border-radius:9px;background:#12203f;font-size:12px;color:#dce9ff}
.hx .vis-reader{position:relative;display:grid;justify-items:center}
.hx .vis-page{width:100%;padding:14px;border:1px solid #ffffff14;border-radius:12px;background:#ffffff08}
.hx .vis-page i{display:block;height:6px;margin-bottom:7px;border-radius:3px;background:#ffffff1c}
.hx .vis-play{position:absolute;top:50%;left:50%;translate:-50% -50%;display:grid;place-items:center;width:44px;height:44px;border-radius:50%;background:#fff;color:#03050b;box-shadow:0 10px 30px #000a}
.hx .vis-auto{display:grid;gap:8px;list-style:none}
.hx .vis-auto li{display:flex;align-items:center;gap:9px;font-size:13px;color:#c9d8f5}
.hx .vis-auto svg{color:#7cb0ff;flex:none}
.hx .vis-code{width:100%;border:1px solid #ffffff14;border-radius:12px;background:#070d1c;overflow:hidden}
.hx .vis-code-bar{display:flex;align-items:center;justify-content:space-between;padding:7px 11px;border-bottom:1px solid #ffffff14;font:500 11px 'Geist Mono',monospace;color:#8fa4c9}
.hx .vis-code-bar em{display:inline-flex;align-items:center;gap:5px;font-style:normal;color:#6fdc9b;font-size:10px;letter-spacing:.08em;text-transform:uppercase}
.hx .vis-code-bar em i{width:5px;height:5px;border-radius:50%;background:#6fdc9b}
.hx .vis-code pre{margin:0;padding:11px;font:12px/1.7 'Geist Mono',monospace;color:#8fa4c9;overflow:auto}
.hx .vis-code pre span{color:#ffd48a}
.hx .ember{display:grid;grid-template-columns:1.2fr 1fr;gap:40px;align-items:end;min-height:560px;padding:48px;border-radius:32px;background:radial-gradient(90% 100% at 15% 100%,#ff9a3d,#c4421b 32%,#4a1008 65%,#160403)}
.hx .ember h2{text-align:left;margin:0 0 20px;font-size:clamp(2.4rem,5.4vw,4.6rem)}
.hx .glass{padding:22px;margin-top:14px;border:1px solid #ffffff2e;border-radius:20px;background:#ffffff14;backdrop-filter:blur(14px)}
.hx .glass code{display:block;margin-top:8px;font:14px/1.8 'Geist Mono',monospace;overflow-wrap:anywhere}
.hx .seg{display:flex;width:max-content;max-width:100%;margin:-28px auto 36px;padding:4px;border:1px solid var(--line);border-radius:99px}
.hx .seg button{padding:8px 18px;border-radius:99px;font-size:14px;text-transform:capitalize}
.hx .seg button[aria-pressed=true]{background:#fff;color:#03050b}
.hx .plans{display:grid;grid-template-columns:repeat(3,1fr);gap:14px}
.hx .plan{display:flex;flex-direction:column;gap:18px;padding:30px;border:1px solid var(--line);border-radius:26px;background:#080d1b}
.hx .plan.top{border-color:#5b8cff;background:linear-gradient(#14255a,#080d1b 70%);box-shadow:0 0 70px #2a5cff40}
.hx .plan .huge small{font:400 14px Geist,sans-serif;color:var(--mute)}
.hx .plan ul{list-style:none;font-size:14px}
.hx .plan li{padding:10px 0;border-top:1px solid var(--line)}
.hx .plan .btn{margin-top:auto}
.hx button.btn{border:1px solid var(--line);background:#ffffff0a}
.hx button.btn.w{background:#fff;color:#03050b}
.hx button.btn:disabled{opacity:.5;cursor:default}
.hx details{max-width:760px;margin:0 auto;border-bottom:1px solid var(--line)}
.hx summary{cursor:pointer;padding:22px 0;font-size:18px}
.hx details p{padding-bottom:22px;color:var(--mute)}
.hx section.end{max-width:none;text-align:center;padding:140px 20px;background:radial-gradient(70% 90% at 50% 115%,#3d8bff,#112a75 35%,transparent 70%)}
.hx .end h2{font-size:clamp(3rem,10vw,8rem)}
@media(max-width:900px){.hx .links{display:none}.hx .bento{grid-template-columns:1fr 1fr}.hx .plans,.hx .ember{grid-template-columns:1fr}.hx .ember{padding:28px}.hx .stage:before,.hx .stage:after{display:none}}
@media(max-width:560px){.hx .bento{grid-template-columns:1fr}.hx .cell.big{grid-column:auto}.hx .deep{padding-inline:0}.hx .dock{gap:0;padding:8px 4px}.hx .dock button{width:62px}.hx .dock i{width:44px;height:44px}.hx .row{grid-template-columns:1fr auto;gap:8px}.hx .row span{display:none}.hx .hero canvas{opacity:.35}.hx .ctas .btn{width:100%}.hx .hnav{padding-left:14px}}
@media(max-width:360px){.hx .brand b{display:none}.hx .hero h1{font-size:2rem}.hx .dock button{width:54px;font-size:11px}.hx .dock i{width:42px;height:42px}}
@media(prefers-reduced-motion:reduce){html{scroll-behavior:auto}.hx *{animation:none!important;transition:none!important}}
`;

/* Tentacles of light hanging down both sides of the hero. */
function Tentacles({ still }: { still: boolean }) {
  const ref = useRef<HTMLCanvasElement>(null);
  useEffect(() => {
    const c = ref.current;
    const g = c?.getContext('2d');
    if (!c || !g) return;
    let raf = 0;
    const draw = (t: number) => {
      const w = c.clientWidth, h = c.clientHeight, d = Math.min(window.devicePixelRatio, 2);
      if (c.width !== Math.round(w * d)) { c.width = Math.round(w * d); c.height = Math.round(h * d); }
      g.setTransform(d, 0, 0, d, 0, 0);
      g.clearRect(0, 0, w, h);
      for (let k = 0; k < 10; k++) {
        const left = k < 5, n = k % 5;
        const x0 = w * (left ? 0.01 + n * 0.045 : 0.99 - n * 0.045);
        const len = h * (0.45 + ((k * 37) % 45) / 100);
        for (let j = 0; j < 60; j++) {
          const p = j / 59;
          const x = x0 + Math.sin(p * 7 - t / 900 + k) * 34 * p + (left ? 1 : -1) * p * p * 50;
          g.fillStyle = `hsla(${205 + p * 30},100%,70%,${0.7 - p * 0.55})`;
          g.beginPath();
          g.arc(x, p * len, 3.4 * (1 - p) + 0.7, 0, 7);
          g.fill();
        }
      }
      if (!still) raf = requestAnimationFrame(draw);
    };
    draw(0);
    return () => cancelAnimationFrame(raf);
  }, [still]);
  return <canvas ref={ref} aria-hidden="true" />;
}

type Tab = { id: string; label: string; c: string; icon: string; say: string; rows: [string, string, string][] };

const TABS: Tab[] = [
  { id: 'drive', label: 'Drive', c: '#3b82f6', icon: 'M3 7h7l2 2h9v10H3z', say: 'Open your encrypted files as a real drive on macOS, Windows or Linux.',
    rows: [['Designs', '24 files', 'Sealed'], ['passport-scan.pdf', '2.4 MB', 'Sealed'], ['launch-video.mp4', '840 MB', 'Sealed'], ['taxes-2026.xlsx', '96 KB', 'Sealed']] },
  { id: 'share', label: 'Share', c: '#ff6b3d', icon: 'M10 14l4-4M8 11l-3 3a4 4 0 005 5l3-3M16 13l3-3a4 4 0 00-5-5l-3 3', say: 'Send any file with a link. Add a password, an expiry date or burn-after-reading.',
    rows: [['Password', 'Required to open', 'On'], ['Expiry', 'In 24 hours', 'On'], ['Burn after reading', 'One view', 'On'], ['Activity', 'See when it’s opened', 'Tracked']] },
  { id: 'sites', label: 'Websites', c: '#14b8a6', icon: 'M12 3a9 9 0 100 18 9 9 0 000-18M3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18', say: 'Turn a folder into a public website on a SquidCloud subdomain.',
    rows: [['index.html', 'Home page', 'Live'], ['styles.css', 'Stylesheet', 'Live'], ['photos', '18 images', 'Live'], ['Visibility', 'Anyone with the address', 'Public']] },
  { id: 'cli', label: 'Terminal', c: '#64748b', icon: 'M5 7l5 5-5 5M13 18h6', say: 'Push, pull and automate everything with the command line and API.',
    rows: [['$ squid push ./data', '', 'Run'], ['Encrypting on this device', '', 'Done'], ['Uploading ciphertext', '', 'Done'], ['API access', 'Scoped keys', 'Ready']] },
  { id: 'vault', label: 'Vault', c: '#a855f7', icon: 'M6 11h12v10H6zM8 11V8a4 4 0 018 0v3', say: 'Store API keys and passwords, and hand them out as single-use links.',
    rows: [['STRIPE_KEY', '••••••••••', 'Sealed'], ['DATABASE_URL', '••••••••••', 'Sealed'], ['Wi-Fi password', '••••••••', 'Sealed'], ['Handover link', 'Works once', 'Ready']] },
];

function Showcase({ still }: { still: boolean }) {
  const [i, setI] = useState(0);
  const [auto, setAuto] = useState(true);
  useEffect(() => {
    if (still || !auto) return;
    const id = setInterval(() => setI((v) => (v + 1) % TABS.length), 4000);
    return () => clearInterval(id);
  }, [auto, still]);
  const t = TABS[i];
  return (
    <div className="deep" id="product">
      <div className="dock" role="group" aria-label="What SquidCloud does">
        {TABS.map((x, n) => (
          <button key={x.id} aria-pressed={n === i} onClick={() => { setI(n); setAuto(false); }}>
            <i style={{ ['--c' as string]: x.c }}>
              <svg width="26" height="26" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinejoin="round"><path d={x.icon} /></svg>
            </i>
            {x.label}
          </button>
        ))}
      </div>
      <p className="say">{t.say}</p>
      <div className="stage">
        <div className="win">
          <div className="bar"><i /><i /><i /><b>SquidCloud / {t.label}</b></div>
          <AnimatePresence mode="wait" initial={false}>
            <motion.div className="rows" key={t.id} initial={{ opacity: 0, y: 14 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: -10 }} transition={{ duration: 0.25 }}>
              {t.rows.map(([a, b, c]) => (
                <div className="row" key={a}>{a}<span>{b}</span><em>{c}</em></div>
              ))}
            </motion.div>
          </AnimatePresence>
        </div>
      </div>
    </div>
  );
}

function VisRoles() {
  return (
    <div className="vis-roles">
      {[['Admin', 'manages the space'], ['Editor', 'changes files'], ['Viewer', 'reads only']].map(([r, d]) => (
        <div key={r}><b>{r}</b><span>{d}</span></div>
      ))}
    </div>
  );
}

function VisRequests() {
  return (
    <div className="vis-req" aria-hidden="true">
      <div className="vis-req-in">
        <span className="vis-file">PDF</span>
        <span className="vis-file">ZIP</span>
        <span className="vis-file">JPG</span>
      </div>
      <svg className="vis-arrow" width="16" height="26" viewBox="0 0 16 26" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round">
        <path d="M8 1v20M3 16l5 5 5-5" />
      </svg>
      <div className="vis-req-in">
        <span className="vis-folder">
          <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinejoin="round"><path d="M3 7h7l2 2h9v10H3z" /></svg>
          Your storage
        </span>
      </div>
    </div>
  );
}

function VisReader() {
  return (
    <div className="vis-reader" aria-hidden="true">
      <div className="vis-page">
        <i /><i /><i /><i style={{ width: '62%' }} />
      </div>
      <span className="vis-play">
        <svg width="17" height="17" viewBox="0 0 24 24" fill="currentColor"><path d="M8 5.5v13l11-6.5z" /></svg>
      </span>
    </div>
  );
}

function VisAutomations() {
  return (
    <ul className="vis-auto" aria-hidden="true">
      {['on upload', 'on a schedule', 'in one click'].map((t) => (
        <li key={t}>
          <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="M13 2 4.5 13.5H11l-1 8.5 8.5-11.5H12z" /></svg>
          {t}
        </li>
      ))}
    </ul>
  );
}

function VisEditor() {
  return (
    <div className="vis-code" aria-hidden="true">
      <div className="vis-code-bar">
        <span>site/</span>
        <em><i />saved</em>
      </div>
      <pre>{'<html>\n  <body>\n    <h1>'}<span>{'Hello'}</span>{'</h1>\n  </body>\n</html>'}</pre>
    </div>
  );
}

const CELLS: { big?: boolean; t: string; d: string; v: React.ReactNode }[] = [
  { big: true, t: 'Workspaces', d: 'Shared folders for your team, with clear roles.', v: <VisRoles /> },
  { t: 'File requests', d: 'A public upload link that collects files from anyone.', v: <VisRequests /> },
  { t: 'Developer API', d: 'Scoped keys and webhooks.', v: <span className="huge">30<span className="huge-plus">+</span><small>endpoints</small></span> },
  { t: 'Reader and player', d: 'Annotate PDFs, read EPUBs and stream video.', v: <VisReader /> },
  { t: 'Automations', d: 'File pipelines that run for you.', v: <VisAutomations /> },
  { big: true, t: 'Code editor', d: 'Edit in the browser with your files beside it. Autosaved as you type.', v: <VisEditor /> },
];

/* Keep in step with the pricing page (squid-ui.tsx). */
const PLANS = [
  { id: 'free', name: 'Free', p: { weekly: '$0', monthly: '$0', annual: '$0' }, items: ['Unlimited storage', '1 GB max file size', '20 uploads a day', '2 uploads and downloads at once', '1,000 API tokens a day'] },
  { id: 'supporter', name: 'Supporter', p: { weekly: '$0.75', monthly: '$4', annual: '$32' }, items: ['12 GB max file size', '50 uploads a day', '10 uploads and downloads at once', 'Custom domains and priority queue', '10,000 API tokens a day'] },
  { id: 'supporter-plus', name: 'Supporter+', p: { weekly: '$1.89', monthly: '$10', annual: '$80' }, items: ['Unlimited file size and concurrency', '100 uploads a day', 'Unlimited API tokens', 'Published sites stay always active', 'Top priority and earliest access'] },
];
const PERIOD = { weekly: 'week', monthly: 'month', annual: 'year' };

function Pricing() {
  const { user, profile } = useAuth();
  const go = useNavigate();
  const [bill, setBill] = useState<keyof typeof PERIOD>('monthly');
  return (
    <section id="pricing">
      <h2>Free to keep. Pay for speed.</h2>
      <div className="seg" role="group" aria-label="Billing period">
        {(['weekly', 'monthly', 'annual'] as const).map((b) => (
          <button key={b} aria-pressed={b === bill} onClick={() => setBill(b)}>{b}</button>
        ))}
      </div>
      <div className="plans">
        {PLANS.map((p) => {
          const mine = !!user && ((profile?.tier as string) ?? 'free') === p.id;
          const free = p.id === 'free';
          return (
            <article className={`plan${p.id === 'supporter-plus' ? ' top' : ''}`} key={p.id}>
              <h3>{p.name}</h3>
              <div className="huge">{p.p[bill]} <small>{free ? 'forever' : `per ${PERIOD[bill]}`}</small></div>
              <ul>{p.items.map((x) => <li key={x}>{x}</li>)}</ul>
              <button className={`btn${free ? '' : ' w'}`} disabled={mine}
                onClick={() => go(free ? (user ? '/dashboard' : '/auth?tab=signup') : `/checkout?plan=${p.id}&billing=${bill}`)}>
                {mine ? 'Current plan' : free ? 'Start free' : `Choose ${p.name}`}
              </button>
            </article>
          );
        })}
      </div>
      <p className="fine" style={{ textAlign: 'center' }}>Annual billing gives you 4 months free. Crypto payments via MaxelPay. Cancel anytime.</p>
    </section>
  );
}

const FAQ = [
  ['What is SquidCloud?', 'An encrypted cloud drive that also shares files, hosts websites and works from your terminal.'],
  ['Can SquidCloud read my files?', 'No. Files are encrypted on your device and we never hold your key. Websites you publish are public by design.'],
  ['Is it really free?', 'Yes. Unlimited storage, with files up to 1 GB and 20 uploads a day. No card required.'],
  ['Can I recover deleted files?', 'Trash restores anything for 30 days, and files keep their old versions.'],
];

export default function Index() {
  const { user } = useAuth();
  const still = !!useReducedMotion();
  const to = user ? '/dashboard' : '/auth?tab=signup';
  const cta = user ? 'Open dashboard' : 'Create free account';
  return (
    <div className="hx">
      <style>{CSS}</style>
      <header className="hnav">
        <Link to="/" className="brand" aria-label="SquidCloud home"><SquidLogo size={22} mono /><b>SquidCloud</b></Link>
        <nav className="links"><a href="#product">Product</a><a href="#security">Security</a><a href="#pricing">Pricing</a><Link to="/help/docs">Docs</Link></nav>
        <div>
          {!user && <Link to="/auth" style={{ fontSize: 14 }}>Sign in</Link>}
          <Link to={to} className="btn w s">{user ? 'Dashboard' : 'Get started'}</Link>
        </div>
      </header>
      <main>
        <section className="hero">
          <Tentacles still={still} />
          <span className="tag" style={{ left: '19%', top: 112 }}>AES-256-GCM</span>
          <span className="tag" style={{ right: '19%', top: 104, animationDelay: '-2s' }}>Passkey sign-in</span>
          <motion.h1 initial={still ? false : { opacity: 0, y: 30 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: 0.9 }}>
            Your cloud drive.<span>Sealed to everyone else.</span>
          </motion.h1>
          <p className="lead">Store, share and publish your files. They’re encrypted on your device before they ever reach us.</p>
          <div className="ctas">
            <Link to={to} className="btn w">{cta}</Link>
            <a href="#product" className="btn">See what’s inside</a>
          </div>
          <p className="fine">Unlimited storage. No card, no trial.</p>
          <Showcase still={still} />
        </section>
        <section>
          <h2>Much more than storage.</h2>
          <div className="bento">
            {CELLS.map((c) => (
              <article className={`cell${c.big ? ' big' : ''}`} key={c.t}>
                <div><h3>{c.t}</h3><p>{c.d}</p></div>
                <div className="vis">{c.v}</div>
              </article>
            ))}
          </div>
          <p className="fine" style={{ textAlign: 'center' }}>Plus version history, 30-day trash, and web, Android and desktop apps.</p>
        </section>
        <section id="security">
          <div className="ember">
            <div>
              <h2>We can’t read your files.</h2>
              <p>Your key stays with you. What reaches our servers is ciphertext, so there is nothing for us to read or sell.</p>
            </div>
            <div>
              <div className="glass">On your device<code>passport-scan.pdf<br />Readable, key held here</code></div>
              <div className="glass">On our servers<code>a3f9 07c1 e5d2 9b46 1c8e f0a2 77bd 4e19<br />No key</code></div>
            </div>
          </div>
        </section>
        <Pricing />
        <section>
          <h2>Questions, answered.</h2>
          {FAQ.map(([q, a]) => <details key={q}><summary>{q}</summary><p>{a}</p></details>)}
        </section>
        <section className="end">
          <h2>Dive in.</h2>
          <Link to={to} className="btn w">{cta}</Link>
        </section>
      </main>
      <Footer />
    </div>
  );
}
