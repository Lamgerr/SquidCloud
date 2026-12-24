/**
 * SquidCloud · My Files
 *
 * One place for the file browser's design tokens, its motion vocabulary and the
 * CSS the page injects. Everything visual on this page reads from here.
 *
 * Palette rule: no colour accents, no gradients, no card borders, no boxed
 * panels. Depth comes from tone; the only translucent surface is `glass`, used
 * by the context menu, the dock and the toast.
 */

export const DF = {
  bg: '#1C1C1E',
  sidebar: '#232325',
  field: '#2C2C2E',
  text: '#F2F2F7',
  textDim: '#AEAEB2',
  selected: 'rgba(255,255,255,.13)',
  hover: 'rgba(255,255,255,.08)',
  divider: '#3A3A3C',
  menuHead: '#D1D1D6',
  menuSep: '#6C6C70',
  avatar: '#48484A',
} as const;

export const GLASS_CSS =
  'background:rgba(70,70,74,.55);' +
  'backdrop-filter:blur(28px) saturate(180%);' +
  '-webkit-backdrop-filter:blur(28px) saturate(180%);' +
  'box-shadow:inset 0 1px 1px rgba(255,255,255,.22),inset 0 -1px 1px rgba(255,255,255,.06),0 14px 40px rgba(0,0,0,.45)';

/* ── Motion: cubic-bezier(.3,1.6,.45,1) for transforms, .2s for colour ── */

export type Bezier = [number, number, number, number];
export const SPRING_EASE: Bezier = [0.3, 1.6, 0.45, 1];
export const SPRING = { duration: 0.45, ease: SPRING_EASE } as const;
export const COLOUR = { duration: 0.2 } as const;
export const MENU_OUT = { duration: 0.16, ease: 'easeIn' } as const;

/** Entrance stagger: index × 35ms, capped at 500ms. */
export const entranceDelay = (index: number) => Math.min(index * 35, 500);

/* ── The page's own text size. The design sets titles, toolbar labels, the
      empty message and the toast to 10px on purpose; change it here. ── */
export const UI_TEXT = '12px';

export const FILES_CSS = `
.df-root, .df-root * { box-sizing: border-box; }
.df-root {
  --df-s: cubic-bezier(.3,1.6,.45,1);
  --df-ui: ${UI_TEXT};
  flex: 1 1 auto; min-height: 0; min-width: 0; display: flex; flex-direction: column;
  background: ${DF.bg}; color: ${DF.text};
  font: 14px/1.4 -apple-system, BlinkMacSystemFont, Inter, sans-serif;
  user-select: none; -webkit-user-select: none;
}
.df-main { padding: 0 32px 0; display: flex; flex-direction: column; flex: 1 1 auto; min-height: 0; }

/* buttons: transparent, radius 8, min-height 36; spring hover/press */
.df-b {
  display: inline-flex; align-items: center; justify-content: center; gap: 6px;
  min-height: 36px; padding: 0 10px; border: 0; border-radius: 8px;
  background: transparent; color: inherit; font: inherit; cursor: pointer;
  white-space: nowrap;
  transition: transform .45s var(--df-s), background-color .2s, color .2s;
}
.df-b:hover { background: ${DF.hover}; transform: scale(1.04); }
.df-b:active { transform: scale(.93); }
.df-b:focus-visible { outline: 1px solid ${DF.text}; outline-offset: 1px; }
.df-b[aria-pressed="true"] { background: ${DF.hover}; }
.df-b.df-flat:hover, .df-b.df-flat:active { transform: none; background: transparent; }

/* top bar */
.df-top { display: flex; align-items: center; gap: 4px; margin-bottom: 24px; }
.df-top-spacer { flex: 1 1 auto; }
.df-search {
  flex: 0 1 260px; height: 36px; padding: 0 12px; border: 0; border-radius: 10px;
  background: ${DF.field}; color: ${DF.text}; font: inherit; outline: none;
  transition: background-color .2s;
}
.df-search::placeholder { color: ${DF.textDim}; }
.df-search:focus { background: #303032; }
.df-bell { width: 36px; min-width: 36px; padding: 0; }

/* page header */
.df-head { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.df-back { width: 36px; min-width: 36px; padding: 0; font-size: var(--df-ui); }
.df-title {
  margin: 0; flex: 1 1 auto; min-width: 0; font-size: 15px; font-weight: 600;
  letter-spacing: -.011em;
  white-space: nowrap; overflow: hidden; text-overflow: ellipsis;
}
.df-head .df-b { font-size: var(--df-ui); }
.df-head .df-view { padding: 0 12px; }

/* items */
.df-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(140px, 1fr)); gap: 24px 12px; margin-top: 32px; }
.df-grid[data-list] { grid-template-columns: minmax(0, 1fr); gap: 2px; }
.df-listhead {
  display: grid; grid-template-columns: 36px minmax(0, 1fr) 116px 92px 34px; gap: 10px;
  padding: 0 12px 8px; border-bottom: 1px solid ${DF.divider};
  font-size: 11px; letter-spacing: .01em; color: ${DF.textDim};
}
.df-cell { position: relative; min-width: 0; transition: scale .45s var(--df-s); }
.df-cell[data-menu] { scale: 1.06; }
.df-cellb {
  width: 100%; height: 100%; display: grid; grid-template-columns: minmax(0, 1fr);
  gap: 10px; align-items: center; align-content: start; justify-items: center; text-align: center;
  padding: 16px 8px; border: 0; border-radius: 8px; background: transparent; color: inherit;
  font: inherit; cursor: pointer;
  transition: transform .45s var(--df-s), background-color .2s;
  -webkit-touch-callout: none;
}
.df-cellb[data-list] {
  grid-template-columns: 36px minmax(0, 1fr) 116px 92px 34px;
  align-content: center; justify-items: start; text-align: left; padding: 8px 12px;
}
.df-cellb:hover { background: ${DF.hover}; transform: translateY(-3px); }
.df-cellb[data-list]:hover { transform: none; }
.df-cellb[data-selected] { background: ${DF.selected}; box-shadow: inset 0 0 0 1px rgba(255,255,255,.14); }
.df-cellb[data-selected]:hover { background: ${DF.selected}; }
.df-cellb:focus-visible { outline: 1px solid rgba(255,255,255,.35); outline-offset: 2px; }
.df-glyph { transition: transform .45s var(--df-s); flex: none; filter: drop-shadow(0 3px 6px rgba(0,0,0,.35)); }
.df-cellb:hover .df-glyph { transform: scale(1.06); }
.df-cellb[data-list]:hover .df-glyph { transform: scale(1.06); }
.df-name {
  max-width: 100%; display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical;
  overflow: hidden; overflow-wrap: anywhere; min-width: 0;
}
.df-cellb[data-list] .df-name { -webkit-line-clamp: 1; }
.df-when, .df-size { color: ${DF.textDim}; font-size: 12.5px; font-variant-numeric: tabular-nums; min-width: 0; white-space: nowrap; }
.df-size { text-align: right; }
.df-listhead > :last-child, .df-listhead > :nth-child(4) { text-align: right; }
.df-more {
  position: absolute; right: 4px; top: 4px; width: 32px; min-width: 32px; height: 36px;
  min-height: 36px; padding: 0; opacity: 0; border-radius: 8px;
  transition: opacity .15s, background-color .2s, transform .45s var(--df-s);
}
.df-cell:hover .df-more, .df-more:focus-visible, .df-cell[data-menu] .df-more { opacity: 1; }
@media (hover: none) { .df-more { opacity: 1; } }

/* states */
.df-empty {
  flex: 1 1 auto; display: flex; flex-direction: column; align-items: center;
  justify-content: center; gap: 6px; margin: 0; padding: 24px 0 96px;
  text-align: center; color: ${DF.textDim};
}
.df-empty-art { width: 64px; height: 64px; margin-bottom: 10px; opacity: .55; }
.df-empty-title { margin: 0; font-size: 14px; font-weight: 600; letter-spacing: -.01em; color: ${DF.text}; }
.df-empty-hint { margin: 0; max-width: 36ch; font-size: 12.5px; line-height: 1.5; }
.df-empty-cta {
  margin-top: 14px; height: 34px; padding: 0 16px; border: 0; border-radius: 9px;
  font: inherit; font-size: 12.5px; font-weight: 550; cursor: pointer;
  color: #101012; background: ${DF.text};
  transition: transform .45s var(--df-s), filter .2s, box-shadow .2s;
  box-shadow: 0 6px 18px -10px rgba(0,0,0,.8);
}
.df-empty-cta:hover { filter: brightness(1.05); transform: translateY(-1px); }
.df-empty-cta:active { transform: scale(.97); }
.df-error { display: flex; align-items: center; gap: 10px; margin-top: 32px; color: ${DF.textDim}; font-size: var(--df-ui); }
.df-error button { font-size: var(--df-ui); }
.df-foot { flex: none; height: 96px; }

/* entrance: opacity 0, y 16, scale .9 */
.df-in { animation: df-rise .55s var(--df-s) backwards; animation-delay: var(--df-d, 0ms); }
.df-in-title { animation: df-rise .55s var(--df-s) backwards; }
@keyframes df-rise { from { opacity: 0; transform: translateY(16px) scale(.9); } }
.df-skel { animation: df-pulse 1.4s ease-in-out infinite; background: rgba(255,255,255,.06); border-radius: 8px; }
@keyframes df-pulse { 0%,100% { opacity: .5 } 50% { opacity: .9 } }

/* glass surfaces */
.df-glass { ${GLASS_CSS}; }

/* toast (dock owns transfer feedback; this is the page's own status line) */
.df-toast {
  position: fixed; left: 50%; bottom: 96px; transform: translateX(-50%);
  padding: 8px 16px; border-radius: 20px; font-size: var(--df-ui);
  color: ${DF.text}; pointer-events: none; z-index: 60;
}

/* right-click ripple */
.df-ripple {
  position: fixed; z-index: 91; width: 12px; height: 12px; margin: -6px; border-radius: 50%;
  border: 2px solid #fff; pointer-events: none;
  animation: df-ripple .5s ease-out forwards;
}
@keyframes df-ripple { from { opacity: .9; transform: scale(.4) } to { opacity: 0; transform: scale(4) } }

@media (prefers-reduced-motion: reduce) {
  .df-root, .df-root * { animation: none !important; transition: none !important; }
}
`;

/* Top bar shared by every desktop tab: provider left, search + notifications right. */
export const SHELL_CSS = `
.df-topbar {
  display: flex; align-items: center; gap: 4px; flex-wrap: wrap;
  padding: 20px 32px 0; margin-bottom: 24px; flex: none;
}
.df-topb, .df-topbell {
  min-height: 36px; border: 0; border-radius: 8px; background: transparent;
  color: ${DF.text}; font: 14px/1.4 -apple-system, BlinkMacSystemFont, Inter, sans-serif;
  cursor: pointer; padding: 0 10px;
  transition: transform .45s cubic-bezier(.3,1.6,.45,1), background-color .2s;
}
.df-topb:hover { background: ${DF.hover}; transform: scale(1.04); }
.df-topb:active { transform: scale(.93); }
.df-topbell { width: 36px; min-width: 36px; padding: 0; display: inline-flex; align-items: center; justify-content: center; }
.df-topsearch {
  flex: 0 1 260px; height: 36px; padding: 0 12px; border: 0; border-radius: 10px;
  background: ${DF.field}; color: ${DF.text};
  font: 14px/1.4 -apple-system, BlinkMacSystemFont, Inter, sans-serif; outline: none;
  transition: background-color .2s;
}
.df-topsearch::placeholder { color: ${DF.textDim}; }
.df-topsearch:focus { background: #303032; }
@media (prefers-reduced-motion: reduce) { .df-topb { transition: none; } }
`;
