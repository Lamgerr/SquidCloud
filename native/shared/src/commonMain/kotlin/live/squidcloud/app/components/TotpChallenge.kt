package live.squidcloud.app.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import live.squidcloud.app.data.MfaFactor
import live.squidcloud.app.data.clipboardText
import live.squidcloud.app.data.nowEpochSec
import live.squidcloud.app.screens.AuthColor
import live.squidcloud.app.screens.SpokeSpinner
import live.squidcloud.app.screens.VarE
import live.squidcloud.app.screens.authText

/**
 * Native TOTP challenge (web: components/MfaChallengeScreen.tsx).
 *
 * Six separate digit wells, a quiet 30-second window line, paste support and
 * an authenticator picker for multiple factors. Auto-submits on the sixth
 * digit and shakes the row on an invalid code.
 */
@Composable
fun TotpChallenge(
    verifying: Boolean,
    error: String?,
    errorTick: Int,
    factors: List<MfaFactor>,
    selectedFactorId: String?,
    onSelectFactor: (String) -> Unit,
    onVerify: (String) -> Unit,
    onCancel: () -> Unit,
    sessionKey: String = "",
    font: FontFamily,
    reduced: Boolean,
    modifier: Modifier = Modifier
) {
    var code by remember(sessionKey) { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    var secondsLeft by remember { mutableIntStateOf(30) }
    val focusRequester = remember { FocusRequester() }
    val shake = remember { Animatable(0f) }
    val density = LocalDensity.current

    LaunchedEffect(Unit) {
        delay(140)
        runCatching { focusRequester.requestFocus() }
    }
    LaunchedEffect(Unit) {
        while (true) {
            secondsLeft = (30 - (nowEpochSec() % 30)).toInt().coerceIn(1, 30)
            delay(250)
        }
    }
    LaunchedEffect(errorTick) {
        if (errorTick <= 0) return@LaunchedEffect
        code = ""
        runCatching { focusRequester.requestFocus() }
        if (!reduced) {
            shake.snapTo(0f)
            shake.animateTo(
                1f,
                keyframes {
                    durationMillis = 420
                    0f at 0
                    -9f at 105
                    7f at 210
                    -4f at 315
                    0f at 420
                }
            )
        }
    }

    fun submit(value: String = code) {
        if (verifying || value.length != 6) return
        onVerify(value)
    }

    fun onCodeChange(value: String) {
        if (verifying) return
        val cleaned = value.filter { it.isDigit() }.take(6)
        code = cleaned
        if (cleaned.length == 6) submit(cleaned)
    }

    val windowProgress by animateFloatAsState(
        targetValue = secondsLeft / 30f,
        animationSpec = tween(if (reduced) 1 else 240, easing = VarE),
        label = "totp-window"
    )
    val calm = if (secondsLeft < 6) AuthColor.Coral else AuthColor.Sage

    Column(
        modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "SECURITY CHECK",
            style = authText(font, 10).copy(letterSpacing = 1.9.sp),
            color = AuthColor.Sage.copy(alpha = 0.72f)
        )
        Spacer(Modifier.height(14.dp))
        Text(
            "Two-factor authentication",
            style = authText(font, 30, bold = true).copy(lineHeight = 35.sp),
            color = AuthColor.Ink,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(9.dp))
        Text(
            "Enter the 6-digit code from your authenticator app.",
            style = authText(font, 14),
            color = AuthColor.Mute,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp)
        )

        Spacer(Modifier.height(28.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gap = 8.dp
            val cellWidth = (maxWidth - gap * 5) / 6
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .graphicsLayer { translationX = shake.value * density.density }
            ) {
                Row(
                    Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(gap)
                ) {
                    repeat(6) { index ->
                        val digit = code.getOrNull(index)?.toString().orEmpty()
                        val active = focused && index == code.length.coerceAtMost(5)
                        val failed = error != null
                        val bg by animateColorAsState(
                            when {
                                failed -> AuthColor.Coral.copy(alpha = 0.10f)
                                active -> AuthColor.Sage.copy(alpha = 0.12f)
                                digit.isNotEmpty() -> AuthColor.Ink.copy(alpha = 0.065f)
                                else -> AuthColor.Ink.copy(alpha = 0.032f)
                            },
                            tween(if (reduced) 1 else 160),
                            label = "totp-cell-$index"
                        )
                        Box(
                            Modifier
                                .width(cellWidth)
                                .height(64.dp)
                                .clip(RoundedCornerShape(15.dp))
                                .background(bg),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                digit,
                                style = authText(font, 28, bold = true),
                                color = if (failed) AuthColor.Coral else AuthColor.Ink
                            )
                            if (active || failed) {
                                Box(
                                    Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .height(2.dp)
                                        .background(if (failed) AuthColor.Coral else AuthColor.Sage)
                                )
                            }
                        }
                    }
                }
                BasicTextField(
                    value = code,
                    onValueChange = { onCodeChange(it) },
                    textStyle = authText(font, 16).copy(color = Color.Transparent),
                    cursorBrush = SolidColor(Color.Transparent),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.NumberPassword,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    singleLine = true,
                    enabled = !verifying,
                    modifier = Modifier
                        .matchParentSize()
                        .onFocusChanged { focused = it.isFocused }
                        .focusRequester(focusRequester)
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Canvas(Modifier.fillMaxWidth().height(2.dp)) {
            drawRoundRect(
                color = Color(0xFF2A2C2A),
                size = Size(size.width, size.height),
                cornerRadius = CornerRadius(size.height / 2f)
            )
            drawRoundRect(
                color = calm,
                topLeft = Offset.Zero,
                size = Size(size.width * windowProgress, size.height),
                cornerRadius = CornerRadius(size.height / 2f)
            )
        }
        Spacer(Modifier.height(9.dp))
        Row(
            Modifier.fillMaxWidth().heightIn(min = 38.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                when {
                    error != null -> error
                    verifying -> "Checking code…"
                    else -> "New code in ${secondsLeft}s"
                },
                style = authText(font, 12),
                color = if (error != null) AuthColor.Coral else AuthColor.Mute,
                modifier = Modifier.weight(1f)
            )
            if (verifying) {
                SpokeSpinner(color = AuthColor.Sage, reduced = reduced, size = 15.dp)
                Spacer(Modifier.width(10.dp))
            }
            Text(
                "Paste code",
                style = authText(font, 12, bold = true),
                color = AuthColor.Sage,
                modifier = Modifier
                    .clickable(enabled = !verifying) {
                        val compact = clipboardText().orEmpty().filter { it.isDigit() }.take(6)
                        if (compact.isNotEmpty()) onCodeChange(compact)
                    }
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            )
        }

        if (factors.size > 1) {
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(99.dp))
                    .background(AuthColor.Ink.copy(alpha = 0.045f))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                factors.forEach { factor ->
                    val selected = factor.id == selectedFactorId
                    Box(
                        Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(if (selected) AuthColor.Sage else Color.Transparent)
                            .clickable(enabled = !verifying) { onSelectFactor(factor.id) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            factor.name.ifBlank { "Authenticator" },
                            style = authText(font, 12, bold = selected),
                            color = if (selected) AuthColor.CtaInk else AuthColor.Mute,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        ContinueButton(
            verifying = verifying,
            enabled = code.length == 6,
            reduced = reduced,
            font = font,
            onClick = { submit() }
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Sign out instead",
            style = authText(font, 14),
            color = AuthColor.Mute,
            modifier = Modifier
                .clickable { onCancel() }
                .padding(vertical = 9.dp, horizontal = 12.dp)
        )
        Text(
            "Lost access? Sign out and use a recovery code.",
            style = authText(font, 11),
            color = AuthColor.Mute.copy(alpha = 0.55f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 18.dp)
        )
    }
}

@Composable
private fun ContinueButton(
    verifying: Boolean,
    enabled: Boolean,
    reduced: Boolean,
    font: FontFamily,
    onClick: () -> Unit
) {
    val bg by animateColorAsState(
        if (enabled || verifying) AuthColor.Sage else AuthColor.Surface,
        tween(if (reduced) 1 else 220),
        label = "totp-cta-bg"
    )
    val fg by animateColorAsState(
        if (enabled || verifying) AuthColor.CtaInk else Color(0xFF666B67),
        tween(if (reduced) 1 else 220),
        label = "totp-cta-fg"
    )
    Box(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(bg)
            .clickable(enabled = enabled && !verifying) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        if (verifying) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SpokeSpinner(color = AuthColor.CtaInk, reduced = reduced, size = 20.dp)
                Spacer(Modifier.width(10.dp))
                Text("Verifying…", style = authText(font, 15, bold = true), color = AuthColor.CtaInk)
            }
        } else {
            Text("Continue", style = authText(font, 15, bold = true), color = fg)
        }
    }
}
