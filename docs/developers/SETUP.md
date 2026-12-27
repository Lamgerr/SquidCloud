# Setup

Everything here runs on Node 18 or newer. Docker is optional and only needed if you want a local Supabase.

## First run

```bash
git clone https://github.com/Lamgerr/SquidCloud.git
cd SquidCloud
npm install
cp .env.example .env.local   # fill in your own values; never commit this file
npm run dev                  # http://localhost:8080
```

A blank screen with a Supabase error in the console means `.env.local` is missing or holds placeholder values. The app refuses to boot without a reachable project.

## Environment variables

`.env.example` is the list. Anything prefixed `VITE_` is compiled into the bundle and therefore public: only the Supabase URL and anon key belong there. Everything else is server-side (edge functions and `api/`), and must never be added to a `VITE_` variable.

| Variable | Public? | What it does |
|---|---|---|
| `VITE_SUPABASE_URL` | yes | Supabase project URL |
| `VITE_SUPABASE_ANON_KEY` | yes | anon/publishable key, protected by RLS |
| `VITE_PUBLIC_APP_URL` | yes | absolute URLs in emails and share links |
| `VITE_REPO_OWNER`, `VITE_REPO_SLUG` | yes | GitHub repo used by the cluster features |
| `SUPABASE_SERVICE_ROLE_KEY` | no | edge functions only; bypasses RLS |
| `GEMINI_API_KEY`, `GITHUB_TOKEN`, `ADMIN_*`, `KZA_*` | no | edge functions only |

Use your own Supabase project for development. Do not point a dev machine at the production project: the app writes real rows.

## Backend

```bash
supabase link --project-ref <your-dev-project-ref>
supabase db push                 # apply supabase/migrations
supabase functions deploy --all  # needs the service-role key as a function secret
```

`supabase/migrations/20261110000000_prod_baseline.sql` is a schema baseline derived from production. Later migrations are incremental and dated; older history lives in `supabase/migrations_archive/pre-2026-11-10/`. Read [BACKEND.md](./BACKEND.md) before writing one.

Without Docker you cannot run `supabase start`, so validate schema changes against a dev project instead. Never test a migration against production to "see if it applies".

## The harness

The harness mounts the real application with a fake Supabase client and a fake session, so any route renders signed in without a backend. It is a dev-only entry point: `harness.html` is not in the production build.

```bash
npx vite --config vite.harness.config.mts   # http://localhost:12002/harness.html
```

| Query flag | Effect |
|---|---|
| `route=/settings/account` | mount that route instead of `/dashboard` |
| `still` | kill animations and transitions, for stable screenshots |
| `scale=compact\|default\|large` | override the page zoom |
| `tab=files\|trash\|…` | preselect a dashboard tab |

Examples:

```
http://localhost:12002/harness.html?route=/settings/account&still#section=security
http://localhost:12002/harness.html?still&scale=compact
```

The fakes live in `src/dev/mock-supabase.ts` and `src/dev/mock-auth.tsx`; the aliases that swap them in are in `vite.harness.config.mts`. If a screen renders against your real backend but not in the harness, the fake is missing a table or a row — extend the fake rather than adding a branch to the component.

Headless screenshots work with a plain browser, no Puppeteer needed:

```bash
chromium --headless=new --disable-gpu --window-size=1440,1200 \
  --screenshot=/tmp/settings.png \
  "http://localhost:12002/harness.html?route=/settings/account&still"
```

## Checks

| Command | What it tells you |
|---|---|
| `npm run build` | The gate that matters. Bumps the version, writes `public/version.json`, builds the bundle |
| `npm run lint` | ESLint. The repo carries a large pre-existing backlog; do not add to it |
| `npx tsc -p tsconfig.app.json --noEmit` | Type reality. Also noisy today, for the same reason |
| `npm run check:e2e-invariants` | Crypto guarantees: weak randomness, key escrow in new paths, anon grants on key RPCs |
| `npm run check:nextgen` | Backend invariants for the newer services |
| `npm run test:v5`, `test:policy`, `test:squidcap` | Unit tests for the v5 pipeline, the upload key policy, and SquidCap |
| `npm run smoke:prod` | Non-destructive production smoke checks |

A clean `npx tsc --noEmit` at the repo root proves nothing: that config has `"files": []` and only references the real ones. Use `-p tsconfig.app.json`.

## When something is broken

- **`Cannot find module '@/...'`** — the Vite alias is missing in the config you are running. The app config and the harness config each declare their own.
- **Blank page, no console error** — check `index.html` mount point and any error boundary above the route; a thrown error inside a lazy route shows as nothing.
- **A route 404s with "This page doesn't exist"** — the path does not exist. `/settings` is not a route; settings live at `/settings/account`.
- **Stale UI after a pull** — the service worker caches aggressively in production builds, not in dev. Hard-reload, or bump with `npm run version:bump`.
