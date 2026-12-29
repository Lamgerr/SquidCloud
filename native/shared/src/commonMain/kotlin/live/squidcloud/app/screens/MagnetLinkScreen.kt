package live.squidcloud.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import live.squidcloud.app.components.PixelMark
import live.squidcloud.app.components.Text
import live.squidcloud.app.components.icons.ChevronLeftIcon
import live.squidcloud.app.components.icons.CheckSmallIcon
import live.squidcloud.app.components.icons.CopyIcon
import live.squidcloud.app.components.icons.DownloadIcon
import live.squidcloud.app.components.icons.MagnetIcon
import live.squidcloud.app.components.icons.Share2Icon
import live.squidcloud.app.data.HapticKind
import live.squidcloud.app.data.copyToClipboard
import live.squidcloud.app.data.performHaptic
import live.squidcloud.app.data.saveToDownloads
import live.squidcloud.app.data.shareText
import live.squidcloud.app.theme.SquidColor

private data class MagnetDetails(
    val displayName: String,
    val infoHash: String,
    val trackers: Int
)

private fun magnetDetails(raw: String): MagnetDetails {
    val query = raw.substringAfter("?", "")
    val values = query.split("&").mapNotNull { part ->
        val at = part.indexOf('=')
        if (at <= 0) null else part.substring(0, at) to part.substring(at + 1)
    }
    val name = values.firstOrNull { it.first == "dn" }?.second
        ?.replace("+", " ")
        ?.let(::percentDecode)
        ?.takeIf { it.isNotBlank() }
        ?: "Magnet link"
    val xt = values.firstOrNull { it.first == "xt" }?.second.orEmpty()
    val hash = xt.substringAfter("urn:btih:", xt).uppercase().take(40)
    return MagnetDetails(
        displayName = name,
        infoHash = hash.ifBlank { "Unknown info hash" },
        trackers = values.count { it.first == "tr" }
    )
}

private fun percentDecode(value: String): String {
    if (!value.contains('%')) return value
    val out = StringBuilder()
    var i = 0
    while (i < value.length) {
        if (value[i] == '%' && i + 2 < value.length) {
            val code = value.substring(i + 1, i + 3).toIntOrNull(16)
            if (code != null) {
                out.append(code.toChar())
                i += 3
                continue
            }
        }
        out.append(value[i])
        i++
    }
    return out.toString()
}

/**
 * Magnet links are link captures, not media previews. The system hands the
 * URI to SquidCloud because the app claims the scheme; this screen keeps the
 * link useful: copy it, share it, or save a .magnet file for a torrent client.
 */
@Composable
fun MagnetLinkScreen(
    raw: String,
    font: FontFamily,
    reduced: Boolean,
    onClose: () -> Unit
) {
    val details = remember(raw) { magnetDetails(raw) }
    var saved by remember { mutableStateOf(false) }

    Box(
        Modifier
            .fillMaxSize()
            .background(SquidColor.Canvas)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(340.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(SquidColor.Brand.copy(alpha = 0.16f), Color.Transparent)
                    )
                )
        )
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PressBox(
                    onClick = onClose, reduced = reduced,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(Color.White.copy(alpha = 0.06f))
                ) { V6Icon(ChevronLeftIcon, SquidColor.Bone, 18.dp) }
                Spacer(Modifier.width(10.dp))
                PixelMark(size = 24.dp)
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f)) {
                    Text("SquidCloud", style = authText(font, 14, bold = true), color = SquidColor.Ink)
                    Text("Link capture", style = authText(font, 10), color = SquidColor.Mute)
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(SquidColor.Brand.copy(alpha = 0.15f))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text("MAGNET", style = authText(font, 9, bold = true), color = SquidColor.Brand)
                }
            }

            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
            ) {
                Spacer(Modifier.height(26.dp))
                Box(
                    Modifier
                        .size(78.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(SquidColor.Brand.copy(alpha = 0.12f))
                        .border(0.5.dp, SquidColor.Brand.copy(alpha = 0.4f), RoundedCornerShape(24.dp)),
                    contentAlignment = Alignment.Center
                ) { V6Icon(MagnetIcon, SquidColor.Brand, 34.dp) }

                Spacer(Modifier.height(20.dp))
                Text(
                    details.displayName,
                    style = authText(font, 28, bold = true),
                    color = SquidColor.Ink,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "This magnet link was opened in SquidCloud. Copy it, send it, or keep a .magnet file with the rest of your files.",
                    style = authText(font, 13),
                    color = SquidColor.Mute
                )

                Spacer(Modifier.height(24.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White.copy(alpha = 0.035f))
                        .border(0.5.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
                ) {
                    DetailRow("INFO HASH", details.infoHash, font)
                    DividerLine()
                    DetailRow("TRACKERS", "${details.trackers}", font)
                    DividerLine()
                    DetailRow("SCHEME", "magnet", font)
                }

                Spacer(Modifier.height(20.dp))
                PressBox(
                    onClick = {
                        copyToClipboard(raw)
                        performHaptic(HapticKind.Success)
                        saved = false
                    },
                    reduced = reduced,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SquidColor.Brand)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        V6Icon(CopyIcon, Color.Black, 17.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Copy magnet link", style = authText(font, 14, bold = true), color = Color.Black)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PressBox(
                        onClick = { shareText(raw, details.displayName) }, reduced = reduced,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(0.5.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(15.dp))
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            V6Icon(Share2Icon, SquidColor.Bone, 16.dp)
                            Spacer(Modifier.width(7.dp))
                            Text("Share", style = authText(font, 13, bold = true), color = SquidColor.Bone)
                        }
                    }
                    PressBox(
                        onClick = {
                            val name = details.displayName
                                .replace(Regex("[^A-Za-z0-9._ -]"), "_")
                                .ifBlank { "link" }
                            saveToDownloads("$name.magnet", "application/x-bittorrent", raw.toByteArray())
                            performHaptic(HapticKind.Success)
                            saved = true
                        },
                        reduced = reduced,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(0.5.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(15.dp))
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            V6Icon(if (saved) CheckSmallIcon else DownloadIcon, SquidColor.Bone, 16.dp)
                            Spacer(Modifier.width(7.dp))
                            Text(if (saved) "Saved" else "Save file", style = authText(font, 13, bold = true), color = SquidColor.Bone)
                        }
                    }
                }

                Spacer(Modifier.height(22.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.025f))
                        .padding(14.dp)
                ) {
                    Text(
                        "SquidCloud stores files, not torrent transfers. Open the saved link in a torrent client to start the download.",
                        style = authText(font, 11),
                        color = SquidColor.Faint,
                        textAlign = TextAlign.Start
                    )
                }
                Spacer(Modifier.height(30.dp))
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String, font: FontFamily) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = authText(font, 9, bold = true), color = SquidColor.Faint, modifier = Modifier.width(92.dp))
        Text(
            value,
            style = authText(font, 11),
            color = SquidColor.Bone,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun DividerLine() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .height(0.5.dp)
            .background(Color.White.copy(alpha = 0.07f))
    )
}
