/**
 * Premium surface — retunes the in-app dashboard primitives (sa-, tv-, ob-,
 * dc-) to the same vocabulary as the auth stage: one neutral palette, 12px
 * controls, 14px panels, hairline separators, one focus ring. Scoped by page
 * root so the rest of the dashboard keeps its layout; only the finish changes.
 */
export const PREMIUM_SURFACE = `
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) {
  --sa-bg:#090b0a; --sa-bg-2:#0e1110; --sa-bg-3:#121514; --sa-bg-4:#1b201d;
  --sa-text:#e8e7e1; --sa-text-2:#b6b7b0; --sa-mute:#8d8f89; --sa-dim:#63665f;
  --sa-line:#1f2221; --sa-line-2:#2b302d;
  --sa-f:-apple-system,BlinkMacSystemFont,"SF Pro Text","Inter","Helvetica Neue",Arial,sans-serif;
  --sa-r:12px;
  letter-spacing:-.006em;
}

/* ── buttons: bone primary, hairline secondary ── */
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) .sa-btn {
  height:38px; padding:0 14px; border-radius:12px;
  border:1px solid rgba(232,231,225,.12); background:rgba(232,231,225,.035);
  color:var(--sa-text); font:500 13px/1 var(--sa-f); letter-spacing:-.01em;
  box-shadow:inset 0 1px 0 rgba(232,231,225,.04);
  transition:background .16s ease,border-color .16s ease,color .16s ease,transform .16s ease;
}
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) .sa-btn:hover {
  background:rgba(232,231,225,.08); border-color:rgba(232,231,225,.2);
}
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) .sa-btn.primary {
  background:#e8e7e1; color:#0a0c0b; border-color:transparent;
  box-shadow:inset 0 1px 0 rgba(255,255,255,.7),0 1px 2px rgba(0,0,0,.4);
}
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) .sa-btn.primary:hover {
  background:#f6f5f0;
}
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) .sa-btn.ghost {
  background:transparent; border-color:transparent; color:var(--sa-mute);
}
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) .sa-btn.ghost:hover {
  background:rgba(232,231,225,.05); color:var(--sa-text);
}
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) .sa-btn.lg { height:46px; padding:0 20px; font-size:14px; }
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) .sa-btn.sm { height:30px; padding:0 11px; font-size:12px; }
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) .sa-btn.icon { width:38px; padding:0; }
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) .sa-btn.icon.sm { width:30px; }

/* ── inputs: quiet wells, one focus ring ── */
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) :is(.sa-input, .tv-input) {
  height:42px; padding:0 12px; border-radius:12px;
  border:1px solid var(--sa-line); background:var(--sa-bg);
  color:var(--sa-text); font:400 13.5px/1 var(--sa-f);
}
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) :is(.sa-input, .tv-input):hover { border-color:rgba(232,231,225,.17); }
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) :is(.sa-input, .tv-input):focus {
  outline:none; border-color:rgba(232,231,225,.32); background:var(--sa-bg-2);
  box-shadow:0 0 0 3px rgba(232,231,225,.05);
}

/* ── panels and pods: flat, hairline, 14px ── */
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) :is(.sa-panel, .lg-card, .tv-pod, [data-tab-card]) {
  border-radius:14px; border:1px solid rgba(232,231,225,.09);
  background:var(--sa-bg-3);
  box-shadow:inset 0 1px 0 rgba(232,231,225,.045);
}
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) :is(.sa-panel, .tv-pod):hover { border-color:rgba(232,231,225,.14); }
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) :is(.sa-panel-h, .tv-pod-h) { padding:14px 18px; }
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) :is(.sa-panel-b, .tv-pod-b) { padding:18px; }
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) :is(.sa-panel-t, .tv-pod-t) {
  font:550 13.5px/1.35 var(--sa-f); letter-spacing:-.012em; color:var(--sa-text);
}
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) :is(.sa-panel-d, .tv-pod-d) {
  font-size:12.5px; line-height:1.55; color:var(--sa-mute);
}

/* ── type ── */
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) :is(.sa-title, .tv-title) {
  font:500 clamp(24px,2.4vw,30px)/1.1 var(--sa-f); letter-spacing:-.03em; color:var(--sa-text);
}
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) :is(.sa-desc, .tv-desc) {
  font-size:13px; line-height:1.65; color:var(--sa-mute);
}
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) :is(h2, h3) { letter-spacing:-.02em; }

/* ── rows, tables, nav: hairlines only ── */
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) :is(.sa-row, .tv-row) { padding:14px 18px; }
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) :is(.sa-row, .tv-row) + :is(.sa-row, .tv-row) {
  border-top:1px solid var(--sa-line);
}
html.sq-app-root :is(.dc-art, .dc-drawer) .sa-nav { border-radius:12px; }
html.sq-app-root :is(.dc-art, .dc-drawer) .sa-nav-i { border-radius:9px; }

/* ── switches: neutral, never tinted ── */
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) [role="switch"] { border-radius:999px; }
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) [role="switch"][data-state="checked"] {
  background:var(--sa-text); border-color:var(--sa-text);
}

/* ── badges: hairline chips, semantic colour only when it means something ── */
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) .tv-badge {
  border-radius:999px; border:1px solid rgba(232,231,225,.14); background:rgba(232,231,225,.04);
  color:var(--sa-text-2); font:500 10.5px/1 var(--sa-f); letter-spacing:.06em; text-transform:uppercase;
  padding:4px 9px;
}

/* ── focus ── */
html.sq-app-root :is(.tv-root, .ob-root, .dc-art, .dc-drawer, .co-root) :is(button, a, [role="tab"]):focus-visible {
  outline:1px solid rgba(232,231,225,.6); outline-offset:2px;
}
`;
