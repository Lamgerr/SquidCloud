package live.squidcloud.app.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.CheckIcon
import live.squidcloud.app.components.icons.KeyIcon
import live.squidcloud.app.components.icons.PasskeyIcon
import live.squidcloud.app.data.AuthSession
import live.squidcloud.app.data.PhotoPicker
import live.squidcloud.app.data.PlatformImage
import live.squidcloud.app.data.Profile
import live.squidcloud.app.data.SquidApi
import live.squidcloud.app.data.isPasskeyAvailable
import live.squidcloud.app.data.nowEpochMs

/**
 * Onboarding — recreated 1:1 from `mobile references/sqc-onboarding.html`,
 * with the web wizard's real save behind it (avatar upload +
 * complete_onboarding RPC, src/pages/OnboardingSetup.tsx).
 *
 * Flow: 0 loading lines (800ms cadence, advance at 2.4s) → 1 handle
 * (avatar + username + verified-email chip) → 2 locks (passkey
 * registration row, BYOK bottom sheet) → 3 seal (sage specimen card +
 * tappable summary rows) → 4 done tick, then into the app. The
 * mockup's workspace/storage step was removed per product decision:
 * the handle doubles as the workspace name in complete_onboarding.
 * Entry checks mirror the web wizard (existing passkey row,
 * byok_enabled flag). Same tokens, same
 * cubic-bezier(.22,1,.36,1) motion, same 220ms exit (default ease here,
 * matching the mockup's go()) and 750ms staggered enters, same step
 * pills (clickable within the reachable max), same toast/shake.
 *
 * Real behaviour replaces only the mockup's fakes: the 1.2s seal wait is
 * a minimum display over the real save call, the passkey row runs the
 * platform registration against passkey-auth, and the BYOK sheet seals
 * through the TS core (vault.create) — failing loudly until it lands.
 * "wrong" (the mockup's fake failure trigger) is not replicated.
 */
@Composable
fun OnboardingScreen(
    api: SquidApi,
    session: AuthSession,
    onComplete: (Profile) -> Unit,
    modifier: Modifier = Modifier,
    initialUsername: String = "",
    passkeyRegisteredSignal: Int = 0,
    onPasskeyBrowser: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val reduced = remember { live.squidcloud.app.data.prefersReducedMotion() }
    val font = remember { live.squidcloud.app.data.authFontFamily() }
    val canPasskey = remember { isPasskeyAvailable() }

    var step by remember { mutableIntStateOf(0) }
    var runToken by remember { mutableIntStateOf(0) }
    var username by remember(runToken) { mutableStateOf(initialUsername) }
    var photoBytes by remember(runToken) { mutableStateOf<ByteArray?>(null) }
    var secPk by remember(runToken) { mutableStateOf(false) }
    var secKey by remember(runToken) { mutableStateOf(false) }
    var fieldFocused by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var ctaLoading by remember { mutableStateOf(false) }
    var registeringPk by remember { mutableStateOf(false) }
    var loadingLine by remember(runToken) { mutableIntStateOf(0) }
    var savedProfile by remember { mutableStateOf<Profile?>(null) }
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var toastTick by remember { mutableIntStateOf(0) }
    var transitionKey by remember { mutableIntStateOf(0) }
    var transitionDir by remember { mutableIntStateOf(1) }
    var hasAnimated by remember { mutableStateOf(false) }
    var formTopDp by remember { mutableStateOf<androidx.compose.ui.unit.Dp?>(null) }
    val exitAnim = remember { Animatable(0f) }
    val shakeAnim = remember { Animatable(0f) }

    // BYOK sheet
    var sheetVisible by remember { mutableStateOf(false) }
    var k1 by remember { mutableStateOf("") }
    var k2 by remember { mutableStateOf("") }
    var k1Focused by remember { mutableStateOf(false) }
    var k2Focused by remember { mutableStateOf(false) }
    var sealing by remember { mutableStateOf(false) }
    var sheetHeightPx by remember { mutableFloatStateOf(0f) }
    val sheetAnim = remember { Animatable(0f) }
    val scrimAnim = remember { Animatable(0f) }

    // Highest reachable step (web highestAllowedStep, vault step removed):
    // handle is required before locks/seal unlock.
    val maxStep = if (username.isBlank()) 1 else 3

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

    fun go(n: Int) {
        if (busy || n == step || n < 0 || n > 4) return
        val dir = if (n > step) 1 else -1
        busy = true
        transitionDir = dir
        scope.launchIfActive {
            if (!reduced) exitAnim.animateTo(1f, tween(220, easing = CssEase))
            step = n
            transitionKey++
            if (!reduced) exitAnim.snapTo(0f)
            busy = false
        }
    }

    fun start() {
        // Mockup start(): instant swap to the loading step, timers restart.
        busy = false
        ctaLoading = false
        registeringPk = false
        savedProfile = null
        hasAnimated = false
        runToken++
        step = 0
        transitionKey++
    }

    fun openSheet() {
        sheetVisible = true
        scope.launchIfActive {
            launch { sheetAnim.animateTo(1f, tween(700, easing = VarE)) }
            launch { scrimAnim.animateTo(1f, tween(500, easing = CssEase)) }
        }
    }

    fun closeSheet() {
        scope.launchIfActive {
            launch { sheetAnim.animateTo(0f, tween(700, easing = VarE)) }
            launch { scrimAnim.animateTo(0f, tween(500, easing = CssEase)) }
            sheetVisible = false
        }
    }

    fun sealKey() {
        if (sealing) return
        if (k1.length < 8) return toast("Key must be at least 8 characters.")
        if (k1 != k2) return toast("Keys do not match.")
        // Web setupAccountKey: derive + store hash/salt server-side, then
        // re-read byok_enabled (handleBYOKComplete). Derived key stays
        // on-device only (re-derived at unlock).
        sealing = true
        scope.launchIfActive {
            val ok = runCatching {
                api.setupByokAccountKey(session, k1)
                api.isByokEnabled(session)
            }
            sealing = false
            if (ok.getOrDefault(false)) {
                secKey = true
                k1 = ""
                k2 = ""
                closeSheet()
            } else {
                toast(ok.exceptionOrNull()?.message ?: "Could not seal your key.")
            }
        }
    }

    fun registerPasskeyTap() {
        if (secPk || registeringPk || !canPasskey) return
        registeringPk = true
        toast("Please authenticate with your biometric.")
        scope.launchIfActive {
            val outcome = runCatching { api.passkeyRegister(session) }
                .getOrElse {
                    live.squidcloud.app.data.PasskeyOutcome(
                        available = canPasskey, message = it.message
                    )
                }
            when {
                outcome.registered -> {
                    secPk = runCatching { api.hasRegisteredPasskey(session) }.getOrDefault(true)
                    registeringPk = false
                    toast("Passkey registered!")
                }
                outcome.message?.contains("cancelled") == true -> {
                    registeringPk = false
                    toast("Passkey registration was cancelled or failed.")
                }
                else -> {
                    // No local prompt or the server refused the native
                    // attestation: fall back to the TS site's browser flow
                    // (result returns via ?passkey_registered=1 signal).
                    onPasskeyBrowser()
                }
            }
        }
    }

    fun submit() {
        if (busy || step == 0 || ctaLoading) return
        if (step == 1 && username.isBlank()) return
        when {
            step == 4 -> start()
            step < 3 -> go(step + 1)
            else -> {
                ctaLoading = true
                scope.launchIfActive {
                    val startedAt = nowEpochMs()
                    // No workspace step: the handle doubles as the workspace
                    // name (complete_onboarding stores it on the profile).
                    val result = runCatching {
                        api.completeOnboarding(
                            session, username.trim(), username.trim(), photoBytes
                        )
                    }
                    val elapsed = nowEpochMs() - startedAt
                    if (elapsed < 1200) delay(1200 - elapsed)
                    ctaLoading = false
                    result.onSuccess { profile ->
                        savedProfile = profile
                        go(5)
                    }.onFailure {
                        toast(it.message ?: "Could not save your settings. Please try again.")
                    }
                }
            }
        }
    }

    // Loading sequence (mockup start() timers; wall-clock even when reduced).
    LaunchedEffect(runToken) {
        loadingLine = 0
        delay(800)
        loadingLine = 1
        delay(800)
        loadingLine = 2
        delay(800)
        if (step == 0) go(1)
    }
    // Entry security status (web: user_passkeys + byok_enabled re-checks).
    LaunchedEffect(runToken) {
        secPk = runCatching { api.hasRegisteredPasskey(session) }.getOrDefault(false)
        secKey = runCatching { api.isByokEnabled(session) }.getOrDefault(false)
    }
    // Browser-flow result: ?passkey_registered=1 deep link (web re-query).
    LaunchedEffect(passkeyRegisteredSignal) {
        if (passkeyRegisteredSignal > 0) {
            registeringPk = false
            secPk = runCatching { api.hasRegisteredPasskey(session) }.getOrDefault(true)
            if (secPk) toast("Passkey registered!")
        }
    }
    // If the browser flow is abandoned, the row spinner should not stick.
    LaunchedEffect(registeringPk) {
        if (registeringPk) {
            delay(90_000)
            registeringPk = false
        }
    }
    LaunchedEffect(transitionKey) { hasAnimated = true }
    LaunchedEffect(step) {
        if (step == 4) {
            delay(1800)
            savedProfile?.let(onComplete)
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize().background(AuthColor.Phone)) {
        val split = maxWidth >= 840.dp || (maxHeight < 500.dp && maxWidth > maxHeight * 1.4f)
        val short = maxHeight < 500.dp && !split
        val density = LocalDensity.current
        val sheetMaxHeight = maxHeight
        val rootMaxHeight = maxHeight
        val rootMaxWidth = maxWidth
        val scrollState = rememberScrollState()

        val artHeight by animateDpAsState(
            targetValue = if (split) maxHeight else (formTopDp?.minus(12.dp) ?: (maxHeight * 0.5f)).coerceAtLeast(0.dp),
            animationSpec = if (reduced) tween(1) else tween(900, easing = VarE),
            label = "ob-art-height"
        )
        // fit(): art fades out when its height drops under 170px (non-split).
        val artAlpha by animateFloatAsState(
            targetValue = if (!split && artHeight < 170.dp) 0f else 1f,
            animationSpec = if (reduced) tween(1) else tween(500, easing = CssEase),
            label = "ob-art-alpha"
        )

        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = artAlpha }
        ) {
            AuthArt(
                stepValue = intArrayOf(0, 0, -26, 12, 0)[step],
                artHeight = artHeight,
                split = split,
                reduced = reduced,
                modifier = Modifier.fillMaxSize()
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = rootMaxHeight)
                    .padding(
                        if (split) PaddingValues(start = rootMaxWidth / 2 + 28.dp, end = 28.dp, top = 90.dp, bottom = 32.dp)
                        else PaddingValues(start = 28.dp, top = 90.dp, end = 28.dp, bottom = 32.dp)
                    )
                    .imePadding(),
                verticalArrangement = if (split) androidx.compose.foundation.layout.Arrangement.Center else androidx.compose.foundation.layout.Arrangement.Top
            ) {
            if (!split) Spacer(Modifier.weight(1f))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .align(Alignment.CenterHorizontally)
                    .onGloballyPositioned { coords ->
                        with(density) { formTopDp = coords.positionInRoot().y.toDp() }
                    }
            ) {
                OnboardingBody(
                    step = step,
                    loadingLine = loadingLine,
                    username = username, onUsername = { username = it },
                    email = session.email,
                    photoBytes = photoBytes,
                    onPhotoTap = {
                        PhotoPicker.launch { bytes -> if (bytes != null) photoBytes = bytes }
                    },
                    secPk = secPk, secKey = secKey,
                    canPasskey = canPasskey,
                    registeringPk = registeringPk,
                    onRegisterPasskey = { registerPasskeyTap() },
                    onByok = { if (!secKey) openSheet() },
                    onJump = { n -> if (n <= maxStep) go(n) },
                    maxStep = maxStep,
                    font = font, short = short, reduced = reduced,
                    transitionKey = transitionKey, transitionDir = transitionDir,
                    hasAnimated = hasAnimated, exitAnim = exitAnim,
                    shakeX = shakeAnim.value,
                    fieldFocused = fieldFocused,
                    onFieldFocus = { fieldFocused = it },
                    onSubmit = { submit() }
                )
            }
            if (step != 0) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 420.dp)
                        .align(Alignment.CenterHorizontally)
                        .padding(top = if (short) 16.dp else 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AuthCta(
                        text = when (step) {
                            2 -> if (secPk || secKey) "Next" else "Skip for now"
                            3 -> "Enter your vault"
                            4 -> "Replay"
                            else -> "Next"
                        },
                        loading = ctaLoading,
                        height = 58.dp,
                        font = font,
                        reduced = reduced,
                        modifier = Modifier.fillMaxWidth(),
                        disabled = step == 1 && username.isBlank(),
                        onClick = { submit() }
                    )
                }
            }

            }
            }
        // #top: logo (steps 0/1/5), back circle (steps 2-4), step pills (1-4).
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (split) maxWidth / 2 + 22.dp else 22.dp,
                    end = 22.dp, top = 24.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(52.dp)) {
                BackButton(
                    visible = step == 2 || step == 3, reduced = reduced,
                    modifier = Modifier.align(Alignment.Center),
                    onClick = { go(step - 1) }
                )
                AuthLogo(
                    visible = step < 2 || step == 4, reduced = reduced,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            Spacer(Modifier.width(16.dp))
            OnboardingPills(
                step = step, maxStep = maxStep, reduced = reduced,
                onJump = { n -> if (n <= maxStep) go(n) },
                modifier = Modifier.weight(1f)
            )
        }

        // BYOK bottom sheet (#scrim + #sheet).
        if (sheetVisible) {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.733f * scrimAnim.value))
                        .clickable { closeSheet() }
                )
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .widthIn(max = 460.dp)
                        .heightIn(max = sheetMaxHeight)
                        .graphicsLayer {
                            alpha = if (sheetHeightPx <= 0f) 0f else 1f
                            translationY = (1f - sheetAnim.value) * sheetHeightPx
                        }
                        .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                        .background(Color(0xFF181918))
                        .verticalScroll(rememberScrollState())
                        .padding(28.dp)
                        .onGloballyPositioned { sheetHeightPx = it.size.height.toFloat() }
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "Your own key",
                            style = onboardingTitle(font),
                            color = AuthColor.Ink,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "This passphrase encrypts your files before upload.",
                            style = authText(font, 15),
                            color = AuthColor.Mute,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                        )
                        AuthField(
                            spec = ViewSpec("", "", "", "password", "Passphrase"),
                            value = k1, font = font, short = false, reduced = reduced, shakeX = 0f,
                            focused = k1Focused, onFocusChange = { k1Focused = it },
                            passwordVisible = false, onEyeToggle = {},
                            onValueChange = { k1 = it },
                            onSubmit = { sealKey() },
                            topPadding = 12.dp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        AuthField(
                            spec = ViewSpec("", "", "", "password", "Re-enter it"),
                            value = k2, font = font, short = false, reduced = reduced, shakeX = 0f,
                            focused = k2Focused, onFocusChange = { k2Focused = it },
                            passwordVisible = false, onEyeToggle = {},
                            onValueChange = { k2 = it },
                            onSubmit = { sealKey() },
                            topPadding = 12.dp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        SheetMeter(passphrase = k1, reduced = reduced)
                        PressBox(
                            onClick = { sealKey() }, reduced = reduced, enabled = !sealing,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .background(AuthColor.Sage)
                                .padding(14.dp)
                        ) {
                            Text(
                                if (sealing) "Sealing…" else "Seal key",
                                style = authText(font, 15, bold = true),
                                color = Color.Black
                            )
                        }
                        PressTextButton("Cancel", font = font, reduced = reduced, onClick = { closeSheet() })
                    }
                }
            }
        }

        AuthToast(
            message = toastMessage, tick = toastTick, reduced = reduced, font = font,
            modifier = Modifier.align(Alignment.TopCenter)
        )
    }
}

private fun onboardingTitle(font: FontFamily) =
    authText(font, 34).copy(
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = (34f * 1.15f).sp,
        letterSpacing = (-0.01f * 34f).sp
    )

// ---------------------------------------------------------------------------
// Body (steps 0-5, stagger-entered like the mockup's #body children)
// ---------------------------------------------------------------------------

@Composable
private fun OnboardingBody(
    step: Int,
    loadingLine: Int,
    username: String, onUsername: (String) -> Unit,
    email: String,
    photoBytes: ByteArray?,
    onPhotoTap: () -> Unit,
    secPk: Boolean, secKey: Boolean,
    canPasskey: Boolean, registeringPk: Boolean,
    onRegisterPasskey: () -> Unit, onByok: () -> Unit,
    onJump: (Int) -> Unit, maxStep: Int,
    font: FontFamily, short: Boolean, reduced: Boolean,
    transitionKey: Int, transitionDir: Int, hasAnimated: Boolean,
    exitAnim: Animatable<Float, *>, shakeX: Float,
    fieldFocused: Boolean, onFieldFocus: (Boolean) -> Unit,
    onSubmit: () -> Unit
) {
    var childIndex = 0
    @Composable
    fun animChild(content: @Composable () -> Unit) {
        EnterItem(
            index = childIndex++, transitionKey = transitionKey, dir = transitionDir,
            firstMount = !hasAnimated, reduced = reduced,
            exitModifier = exitModifier(exitAnim, transitionDir, reduced),
            content = content
        )
    }

    Column(Modifier.fillMaxWidth().then(exitModifier(exitAnim, transitionDir, reduced))) {
        when (step) {
            0 -> {
                animChild {
                    Box(Modifier.padding(bottom = 22.dp)) {
                        SpokeSpinner(color = Color.White, reduced = reduced, size = 36.dp)
                    }
                }
                animChild { Text("Setting up", style = onboardingTitle(font), color = AuthColor.Ink) }
                animChild {
                    Text(
                        listOf(
                            "Allocating isolated vault space…",
                            "Verifying zero-knowledge handshake…",
                            "Preparing your workspace…"
                        )[loadingLine],
                        style = authText(font, 15),
                        color = AuthColor.Mute,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
            }

            1 -> {
                animChild { Text("Claim your handle", style = onboardingTitle(font), color = AuthColor.Ink) }
                animChild {
                    Text(
                        "Under a minute and your vault is live.",
                        style = authText(font, 15), color = AuthColor.Mute,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
                animChild {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Box(Modifier.size(62.dp)) {
                            PressBox(
                                onClick = onPhotoTap, reduced = reduced,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(percent = 50))
                                    .border(1.dp, AuthColor.LineBtn, RoundedCornerShape(percent = 50))
                                    .semantics { contentDescription = "Add profile photo" }
                            ) {
                                if (photoBytes != null) {
                                    PlatformImage(
                                        bytes = photoBytes,
                                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(percent = 50))
                                    )
                                } else {
                                    StrokeUserIcon(modifier = Modifier.size(24.dp), color = AuthColor.Ink)
                                }
                            }
                            Box(
                                Modifier
                                    .align(Alignment.BottomEnd)
                                    .offset(x = 2.dp, y = 2.dp)
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(percent = 50))
                                    .background(AuthColor.Surface)
                                    .border(1.dp, AuthColor.LineBtn, RoundedCornerShape(percent = 50)),
                                contentAlignment = Alignment.Center
                            ) {
                                StrokeUploadIcon(modifier = Modifier.size(14.dp), color = AuthColor.Ink)
                            }
                        }
                        Spacer(Modifier.width(16.dp))
                        Box(Modifier.weight(1f)) {
                            AuthField(
                                spec = ViewSpec("", "", "", "text", "Username"),
                                value = username, font = font, short = short, reduced = reduced,
                                shakeX = shakeX, focused = fieldFocused,
                                onFocusChange = onFieldFocus,
                                passwordVisible = false, onEyeToggle = {},
                                onValueChange = onUsername,
                                onSubmit = onSubmit
                            )
                        }
                    }
                }
                animChild {
                    Column {
                        Spacer(Modifier.height(16.dp))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(AuthColor.Surface)
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StrokeShieldCheckIcon(modifier = Modifier.size(13.dp), color = AuthColor.Sage)
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    "$email · verified",
                                    style = authText(font, 13),
                                    color = AuthColor.Ink
                                )
                            }
                        }
                    }
                }
            }

            2 -> {
                animChild { Text("Add extra locks", style = onboardingTitle(font), color = AuthColor.Ink) }
                animChild {
                    Text(
                        "Your vault already uses AES-256-GCM. Both are optional.",
                        style = authText(font, 15), color = AuthColor.Mute,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
                animChild {
                    Column(Modifier.padding(top = 10.dp)) {
                        LockRow(
                            title = "Passkey",
                            desc = if (canPasskey) "Face, fingerprint or security key" else "Not supported on this device",
                            state = when {
                                secPk -> LockRowState.Done
                                registeringPk -> LockRowState.Busy
                                !canPasskey -> LockRowState.Off
                                else -> LockRowState.Add
                            },
                            font = font, reduced = reduced,
                            onClick = onRegisterPasskey
                        )
                    }
                }
                animChild {
                    Column(Modifier.padding(top = 10.dp)) {
                        LockRow(
                            title = "Your own key",
                            desc = "A passphrase that stays on your device",
                            state = if (secKey) LockRowState.Done else LockRowState.Add,
                            font = font, reduced = reduced,
                            onClick = onByok
                        )
                    }
                }
            }

            3 -> {
                animChild { Text("Ready to seal", style = onboardingTitle(font), color = AuthColor.Ink) }
                animChild {
                    Text(
                        "Tap any line to change it.",
                        style = authText(font, 15), color = AuthColor.Mute,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
                animChild {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 20.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(AuthColor.Sage)
                            .padding(20.dp)
                    ) {
                        Column {
                            Text(
                                username,
                                style = authText(font, 24, bold = true),
                                color = AuthColor.CtaInk
                            )
                            Text(
                                "${slugify(username)}.squidcloud.app",
                                style = authText(font, 15),
                                color = AuthColor.CtaInk
                            )
                            Text(
                                vaultFingerprint(username + username),
                                style = androidx.compose.ui.text.TextStyle(
                                    fontFamily = FontFamily.Monospace, fontSize = 12.sp
                                ),
                                color = AuthColor.CtaInk,
                                modifier = Modifier.padding(top = 16.dp)
                            )
                        }
                    }
                }
                listOf(
                    Triple("Handle", username, 1),
                    Triple("Passkey", if (secPk) "Added" else "Not set", 2),
                    Triple("Own key", if (secKey) "Sealed" else "Not set", 2)
                ).forEach { (label, value, target) ->
                    animChild {
                        PressBox(
                            onClick = { onJump(target) }, reduced = reduced,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        label, style = authText(font, 15),
                                        color = AuthColor.Mute,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        "$value ›",
                                        style = authText(font, 15, bold = true),
                                        color = AuthColor.Ink
                                    )
                                }
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(1.dp)
                                        .background(Color(0xFF2A2B2A))
                                )
                            }
                        }
                    }
                }
            }

            else -> {
                animChild { DoneTick(reduced = reduced) }
                animChild { Text("Vault ready", style = onboardingTitle(font), color = AuthColor.Ink) }
                animChild {
                    Text(
                        "Opening your dashboard…",
                        style = authText(font, 15), color = AuthColor.Mute,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
            }
        }
    }
}

/**
 * Stroke line icons in the Auth screen's own language (the passkey
 * fingerprint arcs and back chevron): 24-unit grid, 1.5 width, round
 * caps/joins, currentColor-equivalent tint passed by the caller.
 */
@Composable
private fun StrokeUserIcon(modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier) {
        val s = size.minDimension / 24f
        val stroke = Stroke(width = 1.5f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawCircle(color, radius = 4f * s, center = Offset(12f * s, 7.5f * s), style = stroke)
        val body = Path().apply {
            moveTo(4.5f * s, 20.5f * s)
            cubicTo(4.5f * s, 16.5f * s, 7.8f * s, 14.3f * s, 12f * s, 14.3f * s)
            cubicTo(16.2f * s, 14.3f * s, 19.5f * s, 16.5f * s, 19.5f * s, 20.5f * s)
        }
        drawPath(body, color, style = stroke)
    }
}

@Composable
private fun StrokeUploadIcon(modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier) {
        val s = size.minDimension / 24f
        val stroke = Stroke(width = 1.5f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val tray = Path().apply {
            moveTo(4f * s, 15.5f * s)
            lineTo(4f * s, 19f * s)
            cubicTo(4f * s, 20.1f * s, 4.9f * s, 21f * s, 6f * s, 21f * s)
            lineTo(18f * s, 21f * s)
            cubicTo(19.1f * s, 21f * s, 20f * s, 20.1f * s, 20f * s, 19f * s)
            lineTo(20f * s, 15.5f * s)
        }
        drawPath(tray, color, style = stroke)
        drawLine(color, Offset(12f * s, 16f * s), Offset(12f * s, 4f * s), strokeWidth = 1.5f * s, cap = StrokeCap.Round)
        val head = Path().apply {
            moveTo(7f * s, 9f * s)
            lineTo(12f * s, 4f * s)
            lineTo(17f * s, 9f * s)
        }
        drawPath(head, color, style = stroke)
    }
}

@Composable
internal fun StrokeShieldCheckIcon(modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier) {
        val s = size.minDimension / 24f
        val stroke = Stroke(width = 1.5f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val shield = Path().apply {
            moveTo(12f * s, 3f * s)
            lineTo(19f * s, 5.5f * s)
            lineTo(19f * s, 11f * s)
            cubicTo(19f * s, 16.5f * s, 16.2f * s, 19.8f * s, 12f * s, 21.5f * s)
            cubicTo(7.8f * s, 19.8f * s, 5f * s, 16.5f * s, 5f * s, 11f * s)
            lineTo(5f * s, 5.5f * s)
            close()
        }
        drawPath(shield, color, style = stroke)
        val check = Path().apply {
            moveTo(9f * s, 11.5f * s)
            lineTo(11.2f * s, 13.7f * s)
            lineTo(15f * s, 9.3f * s)
        }
        drawPath(check, color, style = stroke)
    }
}

private enum class LockRowState { Done, Add, Off, Busy }

@Composable
private fun LockRow(
    title: String, desc: String, state: LockRowState,
    font: FontFamily, reduced: Boolean, onClick: () -> Unit
) {
    val on = state == LockRowState.Done
    val off = state == LockRowState.Off
    PressBox(
        onClick = onClick, reduced = reduced,
        enabled = !off && state != LockRowState.Busy,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(AuthColor.Surface)
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(if (on) AuthColor.Sage else Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    when (state) {
                        LockRowState.Busy -> SpokeSpinner(color = Color.White, reduced = reduced, size = 22.dp)
                        LockRowState.Done -> androidx.compose.foundation.Image(
                            imageVector = CheckIcon, contentDescription = null,
                            modifier = Modifier.size(24.dp)
                        )
                        else -> androidx.compose.foundation.Image(
                            imageVector = if (title == "Passkey") PasskeyIcon else KeyIcon,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = authText(font, 15, bold = true), color = AuthColor.Ink)
                    Text(
                        desc,
                        style = authText(font, 12),
                        color = AuthColor.Ink.copy(alpha = 0.7f)
                    )
                }
                val em = when (state) {
                    LockRowState.Done -> "Done"
                    LockRowState.Off -> ""
                    else -> "Add"
                }
                if (em.isNotBlank()) {
                    Text(em, style = authText(font, 15, bold = true), color = AuthColor.Sage)
                }
            }
        }
    }
}

@Composable
private fun SheetMeter(passphrase: String, reduced: Boolean) {
    val score = listOf(
        passphrase.length >= 8,
        passphrase.length >= 12,
        passphrase.any { it.isUpperCase() } && passphrase.any { it.isLowerCase() },
        passphrase.any { it.isDigit() } && passphrase.any { !it.isLetterOrDigit() }
    ).count { it }
    val width by animateFloatAsState(
        targetValue = score * 0.25f,
        animationSpec = if (reduced) tween(1) else tween(700, easing = VarE),
        label = "sheet-meter-width"
    )
    val color by androidx.compose.animation.animateColorAsState(
        targetValue = if (score < 2) AuthColor.Coral else AuthColor.Sage,
        animationSpec = if (reduced) tween(1) else tween(500, easing = CssEase),
        label = "sheet-meter-color"
    )
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 22.dp)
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
private fun OnboardingPills(
    step: Int, maxStep: Int, reduced: Boolean,
    onJump: (Int) -> Unit, modifier: Modifier = Modifier
) {
    if (step !in 1..3) return
    Row(modifier, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
        (1..3).forEach { n ->
            val on = n == step
            val width by animateDpAsState(
                targetValue = if (on) 28.dp else 8.dp,
                animationSpec = if (reduced) tween(1) else tween(700, easing = VarE),
                label = "ob-pill-width-$n"
            )
            val bg by androidx.compose.animation.animateColorAsState(
                targetValue = if (on) AuthColor.Sage else AuthColor.StepOff,
                animationSpec = if (reduced) tween(1) else tween(700, easing = VarE),
                label = "ob-pill-color-$n"
            )
            Box(
                modifier = Modifier
                    .clickable { if (n <= maxStep) onJump(n) }
                    .padding(horizontal = 3.dp, vertical = 16.dp),
                contentAlignment = Alignment.Center
            ) {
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
}

private fun slugify(name: String): String {
    val clean = name.lowercase().trim().replace(Regex("[^a-z0-9]+"), "-").trim('-')
    return clean.ifBlank { "private-vault" }
}

/** Mockup print(): two 32-bit hashes of the seed, hex grouped by four. */
private fun vaultFingerprint(seed: String): String {
    var a = 0xdeadbeef.toInt() xor seed.length
    var b = 0x41c6ce57 xor seed.length
    for (ch in seed) {
        a = (a xor ch.code) * 2654435761.toInt()
        b = (b xor ch.code) * 1597334677.toInt()
    }
    val hex = ("%08x%08x".format(a, b)).uppercase()
    return hex.chunked(4).joinToString(" ")
}
