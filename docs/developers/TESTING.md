# Testing

There is no single `npm test` that covers this repository. What exists is a set of focused gates, and knowing which one answers your question is most of the work.

## The gates

| Command | Covers | Needs |
|---|---|---|
| `npm run build` | The whole app compiles and bundles | Node only |
| `npm run check:e2e-invariants` | Crypto guarantees: randomness, escrow, anon grants | Node only |
| `npm run check:nextgen` | Backend service invariants | Node only |
| `npm run test:v5` | The v5 upload/download pipeline | Node 22+ (strips types natively) |
| `npm run test:policy` | Key-label policy and escrow refusal | Node only |
| `npm run test:squidcap` | SquidCap proof checks | Node only |
| `node --test src/lib/vault-index.test.ts` | Vault index against an in-memory manifest store | Node only |
| `npm run smoke:prod` | Production is up and answering | `VITE_SUPABASE_URL`, `VITE_SUPABASE_ANON_KEY` |
| `node scripts/verify_overflow.mjs <html\|dir>` | Clipped text, overlapping controls | Playwright |
| `node scripts/verify_responsive.mjs <html\|dir>` | Sideways page scroll at 280/320/414px | Playwright |
| `node scripts/verify_keyboard.mjs`, `verify_focustrap.mjs` | Reachability, focus containment | Playwright |
| `node scripts/verify_target_size.mjs` | Tap targets | Playwright |
| `node scripts/verify_states.mjs`, `verify_interactive.mjs` | Hover, focus, disabled, loading | Playwright |
| `node scripts/verify_reduced_motion.mjs`, `verify_rtl.mjs` | Motion, mirrored layout | Playwright |
| `python3 scripts/validate_contrast.py` | Colour pairs | Python |
| `python3 scripts/validate_tokens.py` | Token files parse and resolve | Python |

CI runs the invariant checks in `.github/workflows/security-audit.yml` on every push and pull request, plus nightly. Everything else is on you before you ask for review.

## What "tested" means in a pull request

Say what you ran and what you saw. "Build passes" is not a UI test. For a screen, the useful sentence is: rendered at 1440 and 390 wide in the harness, empty state, long file name, and the error path with the network off.

For a backend change: which function, which caller, what happens on a retry, and what happens when the caller is not the owner. For a crypto change: see the closing check in [ENCRYPTION.md](./ENCRYPTION.md).

## Unit tests

Tests live beside the code as `*.test.ts` and run with Node's built-in test runner, which is why the scripts use `--experimental-strip-types`. A test that needs a browser belongs in the render gates, not here.

When you write one, test a decision, not a line: the policy that refuses an escrow, the branch that picks a decryptor by key label, the manifest round-trip. A test that asserts a function was called with the arguments you just passed tests the language.

## Manual checks worth keeping

These catch the failures no gate sees, and they take two minutes:

- **Upload → lock → reload → unlock → download.** If a change touched keys, encryption, or the vault, this is the smallest end-to-end proof.
- **Old file still opens.** Download something uploaded before your change — or a file with a legacy key label. Legacy reads are a promise; verify it rather than assuming it.
- **Share link in a private window.** The fragment secret must work without a session, and the page must not leak the file name before decryption.
- **Nothing new in the network tab.** On a screen you changed, confirm no request now carries a key, a filename where it should not, or a wider CORS header.

## The harness is the test rig

`npx vite --config vite.harness.config.mts` → `http://localhost:12002/harness.html` mounts the real app with a fake session, so you can reach any signed-in screen without a backend. It is the fastest way to reproduce a UI bug and the only sane way to screenshot one. Details and query flags: [SETUP.md](./SETUP.md).
