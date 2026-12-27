<div align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="./public/brand/lockup.svg" />
    <img src="./public/brand/lockup-dark.svg" alt="SquidCloud" width="360" />
  </picture>
  <p><strong>Privacy-first cloud storage. Your files, your keys, your infrastructure.</strong></p>

  [![Version](https://img.shields.io/badge/version-13.0.83-blue.svg)](https://github.com/Lamgerr/SquidCloud/releases)
  [![License](https://img.shields.io/badge/license-SCPL--1.0-green.svg)](./LICENSE)
  [![TypeScript](https://img.shields.io/badge/TypeScript-3178C6?logo=typescript&logoColor=white)](https://www.typescriptlang.org/)
  [![React](https://img.shields.io/badge/React-18-61DAFB?logo=react)](https://react.dev/)
  [![Supabase](https://img.shields.io/badge/Supabase-3FCF8E?logo=supabase&logoColor=white)](https://supabase.com/)
</div>

---

## What this is

SquidCloud is a privacy-first cloud storage platform with a web app, CLI, and
mobile/desktop targets. It stores files in encrypted chunks, supports large
files, secure sharing, a developer API, and an AI assistant that runs within
the user's own account.

**Why this is open source.** SquidCloud was not open sourced to be a
self-hosting kit. It was open sourced to welcome contributors and maintainers,
and to give users full transparency that their data is in responsible hands —
so anyone can audit the encryption, the storage layer, and the backend and see
exactly how their files are handled.

The [SquidCloud Public License](./LICENSE) grants broad freedom to study,
improve, and contribute to the project. It exists to protect users, not to
restrict builders: the only hard limit is that the software may not be used for
unlawful activity (breaching, counterfeiting, malware, fraud, and similar harms).

**Read the security model before trusting it with real data:**
[docs/SECURITY-MODEL.md](./docs/SECURITY-MODEL.md) and [SECURITY.md](./SECURITY.md).

---

## Features

- **Res54 storage** — files split into encrypted chunks with resumable uploads
  and parallel downloads; legacy GitHub-repo chunks remain readable.
- **E2E vault (v4)** — new uploads are encrypted in the browser with a random
  per-file salt, random IVs and AAD-bound AES-GCM; no raw key is sent to the
  server. Existing v2/v3/managed files stay readable through backward-compatible
  read paths. See the [security model](./docs/SECURITY-MODEL.md) for the exact
  guarantees and known gaps.
- **Preview** — full-screen PDF, image, video, audio, text, EPUB, spreadsheet,
  archive and 3D viewers in one floating-dock interface.
- **Sharing** — share links with optional password, wrapped keys, and revoked access.
- **Developer API** — REST endpoints under `/api/v1/*` and an SDK in `sdk/`.
- **CLI & mobile** — `cli/` plus native Android/iOS apps in `native/` (Kotlin Multiplatform + Jetpack Compose UI over the universal TypeScript backend).
- **Multiple storage backends** — SquidCloud clusters, S3-compatible providers,
  B2, and legacy GitHub repos.
- **One interface across every tab** — a single token set drives type, motion,
  radii and focus rings; the same header, the same list rows, and the same
  keyboard model on every page. Details in [design.md](./design.md).

---

## Contributing / local development

This section is for contributors working on SquidCloud, not for running a
production service. To develop locally:

```bash
git clone https://github.com/Lamgerr/SquidCloud.git
cd SquidCloud
npm install
cp .env.example .env.local     # local development values; never commit
npm run dev
```

For backend work against a development Supabase project:

```bash
supabase link --project-ref <your-dev-project-ref>
supabase db push
supabase functions deploy --all
```

See [CONTRIBUTING.md](./CONTRIBUTING.md) for the full contributor setup and
[docs/BACKEND-OPENSOURCE-PLAN.md](./docs/BACKEND-OPENSOURCE-PLAN.md) for the
backend security model contributors are expected to understand and preserve.

Requirements: Node 18+, npm, and optionally the Supabase CLI and Docker for
local database work.

---

## Repository layout

| Path | Purpose |
|---|---|
| `src/` | React 18 + TypeScript + Vite web application |
| `supabase/migrations/` | Database baseline and hardening migrations |
| `supabase/functions/` | 88 Deno edge functions |
| `api/` | Vercel serverless functions (proxy, cron, media serving) |
| `cli/` | Command-line client |
| `sdk/` | JavaScript/TypeScript SDK |
| `native/` | Native Android/iOS apps (shared Compose UI, TS-core bridge) |
| `public/brand/` | Logo set: mark, wordmark and lockup in SVG and PNG |
| `docs/` | Architecture, security audits, specs, and runbooks |
| `scripts/` | Developer and CI scripts |

---

## Design

The interface is monochrome by rule, not by taste. Graphite paper, ink type,
hairlines instead of shadows, one paper-white accent, and a single idea that
keeps every tab consistent:

**Sans for intent, mono for fact.** Sentences and actions are set in Geist Sans
in sentence case. Anything you might compare or count — sizes, dates, counts,
paths, shortcuts — is Geist Mono with tabular figures.

- `src/styles/tokens.css` is the only source for fonts, easing, radii and the
  focus ring. Component CSS reads the variables; a literal font stack or a
  hard-coded `cubic-bezier` in a component means that surface has drifted.
- The rail groups navigation by job (Library, Automate, Workspace) and shows
  the shortcut for each destination on hover.
- Keyboard: `g` then `f`/`s`/`t`/`a`/`r`/`n`/`,` jumps to a tab, `⌘K` opens
  the palette, `?` lists everything.
- Every page answers "what now?" in place — an empty tab offers its primary
  action inline rather than pointing at a button in the far corner.

---

## Brand

The logo is the pixel cross — five 10×10 squares in a 40×40 box — paired with
`SquidCloud` set in Geist Sans 600 at `-0.01em` tracking. The mark, the word and
the lockup are all in `public/brand/`, each as SVG and PNG, in white and in
`#0B0B0B` for light backgrounds:

| File | Contents |
| --- | --- |
| `mark.svg` / `mark.png` | Cross only |
| `wordmark.svg` / `wordmark.png` | Word only |
| `lockup.svg` / `lockup.png` | Cross and word at navbar spacing |
| `*-dark.*` | The same three in `#0B0B0B` |

The lettering is real type outlines, not a trace: the SVG paths come from the
Geist Sans 600 font, shaped with HarfBuzz so kerning matches the header, and the
PNGs are rasterised from those SVGs. Edit the geometry and regenerate rather
than nudging pixels.

`/dev/brand/mark`, `/dev/brand/word` and `/dev/brand/lockup` render only the
artwork on a transparent canvas, which is what the PNGs were captured from.
Query params: `scale` (multiple of the navbar sizes), `size` (absolute mark
size in px) and `ink=white|dark|brand`.

The tab icon is the cross on a near-black rounded tile — `public/logo.svg`,
`public/favicon.ico`, `public/logo-1024.png` and the PWA icons — so it stays
legible against both light and dark browser chrome.

---

## Security

- Never commit secrets. `.env.example` contains placeholders only.
- Supabase anon/publishable keys are public by design; service-role keys,
  database passwords, and webhook secrets are not.
- Report vulnerabilities privately — see [SECURITY.md](./SECURITY.md).
- Automated invariant checks: `.github/workflows/security-audit.yml` and
  `scripts/security-audit.sql`.

---

## Contributing

Pull requests are welcome: features, bug fixes, rewrites, and architecture
improvements. Please read [CONTRIBUTING.md](./CONTRIBUTING.md) before opening
one. Sensitive paths (crypto, migrations, auth) require extra review.

This project follows the
[SquidCloud Public License](./LICENSE): broad freedom to build, strict
prohibition on using the software for illegal activity.

---

## Documentation

- [Developer docs](./docs/developers/README.md) — setup, codebase map, backend, encryption, testing, release
- [Design system](./design.md)
- [UI/UX standard](./docs/UI-UX-STANDARD.md)
- [Account settings system](./docs/ACCOUNT-SETTINGS-SYSTEM.md)
- [Backend open-source plan](./docs/BACKEND-OPENSOURCE-PLAN.md)
- [Live Supabase snapshot](./docs/LIVE-SUPABASE-SNAPSHOT.md)
- [Security audit](./docs/audits/security-audit.md)
- [E2E design](./docs/superpowers/specs/2026-11-24-full-e2e-redesign-design.md)
- [File pipeline security review](./docs/superpowers/specs/2026-11-26-file-pipeline-security-review.md)
- [E2E hardening plan](./docs/superpowers/plans/2026-11-26-e2e-hardening.md)
- [Open-source runbook](./docs/OPEN-SOURCE-RUNBOOK.md)

---

## License

[SquidCloud Public License v1.0](./LICENSE) — permissive for lawful use,
including commercial use and modification. Prohibits unlawful activity.
This is not legal advice; have counsel review the license before relying on it.

Version `13.0.x` — see [`public/version.json`](./public/version.json) for the running
build · Built by the SquidCloud contributors.
