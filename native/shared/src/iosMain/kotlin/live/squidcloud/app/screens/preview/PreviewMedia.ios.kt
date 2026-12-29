package live.squidcloud.app.screens.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/*
 * iOS media surface. The shared HUD and gesture layer are complete; the
 * AVPlayer/PDFKit bridge is the remaining native piece. Reporting the gap
 * through the same state object keeps the common error/retry UI honest
 * instead of showing a silent black rectangle.
 */

@Composable
actual fun PlatformVideo(
    path: String,
    stream: live.squidcloud.app.data.MediaStream?,
    mimeType: String?,
    state: VideoPlaybackState,
    modifier: Modifier
) {
    LaunchedEffect(path, stream) {
        state.error = "Video playback on iOS is not wired up in this build."
    }
    Box(modifier.fillMaxSize().background(Color.Black))
}

@Composable
actual fun PlatformPdfPage(
    path: String,
    pageIndex: Int,
    scale: Float,
    rotation: Int,
    retry: Int,
    state: PdfPageState,
    modifier: Modifier
) {
    LaunchedEffect(path) {
        state.error = "PDF rendering on iOS is not wired up in this build."
        state.loading = false
    }
    Box(modifier.fillMaxSize().background(Color(0xFF101110)))
}


@Composable
actual fun HtmlPreview(html: String, modifier: Modifier) {
    val text = html
        .replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), "")
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</(p|div|h[1-6]|li|tr)>"), "\n")
        .replace(Regex("(?s)<[^>]+>"), "")
        .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
    androidx.compose.foundation.layout.Box(modifier) {
        androidx.compose.foundation.text.selection.SelectionContainer {
            androidx.compose.foundation.rememberScrollState().let { scroll ->
                androidx.compose.foundation.layout.Box(
                    modifier = modifier
                        .then(androidx.compose.foundation.verticalScroll(scroll))
                        .then(androidx.compose.foundation.layout.padding(16.dp))
                ) {
                    live.squidcloud.app.components.Text(
                        text,
                        color = androidx.compose.ui.graphics.Color(0xFFE3E3DD)
                    )
                }
            }
        }
    }
}
