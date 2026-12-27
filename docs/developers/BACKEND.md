# Backend

Supabase is the backend: Postgres with row-level security, Auth, Storage, Realtime, and 90 Deno edge functions under `supabase/functions/`. A handful of Vercel serverless functions in `api/` sit in front of it for proxying, media serving and cron.

## The shape of it

- **Postgres** is the source of truth for users, files, shares, plans, jobs and the vault index.
- **Edge functions** are the API. They are the only place a service-role client exists.
- **`api/`** handles what must live at the app origin on Vercel: `/api/v1/*` (proxying to `cloudbliss-api` with the caller's key attached server-side), media and PDF serving, `/api/cron/*`, and internal endpoints.
- **The browser** never holds a service-role key and never calls a privileged table directly. It calls a function, or it reads its own rows under RLS.

## Row-level security

RLS is the boundary that matters. Its rules, in practice:

- Every table that holds user data has RLS enabled, with policies written against `auth.uid()`.
- A policy that says `USING (true)` on a user table is a bug unless the table is genuinely public and read-only.
- Service-role access bypasses RLS: functions that use it must verify the caller themselves first.
- Grants are separate from policies. A table can be safe under RLS and still leak through an `anon` grant on a function that returns keys. `npm run check:e2e-invariants` exists to catch exactly that.

The privilege-escalation class to watch for: a policy on `profiles` that lets a user update their own row *and* their `plan` or `role` column. `20261226170000_fix_profiles_privilege_escalation.sql` exists because that happened once.

## Migrations

```bash
supabase link --project-ref <dev-ref>
supabase db push
```

- `supabase/migrations/20261110000000_prod_baseline.sql` is the baseline: the production schema as of 2026-11-10. Do not edit it.
- New work is an additive file named `YYYYMMDDHHMMSS_what_it_does.sql`. The timestamp orders it; the name says what it does.
- Prefer additive migrations: add a column, backfill, then use it. A drop needs a release where nothing reads the column any more, and that is a separate change.
- A migration that rewrites or deletes ciphertext is a data-loss event. Legacy files must stay readable exactly as they are.
- RLS and grants belong in the same migration as the table they protect. A table that ships without a policy is a table that ships open.

`supabase/migrations_archive/pre-2026-11-10/` holds the historical chain for reference. It is not replayed.

## Edge functions

Every function is a folder with an `index.ts`. Shared code lives in `supabase/functions/_shared/`.

| Area | Functions |
|---|---|
| Files and storage | `file-key`, `store-file-key`, `api-file-upload`, `api-file-metadata`, `api-file-delete`, `download-manager`, `trash-operations`, `storage-backend`, `s3-storage`, `s3-usage-tracker`, `zip-upload` |
| Vault and keys | `vault-objects`, `vault-reset`, `backfill-file-keys`, `secure-file-metadata`, `passkey-auth` |
| Shares | `share-access`, `validate-share`, `download-shared-file`, `url-resolve` |
| Developer API | `api-key-management`, `cloudbliss-api`, `webhook-dispatch` |
| Plans and money | `redeem-code`, `subscription-manager`, `validate-discount`, `paygate-webhook`, `paygate-proxy` |
| CLI | `cli-oauth`, `cli-totp`, `cli-operations` |
| AI and media | `gemini-api`, `squid-ai-chat`, `ink-ai`, `hls-generation`, `media-manifest`, `video-stream-url` |
| Import and migration | `start-migration`, `process-migration`, `start-cloud-import`, `migration-oauth` |
| Abuse and safety | the `kza-*` family (heartbeat, enforce, verdict, sentinel, oracle, phantom, swk) |

### Writing one

Start from a neighbouring function rather than from scratch, and keep the shape:

```ts
import { withPrelGateway, jsonResponse } from '../_shared/kza-prel.ts';

Deno.serve((req) => withPrelGateway(req, { functionId: 'my-function', operation: 'write' }, async (ctx) => {
  // ctx.userId is the verified caller; never trust a user id from the body
  return jsonResponse({ ok: true });
}));
```

- `withPrelGateway` resolves the function's `auth_level` from the `kza_prel_registry` table and validates the caller's token. Anonymous access is a deliberate registry decision, not a default.
- CORS is pinned to `APP_ORIGIN`. Do not widen it to `*`: any site holding a token could then read responses. Native and CLI clients are unaffected by CORS.
- Read request bodies with `readJsonLimited` from `_shared/body-limit.ts` so an oversized payload fails with 413 instead of exhausting memory.
- Return errors as JSON with a stable `code`. The client switches on the code; a bare 500 with an HTML body breaks it.
- Never log a token, a key, a password or a file's plaintext metadata.

### Deploying functions

Production deployment is the manual workflow `.github/workflows/supabase-deploy.yml` (`workflow_dispatch`), authenticated with a Supabase access token scoped to the one project. It runs migrations before functions, and can also delete a function by slug. Locally, `supabase functions deploy <name>` against your dev project.

## Reliability rules

- A function that writes must be safe to retry. Prefer an idempotency key or a unique constraint over "it will probably only run once".
- Background work (imports, HLS, email) records a job row with its state. Losing the HTTP connection must not lose the job.
- Anything billing-related recalculates from the database, not from the request.
- A webhook handler verifies its signature before parsing the body (`_shared/paygate-signature.ts`, `swk-verify.ts`), and answers 2xx only after the state change is committed.
- The invariant checks (`npm run check:e2e-invariants`, `npm run check:nextgen`) run in CI on every push. If they fail, the change is wrong, not the check.

## What not to do

- Do not add `SECURITY DEFINER` without an explicit `search_path` and a policy gate.
- Do not create an `anon` grant on anything that returns key material or another user's rows. If you believe you must, the allowlist file takes a reason and a review date, and a reviewer will ask why.
- Do not put service-role keys, project URLs with credentials, or webhook secrets in `VITE_*` variables.
- Do not test a migration on production.
