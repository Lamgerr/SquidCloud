import { useState } from 'react';
import { Link } from 'react-router-dom';
import { motion, useReducedMotion } from 'framer-motion';
import { Github } from 'lucide-react';
import { useAuth } from '@/contexts/AuthContext';
import SquidLogo from '@/components/ui/SquidLogo';
import Footer from '@/components/custom/Footer';

const REPO = 'https://github.com/Lamgerr/SquidCloud';
const ease = [0.16, 1, 0.3, 1] as const;

const CSS = `
@import url('https://cdn.jsdelivr.net/npm/@fontsource/geist-pixel@5.3.1/index.css');
.jp{
  --bg:#000; --panel:#0E0E0E; --ink:#fff; --mute:#A6A6A6; --faint:#6E6E6E;
  --line:rgba(255,255,255,.13); --line2:rgba(255,255,255,.07);
  --brand:#FF571A; --amber:#FFC423; --paper:#F2F2F0;
  background:var(--bg); color:var(--ink);
  font:400 16px/1.6 'Geist Sans',-apple-system,sans-serif;
  -webkit-font-smoothing:antialiased; overflow-x:hidden; position:relative;
}
.jp *{box-sizing:border-box;margin:0;padding:0}
.jp a{color:inherit;text-decoration:none}
.jp :focus-visible{outline:2px solid var(--brand);outline-offset:3px}
.jp .px{font-family:'Geist Pixel','Geist Mono',monospace;font-weight:400}
.jp .wrap{max-width:1240px;margin-inline:auto;padding-inline:clamp(22px,5vw,64px);position:relative;z-index:1}
.jp .btn{
  display:inline-flex;align-items:center;justify-content:center;gap:8px;min-height:44px;padding:0 22px;
  font-weight:600;font-size:15px;border:1px solid transparent;border-radius:12px;corner-shape:squircle;
  transition:background .3s,color .3s,border-color .3s;
}
.jp .btn-w{background:#fff;color:#000}
.jp .btn-w:hover{background:#E8E8E8}
.jp .btn-b{background:var(--brand);color:#fff}
.jp .btn-b:hover{background:#FF6B35}
.jp .btn-g{background:transparent;color:var(--ink);border-color:var(--line)}
.jp .btn-g:hover{border-color:rgba(255,255,255,.45)}
.jp .split{display:inline-flex}
.jp .split .btn:first-child{border-radius:12px 0 0 12px}
.jp .split .btn:last-child{border-radius:0 12px 12px 0}

/* nav */
.jp nav{display:flex;align-items:center;gap:24px;height:68px}
.jp .brand{display:flex;align-items:center;gap:11px;font-weight:600;font-size:17px;letter-spacing:-.01em}
.jp .nlinks{display:flex;gap:26px;margin-inline-start:auto;font-size:14.5px;color:var(--mute)}
.jp .nlinks a:hover{color:var(--ink)}
.jp .nactions{display:flex;gap:8px;align-items:center}
.jp .btn-nav{min-height:38px;padding:0 16px;font-size:14px;border-radius:10px}
.jp .btn-login{background:#262626;color:#fff}
.jp .btn-login:hover{background:#353535}

/* hero */
.jp .hero{position:relative;padding:64px 0 0}
.jp .hero::before{content:'';position:absolute;inset:0;pointer-events:none;
  background-image:linear-gradient(rgba(255,255,255,.04) 1px,transparent 1px),linear-gradient(90deg,rgba(255,255,255,.04) 1px,transparent 1px);
  background-size:88px 88px;
  -webkit-mask-image:radial-gradient(70% 60% at 50% 30%,#000 25%,transparent 78%);
          mask-image:radial-gradient(70% 60% at 50% 30%,#000 25%,transparent 78%)}
.jp .announce{font-family:'Geist Pixel',monospace;font-size:15px;line-height:1.55;color:var(--brand);max-width:360px}
.jp .hero h1{
  font-family:'Geist Pixel',monospace;font-weight:400;
  font-size:clamp(44px,6.4vw,82px);line-height:1.14;margin-top:20px;max-width:13ch;
}
.jp .hero .sub{color:var(--mute);font-size:17.5px;line-height:1.65;max-width:52ch;margin-top:24px}
.jp .hero .sub b{color:var(--ink);font-weight:600}
.jp .hero .acts{display:flex;flex-wrap:wrap;gap:14px;align-items:center;margin-top:34px}
.jp .hero .note{color:var(--faint);font-size:13.5px;margin-top:18px}
.jp .hero .note b{color:var(--mute);font-weight:500}

/* architecture panel (the one visual) */
.jp .arch{
  margin-top:64px;border:1px solid var(--line);border-radius:20px;corner-shape:squircle;
  background:linear-gradient(180deg,#141415,#0C0C0D);padding:clamp(24px,4vw,44px);
}
.jp .arch .a-top{display:flex;justify-content:space-between;gap:16px;font-family:'Geist Mono',monospace;
  font-size:11.5px;letter-spacing:.16em;text-transform:uppercase;color:var(--faint);margin-bottom:28px}
.jp .flow{display:grid;grid-template-columns:1fr auto 1fr auto 1fr;gap:16px;align-items:stretch}
.jp .node{border:1px solid var(--line);border-radius:16px;corner-shape:squircle;padding:24px;background:rgba(255,255,255,.02)}
.jp .node .nk{font-family:'Geist Mono',monospace;font-size:11px;letter-spacing:.18em;text-transform:uppercase;color:var(--faint)}
.jp .node .nv{font-size:20px;font-weight:600;letter-spacing:-.01em;margin-top:12px}
.jp .node .nd{color:var(--mute);font-size:14px;line-height:1.6;margin-top:8px}
.jp .node.hot{border-color:rgba(255,87,26,.55);background:rgba(255,87,26,.07)}
.jp .node.hot .nv{color:var(--brand)}
.jp .farr{display:grid;place-items:center;color:var(--brand);font-family:'Geist Mono',monospace;font-size:18px}
.jp .arch .a-cap{font-family:'Geist Mono',monospace;font-size:12px;color:var(--faint);margin-top:22px;text-align:center}

/* strips */
.jp .cells{display:grid;grid-template-columns:repeat(6,1fr);border:1px solid var(--line2);margin-top:56px}
.jp .cells div{padding:24px 8px;text-align:center;border-inline-end:1px solid var(--line2);font-weight:600;font-size:16px;color:rgba(255,255,255,.75)}
.jp .cells div:last-child{border-inline-end:none}
.jp .cells .s{font-family:Georgia,serif;font-weight:400}
.jp .cells .m{font-family:'Geist Mono',monospace;font-weight:400;font-size:14px}
.jp .cells .px{font-size:18px}
.jp .bstats{display:grid;grid-template-columns:repeat(4,1fr);border-block:1px solid var(--line2);margin-top:56px}
.jp .bstat{position:relative;padding:28px 24px 32px}
.jp .bstat+.bstat{border-inline-start:1px solid var(--line2)}
.jp .bstat::before,.jp .bstat::after{content:'';position:absolute;width:15px;height:15px;pointer-events:none}
.jp .bstat::before{top:-1px;left:-1px;border-top:2px solid var(--brand);border-inline-start:2px solid var(--brand)}
.jp .bstat::after{bottom:-1px;right:-1px;border-bottom:2px solid var(--brand);border-inline-end:2px solid var(--brand)}
.jp .bstat .num{font-family:'Geist Pixel',monospace;font-size:38px;line-height:1}
.jp .bstat .lab{color:var(--mute);font-size:13.5px;margin-top:10px}

/* white slab */
.jp .slab{background:#fff;color:#0B0B0B;margin-top:96px;padding:88px 0}
.jp .slab .grid{display:grid;grid-template-columns:1fr 1.2fr;gap:56px;align-items:start}
.jp .slab h2{font-family:'Geist Pixel',monospace;font-weight:400;font-size:clamp(32px,4.2vw,52px);line-height:1.25;max-width:16ch}
.jp .slab p{color:#4C4C48;font-size:16px;line-height:1.75;max-width:44ch;margin-top:20px}
.jp .cmpt{border:1px solid #111}
.jp .cmpt .ch{display:grid;grid-template-columns:1fr 1fr}
.jp .cmpt .ch div{padding:15px 18px;text-align:center;font-weight:600;font-size:15.5px}
.jp .cmpt .ch .w{background:#0B0B0B;color:#fff}
.jp .cmpt .ch .f{background:var(--brand);color:#fff}
.jp .cmpt .cr{display:grid;grid-template-columns:1fr 1fr;border-top:1px solid #D9D9D9}
.jp .cmpt .cr div{padding:20px;text-align:center;font-size:15px;line-height:1.6;color:#333}
.jp .cmpt .cr div+div{border-inline-start:1px solid #D9D9D9}

/* sections */
.jp .sec{padding:104px 0 0}
.jp .sec .lab{font-family:'Geist Pixel',monospace;color:var(--brand);font-size:15px;margin-bottom:18px}
.jp .sec h2{font-size:clamp(30px,4.4vw,54px);font-weight:600;letter-spacing:-.03em;line-height:1.12;max-width:22ch}
.jp .sec .lede{color:var(--mute);font-size:17px;line-height:1.7;max-width:56ch;margin-top:16px}
.jp .steps{display:grid;grid-template-columns:repeat(3,1fr);gap:18px;margin-top:48px}
.jp .step{border:1px solid var(--line);border-radius:16px;corner-shape:squircle;padding:28px;background:var(--panel,#0E0E0E)}
.jp .step .n{font-family:'Geist Mono',monospace;font-size:12px;color:var(--brand)}
.jp .step h3{font-size:21px;font-weight:600;letter-spacing:-.01em;margin:14px 0 10px}
.jp .step p{color:var(--mute);font-size:15px;line-height:1.7}

/* security rows */
.jp .srows{border-top:1px solid var(--line);margin-top:48px}
.jp .srow{display:grid;grid-template-columns:64px 1fr 1.3fr;gap:24px;align-items:baseline;padding:24px 4px;border-bottom:1px solid var(--line)}
.jp .srow .no{font-family:'Geist Mono',monospace;font-size:13px;color:var(--brand)}
.jp .srow .t{font-weight:600;font-size:19px;letter-spacing:-.01em}
.jp .srow .d{color:var(--muted);font-size:15.5px;line-height:1.7}

/* pricing */
.jp .bill{display:inline-flex;border:1px solid var(--line);border-radius:999px;padding:4px;gap:4px;margin-top:26px}
.jp .bill button{
  font:500 13.5px 'Geist Sans',sans-serif;color:var(--mute);background:transparent;border:0;cursor:pointer;
  padding:9px 18px;border-radius:999px;display:inline-flex;gap:8px;align-items:center;
}
.jp .bill button[aria-pressed="true"]{background:var(--brand);color:#fff}
.jp .bill .bdg{font-family:'Geist Mono',monospace;font-size:10.5px;background:rgba(255,196,35,.18);color:var(--amber);padding:2px 7px;border-radius:99px}
.jp .bill button[aria-pressed="true"] .bdg{background:rgba(255,255,255,.2);color:#fff}
.jp .plans{display:grid;grid-template-columns:repeat(3,1fr);gap:18px;margin-top:44px;align-items:stretch}
.jp .plan{background:#fff;color:#0B0B0B;border-radius:16px;corner-shape:squircle;padding:30px 28px;display:flex;flex-direction:column}
.jp .plan.hot{background:var(--brand);color:#fff}
.jp .plan .flag{align-self:flex-start;font-family:'Geist Mono',monospace;font-size:10.5px;letter-spacing:.14em;text-transform:uppercase;
  border:1px solid rgba(0,0,0,.25);border-radius:99px;padding:4px 10px;margin-bottom:16px}
.jp .plan.hot .flag{border-color:rgba(255,255,255,.45)}
.jp .plan .pname{font-size:22px;font-weight:600;letter-spacing:-.01em}
.jp .plan .ptag{font-size:13.5px;color:#6E6E6E;margin-top:4px}
.jp .plan.hot .ptag{color:rgba(255,255,255,.8)}
.jp .plan .price{font-family:'Geist Pixel',monospace;font-size:44px;line-height:1;margin:22px 0 4px}
.jp .plan .price small{font-family:'Geist Sans',sans-serif;font-size:14px;color:#8A8A86}
.jp .plan.hot .price small{color:rgba(255,255,255,.75)}
.jp .plan .pnote{font-family:'Geist Mono',monospace;font-size:11.5px;color:#8A8A86}
.jp .plan.hot .pnote{color:rgba(255,255,255,.8)}
.jp .plan ul{list-style:none;margin:22px 0 28px;display:grid;gap:11px;flex:1}
.jp .plan li{font-size:14.5px;line-height:1.55;color:#333;padding-inline-start:20px;position:relative}
.jp .plan li::before{content:'';position:absolute;left:0;top:8px;width:8px;height:8px;background:#0B0B0B}
.jp .plan.hot li{color:#fff}
.jp .plan.hot li::before{background:#fff}
.jp .plan .btn{width:100%}
.jp .plan .lead{font-weight:600;color:#0B0B0B!important}
.jp .plan.hot .lead{color:#fff!important}
.jp .pnote-line{font-family:'Geist Mono',monospace;font-size:12px;color:var(--faint);text-align:center;margin-top:24px}
.jp .pnote-line b{color:var(--muted);font-weight:500}

/* faq */
.jp .faq{border-top:1px solid var(--line);margin-top:40px}
.jp .faq details{border-bottom:1px solid var(--line)}
.jp .faq summary{cursor:pointer;list-style:none;display:flex;align-items:baseline;gap:20px;padding:22px 4px;font-weight:600;font-size:17.5px;letter-spacing:-.01em}
.jp .faq summary::-webkit-details-marker{display:none}
.jp .faq summary::after{content:'+';margin-inline-start:auto;font-family:'Geist Mono',monospace;color:var(--muted)}
.jp .faq details[open ] summary::after{content:'−'}
.jp .faq .a{padding:0 10px 26px 4px;color:var(--mute);font-size:15.5px;line-height:1.75;max-width:68ch}

/* final + footmark */
.jp .final{padding:120px 0 96px;text-align:center}
.jp .final h2{font-family:'Geist Pixel',monospace;font-weight:400;font-size:clamp(40px,6vw,76px);line-height:1.18;margin:0 auto 20px;max-width:18ch}
.jp .final p{color:var(--mute);font-size:17.5px;max-width:46ch;margin:0 auto 36px;line-height:1.7}
.jp .final .acts{display:flex;gap:12px;justify-content:center;flex-wrap:wrap}
.jp .footmark{
  font-family:'Geist Pixel',monospace;font-size:clamp(64px,13vw,190px);line-height:.85;text-align:center;
  color:rgba(255,255,255,.08);transform:translateY(22%);white-space:nowrap;user-select:none;overflow:hidden;
}

@media (max-width:960px){
  .jp .cells{grid-template-columns:repeat(3,1fr)}
  .jp .bstats{grid-template-columns:1fr 1fr}
  .jp .slab .grid,.jp .steps,.jp .plans{grid-template-columns:1fr}
  .jp .srow{grid-template-columns:44px 1fr}
  .jp .srow .d{grid-column:2}
  .jp .flow{grid-template-columns:1fr}
  .jp .farr{transform:rotate(90deg);padding:2px 0}
  .jp .nlinks a{display:none}
}
@media (prefers-reduced-motion:reduce){
  .jp *{transition:none!important;animation:none!important}
}
`;

type Billing = 'weekly' | 'monthly' | 'annual';

const PRICES: Record<string, Record<Billing, string>> = {
  supporter: { weekly: '$0.75', monthly: '$4', annual: '$32' },
  plus: { weekly: '$1.89', monthly: '$10', annual: '$80' },
};
const PER: Record<Billing, string> = { weekly: '/week', monthly: '/month', annual: '/year' };
const NOTE: Record<Billing, string> = {
  weekly: 'billed every 7 days',
  monthly: 'billed monthly',
  annual: 'billed once a year',
};

const BILLING: { value: Billing; label: string; badge?: string }[] = [
  { value: 'weekly', label: 'Weekly' },
  { value: 'monthly', label: 'Monthly' },
  { value: 'annual', label: 'Annual', badge: '4 mos free' },
];

const STEPS = [
  {
    n: '.01',
    t: 'Divide',
    d: 'Your file is cut into pieces on your device. No single piece means anything on its own.',
  },
  {
    n: '.02',
    t: 'Seal',
    d: 'Each piece is encrypted with your key before it leaves. What travels is sealed.',
  },
  {
    n: '.03',
    t: 'Share by thread',
    d: 'One link, one person. Cut the thread and access ends — no copies left behind.',
  },
];

const SECURITY_ROWS = [
  {
    n: '/01',
    t: 'Encrypted on your device',
    d: 'Files are sealed in your browser before upload. Our servers only ever store ciphertext.',
  },
  {
    n: '/02',
    t: 'Bring your own key',
    d: 'Use your own key, or the vault generates one. Either way it stays with you — never with us.',
  },
  {
    n: '/03',
    t: 'Passkeys & biometrics',
    d: 'Sign in with a passkey. Sensitive actions like deleting or sharing ask again before they happen.',
  },
  {
    n: '/04',
    t: 'Honest about limits',
    d: 'Some account metadata (like timing and counts) is visible to us. Losing your recovery phrase means losing access — there is no backdoor.',
  },
];

const FAQS = [
  {
    q: 'How is this different from Drive or Dropbox?',
    a: 'Those services store your files readable, so they can search and preview them. SquidCloud seals files on your device first. We cannot open what we store — for anyone, including us.',
  },
  {
    q: 'What is Bring Your Own Key (BYOK)?',
    a: 'You can encrypt with a key you supply yourself, instead of the vault master key. SquidCloud only starts new uploads when your vault is unlocked or BYOK is active — older uploads that relied on the server are refused.',
  },
  {
    q: 'What happens if I lose my vault key?',
    a: 'Sealed files cannot be opened without it — including by us. That is the trade-off of keeping you in control: no backdoor, no support recovery. Keep your recovery phrase somewhere safe, separate from your devices.',
  },
  {
    q: 'Is it really free?',
    a: 'Yes. SquidCloud is free and open source, with unlimited storage. Paid plans only raise limits — bigger files, more uploads per day, more API tokens, faster queues. Privacy is never paywalled.',
  },
];

const CMP_ROWS: [string, string][] = [
  ['Provider can read, scan & train on your files', 'Ciphertext before it leaves your device'],
  ['One breach exposes everything, names included', 'A breach yields noise — chunks without keys'],
  ['Sharing multiplies uncontrolled copies', 'Threads you can cut in one click'],
  ['You rent access; they keep the keys', 'Your key, your storage, your rules'],
];

export default function Index() {
  const { user } = useAuth();
  const reduce = !!useReducedMotion();
  const [billing, setBilling] = useState<Billing>('monthly');
  const to = user ? '/dashboard' : '/auth?tab=signup';

  const fade = (delay = 0) =>
    reduce
      ? {}
      : {
          initial: { opacity: 0, y: 22 },
          whileInView: { opacity: 1, y: 0 },
          viewport: { once: true, margin: '-60px' },
          transition: { duration: 0.85, delay, ease },
        };

  return (
    <div className="jp">
      <style>{CSS}</style>

      <header className="wrap">
        <nav aria-label="Primary">
          <Link to="/" className="brand" aria-label="SquidCloud home">
            <SquidLogo size={26} mono />
            <b>SquidCloud</b>
          </Link>
          <div className="nlinks">
            <Link to="/pricing">Pricing</Link>
            <Link to="/help/docs">Docs</Link>
            <a href={REPO} target="_blank" rel="noreferrer noopener">GitHub</a>
          </div>
          <div className="nactions">
            {!user && <Link to="/auth" className="btn btn-login btn-nav">Log In</Link>}
            <Link to={to} className="btn btn-w btn-nav">{user ? 'Dashboard' : 'Sign Up'}</Link>
          </div>
        </nav>
      </header>

      <main>
        <section className="hero wrap">
          <motion.p
            className="announce"
            initial={reduce ? false : { opacity: 0, y: 10 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ duration: 0.9, ease }}
          >
            Zero-knowledge cloud storage — free &amp; open source.
            <br />
            Pay only for speed. Your files stay yours →
          </motion.p>
          <motion.h1
            initial={reduce ? false : { opacity: 0, y: 26 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ duration: 1, delay: 0.1, ease }}
          >
            The Vault Behind Your Company&rsquo;s Files
          </motion.h1>
          <motion.p
            className="sub"
            initial={reduce ? false : { opacity: 0, y: 18 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ duration: 0.9, delay: 0.25, ease }}
          >
            SquidCloud is cloud storage that keeps your files private. They are encrypted on
            your device first, so only you can open them — on the web, phone, and desktop.
          </motion.p>
          <motion.div
            className="acts"
            initial={reduce ? false : { opacity: 0, y: 14 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ duration: 0.9, delay: 0.4, ease }}
          >
            <span className="split">
              <a className="btn btn-w" href={REPO} target="_blank" rel="noreferrer noopener">
                <Github size={15} /> Self-host free
              </a>
              <Link className="btn btn-b" to={to}>Sign Up</Link>
            </span>
          </motion.div>
          <motion.p
            className="note"
            initial={reduce ? false : { opacity: 0 }}
            animate={{ opacity: 1 }}
            transition={{ duration: 0.9, delay: 0.55, ease }}
          >
            <b>Free forever.</b> Unlimited storage. No card required.
          </motion.p>

          <motion.div className="arch" {...fade(0.1)} aria-label="How sealing works, in three steps">
            <div className="a-top"><span>Your files</span><span>Sealed end to end</span></div>
            <div className="flow">
              <div className="node">
                <div className="nk">Step 1 · Your device</div>
                <div className="nv">Encrypted here</div>
                <p className="nd">Files are sealed in your browser, with your key.</p>
              </div>
              <div className="farr" aria-hidden="true">→</div>
              <div className="node">
                <div className="nk">Step 2 · In transit</div>
                <div className="nv">Sealed pieces</div>
                <p className="nd">Only ciphertext travels — in pieces, stored apart.</p>
              </div>
              <div className="farr" aria-hidden="true">→</div>
              <div className="node hot">
                <div className="nk">Step 3 · Only you</div>
                <div className="nv">Your key opens it</div>
                <p className="nd">Reassembly happens on your device. Nowhere else.</p>
              </div>
            </div>
            <p className="a-cap">No readable copy exists anywhere besides your device.</p>
          </motion.div>
        </section>

        <div className="wrap">
          <div className="cells" aria-hidden="true">
            <div className="px">SEALED</div>
            <div className="s">zero-knowledge</div>
            <div>VAULT</div>
            <div className="m">ciphertext</div>
            <div>THREADS</div>
            <div className="px">OPEN SRC</div>
          </div>

          <div className="bstats">
            <div className="bstat"><div className="num">0</div><p className="lab">Passwords stored</p></div>
            <div className="bstat"><div className="num">256-bit</div><p className="lab">AES-GCM encryption</p></div>
            <div className="bstat"><div className="num">1</div><p className="lab">Key — only yours</p></div>
            <div className="bstat"><div className="num">100%</div><p className="lab">Open source to audit</p></div>
          </div>
        </div>

        <section className="slab">
          <div className="wrap grid">
            <motion.div {...fade()}>
              <h2>Ordinary cloud keeps your files readable. SquidCloud seals them.</h2>
              <p>
                Other clouds store your files open — searchable, previewable, and
                available to whoever asks. SquidCloud seals first, then stores.
                There is nothing here to scan.
              </p>
            </motion.div>
            <motion.div className="cmpt" {...fade(0.12)}>
              <div className="ch"><div className="w">Ordinary cloud</div><div className="f">SquidCloud</div></div>
              {CMP_ROWS.map(([l, r]) => (
                <div className="cr" key={l}><div>{l}</div><div>{r}</div></div>
              ))}
            </motion.div>
          </div>
        </section>

        <section className="sec wrap">
          <motion.div {...fade()}>
            <p className="lab">// How it works //</p>
            <h2>Three steps. That&rsquo;s the whole trick.</h2>
          </motion.div>
          <div className="steps">
            {STEPS.map((s, i) => (
              <motion.div className="step" key={s.n} {...fade(i * 0.1)}>
                <div className="n">{s.n}</div>
                <h3>{s.t}</h3>
                <p>{s.d}</p>
              </motion.div>
            ))}
          </div>
        </section>

        <section className="sec wrap">
          <motion.div {...fade()}>
            <p className="lab">// Security //</p>
            <h2>Private by design, not by policy.</h2>
            <p className="lede">
              Policies change. Architecture doesn&rsquo;t. SquidCloud is built so that
              reading your files is never an option it offers — to you, or to anyone.
            </p>
          </motion.div>
          <motion.div className="srows" {...fade(0.1)}>
            {SECURITY_ROWS.map((r) => (
              <div className="srow" key={r.n}>
                <span className="no">{r.n}</span>
                <span className="t">{r.t}</span>
                <p className="d">{r.d}</p>
              </div>
            ))}
          </motion.div>
        </section>

        <section className="sec wrap" id="pricing">
          <motion.div {...fade()}>
            <p className="lab">// Pricing //</p>
            <h2>Free, forever. Pay only for speed.</h2>
            <p className="lede">
              Storage is unlimited on every plan. Paid plans simply raise your limits —
              bigger files, more uploads a day, faster queues.
            </p>
            <div className="bill" role="group" aria-label="Billing period">
              {BILLING.map((b) => (
                <button
                  key={b.value}
                  type="button"
                  aria-pressed={billing === b.value}
                  onClick={() => setBilling(b.value)}
                >
                  {b.label}
                  {b.badge && <span className="bdg">{b.badge}</span>}
                </button>
              ))}
            </div>
          </motion.div>

          <div className="plans">
            <motion.article className="plan" {...fade()}>
              <span className="pname">Free</span>
              <p className="ptag">Unlimited storage, always</p>
              <div className="price">$0</div>
              <p className="pnote">free forever</p>
              <ul>
                <li>Unlimited storage</li>
                <li>1 GB max file size</li>
                <li>20 uploads a day</li>
                <li>2 concurrent uploads &amp; downloads</li>
                <li>1,000 API tokens a day</li>
              </ul>
              <Link className="btn btn-g" style={{ color: '#0B0B0B', borderColor: 'rgba(0,0,0,.3)' }} to={to}>Get started</Link>
            </motion.article>

            <motion.article className="plan" {...fade(0.1)}>
              <span className="pname">Supporter</span>
              <p className="ptag">For serious creators</p>
              <div className="price">{PRICES.supporter[billing]}<small>{PER[billing]}</small></div>
              <p className="pnote">{NOTE[billing]}</p>
              <ul>
                <li className="lead">Everything in Free, plus:</li>
                <li>12 GB max file size</li>
                <li>50 uploads a day</li>
                <li>10,000 API tokens a day</li>
                <li>10 concurrent uploads &amp; downloads</li>
                <li>Priority queue · custom domains</li>
              </ul>
              <Link className="btn btn-b" style={{ background: '#0B0B0B' }} to={`/checkout?plan=supporter&billing=${billing}`}>Go Supporter</Link>
            </motion.article>

            <motion.article className="plan hot" {...fade(0.2)}>
              <span className="flag">Best value</span>
              <span className="pname">Supporter+</span>
              <p className="ptag">For power users &amp; teams</p>
              <div className="price">{PRICES.plus[billing]}<small>{PER[billing]}</small></div>
              <p className="pnote">{NOTE[billing]}</p>
              <ul>
                <li className="lead">Everything in Supporter, plus:</li>
                <li>Unlimited file size &amp; concurrency</li>
                <li>100 uploads a day</li>
                <li>Unlimited API tokens</li>
                <li>Top priority queue</li>
                <li>Always-active published sites</li>
              </ul>
              <Link className="btn btn-w" to={`/checkout?plan=supporter-plus&billing=${billing}`}>Go Unlimited</Link>
            </motion.article>
          </div>
          <p className="pnote-line">
            SquidCloud is <b>free and open source</b> — paid plans only raise rate limits ·
            Crypto via MaxelPay, no card required
          </p>
        </section>

        <section className="sec wrap" id="faq">
          <motion.div {...fade()}>
            <p className="lab">// Questions //</p>
            <h2>Asked, answered.</h2>
          </motion.div>
          <motion.div className="faq" {...fade(0.1)}>
            {FAQS.map((f) => (
              <details key={f.q}>
                <summary>{f.q}</summary>
                <p className="a">{f.a}</p>
              </details>
            ))}
          </motion.div>
        </section>

        <section className="final wrap">
          <motion.div {...fade()}>
            <h2>Keep it yours.</h2>
            <p>Open SquidCloud and seal your first file — free, in about a minute.</p>
            <div className="acts">
              <span className="split">
                <a className="btn btn-w" href={REPO} target="_blank" rel="noreferrer noopener">
                  <Github size={15} /> Self-host free
                </a>
                <Link className="btn btn-b" to={to}>Sign Up</Link>
              </span>
            </div>
          </motion.div>
        </section>
      </main>

      <div className="footmark" aria-hidden="true">SQUIDCLOUD</div>
      <Footer />
    </div>
  );
}
