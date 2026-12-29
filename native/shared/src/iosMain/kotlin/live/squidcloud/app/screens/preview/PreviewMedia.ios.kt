package live.squidcloud.app.screens.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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


@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
@Composable
actual fun HtmlPreview(html: String, modifier: Modifier, baseUrl: String?) {
    val document = remember(html) { htmlDocumentForPreview(html) }
    val origin = remember(baseUrl) { baseUrl?.takeIf { it.isNotBlank() } }
    androidx.compose.ui.viewinterop.UIKitView(
        factory = {
            platform.WebKit.WKWebView(
                frame = platform.CoreGraphics.CGRectMake(0.0, 0.0, 0.0, 0.0),
                configuration = platform.WebKit.WKWebViewConfiguration().apply {
                    preferences.javaScriptEnabled = true
                    allowsInlineMediaPlayback = true
                }
            ).apply {
                setOpaque(false)
                backgroundColor = platform.UIKit.UIColor.clearColor
            }
        },
        modifier = modifier,
        update = { webView ->
            webView.loadHTMLString(
                document,
                baseURL = origin?.let { platform.Foundation.NSURL.URLWithString(it) }
            )
        }
    )
}
