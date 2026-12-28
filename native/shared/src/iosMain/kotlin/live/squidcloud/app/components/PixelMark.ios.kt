package live.squidcloud.app.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp

/** iOS: same five-square geometry drawn (brand PNGs arrive with the asset catalog). */
@Composable
actual fun PixelMark(size: Dp, color: Color) {
    Canvas(Modifier.size(size)) {
        val cell = this.size.minDimension / 4f
        val cells = listOf(1f to 0f, 0f to 1f, 1f to 1f, 2f to 1f, 1f to 2f)
        cells.forEach { (x, y) ->
            drawRect(
                color = color,
                topLeft = Offset(x * cell, y * cell),
                size = Size(cell, cell)
            )
        }
    }
}
