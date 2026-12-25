import { Link } from 'react-router-dom';
import { motion, useReducedMotion } from 'framer-motion';
import { Github, ShieldCheck, Infinity as InfinityIcon, Code2, HardDrive, Share2, Globe, ArrowRight } from 'lucide-react';
import { useAuth } from '@/contexts/AuthContext';
import SquidLogo from '@/components/ui/SquidLogo';
import Footer from '@/components/custom/Footer';

const REPO = 'https://github.com/Lamgerr/SquidCloud';

/* Monochrome: one near-black canvas, paper ink, hairlines. Depth comes from
   tone steps and a single soft light — no hue anywhere except status-free icons.
   Every colour is declared here; nothing inherits from the dashboard shell. */
const CSS = `
.sp{
  --canvas:#0a0a0a; --raise:#111111; --hair:rgba(255,255,255,.08);
  --ink:#f5f5f7; --mute:#a1a1a6; --faint:#6e6e73;
  --paper:#f5f5f7; --paper-ink:#0a0a0a;
  background:var(--canvas); color:var(--ink);
  font:400 16px/1.65 Manrope,system-ui,-apple-system,sans-serif;
  -webkit-font-smoothing:antialiased; overflow-x:hidden; position:relative;
}
.sp *{box-sizing:border-box;margin:0;padding:0}
.sp a{color:inherit;text-decoration:none}
.sp :focus-visible{outline:2px solid rgba(255,255,255,.75);outline-offset:3px;border-radius:8px}
.sp h1,.sp h2,.sp h3{font-weight:600;letter-spacing:-.035em;line-height:1.06;text-wrap:balance}
.sp h1{font-size:clamp(2.3rem,3.5vw,3.45rem);line-height:1.04}
.sp h2{font-size:clamp(1.9rem,3vw,2.7rem)}
.sp h3{font-size:1.25rem;margin-bottom:10px}
.sp .wrap{max-width:1140px;margin:0 auto;padding-inline:24px;position:relative;z-index:1}

/* the light: one soft white falloff, no colour */
.sp::before{content:'';position:absolute;inset:-20% -10% auto -10%;height:820px;pointer-events:none;
  background:radial-gradient(46% 52% at 62% 18%,rgba(255,255,255,.09),transparent 70%),
             radial-gradient(30% 40% at 12% 6%,rgba(255,255,255,.045),transparent 70%);
  filter:blur(6px);z-index:0}
.sp::after{content:'';position:absolute;inset:0;pointer-events:none;z-index:0;opacity:.35;
  background-image:linear-gradient(var(--hair) 1px,transparent 1px),linear-gradient(90deg,var(--hair) 1px,transparent 1px);
  background-size:64px 64px;
  mask-image:radial-gradient(70% 50% at 50% 0%,#000 20%,transparent 78%);
  -webkit-mask-image:radial-gradient(70% 50% at 50% 0%,#000 20%,transparent 78%)}

.sp nav,.sp nav div,.sp .brand,.sp .acts,.sp .pill{display:flex;align-items:center}
.sp nav{justify-content:space-between;gap:20px;padding-block:22px}
.sp nav div{gap:26px;font-size:14px;font-weight:500;white-space:nowrap}
.sp .brand{gap:11px;font-weight:700;letter-spacing:-.02em;font-size:16px}
.sp .nlink{color:var(--mute);transition:color .18s}
.sp .nlink:hover{color:var(--ink)}
.sp .ghost{display:inline-flex;align-items:center;gap:7px;color:var(--mute);transition:color .18s}
.sp .ghost:hover{color:var(--ink)}

.sp a.btn{display:inline-flex;align-items:center;gap:8px;padding:13px 24px;border-radius:99px;
  background:var(--paper);color:var(--paper-ink);font-weight:600;font-size:14px;line-height:1.2;
  border:1px solid transparent;box-shadow:0 12px 32px -16px rgba(0,0,0,.9);
  transition:transform .18s,box-shadow .18s,background .18s}
.sp a.btn:hover{transform:translateY(-1px);background:#fff;box-shadow:0 18px 40px -18px rgba(0,0,0,.95)}
.sp a.quiet{display:inline-flex;align-items:center;gap:7px;font-weight:600;font-size:14px;color:var(--ink);
  padding-bottom:2px;border-bottom:1px solid rgba(255,255,255,.28)}
.sp a.quiet:hover{color:#fff}
.sp .acts{flex-wrap:wrap;gap:14px 26px;margin-top:34px}

.sp .eyebrow{display:inline-flex;align-items:center;gap:8px;padding:6px 13px 6px 9px;border-radius:99px;
  border:1px solid var(--hair);background:rgba(255,255,255,.04);color:var(--mute);
  font-size:12px;font-weight:600;letter-spacing:.01em}
.sp .eyebrow i{width:6px;height:6px;border-radius:99px;background:var(--paper);box-shadow:0 0 0 4px rgba(255,255,255,.12)}

.sp header{display:grid;grid-template-columns:1.05fr .95fr;gap:56px;align-items:center;padding-block:56px 88px}
.sp header p.lede{max-width:440px;margin-top:22px;color:var(--mute);font-size:17.5px}
.sp .trust{display:flex;flex-wrap:wrap;gap:8px 18px;margin-top:26px;color:var(--faint);font-size:12.5px;font-weight:600}
.sp .trust span{display:inline-flex;align-items:center;gap:6px}

.sp .art{position:relative;display:grid;place-items:center;min-height:520px;padding:30px;border-radius:28px;
  background:radial-gradient(120% 90% at 78% 6%,rgba(255,255,255,.14),transparent 58%),
             linear-gradient(158deg,#1c1c1c 0%,#131313 58%,#0c0c0c 100%);
  border:1px solid rgba(255,255,255,.1);
  box-shadow:0 50px 90px -40px rgba(0,0,0,.95),inset 0 1px 0 rgba(255,255,255,.1);overflow:hidden}
.sp .art::after{content:'';position:absolute;inset:auto -30% -55% -30%;height:70%;border-radius:50%;
  background:radial-gradient(closest-side,rgba(255,255,255,.1),transparent);filter:blur(10px)}
.sp .panel{position:relative;width:100%;max-width:352px;padding:10px 18px;border-radius:18px;
  background:rgba(14,14,14,.82);border:1px solid rgba(255,255,255,.12);
  box-shadow:0 30px 60px -24px rgba(0,0,0,.9),inset 0 1px 0 rgba(255,255,255,.1);
  backdrop-filter:blur(18px) saturate(1.4)}
.sp .panel .cap{display:flex;align-items:center;justify-content:space-between;padding:8px 2px 10px;
  font-size:10.5px;font-weight:700;letter-spacing:.16em;text-transform:uppercase;color:var(--faint)}
.sp .panel ul{list-style:none}
.sp .panel li{display:flex;align-items:center;gap:11px;padding:12px 2px;border-top:1px solid rgba(255,255,255,.07);
  font-size:13.5px;font-weight:600}
.sp .panel li svg{flex:none;color:var(--ink)}
.sp .panel li em{flex:1 1 auto;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;font-style:normal}
.sp .panel li span{color:var(--faint);font-weight:500;white-space:nowrap;font-size:12px}
.sp .lockchip{position:absolute;left:14px;bottom:14px;display:inline-flex;align-items:center;gap:7px;
  padding:7px 12px;border-radius:99px;background:rgba(10,10,10,.78);border:1px solid rgba(255,255,255,.14);
  color:var(--ink);font-size:11px;font-weight:600;backdrop-filter:blur(12px)}

.sp .three{display:grid;grid-template-columns:repeat(3,1fr);gap:18px;padding-block:24px 96px}
.sp .card{padding:26px;border-radius:20px;border:1px solid var(--hair);
  background:linear-gradient(180deg,rgba(255,255,255,.045),rgba(255,255,255,.015));
  transition:border-color .2s,transform .2s,background .2s}
.sp .card:hover{border-color:rgba(255,255,255,.22);transform:translateY(-2px)}
.sp .card .ico{display:inline-flex;align-items:center;justify-content:center;width:38px;height:38px;margin-bottom:16px;
  border-radius:11px;background:rgba(255,255,255,.06);border:1px solid rgba(255,255,255,.12);color:var(--ink)}
.sp .card p{color:var(--mute);font-size:14.5px}

.sp .vow{position:relative;padding:104px 24px;text-align:center;border-block:1px solid var(--hair);
  background:radial-gradient(60% 100% at 50% 0%,rgba(255,255,255,.06),transparent 70%),var(--raise)}
.sp .vow .mark{display:inline-flex;align-items:center;justify-content:center;width:46px;height:46px;margin-bottom:20px;
  border-radius:14px;background:rgba(255,255,255,.06);border:1px solid rgba(255,255,255,.14);color:var(--ink)}
.sp .vow p{max-width:520px;margin:20px auto 0;color:var(--mute)}

.sp .repo{display:flex;align-items:center;justify-content:space-between;gap:22px;flex-wrap:wrap;
  margin-block:88px 0;padding:26px 28px;border-radius:20px;border:1px solid var(--hair);
  background:linear-gradient(120deg,rgba(255,255,255,.07),rgba(255,255,255,.02) 60%)}
.sp .repo h3{margin:0}
.sp .repo p{color:var(--mute);font-size:14px;margin-top:4px}
.sp .repo a.btn{background:transparent;border-color:rgba(255,255,255,.2);box-shadow:none;color:var(--ink)}
.sp .repo a.btn:hover{background:rgba(255,255,255,.12);filter:none}

.sp .end{text-align:center;padding-block:104px}
.sp .end p{margin-top:16px;color:var(--mute)}
.sp .end .acts{justify-content:center}

@media(max-width:900px){
  .sp header{grid-template-columns:1fr;gap:44px;padding-block:36px 64px}
  .sp .art{min-height:400px;padding:20px}
  .sp .three{grid-template-columns:1fr;padding-bottom:64px}
  .sp .vow{padding-block:72px}
  .sp .end{padding-block:72px}
  .sp .repo{margin-top:64px}
}
@media(max-width:720px){
  .sp nav .wide{display:none}
  .sp nav div{gap:16px}
  .sp nav a.btn{padding:10px 16px}
  .sp .brand b{display:none}
}
`;

const FILES: [string, string][] = [
  ['Passport scan.pdf', '2.4 MB'],
  ['Family photos', '1,204 items'],
  ['Tax return 2026.xlsx', '96 KB'],
  ['Client contracts', '18 items'],
];

const PILLARS: { icon: typeof HardDrive; title: string; body: string }[] = [
  { icon: HardDrive, title: 'Keep', body: 'A real drive on macOS, Windows and Linux, with web and Android apps.' },
  { icon: Share2, title: 'Share', body: 'Links with passwords, expiry dates and burn-after-reading.' },
  { icon: Globe, title: 'Publish', body: 'Turn a folder into a public website on a SquidCloud subdomain.' },
];

export default function Index() {
  const { user } = useAuth();
  const still = !!useReducedMotion();
  const to = user ? '/dashboard' : '/auth?tab=signup';
  const cta = user ? 'Open dashboard' : 'Create free account';

  return (
    <div className="sp">
      <style>{CSS}</style>

      <nav className="wrap" aria-label="Primary">
        <Link to="/" className="brand" aria-label="SquidCloud home">
          <SquidLogo size={26} mono />
          <b>SquidCloud</b>
        </Link>
        <div>
          <Link to="/pricing" className="nlink wide">Pricing</Link>
          <Link to="/help/docs" className="nlink wide">Docs</Link>
          <a href={REPO} target="_blank" rel="noreferrer noopener" className="ghost wide">
            <Github size={15} /> GitHub
          </a>
          {!user && <Link to="/auth" className="nlink">Sign in</Link>}
          <Link to={to} className="btn">{user ? 'Dashboard' : 'Get started'}</Link>
        </div>
      </nav>

      <main>
        <header className="wrap">
          <div>
            <span className="eyebrow"><i aria-hidden="true" />Open source · zero-knowledge</span>
            <h1>Cloud storage that keeps your secrets.</h1>
            <p className="lede">
              Your files are encrypted on your device before upload. Unlimited storage, free.
              Not even we can open them.
            </p>
            <div className="acts">
              <Link to={to} className="btn">{cta}<ArrowRight size={15} /></Link>
              <Link to="/help/docs" className="quiet">How it works</Link>
            </div>
            <div className="trust">
              <span><ShieldCheck size={14} />AES-256-GCM</span>
              <span><InfinityIcon size={14} />Unlimited storage</span>
              <span><Code2 size={14} />CLI, API, self-host</span>
            </div>
          </div>

          <div className="art">
            <motion.div
              className="panel"
              aria-label="Example of files in SquidCloud"
              initial={still ? false : { opacity: 0, y: 26 }}
              animate={{ opacity: 1, y: 0 }}
              transition={{ duration: 0.9, delay: 0.15, ease: [0.16, 1, 0.3, 1] }}
            >
              <div className="cap"><span>My files</span><span>4 items</span></div>
              <ul>
                {FILES.map(([name, size]) => (
                  <li key={name}>
                    <ShieldCheck size={15} aria-hidden="true" />
                    <em>{name}</em>
                    <span>{size}</span>
                  </li>
                ))}
              </ul>
            </motion.div>
            <span className="lockchip"><ShieldCheck size={13} />ciphertext only</span>
          </div>
        </header>

        <div className="wrap three">
          {PILLARS.map(({ icon: Icon, title, body }) => (
            <div className="card" key={title}>
              <span className="ico"><Icon size={18} /></span>
              <h3>{title}</h3>
              <p>{body}</p>
            </div>
          ))}
        </div>

        <section className="vow">
          <span className="mark"><ShieldCheck size={20} /></span>
          <h2>Not even we can open them.</h2>
          <p>AES-256-GCM encryption, with a key that stays with you. We only ever store ciphertext.</p>
        </section>

        <div className="wrap">
          <div className="repo">
            <div>
              <h3>SquidCloud is open source.</h3>
              <p>Read the code that holds your files. Star it, fork it, self-host it.</p>
            </div>
            <a href={REPO} target="_blank" rel="noreferrer noopener" className="btn">
              <Github size={16} /> github.com/Lamgerr/SquidCloud
            </a>
          </div>
        </div>

        <section className="wrap end">
          <h2>Start with one file.</h2>
          <p>Free to use. Paid plans from $4 a month. CLI and API included.</p>
          <div className="acts">
            <Link to={to} className="btn">{cta}<ArrowRight size={15} /></Link>
            <Link to="/pricing" className="quiet">Compare plans</Link>
          </div>
        </section>
      </main>

      <Footer />
    </div>
  );
}
