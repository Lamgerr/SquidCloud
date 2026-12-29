package live.squidcloud.app.screens.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.XIcon
import live.squidcloud.app.data.FileItem
import live.squidcloud.app.data.SharedFileInfo
import live.squidcloud.app.data.TorrentSource
import live.squidcloud.app.data.copyUriToCache
import live.squidcloud.app.data.formatBytes
import live.squidcloud.app.data.mimeTypeForName
import live.squidcloud.app.data.readUriBytes
import live.squidcloud.app.screens.SpokeSpinner
import live.squidcloud.app.screens.V6Icon
import live.squidcloud.app.screens.authText

/**
 * Opens a file handed over by another Android app with ACTION_VIEW. The
 * viewer uses the same stages as the cloud preview, so images, text/code,
 * Office documents, 3D models, audio, video and PDFs all open without a
 * browser detour.
 */
@Composable
fun ExternalPreviewScreen(
    info: SharedFileInfo,
    font: FontFamily,
    reduced: Boolean,
    onClose: () -> Unit
) {
    val file = remember(info.uri) {
        FileItem(
            id = "external:${info.uri}",
            name = info.name,
            type = mimeTypeForName(info.name),
            sizeBytes = info.sizeBytes
        )
    }
    val kind = previewKind(file)
    var bytes by remember(info.uri) { mutableStateOf<ByteArray?>(null) }
    var path by remember(info.uri) { mutableStateOf<String?>(null) }
    var loading by remember(info.uri) { mutableStateOf(true) }

    LaunchedEffect(info.uri, kind) {
        loading = true
        when (kind) {
            PreviewKind.Video, PreviewKind.Audio, PreviewKind.Pdf ->
                path = copyUriToCache(info.uri, info.name)
            PreviewKind.Archive, PreviewKind.Generic -> Unit
            else -> bytes = withContext(Dispatchers.Default) { readUriBytes(info.uri) }
        }
        loading = false
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF070807))) {
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                SpokeSpinner(color = Color.White.copy(alpha = 0.9f), reduced = reduced, size = 34.dp)
            }
            kind == PreviewKind.Video || kind == PreviewKind.Audio -> {
                val p = path
                if (p != null) VideoStage(file, p, audioOnly = kind == PreviewKind.Audio, font = font, reduced = reduced)
                else GenericStage(file, font, reduced)
            }
            kind == PreviewKind.Pdf -> {
                val p = path
                if (p != null) PdfStage(p, file, font, reduced) else GenericStage(file, font, reduced)
            }
            kind == PreviewKind.Torrent -> {
                val b = bytes
                if (b != null) TorrentStage(
                    source = TorrentSource.TorrentFile(info.name, b),
                    file = file,
                    font = font,
                    reduced = reduced
                ) else GenericStage(file, font, reduced)
            }
            kind == PreviewKind.Image -> {
                val b = bytes
                if (b != null) ZoomableImage(b, file, reduced, onZoomChanged = {})
                else GenericStage(file, font, reduced)
            }
            kind == PreviewKind.Text -> {
                val b = bytes
                if (b != null) TextStage(b, file, font, reduced) else GenericStage(file, font, reduced)
            }
            kind == PreviewKind.Office -> {
                val b = bytes
                if (b != null) OfficeStage(b, file, font, reduced) else GenericStage(file, font, reduced)
            }
            kind == PreviewKind.Model3D -> {
                val b = bytes
                if (b != null) ModelStage(b, file, font) else GenericStage(file, font, reduced)
            }
            else -> GenericStage(file, font, reduced)
        }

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
                    .clickable { onClose() }
                    .padding(8.dp)
            ) {
                V6Icon(XIcon, Color.White, 18.dp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(file.name, style = authText(font, 14, bold = true), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${previewLabel(kind)} · ${formatBytes(info.sizeBytes)} · external file",
                    style = authText(font, 11), color = Color.White.copy(alpha = 0.65f)
                )
            }
        }
    }
}
