# Encryption

SquidCloud's promise is that a file you upload with the vault unlocked is unreadable to the service. This page is how that is implemented, what the older paths still do, and which rules a change must not break.

Read [the security model](../SECURITY-MODEL.md) for the threat model and for the honest limits. This page is the engineering view.

## The layers, in order of age

| Label in `files.encryption_key` | Written when | Key lives | Status |
|---|---|---|---|
| `managed_key` | Legacy | Server-side, escrowed through `store-file-key` | Read-only. No new writes: `lib/e2e-upload-policy.ts` throws before upload |
| `byok_encrypted` | Legacy BYOK | User's key, wrapped for the user | Read-only |
| `v3_byok_*`, `v3_unique_*`, `v3_custom_*` | Legacy v3 | Per-file key, wrapped | Read-only |
| `sha256:…`, `shaok:…` | Fingerprints | Not a key at all | Labels only |
| `e2e_v4` | Current | In memory, client only | Active write path |
| `v5_client_held`, `v5:…` | New pipeline, behind a flag | Client-held, derived per file | Active behind `squidcloud.upload.v5` |

Every label is a label or a salted fingerprint. None of them can decrypt anything. The database enforces that: migration `20261226180000_no_plaintext_key_material.sql` installs a trigger that rejects any `files.encryption_key` value outside the pattern in `KEY_LABEL_PATTERN` (`src/lib/e2e-upload-policy.ts`). If you add a label, the pattern and the migration move together.

## v4, the current write path

`src/lib/e2e-v4.ts` holds the primitives and states the four rules in its header:

- the master secret never leaves the client;
- the per-file salt is random and supplied by the caller;
- each chunk's 96-bit IV is random, never derived from the key;
- the AAD binds user, file, salt, version, chunk index and total chunk count.

A wrong key or an altered AAD fails the GCM tag check and yields no plaintext. That is the intended failure mode: fail closed, never return a partial file.

### Key hierarchy

```
password ──PBKDF2──▶ KEK ──unwrap──▶ vault master key ──HKDF(info)──▶ file key ──▶ chunk keys
                                     (memory only)
```

- The vault key is derived from the password or unlocked by a passkey (WebAuthn), a recovery phrase, or a social-recovery share.
- `src/lib/zk-vault-session.ts` keeps the derived key in a module closure only. No `localStorage`, no `sessionStorage`, no IndexedDB. Locking drops it immediately.
- The KEK is *not* the master key. They diverge after a password change, which is exactly why `exportMasterKey` refuses to accept a password-derived key: passing the KEK where a master key is expected makes v4 files unreadable.
- `src/lib/e2e-v4-upgrade.ts` re-encrypts files that predate client-side keys, one file at a time, with a visible count. It is opt-in per file, keeps the original file id, stores the new ciphertext before deleting anything, and refuses a file it cannot decrypt first.

## v5, the pipeline behind a flag

`src/lib/squid-v5/` is a single seam for chunk → compress → pad → tag → dedup → encrypt → upload → commit. The order is not negotiable: compressing after encryption buys nothing, deduplicating after encryption is impossible, padding before compression wastes the ratio. Everything the server can observe is decided in that one file.

The flag (`squidcloud.upload.v5`) defaults off, and `upload-v5.ts` requires an unlocked vault and a v5 transport before it does anything, because an upload without a client-held key is precisely the thing the escrow guard refuses. Only `src/lib/res54.ts` imports the module today, and only for downloads: v5 uploads are not wired into the dashboard yet.

## Shares

A share link carries the decryption secret in the fragment: `SharePage` reads a 64-character hex value from `window.location.hash`. Fragments are not sent to the server, so the wrapped key stored in the database is useless without the URL. Losing the fragment means losing the file — there is no recovery path, by design.

## The CI gate

`npm run check:e2e-invariants` fails a build on three things:

1. `Math.random` inside any crypto path (must be `crypto.getRandomValues`);
2. raw-key escrow calls (`store-file-key`, `createSecureFileRecord`) in new upload paths;
3. anonymous grants on RPCs that return wrapped keys or share secrets.

Known, deliberate exceptions live in `scripts/e2e-invariant-allowlist.json`, each with a reason and a review date, and inline `e2e-invariant-allow` comments in source. Adding an exception is a reviewed decision, not a way to unblock yourself. The check runs in `.github/workflows/security-audit.yml` on every push and pull request, plus a nightly schedule.

## Rules for changes in this area

- **New writes never escrow.** If a design needs the server to be able to read the content, it is a different product decision, and it cannot be smuggled in as an upload change.
- **Randomness comes from `crypto.getRandomValues`.** No seeded generators, no timestamps, no counters as IVs.
- **AAD stays complete.** Do not drop a field from the AAD to make a mismatch go away; that is how a ciphertext becomes movable between files.
- **Legacy decryptors stay.** `encryption-v3.ts`, the managed path and the BYOK path stay untouched. A refactor that "unifies" them breaks every old file.
- **Decryption failures fail closed.** Return an error, never partial plaintext, never a silently zero-filled buffer.
- **Previews stay sandboxed.** Plaintext renders only inside an opaque-origin frame. No app-origin object URL for Markdown, images, video or PDF.
- **Keys never reach the server.** Not in a request body, not in a log, not in an error message.

## Testing

- `npm run test:v5` — the v5 pipeline against an in-memory transport.
- `npm run test:policy` — the key-label policy and the escrow refusal.
- `npm run check:e2e-invariants` — the source-level guarantees.
- A manual check worth doing after any change here: upload a file, lock the vault, reload, unlock, download. Then download a file from before the change. Both must open.
