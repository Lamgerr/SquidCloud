import { PAGES_POLISH } from "@/components/polish/pages-polish.css";
import { PREMIUM_SURFACE } from "@/components/premium/premium-surface.css";
import { rewrapMasterKey } from '@/lib/master-key-rewrap';
import { setV4Master, clearV4Master } from '@/lib/e2e-v4-session';
import { upgradeFileToV4 } from '@/lib/e2e-v4-upgrade';
import React, { useState, useEffect, useMemo, useRef, useCallback } from 'react';
import { useNavigate, Link } from 'react-router-dom';
import { AnimatePresence, motion, useReducedMotion } from 'framer-motion';
import { useAuth } from '@/contexts/AuthContext';
import { useToast } from '@/hooks/use-toast';
import { useShake } from '@/hooks/use-shake';
import { useIsMobile } from '@/hooks/use-mobile';
import { supabase } from '@/integrations/supabase/client';
import { Switch } from '@/components/ui/switch';
import { isPasskeyAvailable, registerPasskey, authenticateWithPasskey } from '@/lib/webauthn';
import BiometricSetupDialog from '@/components/BiometricSetupDialog';
import { biometricAuthService } from '@/services/biometricAuthService';
import { BYOKSettingsCard, SDESettingsCard } from '@/components/encryption';
import ApiKeyManagement from '@/components/ApiKeyManagement';
import CliDevicesSection from '@/components/settings/CliDevicesSection';
import UpdatesSection from '@/components/settings/UpdatesSection';
import { WebhookManager } from '@/components/WebhookManager';
import {
  User, Key, Shield, ShieldAlert, Fingerprint,
  Plus, Lock, Settings, Trash2, Calendar, Code,
  FolderOpen, FileArchive, RefreshCw, Crown,
  Repeat, Book, LogOut, Smartphone, Bell, Info, Sparkles,
} from '@/lib/icon-map';
import { swkFetchNotices, swkAppealCase, SwkNotice } from '@/lib/swk-manifest';
import {
  AlertDialog, AlertDialogAction, AlertDialogCancel, AlertDialogContent,
  AlertDialogDescription, AlertDialogFooter, AlertDialogHeader, AlertDialogTitle,
} from '@/components/ui/alert-dialog';
import { Dialog, DialogContent, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import MigrationWizard from '@/components/MigrationWizard';
import CancelSubscriptionFlow from '@/components/CancelSubscriptionFlow';
import { emitSignal } from '@/lib/api';
import { mfaService, MfaFactor } from '@/services/mfa-service';
import {
  AppShell, Spinner, Ico, useHashState, useDocTitle,
} from '@/components/custom/squid-app';
import VaultUnlockDialog from '@/components/VaultUnlockDialog';
import VaultSecurityPanel from '@/components/VaultSecurityPanel';
import VaultPasskeyCard from '@/components/VaultPasskeyCard';
import VaultHealthPanel from '@/components/VaultHealthPanel';
import VaultRecoveryCard from '@/components/VaultRecoveryCard';
import { isVaultUnlocked, lockVault } from '@/lib/zk-vault-session';
import { isNativePlatform } from '@/utils/mobile';

/* ═══════════════════════════════════════════════════════════════
   SQUIDCLOUD · tvOS LIQUID GLASS ACCOUNT SETTINGS
   Single-column stage, bottom floating dock, spring jelly motion,
   deep obsidian glass, zero white tints.
   Place at: src/pages/AccountSettings.tsx
   ═══════════════════════════════════════════════════════════════ */

const SPRING =
  'linear(0, 0.03, 0.107, 0.214, 0.337, 0.464, 0.586, 0.699, 0.797, 0.881, 0.948, 0.999, 1.037, 1.062, 1.077, 1.083, 1.083, 1.078, 1.07, 1.06, 1.05, 1.039, 1.029, 1.02, 1.013, 1.007, 1.002, 0.998, 0.996, 0.994, 0.993, 0.993, 0.993, 0.994, 0.995, 0.995, 0.996, 0.997, 1)';
const JELLY =
  'linear(0, 0.067, 0.235, 0.453, 0.681, 0.885, 1.047, 1.158, 1.218, 1.233, 1.215, 1.174, 1.122, 1.069, 1.022, 0.986, 0.961, 0.948, 0.946, 0.951, 0.961, 0.973, 0.985, 0.996, 1.004, 1.01, 1.012, 1.013, 1.011, 1.009, 1.006, 1.003, 1.001, 0.999, 0.998, 0.997, 0.997, 0.997, 1)';

const RIM_MASK = `
  -webkit-mask: linear-gradient(#000 0 0) content-box, linear-gradient(#000 0 0);
  -webkit-mask-composite: xor;
  mask: linear-gradient(#000 0 0) content-box, linear-gradient(#000 0 0);
  mask-composite: exclude;`;

const TV_CSS = `
html.sq-app-root .tv-root {
  overflow-x: clip;
  padding-top: 26px;
  --lq-spring: cubic-bezier(0.34, 1.4, 0.64, 1);
  --lq-jelly: cubic-bezier(0.34, 1.56, 0.64, 1);
  --tv-bg: #070807;
  --tv-glass: rgba(13, 14, 13, 0.88);
  --tv-glass-hi: rgba(20, 22, 20, 0.94);
  --tv-well: rgba(8, 9, 8, 0.72);
  --tv-ink: #e8e7e1;
  --tv-ink-2: #a7a8a2;
  --tv-mute: #6c6e68;
  --tv-line: rgba(232, 231, 225, 0.08);
  --tv-rim: rgba(232, 231, 225, 0.15);
  --tv-ok: #86c3a1;
  --tv-warn: #d9ac62;
  --tv-err: #e5796f;
  position: relative;
  min-height: calc(100vh / var(--sa-zoom, 1));
  background:
    radial-gradient(60% 45% at 50% -10%, rgba(28, 32, 29, 0.45), transparent 70%),
    var(--tv-bg);
  color: var(--tv-ink);
  padding: 16px clamp(16px, 4vw, 40px) 88px;
  font-family: var(--sa-f, 'Hanken Grotesk', system-ui, -apple-system, sans-serif);
}
@supports (transition-timing-function: linear(0, 1)) {
  html.sq-app-root .tv-root {
    --lq-spring: ${SPRING};
    --lq-jelly: ${JELLY};
  }
}

/* Force zero white tints across child components & switches */
html.sq-app-root .tv-root :is(.lg-card, .sa-panel, [data-tab-card]) {
  background: var(--tv-glass) !important;
  background-image: none !important;
  border: 1px solid var(--tv-line) !important;
  border-radius: 16px !important;
  -webkit-backdrop-filter: blur(22px) !important;
  backdrop-filter: blur(22px) !important;
  box-shadow: inset 0 1px 0 var(--tv-rim), 0 22px 48px -22px rgba(0, 0, 0, 0.85) !important;
}
html.sq-app-root .tv-root [role="switch"] {
  background: rgba(232, 231, 225, 0.08) !important;
  border: 1px solid var(--tv-line) !important;
  height: 26px !important;
  width: 46px !important;
  border-radius: 999px !important;
  transition: transform 0.55s var(--lq-jelly), background-color 0.2s !important;
}
html.sq-app-root .tv-root [role="switch"][data-state="checked"] {
  background: rgba(134, 195, 161, 0.24) !important;
  border-color: rgba(134, 195, 161, 0.45) !important;
}
html.sq-app-root .tv-root [role="switch"] > span {
  background: var(--tv-ink) !important;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.6) !important;
  transition: transform 0.55s var(--lq-jelly), scale 0.35s var(--lq-jelly) !important;
}
html.sq-app-root .tv-root [role="switch"]:active {
  transform: scale(0.88) !important;
}
html.sq-app-root .tv-root [role="switch"]:active > span {
  scale: 1.28 0.86;
}

/* Remove left-side content/marketing splits in auth views */
html.sq-app-root :is(.auth-left, .auth-hero, .auth-aside, [data-auth-left]) {
  display: none !important;
}

/* ── Top floating HUD ── */
.tv-page-head {
  max-width: 1180px; margin: 0 auto 14px; padding: 0 28px;
  display: flex; align-items: flex-end; justify-content: space-between; gap: 16px;
}
.tv-page-head h1 { margin: 0; font-size: 24px; font-weight: 600; letter-spacing: -.02em; line-height: 1.15; }
.tv-page-head p { margin: 6px 0 0; font-size: 12.5px; color: var(--sa-mute, #8d8f89); }
@media (max-width: 880px) { .tv-page-head { padding: 0 16px; margin-bottom: 10px; } .tv-page-head h1 { font-size: 20px; } }
.tv-hud {
  max-width: 1180px;
  margin: 0 auto 26px;
  padding: 0 28px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
@media (max-width: 880px) {
  .tv-hud { max-width: none; padding: 0 16px; margin-bottom: 18px; }
}
.tv-hud-r {
  display: flex;
  align-items: center;
  gap: 8px;
}

/* ── Centered single-column tvOS stage ── */
.tv-stage {
  max-width: 640px;
  margin: 0 auto;
}
.tv-title-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 18px;
  padding: 0 6px;
}
.tv-title {
  margin: 0;
  font: 400 26px/1.15 var(--sa-f);
  letter-spacing: -0.025em;
  color: var(--tv-ink);
}
.tv-stack {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

/* ── Liquid glass pod ── */
.tv-pod {
  position: relative;
  border-radius: 16px;
  background: var(--tv-glass);
  border: 1px solid var(--tv-line);
  -webkit-backdrop-filter: blur(22px);
  backdrop-filter: blur(22px);
  box-shadow: inset 0 1px 0 var(--tv-rim), 0 22px 48px -22px rgba(0, 0, 0, 0.85);
  overflow: hidden;
  transition: transform 0.65s var(--lq-spring), border-color 0.25s, box-shadow 0.35s;
}
.tv-pod::before {
  content: '';
  position: absolute;
  inset: 0;
  border-radius: inherit;
  padding: 1px;
  pointer-events: none;
  opacity: 0.45;
  background: conic-gradient(from 205deg at 50% 50%, var(--tv-rim), transparent 80deg, transparent 160deg, var(--tv-rim) 220deg, transparent 300deg, var(--tv-rim));
  ${RIM_MASK}
}
.tv-pod:hover, .tv-pod:focus-within {
  border-color: rgba(232, 231, 225, 0.16);
  box-shadow: inset 0 1px 0 rgba(232, 231, 225, 0.22), 0 28px 56px -22px rgba(0, 0, 0, 0.92);
}
.tv-pod.danger {
  border-color: rgba(229, 121, 111, 0.22);
}
.tv-pod-h {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 16px 20px;
}
.tv-pod-h + .tv-pod-b {
  border-top: 1px solid var(--tv-line);
}
.tv-pod-t {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  margin: 0;
  font: 500 14px/1.2 var(--sa-f);
  letter-spacing: -0.01em;
  color: var(--tv-ink);
}
.tv-pod-heading { min-width: 0; }
.tv-pod-sub { margin: 5px 0 0; font-size: 11.5px; line-height: 1.45; color: var(--tv-mute); max-width: 60ch; }
.tv-pod-t svg {
  color: var(--tv-ink-2);
}
.tv-pod-b {
  padding: 18px 20px;
}
.tv-pod-b.flush {
  padding: 0;
}

/* ── Minimal tvOS rows ── */
.tv-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  min-height: 56px;
  padding: 12px 20px;
  transition: background-color 0.2s;
}
.tv-row:hover {
  background: rgba(232, 231, 225, 0.025);
}
.tv-row + .tv-row {
  border-top: 1px solid var(--tv-line);
}
.tv-row-l {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.tv-row-t {
  font: 400 14px/1.3 var(--sa-f);
  color: var(--tv-ink);
  overflow: hidden;
  text-overflow: ellipsis;
}
.tv-row-s {
  font: 400 12px/1.3 var(--sa-f);
  color: var(--tv-mute);
}
.tv-row-r {
  display: flex;
  align-items: center;
  gap: 8px;
  flex: none;
}

/* ── Capsule controls & Jelly buttons (no white fill) ── */
.tv-pill-btn {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  height: 36px;
  padding: 0 16px;
  border-radius: 999px;
  border: 1px solid var(--tv-line);
  background: var(--tv-glass);
  color: var(--tv-ink);
  font: 500 13px/1 var(--sa-f);
  letter-spacing: -0.01em;
  cursor: pointer;
  white-space: nowrap;
  text-decoration: none;
  box-shadow: inset 0 1px 0 var(--tv-rim), 0 8px 20px -10px rgba(0, 0, 0, 0.75);
  transition: transform 0.65s var(--lq-jelly), background-color 0.2s, border-color 0.2s, opacity 0.2s;
  -webkit-tap-highlight-color: transparent;
}
.tv-pill-btn:hover {
  background: var(--tv-glass-hi);
  border-color: rgba(232, 231, 225, 0.2);
  transform: scale(1.035);
}
.tv-pill-btn:active {
  transform: scaleX(0.93) scaleY(0.86);
  transition-duration: 0.12s;
}
.tv-pill-btn.lead {
  background: rgba(232, 231, 225, 0.11);
  border-color: rgba(232, 231, 225, 0.24);
}
.tv-pill-btn.lead:hover {
  background: rgba(232, 231, 225, 0.17);
  border-color: rgba(232, 231, 225, 0.34);
}
.tv-pill-btn.danger {
  color: var(--tv-err);
  border-color: rgba(229, 121, 111, 0.25);
  background: rgba(229, 121, 111, 0.06);
}
.tv-pill-btn.danger:hover {
  background: rgba(229, 121, 111, 0.14);
  border-color: rgba(229, 121, 111, 0.4);
}
.tv-pill-btn.ghost {
  background: transparent;
  border-color: transparent;
  box-shadow: none;
  color: var(--tv-ink-2);
}
.tv-pill-btn.ghost:hover {
  background: rgba(232, 231, 225, 0.06);
  color: var(--tv-ink);
}
.tv-pill-btn.sm {
  height: 32px;
  padding: 0 13px;
  font-size: 12.5px;
}
.tv-pill-btn.icon {
  width: 36px;
  padding: 0;
}
.tv-pill-btn[disabled] {
  opacity: 0.4;
  pointer-events: none;
}

/* ── Status badges ── */
.tv-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 24px;
  padding: 0 10px;
  border-radius: 999px;
  border: 1px solid var(--tv-line);
  background: rgba(232, 231, 225, 0.04);
  font: 500 11px/1 var(--sa-mono);
  letter-spacing: 0.04em;
  color: var(--tv-ink-2);
}
.tv-badge.ok {
  color: var(--tv-ok);
  border-color: rgba(134, 195, 161, 0.28);
  background: rgba(134, 195, 161, 0.08);
}
.tv-badge.warn {
  color: var(--tv-warn);
  border-color: rgba(217, 172, 98, 0.28);
  background: rgba(217, 172, 98, 0.08);
}
.tv-badge.err {
  color: var(--tv-err);
  border-color: rgba(229, 121, 111, 0.28);
  background: rgba(229, 121, 111, 0.08);
}
.tv-dot {
  width: 6px;
  height: 6px;
  border-radius: 999px;
  background: currentColor;
}

/* ── Glass inputs & selects ── */
.tv-input {
  width: 100%;
  height: 42px;
  padding: 0 15px;
  border-radius: 16px;
  border: 1px solid var(--tv-line);
  background: var(--tv-well);
  color: var(--tv-ink);
  font: 400 13.5px/1 var(--sa-f);
  transition: border-color 0.2s, box-shadow 0.4s var(--lq-spring), transform 0.4s var(--lq-spring);
}
.tv-input::placeholder {
  color: var(--tv-mute);
}
.tv-input:focus {
  outline: none;
  border-color: rgba(232, 231, 225, 0.32);
  box-shadow: 0 0 0 3px rgba(232, 231, 225, 0.06);
}
.tv-input:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}
.tv-input-code { width: 168px; height: 34px; flex: none; text-transform: uppercase; letter-spacing: .08em; }
.tv-select {
  height: 32px;
  padding: 0 12px;
  border-radius: 999px;
  border: 1px solid var(--tv-line);
  background: var(--tv-well);
  color: var(--tv-ink);
  font: 400 12.5px/1 var(--sa-f);
}
.tv-value { font: 400 12.5px/1 var(--sa-mono, ui-monospace, monospace); color: var(--tv-ink); letter-spacing: .01em; }
.tv-field-label {
  display: block;
  margin-bottom: 6px;
  font: 400 12px/1 var(--sa-f);
  color: var(--tv-ink-2);
}
.tv-grid-2 {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}
@media (max-width: 560px) {
  .tv-grid-2 { grid-template-columns: 1fr; }
}

/* ── Metrics strip ── */
.tv-metrics {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(130px, 1fr));
  gap: 10px;
  padding: 16px 20px;
}
.tv-metric {
  padding: 14px 16px;
  border-radius: 18px;
  background: var(--tv-well);
  border: 1px solid var(--tv-line);
}
.tv-metric span {
  display: block;
  font: 400 11px/1 var(--sa-mono);
  color: var(--tv-mute);
  text-transform: uppercase;
  letter-spacing: 0.08em;
}
.tv-metric b {
  display: block;
  margin-top: 8px;
  font: 400 20px/1.1 var(--sa-f);
  color: var(--tv-ink);
  font-variant-numeric: tabular-nums;
}

/* ── Single-column Auth / MFA flow (no left content block, no white QR) ── */
.tv-mfa-flow {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 16px;
  padding: 22px 20px;
  text-align: center;
}
.tv-qr-dark {
  width: 156px;
  height: 156px;
  padding: 12px;
  border-radius: 22px;
  background: var(--tv-well);
  border: 1px solid var(--tv-line);
  box-shadow: inset 0 1px 0 var(--tv-rim);
}
.tv-qr-dark svg, .tv-qr-dark img {
  display: block;
  width: 100%;
  height: 100%;
  filter: invert(0.92) hue-rotate(180deg) contrast(1.15);
  border-radius: 10px;
}
.tv-secret-pill {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  max-width: 100%;
  padding: 6px 8px 6px 14px;
  border-radius: 999px;
  background: var(--tv-well);
  border: 1px solid var(--tv-line);
  font: 400 12px/1 var(--sa-mono);
  color: var(--tv-ink-2);
}
.tv-secret-pill code {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* ── Progress meter ── */
.tv-meter {
  height: 5px;
  border-radius: 999px;
  background: rgba(232, 231, 225, 0.08);
  overflow: hidden;
}
.tv-meter > i {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: var(--tv-ink);
  transition: width 0.7s var(--lq-spring);
}

/* ── Payment list ── */
.tv-pay-row {
  display: flex;
  width: 100%;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 13px 18px;
  border: 0;
  background: transparent;
  color: var(--tv-ink);
  text-align: left;
  cursor: pointer;
  transition: background-color 0.18s;
}
.tv-pay-row + .tv-pay-row {
  border-top: 1px solid var(--tv-line);
}
.tv-pay-row:hover {
  background: rgba(232, 231, 225, 0.04);
}

/* ── Rounded Floating Dock (Bottom Navigation) ── */
.tv-dock-wrap {
  position: fixed;
  left: 0;
  right: 0;
  bottom: max(18px, env(safe-area-inset-bottom));
  z-index: 50;
  display: flex;
  justify-content: center;
  pointer-events: none;
  padding: 0 12px;
}
.tv-dock {
  pointer-events: auto;
  position: relative;
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 6px;
  border-radius: 999px;
  background: rgba(12, 13, 12, 0.88);
  border: 1px solid rgba(232, 231, 225, 0.11);
  -webkit-backdrop-filter: blur(24px) saturate(1.6);
  backdrop-filter: blur(24px) saturate(1.6);
  box-shadow:
    inset 0 1px 0 rgba(232, 231, 225, 0.18),
    0 24px 54px -16px rgba(0, 0, 0, 0.88);
  max-width: 100%;
  overflow-x: auto;
  scrollbar-width: none;
}
.tv-dock::-webkit-scrollbar {
  display: none;
}
.tv-dock::before {
  content: '';
  position: absolute;
  inset: 0;
  border-radius: inherit;
  padding: 1px;
  pointer-events: none;
  opacity: 0.6;
  background: conic-gradient(from 205deg at 50% 50%, var(--tv-rim), transparent 80deg, transparent 160deg, var(--tv-rim) 220deg, transparent 300deg, var(--tv-rim));
  ${RIM_MASK}
}
.tv-dock-item {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 8px;
  height: 40px;
  padding: 0 15px;
  border: 0;
  border-radius: 999px;
  background: transparent;
  color: var(--tv-mute);
  font: 500 13px/1 var(--sa-f);
  letter-spacing: -0.01em;
  cursor: pointer;
  white-space: nowrap;
  -webkit-tap-highlight-color: transparent;
  transition: color 0.2s !important;
}
.tv-dock-item:hover {
  color: var(--tv-ink-2);
}
.tv-dock-item[aria-selected="true"] {
  color: var(--tv-ink);
}
.tv-dock-thumb {
  position: absolute;
  inset: 0;
  border-radius: 999px;
  background: rgba(232, 231, 225, 0.09);
  border: 1px solid rgba(232, 231, 225, 0.14);
  box-shadow:
    inset 0 1px 0 rgba(232, 231, 225, 0.16),
    0 6px 16px -4px rgba(0, 0, 0, 0.65);
}
.tv-dock-content {
  position: relative;
  z-index: 1;
  display: inline-flex;
  align-items: center;
  gap: 7px;
}
@media (max-width: 720px) {
  .tv-dock-item {
    padding: 0 12px;
  }
  .tv-dock-item:not([aria-selected="true"]) .tv-dock-label {
    display: none;
  }
}

/* ── settings shell: grouped glass rail + calm content pane ─────── */
.tv-layout{display:grid;grid-template-columns:196px minmax(0,1fr);justify-content:stretch;gap:44px;
  width:100%;max-width:1180px;margin:0 auto;padding:8px 28px 72px;
  align-content:start;align-items:start;box-sizing:border-box}
/* No enclosing rectangle — the rail is just floating text with a glass thumb. */
.tv-rail{position:sticky;top:72px;align-self:start;display:flex;flex-direction:column;gap:10px;
  padding:2px 0;background:transparent;border:0;box-shadow:none}
/* Single source of truth for the rail surface: no box at any width.
   Beats the global [role="tablist"] skin in squid-app.tsx. */
html.sq-app-root .tv-root .tv-rail[role="tablist"]{
  position:sticky;top:56px;align-self:start;display:flex;flex-direction:column;gap:10px;
  padding:0;margin:0;background:transparent!important;border:0!important;border-radius:0!important;
  box-shadow:none!important;backdrop-filter:none!important;
}
html.sq-app-root .tv-root .tv-rail[role="tablist"]::before{display:none!important}
.tv-rail-group{display:flex;flex-direction:column;gap:2px}
.tv-rail-label{padding:0 12px 5px;font:400 10px/1 var(--sa-mono,ui-monospace,monospace);letter-spacing:.14em;
  text-transform:uppercase;color:var(--sa-dim,#62655f)}
.tv-rail-item{position:relative;display:flex;align-items:center;gap:11px;min-height:34px;padding:0 12px;border:0;
  border-radius:12px;background:transparent;color:var(--sa-mute,#8d8f89);font:inherit;font-size:13px;cursor:pointer;
  text-align:left;transition:color .18s;-webkit-tap-highlight-color:transparent}
.tv-rail-item:hover,.tv-rail-item[aria-selected="true"]{color:var(--sa-text,#e8e7e1)}
.tv-rail-thumb{position:absolute;inset:0;border-radius:12px;
  background:linear-gradient(180deg,var(--sa-bg-4,#1b201d),var(--sa-bg-3,#141816));
  box-shadow:inset 0 1px 0 rgba(232,231,225,.08),0 0 0 1px rgba(232,231,225,.1),0 6px 18px -6px rgba(0,0,0,.55)}
.tv-rail-item svg,.tv-rail-text{position:relative;z-index:1}
.tv-rail-text{flex:1;min-width:0;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.tv-pane{min-width:0;width:100%;max-width:none;padding-bottom:32px}
.tv-idcard{display:flex;align-items:center;gap:14px;padding:14px 16px;margin-bottom:18px;
  border-radius:12px;background:rgba(255,255,255,.028);border:1px solid var(--tv-line)}
.tv-idcard-avatar{display:grid;place-items:center;width:44px;height:44px;border-radius:50%;
  background:rgba(255,255,255,.1);color:var(--tv-ink);font-size:17px;font-weight:550;flex:none}
.tv-idcard-main{min-width:0}
.tv-idcard-name{margin:0;font-size:14px;font-weight:550;letter-spacing:-.01em;color:var(--tv-ink);
  overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.tv-idcard-mail{margin:2px 0 0;font-size:12px;color:var(--sa-mute,#8d8f89);overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.tv-idcard-meta{margin-top:8px;display:flex;align-items:center;flex-wrap:wrap;gap:6px}
.tv-idcard-chip{display:inline-flex;align-items:center;height:19px;padding:0 7px;border-radius:5px;
  font-size:10px;font-weight:600;letter-spacing:.07em;text-transform:uppercase;
  background:rgba(255,255,255,.06);color:rgba(255,255,255,.55)}
.tv-idcard-chip[data-tone='ok']{background:rgba(126,200,143,.14);color:rgba(150,215,165,.95)}
.tv-idcard-chip[data-tone='accent']{background:rgba(255,255,255,.1);color:rgba(255,255,255,.8)}
.tv-idcard-since{font-size:11px;color:rgba(255,255,255,.36)}
.tv-pane-head{margin-bottom:20px;padding-bottom:14px;border-bottom:1px solid var(--tv-line)}
.tv-form-foot{display:flex;align-items:center;justify-content:space-between;gap:14px;flex-wrap:wrap;
  padding-top:16px;margin-top:2px;border-top:1px solid var(--tv-line)}
.tv-form-hint{font-size:11.5px;color:var(--tv-dim,#62655f);letter-spacing:.01em}
.tv-pane-head h1{margin:0;font-size:20px;font-weight:600;letter-spacing:-.016em;line-height:1.2}
.tv-pane-sub{margin:9px 0 0;font-size:12px;color:var(--sa-mute,#8d8f89)}
@media(max-width:880px){
  .tv-layout{display:block;padding:72px 16px 40px}
  .tv-rail{position:sticky;top:68px;z-index:30;flex-direction:row;align-items:center;gap:4px;
    overflow-x:auto;scrollbar-width:none;margin-bottom:26px}
  .tv-rail::-webkit-scrollbar{display:none}
  .tv-rail-group{flex-direction:row;gap:3px}
  .tv-rail-label{display:none}
  .tv-rail-item{height:36px;padding:0 12px;border-radius:999px;white-space:nowrap;flex:none}
  .tv-rail-thumb{border-radius:999px}
  .tv-rail-text{font-size:12px}
  .tv-pane{max-width:100%}
}

/* ── Embedded panels (API keys, webhooks, CLI, vault) ──────────────
   These components ship their own card frames and spacing. Inside a pod they
   must read as content, not as a second surface, so their root frame is
   flattened and their headings adopt the pod type scale. */
.tv-embed { padding: 18px 20px; }
.tv-embed > * { background: none !important; background-image: none !important;
  border: 0 !important; border-radius: 0 !important; box-shadow: none !important;
  padding: 0 !important; margin: 0 !important; }
.tv-embed :is(h1, h2, h3, h4), .tv-embed [data-slot="card-title"] {
  font-size: 13px !important; font-weight: 500 !important;
  letter-spacing: -0.005em !important; color: var(--tv-ink) !important; }
.tv-embed [data-slot="card-description"] { font-size: 11.5px !important; color: var(--tv-mute) !important; }
/* Embedded panels use colour to sell features; this page is monochrome glass. */
.tv-embed :is([class*="bg-blue-"], [class*="bg-amber-"], [class*="bg-orange-"], [class*="bg-purple-"],
  [class*="bg-emerald-"], [class*="bg-green-"], [class*="bg-white/"], [class*="bg-black/"],
  [class*="from-"], [class*="to-"]) { background: var(--tv-well) !important; background-image: none !important; }
.tv-embed :is([class*="border-blue-"], [class*="border-amber-"], [class*="border-purple-"],
  [class*="border-emerald-"], [class*="border-green-"], [class*="border-white/"]) { border-color: var(--tv-line) !important; }
.tv-embed :is([class*="text-blue-"], [class*="text-amber-"], [class*="text-purple-"],
  [class*="text-emerald-"], [class*="text-green-"], [class*="text-white"]) { color: var(--tv-ink) !important; }
.tv-embed :is(p, span)[class*="text-muted"] { color: var(--tv-ink-2) !important; }
/* Tailwind tiles and buttons inside embedded panels adopt the page's wells and pills. */
.tv-embed [class*="bg-muted/"] { background: var(--tv-well) !important; border-color: var(--tv-line) !important; }
.tv-embed [class*="border-border"] { border-color: var(--tv-line) !important; }
.tv-embed button { height: 32px !important; padding: 0 14px !important; border-radius: 999px !important;
  border: 1px solid var(--tv-line) !important; background: var(--tv-well) !important; color: var(--tv-ink) !important;
  font: 400 12.5px/1 var(--sa-f) !important; box-shadow: none !important; transition: border-color .2s, background-color .2s; }
.tv-embed button:hover { background: var(--tv-glass-hi) !important; border-color: var(--tv-rim) !important; }
.tv-embed button[class*="text-destructive"], .tv-embed button[class*="bg-destructive"] { color: var(--tv-err) !important; }
.tv-embed button[class*="w-full"] { width: auto !important; }
.tv-embed .tv-embed-primary { background: rgba(232, 231, 225, 0.11) !important; border-color: rgba(232, 231, 225, 0.24) !important; color: var(--tv-ink) !important; }
.tv-embed .tv-embed-inner { display: grid; gap: 12px; }
/* An embedded panel is one surface: its own nested cards collapse to hairline
   sections so the pod does not read as a card inside a card. */
html.sq-app-root .tv-root .tv-embed :is(div, section, li, ul)[class*="rounded"] {
  border: 0 !important;
  background: transparent !important;
  background-image: none !important;
  box-shadow: none !important;
}
.tv-embed > * > * + * { border-top: 1px solid var(--tv-line); padding-top: 14px; margin-top: 14px; }
.tv-embed :is(div, section)[class*="px-"], .tv-embed :is(div, section)[class*="p-6"],
.tv-embed :is(div, section)[class*="p-5"] { padding-left: 0 !important; padding-right: 0 !important; }
html.sq-app-root .tv-root .tv-embed svg { color: var(--tv-ink-2) !important; }
.tv-embed :is(h3, h4) { font-size: 12.5px !important; font-weight: 500 !important; color: var(--tv-ink) !important; }
.tv-embed :is(ul, ol) { margin: 0 !important; padding: 0 !important; list-style: none !important; }
.tv-embed li { padding: 6px 0 !important; font-size: 12px !important; color: var(--tv-ink-2) !important; }

/* ── encryption settings: same glass, no cartoon colours ────────── */
.tv-enc-card{background:var(--tv-glass)!important;background-image:none!important;
  border:1px solid var(--tv-line)!important;border-radius:16px!important;
  box-shadow:inset 0 1px 0 var(--tv-rim),0 22px 48px -22px rgba(0,0,0,.85)!important;
  color:var(--tv-ink)!important}
/* Vault cards ship their own frames; give them the same glass as every pod. */
html.sq-app-root .tv-root :is(.vrc,.vsp,.vhealth){
  background:var(--tv-glass)!important;background-image:none!important;
  border:1px solid var(--tv-line)!important;border-radius:16px!important;
  box-shadow:inset 0 1px 0 var(--tv-rim),0 22px 48px -22px rgba(0,0,0,.85)!important;
  color:var(--tv-ink)!important}
html.sq-app-root .tv-root :is(.vrc,.vsp,.vhealth) :is(h3,h4,b,strong){color:var(--tv-ink)}
html.sq-app-root .tv-root :is(.vrc,.vsp,.vhealth) :is(p,span,div)[class*="muted"]{color:var(--tv-ink-2)!important}
.tv-enc-card :is([class*="bg-white/"],[class*="bg-black/"],[class*="bg-amber-"],[class*="bg-orange-"],[class*="bg-purple-"],[class*="bg-emerald-"],[class*="bg-green-"],[class*="bg-blue-"],[class*="from-amber-"],[class*="to-orange-"],[class*="from-orange-"]){
  background:var(--sa-bg-4,#1b201d)!important;background-image:none!important}
.tv-enc-card :is([class*="border-white/"],[class*="border-amber-"],[class*="border-orange-"],[class*="border-purple-"],[class*="border-emerald-"],[class*="border-green-"]){
  border-color:var(--sa-line,#1f2221)!important}
.tv-enc-card :is([class*="text-white"],[class*="text-amber-"],[class*="text-orange-"],[class*="text-purple-"],[class*="text-emerald-"],[class*="text-green-"],[class*="text-blue-"],[class*="text-red-"]){
  color:var(--sa-text,#e8e7e1)!important}
/* The primary encryption action is the one quiet solid, not an orange gradient. */
.tv-enc-card button[class*="from-amber-"],.tv-enc-card button[class*="bg-gradient"]{
  background:linear-gradient(180deg,var(--sa-bg-4,#1b201d),var(--sa-bg-3,#141816))!important;
  border:1px solid rgba(232,231,225,.16)!important;color:var(--sa-text,#e8e7e1)!important;
  box-shadow:inset 0 1px 0 rgba(232,231,225,.08)!important}
.tv-enc-card :is(.rounded-xl,.rounded-2xl,.rounded-lg){border-radius:12px!important}
.tv-enc-card :is(button,[role="switch"]){border-radius:999px!important}
.tv-enc-card input{border-color:var(--sa-line,#1f2221)!important;background:var(--sa-bg,#090b0a)!important;color:var(--sa-text,#e8e7e1)!important}
.tv-enc-card input:focus{border-color:var(--sa-text,#e8e7e1)!important}

/* ── TOTP setup: a calm two-step panel ─────────────────────────── */
.tv-totp{display:grid;gap:18px;padding:20px;border-radius:18px;
  background:linear-gradient(180deg,var(--sa-bg-3,#141816),var(--sa-bg-2,#0e1110));
  border:1px solid var(--sa-line,#1f2221);box-shadow:inset 0 1px 0 rgba(232,231,225,.06)}
.tv-totp-head{display:flex;align-items:flex-start;justify-content:space-between;gap:16px}
.tv-totp-head b{display:block;font-size:14px;font-weight:500;color:var(--sa-text,#e8e7e1)}
.tv-totp-head span:not(.tv-totp-step){display:block;margin-top:5px;font-size:12px;color:var(--sa-mute,#8d8f89)}
.tv-totp-step{flex:none;font:400 10px/1 var(--sa-mono,monospace);letter-spacing:.12em;text-transform:uppercase;color:var(--sa-dim,#62655f)}
.tv-totp-body{display:grid;grid-template-columns:180px minmax(0,1fr);gap:20px;align-items:center}
.tv-qr-card{width:180px;height:180px;padding:12px;border-radius:16px;background:#fff;display:grid;place-items:center;
  box-shadow:0 12px 32px -14px rgba(0,0,0,.8)}
.tv-qr-card img{display:block;width:100%;height:100%}
.tv-totp-label{margin:0 0 10px;font:400 10px/1 var(--sa-mono,monospace);letter-spacing:.12em;text-transform:uppercase;color:var(--sa-dim,#62655f)}
.tv-totp-hint{margin:12px 0 0;font-size:11px;line-height:1.5;color:var(--sa-mute,#8d8f89)}
.tv-totp-verify{border-top:1px solid var(--sa-line,#1f2221);padding-top:18px}
.tv-otp{display:flex;gap:8px;flex-wrap:wrap}
.tv-otp-cell{width:44px;height:52px;text-align:center;font:400 22px/1 var(--sa-mono,monospace);
  color:var(--sa-text,#e8e7e1);background:var(--sa-bg,#090b0a);border:1px solid var(--sa-line,#1f2221);
  border-radius:12px;outline:none;transition:border-color .18s,box-shadow .18s}
.tv-otp-cell:focus{border-color:var(--sa-text,#e8e7e1);box-shadow:0 0 0 3px rgba(232,231,225,.06)}
.tv-otp-actions{display:flex;justify-content:flex-end;gap:8px;margin-top:16px}
@media(max-width:560px){.tv-totp-body{grid-template-columns:1fr}.tv-qr-card{margin:0 auto}.tv-otp-cell{width:38px;height:46px;font-size:19px}}
${ PAGES_POLISH }
`;

const SETTINGS_CATEGORIES = [
  { id: 'profile', label: 'Profile', icon: User, blurb: 'The name and handle attached to everything you share.' },
  { id: 'security', label: 'Security', icon: Shield, blurb: 'Sign-in methods, two-factor codes and active sessions.' },
  { id: 'plans', label: 'Plan', icon: Crown, blurb: 'What you pay for, what it includes, and your receipts.' },
  { id: 'byok', label: 'Encryption', icon: Lock, blurb: 'Your own keys, and what the vault does with them.' },
  { id: 'developer', label: 'API', icon: Code, blurb: 'Keys, quotas and the endpoints that use them.' },
  { id: 'webhooks', label: 'Webhooks', icon: Repeat, blurb: 'Where SquidCloud calls out when something changes.' },
  { id: 'devices', label: 'Devices', icon: Smartphone, blurb: 'Phones and CLI machines signed in to your account.' },
  { id: 'migration', label: 'Import', icon: FileArchive, blurb: 'Bring files over from another provider.' },
  { id: 'preferences', label: 'General', icon: Settings, blurb: 'Notifications, this build and your session.' },
  { id: 'updates', label: 'Updates', icon: Sparkles, blurb: 'What shipped, newest first.' },
] as const;

type SettingsCategory = typeof SETTINGS_CATEGORIES[number]['id'];

const SETTINGS_GROUPS: { label: string; ids: SettingsCategory[] }[] = [
  { label: 'Account', ids: ['profile', 'security', 'plans', 'byok'] },
  { label: 'Developer', ids: ['developer', 'webhooks', 'devices', 'migration'] },
  { label: 'System', ids: ['preferences', 'updates'] },
];
const SECTION_IDS: SettingsCategory[] = SETTINGS_CATEGORIES.map((c) => c.id);

type Tone = 'neutral' | 'ok' | 'warn' | 'err';

function OtpInput({ value, onChange, onComplete }: {
  value: string; onChange: (v: string) => void; onComplete?: () => void;
}) {
  const refs = useRef<(HTMLInputElement | null)[]>([]);
  const digits = Array.from({ length: 6 }, (_, i) => value[i] || '');
  const setDigit = (i: number, raw: string) => {
    const ch = raw.replace(/\D/g, '').slice(-1);
    const next = [...digits];
    next[i] = ch;
    const joined = next.join('').slice(0, 6);
    onChange(joined);
    if (ch && i < 5) refs.current[i + 1]?.focus();
    if (joined.length === 6) onComplete?.();
  };
  return (
    <div className="tv-otp" role="group" aria-label="Six digit verification code">
      {digits.map((d, i) => (
        <input key={i} ref={(el) => { refs.current[i] = el; }} className="tv-otp-cell" inputMode="numeric"
          autoComplete={i === 0 ? 'one-time-code' : 'off'} maxLength={1} value={d} aria-label={`Digit ${i + 1}`}
          onChange={(e) => setDigit(i, e.target.value)}
          onKeyDown={(e) => {
            if (e.key === 'Backspace' && !d && i > 0) { e.preventDefault(); refs.current[i - 1]?.focus(); }
            if (e.key === 'ArrowLeft' && i > 0) refs.current[i - 1]?.focus();
            if (e.key === 'ArrowRight' && i < 5) refs.current[i + 1]?.focus();
            if (e.key === 'Enter' && value.length === 6) onComplete?.();
          }} />
      ))}
    </div>
  );
}

function TvBadge({ tone = 'neutral', dot, children }: { tone?: Tone; dot?: boolean; children: React.ReactNode }) {
  return (
    <span className={`tv-badge ${tone === 'neutral' ? '' : tone}`.trim()}>
      {dot && <span className="tv-dot" />}
      {children}
    </span>
  );
}

function TvPod({
  title,
  subtitle,
  icon,
  actions,
  children,
  flush,
  danger,
}: {
  title?: React.ReactNode;
  subtitle?: React.ReactNode;
  icon?: React.ReactNode;
  actions?: React.ReactNode;
  children: React.ReactNode;
  flush?: boolean;
  danger?: boolean;
}) {
  return (
    <section className={`tv-pod${danger ? ' danger' : ''}`}>
      {(title || actions) && (
        <div className="tv-pod-h">
          {title ? (
            <div className="tv-pod-heading">
              <h3 className="tv-pod-t">
                {icon}
                <span>{title}</span>
              </h3>
              {subtitle && <p className="tv-pod-sub">{subtitle}</p>}
            </div>
          ) : <span />}
          {actions && <div className="tv-row-r">{actions}</div>}
        </div>
      )}
      <div className={`tv-pod-b${flush ? ' flush' : ''}`}>{children}</div>
    </section>
  );
}

function TvRow({
  label,
  sub,
  children,
}: {
  label: React.ReactNode;
  sub?: React.ReactNode;
  children?: React.ReactNode;
}) {
  return (
    <div className="tv-row">
      <div className="tv-row-l">
        <div className="tv-row-t">{label}</div>
        {sub && <div className="tv-row-s">{sub}</div>}
      </div>
      {children && <div className="tv-row-r">{children}</div>}
    </div>
  );
}

const AccountSettings = () => {
  const { user, profile, session, signOut, refreshProfile } = useAuth();
  const { toast } = useToast();
  const navigate = useNavigate();
  const isMobile = useIsMobile();
  const reduce = !!useReducedMotion();
  const { trigger: shake, shakeClass } = useShake();

  const [activeCategory, setActiveCategory] = useHashState<SettingsCategory>('section', 'profile', SECTION_IDS);
  const [vaultOpen, setVaultOpen] = useState(false);
  const [vaultState, setVaultState] = useState(isVaultUnlocked());
  const [upgrading, setUpgrading] = useState(false);
  const [upgradeProgress, setUpgradeProgress] = useState(0);
  const [upgradeDone, setUpgradeDone] = useState(0);
  const [upgradeTotal, setUpgradeTotal] = useState(0);
  const [displayName, setDisplayName] = useState(profile?.display_name || '');
  const [fullName, setFullName] = useState(profile?.full_name || '');
  const [loading, setLoading] = useState(false);
  const [storageUsed, setStorageUsed] = useState(0);
  const [totalFiles, setTotalFiles] = useState(0);
  const [changingPassword, setChangingPassword] = useState(false);
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [passkeyAvailable, setPasskeyAvailable] = useState(false);
  const [hasPasskey, setHasPasskey] = useState(false);
  const [passkeyData, setPasskeyData] = useState<any>(null);
  const [isCheckingPasskey, setIsCheckingPasskey] = useState(true);
  const [showDeleteDialog, setShowDeleteDialog] = useState(false);
  const [showBiometricSetup, setShowBiometricSetup] = useState(false);
  const [hasBiometric, setHasBiometric] = useState(false);
  const [showImportDialog, setShowImportDialog] = useState(false);
  const [migrationJob, setMigrationJob] = useState<any>(null);
  const [cancelling, setCancelling] = useState(false);
  const [redeemCodeInput, setRedeemCodeInput] = useState('');
  const [redeeming, setRedeeming] = useState(false);
  const [paymentHistoryOpen, setPaymentHistoryOpen] = useState(false);
  const [swkNotices, setSwkNotices] = useState<SwkNotice[]>([]);
  const [swkLoading, setSwkLoading] = useState(false);
  const [swkAppealingId, setSwkAppealingId] = useState<string | null>(null);
  const [paymentLogs, setPaymentLogs] = useState<any[]>([]);
  const [paymentLogsLoading, setPaymentLogsLoading] = useState(false);
  const [selectedPayment, setSelectedPayment] = useState<any | null>(null);
  const isNativeApp = isNativePlatform();
  const [buildInfo, setBuildInfo] = useState<{ version?: string; buildDate?: string } | null>(null);
  const [notifPrefs, setNotifPrefs] = useState({
    email_enabled: true,
    popup_enabled: true,
    warning_lead_days: 7,
    do_not_contact: false,
  });

  // MFA state
  const [mfaFactors, setMfaFactors] = useState<MfaFactor[]>([]);
  const [mfaLoading, setMfaLoading] = useState(false);
  const [mfaSetupMode, setMfaSetupMode] = useState(false);
  const [mfaQrCode, setMfaQrCode] = useState('');
  const [mfaSecret, setMfaSecret] = useState('');
  const [mfaEnrollmentId, setMfaEnrollmentId] = useState('');
  const [mfaVerifyCode, setMfaVerifyCode] = useState('');
  const [mfaVerifying, setMfaVerifying] = useState(false);
  const [showUnenrollDialog, setShowUnenrollDialog] = useState(false);
  const [unenrollFactorId, setUnenrollFactorId] = useState('');
  const [aalLevel, setAalLevel] = useState<{ currentLevel: string; nextLevel: string } | null>(null);
  const [secretCopied, setSecretCopied] = useState(false);

  const mountedRef = useRef(false);
  const paymentLogsFetchedRef = useRef(false);
  const notifPrefsFetchedRef = useRef(false);

  useEffect(() => {
    if (activeCategory !== 'security') return;
    let cancelled = false;
    setSwkLoading(true);
    swkFetchNotices(true)
      .then((notices) => { if (!cancelled) setSwkNotices(notices); })
      .catch(() => null)
      .finally(() => { if (!cancelled) setSwkLoading(false); });
    return () => { cancelled = true; };
  }, [activeCategory]);

  const handleSwkAppeal = async (notice: SwkNotice) => {
    if (!notice.case_id || swkAppealingId) return;
    setSwkAppealingId(notice.id);
    try {
      const ok = await swkAppealCase(notice.case_id);
      toast({
        title: ok ? 'Appeal submitted' : 'Appeal failed',
        description: ok
          ? 'A human reviewer will look at your case.'
          : 'Could not submit the appeal. Try again shortly.',
        variant: ok ? 'default' : 'destructive',
      });
      if (ok) {
        const refreshed = await swkFetchNotices(false).catch(() => [] as SwkNotice[]);
        setSwkNotices(refreshed);
      }
    } finally {
      setSwkAppealingId(null);
    }
  };

  useEffect(() => {
    if (mountedRef.current) return;
    mountedRef.current = true;
    checkPasskeyAvailability();
    checkUserPasskey();
    checkBiometricStatus();
    fetchStorageStats();
    fetchLatestMigration();
    loadMfaFactors();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const loadMfaFactors = async () => {
    const factors = await mfaService.listFactors();
    setMfaFactors(factors);
    const aal = await mfaService.getAalLevel();
    setAalLevel(aal);
  };

  const handleEnrollMfa = async () => {
    setMfaLoading(true);
    const existingFactors = await mfaService.listFactors();
    for (const f of existingFactors) {
      if (f.status === 'unverified') {
        await mfaService.unenroll(f.id);
      }
    }
    const enrollment = await mfaService.enroll('CloudBliss TOTP');
    if (enrollment) {
      setMfaQrCode(enrollment.totp.qr_code);
      setMfaSecret(enrollment.totp.secret);
      setMfaEnrollmentId(enrollment.id);
      setMfaSetupMode(true);
    } else {
      toast({ title: 'Error', description: 'Failed to start MFA enrollment', variant: 'destructive' });
    }
    setMfaLoading(false);
  };

  const handleVerifyMfa = async () => {
    if (!mfaVerifyCode || mfaVerifyCode.length !== 6 || !mfaEnrollmentId) return;
    setMfaVerifying(true);
    const challengeId = await mfaService.challenge(mfaEnrollmentId);
    if (challengeId) {
      const success = await mfaService.verify(mfaEnrollmentId, challengeId, mfaVerifyCode);
      if (success) {
        toast({ title: 'MFA Enabled', description: 'Two-factor authentication is now active' });
        setMfaSetupMode(false);
        setMfaVerifyCode('');
        setMfaQrCode('');
        setMfaSecret('');
        setMfaEnrollmentId('');
        loadMfaFactors();
      } else {
        shake();
      toast({ title: 'Invalid Code', description: 'Please check the code and try again', variant: 'destructive' });
      }
    }
    setMfaVerifying(false);
  };

  const handleUnenrollMfa = async () => {
    if (!unenrollFactorId) return;
    setMfaLoading(true);
    const success = await mfaService.unenroll(unenrollFactorId);
    if (success) {
      toast({ title: 'MFA Disabled', description: 'Two-factor authentication has been removed' });
      setShowUnenrollDialog(false);
      setUnenrollFactorId('');
      loadMfaFactors();
    } else {
      toast({ title: 'Error', description: 'Failed to disable MFA', variant: 'destructive' });
    }
    setMfaLoading(false);
  };

  const handleCopySecret = async () => {
    try {
      await navigator.clipboard.writeText(mfaSecret);
      setSecretCopied(true);
      setTimeout(() => setSecretCopied(false), 2000);
    } catch {
      toast({ title: 'Copy failed', description: 'Please copy the secret manually', variant: 'destructive' });
    }
  };

  useEffect(() => {
    if (!migrationJob?.id || ['completed', 'failed', 'cancelled'].includes(migrationJob.status)) return;
    const interval = setInterval(async () => {
      try {
        const { data } = await supabase.from('migration_jobs').select('*').eq('id', migrationJob.id).single();
        if (data) setMigrationJob(data);
      } catch {}
    }, 3000);
    return () => clearInterval(interval);
  }, [migrationJob?.id]);

  const checkPasskeyAvailability = async () => {
    const available = await isPasskeyAvailable();
    setPasskeyAvailable(available);
  };

  const checkUserPasskey = async () => {
    if (!user) return;
    setIsCheckingPasskey(true);
    try {
      const { data } = await supabase.from('user_passkeys').select('*').eq('user_id', user.id).maybeSingle();
      if (data) { setHasPasskey(true); setPasskeyData(data); }
      else { setHasPasskey(false); setPasskeyData(null); }
    } catch { setHasPasskey(false); }
    finally { setIsCheckingPasskey(false); }
  };

  const checkBiometricStatus = async () => {
    if (!user) return;
    try {
      const enabled = await biometricAuthService.hasBiometric(user.id);
      setHasBiometric(enabled);
    } catch { setHasBiometric(false); }
  };

  const fetchStorageStats = async () => {
    try {
      const { data: files } = await supabase.from('files').select('size').eq('user_id', user?.id);
      const totalSize = files?.reduce((acc, f) => acc + (f.size || 0), 0) || 0;
      setStorageUsed(totalSize);
      setTotalFiles(files?.length || 0);
    } catch { /* ignore */ }
  };

  const fetchLatestMigration = async () => {
    if (!user) return;
    try {
      const { data } = await supabase
        .from('migration_jobs')
        .select('*')
        .eq('user_id', user.id)
        .order('created_at', { ascending: false })
        .limit(1)
        .maybeSingle();
      if (data) setMigrationJob(data);
    } catch { /* ignore */ }
  };

  const handleCancelMigration = async () => {
    if (!migrationJob?.id) return;
    setCancelling(true);
    try {
      const { error } = await supabase
        .from('migration_jobs')
        .update({ status: 'cancelled' })
        .eq('id', migrationJob.id);
      if (error) throw error;
      setMigrationJob((prev: any) => (prev ? { ...prev, status: 'cancelled' } : prev));
      toast({ title: 'Migration cancelled' });
    } catch (error: any) {
      toast({ title: 'Error', description: error.message || 'Failed to cancel migration', variant: 'destructive' });
    } finally { setCancelling(false); }
  };

  const formatBytes = (bytes: number) => {
    if (bytes === 0) return '0 B';
    const k = 1024;
    const sizes = ['B', 'KB', 'MB', 'GB', 'TB'];
    const i = Math.floor(Math.log(bytes) / Math.log(k));
    return parseFloat((bytes / Math.pow(k, i)).toFixed(1)) + ' ' + sizes[i];
  };

  const getStatusLabel = (status: string) => {
    const map: Record<string, string> = {
      scheduled: 'Queued',
      extracting: 'Extracting',
      uploading: 'Uploading',
      in_progress: 'Active',
      completed: 'Done',
      failed: 'Failed',
    };
    return map[status] || status;
  };

  const handleSaveProfile = async () => {
    if (!user) return;
    setLoading(true);
    try {
      const { error } = await supabase.from('profiles').update({
        full_name: fullName.trim() || null,
        display_name: displayName.trim() || null,
      }).eq('id', user.id);
      if (error) throw error;
      toast({ title: 'Saved' });
    } catch (error: any) {
      toast({ title: 'Error', description: error.message || 'Failed to update profile.', variant: 'destructive' });
    } finally { setLoading(false); }
  };

  const handleUpgradeLegacy = async () => {
    if (!user || upgrading) return;
    setUpgrading(true); setUpgradeProgress(0); setUpgradeDone(0);
    try {
      const { data: rows, error } = await supabase.from('files')
        .select('id, name, type, storage_path, encryption_key').eq('user_id', user.id).neq('encryption_key', 'e2e_v4').is('is_deleted', false);
      if (error) throw error;
      const files = (rows || []).filter(f => !String((f as any).storage_path || '').startsWith('tebi_'));
      setUpgradeTotal(files.length);
      for (let i = 0; i < files.length; i++) {
        await upgradeFileToV4(files[i] as any, user.id, (pct) => setUpgradeProgress(pct));
        setUpgradeDone(i + 1);
      }
      toast({ title: 'Upgrade complete', description: `${files.length} file(s) now use E2E v4` });
    } catch (e: any) {
      toast({ title: 'Upgrade failed', description: e?.message || 'Could not upgrade files', variant: 'destructive' });
    } finally { setUpgrading(false); setUpgradeProgress(0); }
  };

  const handleChangePassword = async () => {
    if (newPassword !== confirmPassword) {
      toast({ title: "Passwords don't match", variant: 'destructive' });
      return;
    }
    setLoading(true);
    let previous: null | { encrypted_master_key: string; kdf_salt: string; kdf_iterations: number; key_version: number } = null;
    let rewrapped: null | Awaited<ReturnType<typeof rewrapMasterKey>> = null;
    try {
      const { error: signInError } = await supabase.auth.signInWithPassword({
        email: user?.email || '',
        password: currentPassword,
      });
      if (signInError) throw new Error('Current password is incorrect');

      // Keep encrypted files readable: rewrap the same master key under the
      // new password before changing the auth password. File keys unchanged.
      const { data: { session } } = await supabase.auth.getSession();
      if (session && user) {
        const resp = await fetch('/api/internal/vault', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${session.access_token}` },
          body: JSON.stringify({ op: 'vault-master-meta' }),
        });
        const meta = await resp.json().catch(() => ({}));
        if (resp.ok && meta?.encrypted_master_key && meta?.kdf_salt) {
          const [wrapped, iv] = String(meta.encrypted_master_key).split(':');
          rewrapped = await rewrapMasterKey({
            wrapped, iv, salt: meta.kdf_salt,
            iterations: Number(meta.kdf_iterations) || 310000,
            version: Number(meta.key_version) || 1,
          }, currentPassword, newPassword);
          if (!rewrapped.ok || !rewrapped.next) throw new Error('Could not rewrap your vault key');
          previous = {
            encrypted_master_key: String(meta.encrypted_master_key),
            kdf_salt: String(meta.kdf_salt),
            kdf_iterations: Number(meta.kdf_iterations) || 310000,
            key_version: Number(meta.key_version) || 1,
          };
          const { error: keyError } = await supabase.from('master_keys').update({
            encrypted_master_key: `${rewrapped.next.wrapped}:${rewrapped.next.iv}`,
            kdf_salt: rewrapped.next.salt,
            kdf_iterations: rewrapped.next.iterations,
            key_version: rewrapped.next.version,
            last_rotated: new Date().toISOString(),
          }).eq('user_id', user.id).eq('key_version', Number(meta.key_version) || 1);
          if (keyError) throw new Error(keyError.message);
        }
      }

      let rewrappedMaster: Uint8Array | null = null;
      const { error: updateError } = await supabase.auth.updateUser({ password: newPassword });
      if (updateError) {
        // Roll the vault wrapper back so the old password still unlocks files.
        if (previous && user) {
          await supabase.from('master_keys').update({
            encrypted_master_key: previous.encrypted_master_key,
            kdf_salt: previous.kdf_salt,
            kdf_iterations: previous.kdf_iterations,
            key_version: previous.key_version,
            last_rotated: null,
          }).eq('user_id', user.id).eq('key_version', previous.key_version + 1);
        }
        throw updateError;
      }
      if (rewrapped?.ok && rewrapped.masterRaw) {
        setV4Master(rewrapped.masterRaw);
        rewrappedMaster = rewrapped.masterRaw;
      }
      rewrappedMaster?.fill(0);
      void emitSignal({
        type: 'password_changed',
        severity: 'warning',
        title: 'Password changed',
        body: 'Your account password was changed.',
        link: '/settings/account',
      });
      toast({ title: 'Password updated' });
      setCurrentPassword('');
      setNewPassword('');
      setConfirmPassword('');
      setChangingPassword(false);
    } catch (error: any) {
      shake();
      toast({ title: 'Password change failed', description: error.message, variant: 'destructive' });
    } finally { setLoading(false); }
  };

  const handleRegisterPasskey = async () => {
    if (!user) return;
    setLoading(true);
    try {
      const passkeyResult = await registerPasskey(user.id, user.email || '');
      if (passkeyResult) {
        toast({ title: 'Passkey registered' });
        await checkUserPasskey();
      }
    } catch (error: any) {
      toast({ title: 'Passkey setup failed', description: error.message, variant: 'destructive' });
    } finally { setLoading(false); }
  };

  const handleUpdatePasskey = async () => {
    if (!user) return;
    setLoading(true);
    try {
      const passkeyResult = await registerPasskey(user.id, user.email || '');
      if (passkeyResult) {
        // Drop verifier-less legacy rows so the new JWK-backed credential is
        // the one used for sign-in. Registration already inserted the verifier.
        await supabase.from('user_passkeys')
          .delete().eq('user_id', user.id).neq('credential_id', passkeyResult.credentialId);
        toast({ title: 'Passkey updated', description: 'This passkey now uses signature verification' });
        await checkUserPasskey();
      }
    } catch (error: any) {
      toast({ title: 'Passkey update failed', description: error.message, variant: 'destructive' });
    } finally { setLoading(false); }
  };

  const handleTestPasskey = async () => {
    setLoading(true);
    try {
      const result = await authenticateWithPasskey(user?.email || undefined);
      if (result.emailConfirmation) toast({ title: 'Check your email', description: 'Open the sign-in link we sent to finish verifying.' });
      else if (result.success) toast({ title: 'Passkey verified' });
      else toast({ title: 'Verification failed', variant: 'destructive' });
    } catch (error: any) {
      toast({ title: 'Test failed', description: error.message, variant: 'destructive' });
    } finally { setLoading(false); }
  };

  const handleDeletePasskey = async () => {
    if (!user) return;
    setLoading(true);
    try {
      await supabase.from('user_passkeys').delete().eq('user_id', user.id);
      toast({ title: 'Passkey removed' });
      setHasPasskey(false);
      setPasskeyData(null);
      setShowDeleteDialog(false);
    } catch (error: any) {
      toast({ title: 'Deletion failed', description: error.message, variant: 'destructive' });
    } finally { setLoading(false); }
  };

  const handleBiometricSetupComplete = async () => {
    setShowBiometricSetup(false);
    await checkBiometricStatus();
    toast({ title: 'Biometric enabled' });
  };

  const handleDisableBiometric = async () => {
    if (!user) return;
    setLoading(true);
    try {
      await biometricAuthService.disableBiometric(user.id);
      await checkBiometricStatus();
      toast({ title: 'Biometric disabled' });
    } catch (error: any) {
      toast({ title: 'Error', description: error.message, variant: 'destructive' });
    } finally { setLoading(false); }
  };

  const isPremium = profile?.is_premium;
  const userTier = isPremium
    ? profile?.tier === 'supporter-plus' ? 'Supporter+' : 'Supporter'
    : 'Free';

  const handleRedeemCode = async () => {
    if (!user || !session?.access_token || !redeemCodeInput.trim()) return;
    setRedeeming(true);
    try {
      const res = await fetch('https://aouqcwbdoyrccjcrhzzi.supabase.co/functions/v1/redeem-code', {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${session.access_token}`,
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({ code: redeemCodeInput.trim().toUpperCase() }),
      });
      const data = await res.json();
      if (!res.ok) {
        toast({ title: 'Redemption failed', description: data.error || 'Invalid code.', variant: 'destructive' });
        return;
      }
      toast({ title: 'Code redeemed', description: `${data.plan_type} ${data.billing_period} unlocked.` });
      setRedeemCodeInput('');
    } catch (error: any) {
      toast({ title: 'Redemption failed', description: error.message, variant: 'destructive' });
    } finally { setRedeeming(false); }
  };

  const fetchPaymentLogs = async () => {
    if (!user) return;
    setPaymentLogsLoading(true);
    setSelectedPayment(null);
    try {
      const { data, error } = await supabase
        .from('payment_logs')
        .select('*')
        .eq('user_id', user.id)
        .order('created_at', { ascending: false });
      if (error) throw error;
      setPaymentLogs(data || []);
    } catch {
      toast({ title: 'Error', description: 'Failed to load payment history', variant: 'destructive' });
    } finally {
      setPaymentLogsLoading(false);
    }
  };

  useEffect(() => {
    if (isPremium && user && !paymentLogsFetchedRef.current) {
      paymentLogsFetchedRef.current = true;
      fetchPaymentLogs();
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [isPremium, user?.id]);

  useEffect(() => {
    fetch('/version.json', { cache: 'no-store' })
      .then((r) => r.json())
      .then((v) => setBuildInfo({ version: v?.version, buildDate: v?.buildDate }))
      .catch(() => {});
  }, []);

  useEffect(() => {
    if (!user || notifPrefsFetchedRef.current) return;
    notifPrefsFetchedRef.current = true;
    supabase.from('user_notification_prefs').select('*').eq('user_id', user.id).maybeSingle().then(({ data }) => {
      if (data) {
        setNotifPrefs({
          email_enabled: data.email_enabled ?? true,
          popup_enabled: data.popup_enabled ?? true,
          warning_lead_days: data.warning_lead_days ?? 7,
          do_not_contact: data.do_not_contact ?? false,
        });
      }
    }).catch(() => {});
  }, [user?.id]);

  const updateNotifPref = async (key: string, value: boolean | number) => {
    setNotifPrefs((prev) => ({ ...prev, [key]: value }));
    try {
      await supabase.functions.invoke('subscription-manager/update-prefs', { body: { [key]: value } });
    } catch {}
  };

  const latestPayment = paymentLogs.find((p) => p.status === 'completed');

  const formatPaymentAmount = (p: any) =>
    p.amount_usd != null ? `$${Number(p.amount_usd).toFixed(2)} ${p.currency || 'USD'}` : '—';

  const formatPaymentDate = (d: string | null) =>
    d ? new Date(d).toLocaleDateString('en-US', { year: 'numeric', month: 'short', day: 'numeric' }) : '—';

  const migTone = (s: string): Tone =>
    s === 'completed' ? 'ok' : s === 'failed' ? 'err' : s === 'scheduled' ? 'warn' : 'neutral';

  const payTone = (s: string): Tone =>
    s === 'completed' ? 'ok' : s === 'pending' || s === 'expired' ? 'warn' : s === 'failed' ? 'err' : 'neutral';

  /* ── Keyboard navigation on the floating dock ── */
  const onDockKey = useCallback((e: React.KeyboardEvent) => {
    const idx = SETTINGS_CATEGORIES.findIndex((c) => c.id === activeCategory);
    if (e.key === 'ArrowRight') {
      e.preventDefault();
      setActiveCategory(SETTINGS_CATEGORIES[(idx + 1) % SETTINGS_CATEGORIES.length].id);
    } else if (e.key === 'ArrowLeft') {
      e.preventDefault();
      setActiveCategory(SETTINGS_CATEGORIES[(idx - 1 + SETTINGS_CATEGORIES.length) % SETTINGS_CATEGORIES.length].id);
    }
  }, [activeCategory, setActiveCategory]);

  /* ── Section Renderers (Ultra-minimal tvOS pods) ── */

  function renderIdentityCard() {
    const name = profile?.full_name || user?.email?.split('@')[0] || 'You';
    const initial = name.charAt(0).toUpperCase();
    const joined = user?.created_at
      ? new Date(user.created_at).toLocaleDateString('en-US', { month: 'short', year: 'numeric' })
      : null;
    return (
      <div className="tv-idcard">
        <span className="tv-idcard-avatar" aria-hidden="true">{initial}</span>
        <div className="tv-idcard-main">
          <p className="tv-idcard-name">{name}</p>
          <p className="tv-idcard-mail">{user?.email}</p>
          <div className="tv-idcard-meta">
            <span className="tv-idcard-chip" data-tone={isPremium ? 'accent' : 'muted'}>
              {isPremium ? 'Premium plan' : 'Free plan'}
            </span>
            <span className="tv-idcard-chip" data-tone={vaultState ? 'ok' : 'muted'}>
              Vault {vaultState ? 'unlocked' : 'locked'}
            </span>
            {joined && <span className="tv-idcard-since">Member since {joined}</span>}
          </div>
        </div>
      </div>
    );
  }

  function renderProfileSection() {
    const dirty = fullName.trim() !== (profile?.full_name || '') || displayName.trim() !== (profile?.display_name || '');
    return (
      <TvPod
        title="Identity"
        icon={<User className="h-4 w-4" />}
        actions={dirty ? <TvBadge tone="warn" dot>Unsaved</TvBadge> : undefined}
      >
        {renderIdentityCard()}
        <form
          style={{ display: 'grid', gap: 14 }}
          onSubmit={(e) => { e.preventDefault(); handleSaveProfile(); }}
          onKeyDown={(e) => {
            if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 's') {
              e.preventDefault();
              handleSaveProfile();
            }
          }}
        >
          <div className="tv-grid-2">
            <div>
              <label className="tv-field-label" htmlFor="tv-full">Full name</label>
              <input
                id="tv-full"
                className="tv-input"
                value={fullName}
                onChange={(e) => setFullName(e.target.value)}
                placeholder="Name"
                autoComplete="name"
              />
            </div>
            <div>
              <label className="tv-field-label" htmlFor="tv-disp">Display name</label>
              <input
                id="tv-disp"
                className="tv-input"
                value={displayName}
                onChange={(e) => setDisplayName(e.target.value)}
                placeholder="Handle"
                autoComplete="nickname"
              />
            </div>
          </div>
          <div>
            <label className="tv-field-label" htmlFor="tv-email">Email</label>
            <input id="tv-email" className="tv-input" value={user?.email || ''} disabled />
          </div>
          <div className="tv-form-foot">
            <span className="tv-form-hint">
              {dirty ? 'Unsaved changes · ⌘S to save' : 'Changes are saved to your profile'}
            </span>
            <button type="submit" className="tv-pill-btn lead" disabled={loading || !dirty}>
              {loading && <Spinner size={12} />}
              Save changes
            </button>
          </div>
        </form>
      </TvPod>
    );
  }

  function renderSecuritySection() {
    const unread = swkNotices.filter((n) => !n.is_read).length;
    const mfaActive = aalLevel?.currentLevel === 'aal2' || mfaFactors.length > 0;

    return (
      <>
        {/* Single-column Auth / TOTP Pod (no left content block) */}
        <TvPod
          title="Authenticator (TOTP)"
          icon={<Smartphone className="h-4 w-4" />}
          actions={<TvBadge tone={mfaActive ? 'ok' : 'neutral'} dot>{mfaActive ? 'Active' : 'Off'}</TvBadge>}
          flush
        >
          {!mfaSetupMode && mfaFactors.length === 0 && (
            <TvRow label="Two-factor code" sub="Six-digit codes from an authenticator app">
              <button type="button" className="tv-pill-btn sm lead" onClick={handleEnrollMfa} disabled={mfaLoading}>
                {mfaLoading ? <Spinner size={12} /> : <Plus className="h-3.5 w-3.5" />}
                Setup
              </button>
            </TvRow>
          )}

          {mfaSetupMode && (
            <div className={`tv-totp ${shakeClass}`}>
              <div className="tv-totp-head">
                <div>
                  <b>Set up authenticator</b>
                  <span>Scan the code, then enter the six-digit code to confirm.</span>
                </div>
                <span className="tv-totp-step">Step 1 of 2</span>
              </div>

              <div className="tv-totp-body">
                <div className="tv-qr-card">
                  <img src={mfaQrCode} alt="Authenticator QR code" />
                </div>
                <div className="tv-totp-side">
                  <p className="tv-totp-label">Can’t scan? Use this key</p>
                  <div className="tv-secret-pill">
                    <code title={mfaSecret}>{mfaSecret}</code>
                    <button type="button" className="tv-pill-btn ghost icon sm" onClick={handleCopySecret} aria-label="Copy key">
                      {secretCopied ? <Ico.Check size={13} /> : <Ico.Copy size={13} />}
                    </button>
                  </div>
                  <p className="tv-totp-hint">Codes refresh every 30 seconds. Never share this key.</p>
                </div>
              </div>

              <div className="tv-totp-verify">
                <p className="tv-totp-label">Verification code</p>
                <OtpInput value={mfaVerifyCode} onChange={setMfaVerifyCode} onComplete={() => { if (!mfaVerifying && mfaVerifyCode.length === 6) handleVerifyMfa(); }} />
                <div className="tv-otp-actions">
                  <button type="button" className="tv-pill-btn sm ghost"
                    onClick={() => { setMfaSetupMode(false); setMfaVerifyCode(''); setMfaQrCode(''); setMfaSecret(''); setMfaEnrollmentId(''); }}>
                    Cancel
                  </button>
                  <button type="button" className="tv-pill-btn sm lead" onClick={handleVerifyMfa}
                    disabled={mfaVerifying || mfaVerifyCode.length !== 6}>
                    {mfaVerifying && <Spinner size={12} />}
                    Verify & enable
                  </button>
                </div>
              </div>
            </div>
          )}

          {!mfaSetupMode && mfaFactors.length > 0 && (
            <>
              {mfaFactors.map((factor) => (
                <TvRow
                  key={factor.id}
                  label={factor.friendly_name || 'Authenticator'}
                  sub={new Date(factor.created_at).toLocaleDateString()}
                >
                  <button
                    type="button"
                    className="tv-pill-btn sm danger"
                    onClick={() => { setUnenrollFactorId(factor.id); setShowUnenrollDialog(true); }}
                    disabled={mfaLoading}
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                    Remove
                  </button>
                </TvRow>
              ))}
              <TvRow label="Backup device" sub="Add a second authenticator for recovery">
                <button type="button" className="tv-pill-btn sm" onClick={handleEnrollMfa} disabled={mfaLoading}>
                  <Plus className="h-3.5 w-3.5" />
                  Add
                </button>
              </TvRow>
            </>
          )}
        </TvPod>

        {/* Passkey & Biometrics combined into one minimal pod */}
        <TvPod title="Hardware & Biometrics" icon={<Fingerprint className="h-4 w-4" />} flush>
          <TvRow
            label="Passkey"
            sub={!passkeyAvailable ? 'Unsupported on this device' : hasPasskey ? 'Registered' : 'Not configured'}
          >
            {isCheckingPasskey ? (
              <Spinner size={14} />
            ) : passkeyAvailable && hasPasskey ? (
              <>
                <button type="button" className="tv-pill-btn sm" onClick={handleTestPasskey} disabled={loading}>Test</button>
                <button type="button" className="tv-pill-btn sm" onClick={handleUpdatePasskey} disabled={loading}>Replace</button>
                <button
                  type="button"
                  className="tv-pill-btn sm danger"
                  onClick={() => setShowDeleteDialog(true)}
                  disabled={loading}
                  aria-label="Remove passkey"
                  title="Remove passkey"
                >
                  <Trash2 className="h-3.5 w-3.5" />
                </button>
              </>
            ) : passkeyAvailable ? (
              <button type="button" className="tv-pill-btn sm lead" onClick={handleRegisterPasskey} disabled={loading}>
                <Plus className="h-3.5 w-3.5" />
                Register
              </button>
            ) : null}
          </TvRow>

          <TvRow label="Device biometric lock" sub={hasBiometric ? 'Active' : 'Off'}>
            {!hasBiometric ? (
              <button type="button" className="tv-pill-btn sm" onClick={() => setShowBiometricSetup(true)}>
                Enable
              </button>
            ) : (
              <button type="button" className="tv-pill-btn sm danger" onClick={handleDisableBiometric}>
                Disable
              </button>
            )}
          </TvRow>
        </TvPod>

        {/* Password Pod */}
        <TvPod title="Password" icon={<Key className="h-4 w-4" />} flush>
          {!changingPassword && (
            <TvRow label="Sign-in password" sub="Used with your email address to sign in">
              <button type="button" className="tv-pill-btn sm" onClick={() => setChangingPassword(true)}>
                Update
              </button>
            </TvRow>
          )}
          {changingPassword && (
            <form
              className={shakeClass}
              style={{ display: 'grid', gap: 10 }}
              onSubmit={(e) => {
                e.preventDefault();
                if (currentPassword && newPassword && confirmPassword && !loading) handleChangePassword();
              }}
            >
              <input
                type="password"
                className="tv-input"
                value={currentPassword}
                onChange={(e) => setCurrentPassword(e.target.value)}
                placeholder="Current password"
                autoComplete="current-password"
                autoFocus
              />
              <div className="tv-grid-2">
                <input
                  type="password"
                  className="tv-input"
                  value={newPassword}
                  onChange={(e) => setNewPassword(e.target.value)}
                  placeholder="New password"
                  autoComplete="new-password"
                />
                <input
                  type="password"
                  className="tv-input"
                  value={confirmPassword}
                  onChange={(e) => setConfirmPassword(e.target.value)}
                  placeholder="Confirm password"
                  autoComplete="new-password"
                />
              </div>
              <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, paddingTop: 4 }}>
                <button
                  type="button"
                  className="tv-pill-btn sm ghost"
                  onClick={() => { setChangingPassword(false); setCurrentPassword(''); setNewPassword(''); setConfirmPassword(''); }}
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="tv-pill-btn sm lead"
                  disabled={!currentPassword || !newPassword || !confirmPassword || loading}
                >
                  {loading && <Spinner size={12} />}
                  Save
                </button>
              </div>
            </form>
          )}
        </TvPod>

        {/* S-Hawk Appeals */}
        {(swkLoading || swkNotices.length > 0) && (
          <TvPod
            title="S-Hawk Notices"
            icon={<ShieldAlert className="h-4 w-4" />}
            actions={unread > 0 ? <TvBadge tone="err" dot>{unread}</TvBadge> : undefined}
            flush
          >
            {swkLoading ? (
              <TvRow label="Checking notices…"><Spinner size={14} /></TvRow>
            ) : (
              swkNotices.map((notice) => (
                <TvRow
                  key={notice.id}
                  label={notice.title}
                  sub={notice.body}
                >
                  {notice.case_id && (
                    <button
                      type="button"
                      className="tv-pill-btn sm"
                      disabled={swkAppealingId === notice.id}
                      onClick={() => handleSwkAppeal(notice)}
                    >
                      {swkAppealingId === notice.id && <Spinner size={12} />}
                      Appeal
                    </button>
                  )}
                </TvRow>
              ))
            )}
          </TvPod>
        )}

        {/* Vault security belongs with the rest of account security. */}
        <VaultSecurityPanel userId={user?.id || ''} onUnlock={() => setVaultOpen(true)} />

        <TvPod
          title="End-to-end upgrade"
          icon={<Shield className="h-4 w-4" />}
          subtitle="Re-encrypt files uploaded before client-side keys, one at a time."
          flush
        >
          <TvRow label="Legacy files" sub={upgradeProgress ? `Upgrading ${upgradeDone}/${upgradeTotal} — ${upgradeProgress}%` : 'Optional. Runs in the background, one file at a time.'}>
            <button type="button" className="tv-pill-btn sm lead" disabled={upgrading} onClick={handleUpgradeLegacy}>
              {upgrading && <Spinner size={12} />}
              Upgrade
            </button>
          </TvRow>
        </TvPod>

        <VaultHealthPanel
          userId={user?.id || ''}
          onUpgrade={handleUpgradeLegacy}
          onReenrollPasskey={handleUpdatePasskey}
          onUnlock={() => setVaultOpen(true)}
        />
      </>
    );
  }

  function renderPlansSection() {
    return (
      <>
        <TvPod
          title={userTier}
          icon={<Crown className="h-4 w-4" />}
          subtitle={isPremium ? 'Renews automatically. Cancel any time before the renewal date.' : 'Free plan. Upgrade for more storage and longer retention.'}
          actions={<TvBadge tone={isPremium ? 'ok' : 'neutral'} dot>{isPremium ? 'Active' : 'Standard'}</TvBadge>}
          flush
        >
          <div className="tv-metrics">
            <div className="tv-metric">
              <span>Used</span>
              <b>{formatBytes(storageUsed)}</b>
            </div>
            <div className="tv-metric">
              <span>Files</span>
              <b>{totalFiles}</b>
            </div>
            <div className="tv-metric">
              <span>Expires</span>
              <b>{profile?.subscription_expires_at ? new Date(profile.subscription_expires_at).toLocaleDateString() : '—'}</b>
            </div>
          </div>
          <TvRow label="Subscription">
            <button type="button" className="tv-pill-btn sm" onClick={() => { fetchPaymentLogs(); setPaymentHistoryOpen(true); }}>
              <Calendar className="h-3.5 w-3.5" />
              Billing
            </button>
            <button type="button" className="tv-pill-btn sm lead" onClick={() => navigate('/pricing')}>
              <Crown className="h-3.5 w-3.5" />
              {isPremium ? 'Manage' : 'Upgrade'}
            </button>
          </TvRow>
        </TvPod>

        <TvPod title="Redeem a code" icon={<Crown className="h-4 w-4" />} subtitle="Codes arrive by email after a gift or a support credit." flush>
          <TvRow label="Access code">
            <input
              className="tv-input tv-input-code sa-mono"
              placeholder="XXXX-XXXX-XXXX"
              value={redeemCodeInput}
              onChange={(e) => setRedeemCodeInput(e.target.value.toUpperCase())}
              onKeyDown={(e) => e.key === 'Enter' && handleRedeemCode()}
              autoComplete="off"
              spellCheck={false}
              aria-label="Access code"
            />
            <button
              type="button"
              className="tv-pill-btn sm lead"
              onClick={handleRedeemCode}
              disabled={!redeemCodeInput.trim() || redeeming}
            >
              {redeeming && <Spinner size={12} />}
              Apply
            </button>
          </TvRow>
        </TvPod>

        {isPremium && (
          <TvPod
            danger
            title="Cancel plan"
            icon={<ShieldAlert className="h-4 w-4" />}
            subtitle="Stops the renewal. Files stay readable until the period ends."
          >
            <CancelSubscriptionFlow
              userId={user?.id || ''}
              planType={profile?.tier}
              billingPeriod={latestPayment?.billing_period || 'monthly'}
              onCancelled={() => { refreshProfile(); fetchPaymentLogs(); }}
            />
          </TvPod>
        )}

        <Dialog open={paymentHistoryOpen} onOpenChange={(open) => { setPaymentHistoryOpen(open); if (!open) setSelectedPayment(null); }}>
          <DialogContent className={isMobile ? 'max-h-[85vh] overflow-y-auto max-w-full p-5' : 'max-h-[85vh] overflow-y-auto max-w-lg p-6'}>
            <DialogHeader>
              <DialogTitle className="flex items-center gap-2 text-base">
                {selectedPayment && (
                  <button type="button" className="tv-pill-btn ghost icon sm" onClick={() => setSelectedPayment(null)}>
                    <Ico.ArrowLeft size={14} />
                  </button>
                )}
                <span>{selectedPayment ? 'Receipt' : 'Billing History'}</span>
              </DialogTitle>
            </DialogHeader>

            {paymentLogsLoading ? (
              <div style={{ padding: 24, display: 'grid', placeItems: 'center' }}><Spinner size={18} /></div>
            ) : selectedPayment ? (
              <div className="tv-pod" style={{ marginTop: 12 }}>
                <TvRow label="Amount"><span className="sa-mono">{formatPaymentAmount(selectedPayment)}</span></TvRow>
                <TvRow label="Status"><TvBadge tone={payTone(selectedPayment.status)}>{selectedPayment.status}</TvBadge></TvRow>
                <TvRow label="Plan">{selectedPayment.plan_type || selectedPayment.plan || '—'}</TvRow>
                <TvRow label="Date">{formatPaymentDate(selectedPayment.created_at)}</TvRow>
                {selectedPayment.tx_hash && (
                  <TvRow label="TX" sub={selectedPayment.tx_hash} />
                )}
              </div>
            ) : paymentLogs.length === 0 ? (
              <div style={{ padding: '32px 12px', textAlign: 'center', color: 'var(--tv-mute)', fontSize: 13 }}>
                No transactions yet
              </div>
            ) : (
              <div className="tv-pod" style={{ marginTop: 12 }}>
                {paymentLogs.map((p) => (
                  <button key={p.id} type="button" className="tv-pay-row" onClick={() => setSelectedPayment(p)}>
                    <span style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                      <TvBadge tone={payTone(p.status)} dot>{p.status}</TvBadge>
                      <span style={{ fontSize: 13 }}>{formatPaymentDate(p.created_at)}</span>
                    </span>
                    <span className="sa-mono" style={{ fontSize: 13 }}>{formatPaymentAmount(p)}</span>
                  </button>
                ))}
              </div>
            )}
          </DialogContent>
        </Dialog>
      </>
    );
  }

  function renderMigrationSection() {
    if (!migrationJob) {
      return (
        <TvPod
          title="Cloud & archive import"
          icon={<FileArchive className="h-4 w-4" />}
          subtitle="Pull files from another provider or an archive. Transfers keep running if you close this page."
          flush
        >
          <TvRow label="No active transfers" sub="Nothing is queued right now">
            <button type="button" className="tv-pill-btn sm lead" onClick={() => setShowImportDialog(true)}>
              <Plus className="h-3.5 w-3.5" />
              Import
            </button>
          </TvRow>
        </TvPod>
      );
    }

    const running = ['scheduled', 'extracting', 'uploading', 'in_progress'].includes(migrationJob.status);
    const pct = migrationJob.total_files > 0
      ? Math.min(100, Math.round((migrationJob.processed_files / migrationJob.total_files) * 100))
      : 0;

    return (
      <TvPod
        title={migrationJob.source_platform?.replace('-', ' ') || 'Import'}
        icon={<FolderOpen className="h-4 w-4" />}
        actions={<TvBadge tone={migTone(migrationJob.status)} dot>{getStatusLabel(migrationJob.status)}</TvBadge>}
        flush
      >
        {migrationJob.total_files > 0 && (
          <div style={{ padding: '16px 20px 4px' }}>
            <div className="tv-meter"><i style={{ width: `${pct}%` }} /></div>
          </div>
        )}
        <div className="tv-metrics">
          <div className="tv-metric"><span>Total</span><b>{migrationJob.total_files || 0}</b></div>
          <div className="tv-metric"><span>Done</span><b>{migrationJob.processed_files || 0}</b></div>
          <div className="tv-metric"><span>Failed</span><b>{migrationJob.failed_files || 0}</b></div>
        </div>
        <TvRow label={migrationJob.error_message || `${pct}% complete`}>
          {running ? (
            <>
              <button type="button" className="tv-pill-btn sm" onClick={() => setShowImportDialog(true)}>
                <RefreshCw className="h-3.5 w-3.5" />
                Inspect
              </button>
              <button type="button" className="tv-pill-btn sm danger" onClick={handleCancelMigration} disabled={cancelling}>
                {cancelling && <Spinner size={12} />}
                Stop
              </button>
            </>
          ) : (
            <button type="button" className="tv-pill-btn sm lead" onClick={() => setShowImportDialog(true)}>
              <Plus className="h-3.5 w-3.5" />
              New Import
            </button>
          )}
        </TvRow>
      </TvPod>
    );
  }

  function renderDeveloperSection() {
    return (
      <TvPod
        title="API keys"
        icon={<Code className="h-4 w-4" />}
        subtitle="Keys are shown once. Revoke any key you no longer use."
        actions={
          <button type="button" className="tv-pill-btn sm" onClick={() => navigate('/developer-api')}>
            <Book className="h-3.5 w-3.5" />
            Docs
          </button>
        }
        flush
      >
        <div className="tv-embed"><ApiKeyManagement embedded /></div>
      </TvPod>
    );
  }

  function renderWebhooksSection() {
    return (
      <TvPod
        title="Endpoints"
        icon={<Repeat className="h-4 w-4" />}
        subtitle="SquidCloud posts a signed JSON body to each endpoint you add."
        actions={
          <button type="button" className="tv-pill-btn sm" onClick={() => navigate('/webhooks')}>
            <Book className="h-3.5 w-3.5" />
            Docs
          </button>
        }
        flush
      >
        <div className="tv-embed"><WebhookManager open={false} onClose={() => {}} standalone embedded /></div>
      </TvPod>
    );
  }

  function renderPreferencesSection() {
    return (
      <>
        <TvPod
          title="Billing notifications"
          icon={<Bell className="h-4 w-4" />}
          subtitle="How we warn you before a plan renews or lapses."
          flush
        >
          <TvRow label="Email reminders" sub="Sent to the address on this account">
            <Switch checked={notifPrefs.email_enabled} onCheckedChange={(v) => updateNotifPref('email_enabled', v)} aria-label="Email reminders" />
          </TvRow>
          <TvRow label="In-app alerts" sub="Shown in the dashboard bell menu">
            <Switch checked={notifPrefs.popup_enabled} onCheckedChange={(v) => updateNotifPref('popup_enabled', v)} aria-label="In-app alerts" />
          </TvRow>
          <TvRow label="Warning lead time" sub="How early the first reminder arrives">
            <select
              className="tv-select"
              value={notifPrefs.warning_lead_days}
              onChange={(e) => updateNotifPref('warning_lead_days', parseInt(e.target.value, 10))}
              aria-label="Warning lead time"
            >
              <option value={1}>1 day before</option>
              <option value={3}>3 days before</option>
              <option value={7}>7 days before</option>
            </select>
          </TvRow>
          <TvRow label="Silence win-back email" sub="Stops follow-ups after a plan ends">
            <Switch checked={notifPrefs.do_not_contact} onCheckedChange={(v) => updateNotifPref('do_not_contact', v)} aria-label="Silence win-back email" />
          </TvRow>
        </TvPod>

        <TvPod title="This build" icon={<Info className="h-4 w-4" />} subtitle="What is running in this browser right now." flush>
          <TvRow label="Version" sub={buildInfo?.buildDate ? `Built ${new Date(buildInfo.buildDate).toLocaleString()}` : 'Build date unavailable'}>
            <span className="tv-value">{buildInfo?.version || '—'}</span>
          </TvRow>
          <TvRow label="Platform" sub="Where this session is running">
            <span className="tv-value">{isNativeApp ? 'Desktop app' : 'Web'}</span>
          </TvRow>
          <TvRow label="Reload" sub="Pick up the newest version without signing out">
            <button type="button" className="tv-pill-btn sm" onClick={() => window.location.reload()}>
              <RefreshCw className="h-3.5 w-3.5" />
              Reload
            </button>
          </TvRow>
        </TvPod>

        <TvPod title="Session" icon={<LogOut className="h-4 w-4" />} flush>
          <TvRow label="Signed in" sub={user?.email || 'No active session'}>
            <button type="button" className="tv-pill-btn sm danger" onClick={signOut}>
              <LogOut className="h-3.5 w-3.5" />
              Sign out
            </button>
          </TvRow>
        </TvPod>
      </>
    );
  }

  const sectionRenderers: Record<SettingsCategory, () => React.ReactNode> = {
    profile: renderProfileSection,
    security: renderSecuritySection,
    plans: renderPlansSection,
    byok: () => (
      <div className="tv-stack tv-enc">
        <VaultPasskeyCard unlocked={vaultState} onUnlock={() => setVaultOpen(true)} />
        <TvPod flush>
          <div className="tv-embed"><BYOKSettingsCard /></div>
        </TvPod>
        <TvPod flush>
          <div className="tv-embed"><SDESettingsCard /></div>
        </TvPod>
        <VaultRecoveryCard
          emailVerified={!!user?.email_confirmed_at}
          totpEnabled={mfaFactors.length > 0}
          hasPasskey={hasPasskey}
          userEmail={user?.email}
        />
      </div>
    ),
    updates: () => <UpdatesSection />,
    developer: renderDeveloperSection,
    webhooks: renderWebhooksSection,
    devices: () => (
      <TvPod
        title="Signed-in machines"
        icon={<Smartphone className="h-4 w-4" />}
        subtitle="Command line logins tied to this account. Revoke anything you do not recognise."
        flush
      >
        <div className="tv-embed"><CliDevicesSection /></div>
      </TvPod>
    ),
    migration: renderMigrationSection,
    preferences: renderPreferencesSection,
  };

  const current = SETTINGS_CATEGORIES.find((c) => c.id === activeCategory) ?? SETTINGS_CATEGORIES[0];
  useDocTitle(`${current.label} · Settings`);

  const jellySpring = reduce
    ? { duration: 0.01 }
    : { type: 'spring' as const, stiffness: 460, damping: 22, mass: 0.8 };
  const thumbSpring = reduce
    ? { duration: 0.01 }
    : { type: 'spring' as const, stiffness: 380, damping: 21, mass: 0.8 };
  const tapSpring = reduce
    ? { duration: 0.01 }
    : { type: 'spring' as const, stiffness: 600, damping: 16 };

  return (
    <AppShell>
      <style>{TV_CSS}</style>
      <style>{PREMIUM_SURFACE}</style>

      <div className="tv-root">
        {/* ── Minimal Floating HUD ── */}
        <header className="tv-hud">
          <Link to="/dashboard" className="tv-pill-btn sm" aria-label="Back to dashboard">
            <Ico.ArrowLeft size={14} />
            <span>Files</span>
          </Link>

          <div className="tv-hud-r">
            <button
              type="button"
              className="tv-pill-btn sm"
              onClick={() => (vaultState ? (lockVault(), clearV4Master(), setVaultState(false)) : setVaultOpen(true))}
            >
              <span
                className="tv-dot"
                style={{ color: vaultState ? 'var(--tv-ok)' : 'var(--tv-mute)' }}
              />
              <span>Vault {vaultState ? 'Unlocked' : 'Locked'}</span>
            </button>

            <button
              type="button"
              className="tv-pill-btn sm danger icon"
              onClick={signOut}
              title="Sign Out"
              aria-label="Sign Out"
            >
              <LogOut className="h-3.5 w-3.5" />
            </button>
          </div>
        </header>

        <div className="tv-page-head">
          <div>
            <h1>Account settings</h1>
            <p>{user?.email || 'Profile, security and developer access'}</p>
          </div>
        </div>

        {/* ── Settings shell: grouped glass rail + content pane ── */}
        <div className="tv-layout">
          <nav className="tv-rail" role="tablist" aria-label="Settings navigation" aria-orientation="vertical" onKeyDown={onDockKey}>
            {SETTINGS_GROUPS.map((group) => (
              <div className="tv-rail-group" key={group.label}>
                <span className="tv-rail-label">{group.label}</span>
                {group.ids.map((id) => {
                  const cat = SETTINGS_CATEGORIES.find((c) => c.id === id)!;
                  const Icon = cat.icon;
                  const active = activeCategory === id;
                  return (
                    <motion.button
                      key={id} type="button" role="tab" aria-selected={active} tabIndex={active ? 0 : -1}
                      className="tv-rail-item"
                      whileHover={reduce ? undefined : { x: 2 }}
                      whileTap={reduce ? undefined : { scale: 0.97 }}
                      transition={reduce ? { duration: 0.01 } : tapSpring}
                      onClick={() => { setActiveCategory(id); window.scrollTo({ top: 0, behavior: 'smooth' }); }}
                    >
                      {active && <motion.span layoutId="tv-rail-thumb" className="tv-rail-thumb" transition={thumbSpring} />}
                      <Icon className="h-4 w-4" strokeWidth={1.7} />
                      <span className="tv-rail-text">{cat.label}</span>
                    </motion.button>
                  );
                })}
              </div>
            ))}
          </nav>

          <main className="tv-pane">
            <div className="tv-pane-head">
              <h1>{current.label}</h1>
              <p className="tv-pane-sub">{current.blurb}</p>
            </div>
            <AnimatePresence mode="wait">
              <motion.div
                key={activeCategory}
                className="tv-stack"
                initial={reduce ? { opacity: 0 } : { opacity: 0, y: 10 }}
                animate={reduce ? { opacity: 1 } : { opacity: 1, y: 0 }}
                exit={reduce ? { opacity: 0 } : { opacity: 0, y: -6 }}
                transition={{ duration: reduce ? 0.01 : 0.18, ease: [0.16, 1, 0.3, 1] }}
              >
                {sectionRenderers[activeCategory]()}
              </motion.div>
            </AnimatePresence>
          </main>
        </div>
      </div>

      {/* ── Dialogs ── */}
      <VaultUnlockDialog
        open={vaultOpen}
        userId={user?.id || ''}
        onClose={() => setVaultOpen(false)}
        onUnlocked={() => setVaultState(true)}
        reason="Unlock your vault key to access encrypted files."
      />

      <AlertDialog open={showDeleteDialog} onOpenChange={setShowDeleteDialog}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>Remove Passkey?</AlertDialogTitle>
            <AlertDialogDescription>
              This disables passkey sign-in until you register a new key.
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel disabled={loading}>Cancel</AlertDialogCancel>
            <AlertDialogAction
              onClick={handleDeletePasskey}
              disabled={loading}
              className="bg-destructive text-destructive-foreground hover:bg-destructive/90"
            >
              {loading ? <Spinner size={14} /> : 'Remove'}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>

      {user && (
        <BiometricSetupDialog
          open={showBiometricSetup}
          onClose={() => setShowBiometricSetup(false)}
          onComplete={handleBiometricSetupComplete}
        />
      )}

      <Dialog open={showImportDialog} onOpenChange={setShowImportDialog}>
        <DialogContent className="max-w-2xl max-h-[90vh] overflow-y-auto">
          <DialogHeader>
            <DialogTitle>Import Files</DialogTitle>
          </DialogHeader>
          <MigrationWizard
            onComplete={() => { setShowImportDialog(false); fetchLatestMigration(); }}
            onCancel={() => setShowImportDialog(false)}
          />
        </DialogContent>
      </Dialog>

      <AlertDialog open={showUnenrollDialog} onOpenChange={setShowUnenrollDialog}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>Disable Two-Factor Authentication?</AlertDialogTitle>
            <AlertDialogDescription>
              Your account will no longer ask for an authenticator code at sign-in.
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel disabled={mfaLoading}>Cancel</AlertDialogCancel>
            <AlertDialogAction
              onClick={handleUnenrollMfa}
              disabled={mfaLoading}
              className="bg-destructive text-destructive-foreground hover:bg-destructive/90"
            >
              {mfaLoading ? <Spinner size={14} /> : 'Disable'}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </AppShell>
  );
};

export default AccountSettings;
