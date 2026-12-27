# Codebase map

Where things live, and what a request passes through on its way to the database.

## Top level

| Path | What it is |
|---|---|
| `src/` | The web application: React 18, TypeScript, Vite, Tailwind |
| `supabase/functions/` | 90 Deno edge functions — the backend API surface |
| `supabase/migrations/` | 13 SQL migrations; the first is a production-derived baseline |
| `api/` | Vercel serverless functions: `/api/v1/*` proxy, media serving, cron, internal |
| `cli/` | Command-line client (TypeScript, tsup) |
| `sdk/` | Client SDKs: `sdk/js`, `sdk/python` |
| `packages/sde/` | SquidCloud Dispersal Engine: AssemblyScript/WASM plus the transports that push encrypted pieces to relays, DHT and file hosts |
| `electron/`, `android/`, `android-templates/`, `capacitor-plugins/` | Native shells and plugins |
| `public/` | Static assets, service worker, `version.json`, brand set |
| `scripts/` | Build, versioning, invariant, audit and render-check scripts |
| `docs/` | Specs, audits, runbooks, and these developer pages |
| `design-systems/`, `frameworks/`, `components/`, `content/` | Design source: tokens, component specs, content rules |

## Inside `src/`

| Path | Holds |
|---|---|
| `App.tsx` | Every route, all lazy-loaded, wrapped in `ProtectedRoute` where auth is required |
| `pages/` | Route-level screens. One file per route, no cross-imports between pages |
| `components/` | Feature components; `components/ui/` is the primitive layer, `components/dashboard/` the file manager, `components/encryption/` the key and BYOK cards, `components/settings/` settings sub-sections (CLI devices today) |
| `lib/` | Logic that has no JSX: crypto, storage providers, API clients, the v5 pipeline, `lib/squid-v5/` |
| `services/` | Stateful coordinators that talk to the backend and hold sessions: uploads, downloads, BYOK, MFA, AI jobs |
| `hooks/` | Reusable React state: `use-byok`, `use-plan-limits`, media queries |
| `contexts/` | React context: `AuthContext`, `BYOKContext`, `ThemeContext`, `BiometricAuthContext` |
| `integrations/supabase/client.ts` | The single Supabase client. Everything imports this; the harness aliases it to a fake |
| `styles/` | `tokens.css` (fonts, easing, radii, focus ring) and page-level CSS |
| `pages/docs/` | The in-app help content, as typed markdown objects rendered at `/help/docs/:slug` |
| `dev/` | Harness entry, fake Supabase client and fake session |
| `workers/` | Web workers (uploads, hashing) |

## Routes worth knowing

| Route | Screen | Notes |
|---|---|---|
| `/` | `Index` | Public landing |
| `/auth` | `Auth` | Sign in, sign up, passkey entry |
| `/dashboard` | `Dashboard` | The file manager: files, trash, shared, transfers |
| `/settings/account` | `AccountSettings` | The settings hub: nine sections, see [ACCOUNT-SETTINGS-SYSTEM.md](../ACCOUNT-SETTINGS-SYSTEM.md) |
| `/settings` | `Settings` | Older settings surface: security score, BYOK card, passkey |
| `/security` | `SecurityCenter` | Monitoring: threats, policies, audit |
| `/developer-api`, `/webhooks` | `DeveloperAPI`, `Webhooks` | Key and endpoint management |
| `/s/:shareId`, `/share/:shareId`, `/file/:id` | `SharePage` | Public share view; the last two are legacy paths kept alive |
| `/help/docs/:slug` | `Documentation` | In-app help, content from `src/pages/docs/` |
| `/help/docs/notes/:id` | `PatchNotes` | Release notes, content in `src/pages/PatchNotes.tsx` |
| `/cli`, `/cli/device`, `/cli/authorize` | CLI docs and device auth | |

Two routing facts that cost people an afternoon: `/settings` is a real page but a different one from `/settings/account`, and a path that does not exist renders the "This page doesn't exist" catch-all rather than throwing.

## What happens when a user uploads a file

1. `components/dashboard/` calls into `services/backgroundUpload.ts` or `FileUpdateService.ts`.
2. The upload policy in `lib/e2e-upload-policy.ts` decides the key label and refuses to escrow. A refused escrow throws before a byte leaves the device.
3. With the vault unlocked, `lib/e2e-v4.ts` encrypts in the browser: random per-file salt, random 96-bit IV per chunk, HKDF-derived file key, AES-GCM with AAD binding user, file, salt, version, chunk index and chunk count.
4. Storage goes through the Supabase client or a provider bridge; the server sees ciphertext plus a public salt.
5. The file row records metadata and a key *label* — never key material. A database trigger rejects anything that is not a label or a salted fingerprint.

Downloads reverse the same path, choosing the decryptor by the label that wrote the file. That branch is why old files still open; see [ENCRYPTION.md](./ENCRYPTION.md).

## Where to put new code

- **A new screen** → `src/pages/`, one route in `App.tsx`, lazily imported. Read [FRONTEND.md](./FRONTEND.md) first.
- **A new dialog or panel inside a screen** → `src/components/`, and compose the page primitives rather than a fresh card.
- **A backend call** → prefer an existing edge function; if you need a new one, see [BACKEND.md](./BACKEND.md).
- **Pure logic** → `src/lib/`, with a test beside it when it has a decision in it.
- **A background job or session** → `src/services/`.
- **Help content** → one of the category files in `src/pages/docs/` (`features.ts`, `guides.ts`, …); `src/pages/docs/index.ts` collects them into categories.
