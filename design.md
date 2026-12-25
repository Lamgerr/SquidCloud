# Design — SquidCloud

A locked design system for this app. Every page reads this file before emitting
code. Do not regenerate per page — extend or amend this file when the system
needs to grow.

## Genre

modern-minimal, played as an **instrument panel**: graphite paper, ink type,
hairlines instead of shadows, one paper-white accent, mono for anything the user
might compare or count.

The memorable signature: **sans for intent, mono for fact.** Every action and
sentence the product says to the user is Geist Sans, sentence case. Every number,
path, size, date, count, key and shortcut is Geist Mono, tabular. Nothing else
distinguishes pages — only content does.

## Macrostructure family

- App pages (dashboard tabs): **Toolbar Page** — one header row (title + count +
  primary action), optional filter rail, then a dense list or panel grid. No
  hero, no cards-in-cards, no section numbering.
- Content pages (settings, docs-like, forms): **Long Document** — a narrow
  reading column (max 720px) with grouped rows, each group headed by an 11px
  mono label. Groups, never accordions.
- Marketing pages: **Marquee Hero** (already shipped, monochrome).

Pages inside a family share the shape and vary only in which archetype fills the
body: list, panel grid, split (list + detail), or form.

## Theme

Dark only. Hue is reserved for status; everything else is a neutral ramp.

- `--color-paper`    `oklch(3.9% 0 0)`     (#0a0a0a) page
- `--color-paper-2`  `oklch(6.7% 0 0)`     (#111111) panel
- `--color-paper-3`  `oklch(9% 0 0)`       (#171717) raised / hover
- `--color-ink`      `oklch(96.5% 0 0)`    (#f5f5f7) primary text, primary CTA fill
- `--color-ink-2`    `oklch(72% 0 0)`      (#b4b4b8) secondary text
- `--color-ink-3`    `oklch(56% 0 0)`      (#8d8d92) metadata
- `--color-rule`     `oklch(14% 0 0)`      (#242424) hairline
- `--color-accent`   `oklch(96.5% 0 0)`    paper. Primary buttons, active pill.
- `--color-focus`    `oklch(76% 0 0)`      focus ring, 2px, never animated
- `--color-danger`   `oklch(63% 0.13 25)`  destructive text + chip only
- `--color-ok`       `oklch(70% 0.02 150)` desaturated; used once per view at most

Accent budget: the paper accent may cover at most one control and one active row
per viewport. Status hue may appear only on a chip or a delta, never as a fill.

## Typography

- Display / UI: **Geist Sans**, weights 400 / 500 / 600. Never 700.
- Body: Geist Sans 400 at 13px, line-height 1.5.
- Mono: **Geist Mono** 400 / 500 — all metadata, numbers, paths, shortcuts.
- Display tracking: `-0.011em` at ≥20px, `0` below.
- Numerals: `font-variant-numeric: tabular-nums` everywhere numbers align in a
  column (tables, stats, sizes, dates).

Scale — one ramp, no in-between sizes:

| token | size | weight | use |
| --- | --- | --- | --- |
| `--text-page` | 18px | 600 | page title (one per page) |
| `--text-section` | 13px | 500 | panel / group heading |
| `--text-body` | 13px | 400 | row titles, prose |
| `--text-ui` | 12.5px | 500 | buttons, tabs, controls |
| `--text-meta` | 11px | 400 mono | counts, dates, sizes, hints |
| `--text-label` | 10.5px | 500 mono, `.08em` | uppercase group labels |

Rules: no heading below 13px; no body copy below 12px; no all-caps sans; no
italic anywhere in UI; no font-size set by viewport width.

## Spacing

4-point scale, named. Values live in `tokens.css`; code uses the token, never the
number.

`3xs 2 · 2xs 4 · xs 6 · sm 8 · md 12 · lg 16 · xl 24 · 2xl 32 · 3xl 48`

- Page gutter: 30px desktop, 16px mobile. Identical on every tab.
- Row height: 44px (list), 56px (list with subtitle). One value per list.
- Panel padding: 16px. Panel radius: 10px. Control radius: 9px. Pill: 999px.
- Vertical rhythm between blocks: 16px; inside a block: 8px.

## Motion

- Easings: `--ease-out: cubic-bezier(0.16, 1, 0.3, 1)`, `--ease-in-out:
  cubic-bezier(0.65, 0, 0.35, 1)`.
- Durations: 120ms (state), 180ms (enter), 260ms (overlay).
- Reveal: opacity only. No slide-in on page load, no stagger.
- Press: `transform: scale(.98)`, 120ms. No bounce, no overshoot.
- Reduced motion: opacity only, ≤ 150ms, springs collapse to duration 0.

## Microinteractions stance

- Silent success. A toast is for failures and irreversible actions only.
- Optimistic update + Undo instead of confirm dialogs; confirm only for
  permanent deletion.
- Hover reveals row actions; focus reveals the same set (keyboard parity).
- Tooltip delay 800ms on hover, 0ms on focus.
- Toasts sit below the top bar, never over the search field.

## CTA voice

- Primary: paper fill, ink label, 9px radius, 30px tall, 12.5px/600, one per page.
  Label is a verb phrase: "New pipeline", "Upload".
- Secondary: hairline border on transparent, 12.5px/500, ink-2 label.
- Tertiary: bare text, ink-3 → ink on hover, no border.
- Destructive: danger chip, same geometry as secondary.
- Never: gradient fills, glow, icon-only primary actions without a label.

## Per-page allowances

- App pages MUST NOT use enrichment, illustration, or decorative gradients.
  Function carries the page.
- Content pages: typography only.
- Marketing pages MAY use Tier-A CSS art. The index page is monochrome: no hue,
  one paper accent.

## What pages MUST share

- The wordmark and the 1.5px logotype mark.
- The header row: title (18/600) · count (mono 11) · subtitle (12.5/ink-3) ·
  primary action at the far right. Same 30px gutter, same baseline.
- The control language: chip height 30, radius 9, 12.5px/500.
- The row rhythm: 44px rows, hairline separators, hover = paper-3.
- The empty state: 24px icon in a hairline square, 13px/500 title, 12.5px hint,
  at most one action.
- Focus ring: 2px `--color-focus`, offset 2px, never animated.

## What pages MAY differ on

- Body archetype: list / panel grid / split / form.
- Whether the header carries a secondary action cluster or only the primary.
- Density (comfortable 44px vs compact 36px rows) — but a single list never mixes.

## Exports

### tokens.css

See `tokens.css` at the project root. `src/index.css` imports it above
`@tailwind` so every layer inherits the same names.

### shadcn/ui CSS variables

The `.dark` block in `src/index.css` mirrors this theme in HSL triplets
(`--background`, `--foreground`, `--primary`, `--border`, `--ring`). Keep the two
in sync: change `tokens.css` first, then mirror.
