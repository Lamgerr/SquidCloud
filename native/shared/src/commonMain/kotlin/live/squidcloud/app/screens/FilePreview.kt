package live.squidcloud.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.DownloadIcon
import live.squidcloud.app.components.icons.Share2Icon
import live.squidcloud.app.components.icons.XIcon
import live.squidcloud.app.components.icons.pebbleIconForName
import live.squidcloud.app.data.FileItem
import live.squidcloud.app.data.PlatformImage
import live.squidcloud.app.data.formatBytes

/**
 * On-device decrypted preview (web: FilePreviewModal). Images render from
 * the downloaded plaintext, text-like files render as monospace, everything
 * else explains that a download is required. Download and share stay one
 * tap away in the action row.
 */
@Composable
fun FilePreviewOverlay(
    file: FileItem,
    bytes: ByteArray?,
    loading: Boolean,
    error: String?,
    onClose: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    font: FontFamily,
    reduced: Boolean
) {
    val mime = file.type.lowercase()
    val isImage = mime.startsWith("image/") && !mime.contains("svg")
    val isText = mime.startsWith("text/") || mime.contains("json") || mime.contains("csv") ||
        mime.contains("xml") || file.name.substringAfterLast('.', "").lowercase() in
        setOf("txt", "md", "log", "json", "csv", "xml", "kt", "ts", "js", "html", "css")

    Column(
        Modifier
            .fillMaxSize()
            .background(V6Color.Bg)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            V6RoundButton(onClick = onClose, reduced = reduced, description = "Close preview", size = 44.dp) {
                V6Icon(XIcon, V6Color.Ink, 20.dp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    file.name,
                    style = authText(font, 15, bold = true),
                    color = V6Color.Ink
                )
                Text(
                    listOfNotNull(
                        file.sizeBytes.takeIf { it > 0 }?.let { formatBytes(it) },
                        file.type.substringAfter('/', "").ifBlank { "file" }
                    ).joinToString(" · "),
                    style = authText(font, 12),
                    color = V6Color.Mute
                )
            }
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            when {
                loading -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    SpokeSpinner(color = V6Color.Sage, reduced = reduced, size = 30.dp)
                    Spacer(Modifier.height(14.dp))
                    Text("Decrypting preview…", style = authText(font, 13), color = V6Color.Mute)
                }
                error != null -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp)
                ) {
                    V6Icon(pebbleIconForName(file.name), V6Color.Mute, 44.dp)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        error,
                        style = authText(font, 13),
                        color = V6Color.Coral,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Download the file to open it with another app.",
                        style = authText(font, 12),
                        color = V6Color.Mute,
                        textAlign = TextAlign.Center
                    )
                }
                bytes != null && isImage -> PlatformImage(
                    bytes = bytes,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.Black),
                    contentScale = ContentScale.Fit
                )
                bytes != null && isText -> Box(
                    Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(20.dp))
                        .background(V6Color.Row)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    Text(
                        bytes.decodeToString().take(120_000),
                        style = authText(font, 12).copy(
                            fontFamily = FontFamily.Monospace,
                            lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified
                        ),
                        color = V6Color.Ink
                    )
                }
                else -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp)
                ) {
                    Box(
                        Modifier
                            .size(96.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(V6Color.Row),
                        contentAlignment = Alignment.Center
                    ) {
                        V6Icon(pebbleIconForName(file.name), V6Color.Ink, 52.dp)
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        if (isText) "Could not read this file as text." else "Preview isn’t available for this type.",
                        style = authText(font, 14, bold = true),
                        color = V6Color.Ink,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Download it to open with an app on your phone.",
                        style = authText(font, 12),
                        color = V6Color.Mute,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PreviewAction(
                icon = DownloadIcon,
                label = "Download",
                primary = true,
                font = font,
                reduced = reduced,
                modifier = Modifier.weight(1f),
                onClick = onDownload
            )
            PreviewAction(
                icon = Share2Icon,
                label = "Share link",
                primary = false,
                font = font,
                reduced = reduced,
                modifier = Modifier.weight(1f),
                onClick = onShare
            )
        }
    }
}

@Composable
private fun PreviewAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    primary: Boolean,
    font: FontFamily,
    reduced: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier
            .height(54.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(if (primary) V6Color.Sage else Color.Transparent)
            .border(1.dp, if (primary) V6Color.Sage else V6Color.LineBtn, RoundedCornerShape(99.dp))
            .clickable { onClick() },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        V6Icon(icon, if (primary) V6Color.CtaInk else V6Color.Ink, 18.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            style = authText(font, 14, bold = true),
            color = if (primary) V6Color.CtaInk else V6Color.Ink
        )
    }
}
