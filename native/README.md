# SquidCloud Native

Native Android + iOS apps in one Kotlin Multiplatform project. The UI is
Jetpack Compose (Compose Multiplatform) written once in `shared/` and
hosted by a thin Android shell (`androidApp/`) and a thin Swift shell
(`iosApp/`). The backend is the universal TypeScript stack every
SquidCloud client already uses — Supabase Auth, PostgREST, Storage and
the Deno Edge Functions in `supabase/functions/` — called over plain
HTTPS from `shared/.../data/SquidApi.kt`. No backend changes were needed.

Capacitor is gone: the old `android/` shell, `capacitor.config.ts`,
`capacitor-plugins/`, `@capacitor/*` dependencies and the web-side
Capacitor branches were removed (web fallbacks now use browser APIs).
This directory replaces them.

## Layout

```
native/
  settings.gradle.kts / build.gradle.kts / gradle/libs.versions.toml
  shared/                 common Kotlin + Compose UI (Android + iOS)
    src/commonMain/kotlin/live/squidcloud/app/
      Main.kt             app root: auth gate + four-tab shell
      theme/              design tokens ported from the web product
      components/         PixelMark, fields, hairline rows, segments
      components/icons/   GitHub/Google/Discord vectors (exact path data
                          from mobile references/authpage.html)
      nav/                AppViewModel (Splash → Auth → Onboarding → Main)
      data/               SquidApi (Supabase contract), Models,
                          Platform expects, TsCoreBridge
      screens/            Auth, Onboarding, Dashboard, AccountSettings,
                          DeveloperApi, Support
    src/androidMain/      HttpURLConnection transport, SharedPreferences
                          session store, bundled Lato fonts (res/font)
    src/iosMain/          NSURLSession transport, NSUserDefaults store,
                          MainViewController entry
  androidApp/             Android host (MainActivity, manifest, icons)
  iosApp/                 Swift host sources (generate the Xcode project
                          from the shared framework — see iosApp notes)
```

## Vault cryptography (native, byte-identical to web)

Master-key wrap/unwrap, recovery-phrase rewrap, and the zk vault-key
derivation run in pure Kotlin (`data/VaultCrypto.kt`: PBKDF2-HMAC-SHA256
600k create / 310k rewrap, AES-256-GCM with a generated S-box, HKDF over
the BIP39 seed) — the same stored formats as `key-derivation.ts`,
`master-key-rewrap.ts`, and `zk/recovery-master.ts`, so credentials
sealed on native unlock on web and vice versa. `VaultSession` holds keys
in memory only and is locked on sign-out. Dashboard prompts to create
the vault when no `master_keys` row exists (web: AuthContext's setup
modal) and to unlock when locked. File-content encryption pipelines
(res54/v4 chunks) are the remaining TS-core piece.

## The TypeScript core bridge

Zero-knowledge crypto (vault create/unlock, master-key rewrap, file
encrypt/decrypt) stays in TypeScript exactly once, in
`packages/squid-core`, and runs in an embedded JS engine next to the UI:
QuickJS on Android, JavaScriptCore on iOS. The contract is a small
JSON protocol (`packages/squid-core/src/protocol.ts`, mirrored by
`TsCoreBridge` in Kotlin): `core.health`, `vault.create`,
`vault.unlock`, `vault.lock`, `vault.state`,
`vault.rewrapAfterPasswordReset`, `file.encryptForUpload`,
`file.decryptForPreview`.

Until the engine actuals land, `UnavailableTsCore` is wired in and vault
methods fail loudly. Everything else — auth, file listing, API keys,
support — needs no JS engine and works over HTTPS today. Files are
never treated as plaintext while the vault is locked; the Dashboard
says so instead of pretending to open them.

## Screens (v1 scope)

| Native screen | Web counterpart | Wiring |
|---|---|---|
| Auth | `src/pages/Auth.tsx` (+ `mobile references/authpage.html` design) | sign-in/up, signup guard, forgot/reset + rewrap, PKCE OAuth, MFA step, passkey attempt |
| OnboardingSetup | `src/pages/OnboardingSetup.tsx` (+ `mobile references/sqc-onboarding.html`) | avatar upload + `complete_onboarding` RPC, passkey registration, BYOK sheet via TS core |
| Dashboard | `src/pages/Dashboard.tsx` (Files) | folder/file listing over PostgREST |
| AccountSettings | `src/pages/AccountSettings.tsx` | profile/security/vault rows, sign-out |
| DeveloperApi | `src/pages/DeveloperAPI.tsx` | keys via `api-key-management`, endpoints |
| Support | `src/pages/SupportPage.tsx` | tickets via `support-ops` |

## Building

Requires JDK 17 and Android SDK (API 35). This sandbox has neither, so
the project has not been compiled here yet — first build on a dev
machine may surface version-pin adjustments in
`gradle/libs.versions.toml`.

```bash
# generate the wrapper once (if gradlew is absent)
cd native && gradle wrapper

# backend config (never commit a private deployment's key)
# edit gradle.properties: squid.supabase.url / squid.supabase.anonKey
# (the SquidCloud project's anon key is public-by-design, like the web's)

./gradlew :androidApp:installDebug
```

iOS: open the generated Xcode project that links the `Shared`
framework (`iosApp/ContentView.swift` is the whole host), set
`SQUID_SUPABASE_URL` / `SQUID_SUPABASE_ANON_KEY` in Info.plist, and
register the Lato fonts under `UIAppFonts` for exact type metrics
(iOS currently falls back to the system sans at the same weights).

Signing: `androidApp` reads `SQUIDCLOUD_KEYSTORE_PATH`,
`SQUIDCLOUD_STORE_PASSWORD`, `SQUIDCLOUD_KEY_ALIAS`,
`SQUIDCLOUD_KEY_PASSWORD` (env or gradle properties) — same story as
the old shell, nothing committed.

## Passkeys, OAuth, and Android App Links

Passkeys run **on the TS site**, same flow as web
(`src/lib/webauthn.ts` + the `passkey-auth` Edge Function): the native
buttons open `https://squidcloud.vercel.app/passkey?mode=login|register`
in the browser, the ceremony completes there, and the result returns
via `live.squidcloud.app://auth` deep link (implicit tokens for
sign-in, `?passkey_registered=1` for registration).

Why not Credential Manager directly? The server verifier
(`supabase/functions/passkey-auth/verify.ts`) requires
`client.origin === "https://squidcloud.vercel.app"` exactly, but
Android assertions carry an `android:apk-key-hash:` origin and are
rejected. The browser ceremony's origin matches. Because the ceremony
runs in the browser, passkeys also need **no assetlinks at all**.

### Open-by-default links (Android App Links + iOS Universal Links)

Domain `squidcloud.vercel.app`, claimed paths `/oauth/*`, `/dashboard*`,
`/auth*` — everything else (pricing, checkout, share pages) stays in
the browser. Android: `autoVerify` intent-filter in the manifest +
`public/.well-known/assetlinks.json`. iOS: Associated Domains
entitlement (`iosApp/SquidCloud.entitlements`) +
`public/.well-known/apple-app-site-association`, URLs forwarded via
Swift `onOpenURL` into the shared `parseSquidDeepLink`. Both files are
templates: replace the assetlinks SHA-256 fingerprints (release +
Play App Signing) and the AASA Team ID, deploy, then verify
(`adb shell pm verify-app-links --verify-all`; tap a claimed link on a
physical iOS device). See `iosApp/README.md`.

OAuth is PKCE end to end (app-scheme return `live.squidcloud.app://oauth/callback` — add it to the Supabase Auth redirect allowlist; the https web callback would strand the session in the browser): verifier stored in the session store,
S256 challenge, universal-link return to `/oauth/callback` (plus
`/dashboard` for signup confirmations), provider `?error=` surfaced,
code exchanged in the shared root. Recovery returns via
`live.squidcloud.app://auth?type=recovery`.

The photo picker (Onboarding avatar) is registered in `MainActivity`
and driven through `AndroidHost`; share-intent files
(`ACTION_SEND(_MULTIPLE)`) queue in `AndroidHost.sharedUris` and show
in Dashboard as queued-on-device until the TS core seals uploads.

## Status / honesty

- Web build: Capacitor-free; verified by inspection + type surface
  compatibility (full `vite build` could not run in the authoring
  sandbox — no SWC binding for its platform; re-run `npm run build`
  on a normal dev machine).
- Native: sources complete for the six v1 screens; **not yet compiled**
  (no JDK/Android SDK in the authoring sandbox).
- TS core: protocol + handlers registry real; crypto handlers are
  `NOT_IMPLEMENTED` stubs that fail loudly until each `src/lib` module
  is ported behind the bridge.
- Passkey: TS-site browser flow (login + registration) wired on both
  platforms; results return via deep link. No assetlinks needed.
- Session storage: SharedPreferences / NSUserDefaults for now;
  TODO(security) markers point at Keystore/Keychain before release.
