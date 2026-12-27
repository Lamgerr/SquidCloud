# Frontend

The interface is monochrome on purpose. Graphite paper, ink type, hairlines instead of shadows, one paper-white accent. The rule that keeps fifteen screens coherent is one sentence:

**Sans for intent, mono for fact.**

Sentences, labels and buttons are Geist Sans in sentence case. Anything a person might compare or count — sizes, dates, counts, paths, shortcuts, keys — is Geist Mono with tabular figures.

## Where the rules live

| File | Authority over |
|---|---|
| `src/styles/tokens.css` | Fonts, easing, radii, the focus ring. The single source; components read the variables |
| `docs/UI-UX-STANDARD.md` | Layout, hierarchy, density, how a surface is composed |
| `design.md` | The design language itself, and why it looks like this |
| `docs/agents/UI-UX-AGENT-GUIDE.md` | Reading order and change protocol, written for humans and agents alike |
| `docs/ACCOUNT-SETTINGS-SYSTEM.md` | The reference implementation for a dense, multi-section surface |
| `.claude/rules/*.md` | Component, token, typography, accessibility and review rules |

A literal font stack or a hard-coded `cubic-bezier` in a component means that surface has drifted from the token file. Fix the component, not the token.

## How to build a screen

1. **Check the standard before the canvas.** The page probably belongs to a family already: index, detail, settings, editor, dashboard tab. Compose the family's shape rather than inventing a layout.
2. **Compose primitives, do not fork them.** Pods (a framed group), rows (label, description, control), badges, metric tiles, switches. `AccountSettings` is the worked example, and its CSS is scoped to `html.sq-app-root .tv-root` so nothing leaks.
3. **Embed third-party cards deliberately.** A component that ships its own frame goes inside a wrapper that neutralises the frame, not inside a copy of the component. The vault cards take the pod glass by class; the rest go through `.tv-embed`.
4. **Answer "what now?" in place.** An empty state offers its primary action inline instead of pointing at a button in a far corner.
5. **Check the states the standard lists**: empty, loading, error, single item, many items, long text, narrow viewport. A screen that only looks right with tidy demo copy is unfinished.

## Layout and CSS

- Page-level CSS is scoped under `html.sq-app-root` so it cannot reach the public share pages or the print styles.
- Prefer layout in CSS over inline styles; keep component CSS near the component, not in a global sheet, unless it is shared by a family.
- Radii come from tokens (`--sa-*`, `--tv-*` in the settings surface). Pills for buttons and switches, 12–16px for cards.
- No gradients, no glow, no coloured emphasis in the default language. Accent colour is earned by state: destructive, success, warning. When a legacy card brings Tailwind tints, neutralise them in the wrapper rather than editing the component.

## Motion

Easing comes from tokens. Motion exists to explain a change of state, not to decorate: a panel opening, a row appearing, a drawer sliding. If you cannot say what a transition explains, remove it. `?still` in the harness kills motion so screenshots stay comparable; the reduced-motion paths must also work for real users.

## Accessibility

- Every interactive element is reachable and operable by keyboard, with a visible focus ring from the token file.
- Target size and contrast are checked by scripts, but the scripts are not the standard: they are a floor.
- Dialogs trap focus, restore it on close, and close on `Escape`.
- Icon-only buttons carry an `aria-label`.

## Verifying a UI change

Render it, do not imagine it. The harness mounts any route with a fake session:

```bash
npx vite --config vite.harness.config.mts
# http://localhost:12002/harness.html?route=/settings/account&still#section=security
```

Then screenshot it at more than one width, and check the content edges:

```bash
chromium --headless=new --disable-gpu --window-size=1440,1200 \
  --screenshot=/tmp/wide.png "http://localhost:12002/harness.html?route=/settings/account&still"
chromium --headless=new --disable-gpu --window-size=390,900 \
  --screenshot=/tmp/narrow.png "http://localhost:12002/harness.html?route=/settings/account&still"
```

The render gates in `scripts/` cover the failures a happy-path screenshot hides. They need Playwright and an HTML file or directory:

| Gate | Catches |
|---|---|
| `node scripts/verify_overflow.mjs <html\|dir>` | text clipped behind `overflow:hidden`, controls overlapping |
| `node scripts/verify_responsive.mjs <html\|dir>` | the page scrolling sideways |
| `node scripts/verify_keyboard.mjs`, `verify_focustrap.mjs` | unreachable controls, focus escaping a dialog |
| `node scripts/verify_target_size.mjs` | tap targets below the minimum |
| `python3 scripts/validate_contrast.py`, `scripts/contrast.py` | unreadable text pairs |
| `node scripts/verify_states.mjs`, `verify_interactive.mjs` | missing hover/focus/disabled/loading states |
| `node scripts/verify_reduced_motion.mjs`, `verify_rtl.mjs` | motion and mirrored layouts |

## Changing help content

Help pages are typed markdown in `src/pages/docs/`. The renderer is `src/components/EnhancedMarkdownPreview.tsx` — a small line-based converter, not a full CommonMark implementation. It handles headings, lists (including wrapped items), quotes, tables, fenced code and inline code; anything fancier will not render. When you rename or move a screen, update its help article in the same pull request: a help page that describes a section which no longer exists is worse than no help page.
