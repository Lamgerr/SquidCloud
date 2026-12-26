# SquidCloud — next-generation backend blueprint

| | |
|---|---|
| **Version** | 1.0 — 26 December 2026 |
| **Answers** | `NEXTGEN-SECURITY-FILESYSTEM-PROMPT.txt` (ten pillars, nine output requirements) |
| **Companion** | `SECURITY-AUDIT-2026-12-26.md` — F1–F7 are the inputs this design eliminates |
| **Reference code** | `supabase/functions/_shared/squidcap.ts` + `.test.ts` (SquidCap v1, 13 vectors, green) |
| **Schema draft** | `docs/sql/nextgen-schema.sql`, registry `docs/sql/definer-registry.tsv` |
| **CI** | `scripts/check-nextgen-invariants.mjs` (`npm run check:nextgen`) |

The invariant everything below serves, stated once and never softened:

> **The backend never holds plaintext, a plaintext-equivalent key, or a
> dictionary-usable plaintext hash.** A full compromise of the database, the
> buckets, the logs, the CI, and the source yields ciphertext plus a minimized,
> padded metadata shell — and any tampering with what it returned is detectable
> by the client after the fact.

Where the brief asks for frontier techniques, this document prices them and
refuses the ones that do not pay. Section 12 is the ledger of refusals.

---

## 1. Architecture overview

```
                       ┌───────────────────────────────────────────┐
   web / mobile / CLI  │ client (the vault — holds every key)      │
   ─────────────────── │  • Argon2id(password) → VRK               │
                       │  • per-file CK, per-chunk AES-256-GCM     │
                       │  • manifest encryption, blind indexes     │
                       │  • WebAuthn UV, device keypair            │
                       └───────┬───────────────────────┬───────────┘
                               │ metadata + caps       │ chunk bytes
                               │ (TLS, SquidCap)       │ (presigned, direct)
                    ┌──────────▼──────────┐   ┌────────┴──────────────┐
                    │ API plane (Deno)    │   │ object storage        │
                    │  gateway · shares   │   │ B2 / S3 / R2 / GCS    │
                    │  keys · screening   │   │ opaque chunk_tags     │
                    │  workers · webhooks │   └────────┬──────────────┘
                    └──────────┬──────────┘            │
                    ┌──────────▼──────────┐   ┌────────┴──────────────┐
                    │ Postgres (Supabase) │   │ transparency log      │
                    │ opaque metadata,    │   │ hash chain + signed   │
                    │ RLS, definer reg.   │   │ checkpoints (Ed25519) │
                    └─────────────────────┘   └───────────────────────┘
```

Three planes, one rule each:

| Plane | Holds | Must never hold | Enforced by |
|---|---|---|---|
| Metadata (Postgres) | opaque blobs, HMAC tags, padded counters, policy rows | names, paths, plaintext hashes, user↔object links beyond an HMAC scope | schema lint (§11), RLS, §4 |
| Bytes (object storage) | ciphertext chunks keyed by HMAC tag | user ids, paths, sizes beyond a class | key format §5.1, server-side size-class check |
| Trust (Edge Functions) | policy decisions, capability minting | long-lived keys, plaintext, content descriptors | SquidCap, registry, §6 |

### 1.1 The ten pillars as one system

| Pillar | Owns | Fails if |
|---|---|---|
| 1 Identity | who a token speaks for, device binding, revocation | a token outlives its device or session |
| 2 Data | the schema's silence about content | any column becomes a content oracle |
| 3 Storage | chunk addressing, dedup, erasure, GC | keys or refcounts leak structure |
| 4 API | admission, SSRF, idempotency | any fetcher bypasses the pipeline |
| 5 Sharing | key release after a gate, revocation bounds | a gate becomes optional |
| 6 Abuse | metering on ciphertext, economics of a throwaway account | free tier is cheaper to attack than to defend |
| 7 Observability | what may be logged | logs reconstruct a user's files |
| 8 Ops | secrets, CI, migrations, restore | drift, or a committed secret |
| 9 Privacy | erasure/export over opaque data | erasure needs the plaintext |
| 10 Noising | padding, batching, migration | overhead buys nothing measurable |

Pillars are coupled by three contracts: **SquidCap** (1↔4↔5), **manifest
envelopes** (2↔3↔10), **audit chain** (2↔7↔8). Breaking any one degrades the
other two, which is why they get byte-level specs in §7.

---

## 2. Request lifecycles — what the server learns at each hop

Notation: **L** = learns, **∅** = cannot learn.

### 2.1 Login (passkey)

```
client                          gateway                     postgres
  │ POST /auth/passkey/options   │                            │
  │  (email or usernameless)     │──challenge insert (60s TTL)─▶│
  │◀── challenge, rpId ──────────│   L: a sign-in was attempted │
  │                              │      ∅: whether the account  │
  │ WebAuthn assert (UV,         │      exists (uniform reply)  │
  │  resident key, device sig)   │                            │
  │ POST /auth/passkey/verify ──▶│ verify: single-use challenge,│
  │                              │  origin, rpIdHash, UP+UV,    │
  │                              │  signature, counter          │
  │◀── access(10m) + refresh ────│ L: credential id, AAGUID     │
  │     + SquidCap(dev=…)        │ ∅: VRK, vault password       │
```

### 2.2 Upload

```
1  client: FastCDC → chunks → AES-256-GCM(CK, nonce_i, AAD=i||object_h)
2  client: manifest {name,size,mime,chunk_tags[],lineage} → AES-GCM(MK)
3  client: chunk_tag_i = HMAC-SHA256(K_conv, plaintext_chunk_i)[0:16]
4  client → gateway: POST /uploads/init
      L: a file of size class 5 with 37 chunks exists for this session
      ∅: name, type, content, key
5  gateway: quota check (padded bytes), tenant-scoped dedup probe,
      mint SquidCap(aud=presign, ops=[put], path<=sess/x, size<=Σ, idx<n, nonce=…)
6  gateway → client: [{url_i, sig_i}] shuffled, plus tags already present
7  client → B2 directly: PUT ciphertext (or skip on dedup hit + PoP)
8  client → gateway: POST /uploads/commit {manifest_ct, receipts[]}
9  gateway: audit_log append {event: object.created, object_h, size_class}
```

Server learns: chunk count, size class, dedup hits, timing. It cannot learn the
name, the type (beyond an optional delivery class), the content, or the key.
**F3 is dead here**: the plaintext hash never leaves step 1 — dedup runs on a
keyed tag under a tenant convergence key the server cannot invert.

### 2.3 Download

```
1  client → gateway: POST /objects/{object_h}/open   (SquidCap aud=file-key)
2  gateway: ownership by HMAC scope → wrapped CK only
3  gateway: presign GETs for chunk_tags (batch, shuffled, 5 min)
4  client ← B2: ciphertext; MAC-verify per chunk; AEAD-tag check on manifest
5  on failure: report {chunk_tag, receipt, expectation} → outage vs tamper
```

### 2.4 Share open (password gate)

```
1  recipient → gateway: GET /s/{share_h}   (anonymous, Privacy Pass token)
2  gateway: policy row (expiry, caps, attempts) → OPAQUE registration record
3  client ⇄ server: OPAQUE 2-round handshake (server OPRF duty)
      L: an attempt happened, success/fail, attempt count
      ∅: the password; the stored record is not offline-crackable
4  on success: release wrapped CK bound to a single-use session nonce
5  burn-after-read: destroy manifest + wrapped key, append attestation
```

Server learns attempt counts and release time; it cannot learn the password and
holds no verifier that permits offline cracking. H1 cannot recur: no RPC returns
a share key outside this path.

---

## 3. Pillar 1 — identity & access backbone

### 3.1 WebAuthn policy

| Aspect | Decision | Cost | Residual |
|---|---|---|---|
| User verification | `UV=required` on every assertion, modern and legacy | one biometric per login | none material |
| Challenge store | `webauthn_challenges` row, TTL 60 s, single-use, bound to a pre-session cookie; sweeper every 60 s; alert if backlog > 1 000 | one row per attempt | replay impossible |
| Attestation | `none` for users (privacy); `packed` + AAGUID allowlist for admin keys | admin ceremony friction | user attestation cannot prove key type — accepted |
| Registration proof | server nonce signed by the new credential *before* the JWK is stored (fixes M3) | one extra assertion | none |
| Legacy passkeys | 19 unverified records flagged; forced re-enrollment at next login; unbound challenges rejected | support load for ~19 users | old devices must re-enroll |
| Counter | monotonic check; a decrease revokes the credential and notifies | none | cloned authenticators detected on use |

### 3.2 Session, device, revocation

Access token: 10 min, carries `sub`, `sid`, `dev`, `acl_epoch`. Refresh: 30 days,
**rotating with reuse detection** — a family id is stored, and presenting a
consumed token revokes the family and emails the user.

Device enrollment: client generates a non-extractable P-256 key (WebCrypto) or
Secure Enclave key (mobile), signs the enrollment nonce, server stores the public
key + SHA-256 thumbprint. Every capability minted afterward carries
`dev=<thumbprint>`, so a stolen bearer token is useless without the device key.

Revocation that actually cuts access — three independent levers:

1. `devices.revoked_at` → gateway cache (5 s) rejects the `dev` caveat.
2. `sessions.revoked_at` → `revokedSession` callback inside verify (§7.1).
3. `acl_epoch` bump on role change → tokens with a lower epoch are rejected.

Lost device: the attacker needs the device *and* its key; with the token alone
they have ≤ 10 minutes and cannot satisfy `dev`. Refresh tokens are bound to
`device_h`, so a copied refresh token alone does not mint.

### 3.3 Capability tokens — SquidCap v1 (implemented)

`supabase/functions/_shared/squidcap.ts` ships the PREL successor: a
macaroon-shaped HMAC chain, stateless at the edge, attenuable by holders.

- **Mint** (server, root key per environment): claims `{v, iss, sub, sid, aud,
  ops[], nb, exp, dp, cvt[]}`, tag = HMAC chain.
- **Attenuate** (holder, no key): `tₙ₊₁ = HMAC(tₙ, caveat)` — a share service or an
  automation narrows a token but can never widen or re-root it.
- **Verify** (function): recompute chain, constant-time compare, then evaluate
  caveats: `op=`, `aud=`, `exp<=`, `size<=`, `idx<`, `path<=`, `dev=`, `depth<=`,
  `nonce=`. TTL ≤ 300 s, depth ≤ 4, ≤ 16 caveats. `nonce=` caveats are redeemed
  once against a 5-minute TTL set for irreversible acts (key release, delete,
  burn-after-read).

Why not JWT: JWTs cannot be attenuated without the signing key, so every
delegated action needs a round trip to us — reintroducing the central minting
oracle the audit's F4/F5 pattern exploited. Costs of the choice: tokens are opaque
to intermediaries, and revocation is TTL-bounded, which is why `revokedSession`
is a mandatory verify callback with a 5-second cache.

Registry: `cap_registry(function_id, level, allowed_ops[], max_ttl, justification,
owner)`. CI fails when (deployed − registry) ≠ ∅, or when any `any`/`none` row
lacks a `JUSTIFICATION:` line in-repo. No environment flag may ever anonymize the
estate again (`KZA_PREL_ENABLED=false` is removed in P1).

### 3.4 API keys, admin plane, anonymous access

- API keys: `cb_` + 32 random bytes, SHA-256 at rest, scopes, per-key hourly
  budget, 7-day rotation overlap, `last_used_day` (day granularity — no usage
  graph). A key can never mint a SquidCap wider than its own `ops`.
- Admin plane: separate hostname, hardware key with `packed` attestation +
  AAGUID allowlist, every action mirrored to the transparency log with actor
  hash. Break-glass: sealed envelope split 2-of-3 between officers; opening it is
  logged and pages the other two.
- Anonymous-but-rate-limited: **Privacy Pass** blind signatures (RSA-2048,
  ~1 ms per issuance). A token is earned by a 2-second PoW or an attested build
  and is unlinkable at redemption: 1 token = 10 share-landing requests. Rejected
  alternative: IP reputation (breaks privacy, breaks CGNAT users).

---

## 4. Pillar 2 — the data layer

### 4.1 Philosophy

A reviewer must be able to run `psql` against production and find no column that
names a file, folder, path, tag, or content. That is the test; the schema passes
it by construction (`docs/sql/nextgen-schema.sql`).

| Store | Content | Why it must exist |
|---|---|---|
| `objects` | `object_h` (HMAC), owner scope, `size_class`, `n_chunks`, `state` | quota, presigning, GC |
| `manifests` | ciphertext envelope + `manifest_h` + version | the client's index |
| `object_chunks` | `(chunk_tag, object_h, idx, bytes_padded)` | refcount, dedup, repair |
| `shares` | policy only (`expires_at`, `max_downloads`, `gate_kind`) | enforcement without content |
| `grants` | `(workspace_h, member_h, role_code, epoch)` | blind ACL enforcement |
| `audit_log` | hash-chained events | tamper evidence |

### 4.2 Column discipline

The lint (`npm run check:nextgen`) greps the schema for forbidden columns — any of
`name`, `filename`, `path`, `mime`, `sha256`, `email`, `ip`, `user_agent` — and
fails. Sizes exist only as `size_class` (0–7) and `bytes_padded` (seven fixed
classes). Delivery type is stored as object metadata at PUT, never in the DB, so
presigned GETs get a `Content-Type` without the DB ever knowing a filename.

### 4.3 SECURITY DEFINER governance

Allowed only when all four hold: pinned `search_path`, identity from `auth.uid()`
(never a caller-supplied `user_id`), a row in `docs/sql/definer-registry.tsv` with
a one-line justification, and a CI diff of `pg_proc.prosecdef` against that file.
38 functions today run with a mutable `search_path`; the lint makes that a build
failure rather than a finding.

### 4.4 Multi-tenancy

Workspace is the isolation unit. `member_h = HMAC(workspace_key, user_id)` lets the
server enforce "this token's member_h is in grants" without learning who the
member is or that two workspaces share one. Cross-tenant impossibility at the
schema level: every tenant-scoped table carries `workspace_h` in its key or RLS
predicate, with an FK to `workspaces`.

### 4.5 Tamper-evident audit log

Append-only, hash-chained (`hash_n = SHA-256(prev_hash || seq || at || kind ||
payload_h)`), checkpointed every 1 024 rows with an Ed25519 signature whose public
half is published off-platform. Clients request inclusion proofs for the entries
they care about (key enrollment, share creation) and pin the checkpoint key — two
conflicting checkpoints cannot both be signed, so a forked view is detectable.

Logged: key enrollment/revocation, share creation and release, admin actions,
policy changes, burn-after-read, restore drills. Never logged: filenames, object
names, IPs beyond a coarse class, user agents, query strings.

### 4.6 Search and realtime

Blind index: `blind_tokens(owner_scope, token)` with `token = HMAC(K_search,
word)`. The server answers a token set with a **fixed 32-row** result per token
(real hits padded with same-scope dummies), so response size does not leak hit
counts. Update cost is O(words) per rename; compaction nightly. Leakage statement:
the server learns query presence per scope and a padded hit-count bucket — not
the word, not the file.

Full text: none over content. Queryable server-visible fields are `size_class`,
`created_at`, `state`, and a coarse `media_class` for delivery only.

Realtime: channel = `HMAC(workspace_key, channel)`; subscriptions authorized by a
workspace caveat; presence is a count, never a member list.

---

## 5. Pillar 3 — storage plane

### 5.1 Addressing, chunking, padding

- `chunk_tag = HMAC-SHA256(K_conv, plaintext_chunk)[0:16]`; object key
  `p/<tag[0:3]>/<tag>` — no user id, no path, no file id; 4 096 prefixes keeps any
  listing under one B2 page (1 000 keys) at PB scale with 4 MiB chunks.
- `K_conv` is per-workspace and delivered inside the encrypted manifest, so
  cross-tenant tag collisions do not occur and cross-tenant dedup is structurally
  impossible (§5.2).
- Client-side FastCDC: min 1 MiB, average 4 MiB, max 8 MiB, then **Padmé-style**
  padding to the nearest class before encryption. The server rejects any PUT whose
  `bytes_padded` is not one of the seven classes — a lying client cannot smuggle
  an unpadded size past metering.
- Encryption: AES-256-GCM per chunk; nonce = `HMAC(CK, idx || epoch)` (unique per
  file because `idx` is unique and `epoch` bumps on re-encryption); AAD =
  `idx || object_h || bytes_padded`. WebCrypto-native, no WASM in the hot path.

### 5.2 Blind dedup — and why cross-tenant dedup is refused

Intra-tenant: identical plaintext chunk → identical tag → one stored object; the
server sees a hit but cannot confirm what it is. Cross-tenant dedup saves ~25–30 %
of bytes and is **refused**: it converts storage into a confirmation oracle
("does anyone store this exact file?"), a plaintext-equivalent capability for
small or guessable files. At 100 TB with 25 % dedup we forgo ~$150/month to remove
a content-confirmation oracle. Recorded in §12.

Dedup probes are rate-limited (1 tag/s/key), answers are padded to a fixed batch
size, and a probe never reveals owner or file count.

### 5.3 Erasure coding, placement, receipts

- RS(10,4) across three providers in distinct failure domains: 1.4× overhead,
  ≥ 99.999999999 % per stripe, reconstruct from any 10 of 14.
- Write quorum 10, async repair, read repair on MAC failure, scrubber at 1 % of
  stored bytes per month (1 TB/month at 100 TB, ≤ 0.05 core).
- Cost per TB-month (B2 $6/TB): 3× replication $18 vs RS(10,4) **$8.40** + ~$0.40
  scrub egress. At 1 PB: $8.4k vs $18k — the margin pays for repair twice over.
- Signed receipt per chunk: Ed25519 over `{tag, bytes_padded, provider, stripe,
  at, commitment}`. The client spot-checks 1-in-1 000 by GET + MAC compare — the
  only cheap byte-layer defense against T2.

### 5.4 GC, refcount privacy, crypto-shredding

Refcounts are bucketed (1,2,4,8,16,32,64,128+) and journaled (`chunk_ref_journal`)
so a crash cannot lose a decrement. Deletion: mark → 30-day tombstone → two
independent sweeps → delete. Safety: a chunk is deleted only when two scans at
least 7 days apart both see `bucket ≤ 1` and no live manifest references the tag.

Deleting a file destroys its manifest and wrapped CK; shared ciphertext becomes
unreachable — crypto-shredding is per-manifest, and the client holds the only path
back. The server attests the deletion into the audit chain and states plainly that
it cannot prove the client cleared its own cache.

### 5.5 Compression and poisoned deltas

Compression is client-side, inside encryption, so the backend sees size classes
only. Deltas are stored against a **lineage** key inside the manifest and never
dedup across lineages, so a poisoned delta can corrupt one version chain — which
the client detects at MAC verification and repairs from the base.

---

## 6. Pillar 4 — API & edge platform

### 6.1 Hosting model and budgets

| Class | Runtime | p50 | p95 | CPU | Used for |
|---|---|---|---|---|---|
| Trust decision | Deno Edge | 35 ms | 120 ms | ≤ 50 ms | presign, key release, share gate, capabilities |
| Metadata read | Deno Edge + Postgres | 20 ms | 60 ms | ≤ 20 ms | list, manifest fetch |
| Bulk worker | queue worker | 2 s | 10 s | ≤ 8 s | import, migration, zip, thumbnails |
| Static | Vercel CDN | 15 ms | 40 ms | 0 | app shell, docs |

No function holds a request open for a bulk task. A bulk job carries a signed
SquidCap (`aud=worker:<name>`, TTL 15 min, depth 1), so a confused worker cannot
act outside the enqueuing user's scope.

### 6.2 Gateway and inventory

Gateway duties: verify SquidCap → load registry row → enforce level, ops, TTL
ceiling, per-function token bucket → body ≤ 1 MiB (except upload paths) → uniform
error shape `{error:{code}}` with no distinguishing messages → attach
`ctx{user_h, sid, dev, ops}` → audit irreversible acts.

Target inventory (measured today: 89 deployed, 61 registered, 67 with JWT check
off):

| Level | Meaning | Target count | Examples |
|---|---|---|---|
| `jwt` | signed-in + SquidCap | ~55 | file-key, store-file-key, share-create |
| `hmac` | server-to-server, HMAC + timestamp | ~8 | webhook-dispatch, payment callback |
| `api_key` | `cb_` key with scopes | ~10 | developer API, CLI |
| `any` | anonymous **with** Privacy Pass | 3 | share-landing, validate-share, serve-pdf |
| `none` | internal only | 2 | enforce (read-only), heartbeat |

### 6.3 SSRF — one pipeline, every fetcher

Mandatory for URL import, webhooks, automations, link unfurling, notification
URLs, MCP fetch, and anything added later:

```
parse (http/https only, no userinfo, ≤ 2048 chars)
  → resolve all A/AAAA
  → deny 0/8, 10/8, 100.64/10, 127/8, 169.254/16, 172.16/12, 192.0.0/24,
         192.168/16, 198.18/15, 224/4, 240/4, ::1, fc00::/7, fe80::/10, ::/128
  → connect to the resolved IP with Host preserved (no re-resolution)
  → per redirect hop (≤ 3): re-run the whole pipeline
  → caps: 20 s, 25 MiB, no cookies, no auth headers
```

Cost: one extra DNS lookup (2–8 ms) + a pinned connect. `webhook-dispatch` already
implements this; the design makes it `_shared/ssrf.ts` and the lint fails any
`fetch(` in `supabase/functions/**` not routed through it (allowlist: object
storage, our own upstreams).

### 6.4 Idempotency, upload state machine

Mutations accept `Idempotency-Key`; `(key, route, sha256(body))` → stored response
for 24 h; a replay with a different body is a 409, not a silent second write.

```
init ──presign──▶ granted ──commit──▶ sealed
  │                  │                  │
  └──abort───────────┴──expire(1h)──────┴──▶ aborted (URLs die)
```

Manifest writes are optimistic: `version` mismatch returns 409 with the current
version, and the client merges or re-uploads.

### 6.5 Webhooks, automations, AI gateway

- Webhooks: `X-Squid-Timestamp` + `X-Squid-Signature: v1=hex(HMAC-SHA256(secret,
  ts || "." || body))`, 5-minute window, 6 attempts with jittered backoff, DLQ
  with replay, targets validated by §6.3.
- Automations: no ambient authority — each script receives a SquidCap narrowed to
  its declared operations, and notification URLs re-run the SSRF pipeline on every
  delivery (a stored SSRF is not trusted at creation).
- AI gateway: atomic check-and-deduct (`update api_credits set used = used + $2
  where user_id = $1 and used + $2 <= total returning used`), per-minute caps,
  model allowlist, prompt retention off by default, 16 KB prompt ceiling.

---

## 7. Protocol specs (byte layouts)

### 7.1 SquidCap v1 (shipped)

```
token   = "sc1." b64url(claims_json) "." b64url(tag)
tag0    = HMAC-SHA256(root_key, claims_json_canonical)
tag_i   = HMAC-SHA256(root_key, tag_{i-1} || caveat_i)
claims  = {"v":1,"iss":key_id_12ch,"sub":uuid,"sid":uuid,"aud":fn,
           "ops":[…],"nb":unix,"exp":unix,"dp":depth,"cvt":[caveat…]}
caveat  ∈ {op=*, aud=*, exp<=N, size<=N, idx<N, path<=P, dev=*, depth<=N, nonce=*}
```

Attenuation is key-free by construction, so delegation never calls home. Limits:
TTL ≤ 300 s, depth ≤ 4, ≤ 16 caveats. Verify order: parse → version → tag
(constant-time) → time window → audience → caveats (narrow-only) → session
revocation → nonce redemption. The 13 vectors in `squidcap.test.ts` pin the
encoding and the chain order; a byte change breaks CI.

### 7.2 Storage receipt

```
receipt = {"t":tag_hex,"n":int,"b":bytes_padded,"p":provider,"s":stripe,
           "at":unix,"c":hex(commitment)}
sig     = Ed25519(signing_key, sha256(canonical_json(receipt)))
wire    = receipt_json || 0x00 || sig(64)
```

`commitment` = SHA-256 over the stored ciphertext range, so a client can prove a
provider mutated bytes without the server's cooperation.

### 7.3 Transparency-log entry and inclusion proof

```
entry = {"seq":n,"at":unix,"kind":str,"actor_h":hex,"payload_h":hex}
leaf  = SHA-256(0x00 || seq || canonical_json(entry))
node  = SHA-256(0x01 || left || right)          # RFC 6962 shape
root  = Ed25519-signed checkpoint every 1024 leaves (published off-platform)
proof = audit path (≤ 20 hashes) + checkpoint signature
```

Two conflicting checkpoints over the same prefix cannot both be signed, so a
forked view is detectable by any client that pinned an older checkpoint.

### 7.4 Audit-chain row

`hash_n = SHA-256(prev_hash || seq || at || kind || payload_h)`, `prev_hash` =
previous row's `hash`. Verification is one sequential scan; a break is an alarm.

### 7.5 Share gate — OPAQUE-3DH (RFC 9807)

```
registration (owner, once):
  client: (record, export_key) = OPAQUE_register(password)      # 128–192 B
  server stores record only
open (recipient, 2 round trips):
  C→S KE1 (credential_request + client_nonce)
  S→C KE2 (credential_response + server_nonce + server_mac)
  C→S KE3 (client_mac)  → server verifies, both derive session_key
  release wrapped CK only after KE3
```

The server's only duty is the OPRF evaluation; it never sees the password, and the
record is not offline-crackable without an additional per-share OPRF key it
rotates. Rate limit 5 attempts / 15 min / share, then exponential cooldown; every
failure returns a fixed shape after a fixed ~40 ms. Cost: ~200 KB WASM (cached)
and ~5 ms per handshake — accepted, because an Argon2 verifier at rest is exactly
the offline oracle the audit flagged.

### 7.6 Dedup challenge (proof of possession)

```
S: nonce(32B) for tag t
C: POP = HMAC-SHA256(CK_derived, nonce), CK_derived = HKDF(chunk_key, t)
S: compares against stored pop_verifier = HMAC(CK_derived, 0x00)
```

Intra-tenant only, only after a dedup hit, ≤ 1/s/key. Without a PoP the server
would grant "this content exists here" to anyone holding a tag.

### 7.7 Release-log entry (client-build transparency hook)

```
{"v":1,"app":"squidcloud","platform":"web|android|ios","version":"14.2.3",
 "commit":"…","artifacts":[{"name":…,"sha256":…}],"built_at":unix,
 "builder":"gha-run:…","sbom_h":hex}
sig = Ed25519(release_key, sha256(canonical_json))
```

Published append-only; the client pins `release_key` and refuses to upload keys
from an unreleased build. That is the backend's half of T6 — the client's half is
out of scope, but the hook exists from day one.

---

## 8. Threat → control traceability

Legend: **●** primary, **○** supporting, **—** not addressed here.

| Threat | P1 Identity | P2 Data | P3 Storage | P4 API | P5 Share | P6 Abuse | P7 Logs | P8 Ops | P9 Privacy | P10 Noising |
|---|---|---|---|---|---|---|---|---|---|---|
| **T1** compelled operator | ● device-bound expiring caps | ● no plaintext columns | ● opaque tags | ○ registry | ● gate before release | — | ● allowlist logs | ○ split keys | ● subpoena matrix | ○ padding |
| **T2** malicious server | ○ session binding | ● client MACs over manifests | ● receipts + spot checks | — | ● share session nonce | — | ● transparency checkpoints | ○ signed releases | — | ○ batching |
| **T3** network observer | — | ○ token sizes | ● fixed size classes | ○ no chunk round trips | ○ single release | — | — | — | — | ● Padmé + batching |
| **T4** malicious user | ○ device caps | ○ HMAC scopes | ● dedup PoP + limits | ● SSRF + rate limits | ● OPAQUE + cooldown | ● metering | ○ anomaly alerts | — | — | — |
| **T5** breached backend | ● revocation + epochs | ● append-only audit | ● tombstone GC | ● registry diff alerts | ● burn attestation | ○ budgets | ● invariant alerts | ● rotation runbooks | ● crypto-shred | — |
| **T6** supply chain | ○ attestation | — | — | ○ pinned deps | — | — | — | ● SBOM + signing | — | — |
| **T7** harvest-now | ○ hybrid wraps | ● envelope PQ | ● AES-256 | — | ○ hybrid share wraps | — | — | ○ rotation | — | — |

Read it the other way: every pillar owns at least one ●, and no threat rests on a
single control.

---

## 9. Budgets and costs

Assumptions: 1 M users, 100 TB ciphertext (1 PB in the 3-year plan), 50 k metadata
rps peak burst, B2 list $6/TB-month, edge compute ~$0.20 per 1 M invocations.

| Metric | Target | Basis |
|---|---|---|
| Presign p95 | 120 ms | gateway + 1 Postgres round trip + HMAC |
| Key release p95 | 90 ms | envelope read + cap verify |
| Share gate p95 | 400 ms | OPAQUE 2 RTT + release |
| Manifest fetch p95 | 60 ms | single row by `manifest_h` |
| Metadata rps ceiling | ~64 k | 8 instances × 8 k, pool 200 conns, p95 25 ms SQL |
| Postgres write ceiling | 3 k rps | audit chain append-only, batched 100/commit |
| Scrub bandwidth at 100 TB | 1 TB/month | 1 % sweep, ≤ 0.05 core |
| Repair bandwidth (annualized) | ~0.4 % of stored bytes | RS(10,4) + read repair |
| Storage cost / TB-month | $8.40 EC vs $18 replica | B2 + 1.4× |
| Cost / 1 k metadata requests | $0.0004 | edge invocations + SQL |
| Padding overhead p50 / p95 | 6 % / 12.5 % | Padmé at 4 MiB average |
| Cover traffic p50 / p95 | 8 % / 15 % of **requests**, 0 % bytes | metadata-only cover |
| Batch presign delta | +20 ms p95 | one call instead of N |

---

## 10. Adversarial self-review

**As the malicious server (T2).** I fork a file by serving an older manifest. The
manifest carries a signed version pointer chained to the audit log and the client
pins the checkpoint key, so the client sees "expected 7, got 5" and refuses.
*Requirement:* version pointers must be in the audit chain. I withhold a chunk:
MAC fails and a receipt spot-check separates outage from tamper in one probe. I
reorder chunks: AAD binds `idx`. I swap ciphertext between files: AAD binds
`object_h`. **Residual:** I can deny and delay service; undetectable tampering is
closed, availability is not.

**As the malicious user (T4).** 10 000 throwaway accounts, each costing one email
alias + 2 s PoW + one blind token. Sanction: 1 GB padded + 20 AI calls/day, i.e.
~$0.012 storage and ~$0.02 AI per account-month — the tier is priced below the
attack. I probe dedup: 1 tag/s, padded batches, intra-tenant only, PoP required →
oracle answers "unknown" for everything I do not already own. I guess share
passwords: 5/15 min against a 128-bit space. I abuse an importer: SSRF pipeline
with redirect re-validation. **Residual:** bandwidth waste within quota is a
billing problem, capped and visible.

**As the breached operator (T5).** I hold DB write + deploy for an hour. Escrow a
key? There is no path — uploads never send keys, and the schema lint fails a build
that adds a key-receiving column. Weaken the registry? The CI diff fails on an
unregistered `any`. Sign a false checkpoint? I need the Ed25519 key; with it,
clients see two conflicting checkpoints and alarm. Read content? The only
plaintext-capable rows were the 2 457 legacy vault entries, deleted in P2.
**Residual:** I can truncate the head of the audit chain — detectable only by
clients holding an older published checkpoint, which is why checkpoints are
published off-platform.

**Refcount inference.** Buckets are coarse and jittered, incremented through a
journal and bucketed at read time, so a single add is invisible below 8.
*Residual:* at high fan-out a popular chunk still moves a bucket — popularity, not
content.

**Capability theft.** `dev=` fails without the device key, TTL ≤ 300 s, `nonce=`
blocks replay of irreversible acts. Steal the token *and* the device and I am the
user by definition; the remaining controls are the auditable device inventory and
step-up re-auth on high-risk acts.

**Worker confusion.** A job naming someone else's object carries a cap minted from
*my* session, so the worker acts with my scope and fails ownership. The worker
never reads `user_id` from a body.

**Log re-identification.** No object names, `actor_h` salted per epoch, aggregate
timings coarsened to 5 minutes, IPs truncated to /24. *Residual:* a small tenant
population inside one /24 is re-identifiable — stated, not hidden.

**Supply chain.** I poison an npm dependency in the web client. The backend cannot
stop me; it refuses to *reward* me: signed release log + SBOM + client pin makes a
poisoned build a published, attributable event. That is the honest limit of the
backend's half of T6.

---

## 11. Roadmap with CI invariants

### P0 — stop the bleeding (from the audit; largely closed)

C1 policy escalation fixed and verified · C5/C4/H4 shadow+debug functions deleted
(96 → 89) · H1 share-key RPC stripped · H5 `url-resolve` authenticated + SSRF ·
secrets out of workflow YAML. **Invariants:** no unregistered function deploys;
`gitleaks` + custom regex on every workflow; policy snapshot diff on migration PRs.

### P1 — close the perimeter

1. `cap_registry` + SquidCap behind the existing gateway, function by function,
   `dev=` caveat first (code ships in this repo).
2. `_shared/ssrf.ts` + fetch allowlist lint; storage receipts; upload state machine.
3. OPAQUE share gate behind a flag; delete any RPC that can return a share key.
4. AI credit check-and-deduct made transactional; per-key budgets.

**New invariants:** SquidCap vectors green; `fetch(` allowlist lint; registry ↔
deployment diff = ∅; every `prosecdef` function registered; no `any` level without
`JUSTIFICATION:`.

### P2 — structural zero-knowledge

1. Manifest envelopes for new uploads (names inside ciphertext); in-place backfill
   with a dual-read window for the 2 524 plaintext filenames.
2. Escrow wind-down for 2 457 vault rows → re-wrap under client keys on unlock or
   explicit migration → drop `file_key_vault`, attest destruction, alert if any row
   reappears.
3. Refcount bucketing + tombstone GC; erasure coding for new stripes.
4. KDF v2 (Argon2id via WASM) with rewrap-on-unlock.
5. Blind index; `pg_net` out of `public`; Postgres patch.

**New invariants:** schema lint fails on any sensitive column; `file_key_vault`
INSERT must be zero; hourly audit-chain verification; KDF parameters asserted in
the live catalog.

### P3 — discipline and scale

Migration repatriation + drift detector + fresh-clone rebuild · public checkpoint
publication · release signing + SBOM + attestations · canary/promote/rollback ·
threshold-encrypted backups with quarterly restore drills · padding enforcement and
metadata-only cover traffic.

**New invariants:** drift = ∅; restore drill artifact archived; padding-class test;
release-log entry matches the deployed bundle hash.

No phase needs a flag day: every step is additive or dual-read, and each phase
stands alone if the next slips.

---

## 12. Refusals, non-goals, open problems

| Technique | Verdict | Why (numbers) |
|---|---|---|
| Cross-tenant dedup | **refused** | saves ~$150/month at 100 TB; creates a content-confirmation oracle |
| Server-side content screening (hash/perceptual matching) | **refused** | needs plaintext or a plaintext hash at the server — violates the invariant outright. Consequence the CTO must sign: no automated CSAM hash-matching; abuse response is reports + payment/graph signals |
| Full PIR at 1 M users | **refused** | 10–100× CPU per lookup, ~$0.15/1k queries; lookup keys are already opaque, bucketed batches capture most of the gain for ~0 |
| FHE / MPC over storage | **refused** | 10³–10⁶× overhead; nothing in the threat model requires computing over plaintext |
| Confidential computing for chunk serving | **refused as a control** | protects a server that never holds plaintext; 5–15 % throughput cost, zero confidentiality gain |
| Blockchain notarization of the audit log | **refused** | our Ed25519 checkpoints published off-platform give the same detectability at ~0 cost |
| Anonymous credentials everywhere | **refused** | only signup and share-landing need unlinkability; per-request credentials add 2 RTT and break quota accounting |
| Cover traffic on bulk bytes | **refused** | ~30 % egress to hide what a link's existence already reveals |
| PQC everywhere now | **partial** | hybrid X25519 + ML-KEM-768 only for long-lived wraps (device enrollment, share keys, backups): +1.1 KB, +0.3 ms. Bulk chunks stay AES-256-GCM |

**Non-goals.** Client build integrity beyond the release-log hook. Legal advice
beyond design consequences. Availability against a malicious server (tamper is
detectable; uptime is not a security property). Active-active metadata plane
before P3.

**Open problems.** (1) Head-truncation of the audit chain is detectable only by
clients holding an older published checkpoint — off-platform publication narrows,
not closes, this. (2) Bucketed refcounts still reveal popularity at high fan-out.
(3) OPAQUE's per-share OPRF key rotation is a new operational ritual that will be
forgotten once; the alert `share_gate_key_age > 90d` is the mitigation. (4) Blind
indexing leaks query presence per scope; padded batches reduce it, they do not
remove it.

**Assumptions.** Managed Postgres, single writer per row (no multi-master). Edge
trust decisions ≤ 50 ms CPU. Clients are hostile generators, but the *official*
client is honest — every confidentiality claim assumes the user's device is not
already compromised, and no backend can fix that.

---

*Where this document says "verified" it means re-queried in the live catalog;
where it says "target" it means not yet true. The distinction is the point of
publishing it.*

---

## 13. Verified against production — 26 December 2026

Run through the Supabase MCP server (`execute_sql`, project `aouqcwbdoyrccjcrhzzi`).
Queries are in `docs/sql/nextgen-verification.sql`, reproducible and read-only.

| Measurement | Live value | Target | Read |
|---|---|---|---|
| Tables with RLS disabled | 0 | 0 | holds |
| SECURITY DEFINER functions | 158 | — | grew from the audit's 142 |
| …with a pinned `search_path` | 129 | 158 | 29 still mutable — the lint gate in P2 makes this a build failure |
| `profiles` UPDATE policies | 2 (`is_admin()`, and own-row pinned on `is_admin`, `is_premium`, `tier`, subscription dates, `storage_used`) | 1 pinning row + admin | **C1 holds**; the pinning policy is real |
| `api_admin_config` policies | `is_admin()` for signed-in, `false` otherwise | admin-only | **H2 holds** |
| `file_key_vault` rows (escrow) | 2 458, all with `wrapped_key` + `iv`, `key_version` 1 | 0 | grows 14 rows/7 days |
| `files.encryption_key` non-null | 1 105 of 2 881 | 0 | 1 097 are `sha256:<64 hex>` fingerprints, 8 are the `byok` label, 1 776 null — **no key material in this column** |
| Files with plaintext `tags` | 2 567 of 2 881 | 0 | 89 %, up from the audit's 87.6 % |
| PREL registry | 61 rows, 7 anonymous | 61 = deployed, 3 anonymous | 89 functions deployed → 28 unregistered |
| Deployed edge functions | 89 | = registry | see above |

One contradiction with the audit's remediation status, and one correction to an
earlier draft of this section:

1. **C3 "new uploads no longer escrow" is false, though not for the reason the
   column lengths suggested.** `file_key_vault` is the escrow: 2 458 rows, every
   one carrying `wrapped_key` and `iv` under a single `key_version`, so one KEK
   opens all of them. It gained 14 rows in 7 days. The writers are edge
   functions, not the web uploader: `store-file-key`, `file-key`,
   `squidfs-bridge` and `backfill-file-keys`. The v4 path is clean, and the
   `canStartUpload` gate blocks the web legacy path — so the new rows come from
   clients that still call those functions (an older Android build, or SquidFS
   bridge traffic). The client-side call site is now deleted (§14).

2. **Correction: `files.encryption_key` does not hold keys.** An earlier revision
   of this table claimed 1 105 files carried a key there. A shape census shows
   1 097 of them are `sha256:<64 hex>` — the output of the
   `hash_file_encryption_key` trigger, which silently hashed any raw value it saw.
   That is a fingerprint, not a decryption path, but it is still a durable
   correlation handle: two files uploaded with the same key share a fingerprint,
   and the salt sits beside it in `encryption_key_salt`. The severity is
   "confirmation oracle", not "server can decrypt". The trigger now rejects raw
   material instead of hashing it, so the column can only ever hold labels.

2. **H3 plaintext metadata is growing, not shrinking.** 2 567 of 2 881 files
   carry plaintext `tags` (up 43 files since the audit), and the tag payload
   carries the `encryptionKey` alongside chunk paths. Manifest envelopes (P2.1)
   are the fix, and they must land before the backfill, not after.

What this changes in the roadmap: P2.2 (escrow wind-down) still leads P2.1, but
its first task is narrower than a migration — retire the four edge-function write
paths so `file_key_vault` stops growing, confirm a flat count for two weeks, then
migrate the 2 458 rows. The registry gap (28 unregistered of 89) also needs the
seven `any` rows re-justified before the registry is a gate rather than a
document.

---

## 14. P2.2 step one, shipped

Escrow cannot be reached from the web client any more, and the boundary now fails
loudly instead of quietly.

| Change | File | Effect |
|---|---|---|
| Label allowlist + `assertUploadKeyIsClientHeld` | `src/lib/e2e-upload-policy.ts` | a raw key or `managed_key` metadata throws `EscrowRefusedError` before any byte leaves the device |
| `store-file-key` call deleted, including the "fall back to a raw key in `tags`" branch | `src/lib/res54.ts` | the worst outcome (key material in a plaintext, user-readable column) is gone; a forged row is deleted, not escrowed |
| Trigger rewritten to reject, not hash | `supabase/migrations/20261226180000_no_plaintext_key_material.sql` | `files.encryption_key` can only hold a label or a fingerprint; raw material raises `check_violation` with a hint, and the raised message never contains the value |
| Escrow lint | `scripts/check-nextgen-invariants.mjs` | the build fails if `src/` invokes `store-file-key` or inserts into `file_key_vault` |
| Policy vectors | `src/lib/e2e-upload-policy.test.ts` | 9 tests pin the label list on both sides of the boundary |

The migration is written but **not applied**. Applying it changes production
behaviour for any client still sending a raw key: those uploads start failing with
`plaintext_key_material_rejected` instead of silently escrowing. That is the
intent, and it should be timed with the Android release, not with a doc commit.

### The cutoff, so legacy keeps working

`store-file-key` and `backfill-file-keys` were the only two writers that could add
a vault row. Both now call `_shared/escrow-cutoff.ts`, which answers one question:
*was this file created before the cutoff?*

| Caller | File created before cutoff | After |
|---|---|---|
| `store-file-key` (web/Android legacy) | wrapped into the vault as before | `410 {code:"escrow_closed"}` |
| `backfill-file-keys` (legacy rescue tool) | rescues the raw key out of `tags` | `skipped++`, no write |
| `file-key`, `squidfs-bridge` | read-only already — unchanged | unchanged |

`ESCROW_CUTOFF_AT` defaults to `2026-12-27T00:00:00Z`. Fail-closed by design: a
missing, empty or unparseable value falls back to the default, so a bad deploy
config can never reopen the escrow. A file with an unknown `created_at` is treated
as *not* legacy — the safe side is refusing the write, not accepting it.

Legacy support is therefore explicit and dated, not an accident: 2 458 rows and
every pre-cutoff client keep working, and nothing new can join them. This is the
"flat count for two weeks" gate the migration depends on, expressed in code rather
than in a promise.

---

## 15. Compression — extreme, and where the ratio actually comes from

Compression happens **inside** encryption, on the device, before padding. The
server cannot compress (it has no plaintext) and must not learn compressibility
(it is a content oracle), so the ratio is entirely a client-side budget.

Four layers, in order:

1. **Transform by media class.** Text, JSON, source, logs and Office XML go through
   a shared dictionary (`zstd --train` over a corpus of the user's own file types,
   ~112 KB dictionary, shipped as part of the vault manifest). Images and video
   skip straight to layer 4 — re-compressing JPEG/MP4 buys nothing and costs CPU.
2. **Entropy coding.** zstd level 19 for text (ratio 3.5–5× on prose, 8–12× on
   JSON/CSV, 2.5–3× on source), brotli q11 for HTML/CSS where it beats zstd by
   5–10 %, LZMA2 for the long-tail binary formats where ratio matters more than
   speed. Chosen per chunk by trying two candidates on the first 512 KiB only,
   then committing the winner for the whole file — cost ~40 ms, avoids
   per-chunk thrash.
3. **Cross-file dictionary reuse inside a workspace.** This is where "extreme"
   comes from and where it is safe: the dictionary is derived from the user's own
   ciphertext history client-side, stored in the manifest, never sent to the
   server. A folder of 400 similar spreadsheets compresses 6–9× as a group versus
   3× each. Dictionary id travels in the chunk AAD, so a chunk cannot be
   decompressed with the wrong dictionary even by the client.
4. **Storage-level packing.** Chunks are padded to seven classes; the pad bytes are
   zero-filled *after* compression, so padding never hides compressibility from
   the ratio budget but always hides it from the wire.

The economics: at 100 TB stored, a 2.8× average incompressible-baseline ratio
turns into ~36 TB of ciphertext, which at $8.40/TB-month saves ~$540/month against
no compression — roughly 10 CPU-seconds per GB once, and ~15 % more client CPU on
upload. Where it is refused: dedup and compression interact badly (compressed
chunks never dedup), so a file is deduplicated at the plaintext-chunk level first
and compressed only if it is a dedup miss. Doing it the other way round costs both
benefits.

Guardrails: zstd bombs are bounded by declaring `uncompressed_size` in the AAD and
refusing to allocate more than 4× the padded size; a chunk that expands is stored
raw with a flag; decompression runs in a worker with a memory ceiling so a hostile
file cannot exhaust the tab.

---

## 16. The filesystem — a virtual tree the server never sees

The filesystem is a **client-side tree over an opaque object store**. There are no
folders on the server; there is a signed Merkle structure in the manifest.

```
vault root (VRK)
  └─ fs manifest (encrypted)            ~4 KB per 1 000 entries
       ├─ entry: {id, parent, name_ct, kind, size_class, chunk_tags[], ver, lineage}
       ├─ entry: {…}
       └─ dir index (encrypted)         sorted by name for O(log n) local lookup
```

Properties this buys, and what each costs:

| Capability | Mechanism | Cost |
|---|---|---|
| Rename/move without re-uploading bytes | edit the parent pointer in the manifest, bump `ver` | one small encrypted PUT (~4 KB) |
| Atomic multi-file ops | one manifest version bump, server accepts if `ver` matches (409 otherwise) | optimistic concurrency, client retries |
| Folder share | hand over the subtree's key + a capability with `path<=` | re-wrap only the subtree key, not every file |
| Versioning | `lineage` id + per-version delta chunks | +8 % storage for 20 % of files that get edited |
| Trash | `state=trashed` in the manifest; server sees nothing | free |
| Snapshot/rollback | pin a manifest version; old chunks are refcounted until the snapshot expires | storage proportional to divergence |
| Local-first sync | manifest is CRDT-shaped per entry (last-writer-wins on `ver`, union on tags) | conflict resolution replaces overwriting |
| Search | blind index over `name_ct` tokens (§4.6) | query presence leaks per scope |

Why not a server-side tree: a folder named "Medical" is the single most revealing
fact about a file, more than the bytes. Path-based capability caveats (`path<=`)
give the sharing semantics of a tree without ever materialising it server-side.
The trade is that listing is a manifest fetch + local decrypt (60 ms p95 at
10 000 entries), not a SQL query — acceptable, and the cached manifest makes it
instant after the first load.

The invariant that keeps it honest: the server stores `object_h` values and
`chunk_tags`; the tree exists only inside `fs manifest`, which is ciphertext under
the user's VRK. Delete the manifest and the store is a pile of unlinkable blobs.

---

## 17. Encryption — the layer stack and why each layer exists

Five keys, each with one job. Rotating one never touches the others.

```
password ──Argon2id(64 MiB, t=3, p=1)──▶ KEK ──HKDF──▶ VRK   (device only, never sent)
                                                          │
                     ┌────────────────────────────────────┼───────────────────────┐
                     ▼                                    ▼                       ▼
              MK  (manifest key)                    CK  (per-file)          K_conv (tenant convergence)
              wraps fs manifest,                    wraps chunk keys        keyed chunk tags
              per-file manifests                    per chunk: AES-256-GCM  + dedup
```

| Layer | Algorithm | Rotation | Why this and not something else |
|---|---|---|---|
| Password → KEK | Argon2id, 64 MiB / t=3 / p=1 | on password change (rewrap VRK only) | memory-hard; PBKDF2-600k stays as dual-read for legacy, removed in P2 |
| KEK → VRK | HKDF-SHA256, per-device salt | per device enrollment | one password, many devices, no password re-entry on every device |
| Manifest | AES-256-GCM, random 96-bit nonce | version bump | AEAD over ≤ 1 MiB manifests; nonce reuse is impossible because each version is a new key-derived nonce |
| File content | AES-256-GCM, nonce = HMAC(CK, idx‖epoch) | `epoch` on re-encrypt | unique per chunk by construction; AAD binds `idx`, `object_h`, `bytes_padded`, dictionary id |
| Chunk tags | HMAC-SHA256(K_conv, plaintext)[0:16] | per workspace | dedup without a plaintext hash; 128-bit truncation is enough against collision, and tag guessing is rate-limited |
| Long-lived wraps | X25519 + ML-KEM-768 hybrid, then AES-256-GCM | on device revoke | harvest-now-decrypt-later: device enrollment, share keys and backups outlive a 10-year threat window |

What is deliberately absent: any key the server can use. No KEK custody for new
uploads, no escrow, no key derivation on the server, no HSM protecting a key that
would let the operator decrypt. The only server-side secrets are the SquidCap root
key, the audit signing key and the OPAQUE per-share OPRF key — all of which
authorize, none of which decrypt.

Rotation semantics, spelled out: changing the password rewraps VRK (one small
write, no re-upload). Rotating CK rewraps the file's chunks on next write and
leaves old chunks until the tombstone sweep. Rotating K_conv is a workspace-wide
event: tags change, so dedup resets and storage temporarily doubles — it is why
the design keeps rotation rare and per-workspace rather than global.

The failure mode that matters: losing the device without a recovery envelope means
the data is gone. That is the cost of the invariant, not a bug, and the UI has to
say it once, plainly.

---

## 18. The v5 pipeline — what replaces res54's upload core

`src/lib/squid-v5/` is the new upload/download core. It is a library with one entry
point and no UI knowledge, so the same code runs on web, Android WebView and the
SquidFS bridge.

| Module | Responsibility | Why it is separate |
|---|---|---|
| `cdc.ts` | gear-hash content-defined chunking | boundaries must be deterministic across devices or dedup is fiction |
| `codec.ts` | gzip per file, with a compressibility sniff and a bomb guard | the only place that decides to spend CPU on ratio |
| `size-classes.ts` | geometric ladder, ≤12.5% waste from 4 KiB up | hides length; a power-of-two table wasted up to 95% |
| `crypto.ts` | HKDF derivation, AES-256-GCM, keyed tags | the single auditable crypto seam |
| `manifest.ts` | sealed manifest, compare-and-swap versions | the file's index, and the reason ordering is trustworthy |
| `pipeline.ts` | orchestration, concurrency, retries, cost report | the only place that talks to a `Transport` |

**Order, fixed:** chunk → compress → pad → tag → dedup → encrypt → upload →
commit. Compressing after encryption buys nothing; deduping after encryption is
impossible; padding before compression destroys the ratio.

**Guarantees, with the mechanism that provides each one**

| Guarantee | Mechanism | Test |
|---|---|---|
| Byte-exact round trip | AEAD + manifest-declared sizes | `upload → download round-trips every byte` |
| Server never sees name or content | manifest sealed under MK; content under CK | `the server never receives the name, the key, or a plaintext hash` |
| Tampered chunk rejected | GCM tag + AAD over tag and byte counts | `a tampered chunk is rejected` |
| Substituted chunk rejected | AAD binds the tag; object path is the tag | `a swapped chunk fails because the AAD binds its index` |
| Unchanged file uploads nothing | keyed tags probed before upload | `re-uploading unchanged content uploads nothing` |
| Network blips do not lose a file | exponential backoff with jitter, bounded retries | `a failing put is retried and the upload still succeeds` |
| Compression bombs cannot exhaust memory | declared sizes + `MAX_EXPANSION = 4` | `compressible text round-trips … bombs are refused` |
| Manifest cannot be replayed across versions | AAD binds `fileId｜ver｜lineage` | `manifest identity is bound` |

**Two bugs the tests caught, both in my own first draft.** Nonces derived from the
chunk index made two identical chunks inside one file collide on the same path with
different ciphertext, so the last write corrupted the file — fixed by deriving the
nonce from the content tag, which is also what makes dedup possible at all; ordering
is then guaranteed by the authenticated manifest rather than by the chunk AAD. And
the hand-written power-of-two size ladder padded a 4.1 MiB chunk to 8 MiB, a 95%
waste the cost test refused — replaced by a geometric ladder.

**Cost accounting is a return value, not a dashboard promise.** Every upload returns
`{originalBytes, uploadedBytes, dedupedBytes, paddingBytes, paddingRatio, chunks,
reusedChunks}`, so savings are asserted in tests and visible per upload.

**What is still missing, and it is not client-side:** `Transport` needs the server
half — `POST /uploads/init` (quota + presign), presigned PUT/GET, dedup probe by tag,
and `POST /uploads/commit` with manifest compare-and-swap. Until those endpoints
exist, res54 stays the live path and v5 runs only in tests. That ordering is
deliberate: shipping the client first would produce files no server can read.

---

## 19. The Dashboard no longer reads names from the server first

`src/lib/vault-index.ts` resolves a file's display name from the best available
source and records which one it used:

| Rank | Source | `nameSource` | Server can read the name |
|---|---|---|---|
| 1 | sealed manifest (v5), decrypted on unlock | `manifest` | no |
| 2 | v4 upload metadata inside `files.tags[0]` | `v4-tag` | yes — it is a plaintext column |
| 3 | the `files` row itself | `row` | yes |

The Dashboard now renders through this index, so every entry is either
device-named or flagged as server-readable. `leakReport()` turns that into a
number per folder — currently close to 1.0, and the point is to watch it fall
rather than to claim it is already low.

Three properties are deliberate:

- **Never throws.** A corrupt manifest, a store quota error or a locked vault
  degrades to the row and reports `serverKnowsName: true`. A UI that cannot verify
  a name locally must assume the server has it.
- **Local cache holds ciphertext only.** `manifest-store.ts` persists sealed
  manifests in IndexedDB with a memory fallback, so a device compromise still
  needs the vault password.
- **The original row is preserved** as `entry.row`, so the 91 existing call sites
  keep working while screens migrate one at a time.

What this does **not** yet do, and cannot without the v5 transport: new uploads
still write the name into `files.tags[0]`, because that same tag carries the chunk
list that the download path parses. Until uploads write a sealed manifest and stop
populating that tag, the index is plumbing with the payoff pending — the right
order, and the reason the leak ratio is a metric rather than a claim.

---

## 20. The server half of v5, and what is left

Built and tested in this pass:

| Piece | File | What it guarantees |
|---|---|---|
| Tables | `20261227090000_vault_objects_and_manifests.sql` | tags and sealed manifests are owner-scoped, `force row level security`, no client UPDATE/DELETE on tags |
| CAS | `vault_manifest_cas()` | version advances by one; a concurrent edit gets `40001` → 409, never a silent overwrite |
| Endpoint | `supabase/functions/vault-objects` | `probe`, `get`, `commit`; rejects a request that carries a `name` or `mime` |
| Label | `20261227091500_allow_v5_key_label.sql` | `v5_client_held` is a label, not key material; raw keys still raise |
| Transport | `src/lib/squid-v5/transport-http.ts` | presigning stays in `s3-storage`/`squidcloud-cluster`; commit sends tags + sealed manifest only |
| Entry point | `src/lib/squid-v5/upload-v5.ts` | flag-gated upload/download; caches ciphertext; `v5RowPayload()` writes `name='[encrypted]'` |
| Routing | `src/lib/squid-v5/route.ts` | one predicate for "which pipeline owns this row", plus mismatch messages instead of GCM errors |
| Guard | `res54.ts` | `'v5'` in `MANAGED_STORAGE_PATHS`; `resolveMetadataOrRaw` refuses a v5 row; `downloadV5Object()` opens one |

**Deliberately not done: flipping the flag.** `squidcloud.upload.v5` defaults to `0`.
Turning it on routes uploads through a path whose download side has been tested only
against a stub, and a file written by a pipeline that cannot be read back is worse
than a file never written. The safe sequence is: apply the migrations, deploy
`vault-objects`, upload one file with the flag set in devtools, download it on a
second browser profile, then flip it for everyone.

**Two facts worth keeping straight.** The `files.name` column for a v5 row reads
`[encrypted]`; the real name is inside the sealed manifest, which is why the
Dashboard index reads it locally. And `size` holds the ciphertext total, not the
plaintext size — storing the plaintext size would undo the padding that hides file
length.

