# Account settings: the pod system

> Route: `/settings/account` — `src/pages/AccountSettings.tsx`.
> This file documents how the page is built, what each section shows, and what was
> removed so nobody re-adds it. Read it before touching the page or any panel it
> embeds. The general design rules (tokens, motion, states) are in
> `docs/UI-UX-STANDARD.md`; this file only records the settings-specific contract.

---

## 1. Shape of the page

```
.tv-root
└─ .tv-layout                       grid: 196px rail + fluid pane, max 1180px
   ├─ .tv-rail[role="tablist"]      grouped vertical tabs, sticky
   └─ .tv-pane
      ├─ .tv-page-head              "Account settings" + one-line kicker
      └─ .tv-pane-head              section title + blurb (SETTINGS_CATEGORIES.blurb)
         .tv-stack                  the section's pods, 14px apart
```

- The rail is **not a box**. It is floating text with a single glass thumb behind the
  selected item (`.tv-rail-thumb`). Do not give it a background, border or shadow.
- Groups come from `SETTINGS_GROUPS`: **Account**, **Developer**, **System**. Group
  labels are mono micro-caps; they disappear below 880px, where the rail becomes a
  horizontal scroll strip of pills.
- Selection is a URL hash: `#section=<id>`, default `profile`. It is managed by
  `useHashState('section', 'profile', SECTION_IDS)`, so every section is linkable and
  the browser back button works. Never hold the active section in plain `useState`.
- Adding a section means three edits, all in this file: an entry in
  `SETTINGS_CATEGORIES` (`id`, `label`, `icon`, `blurb`), its id in `SETTINGS_GROUPS`,
  and a renderer in `sectionRenderers`.

### Current sections

| id | Rail label | Group | What it owns |
|---|---|---|---|
| `profile` | Profile | Account | Identity card (name, handle, plan chip), full name, display name, read-only email, save |
| `security` | Security | Account | Authenticator (TOTP), hardware & biometrics (passkeys), password, end-to-end upgrade of pre-key files, S-Hawk notices, vault security panel, vault health panel |
| `plans` | Plan | Account | Current plan, usage metrics, billing/upgrade entry points, redeem code, payment history |
| `byok` | Encryption | Account | Vault passkey, bring-your-own-key key management, SDE, recovery kit |
| `developer` | API | Developer | API key list, create/revoke, request and storage counters |
| `webhooks` | Webhooks | Developer | Endpoint list, create/delete, delivery expectations |
| `devices` | CLI | Developer | Hosted API hosts and authorized CLI devices |
| `migration` | Import | Developer | Cloud/archive import job, start and progress |
| `preferences` | General | System | Billing notifications, running build, session |
| `updates` | Updates | System | Newest release read from `CHANGELOG.md`, older entries expandable |

---

## 2. Vocabulary

Everything on the page is built from these primitives, all defined in the
`TV_CSS` template string at the top of `AccountSettings.tsx`.

| Primitive | CSS | Use |
|---|---|---|
| `TvPod` | `.tv-pod`, `.tv-pod-h`, `.tv-pod-b` | One glass surface per topic. Optional `title`, `subtitle`, `icon`, `actions`, `flush` (body without padding, for row lists), `danger` (destructive topic) |
| `TvRow` | `.tv-row` | Label + optional `sub` on the left, one control on the right. Rows own their hairline; adjacent rows separate themselves |
| `TvBadge` | `.tv-badge` (`ok` / `warn` / `err`, `dot`) | Short status word in a pod header. Never a sentence |
| pill button | `.tv-pill-btn` (+ `.sm`, `.lead`, `.danger`, `.ghost`, `.icon`) | The only button shape. 36px, 999px radius, hairline, no white fill |
| input | `.tv-input`, `.tv-input-code` | Text fields. `.tv-input-code` is the fixed-width uppercase variant for MFA codes |
| select | `.tv-select` | Native `<select>` restyled, used for lead times |
| switch | `[role="switch"]` | Scoped to the page: the iOS-style track, no white fill |
| metrics | `.tv-metrics`, `.tv-metric` | Plan counters: 11px mono uppercase label above a 20px tabular number in its own well |
| meter | `.tv-meter` | Thin usage bar under a metric pair |
| identity card | `.tv-idcard*` | The one "profile hero" block on Profile |
| OTP cells | `.tv-otp-cell` | Six single-character inputs, arrow/backspace navigation |
| value | `.tv-value` | Mono, right-aligned read-outs (version, platform) |

### Tokens

The page re-declares its own surface palette on `html.sq-app-root .tv-root` so it can
stay dark in both themes: `--tv-bg`, `--tv-glass`, `--tv-glass-hi`, `--tv-well`,
`--tv-ink`, `--tv-ink-2`, `--tv-mute`, `--tv-line`, `--tv-rim`, `--tv-ok`,
`--tv-warn`, `--tv-err`, plus the shared `--lq-spring` / `--lq-jelly` curves (which
upgrade to real `linear()` springs when supported). Type uses `--sa-f` and `--sa-mono`
from `AppTheme`. Do not hardcode hex values in this page.

---

## 3. Rules

1. **One surface tier.** A pod is the only card. Anything inside it is a row, a metric
   or an embedded panel — never another bordered card with its own header.
2. **One primary action per pod.** It goes in the row that needs it, styled `.lead`
   when it is the point of the pod (`Import`, `Upgrade`, `Create webhook`). Secondary
   actions are plain pills; destructive ones use `.danger` and live in their own pod.
3. **Rows carry actions, headers carry context.** A pod header holds a title, a
   subtitle and at most one compact pill (for example `Docs`). If a header action is
   the only content of the pod, it belongs in a row instead.
4. **No empty bodies.** If a pod's body would render nothing, render a row that
   explains the state (the Password pod's `Sign-in password` row exists for this
   reason) or do not render the pod.
5. **Subtitles are one sentence,** end in a full stop, sentence case, no exclamation
   marks, no marketing. They say what the thing does or when it applies.
6. **Numbers and identifiers are mono.** Versions, counts, keys, endpoints and codes
   use `.tv-value` or mono classes; prose never does.
7. **States.** Every control keeps the page's default / hover / focus-visible /
   active / disabled treatment. `.tv-pill-btn[disabled]` dims and stops pointer events;
   do not fake disabled with opacity in a component's own styles.
8. **Theme.** The page forces the dark surface. Do not introduce light-theme branches
   or tinted accents; semantic colour is allowed only for success, warning and error.

---

## 4. Embedding a component that has its own frame

Several components ship as standalone cards: `ApiKeyManagement`, `WebhookManager`,
`CliDevicesSection`, `BYOKSettingsCard`, `SDESettingsCard`, and the vault cards
(`VaultPasskeyCard`, `VaultSecurityPanel`, `VaultHealthPanel`, `VaultRecoveryCard`).
Inside a pod they must read as content.

Two pieces make that work:

1. **`embedded` prop** — `ApiKeyManagement` and `WebhookManager` accept
   `embedded?: boolean`. When set, the component drops its own section header so the
   page owns the title, subtitle and `Docs` action.
2. **`.tv-embed` wrapper** — wrap the component in `<div className="tv-embed">` inside
   a `TvPod flush`. The wrapper's rules:
   - flatten the component's root frame (background, border, radius, shadow, padding
     and margin are zeroed);
   - restyle its headings and card titles to the pod type scale;
   - map tinted utilities (`bg-blue-*`, `bg-amber-*`, `bg-emerald-*`, gradients,
     `border-white/*`, `text-white`) onto the monochrome tokens, because these panels
     use colour to sell features and this page does not;
   - turn their shadcn buttons into pills and full-width buttons into auto-width ones.

```tsx
<TvPod
  title="API keys"
  icon={<Code className="h-4 w-4" />}
  subtitle="Keys are shown once. Revoke any key you no longer use."
  actions={<button className="tv-pill-btn sm" onClick={() => navigate('/developer-api')}>Docs</button>}
  flush
>
  <div className="tv-embed"><ApiKeyManagement embedded /></div>
</TvPod>
```

### The vault cards use a second, CSS-only path

`VaultPasskeyCard`, `VaultSecurityPanel`, `VaultHealthPanel` and `VaultRecoveryCard`
render their own complete card frame and are not wrapped in `.tv-embed`. The page gives
them the pod glass directly, by class:

- `:is(.vrc, .vsp, .vhealth)` — the recovery card, vault security panel and vault health
  panel get the pod's background, 16px radius, rim and shadow.
- `.tv-enc-card` — any encryption card that opts into the class gets the same treatment,
  plus neutralised tinted utilities (`bg-amber-*`, `bg-emerald-*`, gradients,
  `text-white`, …), 12px inner radii and pill buttons.
- `.tv-enc` on the wrapping stack keeps the section's spacing.

Caveats:

- Dialogs are portalled outside `.tv-embed`, so a create/edit dialog keeps the
  component's own styling. That is intentional: a modal is its own surface.
- `.tv-embed` and `.tv-enc-card` are compatibility layers, not a design system. New
  panels should be written with the page primitives directly instead of relying on them.
- Do not fork a component just to restyle it. Wrap it, then relax one rule at a time and
  check the result in both a wide and a narrow viewport.

---

## 5. Where the data comes from

| Section | Source |
|---|---|
| Profile | `useAuth()` profile row; name and handle update `profiles` |
| Security | `supabase.auth` MFA factors, passkey tables, `VaultSecurityPanel`, `VaultHealthPanel`, S-Hawk notices from `@/lib/swk-manifest` |
| Plan | `profiles` (plan and tier), storage usage, redeem code, `payment_logs` history |
| Encryption | `VaultPasskeyCard`, `BYOKSettingsCard`, `SDESettingsCard`, `VaultRecoveryCard` |
| API | `api_keys` through `ApiKeyManagement` |
| Webhooks | `webhooks` through `WebhookManager` |
| CLI | `CliDevicesSection` (hosts and devices) |
| Import | `migration_jobs` rows through the migration dialog |
| General | `user_notification_prefs` (billing notification flags: `email_enabled`, `popup_enabled`, `warning_lead_days`, `do_not_contact`), `/version.json` (build info), `useAuth().signOut` |

`/version.json` is generated at build time by the prebuild script and is the same file
the update banner reads. Do not hardcode a version string in the UI.

---

## 6. What was removed (and where those settings live now)

The page used to render 19 preference toggles backed by
`localStorage['squid_account_settings_v3']`. Nothing in the app ever read that object:
the toggles wrote to storage and were never consulted by any code path. They were
removed on 2026-12-26 together with `AccountPreferenceSettings`,
`AccountPreferenceItem`, `AccountPreferenceCategory`, `DEFAULT_ACCOUNT_PREFERENCES`
and the `preferenceCategories` memo.

If a user or a doc still points at one of these, this is where the real behaviour is:

| Removed toggle | Where the behaviour actually lives |
|---|---|
| `notifySecurityEvents`, `notifyFileShareEvents`, `notifyBackgroundSync` | Security alerts come from S-Hawk notices (Security section) and the dashboard bell menu; the billing variants live in General |
| `gameSuggestionsEnabled` (arcade prompts) | Backend only: `profiles.enable_game_suggestions` via the `update_game_preference(p_enable boolean)` RPC. No UI; the column and RPC stay for legacy clients |
| `lockSessionWhenInactive`, `requirePinForDownloads`, `requirePinForShares` | Vault/session locking lives in the vault modules and `VaultSecurityPanel`; PIN gating was never wired to these keys |
| `strictPreviewIsolation`, `blockUnknownFilePreviews` | Preview isolation is always on (`EnhancedInstantPreviewModal`) |
| `verifyDownloadIntegrity`, `autoRetryBackgroundSync` | Download/upload pipeline behaviour in `src/services/backgroundDownload.ts` and `backgroundUpload.ts`, not user-configurable |
| `lowDataMode`, `prefetchNextPreview`, `hardwareDecodeAcceleration` | Never implemented |
| `developerLogs`, `experimentalPreviewPipeline`, `showTransferDiagnostics`, `showAdvancedMetadata`, `quarantineRiskyFiles` | Never implemented |

Related preferences that are **not** on this page and are still working as documented:

- Home overview sheets: `localStorage` under `sq.home.*` (`src/components/DashboardOverview.tsx`).
- Display size (S/M/L/XL) and the `--sa-zoom` scale: `src/components/ui/EnterpriseSidebar.tsx`,
  persisted as `sq.ui.scale`.

The legacy key `squid_account_settings_v3` is no longer read or written. Old values may
still sit in a returning user's `localStorage`; nothing depends on them, and nothing
should start depending on them again.

---

## 7. Previewing without a session

The page is behind `ProtectedRoute`, so the normal dev entry points at the sign-in
screen. Use the committed harness instead — it aliases the Supabase client and
`AuthContext` to fakes (`src/dev/mock-supabase.ts`, `src/dev/mock-auth.tsx`) and mounts
the real `App`, so the page renders signed in and fully styled.

```bash
npx vite --config vite.harness.config.mts      # serves harness.html on :12002
open http://localhost:12002/harness.html?route=/settings/account&still#section=byok
```

- `route` mounts any route; omit it for the default `/dashboard`.
- `still` freezes motion so screenshots are stable.
- `#section=<id>` deep-links a settings section (see the table in §1).
- Click **Got it** on the first-run "What's new" sheet once per browser profile; it is
  remembered in `localStorage` and is not part of the page.

Never render `AccountSettings` on its own from a scratch entry file: the page CSS is
scoped to `html.sq-app-root .tv-root`, which `AppTheme` sets, so a bare mount renders
unstyled. A plain `npx vite` also fails to resolve `squidlab-sdk` from
`tests/test-extension`; the harness config keeps the dev server isolated.

---

## 8. Checklist for a settings change

1. Section exists in `SETTINGS_CATEGORIES`, `SETTINGS_GROUPS` and `sectionRenderers`.
2. The section renders pods only — no free-floating card, no ad-hoc flex rows.
3. Each pod has a title, a one-sentence subtitle, and at most one primary action.
4. New controls use `TvRow` + page primitives, and are keyboard reachable with a real
   focus ring.
5. Copy is sentence case and says what happens, not how exciting it is.
6. `npx tsc -p tsconfig.app.json --noEmit` reports no new errors and `npm run build`
   passes.
7. Screenshot every touched section in dark theme at desktop width, plus one narrow
   width to confirm the rail collapses to pills.
8. If a preference was removed, add it to §6 instead of leaving a gap in the docs.
