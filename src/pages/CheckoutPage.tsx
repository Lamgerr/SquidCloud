import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { useAuth } from '@/contexts/AuthContext';
import { supabase } from '@/integrations/supabase/client';
import { LANDING_CSS, PER, PixelMark, REPO } from '@/pages/Index';
import { useDocTitle } from '@/components/custom/squid-app';
import { CryptoMark } from '@/components/crypto/CryptoMark';
import { PaymentGuard } from '@/components/PaymentGuard';
import { PaymentQr } from '@/components/PaymentQr';
import {
  listPaygateCoins, createPaygateAddress, readPaymentStatus,
  formatCoinAmount, PaygateError,
  type PaygateCoin, type PaygateAddress,
} from '@/lib/paygate';
import {
  detectProvider, resolveProvider, requestAccounts, sendFromWallet, signWalletLink,
  explorerTxUrl, walletPaymentFor,
  type WalletPayment,
} from '@/lib/wallet';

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

const PLAN_META: Record<string, { name: string; tier: 'supporter' | 'plus'; blurb: string }> = {
  supporter: { name: 'Supporter', tier: 'supporter', blurb: 'For serious creators' },
  'supporter-plus': { name: 'Supporter+', tier: 'plus', blurb: 'For power users & teams' },
};

const PLAN_AMOUNTS: Record<string, Record<string, number>> = {
  supporter: { weekly: 0.75, monthly: 4, annual: 32 },
  'supporter-plus': { weekly: 1.89, monthly: 10, annual: 80 },
};

const BILLING_LABEL: Record<string, string> = { weekly: 'Weekly', monthly: 'Monthly', annual: 'Annual' };

/* Chips above the full list: the coins people actually reach for. Missing ids
   are skipped, so the row adapts to whatever the gateway still offers. */
const POPULAR_IDS = [
  'btc', 'eth', 'erc20/usdt', 'erc20/usdc', 'trc20/usdt', 'sol/sol',
  'xrp', 'ltc', 'doge', 'bch', 'ton/usdt', 'zec',
];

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
.jp .ck{padding:38px 0 90px}
.jp .ck-wrap{width:min(920px,calc(100% - 36px));margin:0 auto}
.jp .ck-top{display:flex;align-items:center;justify-content:space-between;gap:16px;padding-bottom:16px}
.jp .ck-top a{font-family:'Geist Mono',monospace;font-size:11px;letter-spacing:.14em;text-transform:uppercase;color:var(--faint);text-decoration:none}
.jp .ck-top a:hover{color:var(--ink)}
.jp .ck-top h1{font-family:'Geist Pixel',monospace;font-weight:400;font-size:17px;letter-spacing:-.01em;margin:0}
.jp .ck-top-total{font-family:'Geist Pixel',monospace;font-size:19px;letter-spacing:-.01em}
.jp .ck-top-total small{font-family:'Geist Mono',monospace;font-size:11px;color:var(--faint);margin-left:4px}
.jp .ck-sheet{display:grid;grid-template-columns:minmax(0,290px) minmax(0,1fr);border:1px solid var(--line2)}
.jp .ck-sum{padding:20px;border-right:1px solid var(--line2)}
.jp .ck-line{display:flex;align-items:baseline;justify-content:space-between;gap:14px;padding:9px 0;font-size:12.5px;
  color:var(--faint);border-bottom:1px solid var(--line)}
.jp .ck-line b{color:var(--ink);font-weight:400;font-family:'Geist Mono',monospace;font-size:12px}
.jp .ck-line .neg{color:var(--brand)}
.jp .ck-line-total{border-bottom:0;padding:14px 0 0;align-items:flex-end}
.jp .ck-line-total span{font-family:'Geist Mono',monospace;font-size:10px;letter-spacing:.18em;text-transform:uppercase}
.jp .ck-line-total b{font-family:'Geist Pixel',monospace;font-size:26px;line-height:1;letter-spacing:-.02em}
.jp .ck-line-total b small{font-family:'Geist Mono',monospace;font-size:11px;color:var(--faint);margin-left:4px}
.jp .ck-code-toggle{align-self:flex-start;margin-top:16px;padding:0 0 2px;background:none;border:0;border-bottom:1px solid var(--line2);
  font-family:'Geist Mono',monospace;font-size:10.5px;letter-spacing:.12em;text-transform:uppercase;color:var(--mute);cursor:pointer}
.jp .ck-code-toggle:hover{color:var(--ink);border-bottom-color:var(--ink)}
.jp .ck-code-row{display:flex;gap:6px;margin-top:10px}
.jp .ck-code-row input{flex:1;min-width:0;background:transparent;border:1px solid var(--line2);color:var(--ink);padding:7px 9px;
  font-family:'Geist Mono',monospace;font-size:12px;letter-spacing:.08em;outline:none}
.jp .ck-code-row input:focus{border-color:var(--ink)}
.jp .ck-code-row input::placeholder{color:var(--faint);letter-spacing:.04em}
.jp .ck-code-row button{background:transparent;border:1px solid var(--line2);color:var(--mute);padding:0 11px;cursor:pointer;
  font-family:'Geist Mono',monospace;font-size:10.5px;letter-spacing:.1em;text-transform:uppercase}
.jp .ck-code-row button:hover:not(:disabled){color:var(--ink);border-color:var(--ink)}
.jp .ck-code-row button:disabled{opacity:.45;cursor:not-allowed}
.jp .ck-applied{display:flex;align-items:center;justify-content:space-between;gap:10px;margin-top:10px}
.jp .ck-applied code{font-family:'Geist Mono',monospace;font-size:12px;letter-spacing:.08em;color:var(--brand);overflow:hidden;text-overflow:ellipsis}
.jp .ck-applied button{background:transparent;border:1px solid var(--line2);color:var(--faint);cursor:pointer;padding:3px 8px;
  font-family:'Geist Mono',monospace;font-size:10px;letter-spacing:.1em}
.jp .ck-applied button:hover{color:var(--ink);border-color:var(--ink)}
.jp .ck-err{margin:8px 0 0;font-size:12px;line-height:1.5;color:#c96450}
.jp .ck-pay{padding:20px}
.jp .ck-pay-head{display:flex;align-items:baseline;justify-content:space-between;gap:12px;margin-bottom:12px}
.jp .ck-pay-head h2{font-family:'Geist Mono',monospace;font-size:10.5px;letter-spacing:.2em;text-transform:uppercase;
  color:var(--ink);margin:0;font-weight:400}
.jp .ck-refresh{font-family:'Geist Mono',monospace;font-size:10px;letter-spacing:.1em;text-transform:uppercase;color:var(--faint);
  background:transparent;border:1px solid var(--line2);padding:4px 9px;cursor:pointer;transition:color .15s,border-color .15s}
.jp .ck-refresh:hover:not(:disabled){color:var(--ink);border-color:var(--ink)}
.jp .ck-refresh:disabled{opacity:.55;cursor:default}
.jp .ck-chips{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:6px}
.jp .ck-chip{display:flex;align-items:center;gap:8px;padding:9px 10px;border:1px solid var(--line);background:transparent;
  color:var(--mute);cursor:pointer;text-align:left;transition:border-color .15s,color .15s,background .15s}
.jp .ck-chip:hover:not(:disabled){color:var(--ink);border-color:var(--line2)}
.jp .ck-chip:disabled{opacity:.4;cursor:not-allowed}
.jp .ck-chip:disabled em{text-decoration:line-through;text-decoration-color:var(--faint)}
.jp .ck-chip[aria-pressed="true"]{color:var(--ink);border-color:var(--ink);background:rgba(255,255,255,.045)}
.jp .ck-chip.paused{opacity:.62}
.jp .ck-chip.paused::after{content:'';width:5px;height:5px;border-radius:50%;background:#c96450;margin-left:auto;flex:none}
.jp .ck-chip em{font-style:normal;font-family:'Geist Mono',monospace;font-size:11.5px;letter-spacing:.05em}
.jp .ck-search{margin-top:10px;width:100%;background:transparent;border:1px solid var(--line2);color:var(--ink);padding:8px 10px;
  font-family:'Geist Mono',monospace;font-size:12px;letter-spacing:.03em;outline:none}
.jp .ck-search:focus{border-color:var(--ink)}
.jp .ck-search::placeholder{color:var(--faint)}
.jp .ck-list{margin-top:8px;max-height:212px;overflow-y:auto;scrollbar-width:thin;scrollbar-color:var(--line2) transparent;padding-right:2px}
.jp .ck-list::-webkit-scrollbar{width:5px}
.jp .ck-list::-webkit-scrollbar-thumb{background:var(--line2)}
.jp .ck-group{margin:10px 0 6px;font-family:'Geist Mono',monospace;font-size:9.5px;letter-spacing:.16em;text-transform:uppercase;color:var(--faint)}
.jp .ck-group:first-child{margin-top:0}
.jp .ck-coins{display:grid;grid-template-columns:repeat(auto-fill,minmax(96px,1fr));gap:5px}
.jp .ck-coin{display:flex;align-items:center;gap:7px;padding:7px 8px;border:1px solid var(--line);background:transparent;
  color:var(--mute);cursor:pointer;text-align:left;transition:border-color .15s,color .15s,background .15s;min-width:0}
.jp .ck-coin:hover{color:var(--ink);border-color:var(--line2)}
.jp .ck-coin.on{color:var(--ink);border-color:var(--ink);background:rgba(255,255,255,.05)}
.jp .ck-coin.paused{opacity:.55}
.jp .ck-coin-main{display:flex;align-items:center;gap:7px;min-width:0}
.jp .ck-coin.with-net{align-items:flex-start;flex-direction:column;gap:1px}
.jp .ck-coin.with-net small{font-family:'Geist Mono',monospace;font-size:8.5px;letter-spacing:.1em;
  text-transform:uppercase;color:var(--faint);padding-left:22px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;max-width:100%}
.jp .ck-coin em{font-style:normal;font-family:'Geist Mono',monospace;font-size:10.5px;letter-spacing:.04em;
  white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.jp .ck-status{display:flex;align-items:center;justify-content:space-between;gap:10px;margin-top:9px;
  font-family:'Geist Mono',monospace;font-size:10.5px;letter-spacing:.06em;color:var(--faint)}
.jp .ck-paused{margin:10px 0 0;padding:9px 11px;border:1px solid rgba(215,120,90,.35);font-size:12px;line-height:1.55;color:var(--ink)}
.jp .ck-cta{margin-top:18px}
.jp .ck-cta .btn{width:100%;justify-content:center}
.jp .ck-fine{display:flex;align-items:center;justify-content:center;gap:6px;margin:10px 0 0;font-size:11px;color:var(--faint);text-align:center}
.jp .ck-qr-skel{width:180px;height:180px;background:linear-gradient(100deg,#f2f2f2,#fafafa,#f2f2f2);background-size:200% 100%;animation:ckbar 1.2s linear infinite}
.jp .ck-qr-fallback{margin:0;max-width:180px;text-align:center;font-size:11.5px;color:#111}
.jp .ck-await{display:grid;grid-template-columns:232px minmax(0,1fr);border:1px solid var(--line2);position:relative}
.jp .ck-await-qr{display:grid;place-items:center;padding:20px;border-right:1px solid var(--line2)}
.jp .ck-await-qr img{display:block;width:180px;height:180px;background:#fff;padding:8px}
.jp .ck-await-body{display:flex;flex-direction:column;gap:12px;padding:20px;min-width:0}
.jp .ck-k{margin:0;font-family:'Geist Mono',monospace;font-size:10px;letter-spacing:.18em;text-transform:uppercase;color:var(--faint)}
.jp .ck-amount{display:flex;align-items:center;gap:8px;font-family:'Geist Pixel',monospace;font-size:22px;letter-spacing:-.01em}
.jp .ck-amount small{font-family:'Geist Mono',monospace;font-size:11px;color:var(--faint)}
.jp .ck-addr{display:flex;align-items:center;gap:10px;border:1px solid var(--line2);padding:9px 11px;min-width:0}
.jp .ck-addr code{flex:1;min-width:0;font-family:'Geist Mono',monospace;font-size:12px;letter-spacing:.02em;
  white-space:nowrap;overflow:hidden;text-overflow:ellipsis;color:var(--ink)}
.jp .ck-addr button{flex:none;background:transparent;border:1px solid var(--line2);color:var(--mute);cursor:pointer;padding:4px 9px;
  font-family:'Geist Mono',monospace;font-size:10px;letter-spacing:.1em;text-transform:uppercase}
.jp .ck-addr button:hover{color:var(--ink);border-color:var(--ink)}
.jp .ck-poll{display:flex;align-items:center;gap:7px;font-family:'Geist Mono',monospace;font-size:10.5px;letter-spacing:.06em;color:var(--mute)}
.jp .ck-dot{width:5px;height:5px;border-radius:50%;background:var(--brand);animation:ckpulse 1.8s ease-in-out infinite}
@keyframes ckpulse{0%,100%{opacity:1}50%{opacity:.25}}
.jp .ck-actions{display:flex;gap:8px;margin-top:2px}
.jp .ck-actions .btn{flex:1;justify-content:center}
.jp .ck-shield-note{margin:0;font-size:10.5px;line-height:1.5;color:var(--faint)}
.jp .ck-wallet-label{display:inline-flex;align-items:center;justify-content:center;gap:7px;line-height:1}
.jp .ck-wallet-label svg{opacity:.85}
.jp .ck-wallet-slot{display:flex;flex-direction:column;gap:8px;margin-top:12px}
.jp .ck-or{font-family:'Geist Mono',monospace;font-size:9.5px;letter-spacing:.16em;text-transform:uppercase;color:var(--faint);text-align:center}
.jp .ck-wallet.alt{border-color:var(--line2);background:transparent;color:var(--ink);font-size:12.5px;padding:9px 12px}
.jp .ck-wallet.alt:hover:not(:disabled){border-color:var(--ink);background:rgba(255,255,255,.05)}
.jp .ck-copy-amt{margin-left:auto;background:transparent;border:1px solid var(--line2);color:var(--mute);cursor:pointer;
  padding:3px 8px;font-family:'Geist Mono',monospace;font-size:9.5px;letter-spacing:.1em;text-transform:uppercase}
.jp .ck-copy-amt:hover{color:var(--ink);border-color:var(--ink)}
.jp .ck-hold{margin-left:auto;font-variant-numeric:tabular-nums;color:var(--faint)}
.jp .ck-wallet{display:flex;flex-direction:column;align-items:center;justify-content:center;gap:2px;width:100%;padding:10px 12px;border:1px solid var(--ink);
  background:rgba(255,255,255,.04);color:var(--ink);cursor:pointer;font:inherit;font-size:13px;transition:background .15s}
.jp .ck-wallet:hover:not(:disabled){background:rgba(255,255,255,.09)}
.jp .ck-wallet:disabled{opacity:.6;cursor:default}
.jp .ck-wallet small{font-family:'Geist Mono',monospace;font-size:9.5px;letter-spacing:.08em;color:var(--faint)}
.jp .ck-wallet.done{border-color:var(--line2);color:var(--ink);background:rgba(255,255,255,.03);text-decoration:none;
  font-family:'Geist Mono',monospace;font-size:11.5px;letter-spacing:.02em}
.jp .ck-wallet.done:hover{background:rgba(255,255,255,.07)}
.jp .ck-wallet-note{margin:0;font-family:'Geist Mono',monospace;font-size:10px;letter-spacing:.05em;color:var(--faint)}
.jp .ck-wallet-note button{background:none;border:0;padding:0;color:var(--mute);cursor:pointer;text-decoration:underline;font:inherit}
.jp .ck-expired{border:1px solid var(--line2);padding:26px 22px;text-align:center}
.jp .ck-expired-note{margin:10px auto 20px;max-width:44ch;font-size:13px;line-height:1.6;color:var(--mute)}
.jp .ck-expired .ck-actions{justify-content:center;max-width:420px;margin:0 auto}
.jp .ck-skel{padding:44px 24px;display:grid;gap:14px;justify-items:center;border:1px solid var(--line2)}
.jp .ck-skel p{margin:0;font-family:'Geist Mono',monospace;font-size:11px;letter-spacing:.1em;color:var(--faint)}
.jp .ck-bar{width:min(240px,72%);height:2px;background:var(--line2);overflow:hidden}
.jp .ck-bar i{display:block;height:100%;width:35%;background:var(--ink);animation:ckbar 1.1s ease-in-out infinite}
@keyframes ckbar{0%{transform:translateX(-100%)}100%{transform:translateX(320%)}}
.jp .pg-shield{position:relative;-webkit-user-select:none;user-select:none;-webkit-touch-callout:none;-webkit-user-drag:none}
.jp .pg-veil{position:absolute;inset:0;z-index:5;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:7px;
  border:0;background:rgba(250,250,249,.95);backdrop-filter:blur(12px);color:var(--ink);font:inherit;cursor:pointer;text-align:center;padding:20px}
.jp .pg-veil span{font-size:13px}
.jp .pg-veil small{font-size:11.5px;line-height:1.5;color:var(--mute);max-width:28ch}
.jp .pg-notice{position:absolute;left:10px;right:10px;bottom:10px;z-index:6;margin:0;padding:8px 11px;background:#111;color:#fff;
  font-size:11.5px;line-height:1.45;text-align:center}
.jp .ck-done{padding:80px 0 90px}
.jp .ck-done-head{text-align:center;max-width:520px;margin:0 auto}
.jp .ck-done-head h1{font-family:'Geist Pixel',monospace;font-weight:400;font-size:clamp(30px,4vw,44px);line-height:1.08;letter-spacing:-.02em;margin:14px 0 0}
.jp .ck-done-head p{font-size:14.5px;line-height:1.65;color:var(--mute);margin:14px 0 0}
.jp .ck-receipt{position:relative;width:min(430px,100%);margin:44px auto 0;border:1px solid var(--line2);overflow:hidden}
.jp .ck-receipt-half{padding:22px 26px;transition:transform .6s ease}
.jp .ck-receipt-top{background:#0b0c0b;border-bottom:1px dashed var(--line2);transform:translateY(0)}
.jp .ck-receipt.split .ck-receipt-top{transform:translateY(-2px)}
.jp .ck-receipt-bot{background:#0b0c0b;transform:translateY(0)}
.jp .ck-receipt.split .ck-receipt-bot{transform:translateY(2px)}
.jp .ck-receipt-seam{height:1px;background:transparent}
.jp .ck-receipt-head{display:flex;align-items:flex-start;justify-content:space-between;gap:14px}
.jp .ck-receipt-brand{display:inline-flex;align-items:center;gap:8px;font-size:13px;color:var(--ink)}
.jp .ck-receipt-ref{font-family:'Geist Mono',monospace;font-size:9.5px;line-height:1.7;letter-spacing:.16em;text-transform:uppercase;color:var(--faint);text-align:right}
.jp .ck-receipt-plan{display:flex;align-items:baseline;justify-content:space-between;gap:12px;margin-top:20px}
.jp .ck-receipt-plan b{font-family:'Geist Pixel',monospace;font-weight:400;font-size:24px;letter-spacing:-.01em}
.jp .ck-receipt-plan span{font-family:'Geist Mono',monospace;font-size:10.5px;color:var(--faint);letter-spacing:.08em}
.jp .ck-receipt-line{display:flex;align-items:baseline;justify-content:space-between;gap:14px;padding:10px 0;
  border-top:1px solid var(--line);font-size:12.5px;color:var(--faint)}
.jp .ck-receipt-line b{color:var(--ink);font-weight:400;font-family:'Geist Mono',monospace;font-size:12px}
.jp .ck-receipt-total{display:flex;align-items:flex-end;justify-content:space-between;padding-top:12px;border-top:1px solid var(--line2);margin-top:4px}
.jp .ck-receipt-total span{font-family:'Geist Mono',monospace;font-size:10px;letter-spacing:.18em;text-transform:uppercase;color:var(--faint)}
.jp .ck-receipt-total b{font-family:'Geist Pixel',monospace;font-weight:400;font-size:28px;line-height:1;letter-spacing:-.02em}
.jp .ck-receipt-stamp{position:absolute;left:50%;top:0;z-index:2;background:#0b0c0b;border:1.5px solid var(--brand);color:var(--brand);
  padding:7px 16px;font-family:'Geist Mono',monospace;font-size:10.5px;letter-spacing:.3em;text-transform:uppercase;
  transform:translate(-50%,-50%) rotate(-7deg) scale(.8);opacity:0;transition:opacity .5s .6s,transform .5s .6s}
.jp .ck-receipt.split .ck-receipt-stamp{opacity:1;transform:translate(-50%,-50%) rotate(-7deg) scale(1)}
.jp .ck-receipt-foot{margin-top:18px;text-align:center;font-family:'Geist Mono',monospace;font-size:10.5px;letter-spacing:.1em;color:var(--faint)}
.jp .ck-done-actions{display:flex;gap:9px;justify-content:center;flex-wrap:wrap;margin-top:30px}
@media (prefers-reduced-motion:reduce){
  .jp .ck-receipt-top,.jp .ck-receipt-bot{transition:none}
  .jp .ck-dot{animation:none;opacity:1}
  .jp .ck-bar i{animation:none;width:100%}
  .jp .ck-qr-skel{animation:none}
}
@media(max-width:820px){
  .jp .ck-sheet{grid-template-columns:1fr}
  .jp .ck-sum{border-right:0;border-bottom:1px solid var(--line2)}
  .jp .ck-await{grid-template-columns:1fr}
  .jp .ck-await-qr{border-right:0;border-bottom:1px solid var(--line2)}
}
@media(max-width:480px){
  .jp .ck{padding-top:24px}
  .jp .ck-chips{grid-template-columns:repeat(2,minmax(0,1fr))}
  .jp .ck-top h1{display:none}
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

const WalletGlyph = ({ size = 15 }: { size?: number }) => (
  <svg
    width={size}
    height={size}
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    strokeWidth="1.6"
    strokeLinecap="round"
    strokeLinejoin="round"
    aria-hidden="true"
  >
    <path d="M3 8.5A2.5 2.5 0 0 1 5.5 6H18a3 3 0 0 1 3 3v7a2 2 0 0 1-2 2H5.5A2.5 2.5 0 0 1 3 15.5v-7Z" />
    <path d="M3 9h15" />
    <circle cx="16.5" cy="12.75" r="1.25" fill="currentColor" stroke="none" />
  </svg>
);

type Status = 'idle' | 'creating' | 'awaiting' | 'expired' | 'error' | 'success';

/* How long a quoted address stays good for. */
const HOLD_MS = 5 * 60 * 1000;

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
  const [checkedAt, setCheckedAt] = useState<number | null>(null);
  const [refreshing, setRefreshing] = useState(false);
  const [coinId, setCoinId] = useState('');
  const [search, setSearch] = useState('');
  const [codeOpen, setCodeOpen] = useState(false);
  const [expiresAt, setExpiresAt] = useState<number | null>(null);
  const [remaining, setRemaining] = useState(HOLD_MS);
  const [walletAddress, setWalletAddress] = useState('');
  const [walletLinked, setWalletLinked] = useState(false);
  const [walletBusy, setWalletBusy] = useState(false);
  const [tx, setTx] = useState<{ hash: string; url: string } | null>(null);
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

  const loadCoins = useCallback(async (force = false) => {
    if (force) setRefreshing(true);
    try {
      const catalogue = await listPaygateCoins(force);
      setCoins(catalogue.coins);
      setCheckedAt(catalogue.checkedAt);
      setCoinId((current) => {
        const payable = (c: { id: string; available?: boolean }) => c.available !== false;
        if (current && catalogue.coins.some((c) => c.id === current && payable(c))) return current;
        return (catalogue.coins.find(payable) || catalogue.coins[0])?.id || '';
      });
    } catch {
      setCoins([]);
    } finally {
      if (force) setRefreshing(false);
    }
  }, []);

  useEffect(() => {
    if (!user || finalAmount === 0) return;
    void loadCoins(false);
  }, [user, finalAmount, loadCoins]);

  useEffect(() => {
    if (status !== 'awaiting' || !orderId || !user) return;
    if (expiresAt && Date.now() > expiresAt) return;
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
  }, [status, orderId, user, expiresAt]);

  useEffect(() => {
    if (status !== 'awaiting' || !expiresAt) return;
    const tick = () => setRemaining(Math.max(0, expiresAt - Date.now()));
    tick();
    const id = window.setInterval(tick, 1000);
    return () => window.clearInterval(id);
  }, [status, expiresAt]);

  useEffect(() => {
    if (status === 'awaiting' && expiresAt && remaining === 0) setStatus('expired');
  }, [status, expiresAt, remaining]);

  useEffect(() => {
    let alive = true;
    resolveProvider()
      .then((provider) => {
        if (alive && provider) setWalletPresent(true);
      })
      .catch(() => {});
    return () => {
      alive = false;
    };
  }, []);

  useEffect(() => {
    if (!user) return;
    let alive = true;
    void supabase
      .from('wallet_links')
      .select('address')
      .eq('user_id', user.id)
      .maybeSingle()
      .then(({ data }) => {
        if (!alive) return;
        if (data?.address) {
          setWalletAddress(data.address);
          setWalletLinked(true);
        }
      });
    const provider = detectProvider();
    if (provider) {
      requestAccounts(provider, true)
        .then((accounts) => {
          if (alive && accounts[0]) setWalletAddress(accounts[0]);
        })
        .catch(() => {});
    }
    return () => {
      alive = false;
    };
  }, [user]);

  useEffect(() => {
    if (status !== 'success') return;
    setSplit(false);
    const t = window.setTimeout(() => setSplit(true), 260);
    return () => window.clearTimeout(t);
  }, [status]);

  const groups = useMemo(() => {
    const q = search.trim().toLowerCase();
    const matches = q
      ? coins.filter(
          (c) =>
            c.ticker.toLowerCase().includes(q) ||
            c.coin.toLowerCase().includes(q) ||
            (NETWORK_LABEL[c.network] || c.network).toLowerCase().includes(q),
        )
      : coins;

    if (q) return [['matches', matches]] as Array<[string, PaygateCoin[]]>;

    const map = new Map<string, PaygateCoin[]>();
    for (const c of matches) {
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

  async function mintAddress(): Promise<PaygateAddress | null> {
    if (!user || !selected) return null;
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
      setTx(null);
      setExpiresAt(Date.now() + HOLD_MS);
      setRemaining(HOLD_MS);
      setStatus('awaiting');
      return intent;
    } catch (err: unknown) {
      const paused = err instanceof PaygateError && err.code === 'GATEWAY_PAUSED';
      if (paused) {
        // The gateway stopped minting addresses for this network. Re-read the
        // catalogue so the picker reflects reality instead of retrying blindly.
        void loadCoins(true);
        setError(err.message);
      } else {
        setError(err instanceof Error ? err.message : 'Could not reach the payment provider.');
      }
      setStatus('error');
      return null;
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

    await mintAddress();
  }

  async function payFromWallet() {
    if (!user || !meta || !amount) return;

    if (finalAmount === 0) {
      await startPayment();
      return;
    }

    const coin = pay ?? selected;
    if (!coin) {
      setError('Pick a coin first.');
      return;
    }

    const provider = await resolveProvider();
    if (!provider) {
      setError('No browser wallet found. Install MetaMask or Trust Wallet, or pay by scanning the QR.');
      return;
    }
    setWalletPresent(true);

    const payment = walletPaymentFor(coin.id, coin.network);
    if (!payment) {
      setError('Wallet payments are not available for this coin yet — scan the QR or copy the address.');
      return;
    }

    setError('');
    setWalletBusy(true);
    try {
      const accounts = await requestAccounts(provider, false);
      const from = accounts[0];
      if (!from) throw new Error('The wallet did not share an account.');
      setWalletAddress(from);

      if (!walletLinked) {
        const { message, signature } = await signWalletLink(provider, from, payment.chain.id);
        await supabase.from('wallet_links').upsert(
          {
            user_id: user.id,
            address: from,
            chain_id: payment.chain.id,
            message,
            signature,
            updated_at: new Date().toISOString(),
          },
          { onConflict: 'user_id' },
        );
        setWalletLinked(true);
      }

      const intent = pay ?? (await mintAddress());
      if (!intent) return;
      if (intent.amountCoin == null) {
        throw new Error('The gateway did not quote this order in coin. Get a new address and try again.');
      }

      const sent = await sendFromWallet(provider, payment, intent.address, intent.amountCoin);
      setTx({ hash: sent.hash, url: explorerTxUrl(sent.chain, sent.hash) });
    } catch (err) {
      setError(err instanceof Error ? err.message : 'The wallet rejected the payment.');
    } finally {
      setWalletBusy(false);
    }
  }

  async function unlinkWallet() {
    if (!user) return;
    setWalletLinked(false);
    setWalletAddress('');
    await supabase.from('wallet_links').delete().eq('user_id', user.id);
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

  const payable = coins.filter((c) => c.available !== false);
  const majors = POPULAR_IDS
    .map((id) => coins.find((c) => c.id === id))
    .filter((c): c is PaygateCoin => Boolean(c))
    .filter((c, i, all) => all.findIndex((o) => o.ticker === c.ticker) === i)
    .slice(0, 8);
  const gatewayDown = coins.length > 0 && payable.length === 0;
  const walletCoin = pay ?? selected;
  const walletPayment: WalletPayment | null = walletCoin ? walletPaymentFor(walletCoin.id, walletCoin.network) : null;
  const [walletPresent, setWalletPresent] = useState(() => Boolean(detectProvider()));
  const walletShort = walletAddress ? `${walletAddress.slice(0, 6)}…${walletAddress.slice(-4)}` : '';
  const holdClock = `${Math.floor(remaining / 60000)}:${String(Math.floor((remaining % 60000) / 1000)).padStart(2, '0')}`;
  const amountText = pay?.amountCoin != null ? String(pay.amountCoin) : '';

  return (
    <div className="jp">
      <style>{LANDING_CSS}</style>
      <style>{CK_CSS}</style>
      <DocTitle t="Checkout" />
      {header}

      <main className="ck">
        <div className="ck-wrap">
          <div className="ck-top">
            <Link to="/pricing">Plans</Link>
            <h1>Checkout</h1>
            <span className="ck-top-total">
              {totalLabel}
              {totalSuffix && <small>{totalSuffix}</small>}
            </span>
          </div>

          {status === 'creating' ? (
            <div className="ck-skel" role="status" aria-live="polite">
              <p>Reserving a {ticker} address…</p>
              <div className="ck-bar">
                <i />
              </div>
            </div>
          ) : status === 'awaiting' && pay ? (
            <PaymentGuard active hint="Hidden while the window is unfocused. Click to show it again.">
              <div className="ck-await">
                <div className="ck-await-qr">
                  <PaymentQr value={pay.address} size={180} />
                </div>
                <div className="ck-await-body">
                  <p className="ck-k">Send exactly</p>
                  <div className="ck-amount">
                    <CryptoMark ticker={pay.ticker} size={22} />
                    {formatCoinAmount(pay.amountCoin, pay.ticker)}
                    <small>${pay.amountUsd.toFixed(2)}</small>
                    <button type="button" className="ck-copy-amt" onClick={() => copy(amountText, 'amount')}>
                      {copied === 'amount' ? 'Copied' : 'Copy'}
                    </button>
                  </div>

                  <div>
                    <p className="ck-k" style={{ marginBottom: 6 }}>
                      To this address · {NETWORK_LABEL[pay.network] || pay.network}
                    </p>
                    <div className="ck-addr">
                      <code>{pay.address}</code>
                      <button type="button" onClick={() => copy(pay.address, 'address')}>
                        {copied === 'address' ? 'Copied' : 'Copy'}
                      </button>
                    </div>
                  </div>

                  <div className="ck-poll">
                    <span className="ck-dot" />
                    Watching the chain · #{orderId.slice(-10)}
                    <span className="ck-hold" title="The quote is held for five minutes">
                      {holdClock} left
                    </span>
                  </div>

                  {tx ? (
                    <a className="ck-wallet done" href={tx.url} target="_blank" rel="noreferrer noopener">
                      Sent from wallet · {tx.hash.slice(0, 10)}…{tx.hash.slice(-6)} ↗
                    </a>
                  ) : walletPayment ? (
                    <button type="button" className="ck-wallet" onClick={payFromWallet} disabled={walletBusy}>
                      <span className="ck-wallet-label">
                        <WalletGlyph />
                        {walletBusy
                          ? 'Confirm in your wallet…'
                          : walletShort
                            ? `Pay from ${walletShort}`
                            : 'Pay from wallet'}
                      </span>
                      {!walletLinked && !walletBusy && <small>MetaMask · Trust · any browser wallet</small>}
                    </button>
                  ) : null}

                  {walletLinked && !tx && (
                    <p className="ck-wallet-note">
                      Wallet authorised for faster checkout ·{' '}
                      <button type="button" onClick={unlinkWallet}>
                        forget
                      </button>
                    </p>
                  )}

                  {error && (
                    <p className="ck-err" role="alert">
                      {error}{' '}
                      <button type="button" className="ck-refresh" onClick={() => setError('')}>
                        dismiss
                      </button>
                    </p>
                  )}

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

                  <p className="ck-shield-note">
                    Screen capture, printing and saving are blocked while this is on screen. Send only{' '}
                    {pay.ticker.toUpperCase()} on {(NETWORK_LABEL[pay.network] || pay.network).toUpperCase()}.
                  </p>
                </div>
              </div>
            </PaymentGuard>
          ) : status === 'expired' ? (
            <div className="ck-expired">
              <p className="ck-k">Address expired</p>
              <p className="ck-expired-note">
                Quotes move, so this address was held for five minutes. Nothing was charged — request a fresh
                one to keep going.
              </p>
              {error && (
                <p className="ck-err" role="alert">
                  {error}
                </p>
              )}
              <div className="ck-actions">
                <button type="button" className="btn btn-w" onClick={startPayment} disabled={redeeming}>
                  Get a new address
                </button>
                <button type="button" className="btn btn-d" onClick={checkPayment} disabled={checking}>
                  {checking ? 'Checking…' : 'I already sent it'}
                </button>
              </div>
            </div>
          ) : (
            <div className="ck-sheet">
              <div className="ck-sum">
                <div className="ck-line">
                  <span>Plan</span>
                  <b>{meta.name} · {BILLING_LABEL[billing] || 'Monthly'}</b>
                </div>
                {discountResult && discountResult.price > 0 && (
                  <>
                    <div className="ck-line">
                      <span>Original</span>
                      <b>${discountResult.original_amount}</b>
                    </div>
                    <div className="ck-line">
                      <span>Discount</span>
                      <b className="neg">−{discountResult.discount_percent}%</b>
                    </div>
                  </>
                )}
                <div className="ck-line ck-line-total">
                  <span>Total</span>
                  <b>
                    {totalLabel}
                    {totalSuffix && <small>{totalSuffix}</small>}
                  </b>
                </div>

                {adminFree && (
                  <p className="ck-err" style={{ color: 'var(--brand)' }}>
                    Admin account — free, no payment step.
                  </p>
                )}

                {!discountResult ? (
                  codeOpen ? (
                    <div className="ck-code-row">
                      <input
                        aria-label="Discount code"
                        placeholder="Code"
                        value={discountCode}
                        onChange={(e) => setDiscountCode(e.target.value.toUpperCase())}
                        onKeyDown={(e) => e.key === 'Enter' && applyDiscountCode()}
                        autoComplete="off"
                        spellCheck={false}
                        autoFocus
                      />
                      <button type="button" onClick={applyDiscountCode} disabled={discountLoading || !discountCode.trim()}>
                        {discountLoading ? '…' : 'Apply'}
                      </button>
                    </div>
                  ) : (
                    <button type="button" className="ck-code-toggle" onClick={() => setCodeOpen(true)}>
                      Have a code?
                    </button>
                  )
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

              <div className="ck-pay">
                <div className="ck-pay-head">
                  <h2>Pay with</h2>
                  <button
                    type="button"
                    className="ck-refresh"
                    onClick={() => loadCoins(true)}
                    disabled={refreshing}
                    title="Ask the gateway which networks can be paid right now"
                  >
                    {refreshing ? 'Checking…' : coins.length ? `${payable.length}/${coins.length} live` : 'loading'}
                  </button>
                </div>

                {finalAmount > 0 && (
                  <>
                    <div className="ck-chips" role="group" aria-label="Popular coins">
                      {majors.map((c) => {
                        const paused = c.available === false;
                        return (
                          <button
                            key={c.id}
                            type="button"
                            className={`ck-chip${paused ? ' paused' : ''}`}
                            aria-pressed={c.id === coinId}
                            title={
                              paused
                                ? `${c.coin} — the gateway is retrying this network`
                                : c.coin
                            }
                            onClick={() => setCoinId(c.id)}
                          >
                            <CryptoMark ticker={c.ticker} logo={c.logo} size={18} />
                            <em>{c.ticker.toUpperCase()}</em>
                          </button>
                        );
                      })}
                    </div>

                    <input
                      className="ck-search"
                      placeholder={`Search ${coins.length} coins or a network`}
                      value={search}
                      onChange={(e) => setSearch(e.target.value)}
                      spellCheck={false}
                      autoComplete="off"
                      aria-label="Search coins"
                    />

                    <div className="ck-list" role="listbox" aria-label="All coins">
                      {groups.map(([label, list]) => (
                        <div key={label}>
                          {label !== 'matches' && <p className="ck-group">{label}</p>}
                          <div className="ck-coins">
                            {list.map((c) => (
                              <button
                                key={c.id}
                                type="button"
                                className={`ck-coin${label === 'matches' ? ' with-net' : ''}${c.id === coinId ? ' on' : ''}${c.available === false ? ' paused' : ''}`}
                                aria-pressed={c.id === coinId}
                                title={
                                  c.available === false
                                    ? `${c.coin} — the gateway is retrying this network`
                                    : c.coin
                                }
                                onClick={() => setCoinId(c.id)}
                              >
                                <span className="ck-coin-main">
                                  <CryptoMark ticker={c.ticker} logo={c.logo} size={15} />
                                  <em>{c.ticker.toUpperCase()}</em>
                                </span>
                                {label === 'matches' && <small>{NETWORK_LABEL[c.network] || c.network}</small>}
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

                    <div className="ck-status">
                      <span>
                        {checkedAt
                          ? `checked ${new Date(checkedAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}`
                          : 'checking gateway…'}
                      </span>
                      <span>{selected ? NETWORK_LABEL[selected.network] || selected.network : ''}</span>
                    </div>

                    {gatewayDown && (
                      <p className="ck-paused" role="status">
                        The gateway is not issuing addresses for any network right now. We re-check every few
                        minutes; nothing is charged until you send.
                      </p>
                    )}
                  </>
                )}

                {error && (
                  <p className="ck-err" role="alert">
                    {error}{' '}
                    <button type="button" className="ck-refresh" onClick={() => loadCoins(true)} disabled={refreshing}>
                      {refreshing ? 'Checking…' : 'Check again'}
                    </button>
                  </p>
                )}

                <div className="ck-cta">
                  <button
                    type="button"
                    className="btn btn-w"
                    onClick={startPayment}
                    disabled={redeeming || (finalAmount > 0 && !selected)}
                  >
                    {finalAmount === 0 ? 'Activate plan' : `Pay ${totalLabel}${totalSuffix}`}
                  </button>
                </div>

                {finalAmount > 0 && selected && (
                  <div className="ck-wallet-slot">
                    {walletPayment ? (
                      <>
                        <span className="ck-or">or pay straight from a browser wallet</span>
                        <button
                          type="button"
                          className="ck-wallet alt"
                          onClick={payFromWallet}
                          disabled={walletBusy || redeeming}
                        >
                          <span className="ck-wallet-label">
                            <WalletGlyph />
                            {walletBusy
                              ? 'Confirm in your wallet…'
                              : walletShort
                                ? `Pay from ${walletShort}`
                                : 'Connect wallet'}
                          </span>
                          <small>
                            {walletLinked && walletShort
                              ? 'Authorised · one signature, no QR'
                              : walletPresent
                                ? 'MetaMask · Trust · Coinbase · any browser wallet'
                                : 'No wallet detected — install MetaMask or Trust Wallet'}
                          </small>
                        </button>
                        {walletLinked && (
                          <p className="ck-wallet-note">
                            Authorised for faster checkout ·{' '}
                            <button type="button" onClick={unlinkWallet}>
                              forget
                            </button>
                          </p>
                        )}
                      </>
                    ) : (
                      <p className="ck-wallet-note">
                        Wallet pay covers ETH and stablecoins on Ethereum, BNB, Polygon, Base, Arbitrum,
                        Optimism and Avalanche. {selected.ticker.toUpperCase()} uses the QR or the address.
                      </p>
                    )}
                  </div>
                )}

                <p className="ck-fine">
                  <Shield /> Settled by PayGate.to · no account with the gateway
                </p>
              </div>
            </div>
          )}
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
