import { useEffect, useMemo, useRef, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { useAuth } from '@/contexts/AuthContext';
import { supabase } from '@/integrations/supabase/client';
import { LANDING_CSS, PER, PixelMark, REPO } from '@/pages/Index';
import { useDocTitle } from '@/components/custom/squid-app';
import { CryptoMark } from '@/components/crypto/CryptoMark';
import {
  listPaygateCoins, quotePaygate, createPaygateAddress, createPaygateHosted, readPaymentStatus,
  formatCoinAmount,
  type PaygateCoin, type PaygateAddress,
} from '@/lib/paygate';

/* ═══════════════════════════════════════════════════════════════
   CHECKOUT — the landing page's own system (`.jp`), same as pricing.
   Plan on the left, one bounded order sheet on the right: coin → send
   → activated. Nothing about the payment is hidden behind a redirect.
   ═══════════════════════════════════════════════════════════════ */

const NETWORK_LABEL: Record<string, string> = {
  btc: 'Bitcoin', eth: 'Ethereum', erc20: 'Ethereum', bep20: 'BNB Chain', polygon: 'Polygon',
  arbitrum: 'Arbitrum', 'avax-c': 'Avalanche', base: 'Base', optimism: 'Optimism', linea: 'Linea',
  monad: 'Monad', bera: 'Berachain', arc: 'Arc', robinhood: 'Robinhood', sol: 'Solana', ton: 'TON',
  trc20: 'Tron', trx: 'Tron', xrp: 'XRP Ledger', ltc: 'Litecoin', bch: 'Bitcoin Cash',
  doge: 'Dogecoin', zec: 'Zcash', xmr: 'Monero',
};

/* All of these are EVM chains: one 0x address receives on every one of them. */
const EVM_NETWORKS = new Set([
  'eth', 'erc20', 'bep20', 'polygon', 'arbitrum', 'avax-c', 'base', 'optimism',
  'linea', 'monad', 'bera', 'arc', 'robinhood',
]);

const PLAN_META: Record<string, { name: string; tier: 'supporter' | 'plus'; blurb: string }> = {
  supporter: { name: 'Supporter', tier: 'supporter', blurb: 'For serious creators' },
  'supporter-plus': { name: 'Supporter+', tier: 'plus', blurb: 'For power users & teams' },
};

const PLAN_AMOUNTS: Record<string, Record<string, number>> = {
  supporter: { weekly: 0.75, monthly: 4, annual: 32 },
  'supporter-plus': { weekly: 1.89, monthly: 10, annual: 80 },
};

const BILLING_LABEL: Record<string, string> = { weekly: 'Weekly', monthly: 'Monthly', annual: 'Annual' };

const FEATURES: Record<string, string[]> = {
  supporter: [
    'Priority queue — skip the line',
    'File Requests — collect files from anyone',
    'Always Active sites — never archived',
    'Custom domains for published sites',
    '10× more concurrent ops & API tokens',
  ],
  'supporter-plus': [
    'Highest priority queue',
    'File Requests — unlimited',
    'Always Active sites',
    'Unlimited everything — no caps at all',
    'Priority support',
  ],
};

const TIER_MARK = {
  supporter: (
    <svg width="24" height="24" viewBox="0 0 40 40" aria-hidden="true" fill="currentColor">
      <rect x="4" y="4" width="12" height="12" /><rect x="24" y="4" width="12" height="12" />
      <rect x="14" y="14" width="12" height="12" /><rect x="4" y="24" width="12" height="12" />
      <rect x="24" y="24" width="12" height="12" />
    </svg>
  ),
  plus: (
    <svg width="24" height="24" viewBox="0 0 40 40" aria-hidden="true" fill="currentColor">
      <path d="M6 22 L22 6 L34 22 L22 34 Z M22 14 L28 22 L22 30 L16 22 Z" fillRule="evenodd" />
    </svg>
  ),
};

const CK_CSS = `
.jp .ck-hero{padding:88px 0 0}
.jp .ck-grid{display:grid;grid-template-columns:minmax(0,1fr) minmax(400px,460px);border:1px solid var(--line2);margin-top:44px;align-items:start}
.jp .ck-main{padding:44px}
.jp .ck-side{border-left:1px solid var(--line2);position:sticky;top:0}
.jp .ck-eyebrow{font-family:'Geist Mono',monospace;font-size:11px;letter-spacing:.18em;text-transform:uppercase;color:var(--faint);margin:0}
.jp .ck-tier{display:flex;align-items:center;gap:14px;margin-top:18px;color:var(--ink)}
.jp .ck-tier h2{font-family:'Geist Pixel',monospace;font-weight:400;font-size:clamp(28px,3.2vw,40px);line-height:1.1;margin:0}
.jp .ck-tier-sub{font-family:'Geist Mono',monospace;font-size:11.5px;letter-spacing:.05em;color:var(--faint);margin:8px 0 0}
.jp .ck-price{display:flex;align-items:baseline;gap:8px;margin:34px 0 0}
.jp .ck-price b{font-family:'Geist Pixel',monospace;font-weight:400;font-size:clamp(44px,5.4vw,64px);line-height:1;letter-spacing:-.02em}
.jp .ck-price small{font-family:'Geist Mono',monospace;font-size:13px;color:var(--faint);letter-spacing:.04em}
.jp .ck-incl{list-style:none;margin:34px 0 0;padding:0}
.jp .ck-incl li{display:flex;gap:12px;padding:13px 0;border-top:1px solid var(--line2);font-size:15px;color:var(--mute);line-height:1.5}
.jp .ck-incl li:last-child{border-bottom:1px solid var(--line2)}
.jp .ck-incl li i{font-style:normal;color:var(--brand);font-family:'Geist Mono',monospace;font-size:11px;letter-spacing:.1em;padding-top:3px}
.jp .ck-steps{display:grid;grid-template-columns:repeat(3,1fr);gap:0;margin:40px 0 0;border:1px solid var(--line2)}
.jp .ck-step{padding:18px 18px 20px}
.jp .ck-step+.ck-step{border-left:1px solid var(--line2)}
.jp .ck-step b{display:block;font-family:'Geist Mono',monospace;font-size:10.5px;letter-spacing:.18em;color:var(--faint)}
.jp .ck-step span{display:block;margin-top:8px;font-size:13.5px;line-height:1.5;color:var(--mute)}
.jp .ck-step.on b{color:var(--brand)}
.jp .ck-step.on span{color:var(--ink)}
.jp .ck-side-head{display:flex;align-items:center;justify-content:space-between;padding:18px 24px;border-bottom:1px solid var(--line2)}
.jp .ck-side-head h2{font-family:'Geist Mono',monospace;font-size:11px;letter-spacing:.2em;text-transform:uppercase;color:var(--ink);margin:0;font-weight:400}
.jp .ck-side-head span{font-family:'Geist Mono',monospace;font-size:10.5px;letter-spacing:.16em;color:var(--faint)}
.jp .ck-sum{padding:8px 24px 4px}
.jp .ck-row{display:flex;align-items:baseline;justify-content:space-between;gap:16px;padding:12px 0;font-size:13.5px;border-bottom:1px solid var(--line)}
.jp .ck-row span{color:var(--faint)}
.jp .ck-row b{color:var(--ink);font-weight:400;font-family:'Geist Mono',monospace;font-size:12.5px;letter-spacing:.02em}
.jp .ck-row .neg{color:var(--brand)}
.jp .ck-total{display:flex;align-items:flex-end;justify-content:space-between;padding:18px 0 20px}
.jp .ck-total span{font-family:'Geist Mono',monospace;font-size:11px;letter-spacing:.18em;text-transform:uppercase;color:var(--faint)}
.jp .ck-total b{font-family:'Geist Pixel',monospace;font-weight:400;font-size:34px;line-height:1;letter-spacing:-.02em;color:var(--ink)}
.jp .ck-total b small{font-family:'Geist Mono',monospace;font-size:12px;color:var(--faint);margin-left:5px;letter-spacing:.03em}
.jp .ck-code{padding:16px 24px 20px;border-top:1px solid var(--line2)}
.jp .ck-code label{display:block;font-family:'Geist Mono',monospace;font-size:10.5px;letter-spacing:.18em;text-transform:uppercase;color:var(--faint);margin-bottom:9px}
.jp .ck-code-row{display:flex;gap:8px}
.jp .ck-code input{flex:1;min-width:0;background:transparent;border:0;border-bottom:1px solid var(--line2);color:var(--ink);
  font-family:'Geist Mono',monospace;font-size:13px;letter-spacing:.08em;padding:8px 0;outline:none}
.jp .ck-code input::placeholder{color:var(--faint);letter-spacing:.04em}
.jp .ck-code input:focus{border-bottom-color:var(--ink)}
.jp .ck-code .apply{background:transparent;border:1px solid var(--line2);color:var(--mute);font-family:'Geist Mono',monospace;
  font-size:11px;letter-spacing:.12em;text-transform:uppercase;padding:0 14px;cursor:pointer;transition:color .15s,border-color .15s}
.jp .ck-code .apply:hover:not(:disabled){color:var(--ink);border-color:var(--ink)}
.jp .ck-code .apply:disabled{opacity:.45;cursor:not-allowed}
.jp .ck-applied{display:flex;align-items:center;justify-content:space-between;gap:10px}
.jp .ck-applied code{font-family:'Geist Mono',monospace;font-size:12.5px;letter-spacing:.08em;color:var(--brand);overflow:hidden;text-overflow:ellipsis}
.jp .ck-applied button{background:transparent;border:1px solid var(--line2);color:var(--faint);cursor:pointer;padding:4px 9px;
  font-family:'Geist Mono',monospace;font-size:10.5px;letter-spacing:.1em}
.jp .ck-applied button:hover{color:var(--ink);border-color:var(--ink)}
.jp .ck-err{font-size:12.5px;color:#d76b5a;padding-top:8px}
.jp .ck-pick{border-top:1px solid var(--line2);padding:18px 24px 22px}
.jp .ck-pick-head{display:flex;align-items:baseline;justify-content:space-between;gap:12px;margin-bottom:12px}
.jp .ck-pick-head h3{font-family:'Geist Mono',monospace;font-size:11px;letter-spacing:.2em;text-transform:uppercase;color:var(--ink);margin:0;font-weight:400}
.jp .ck-pick-head span{font-family:'Geist Mono',monospace;font-size:10.5px;letter-spacing:.1em;color:var(--faint)}
.jp .ck-search{width:100%;background:transparent;border:1px solid var(--line2);color:var(--ink);padding:9px 11px;margin-bottom:10px;
  font-family:'Geist Mono',monospace;font-size:12px;letter-spacing:.04em;outline:none}
.jp .ck-search:focus{border-color:var(--ink)}
.jp .ck-search::placeholder{color:var(--faint)}
.jp .ck-scroll{max-height:330px;overflow-y:auto;margin:0 -6px;padding:0 6px;scrollbar-width:thin;scrollbar-color:var(--line2) transparent}
.jp .ck-scroll::-webkit-scrollbar{width:6px}
.jp .ck-scroll::-webkit-scrollbar-thumb{background:var(--line2)}
.jp .ck-group{font-family:'Geist Mono',monospace;font-size:10px;letter-spacing:.18em;text-transform:uppercase;color:var(--faint);margin:14px 0 8px}
.jp .ck-group:first-child{margin-top:0}
.jp .ck-coins{display:grid;grid-template-columns:1fr 1fr;gap:6px}
.jp .ck-coin{display:flex;align-items:center;gap:9px;padding:9px 10px;border:1px solid var(--line);background:transparent;
  color:var(--mute);cursor:pointer;text-align:left;transition:border-color .15s,color .15s,background .15s}
.jp .ck-coin:hover{color:var(--ink);border-color:var(--line2)}
.jp .ck-coin[aria-pressed="true"]{color:var(--ink);border-color:var(--ink);background:rgba(255,255,255,.045)}
.jp .ck-coin em{font-style:normal;display:block;font-family:'Geist Mono',monospace;font-size:12px;letter-spacing:.05em;line-height:1.2}
.jp .ck-coin small{display:block;font-family:'Geist Mono',monospace;font-size:9.5px;letter-spacing:.08em;color:var(--faint);
  margin-top:3px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;max-width:88px}
.jp .ck-quote{display:flex;align-items:baseline;justify-content:space-between;gap:12px;margin-top:14px;padding-top:12px;
  border-top:1px solid var(--line);font-size:12.5px;color:var(--faint)}
.jp .ck-quote b{font-family:'Geist Mono',monospace;font-size:13px;color:var(--ink);font-weight:400;letter-spacing:.02em}
.jp .ck-note-inline{margin:26px 0 0;font-size:13px;line-height:1.7;color:var(--faint);max-width:46ch}
.jp .ck-evm{margin:10px 0 0;font-size:11.5px;line-height:1.55;color:var(--faint)}
.jp .ck-evm b{color:var(--mute);font-weight:400}
.jp .ck-cta{border-top:1px solid var(--line2);padding:20px 24px 24px}
.jp .ck-cta .btn{width:100%;justify-content:center;text-align:center}
.jp .ck-fine{display:flex;align-items:center;justify-content:center;gap:7px;margin:13px 0 0;font-size:11.5px;color:var(--faint);text-align:center}
.jp .ck-fine svg{flex:none}
.jp .ck-note{padding:16px 24px;border-top:1px solid var(--line2);font-size:12.5px;line-height:1.6;color:var(--mute)}
.jp .ck-note b{color:var(--ink);font-weight:400}
.jp .ck-qr{display:grid;place-items:center;padding:24px;border-bottom:1px solid var(--line2)}
.jp .ck-qr div{background:#fff;padding:12px;line-height:0}
.jp .ck-qr img{width:186px;height:186px;image-rendering:pixelated}
.jp .ck-send{padding:20px 24px;border-bottom:1px solid var(--line2)}
.jp .ck-send-k{font-family:'Geist Mono',monospace;font-size:10.5px;letter-spacing:.18em;text-transform:uppercase;color:var(--faint);margin:0}
.jp .ck-send-v{display:flex;align-items:center;gap:10px;margin-top:10px;font-family:'Geist Pixel',monospace;font-size:26px;line-height:1.1;letter-spacing:-.01em}
.jp .ck-send-v small{font-family:'Geist Mono',monospace;font-size:11.5px;color:var(--faint);letter-spacing:.06em;margin-left:auto}
.jp .ck-addr{padding:18px 24px;border-bottom:1px solid var(--line2)}
.jp .ck-addr code{display:block;margin-top:10px;font-family:'Geist Mono',monospace;font-size:12.5px;line-height:1.65;color:var(--ink);word-break:break-all}
.jp .ck-addr-row{display:flex;align-items:flex-start;justify-content:space-between;gap:14px}
.jp .ck-mini{background:transparent;border:1px solid var(--line2);color:var(--mute);cursor:pointer;padding:6px 10px;flex:none;
  font-family:'Geist Mono',monospace;font-size:10px;letter-spacing:.12em;text-transform:uppercase;transition:color .15s,border-color .15s}
.jp .ck-mini:hover{color:var(--ink);border-color:var(--ink)}
.jp .ck-meta{padding:4px 24px 8px}
.jp .ck-poll{display:flex;align-items:center;gap:9px;padding:16px 24px;border-top:1px solid var(--line2);
  font-family:'Geist Mono',monospace;font-size:11px;letter-spacing:.1em;color:var(--faint)}
.jp .ck-dot{width:6px;height:6px;border-radius:50%;background:var(--brand);animation:ck-pulse 1.8s ease-in-out infinite}
@keyframes ck-pulse{0%,100%{opacity:.25;transform:scale(.85)}50%{opacity:1;transform:scale(1)}}
.jp .ck-actions{display:flex;gap:8px;padding:16px 24px 22px;border-top:1px solid var(--line2)}
.jp .ck-actions .btn{flex:1;justify-content:center;padding-left:0;padding-right:0}
.jp .ck-skel{padding:44px 24px;display:grid;gap:12px;justify-items:center;text-align:center}
.jp .ck-skel p{margin:0;font-family:'Geist Mono',monospace;font-size:12px;letter-spacing:.1em;color:var(--faint)}
.jp .ck-bar{width:100%;height:2px;background:var(--line2);overflow:hidden;margin-top:6px}
.jp .ck-bar i{display:block;height:100%;width:40%;background:var(--ink);animation:ck-slide 1.3s ease-in-out infinite}
@keyframes ck-slide{0%{transform:translateX(-100%)}100%{transform:translateX(350%)}}


/* pricing vocabulary this page reuses (owned by pricing, mirrored here) */
.jp .pg-head{display:flex;justify-content:space-between;align-items:flex-end;gap:32px;flex-wrap:wrap}
.jp .pg-title{font-family:'Geist Pixel',monospace;font-weight:400;font-size:clamp(38px,5vw,62px);line-height:1.22;margin:0;max-width:18ch}
.jp .pg-note{font-family:'Geist Mono',monospace;font-size:12px;letter-spacing:.06em;color:var(--faint);margin-top:16px}
.jp .sectitle{font-family:'Geist Pixel',monospace;font-weight:400;font-size:clamp(30px,3.8vw,48px);line-height:1.22;margin:10px 0 0}
.jp .lede{color:var(--mute);font-size:15.5px;line-height:1.75;max-width:56ch;margin:16px 0 0}
.jp .paygrid{display:grid;grid-template-columns:minmax(0,1.05fr) minmax(0,1fr);gap:0;border:1px solid var(--line2);margin-top:44px}
.jp .paygrid>div{padding:44px}
.jp .paygrid>div+div{border-left:1px solid var(--line2);display:flex;flex-direction:column;gap:22px;justify-content:space-between}
.jp .paygrid h3{font-family:'Geist Pixel',monospace;font-weight:400;font-size:clamp(24px,2.8vw,34px);line-height:1.3;margin:0 0 14px}
.jp .paygrid p{color:var(--mute);font-size:15px;line-height:1.75;max-width:44ch;margin:0}
.jp .paygrid p b{color:var(--ink);font-weight:500}
.jp .pay-k{font-family:'Geist Mono',monospace;font-size:11px;letter-spacing:.18em;text-transform:uppercase;color:var(--faint)}
.jp .coins{display:flex;flex-wrap:wrap;gap:8px}
.jp .coin{border:1px solid var(--line);padding:11px 15px;font-family:'Geist Mono',monospace;font-size:12px;letter-spacing:.1em;color:var(--mute)}
@media(max-width:900px){
  .jp .paygrid{grid-template-columns:1fr}
  .jp .paygrid>div{padding:28px}
  .jp .paygrid>div+div{border-left:0;border-top:1px solid var(--line2)}
}

/* success: the receipt tears along its perforation */
.jp .ck-done{padding:88px 0 0}
.jp .ck-done-head{text-align:center;max-width:640px;margin:0 auto}
.jp .ck-done-head h1{font-family:'Geist Pixel',monospace;font-weight:400;font-size:clamp(34px,4.4vw,54px);line-height:1.18;margin:14px 0 0}
.jp .ck-done-head p{color:var(--mute);font-size:15.5px;line-height:1.7;margin:14px 0 0}
.jp .ck-receipt{display:block;width:100%;max-width:540px;margin:48px auto 0;position:relative}
.jp .ck-receipt-half{display:block;width:100%;background:#0b0c0b;border:1px solid var(--line2)}
.jp .ck-receipt-top{padding:26px 28px 20px;border-bottom:0;transition:transform .95s cubic-bezier(.16,1,.3,1),box-shadow .95s cubic-bezier(.16,1,.3,1)}
.jp .ck-receipt-bot{padding:32px 28px 26px;position:relative;transition:transform .95s cubic-bezier(.16,1,.3,1),box-shadow .95s cubic-bezier(.16,1,.3,1)}
.jp .ck-receipt-seam{position:relative;border-top:1px dashed rgba(232,231,225,.3);transition:border-color .4s}
.jp .ck-receipt-seam::before,.jp .ck-receipt-seam::after{content:'';position:absolute;top:-9px;width:18px;height:18px;border-radius:50%;
  background:var(--bg);border:1px solid var(--line2)}
.jp .ck-receipt-seam::before{left:-10px}
.jp .ck-receipt-seam::after{right:-10px}
.jp .ck-receipt.split .ck-receipt-top{transform:translateY(-14px) rotate(-.55deg);box-shadow:0 28px 64px rgba(0,0,0,.6)}
.jp .ck-receipt.split .ck-receipt-bot{transform:translateY(14px) rotate(.55deg);box-shadow:0 28px 64px rgba(0,0,0,.6)}
.jp .ck-receipt.split .ck-receipt-seam{border-color:transparent}
.jp .ck-receipt-head{display:flex;align-items:flex-start;justify-content:space-between;gap:16px}
.jp .ck-receipt-brand{display:flex;align-items:center;gap:9px;color:var(--ink);font-size:14px;letter-spacing:-.01em}
.jp .ck-receipt-brand b{font-weight:500}
.jp .ck-receipt-ref{font-family:'Geist Mono',monospace;font-size:10px;letter-spacing:.14em;color:var(--faint);text-align:right;line-height:1.7}
.jp .ck-receipt-plan{display:flex;align-items:baseline;justify-content:space-between;gap:16px;margin-top:26px}
.jp .ck-receipt-plan b{font-family:'Geist Pixel',monospace;font-weight:400;font-size:26px;line-height:1.1}
.jp .ck-receipt-plan span{font-family:'Geist Mono',monospace;font-size:11.5px;color:var(--faint);letter-spacing:.06em}
.jp .ck-receipt-line{display:flex;align-items:baseline;justify-content:space-between;gap:14px;padding:11px 0;
  border-top:1px solid var(--line);font-size:13px;color:var(--faint)}
.jp .ck-receipt-line b{color:var(--ink);font-weight:400;font-family:'Geist Mono',monospace;font-size:12.5px}
.jp .ck-receipt-total{display:flex;align-items:flex-end;justify-content:space-between;padding-top:14px;border-top:1px solid var(--line2);margin-top:6px}
.jp .ck-receipt-total span{font-family:'Geist Mono',monospace;font-size:10.5px;letter-spacing:.18em;text-transform:uppercase;color:var(--faint)}
.jp .ck-receipt-total b{font-family:'Geist Pixel',monospace;font-weight:400;font-size:32px;line-height:1;letter-spacing:-.02em}
.jp .ck-receipt-stamp{position:absolute;left:50%;top:0;z-index:2;background:#0b0c0b;border:1.5px solid var(--brand);
  color:var(--brand);padding:8px 18px;font-family:'Geist Mono',monospace;font-size:11px;letter-spacing:.3em;
  text-transform:uppercase;transform:translate(-50%,-50%) rotate(-7deg) scale(.8);opacity:0;
  transition:opacity .5s .6s,transform .5s .6s}
.jp .ck-receipt.split .ck-receipt-stamp{opacity:1;transform:translate(-50%,-50%) rotate(-7deg) scale(1)}
.jp .ck-receipt-foot{margin-top:22px;text-align:center;font-family:'Geist Mono',monospace;font-size:11px;letter-spacing:.1em;color:var(--faint)}
.jp .ck-done-actions{display:flex;gap:10px;justify-content:center;flex-wrap:wrap;margin-top:34px}
@media (prefers-reduced-motion:reduce){
  .jp .ck-receipt-top,.jp .ck-receipt-bot{transition:none}
  .jp .ck-receipt.split .ck-receipt-top,.jp .ck-receipt.split .ck-receipt-bot{transform:none}
  .jp .ck-dot{animation:none;opacity:1}
  .jp .ck-bar i{animation:none;width:100%}
}
@media(max-width:980px){
  .jp .ck-grid{grid-template-columns:1fr}
  /* on a phone the payment sheet comes first: the recap is inside it anyway */
  .jp .ck-side{border-left:0;border-top:1px solid var(--line2);position:static;order:1}
  .jp .ck-main{order:2;border-top:1px solid var(--line2)}
  .jp .ck-main{padding:28px}
  .jp .ck-scroll{max-height:none}
  .jp .ck-steps{grid-template-columns:1fr}
  .jp .ck-step+.ck-step{border-left:0;border-top:1px solid var(--line2)}
}
@media(max-width:560px){
  .jp .ck-coins{grid-template-columns:1fr}
  .jp .ck-receipt-top,.jp .ck-receipt-bot{padding-left:20px;padding-right:20px}
}
`;

function DocTitle({ t }: { t: string }) {
  useDocTitle(t);
  return null;
}

const Shield = () => (
  <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.6" aria-hidden="true">
    <path d="M12 3l7 3v6c0 4.2-2.9 7.6-7 9-4.1-1.4-7-4.8-7-9V6l7-3z" />
  </svg>
);

type Status = 'idle' | 'creating' | 'awaiting' | 'error' | 'success';

export default function CheckoutPage() {
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const { user, profile, refreshProfile } = useAuth();

  const [status, setStatus] = useState<Status>('idle');
  const [error, setError] = useState('');
  const [discountCode, setDiscountCode] = useState('');
  const [discountResult, setDiscountResult] = useState<any>(null);
  const [discountLoading, setDiscountLoading] = useState(false);
  const [discountError, setDiscountError] = useState('');
  const [redeeming, setRedeeming] = useState(false);
  const [coins, setCoins] = useState<PaygateCoin[]>([]);
  const [coinId, setCoinId] = useState('');
  const [search, setSearch] = useState('');
  const [quote, setQuote] = useState<{ amountCoin: number | null } | null>(null);
  const [quoting, setQuoting] = useState(false);
  const [pay, setPay] = useState<PaygateAddress | null>(null);
  const [orderId, setOrderId] = useState('');
  const [checking, setChecking] = useState(false);
  const [copied, setCopied] = useState<'address' | 'amount' | null>(null);
  const [split, setSplit] = useState(false);
  const activatingRef = useRef(false);

  const planId = searchParams.get('plan') || '';
  const billing = searchParams.get('billing') || 'monthly';
  const sessionId = searchParams.get('sessionId');

  const meta = PLAN_META[planId];
  const amount = PLAN_AMOUNTS[planId]?.[billing] ?? 0;
  const isAdmin = profile?.is_admin === true;
  const discountPrice = discountResult?.valid ? discountResult.price : null;
  const adminFree = isAdmin && planId === 'supporter-plus' && billing === 'weekly';
  const finalAmount = adminFree ? 0 : discountPrice != null ? discountPrice : amount;

  const selected = coins.find((c) => c.id === coinId) || null;
  const ticker = selected ? selected.ticker.toUpperCase() : 'CRYPTO';

  useEffect(() => {
    if (!user) {
      navigate('/auth?redirect=' + encodeURIComponent(`/checkout?plan=${planId}&billing=${billing}`));
      return;
    }
    if (!PLAN_META[planId]) navigate('/pricing');
  }, [user, planId, billing, navigate]);

  useEffect(() => {
    if (sessionId && status === 'idle') {
      setStatus('success');
      if (!activatingRef.current && planId && user?.id) {
        activatingRef.current = true;
        supabase.functions
          .invoke('subscription-manager/activate', {
            body: { user_id: user.id, plan_type: planId, billing_period: billing },
          })
          .then(({ error: fnError }) => {
            if (fnError) console.error('Activation fallback failed:', fnError);
            refreshProfile();
          });
      }
    }
  }, [sessionId, status, planId, billing, user?.id]);

  useEffect(() => {
    if (!user || finalAmount === 0) return;
    listPaygateCoins()
      .then((list) => {
        setCoins(list);
        setCoinId((current) => (current && list.some((c) => c.id === current) ? current : list[0]?.id || ''));
      })
      .catch(() => setCoins([]));
  }, [user, finalAmount]);

  useEffect(() => {
    if (!selected || finalAmount <= 0) {
      setQuote(null);
      return;
    }
    let live = true;
    setQuoting(true);
    quotePaygate(selected.id, finalAmount)
      .then((q) => live && setQuote({ amountCoin: q.amountCoin }))
      .catch(() => live && setQuote(null))
      .finally(() => live && setQuoting(false));
    return () => {
      live = false;
    };
  }, [selected?.id, finalAmount]);

  useEffect(() => {
    if (status !== 'awaiting' || !orderId || !user) return;
    const timer = window.setInterval(() => {
      readPaymentStatus(orderId, user.id)
        .then((state) => {
          if (state === 'completed') {
            setStatus('success');
            refreshProfile();
          }
        })
        .catch(() => {});
    }, 8000);
    return () => window.clearInterval(timer);
  }, [status, orderId, user]);

  useEffect(() => {
    if (status !== 'success') return;
    setSplit(false);
    const t = window.setTimeout(() => setSplit(true), 260);
    return () => window.clearTimeout(t);
  }, [status]);

  const groups = useMemo(() => {
    const q = search.trim().toLowerCase();
    const filtered = coins.filter((c) => {
      if (!q) return true;
      return (
        c.ticker.toLowerCase().includes(q) ||
        c.coin.toLowerCase().includes(q) ||
        (NETWORK_LABEL[c.network] || c.network).toLowerCase().includes(q)
      );
    });
    const map = new Map<string, PaygateCoin[]>();
    for (const c of filtered) {
      const label = NETWORK_LABEL[c.network] || c.network.toUpperCase();
      const list = map.get(label) || [];
      list.push(c);
      map.set(label, list);
    }
    return Array.from(map.entries());
  }, [coins, search]);

  async function applyDiscountCode() {
    if (!discountCode.trim()) return;
    setDiscountLoading(true);
    setDiscountError('');
    setDiscountResult(null);
    try {
      const { data, error: fnError } = await supabase.functions.invoke('validate-discount', {
        body: { code: discountCode.trim(), plan_type: planId, billing_period: billing },
      });
      if (fnError) throw new Error(fnError.message);
      if (!data.valid) {
        setDiscountError(data.error || 'That code is not valid for this plan.');
        return;
      }
      setDiscountResult(data);
    } catch (err: any) {
      setDiscountError(err.message || 'Could not check that code.');
    } finally {
      setDiscountLoading(false);
    }
  }

  async function redeemFreeCode() {
    if (!user || !discountResult) return;
    setRedeeming(true);
    setError('');
    try {
      const { data, error: fnError } = await supabase.functions.invoke('redeem-code', {
        body: { code: discountResult.code },
      });
      if (fnError) throw new Error(fnError.message);
      if (!data.success) throw new Error(data.error || 'Failed to activate plan');
      setStatus('success');
      refreshProfile();
    } catch (err: any) {
      setError(err.message || 'Failed to activate plan');
      setStatus('error');
    } finally {
      setRedeeming(false);
    }
  }

  async function startPayment() {
    if (!user || !meta || !amount) return;
    if (discountResult?.valid && discountResult.price === 0) {
      await redeemFreeCode();
      return;
    }

    setError('');

    if (finalAmount === 0) {
      setStatus('success');
      supabase.functions
        .invoke('subscription-manager/activate', {
          body: { user_id: user.id, plan_type: planId, billing_period: billing },
        })
        .catch((err) => console.error('Admin free activation failed:', err));
      refreshProfile();
      return;
    }

    if (!selected) {
      setError('Pick a coin first.');
      return;
    }

    setStatus('creating');
    const reference = `${planId}_${billing}_${user.id}_${Date.now()}`;
    setOrderId(reference);
    try {
      const intent = await createPaygateAddress({
        id: selected.id,
        orderId: reference,
        amountUsd: finalAmount,
      });
      setPay(intent);
      setStatus('awaiting');
    } catch (err: any) {
      // Some coins cannot mint a receiving address right now; hand the order to
      // PayGate's hosted page instead of dead-ending the customer.
      console.warn('PayGate address minting failed, falling back to hosted mode:', err);
      try {
        const hosted = await createPaygateHosted({ orderId: reference, amountUsd: finalAmount });
        window.location.assign(hosted.url);
      } catch (hostedError: any) {
        setError(hostedError.message || 'Could not reach the payment provider.');
        setStatus('error');
      }
    }
  }

  async function startHosted() {
    if (!user) return;
    setStatus('creating');
    try {
      const reference = `${planId}_${billing}_${user.id}_${Date.now()}`;
      setOrderId(reference);
      const hosted = await createPaygateHosted({ orderId: reference, amountUsd: finalAmount });
      window.location.assign(hosted.url);
    } catch (err: any) {
      setError(err.message || 'Could not reach the payment provider.');
      setStatus('error');
    }
  }

  async function checkPayment() {
    if (!orderId || !user) return;
    setChecking(true);
    try {
      const state = await readPaymentStatus(orderId, user.id);
      if (state === 'completed') {
        setStatus('success');
        refreshProfile();
      }
    } finally {
      setChecking(false);
    }
  }

  function copy(text: string, which: 'address' | 'amount') {
    navigator.clipboard?.writeText(text).then(() => {
      setCopied(which);
      window.setTimeout(() => setCopied(null), 1600);
    });
  }

  const header = (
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
          <Link to="/pricing" className="btn btn-d btn-nav">Back</Link>
          <Link to="/dashboard" className="btn btn-w btn-nav">Dashboard</Link>
        </div>
      </nav>
    </header>
  );

  if (!meta || !user) {
    return (
      <div className="jp">
        <style>{LANDING_CSS}</style>
        <style>{CK_CSS}</style>
        <DocTitle t="Checkout" />
        {header}
      </div>
    );
  }

  const features = FEATURES[planId] || [];
  const totalLabel = finalAmount === 0 ? 'Free' : `$${finalAmount}`;
  const totalSuffix = finalAmount === 0 ? '' : PER[billing as 'weekly'] || '';

  if (status === 'success') {
    const paidWith = pay ? formatCoinAmount(pay.amountCoin, pay.ticker) : '';
    return (
      <div className="jp">
        <style>{LANDING_CSS}</style>
        <style>{CK_CSS}</style>
        <DocTitle t="Payment received" />
        {header}
        <main className="ck-done">
          <div className="wrap">
            <div className="ck-done-head">
              <p className="sectag" style={{ justifyContent: 'center' }}>// Paid //</p>
              <h1>Payment received.</h1>
              <p>
                {finalAmount === 0
                  ? `Your ${meta.name} plan is active. Nothing was charged.`
                  : `Your ${meta.name} plan is active. A receipt is on its way to your inbox.`}
              </p>
            </div>

            <div className={`ck-receipt${split ? ' split' : ''}`} role="status" aria-live="polite">
              <div className="ck-receipt-half ck-receipt-top">
                <div className="ck-receipt-head">
                  <span className="ck-receipt-brand">
                    <PixelMark size={20} />
                    <b>SquidCloud</b>
                  </span>
                  <span className="ck-receipt-ref">
                    RECEIPT
                    <br />
                    #{(orderId || sessionId || 'squidcloud').slice(-10)}
                  </span>
                </div>
                <div className="ck-receipt-plan">
                  <b>{meta.name}</b>
                  <span>{BILLING_LABEL[billing] || 'Monthly'}</span>
                </div>
              </div>

              <div className="ck-receipt-seam" aria-hidden="true" />

              <div className="ck-receipt-half ck-receipt-bot">
                {pay && (
                  <div className="ck-receipt-line">
                    <span>Paid with</span>
                    <b style={{ display: 'inline-flex', alignItems: 'center', gap: 7 }}>
                      <CryptoMark ticker={pay.ticker} size={14} />
                      {paidWith}
                    </b>
                  </div>
                )}
                <div className="ck-receipt-line">
                  <span>Settled by</span>
                  <b>PayGate.to</b>
                </div>
                <div className="ck-receipt-line">
                  <span>Status</span>
                  <b style={{ color: 'var(--brand)' }}>Active</b>
                </div>
                <div className="ck-receipt-total">
                  <span>Total paid</span>
                  <b>{finalAmount === 0 ? 'Free' : `$${finalAmount}`}</b>
                </div>
                <span className="ck-receipt-stamp">Paid</span>
              </div>
            </div>

            <p className="ck-receipt-foot">Sealed on your device · settled on-chain · cancel anytime</p>

            <div className="ck-done-actions">
              <button type="button" className="btn btn-w" onClick={() => navigate('/dashboard')} autoFocus>
                Go to dashboard
              </button>
              <Link className="btn btn-d" to="/pricing">Back to pricing</Link>
            </div>
          </div>
        </main>
        <footer>
          <div className="wrap">
            <div className="foot-base">
              <span>© 2026 SquidCloud</span>
              <span>Sealed on your device. Open to audit.</span>
              <span className="right">Settled by PayGate.to</span>
            </div>
          </div>
        </footer>
      </div>
    );
  }

  const step = status === 'awaiting' ? 2 : 1;
  const selectedIsEvm = selected ? EVM_NETWORKS.has(selected.network) : false;

  return (
    <div className="jp">
      <style>{LANDING_CSS}</style>
      <style>{CK_CSS}</style>
      <DocTitle t="Checkout" />
      {header}

      <main>
        <section className="ck-hero">
          <div className="wrap">
            <p className="sectag">// Checkout //</p>
            <div className="pg-head">
              <h1 className="pg-title">Settle it on-chain.</h1>
            </div>
            <p className="pg-note">
              No card, no signup with the gateway · pick a coin, send the amount, the plan activates itself
            </p>

            <div className="ck-grid">
              <div className="ck-main">
                <p className="ck-eyebrow">{finalAmount === 0 ? 'Included' : 'You are buying'}</p>
                <div className="ck-tier">
                  <span style={{ color: 'var(--brand)' }}>{TIER_MARK[meta.tier]}</span>
                  <div>
                    <h2>{meta.name}</h2>
                    <p className="ck-tier-sub">{meta.blurb} · {BILLING_LABEL[billing] || 'Monthly'} billing</p>
                  </div>
                </div>

                <div className="ck-price">
                  <b>{totalLabel}</b>
                  {totalSuffix && <small>{totalSuffix}</small>}
                </div>

                <ul className="ck-incl">
                  {features.map((f) => (
                    <li key={f}>
                      <i>+</i>
                      <span>{f}</span>
                    </li>
                  ))}
                </ul>

                <div className="ck-steps">
                  <div className={`ck-step${step >= 1 ? ' on' : ''}`}>
                    <b>01</b>
                    <span>Choose the coin you want to spend.</span>
                  </div>
                  <div className={`ck-step${step >= 2 ? ' on' : ''}`}>
                    <b>02</b>
                    <span>Send the exact amount to your own address.</span>
                  </div>
                  <div className="ck-step">
                    <b>03</b>
                    <span>The plan turns on when the chain confirms.</span>
                  </div>
                </div>

                <p className="ck-note-inline">
                  Your subscription starts the moment the chain confirms. Cancel anytime, no lock-in.
                </p>
              </div>

              <aside className="ck-side" aria-label="Order">
                <div className="ck-side-head">
                  <h2>{status === 'awaiting' ? 'Send payment' : 'Order'}</h2>
                  <span>{status === 'awaiting' ? '02 / 03' : '01 / 03'}</span>
                </div>

                {adminFree && (
                  <div className="ck-note">
                    <b>Admin:</b> Supporter+ Weekly is free on this account — no payment step.
                  </div>
                )}

                {status === 'idle' || status === 'error' ? (
                  <>
                    <div className="ck-sum">
                      <div className="ck-row">
                        <span>Plan</span>
                        <b>{meta.name}</b>
                      </div>
                      <div className="ck-row">
                        <span>Billing</span>
                        <b>{BILLING_LABEL[billing] || 'Monthly'}</b>
                      </div>
                      {discountResult && discountResult.price > 0 && (
                        <>
                          <div className="ck-row">
                            <span>Original</span>
                            <b>${discountResult.original_amount}</b>
                          </div>
                          <div className="ck-row">
                            <span>Discount</span>
                            <b className="neg">-{discountResult.discount_percent}%</b>
                          </div>
                        </>
                      )}
                      <div className="ck-total">
                        <span>Total</span>
                        <b>
                          {totalLabel}
                          {totalSuffix && <small>{totalSuffix}</small>}
                        </b>
                      </div>
                    </div>

                    <div className="ck-code">
                      <label htmlFor="ck-code">Discount code</label>
                      {!discountResult ? (
                        <div className="ck-code-row">
                          <input
                            id="ck-code"
                            placeholder="Enter code"
                            value={discountCode}
                            onChange={(e) => setDiscountCode(e.target.value.toUpperCase())}
                            onKeyDown={(e) => e.key === 'Enter' && applyDiscountCode()}
                            autoComplete="off"
                            spellCheck={false}
                          />
                          <button
                            type="button"
                            className="apply"
                            onClick={applyDiscountCode}
                            disabled={discountLoading || !discountCode.trim()}
                          >
                            {discountLoading ? '…' : 'Apply'}
                          </button>
                        </div>
                      ) : (
                        <div className="ck-applied">
                          <code>{discountResult.code}</code>
                          <button
                            type="button"
                            onClick={() => {
                              setDiscountResult(null);
                              setDiscountCode('');
                              setDiscountError('');
                            }}
                          >
                            Remove
                          </button>
                        </div>
                      )}
                      {discountError && <p className="ck-err">{discountError}</p>}
                    </div>

                    {finalAmount > 0 && (
                      <div className="ck-pick">
                        <div className="ck-pick-head">
                          <h3>Pay with</h3>
                          <span>{coins.length ? `${coins.length} coins` : 'loading'}</span>
                        </div>

                        {coins.length > 8 && (
                          <input
                            className="ck-search"
                            placeholder="Search coin or network"
                            value={search}
                            onChange={(e) => setSearch(e.target.value)}
                            spellCheck={false}
                            autoComplete="off"
                            aria-label="Search coins"
                          />
                        )}

                        <div className="ck-scroll">
                          {groups.map(([label, list]) => (
                            <div key={label}>
                              <p className="ck-group">{label}</p>
                              <div className="ck-coins" role="group" aria-label={label}>
                                {list.map((c) => (
                                  <button
                                    key={c.id}
                                    type="button"
                                    className="ck-coin"
                                    aria-pressed={c.id === coinId}
                                    onClick={() => setCoinId(c.id)}
                                  >
                                    <CryptoMark ticker={c.ticker} logo={c.logo} size={20} />
                                    <span style={{ minWidth: 0 }}>
                                      <em>{c.ticker.toUpperCase()}</em>
                                      <small>{NETWORK_LABEL[c.network] || c.network}</small>
                                    </span>
                                  </button>
                                ))}
                              </div>
                            </div>
                          ))}
                          {!groups.length && (
                            <p className="ck-group" style={{ textTransform: 'none', letterSpacing: '.02em' }}>
                              {coins.length ? 'No coin matches that search.' : 'Fetching the coin list…'}
                            </p>
                          )}
                        </div>

                        <div className="ck-quote">
                          <span>{quoting ? 'Getting rate…' : 'You send about'}</span>
                          <b>{quote ? formatCoinAmount(quote.amountCoin, selected?.ticker || '') : '—'}</b>
                        </div>

                        {selectedIsEvm && (
                          <p className="ck-evm">
                            <b>One address, every EVM chain.</b> Ethereum, BNB Chain, Polygon, Arbitrum,
                            Base, Optimism, Avalanche, Linea and Monad all receive at the same 0x address.
                          </p>
                        )}
                      </div>
                    )}

                    {status === 'error' && <div className="ck-note" role="alert">{error}</div>}

                    <div className="ck-cta">
                      <button
                        type="button"
                        className="btn btn-w"
                        onClick={startPayment}
                        disabled={redeeming || (finalAmount > 0 && !selected)}
                      >
                        {redeeming
                          ? 'Activating…'
                          : finalAmount === 0
                            ? 'Activate free'
                            : `Pay $${finalAmount} in ${ticker}`}
                      </button>
                      {finalAmount > 0 && (
                        <button
                          type="button"
                          className="ck-mini"
                          onClick={startHosted}
                        >
                          Or pay on PayGate&apos;s secure multi-coin page
                        </button>
                      )}
                      <p className="ck-fine">
                        <Shield /> Settled by PayGate.to · no account with the gateway · crypto only
                      </p>
                    </div>
                  </>
                ) : status === 'creating' ? (
                  <div className="ck-skel" role="status" aria-live="polite">
                    <p>Reserving a {ticker} address…</p>
                    <div className="ck-bar">
                      <i />
                    </div>
                  </div>
                ) : (
                  pay && (
                    <>
                      <div className="ck-qr">
                        <div>
                          <img src={pay.qrUrl} alt={`${pay.ticker.toUpperCase()} payment QR code`} />
                        </div>
                      </div>

                      <div className="ck-send">
                        <p className="ck-send-k">Send exactly</p>
                        <div className="ck-send-v">
                          <CryptoMark ticker={pay.ticker} size={26} />
                          {formatCoinAmount(pay.amountCoin, pay.ticker)}
                          <small>${pay.amountUsd.toFixed(2)}</small>
                        </div>
                      </div>

                      <div className="ck-addr">
                        <div className="ck-addr-row">
                          <div>
                            <p className="ck-send-k">To this address</p>
                            <code>{pay.address}</code>
                          </div>
                          <button type="button" className="ck-mini" onClick={() => copy(pay.address, 'address')}>
                            {copied === 'address' ? 'Copied' : 'Copy'}
                          </button>
                        </div>
                      </div>

                      <div className="ck-meta">
                        <div className="ck-row">
                          <span>Network</span>
                          <b>{NETWORK_LABEL[pay.network] || pay.network.toUpperCase()}</b>
                        </div>
                        <div className="ck-row">
                          <span>Coin</span>
                          <b style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
                            <CryptoMark ticker={pay.ticker} size={13} />
                            {pay.ticker.toUpperCase()}
                          </b>
                        </div>
                        <div className="ck-row" style={{ borderBottom: 0 }}>
                          <span>Reference</span>
                          <b>#{orderId.slice(-10)}</b>
                        </div>
                      </div>

                      <div className="ck-poll">
                        <span className="ck-dot" />
                        Watching the chain — activates automatically
                      </div>

                      <div className="ck-actions">
                        <button type="button" className="btn btn-d" onClick={checkPayment} disabled={checking}>
                          {checking ? 'Checking…' : 'Check now'}
                        </button>
                        <button
                          type="button"
                          className="btn btn-d"
                          onClick={() => {
                            setStatus('idle');
                            setPay(null);
                            setOrderId('');
                          }}
                        >
                          Change coin
                        </button>
                      </div>

                      <p className="ck-fine" style={{ padding: '0 24px 22px', margin: 0 }}>
                        <Shield /> Send only {pay.ticker.toUpperCase()} on{' '}
                        {(NETWORK_LABEL[pay.network] || pay.network).toUpperCase()} — other assets are lost.
                      </p>
                    </>
                  )
                )}
              </aside>
            </div>
          </div>
        </section>

        <section className="secwrap vlines" id="how">
          <div className="wrap">
            <div>
              <p className="sectag">// Payments //</p>
              <h2 className="sectitle">Nothing is held in between.</h2>
              <p className="lede">
                PayGate.to issues a one-off receiving address per order. Crypto lands straight in the merchant
                wallet, the callback flips your plan, and the receipt lands in your inbox.
              </p>
            </div>
            <div className="paygrid">
              <div>
                <h3>Straight to the wallet.</h3>
                <p>
                  No custodial balance, no invoice to chase. Your transaction is forwarded on-chain to the
                  merchant address as soon as it confirms, and <b>nothing about your identity</b> travels with it.
                </p>
              </div>
              <div>
                <span className="pay-k">Accepted</span>
                <div className="coins">
                  {['BTC', 'ETH', 'USDT', 'USDC', 'SOL'].map((c) => (
                    <span className="coin" key={c}>{c}</span>
                  ))}
                </div>
                <span className="pg-note" style={{ marginTop: 0 }}>and every major chain · settled on-chain</span>
              </div>
            </div>
          </div>
        </section>
      </main>

      <footer>
        <div className="wrap">
          <div className="foot-base">
            <span>© 2026 SquidCloud</span>
            <span>Sealed on your device. Open to audit.</span>
            <span className="right">Settled by PayGate.to</span>
          </div>
        </div>
      </footer>
    </div>
  );
}
