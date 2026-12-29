package live.squidcloud.app.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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

    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(58.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(AuthColor.Sage.copy(alpha = 0.10f))
                .border(1.dp, AuthColor.Sage.copy(alpha = 0.35f), RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center
        ) {
            V6Icon(ShieldCheckIcon, AuthColor.Sage, 26.dp)
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "Two-factor authentication",
            style = authText(font, 28, bold = true).copy(lineHeight = 32.sp),
            color = AuthColor.Ink,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Enter the 6-digit code from your authenticator app.",
            style = authText(font, 14),
            color = AuthColor.Mute,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp)
        )

        Spacer(Modifier.height(26.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = shakeAnim.value * density.density }
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                repeat(6) { index ->
                    val filled = index < code.length
                    val active = index == code.length && !verifying && code.length < 6
                    Box(
                        Modifier
                            .weight(1f)
                            .height(58.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(
                                when {
                                    error != null -> AuthColor.Coral.copy(alpha = 0.08f)
                                    active -> AuthColor.Sage.copy(alpha = 0.08f)
                                    else -> Color.White.copy(alpha = 0.025f)
                                }
                            )
                            .border(
                                1.dp,
                                when {
                                    error != null -> AuthColor.Coral
                                    filled || active -> AuthColor.Sage.copy(alpha = 0.7f)
                                    else -> AuthColor.LineBtn.copy(alpha = 0.7f)
                                },
                                RoundedCornerShape(15.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            filled -> Text(
                                code[index].toString(),
                                style = authText(font, 24, bold = true).copy(lineHeight = 24.sp),
                                color = AuthColor.Ink
                            )
                            active -> Box(
                                Modifier
                                    .width(2.dp)
                                    .height(24.dp)
                                    .background(AuthColor.Sage)
                            )
                        }
                    }
                }
            }
            BasicTextField(
                value = code,
                onValueChange = { onCodeChange(it) },
                textStyle = authText(font, 24).copy(color = Color.Transparent),
                cursorBrush = SolidColor(Color.Transparent),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.NumberPassword,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { if (code.length == 6 && !verifying) onVerify(code) }),
                singleLine = true,
                enabled = !verifying,
                modifier = Modifier
                    .matchParentSize()
                    .focusRequester(focusRequester)
            )
        }

        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Code refreshes in ${secondsLeft}s",
                style = authText(font, 12),
                color = AuthColor.Mute,
                modifier = Modifier.weight(1f)
            )
            Text(
                "Paste",
                style = authText(font, 12, bold = true),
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
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
            if (verifying) {
                Spacer(Modifier.width(4.dp))
                SpokeSpinner(color = AuthColor.Sage, reduced = reduced, size = 16.dp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(Color.White.copy(alpha = 0.07f))
        ) {
            Box(
                Modifier
                    .fillMaxWidth(windowProgress)
                    .height(3.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(AuthColor.Sage.copy(alpha = 0.85f))
            )
        }

        if (error != null) {
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AuthColor.Coral.copy(alpha = 0.10f))
                    .border(1.dp, AuthColor.Coral.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    error,
                    style = authText(font, 12),
                    color = AuthColor.Coral
                )
            }
        }

        if (factors.size > 1) {
            Spacer(Modifier.height(20.dp))
            Column(Modifier.fillMaxWidth()) {
                Text(
                    "AUTHENTICATOR",
                    style = authText(font, 11, bold = true).copy(letterSpacing = 1.6.sp),
                    color = AuthColor.Mute
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    factors.forEachIndexed { i, factor ->
                        if (i > 0) Spacer(Modifier.width(8.dp))
                        val selected = factor.id == selectedFactorId
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(if (selected) AuthColor.Sage else Color.Transparent)
                                .border(
                                    1.dp,
                                    if (selected) AuthColor.Sage else AuthColor.LineBtn,
                                    RoundedCornerShape(99.dp)
                                )
                                .clickable { onSelectFactor(factor.id) }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                factor.name.ifBlank { "Authenticator App" },
                                style = authText(font, 13, bold = selected),
                                color = if (selected) AuthColor.CtaInk else AuthColor.Mute
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        VerifyButton(
            verifying = verifying,
            enabled = code.length == 6,
            reduced = reduced,
            font = font,
            onClick = { if (code.length == 6) onVerify(code) }
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Use another account",
            style = authText(font, 14),
            color = AuthColor.Mute,
            modifier = Modifier
                .clickable { onCancel() }
                .padding(vertical = 10.dp, horizontal = 10.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            "Lost your authenticator? Sign out and use a recovery code, or contact support.",
            style = authText(font, 11),
            color = AuthColor.Mute.copy(alpha = 0.7f),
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
    val alpha by animateFloatAsState(
        targetValue = if (enabled || verifying) 1f else 0.4f,
        animationSpec = tween(if (reduced) 1 else 300, easing = VarE),
        label = "totp-cta-alpha"
    )
    Box(
        Modifier
            .fillMaxWidth()
            .height(58.dp)
            .graphicsLayer { this.alpha = alpha }
            .clip(RoundedCornerShape(99.dp))
            .background(AuthColor.Sage)
            .clickable(enabled = enabled && !verifying) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        if (verifying) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SpokeSpinner(color = Color.Black, reduced = reduced, size = 22.dp)
                Spacer(Modifier.width(10.dp))
                Text("Verifying…", style = authText(font, 15, bold = true), color = AuthColor.CtaInk)
            }
        } else {
            Text("Verify code", style = authText(font, 15, bold = true), color = AuthColor.CtaInk)
        }
    }
}
