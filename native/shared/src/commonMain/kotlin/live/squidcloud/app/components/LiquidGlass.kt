package live.squidcloud.app.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Liquid-glass surface used by every viewer chrome.
 *
 * Compose has no cross-platform backdrop-blur node, so the effect is built
 * from four real layers: a translucent body, two slowly drifting caustic
 * blobs, a moving specular streak and a bright rim. It stays transparent, so
 * the preview underneath keeps moving through it.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    tint: Color = Color(0xFFA6CBAC),
    base: Color = Color(0xFF0C0F0C),
    intensity: Float = 1f,
    reduced: Boolean = false,
    elevation: Dp = 16.dp,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val transition = rememberInfiniteTransition(label = "liquid-glass")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(if (reduced) 1 else 13_000, easing = LinearEasing)
        ),
        label = "glass-phase"
    )
    val counter by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(if (reduced) 1 else 19_000, easing = LinearEasing),
            RepeatMode.Reverse
        ),
        label = "glass-counter"
    )
    val shine by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(if (reduced) 1 else 6_400, easing = LinearEasing),
            RepeatMode.Reverse
        ),
        label = "glass-shine"
    )
    Box(
        modifier
            .shadow(if (reduced) 0.dp else elevation, shape, clip = false)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        base.copy(alpha = 0.56f),
                        base.copy(alpha = 0.34f),
                        base.copy(alpha = 0.62f)
                    )
                )
            )
            .border(
                0.8.dp,
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.44f * intensity),
                        Color.White.copy(alpha = 0.07f),
                        Color.White.copy(alpha = 0.20f * intensity)
                    )
                ),
                shape
            )
    ) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas
            val blob = Offset(w * (0.16f + 0.62f * phase), h * (0.10f + 0.55f * counter))
            val radius = w.coerceAtLeast(h) * 0.55f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(tint.copy(alpha = 0.26f * intensity), Color.Transparent),
                    center = blob,
                    radius = radius
                ),
                radius = radius,
                center = blob
            )
            val blob2 = Offset(w * (0.92f - 0.55f * counter), h * (0.92f - 0.48f * phase))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.16f * intensity), Color.Transparent),
                    center = blob2,
                    radius = radius * 0.8f
                ),
                radius = radius * 0.8f,
                center = blob2
            )
            rotate(degrees = -20f + phase * 40f, pivot = Offset(w / 2f, h / 2f)) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.10f * intensity * (0.35f + shine * 0.65f)),
                            Color.Transparent
                        )
                    ),
                    topLeft = Offset(-w, h * 0.12f),
                    size = Size(w * 3f, h * 0.22f)
                )
            }
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.16f * intensity), Color.Transparent),
                    startY = 0f,
                    endY = h * 0.48f
                ),
                size = Size(w, h * 0.48f)
            )
        }
        Box(Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun LiquidGlassIconButton(
    description: String,
    size: Dp,
    enabled: Boolean = true,
    intensity: Float = 0.9f,
    reduced: Boolean = false,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    LiquidGlassSurface(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .semantics { contentDescription = description }
            .clickable(enabled = enabled) { onClick() },
        shape = CircleShape,
        intensity = intensity,
        reduced = reduced,
        elevation = 8.dp
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(Modifier.graphicsLayer { alpha = if (enabled) 1f else 0.35f }) { content() }
        }
    }
}

