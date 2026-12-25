/**
 * Premium UI layer — the quiet, high-contrast surface language used by the
 * auth, onboarding and checkout flows. It borrows the dashboard palette
 * (--sa-*: green-tinted near-black, bone text) so a signed-in user never
 * crosses into a different product, but tightens the details: one hairline,
 * one 12px field radius, one 46px control height, gradients only as a
 * highlight, and motion only where it explains a state change.
 */
import React from 'react';
import { motion, useReducedMotion } from 'framer-motion';
import { cn } from '@/lib/utils';

const THUMB = { type: 'spring' as const, stiffness: 420, damping: 34, mass: 0.7 };

/* ── fields ─────────────────────────────────────────────────────── */

export type PremiumFieldProps = {
  id: string;
  label: string;
  value: string;
  onChange: (value: string) => void;
  type?: string;
  placeholder?: string;
  icon?: React.ReactNode;
  end?: React.ReactNode;
  hint?: string;
  error?: string;
  autoComplete?: string;
  autoFocus?: boolean;
  inputMode?: 'text' | 'email' | 'numeric' | 'tel' | 'url' | 'search';
  mono?: boolean;
  disabled?: boolean;
  variant?: 'boxed' | 'line';
  className?: string;
};

export function PremiumField({
  id,
  label,
  value,
  onChange,
  type = 'text',
  placeholder,
  icon,
  end,
  hint,
  error,
  autoComplete,
  autoFocus,
  inputMode,
  mono,
  disabled,
  variant = 'boxed',
  className,
}: PremiumFieldProps) {
  const line = variant === 'line';
  return (
    <div className={cn('prem-field', className)}>
      <label className="prem-label" htmlFor={id}>{label}</label>
      <div className={cn(line ? 'prem-line' : 'prem-input-wrap', error && (line ? 'prem-line-err' : 'prem-input-wrap-err'), disabled && 'is-disabled')}>
        {icon && <span className="prem-ico" aria-hidden="true">{icon}</span>}
        <input
          id={id}
          name={id}
          type={type}
          className={cn('prem-input', mono && 'prem-input-mono')}
          value={value}
          placeholder={placeholder}
          onChange={(e) => onChange(e.target.value)}
          autoComplete={autoComplete}
          autoFocus={autoFocus}
          inputMode={inputMode}
          disabled={disabled}
          autoCapitalize="none"
          autoCorrect="off"
          spellCheck={false}
        />
        {end && <span className="prem-end">{end}</span>}
      </div>
      {error ? (
        <p className="prem-hint prem-hint-err" role="alert">{error}</p>
      ) : hint ? (
        <p className="prem-hint">{hint}</p>
      ) : null}
    </div>
  );
}

/* ── buttons ────────────────────────────────────────────────────── */

type PremiumButtonProps = {
  children: React.ReactNode;
  onClick?: () => void;
  type?: 'button' | 'submit';
  variant?: 'primary' | 'glass' | 'quiet';
  size?: 'md' | 'lg';
  disabled?: boolean;
  loading?: boolean;
  full?: boolean;
  ariaLabel?: string;
  className?: string;
  autoFocus?: boolean;
};

export function PremiumButton({
  children,
  onClick,
  type = 'button',
  variant = 'primary',
  size = 'md',
  disabled,
  loading,
  full,
  ariaLabel,
  className,
  autoFocus,
}: PremiumButtonProps) {
  return (
    <button
      type={type}
      onClick={onClick}
      disabled={disabled || loading}
      aria-label={ariaLabel}
      aria-busy={loading || undefined}
      autoFocus={autoFocus}
      className={cn(
        'prem-btn',
        `prem-btn-${variant}`,
        size === 'lg' && 'prem-btn-lg',
        full && 'prem-btn-full',
        className,
      )}
    >
      {loading && <span className="prem-spinner" aria-hidden="true" />}
      <span className="prem-btn-label">{children}</span>
    </button>
  );
}

/* ── segmented control ──────────────────────────────────────────── */

export function PremiumSegmented<T extends string>({
  items,
  value,
  onChange,
  layoutId,
  ariaLabel,
  className,
}: {
  items: Array<{ value: T; label: React.ReactNode }>;
  value: T;
  onChange: (value: T) => void;
  layoutId: string;
  ariaLabel?: string;
  className?: string;
}) {
  const reduce = !!useReducedMotion();
  return (
    <div className={cn('prem-seg', className)} role="tablist" aria-label={ariaLabel}>
      {items.map((item) => {
        const active = item.value === value;
        return (
          <button
            key={item.value}
            type="button"
            role="tab"
            aria-selected={active}
            data-on={active}
            className="prem-seg-item"
            onClick={() => !active && onChange(item.value)}
          >
            {active && (
              <motion.span
                layoutId={layoutId}
                className="prem-seg-thumb"
                transition={reduce ? { duration: 0.01 } : THUMB}
              />
            )}
            <span className="prem-seg-label">{item.label}</span>
          </button>
        );
      })}
    </div>
  );
}

/* ── surfaces ───────────────────────────────────────────────────── */

export function PremiumPanel({
  children,
  className,
}: {
  children: React.ReactNode;
  className?: string;
}) {
  return <div className={cn('prem-panel', className)}>{children}</div>;
}

export function PremiumDivider({ children }: { children?: React.ReactNode }) {
  return <div className="prem-divider">{children && <span>{children}</span>}</div>;
}

export const PREMIUM_CSS = `
/* One palette, one radius, one control height. Neutral near-black and bone
   only; colour appears for status (error) and nowhere else. */
.prem{
  --p-text:#e8e7e1;--p-text-2:#b6b7b0;--p-mute:#8d8f89;--p-dim:#63665f;
  --p-bg:#090b0a;--p-bg-2:#0e1110;--p-bg-3:#121514;--p-line:#1f2221;--p-line-2:#2b302d;
  --p-err:#e0907f;--p-r:12px;
  color:var(--p-text);
  font-family:var(--sa-f,-apple-system,BlinkMacSystemFont,"SF Pro Text","Inter","Helvetica Neue",Arial,sans-serif);
  font-size:14px;line-height:1.5;letter-spacing:-.006em;
  -webkit-font-smoothing:antialiased;-moz-osx-font-smoothing:grayscale;text-rendering:optimizeLegibility;
}
.prem ::selection{background:rgba(232,231,225,.16)}

/* ── surface: flat panel, hairline rim, one inner highlight ── */
.prem-panel{
  position:relative;border-radius:18px;padding:28px;
  background:var(--p-bg-3);
  border:1px solid rgba(232,231,225,.09);
  box-shadow:inset 0 1px 0 rgba(232,231,225,.055),0 1px 2px rgba(0,0,0,.5),
             0 32px 70px -44px rgba(0,0,0,.95);
}
.prem-panel-flat{background:transparent;box-shadow:none}
.prem-card-t{margin:0;font-size:14px;font-weight:550;letter-spacing:-.014em;color:var(--p-text)}
.prem-card-d{margin:4px 0 0;font-size:12.5px;line-height:1.55;color:var(--p-mute)}

/* ── type ── */
.prem-eyebrow{margin:0;font-size:10px;font-weight:500;letter-spacing:.16em;text-transform:uppercase;color:var(--p-dim)}
.prem-h1{margin:0;font-size:clamp(24px,3vw,30px);font-weight:500;letter-spacing:-.03em;line-height:1.1}
.prem-sub{margin:8px 0 0;font-size:13px;line-height:1.6;color:var(--p-mute)}
.prem-hint{margin:0;font-size:12px;line-height:1.5;color:var(--p-dim)}
.prem-hint-err{color:var(--p-err)}
.prem-meta{margin:0;font-size:11px;letter-spacing:.04em;color:var(--p-dim)}

/* ── rhythm ── */
.prem-stack{display:flex;flex-direction:column;gap:18px;min-width:0}
.prem-stack-sm{display:flex;flex-direction:column;gap:10px;min-width:0}
.prem-row{display:flex;align-items:center;justify-content:space-between;gap:16px;min-width:0}
.prem-row-start{display:flex;align-items:center;gap:12px;min-width:0}

/* ── field ── */
.prem-field{display:flex;flex-direction:column;gap:7px;min-width:0}
.prem-label{font-size:10.5px;font-weight:500;letter-spacing:.1em;text-transform:uppercase;color:var(--p-mute)}
.prem-input-wrap{display:flex;align-items:center;gap:10px;height:46px;padding:0 13px;
  border-radius:var(--p-r);background:var(--p-bg);border:1px solid var(--p-line);
  transition:border-color .16s ease,box-shadow .16s ease,background .16s ease}
.prem-input-wrap:hover{border-color:rgba(232,231,225,.17)}
.prem-input-wrap:focus-within{border-color:rgba(232,231,225,.26);
  box-shadow:0 0 0 2px rgba(232,231,225,.045)}
.prem-input-wrap-err{border-color:rgba(224,144,127,.45)}
.prem-input-wrap-err:focus-within{border-color:rgba(224,144,127,.6);box-shadow:0 0 0 3px rgba(224,144,127,.07)}
.prem-input-wrap.is-disabled{opacity:.5}
.prem-input{flex:1;min-width:0;height:44px;padding:0;border:0;outline:0;background:transparent;
  color:var(--p-text);font:inherit;font-size:14.5px;letter-spacing:-.01em;-webkit-appearance:none}
.prem-input-mono{font-family:var(--sa-mono,ui-monospace,SFMono-Regular,Menlo,monospace);font-size:13px;letter-spacing:0}
.prem-input::placeholder{color:#5a5d57}
.prem-ico{display:grid;place-items:center;flex:none;width:16px;color:var(--p-dim)}
.prem-end{display:flex;align-items:center;gap:2px;flex:none}
.prem-eye{display:grid;place-items:center;width:28px;height:28px;border:0;border-radius:7px;
  background:transparent;color:var(--p-mute);cursor:pointer;transition:color .16s,background .16s}
.prem-eye:hover{color:var(--p-text);background:rgba(232,231,225,.06)}

/* Line fields: a single hairline, no well, no hover, no ring. */
.prem-line{display:flex;align-items:center;gap:10px;height:44px;
  border-bottom:1px solid var(--p-line);background:transparent;transition:border-color .2s ease}
.prem-line:focus-within{border-bottom-color:rgba(232,231,225,.55)}
.prem-line-err{border-bottom-color:rgba(224,144,127,.55)}
.prem-line .prem-input{height:42px}
.prem-line .prem-input::placeholder{color:#55584f}

/* ── buttons: bone primary, hairline secondary, text tertiary ── */
.prem-btn{position:relative;display:inline-flex;align-items:center;justify-content:center;gap:8px;
  height:42px;padding:0 18px;border:0;border-radius:var(--p-r);font:inherit;font-size:13.5px;
  font-weight:550;letter-spacing:-.01em;cursor:pointer;-webkit-tap-highlight-color:transparent;
  transition:background .16s ease,color .16s ease,border-color .16s ease,box-shadow .16s ease,transform .16s ease}
.prem-btn:active{transform:scale(.994)}
.prem-btn-full{width:100%}
.prem-btn-lg{height:48px;font-size:14px}
.prem-btn-primary{background:#e8e7e1;color:#0a0c0b;
  box-shadow:inset 0 1px 0 rgba(255,255,255,.7),0 1px 2px rgba(0,0,0,.45)}
.prem-btn-primary:hover:not(:disabled){background:#f6f5f0}
.prem-btn-primary:disabled{background:rgba(232,231,225,.3);color:rgba(10,12,11,.6);box-shadow:none;cursor:default}
.prem-btn-glass{background:rgba(232,231,225,.04);color:var(--p-text);border:1px solid rgba(232,231,225,.12)}
.prem-btn-glass:hover:not(:disabled){background:rgba(232,231,225,.085);border-color:rgba(232,231,225,.2)}
.prem-btn-quiet{background:transparent;color:var(--p-mute);padding:0 10px}
.prem-btn-quiet:hover:not(:disabled){color:var(--p-text);background:rgba(232,231,225,.05)}
.prem-btn-label{display:inline-flex;align-items:center;gap:8px;white-space:nowrap}
.prem-spinner{width:12px;height:12px;border-radius:50%;border:1.5px solid rgba(10,12,11,.22);
  border-top-color:#0a0c0b;animation:prem-spin .7s linear infinite}
.prem-btn-glass .prem-spinner,.prem-btn-quiet .prem-spinner{
  border-color:rgba(232,231,225,.2);border-top-color:var(--p-text)}
@keyframes prem-spin{to{transform:rotate(360deg)}}

.prem-link{color:var(--p-mute);font-size:12.5px;text-decoration:none;transition:color .16s}
.prem-link:hover{color:var(--p-text)}
.prem-text-btn{display:inline-flex;align-items:center;gap:6px;min-height:28px;padding:0;border:0;
  background:none;color:var(--p-mute);font:inherit;font-size:12.5px;cursor:pointer;transition:color .16s}
.prem-text-btn:hover{color:var(--p-text)}

/* ── segmented: 3px inset, 9px thumb, no glow ── */
.prem-seg{display:grid;grid-auto-flow:column;grid-auto-columns:1fr;gap:2px;padding:3px;
  border-radius:var(--p-r);background:var(--p-bg);border:1px solid var(--p-line)}
.prem-seg-item{position:relative;display:inline-flex;align-items:center;justify-content:center;height:34px;
  border:0;border-radius:9px;background:transparent;color:var(--p-mute);font:inherit;font-size:12.5px;
  font-weight:500;cursor:pointer;transition:color .16s;-webkit-tap-highlight-color:transparent;white-space:nowrap}
.prem-seg-item:hover,.prem-seg-item[data-on="true"]{color:var(--p-text)}
.prem-seg-thumb{position:absolute;inset:0;border-radius:9px;background:#1c201e;
  box-shadow:inset 0 1px 0 rgba(232,231,225,.09),0 1px 2px rgba(0,0,0,.5)}
.prem-seg-label{position:relative;z-index:1;display:inline-flex;align-items:center;gap:7px}

/* ── dividers, oauth, status ── */
.prem-divider{display:flex;align-items:center;gap:12px;color:var(--p-dim);font-size:10px;
  letter-spacing:.12em;text-transform:uppercase}
.prem-divider::before,.prem-divider::after{content:"";flex:1;height:1px;background:var(--p-line)}
.prem-oauth{display:grid;grid-auto-flow:column;grid-auto-columns:1fr;gap:8px}
.prem-oauth-btn{display:inline-flex;align-items:center;justify-content:center;height:42px;
  border-radius:var(--p-r);border:1px solid rgba(232,231,225,.1);background:transparent;
  color:var(--p-text-2);cursor:pointer;transition:background .16s,border-color .16s,color .16s}
.prem-oauth-btn:hover{background:rgba(232,231,225,.06);border-color:rgba(232,231,225,.19);color:var(--p-text)}
.prem-oauth-btn svg{width:15px;height:15px}
.prem-strength{display:flex;align-items:center;gap:10px;margin-top:1px}
.prem-strength-bars{display:flex;gap:3px;flex:1}
.prem-strength-bars i{height:2px;flex:1;border-radius:2px;background:var(--p-line-2);transition:background .22s}
.prem-strength-bars i.on{background:var(--p-text-2)}
.prem-strength-label{min-width:40px;text-align:right;font-size:10px;letter-spacing:.06em;text-transform:uppercase;color:var(--p-dim)}
.prem-banner{display:flex;align-items:flex-start;gap:10px;padding:12px 14px;border-radius:var(--p-r);
  border:1px solid var(--p-line-2);background:rgba(232,231,225,.025);
  font-size:12.5px;line-height:1.55;color:var(--p-text-2)}
.prem-banner-err{border-color:rgba(224,144,127,.28);background:rgba(224,144,127,.05);color:#eec2b8}
.prem-banner svg{flex:none;margin-top:1px}
.prem-kv{display:flex;align-items:baseline;justify-content:space-between;gap:16px;font-size:12.5px}
.prem-kv .k{color:var(--p-mute)}
.prem-kv .v{color:var(--p-text);font-variant-numeric:tabular-nums}

/* ── lists: hairline rows, no cards inside cards ── */
.prem-list{list-style:none;margin:0;padding:0}
.prem-list-row{display:flex;align-items:center;justify-content:space-between;gap:16px;
  padding:13px 0;border-bottom:1px solid var(--p-line)}
.prem-list-row:first-child{border-top:1px solid var(--p-line)}

.prem :is(button,a,input,select,textarea):focus-visible{outline:1px solid rgba(232,231,225,.6);outline-offset:2px}
@media(prefers-reduced-motion:reduce){.prem *{animation:none!important;transition-duration:.01ms!important}}
`;


export const GoogleMark = () => (
  <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
    <path d="M12.545 10.239v3.821h5.445c-.712 2.315-2.647 3.972-5.445 3.972a6.033 6.033 0 1 1 0-12.064c1.498 0 2.866.549 3.921 1.453l2.814-2.814A9.969 9.969 0 0 0 12.545 2C7.021 2 2.543 6.478 2.543 12s4.478 10 10.002 10c8.396 0 10.249-7.85 9.426-11.748l-9.426-.013Z" />
  </svg>
);

export const DiscordMark = () => (
  <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
    <path d="M20.317 4.37a19.79 19.79 0 0 0-4.885-1.515.074.074 0 0 0-.078.037c-.211.375-.445.865-.608 1.25a18.27 18.27 0 0 0-5.487 0 12.64 12.64 0 0 0-.617-1.25.077.077 0 0 0-.079-.037A19.736 19.736 0 0 0 3.677 4.37a.07.07 0 0 0-.032.027C.533 9.046-.32 13.58.099 18.057a.082.082 0 0 0 .031.057 19.9 19.9 0 0 0 5.993 3.03.078.078 0 0 0 .084-.028c.462-.63.873-1.295 1.226-1.994a.076.076 0 0 0-.042-.106 13.107 13.107 0 0 1-1.872-.892.077.077 0 0 1-.008-.128c.126-.094.252-.192.372-.291a.074.074 0 0 1 .078-.011c3.928 1.793 8.18 1.793 12.062 0a.074.074 0 0 1 .078.01c.121.099.247.198.373.292a.077.077 0 0 1-.007.128 12.299 12.299 0 0 1-1.873.892.076.076 0 0 0-.041.107c.36.698.772 1.363 1.225 1.993a.076.076 0 0 0 .084.029 19.839 19.839 0 0 0 6.002-3.03.077.077 0 0 0 .032-.054c.5-5.177-.838-9.674-3.549-13.66a.061.061 0 0 0-.031-.03ZM8.02 15.331c-1.183 0-2.157-1.085-2.157-2.419 0-1.333.956-2.419 2.157-2.419 1.21 0 2.176 1.096 2.157 2.42 0 1.333-.956 2.418-2.157 2.418Zm7.975 0c-1.183 0-2.157-1.085-2.157-2.419 0-1.333.955-2.419 2.157-2.419 1.21 0 2.176 1.096 2.157 2.42 0 1.333-.946 2.418-2.157 2.418Z" />
  </svg>
);
