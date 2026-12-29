package live.squidcloud.app.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp

/** iOS ships after the Android alpha; the setup key stays available as text. */
@Composable
actual fun QrCodeImage(content: String, size: Dp, modifier: Modifier) {
    Canvas(modifier.size(size)) {
        drawRect(
            color = Color(0xFF2A2C2A),
            topLeft = Offset(1f, 1f),
            size = this.size - androidx.compose.ui.geometry.Size(2f, 2f),
            style = Stroke(2f)
        )
    }
}
