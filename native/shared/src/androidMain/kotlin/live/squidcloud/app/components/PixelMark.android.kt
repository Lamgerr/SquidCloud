package live.squidcloud.app.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp

/** Android: the bundled brand asset (public/brand/mark.png → drawable-nodpi). */
@Composable
actual fun PixelMark(size: Dp, color: Color) {
    val resId = if (color == Color.White) {
        live.squidcloud.shared.R.drawable.brand_mark
    } else {
        live.squidcloud.shared.R.drawable.brand_mark_dark
    }
    Image(
        painter = painterResource(resId),
        contentDescription = null,
        modifier = Modifier.size(size),
        contentScale = ContentScale.Fit
    )
}
