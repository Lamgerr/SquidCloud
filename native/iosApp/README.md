# SquidCloud iOS host

The whole iOS shell is `ContentView.swift` + `SquidCloudApp.swift`: the
Kotlin Multiplatform `shared` module produces the `Shared` framework,
and Swift only hosts its `ComposeUIViewController` and forwards opened
URLs into it.

## App icon

`AppIcon-1024.png` (from `public/logo-1024.png`, the cross on a
near-black tile) is ready for the Xcode asset catalog's 1024pt slot
when the project is generated; derive the remaining sizes from it.

## Open-by-default links (Universal Links)

Domain: `https://squidcloud.vercel.app`
Claimed paths: `/oauth/*`, `/dashboard*`, `/auth*` (OAuth return,
signup-confirmation landing, auth/recovery links).

One-time setup:

1. **Deploy the AASA file.** `public/.well-known/apple-app-site-association`
   in the web repo is served by Vercel at
   `https://squidcloud.vercel.app/.well-known/apple-app-site-association`.
   Replace `REPLACE_TEAM_ID` with your Apple Team ID
   (`<TEAMID>.live.squidcloud.app`) and deploy. It must serve 200 with a
   JSON/content-type body, no redirect, no `.json` extension.
2. **Entitlements.** Add `SquidCloud.entitlements` to the app target
   (or enable the Associated Domains capability and add
   `applinks:squidcloud.vercel.app`). The file in this directory is
   ready to reference.
3. **URL scheme (for recovery links).** Add a URL type with scheme
   `live.squidcloud.app` in Info.plist (`CFBundleURLTypes`) so
   `live.squidcloud.app://auth?type=recovery…` also opens the app.
4. **Test.** Tap a `https://squidcloud.vercel.app/oauth/callback?code=test`
   link from Notes/Messages on device (simulator universal links are
   unreliable): the app should foreground and surface the auth error
   toast for the bogus code. Cold start behaves the same via
   `onOpenURL`.

URL parsing/exchange lives in shared Kotlin (`parseSquidDeepLink` in
`Main.kt`, `handleOpenURL` in `MainViewController.kt`), identical to
Android.

Android equivalent: `androidApp` manifest App Links +
`public/.well-known/assetlinks.json` (replace the placeholder SHA-256
fingerprints with your release + Play App Signing certs, then verify
with `adb shell pm verify-app-links --verify-all`).
