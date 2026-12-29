package live.squidcloud.app.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.FingerprintIcon
import live.squidcloud.app.components.icons.LockKeyholeIcon
import live.squidcloud.app.components.icons.XIcon
import live.squidcloud.app.data.AppLock
import live.squidcloud.app.data.HapticKind
import live.squidcloud.app.data.authenticateBiometric
import live.squidcloud.app.data.isBiometricAvailable
import live.squidcloud.app.data.performHaptic
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The single lock surface for app startup, sensitive actions and passcode
 * setup. Numeric keypad, six-dot progress, biometrics and lockout feedback all
 * live here so every entry point looks and behaves the same.
 */
@Composable
fun AppLockScreen(
    font: FontFamily,
    reduced: Boolean,
    setup: Boolean,
    reason: String,
    cancellable: Boolean,
    onDone: (Boolean) -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var firstPin by remember { mutableStateOf<String?>(null) }
    var stage by remember { mutableStateOf(if (setup) "create" else "unlock") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var biometricBusy by remember { mutableStateOf(false) }
    var lockout by remember { mutableStateOf(AppLock.lockoutSeconds()) }
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val biometricAvailable = remember { isBiometricAvailable() }

    fun fail(message: String) {
        error = message
        performHaptic(HapticKind.Error)
        scope.launchIfActive {
            shake.animateTo(1f, tween(50))
            shake.animateTo(-1f, tween(60))
            shake.animateTo(0f, spring(stiffness = 800f))
        }
        pin = ""
    }

    fun finishSuccess() {
        performHaptic(HapticKind.Success)
        onDone(true)
    }

    fun unlockWithBiometric() {
        if (biometricBusy || busy) return
        biometricBusy = true
        scope.launchIfActive {
            val ok = authenticateBiometric()
            biometricBusy = false
            if (ok) {
                AppLock.unlockNow()
                finishSuccess()
            } else {
                error = "Biometrics cancelled"
            }
        }
    }

    fun submit() {
        if (busy || pin.length != 6) return
        busy = true
        error = null
        scope.launchIfActive {
            when (stage) {
                "unlock" -> {
                    val left = AppLock.lockoutSeconds()
                    if (left > 0) {
                        busy = false
                        fail("Try again in ${left}s")
                        return@launchIfActive
                    }
                    if (AppLock.verify(pin)) {
                        busy = false
                        finishSuccess()
                    } else {
                        busy = false
                        lockout = AppLock.lockoutSeconds()
                        fail(
                            if (lockout > 0) "Too many attempts · wait ${lockout}s"
                            else "That passcode is not right"
                        )
                    }
                }
                "create" -> {
                    firstPin = pin
                    pin = ""
                    stage = "confirm"
                    busy = false
                }
                "confirm" -> {
                    if (firstPin != pin) {
                        firstPin = null
                        stage = "create"
                        busy = false
                        fail("Passcodes did not match")
                    } else if (biometricAvailable) {
                        stage = "biometric"
                        busy = false
                    } else {
                        AppLock.savePasscode(pin)
                        busy = false
                        finishSuccess()
                    }
                }
                else -> Unit
            }
        }
    }

    fun onDigit(digit: String) {
        if (busy || pin.length >= 6) return
        if (error != null) error = null
        performHaptic(HapticKind.Tap)
        pin += digit
        if (pin.length == 6) submit()
    }

    LaunchedEffect(AppLock.lockoutSeconds()) {
        lockout = AppLock.lockoutSeconds()
        while (lockout > 0) {
            delay(1000)
            lockout = AppLock.lockoutSeconds()
        }
    }
    LaunchedEffect(Unit) {
        if (!setup && AppLock.biometricEnabled && biometricAvailable) {
            delay(420)
            unlockWithBiometric()
        }
    }

    val title = when (stage) {
        "create" -> "Create a passcode"
        "confirm" -> "Confirm your passcode"
        "biometric" -> "Add biometric unlock"
        else -> "SquidCloud is locked"
    }
    val subtitle = when (stage) {
        "create" -> "Six digits. You will use this whenever the app opens."
        "confirm" -> "Enter the same six digits again."
        "biometric" -> "Unlock with your fingerprint or face, and keep the passcode as a fallback."
        else -> reason
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    listOf(Color(0xFF1B211B), Color(0xFF0B0C0A)),
                    radius = 1300f
                )
            )
    ) {
        if (cancellable) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(18.dp)
                    .size(44.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(Color.White.copy(alpha = 0.07f))
                    .clickable { onDone(false) },
                contentAlignment = Alignment.Center
            ) { V6Icon(XIcon, Color.White.copy(alpha = 0.8f), 18.dp) }
        }

        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 30.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(46.dp))
            Box(
                Modifier
                    .size(58.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center
            ) {
                V6Icon(
                    if (stage == "biometric") FingerprintIcon else LockKeyholeIcon,
                    V6Color.Sage,
                    26.dp
                )
            }
            Spacer(Modifier.height(22.dp))
            Text(
                title,
                style = authText(font, 26, bold = true),
                color = Color.White,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                subtitle,
                style = authText(font, 13),
                color = Color.White.copy(alpha = 0.55f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 10.dp)
            )

            if (stage != "biometric") {
                Spacer(Modifier.height(34.dp))
                Row(
                    Modifier.graphicsLayer { translationX = shake.value * 12f },
                    horizontalArrangement = Arrangement.spacedBy(13.dp)
                ) {
                    repeat(6) { index ->
                        val filled = index < pin.length
                        val color by animateColorAsState(
                            if (filled) V6Color.Sage else Color.Transparent,
                            tween(120),
                            label = "dot"
                        )
                        val scale by animateFloatAsState(
                            if (filled) 1f else 0.82f,
                            spring(dampingRatio = 0.55f, stiffness = 700f),
                            label = "dot-scale"
                        )
                        Box(
                            Modifier
                                .size(16.dp)
                                .graphicsLayer { scaleX = scale; scaleY = scale }
                                .clip(RoundedCornerShape(percent = 50))
                                .background(color)
                                .border(
                                    1.5.dp,
                                    if (filled) V6Color.Sage else Color.White.copy(alpha = 0.24f),
                                    RoundedCornerShape(percent = 50)
                                )
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    error ?: if (lockout > 0) "Locked for ${lockout}s" else " ",
                    style = authText(font, 12),
                    color = if (error != null || lockout > 0) V6Color.Coral else Color.Transparent,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.height(20.dp)
                )
            }

            Spacer(Modifier.weight(1f))

            if (stage == "biometric") {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .height(54.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(V6Color.Sage)
                            .clickable(enabled = !busy) {
                                scope.launchIfActive {
                                    busy = true
                                    AppLock.setBiometric(true)
                                    AppLock.savePasscode(firstPin ?: pin)
                                    busy = false
                                    finishSuccess()
                                }
                            }
                            .padding(horizontal = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            V6Icon(FingerprintIcon, V6Color.CtaInk, 20.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("Use biometrics", style = authText(font, 15, bold = true), color = V6Color.CtaInk)
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Not now",
                        style = authText(font, 14, bold = true),
                        color = Color.White.copy(alpha = 0.6f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .clickable(enabled = !busy) {
                                scope.launchIfActive {
                                    busy = true
                                    AppLock.setBiometric(false)
                                    AppLock.savePasscode(firstPin ?: pin)
                                    busy = false
                                    finishSuccess()
                                }
                            }
                            .padding(horizontal = 22.dp, vertical = 12.dp)
                    )
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    listOf(
                        listOf("1", "2", "3"),
                        listOf("4", "5", "6"),
                        listOf("7", "8", "9"),
                        listOf("bio", "0", "back")
                    ).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            row.forEach { key ->
                                KeypadKey(
                                    key = key,
                                    font = font,
                                    enabled = !busy && lockout == 0,
                                    biometricAvailable = biometricAvailable && stage == "unlock" && AppLock.biometricEnabled,
                                    biometricBusy = biometricBusy,
                                    onDigit = ::onDigit,
                                    onBiometric = ::unlockWithBiometric,
                                    onBack = {
                                        if (pin.isNotEmpty()) pin = pin.dropLast(1)
                                        error = null
                                    }
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                if (setup) "Your passcode is stored only on this phone." else "SquidCloud · zero-knowledge vault",
                style = authText(font, 10).copy(letterSpacing = 1.1.sp),
                color = Color.White.copy(alpha = 0.30f)
            )
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun KeypadKey(
    key: String,
    font: FontFamily,
    enabled: Boolean,
    biometricAvailable: Boolean,
    biometricBusy: Boolean,
    onDigit: (String) -> Unit,
    onBiometric: () -> Unit,
    onBack: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    if (key == "bio" && !biometricAvailable) {
        Spacer(Modifier.size(74.dp))
        return
    }
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, spring(stiffness = 800f), label = "key")
    Box(
        Modifier
            .size(74.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(percent = 50))
            .background(
                when {
                    key == "bio" -> V6Color.Sage.copy(alpha = 0.13f)
                    pressed -> Color.White.copy(alpha = 0.14f)
                    else -> Color.White.copy(alpha = 0.055f)
                }
            )
            .border(
                0.5.dp,
                if (key == "bio") V6Color.Sage.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.09f),
                RoundedCornerShape(percent = 50)
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled
            ) {
                when (key) {
                    "bio" -> onBiometric()
                    "back" -> onBack()
                    else -> onDigit(key)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        when (key) {
            "bio" -> {
                if (biometricBusy) SpokeSpinner(V6Color.Sage, reduced = false, size = 22.dp)
                else V6Icon(FingerprintIcon, V6Color.Sage, 25.dp)
            }
            "back" -> Text("⌫", style = authText(font, 22), color = Color.White.copy(alpha = 0.72f))
            else -> Text(key, style = authText(font, 25, bold = true), color = Color.White)
        }
    }
}
