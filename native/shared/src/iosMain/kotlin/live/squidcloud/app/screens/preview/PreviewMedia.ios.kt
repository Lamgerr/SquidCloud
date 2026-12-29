package live.squidcloud.app.screens.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/*
 * iOS media surface. The shared HUD and gesture layer are complete; the
 * AVPlayer/PDFKit bridge is the remaining native piece. Reporting the gap
 * through the same state object keeps the common error/retry UI honest
 * instead of showing a silent black rectangle.
 */

@Composable
actual fun PlatformVideo(path: String, state: VideoPlaybackState, modifier: Modifier) {
    LaunchedEffect(path) {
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
