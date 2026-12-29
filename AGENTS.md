# Agent notes

## Developer docs

`docs/developers/` is the contributor entry point: SETUP (env, harness, checks), CODEBASE-MAP
(routes, where code goes), FRONTEND (tokens, primitives, render gates), BACKEND (RLS,
migrations, edge functions), ENCRYPTION (key layers and the CI gate), TESTING, RELEASE
(push to `fresh-main` deploys production via `.github/workflows/vercel-deploy.yml`). Keep it
true when the thing it describes moves.

## Build

- `npm install` then `npm run build` (vite; bumps `package.json`, `public/version.json`,
  `public/service-worker.js` via `scripts/update-version.js`).
- `tsc` is not part of the build and the repo has ~435 pre-existing type errors; do not
  treat a red `tsc` run as a regression. Compare against the errors in the files you touched.
- `npm run lint` reports many pre-existing `@typescript-eslint/no-explicit-any` errors.

## Deploying to production

Vercel project `cloudbliss-storage` (`prj_blLkYgijQ2IK1UwesNnzDAcvXocK`,
team `team_aHowIY2wXendVJjpYVwXqphN`, prod alias `squidcloud.vercel.app`).

- `.vercel/project.json` has `link: null`, so **pushing to `fresh-main` does not trigger a
  build**. Older deployments carry GitHub metadata from before the link was lost.
- An app/OAuth token (`vcp_…`) authenticates against the REST API but has no user, so
  `vercel whoami` / `vercel deploy` fail with `User not found`. With an interactive
  `vercel login` in the sandbox, `npx vercel deploy --prod --yes` works and also aliases
  `squidcloud.vercel.app`. The build bumps the patch version itself (a local bump ships one
  version lower than what `/version.json` reports).
- The sandbox starts with **no** Vercel credentials: `npx vercel login` prints a device URL
  and code, waits for the owner to approve it in a browser, then writes
  `~/.local/share/com.vercel.cli/auth.json`. Run it in the background and tail the log —
  do not assume `whoami` succeeds first. `npx vercel --prod --yes` then uploads the working
  tree (uncommitted edits included) and takes about 3 minutes.
- Working deploy path — create a deployment from git via REST after pushing:

  ```bash
  curl -s -X POST "https://api.vercel.com/v13/deployments?teamId=team_aHowIY2wXendVJjpYVwXqphN" \
    -H "Authorization: Bearer $VERCEL_TOKEN" -H "Content-Type: application/json" \
    -d '{"name":"cloudbliss-storage","project":"prj_blLkYgijQ2IK1UwesNnzDAcvXocK",
         "target":"production",
         "gitSource":{"type":"github","org":"Lamgerr","repo":"SquidCloud",
                      "ref":"fresh-main","sha":"<pushed sha>"}}'
  ```

  Then poll `GET /v13/deployments/<id>?teamId=…` until `readyState` is `READY` and
  `readySubstate` is `PROMOTED`, and confirm `/version.json` on the alias.

## Landing page (`src/pages/Index.tsx`)

- The pixel bonsai is authored, not random: `TRUNK` / `LIMBS` / `PADS` constants place
  every limb and foliage pad in the 720x460 design space, and `buildBonsai(seed)` renders
  them as `<rect>`s. The seed only varies grain and pad jitter, so the silhouette is stable
  across the hero, whyrag, and footer placements. Pads are filled on a 7px grid; a random
  scatter reads as confetti at any scale.
- The hero is a two-column grid (copy | tree), not an art block stacked above the headline.
- `.rv` reveals fire from an IntersectionObserver, so anything below the fold stays at
  opacity 0 until scrolled — screenshots must walk the page first.
- `docs/screenshots/` holds the review shots; `.agent_tmp/landing-shots.py` regenerates
  them from the local dev server, `.agent_tmp/prod-check.py` verifies production.
- Pricing is three cards (Free, Supporter, Supporter+); the Enterprise card was removed.

## Verifying a deploy

Chunk hashes differ from local builds. Find the live chunk name in the entry bundle, e.g.
`curl -s https://squidcloud.vercel.app/assets/index-<hash>.js | grep -oE 'Dashboard-[A-Za-z0-9_-]+\.js'`,
then fetch it from `/assets/` and grep for expected strings.

## My Files UI notes

- `html.sq-app-root` carries `zoom: var(--sq-scale)` (1.08 from 1600px). Anything positioned
  with `position: fixed` from pointer coordinates must divide by that zoom
  (`getComputedStyle(document.documentElement).zoom`) or it drifts further from the pointer
  the further down the page it is opened — see `ItemContextMenu`.
- Icons are the real Pebble assets (GPL-3.0, attribution in `public/icons/pebble/README.md`):
  `folder-<colour>.svg` for folders and `files/<kind>.svg` for every `FileKind`.
  `src/components/dashboard/file-icons.tsx` only maps kind → file; nothing is drawn in code.
  The palette picker writes `sq.ui.fileIcons` in localStorage.
- `downloadV4Preview(fileId, userId, maxChunks, options)` — argument order matters; a caller
  that passes `(id, 3, userId)` makes `maxChunks` a UUID, the loop never runs and every v4
  file fails with "No complete v4 chunk available for preview".
- The files pane is a flex column: `main.flex-1.overflow-y-auto` → `flex min-h-full` wrapper →
  `.df-root` (`flex: 1 1 auto`). Keep all three or the page collapses to its content height.

## Vault prompts: create before unlock (Dec 2026)

- `squidcloud:vault-unlock-required` (fired by `requireVaultUnlocked`) is answered in
  `Dashboard.tsx` after `getVaultMeta()`: an account with no verifier in `master_keys`
  or `user_encryption_settings` gets `VaultSetupDialog` (choose a master password), not
  `VaultUnlockDialog`. Asking a new user to unlock a vault they never created leaves them
  with no password that verifies.
- `createVault()` (`src/lib/vault-setup.ts`) writes the wrapped master key, unwraps it into
  `setV4Master()` and opens `zk-vault-session`, so the queued upload resumes without a
  second prompt. Both session stores must be set or `assertClientKeyAvailable` still throws.
- The `vu-*` dialog styles live in `src/components/vault-dialog-css.ts`; both dialogs share
  them, so a style change lands in one place.

## Dashboard design rebuild (Dec 2026)

- Shell lives in `src/pages/Dashboard.tsx`: `.sq-shell.sq-canvas` (canvas background from
  `CANVAS_CSS`) → sidebar → content column → `main[data-scroll-container]` → sticky
  `.df-topbar` → tab body. The canvas must stay on the shell, not on the tab wrappers, or
  the gradient restarts per panel.
- `TabHeader` (`src/components/dashboard/TabHeader.tsx`) is the only page-title block:
  `lg-title` + optional `count` + `lg-caption`, one primary action. Use it for new tabs.
- My Files content is capped at `max-width: 1560px` (`.df-main`) so 1920+ windows do not
  turn into a 12-column wall of icons.
- Visual checks were done with a throwaway harness (`src/dev-harness.tsx` +
  `vite.harness.config.mts` + `harness.html`) that renders the shell with fake files and
  accepts `?still ?list ?empty ?collapse ?sel=id1,id2 ?scrolled ?debug`. It is deleted
  before committing — recreate it from git history if a visual regression needs a rerun.
- Deploy used the REST git-source path with the CLI token from
  `~/.local/share/com.vercel.cli/auth.json`; poll `readyState` until `READY`/`PROMOTED`,
  then confirm `/version.json` on the alias.

## Dashboard visual vocabulary (2026-12)

One surface language now covers every sidebar tab, not just My Files:

- `src/components/dashboard/tokens.ts` owns it. `PAGES_CSS` holds `.sq-page`,
  `.sq-page-body`, `.sq-card`, `.sq-card-head`, `.sq-stat-label`,
  `.sq-stat-value`, `.sq-rows`, `.sq-row`, `.sq-row-title`, `.sq-row-meta`,
  `.sq-dot`, `.sq-chip`, `.sq-btn` (variants `solid` / `danger`), `.sq-tabs`,
  `.sq-empty`, `.sq-input`.
- `TabHeader` (title / subtitle / count / `actions` / one primary) is the only
  page header. Do not add per-tab headers.
- Panels are opaque (`#191C1A`), never blurred glass. Menus, the dock and the
  context menu follow the same rule: live content must not read through.
- Never put `bg-white/*` or `bg-card*` Tailwind utilities inside a dashboard
  tab. `src/styles/all-pages-clean.css` matches those substrings globally with
  `!important`, which paints the element permanently (that is what flattened
  row hover states). Use the `.sq-*` classes or `rgba()` in a class rule.
- `.sq-row` is used on both `<div>` and `<button>`; it sets
  `width: 100% / text-align: left`, so a button row does not shrink-wrap.
- The floating dock and `ItemContextMenu` are opaque surfaces with a hairline
  border; `GLASS_CSS` is now a solid panel, not a blur.
- List rows show compact relative times (`4d ago`) via local helpers in
  `FilesPage.tsx` and `FileItem.tsx`; the `Added` column is only 132px wide.

## Layout gotchas (learned the hard way)
- `html.sq-app-root` is zoomed by `--sq-scale` (1.0–1.18). Anything sized with
  `vh`/`vw` inside a fixed overlay must divide by it
  (`max-height: calc(100vh / var(--sq-scale, 1) - 20px)`), otherwise the panel
  grows past the window on short viewports.
- The sidebar rail creates a stacking context, so an absolutely positioned
  sheet inside it paints *under* the files pane. Render floating panels with
  `createPortal(..., document.body)` and position them `fixed`.
- `DialogContent` ships `sm:max-w-sm` (384px). Passing `max-w-2xl` does not win
  the cascade — use `!max-w-2xl`, or wide dialogs collapse to 420px and their
  grid cells wrap mid-word.
- `.sa-code.inline code` needs `flex: 1 1 auto; min-width: 0` for long URLs,
  otherwise `CopyLine` overflows its panel on the Developer API page.
- Full-screen overlays are the same trap in `dvh`: `.pv-root` (preview modal)
  is `calc(100dvh / var(--sq-scale, 1))`, not `100dvh`, or its bottom edge
  hangs below the window.
- `src/components/ui/input.tsx` must stay a `React.forwardRef`: `CbCode` calls
  `searchInputRef.current.focus()`, and React 18 drops `ref` on plain function
  components (console warning, focus silently lost).
- `shellScrolled` (the frosted top bar) is driven by `onScroll` on the `<main>`
  scroller, not a `useEffect` bound once to `mainScrollRef`: the desktop layout
  mounts after the first commit, so the ref was null and the listener never
  attached — the bar stayed flat no matter how far the page scrolled.
- A duplicate name in an `@/lib/icon-map` import list (`Search` imported twice)
  is a **parse** error: the whole lazy route dies with "Identifier already
  declared" and the user sees the ErrorBoundary. Grep the file before adding to
  an existing import block.
- `@/lib/icon-map.tsx` is a hand-maintained allowlist, not a lucide re-export.
  Importing a name it does not export type-checks (the project is loose) and
  evaluates to `undefined` at runtime — React throws "Element type is invalid"
  and the route shows "SOMETHING BROKE". Add `export const X = P.PhosphorName
  as Icon;` first (`ArrowUpDown = P.ArrowsDownUp`).
- `tsc --noEmit -p tsconfig.json` checks **nothing**: that file is `files: []`
  with project references. Use `-p tsconfig.app.json`. It reports ~100
  pre-existing errors, so it is a reference, not a gate; filter by the files
  you touched.
- Tailwind **margin** utilities (`mx-auto`, `mt-12`, `ml-auto`) are dead on the
  marketing pages — a global `* { margin: 0 }` reset is unlayered and outranks
  the utilities layer. Centre or space with a scoped class
  (`.sqf-wrap { margin-inline: auto }`) instead. `gap`/`padding` utilities are
  fine.
- Prefix scoped class names (`np-`, `em-`, `sqf-`). A bare `.ring` in a
  `<style>` block picks up Tailwind's own `.ring` shadow and renders a blue
  halo around the element.
- `get_entity_notes` can resolve to a non-array; `notes.map` then white-screens
  the dashboard. Guard with `Array.isArray(data) ? data : []` before storing RPC
  payloads in state.

## Design system

- `src/styles/tokens.css` is the single source for type, motion, radii and the
  focus ring. Component CSS must read `var(--font-ui)` / `var(--font-mono)` /
  `var(--ease-out)` / `var(--color-focus)`; a literal `-apple-system` stack or a
  `cubic-bezier` in a component means that surface has drifted.
- Counts, sizes, dates and column heads use `var(--font-mono)` with
  `tabular-nums`; prose and controls stay on `var(--font-ui)`.
- One primary CTA per view. The page header owns it; an empty state repeats it
  inline only when the header action is off-screen or the empty state is the
  whole view.

## Deploying

- Production (`squidcloud.vercel.app`, project `cloudbliss-storage`) is **not**
  connected to this GitHub repo: a push to `fresh-main` creates no Vercel
  deployment and no commit status. Prod therefore lags the branch by however
  long it has been since the last manual deploy.
- Ship with the CLI and a token: `vercel --prod --token "$VERCEL_TOKEN"
  --yes` from the repo root (`.vercel/project.json` already pins the project).
  Without a token the only honest state is "pushed, not deployed".
- Verify a deploy by diffing the served bundle name against `dist/assets`:
  `curl -s https://squidcloud.vercel.app | grep -o 'assets/index-[^"]*\.js'`.

## Surfaces

- `src/components/premium/premium-ui.tsx` is the auth/onboarding vocabulary:
  `--p-*` neutral palette, 46px fields, 42/48px buttons, 18px panels, hairline
  rims. `PREMIUM_SURFACE` in `premium-surface.css.ts` retunes the dashboard
  primitives (`sa-`, `tv-`, `ob-`, `dc-`) to the same finish, scoped by page
  root (`.tv-root`, `.ob-root`, `.co-root`, `.dc-art`). Add the root wrapper
  when a page needs it; do not fork the palette per page.
- `/pricing` deliberately does **not** use that layer. It imports
  `LANDING_CSS`, `PixelMark`, `PixelTree`, `PRICES`, `PER`, `BILLING` from
  `src/pages/Index.tsx` and renders the landing `<div className="jp">` shell so
  the two pages cannot drift.
- The app theme overrides Tailwind's `bg-white` (it computes to `#171717`), so
  white tiles need an inline background — see `SquidLogo` mono.

## Payments

- Crypto checkout runs on PayGate.to, non-custodial. `paygate-proxy` (JWT
  required) lists coins from `/crypto/info.php` filtered to chains that have a
  payout wallet, and mints a per-order receiving address with
  `/crypto/{ticker}/wallet.php?address=&callback=&pending=1`. `paygate-webhook`
  receives the GET callback (`order`, `t`, `coin`, `value_coin`, `txid_in`,
  `pending`), verifies the HMAC in `t`, and credits the plan idempotently.
- The order reference is `plan_billing_userId_timestamp`; both functions parse
  it with the same rules, so never change its shape without changing both.
- Tickers follow the reference in `paygate-crypto-payment-api-llm.md`: API paths
  take the slash form for tokens (`crypto/bep20/usdt/wallet.php`,
  `crypto/bep20/usdt/convert.php`), while only the callback's `coin` parameter
  arrives underscored (`bep20_usdt`). Coin ids are therefore `network/ticker`
  and both separators are accepted when parsing (`splitCoinId`).
- EVM chains (eth, erc20, bep20, polygon, arbitrum, avax-c, base, optimism,
  linea, monad, bera, arc, robinhood) fall back to `PAYGATE_WALLET_EVM`. A
  chain-specific secret wins over that fallback, and `WALLET_ALIASES` maps the
  natural names onto it — `PAYGATE_WALLET_BNB_SMART_CHAIN` (or `..._BSC`,
  `..._BEP20`, `..._BNB`) funds bep20, `..._BITCOINCASH` funds bch,
  `..._TRC20` funds trc20/trx, `..._SOLANA` funds sol.
- Secrets live in Supabase function secrets: `PAYGATE_API_ENDPOINT`,
  `PAYGATE_CALLBACK_SECRET`, and one `PAYGATE_WALLET_*` per network. Wallet
  values may also be rotated in `system_config` under the same keys, which
  override the env secret.
- `PAYGATE_API_ENDPOINT` must be the shop's own dedicated host
  (`https://api-<label>-<hex>.paygate.to`); the shared `api.paygate.to` answers
  403 to everything. The Supabase secrets API returns only a hash per secret,
  so read the real value from the function, not from the dashboard API.
- Per-coin minting is partly broken upstream as of 2026-12: only `bch` and `xrp`
  return an address from `/crypto/{ticker}/wallet.php`; `btc`, `eth`, `erc20/*`,
  `bep20/*`, `trc20/*`, `sol`, `ltc`, `doge`, `ton` and `zec` answer
  `400 Bad request method!` with any address (including PayGate's own doc
  example), any callback, GET/POST/PUT, and with or without `domain`. That is
  PayGate-side, not our code.
- Because of that the checkout has a working path regardless: `action: "hosted"`
  on `paygate-proxy` posts `multi-hosted-wallet.php` (one wallet per network
  family, `fiat_amount`/`fiat_currency`, our signed callback, `domain`) and
  returns `https://{api}/crypto/hosted.php?payment_token=…&add_fees=1&domain=…`,
  a PayGate page where the customer picks the coin. `CheckoutPage` falls back to
  it whenever `address` fails, and offers it as a secondary button.
- PayGate's white-label worker (`paygate-to/white-label-api`) rewrites
  `wallet.php` → `affiliate.php` and appends `affiliate=…&domain=…`; that is
  where the `domain` parameter on API calls comes from.
- `paygate-crypto-payment-api-llm.md` in the repo root is the API source of
  truth; check it before changing paths or parameters.
- Callbacks are also RSA-signed: `X-PayGate-Signature` (base64) over the exact
  URL PayGate requested, with `X-PayGate-Key-Id` naming the key. `_shared/
  paygate-signature.ts` holds the published v1 PEM and verifies against
  `PAYGATE_CALLBACK_URL` + the raw query string (`url.search` — never rebuild
  the query from parsed params). A present-but-invalid signature is rejected
  with 403; our own HMAC in `t` stays mandatory either way.
- Refunds are manual: PayGate has no refund endpoint, so `support-ops` queues
  the payout for a reviewer and records it against the ticket.

## Checkout page (`src/pages/CheckoutPage.tsx`)

- The page reuses the pricing-page design system (`.jp` wrapper, `pg-title`,
  `sectag`, hairline rules, mono labels, no boxes). Any new block here should
  borrow those classes instead of inventing a card.
- Coin logos come from `src/components/crypto/CryptoMark.tsx`, which renders a
  real brand SVG (vendored `cryptocurrency-icons` / `simple-icons`) and falls
  back to a tinted circle with the ticker initial. Coin ids are PayGate's
  `network_ticker` strings, so nothing in the UI may assume a `chain/ticker`
  shape.
- Receipt markup uses the `ck-receipt-*` class namespace. The earlier `.rc-*`
  names collided with existing dashboard styles (transform/float/position) and
  the stamp drifted off the tear seam.
- Do not wrap checkout sections in `.rv`; those blocks start at opacity 0 until
  an IntersectionObserver fires, which hid the payment tiles.
- Under 820px the summary stacks above the payment panel.
- The coin list is a searchable grid of every coin the gateway lists, with eight
  popular chips above it. Everything stays selectable: PayGate's health probe is
  advisory only, because it goes stale and its 400s are also what an IP block
  looks like. Minting is the source of truth — `address` retries once, then
  returns `code: "GATEWAY_PAUSED"` with the gateway's own reason.
- QR codes are generated in the browser (`src/components/PaymentQr.tsx` via
  `qrcode`) rather than loaded from `qrcode.php`, so a dead asset host can't
  leave the customer without a scannable code.
- An address is held for 5 minutes (`HOLD_MS`). A countdown runs in the poll row;
  at zero the page switches to the `expired` state and stops polling, offering a
  fresh address or a manual "I already sent it" check.
- `src/components/PaymentGuard.tsx` shields live payment details: it refuses
  `getDisplayMedia`, hides the panel on blur/visibility change/PrintScreen,
  blocks Ctrl/Cmd+P and Ctrl/Cmd+S, and disables select/copy/drag outside the
  explicit Copy buttons.
- Wallet pay lives in `src/lib/wallet.ts`: plain EIP-1193 (MetaMask, Trust,
  Coinbase, Brave), chain switch/add, then one transfer — native value, or an
  ERC-20 `transfer` with units rounded up by one so float maths never underpays
  the exact amount PayGate is watching for. Coins without a token contract in
  `TOKENS` fall back to scan-or-copy.
- Connecting signs a plain text link message (no funds move) and stores it in
  `public.wallet_links` (one row per user, RLS owner-only, `authenticated` grant
  only — the project revokes public-schema defaults). That row is what makes the
  next checkout say "Pay from 0x…" instead of "Connect".

## Bug reports (Dec 2026)

`Report a bug` sits at the bottom of the sidebar nav (`EnterpriseSidebar`, `onReportBug`),
opening `src/components/BugReportDialog.tsx`. Reports go to **hellosquidcloud@gmail.com**
through the `report-bug` edge function (subject prefix `Bug report —` keeps them
distinguishable in the shared inbox), and are also stored in `public.bug_reports`
(service-role only, RLS on with no policies).

What travels with a report, captured in `src/lib/diagnostics.ts` (installed once in
`main.tsx`):

- console errors and warnings (ring buffer, last 40),
- failed and non-2xx `fetch` calls (last 60) — path only, query *keys* but never values,
  so tokens in URLs do not leak,
- device facts: UA, platform, languages, timezone, screen/viewport, DPR, cores, memory,
  connection type, colour scheme, visibility, standalone, referrer,
- route and the app build read from `/version.json`.

Limits are enforced twice: the client clips buffers, and the function re-sanitises
(strips control characters, caps arrays, whitelists device keys) before storing JSONB and
rendering the email with `escapeHtml`. Rate limits: 3 per user per hour, 10 per day, 5 per
IP per hour, 429 otherwise.

Column layout: `bug_reports(id, user_id, description, page, user_agent, ip, status, build,
diagnostics jsonb, created_at)`, `status` is `new | sent | mail_failed`.

## Auth page (`src/pages/Auth.tsx`)

Single centred column on the app background — no marketing aside, no side panel. The
page carries its own primitives (`AxField`, `AxButton`) rather than `PremiumField` /
`PremiumButton`, because the premium inputs were too tall and icon-heavy for a login
form. Keep it that way: labels above 46px inputs, one solid primary button, providers as
one row of bordered buttons with visible names.

## Brand assets

The navbar branding is the pixel cross (five 10×10 squares in a 40×40 box) plus the
`SquidCloud` word in Geist Sans 600, tracking `-0.01em`. Assets live in `public/brand/`:

| file | use |
| --- | --- |
| `mark.svg` / `mark.png` | cross only, white, transparent |
| `wordmark.svg` / `.png` | word only, white, transparent |
| `lockup.svg` / `.png` | cross + word at navbar spacing (26px mark, 11px gap, 17px text) |
| `*-dark.*` | same three in `#0B0B0B` for light backgrounds |

`public/logo.svg`, `public/logo-1024.png`, `public/favicon.ico` and the PWA icons are the
cross on a near-black tile so the icon survives light and dark browser chrome.

Re-export with `/dev/brand/<mark|word|lockup>` (query params: `scale`, `size`, `ink=white|dark|brand`).
That page renders only the artwork on a transparent canvas; screenshot the `#brand-shot`
element with `omit_background`. The SVGs are generated from the font outlines rather than
traced, and the PNGs are rasterised from those SVGs, so the two can never drift.

## Design system: public pages

`/`, `/pricing`, `/auth` and `/onboarding` share one surface: black background, hairlines
instead of boxes, square corners, `Geist Pixel` headings, `Geist Mono` for labels and
`#FF571A` for the single accent.

Landing and pricing are driven by the `.jp` CSS constant exported from `src/pages/Index.tsx`.
Auth and onboarding are self-contained (`AUTH_CSS`, `OB_CSS`) and reuse `PixelMark` /
`PixelTree` from the same module.

Gotcha: `src/styles/squircle.css` forces `border-radius: 10px !important` on every
`button`, `input` and `[class*="input"]`. Both `.jp` and `.ax-root` opt out with a blanket
`border-radius: 0 !important`; new square surfaces must do the same, then re-enable any
genuine circles (e.g. `.ax-spin`) explicitly.

Vercel deploys need `VERCEL_TOKEN` in the environment — the CLI is not logged in. Project is
`cloudbliss-storage` (`prj_blLkYgijQ2IK1UwesNnzDAcvXocK`, team `aHowIY2wXendVJjpYVwXqphN`)
and prod aliases `https://squidcloud.vercel.app`.

## Next-generation backend (docs/NEXTGEN-BACKEND-BLUEPRINT.md)

The blueprint is the source of truth for backend security decisions; the code that
enforces it today is small and tested:

- `supabase/functions/_shared/squidcap.ts` — SquidCap v1 capability tokens
  (HMAC chain, attenuable by holders, `dev=`/`nonce=`/`path<=` caveats).
  Vectors: `npm run test:squidcap` (13 tests).
- `npm run check:nextgen` — invariants: SquidCap vectors, no content-bearing
  columns in `docs/sql/nextgen-schema.sql`, definer registry rows pinned to
  `auth.uid()` + `search_path`, no secret literals in workflows, and a fetch
  ratchet that fails on any new `fetch(` in `supabase/functions/**` that does not
  route through the SSRF pipeline (`scripts/fetch-baseline.txt` records the
  existing 94 sites).

Supabase MCP: the server config lives in `.vscode/mcp.json` (project
`aouqcwbdoyrccjcrhzzi`). Calling it over HTTP works — `initialize` and
`tools/list` succeed — but tool calls need a personal access token from an
account that is a member of that project's org. A token from another org
authenticates and then fails every call with "You do not have permission to
perform this action".

## Escrowed file keys (`file_key_vault`)

Every row is `key_version = 2`, wrapped under
`KEK = HMAC-SHA256(SQUIDVEIL_MASTER_KEY, 'file-key-vault-v1')`. The raw master is
never an AES key, and there is no service-role-derived fallback: the service key
alone must open nothing. `store-file-key` and `rewrap-file-keys` both derive that
KEK, so any reader must derive it too — passing the raw master to AES-GCM makes
every unwrap fail with `OperationError`, which surfaces as `file-key` 500 and
"Failed to decrypt" on every file with an escrowed key (this happened on
2026-12-27 in `bd79304`; fixed in the next commit). When automating a cleanup
here, the `wrapped_key`/`iv` format is not a free variable.

## Video streaming (service worker)

`/virtual-stream/<fileId>` is answered by `public/service-worker.js`, not by an
API route — `vercel.json` rewrites everything else to `index.html`. The page
seeds the worker with `SET_META` (file size, chunk layout, decryption key) and
`SET_URLS`; the worker caches both in IndexedDB, so a bad seed outlives a
reload of the player component. Consequences worth remembering:

- Never post `encryptionKey: 'managed_key'` — it is a marker, not key material,
  and the worker will fail every chunk with an `OperationError` (which logs as
  an empty message). `StreamDecryptorService._doSeed` throws instead.
- `StreamDecryptorService.invalidate(fileId)` clears the in-page seed so a retry
  re-reads the file key; the player calls it on retry when seeding failed.
- The worker's own `console` lines surface in the page console; the catch block
  now prints the error name because `OperationError.message` is empty.

## Account settings page (`src/pages/AccountSettings.tsx`)

One design system: `TvPod` (title, optional `subtitle`, `icon`, `actions`,
`flush`, `danger`), `TvRow` (label, sub, right-side control), `TvBadge`,
`tv-pill-btn` / `tv-input` / `tv-metric`. Every section is a stack of pods; do
not add a card frame inside a pod.

Third-party panels (API keys, webhooks, CLI devices, BYOK/SDE cards) are shadcn
cards with their own headers. Wrap them in `<div className="tv-embed">` inside a
`TvPod flush`: the `.tv-embed` rules flatten the root frame, map tinted
utilities to the monochrome tokens, and turn their buttons into pills.
Components that need to know (ApiKeyManagement, WebhookManager) take an
`embedded` prop so the page owns the section header.

The mock holds signal and v4-sealed fixtures (`src/dev/mock-supabase.ts`), so
the Signals bell/page and the vault-locked preview path can be checked without
a session.

Preview prompts: the dashboard owns the one vault dialog. The preview modal
asks for it with a `squidcloud:vault-unlock-for-file` event, once per load
(guarded by `requestVaultUnlock`), and must not render its own copy or fall back
to a full download while the vault is locked — `downloadFileWithRes54` cannot
decrypt a vault-sealed file, so that fallback only raises a BYOK prompt that
cannot succeed.

Previewing without a session: use the committed harness, not a scratch entry
file. `npx vite --config vite.harness.config.mts` serves `harness.html` on
`:12002`; it aliases Supabase and `AuthContext` to `src/dev/mock-*.tsx` and
mounts the real `App`. Add `?route=/settings/account&still#section=<id>` to open
a section with motion frozen. A bare `AccountSettings` mount renders unstyled
because the page CSS is scoped to `html.sq-app-root .tv-root` (set by
`AppTheme`), and a plain `npx vite` fails resolving `squidlab-sdk` from
`tests/test-extension`.

Reference: `docs/ACCOUNT-SETTINGS-SYSTEM.md` (sections, primitives, embedding
rules, and the table of removed preference toggles). Design rules:
`docs/UI-UX-STANDARD.md` section 5.6.

## Geo, edge middleware, and database objects

`middleware.ts` runs at the edge and calls PostgREST directly with the anon key
to decide whether to serve or show the region block page. Its only channel is
`public.kza_check_country_block`, which delegates to `kza_geo_evaluate` with
`p_context = 'session'`. Two consequences:

- Before dropping or revoking any database object, search the whole repo, not
  just `src/` and `supabase/functions/`. Dropping the geo function took
  production down for every visitor: the middleware fails closed with
  "Unable to verify region" whenever the RPC errors, so a 404 became a site-wide
  403 within one deploy.
- That function keeps the single anon grant in the project, so it must stay
  read-only. The version that shipped before inserted into `kza_geo_events` on
  every unauthenticated call. `supabase/checks/security_invariants.sql` now
  enforces `anon_definer_writes`: no anon-executable `SECURITY DEFINER` function
  may contain INSERT/UPDATE/DELETE.

Geo semantics are intentionally split by context, and both callers must say
which one they are: `signup` applies the allowlist when `geo_mode` is
`allowlist` and fails closed on an unknown country; `session` honours explicit
block rows only and fails open, so an existing user is never locked out by a
country the allowlist simply has not listed yet.

## Verifying UI changes

`npx tsc --noEmit` at the repo root checks **nothing**: `tsconfig.json` is a
solution file (`"files": []` with project references), so it type-checks zero
files and exits 0. Use `npx tsc -p tsconfig.app.json --noEmit`. The app config
still reports a few hundred pre-existing errors, so `npm run build` (esbuild)
is not a type gate either — code with real type errors builds fine.

The failure mode that matters is render-time TDZ: a hook dependency array
reading a value declared further down the component compiles, bundles, and then
throws `Cannot access 'x' before initialization` at mount, leaving a blank page.
`scripts/check-use-before-declare.mjs` fails on TS2448/TS2454 and is wired into
`check-nextgen-invariants.mjs`. Always render the page before claiming a UI fix:
`npx vite --config vite.harness.config.mts` serves `harness.html` with mocked
auth, and `?route=/dashboard&still` mounts the real dashboard.

## Row menus in the dashboard

Radix `DropdownMenu` opens off-screen for rows at the right edge of a wide
dashboard table (only a sliver of the panel is visible). Table rows use
`src/components/ItemContextMenu.tsx` instead: it portals to `document.body`,
measures itself with `useLayoutEffect`, clamps to the viewport and restores
focus. Sort/filter dropdowns in the page header still use Radix.

## Release notes

`CHANGELOG.md` at the repo root is the only release list. Adding an entry ships it:

- the "What's new" dialog announces the newest entry (`src/components/UpdateAnnouncement.tsx`)
- Account settings -> Updates lists the newest entry and older ones (`src/components/settings/UpdatesSection.tsx`)

Both import the file with `?raw` at build time and parse it with `src/lib/changelog.ts`,
covered by `node --experimental-strip-types --test src/lib/changelog.test.ts`. The dialog
opens only when the newest entry is newer than `sqc-changelog-seen-version` in
localStorage, so add the entry and bump the patch version together.

### The dev harness does not emit arbitrary colour utilities

Under `vite --config vite.harness.config.mts`, `bg-[#e8e7e1]`-style classes are missing
from the served stylesheet and buttons lose their fill; production builds do generate
them. Set colour inline anywhere the harness must look right (the dialog's primary button
does), and do not chase this by editing the Tailwind config.

## Native app (`native/`, Kotlin Multiplatform + Compose)

- The native client calls the **existing** TS/Supabase backend (`cloudbliss-api`, `passkey-auth`, PostgREST/RPCs). Never add a second backend for it.
- Compile gate: `cd native && gradle :androidApp:assembleDebug` (CI workflow `build-squidcloud-android-apk.yml` does the same). The sandbox has no KVM/emulator, so visual checks need a device or the web mockups in `mobile references/`.
- `screens/V6Ui.kt` owns `launchIfActive`. A `rememberCoroutineScope` launch after the composition is disposed throws "The coroutine scope left the composition"; use `scope.launchIfActive` in every screen coroutine that can outlive a tab switch.
- `Main.kt` wraps authenticated tabs in a `Box` and renders `FloatingAppDock` (solid `#1B1D1B`, no outline) only outside Dashboard. Dashboard owns its five-button file dock. The old orange `BottomTabs` bar is gone — do not reintroduce it.
- Dashboard hides its dock on scroll down via `snapshotFlow { scrollState.value }` and resets scroll on tab changes. The avatar opens the profile sheet (Backup / Settings) and doubles as the upload progress ring (`UploadManager.active` / `progress` / `lastCompletedAt`).
- Uploads: `data/UploadManager.kt` is the one queue (snapshot state, foreground keep-alive). It reads a whole URI into memory, capped at 160 MB; larger files need a streaming upload API.
- Media backup: `screens/MediaScreen.kt` (profile -> Backup), shared preview overlay in `screens/FilePreview.kt`. Both use the server-side `cloudDownloadFile` (BFF decrypts).
- `components/icons/AppIcons.kt` is hand-maintained; grep for a name before adding one (`CopyIcon`, `EyeIcon`, `ImageIcon`, `SlidersIcon` already exist).
- File/folder marks are the real Pebble artwork, not hand-drawn vectors. `components/icons/PebbleIcons.kt` maps extensions to PNGs in `shared/src/commonMain/composeResources/drawable/pebble_*.png`, rasterised from `public/icons/pebble/**` (GPL-3.0). Use `PebbleFileIcon(name, size)` / `PebbleFolderGlyph(size)`; never recreate the glyphs with `ImageVector` paths.
- Every coroutine that can outlive its composition must go through `launchIfActive`, including `Main.kt` deep-link/OAuth/biometric launches. A plain `rememberCoroutineScope().launch` still throws "The coroutine scope left the composition".
- Passkeys register natively through Credential Manager. The backend verifies the Android origin against the release keystore fingerprint in `public/.well-known/assetlinks.json` + `ANDROID_APP_CERT_SHA256_FINGERPRINTS`; a locally built debug APK uses the debug key and will fail verification.
- `PlatformImage` lives in `data/Platform.kt`, not `components/`.
- `components/TotpChallenge.kt` is shared by Auth; keep its parameter list stable.
- Account settings passkey registration is native-first; the browser link is an explicit fallback row, never automatic.
- `ANDROID_APP_CERT_SHA256_FINGERPRINTS` now carries the release (`39bd…`) and debug (`c254…`) certs. Add a new fingerprint before shipping a differently signed build, or passkey assertions fail origin validation.
- Viewer chrome uses `components/LiquidGlass.kt` (`LiquidGlassSurface` / `LiquidGlassIconButton`): translucent body, drifting caustics, moving specular streak and rim. It is Compose-only so it works identically on Android and iOS; do not replace it with a flat `Color.White.copy(alpha=…)` panel.
- `PreviewModal` fullscreen uses `setImmersiveMode` (Android `WindowInsetsControllerCompat`, iOS no-op) and `PlatformBackHandler`. Android back dismisses details, then fullscreen, then the preview.
- Back handling lives in `Platform.kt` (`PlatformBackHandler`); settings, developer API and preview all consume it.
