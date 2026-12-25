import { useState } from 'react';

import btc from 'cryptocurrency-icons/svg/color/btc.svg';
import eth from 'cryptocurrency-icons/svg/color/eth.svg';
import usdt from 'cryptocurrency-icons/svg/color/usdt.svg';
import usdc from 'cryptocurrency-icons/svg/color/usdc.svg';
import sol from 'cryptocurrency-icons/svg/color/sol.svg';
import xrp from 'cryptocurrency-icons/svg/color/xrp.svg';
import ltc from 'cryptocurrency-icons/svg/color/ltc.svg';
import bch from 'cryptocurrency-icons/svg/color/bch.svg';
import doge from 'cryptocurrency-icons/svg/color/doge.svg';
import trx from 'cryptocurrency-icons/svg/color/trx.svg';
import zec from 'cryptocurrency-icons/svg/color/zec.svg';
import xmr from 'cryptocurrency-icons/svg/color/xmr.svg';
import bnb from 'cryptocurrency-icons/svg/color/bnb.svg';
import matic from 'cryptocurrency-icons/svg/color/matic.svg';
import avax from 'cryptocurrency-icons/svg/color/avax.svg';
import dai from 'cryptocurrency-icons/svg/color/dai.svg';
import link from 'cryptocurrency-icons/svg/color/link.svg';
import wbtc from 'cryptocurrency-icons/svg/color/wbtc.svg';
import ada from 'cryptocurrency-icons/svg/color/ada.svg';
import tusd from 'cryptocurrency-icons/svg/color/tusd.svg';
import oneinch from 'cryptocurrency-icons/svg/color/1inch.svg';

/* Vendored official vector marks. Anything missing falls back to the logo
   PayGate returns for the coin, then to a monogram disc. */
const MARKS: Record<string, string> = {
  btc, eth, usdt, usdc, sol, xrp, ltc, bch, doge, trx, zec, xmr,
  bnb, pol: matic, matic, avax, dai, link, wbtc, ada, tusd, '1inch': oneinch,
};

const ALIASES: Record<string, string> = {
  pol: 'matic',
  'usdc.e': 'usdc',
  usdt0: 'usdt',
  cbbtc: 'btc',
  cbltc: 'ltc',
  btcb: 'btc',
  wavax: 'avax',
  weth: 'eth',
  edoge: 'doge',
};

const NEUTRAL = ['#3b3f45', '#464a52', '#4a4438', '#38414a', '#453b46', '#3f463f'];

function fallbackTint(seed: string): string {
  let n = 0;
  for (let i = 0; i < seed.length; i++) n = (n * 31 + seed.charCodeAt(i)) % 997;
  return NEUTRAL[n % NEUTRAL.length];
}

interface Props {
  ticker: string;
  logo?: string | null;
  size?: number;
  className?: string;
}

export function CryptoMark({ ticker, logo, size = 26, className }: Props) {
  const [remoteFailed, setRemoteFailed] = useState(false);
  const key = ticker.toLowerCase();
  const local = MARKS[key] || MARKS[ALIASES[key] || ''];

  const style = { width: size, height: size, flex: 'none' } as const;

  if (local) {
    return (
      <img
        src={local}
        alt=""
        width={size}
        height={size}
        style={style}
        className={className}
        aria-hidden="true"
      />
    );
  }

  if (logo && !remoteFailed) {
    return (
      <img
        src={logo}
        alt=""
        width={size}
        height={size}
        loading="lazy"
        decoding="async"
        onError={() => setRemoteFailed(true)}
        style={{ ...style, borderRadius: '50%', objectFit: 'cover' }}
        className={className}
        aria-hidden="true"
      />
    );
  }

  const tint = fallbackTint(key);
  const initial = ticker.slice(0, 1).toUpperCase();

  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 32 32"
      className={className}
      aria-hidden="true"
      style={{ flex: 'none' }}
    >
      <circle cx="16" cy="16" r="16" fill={tint} />
      <text
        x="16"
        y="16"
        textAnchor="middle"
        dominantBaseline="central"
        fill="#fff"
        fontFamily="Geist Mono, ui-monospace, monospace"
        fontSize="15"
      >
        {initial}
      </text>
    </svg>
  );
}
