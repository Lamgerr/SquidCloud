package live.squidcloud.app.components

import androidx.compose.ui.unit.sp

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import live.squidcloud.app.theme.LocalSquidPalette
import live.squidcloud.app.theme.SquidColor
import live.squidcloud.app.theme.SquidMotion
import live.squidcloud.app.theme.SquidRadius
import live.squidcloud.app.theme.SquidType


/** Foundation-only Text: merges [color] into the style the way the screens expect. */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: androidx.compose.ui.text.TextStyle = androidx.compose.ui.text.TextStyle.Default,
    textAlign: androidx.compose.ui.text.style.TextAlign = androidx.compose.ui.text.style.TextAlign.Start,
    maxLines: Int = Int.MAX_VALUE,
    overflow: androidx.compose.ui.text.style.TextOverflow = androidx.compose.ui.text.style.TextOverflow.Clip,
    softWrap: Boolean = true
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = (if (color == Color.Unspecified) style else style.copy(color = color)).copy(textAlign = textAlign),
        maxLines = maxLines,
        overflow = overflow,
        softWrap = softWrap
    )
}

/**
 * The pixel cross: five 10x10 squares in a 40x40 box, white on transparent
 * (public/brand/mark.svg). Drawn, not rasterised, so it stays crisp at
 * navbar (26dp), splash, and empty-state sizes alike.
 */
@Composable
fun PixelMark(size: androidx.compose.ui.unit.Dp = 26.dp, color: Color = Color.White) {
    Canvas(modifier = Modifier.size(size)) {
        val cell = this.size.minDimension / 4f
        val cells = listOf(
            1f to 0f, 0f to 1f, 1f to 1f, 2f to 1f, 1f to 2f
        )
        cells.forEach { (x, y) ->
            drawRect(
                color = color,
                topLeft = Offset(x * cell, y * cell),
                size = Size(cell, cell)
            )
        }
    }
}

@Composable
fun MonoLabel(
    text: String,
    color: Color = LocalSquidPalette.current.faint,
    modifier: Modifier = Modifier
) {
    Text(
        text = text.uppercase(),
        style = SquidType.Eyebrow,
        color = color,
        modifier = modifier
    )
}

/** Primary white button (web `.ax-btn`) / ghost hairline button (`.ax-btn-ghost`). */
@Composable
fun SquidButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    ghost: Boolean = false,
    danger: Boolean = false,
    loading: Boolean = false
) {
    val palette = LocalSquidPalette.current
    val bg = when {
        danger -> Color.Transparent
        ghost -> Color.Transparent
        else -> SquidColor.Ink
    }
    val fg = when {
        danger -> SquidColor.Danger
        ghost -> palette.ink
        else -> Color.Black
    }
    val borderColor = when {
        danger -> SquidColor.Danger.copy(alpha = 0.45f)
        ghost -> palette.line
        else -> Color.Transparent
    }
    Box(
        modifier = modifier
            .height(50.dp)
            .clip(RoundedCornerShape(SquidRadius.Square))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(SquidRadius.Square))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled && !loading
            ) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (loading) "…" else text,
            style = SquidType.Button,
            color = fg.copy(alpha = if (enabled) 1f else 0.45f)
        )
    }
}

/**
 * Labeled hairline field (web `.ax-field` / `.ax-input`): eyebrow label above
 * a 50dp box, one hairline border, focus brightens it. No filled card chrome.
 */
@Composable
fun SquidField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    password: Boolean = false,
    mono: Boolean = false,
    hint: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    trailing: @Composable (() -> Unit)? = null
) {
    val palette = LocalSquidPalette.current
    Column(modifier = modifier) {
        MonoLabel(label, color = SquidColor.Mute.copy(alpha = 0.9f))
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .background(Color.White.copy(alpha = 0.02f))
                .border(1.dp, palette.line)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = if (mono) SquidType.MonoData else SquidType.BodySmall,
                            color = SquidColor.DimInk
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        textStyle = (if (mono) SquidType.MonoData else SquidType.BodySmall).copy(color = palette.ink),
                        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                        keyboardOptions = keyboardOptions,
                        cursorBrush = SolidColor(palette.ink),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (trailing != null) {
                    Spacer(Modifier.width(8.dp))
                    trailing()
                }
            }
        }
        if (hint != null) {
            Spacer(Modifier.height(6.dp))
            Text(hint, style = SquidType.BodySmall.copy(fontSize = (11.5).sp), color = palette.faint)
        }
    }
}

/**
 * Hairline segmented control (web `.ax-tabs`): two hairline cells, the active
 * one filled white with the thumb sliding under spring physics.
 */
@Composable
fun HairlineSegments(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalSquidPalette.current
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .border(1.dp, palette.line)
    ) {
        val cellWidth = maxWidth / options.size
        val thumbX by animateFloatAsState(
            targetValue = cellWidth.value * selectedIndex,
            animationSpec = SquidMotion.thumb(),
            label = "segment-thumb"
        )
        Box(
            modifier = Modifier
                .offset(x = thumbX.dp)
                .width(cellWidth)
                .fillMaxHeight()
                .background(palette.ink)
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { onSelect(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = SquidType.BodySmall,
                        color = if (selected) Color(0xFF0A0A0A) else SquidColor.Mute
                    )
                }
            }
        }
    }
}

/** A `.sq-row` equivalent: hairline-separated title/meta row with optional trailing slot. */
@Composable
fun HairlineRow(
    title: String,
    meta: String? = null,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    titleColor: Color = SquidColor.Bone,
    trailing: @Composable (() -> Unit)? = null
) {
    val palette = LocalSquidPalette.current
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = SquidType.BodySmall, color = titleColor)
                if (!meta.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(meta, style = SquidType.MonoData, color = palette.faint)
                }
            }
            if (trailing != null) trailing()
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(1.dp)
                .background(palette.lineSoft)
        )
    }
}


/**
 * The onboarding "specimen frame": hairline box with corner ticks
 * (VaultSpecimen in src/pages/OnboardingSetup.tsx). Marks the live preview
 * surfaces that will carry each screen's signature visual once the final
 * UI/UX pass lands.
 */
@Composable
fun SpecimenFrame(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val palette = LocalSquidPalette.current
    Box(
        modifier = modifier
            .border(1.dp, palette.line)
            .background(Color.White.copy(alpha = 0.02f))
            .padding(16.dp)
    ) {
        content()
    }
}

/** Page head used by every tab (the native TabHeader): title, caption, one action. */
@Composable
fun ScreenHead(
    title: String,
    caption: String? = null,
    count: String? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalSquidPalette.current
    Column(modifier) {
        MonoLabel("SquidCloud", color = SquidColor.Brand)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(title, style = SquidType.ScreenTitle, color = palette.ink)
            if (count != null) {
                Spacer(Modifier.width(10.dp))
                Text(count, style = SquidType.MonoData, color = palette.faint)
            }
        }
        if (!caption.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(caption, style = SquidType.BodySmall, color = SquidColor.Mute)
        }
    }
}

@Composable
fun SquidChip(text: String, active: Boolean = false) {
    val palette = LocalSquidPalette.current
    Box(
        modifier = Modifier
            .border(1.dp, if (active) palette.ink else palette.line)
            .background(if (active) palette.ink else Color.Transparent)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = text,
            style = SquidType.MonoData,
            color = if (active) Color.Black else SquidColor.Mute
        )
    }
}
