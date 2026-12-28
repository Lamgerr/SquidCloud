package live.squidcloud.app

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import live.squidcloud.app.components.PixelMark
import live.squidcloud.app.components.Text
import live.squidcloud.app.data.SquidApi
import live.squidcloud.app.data.AuthSession
import live.squidcloud.app.data.authenticateBiometric
import live.squidcloud.app.data.isBiometricAvailable
import live.squidcloud.app.data.openUrl
import live.squidcloud.app.nav.AppGate
import live.squidcloud.app.nav.AppViewModel
import live.squidcloud.app.nav.MainTab
import live.squidcloud.app.screens.AccountSettingsScreen
import live.squidcloud.app.screens.AuthScreen
import live.squidcloud.app.screens.DashboardScreen
import live.squidcloud.app.screens.DeveloperApiScreen
import live.squidcloud.app.screens.OnboardingScreen
import live.squidcloud.app.screens.SupportScreen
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
    val passkeyRegistered: Boolean = false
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
    if (isWeb && !(path.startsWith("/oauth") || path.startsWith("/dashboard") || path.startsWith("/auth"))) return null

    val code = p("code")
    val error = p("error")
    val accessToken = p("access_token")
    val next = p("next")
    val tabSignup = p("tab") == "signup"
    val passkeyRegistered = p("passkey_registered") == "1"
    if (code == null && error == null && accessToken == null && next == null && !tabSignup && !passkeyRegistered) return null

    return AuthDeepLink(
        code = code.orEmpty(),
        type = p("type"),
        error = p("error_description") ?: error,
        next = next,
        tabSignup = tabSignup,
        accessToken = accessToken,
        refreshToken = p("refresh_token"),
        passkeyRegistered = passkeyRegistered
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
        val viewModel = remember(api) { AppViewModel(api, scope) }
        val state by viewModel.state.collectAsState()

        LaunchedEffect(Unit) { viewModel.restore() }

        var recoverySession by remember { mutableStateOf<AuthSession?>(null) }
        var startSignUp by remember { mutableStateOf(false) }
        var passkeySignal by remember { mutableStateOf(0) }

        // OAuth / recovery return: PKCE-exchange the code (the flow the old
        // bridge ran for the webview, now native). Recovery sessions stay
        // in-memory until the reset completes in AuthScreen.
        LaunchedEffect(deepLink) {
            val link = deepLink ?: return@LaunchedEffect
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
            scope.launch {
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

        // Biometric app lock (web: AppStartupBiometricCheck): when the
        // account enabled it with require-on-startup and the timeout has
        // expired, the shell stays behind an unlock prompt.
        var bioUnlocked by remember { mutableStateOf(false) }
        var bioRequired by remember { mutableStateOf(false) }
        LaunchedEffect(state.session?.userId, state.gate) {
            val sess = state.session
            if (sess == null || state.gate !is AppGate.Main) {
                bioRequired = false
            } else if (!bioUnlocked) {
                val settings = runCatching { api.getBiometricSettings(sess) }.getOrNull()
                val needs = settings != null && settings.enabled && settings.requireOnStartup &&
                    isBiometricAvailable() &&
                    run {
                        val last = live.squidcloud.app.screens.parseIsoMs(settings.lastAuthIso)
                        last == null || live.squidcloud.app.data.nowEpochMs() - last >
                            settings.timeoutMinutes * 60_000L
                    }
                bioRequired = needs
                if (!needs) bioUnlocked = true
            }
        }

        Box(Modifier.fillMaxSize().background(SquidColor.Canvas).safeDrawingPadding()) {
            when (val gate = state.gate) {
                AppGate.Splash -> Splash()
                AppGate.Auth -> AuthScreen(
                    api = api,
                    startSignUp = startSignUp,
                    onSignedIn = { session -> viewModel.onSignedIn(session) },
                    onOAuth = { provider ->
                        scope.launch {
                            try {
                                openUrl(api.startOAuth(provider))
                            } catch (e: Exception) {
                                viewModel.setError(e.message ?: "Could not open sign-in.")
                            }
                        }
                    },
                    onPasskeyBrowser = { email ->
                        openUrl(passkeyUrl(publicAppUrl, "login", email))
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
                            onPasskeyBrowser = {
                                openUrl(
                                    "$publicAppUrl/passkey?mode=register" +
                                        "#access_token=${session.accessToken}" +
                                        "&refresh_token=${session.refreshToken}"
                                )
                            },
                            initialUsername = state.profile?.username?.takeIf { it.isNotBlank() }
                                ?: session.fullName.takeIf { it.isNotBlank() }
                                ?: session.email.substringBefore("@"),
                            onComplete = { profile -> viewModel.onOnboardingComplete(profile) }
                        )
                    }
                }
                is AppGate.Main -> {
                    val session = state.session
                    if (session != null && bioRequired && !bioUnlocked) {
                        BiometricGate(onUnlock = {
                            scope.launch {
                                if (authenticateBiometric()) {
                                    bioUnlocked = true
                                    runCatching { api.touchBiometricAuth(session) }
                                }
                            }
                        })
                    } else if (session != null) {
                        Column(Modifier.fillMaxSize()) {
                            Box(Modifier.weight(1f)) {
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
                                        publicAppUrl = publicAppUrl,
                                        onPasskeyBrowser = {
                                            openUrl(
                                                "$publicAppUrl/passkey?mode=register" +
                                                    "#access_token=${session.accessToken}" +
                                                    "&refresh_token=${session.refreshToken}"
                                            )
                                        },
                                        passkeyRegisteredSignal = passkeySignal
                                    )
                                    MainTab.DEVELOPER -> DeveloperApiScreen(
                                        api = api,
                                        session = session,
                                        supabaseUrl = supabaseUrl,
                                        onBack = { viewModel.selectTab(MainTab.DASHBOARD) },
                                        onOpenAccount = { viewModel.selectTab(MainTab.ACCOUNT) }
                                    )
                                    MainTab.SUPPORT -> SupportScreen(api, session)
                                }
                            }
                            BottomTabs(active = gate.tab, onSelect = { viewModel.selectTab(it) })
                        }
                    } else {
                        Splash()
                    }
                }
            }
        }
    }
}

@Composable
private fun Splash() {
    Column(
        Modifier.fillMaxSize().background(SquidColor.Canvas).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(120.dp))
        PixelMark(size = 44.dp)
        Spacer(Modifier.height(20.dp))
        Text("// zero-knowledge vault //", style = SquidType.MonoData, color = SquidColor.Brand)
        Spacer(Modifier.height(10.dp))
        Text("SquidCloud", style = SquidType.HeroClaim, color = SquidColor.Ink)
    }
}

internal fun passkeyUrl(publicAppUrl: String, mode: String, email: String?): String {
    val base = "$publicAppUrl/passkey?mode=$mode"
    if (email.isNullOrBlank()) return base
    val encoded = email.trim().replace("%", "%25").replace("+", "%2B")
        .replace("&", "%26").replace("#", "%23").replace(" ", "%20").replace("@", "%40")
    return "$base&email=$encoded"
}


@Composable
private fun BiometricGate(onUnlock: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(SquidColor.Canvas).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(120.dp))
        PixelMark(size = 44.dp)
        Spacer(Modifier.height(20.dp))
        Text("Unlock SquidCloud", style = SquidType.ScreenTitle, color = SquidColor.Ink)
        Spacer(Modifier.height(10.dp))
        Text(
            "Biometric lock is on for this device.",
            style = SquidType.BodySmall,
            color = SquidColor.Mute
        )
        Spacer(Modifier.height(28.dp))
        live.squidcloud.app.components.SquidButton(
            text = "Unlock with biometrics",
            onClick = onUnlock,
            modifier = Modifier.width(240.dp)
        )
    }
}

private fun tabForNext(next: String): MainTab = when {
    next.startsWith("/settings") -> MainTab.ACCOUNT
    next.startsWith("/developer-api") -> MainTab.DEVELOPER
    next.startsWith("/support") -> MainTab.SUPPORT
    else -> MainTab.DASHBOARD
}

@Composable
private fun BottomTabs(active: MainTab, onSelect: (MainTab) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(SquidColor.Panel)
            .border(0.dp, Color.Transparent)
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(SquidColor.Line))
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
            MainTab.entries.forEach { tab ->
                val isActive = tab == active
                Column(
                    Modifier
                        .weight(1f)
                        .clickable { onSelect(tab) }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier
                            .width(8.dp)
                            .height(3.dp)
                            .background(if (isActive) SquidColor.Brand else Color.Transparent)
                    )
                    Spacer(Modifier.height(7.dp))
                    Text(
                        tab.label.uppercase(),
                        style = SquidType.Eyebrow,
                        color = if (isActive) SquidColor.Ink else SquidColor.Faint
                    )
                }
            }
        }
    }
}
