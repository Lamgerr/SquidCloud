import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { useAuth } from '@/contexts/AuthContext';
import {
  BILLING,
  LANDING_CSS,
  PER,
  PixelMark,
  PixelTree,
  PRICES,
  REPO,
  type Billing,
} from '@/pages/Index';
import { useDocTitle } from '@/components/custom/squid-app';

/* ═══════════════════════════════════════════════════════════════
   PRICING — the landing page's own system (`.jp`), not a second one.
   Same header, type scale, plan cards, white FAQ slab and footer as
   `/`, plus the comparison table and payment copy this page owns.
   ═══════════════════════════════════════════════════════════════ */

const FAQS = [
  { q: 'What happens when a free site archives?', a: 'Free plan published sites are automatically archived after 50 days of inactivity. Archiving takes the site offline but keeps every file. You can unarchive it in one click from your dashboard — it comes back exactly as it was.' },
  { q: 'What does priority queue mean in practice?', a: 'The queue covers uploads, downloads, publishing and pipelines. Free processes requests behind every paying user. Supporter skips ahead of Free. Supporter+ processes before all other tiers, which matters most during peak hours.' },
  { q: 'What counts as an API token?', a: 'Every API request consumes one token, whatever the endpoint or method. Tokens reset daily and are shared across your account, not per API key. Free: 1,000/day. Supporter: 10,000/day. Supporter+: unlimited.' },
  { q: 'How does the daily upload limit work?', a: 'Each completed upload counts toward your daily quota — Free: 20/day, Supporter: 50/day, Supporter+: 100/day. The counter resets at midnight UTC alongside your API tokens. File size limits apply separately (1 GB, 12 GB, unlimited).' },
  { q: 'Can I switch plans?', a: 'Anytime. Upgrades apply immediately; downgrades apply at the end of the current billing period. No lock-in and no penalties.' },
  { q: 'How does billing work with weekly, monthly and annual?', a: 'Pick the cadence that fits. Weekly bills every 7 days (~18% below monthly). Monthly bills every 30 days. Annual bills once a year and is the best value — four months effectively free. Every payment is settled on-chain through PayGate.to.' },
];

const COMPARE: Array<{ f: string; free: string; supp: string; plus: string }> = [
  { f: 'Storage', free: 'Unlimited', supp: 'Unlimited', plus: 'Unlimited' },
  { f: 'Concurrent uploads', free: '2', supp: '10', plus: 'Unlimited' },
  { f: 'Concurrent downloads', free: '2', supp: '10', plus: 'Unlimited' },
  { f: 'Max upload file size', free: '1 GB', supp: '12 GB', plus: 'Unlimited' },
  { f: 'Daily file uploads', free: '20', supp: '50', plus: '100' },
  { f: 'API tokens per day', free: '1,000', supp: '10,000', plus: 'Unlimited' },
  { f: 'Published sites', free: 'Auto-archive 50 days', supp: 'Always active', plus: 'Always active' },
  { f: 'Processing queue', free: 'Standard', supp: 'Priority', plus: 'Top priority' },
  { f: 'Custom domains', free: 'SquidCloud only', supp: 'Included', plus: 'Included' },
  { f: 'Early feature access', free: '—', supp: 'Before public', plus: 'Before Supporter' },
];

const EXTRA_CSS = `
.jp .pg-hero{padding:96px 0 0}
.jp .pg-head{display:flex;justify-content:space-between;align-items:flex-end;gap:32px;flex-wrap:wrap}
.jp .pg-title{font-family:'Geist Pixel',monospace;font-weight:400;font-size:clamp(38px,5vw,62px);line-height:1.22;margin:0;max-width:18ch}
.jp .pg-note{font-family:'Geist Mono',monospace;font-size:12px;letter-spacing:.06em;color:var(--faint);margin-top:16px}
.jp .cmp2{width:100%;border-collapse:collapse;margin-top:44px;border:1px solid var(--line2)}
.jp .cmp2 th,.jp .cmp2 td{padding:18px 22px;text-align:left;font-size:15px;border-bottom:1px solid var(--line2)}
.jp .cmp2 th{font-family:'Geist Mono',monospace;font-size:11px;letter-spacing:.16em;text-transform:uppercase;color:var(--faint);font-weight:400}
.jp .cmp2 thead th:not(:first-child),.jp .cmp2 td:not(:first-child){text-align:center}
.jp .cmp2 tbody tr:last-child td{border-bottom:0}
.jp .cmp2 td:first-child{color:var(--ink)}
.jp .cmp2 td:not(:first-child){color:var(--mute);font-family:'Geist Mono',monospace;font-size:13px}
.jp .cmp2 tbody tr:hover td{background:rgba(255,255,255,.03)}
.jp .cmp2 .hi{color:var(--ink)}
.jp .paygrid{display:grid;grid-template-columns:minmax(0,1.05fr) minmax(0,1fr);gap:0;border:1px solid var(--line2);margin-top:44px}
.jp .paygrid>div{padding:44px}
.jp .paygrid>div+div{border-left:1px solid var(--line2);display:flex;flex-direction:column;gap:22px;justify-content:space-between}
.jp .paygrid h3{font-family:'Geist Pixel',monospace;font-weight:400;font-size:clamp(26px,3vw,36px);line-height:1.3;margin:0 0 16px}
.jp .paygrid p{color:var(--mute);font-size:15.5px;line-height:1.75;max-width:44ch}
.jp .paygrid p b{color:var(--ink);font-weight:500}
.jp .pay-k{font-family:'Geist Mono',monospace;font-size:11px;letter-spacing:.18em;text-transform:uppercase;color:var(--faint)}
.jp .coins{display:flex;flex-wrap:wrap;gap:8px}
.jp .coin{border:1px solid var(--line);padding:11px 15px;font-family:'Geist Mono',monospace;font-size:12px;letter-spacing:.1em;color:var(--mute)}
@media(max-width:900px){
  .jp .paygrid{grid-template-columns:1fr}
  .jp .paygrid>div+div{border-left:0;border-top:1px solid var(--line2)}
  .jp .cmp2 th,.jp .cmp2 td{padding:14px 16px;font-size:14px}
  .jp .paygrid>div{padding:28px}
}
@media(max-width:720px){
  .jp .cmp2-wrap{overflow-x:auto}
  .jp .cmp2{min-width:640px}
}
`;

const TIER_ICONS = {
  free: (
    <svg width="22" height="22" viewBox="0 0 40 40" aria-hidden="true"><g fill="currentColor"><rect x="15" y="2" width="10" height="10" /><rect x="2" y="15" width="10" height="10" /><rect x="15" y="15" width="10" height="10" /><rect x="28" y="15" width="10" height="10" /><rect x="15" y="28" width="10" height="10" /></g></svg>
  ),
  supp: (
    <svg width="22" height="22" viewBox="0 0 40 40" aria-hidden="true"><g fill="currentColor"><rect x="4" y="4" width="12" height="12" /><rect x="24" y="4" width="12" height="12" /><rect x="14" y="14" width="12" height="12" /><rect x="4" y="24" width="12" height="12" /><rect x="24" y="24" width="12" height="12" /></g></svg>
  ),
  plus: (
    <svg width="22" height="22" viewBox="0 0 40 40" aria-hidden="true"><g fill="currentColor"><path d="M6 22 L22 6 L34 22 L22 34 Z M22 14 L28 22 L22 30 L16 22 Z" fillRule="evenodd" /></g></svg>
  ),
};

function useReveal() {
  useEffect(() => {
    const els = document.querySelectorAll('.jp .rv');
    const io = new IntersectionObserver(
      (entries) =>
        entries.forEach((e) => {
          if (e.isIntersecting) {
            e.target.classList.add('in');
            io.unobserve(e.target);
          }
        }),
      { threshold: 0.12, rootMargin: '0px 0px -8% 0px' },
    );
    els.forEach((el) => io.observe(el));
    return () => io.disconnect();
  }, []);
}

export default function PricingPage() {
  useDocTitle('Pricing');
  const { user } = useAuth();
  const [billing, setBilling] = useState<Billing>('monthly');
  const to = user ? '/dashboard' : '/auth?tab=signup';
  useReveal();

  return (
    <div className="jp">
      <style>{LANDING_CSS}</style>
      <style>{EXTRA_CSS}</style>

      <header className="wrap">
        <nav aria-label="Primary">
          <Link to="/" className="brand" aria-label="SquidCloud home">
            <PixelMark size={26} />
            <b>SquidCloud</b>
          </Link>
          <div className="nlinks">
            <Link to="/pricing">Pricing</Link>
            <Link to="/help/docs">Docs</Link>
            <a href={REPO} target="_blank" rel="noreferrer noopener">GitHub</a>
          </div>
          <div className="nactions">
            {!user && <Link to="/auth" className="btn btn-d btn-nav">Log In</Link>}
            <Link to={to} className="btn btn-w btn-nav">{user ? 'Dashboard' : 'Sign Up'}</Link>
          </div>
        </nav>
      </header>

      <main>
        <section className="pg-hero">
          <div className="wrap">
            <p className="sectag rv">// Pricing //</p>
            <div className="pg-head">
              <h1 className="pg-title rv rv-d1">Curated Plans For Everyone</h1>
              <div className="bill rv rv-d1" role="group" aria-label="Billing period">
                {BILLING.map((b) => (
                  <button key={b.value} type="button" aria-pressed={billing === b.value} onClick={() => setBilling(b.value)}>
                    {b.label}
                    {b.badge && <span className="bdg">{b.badge}</span>}
                  </button>
                ))}
              </div>
            </div>
            <p className="pg-note rv rv-d2">Unlimited storage on every plan · crypto via PayGate.to · no card required · cancel anytime</p>

            <div className="plans">
              <article className="plan rv">
                <div className="t-top">
                  <span className="t-ic">{TIER_ICONS.free}</span>
                  <span><span className="t-name">Free</span><br /><span className="t-sub">Unlimited storage, always</span></span>
                </div>
                <div className="price">$0<small> forever</small></div>
                <ul>
                  <li>Unlimited storage, forever</li>
                  <li>2 concurrent uploads &amp; downloads</li>
                  <li>1 GB max file size</li>
                  <li>20 file uploads a day</li>
                  <li>1,000 API tokens a day</li>
                </ul>
                <Link className="btn btn-d" to={to}>Get started</Link>
              </article>

              <article className="plan rv rv-d1">
                <div className="t-top">
                  <span className="t-ic">{TIER_ICONS.supp}</span>
                  <span><span className="t-name">Supporter</span><br /><span className="t-sub">For serious creators</span></span>
                </div>
                <div className="price">{PRICES.supporter[billing]}<small>{PER[billing]}</small></div>
                <ul>
                  <li className="lead">Everything in Free, plus:</li>
                  <li>10 concurrent uploads &amp; downloads</li>
                  <li>12 GB max file size</li>
                  <li>50 file uploads a day</li>
                  <li>10,000 API tokens a day</li>
                  <li>Priority queue · custom domains</li>
                </ul>
                <Link className="btn btn-d" to={`/checkout?plan=supporter&billing=${billing}`}>Go Supporter</Link>
              </article>

              <article className="plan rv rv-d2">
                <div className="t-top">
                  <span className="t-ic">{TIER_ICONS.plus}</span>
                  <span><span className="t-name">Supporter+</span><br /><span className="t-sub">For power users &amp; teams</span></span>
                </div>
                <div className="price">{PRICES.plus[billing]}<small>{PER[billing]}</small></div>
                <ul>
                  <li className="lead">Everything in Supporter, plus:</li>
                  <li>Unlimited concurrency, file size &amp; tokens</li>
                  <li>100 file uploads a day</li>
                  <li>Top priority queue</li>
                  <li>Always-active published sites</li>
                </ul>
                <Link className="btn btn-d" to={`/checkout?plan=supporter-plus&billing=${billing}`}>Go Unlimited</Link>
              </article>
            </div>

            <p className="pnote-line">
              SquidCloud is <b>free and open source</b> — storage is never the limit. Paid plans only raise rate limits ·
              Crypto via PayGate.to, no card required
            </p>
          </div>
        </section>

        <section className="secwrap vlines" id="compare">
          <div className="wrap">
            <div className="rv">
              <p className="sectag">// Compare //</p>
              <h2 className="sectitle">Every limit, on one table.</h2>
              <p className="lede">Storage is never the limit. Speed, concurrency and priority are.</p>
            </div>
            <div className="cmp2-wrap rv">
              <table className="cmp2">
                <thead>
                  <tr>
                    <th scope="col">Feature</th>
                    <th scope="col">Free</th>
                    <th scope="col">Supporter</th>
                    <th scope="col">Supporter+</th>
                  </tr>
                </thead>
                <tbody>
                  {COMPARE.map((row) => (
                    <tr key={row.f}>
                      <td>{row.f}</td>
                      <td>{row.free}</td>
                      <td className="hi">{row.supp}</td>
                      <td className="hi">{row.plus}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </section>

        <section className="secwrap vlines" id="payments">
          <div className="wrap">
            <div className="rv">
              <p className="sectag">// Payments //</p>
              <h2 className="sectitle">Secure crypto payments.</h2>
            </div>
            <div className="paygrid rv">
              <div>
                <h3>PayGate.to, no card required.</h3>
                <p>
                  Payments are settled by <b>PayGate.to</b>, a no-signup crypto gateway. Pay in BTC, ETH,
                  USDT, USDC, SOL, XRP, LTC or DOGE, settled on-chain in minutes. Nothing about your
                  identity is attached to the payment.
                </p>
              </div>
              <div>
                <span className="pay-k">Accepted</span>
                <div className="coins">
                  {['USDT', 'USDC', 'ETH', 'BTC'].map((c) => (
                    <span className="coin" key={c}>{c}</span>
                  ))}
                </div>
                <span className="pg-note" style={{ marginTop: 0 }}>and more · settled on-chain</span>
              </div>
            </div>
          </div>
        </section>

        <section className="faqslab" id="faq">
          <div className="wrap">
            <h2 className="rv">Asked, answered.</h2>
            <div className="faq rv">
              {FAQS.map((f, i) => (
                <details key={f.q} open={i === 0}>
                  <summary>{f.q}</summary>
                  <p className="a">{f.a}</p>
                </details>
              ))}
            </div>
          </div>
        </section>

        <section className="final wrap">
          <p className="px rv" style={{ color: 'var(--brand)', fontSize: 16, marginBottom: 20 }}>// Start //</p>
          <h2 className="rv rv-d1">Start free. Upgrade for speed.</h2>
          <p className="rv rv-d2">Every plan has unlimited storage. Switch anytime, with no lock-in and no penalties.</p>
          <div className="rv rv-d2" style={{ display: 'flex', gap: 12, justifyContent: 'center', flexWrap: 'wrap' }}>
            <span className="split">
              <a className="btn btn-w" href={REPO} target="_blank" rel="noreferrer noopener">Self-host free</a>
              <Link className="btn btn-b" to={to}>Sign Up</Link>
            </span>
          </div>
        </section>
      </main>

      <footer>
        <div className="wrap">
          <div className="foot-grid">
            <div className="foot-brand">
              <span className="brand">
                <PixelMark size={28} />
                <b>SquidCloud</b>
              </span>
              <p>Zero-knowledge cloud storage.<br />Your files, your keys, your infrastructure.</p>
            </div>
            <div>
              <h3>Product</h3>
              <ul>
                <li><Link to="/">Home</Link></li>
                <li><a href="#compare">Compare</a></li>
                <li><a href="#faq">FAQ</a></li>
                <li><Link to="/help/docs">Documentation</Link></li>
              </ul>
            </div>
            <div>
              <h3>Trust</h3>
              <ul>
                <li><a href={REPO} target="_blank" rel="noreferrer noopener">Open source</a></li>
                <li><Link to="/privacy">Privacy policy</Link></li>
                <li><Link to="/terms">Terms</Link></li>
              </ul>
            </div>
            <div className="foot-tree">
              <div className="ft-top"><span>GitHub</span><span>Open source</span></div>
              <PixelTree w={520} h={300} seed={41} />
              <p className="ft-cap">© 2026 SquidCloud</p>
            </div>
          </div>
          <div className="foot-base">
            <span>© 2026 SquidCloud</span>
            <span>Sealed on your device. Open to audit.</span>
            <span className="right">Your files stay yours.</span>
          </div>
        </div>
        <div className="footmark" aria-hidden="true">SQUIDCLOUD</div>
      </footer>
    </div>
  );
}
