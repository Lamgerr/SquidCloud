import React, { useState, useEffect, useRef, useCallback, useMemo } from 'react';
import { useNavigate } from 'react-router-dom';
import { motion, AnimatePresence, MotionConfig } from 'framer-motion';
import { cn } from '@/lib/utils';
import { supabase } from '@/integrations/supabase/client';
import { useAuth } from '@/contexts/AuthContext';
import { useBYOK } from '@/hooks/use-byok';
import { useToast } from '@/hooks/use-toast';
import { registerPasskey, isPasskeyAvailable } from '@/lib/webauthn';
import SquidLogo from '@/components/ui/SquidLogo';
import {
  User, Mail, Key, Shield, Check, ChevronRight, Upload,
  Fingerprint, Lock,
  CheckCircle2, Loader2, Eye, EyeOff,
  AlertCircle, Plus,
} from '@/lib/icon-map';

import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import {
  AlertDialog,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@/components/ui/alert-dialog';

/* ── Custom Architectural Provider Marks ───────────────────────────── */

function SquidCloudLogo() {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.4" strokeLinecap="round" strokeLinejoin="round" className="w-5 h-5" aria-hidden="true">
      <path d="M17 14.5a4 4 0 1 0-3.3-6.8 5 5 0 0 0-8.2 4.3A3 3 0 0 0 7 18h10a3 3 0 0 0 0-3.5" />
      <path d="M11 14l2-2-2-2" />
      <path d="M13 12h-4" />
    </svg>
  );
}

function AwsS3Logo() {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.4" strokeLinecap="round" strokeLinejoin="round" className="w-5 h-5" aria-hidden="true">
      <path d="M12 3l8.5 4.8v8.4L12 21l-8.5-4.8V7.8L12 3z" />
      <path d="M3.5 7.8L12 12.6l8.5-4.8" />
      <path d="M12 12.6V21" />
    </svg>
  );
}

function GcpLogo() {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.4" strokeLinecap="round" strokeLinejoin="round" className="w-5 h-5" aria-hidden="true">
      <circle cx="12" cy="12" r="8.5" />
      <path d="M12 4.5l4.8 7.5-4.8 7.5-4.8-7.5L12 4.5z" strokeWidth="1.1" />
      <path d="M4.5 12h15" />
    </svg>
  );
}

function OracleLogo() {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.4" className="w-5 h-5" aria-hidden="true">
      <rect x="3.5" y="7" width="17" height="10" rx="5" />
      <rect x="7.5" y="10" width="9" height="4" rx="2" strokeWidth="1.2" />
    </svg>
  );
}

function ArrowLeftIcon({ className = 'w-4 h-4' }: { className?: string }) {
  return (
    <svg viewBox="0 0 16 16" fill="none" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" className={className} aria-hidden="true">
      <path d="M10.5 3.5L6 8l4.5 4.5" />
    </svg>
  );
}

const STORAGE_PROVIDERS = [
  {
    id: 'squidcloud',
    label: 'SquidCloud',
    tag: 'Zero-knowledge native',
    latency: 'Global edge',
    Logo: SquidCloudLogo,
    available: true,
  },
  {
    id: 'aws-s3',
    label: 'AWS S3',
    tag: 'Bring your bucket',
    latency: 'Planned',
    Logo: AwsS3Logo,
    available: false,
  },
  {
    id: 'gcp',
    label: 'GCP Storage',
    tag: 'Multi-region object',
    latency: 'Planned',
    Logo: GcpLogo,
    available: false,
  },
  {
    id: 'oracle',
    label: 'Oracle Cloud',
    tag: 'Archive compatible',
    latency: 'Planned',
    Logo: OracleLogo,
    available: false,
  },
];

const STEPS = [
  { id: 1, code: '01', name: 'Identity', caption: 'Profile & handle' },
  { id: 2, code: '02', name: 'Vault', caption: 'Workspace & host' },
  { id: 3, code: '03', name: 'Defense', caption: 'Passkey & BYOK' },
  { id: 4, code: '04', name: 'Seal', caption: 'Review & launch' },
];

const LOADING_LINES = [
  'Allocating isolated vault space…',
  'Verifying zero-knowledge handshake…',
  'Preparing your workspace…',
];

function base64ToBlob(b64: string, mime: string): Blob {
  const binary = atob(b64.split(',')[1] || b64);
  const arr = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) arr[i] = binary.charCodeAt(i);
  return new Blob([arr], { type: mime });
}

/* Pure deterministic visual fingerprint for the live Vault Specimen */
function computeFingerprint(seed: string): string {
  let h1 = 0xdeadbeef ^ seed.length;
  let h2 = 0x41c6ce57 ^ seed.length;
  for (let i = 0; i < seed.length; i++) {
    const ch = seed.charCodeAt(i);
    h1 = Math.imul(h1 ^ ch, 2654435761);
    h2 = Math.imul(h2 ^ ch, 1597334677);
  }
  h1 = Math.imul(h1 ^ (h1 >>> 16), 2246822507) ^ Math.imul(h2 ^ (h2 >>> 13), 3266489909);
  h2 = Math.imul(h2 ^ (h2 >>> 16), 2246822507) ^ Math.imul(h1 ^ (h1 >>> 13), 3266489909);
  const hex = ((h2 >>> 0).toString(16).padStart(8, '0') + (h1 >>> 0).toString(16).padStart(8, '0')).toUpperCase();
  return `${hex.slice(0, 4)} · ${hex.slice(4, 8)} · ${hex.slice(8, 12)} · ${hex.slice(12, 16)}`;
}

function slugifyWorkspace(name: string): string {
  const clean = name.toLowerCase().trim().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '');
  return clean || 'private-vault';
}

/* ── Scoped Editorial Styles ───────────────────────────────────────── */

const OB_CSS = `
@import url('https://fonts.googleapis.com/css2?family=Instrument+Serif:ital@0;1&family=JetBrains+Mono:wght@400;500&family=Plus+Jakarta+Sans:wght@400;500;600;700&display=swap');

.ob-root {
  --ob-bg: #050506;
  --ob-surface: #0B0B0E;
  --ob-surface-2: #111115;
  --ob-ink: #F4F3EE;
  --ob-ash: #A3A29A;
  --ob-dim: #85847C;
  --ob-line: rgba(244, 243, 238, 0.09);
  --ob-line-strong: rgba(244, 243, 238, 0.22);
  --ob-gold: #E8C547;
  --ob-gold-soft: rgba(232, 197, 71, 0.12);
  --ob-emerald: #4ADE80;
  --ob-danger: #F87171;
  font-family: 'Plus Jakarta Sans', system-ui, -apple-system, sans-serif;
  background-color: var(--ob-bg);
  color: var(--ob-ink);
  -webkit-font-smoothing: antialiased;
}

.ob-serif {
  font-family: 'Instrument Serif', Georgia, serif;
  font-weight: 400;
  letter-spacing: -0.02em;
}

.ob-mono {
  font-family: 'JetBrains Mono', ui-monospace, SFMono-Regular, monospace;
}

/* Subtle obsidian grid + overhead darkroom lamp */
.ob-grid-bg {
  background-image:
    linear-gradient(to right, rgba(244, 243, 238, 0.032) 1px, transparent 1px),
    linear-gradient(to bottom, rgba(244, 243, 238, 0.032) 1px, transparent 1px);
  background-size: 56px 56px;
}

.ob-lamp {
  background:
    radial-gradient(48% 42% at 72% 8%, rgba(244, 243, 238, 0.065), transparent 72%),
    radial-gradient(38% 36% at 18% 92%, rgba(232, 197, 71, 0.045), transparent 70%);
}

/* Tactile physical keycap (inspired by editorial shortcut hardware) */
.ob-kbd {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 24px;
  height: 22px;
  padding: 0 6px;
  font-family: 'JetBrains Mono', monospace;
  font-size: 10px;
  font-weight: 500;
  color: var(--ob-bg);
  background: linear-gradient(180deg, #F6F5F0 0%, #D9D7CE 100%);
  border-radius: 5px;
  box-shadow: 0 2px 0 #7E7C74, inset 0 1px 0 #FFFFFF;
}

.ob-kbd-gold {
  color: #121006;
  background: linear-gradient(180deg, #F4D86A 0%, #DFB634 100%);
  box-shadow: 0 2px 0 #8F6F12, inset 0 1px 0 #FFF3BC;
}

/* Sculpted input fields */
.ob-field {
  width: 100%;
  height: 48px;
  background: rgba(244, 243, 238, 0.025);
  border: 1px solid var(--ob-line-strong);
  border-radius: 6px;
  color: var(--ob-ink);
  font-size: 14.5px;
  transition: border-color 0.2s ease, background-color 0.2s ease, box-shadow 0.2s ease;
}
.ob-field::placeholder { color: #6E6D66; }
.ob-field:hover:not(:disabled) { border-color: rgba(244, 243, 238, 0.34); }
.ob-field:focus {
  outline: none;
  border-color: var(--ob-gold);
  background: rgba(244, 243, 238, 0.045);
  box-shadow: 0 0 0 3px rgba(232, 197, 71, 0.14);
}
.ob-field:disabled {
  background: rgba(244, 243, 238, 0.015);
  border-color: var(--ob-line);
  color: var(--ob-dim);
  cursor: not-allowed;
}

/* Primary & Secondary CTAs */
.ob-btn-primary {
  background: var(--ob-ink) !important;
  color: var(--ob-bg) !important;
  border: 1px solid var(--ob-ink) !important;
  border-radius: 999px !important;
  font-weight: 600 !important;
  transition: transform 0.18s cubic-bezier(0.16, 1, 0.3, 1), background-color 0.18s ease, box-shadow 0.18s ease !important;
}
.ob-btn-primary:hover:not(:disabled) {
  background: #FFFFFF !important;
  transform: translateY(-1px);
  box-shadow: 0 12px 30px -10px rgba(244, 243, 238, 0.28);
}
.ob-btn-primary:active:not(:disabled) { transform: scale(0.985); }
.ob-btn-primary:focus-visible { outline: 2px solid var(--ob-gold); outline-offset: 3px; }

.ob-btn-ghost {
  background: transparent !important;
  color: var(--ob-ash) !important;
  border: 1px solid var(--ob-line-strong) !important;
  border-radius: 999px !important;
  font-weight: 500 !important;
  transition: border-color 0.18s ease, color 0.18s ease, background-color 0.18s ease !important;
}
.ob-btn-ghost:hover:not(:disabled) {
  color: var(--ob-ink) !important;
  border-color: rgba(244, 243, 238, 0.42) !important;
  background: rgba(244, 243, 238, 0.04) !important;
}
.ob-btn-ghost:focus-visible { outline: 2px solid var(--ob-gold); outline-offset: 3px; }

/* Specimen dashed callout frame */
.ob-specimen-box {
  border: 1px dashed rgba(232, 197, 71, 0.55);
  border-radius: 4px;
}

/* Keyframes */
@keyframes obDrawCheck { to { stroke-dashoffset: 0; } }
.ob-draw-check {
  stroke-dasharray: 28;
  stroke-dashoffset: 28;
  animation: obDrawCheck 0.55s cubic-bezier(0.16, 1, 0.3, 1) 0.12s forwards;
}

@keyframes obPulse {
  0%, 100% { opacity: 0.45; transform: scale(1); }
  50% { opacity: 1; transform: scale(1.06); }
}
.ob-pulse { animation: obPulse 2.4s ease-in-out infinite; }

@keyframes obScan {
  0% { transform: translateY(-100%); opacity: 0; }
  20% { opacity: 0.55; }
  80% { opacity: 0.55; }
  100% { transform: translateY(420%); opacity: 0; }
}
.ob-scan { animation: obScan 5.5s cubic-bezier(0.4, 0, 0.2, 1) infinite; }

@media (prefers-reduced-motion: reduce) {
  .ob-pulse, .ob-scan { animation: none !important; }
  .ob-draw-check { stroke-dashoffset: 0; animation: none; }
}
`;

/* ── Loading Sequence ──────────────────────────────────────────────── */

function LoadingScreen() {
  const [idx, setIdx] = useState(0);

  useEffect(() => {
    const t = window.setInterval(() => setIdx(v => (v + 1) % LOADING_LINES.length), 1400);
    return () => window.clearInterval(t);
  }, []);

  return (
    <MotionConfig reducedMotion="user">
      <div className="ob-root fixed inset-0 flex flex-col items-center justify-center px-6">
        <style>{OB_CSS}</style>
        <div className="ob-grid-bg fixed inset-0 pointer-events-none opacity-60" aria-hidden="true" />
        <div className="ob-lamp fixed inset-0 pointer-events-none" aria-hidden="true" />

        <div className="relative z-10 flex flex-col items-center gap-6">
          <div className="relative flex items-center justify-center w-16 h-16 border border-[rgba(244,243,238,0.14)] rounded-full bg-[#0B0B0E]">
            <div className="ob-pulse">
              <SquidLogo size={30} />
            </div>
            <span className="absolute -top-1 -right-1 w-2 h-2 rounded-full bg-[#E8C547]" aria-hidden="true" />
          </div>

          <div className="text-center space-y-2">
            <p className="ob-mono text-[11px] uppercase tracking-[0.2em] text-[#85847C]">
              SquidCloud // Initialization
            </p>
            <AnimatePresence mode="wait" initial={false}>
              <motion.p
                key={idx}
                initial={{ opacity: 0, y: 6 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0, y: -6 }}
                transition={{ duration: 0.28, ease: [0.16, 1, 0.3, 1] }}
                className="text-sm text-[#F4F3EE]/80"
                aria-live="polite"
              >
                {LOADING_LINES[idx]}
              </motion.p>
            </AnimatePresence>
          </div>
        </div>
      </div>
    </MotionConfig>
  );
}

/* ── Right Stage: Live Cryptographic Vault Specimen ────────────────── */

function VaultSpecimen({
  step,
  form,
  workspaceName,
  provider,
  hasPasskey,
  byokEnabled,
  celebrating,
}: {
  step: number;
  form: { username: string; email: string; photo: string | null };
  workspaceName: string;
  provider: string;
  hasPasskey: boolean;
  byokEnabled: boolean;
  celebrating: boolean;
}) {
  const providerObj = STORAGE_PROVIDERS.find(p => p.id === provider) || STORAGE_PROVIDERS[0];
  const ProviderLogo = providerObj.Logo;
  const slug = slugifyWorkspace(workspaceName);
  const fingerprint = useMemo(
    () => computeFingerprint(`${form.username}|${workspaceName}|${provider}|${byokEnabled}`),
    [form.username, workspaceName, provider, byokEnabled]
  );

  const initials = (form.username || form.email || 'SC')
    .trim()
    .slice(0, 2)
    .toUpperCase();

  const defenseScore = 1 + (hasPasskey ? 1 : 0) + (byokEnabled ? 1 : 0);

  return (
    <aside
      aria-label="Live vault preview"
      className="relative flex flex-col justify-between h-full min-h-[540px] border border-[rgba(244,243,238,0.11)] bg-[#0B0B0E]/90 rounded-lg p-7 xl:p-8 overflow-hidden"
    >
      {/* Subtle architectural corner marks */}
      <span className="pointer-events-none absolute top-3 left-3 w-2.5 h-2.5 border-t border-l border-[rgba(244,243,238,0.28)]" aria-hidden="true" />
      <span className="pointer-events-none absolute top-3 right-3 w-2.5 h-2.5 border-t border-r border-[rgba(244,243,238,0.28)]" aria-hidden="true" />
      <span className="pointer-events-none absolute bottom-3 left-3 w-2.5 h-2.5 border-b border-l border-[rgba(244,243,238,0.28)]" aria-hidden="true" />
      <span className="pointer-events-none absolute bottom-3 right-3 w-2.5 h-2.5 border-b border-r border-[rgba(244,243,238,0.28)]" aria-hidden="true" />

      {/* Subtle vertical scanner beam */}
      <div
        className="ob-scan pointer-events-none absolute inset-x-0 top-0 h-24 bg-gradient-to-b from-transparent via-[rgba(232,197,71,0.045)] to-transparent"
        aria-hidden="true"
      />

      {/* Top Specimen Header */}
      <div className="relative z-10 flex items-center justify-between gap-3 pb-5 border-b border-[rgba(244,243,238,0.09)]">
        <div className="flex items-center gap-2.5">
          <span
            className={cn(
              'w-2 h-2 rounded-full transition-colors duration-300',
              celebrating ? 'bg-[#4ADE80]' : 'bg-[#E8C547]'
            )}
            aria-hidden="true"
          />
          <span className="ob-mono text-[11px] uppercase tracking-[0.18em] text-[#A3A29A]">
            {celebrating ? 'Vault Sealed' : 'Live Specimen'}
          </span>
        </div>
        <span className="ob-mono text-[11px] text-[#85847C]">
          AES-256-GCM
        </span>
      </div>

      {/* Central Identity & Vault Card */}
      <div className="relative z-10 my-7 space-y-6">
        {/* Identity block with editorial annotation */}
        <div className="relative">
          <div className="flex items-center gap-4">
            <div
              className={cn(
                'relative w-14 h-14 rounded-full overflow-hidden border transition-colors duration-300 shrink-0 flex items-center justify-center bg-[#141418]',
                step === 1 ? 'border-[#E8C547]' : 'border-[rgba(244,243,238,0.18)]'
              )}
            >
              {form.photo ? (
                <img src={form.photo} alt="" className="w-full h-full object-cover" />
              ) : (
                <span className="ob-serif text-xl text-[#F4F3EE] tracking-normal">{initials}</span>
              )}
            </div>
            <div className="min-w-0 flex-1">
              <div className="flex items-center gap-2">
                <p className="text-[17px] font-semibold text-[#F4F3EE] truncate">
                  {form.username.trim() || 'Unnamed Operator'}
                </p>
                {step === 1 && (
                  <span className="ob-mono text-[10px] px-1.5 py-0.5 rounded bg-[rgba(232,197,71,0.14)] text-[#E8C547] shrink-0">
                    EDITING
                  </span>
                )}
              </div>
              <p className="ob-mono text-xs text-[#85847C] truncate mt-0.5">
                {form.email || 'pending@squidcloud.io'}
              </p>
            </div>
          </div>
        </div>

        {/* Workspace Blueprint Box */}
        <div
          className={cn(
            'p-4 rounded-md border transition-all duration-300 bg-[#050506]/75',
            step === 2
              ? 'border-[#E8C547]/70 shadow-[0_0_0_1px_rgba(232,197,71,0.15)]'
              : 'border-[rgba(244,243,238,0.09)]'
          )}
        >
          <div className="flex items-center justify-between text-[11px] ob-mono text-[#85847C] mb-2">
            <span>WORKSPACE NODE</span>
            <span className="inline-flex items-center gap-1.5 text-[#F4F3EE]">
              <ProviderLogo />
              {providerObj.label}
            </span>
          </div>
          <p className="ob-serif text-2xl text-[#F4F3EE] truncate">
            {workspaceName.trim() || 'Untitled Vault'}
          </p>
          <p className="ob-mono text-[11px] text-[#85847C] mt-1.5 truncate">
            https://{slug}.squidcloud.app
          </p>
        </div>

        {/* Cryptographic Layers Stack */}
        <div
          className={cn(
            'p-4 rounded-md border transition-all duration-300 bg-[#050506]/75 space-y-3',
            step === 3
              ? 'border-[#E8C547]/70 shadow-[0_0_0_1px_rgba(232,197,71,0.15)]'
              : 'border-[rgba(244,243,238,0.09)]'
          )}
        >
          <div className="flex items-center justify-between">
            <span className="ob-mono text-[11px] text-[#85847C]">DEFENSE POSTURE</span>
            <span className="ob-mono text-[11px] text-[#E8C547]">
              {defenseScore}/3 LAYERS
            </span>
          </div>

          <div className="space-y-2">
            {[
              { label: 'Client-side AES-256-GCM', active: true, note: 'Default' },
              { label: 'WebAuthn Biometric Passkey', active: hasPasskey, note: hasPasskey ? 'Bound' : 'Optional' },
              { label: 'Bring Your Own Key (BYOK)', active: byokEnabled, note: byokEnabled ? 'Sealed' : 'Optional' },
            ].map(layer => (
              <div
                key={layer.label}
                className="flex items-center justify-between gap-2 text-xs py-1.5 border-t border-[rgba(244,243,238,0.06)] first:border-t-0 first:pt-0"
              >
                <span className={cn('flex items-center gap-2', layer.active ? 'text-[#F4F3EE]' : 'text-[#85847C]')}>
                  <span
                    className={cn(
                      'w-1.5 h-1.5 rounded-full transition-colors duration-300',
                      layer.active ? 'bg-[#4ADE80]' : 'bg-[rgba(244,243,238,0.2)]'
                    )}
                    aria-hidden="true"
                  />
                  {layer.label}
                </span>
                <span className={cn('ob-mono text-[10px] uppercase tracking-wider', layer.active ? 'text-[#4ADE80]' : 'text-[#85847C]')}>
                  {layer.note}
                </span>
              </div>
            ))}
          </div>
        </div>
      </div>

      {/* Bottom Fingerprint Telemetry */}
      <div className="relative z-10 pt-4 border-t border-[rgba(244,243,238,0.09)] flex items-center justify-between gap-3">
        <div>
          <p className="ob-mono text-[10px] uppercase tracking-[0.16em] text-[#85847C]">
            Vault Fingerprint
          </p>
          <p className="ob-mono text-xs text-[#F4F3EE]/90 mt-1 tracking-wider">
            {fingerprint}
          </p>
        </div>
        <div className="ob-specimen-box px-2.5 py-1 text-right">
          <span className="ob-mono text-[10px] text-[#E8C547] block leading-tight">ZERO-KNOWLEDGE</span>
          <span className="ob-mono text-[10px] text-[#85847C] block leading-tight">CIPHERTEXT ONLY</span>
        </div>
      </div>
    </aside>
  );
}

/* ── Step 1: Identity ──────────────────────────────────────────────── */

function ProfileStep({
  form,
  onChange,
  onPhotoChange,
}: {
  form: { username: string; email: string; photo: string | null };
  onChange: (f: { username: string; email: string; photo: string | null }) => void;
  onPhotoChange: (b64: string) => void;
}) {
  const fileRef = useRef<HTMLInputElement>(null);

  const handlePhoto = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => onPhotoChange(reader.result as string);
    reader.readAsDataURL(file);
  };

  return (
    <div className="space-y-8">
      <div>
        <p className="ob-mono text-[11px] uppercase tracking-[0.2em] text-[#E8C547]">
          Chapter 01 — Identity
        </p>
        <h1 className="ob-serif text-4xl sm:text-[46px] leading-[1.03] text-[#F4F3EE] mt-2">
          Claim your <em className="italic text-[#E8C547]">private</em> handle.
        </h1>
        <p className="text-sm text-[#A3A29A] mt-3 max-w-md leading-relaxed">
          Three brief chapters — under a minute — and your encrypted cloud is live.
        </p>
      </div>

      {/* Portrait Aperture Upload */}
      <div className="flex items-center gap-5 p-4 rounded-lg border border-[rgba(244,243,238,0.1)] bg-[#0B0B0E]/80">
        <button
          type="button"
          onClick={() => fileRef.current?.click()}
          aria-label={form.photo ? 'Change profile photo' : 'Upload profile photo'}
          className="group relative w-[72px] h-[72px] rounded-full overflow-hidden border border-[rgba(244,243,238,0.2)] hover:border-[#E8C547] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#E8C547] focus-visible:ring-offset-2 focus-visible:ring-offset-[#050506] transition-all shrink-0 bg-[#121216]"
        >
          {form.photo ? (
            <img src={form.photo} alt="" className="w-full h-full object-cover" />
          ) : (
            <div className="w-full h-full flex items-center justify-center">
              <User className="w-6 h-6 text-[#85847C] group-hover:text-[#F4F3EE] transition-colors" />
            </div>
          )}
          <div className="absolute inset-0 bg-black/60 opacity-0 group-hover:opacity-100 transition-opacity flex items-center justify-center">
            <Upload className="w-4 h-4 text-[#E8C547]" />
          </div>
        </button>
        <input
          ref={fileRef}
          type="file"
          accept="image/*"
          className="hidden"
          onChange={handlePhoto}
        />
        <div className="space-y-1 min-w-0">
          <p className="text-sm font-medium text-[#F4F3EE]">
            {form.photo ? 'Portrait captured' : 'Profile portrait'}
          </p>
          <p className="text-xs text-[#85847C]">
            {form.photo
              ? 'Click the aperture to swap your image.'
              : 'Optional. Shown inside your workspace and shared links.'}
          </p>
          <button
            type="button"
            onClick={() => fileRef.current?.click()}
            className="ob-mono text-[11px] text-[#E8C547] hover:underline focus-visible:outline-none focus-visible:underline pt-0.5 inline-block"
          >
            {form.photo ? 'Replace image →' : 'Choose file →'}
          </button>
        </div>
      </div>

      {/* Inputs */}
      <div className="space-y-5">
        <div className="space-y-2">
          <Label htmlFor="ob-username" className="ob-mono text-[11px] uppercase tracking-[0.14em] text-[#A3A29A]">
            Username <span className="text-[#E8C547]">*</span>
          </Label>
          <div className="relative">
            <User className="pointer-events-none absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-[#85847C]" aria-hidden="true" />
            <input
              id="ob-username"
              autoFocus
              value={form.username}
              onChange={e => onChange({ ...form, username: e.target.value })}
              placeholder="e.g. ada.lovelace"
              autoComplete="username"
              className="ob-field pl-10 pr-4"
            />
          </div>
        </div>

        <div className="space-y-2">
          <div className="flex items-center justify-between">
            <Label htmlFor="ob-email" className="ob-mono text-[11px] uppercase tracking-[0.14em] text-[#A3A29A]">
              Verified Email
            </Label>
            <span className="ob-mono text-[10px] text-[#85847C] uppercase tracking-wider">Locked</span>
          </div>
          <div className="relative">
            <Mail className="pointer-events-none absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-[#85847C]" aria-hidden="true" />
            <input
              id="ob-email"
              value={form.email}
              disabled
              className="ob-field pl-10 pr-4"
            />
          </div>
        </div>
      </div>
    </div>
  );
}

/* ── Step 2: Workspace + Storage Host ──────────────────────────────── */

function WorkspaceStep({
  workspaceName,
  setWorkspaceName,
  provider,
  setProvider,
}: {
  workspaceName: string;
  setWorkspaceName: (v: string) => void;
  provider: string;
  setProvider: (v: string) => void;
}) {
  return (
    <div className="space-y-8">
      <div>
        <p className="ob-mono text-[11px] uppercase tracking-[0.2em] text-[#E8C547]">
          Chapter 02 — Vault
        </p>
        <h1 className="ob-serif text-4xl sm:text-[46px] leading-[1.03] text-[#F4F3EE] mt-2">
          Name your <em className="italic text-[#E8C547]">sanctuary</em>.
        </h1>
        <p className="text-sm text-[#A3A29A] mt-3 max-w-md leading-relaxed">
          Organize personal archives, client records, or studio assets inside a dedicated encrypted workspace.
        </p>
      </div>

      <div className="space-y-2">
        <Label htmlFor="ob-workspace" className="ob-mono text-[11px] uppercase tracking-[0.14em] text-[#A3A29A]">
          Workspace Name <span className="text-[#E8C547]">*</span>
        </Label>
        <input
          id="ob-workspace"
          autoFocus
          value={workspaceName}
          onChange={e => setWorkspaceName(e.target.value)}
          placeholder="e.g. Northstar Studio or Personal Archive"
          className="ob-field px-4"
        />
        <p className="ob-mono text-[11px] text-[#85847C]">
          Subdomain preview: <span className="text-[#F4F3EE]">{slugifyWorkspace(workspaceName)}.squidcloud.app</span>
        </p>
      </div>

      <div className="space-y-3">
        <div className="flex items-center justify-between">
          <Label className="ob-mono text-[11px] uppercase tracking-[0.14em] text-[#A3A29A]">
            Storage Host
          </Label>
          <span className="ob-mono text-[10px] text-[#85847C]">External adapters arriving soon</span>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3" role="radiogroup" aria-label="Storage provider">
          {STORAGE_PROVIDERS.map(sp => {
            const Logo = sp.Logo;
            const selected = provider === sp.id && sp.available;
            return (
              <button
                key={sp.id}
                type="button"
                role="radio"
                aria-checked={selected}
                disabled={!sp.available}
                onClick={() => sp.available && setProvider(sp.id)}
                className={cn(
                  'group relative text-left p-4 rounded-md border transition-all duration-200 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#E8C547]',
                  selected
                    ? 'border-[#E8C547] bg-[rgba(232,197,71,0.06)]'
                    : 'border-[rgba(244,243,238,0.1)] bg-[#0B0B0E] hover:border-[rgba(244,243,238,0.28)]',
                  !sp.available && 'opacity-45 cursor-not-allowed hover:border-[rgba(244,243,238,0.1)]'
                )}
              >
                <div className="flex items-start justify-between gap-2">
                  <span className={cn('text-[#F4F3EE]', selected && 'text-[#E8C547]')}>
                    <Logo />
                  </span>
                  {selected ? (
                    <span className="inline-flex items-center gap-1 ob-mono text-[10px] px-1.5 py-0.5 rounded bg-[#E8C547] text-[#050506] font-medium">
                      <Check className="w-3 h-3" /> ACTIVE
                    </span>
                  ) : (
                    <span className="ob-mono text-[10px] uppercase tracking-wider text-[#85847C]">
                      {sp.available ? 'Select' : 'Soon'}
                    </span>
                  )}
                </div>
                <p className="text-sm font-semibold text-[#F4F3EE] mt-3">{sp.label}</p>
                <p className="text-xs text-[#85847C] mt-0.5">{sp.tag}</p>
              </button>
            );
          })}
        </div>
      </div>
    </div>
  );
}

/* ── Step 3: Security (Passkey + BYOK) ─────────────────────────────── */

function SecurityStep({
  passkeyAvailable,
  hasPasskey,
  isCheckingPasskey,
  onPasskeySetup,
  byokEnabled,
  onOpenBYOK,
  passkeyLoading,
  byokLoading,
}: {
  passkeyAvailable: boolean;
  hasPasskey: boolean;
  isCheckingPasskey: boolean;
  onPasskeySetup: () => Promise<void>;
  byokEnabled: boolean;
  onOpenBYOK: () => void;
  passkeyLoading: boolean;
  byokLoading: boolean;
}) {
  return (
    <div className="space-y-7">
      <div>
        <p className="ob-mono text-[11px] uppercase tracking-[0.2em] text-[#E8C547]">
          Chapter 03 — Defense
        </p>
        <h1 className="ob-serif text-4xl sm:text-[46px] leading-[1.03] text-[#F4F3EE] mt-2">
          Forge your <em className="italic text-[#E8C547]">keys</em>.
        </h1>
        <p className="text-sm text-[#A3A29A] mt-3 max-w-md leading-relaxed">
          Your vault is already AES-256-GCM encrypted by default. Add hardware biometrics or a personal master key now—or configure them later in settings.
        </p>
      </div>

      <div className="space-y-4">
        {/* Passkey Module */}
        <div
          className={cn(
            'p-5 rounded-lg border transition-colors bg-[#0B0B0E]',
            hasPasskey ? 'border-[#4ADE80]/40' : 'border-[rgba(244,243,238,0.12)]'
          )}
        >
          <div className="flex items-start justify-between gap-4">
            <div className="flex items-start gap-3.5 min-w-0">
              <div
                className={cn(
                  'w-10 h-10 rounded-md border flex items-center justify-center shrink-0',
                  hasPasskey
                    ? 'border-[#4ADE80]/40 bg-[#4ADE80]/10 text-[#4ADE80]'
                    : 'border-[rgba(244,243,238,0.14)] bg-[#131318] text-[#F4F3EE]'
                )}
              >
                <Fingerprint className="w-5 h-5" />
              </div>
              <div className="min-w-0">
                <h2 className="text-[15px] font-semibold text-[#F4F3EE]">
                  Biometric Passkey
                </h2>
                <p className="text-xs text-[#A3A29A] mt-1 leading-relaxed">
                  Unlock your vault with Touch ID, Face ID, or a hardware security key.
                </p>
              </div>
            </div>

            {!isCheckingPasskey && passkeyAvailable && (
              <span
                className={cn(
                  'ob-mono text-[10px] uppercase tracking-wider px-2 py-1 rounded shrink-0',
                  hasPasskey
                    ? 'bg-[#4ADE80]/15 text-[#4ADE80]'
                    : 'bg-[rgba(244,243,238,0.06)] text-[#85847C]'
                )}
              >
                {hasPasskey ? 'Bound' : 'Optional'}
              </span>
            )}
          </div>

          <div className="mt-4 pt-4 border-t border-[rgba(244,243,238,0.07)]">
            {isCheckingPasskey && (
              <div className="flex items-center gap-2 text-xs text-[#A3A29A]">
                <Loader2 className="w-3.5 h-3.5 animate-spin text-[#E8C547]" />
                <span>Inspecting device authenticator…</span>
              </div>
            )}

            {!isCheckingPasskey && !passkeyAvailable && (
              <div className="flex items-start gap-2 text-xs text-[#85847C]">
                <AlertCircle className="w-4 h-4 shrink-0 mt-0.5 text-[#85847C]" />
                <span>This browser or device does not expose a platform passkey authenticator.</span>
              </div>
            )}

            {!isCheckingPasskey && passkeyAvailable && !hasPasskey && (
              <Button
                type="button"
                variant="outline"
                onClick={onPasskeySetup}
                disabled={passkeyLoading}
                className="ob-btn-ghost w-full h-10 text-xs"
              >
                {passkeyLoading ? (
                  <Loader2 className="w-3.5 h-3.5 mr-2 animate-spin" />
                ) : (
                  <Plus className="w-3.5 h-3.5 mr-2" />
                )}
                Register Passkey
              </Button>
            )}

            {!isCheckingPasskey && passkeyAvailable && hasPasskey && (
              <div className="flex items-center gap-2 text-xs text-[#4ADE80]">
                <CheckCircle2 className="w-4 h-4 shrink-0" />
                <span>Biometric passkey verified and linked to your account.</span>
              </div>
            )}
          </div>
        </div>

        {/* BYOK Module */}
        <div
          className={cn(
            'p-5 rounded-lg border transition-colors bg-[#0B0B0E]',
            byokEnabled ? 'border-[#4ADE80]/40' : 'border-[rgba(244,243,238,0.12)]'
          )}
        >
          <div className="flex items-start justify-between gap-4">
            <div className="flex items-start gap-3.5 min-w-0">
              <div
                className={cn(
                  'w-10 h-10 rounded-md border flex items-center justify-center shrink-0',
                  byokEnabled
                    ? 'border-[#4ADE80]/40 bg-[#4ADE80]/10 text-[#4ADE80]'
                    : 'border-[rgba(232,197,71,0.3)] bg-[rgba(232,197,71,0.08)] text-[#E8C547]'
                )}
              >
                <Key className="w-5 h-5" />
              </div>
              <div className="min-w-0">
                <h2 className="text-[15px] font-semibold text-[#F4F3EE]">
                  Bring Your Own Key (BYOK)
                </h2>
                <p className="text-xs text-[#A3A29A] mt-1 leading-relaxed">
                  Wrap every file with a personal passphrase that never leaves your device.
                </p>
              </div>
            </div>

            <span
              className={cn(
                'ob-mono text-[10px] uppercase tracking-wider px-2 py-1 rounded shrink-0',
                byokEnabled
                  ? 'bg-[#4ADE80]/15 text-[#4ADE80]'
                  : 'bg-[rgba(244,243,238,0.06)] text-[#85847C]'
              )}
            >
              {byokEnabled ? 'Sealed' : 'Optional'}
            </span>
          </div>

          <div className="mt-4 pt-4 border-t border-[rgba(244,243,238,0.07)]">
            {!byokEnabled ? (
              <Button
                type="button"
                variant="outline"
                onClick={onOpenBYOK}
                disabled={byokLoading}
                className="ob-btn-ghost w-full h-10 text-xs"
              >
                {byokLoading ? (
                  <Loader2 className="w-3.5 h-3.5 mr-2 animate-spin" />
                ) : (
                  <Lock className="w-3.5 h-3.5 mr-2" />
                )}
                Configure Master Encryption Key
              </Button>
            ) : (
              <div className="flex items-center gap-2 text-xs text-[#4ADE80]">
                <CheckCircle2 className="w-4 h-4 shrink-0" />
                <span>Personal encryption key configured and active.</span>
              </div>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}

/* ── Step 4: Final Review & Seal ───────────────────────────────────── */

function SummarySection({
  form,
  workspaceName,
  provider,
  hasPasskey,
  byokEnabled,
  onJumpStep,
}: {
  form: { username: string; email: string; photo: string | null };
  workspaceName: string;
  provider: string;
  hasPasskey: boolean;
  byokEnabled: boolean;
  onJumpStep: (step: number) => void;
}) {
  const providerInfo = STORAGE_PROVIDERS.find(p => p.id === provider);
  const ProviderLogo = providerInfo?.Logo;

  const rows = [
    { label: 'Operator', value: form.username || 'Explorer', editStep: 1 },
    { label: 'Account Email', value: form.email, editStep: null },
    { label: 'Workspace', value: workspaceName, editStep: 2 },
    {
      label: 'Storage Host',
      value: providerInfo?.label || provider,
      icon: ProviderLogo ? <ProviderLogo /> : null,
      editStep: 2,
    },
    {
      label: 'Biometric Passkey',
      value: hasPasskey ? 'Active' : 'Configure later',
      accent: hasPasskey,
      editStep: 3,
    },
    {
      label: 'Personal Key (BYOK)',
      value: byokEnabled ? 'Sealed' : 'Configure later',
      accent: byokEnabled,
      editStep: 3,
    },
  ];

  return (
    <div className="space-y-7">
      <div>
        <p className="ob-mono text-[11px] uppercase tracking-[0.2em] text-[#E8C547]">
          Chapter 04 — Ignition
        </p>
        <h1 className="ob-serif text-4xl sm:text-[46px] leading-[1.03] text-[#F4F3EE] mt-2">
          Ready to seal, <em className="italic text-[#E8C547]">{form.username || 'Explorer'}</em>.
        </h1>
        <p className="text-sm text-[#A3A29A] mt-3 max-w-md leading-relaxed">
          Confirm your vault manifest below. Every setting can be adjusted anytime from your dashboard.
        </p>
      </div>

      <dl className="divide-y divide-[rgba(244,243,238,0.09)] border-y border-[rgba(244,243,238,0.12)]">
        {rows.map(row => (
          <div key={row.label} className="flex items-center justify-between gap-4 py-3.5">
            <dt className="ob-mono text-[11px] uppercase tracking-[0.12em] text-[#85847C]">
              {row.label}
            </dt>
            <dd className="flex items-center gap-3 min-w-0">
              <span
                className={cn(
                  'text-sm font-medium inline-flex items-center gap-2 truncate',
                  row.accent ? 'text-[#4ADE80]' : 'text-[#F4F3EE]'
                )}
              >
                {row.icon}
                {row.value}
              </span>
              {row.editStep && (
                <button
                  type="button"
                  onClick={() => onJumpStep(row.editStep!)}
                  className="ob-mono text-[10px] uppercase tracking-wider text-[#85847C] hover:text-[#E8C547] transition-colors focus-visible:outline-none focus-visible:underline"
                >
                  Edit
                </button>
              )}
            </dd>
          </div>
        ))}
      </dl>
    </div>
  );
}

/* ── BYOK Setup Dialog ─────────────────────────────────────────────── */

function BYOKSetupDialog({
  open,
  onOpenChange,
  onComplete,
}: {
  open: boolean;
  onOpenChange: (v: boolean) => void;
  onComplete: () => void;
}) {
  const { setupAccountKey, isLoading } = useBYOK();
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [error, setError] = useState('');

  const reset = () => {
    setPassword('');
    setConfirmPassword('');
    setShowPassword(false);
    setError('');
  };

  const strengthScore =
    (password.length >= 8 ? 1 : 0) +
    (password.length >= 12 ? 1 : 0) +
    (/[A-Z]/.test(password) && /[a-z]/.test(password) ? 1 : 0) +
    (/\d/.test(password) && /[^A-Za-z0-9]/.test(password) ? 1 : 0);

  const strengthLabel =
    strengthScore <= 1 ? 'Weak' : strengthScore === 2 ? 'Fair' : strengthScore === 3 ? 'Strong' : 'Fortified';

  const handleSetup = async () => {
    if (password !== confirmPassword) {
      setError('Keys do not match.');
      return;
    }
    if (password.length < 8) {
      setError('Key must be at least 8 characters.');
      return;
    }
    setError('');
    try {
      const success = await setupAccountKey(password);
      if (success) {
        reset();
        onComplete();
        onOpenChange(false);
      } else {
        setError('Failed to set up key. Please try again.');
      }
    } catch (err) {
      console.error('BYOK setup error:', err);
      setError('An unexpected error occurred.');
    }
  };

  return (
    <AlertDialog
      open={open}
      onOpenChange={v => {
        if (!v) {
          reset();
          onOpenChange(v);
        }
      }}
    >
      <AlertDialogContent className="ob-root bg-[#0B0B0E] border border-[rgba(244,243,238,0.16)] max-w-md rounded-lg shadow-2xl">
        <AlertDialogHeader>
          <p className="ob-mono text-[10px] uppercase tracking-[0.2em] text-[#E8C547]">
            Zero-Knowledge Master Key
          </p>
          <AlertDialogTitle className="ob-serif text-3xl text-[#F4F3EE] font-normal flex items-center gap-2.5 pt-1">
            <Key className="h-5 w-5 text-[#E8C547]" />
            Create your encryption key
          </AlertDialogTitle>
          <AlertDialogDescription className="text-sm text-[#A3A29A] leading-relaxed">
            This passphrase encrypts your files locally before upload.
            <span className="block mt-2.5 p-2.5 rounded border border-[rgba(232,197,71,0.3)] bg-[rgba(232,197,71,0.08)] text-xs text-[#E8C547] font-medium">
              Because SquidCloud never sees this key, it cannot be recovered if lost. Store a backup safely.
            </span>
          </AlertDialogDescription>
        </AlertDialogHeader>

        <div className="space-y-4 py-3">
          <div className="space-y-2">
            <Label htmlFor="byok-key" className="ob-mono text-[11px] uppercase tracking-[0.14em] text-[#A3A29A]">
              Encryption Key
            </Label>
            <div className="relative">
              <Input
                id="byok-key"
                type={showPassword ? 'text' : 'password'}
                value={password}
                onChange={e => setPassword(e.target.value)}
                placeholder="Minimum 8 characters"
                className="ob-field pr-10 bg-transparent"
              />
              <button
                type="button"
                aria-label={showPassword ? 'Hide encryption key' : 'Show encryption key'}
                className="absolute right-3 top-1/2 -translate-y-1/2 text-[#85847C] hover:text-[#F4F3EE] transition-colors"
                onClick={() => setShowPassword(!showPassword)}
              >
                {showPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
              </button>
            </div>

            {password.length > 0 && (
              <div className="flex items-center gap-3 pt-1">
                <div className="flex gap-1.5 flex-1" aria-hidden="true">
                  {[1, 2, 3, 4].map(n => {
                    const tone =
                      strengthScore <= 1
                        ? 'bg-[#F87171]'
                        : strengthScore === 2
                          ? 'bg-[#E8C547]'
                          : 'bg-[#4ADE80]';
                    return (
                      <div
                        key={n}
                        className={cn(
                          'h-1 flex-1 rounded-full transition-colors duration-200',
                          n <= strengthScore ? tone : 'bg-[rgba(244,243,238,0.12)]'
                        )}
                      />
                    );
                  })}
                </div>
                <span className="ob-mono text-[11px] text-[#A3A29A] w-16 text-right">
                  {strengthLabel}
                </span>
              </div>
            )}
          </div>

          <div className="space-y-2">
            <Label htmlFor="byok-confirm" className="ob-mono text-[11px] uppercase tracking-[0.14em] text-[#A3A29A]">
              Confirm Key
            </Label>
            <Input
              id="byok-confirm"
              type={showPassword ? 'text' : 'password'}
              value={confirmPassword}
              onChange={e => setConfirmPassword(e.target.value)}
              placeholder="Re-enter your key"
              className="ob-field bg-transparent"
            />
            {confirmPassword && password !== confirmPassword && (
              <p className="text-xs text-[#F87171]">Keys do not match.</p>
            )}
          </div>

          {password.length > 0 && password.length < 8 && (
            <p className="text-xs text-[#E8C547]">Key must be at least 8 characters.</p>
          )}
          {error && <p className="text-xs text-[#F87171]">{error}</p>}
        </div>

        <AlertDialogFooter className="gap-2 sm:gap-2">
          <AlertDialogCancel className="ob-btn-ghost mt-0 h-10 px-5 text-xs">
            Cancel
          </AlertDialogCancel>
          <Button
            type="button"
            onClick={handleSetup}
            disabled={isLoading || password.length < 8 || password !== confirmPassword}
            className="ob-btn-primary h-10 px-6 text-xs disabled:opacity-35"
          >
            {isLoading && <Loader2 className="h-3.5 w-3.5 animate-spin mr-2" />}
            Seal Key
          </Button>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}

/* ── Main Onboarding Experience ────────────────────────────────────── */

type Phase = 'loading' | 'setup';

export default function OnboardingSetup() {
  const navigate = useNavigate();
  const { user } = useAuth();
  const { toast } = useToast();

  const [phase, setPhase] = useState<Phase>('loading');
  const [step, setStep] = useState(1);
  const [saving, setSaving] = useState(false);
  const [dir, setDir] = useState(1);
  const [celebrating, setCelebrating] = useState(false);

  const [profileForm, setProfileForm] = useState({
    username: '',
    email: '',
    photo: null as string | null,
  });
  const [workspaceName, setWorkspaceName] = useState('');
  const [provider, setProvider] = useState('squidcloud');

  // Passkey state
  const [passkeyAvailable, setPasskeyAvailable] = useState(false);
  const [hasPasskey, setHasPasskey] = useState(false);
  const [isCheckingPasskey, setIsCheckingPasskey] = useState(true);
  const [passkeyLoading, setPasskeyLoading] = useState(false);

  // BYOK state
  const [byokEnabled, setByokEnabled] = useState(false);
  const [byokLoading] = useState(false);
  const [showBYOKDialog, setShowBYOKDialog] = useState(false);

  const goStep = useCallback(
    (next: number) => {
      if (next < 1 || next > 4 || next === step) return;
      setDir(next > step ? 1 : -1);
      setStep(next);
    },
    [step]
  );

  // ── Initial onboarding check ──
  useEffect(() => {
    if (!user || phase !== 'loading') return;
    setProfileForm(prev => ({
      ...prev,
      email: user.email || '',
      username: user.user_metadata?.full_name || user.email?.split('@')[0] || '',
    }));

    const checkOnboarding = async () => {
      try {
        const { data: p } = await supabase
          .from('profiles')
          .select('onboarding_complete')
          .eq('id', user.id)
          .single();

        if (p?.onboarding_complete) {
          navigate('/dashboard', { replace: true });
          return;
        }
        setPhase('setup');
      } catch {
        setPhase('setup');
      }
    };
    checkOnboarding();
  }, [user, navigate, phase]);

  // ── Inspect Passkey + BYOK status ──
  useEffect(() => {
    if (phase !== 'setup') return;

    const checkSecurity = async () => {
      const available = await isPasskeyAvailable();
      setPasskeyAvailable(available);

      if (!user) return;

      setIsCheckingPasskey(true);
      try {
        const { data: pkData } = await supabase
          .from('user_passkeys')
          .select('*')
          .eq('user_id', user.id)
          .maybeSingle();
        setHasPasskey(!!pkData);
      } catch {
        setHasPasskey(false);
      } finally {
        setIsCheckingPasskey(false);
      }

      try {
        const { data: encData } = await supabase
          .from('user_encryption_settings')
          .select('settings')
          .eq('user_id', user.id)
          .maybeSingle();
        const s = encData?.settings as any;
        setByokEnabled(!!s?.byok_enabled);
      } catch {
        setByokEnabled(false);
      }
    };

    checkSecurity();
  }, [phase, user]);

  // ── Passkey registration ──
  const handleRegisterPasskey = useCallback(async () => {
    if (!user) return;
    setPasskeyLoading(true);
    try {
      toast({
        title: 'Setting up passkey…',
        description: 'Please authenticate with your biometric.',
      });
      const result = await registerPasskey(user.id, user.email || '');
      if (result) {
        toast({
          title: 'Passkey registered!',
          description: 'You can now use biometric to sign in.',
        });
        const { data } = await supabase
          .from('user_passkeys')
          .select('*')
          .eq('user_id', user.id)
          .maybeSingle();
        setHasPasskey(!!data);
      } else {
        toast({
          title: 'Setup cancelled',
          description: 'Passkey registration was cancelled or failed.',
          variant: 'destructive',
        });
      }
    } catch (error: any) {
      console.error('Passkey setup error:', error);
      toast({
        title: 'Passkey setup failed',
        description: error.message || 'Please try again.',
        variant: 'destructive',
      });
    } finally {
      setPasskeyLoading(false);
    }
  }, [user, toast]);

  // ── BYOK re-check ──
  const handleBYOKComplete = useCallback(async () => {
    if (!user) return;
    setByokEnabled(true);
    try {
      const { data: encData } = await supabase
        .from('user_encryption_settings')
        .select('settings')
        .eq('user_id', user.id)
        .maybeSingle();
      const s = encData?.settings as any;
      setByokEnabled(!!s?.byok_enabled);
    } catch (err) {
      console.error('BYOK re-check failed:', err);
    }
  }, [user]);

  const canContinueStep = useCallback(() => {
    if (step === 1) return profileForm.username.trim().length > 0;
    if (step === 2) return workspaceName.trim().length > 0;
    return true;
  }, [step, profileForm.username, workspaceName]);

  // ── Final save & vault entry ──
  const handleComplete = useCallback(async () => {
    if (!user) {
      toast({
        title: 'Session expired',
        description: 'Please sign in again.',
        variant: 'destructive',
      });
      navigate('/auth', { replace: true });
      return;
    }
    if (saving || celebrating) return;

    setSaving(true);
    try {
      let avatarUrl: string | null = null;

      if (profileForm.photo) {
        try {
          const blob = base64ToBlob(profileForm.photo, 'image/png');
          const avatarPath = `${user.id}`;
          const { error: uploadErr } = await supabase.storage
            .from('avatars')
            .upload(avatarPath, blob, { upsert: true, contentType: 'image/png' });
          if (!uploadErr) {
            const { data: urlData } = supabase.storage.from('avatars').getPublicUrl(avatarPath);
            avatarUrl = urlData?.publicUrl || null;
          } else {
            console.error('Avatar upload failed:', uploadErr);
          }
        } catch (avatarErr) {
          console.error('Avatar upload threw:', avatarErr);
        }
      }

      const { error: rpcErr } = await supabase.rpc('complete_onboarding', {
        p_username: profileForm.username || null,
        p_full_name: profileForm.username || null,
        p_avatar_url: avatarUrl,
        p_workspace_name: workspaceName || null,
        p_storage_provider: provider,
        p_onboarding_complete: true,
      });

      if (rpcErr) throw rpcErr;

      setSaving(false);
      setCelebrating(true);
      window.setTimeout(() => navigate('/dashboard', { replace: true }), 1150);
    } catch (err: any) {
      console.error('Onboarding save failed:', err);
      toast({
        title: 'Setup failed',
        description: err?.message || 'Could not save your settings. Please try again.',
        variant: 'destructive',
      });
      setSaving(false);
    }
  }, [user, saving, celebrating, profileForm, workspaceName, provider, navigate, toast]);

  // ── Keyboard shortcut: Enter advances text steps cleanly ──
  useEffect(() => {
    if (phase !== 'setup' || showBYOKDialog) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key !== 'Enter') return;
      const target = e.target as HTMLElement | null;
      if (target && (target.tagName === 'BUTTON' || target.getAttribute('role') === 'radio')) return;
      if (step < 4 && canContinueStep()) {
        e.preventDefault();
        goStep(step + 1);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [phase, showBYOKDialog, step, canContinueStep, goStep]);

  if (phase === 'loading') {
    return <LoadingScreen />;
  }

  const isSummary = step === 4;
  const highestAllowedStep =
    profileForm.username.trim().length === 0
      ? 1
      : workspaceName.trim().length === 0
        ? 2
        : 4;

  return (
    <MotionConfig reducedMotion="user">
      <div className="ob-root min-h-screen w-full relative overflow-x-hidden flex flex-col">
        <style>{OB_CSS}</style>
        <div className="ob-grid-bg fixed inset-0 pointer-events-none opacity-65" aria-hidden="true" />
        <div className="ob-lamp fixed inset-0 pointer-events-none" aria-hidden="true" />

        {/* Persistent Top Architectural Header */}
        <header className="relative z-20 border-b border-[rgba(244,243,238,0.09)] bg-[#050506]/85 backdrop-blur-md">
          <div className="max-w-[1220px] mx-auto px-5 sm:px-8 h-16 flex items-center justify-between gap-4">
            <div className="flex items-center gap-3">
              <SquidLogo size={24} mono />
              <span className="font-semibold text-[15px] tracking-tight text-[#F4F3EE]">
                SquidCloud
              </span>
              <span className="hidden sm:inline-block h-3.5 w-px bg-[rgba(244,243,238,0.16)]" aria-hidden="true" />
              <span className="hidden sm:inline-block ob-mono text-[11px] uppercase tracking-[0.16em] text-[#85847C]">
                Vault Initialization
              </span>
            </div>

            {/* Interactive Chapter Rail */}
            <nav aria-label="Onboarding chapters" className="hidden md:flex items-center gap-1">
              {STEPS.map(item => {
                const isActive = step === item.id;
                const isDone = step > item.id;
                const canJump = item.id <= highestAllowedStep && !celebrating;
                return (
                  <button
                    key={item.id}
                    type="button"
                    disabled={!canJump}
                    onClick={() => canJump && goStep(item.id)}
                    aria-current={isActive ? 'step' : undefined}
                    className={cn(
                      'flex items-center gap-2 px-3 py-1.5 rounded-full text-xs transition-all focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#E8C547]',
                      isActive
                        ? 'bg-[rgba(244,243,238,0.08)] text-[#F4F3EE]'
                        : isDone
                          ? 'text-[#A3A29A] hover:text-[#F4F3EE]'
                          : 'text-[#85847C]/70 cursor-not-allowed'
                    )}
                  >
                    <span
                      className={cn(
                        'ob-mono text-[10px]',
                        isActive ? 'text-[#E8C547]' : isDone ? 'text-[#4ADE80]' : 'text-[#85847C]'
                      )}
                    >
                      {isDone ? '✓' : item.code}
                    </span>
                    <span className="font-medium">{item.name}</span>
                  </button>
                );
              })}
            </nav>

            <div className="ob-mono text-[11px] text-[#85847C]" aria-live="polite">
              <span className="text-[#F4F3EE]">0{step}</span> / 04
            </div>
          </div>

          {/* Crisp Hairline Progress Beam */}
          <div className="h-[2px] w-full bg-[rgba(244,243,238,0.06)]">
            <motion.div
              className="h-full bg-[#E8C547]"
              initial={false}
              animate={{ width: `${(step / 4) * 100}%` }}
              transition={{ duration: 0.45, ease: [0.16, 1, 0.3, 1] }}
            />
          </div>
        </header>

        {/* Main Asymmetric Two-Column Stage */}
        <main className="relative z-10 flex-1 flex items-center">
          <div className="w-full max-w-[1220px] mx-auto px-5 sm:px-8 py-8 sm:py-12 lg:py-14">
            {/* Compact Mobile/Tablet Live Status Strip */}
            <div className="lg:hidden mb-7 flex items-center justify-between gap-3 px-4 py-3 rounded-md border border-[rgba(244,243,238,0.1)] bg-[#0B0B0E]/90">
              <div className="flex items-center gap-3 min-w-0">
                <div className="w-8 h-8 rounded-full overflow-hidden border border-[rgba(244,243,238,0.18)] bg-[#141418] flex items-center justify-center shrink-0">
                  {profileForm.photo ? (
                    <img src={profileForm.photo} alt="" className="w-full h-full object-cover" />
                  ) : (
                    <Shield className="w-3.5 h-3.5 text-[#E8C547]" />
                  )}
                </div>
                <div className="min-w-0">
                  <p className="text-xs font-medium text-[#F4F3EE] truncate">
                    {workspaceName.trim() || profileForm.username.trim() || 'New SquidCloud Vault'}
                  </p>
                  <p className="ob-mono text-[10px] text-[#85847C] truncate">
                    AES-256-GCM · {1 + (hasPasskey ? 1 : 0) + (byokEnabled ? 1 : 0)}/3 defense layers
                  </p>
                </div>
              </div>
              <span className="ob-mono text-[10px] uppercase tracking-wider text-[#E8C547] shrink-0">
                {STEPS[step - 1].name}
              </span>
            </div>

            <div className="grid grid-cols-1 lg:grid-cols-12 gap-10 xl:gap-14 items-start">
              {/* Left Stage: Active Ritual Form */}
              <div className="lg:col-span-7 flex flex-col justify-between min-h-[480px]">
                <div>
                  <AnimatePresence mode="wait" initial={false} custom={dir}>
                    <motion.div
                      key={step}
                      custom={dir}
                      initial={{ opacity: 0, y: 14 * dir }}
                      animate={{ opacity: 1, y: 0 }}
                      exit={{ opacity: 0, y: -12 * dir }}
                      transition={{ duration: 0.34, ease: [0.16, 1, 0.3, 1] }}
                    >
                      {step === 1 && (
                        <ProfileStep
                          form={profileForm}
                          onChange={setProfileForm}
                          onPhotoChange={b64 => setProfileForm(p => ({ ...p, photo: b64 }))}
                        />
                      )}

                      {step === 2 && (
                        <WorkspaceStep
                          workspaceName={workspaceName}
                          setWorkspaceName={setWorkspaceName}
                          provider={provider}
                          setProvider={setProvider}
                        />
                      )}

                      {step === 3 && (
                        <SecurityStep
                          passkeyAvailable={passkeyAvailable}
                          hasPasskey={hasPasskey}
                          isCheckingPasskey={isCheckingPasskey}
                          onPasskeySetup={handleRegisterPasskey}
                          byokEnabled={byokEnabled}
                          onOpenBYOK={() => setShowBYOKDialog(true)}
                          passkeyLoading={passkeyLoading}
                          byokLoading={byokLoading}
                        />
                      )}

                      {isSummary && (
                        <SummarySection
                          form={profileForm}
                          workspaceName={workspaceName}
                          provider={provider}
                          hasPasskey={hasPasskey}
                          byokEnabled={byokEnabled}
                          onJumpStep={goStep}
                        />
                      )}
                    </motion.div>
                  </AnimatePresence>
                </div>

                {/* Action Dock */}
                <div className="mt-10 pt-6 border-t border-[rgba(244,243,238,0.09)] flex flex-wrap items-center justify-between gap-4">
                  <div className="flex items-center gap-3">
                    {step > 1 && !celebrating && (
                      <Button
                        type="button"
                        variant="outline"
                        onClick={() => goStep(step - 1)}
                        className="ob-btn-ghost h-11 px-5 text-sm"
                      >
                        <ArrowLeftIcon className="w-4 h-4 mr-1.5" />
                        Back
                      </Button>
                    )}

                    {step === 3 && (
                      <button
                        type="button"
                        onClick={() => goStep(4)}
                        className="text-xs text-[#85847C] hover:text-[#F4F3EE] transition-colors px-2 py-1 focus-visible:outline-none focus-visible:underline"
                      >
                        Skip for now
                      </button>
                    )}
                  </div>

                  <div className="flex items-center gap-4 ml-auto">
                    {step < 4 && (
                      <span className="hidden sm:inline-flex items-center gap-1.5 text-[11px] text-[#85847C]">
                        Press <kbd className="ob-kbd ob-kbd-gold">↵</kbd>
                      </span>
                    )}

                    {step < 4 ? (
                      <Button
                        type="button"
                        onClick={() => goStep(step + 1)}
                        disabled={!canContinueStep()}
                        className="ob-btn-primary h-11 px-7 text-sm disabled:opacity-30 disabled:cursor-not-allowed"
                      >
                        Continue
                        <ChevronRight className="w-4 h-4 ml-1" />
                      </Button>
                    ) : (
                      <Button
                        type="button"
                        onClick={handleComplete}
                        disabled={saving || celebrating}
                        className="ob-btn-primary h-11 px-8 text-sm disabled:opacity-85"
                      >
                        {saving ? (
                          <>
                            <Loader2 className="w-4 h-4 mr-2 animate-spin" />
                            Sealing vault…
                          </>
                        ) : celebrating ? (
                          <span className="inline-flex items-center">
                            <svg
                              viewBox="0 0 24 24"
                              className="w-4 h-4 mr-2"
                              fill="none"
                              stroke="currentColor"
                              strokeWidth="2.5"
                              strokeLinecap="round"
                              strokeLinejoin="round"
                              aria-hidden="true"
                            >
                              <polyline points="4 12.5 9.5 18 20 6.5" className="ob-draw-check" />
                            </svg>
                            Vault Ready
                          </span>
                        ) : (
                          <>
                            Enter Your Vault
                            <ChevronRight className="w-4 h-4 ml-1" />
                          </>
                        )}
                      </Button>
                    )}
                  </div>
                </div>
              </div>

              {/* Right Stage: Live Cryptographic Specimen */}
              <div className="hidden lg:block lg:col-span-5 sticky top-24">
                <VaultSpecimen
                  step={step}
                  form={profileForm}
                  workspaceName={workspaceName}
                  provider={provider}
                  hasPasskey={hasPasskey}
                  byokEnabled={byokEnabled}
                  celebrating={celebrating}
                />
              </div>
            </div>
          </div>
        </main>

        <BYOKSetupDialog
          open={showBYOKDialog}
          onOpenChange={setShowBYOKDialog}
          onComplete={handleBYOKComplete}
        />
      </div>
    </MotionConfig>
  );
}
