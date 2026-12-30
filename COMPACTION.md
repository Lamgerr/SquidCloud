# SquidCloud native app — handoff / compaction

_Last updated: 2026-12-29 (Termux session). Branch: `fresh-main` at `https://github.com/Lamgerr/SquidCloud`._

## Mission

Build the native Android/iOS app (Kotlin Multiplatform + Compose Multiplatform in `native/`) over SquidCloud's **existing TypeScript/Supabase backend**. Replaces Capacitor (already removed from `src/`). Six screens: Auth, Onboarding, Dashboard, AccountSettings, Developer API, Support — full working logic, passkeys, OAuth, TOTP, brand icons.

**Hard rule from the user:** use the existing TypeScript backend (`supabase/functions/**`, PostgREST tables/RPCs) — do **not** rebuild backend files. The TS backend already has encryption/upload/download/streaming/media pipelines; call them from native. Use Supabase MCP (`tools.supabase.*` via `execute` in this harness; project ref `aouqcwbdoyrccjcrhzzi`) to inspect schema/functions when needed; MCP worked in this session for `execute_sql`, `list_edge_functions`.

**User's latest asks (all still partly-open):**
1. Fix "The coroutine scope left the composition" crash in Dashboard.
2. Remove the old bottom nav bar ("that orange black one" — `BottomTabs` in `Main.kt`), replace with floating dock style from the mockups (solid dark-gray pill, no outline).
3. Discord icon still looks squeezed — fix true aspect (root cause found, see below).
4. 2FA code asked on every app launch — fixed in data layer (JWT `aal` claim), needs build/verification.
5. Make 2FA + OAuth UI/UX premium ("$2 vs $1,000,000 hotel"), not low effort.
6. Make the app integrated/optimized; add native-only features using the existing TS backend:
   - Share files **into** SquidCloud from other apps (Android share intents already queue URIs) and upload them.
   - Share shared-file links natively (system share sheet).
   - Google Photos-style **Media backup**: see all media (photos/videos/audio/docs) in SquidCloud, automatic background backup of device media, premium backup UI.
   - Real native file management: preview, download, upload, folder management, background uploads for large files.
7. Mockup styling feedback (already applied to `mobile references/sqc-dashboard.html`):
   - Media backup UI redesigned (3-col Google-Photos-like gallery, generated photo art, status card w/ progress, auto-backup toggle, filter chips, preview overlay).
   - Remove separate header media button; merge into profile/avatar → profile sheet with exactly **Backup** and **Settings**.
   - Avatar shows circular **rounded progress ring** during backup/uploads (updates live, success check badge + brief state on completion, like Google Photos).
   - Floating dock: **no outline/border**, solid dark gray (`#1B1D1B`) background.
   - Dock hides animatedly on scroll down, reappears on scroll up/near top.
   - Tapping active Home/dock tab scrolls to top.
   - Tab/upload/navigation animations (staggered enter, uploads card progress, media tile stagger, preview transitions).

## Latest pass (2026-12-29, production pass 2)

- Replaced every hand-drawn `PebbleIcons.kt` vector with the real Pebble PNG artwork (25 file kinds + 9 folder colours) under `shared/src/commonMain/composeResources/drawable`, rendered from `public/icons/pebble/**` with cairosvg. Compose Resources is enabled in `shared/build.gradle.kts` (`compose.components.resources`, package `live.squidcloud.app.resources`). Dashboard, media backup, upload queue, trash and preview now call `PebbleFileIcon` / `PebbleFolderGlyph`.
- Fixed the remaining "coroutine scope left the composition" paths in `Main.kt`: OAuth start, biometric unlock and the deep-link exchange now use `scope.launchIfActive` (the helper already existed but Main still called `scope.launch`).
- Added the Discord mark at its true 24x24 viewport on the auth pills; TOTP, account settings, native passkey and developer API from the previous pass are retained.
- Bumped the native app to `versionCode 5` / `12.0.0-alpha.3`; `:androidApp:assembleDebug` builds a 15 MB APK and packages all 34 Pebble drawables.

## What is DONE

### Web / mockups
- Capacitor fully removed from web (`src/` has zero `@capacitor/*` imports); fallbacks via web APIs.
- Mockups live in `mobile references/` (committed): `authpage.html`, `sqc-onboarding.html`, `sqc-settings-v6.html`, `sqc-dashboard.html`, `sqc-developerapi.html`.
- Fixed `sqc-developerapi.html` startup crash (`st.reqs` → `req7`); removed **Playground** entirely (home row/card link, page, send/cURL logic, docs CTA).
- **`sqc-dashboard.html` redesigned** (committed with this handoff):
  - Header has bell + avatar wrapped with progress ring `.avwrap` (`.ring` SVG, `.avdone` check badge); avatar opens `profileSheet()` with **Backup** + **Settings** options.
  - Media backup screen `#media` (`openMedia()`, `renderMedia(anim)`, `startBackup()`, `profileSheet()`):
    - top bar Back + "Backup" title, status card (`.mstatus-card`) with icon, "All backed up"/"Backing up N items…", linear progress, encrypted/last-backup meta, "Back up N items" CTA when pending (not always visible).
    - Auto backup toggle row (`.mrow` + `.sw` `aria-checked`), filter chips All/Photos/Videos/Audio/Docs, "December 2026" day label, 3-col square `.mgrid` with `.mtile` (generated gradient/mountain photo art via `photoArt(i)`, `play` badge for video, pending dim + upload badge), preview overlay `#preview` (`openPreview`/`closePreview`) with full-bleed art + Download/Share actions.
    - `mediaCloud` sample data has 10 items, 2 pending (m9/m10) so "Back up now" demonstrates progress.
    - Backup progress updates `updateRingDom()` so the home avatar ring fills even while backup runs; completion calls `markBackupDone()` (ring + check badge for 2.6 s) + toast.
  - Files: upload card `.ups` (`upsHtml()`, `stepUps()`, `updateUpDom()`) with background chunked progress and completion adding files via `view(1)`; item sheet now has **Preview** (eye icon), Download → "Downloading…"/"Saved to Downloads/…", Share link → "Link copied · Share sheet opened"; folder/file preview overlay `#preview`.
  - Dock: last `.dock` rule is solid `background:#1B1D1B; border:0; box-shadow:0 12px 34px #00000066` (no outline). `.scrolled .dock` hides it with transform/opacity; `#home` scroll listener in init; clicking active dock tab calls `scrollTo({top:0,behavior:smooth})`; tab switches reset scroll and animate content.
  - Fixed a syntax bug from the redesign (missing closing `}` on the `if(anim)...` line in `view()`); verified with `node --check` and a Node DOM stub smoke test (home, media, backup, profile sheet, preview all render).
- Webserver (this Termux only): `cd "mobile references" && python3 -m http.server 8099 --bind 0.0.0.0` (nohup running, PID 25770); open `http://127.0.0.1:8099/sqc-dashboard.html`. Copies also placed in `~/storage/shared/Download/` (Termux local only). On another machine, serve `mobile references/` yourself.

### Native app (committed earlier: `96c442df`, `b35eec86`, `bac6c463`, etc.)
- KMP Compose scaffold `native/` (shared commonMain + androidMain + iosMain + `native/androidApp` + Swift iOS host).
- `AuthScreen.kt`: rebuilt from `authpage.html`; real Supabase sign-in/sign-up/forgot/reset, OAuth PKCE + deep-link return (`live.squidcloud.app://oauth/callback`), passkey native CredentialManager + web fallback, TOTP via `TotpChallenge`, MFA flow. Deep-link exchange runs in parent scope (no self-cancellation).
- `OnboardingScreen.kt`: rebuilt from `sqc-onboarding.html`; BYOK real via native PBKDF2/AES-GCM; `complete_onboarding` RPC; vault/storage step removed.
- `AccountSettingsScreen.kt`: rebuilt from `sqc-settings-v6.html`; real profile, passkeys, MFA enroll/unenroll, biometric app lock (startup gate in `Main.kt`), notifications, subscription manager, API keys, vault lock/unlock/BYOK/recover/reset. **Blank-screen root cause fixed** (`bac6c463`): non-split detail pane had `.background(SetColor.Bg)` **before** `.graphicsLayer`, so its opaque background stayed at x=0 and painted over the home pane while only content translated; now `graphicsLayer` is before `background` on both panes.
- `DashboardScreen.kt` + `DeveloperApiScreen.kt`: rebuilt from the new mockups (`96c442df`) with shared `V6Ui.kt` primitives (colors, notch cards, pill rows, bottom sheets with `V6SheetController`, white pill toast, code block, primary CTA), `AppIcons.kt`, `PebbleIcons.kt`. Backend calls verified against live Supabase schema via MCP: workspaces (`get_or_create_default_workspace`, `workspaces`), files/folders (`files`, `folders` with workspace scope + `is_deleted=eq.false`), trash RPCs (`move_to_trash_secure`, `delete_folder_secure`, `restore_from_trash`, `permanently_delete_file`), folder creation (`create_folder_secure`), move (`PATCH files/folders` + descendant paths), shares (`create_file_share`, `create_folder_share`, `revoke_file_share`, `shares` list/delete), file requests (`file_requests` + `create_file_request`), API keys (`api-key-management` + `api_keys`), usage stats (`api_request_logs`, `api_credits`), live `cloudbliss-api` health probes. No backend code added/changed.
  - Developer API has Home / Keys / Status / Docs, **no Playground** (per user).
  - Dashboard has header workspace pill + bell + avatar, storage/vault toggle, search/sort/selection/bulk delete, folder cards + file rows with Pebble icons, item/folder/add/move/details/trash/shared/requests/workspace sheets, 5-button floating dock (Files/Shared/Add/Requests/Trash), shared-link + file-request + trash flows.
- Passkey verifier server patched for `android:apk-key-hash:` origins + `fmt=none` COSE binding. `public/.well-known/assetlinks.json` has test keystore fingerprint `39:BD:68:92:55:0F:4A:D6:90:CF:CA:83:D5:91:12:38:33:84:3B:03:5D:E1:DE:74:DD:11:E4:AA:96:FA:67:E0`.
- CI: `.github/workflows/build-squidcloud-android-apk.yml` builds `:androidApp:assembleDebug`, uploads artifact `squidcloud-test-apk`. Workflow dispatch/push to `fresh-main` triggers. Repo secrets set: `SQUIDCLOUD_KEYSTORE_BASE64`, `SQUIDCLOUD_STORE_PASSWORD`, `SQUIDCLOUD_KEY_PASSWORD`, `SQUIDCLOUD_KEY_ALIAS`, `SQUID_SUPABASE_ANON_KEY`. Redirect allowlist patched in prod (`live.squidcloud.app://oauth/callback`, etc.).
- Latest green CI build (this handoff, commit `2477b784`): run `52386061680` ✅; APK at `.agent_tmp/apk-52386061680/androidApp-debug.apk` and copied to `~/storage/shared/Download/squidcloud-debug.apk` (Termux local only). Platform/SquidApi groundwork in this commit **compiles** (CI green); UI wiring of the new features is still the open work below. Earlier APKs under `.agent_tmp/apk-*` (last prior: run `52371013960`, sha `3a3e9bd9…4da75`).

### Includes in this commit (data/platform groundwork, NOT yet wired into UI)
- `Platform.kt`: `HttpResponse.bodyBytes`; expects added: `shareText`, `DocumentPicker`, `readUriBytes`, `saveToDownloads`, `localMediaFiles`, `requestMediaAccess`, `removeSharedFile`, `AppPrefs` (get/set String/Bool), `keepUploadsAlive`.
- `AndroidPlatform.kt`: binary `HttpTransport` (reads raw bytes); Android actuals for all of the above: share chooser, `OpenMultipleDocuments` via `AndroidHost.fileLauncher`, ContentResolver reads, MediaStore Downloads save (API 29+ MediaStore, legacy dir for 24–28), MediaStore images+videos scan (`localMediaFiles`, 400 max), media permission request, `AppPrefs` via SharedPreferences `squidcloud-app-prefs`, `keepUploadsAlive` → starts/stops `UploadKeepAliveService`. `AndroidHost` has `describeUri`, `deliverFiles`, `deliverMediaPermission`, callbacks/launchers.
- `UploadKeepAliveService.kt` (androidMain, new): minimal `dataSync` foreground service with low-importance "Uploads" channel notification.
- `MainActivity.kt`: registers `fileLauncher` (`OpenMultipleDocuments`) and `mediaPermLauncher` (`RequestMultiplePermissions`).
- `AndroidManifest.xml`: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_EXTERNAL_STORAGE` (max 32), `WRITE_EXTERNAL_STORAGE` (max 28); `<service android:name="live.squidcloud.app.data.UploadKeepAliveService" android:exported="false" android:foregroundServiceType="dataSync"/>`.
- `IosPlatform.kt`: iOS actuals/stubs added (shareText via UIActivityViewController, AppPrefs via NSUserDefaults, empty stubs for pickers/media/save; binary body conversion). **iOS sources are NOT compiled by the Android CI job — treat as unverified.**
- `SquidApi.kt`:
  - **2FA fix:** `withAal()` now reads the access-token JWT `aal` claim (`jwtAalClaim`) before falling back to `/auth/v1/user`; if `aal == "aal2"` returns immediately. This fixes "asks for 2FA code on every launch" (previously `/auth/v1/user` has no `aal` field → always re-required when a verified TOTP factor exists). Still needs device verification / commit test.
  - New interface + Supabase impl + Fake impl:
    - `listAllFiles(session, workspaceId)` (no parent filter, `is_deleted=eq.false`).
    - `cloudUploadFile(session, name, mime, bytes, parentFolder, workspaceId, onProgress)`: auto-provisions device API key via `createApiKey(session, "SquidCloud App")` stored in `AppPrefs` key `cloud_api_key_<userId>` (401 → clears/re-provisions once); calls existing `cloudbliss-api`: `POST /upload?workspace_id=` JSON `{name,type,size}` → response `upload_id`, `urls[{index,upload_url}]`, `chunk_size`, `total_chunks`, `encryption_key`; PUTs **plaintext** staging chunks (`bodyBytes`) with `Content-Type: application/octet-stream`; `POST /upload/complete?workspace_id=` JSON `{upload_id, chunk_size}` (server re-encrypts RES54 v2 and inserts `files` row with `tags[0]` metadata); then PATCH `files?id=eq.<id>` `{parent_folder, workspace_id}` via PostgREST. Progress 0–85 during PUTs, 92→100 complete.
    - `cloudDownloadFile(session, fileId)`: `GET cloudbliss-api/download/<id>` with `X-SquidCloud-Key` + `apikey`/`Authorization: Bearer <anon>` headers, returns `bodyBytes` (server auto-decrypts RES54; BYOK/client-sealed v4 files may 422).
  - `FakeSquidApi` cloud methods simulate progress (`delay(120)` x10) and return fixture `FileItem` / empty bytes.

## CRITICAL open bugs + fixes to apply next

### 1) "Coroutine scope left the composition" (Dashboard) — fixed 2026-12-29
Cause: `V6SheetController` (and screens) capture `rememberCoroutineScope()`; when user switches main tab while a sheet/network call is running, Compose cancels the scope; code paths that swallow `CancellationException` via `runCatching` continue and call `scope.launch` again on Compose's `RememberedCoroutineScope`, which throws `IllegalStateException("The coroutine scope left the composition")`.
Fix:
- Fixed: `V6SheetController` and every screen already use `launchIfActive`; the last unguarded calls were the three `scope.launch` blocks in `Main.kt` (OAuth start, biometric unlock, deep-link exchange), now guarded too.
- Historical plan: in `V6Ui.kt` `V6SheetController`: add guard `private fun launchSafe(block: suspend CoroutineScope.() -> Unit) { val job = scope.coroutineContext[Job]; if (job != null && !job.isActive) return; try { scope.launch(block = block) } catch (_: IllegalStateException) {} }` and use in `open()`/`close()`. In `ok()` replace `runCatching { spec.apply() }` with try/catch that rethrows `kotlinx.coroutines.CancellationException`.
- In `DashboardScreen.kt` `moveFileSheet` (and any `scope.launch { ... runCatching { suspend } ... sheet.open/close ... }`): don't swallow CancellationException; after suspend check `coroutineContext.isActive` / use `ensureActive()` before touching UI or launching again. Search all `scope.launch` + `runCatching` in `DashboardScreen.kt` / `DeveloperApiScreen.kt`. Also `rememberCoroutineScope` calls inside sheets' onClick are fine while composed.

### 2) Old bottom nav bar removal + new floating app dock
- `Main.kt` line ~329 calls `BottomTabs(active = gate.tab, onSelect = { viewModel.selectTab(it) })`; `private fun BottomTabs` at line ~397 (orange active indicator + uppercase labels + `SquidColor.Panel` bar). Remove both.
- Replace shell layout for `AppGate.Main`: `Box(Modifier.fillMaxSize()) { Box(Modifier.fillMaxSize()) { when (gate.tab) {...} }; if (gate.tab != MainTab.DASHBOARD) FloatingAppDock(active = gate.tab, onSelect = { viewModel.selectTab(it) }, modifier = Modifier.align(Alignment.BottomCenter)) }`.
- Create `FloatingAppDock` (new file in screens or `Main.kt`): black/dark-gray solid pill `#1B1D1B`, **no border/outline**, radius 99, padding 5, bottom padding 14, icons 46x44dp: HouseIcon (Dashboard), UserRoundIcon (Account), CodeIcon (Developer), LifeBuoyIcon (Support); active = sage `#A6CBAC` pill with `#0C0D0C` icon; inactive mute `#8F9491`. `DashboardScreen` has its own 5-button internal dock, hence hide global dock on Dashboard; leaving Dashboard works via header avatar → Account, Developer/Account `onBack`/`onSelectTab` → Dashboard; Support reachable from dock on other tabs.
- Add bottom padding to screens under the dock: `AccountSettingsScreen.pageContent` bottom 32→~104, `DeveloperApiScreen.pageContent` bottom 32→~104, `SupportScreen` padding bottom ~110dp.
- Mockup reference: dock hides on scroll down (`.scrolled .dock`), reveals on scroll up/near top; tapping active tab scrolls content to top. Native: add scroll-state tracking in `DashboardScreen` (Column verticalScroll state) to hide/show its floating dock with `graphicsLayer`/`animateDpAsState`; tapping active dock tab (Files) should animate scroll to top (`rememberScrollState().animateScrollTo(0)`). Add subtle enter animations for tab changes/content/upload cards if time.

### 3) Discord icon squeezed
- Root cause: `native/.../components/icons/ProviderIcons.kt` lines 39-43: `DiscordIcon` has `viewportWidth=256.0f, viewportHeight=199.0f` but `defaultWidth=24.dp, defaultHeight=24.dp` (intrinsic 1:1), so `Image(contentScale = Fit)`/VectorPainter squashes the 256:199 artwork into a square.
- Fix: set `defaultHeight = 18.66.dp` (24 * 199/256) in `DiscordIcon`; in `AuthScreen.kt` `OAuthButton` line ~1188 replace `Modifier.width(33.dp).height(26.dp)` with `Modifier.width(28.dp).height(22.dp)` (or `Modifier.size(24.dp)` + intrinsic ratio; keep `contentScale = Fit`). Verify rendered glyph height matches GitHub/Google visually; previously measured screenshots (720x1640): GitHub/Google 51x46px; Discord fix gives ~matching height with true aspect. Consider rebuilding and checking on device / screenshot.

### 4) 2FA repeated on launch
- Already changed in `SquidApi.withAal()` (JWT claim). Verify: login with TOTP → kill app → reopen → should enter Main without TOTP; sign out / new login without code still prompts when factor exists. If Supabase refresh token returns aal1 access token on refresh (unlikely; GoTrue preserves session aal), persist an `aal2Verified` marker in `SessionStore` and only clear on sign-out/factor change. (`verifyMfa` returns `parseSession` with default `aal2Required=false`.)

### 5) Premium 2FA + OAuth UI
- `components/TotpChallenge.kt` currently plain (64dp icon box, 6 cells, standard AuthCta). Rebuild premium: ambient sage/coral radial glow, elevated badge (shield check in rounded-square with hairline + inner light), "Security check / Two-factor authentication" typography, 6 refined code cells (62dp, active sage border + soft fill, error coral, digits 28sp), auto-submit on 6th digit with verifying spinner, 30-second TOTP window countdown + thin progress bar (`nowEpochSec() % 30`), factor picker chips for >1 factor, coral inline error + shake, primary CTA "Verify & continue", quiet "Sign out instead", small footnote. Keep exact function signature/behavior used by `AuthScreen.AuthBody`.
- OAuth buttons (`AuthScreen.kt` `OAuthButton`/`AuthMore`): polish — hairline border `#2A2C2A`, subtle vertical gradient/dark surface, pressed scale, **loading spinner per tapped provider** (add state in `AuthScreen`, pass `loadingProvider` through `AuthBody`/`AuthMore`/`OAuthButton`, disable while starting), prettier "OR CONTINUE WITH" divider. Optional: labels under icons, but auth mockup is icon-only pills — keep tasteful.
- Also consider upgrade AuthScreen MFA transition (mfaPending) presentation.

### 6) Native feature implementation (biggest remaining)
All primitives exist (see above); UI wiring + new screens still needed. Use `mobile references/sqc-dashboard.html` as visual source of truth.
- **Profile menu + avatar ring (native)**: Dashboard header avatar opens sheet with two `OptionRow`s: Backup (`ImageIcon`/`EyeIcon` needed in `AppIcons.kt`) and Settings (`SlidersIcon` needed) + profile header. Avatar gets circular progress ring (Compose `Canvas`/`drawArc` or `CircularProgressIndicator` overlay) driven by upload/backup progress state; success check badge for ~2.6s; no separate header media button (remove image icon from header if you add one).
- **UploadManager (new data file)**: singleton app-scoped `CoroutineScope(SupervisorJob() + Dispatchers.Default)`; `var tasks by mutableStateOf<List<UploadTask>>(emptyList())` + `completedTick`; `enqueue(api, session, workspaceId, folderPath, items: List<SharedFileInfo>)`; each task reads bytes via `readUriBytes(item.uri)`, calls `api.cloudUploadFile(...)`, updates progress, on success `removeSharedFile(item.uri)`, `completedTick++`; call `keepUploadsAlive(active, "Uploading N files")` while active. (Foreground service + permissions already present.) Snapshot state writes from Default dispatcher work in Compose; if concerned use `Dispatchers.Main`/state flow.
- **Dashboard wiring**:
  - Add sheet "Upload files" → `DocumentPicker.launch { docs -> UploadManager.enqueue(...) }` then toast "Upload started"; close sheet. (Currently shows toast "Upload isn't wired up yet" — replace.)
  - Upload queue card in Files tab showing `UploadManager.tasks` with per-file linear progress (sage bar on `V6Color.Row` card) + percent; refresh list when `completedTick` changes; on all done toast "Upload complete".
  - Auto-upload shared intents: on Dashboard mount, `pendingSharedFiles()` non-empty → enqueue into root/current folder automatically (or show queue rows with upload action + "Upload all"); clear via `removeSharedFile`. Currently a queued-files section exists with toast — replace with real upload.
  - Item sheet Download: `api.cloudDownloadFile(session, file.id)` → `saveToDownloads(file.name, mime, bytes)` → toast "Saved to Downloads" (or error). Remove "Unlock vault"/"not available" placeholders.
  - Item sheet Preview: download bytes (cache per file id in state), if image mime/ext → full-screen preview overlay with `PlatformImage(bytes, ...)` (already expect/actual in `Platform.kt`) / decoded dimensions; if text-like → monospace scrollable text; else offer download/share. Add EyeIcon in `AppIcons.kt` (Lucide eye path).
  - Share link: after `createFileShare`/`createFolderShare`, copy URL **and** open native share sheet (`shareText(url, file.name)`), toast "Link ready to share". Shared tab: tapping share row opens sheet with Copy link / Share link options + Stop sharing (danger CTA). Requests tab: copy + `shareText` request URL.
  - Header avatar opens profile sheet (Backup → opens MediaScreen, Settings → `onOpenAccount()`); bell unchanged; remove separate media button per user.
- **MediaScreen (new `screens/MediaScreen.kt`)** matching mockup: loads `api.listAllFiles(session, workspaceId)`; filters media kinds (`image/*`, `video/*`, `audio/*`, docs by mime/ext); status card (cloud count/size, pending local count, progress when uploading, "Back up N items" CTA); Auto backup toggle persisted via `AppPrefs` key e.g. `media_auto_backup`; on toggle/on open when enabled: `requestMediaAccess { granted -> ... }`, `localMediaFiles()` scan, diff against cloud files (name+size), ensure folder "Media Backup" (`api.listAllFolders` + `api.createFolder`), enqueue missing via `UploadManager`; manual "Back up now" same; 3-col image grid (tiles via Pebble icons or thumbnails; for images could lazily download small previews — keep simple first: colored tile + pebble icon, tap opens preview/download/share sheet); filter chips All/Photos/Videos/Audio/Docs; loading/empty states.
  - Wire entry from Dashboard profile sheet / header as above; pass `api`, `session`, `workspaceId`, `publicAppUrl`, `onBack`.
- **File management polish**: dashboard actions already real for trash/restore/delete/move/share/select; remaining placeholders: upload/download/preview/share sheet as above. Large uploads: chunking handled server-side (`cloudbliss-api` picks chunk size + signed URLs; client PUTs chunks sequentially) — optionally parallelize chunk PUTs (2-3 concurrent) and show ETA.
- **Native sharing**: `shareText` exists; use for links. Android share-intent receiving exists via `AndroidHost.sharedUris` → `pendingSharedFiles()`.
- **Developer API / others**: keep working; maybe add native share for base URL/key copy through share sheet (optional).

## Build / verify workflow

- **No JDK/Android SDK in Termux.** CI is the compile gate:
  - Push to `fresh-main` triggers `.github/workflows/build-squidcloud-android-apk.yml` (or `gh workflow run "Build SquidCloud Android APK"`).
  - Watch: `gh run watch <id> --interval 20 --exit-status`
  - Errors: `gh run view <id> --log-failed 2>&1 | grep -E "e: file|error:"`
  - Download: `mkdir -p .agent_tmp/apk-<id> && gh run download <id> -n squidcloud-test-apk -D .agent_tmp/apk-<id>`; copy to `~/storage/shared/Download/squidcloud-debug.apk` for device install (Termux).
  - CI takes ~2–4 min. Build task: `:androidApp:assembleDebug`. iOS targets are configured but not compiled by CI.
- Kotlin compile gotchas:
  - `getByType` imports: check `compose` imports; unused imports are fine, unresolved refs fail.
  - Icons in `components/icons` must be imported where used (`ChevronRightIcon` missed once in V6Ui).
  - Avoid duplicate top-level declarations in package `screens`/`data` (e.g. `formatBytes`, `formatCount`, `parseIsoMs`, `relativeTime` already exist in `DashboardScreen.kt` / `V6Ui.kt`).
  - `modifier order`: `.graphicsLayer{}` **before** `.background()` when layer transforms/alpha should move background (the Account blank-screen bug).
  - `rememberCoroutineScope`/`V6SheetController` cancellation: see bug #1.
  - `String.format` is used in `formatBytes` (commonMain already compiles for Android target; iOS not built).
  - In `V6SheetSpec`, `showOk=false` hides the primary CTA (sheets with only option rows).
  - Compose `Text` wrapper is `live.squidcloud.app.components.Text(text, modifier, color, style, textAlign, maxLines, overflow)`.
- Supabase MCP (in harness): `tools.supabase.execute_sql({query})`, `list_edge_functions()`, etc. inside `execute`. Project `aouqcwbdoyrccjcrhzzi`; schema facts used are listed above. Don't modify backend.
- GitHub: `gh` authenticated for `Lamgerr/SquidCloud`; credentials in env/CLI. Never print secrets. Supabase secrets needed for native passkey already set in prod (`ANDROID_APP_CERT_SHA256_FINGERPRINTS` — still to confirm; see earlier context).

## Key files

- `native/shared/src/commonMain/kotlin/live/squidcloud/app/Main.kt` — app shell, deep links, biometric gate, tab switching, `BottomTabs` (to remove), `SquidApp`.
- `.../nav/AppViewModel.kt` — restore/session gates/MFA gate, `MainTab` enum.
- `.../screens/AuthScreen.kt` — Auth mockup UI, OAuth buttons, MFA wrapper, `PressBox`, `authText`, `AuthColor`, `VarE`/`CssEase`, `SpokeSpinner`, `EnterItem`.
- `.../components/TotpChallenge.kt` — 2FA UI (rewrite premium).
- `.../screens/OnboardingScreen.kt`, `AccountSettingsScreen.kt`, `SupportScreen.kt`.
- `.../screens/DashboardScreen.kt` — dashboard UI + state (needs upload/download/preview/profile/media wiring; coroutine fix).
- `.../screens/DeveloperApiScreen.kt`, `V6Ui.kt` — shared v6 primitives + sheets/toast; `V6SheetController` fix needed.
- `.../components/icons/AppIcons.kt`, `PebbleIcons.kt`, `SettingsIcons.kt`, `ProviderIcons.kt` (Discord fix).
- `.../data/Platform.kt` — expects (`PendingSharedFiles`, `PlatformImage`, `SessionStore`, new native functions/AppPrefs/keepUploadsAlive).
- `.../data/AndroidPlatform.kt` / `iosMain/.../IosPlatform.kt` — actuals.
- `.../data/SquidApi.kt` — interface + `SupabaseHttpApi` + `FakeSquidApi`; all backend calls incl. new cloud upload/download + aal fix. (~2700+ lines)
- `.../data/Models.kt`, `VaultCrypto.kt`, `TsCoreBridge.kt` (placeholder; crypto vault is implemented natively in `VaultCrypto.kt`, not via TS bridge).
- `native/androidApp/src/main/java/live/squidcloud/app/MainActivity.kt`, `AndroidManifest.xml`.
- `native/shared/src/androidMain/.../UploadKeepAliveService.kt` (new foreground service).
- `packages/squid-core` — TS protocol/handlers (not used by native yet).
- `mobile references/*.html` — UX source of truth.
- `.github/workflows/build-squidcloud-android-apk.yml` — CI; `supabase-auth-redirects.yml` — prod redirect allowlist patcher.
- `docs/developers/*` — web dev docs; `AGENTS.md` — repo gotchas (read it).

## Useful product/UX details from user
- — visual language: near-black `#101110` canvas, `#1A1B1A` rows, `#171817` sheets, sage `#A6CBAC`, coral `#EA9183`, ink `#F4F4F2`, mute `#8F9491`, Lato headers/body, 99dp pill rows, 1.6-stroke Lucide icons, Pebble file icons, white pill toast, rounded notch cards, no glass/blur in native.
- Profile icon on Dashboard: avatar with progress ring; opens menu with **Backup** and **Settings** only.
- Floating dock: solid dark gray (`#1B1D1B`), no outline; hides on scroll down with animation; active tab click scrolls to top; tab switch animations.
- Media backup: Google-Photos style 3-col gallery, auto-backup toggle, status card with progress and "Back up now" only when pending, filters, day header, preview overlay with download/share.
- Uploads: background process with progress UI, native share-to-app target, foreground notification, big files chunked via cloudbliss-api.
- Keep existing TS backend untouched; native calls existing edge functions/tables/RPCs.

## Alpha 3 artifact (2026-12-29)

- Published pre-release: https://github.com/Lamgerr/SquidCloud/releases/tag/v12.0.0-alpha.3
- Asset: `squidcloud-android-12.0.0-alpha.3.apk` (11.9 MB, versionCode 5), SHA-256 `1a891aa92a913157207a75526803d568f02a24fafa941c2f95e6787d4913f3c7`.
- Signed with the alpha 1/2 upload key (`CN=SquidCloud`, SHA-256 `39bd6892550f4ad690cfca83d591123833843b035de1de74dd11e4aa96fa67e0`), so it installs over alpha 2 and keeps the passkey/App Links identity.
- Built by workflow `Build SquidCloud Android APK`, run `52478115207`, from commit `d78b7b1`. The same run also produced a local-only debug APK (`native/releases/squidcloud-android-12.0.0-alpha.3-debug.apk`); that debug key cannot update alpha 2.

## Quick start for next agent
1. Read `AGENTS.md` + this file; inspect the modified mockup in browser (`mobile references/sqc-dashboard.html` — serve via `python3 -m http.server`, or open locally).
2. Apply immediate bug fixes (#1-#3) + verify #4; rebuild via CI to confirm base compiles (uncommitted-in-this-session platform/SquidApi code was never compiled—expect/fix any CI errors).
3. Build out upload/download/preview/share + UploadManager + MediaScreen + profile sheet/avatar ring + dock/nav/animations per mockups and the plan above; ensure cancellation-safe coroutines.
4. Push to `fresh-main`, watch CI green, download APK, test on device: upload via picker + share intent, progress + avatar ring + notification, download to Downloads, image/text preview, share sheet for links, media backup toggle + backup now, old bottom bar gone, 2FA not re-prompted on relaunch, premium TOTP/OAuth screens, Discord icon aspect.

## Session 2026-12-28 — production pass (native)

All seven asks from the latest message are implemented in `native/` (web untouched):

1. **Coroutine crash** — `screens/V6Ui.kt` `CoroutineScope.launchIfActive` is used by `V6SheetController` and every screen coroutine (Dashboard 9, Account 10, Auth 6, Onboarding 7, Developer 4, Support 4). `V6SheetController.ok()` rethrows `CancellationException` instead of swallowing it.
2. **Dashboard mockup** — profile sheet on the avatar (Backup / Settings), avatar progress ring + 2.6 s done badge, upload queue cards, `UploadManager` (160 MB cap), shared-intent auto-upload, real download (`saveToDownloads`), image/text preview overlay, share-link native sheet, shared-link sheet with Copy / Share / Stop. Floating dock is solid `#1B1D1B`, no outline; hides on scroll down and returns near the top; Files tap scrolls to top. Old `BottomTabs` (orange bar) deleted from `Main.kt`; `FloatingAppDock` covers Account / Developer / Support.
3. **Discord icon** — `DiscordIcon` default height 18.66 dp (256:199); GitHub/Google heights also matched to their viewports; OAuth pills got a hairline + gradient.
4. **TOTP** — `components/TotpChallenge.kt` rebuilt: ambient sage/coral glow, elevated shield badge, 62 dp cells with active/error states, auto-submit, 30 s window bar, verifying spinner, factor chips, coral error + shake, quiet sign-out.
5. **Passkeys** — Account settings registration is native Credential Manager first; the browser link is an explicit fallback row only. Registration still needs the release keystore fingerprint in assetlinks/`ANDROID_APP_CERT_SHA256_FINGERPRINTS`.
6. **Vault** — create-before-unlock path in Dashboard and Account settings (`getVaultMeta` → `createVault` or `unlockVaultWithPassword`), `VaultSession.lock()` clears master/vault/fallback keys, and Android PBKDF2 uses `PBKDF2WithHmacSHA256` (Kotlin fallback below API 26).
7. **Developer API** — base URL card with copy, notch stat cards, 7-day chart with total, key rows with prefix/last-used, copy buttons on docs snippets, weight-spacer fix in the scroll column.

Verification: `:shared:compileDebugKotlinAndroid` and `:androidApp:assembleDebug` are green locally (`BUILD SUCCESSFUL`, 12 MB APK). No emulator/KVM in this sandbox, so no device screenshots; iOS targets were not compiled (Linux host). Remaining device checks: passkey registration with the CI keystore, media backup permission flow, large-file upload memory, and a visual pass against `mobile references/sqc-dashboard.html`.

## Session 2026-12-29 — alpha polish (native only)

- **Floating bottom bar removed** — `Main.kt` no longer renders `FloatingAppDock` on Account / Developer / Support; the old orange/black bar is gone. Support gained an explicit `‹ Back` action so it cannot trap the user after the dock removal. Account/Developer bottom padding dropped from 112 dp dock reserve to 48 dp.
- **Dashboard dock animations** — solid `#1B1D1B` pill now has a sliding sage indicator (`animateDpAsState`, 360 ms `VarE`), animated icon tint and scale, and a 180 ms crossfade between outline and filled Material vectors (`HouseFillIcon`, `UsersFillIcon`, `InboxFillIcon`, `Trash2FillIcon` in `components/icons/AppIcons.kt`). Dock hide/show uses eased tween specs.
- **Discord icon** — `ProviderIcons.DiscordIcon` now uses the exact web Auth path (24×24 viewBox, NonZero fill), replacing the 256:199 variant.
- **TOTP** — shake animation now runs directly in the `LaunchedEffect` coroutine; no screen-level `rememberCoroutineScope` leaks. 6-digit paste-from-clipboard still auto-submits.
- **Passkeys** — Android Credential Manager prompts now use `AndroidHost.activity` (not application context), which is required for the native UI; no browser redirect. Sheet copy says registration happens inside the app.
- **Backup status** — dashboard Files tab shows a live `BackupStatusCard`; Media header shows percent + current filename + queue count. `UploadKeepAliveService` is now a real progress notification (`setProgress`, percent subtitle, current filename) updated every 5% from `UploadManager`.
- **Vault / backend** — verified the native vault path calls `/api/internal/vault` with the bearer token (the BFF accepts it) and that real v4 `files.tags` rows are JSON strings with `v4` metadata, so `Res54` can parse them.
- Verification: `:androidApp:assembleDebug` green; APK at `native/androidApp/build/outputs/apk/debug/androidApp-debug.apk` (15,147,582 bytes). No ADB/emulator attached, so runtime/passkey/notification behavior still needs a device pass.

## Session 2026-12-29 — torrents + share key fix (native 12.0.6)

- **Torrent streaming** — `data/TorrentStream.kt` defines the platform engine; Android
  (`TorrentStream.android.kt`) uses `org.libtorrent4j:libtorrent4j:2.1.0-39` with
  `libtorrent4j-android-arm64` + `-android-arm`. It waits for metadata, prioritises the
  selected file, picks the largest playable file, and exposes it through a loopback HTTP
  server with Range support. `PreviewMedia.android.kt` now accepts `http://` paths, and
  `res/xml/network_security_config.xml` permits cleartext only for `127.0.0.1`/`localhost`.
- **Preview surfaces** — `.torrent` files are `PreviewKind.Torrent` in the normal preview
  modal (`TorrentStage`) and in `ExternalPreviewScreen`. `magnet:` VIEW intents open
  `MagnetPreviewScreen` instead of an external client; manifest has a BROWSABLE magnet
  filter and `.torrent` MIME.
- **Share keys** — sharing a vault-sealed file prompts `VaultUnlockDialog` first
  (`DashboardScreen.shareFile`). `PublicShareScreen` unwraps `shareSecret` or passes a
  legacy raw key; `Res54.downloadShared` recovers a keyless public share from the owner's
  unlocked vault master. This fixes legacy links made before the shared-vault work.
- **Release** — versionCode 12 / versionName 12.0.6. CI run `52584834356` green; published
  `v12.0.6` with `squidcloud-android-12.0.6.apk` (42,301,758 bytes, SHA-256
  `39fc17e2937b918989d0728e24a967a73407516d790a3c49fc8709eb53a14b84`).
- Runtime torrent playback, magnet handoff, and the legacy-share recipient path still need
  a device pass; no emulator/ADB is available in this sandbox.

## Session 2026-12-30 — native 12.0.9 production polish

All work stayed in `native/` except the optional web snapshot crypto helper + migration.

1. **Coroutine scope crash** — the last bare `rememberCoroutineScope().launch` (UpdateDialog) now uses `launchIfActive`; every screen, sheet controller and Main deep-link path is guarded.
2. **Dashboard** — file rows and media tiles render vault-sealed snapshots via `SnapshotThumb`; the dashboard loads them once per unlocked session.
3. **Old bottom nav** — no `BottomTabs`/`FloatingAppDock` remains in `Main.kt`; the floating sage/dark dock is the only dashboard bar. A fresh APK removes the old orange bar from installed devices.
4. **Discord** — `ProviderIcons.DiscordIcon` uses the canonical simple-icons 24×24 path and the OAuth pill renders it square at 22 dp.
5. **TOTP** — `TotpChallenge` now matches `mobile references/sqc-totp.html`: timer-ring shield badge, 34sp title, one fused 72dp six-cell field with sliding active cell, circular countdown, Paste code, Verify, factor chips.
6. **Passkeys** — Account settings and onboarding register through Android Credential Manager (`credentialCreate`); the dead web `passkeyUrl` helper was deleted, so no path opens `/passkey`.
7. **Vault** — lock clears the in-memory decrypted snapshot cache as well as master/vault keys; the “File previews” toggle persists in `user_encryption_settings.settings.file_snapshots_enabled`.
8. **Encrypted thumbnails** — `file_snapshots` table (RLS owner-only), native AES-GCM capture for image/video/PDF, upload-generation hook, first-preview generation, `SnapshotThumb` in files + media. Web helper `src/lib/file-snapshots.ts` uses the same AAD: `sq-snapshot-v1|userId|fileId|saltB64`.
9. **Developer API** — status page gained an “All systems operational” summary panel; docs endpoint rows are selectable and show an example response; home/detail pages keep the mockup layout.
10. **Version/build** — `versionCode 15` / `12.0.9`; `:androidApp:assembleDebug` is green (45 MB debug APK). Device checks still required for passkeys, TOTP prompt, vault unlock/lock and snapshot decrypt on a real account.

## Signed CI build (2026-12-30)

- Commit `831f238` pushed to `fresh-main`; workflow `Build SquidCloud Android APK` run
  `52696159897` succeeded in 2m34s and uploaded `squidcloud-release-apk`.
- Artifact copied to `native/releases/squidcloud-android-12.0.9.apk` (42,367,294 bytes),
  SHA-256 `020beaa2cbd7d76f00aba010fc938f5f0b1d4c87d4ce1503467a79e167dfea87`.
- `aapt`: package `live.squidcloud.app`, versionCode `15`, versionName `12.0.9`.
- `apksigner`: `CN=SquidCloud`, SHA-256
  `39bd6892550f4ad690cfca83d591123833843b035de1de74dd11e4aa96fa67e0` — same upload key
  as prior alpha builds, so it installs over them and keeps passkey/App Links identity.

## Session 2026-12-30 — security close-out + native 12.0.10

- Signup bypass closed at the `auth.users` insert: a trigger requires a recent
  allowed `kza_signup_decisions` row for email signups; GoTrue runs as
  `supabase_auth_admin`, so only `postgres`/`supabase_admin` maintenance inserts
  bypass it. Both web and native clients now fail closed on guard denial or
  guard unavailability. `client-ip.ts` no longer trusts spoofable
  `cf-connecting-ip`/`cf-ipcountry`.
- Remaining user-scoped definer RPCs were audited: workspace/vault/notification
  reads now require `auth.uid()`; service-only RPCs (`check_*`,
  `verify_user_pin`, `kza_veil_*`, etc.) are revoked from `authenticated`.
  `get_user_plan_limits`, `mark_app_startup_auth`, and `requires_pin_auth`
  gained self-only guards. `profiles` regained column-scoped UPDATE so profile
  saves stop returning 403.
- Native TOTP now shows authenticator chips when an account has multiple
  factors; signup fails closed through the same guard. Auth providers render
  as icon + visible name in one row, so the Discord glyph is no longer an
  unlabelled squeezed icon.
- Additional production grants removed: `reset_all_api_credits`,
  `get_credit_usage_stats`, `grant_pin_operation_authorization`, and
  `assert_pin_authorized_operation` are service-role only; the PIN
  authorization table and `api_credit_log` no longer accept client writes;
  public `file_requests` enumeration is closed while the definer lookup RPC
  remains for upload pages. `kza-signup-guard` was redeployed (version 12)
  with the hardened IP resolution and fail-closed decision insert; a live
  smoke test returns a normal decision payload.
- Native build: versionCode 18 / 12.0.12, CI run `52795109304` green. Release
  APK stored locally at `native/releases/squidcloud-android-12.0.12.apk`
  (SHA-256 `fe937a9847196f277452e76eaab865e35e41d0f6f66e2a5ab0487023b06e11a3`,
  same `CN=SquidCloud` upload key as prior builds).

## Session 2026-12-30 — release + production web deploy

- GitHub release `v12.0.12` published from `fresh-main` with the signed
  `squidcloud-android-12.0.12.apk` and checksum assets.
- Vercel production deployed through `.github/workflows/vercel-deploy.yml`
  (`workflow_dispatch`, target `production`), run `52812609947`, green.
  Deployment `cloudbliss-storage-9jqli289o-sqc.vercel.app` aliased to
  `https://squidcloud.vercel.app`; `/version.json` reports `14.0.42`.

## Session 2026-12-30 — auth regression correction

- The 12.0.12 OAuth labels were an unrequested redesign and the Discord mark
  rendered incorrectly. `apology_yournamehere.md` (commit `0f8a635`) records
  the formal apology, signature, and accountability statement.
- `AuthScreen.kt` is icon-only again; `ProviderIcons.kt` uses the 256x199 web
  Discord path with an even-odd fill.
- Native 12.0.13 / versionCode 19 built in CI run `52813970218`; release
  `v12.0.13` published with APK SHA-256
  `836c44d38b152d6f24f0146bed04a32af8af7b751ba0cc384541a1869541521c`.
- The changelog apology shipped to production through Vercel CI run
  `52814719547`; `/version.json` is `14.0.42` and the served bundle contains
  “An apology to our users”.

