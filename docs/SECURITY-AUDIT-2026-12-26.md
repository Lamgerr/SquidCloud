# MEMORANDUM — Office of the Chief Security Officer

| | |
|---|---|
| **TO** | SquidCloud leadership, engineering, and — upon remediation — our users |
| **FROM** | Chief Security Officer |
| **DATE** | 26 December 2026 |
| **RE** | Security assessment of SquidCloud `13.0.106`: zero-knowledge posture, key custody, and production attack surface |
| **CLASSIFICATION** | Internal until P0 items are closed; publish the post-remediation version with `SECURITY.md` |

<span style="color:#dc2626"><strong>🔴 CRITICAL</strong></span> ·
<span style="color:#ea580c"><strong>🟠 HIGH</strong></span> ·
<span style="color:#ca8a04"><strong>🟡 MEDIUM</strong></span> ·
<span style="color:#2563eb"><strong>🔵 LOW</strong></span> ·
<span style="color:#16a34a"><strong>🟢 VERIFIED SOUND</strong></span>

---

## 1. My judgment, up front

I commissioned and have personally reviewed a deep audit of our production system: the full codebase, our Supabase project (advisors, live catalog and policy state, deployed-function inventory), and our Vercel project.<sup>1</sup> I will state the conclusion plainly:

<span style="color:#dc2626"><strong>We cannot currently claim zero-knowledge.</strong></span> For 2,457 files, the server holds the means to decrypt user content. For 2,524 files, the server can read filenames. For every screened upload, the server receives a plaintext content hash *before* encryption. Whatever our intentions, that is not zero-knowledge, and I will not sign my name to language that says otherwise.

Three further matters require immediate action: a confirmed privilege-escalation path that lets any user mint themselves admin, production signing/API secrets committed to our **public** repository, and a set of production Edge Functions — reachable by anyone, with no SquidCloud account at all — that range from an open proxy to an unauthenticated GitHub-token endpoint.

The core, however, is sounder than our November review suggested. Row-level security is enabled everywhere it matters, our most sensitive database functions are properly revoked, modern passkey verification is genuinely cryptographic, and new uploads can no longer escrow keys. We have a defensible foundation and an indefensible perimeter. This document records both, assigns each item an owner-level directive, and defines how I will verify closure.

## 2. Scope and method

I examined: (a) the repository statically — upload/encryption pipeline, vault and key derivation, diagnostics, webhook and screening flows, all 89 source-controlled Edge Functions' gatekeeping patterns; (b) production Supabase state via MCP — security/performance advisors, table/RLS/policy catalog, RPC privilege state, migration history, and the inventory and source of all 96 deployed functions; (c) Vercel via MCP — project configuration, environment inventory (names only; no values were retrieved), deployment history.

This was an evidence audit. We did not run live exploits against production, and we deliberately did not read secret values (see §9, Limitations). Where I say **CONFIRMED**, the code or the live catalog proves it. Where I say **UNVERIFIED**, I am flagging a risk I could not fully resolve from outside the secret store, and I have assigned it anyway.

**Inventory at audit time:** 2,881 files · 2,457 escrowed keys · 96 deployed functions (67 with platform JWT verification off; 61 PREL-registry rows; 37 deployed functions absent from the registry) · 142 `SECURITY DEFINER` functions callable by signed-in users · 0 tables with RLS disabled · 24 master keys (all at 100k KDF iterations) · 21 passkeys (19 legacy/unverified) · 0 Vercel environment variables declared.

---

## 3. Findings

### 🔴 CRITICAL — act now

**C1. Self-service admin promotion via `profiles` policies. <span style="color:#dc2626">CONFIRMED</span>**
Two permissive UPDATE policies govern a user's own profile row. The newer "restricted" policy pins `is_admin`/`is_premium` to current values; the older unrestricted one (`auth.uid() = id`, no column restriction) remains — and permissive policies combine with OR, so the restriction is void. No trigger intervenes. Any free account can set itself `is_admin=true` and inherit every admin policy, including read access to `squidcloud_b2_buckets` (B2 credentials at rest) — or set its own tier to enterprise.

> **Directive:** drop the unrestricted UPDATE policy this week. **Closure:** re-query `pg_policies`; the pinning policy must be the sole owner-update path, and I will re-test with a throwaway account.

**C2. Production secrets in a public repository. <span style="color:#dc2626">CONFIRMED</span>**
The Android release workflow contains the literal keystore password, the full signing keystore (base64), and a live Developer-API key. This repository is public. Treat all three as disclosed: the API key must be considered burned today, and anyone can produce correctly-signed builds.

> **Directive:** rotate the API key immediately; move signing material to Actions secrets; rotate the keystore password. The signing *key itself* can only be replaced at the cost of update trust for existing installs — I will bring leadership a migration plan rather than silently rotate. **Closure:** secret-scanner clean on HEAD and history note published internally.

**C3. Server-side key escrow remains operational for 2,457 files. <span style="color:#dc2626">CONFIRMED</span>**
`store-file-key` wraps raw file keys into `file_key_vault`; `file-key` unwraps them for the owner (ownership checks are correctly implemented in both — I verified). The wrapping key is real only if `SQUIDVEIL_MASTER_KEY` is set in the hosted environment; otherwise it is deterministically derived from the service-role key, meaning one secret stands between an attacker and 2,457 users' files. New uploads no longer escrow (v4/BYOK gate ✓), and zero files currently carry the legacy `managed_key` label — yet the vault rows persist and remain decryptable regardless of label. I could not confirm via MCP whether the strong key is configured; I am treating the fallback as live until proven otherwise.

> **Directive:** confirm/set `SQUIDVEIL_MASTER_KEY` in the Supabase dashboard today; inventory the 2,457 escrowed files and bring me a wind-down plan (re-encrypt under client-held keys or explicit user migration). **Closure:** dashboard evidence of the env var set + vault row count trending to zero.

**C4. `get-secret`: a retired function that used to hand out every secret. <span style="color:#dc2626">CONFIRMED (now stubbed)</span>**
The deployed function now returns 410 and its own comment admits it once leaked every function environment secret to any authenticated user. It is still deployed. I cannot bound the window during which it was live. Under my policy, the service-role key and every secret it coexisted with are presumed compromised until rotated — a conclusion the November review also reached and deferred. I am undeferring it.

> **Directive:** delete the function; rotate the service-role key and dependent function secrets. **Closure:** function absent from deployment inventory; rotation recorded.

**C5. `account-management`: unauthenticated GitHub-token IDOR. <span style="color:#dc2626">CONFIRMED</span>**
A deployed-only function (no source in this repo), reachable with the public anon key (the platform's JWT check accepts it), with **no session validation anywhere in its 18 KB of code**. It acts on a body-supplied `userId` using the service-role client to list/add/update/delete users' GitHub connections — the data model includes `github_token`. User UUIDs are broadly observable (share responses, storage paths). This is, in my assessment, the single most exploitable item in the estate.

> **Directive:** disable/delete immediately; advise affected users to rotate GitHub tokens. **Closure:** function gone; any rebuild requires session-bound identity and code review before redeploy.

### 🟠 HIGH — fix this cycle

**H1. Share passwords are bypassable by any signed-in user. <span style="color:#ea580c">CONFIRMED</span>**
`get_shared_file_info` (SECURITY DEFINER; anon revoked ✓) returns `shared_encryption_key` and file metadata to any `authenticated` caller who knows the share ID — with no password check in the function at all. The password gate in `share-access` is thereby optional. I regard a control that can be walked around as worse than none, because it manufactures false confidence.

> **Directive:** strip `shared_encryption_key` from the RPC (keys flow only through the password-verified path) or revoke EXECUTE entirely.

**H2. `api_admin_config` is readable by every signed-in user. <span style="color:#ea580c">CONFIRMED policy; contents UNVERIFIED</span>**
A SELECT policy with qual `true` for `authenticated` covers a 4-row `key/value` configuration table exposed through PostgREST. I deliberately did not read the values. Given that our sibling config store holds payment wallet rotations, I am directing a row-by-row review by the data owner and a policy reduced to `is_admin()` regardless of what the review finds.

**H3. Metadata is plaintext, at scale. <span style="color:#ea580c">CONFIRMED</span>**
2,524 of 2,881 files carry filenames (with type/size/chunk topology) in server-readable `tags` JSON. Our S-Hawk screening transmits filename + full plaintext SHA-256 (≤256 MiB) + MIME sniffing results to the server *before* encryption, and stores manifests for screened files. Object keys embed user/workspace/file IDs; migration imports embed original filesystem paths. Individually defensible; collectively they are a surveillance-grade metadata profile — flatly incompatible with the zero-knowledge position in §1.

> **Directive:** move filenames into encrypted metadata envelopes on the v4 path; hash-screen on-device where the verdict flow permits, and minimize manifest retention server-side. Until then, our external language must say "ciphertext at rest," not "zero-knowledge."

**H4. Debug functions in production. <span style="color:#ea580c">CONFIRMED</span>**
`pg-diag` and `pg-probe` exist only in the deployed bundle: JWT check off, gated by a hardcoded query-string secret, reading all `PAYGATE_WALLET_*` environment variables and returning a live payment token to the caller. `vault-probe` offers an unauthenticated (anon-key) oracle over production keyring encrypt/decrypt RPCs using the service client. `test-ping` is benign. `github-list-repos` is deployed but its source is unretrievable; the deployed `mcp` function likewise has no repo source. Shadow production code is unreviewable code.

> **Directive:** delete all five debug functions today; redeploy `mcp` and `github-list-repos` from source control or delete them. **Standing rule henceforth:** nothing reaches production that is not in this repository.

**H5. `url-resolve` is an anonymous open proxy. <span style="color:#ea580c">CONFIRMED</span>**
Registered `any` (anonymous). Its GET download action fetches **any URL with no validation** — no scheme check, no host check — follows redirects, and streams the response, with 120-second timeouts. POST validates only http/https. Anyone on the internet can route traffic and bandwidth through our egress and probe link-local/metadata targets from inside the runtime. We already own the correct countermeasure (`webhook-dispatch`'s private-IP/DNS SSRF guard); this function simply doesn't use it.

> **Directive:** require authentication immediately; apply the webhook-dispatch SSRF validation including re-checks after redirects.

### 🟡 MEDIUM — schedule within the quarter

- **M1 · Anonymous share-password oracle.** `validate-share` (anonymous) allows unlimited password guesses against `shares.access_code` with distinguishable 404/401/403 responses. `share-access` stands entirely outside the PREL gateway and also accepts the raw share secret in the password field. *Directive:* rate-limit both; review `access_code` entropy; bring `share-access` under the gateway.
- **M2 · AI quota has no gate.** `gemini-api`/`ink-ai` accept any authenticated user JWT with **no plan or credit check** in-function, spending our server-side AI key (16k-char prompts, 4096 output tokens/call). Any throwaway account can drain this. *Directive:* enforce `api_credits` checks server-side before generation.
- **M3 · Passkeys: the legacy majority is unverified.** 19 of 21 passkeys have no stored verifier; the legacy path accepts unbound challenges (`allowUnbound=true`) with email binding derivable from an attacker-supplied `userHandle`. It cannot yield a session (the link is emailed to the victim — I verified the OTP is never returned), so this is sign-in initiation/enumeration risk, not takeover. The modern verifier also never checks the UV flag, and registration stores a client-supplied JWK without proof of possession. 139 stale challenges accumulate from unauthenticated options calls. *Directive:* enforce UV; sunset legacy passkeys with re-enrollment; expire/clean challenges.
- **M4 · Vault KDF is weak and predictable.** Deterministic salt (`squidcloud-vault|${userId}` — a known quantity per user), PBKDF2 at 100k iterations for all 24 stored master keys (310k on the session path; OWASP guidance is 600k). A `master_keys` leak enables targeted offline brute force of vault passwords. Client-side in-memory-only key handling is correct. *Directive:* random stored salt + 600k iterations, with rewrap-on-unlock for existing vaults.
- **M5 · 142 SECURITY DEFINER functions accept signed-in callers.** Samples I read (`cancel_subscription`, `get_entity_notes`) authorize internally and are sound; the *pattern* — definer functions trusting caller-supplied user IDs across billing/credits/downloads — guarantees eventual IDORs without a systematic pass. 38 functions also run with mutable `search_path`. *Directive:* per-function authorization review; pin `search_path=''`.
- **M6 · Gate coverage is inconsistent.** 67 of 96 deployed functions have the platform JWT check off. The PREL registry (default `prel_only`, fail-closed ✓) covers 61; 4 are deliberately anonymous (`kza-heartbeat`, `serve-pdf`, `url-resolve`, `validate-share` — serve-pdf self-authenticates ✓) and 3 are `none` (enforce is read-only ✓; sentinel's write surface remains unverified by me). One environment flag, `KZA_PREL_ENABLED=false`, anonymizes every gateway function at once. *Directive:* registry completeness — every deployed function registered, every `any`/`none` justified in writing in this repo.
- **M7 · Platform hygiene.** Leaked-password protection is **off**; email OTP expiry exceeds one hour; Postgres `15.8.1.100` has pending security patches; `pg_net` sits in `public`. `send-beta-invite` lets any signed-in user send mail from our domain; automation notification URLs are fetched without SSRF checks (stored SSRF); `zip-upload` enqueues jobs with attacker-controlled storage paths consumed by `process-migration` (traversal unverified — review path joining). *Directive:* enable leaked-password protection, OTP ≤1h, schedule the Postgres upgrade.
- **M8 · res54 v2 is 128-bit in AES-256 clothing.** Legacy/BYOK-custom paths truncate the hex key to 32 chars (128 bits, zero-padded) — also true server-side in the Developer API. Not brute-forceable; still mislabeled. *Directive:* full-entropy keys on all paths that remain, and correct the label.

### 🔵 LOW / informational

Policy pile-up (189 multiple-permissive + 222 initplan advisor warnings — performance noise that concealed C1); `file-key` error oracle revealing secret-presence boolean; v3 deterministic IVs safe only while (key,index) never repeats, zero-IV unwrap fallback (fails closed); **migration drift** — 100+ applied versions remotely vs 6 files in this repo, so production schema is not reproducible from source (I consider this an auditability defect in its own right); **zero declared Vercel env vars** (root cause of the December bundle incident; client vars are now injected by workflow, server-side needs remain undeclared); third-party metadata leaks (Google Fonts/rsms.me, `*.inflate.live`, PayGate references embedding user IDs); unthrottled token compares in `backfill-*` (fail-closed ✓) and guessable shapes in `redeem-code`/`validate-discount` (tables currently empty).

---

## 4. What I verified as sound

Credit where due — these controls held up under direct inspection, and engineering should keep them:

- **RLS is enabled on every public table** (0 disabled, live catalog). 19 sensitive tables (keyring, provider vault, PREL HMAC keys, bug reports…) correctly run deny-all with **no policies**.
- The dangerous RPCs — `get_secret`, `kza_prel_*`, `create_file_record`, `get_file_for_share` — are revoked from **both** anon and authenticated.
- **No service-role material exists in client code** (grep-clean across `src/`, `public/`, root HTML); the bundle carries only the anon key.
- API keys and CLI device tokens are **SHA-256 hashed at rest** with scope checks; `file-key`/`store-file-key` ownership checks are correct; `cancel_subscription` authorizes internally.
- Modern WebAuthn verification checks challenge, origin, rpIdHash, user-presence and signature; the legacy path no longer returns OTPs to the caller.
- New uploads **cannot** escrow keys; the files bucket is private; bug-report diagnostics strip query *values*; CI invariants and the security audit are green.

## 5. Directives & remediation plan

| Phase | Actions | Verification I will require |
|---|---|---|
| <span style="color:#dc2626"><strong>P0 — immediately</strong></span> | C1 policy fix · C2 key rotation + secrets to Actions · C5 disable `account-management` · H4 delete debug functions · C4 delete `get-secret` stub | Re-queried catalogs; deployment inventory shows removals; scanner clean |
| <span style="color:#ea580c"><strong>P1 — this cycle</strong></span> | H1 RPC key strip · H5 auth+SSRF on `url-resolve` · H6 private bucket for private sites · H2 restrict `api_admin_config` · M1 throttling · M2 AI credit gates · C3 confirm/set `SQUIDVEIL_MASTER_KEY` | Live re-tests with throwaway accounts; advisor re-run |
| <span style="color:#ca8a04"><strong>P2 — this quarter</strong></span> | Escrow wind-down for 2,457 files · service-role rotation · M3 passkey sunset + UV · M4 KDF upgrade · M5 definer-function review · M8 full-entropy keys | Vault count → 0; rotation attestation; KDF params in catalog |
| <span style="color:#2563eb"><strong>P3 — discipline</strong></span> | Migration source-of-truth (export remote history) · registry completeness · platform hygiene (M7) · Vercel env declaration · external-claims correction until P2 closes | Fresh-clone rebuild test; registry↔deployment diff = ∅ |

Until P2 closes, **external zero-knowledge language is suspended**. Our accurate claim is: *ciphertext at rest, with client-held keys on v4/BYOK paths.* I will personally approve any change to that sentence.

## 6. Disclosure commitment

This assessment stays internal until P0/P1 close — the repository is public, and I will not publish a roadmap to our own vulnerabilities. At that point I will publish a revised version of this document alongside `SECURITY.md`, update `docs/SECURITY-MODEL.md` to match shipped reality, and report what changed and how I verified it. If evidence emerges that user data was accessed through C1/C5/H4-class issues, affected users will be notified on my signature, without waiting for legal review to complete first.

## 7. Limitations of this assessment

I did not run live exploits against production; several conclusions rest on code + catalog evidence (labelled CONFIRMED) rather than dynamic proof. I did not read `api_admin_config` values, any secret values, or the historical live window of `get-secret`; I did not exhaustively review all 142 definer functions, `kza-sentinel`'s full action surface, `webhook-dispatch` entry authentication, or `process-migration` path handling — each is flagged above with its residual uncertainty rather than silently assumed safe. Counts are point-in-time snapshots.

These findings are mine. The remediation is engineering's. The accountability for both is this office's.

<span style="color:#2563eb">— Office of the Chief Security Officer, SquidCloud</span>

---

## Remediation status — applied 2026-12-26

<span style="color:#16a34a"><strong>🟢 Fixed & verified live</strong></span>

- **C1** — unrestricted `profiles` UPDATE policy dropped (two more permissive duplicates found and removed); single pinning policy remains. Verified in live `pg_policies`.
- **C5 / H4 / C4** — `account-management`, `pg-diag`, `pg-probe`, `vault-probe`, `test-ping`, `get-secret`, `github-list-repos` deleted (96 → 89 deployed functions, verified via MCP inventory).
- **H1** — `get_shared_file_info` recreated without `shared_encryption_key`; EXECUTE revoked from `anon`/`authenticated`, granted to `service_role` only. Verified in live definition + ACL.
- **H2** — `Anyone can read admin config` policy dropped. Verified.
- **H5** — `url-resolve` now requires a signed-in user and validates every hop against private/link-local/CGNAT targets (DNS-resolved). Verified live: unauthenticated and anon-key calls return 401.
- **C2 (partial)** — Android workflow secrets moved to Actions secrets; literals removed from HEAD. The previously committed Developer-API key matches no active DB row (appears already dead); a fresh key must still be generated and stored as `SQUIDCLOUD_API_KEY`. **Git history still contains the old values — rotation, not scrubbing, is the remedy.**
- **M1/M2/M3/H6(code)** — share-guessing delay; share-secret-as-password fallback removed; AI credit gates (`check_api_credits` + best-effort deduct) on `gemini-api`/`ink-ai`; passkey UV enforcement, registration proof-of-possession, legacy unbound challenges rejected; `serve-site` path-traversal segments rejected. All deployed via workflow (runs 51979339199, 51980122864).
- **M4/M8** — PBKDF2 default raised 100k → 600k with stored-iteration sync on create and password-change; vault session derivation gains a random-salt v2 mode (provisioned on first unlock) with legacy decrypt fallback.
- **H3 (partial)** — SWK manifests no longer persisted server-side (hash/decision retained) in web and Developer-API paths.
- **C3 (prep)** — dual-KEK unwrap fallback shipped (`file-key`, provider vault): setting `SQUIDVEIL_MASTER_KEY` is now safe for existing wraps. <span style="color:#ca8a04"><strong>Owner action:</strong></span> set the secret in the Supabase dashboard (Edge Functions → Secrets, 64-char hex). Store-file-key already prefers it for new wraps.

<span style="color:#dc2626"><strong>🔴 Remaining — owner/dashboard actions</strong></span>

Service-role key rotation (dashboard) · Postgres patch upgrade (dashboard) · leaked-password protection + OTP ≤1h (Auth settings) · new `cb_` API key generation + `SQUIDCLOUD_API_KEY` Actions secret · keystore password/key rotation (needs `keytool`; new signing key breaks update trust — plan separately) · escrow wind-down for 2,457 files (client migration feature) · filename/metadata encryption envelopes (H3 architectural) · `pg_net` schema move after deployed-usage verification · migration-history export to close drift (L4) · `mcp` function source recovery into repo.

<sup>1</sup> Supabase and Vercel were assessed through their MCP interfaces against the production projects (`aouqcwbdoyrccjcrhzzi`, `cloudbliss-storage`); local analysis covered commit `20307678` and the deployed bundle `13.0.106`.
