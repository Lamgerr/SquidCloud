package live.squidcloud.app.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.FingerprintIcon
import live.squidcloud.app.data.AppLock
import live.squidcloud.app.data.HapticKind
import live.squidcloud.app.data.PlatformBackHandler
import live.squidcloud.app.data.authenticateBiometric
import live.squidcloud.app.data.isBiometricAvailable
import live.squidcloud.app.data.performHaptic
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val LockBackground = Color(0xFF080908)
private val LockInk = Color(0xFFF4F4F2)

/**
 * The single lock surface for startup, sensitive actions and passcode setup.
 * Six-dot passcode, a quiet keypad, biometrics and lockout feedback. No tint,
 * card outlines or decorative icons: the passcode is the only focus.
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
                error = "Biometric unlock was cancelled"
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
                            if (lockout > 0) "Too many attempts. Wait ${lockout}s."
                            else "That passcode is not right."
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
                        fail("Passcodes did not match.")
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
            delay(1_000)
            lockout = AppLock.lockoutSeconds()
        }
    }
    LaunchedEffect(Unit) {
        if (!setup && AppLock.biometricEnabled && biometricAvailable) {
            delay(420)
            unlockWithBiometric()
        }
    }
    PlatformBackHandler(enabled = cancellable) { onDone(false) }

    val heading = when (stage) {
        "create" -> "Create a passcode"
        "confirm" -> "Confirm passcode"
        "biometric" -> "Enable biometrics"
        else -> "Enter passcode"
    }
    val detail = when (stage) {
        "create" -> "Choose six digits. This stays on your phone."
        "confirm" -> "Enter the same six digits."
        "biometric" -> "Use your fingerprint or face next time."
        else -> reason.ifBlank { "Unlock to continue." }
    }

    Box(Modifier.fillMaxSize().background(LockBackground)) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(48.dp))
            Text(
                "SQUIDCLOUD",
                style = authText(font, 10).copy(letterSpacing = 1.8.sp),
                color = LockInk.copy(alpha = 0.32f)
            )
            Spacer(Modifier.height(18.dp))
            Text(
                heading,
                style = authText(font, 26, bold = true),
                color = LockInk,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(7.dp))
            Text(
                detail,
                style = authText(font, 13),
                color = LockInk.copy(alpha = 0.46f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                modifier = Modifier.padding(horizontal = 8.dp)
            )

            if (stage != "biometric") {
                Spacer(Modifier.height(30.dp))
                Row(
                    Modifier.graphicsLayer { translationX = shake.value * 12f },
                    horizontalArrangement = Arrangement.spacedBy(15.dp)
                ) {
                    repeat(6) { index ->
                        val filled = index < pin.length
                        val color by animateColorAsState(
                            if (filled) V6Color.Sage else LockInk.copy(alpha = 0.13f),
                            tween(120),
                            label = "passcode-dot"
                        )
                        val scale by animateFloatAsState(
                            if (filled) 1f else 0.78f,
                            spring(dampingRatio = 0.55f, stiffness = 700f),
                            label = "passcode-dot-scale"
                        )
                        Box(
                            Modifier
                                .size(11.dp)
                                .graphicsLayer { scaleX = scale; scaleY = scale }
                                .clip(CircleShape)
                                .background(color)
                        )
                    }
                }
                Spacer(Modifier.height(13.dp))
                Text(
                    error ?: if (lockout > 0) "Locked for ${lockout}s" else "",
                    style = authText(font, 12),
                    color = V6Color.Coral.copy(alpha = 0.92f),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    modifier = Modifier.height(20.dp)
                )
            }

            Spacer(Modifier.weight(1f))

            if (stage == "biometric") {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .height(52.dp)
                            .clip(CircleShape)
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
                            .padding(horizontal = 30.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Enable biometrics",
                            style = authText(font, 15, bold = true),
                            color = V6Color.CtaInk
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Not now",
                        style = authText(font, 14, bold = true),
                        color = LockInk.copy(alpha = 0.55f),
                        modifier = Modifier
                            .clip(CircleShape)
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
                        Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                            row.forEach { key ->
                                KeypadKey(
                                    key = key,
                                    font = font,
                                    enabled = !busy && lockout == 0,
                                    biometricAvailable = biometricAvailable && stage == "unlock" && AppLock.biometricEnabled,
                                    biometricBusy = biometricBusy,
                                    reduced = reduced,
                                    onDigit = ::onDigit,
                                    onBiometric = ::unlockWithBiometric,
                                    onBack = {
                                        if (pin.isNotEmpty()) pin = pin.dropLast(1)
                                        error = null
                                    }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            if (cancellable) {
                Text(
                    "Cancel",
                    style = authText(font, 13, bold = true),
                    color = LockInk.copy(alpha = 0.48f),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { onDone(false) }
                        .padding(horizontal = 22.dp, vertical = 8.dp)
                )
            } else {
                Spacer(Modifier.height(32.dp))
            }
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
    reduced: Boolean,
    onDigit: (String) -> Unit,
    onBiometric: () -> Unit,
    onBack: () -> Unit
) {
    if (key == "bio" && !biometricAvailable) {
        Spacer(Modifier.size(64.dp))
        return
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.92f else 1f,
        if (reduced) tween(1) else spring(stiffness = 800f),
        label = "keypad-key"
    )
    Box(
        Modifier
            .size(64.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(if (pressed) LockInk.copy(alpha = 0.07f) else Color.Transparent)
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
                if (biometricBusy) SpokeSpinner(V6Color.Sage, reduced = reduced, size = 21.dp)
                else V6Icon(FingerprintIcon, V6Color.Sage, 24.dp)
            }
            "back" -> Text(
                "⌫",
                style = authText(font, 20),
                color = LockInk.copy(alpha = 0.58f)
            )
            else -> Text(
                key,
                style = authText(font, 26, bold = true),
                color = LockInk
            )
        }
    }
}
