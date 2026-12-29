package live.squidcloud.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import live.squidcloud.app.components.PixelMark
import live.squidcloud.app.components.Text
import live.squidcloud.app.data.SquidApi
import live.squidcloud.app.data.AppUpdater
import live.squidcloud.app.data.AppRelease
import live.squidcloud.app.data.AppVersion
import live.squidcloud.app.data.compareVersions
import live.squidcloud.app.data.ExternalFileStore
import live.squidcloud.app.data.authFontFamily
import live.squidcloud.app.data.prefersReducedMotion
import live.squidcloud.app.data.AppAccess
import live.squidcloud.app.data.AuthSession
import live.squidcloud.app.data.AppLock
import live.squidcloud.app.data.openUrl
import live.squidcloud.app.nav.AppGate
import live.squidcloud.app.nav.AppViewModel
import live.squidcloud.app.nav.MainTab
import live.squidcloud.app.screens.AccountSettingsScreen
import live.squidcloud.app.screens.AuthScreen
import live.squidcloud.app.screens.AccessBlockedScreen
import live.squidcloud.app.screens.AppLockScreen
import live.squidcloud.app.screens.DashboardScreen
import live.squidcloud.app.screens.DeveloperApiScreen
import live.squidcloud.app.screens.OnboardingScreen
import live.squidcloud.app.screens.PublicShareScreen
import live.squidcloud.app.screens.MagnetLinkScreen
import live.squidcloud.app.screens.UpdateDialog
import live.squidcloud.app.screens.SupportScreen
import live.squidcloud.app.screens.preview.ExternalPreviewScreen
import live.squidcloud.app.screens.launchIfActive
import live.squidcloud.app.theme.SquidColor
import live.squidcloud.app.theme.SquidTheme
import live.squidcloud.app.theme.SquidType

/** Deep link delivered by the platform host (OAuth return or password recovery). */
data class AuthDeepLink(
    val code: String = "",
    val type: String? = null,
    val error: String? = null,
    val next: String? = null,
    val tabSignup: Boolean = false,
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val passkeyRegistered: Boolean = false,
    val shareId: String? = null,
    val shareSecret: String? = null,
    val magnet: String? = null
)

/** Percent-decodes a query/fragment component (%XX and '+'). */
private fun pctDecode(value: String): String {
    if (!value.contains('%') && !value.contains('+')) return value
    val bytes = mutableListOf<Byte>()
    var i = 0
    while (i < value.length) {
        when (value[i]) {
            '+' -> {
                bytes.add(' '.code.toByte()); i++
            }
            '%' -> {
                val hex = value.substring(i + 1, minOf(i + 3, value.length))
                val v = hex.toIntOrNull(16)
                if (v != null) {
                    bytes.add(v.toByte()); i += 3
                } else {
                    bytes.add('%'.code.toByte()); i++
                }
            }
            else -> {
                bytes.addAll(value[i].toString().encodeToByteArray().toList()); i++
            }
        }
    }
    return bytes.toByteArray().decodeToString()
}

/**
 * Parses an open-by-default link (Android App Link / iOS Universal Link /
 * app-scheme recovery link) for squidcloud.vercel.app into an
 * [AuthDeepLink]. Shared by both platform hosts so Android and iOS
 * handle identical URLs identically. Returns null for unrelated links
 * and for in-domain paths the app does not claim (the oauth, dashboard
 * and auth path families on https; any path on the app scheme).
 */
fun parseSquidDeepLink(raw: String): AuthDeepLink? {
    // Magnet links have no `//` authority; capture them before URL parsing.
    if (raw.startsWith("magnet:?", ignoreCase = true)) {
        return AuthDeepLink(magnet = raw)
    }
    val fragSplit = raw.split("#", limit = 2)
    val noFrag = fragSplit[0]
    val frag = fragSplit.getOrNull(1).orEmpty()
    val schemeEnd = noFrag.indexOf("://")
    if (schemeEnd < 0) return null
    val scheme = noFrag.substring(0, schemeEnd)
    val rest = noFrag.substring(schemeEnd + 3)
    val host = rest.substringBefore("/").substringBefore("?")
    val path = if (rest.contains("/")) "/" + rest.substringAfter("/").substringBefore("?") else "/"
    val queryStr = noFrag.substringAfter("?", "")

    fun params(str: String): Map<String, String> = str.split("&").mapNotNull { part ->
        val eq = part.indexOf('=')
        if (eq > 0) part.substring(0, eq) to pctDecode(part.substring(eq + 1)) else null
    }.toMap()

    val q = params(queryStr)
    val f = params(frag)
    fun p(key: String): String? = q[key] ?: f[key]

    val isAppScheme = scheme == "live.squidcloud.app"
    val isWeb = (scheme == "https" || scheme == "http") && host == "squidcloud.vercel.app"
    if (!isAppScheme && !isWeb) return null
    if (isWeb && !(path.startsWith("/oauth") || path.startsWith("/dashboard") || path.startsWith("/auth") || path.startsWith("/s/"))) return null

    val code = p("code")
    val error = p("error")
    val accessToken = p("access_token")
    val next = p("next")
    val tabSignup = p("tab") == "signup"
    val passkeyRegistered = p("passkey_registered") == "1"
    val shareId = when {
        path.startsWith("/s/") -> path.removePrefix("/s/").substringBefore("/").takeIf { it.isNotBlank() }
        isAppScheme && host == "s" -> path.removePrefix("/").substringBefore("/").takeIf { it.isNotBlank() }
        p("share") != null -> p("share")?.takeIf { it.isNotBlank() }
        else -> null
    }
    val shareSecret = if (shareId != null) {
        p("share_secret") ?: frag.takeIf { it.isNotBlank() && !it.contains("=") && it.length >= 16 }
    } else null
    if (code == null && error == null && accessToken == null && next == null &&
        !tabSignup && !passkeyRegistered && shareId == null
    ) return null

    return AuthDeepLink(
        code = code.orEmpty(),
        type = p("type"),
        error = p("error_description") ?: error,
        next = next,
        tabSignup = tabSignup,
        accessToken = accessToken,
        refreshToken = p("refresh_token"),
        passkeyRegistered = passkeyRegistered,
        shareId = shareId,
        shareSecret = shareSecret
    )
}

/**
 * App root. The gate mirrors the web's ProtectedRoute + onboarding
 * redirect (src/App.tsx): Splash (restoring) → Auth → Onboarding → the
 * four-tab shell (Files / Account / Developer / Support — the v1 surface
 * set). OAuth leaves to the system browser (PKCE, universal-link return
 * to /oauth/callback — getOAuthRedirectUrl parity) and password recovery
 * returns via the app scheme; both arrive here as an [AuthDeepLink] and
 * exchange their code for a session, exactly like the web's
 * NativeMobileBridge did.
 */
@Composable
fun SquidApp(
    api: SquidApi,
    supabaseUrl: String,
    anonKey: String = "",
    publicAppUrl: String = "https://squidcloud.vercel.app",
    deepLink: AuthDeepLink? = null,
    onDeepLinkHandled: () -> Unit = {}
) {
    SquidTheme {
        val scope = rememberCoroutineScope()
        val viewModel = remember(api) { AppViewModel(api) }
        val state by viewModel.state.collectAsState()
        var updateRelease by remember { mutableStateOf<AppRelease?>(null) }

        DisposableEffect(viewModel) {
            onDispose { viewModel.close() }
        }
        LaunchedEffect(Unit) { viewModel.restore() }
        LaunchedEffect(Unit) {
            while (true) {
                runCatching {
                    AppUpdater.latest()?.let { release ->
                        AppUpdater.notifyAvailable(release)
                        if (compareVersions(release.version, AppVersion.name) > 0 && updateRelease == null) {
                            updateRelease = release
                        }
                    }
                }
                kotlinx.coroutines.delay(6 * 60 * 60 * 1000L)
            }
        }

        // Native device registry: the phone appears in Account settings →
        // Devices and can be revoked there. A revoked install signs out on
        // the next heartbeat instead of silently keeping a session.
        LaunchedEffect(state.session?.userId) {
            val session = state.session ?: return@LaunchedEffect
            val info = live.squidcloud.app.data.deviceInfo()
            var deviceId: String? = null
            while (isActive) {
                try {
                    val device = if (deviceId == null) api.registerDevice(session, info)
                    else api.heartbeatDevice(session, deviceId!!)
                    deviceId = device.id
                    live.squidcloud.app.data.AppPrefs.setString("native_device_row_id", device.id)
                    if (device.banned || device.status == "revoked" || device.status == "banned") {
                        viewModel.signOut("This device was removed from your account. Sign in again on an authorized device.")
                        break
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Offline is not a reason to lose the session; retry next beat.
                }
                kotlinx.coroutines.delay(60_000)
            }
        }

        var recoverySession by remember { mutableStateOf<AuthSession?>(null) }
        var startSignUp by remember { mutableStateOf(false) }
        var passkeySignal by remember { mutableStateOf(0) }
        var publicShareId by remember { mutableStateOf<String?>(null) }
        var publicShareSecret by remember { mutableStateOf<String?>(null) }
        var magnetLink by remember { mutableStateOf<String?>(null) }

        // OAuth / recovery return: PKCE-exchange the code (the flow the old
        // bridge ran for the webview, now native). Recovery sessions stay
        // in-memory until the reset completes in AuthScreen.
        LaunchedEffect(deepLink) {
            val link = deepLink ?: return@LaunchedEffect
            // Public /s/:shareId links are not auth links; show the share
            // page over the gate so a signed-out recipient can open it.
            link.shareId?.let {
                publicShareId = it
                publicShareSecret = link.shareSecret
                onDeepLinkHandled()
                return@LaunchedEffect
            }
            link.magnet?.let {
                magnetLink = it
                onDeepLinkHandled()
                return@LaunchedEffect
            }
            // Web auth redirects: ?next= (stored pre-OAuth) and ?tab=signup.
            link.next?.let { viewModel.queueTab(tabForNext(it)) }
            if (link.tabSignup) startSignUp = true
            if (link.passkeyRegistered) passkeySignal++
            if (link.error != null) {
                viewModel.setError(link.error)
                onDeepLinkHandled()
                return@LaunchedEffect
            }
            // Exchange in the composition scope, NOT this effect: clearing
            // the deep link changes the effect key and would cancel the
            // in-flight exchange mid-flight (scope left the composition).
            scope.launchIfActive {
                try {
                    if (link.accessToken != null) {
                        val session = api.exchangeImplicitTokens(link.accessToken, link.refreshToken.orEmpty())
                        if (link.type == "recovery") recoverySession = session
                        else viewModel.onSignedIn(session)
                    } else if (link.code.isNotBlank()) {
                        val session = api.exchangeOAuthCode(link.code)
                        if (link.type == "recovery") {
                            recoverySession = session
                        } else {
                            viewModel.onSignedIn(session)
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    viewModel.setError(e.message ?: "Sign-in failed. Please try again.")
                } finally {
                    onDeepLinkHandled()
                }
            }
        }

        // The device lock is local (salted PBKDF2 passcode + biometrics). It
        // re-arms whenever the activity backgrounds.
        LaunchedEffect(state.session?.userId, state.gate) {
            val main = state.gate is AppGate.Main
            AppLock.bind(if (main) state.session?.userId else null)
        }

        val viewerFont = remember { authFontFamily() }
        val viewerReduced = remember { prefersReducedMotion() }

        // Network/region gate. The web gets this from edge middleware; the
        // native clients talk to Supabase directly, so the same KZA decision
        // runs here before auth or file keys are shown.
        var access by remember { mutableStateOf(AppAccess()) }
        var accessTick by remember { mutableIntStateOf(0) }
        LaunchedEffect(accessTick, state.session?.userId) {
            access = runCatching { api.checkAppAccess() }.getOrDefault(AppAccess())
        }

        Box(Modifier.fillMaxSize().background(SquidColor.Canvas).safeDrawingPadding()) {
            if (magnetLink != null) {
                MagnetLinkScreen(
                    raw = magnetLink!!,
                    font = viewerFont,
                    reduced = viewerReduced,
                    onClose = { magnetLink = null }
                )
            } else if (publicShareId != null) {
                PublicShareScreen(
                    api = api,
                    shareId = publicShareId!!,
                    publicAppUrl = publicAppUrl,
                    shareSecret = publicShareSecret,
                    font = viewerFont,
                    reduced = viewerReduced,
                    onClose = { publicShareId = null; publicShareSecret = null }
                )
            } else if (access.blocked) {
                AccessBlockedScreen(
                    access = access,
                    checking = false,
                    publicAppUrl = publicAppUrl,
                    onRetry = { accessTick++ }
                )
            } else when (val gate = state.gate) {
                AppGate.Splash -> Splash()
                AppGate.Auth -> AuthScreen(
                    api = api,
                    startSignUp = startSignUp,
                    onSignedIn = { session -> viewModel.onSignedIn(session) },
                    onOAuth = { provider ->
                        scope.launchIfActive {
                            try {
                                openUrl(api.startOAuth(provider))
                            } catch (e: Exception) {
                                viewModel.setError(e.message ?: "Could not open sign-in.")
                            }
                        }
                    },
                    startInReset = recoverySession != null,
                    recoverySession = recoverySession,
                    mfaSession = state.session?.takeIf { it.aal2Required },
                    initialMessage = state.error,
                    onMessageShown = { viewModel.setError(null) }
                )
                AppGate.Onboarding -> {
                    val session = state.session
                    if (session != null) {
                        OnboardingScreen(
                            api = api,
                            session = session,
                            passkeyRegisteredSignal = passkeySignal,
                            initialUsername = state.profile?.username?.takeIf { it.isNotBlank() }
                                ?: session.fullName.takeIf { it.isNotBlank() }
                                ?: session.email.substringBefore("@"),
                            onComplete = { profile -> viewModel.onOnboardingComplete(profile) }
                        )
                    }
                }
                is AppGate.Main -> {
                    val session = state.session
                    if (session != null && AppLock.configured && AppLock.locked) {
                        AppLockScreen(
                            font = viewerFont,
                            reduced = viewerReduced,
                            setup = false,
                            reason = "Use your passcode or biometrics to open your vault.",
                            cancellable = false,
                            onDone = { ok -> if (ok) AppLock.unlockNow() }
                        )
                    } else if (session != null) {
                        Box(Modifier.fillMaxSize()) {
                            Box(Modifier.fillMaxSize()) {
                                when (gate.tab) {
                                    MainTab.DASHBOARD -> DashboardScreen(
                                        api = api,
                                        session = session,
                                        publicAppUrl = publicAppUrl,
                                        onOpenAccount = { viewModel.selectTab(MainTab.ACCOUNT) }
                                    )
                                    MainTab.ACCOUNT -> AccountSettingsScreen(
                                        api = api,
                                        session = session,
                                        profile = state.profile,
                                        onSelectTab = { viewModel.selectTab(it) },
                                        onSignOut = { viewModel.signOut() },
                                        publicAppUrl = publicAppUrl
                                    )
                                    MainTab.DEVELOPER -> DeveloperApiScreen(
                                        api = api,
                                        session = session,
                                        supabaseUrl = supabaseUrl,
                                        onBack = { viewModel.selectTab(MainTab.DASHBOARD) },
                                        onOpenAccount = { viewModel.selectTab(MainTab.ACCOUNT) }
                                    )
                                    MainTab.SUPPORT -> SupportScreen(
                                        api = api,
                                        session = session,
                                        onBack = { viewModel.selectTab(MainTab.DASHBOARD) }
                                    )
                                }
                            }
                            live.squidcloud.app.screens.device.DeviceCommandHost(api = api, session = session)
                        }
                    } else {
                        Splash()
                    }
                }
            }

            AppLock.prompt?.let { challenge ->
                AppLockScreen(
                    font = viewerFont,
                    reduced = viewerReduced,
                    setup = challenge.setup,
                    reason = challenge.reason,
                    cancellable = challenge.cancellable,
                    onDone = { ok ->
                        if (ok && !challenge.setup) AppLock.unlockNow()
                        AppLock.finish(challenge, ok)
                    }
                )
            }

            ExternalFileStore.pending?.let { external ->
                ExternalPreviewScreen(
                    info = external,
                    font = viewerFont,
                    reduced = viewerReduced,
                    onClose = { ExternalFileStore.close() }
                )
            }

            updateRelease?.let { release ->
                UpdateDialog(
                    release = release,
                    font = viewerFont,
                    reduced = viewerReduced,
                    onDismiss = { updateRelease = null }
                )
            }
        }
    }
}

@Composable
private fun Splash() {
    val reduced = remember { prefersReducedMotion() }
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, tween(if (reduced) 1 else 650))
    }
    val phase = rememberInfiniteTransition(label = "splash-line").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (reduced) 1 else 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "splash-line-phase"
    )
    Column(
        Modifier.fillMaxSize().background(SquidColor.Canvas).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.weight(1f))
        Column(
            Modifier.graphicsLayer {
                alpha = appear.value
                translationY = (1f - appear.value) * 18f
            },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PixelMark(size = 52.dp)
            Spacer(Modifier.height(22.dp))
            Text("SquidCloud", style = SquidType.HeroClaim, color = SquidColor.Ink)
            Spacer(Modifier.height(8.dp))
            Text("PRIVATE CLOUD STORAGE", style = SquidType.Eyebrow, color = SquidColor.Mute)
        }
        Spacer(Modifier.weight(1f))
        Canvas(Modifier.width(96.dp).height(2.dp)) {
            val radius = CornerRadius(size.height / 2f)
            drawRoundRect(
                color = SquidColor.Ink.copy(alpha = 0.08f),
                size = Size(size.width, size.height),
                cornerRadius = radius
            )
            val bar = size.width * 0.36f
            val x = (size.width + bar) * phase.value - bar
            drawRoundRect(
                color = Color(0xFFA6CBAC),
                topLeft = Offset(x, 0f),
                size = Size(bar, size.height),
                cornerRadius = radius
            )
        }
        Spacer(Modifier.height(34.dp))
    }
}

internal fun passkeyUrl(publicAppUrl: String, mode: String, email: String?): String {
    val base = "$publicAppUrl/passkey?mode=$mode"
    if (email.isNullOrBlank()) return base
    val encoded = email.trim().replace("%", "%25").replace("+", "%2B")
        .replace("&", "%26").replace("#", "%23").replace(" ", "%20").replace("@", "%40")
    return "$base&email=$encoded"
}


private fun tabForNext(next: String): MainTab = when {
    next.startsWith("/settings") -> MainTab.ACCOUNT
    next.startsWith("/developer-api") -> MainTab.DEVELOPER
    next.startsWith("/support") -> MainTab.SUPPORT
    else -> MainTab.DASHBOARD
}
