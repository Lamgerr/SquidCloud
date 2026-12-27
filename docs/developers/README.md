# Developer docs

SquidCloud is open source so people can read how it works and change it. These pages are the working notes for that: how to get it running, where the code lives, and which rules are not negotiable.

If you read nothing else before your first change, read [rules of engagement](#rules-of-engagement) below, then [SETUP.md](./SETUP.md).

## The map

| Page | Read it when |
|---|---|
| [SETUP.md](./SETUP.md) | First clone, or your dev server broke |
| [CODEBASE-MAP.md](./CODEBASE-MAP.md) | You know what to change but not where it lives |
| [FRONTEND.md](./FRONTEND.md) | You are building a screen, a component or a dialog |
| [BACKEND.md](./BACKEND.md) | You are touching Postgres, RLS, migrations or edge functions |
| [ENCRYPTION.md](./ENCRYPTION.md) | You are touching uploads, keys, the vault or share links |
| [TESTING.md](./TESTING.md) | Before you open a pull request |
| [RELEASE.md](./RELEASE.md) | You are shipping to production |
| [NATIVE.md](./NATIVE.md) | You are touching the Android/iOS apps (KMP + Compose, TS-core bridge) |

Longer background, written for particular decisions rather than for onboarding:

- [Security model](../SECURITY-MODEL.md) — what is protected, what is not, and why.
- [Backend open-source plan](../BACKEND-OPENSOURCE-PLAN.md) — the least-privilege work contributors are expected to preserve.
- [Architecture](../SQUIDCLOUD_ARCHITECTURE.md) — the system at a level above the file tree.
- [UI/UX standard](../UI-UX-STANDARD.md) — the design contract every screen answers to.
- [Account settings system](../ACCOUNT-SETTINGS-SYSTEM.md) — the reference implementation for dense settings surfaces.
- [Agent guide](../agents/UI-UX-AGENT-GUIDE.md) — how automated agents are expected to read and change the UI.

## Rules of engagement

Three promises hold this product together. A change that breaks one is not a feature, whatever else it fixes.

**1. New writes stay zero-knowledge.** With the vault unlocked, a file is encrypted in the browser before upload. The server receives ciphertext, a public salt and a key label — never a key that can decrypt anything. If a task seems to need a server-side key, stop and read [ENCRYPTION.md](./ENCRYPTION.md).

**2. Legacy reads never break.** Files written by older versions — v2, v3, managed, BYOK, v4, and v5 behind its flag — keep decrypting through the path that wrote them. No ciphertext is rewritten, no key label is "cleaned up", no migration drops a column that old builds still read. Retiring a read path is a separate, deliberate release with a migration plan.

**3. The backend fails closed.** Row-level security stays on. Anonymous grants exist only where `scripts/e2e-invariant-allowlist.json` lists them, with a reason and a review date. Every edge function verifies its caller before it touches a privileged table. Nothing that can read or write another user's data is reachable unauthenticated.

Two habits follow:

- Never weaken auth, RLS, webhook verification or key handling to make a test pass. Fix the test.
- Never commit a secret. `.env.example` holds placeholders only; the Supabase anon key is public by design, the service-role key is not.

## How a change gets reviewed

Open a pull request that states the problem, the approach, what you tested, and any migration, security or compatibility consequence. Include a screenshot for interface changes. Keep the diff as small as the problem allows: a reviewer cannot verify a rewrite of a file they cannot hold in their head.

Crypto, migration and auth changes get a second reader and a written note on how legacy data still works afterwards.

## Reporting a problem

Security issues go through [SECURITY.md](../../SECURITY.md), privately, never as a public issue. Everything else can be an issue with the version from `/version.json` and the steps that reproduce it.
