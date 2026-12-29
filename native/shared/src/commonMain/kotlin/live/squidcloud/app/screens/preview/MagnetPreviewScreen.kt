package live.squidcloud.app.screens.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.XIcon
import live.squidcloud.app.data.TorrentSource
import live.squidcloud.app.screens.V6Icon
import live.squidcloud.app.screens.authText

/** Full-screen magnet preview launched by an Android VIEW intent. */
@Composable
fun MagnetPreviewScreen(
    magnet: String,
    font: FontFamily,
    reduced: Boolean,
    onClose: () -> Unit
) {
    Box(Modifier.fillMaxSize().background(Color(0xFF070807))) {
        TorrentStage(
            source = TorrentSource.Magnet(magnet),
            file = null,
            font = font,
            reduced = reduced
        )
        Row(
            Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.58f))
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(percent = 50))
                    .background(Color.White.copy(alpha = 0.12f))
                    .clickable(onClick = onClose)
                    .padding(8.dp)
            ) {
                V6Icon(XIcon, Color.White, 18.dp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Magnet stream",
                    style = authText(font, 14, bold = true),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    magnet.substringAfter("dn=").substringBefore('&').ifBlank { "Torrent link" },
                    style = authText(font, 11),
                    color = Color.White.copy(alpha = 0.62f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
