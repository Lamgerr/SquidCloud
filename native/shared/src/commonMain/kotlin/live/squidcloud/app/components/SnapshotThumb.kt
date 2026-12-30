package live.squidcloud.app.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import live.squidcloud.app.components.icons.PebbleFileIcon
import live.squidcloud.app.data.FileItem
import live.squidcloud.app.data.FileSnapshotStore
import live.squidcloud.app.data.PlatformImage

/**
 * A file glyph that becomes the vault-sealed still frame once one exists.
 * The fallback is the Pebble type icon, so unknown formats stay legible.
 */
@Composable
fun SnapshotThumb(file: FileItem, size: Dp, radius: Dp = size / 4) {
    val bytes = FileSnapshotStore.bytesFor(file.id)
    if (bytes != null) {
        Box(
            Modifier
                .size(size)
                .clip(RoundedCornerShape(radius))
                .background(Color(0xFF20231F)),
            contentAlignment = Alignment.Center
        ) {
            PlatformImage(
                bytes = bytes,
                modifier = Modifier.size(size).clip(RoundedCornerShape(radius)),
                contentScale = ContentScale.Crop
            )
        }
    } else {
        PebbleFileIcon(file.name, size)
    }
}
