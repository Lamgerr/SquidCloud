package live.squidcloud.app.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import live.squidcloud.app.data.MfaFactor
import live.squidcloud.app.data.clipboardText
import live.squidcloud.app.data.nowEpochSec
import live.squidcloud.app.components.icons.ShieldCheckIcon
import live.squidcloud.app.screens.AuthColor
import live.squidcloud.app.screens.SpokeSpinner
import live.squidcloud.app.screens.V6Icon
import live.squidcloud.app.screens.VarE
import live.squidcloud.app.screens.authText

/**
 * Native TOTP challenge (web: components/MfaChallengeScreen.tsx).
 *
 * Behaviour matches the web: numeric-only 6-digit entry, auto-submit when
 * the sixth digit lands, a generic invalid-code error that clears and
 * refocuses, an authenticator picker for multiple factors, and sign-out as
 * the cancel path. The surface is the premium auth vocabulary: ambient
 * sage glow, elevated shield badge, a TOTP-window countdown and quiet
 * secondary actions.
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
    val focusRequester = remember { FocusRequester() }
    val shakeAnim = remember { Animatable(0f) }
    val density = LocalDensity.current
    var secondsLeft by remember { mutableIntStateOf(30) }

    LaunchedEffect(Unit) {
        delay(120)
        runCatching { focusRequester.requestFocus() }
    }
    LaunchedEffect(Unit) {
        while (true) {
            secondsLeft = (30 - (nowEpochSec() % 30)).toInt().coerceIn(1, 30)
            delay(250)
        }
    }
    LaunchedEffect(errorTick) {
        if (errorTick > 0) {
            code = ""
            runCatching { focusRequester.requestFocus() }
            if (!reduced) {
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

    fun onCodeChange(value: String) {
        if (verifying) return
        val cleaned = value.filter { it.isDigit() }.take(6)
        code = cleaned
        if (cleaned.length == 6) onVerify(cleaned)
    }

    val windowProgress by animateFloatAsState(
        targetValue = secondsLeft / 30f,
        animationSpec = tween(240, easing = VarE),
        label = "totp-window"
    )

    var focused by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(68.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 2.5.dp.toPx()
                val inset = stroke / 2f
                drawArc(
                    color = Color(0xFF2A2C2A),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(stroke),
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - stroke, size.height - stroke)
                )
                drawArc(
                    color = if (secondsLeft < 6) AuthColor.Coral else AuthColor.Sage,
                    startAngle = -90f,
                    sweepAngle = 360f * windowProgress,
                    useCenter = false,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - stroke, size.height - stroke)
                )
            }
            V6Icon(ShieldCheckIcon, if (secondsLeft < 6) AuthColor.Coral else AuthColor.Sage, 30.dp)
        }
        Spacer(Modifier.height(20.dp))
        Text(
            "Two-factor\nauthentication",
            style = authText(font, 34, bold = true).copy(lineHeight = 39.sp),
            color = AuthColor.Ink,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Enter the 6-digit code from your authenticator app.",
            style = authText(font, 15),
            color = AuthColor.Mute,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(28.dp))
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = shakeAnim.value * density.density }
        ) {
            val cell = (maxWidth - 10.dp) / 6
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(AuthColor.Surface)
                    .border(
                        1.dp,
                        when {
                            error != null -> AuthColor.Coral
                            focused -> AuthColor.Sage.copy(alpha = 0.7f)
                            else -> Color(0xFF343634)
                        },
                        RoundedCornerShape(26.dp)
                    )
            ) {
                if (focused && error == null) {
                    Box(
                        Modifier
                            .offset(x = 5.dp + cell * code.length.coerceAtMost(5))
                            .padding(top = 5.dp, bottom = 5.dp)
                            .width(cell)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(21.dp))
                            .background(AuthColor.Sage.copy(alpha = 0.11f))
                            .border(1.5.dp, AuthColor.Sage, RoundedCornerShape(21.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (code.length < 6) {
                            val blink = rememberInfiniteTransition(label = "otp-caret")
                            val caret by blink.animateFloat(
                                initialValue = 1f,
                                targetValue = 0f,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(560, easing = VarE),
                                    repeatMode = RepeatMode.Reverse
                                ),
                                label = "otp-caret-alpha"
                            )
                            Box(
                                Modifier
                                    .width(2.dp)
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(AuthColor.Sage.copy(alpha = caret))
                            )
                        }
                    }
                }
                Canvas(Modifier.fillMaxSize()) {
                    val top = 20.dp.toPx()
                    val bottom = size.height - 20.dp.toPx()
                    for (i in 1..5) {
                        val x = size.width * i / 6f
                        drawLine(
                            color = Color(0xFF3A3D3A),
                            start = Offset(x, top),
                            end = Offset(x, bottom),
                            strokeWidth = 1.dp.toPx()
                        )
                    }
                }
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    repeat(6) { index ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            Text(
                                code.getOrNull(index)?.toString().orEmpty(),
                                style = authText(font, 30, bold = true).copy(lineHeight = 32.sp),
                                color = if (error != null) AuthColor.Coral else AuthColor.Ink
                            )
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
                    keyboardActions = KeyboardActions(onDone = {
                        if (code.length == 6 && !verifying) onVerify(code)
                    }),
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
        Row(
            Modifier.fillMaxWidth().heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (error != null) {
                Box(Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(AuthColor.Coral))
                Spacer(Modifier.width(8.dp))
                Text(
                    error,
                    style = authText(font, 13),
                    color = AuthColor.Coral,
                    modifier = Modifier.weight(1f)
                )
            } else {
                Canvas(Modifier.size(18.dp)) {
                    val stroke = 2.2.dp.toPx()
                    val radius = size.minDimension / 2f - stroke / 2f
                    drawCircle(
                        color = Color(0xFF2C2E2C),
                        radius = radius,
                        style = Stroke(stroke)
                    )
                    drawArc(
                        color = if (secondsLeft < 6) AuthColor.Coral else AuthColor.Sage,
                        startAngle = -90f,
                        sweepAngle = 360f * windowProgress,
                        useCenter = false,
                        style = Stroke(stroke, cap = StrokeCap.Round),
                        topLeft = Offset(stroke / 2f, stroke / 2f),
                        size = Size(size.width - stroke, size.height - stroke)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    if (verifying) "Verifying…" else "New code in ${secondsLeft}s",
                    style = authText(font, 13),
                    color = AuthColor.Mute,
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                "Paste code",
                style = authText(font, 13, bold = true),
                color = AuthColor.Sage,
                modifier = Modifier
                    .clickable(enabled = !verifying) {
                        val compact = clipboardText().orEmpty()
                            .filter { it.isDigit() }
                            .take(6)
                        if (compact.isNotEmpty()) {
                            code = compact
                            if (compact.length == 6) onVerify(compact)
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            )
            if (verifying) {
                Spacer(Modifier.width(4.dp))
                SpokeSpinner(color = AuthColor.Sage, reduced = reduced, size = 15.dp)
            }
        }

        if (factors.size > 1) {
            Spacer(Modifier.height(20.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color.Black)
                    .padding(5.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                factors.forEach { factor ->
                    val selected = factor.id == selectedFactorId
                    Box(
                        Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(if (selected) AuthColor.Sage else Color.Transparent)
                            .clickable { onSelectFactor(factor.id) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            factor.name.ifBlank { "Authenticator" },
                            style = authText(font, 13, bold = selected),
                            color = if (selected) AuthColor.CtaInk else AuthColor.Mute,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(26.dp))
        VerifyButton(
            verifying = verifying,
            enabled = code.length == 6,
            reduced = reduced,
            font = font,
            onClick = { if (code.length == 6) onVerify(code) }
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Sign out instead",
            style = authText(font, 14),
            color = AuthColor.Mute,
            modifier = Modifier
                .clickable { onCancel() }
                .padding(vertical = 10.dp, horizontal = 12.dp)
        )
        Text(
            "Lost your authenticator? Sign out and use a recovery code, or contact support.",
            style = authText(font, 11),
            color = AuthColor.Mute.copy(alpha = 0.65f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 18.dp)
        )
    }
}

@Composable
private fun VerifyButton(
    verifying: Boolean,
    enabled: Boolean,
    reduced: Boolean,
    font: FontFamily,
    onClick: () -> Unit
) {
    val live = enabled || verifying
    val bg by animateColorAsState(
        targetValue = when {
            verifying -> AuthColor.Sage
            enabled -> AuthColor.Sage
            else -> AuthColor.Surface
        },
        animationSpec = tween(if (reduced) 1 else 280, easing = VarE),
        label = "totp-cta-bg"
    )
    val fg by animateColorAsState(
        targetValue = if (live) AuthColor.CtaInk else Color(0xFF666B67),
        animationSpec = tween(if (reduced) 1 else 280, easing = VarE),
        label = "totp-cta-fg"
    )
    Box(
        Modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(bg)
            .clickable(enabled = enabled && !verifying) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        if (verifying) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SpokeSpinner(color = AuthColor.CtaInk, reduced = reduced, size = 22.dp)
                Spacer(Modifier.width(10.dp))
                Text("Verifying…", style = authText(font, 15, bold = true), color = AuthColor.CtaInk)
            }
        } else {
            Text("Verify", style = authText(font, 15, bold = true), color = fg)
        }
    }
}
