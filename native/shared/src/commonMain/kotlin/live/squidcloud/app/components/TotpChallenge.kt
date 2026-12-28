package live.squidcloud.app.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import live.squidcloud.app.data.MfaFactor
import live.squidcloud.app.screens.AuthCta
import live.squidcloud.app.screens.AuthColor
import live.squidcloud.app.screens.VarE
import live.squidcloud.app.screens.authText

/**
 * Native TOTP challenge (web: components/MfaChallengeScreen.tsx).
 *
 * Same behaviour: numeric-only 6-digit entry, auto-submit the moment
 * the sixth digit lands, generic invalid-code error with the code
 * cleared and focus restored, authenticator picker when more than one
 * verified factor exists, and sign-out as the cancel path. Rendered in
 * the Auth mockup's visual language (sage accents, hairlines, Lato).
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
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }
    LaunchedEffect(errorTick) {
        if (errorTick > 0) {
            code = ""
            runCatching { focusRequester.requestFocus() }
            if (!reduced) {
                scope.launch {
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
    }

    fun onCodeChange(value: String) {
        val cleaned = value.filter { it.isDigit() }.take(6)
        code = cleaned
        if (cleaned.length == 6) onVerify(cleaned)
    }

    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(AuthColor.Sage.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            live.squidcloud.app.screens.StrokeShieldCheckIcon(
                modifier = Modifier.size(32.dp),
                color = AuthColor.Sage
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Two-Factor Authentication",
            style = authText(font, 28, bold = true),
            color = AuthColor.Ink
        )
        Text(
            "Enter the 6-digit code from your authenticator app",
            style = authText(font, 15),
            color = AuthColor.Mute,
            modifier = Modifier.padding(top = 4.dp)
        )

        Spacer(Modifier.height(24.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = shakeAnim.value * density.density }
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                repeat(6) { index ->
                    val active = index == code.length
                    Box(
                        Modifier
                            .weight(1f)
                            .height(58.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) AuthColor.Sage.copy(alpha = 0.08f) else Color.Transparent)
                            .border(
                                1.dp,
                                when {
                                    error != null -> AuthColor.Coral
                                    active -> AuthColor.Sage
                                    else -> AuthColor.LineBtn.copy(alpha = 0.55f)
                                },
                                RoundedCornerShape(12.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (index < code.length) {
                            Text(
                                code[index].toString(),
                                style = authText(font, 24, bold = true),
                                color = AuthColor.Ink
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
                keyboardActions = KeyboardActions(onDone = { if (code.length == 6) onVerify(code) }),
                singleLine = true,
                enabled = !verifying,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .focusRequester(focusRequester)
            )
        }

        if (error != null) {
            Text(
                error,
                style = authText(font, 12),
                color = AuthColor.Coral,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
            )
        }

        if (factors.size > 1) {
            Spacer(Modifier.height(18.dp))
            Column(Modifier.fillMaxWidth()) {
                Text("AUTHENTICATOR", style = authText(font, 12), color = AuthColor.Mute)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    factors.forEachIndexed { i, factor ->
                        if (i > 0) Spacer(Modifier.width(8.dp))
                        val selected = factor.id == selectedFactorId
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(if (selected) AuthColor.Sage else Color.Transparent)
                                .border(1.dp, if (selected) AuthColor.Sage else AuthColor.LineBtn, RoundedCornerShape(99.dp))
                                .clickable { onSelectFactor(factor.id) }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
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

        Spacer(Modifier.height(22.dp))
        AuthCta(
            text = if (verifying) "Verifying…" else "Verify",
            loading = verifying,
            height = 58.dp,
            font = font,
            reduced = reduced,
            modifier = Modifier.fillMaxWidth(),
            disabled = code.length != 6 || selectedFactorId == null,
            onClick = { if (code.length == 6) onVerify(code) }
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Sign out instead",
            style = authText(font, 14),
            color = AuthColor.Mute,
            modifier = Modifier
                .clickable { onCancel() }
                .padding(vertical = 10.dp, horizontal = 8.dp)
        )
    }
}

