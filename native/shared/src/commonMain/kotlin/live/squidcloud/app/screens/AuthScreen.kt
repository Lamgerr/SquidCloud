package live.squidcloud.app.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.InfiniteTransition
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import live.squidcloud.app.components.TotpChallenge
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.DiscordIcon
import live.squidcloud.app.components.icons.GitHubIcon
import live.squidcloud.app.components.icons.GoogleIcon
import live.squidcloud.app.data.AuthSession
import live.squidcloud.app.data.MfaFactor
import live.squidcloud.app.data.HapticKind
import live.squidcloud.app.data.PasskeyOutcome
import live.squidcloud.app.data.performHaptic
import live.squidcloud.app.data.SquidApi
import live.squidcloud.app.data.authFontFamily
import live.squidcloud.app.data.prefersReducedMotion
import kotlin.math.floor
import kotlin.math.min

/**
 * Auth — recreated 1:1 from `mobile references/authpage.html`.
 *
 * Not the web Auth page: this is the reference's own multi-step flow over
 * animated isometric bars. Everything visual is ported from that file:
 *
 *  - Tokens: sage `#A6CBAC`, coral `#EA9183`, mute `#8F9491`, surface
 *    `#1D1E1D`, phone `#101110`, ink `#F4F4F2`; Lato 300/400/700.
 *  - Flow: home → login(email, pw) / signup(name, email, pw) /
 *    forgot(email) → sent, reset(phrase, pw, confirm) → done, with the
 *    same copy, step pills, email chip, password meter and legal lines.
 *  - Motion (the reference's `--e` cubic-bezier(.22,1,.36,1) throughout):
 *    view changes exit 220ms ease-in (fade/slide −32px/blur 8) then enter
 *    750ms staggered 70ms (slide +40px, blur 8); art height tweens 900ms
 *    to sit 12px above the form; bars drift on a 1.3s transform and float
 *    ±9px over 7s; CTA morphs to a 58px circle with an 8-spoke stepped
 *    spinner; buttons press-scale to .96; fields draw their sage underline
 *    over 600ms; failures shake the field and toast for 2.6s.
 *  - Art: the six isometric bars with the same geometry, face colours,
 *    dot pattern on sage tops, guide strokes, per-bar intro
 *    (translate(−50,−87), 1.4s, 90ms stagger) and per-step parallax.
 *
 * Logic parity with src/pages/Auth.tsx + AuthContext (checked line by
 * line): sign-in maps GoTrue's error wording, inserts login_sessions,
 * tracks the success security-event and hands the password to the vault;
 * sign-up runs the kza-signup-guard first (fail-open) and lands on the
 * verification message when a session needs email confirmation; forgot
 * posts /auth/v1/recover with the native recovery redirect; reset runs
 * the reference's phrase → pw → confirm sequence into: vault-master-meta
 * (BFF) → TS-core rewrap → master_keys PATCH → password update →
 * password_changed signal; OAuth is PKCE with the stored verifier and
 * the https universal-link return; MFA (aal1 + verified TOTP) blocks the
 * shell behind the verify step. The only remaining stub is the platform
 * passkey authenticator itself, which reports unavailable honestly.
 */
@Composable
fun AuthScreen(
    api: SquidApi,
    onSignedIn: (AuthSession) -> Unit,
    onOAuth: (provider: String) -> Unit,
    modifier: Modifier = Modifier,
    startSignUp: Boolean = false,
    onPasskey: () -> Unit = {},
    onSignOut: () -> Unit = {},
    startInReset: Boolean = false,
    recoverySession: AuthSession? = null,
    mfaSession: AuthSession? = null,
    initialMessage: String? = null,
    onMessageShown: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val reduced = remember { prefersReducedMotion() }
    val font = remember { authFontFamily() }

    // flow/step mirror the reference's `flow` / `i`.
    var flow by remember { mutableStateOf(if (startInReset) "reset" else if (startSignUp) "signup" else "home") }
    var step by remember { mutableIntStateOf(0) }
    val values = remember { mutableStateMapOf<String, String>() }
    var busy by remember { mutableStateOf(false) }
    var ctaLoading by remember { mutableStateOf(false) }
    var passkeyLoading by remember { mutableStateOf(false) }
    var pendingMfa by remember { mutableStateOf(mfaSession) }
    var mfaVerifying by remember { mutableStateOf(false) }
    var mfaError by remember { mutableStateOf<String?>(null) }
    var mfaErrorTick by remember { mutableStateOf(0) }
    var mfaFactors by remember { mutableStateOf<List<MfaFactor>>(emptyList()) }
    var selectedFactorId by remember { mutableStateOf<String?>(null) }
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var toastTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(mfaSession) {
        if (mfaSession != null) pendingMfa = mfaSession
    }
    LaunchedEffect(pendingMfa) {
        val mfa = pendingMfa
        if (mfa != null) {
            val fs = runCatching { api.listMfaFactors(mfa) }.getOrDefault(emptyList())
            mfaFactors = fs
            selectedFactorId = fs.firstOrNull()?.id
        }
    }
    // Browser-flow fallback: clear the spinner if the user returns manually.
    LaunchedEffect(passkeyLoading) {
        if (passkeyLoading) {
            delay(90_000)
            passkeyLoading = false
        }
    }
    // Recovery deep link: land on the reset flow with a clean password
    // (reference: opening the reset link deletes d.pw).
    LaunchedEffect(startInReset, recoverySession) {
        if (startInReset && recoverySession != null) {
            flow = "reset"; step = 0; values.remove("pw")
        }
    }
    LaunchedEffect(startSignUp) {
        if (startSignUp && flow == "home") {
            flow = "signup"; step = 0
        }
    }
    LaunchedEffect(initialMessage) {
        if (initialMessage != null) {
            // Direct state writes: local toast() is declared below this point.
            toastMessage = initialMessage
            toastTick++
            onMessageShown()
        }
    }
    var transitionKey by remember { mutableIntStateOf(0) }
    var transitionDir by remember { mutableIntStateOf(1) }
    var hasAnimated by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    var fieldFocused by remember { mutableStateOf(false) }
    var formTopDp by remember { mutableStateOf<Dp?>(null) }
    val exitAnim = remember { Animatable(0f) }
    val shakeAnim = remember { Animatable(0f) }

    val key = currentKey(flow, step)
    val isHome = key == "home"
    val currentCta = if (pendingMfa != null) "Verify" else ctaLabel(flow, key)

    fun toast(message: String) {
        toastMessage = message
        toastTick++
    }

    fun fail(message: String) {
        toast(message)
        if (!reduced) {
            scope.launchIfActive {
                shakeAnim.snapTo(0f)
                shakeAnim.animateTo(
                    1f,
                    keyframes {
                        durationMillis = 420
                        0f at 0
                        -10f at 105
                        8f at 210
                        -4f at 315
                        0f at 420
                    }
                )
            }
        }
    }

    fun go(newFlow: String, newStep: Int, dir: Int = 1) {
        if (busy) return
        busy = true
        transitionDir = dir
        scope.launchIfActive {
            if (!reduced) {
                exitAnim.animateTo(1f, tween(220, easing = EaseInCss))
            }
            flow = newFlow
            step = newStep
            showPassword = false
            fieldFocused = false
            transitionKey++
            if (!reduced) exitAnim.snapTo(0f)
            busy = false
        }
    }

    fun back() {
        when {
            step > 0 -> go(flow, step - 1, -1)
            flow == "forgot" -> go("login", 1, -1)
            else -> go("home", 0, -1)
        }
    }

    fun submitMfa(code: String) {
        val mfa = pendingMfa ?: return
        if (code.length != 6 || mfaVerifying) return
        mfaVerifying = true
        mfaError = null
        scope.launchIfActive {
            try {
                val session = api.verifyMfa(mfa, code, selectedFactorId)
                mfaVerifying = false
                pendingMfa = null
                mfaError = null
                onSignedIn(session)
            } catch (e: Exception) {
                mfaVerifying = false
                mfaError = "Invalid verification code. Please try again."
                mfaErrorTick++
            }
        }
    }

    fun submit() {
        if (busy || ctaLoading) return
        if (pendingMfa != null) return
        when (key) {
            "home" -> return go("login", 0)
            "sent" -> return go("login", 0, -1)
            "done" -> {
                if (flow == "reset" && recoverySession != null) {
                    // Reset complete: enter the app with the recovery session
                    // (web: session restored → redirect to /dashboard).
                    onSignedIn(recoverySession)
                    return
                }
                values.clear()
                return go("home", 0, -1)
            }
        }
        val v = values[key].orEmpty()
        if (v.isBlank()) return fail("Please fill this in")
        if (key == "email" && !Regex(".+@.+\\..+").containsMatchIn(v)) return fail("Enter a valid email")
        if (key == "pw" && flow != "login" && v.length < 8) return fail("Use at least 8 characters")
        if (key == "confirm" && v != values["pw"].orEmpty()) return fail("Passwords don’t match")
        val steps = flows[flow].orEmpty()
        if (step < steps.lastIndex) return go(flow, step + 1)

        // Final step — real calls replacing the demo's fake 1.2s latency.
        ctaLoading = true
        scope.launchIfActive {
            try {
                when (flow) {
                    "login" -> {
                        val session = api.signIn(values["email"].orEmpty(), v)
                        ctaLoading = false
                        if (session.aal2Required) {
                            // AuthContext sets mfaRequired and blocks the shell;
                            // the verify step renders in place of the pw view.
                            pendingMfa = session
                            return@launchIfActive
                        }
                        // securityService.trackLogin(true) — success only logs
                        // when a session exists, exactly like the web BFF path.
                        scope.launchIfActive { api.trackLoginSuccess(session) }
                        // Best-effort vault unlock with the just-verified
                        // password (web keeps it as temp master password).
                        runCatching { api.unlockVaultWithPassword(session, v) }
                        if (session.accessToken.isBlank()) {
                            fail("Check your email to confirm your account, then sign in.")
                            return@launchIfActive
                        }
                        onSignedIn(session)
                        return@launchIfActive
                    }
                    "signup" -> {
                        val session = api.signUp(
                            values["email"].orEmpty(), v, values["name"].orEmpty()
                        )
                        if (session.accessToken.isBlank()) {
                            ctaLoading = false
                            toast("Account created — Please check your email to confirm your account")
                            go("login", 0)
                            return@launchIfActive
                        }
                        ctaLoading = false
                        onSignedIn(session)
                        return@launchIfActive
                    }
                    "forgot" -> api.requestPasswordReset(values["email"].orEmpty())
                    "reset" -> {
                        val session = recoverySession
                        if (session == null) {
                            ctaLoading = false
                            fail("This reset link is missing or expired. Request a new one.")
                            return@launchIfActive
                        }
                        // Auth.tsx sequence: vault meta → (phrase → master →
                        // rewrap) → master_keys update → password update →
                        // password_changed signal. Derivation runs natively
                        // (PBKDF2/HKDF/AES-GCM, byte-identical formats).
                        // Order note: the native flow derives the rewrap first
                        // and only then writes, so a derivation failure blocks
                        // the reset instead of stranding the vault (the web
                        // updates the password first — we deliberately don't).
                        val meta = runCatching { api.getVaultMeta(session) }.getOrNull()
                        if (meta != null) {
                            val phrase = values["phrase"].orEmpty()
                            if (phrase.isBlank()) {
                                ctaLoading = false
                                fail("Enter your vault recovery phrase to keep access to your encrypted files")
                                return@launchIfActive
                            }
                            val rewrapped = runCatching {
                                api.rewrapMasterKeyFromPhrase(session, meta, phrase, v)
                            }.getOrElse { e ->
                                ctaLoading = false
                                fail(e.message ?: "Could not rewrap your vault key")
                                return@launchIfActive
                            }
                            api.updateMasterKey(session, meta, rewrapped)
                        }
                        api.updatePassword(session, v)
                        api.emitPasswordChangedSignal(session)
                    }
                }
                ctaLoading = false
                go(if (flow == "forgot") "sent" else "done", step)
            } catch (e: Exception) {
                ctaLoading = false
                fail(e.message ?: "Something went wrong. Please try again.")
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize().background(AuthColor.Phone)) {
        val split = maxWidth >= 840.dp || (maxHeight < 500.dp && maxWidth > maxHeight * 1.4f)
        val short = maxHeight < 500.dp && !split
        val mfaMode = pendingMfa != null
        val density = LocalDensity.current
        val rootMaxWidth = maxWidth
        val rootMaxHeight = maxHeight

        val artHeight by animateDpAsState(
            targetValue = when {
                mfaMode -> 0.dp
                split -> maxHeight
                else -> (formTopDp?.minus(12.dp) ?: (maxHeight * 0.5f)).coerceAtLeast(0.dp)
            },
            animationSpec = if (reduced) tween(1) else tween(900, easing = VarE),
            label = "art-height"
        )

        // The TOTP challenge is a focused, centered screen: no artwork behind it.
        if (!mfaMode) {
            AuthArt(
                stepValue = facingValue(flow, step, key),
                artHeight = artHeight,
                split = split,
                reduced = reduced,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Panel (form + foot), bottom-anchored like the reference.
        // The scroll viewport is exactly the screen; the inner column is
        // at least viewport-height (never taller), so content never
        // spawns below the fold. imePadding lifts it above the keyboard.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = rootMaxHeight)
                    .padding(
                        when {
                            mfaMode -> PaddingValues(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 24.dp)
                            split -> PaddingValues(start = rootMaxWidth / 2 + 28.dp, end = 28.dp, top = 90.dp, bottom = 32.dp)
                            else -> PaddingValues(start = 28.dp, top = 90.dp, end = 28.dp, bottom = 32.dp)
                        }
                    )
                    .imePadding(),
                // MFA and split layouts are truly centered; the portrait auth
                // flow stays bottom-anchored like the reference.
                verticalArrangement = if (mfaMode || split) androidx.compose.foundation.layout.Arrangement.Center else androidx.compose.foundation.layout.Arrangement.Top
            ) {
            if (!split && !mfaMode) Spacer(Modifier.weight(1f))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .align(Alignment.CenterHorizontally)
                    .onGloballyPositioned { coords ->
                        with(density) { formTopDp = coords.positionInRoot().y.toDp() }
                    }
            ) {
                // #body children (exit/enter animated as one staggered set).
                AuthBody(
                    flow = flow, step = step, key = key, values = values, font = font,
                    short = short, reduced = reduced, transitionKey = transitionKey,
                    transitionDir = transitionDir, hasAnimated = hasAnimated, exitAnim = exitAnim,
                    shakeX = shakeAnim.value, fieldFocused = fieldFocused,
                    onFieldFocus = { fieldFocused = it },
                    onEyeToggle = { showPassword = !showPassword },
                    showPassword = showPassword,
                    mfaPending = pendingMfa != null,
                    mfaSessionKey = pendingMfa?.let { "${it.userId}:${it.accessToken.hashCode()}" } ?: "",
                    mfaVerifying = mfaVerifying,
                    mfaError = mfaError,
                    mfaErrorTick = mfaErrorTick,
                    mfaFactors = mfaFactors,
                    selectedFactorId = selectedFactorId,
                    onSelectFactor = { selectedFactorId = it },
                    onVerifyMfa = { code -> submitMfa(code) },
                    onSignOut = onSignOut,
                    onForgot = { go("forgot", 0) },
                    onChipBack = { back() },
                    onValueChange = { k, v -> values[k] = v },
                    onSubmit = { submit() }
                )
            }
            // #foot (hidden during MFA — TotpChallenge owns its button)
            if (pendingMfa == null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .align(Alignment.CenterHorizontally)
                    .padding(top = if (short) 16.dp else if (isHome) 40.dp else 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (isHome) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        AuthCta(
                            text = currentCta,
                            loading = ctaLoading,
                            height = 60.dp,
                            font = font,
                            reduced = reduced,
                            modifier = Modifier.weight(1f),
                            onClick = { submit() }
                        )
                        Spacer(Modifier.width(12.dp))
                        EnterItem(
                            index = 2, transitionKey = transitionKey, dir = transitionDir,
                            firstMount = !hasAnimated, reduced = reduced,
                            exitModifier = exitModifier(exitAnim, transitionDir, reduced),
                            fillWidth = false,
                            exit = exitModifier(exitAnim, transitionDir, reduced)
                        ) {
                        PasskeyButton(
                            loading = passkeyLoading,
                            reduced = reduced,
                            onClick = {
                                if (!passkeyLoading) {
                                    passkeyLoading = true
                                    toast("Waiting for your device…")
                                    onPasskey()
                                    scope.launchIfActive {
                                        val email = values["email"]?.takeIf { it.isNotBlank() }
                                        val outcome = runCatching { api.passkeySignIn(email) }
                                            .getOrElse { PasskeyOutcome(available = false) }
                                        when {
                                            outcome.session != null -> {
                                                passkeyLoading = false
                                                if (outcome.session.aal2Required) {
                                                    pendingMfa = outcome.session
                                                } else {
                                                    onSignedIn(outcome.session)
                                                }
                                            }
                                            outcome.emailConfirmation -> {
                                                passkeyLoading = false
                                                toast("Check your email — open the sign-in link sent to ${outcome.email ?: email ?: "your email"} to finish.")
                                            }
                                            outcome.message?.contains("cancelled") == true -> {
                                                passkeyLoading = false
                                                toast(outcome.message!!)
                                            }
                                            else -> {
                                                passkeyLoading = false
                                                toast(
                                                    outcome.message?.takeIf { it.isNotBlank() }
                                                        ?: if (!outcome.available) {
                                                            "Set up a passkey in Account → Security first."
                                                        } else {
                                                            "Passkey sign-in failed. Try again or use your password."
                                                        }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        )
                        }
                    }
                    Spacer(Modifier.height(36.dp))
                    EnterItem(
                        index = 3, transitionKey = transitionKey, dir = transitionDir,
                        firstMount = !hasAnimated, reduced = reduced,
                        exitModifier = exitModifier(exitAnim, transitionDir, reduced)
                    ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("New here? ", style = authText(font, 13), color = AuthColor.Mute)
                        PressTextButton(
                            "Create account", font = font, reduced = reduced,
                            onClick = { values.clear(); go("signup", 0) }
                        )
                    }
                    }
                } else {
                    AuthCta(
                        text = currentCta,
                        loading = ctaLoading,
                        height = 58.dp,
                        font = font,
                        reduced = reduced,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { submit() }
                    )
                }
                // #more children (staggered with the body set).
                AuthMore(
                    flow = flow, key = key, font = font, reduced = reduced,
                    transitionKey = transitionKey, transitionDir = transitionDir,
                    hasAnimated = hasAnimated, exitAnim = exitAnim,
                    moreIndexOffset = bodyChildCount(flow, key),
                    onOAuth = { provider -> onOAuth(provider) }
                )
            }
            }
            }
        }

        // #top: logo (home), back circle, step pills.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (split && !isHome) maxWidth / 2 + 22.dp else 22.dp,
                    end = 22.dp, top = 24.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(52.dp)) {
                BackButton(
                    visible = !isHome, reduced = reduced,
                    modifier = Modifier.align(Alignment.Center),
                    onClick = { back() }
                )
                AuthLogo(
                    visible = isHome, reduced = reduced,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            Spacer(Modifier.width(16.dp))
            StepPills(flow = flow, step = step, reduced = reduced, modifier = Modifier.weight(1f))
        }

        // #toast
        AuthToast(
            message = toastMessage, tick = toastTick, reduced = reduced, font = font,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        LaunchedEffect(transitionKey) { hasAnimated = true }
    }
}

// ---------------------------------------------------------------------------
// Flow model (mirrors the reference `flows` + `V` map verbatim)
// ---------------------------------------------------------------------------

private val flows: Map<String, List<String>> = mapOf(
    "login" to listOf("email", "pw"),
    "signup" to listOf("name", "email", "pw"),
    "forgot" to listOf("email"),
    "reset" to listOf("phrase", "pw", "confirm")
)

private fun currentKey(flow: String, step: Int): String =
    flows[flow]?.getOrNull(step) ?: flow

private fun facingValue(flow: String, step: Int, key: String): Int = when {
    key == "home" -> 0
    key == "done" -> 3
    else -> 1 + (step % 2)
}

private fun bodyChildCount(flow: String, key: String): Int {
    var n = 1 // h1
    if (subFor(flow, key).isNotBlank()) n++
    if (key == "done") n++ // tick sits before h1 in DOM but counts in stagger order after body swap; index approximation
    if (key == "pw" && flow != "reset") n++
    if (fieldFor(flow, key) != null) n++
    if (key == "pw" && (flow == "signup" || flow == "reset")) n++
    if (key == "pw" && flow == "login") n++
    return n
}

internal data class ViewSpec(
    val title: String,
    val subtitle: String,
    val cta: String,
    val fieldType: String? = null,
    val placeholder: String = "",
    val autoComplete: String = ""
)

private fun viewSpec(flow: String, key: String): ViewSpec {
    val signup = flow == "signup"
    val reset = flow == "reset"
    return when (key) {
        "home" -> ViewSpec("Your files,\nonly yours.", "Sealed on your device before anything moves.", "Login to Vault")
        "name" -> ViewSpec("What should we call you?", "", "Next", "text", "Ada Lovelace", "name")
        "email" -> if (flow == "forgot") {
            ViewSpec("Reset password", "We’ll email you a link to set a new one.", "Send reset link", "email", "you@example.com", "email")
        } else if (signup) {
            ViewSpec("Your email", "You’ll sign in with this.", "Next", "email", "you@example.com", "email")
        } else {
            ViewSpec("Login to vault", "Which email is your vault under?", "Next", "email", "you@example.com", "email")
        }
        "phrase" -> ViewSpec("Your recovery phrase", "We check it first, so your files stay readable.", "Next", "password", "24 words", "off")
        "pw" -> when {
            reset -> ViewSpec("New password", "At least 8 characters. It protects your vault.", "Next", "password", "Password", "new-password")
            signup -> ViewSpec("Choose a password", "At least 8 characters. It protects your vault.", "Create account", "password", "Password", "new-password")
            else -> ViewSpec("Your password", "", "Sign in", "password", "Password", "current-password")
        }
        "confirm" -> ViewSpec("Type it once more", "", "Update password", "password", "Repeat password", "new-password")
        "sent" -> ViewSpec("Check your email", "The reset link expires in one hour.", "Back to sign in")
        "done" -> ViewSpec(
            when {
                signup -> "Welcome to SquidCloud"
                reset -> "Password updated"
                else -> "You’re in"
            },
            if (signup) "Your account is ready." else "Your vault is waiting.",
            "Start over"
        )
        else -> ViewSpec("", "", "")
    }
}

private fun subFor(flow: String, key: String): String = viewSpec(flow, key).subtitle
private fun fieldFor(flow: String, key: String): ViewSpec? =
    viewSpec(flow, key).takeIf { it.fieldType != null }
private fun ctaLabel(flow: String, key: String): String = viewSpec(flow, key).cta

// ---------------------------------------------------------------------------
// Body + more
// ---------------------------------------------------------------------------

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun AuthBody(
    flow: String, step: Int, key: String,
    values: MutableMap<String, String>,
    font: androidx.compose.ui.text.font.FontFamily,
    short: Boolean, reduced: Boolean,
    transitionKey: Int, transitionDir: Int, hasAnimated: Boolean,
    exitAnim: Animatable<Float, *>, shakeX: Float,
    fieldFocused: Boolean, onFieldFocus: (Boolean) -> Unit,
    onEyeToggle: () -> Unit, showPassword: Boolean,
    mfaPending: Boolean, mfaSessionKey: String,
    mfaVerifying: Boolean, mfaError: String?, mfaErrorTick: Int,
    mfaFactors: List<MfaFactor>, selectedFactorId: String?,
    onSelectFactor: (String) -> Unit, onVerifyMfa: (String) -> Unit,
    onSignOut: () -> Unit,
    onForgot: () -> Unit, onChipBack: () -> Unit,
    onValueChange: (String, String) -> Unit,
    onSubmit: () -> Unit
) {
    val spec = viewSpec(flow, key)
    val isHome = key == "home"
    val exitModifier = exitModifier(exitAnim, transitionDir, reduced)
    var childIndex = 0

    @Composable
    fun animChild(content: @Composable () -> Unit) {
        EnterItem(
            index = childIndex++, transitionKey = transitionKey, dir = transitionDir,
            firstMount = !hasAnimated, reduced = reduced, exitModifier = exitModifier,
            content = content
        )
    }

    Column(Modifier.fillMaxWidth().then(exitModifier(exitAnim, transitionDir, reduced))) {
        if (mfaPending) {
            animChild {
                TotpChallenge(
                    sessionKey = mfaSessionKey,
                    verifying = mfaVerifying,
                    error = mfaError,
                    errorTick = mfaErrorTick,
                    factors = mfaFactors,
                    selectedFactorId = selectedFactorId,
                    onSelectFactor = onSelectFactor,
                    onVerify = onVerifyMfa,
                    onCancel = onSignOut,
                    font = font,
                    reduced = reduced
                )
            }
        }
        if (!mfaPending && key == "done") {
            animChild { DoneTick(reduced = reduced) }
        }
        if (!mfaPending) animChild {
            val size = when {
                isHome -> 42.sp
                short -> 26.sp
                else -> 32.sp
            }
            Text(
                spec.title,
                style = authText(font, size.value.toInt(), bold = true).copy(
                    fontSize = size,
                    lineHeight = if (isHome) (size.value * 1.12f).sp else (size.value * 1.15f).sp,
                    letterSpacing = (-0.01f * size.value).sp
                ),
                color = AuthColor.Ink
            )
        }
        if (!mfaPending && spec.subtitle.isNotBlank()) {
            animChild {
                Column {
                    Spacer(Modifier.height(if (isHome) 16.dp else 10.dp))
                    Text(spec.subtitle, style = authText(font, 15), color = AuthColor.Mute)
                }
            }
        }
        if (!mfaPending && key == "pw" && flow != "reset") {
            animChild {
              Column {
                Spacer(Modifier.height(16.dp))
                PressBox(onClick = onChipBack, reduced = reduced) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(AuthColor.Surface)
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            "${values["email"].orEmpty()}  ✎",
                            style = authText(font, 13, bold = true),
                            color = AuthColor.Ink
                        )
                    }
                }
              }
            }
        }
        if (!mfaPending && spec.fieldType != null) {
            animChild {
                AuthField(
                    spec = spec, value = values[key].orEmpty(), font = font,
                    short = short, reduced = reduced, shakeX = shakeX,
                    focused = fieldFocused, onFocusChange = onFieldFocus,
                    passwordVisible = showPassword, onEyeToggle = onEyeToggle,
                    onValueChange = { onValueChange(key, it) },
                    onSubmit = onSubmit
                )
            }
        }
        if (!mfaPending && key == "pw" && (flow == "signup" || flow == "reset")) {
            animChild { PasswordMeter(password = values["pw"].orEmpty(), reduced = reduced) }
        }
        if (key == "pw" && flow == "login" && !mfaPending) {
            animChild {
                PressTextButton("Forgot password?", font = font, reduced = reduced, onClick = onForgot)
            }
        }
    }
}

@Composable
private fun AuthMore(
    flow: String, key: String,
    font: androidx.compose.ui.text.font.FontFamily,
    reduced: Boolean, transitionKey: Int, transitionDir: Int, hasAnimated: Boolean,
    exitAnim: Animatable<Float, *>, moreIndexOffset: Int,
    onOAuth: (String) -> Unit
) {
    val exitModifier = exitModifier(exitAnim, transitionDir, reduced)
    val showOAuth = key == "name" || (key == "email" && flow == "login")
    val showLegal = showOAuth || (key == "pw" && flow == "signup")
    if (!showOAuth && !showLegal) return

    var childIndex = moreIndexOffset
    @Composable
    fun animChild(content: @Composable () -> Unit) {
        EnterItem(
            index = childIndex++, transitionKey = transitionKey, dir = transitionDir,
            firstMount = !hasAnimated, reduced = reduced, exitModifier = exitModifier,
            content = content
        )
    }

    Column(
        Modifier.fillMaxWidth().then(exitModifier(exitAnim, transitionDir, reduced)),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (showOAuth) {
            animChild {
                Text(
                    "or continue with",
                    style = authText(font, 13),
                    color = AuthColor.Mute,
                    modifier = Modifier.padding(top = 14.dp),
                    textAlign = TextAlign.Center
                )
            }
            animChild {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    listOf(
                        "github" to GitHubIcon,
                        "google" to GoogleIcon,
                        "discord" to DiscordIcon
                    ).forEachIndexed { i, (provider, icon) ->
                        if (i > 0) Spacer(Modifier.width(8.dp))
                        OAuthButton(
                            provider = provider, icon = icon, font = font, reduced = reduced,
                            modifier = Modifier.weight(1f),
                            onClick = { onOAuth(provider) }
                        )
                    }
                }
            }
        }
        if (showLegal) {
            animChild {
                Text(
                    "By continuing you agree to our Terms and Privacy Policy.",
                    style = authText(font, 12),
                    color = AuthColor.Mute,
                    modifier = Modifier.fillMaxWidth().padding(top = 0.dp),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Field (underline input), meter, CTA, buttons
// ---------------------------------------------------------------------------

@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun AuthField(
    spec: ViewSpec, value: String,
    font: androidx.compose.ui.text.font.FontFamily,
    short: Boolean, reduced: Boolean, shakeX: Float,
    focused: Boolean, onFocusChange: (Boolean) -> Unit,
    passwordVisible: Boolean, onEyeToggle: () -> Unit,
    onValueChange: (String) -> Unit, onSubmit: () -> Unit,
    topPadding: Dp? = null,
    textAlign: androidx.compose.ui.text.style.TextAlign = androidx.compose.ui.text.style.TextAlign.Start
) {
    val underline by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = if (reduced) tween(1) else tween(600, easing = VarE),
        label = "field-underline"
    )
    val bringRequester = remember { BringIntoViewRequester() }
    LaunchedEffect(focused) {
        if (focused) runCatching { bringRequester.bringIntoView() }
    }
    val isPassword = spec.fieldType == "password"
    val density = LocalDensity.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = topPadding ?: if (short) 14.dp else 28.dp)
            .graphicsLayer { translationX = shakeX * density.density }
    ) {
        Box(Modifier.fillMaxWidth().bringIntoViewRequester(bringRequester)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).height(54.dp), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(
                            spec.placeholder,
                            style = authText(font, 20).copy(textAlign = textAlign),
                            color = AuthColor.Placeholder,
                            textAlign = textAlign,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        textStyle = authText(font, 20).copy(color = AuthColor.Ink, textAlign = textAlign),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = when (spec.fieldType) {
                                "email" -> KeyboardType.Email
                                "password" -> KeyboardType.Password
                                "number" -> KeyboardType.Number
                                else -> KeyboardType.Text
                            },
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                        visualTransformation = if (isPassword && !passwordVisible) {
                            PasswordVisualTransformation()
                        } else {
                            VisualTransformation.None
                        },
                        cursorBrush = SolidColor(AuthColor.Ink),
                        singleLine = true,
                        decorationBox = { inner ->
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) { inner() }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { onFocusChange(it.isFocused) }
                            .semantics { contentDescription = spec.placeholder }
                    )
                }
                if (isPassword) {
                    PressTextButton(
                        if (passwordVisible) "Hide" else "Show",
                        font = font, reduced = reduced, onClick = onEyeToggle
                    )
                }
            }
            // border-bottom #333 + sage ::after sweep.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .align(Alignment.BottomCenter)
                    .background(AuthColor.FieldLine)
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .align(Alignment.BottomCenter)
                    .offset(y = 1.dp)
                    .graphicsLayer {
                        scaleX = underline
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    }
                    .background(AuthColor.Sage)
            )
        }
    }
}

@Composable
private fun PasswordMeter(password: String, reduced: Boolean) {
    val score = listOf(
        password.length >= 8,
        password.length >= 12,
        password.any { it.isUpperCase() },
        password.any { it.isDigit() },
        password.any { !it.isLetterOrDigit() }
    ).count { it }
    val width by animateFloatAsState(
        targetValue = score * 0.2f,
        animationSpec = if (reduced) tween(1) else tween(700, easing = VarE),
        label = "meter-width"
    )
    val color by androidx.compose.animation.animateColorAsState(
        targetValue = if (score < 2) AuthColor.Coral else AuthColor.Sage,
        animationSpec = if (reduced) tween(1) else tween(500, easing = CssEase),
        label = "meter-color"
    )
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = 14.dp)
            .height(3.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(AuthColor.MeterTrack)
    ) {
        Box(
            Modifier
                .fillMaxWidth(width)
                .fillMaxHeight()
                .clip(RoundedCornerShape(3.dp))
                .background(color)
        )
    }
}

@Composable
internal fun AuthCta(
    text: String, loading: Boolean, height: Dp,
    font: androidx.compose.ui.text.font.FontFamily, reduced: Boolean,
    modifier: Modifier = Modifier,
    disabled: Boolean = false,
    onClick: () -> Unit
) {
    BoxWithConstraints(modifier = modifier) {
        val targetWidth = if (loading) 58.dp else maxWidth
        val width by animateDpAsState(
            targetValue = targetWidth,
            animationSpec = if (reduced) tween(1) else tween(600, easing = VarE),
            label = "cta-width"
        )
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (pressed) 0.96f else 1f,
            animationSpec = if (reduced) tween(1) else tween(350, easing = VarE),
            label = "cta-scale"
        )
        Box(
            modifier = Modifier
                .width(width)
                .height(height)
                .align(Alignment.Center)
                .graphicsLayer {
                    scaleX = scale; scaleY = scale
                    alpha = if (disabled && !loading) 0.4f else 1f
                }
                .clip(RoundedCornerShape(99.dp))
                .background(AuthColor.Sage)
                .clickable(interactionSource = interaction, indication = null, enabled = !loading && !disabled) {
                    live.squidcloud.app.data.SquidHaptics.tap()
                    onClick()
                },
            contentAlignment = Alignment.Center
        ) {
            if (loading) {
                SpokeSpinner(color = Color.Black, reduced = reduced)
            } else {
                Text(
                    text,
                    style = authText(font, 15, bold = true),
                    color = AuthColor.CtaInk,
                    maxLines = 1
                )
            }
        }
    }
}

/** The reference spinner: 8 spokes (opacity .125 steps) rotating with steps(8). */
@Composable
internal fun SpokeSpinner(color: Color, reduced: Boolean, size: Dp = 26.dp) {
    val transition = rememberInfiniteTransition(label = "spinner")
    val progress by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (reduced) 1 else 800, easing = { it }),
            repeatMode = RepeatMode.Restart
        ),
        label = "spinner-progress"
    )
    val stepped = if (reduced) 0f else (floor(progress * 8f) / 8f * 360f)
    Canvas(
        Modifier
            .size(size)
            .graphicsLayer { rotationZ = stepped }
    ) {
        val cx = this.size.width / 2
        val cy = this.size.height / 2
        val scale = this.size.minDimension / 24f
        for (i in 0 until 8) {
            val angle = Math.toRadians(i * 45.0)
            val alpha = 0.125f * (i + 1)
            drawLine(
                color = color.copy(alpha = alpha),
                start = Offset(cx + (4.5 * kotlin.math.cos(angle)).toFloat() * scale, cy + (4.5 * kotlin.math.sin(angle)).toFloat() * scale),
                end = Offset(cx + (9.0 * kotlin.math.cos(angle)).toFloat() * scale, cy + (9.0 * kotlin.math.sin(angle)).toFloat() * scale),
                strokeWidth = 2.4f * scale,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun PasskeyButton(loading: Boolean, reduced: Boolean, onClick: () -> Unit) {
    PressBox(
        onClick = onClick, reduced = reduced, enabled = !loading,
        modifier = Modifier
            .width(108.dp)
            .height(60.dp)
            .clip(RoundedCornerShape(99.dp))
            .border(1.dp, AuthColor.LineBtn, RoundedCornerShape(99.dp))
            .semantics { contentDescription = "Sign in with a passkey" }
    ) {
        if (loading) {
            SpokeSpinner(color = Color.White, reduced = reduced)
        } else {
            FingerprintMark()
        }
    }
}

/** Passkey glyph — exact stroke path data from the reference (see PasskeyIcon). */
@Composable
private fun FingerprintMark(modifier: Modifier = Modifier.size(30.dp)) {
    androidx.compose.foundation.Image(
        imageVector = live.squidcloud.app.components.icons.PasskeyIcon,
        contentDescription = null,
        modifier = modifier
    )
}

@Composable
private fun OAuthButton(
    provider: String, icon: ImageVector,
    font: androidx.compose.ui.text.font.FontFamily,
    reduced: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val label = when (provider) {
        "github" -> "GitHub"
        "google" -> "Google"
        "discord" -> "Discord"
        else -> provider.replaceFirstChar { it.uppercase() }
    }
    PressBox(
        onClick = onClick, reduced = reduced,
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(Color(0xFF202220), AuthColor.Surface)
                )
            )
            .border(1.dp, Color(0xFF2A2C2A), RoundedCornerShape(99.dp))
            .semantics { contentDescription = "Continue with $label" }
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 10.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            androidx.compose.foundation.Image(
                imageVector = icon,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                modifier = Modifier.size(19.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                label,
                style = authText(font, 12, bold = true),
                color = AuthColor.Ink,
                maxLines = 1
            )
        }
    }
}

@Composable
internal fun BackButton(visible: Boolean, reduced: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (reduced) tween(1) else tween(350, easing = CssEase),
        label = "back-alpha"
    )
    PressBox(
        onClick = onClick, reduced = reduced, enabled = visible,
        modifier = modifier
            .size(52.dp)
            .alpha(alpha)
            .clip(RoundedCornerShape(percent = 50))
            .border(1.dp, AuthColor.LineBtn, RoundedCornerShape(percent = 50))
            .background(AuthColor.Phone.copy(alpha = 0.8f))
            .semantics { contentDescription = "Back" }
    ) {
        Canvas(Modifier.size(26.dp)) {
            val s = this.size.minDimension / 24f
            val path = Path().apply {
                moveTo(14.5f * s, 5.5f * s)
                lineTo(8f * s, 12f * s)
                lineTo(14.5f * s, 18.5f * s)
            }
            drawPath(path, color = AuthColor.Ink, style = Stroke(width = 1.5f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** Pixel-cross logo in a black disc — the reference `#logo` (52px, 10px padding). */
@Composable
internal fun AuthLogo(visible: Boolean, reduced: Boolean, modifier: Modifier = Modifier) {
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (reduced) tween(1) else tween(600, easing = CssEase),
        label = "logo-alpha"
    )
    Box(
        modifier = modifier
            .size(52.dp)
            .alpha(alpha)
            .clip(RoundedCornerShape(percent = 50))
            .background(Color.Black)
            .padding(10.dp)
    ) {
        // Proper brand asset (public/brand/mark.png via PixelMark expect).
        live.squidcloud.app.components.PixelMark(size = 32.dp)
    }
}

@Composable
private fun StepPills(flow: String, step: Int, reduced: Boolean, modifier: Modifier = Modifier) {
    val count = flows[flow]?.size ?: 0
    Row(modifier, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
        repeat(count) { j ->
            if (j > 0) Spacer(Modifier.width(6.dp))
            val on = j == step
            val width by animateDpAsState(
                targetValue = if (on) 28.dp else 8.dp,
                animationSpec = if (reduced) tween(1) else tween(700, easing = VarE),
                label = "pill-width-$j"
            )
            val bg by androidx.compose.animation.animateColorAsState(
                targetValue = if (on) AuthColor.Sage else AuthColor.StepOff,
                animationSpec = if (reduced) tween(1) else tween(700, easing = VarE),
                label = "pill-color-$j"
            )
            Box(
                Modifier
                    .width(width)
                    .height(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(bg)
            )
        }
    }
}

@Composable
internal fun DoneTick(reduced: Boolean) {
  Column {
    val progress = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduced) progress.animateTo(1f, tween(1200, easing = VarE))
    }
    Canvas(Modifier.size(64.dp)) {
        val p = progress.value
        val cx = this.size.width / 2
        val cy = this.size.height / 2
        val r = this.size.minDimension * (30f / 64f)
        drawArc(
            color = AuthColor.Sage,
            startAngle = 0f, sweepAngle = 360f * p, useCenter = false,
            topLeft = Offset(cx - r, cy - r), size = Size(2 * r, 2 * r),
            style = Stroke(width = 2f * (this.size.minDimension / 64f))
        )
        // Check appears as the dash sweep passes it (dasharray 200 ≈ end of stroke).
        val checkP = ((p - 0.82f) / 0.18f).coerceIn(0f, 1f)
        if (checkP > 0f) {
            val scale = this.size.minDimension / 64f
            // M20 33 l8 8 l17 -18 → points (20,33) (28,41) (45,23)
            val x1 = 20f * scale; val y1 = 33f * scale
            val x2 = 28f * scale; val y2 = 41f * scale
            val x3 = 45f * scale; val y3 = 23f * scale
            val len1 = 11.31f * scale; val len2 = 24.76f * scale
            val total = len1 + len2
            val drawn = checkP * total
            val path = Path().apply {
                moveTo(x1, y1)
                if (drawn <= len1) {
                    val t = drawn / len1
                    lineTo(x1 + (x2 - x1) * t, y1 + (y2 - y1) * t)
                } else {
                    lineTo(x2, y2)
                    val t = (drawn - len1) / len2
                    lineTo(x2 + (x3 - x2) * t, y2 + (y3 - y2) * t)
                }
            }
            drawPath(path, color = AuthColor.Sage, style = Stroke(width = 2f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
    Spacer(Modifier.height(20.dp))
  }
}

// ---------------------------------------------------------------------------
// Isometric art (the reference `#art` svg, bars + guides + pattern)
// ---------------------------------------------------------------------------

private data class IsoBar(val x: Float, val y: Float, val w: Float, val l: Float, val d: Float, val kind: String)

private val isoBars = listOf(
    IsoBar(-50f, 0f, 44f, 170f, 24f, "line"),
    IsoBar(196f, 236f, 30f, 90f, 20f, "line"),
    IsoBar(120f, -40f, 62f, 300f, 26f, "sage"),
    IsoBar(50f, 175f, 50f, 170f, 34f, "coral"),
    IsoBar(292f, 30f, 46f, 150f, 36f, "coral"),
    IsoBar(240f, 355f, 42f, 52f, 28f, "sage")
)

private val shiftFactors = floatArrayOf(1f, -1.4f, 1f, -0.9f, 0.7f, -1.1f)

private val guideLines = listOf(
    floatArrayOf(40f, 262f, -8f, 290f),
    floatArrayOf(324f, 189f, 358f, 248f),
    floatArrayOf(160f, 345f, 160f, 415f),
    floatArrayOf(250f, 62f, 320f, 22f),
    floatArrayOf(96f, 40f, 96f, 106f)
)

private data class BarColors(val top: Color, val dark: Color, val edge: Color, val line: Color)

private fun barColors(kind: String): BarColors = when (kind) {
    "sage" -> BarColors(Color(0xFFA6CBAC), Color(0xFF6F9477), Color(0xFF8AB092), Color(0xFFCFE6D3))
    "coral" -> BarColors(Color(0xFFEA9183), Color(0xFFA95F55), Color(0xFFCB776B), Color(0xFFF7BDB3))
    else -> BarColors(Color(0xFF151615), Color(0xFF151615), Color(0xFF151615), Color(0xFF5A5E5B))
}

@Composable
internal fun AuthArt(stepValue: Int, artHeight: Dp, split: Boolean, reduced: Boolean, modifier: Modifier = Modifier) {
    // Float: 7s ease-in-out infinite alternate, translateY(-9px).
    val floatTransition = rememberInfiniteTransition(label = "art-float")
    val floatP by floatTransition.animateFloat(
        initialValue = 0f, targetValue = if (reduced) 0f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7000, easing = EaseInOutCss),
            repeatMode = RepeatMode.Reverse
        ),
        label = "art-float-p"
    )
    // Per-bar parallax shifts: 1.3s var(--e) transform transitions.
    val shifts = remember { isoBars.indices.map { Animatable(0f) } }
    LaunchedEffect(stepValue) {
        shifts.forEachIndexed { j, anim ->
            val target = stepValue * shiftFactors[j]
            if (reduced) {
                anim.snapTo(target)
            } else {
                launch { anim.animateTo(target, tween(1300, easing = VarE)) }
            }
        }
    }
    // Per-bar intro: .in 1.4s both, delay n*90ms, from translate(-50,-87) opacity 0.
    val intros = remember { isoBars.indices.map { Animatable(if (reduced) 1f else 0f) } }
    LaunchedEffect(Unit) {
        if (!reduced) {
            intros.forEachIndexed { j, anim ->
                launch {
                    delay(j * 90L)
                    anim.animateTo(1f, tween(1400, easing = VarE))
                }
            }
        }
    }

    Canvas(modifier) {
        val artWPx = if (split) size.width / 2f else size.width
        val artHPx = artHeight.toPx()
        val s = min(artWPx / 360f, artHPx / 440f)
        if (s <= 0f) return@Canvas
        val tx = (artWPx - 360f * s) / 2f
        val ty = (artHPx - 440f * s) / 2f
        val floatY = -9f * floatP

        withTransform({
            translate(tx, ty + floatY * s)
            scale(s, s, pivot = Offset.Zero)
        }) {
            // Guide strokes (.f group, behind bars).
            guideLines.forEach { seg ->
                drawLine(
                    color = Color(0xFF6A6E6B),
                    start = Offset(seg[0], seg[1]),
                    end = Offset(seg[2], seg[3]),
                    strokeWidth = 0.6f
                )
            }
            isoBars.forEachIndexed { j, bar ->
                val intro = intros[j].value
                val shift = shifts[j].value
                val ox = 0.5f * shift + (-50f) * (1f - intro)
                val oy = 0.8660254f * shift + (-87f) * (1f - intro)
                val colors = barColors(bar.kind)
                val ax = 0.5f * bar.l; val ay = 0.8660254f * bar.l
                val bx = 0.8660254f * bar.w; val by = -0.5f * bar.w
                fun P(i: Float, jj: Float, k: Float): Offset = Offset(
                    bar.x + i * ax + jj * bx + ox,
                    bar.y + i * ay + jj * by + k * bar.d + oy
                )
                fun poly(points: List<Offset>): Path = Path().apply {
                    moveTo(points[0].x, points[0].y)
                    for (p in points.drop(1)) lineTo(p.x, p.y)
                    close()
                }
                val alpha = intro
                // Left face, right face, top (reference painter order).
                val leftFace = poly(listOf(P(0f, 0f, 0f), P(1f, 0f, 0f), P(1f, 0f, 1f), P(0f, 0f, 1f)))
                val rightFace = poly(listOf(P(1f, 0f, 0f), P(1f, 1f, 0f), P(1f, 1f, 1f), P(1f, 0f, 1f)))
                val topFace = poly(listOf(P(0f, 0f, 0f), P(0f, 1f, 0f), P(1f, 1f, 0f), P(1f, 0f, 0f)))
                drawPath(leftFace, color = colors.dark.copy(alpha = alpha))
                drawPath(leftFace, color = colors.line.copy(alpha = alpha), style = Stroke(width = 0.9f, join = StrokeJoin.Round))
                drawPath(rightFace, color = colors.edge.copy(alpha = alpha))
                drawPath(rightFace, color = colors.line.copy(alpha = alpha), style = Stroke(width = 0.9f, join = StrokeJoin.Round))
                drawPath(topFace, color = colors.top.copy(alpha = alpha))
                drawPath(topFace, color = colors.line.copy(alpha = alpha), style = Stroke(width = 0.9f, join = StrokeJoin.Round))
                if (bar.kind == "sage") {
                    // Dot pattern overlay on sage tops (pattern #g, 4x4 user units).
                    clipPath(topFace) {
                        val minX = listOf(P(0f, 0f, 0f).x, P(0f, 1f, 0f).x, P(1f, 1f, 0f).x, P(1f, 0f, 0f).x).min()
                        val maxX = listOf(P(0f, 0f, 0f).x, P(0f, 1f, 0f).x, P(1f, 1f, 0f).x, P(1f, 0f, 0f).x).max()
                        val minY = listOf(P(0f, 0f, 0f).y, P(0f, 1f, 0f).y, P(1f, 1f, 0f).y, P(1f, 0f, 0f).y).min()
                        val maxY = listOf(P(0f, 0f, 0f).y, P(0f, 1f, 0f).y, P(1f, 1f, 0f).y, P(1f, 0f, 0f).y).max()
                        var gx = floor(minX / 4f).toInt() - 1
                        while (gx * 4f < maxX + 4f) {
                            var gy = floor(minY / 4f).toInt() - 1
                            while (gy * 4f < maxY + 4f) {
                                drawCircle(Color.Black.copy(alpha = 0.22f * alpha), radius = 0.6f, center = Offset(gx * 4f + 1f, gy * 4f + 1f))
                                drawCircle(Color.White.copy(alpha = 0.25f * alpha), radius = 0.5f, center = Offset(gx * 4f + 3f, gy * 4f + 3f))
                                gy++
                            }
                            gx++
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Toast, press handling, enter/exit animation plumbing
// ---------------------------------------------------------------------------

@Composable
internal fun AuthToast(
    message: String?, tick: Int, reduced: Boolean,
    font: androidx.compose.ui.text.font.FontFamily,
    modifier: Modifier = Modifier
) {
    val progress = remember { Animatable(0f) }
    var toastHeightDp by remember { mutableStateOf(48.dp) }
    LaunchedEffect(tick) {
        if (message == null) return@LaunchedEffect
        if (reduced) {
            progress.snapTo(1f)
            delay(2600)
            progress.snapTo(0f)
        } else {
            progress.animateTo(1f, tween(700, easing = VarE))
            delay(2600)
            progress.animateTo(0f, tween(700, easing = VarE))
        }
    }
    val density = LocalDensity.current
    Box(
        modifier
            .fillMaxWidth()
            .padding(top = 14.dp, start = 16.dp, end = 16.dp)
            .graphicsLayer {
                val p = progress.value
                alpha = p
                translationY = -1.6f * with(density) { toastHeightDp.toPx() } * (1f - p)
            }
            .onGloballyPositioned { with(density) { toastHeightDp = it.size.height.toDp() } },
        contentAlignment = Alignment.Center
    ) {
        if (message != null) {
            Box(
                Modifier
                    .widthIn(max = 400.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(AuthColor.ToastBg)
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Text(message, style = authText(font, 13), color = AuthColor.Ink)
            }
        }
    }
}

@Composable
internal fun PressBox(
    onClick: () -> Unit,
    reduced: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = if (reduced) tween(1) else tween(350, easing = VarE),
        label = "press-scale"
    )
    Box(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interactionSource = interaction, indication = null, enabled = enabled) {
                performHaptic(HapticKind.Tap)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) { content() }
}

@Composable
internal fun PressTextButton(text: String, font: androidx.compose.ui.text.font.FontFamily, reduced: Boolean, onClick: () -> Unit) {
    PressBox(onClick = onClick, reduced = reduced) {
        Text(
            text,
            style = authText(font, 13, bold = true),
            color = AuthColor.Sage,
            modifier = Modifier.padding(vertical = 10.dp)
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun exitModifier(exitAnim: Animatable<Float, *>, dir: Int, reduced: Boolean): Modifier {
    val p = if (reduced) 0f else exitAnim.value
    val slidePx = with(LocalDensity.current) { 32.dp.toPx() }
    return Modifier
        .graphicsLayer {
            alpha = 1f - p
            translationX = -slidePx * dir * p
        }
        .then(if (reduced) Modifier else Modifier.blur((8f * p).dp))
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun EnterItem(
    index: Int, transitionKey: Int, dir: Int, firstMount: Boolean,
    reduced: Boolean, exitModifier: Modifier,
    fillWidth: Boolean = true,
    exit: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val progress = remember(transitionKey) { Animatable(if (firstMount || reduced) 1f else 0f) }
    LaunchedEffect(transitionKey) {
        if (!firstMount && !reduced) {
            progress.snapTo(0f)
            if (index > 0) delay(index * 70L)
            progress.animateTo(1f, tween(750, easing = VarE))
        }
    }
    val p = progress.value
    val density = LocalDensity.current
    val slidePx = with(density) { 40.dp.toPx() }
    Box(
        Modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
            .then(exit)
            .graphicsLayer {
                alpha = p
                translationX = slidePx * dir * (1f - p)
            }
            .then(if (!reduced) Modifier.blur((8f * (1f - p)).dp) else Modifier)
    ) { content() }
}

// ---------------------------------------------------------------------------
// Tokens & text helpers
// ---------------------------------------------------------------------------

internal object AuthColor {
    val Phone = Color(0xFF101110)
    val Sage = Color(0xFFA6CBAC)
    val Coral = Color(0xFFEA9183)
    val Mute = Color(0xFF8F9491)
    val Ink = Color(0xFFF4F4F2)
    val Surface = Color(0xFF1D1E1D)
    val FieldLine = Color(0xFF333333)
    val Placeholder = Color(0xFF555A57)
    val MeterTrack = Color(0xFF2A2B2A)
    val ToastBg = Color(0xFF262826)
    val LineBtn = Color(0xFF777777)
    val StepOff = Color(0xFF333333)
    val CtaInk = Color(0xFF0C0D0C)
}

internal val VarE = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
internal val EaseInCss = CubicBezierEasing(0.42f, 0f, 1f, 1f)
internal val EaseInOutCss = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)
internal val CssEase = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)

internal fun authText(
    font: androidx.compose.ui.text.font.FontFamily,
    size: Int,
    bold: Boolean = false
): TextStyle = TextStyle(
    fontFamily = font,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
    fontSize = size.sp,
    lineHeight = (size * 1.5f).sp
)
