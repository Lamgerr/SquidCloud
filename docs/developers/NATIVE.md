# Native apps

The native Android/iOS apps live in `native/` (Kotlin Multiplatform +
Compose Multiplatform). Capacitor was removed in Dec 2026: the web app
no longer ships a WebView shell, and its remaining platform shims
(`src/utils/mobile.ts`, download/share helpers) are browser fallbacks.

## Shape

- **One UI codebase.** All screens are Compose in
  `native/shared/src/commonMain`. `androidApp/` is a thin host
  (MainActivity, manifest, adaptive icon); `iosApp/` is a thin Swift
  host for the shared framework. Platform code is limited to the
  expect/actual seams in `data/Platform.kt` (HTTP, session store,
  fonts, passkey, urls).
- **Backend is the universal TS stack.** `SquidApi` speaks the same
  Supabase contract as the web client: Auth REST, PostgREST tables,
  and the TypeScript Edge Functions (`support-ops`,
  `api-key-management`, `kza-signup-guard`, `emit-signal`) plus the
  `/api/internal/vault` BFF for vault-master-meta / security events.
  No backend code changed for native.
- **Vault crypto is native and byte-identical.** Master-key
  wrap/unwrap (PBKDF2 600k/310k + AES-GCM), recovery rewrap
  (BIP39 seed → HKDF), and the zk vault-key derivation (legacy @310k,
  v2 salt @600k) run in pure Kotlin (`data/VaultCrypto.kt`) against the
  exact stored formats — credentials sealed on native unlock on web.
  File-content pipelines (res54/v4) remain the TS-core piece behind
  `TsCoreBridge`; until the engine actuals land those calls fail loudly
  with `TS_CORE_UNAVAILABLE` — never silently.

## Auth parity

`AuthScreen` follows `src/pages/Auth.tsx` + `AuthContext` logic inside
the `mobile references/authpage.html` design: guarded signup
(fail-open), mapped sign-in errors, `login_sessions` insert, success
security-event, MFA (aal1 + verified TOTP) gate before the shell,
PKCE OAuth with the https universal-link return, recovery deep link
(`live.squidcloud.app://auth?type=recovery`), and the reset sequence
phrase → rewrap (TS core) → `master_keys` PATCH → password update →
`password_changed` signal.

## Passkeys and App Links

Passkeys run on the TS site (`/passkey` page → `webauthn.ts` →
`passkey-auth` function), because the server verifier requires the
`https://squidcloud.vercel.app` origin while Android Credential Manager
assertions carry an `android:apk-key-hash:` origin and are rejected.
Native buttons open that page in the browser; sign-in returns implicit
tokens and registration returns `?passkey_registered=1` via deep link.
No assetlinks are needed for passkeys. (https App Link verification
still wants real SHA-256 fingerprints in
`public/.well-known/assetlinks.json` — release keystore + Play App
Signing; the committed file is a template.)

Open-by-default domain links (`squidcloud.vercel.app` → `/oauth/*`,
`/dashboard*`, `/auth*`) are claimed via Android App Links (manifest +
`public/.well-known/assetlinks.json`) and iOS Universal Links
(`iosApp/SquidCloud.entitlements` +
`public/.well-known/apple-app-site-association`); both hosts feed the
shared `parseSquidDeepLink`. Fingerprints/Team ID in those files are
placeholders until the signing certs exist.

## Rules

- Native reads follow the same never-break-legacy rule as the web:
  listing/decrypt paths must keep handling older file formats. The TS
  core is where those paths live — do not reimplement crypto in Kotlin.
- Never commit keys. Supabase URL/anon key come from gradle properties
  (`squid.supabase.*`) or, on iOS, Info.plist build settings.
- Session tokens currently sit in SharedPreferences/NSUserDefaults;
  move them to Keystore/Keychain before any release build.
