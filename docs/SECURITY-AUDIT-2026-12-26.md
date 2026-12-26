# SquidCloud Security Audit — 2026-12-26

<span style="color:#dc2626"><strong>🔴 CRITICAL</strong></span> ·
<span style="color:#ea580c"><strong>🟠 HIGH</strong></span> ·
<span style="color:#ca8a04"><strong>🟡 MEDIUM</strong></span> ·
<span style="color:#2563eb"><strong>🔵 LOW</strong></span> ·
<span style="color:#16a34a"><strong>🟢 VERIFIED GOOD</strong></span>

| | |
|---|---|
| **Product version audited** | `13.0.106` (live bundle) |
| **Audit date** | 2026-12-26 |
| **Surfaces** | Local codebase (static) · Supabase via MCP (advisors, live catalog/policy queries, deployed-function inventory) · Vercel via MCP (env inventory, project, deployments) |
| **Method** | Code/policy evidence only. No live exploitation, no secret values read or reproduced in this document |
| **Status** | Findings only — no fixes applied yet |

---

## Executive summary

<span style="color:#dc2626"><strong>Bottom line:</strong></span> the database core is in decent shape (RLS everywhere, sensitive RPCs revoked, modern passkey verification is real), but the **zero-knowledge claim is currently contradicted by the product itself**: the server holds decryptable keys for 2,457 files, plaintext filenames for 2,524 files, and pre-encryption content hashes for screened uploads. On top of that there is one confirmed privilege-escalation path, production signing/API secrets committed to a **public** repository, and several Edge Functions that anyone on the internet can call directly — including one unauthenticated GitHub-token IDOR and one open proxy.

<span style="color:#ca8a04"><strong>Honest claim today:</strong></span> *"ciphertext at rest; client-held keys on the v4/BYOK paths"* — not *"only you can decrypt."*

### Inventory snapshot

| Metric | Value |
|---|---|
| Files in production DB | 2,881 (tags plaintext filename: **2,524**) |
| Server-escrowed file keys (`file_key_vault`) | **2,457** |
| Edge functions deployed / in repo | 96 / 89 |
| Deployed with platform JWT check off | **67** |
| PREL registry rows | 61 (`jwt` 47 · `hmac` 6 · `any` 4 · `none` 3 · `api_key` 1) |
| Unregistered deployed functions | 37 |
| SECURITY DEFINER functions callable by signed-in users | 142 |
| Tables with RLS disabled | **0** <span style="color:#16a34a">🟢</span> |
| Master keys stored | 24 (all at 100k KDF iterations) |
| Passkeys enrolled | 21 (19 legacy/unverified) |
| Vercel project env vars | **0** |

---

## 🔴 CRITICAL

### C1 — Any user can promote themselves to admin/premium (`profiles` policies) <span style="color:#dc2626">● CONFIRMED</span>

`profiles` has two permissive UPDATE policies for the owner: the old unrestricted one and a newer `(restricted)` one that pins `is_admin`/`is_premium` to their current values. Permissive policies are **OR-combined**, so the unrestricted policy nullifies the restriction. No trigger blocks column changes. Any free account can `PATCH` its own profile with `{"is_admin": true, "tier": "enterprise"}` and inherit every admin policy — including `squidcloud_b2_buckets`, whose rows contain B2 access keys.

**Fix:** drop the unrestricted UPDATE policy; keep only the restricted one.

### C2 — Signing keystore + API key committed to a public repo <span style="color:#dc2626">● CONFIRMED</span>

`.github/workflows/build-squidcloud-android-apk.yml` contains literal keystore password, key alias, the full keystore as base64, and a live `cb_…` Developer API key. Repo visibility is `public`. Anyone can sign Android builds with the app identity and spend that API key's scopes.

**Fix:** rotate the `cb_` key; move signing secrets to real Actions secrets; rotate the keystore password (a new signing *key* breaks update trust for existing installs — plan separately).

### C3 — Live server-side key escrow for 2,457 files <span style="color:#dc2626">● CONFIRMED</span>

`store-file-key` wraps raw file keys into `file_key_vault`; `file-key` unwraps and returns plaintext to the owner (owner check ✓). The wrapping key (KEK) comes from `SQUIDVEIL_MASTER_KEY` if set, **otherwise it is derived deterministically from the service-role key alone** — the same fallback exists for storage-provider credentials (`_shared/provider-vault.ts`). Whether the env var is set in the hosted project cannot be seen via MCP. If it is unset, service-role key + database dump = offline decryption of every escrowed file. New uploads are correctly gated to v4/BYOK (no *new* escrow), but the 2,457 existing keys remain server-decryptable.

Note: 0 files are currently labeled `managed_key` and 0 labeled `e2e_v4` (1,776 empty label, 1,105 `sha256:*`) — vault rows outlive their labels.

**Fix:** set a real `SQUIDVEIL_MASTER_KEY`, rotate the service-role key (see C4), and plan vault wind-down/migration for legacy files.

### C4 — `get-secret` historically leaked every function secret <span style="color:#dc2626">● CONFIRMED (now stubbed)</span>

The deployed `get-secret` function is now a 410 stub whose own comment states it previously leaked every `Deno.env` secret to any authenticated user. It is still deployed. The exposure window can't be established from outside; combined with the deferred service-role rotation from the November review, the service-role key should be treated as compromised.

**Fix:** delete the function; rotate the service-role key and all function secrets it protected.

### C5 — `account-management`: unauthenticated GitHub-token IDOR <span style="color:#dc2626">● CONFIRMED</span>

Deployed-only function (not in repo), platform `verify_jwt=true` — which the **public anon key satisfies** — and the source contains no session check at all. It accepts `{action, userId}` from the body and runs list/add/update/delete of GitHub accounts through the service-role client; the data model includes `github_token`. Anyone with the anon key and a victim UUID (UUIDs appear in share responses and storage paths) can enumerate/manage victims' GitHub connections.

**Fix:** delete or rebuild with session-bound identity; treat stored GitHub tokens as exposed until rotated by users.

---

## 🟠 HIGH

### H1 — Share password bypass via `get_shared_file_info` <span style="color:#ea580c">● CONFIRMED</span>

The RPC (SECURITY DEFINER, executable by any `authenticated` user; anon revoked ✓) returns `shared_encryption_key`, file name/type/size and owner — with no password parameter. Anyone with a free account and a share ID gets the wrapped key directly, bypassing the password flow in `share-access`. (Share IDs are unguessable; the bypass needs link possession, which is exactly who the password is meant to gate.)

**Fix:** revoke EXECUTE for `authenticated`, or remove `shared_encryption_key` from the RPC so keys only flow through the password-verified path.

### H2 — `api_admin_config` readable by all signed-in users <span style="color:#ea580c">● CONFIRMED policy / contents not inspected</span>

Policy `Anyone can read admin config` grants SELECT with qual `true` to `authenticated`. Table: `key/value(jsonb)`, 4 rows, exposed via PostgREST. Contents were deliberately not read for this audit. The sibling `system_config` (unexposed `squidveil` schema) holds payment wallet rotations per repo docs — if any of those 4 rows are similarly sensitive, this is a secret leak to every account holder.

**Fix:** restrict SELECT to `is_admin()`; review the 4 rows in the dashboard.

### H3 — Plaintext metadata contradicts zero-knowledge <span style="color:#ea580c">● CONFIRMED</span>

- **2,524 / 2,881 files** store `fileName` (+ type/size/chunk paths) in plaintext `files.tags` JSON.
- **S-Hawk screening sends filename + full plaintext SHA-256 (files ≤256 MiB) to the server before encryption**; 54 manifests are stored server-side. A plaintext hash enables server-side dictionary matching against known files.
- B2 object keys embed `userId/workspaceId/fileId`; migration-import rows embed **full original file paths** in `storage_path`.
- Developer-API uploads: server-generated `encryption_key` persisted in `upload_sessions` and stamped into file tags (`cloudbliss-api/handlers.ts`) — API files are server-decryptable by construction.

### H4 — Deployed-only debug functions in production <span style="color:#ea580c">● CONFIRMED</span>

96 deployed vs 89 in repo. `pg-diag` and `pg-probe` exist only in the deployed bundle: platform JWT check off, gated by a hardcoded query-string secret, reading all `PAYGATE_WALLET_*` env vars and returning a live `payment_token` to the caller. `vault-probe` (anon-key reachable) exercises service-role keyring encrypt/decrypt RPCs unauthenticated. `test-ping` is harmless. `github-list-repos` is deployed but its source can't even be retrieved ("missing metadata"); the deployed `mcp` function (API-key auth looks sound) likewise has no repo source.

**Fix:** delete `pg-diag`, `pg-probe`, `vault-probe`, `test-ping`; redeploy `github-list-repos`/`mcp` from source or delete.

### H5 — `url-resolve`: anonymous open proxy / SSRF <span style="color:#ea580c">● CONFIRMED</span>

PREL registry level `any` (anonymous). `GET ?action=download&url=…` fetches **any URL with no validation** (POST validates only the scheme), follows redirects, streams the body back, 120 s timeouts. Anyone can proxy traffic and bandwidth through your Supabase egress and probe link-local/metadata targets from the runtime. `webhook-dispatch` already contains a proper SSRF guard (private-IP/DNS checks) — reuse it.

**Fix:** require auth; validate resolved IPs against private/link-local ranges, re-check after redirects.

### H6 — Private site files live in a public bucket <span style="color:#ea580c">● CONFIRMED bucket flag</span>

`serve-site` correctly refuses non-`live` publications and redirects `private` ones — but the objects sit in `squid-sites`, which is `public=true`. Private-site files are therefore downloadable via public storage URLs at guessable paths (`<slug>/index.html`). Publication visibility is cosmetic while the bucket stays public. `filePath` segments are also joined unsanitized (`..` traversal within the bucket).

**Fix:** move private-site objects to a private bucket and serve via signed URLs; normalize paths.

### H7 — Developer API is not end-to-end encrypted <span style="color:#ea580c">● CONFIRMED</span>

See H3: `cloudbliss-api` generates the chunk key server-side, stores it in `upload_sessions.encryption_key`, returns it to the API client, and stamps it into the file's tags JSON on completion. Any E2E claim must explicitly exclude Developer-API uploads, or the flow must change to client-generated keys (vault-wrapped).

---

## 🟡 MEDIUM

### M1 — Anonymous share-password oracle <span style="color:#ca8a04">● CONFIRMED</span>

`validate-share` (registry `any`) compares the supplied password to `shares.access_code` with **no rate limiting** in code, and returns distinguishable 404/401/403 responses (share enumeration + password guessing). `share-access` also stands outside the PREL gateway entirely (no registry row) and **accepts the raw share secret in the password field**. Throttle both; check `access_code` generation entropy.

### M2 — AI endpoints have no quota gate <span style="color:#ca8a04">● CONFIRMED</span>

`gemini-api` (and `ink-ai` by pattern): any signed-in user (PREL `jwt` accepts any valid user JWT) can invoke directly with your server-side `GEMINI_API_KEY` — 16k-char prompts, up to 4096 output tokens — with **no plan/credit check in the function**, despite `api_credits` tables existing. `squid-ai-chat` merely forwards upstream 429/402. This is a direct cost-drain vector: curl with a throwaway account.

### M3 — Passkeys: legacy majority unverified, UV flag unchecked <span style="color:#ca8a04">● CONFIRMED</span>

Modern path verifies correctly (challenge, origin, rpIdHash, UP flag, signature). But **19 of 21 enrolled passkeys have no stored public-key verifier** and fall into the legacy path: `isBoundAuthenticationChallenge(..., allowUnbound=true)` accepts challenges with no bound email, and the binding email can be derived from an attacker-supplied `userHandle`. Containment: the resulting magic link is *emailed to the victim*, never returned — so this is unauthenticated sign-in initiation (email bombing/enumeration, needs the credential ID), not takeover. Additionally: `verifyAssertion` never enforces the UV flag (0x04) despite `userVerification: 'required'`; `register_verify` stores a client-supplied JWK with no proof of possession or attestation binding. `passkey_challenges` holds 139 lingering rows (unauthenticated inserts via `auth_options`, no cleanup visible).

### M4 — Vault KDF: deterministic salt, low iterations <span style="color:#ca8a04">● CONFIRMED</span>

`zk-vault-session.ts`: PBKDF2 salt is the constant `squidcloud-vault|${userId}` (predictable — per-user precomputation), session path 310k iterations, while **all 24 `master_keys` rows store 100,000 iterations** (OWASP currently recommends 600k for PBKDF2-HMAC-SHA256). Combined with a leaked `master_keys` dump, weak vault passwords are offline-brute-forceable. (Client-side key-in-memory-only handling is correct ✓.)

### M5 — 142 SECURITY DEFINER functions callable by signed-in users <span style="color:#ca8a04">● PATTERN CONFIRMED, samples pass</span>

Spot-checks passed (`cancel_subscription` self/admin-checks internally ✓, `get_entity_notes` filters by `auth.uid()` ✓, `adjust_bucket_usage` is trigger-only). But the pattern — `SECURITY DEFINER` + caller-supplied `p_user_id/user_id` parameters across billing/credits/download checks — is exactly where IDORs hide; `check_download_allowed` returns tier/limit info even to anonymous callers. 38 functions also have mutable `search_path` (including share functions). Needs a per-function authorization pass; do not trust the advisor's "warning ×142" as either clean or broken without it.

### M6 — Gate coverage gaps across the function fleet <span style="color:#ca8a04">● CONFIRMED</span>

67 of 96 deployed functions have the platform JWT check off. The PREL registry compensates for **61** of them (47 `jwt`, 6 `hmac`, 1 `api_key`) and fails closed (`prel_only`) for gateway-wrapped unregistered ones — but **4 functions are anonymous by registry design** (`kza-heartbeat`, `serve-pdf`, `url-resolve`, `validate-share`; serve-pdf self-authenticates ✓, the rest are H5/M1) and **3 are `none`** (`get-app-updates`, `kza-enforce`, `kza-sentinel` — enforce is read-only/fail-open ✓, sentinel's write surface unverified). Footgun: setting `KZA_PREL_ENABLED=false` turns **every** gateway function anonymous simultaneously.

### M7 — Auth & platform hygiene <span style="color:#ca8a04">● CONFIRMED (advisor)</span>

Leaked-password protection **disabled** (HaveIBeenPwned check off) · email OTP expiry **>1 hour** · Postgres `15.8.1.100` has pending security patches · `pg_net` extension installed in `public` schema. Also: `send-beta-invite` accepts any user JWT (authenticated email-spam vector); `squid-automation-engine` fetches user-configured notification URLs server-side with no SSRF guard (stored SSRF by signed-in users; its internal service-bearer path is properly scoped ✓); `zip-upload` enqueues migration jobs with an attacker-controlled `storagePath` consumed by `process-migration` (extraction traversal unverified — review path joining).

### M8 — res54 v2 key truncation vs "AES-256" label <span style="color:#ca8a04">● CONFIRMED</span>

v2/BYOK-custom paths derive the AES key as `hexString.slice(0,32).padEnd(32,'0')` — **128 bits of entropy** in a 256-bit costume (server-side API crypto in `cloudbliss-api` does the same). Not brute-forceable, but the strength claim should match the math. (`generateEncryptionKey` itself uses secure randomness ✓.)

---

## 🔵 LOW / INFO

| # | Finding | Note |
|---|---|---|
| L1 | 189 multiple-permissive-policy + 222 RLS-initplan advisor warnings | Performance noise — but the policy pile-up is what hid C1 |
| L2 | `file-key` error responses reveal whether `SQUIDVEIL_MASTER_KEY` is set | Owner-only; tiny oracle |
| L3 | v3 deterministic IVs (HKDF-derived) + zero-IV unwrap fallback | IV uniqueness holds only while (fileKey, index) never repeats; zero-IV fallback fails closed (GCM tag) — correctness, not a leak |
| L4 | **Migration drift**: 100+ applied versions remotely vs 6 files in repo `supabase/migrations/` | Prod schema is not reproducible from the repo; audit/rebuild gap |
| L5 | Vercel project has **zero env vars** | Root cause of the 2026-12-26 broken-bundle incident (now mitigated in-workflow); `/api` routes reference no env at all — future server secrets will silently no-op |
| L6 | Third-party metadata leaks | Google Fonts/rsms.me in CSP (IP+UA to Google per load), `*.inflate.live` in `connect-src`, PayGate order refs embed `userId` |
| L7 | `backfill-*` admin jobs | Fail-closed env tokens ✓, but unthrottled string compare; `redeem-code`/`validate-discount` are guessable-oracle shaped (tables currently empty) |
| L8 | Duplicate index on `share_audit_logs` | Perf only |

---

## 🟢 Verified good

| Control | Evidence |
|---|---|
| RLS enabled on **every** public table | Live catalog query: 0 tables with RLS disabled |
| Sensitive RPCs revoked from anon **and** authenticated | `get_secret`, `kza_prel_*`, `create_file_record`, `get_file_for_share` all `false/false` |
| Deny-all tables correct | 19 RLS-on/no-policy tables incl. `security_keyring`, `storage_provider_vault`, `kza_prel_hmac_keys`, `bug_reports` |
| No service-role material in client code | Grep clean across `src/`, `public/`, `index.html` |
| `files` bucket private; wallet links owner-only | Live bucket/policy check |
| API keys & CLI device tokens hashed at rest | SHA-256 lookup in `cloudbliss-api`/`squidfs-bridge`/`mcp`/`file-key` |
| Owner checks in key functions | `store-file-key` / `file-key` verify `files.user_id` before wrap/unwrap |
| Modern WebAuthn verification | Challenge/origin/rpIdHash/UP/signature enforced in `passkey-auth/verify.ts` |
| New uploads cannot escrow | `canStartUpload`: v4 (unlocked vault) or BYOK only |
| Diagnostics don't leak query values | Query-string *keys* only, never values (`diagnostics.ts`) |
| `emit-signal` pattern | Allowlisted types, recipient forced to caller — textbook |
| HMAC media streaming | Signature + expiry verified in `video-stream-proxy` |
| CI gates green | E2E invariants + security audit passing (run 51964955183) |

---

## Remediation roadmap (suggested order)

| Phase | Items | Effort |
|---|---|---|
| <span style="color:#dc2626"><strong>P0 — stop the bleeding</strong></span> | C1 drop unrestricted `profiles` UPDATE policy · H4/C4 delete `pg-diag`, `pg-probe`, `vault-probe`, `test-ping`, `get-secret` · C5 delete/rebuild `account-management` · C2 rotate `cb_` key, move signing secrets to Actions secrets | Hours |
| <span style="color:#ea580c"><strong>P1 — close the gates</strong></span> | H1 strip `shared_encryption_key` from RPC · H5 auth + SSRF-guard `url-resolve` · H6 private bucket for private sites · H2 restrict `api_admin_config` · M1 throttle `validate-share`, gateway `share-access` · M2 credit-gate AI functions | Days |
| <span style="color:#ca8a04"><strong>P2 — crypto & escrow wind-down</strong></span> | C3 set `SQUIDVEIL_MASTER_KEY` + rotate service-role key · migrate/relabel the 2,457 escrowed files (v4 re-upload path) · M3 sunset legacy passkeys + enforce UV · M4 random salt + 600k iterations with rewrap-on-unlock · M8 full-entropy v2 keys | Weeks |
| <span style="color:#2563eb"><strong>P3 — hygiene</strong></span> | M5 per-function authz pass over 142 definer RPCs · M6 registry completeness (target: every deployed function registered, zero `any`/`none` without written justification) · M7 leaked-password protection, OTP ≤1h, Postgres upgrade, move `pg_net` · L4 migration source-of-truth (export remote history into repo) · L5 declare Vercel env vars properly | Ongoing |

## Appendix — evidence notes & caveats

- **Not inspected (deliberate):** contents of `api_admin_config` rows; live `SQUIDVEIL_MASTER_KEY` presence (dashboard-only); historical live window of `get-secret`; `webhook-dispatch` entry auth (below the reviewed head); `kza-sentinel` deeper actions; `process-migration` extraction path joining; per-function review of all 142 definer RPCs and all 96 functions (samples + pattern greps instead). No secret values were read, printed, or reproduced in this document — including the committed secrets in C2 and the query-string secrets in H4, referenced by location only.
- **Counts** are live-DB snapshots at audit time and will drift.
- Prior related document: `docs/superpowers/specs/2026-11-26-file-pipeline-security-review.md` — several of its P0s are fixed (passkey OTP handout, anon share RPC, `create_file_record` grants); escrow, KDF salt/iterations, and metadata exposure remain open as detailed above.
