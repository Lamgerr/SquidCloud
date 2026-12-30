package live.squidcloud.app.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.ChevronRightIcon
import live.squidcloud.app.data.nowEpochMs

/**
 * Launches only while the composition that created [this] scope is still
 * alive. A sheet animation or network call that outlives its screen used to
 * throw `IllegalStateException("The coroutine scope left the composition")`
 * on the next `scope.launch`; this drops the work instead of crashing.
 */
internal fun CoroutineScope.launchIfActive(block: suspend CoroutineScope.() -> Unit) {
    val active = runCatching { coroutineContext[Job]?.isActive != false }.getOrDefault(false)
    if (!active) return
    try {
        launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // A screen action must not take the whole app down when its
                // network call or animation fails after the UI has moved on.
                println("SquidCloud coroutine: ${e.message ?: e::class.simpleName}")
            }
        }
    } catch (_: IllegalStateException) {
        // Scope was disposed between the check and the launch.
    }
}

/** Like [runCatching], but never swallows coroutine cancellation. */
internal suspend fun <T> runSuspendCatching(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    Result.failure(e)
}

/**
 * Shared settings-v6 surface vocabulary (mobile references/sqc-settings-v6.html)
 * reused by the Dashboard and Developer API mockups: colors, notch cards,
 * pill rows, bottom sheets and the white pill toast.
 */
internal object V6Color {
    val Bg = Color(0xFF101110)
    val Row = Color(0xFF1A1B1A)
    val Sage = AuthColor.Sage
    val Coral = AuthColor.Coral
    val Mute = AuthColor.Mute
    val Ink = AuthColor.Ink
    val LineBtn = Color(0xFF454845)
    val Sheet = Color(0xFF171817)
    val CardBlack = Color(0xFF000000)
    val SageDarkText = Color(0xFF33463A)
    val CtaInk = AuthColor.CtaInk
    val CodeText = Color(0xFFD8D8D2)
}

/** White pill toast state (web: mockup #toast). */
internal class V6ToastState {
    var message by mutableStateOf<String?>(null)
    var tick by mutableIntStateOf(0)
    fun show(message: String) {
        this.message = message
        tick++
    }
}

@Composable
internal fun V6ToastHost(state: V6ToastState, reduced: Boolean, font: FontFamily) {
    val message = state.message
    val progress = remember { Animatable(0f) }
    var toastHeightDp by remember { mutableStateOf(52.dp) }
    val density = LocalDensity.current
    LaunchedEffect(state.tick) {
        if (message == null) return@LaunchedEffect
        if (reduced) {
            progress.snapTo(1f)
            delay(2200)
            progress.snapTo(0f)
        } else {
            progress.animateTo(1f, tween(600, easing = VarE))
            delay(2200)
            progress.animateTo(0f, tween(600, easing = VarE))
        }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, start = 16.dp, end = 16.dp)
            .graphicsLayer {
                val p = progress.value
                alpha = p
                translationY = -1.8f * with(density) { toastHeightDp.toPx() } * (1f - p)
            }
            .onGloballyPositioned { with(density) { toastHeightDp = it.size.height.toDp() } },
        contentAlignment = Alignment.TopCenter
    ) {
        if (message != null) {
            Box(
                Modifier
                    .widthIn(max = 400.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(V6Color.Ink)
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Text(
                    message,
                    style = authText(font, 15, bold = true),
                    color = Color.Black,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

internal data class V6SheetSpec(
    val title: String,
    val okText: String = "Save",
    val danger: Boolean = false,
    val cancelText: String = "Cancel",
    val showOk: Boolean = true,
    val check: () -> String? = { null },
    val apply: suspend () -> Unit = {},
    val content: @Composable () -> Unit
)

/** Bottom-sheet controller mirroring AccountSettings' open/close/apply flow. */
internal class V6SheetController(
    private val scope: CoroutineScope,
    private val toast: V6ToastState,
    private val reduced: Boolean
) {
    var spec by mutableStateOf<V6SheetSpec?>(null)
        private set
    var visible by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var id by mutableIntStateOf(0)
        private set
    val anim = Animatable(0f)
    val scrim = Animatable(0f)

    fun open(spec: V6SheetSpec) {
        this.spec = spec
        visible = true
        id++
        scope.launchIfActive {
            launch { anim.animateTo(1f, tween(if (reduced) 1 else 650, easing = VarE)) }
            launch { scrim.animateTo(1f, tween(if (reduced) 1 else 450, easing = CssEase)) }
        }
    }

    fun close() {
        val openedId = id
        scope.launchIfActive {
            launch { anim.animateTo(0f, tween(if (reduced) 1 else 650, easing = VarE)) }
            launch { scrim.animateTo(0f, tween(if (reduced) 1 else 450, easing = CssEase)) }
            delay(if (reduced) 1 else 700)
            if (id == openedId) visible = false
        }
    }

    fun ok() {
        val spec = spec ?: return
        if (busy) return
        val err = spec.check()
        if (err != null) {
            toast.show(err)
            return
        }
        val openedId = id
        busy = true
        scope.launchIfActive {
            val startedAt = nowEpochMs()
            val result: Result<Unit> = try {
                Result.success(spec.apply())
            } catch (e: CancellationException) {
                busy = false
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            val elapsed = nowEpochMs() - startedAt
            if (elapsed < 800) delay(800 - elapsed)
            busy = false
            result.onSuccess {
                if (id == openedId) close()
            }.onFailure {
                toast.show(it.message ?: "Something went wrong. Please try again.")
            }
        }
    }
}

@Composable
internal fun V6SheetHost(controller: V6SheetController, maxHeight: Dp, font: FontFamily, reduced: Boolean) {
    if (!controller.visible) return
    val spec = controller.spec ?: return
    var sheetHeightPx by remember { mutableStateOf(0f) }
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.733f * controller.scrim.value))
                .clickable { controller.close() }
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .heightIn(max = maxHeight)
                .graphicsLayer {
                    alpha = if (sheetHeightPx <= 0f) 0f else 1f
                    translationY = (1f - controller.anim.value) * sheetHeightPx
                }
                .clip(RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp))
                .background(V6Color.Sheet)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 14.dp)
                .imePadding()
                .onGloballyPositioned { sheetHeightPx = it.size.height.toFloat() }
        ) {
            Column {
                Box(Modifier.fillMaxWidth().padding(bottom = 20.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .width(40.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(Color(0xFF444444))
                    )
                }
                Text(
                    spec.title,
                    style = authText(font, 22, bold = true),
                    color = V6Color.Ink,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
                key(controller.id) { spec.content() }
                if (spec.showOk) {
                    V6SheetCta(
                        text = spec.okText,
                        danger = spec.danger,
                        loading = controller.busy,
                        font = font,
                        onClick = { controller.ok() }
                    )
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clickable { controller.close() }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        spec.cancelText,
                        style = authText(font, 15, bold = true),
                        color = V6Color.Mute,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                }
            }
        }
    }
}

private fun v6NotchShape(): Shape = object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val u = density.density
        val w = size.width
        val h = size.height
        fun dp(v: Float) = v * u
        val path = Path().apply {
            moveTo(0f, dp(28f))
            quadraticBezierTo(0f, 0f, dp(28f), 0f)
            lineTo(w - dp(76f), 0f)
            cubicTo(w - dp(62f), 0f, w - dp(58f), dp(8f), w - dp(58f), dp(22f))
            lineTo(w - dp(58f), dp(30f))
            cubicTo(w - dp(58f), dp(46f), w - dp(46f), dp(58f), w - dp(30f), dp(58f))
            lineTo(w - dp(22f), dp(58f))
            cubicTo(w - dp(8f), dp(58f), w, dp(66f), w, dp(80f))
            lineTo(w, h - dp(28f))
            quadraticBezierTo(w, h, w - dp(28f), h)
            lineTo(dp(28f), h)
            quadraticBezierTo(0f, h, 0f, h - dp(28f))
            close()
        }
        return Outline.Generic(path)
    }
}

@Composable
internal fun V6Icon(icon: ImageVector, tint: Color, size: Dp) {
    Image(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier.size(size),
        colorFilter = ColorFilter.tint(tint)
    )
}

@Composable
internal fun V6NotchCard(
    sage: Boolean,
    label: String,
    value: String,
    sub: String,
    pinIcon: ImageVector,
    font: FontFamily,
    reduced: Boolean,
    modifier: Modifier = Modifier,
    onFace: () -> Unit = {},
    onPin: () -> Unit = {}
) {
    val shape = remember { v6NotchShape() }
    Box(modifier.height(148.dp)) {
        PressBox(
            onClick = onFace, reduced = reduced,
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(if (sage) V6Color.Sage else V6Color.CardBlack)
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(start = 18.dp, end = 18.dp, top = 58.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.Bottom
            ) {
                Text(
                    label,
                    style = authText(font, 13),
                    color = if (sage) V6Color.SageDarkText else V6Color.Mute
                )
                Text(
                    value,
                    style = authText(font, 23, bold = true),
                    color = if (sage) V6Color.CtaInk else V6Color.Ink,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
                Text(
                    sub,
                    style = authText(font, 13),
                    color = if (sage) V6Color.SageDarkText else V6Color.Mute
                )
            }
        }
        PressBox(
            onClick = onPin, reduced = reduced,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(50.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(V6Color.Ink)
                .semantics { contentDescription = label }
        ) {
            V6Icon(pinIcon, Color.Black, 22.dp)
        }
    }
}

@Composable
internal fun V6RoundButton(
    onClick: () -> Unit,
    reduced: Boolean,
    description: String,
    size: Dp = 50.dp,
    filled: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    PressBox(
        onClick = onClick, reduced = reduced,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(percent = 50))
            .border(1.dp, V6Color.LineBtn, RoundedCornerShape(percent = 50))
            .background(if (filled) V6Color.Bg.copy(alpha = 0.8f) else Color.Transparent)
            .semantics { contentDescription = description }
    ) { content() }
}

/** Pill row with a circular icon badge, title/sub and trailing slot. */
@Composable
internal fun V6Row(
    icon: ImageVector,
    title: String,
    sub: String,
    font: FontFamily,
    reduced: Boolean,
    modifier: Modifier = Modifier,
    badgeColor: Color = V6Color.Ink,
    iconTint: Color = Color.Black,
    enabled: Boolean = true,
    trailing: @Composable () -> Unit = { V6Icon(ChevronRightIcon, V6Color.Mute, 18.dp) },
    onClick: () -> Unit
) {
    PressBox(
        onClick = onClick, reduced = reduced, enabled = enabled,
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(99.dp))
                .background(V6Color.Row)
                .padding(start = 10.dp, end = 18.dp, top = 10.dp, bottom = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(badgeColor),
                    contentAlignment = Alignment.Center
                ) {
                    V6Icon(icon, iconTint, 22.dp)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = authText(font, 16, bold = true), color = V6Color.Ink)
                    if (sub.isNotBlank()) Text(sub, style = authText(font, 13), color = V6Color.Mute)
                }
                trailing()
            }
        }
    }
}

@Composable
internal fun V6Field(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    font: FontFamily,
    password: Boolean = false,
    onSubmit: () -> Unit = {}
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(V6Color.Row)
            .border(1.dp, if (focused) V6Color.Sage else Color.Transparent, RoundedCornerShape(24.dp))
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Text(label, style = authText(font, 13), color = V6Color.Mute)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = authText(font, 17).copy(color = V6Color.Ink),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (password) KeyboardType.Password else KeyboardType.Text,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            cursorBrush = SolidColor(V6Color.Ink),
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .onFocusChanged { focused = it.isFocused }
        )
    }
}

@Composable
internal fun V6SheetCta(
    text: String,
    danger: Boolean,
    loading: Boolean,
    font: FontFamily,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = tween(350, easing = VarE),
        label = "v6-sheet-cta-scale"
    )
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .height(58.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(99.dp))
            .background(if (danger) V6Color.Coral else V6Color.Sage)
            .clickable(interactionSource = interaction, indication = null, enabled = !loading) {
                live.squidcloud.app.data.SquidHaptics.tap()
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        if (loading) {
            SpokeSpinner(color = Color.Black, reduced = false, size = 26.dp)
        } else {
            Text(text, style = authText(font, 15, bold = true), color = V6Color.CtaInk)
        }
    }
}

@Composable
internal fun V6CodeBlock(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color.Black)
            .padding(horizontal = 18.dp, vertical = 16.dp)
    ) {
        Text(
            text,
            style = androidx.compose.ui.text.TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 12.5.sp,
                lineHeight = 19.sp,
                color = V6Color.CodeText
            )
        )
    }
}

/** Section label used above lists ("Manage", "Endpoints"). */
@Composable
internal fun V6SectionLabel(text: String, font: FontFamily, modifier: Modifier = Modifier) {
    Text(
        text,
        style = authText(font, 14),
        color = V6Color.Mute,
        modifier = modifier.padding(start = 6.dp, end = 6.dp, top = 26.dp, bottom = 2.dp)
    )
}

@Composable
internal fun V6TopSpace(height: Dp = 18.dp) {
    Spacer(Modifier.height(height))
}

internal fun formatCount(value: Int): String {
    val raw = value.toString()
    val sb = StringBuilder()
    raw.reversed().forEachIndexed { i, c ->
        if (i > 0 && i % 3 == 0) sb.append(',')
        sb.append(c)
    }
    return sb.reverse().toString()
}

@Composable
internal fun V6PrimaryCta(
    text: String,
    font: FontFamily,
    reduced: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    PressBox(
        onClick = onClick, reduced = reduced,
        modifier = modifier.fillMaxWidth().padding(top = 12.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(58.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(V6Color.Sage),
            contentAlignment = Alignment.Center
        ) {
            Text(text, style = authText(font, 15, bold = true), color = V6Color.CtaInk)
        }
    }
}
