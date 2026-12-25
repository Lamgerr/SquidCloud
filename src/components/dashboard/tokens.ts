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
  text: '#F5F5F7',
  textDim: '#9A9AA1',
  field: 'rgba(255,255,255,.06)',
  fieldFocus: 'rgba(255,255,255,.10)',
  selected: 'rgba(255,255,255,.16)',
  hover: 'rgba(255,255,255,.055)',
  hairline: 'rgba(255,255,255,.07)',
  divider: 'rgba(255,255,255,.09)',
  menuHead: '#C9C9CF',
  menuSep: 'rgba(255,255,255,.10)',
  avatar: 'rgba(255,255,255,.14)',
} as const;

/* The shell paints one flat, matte surface. No glow, no vignette, no grain:
   depth comes from hairlines and tone steps, and the icons carry the colour. */
export const CANVAS_CSS = `
.sq-canvas {
  position: relative; isolation: isolate;
  background: var(--sa-bg, #090b0a);
}
.sq-canvas > * { position: relative; z-index: 1; }
`;

/* One opaque surface for menus and sheets. Blur over live content is what
   makes an interface look like a render, so the panels are solid instead. */
export const GLASS_CSS =
  'background:#191C1A;' +
  'border:1px solid rgba(255,255,255,.09);' +
  'box-shadow:0 22px 44px rgba(0,0,0,.6)';

/* ── Motion: var(--ease-out) for transforms, .2s for colour ── */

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

/* Shared primitives for every dashboard page: one header, one button, one
   toolbar cluster. FilesPage and TabHeader both render these classes, so a
   tab header and the file browser header cannot drift apart. */
export const UI_CSS = `
/* buttons: bare until touched, then a quiet fill; spring press */
.df-b {
  display: inline-flex; align-items: center; justify-content: center; gap: 5px;
  height: 30px; min-height: 30px; padding: 0 9px; border: 0; border-radius: 8px;
  background: transparent; color: ${DF.textDim}; font: inherit; font-size: 12.5px;
  font-weight: 500; letter-spacing: -.004em; cursor: pointer; white-space: nowrap;
  transition: transform .45s var(--df-s), background-color .2s, color .2s;
}
.df-b:hover { background: ${DF.hover}; color: ${DF.text}; transform: scale(1.03); }
.df-b:active { transform: scale(.95); }
.df-b:focus-visible { outline: 2px solid var(--color-focus); outline-offset: 2px; }
.df-b[aria-pressed="true"] { background: ${DF.hover}; color: ${DF.text}; }
.df-b.df-flat:hover, .df-b.df-flat:active { transform: none; background: transparent; }

/* page header */
/* Breadcrumb: mono, quiet, one line. It is the trail out of a deep folder,
   so it sits above the title and never competes with it. */
.df-crumbs {
  display: flex; align-items: center; flex-wrap: wrap; gap: 1px;
  margin-bottom: 3px; min-width: 0;
  font: 400 10.5px/1.4 var(--font-mono); letter-spacing: -.005em;
}
.df-crumbs button {
  border: 0; background: none; padding: 0 3px; border-radius: 4px; cursor: pointer;
  color: rgba(255,255,255,.38); font: inherit; white-space: nowrap;
  transition: color var(--dur-state) var(--ease-out), background-color var(--dur-state) var(--ease-out);
}
.df-crumbs button:hover { color: rgba(255,255,255,.9); background: rgba(255,255,255,.06); }
.df-crumbs button:focus-visible { outline: 2px solid var(--color-focus); outline-offset: 1px; }
.df-crumbs button[aria-current='page'] { color: rgba(255,255,255,.62); cursor: default; }
.df-crumb-sep { color: rgba(255,255,255,.18); }
.df-head {
  display: flex; align-items: flex-end; justify-content: space-between;
  gap: 14px 18px; flex-wrap: wrap; padding: 2px 0 22px;
}
.df-head-l { display: flex; align-items: center; gap: 10px; min-width: 0; }
.df-head-t { display: flex; flex-direction: column; gap: 3px; min-width: 0; }
.df-sub {
  margin: 0; display: flex; align-items: center; gap: 6px;
  font-size: 11.5px; font-weight: 500; letter-spacing: .005em;
  color: rgba(255,255,255,.38); font-variant-numeric: tabular-nums;
}
.df-sub span { opacity: .45; }
.df-back { width: 30px; min-width: 30px; padding: 0; }

/* toolbar: one hairline cluster instead of loose text buttons */
.df-tools { display: flex; align-items: center; gap: 7px; flex-wrap: wrap; }
.df-tool {
  display: inline-flex; align-items: center; justify-content: center; gap: 6px;
  height: 30px; padding: 0 10px; border-radius: 9px; cursor: pointer;
  border: 1px solid rgba(255,255,255,.075);
  background: rgba(255,255,255,.028);
  color: rgba(255,255,255,.66);
  font: 500 12px/1 var(--font-ui);
  letter-spacing: -.002em; white-space: nowrap;
  transition: background-color .18s, color .18s, border-color .18s, transform .3s var(--df-s);
}
.df-tool:hover { background: rgba(255,255,255,.07); border-color: rgba(255,255,255,.13); color: ${DF.text}; }
.df-tool:active { transform: scale(.96); }
.df-tool:focus-visible { outline: 2px solid var(--color-focus); outline-offset: 2px; }
.df-tool[aria-pressed="true"] {
  background: rgba(255,255,255,.11); border-color: rgba(255,255,255,.18); color: #fff;
}
.df-tool-ico { width: 30px; padding: 0; }
.df-tool-label { padding: 0 10px; }
.df-tool-label svg:first-child { opacity: .6; }
.df-tool-chev { opacity: .42; margin-left: -1px; }
.df-tool:hover .df-tool-chev { opacity: .75; }
.df-seg {
  display: inline-flex; align-items: center; gap: 2px; padding: 2px;
  border-radius: 11px; border: 1px solid rgba(255,255,255,.075); background: rgba(255,255,255,.028);
}
.df-seg .df-tool {
  width: 27px; height: 26px; padding: 0; border: 0; background: transparent; border-radius: 8px;
}
.df-seg .df-tool:hover { background: rgba(255,255,255,.06); }
.df-seg .df-tool[aria-pressed="true"] { background: rgba(255,255,255,.13); color: #fff; }
@media (max-width: 720px) {
  .df-head { align-items: flex-start; }
  .df-tools { width: 100%; }
}
.df-count {
  margin-left: 9px; font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 11px; font-weight: 400; letter-spacing: .02em;
  color: rgba(255,255,255,.34); font-variant-numeric: tabular-nums;
}
.df-title {
  margin: 0; flex: 1 1 auto; min-width: 0; font-size: 18px; font-weight: 600;
  letter-spacing: -.016em; color: rgba(255,255,255,.92);
  white-space: nowrap; overflow: hidden; text-overflow: ellipsis;
}
.df-head .df-b { font-size: var(--df-ui, 12px); }
.df-head .df-view { padding: 0 12px; }

/* The one primary action on a page. Paper fill, ink label — the same treatment
   every other primary control in the product uses. */
.pg-primary {
  background: ${DF.text}; color: #0a0a0a; border: 1px solid transparent;
  border-radius: 9px; padding: 0 12px; font-weight: 600;
  box-shadow: 0 8px 20px -12px rgba(0,0,0,.9);
}
.pg-primary:hover { background: #fff; color: #0a0a0a; transform: none; }
.pg-primary:active { transform: scale(.97); }
.pg-primary:focus-visible { outline: 2px solid var(--color-focus); outline-offset: 2px; }
.pg-primary svg { opacity: .8; }

`;

export const FILES_CSS = `
.df-root, .df-root * { box-sizing: border-box; }
.df-root {
  --df-s: var(--ease-out);
  --df-ui: ${UI_TEXT};
  flex: 1 1 auto; min-height: 0; min-width: 0; display: flex; flex-direction: column;
  background: transparent; color: ${DF.text};
  font: 14px/1.4 var(--font-ui);
  user-select: none; -webkit-user-select: none;
}
/* Facts are mono: anything the eye compares in a column (counts, sizes,
   dates, column heads) uses the mono face with tabular figures. */
.df-sub, .df-count, .df-listhead, .df-cell-meta, .df-cell-size, .df-cell-date {
  font-family: var(--font-mono); font-variant-numeric: tabular-nums;
  letter-spacing: -.01em;
}
/* bottom inset clears the floating dock so the last row is never covered */
.df-main { padding: 0 30px 56px; display: flex; flex-direction: column; flex: 1 1 auto; min-height: 0; max-width: 1560px; }

${UI_CSS}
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

/* items */
.df-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(140px, 1fr)); gap: 24px 12px; margin-top: 32px; padding-bottom: 96px; }
.df-grid[data-list] { grid-template-columns: minmax(0, 1fr); gap: 2px; }
.df-listhead {
  display: grid; grid-template-columns: 36px minmax(0, 1fr) minmax(92px, 132px) 88px 34px; gap: 12px;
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
  grid-template-columns: 36px minmax(0, 1fr) minmax(92px, 132px) 88px 34px;
  gap: 12px;
  align-content: center; justify-items: start; text-align: left; padding: 8px 12px;
}
.df-cellb:hover { background: ${DF.hover}; transform: translateY(-3px); }
.df-cellb[data-list]:hover { transform: none; }
.df-cellb[data-selected] { background: ${DF.selected}; box-shadow: inset 0 0 0 1px rgba(255,255,255,.30); }
.df-cellb[data-selected]:hover { background: ${DF.selected}; }
.df-cellb:focus-visible { outline: 2px solid var(--color-focus); outline-offset: 2px; }
.df-glyph { transition: transform .45s var(--df-s); flex: none; filter: drop-shadow(0 3px 6px rgba(0,0,0,.35)); }
.df-cellb:hover .df-glyph { transform: scale(1.06); }
.df-cellb[data-list]:hover .df-glyph { transform: scale(1.06); }
.df-name {
  max-width: 100%; display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical;
  overflow: hidden; overflow-wrap: anywhere; min-width: 0;
}
.df-cellb[data-list] .df-name { -webkit-line-clamp: 1; }
.df-when, .df-size {
  color: ${DF.textDim}; font-size: 12.5px; font-variant-numeric: tabular-nums;
  min-width: 0; white-space: nowrap; overflow: hidden; text-overflow: ellipsis;
}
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

/* Top bar shared by every desktop tab. It sits at the top of the scroll
   container and rides over the content: at rest it is bare, once the page
   moves under it a blurred, bottom-fading pane appears so nothing snaps. */
export const SHELL_CSS = `
.df-topbar {
  position: sticky; top: 0; z-index: 30;
  display: flex; align-items: center; gap: 6px;
  min-height: 54px; padding: 8px 22px 12px; flex: none;
}
/* Once the page moves, frosted glass fades in under the bar: the blur is
   masked out towards the bottom edge so there is no hard glass line. */
.df-topbar::before {
  content: ''; position: absolute; left: 0; right: 0; top: -1px; bottom: -28px;
  z-index: 0; opacity: 0; pointer-events: none;
  background: rgba(10, 10, 12, 0.72);
  -webkit-backdrop-filter: blur(20px) saturate(1.6);
  backdrop-filter: blur(20px) saturate(1.6);
  -webkit-mask-image: linear-gradient(180deg, #000 0%, #000 58%, rgba(0,0,0,.55) 78%, transparent 100%);
  mask-image: linear-gradient(180deg, #000 0%, #000 58%, rgba(0,0,0,.55) 78%, transparent 100%);
  transition: opacity .28s ease;
}
.df-topbar[data-scrolled='true']::before { opacity: 1; }
.df-topbar > * { position: relative; z-index: 1; }
@media (prefers-reduced-transparency: reduce) {
  .df-topbar::before { background: rgb(10, 10, 12); backdrop-filter: none; -webkit-backdrop-filter: none; }
}

.df-topb, .df-topbell {
  min-height: 34px; border: 0; border-radius: 10px; background: transparent;
  color: ${DF.text}; font: 13px/1.4 var(--font-ui);
  font-weight: 500; letter-spacing: -.006em;
  cursor: pointer; padding: 0 9px;
  transition: transform .45s var(--ease-out), background-color .2s;
}
.df-topb { display: inline-flex; align-items: center; gap: 8px; padding-right: 7px; }
.df-topb:hover, .df-topbell:hover { background: ${DF.hover}; }
.df-topb:active, .df-topbell:active { transform: scale(.96); }
/* the storage mark sits in its own tile so the label reads as a name, not a link */
.df-topb-mark {
  display: inline-flex; align-items: center; justify-content: center;
  width: 22px; height: 22px; border-radius: 6px; flex: none;
  background: rgba(255,255,255,.08); box-shadow: inset 0 0 0 1px rgba(255,255,255,.05);
  color: rgba(255,255,255,.8);
}
.df-topb-name { max-width: 15ch; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.df-topbar-gap { flex: 1 1 auto; }
.df-topb:focus-visible, .df-topbell:focus-visible, .df-topsearch:focus-visible {
  outline: 1px solid rgba(255,255,255,.28); outline-offset: 1px;
}
.df-topb-glyph { opacity: .82; flex: none; }
.df-topb-chev { opacity: .42; flex: none; transition: transform .35s var(--df-s), opacity .2s; }
.df-topb:hover .df-topb-chev { opacity: .72; transform: translateY(1px); }
.df-topbell { width: 34px; min-width: 34px; padding: 0; display: inline-flex; align-items: center; justify-content: center; }

.df-topsearch-wrap { position: relative; display: inline-flex; align-items: center; flex: 0 1 300px; }
.df-topsearch-ico {
  position: absolute; left: 10px; pointer-events: none;
  color: rgba(255,255,255,.42); transition: color .18s;
}
.df-topsearch-wrap:focus-within .df-topsearch-ico { color: rgba(255,255,255,.72); }
.df-topkbd {
  position: absolute; right: 7px; pointer-events: none;
  display: inline-flex; align-items: center; justify-content: center;
  height: 18px; min-width: 27px; padding: 0 5px; border-radius: 5px;
  font-size: 10px; font-weight: 500; letter-spacing: .02em; color: rgba(255,255,255,.44);
  background: rgba(255,255,255,.07); box-shadow: inset 0 0 0 1px rgba(255,255,255,.06);
  transition: opacity .18s, color .18s;
}
.df-topsearch:focus + .df-topkbd, .df-topsearch:not(:placeholder-shown) + .df-topkbd { opacity: 0; }
.df-topsearch {
  flex: 1 1 auto; width: 100%; height: 34px; padding: 0 44px 0 32px; border: 0; border-radius: 10px;
  background: ${DF.field}; color: ${DF.text};
  font: 13px/1.4 var(--font-ui); outline: none;
  transition: background-color .2s, box-shadow .2s;
  box-shadow: inset 0 0 0 1px rgba(255,255,255,.04);
}
.df-topsearch::placeholder { color: ${DF.textDim}; }
.df-topsearch { min-width: 0; }
.df-topsearch:hover { background: rgba(255,255,255,.085); }
.df-topsearch:focus { background: ${DF.fieldFocus}; box-shadow: inset 0 0 0 1px rgba(255,255,255,.10); }
@media (prefers-reduced-motion: reduce) {
  .df-topb, .df-topbell, .df-topb-chev, .df-topbar::before { transition: none; }
}
`;

/* Every non-files tab reads from this one vocabulary: the same page column,
   the same quiet buttons, the same hairline rows. Nothing borrows a shadcn
   card, so the tabs cannot drift from My Files. */
export const PAGES_CSS = `
.sq-page {
  --sq-text: ${DF.text}; --sq-dim: ${DF.textDim};
  width: 100%; max-width: 1560px; padding: 0 30px 48px;
  display: flex; flex-direction: column; min-width: 0;
  font: 13px/1.45 var(--font-ui);
  color: var(--sq-text);
}
.sq-page-body { display: flex; flex-direction: column; gap: 18px; margin-top: 24px; min-width: 0; }
/* Host for a tab that brings its own .sq-page: same width and rhythm, no inset. */
.sq-tab-host {
  width: 100%; max-width: 1560px; min-width: 0;
  display: flex; flex-direction: column;
}

.sq-btn {
  display: inline-flex; align-items: center; justify-content: center; gap: 6px;
  height: var(--control-h); min-height: var(--control-h); padding: 0 10px;
  border: 1px solid transparent; border-radius: var(--radius-control); background: transparent;
  color: var(--sq-dim); font: 500 12.5px/1 inherit; letter-spacing: -.004em;
  cursor: pointer; white-space: nowrap;
  transition: background-color .18s, color .18s, transform .4s var(--ease-out);
}
.sq-btn:hover { background: rgba(255,255,255,.06); color: var(--sq-text); }
.sq-btn:active { transform: scale(.97); }
.sq-btn:focus-visible { outline: 2px solid var(--color-focus); outline-offset: 2px; }
.sq-btn[data-variant='solid'] { background: ${DF.text}; color: #0a0a0a; font-weight: 600; }
.sq-btn[data-variant='solid']:hover { background: #ffffff; color: #0a0a0a; }
.sq-btn[data-variant='chip'] {
  border-color: rgba(255,255,255,.075); background: rgba(255,255,255,.028);
  color: rgba(255,255,255,.66); font-weight: 500;
}
.sq-btn[data-variant='chip']:hover {
  border-color: rgba(255,255,255,.13); background: rgba(255,255,255,.07); color: var(--sq-text);
}
.sq-btn[data-variant='danger'] {
  border-color: rgba(229,121,111,.18); background: rgba(229,121,111,.06);
  color: rgba(229,121,111,.9);
}
.sq-btn[data-variant='danger']:hover { background: rgba(229,121,111,.12); color: #ff9d93; }
.sq-btn:disabled, .sq-btn[aria-disabled='true'] { opacity: .45; pointer-events: none; }

.sq-tabs { display: inline-flex; align-items: center; gap: 2px; padding: 3px; border-radius: 9px; background: rgba(255,255,255,.045); align-self: flex-start; }
.sq-tabs > button {
  height: 26px; padding: 0 10px; border: 0; border-radius: 7px; background: transparent;
  color: var(--sq-dim); font: 500 12px/1 inherit; cursor: pointer;
  transition: background-color .18s, color .18s;
}
.sq-tabs > button:hover { color: var(--sq-text); }
.sq-tabs > button[data-active='true'],
.sq-tabs > button[data-state='active'] { background: rgba(255,255,255,.10); color: var(--sq-text); }

.sq-rows { border-top: 1px solid ${DF.hairline}; }
.sq-row {
  display: flex; align-items: center; gap: 14px;
  width: 100%; text-align: left;
  padding: 11px 12px; border: 0; border-bottom: 1px solid ${DF.hairline}; border-radius: 8px;
  background: none; color: inherit; font: inherit; cursor: pointer;
  transition: background-color .18s;
}
.sq-row:hover { background: rgba(255,255,255,.035); }
.sq-row-main { min-width: 0; flex: 1 1 auto; }
.sq-row-title { font-size: 13.5px; font-weight: 500; letter-spacing: -.01em; color: var(--sq-text); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.sq-row-meta {
  margin-top: 3px; display: flex; align-items: center; gap: 8px;
  font: 400 11px/1.4 var(--font-mono); font-variant-numeric: tabular-nums;
  letter-spacing: -.01em; color: var(--sq-dim); min-width: 0;
}
.sq-row-meta > span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.sq-row-actions { display: flex; align-items: center; gap: 2px; flex: none; }
.sq-dot { width: 3px; height: 3px; border-radius: 50%; background: currentColor; opacity: .45; flex: none; }

.sq-chip {
  display: inline-flex; align-items: center; height: 20px; padding: 0 7px; border-radius: 6px;
  background: rgba(255,255,255,.07); color: var(--sq-dim);
  font-size: 10.5px; font-weight: 500; letter-spacing: .06em; text-transform: uppercase;
}
.sq-input {
  height: 32px; padding: 0 10px; border: 1px solid rgba(255,255,255,.08); border-radius: 8px;
  background: rgba(255,255,255,.04); color: var(--sq-text); font: inherit; font-size: 12.5px;
  outline: none; transition: border-color .18s, background-color .18s;
}
.sq-input::placeholder { color: rgba(255,255,255,.30); }
.sq-input:focus { border-color: rgba(255,255,255,.22); background: rgba(255,255,255,.06); }

.sq-card { border: 1px solid ${DF.hairline}; border-radius: 10px; padding: 16px 18px; min-width: 0; }
.sq-card-head { display: flex; align-items: center; gap: 8px; font-size: 12.5px; font-weight: 500; color: var(--sq-text); }
.sq-stat-label {
  font: 500 var(--text-label)/1.2 var(--font-mono);
  letter-spacing: var(--tracking-label); text-transform: uppercase; color: var(--sq-dim);
}
.sq-stat-value {
  margin-top: 6px; font-size: 22px; font-weight: 600; letter-spacing: -.022em;
  color: var(--sq-text); font-variant-numeric: tabular-nums; white-space: nowrap;
}

.sq-empty { display: flex; flex-direction: column; align-items: center; gap: 6px; padding: 56px 0; text-align: center; color: var(--sq-dim); }
.sq-empty-title { font-size: 13.5px; font-weight: 600; letter-spacing: -.01em; color: var(--sq-text); }
.sq-empty-hint { max-width: 40ch; font-size: 12.5px; line-height: 1.5; }

.sq-grid-cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(210px, 1fr)); gap: 12px; }

/* Legacy Tailwind fills and accents that survive inside a tab collapse into the
   single surface language, so no page can grow a second card style. */
.sq-page .bg-card\/50, .sq-page .bg-card\/80, .sq-page .bg-card { background-color: transparent; }
.sq-page .border-border, .sq-page .border-border\/60, .sq-page .border-border\/70 { border-color: rgba(255,255,255,.07); }
.sq-page .bg-primary\/10, .sq-page .bg-primary\/15 { background-color: rgba(255,255,255,.05); }
.sq-page .border-primary\/20 { border-color: rgba(255,255,255,.09); }
.sq-page .text-primary { color: rgba(255,255,255,.72); }
.sq-page .hover\:bg-card\/50:hover { background-color: rgba(255,255,255,.035); }

@media (max-width: 900px) {
  .sq-page { padding: 0 16px 40px; }
}
`;
