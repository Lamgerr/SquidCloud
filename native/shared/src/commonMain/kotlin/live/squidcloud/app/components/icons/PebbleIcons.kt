package live.squidcloud.app.components.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Pebble file-kind glyphs from mobile references/sqc-dashboard.html (the
 * same artwork the web dashboard pulls from public/icons/pebble/). Tinted
 * per kind; drawn in a 48x48 viewport so they read at 44dp like the web.
 */
private fun pebbleDoc(name: String, color: Long, glyph: String): ImageVector =
    ImageVector.Builder(
        name = name, defaultWidth = 48.dp, defaultHeight = 48.dp,
        viewportWidth = 48.0f, viewportHeight = 48.0f
    ).apply {
        addPath(
            PathParser().parsePathString("M13 3h15q3 0 5 2l8 9q2 2 2 5v17q0 9-10 9H15Q5 45 5 35V13Q5 3 13 3z").toNodes(),
            fill = SolidColor(Color(color))
        )
        addPath(
            PathParser().parsePathString("M29 4q1 0 4 2l8 9q2 2 2 3h-9q-5 0-5-5z").toNodes(),
            fill = SolidColor(Color.White.copy(alpha = 0.45f))
        )
        addPath(
            PathParser().parsePathString(glyph).toNodes(),
            stroke = SolidColor(Color(0xFF14201A)),
            strokeLineWidth = 2.6f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
    }.build()

val PebbleImageIcon: ImageVector = pebbleDoc("PebbleImageIcon", 0xFF93D3C3, "M14 36l7-9 5 6 3-3 5 6zM30 23h.1")
val PebbleVideoIcon: ImageVector = pebbleDoc("PebbleVideoIcon", 0xFFC3B5E3, "M19 23v13l11-6.5z")
val PebbleAudioIcon: ImageVector = pebbleDoc("PebbleAudioIcon", 0xFFE6C98F, "M20 34V23l10-2v11M20 34a3 3 0 1 1-.1 0M30 32a3 3 0 1 1-.1 0")
val PebblePdfIcon: ImageVector = pebbleDoc("PebblePdfIcon", 0xFFEA9183, "M15 25h18M15 31h18M15 37h11")
val PebbleZipIcon: ImageVector = pebbleDoc("PebbleZipIcon", 0xFFE8B27A, "M22 22h4M22 27h4M22 32h4M21 37h6")
val PebbleCodeIcon: ImageVector = pebbleDoc("PebbleCodeIcon", 0xFF9FC2E0, "M19 25l-6 6 6 6M29 25l6 6-6 6")
val PebbleOtherIcon: ImageVector = pebbleDoc("PebbleOtherIcon", 0xFFC9CECB, "M15 27h18M15 34h12")

val PebbleFolderIcon: ImageVector = ImageVector.Builder(
    name = "PebbleFolderIcon", defaultWidth = 48.dp, defaultHeight = 48.dp,
    viewportWidth = 48.0f, viewportHeight = 48.0f
).apply {
    addPath(
        PathParser().parsePathString("M4 14Q4 6 12 6h7q3 0 5 3l2 3h10q8 0 8 8v10H4z").toNodes(),
        fill = SolidColor(Color(0xFF789D7F))
    )
    addPath(
        PathParser().parsePathString("M4 23q0-7 8-7h24q8 0 8 7v10q0 9-10 9H14Q4 42 4 33z").toNodes(),
        fill = SolidColor(Color(0xFFA6CBAC))
    )
}.build()

/** Resolve a file name to its Pebble glyph, mirroring the mockup `kind()` helper. */
fun pebbleIconForName(name: String): ImageVector {
    val ext = name.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "png", "jpg", "jpeg", "gif", "webp", "heic", "svg" -> PebbleImageIcon
        "mp4", "mov", "mkv", "webm" -> PebbleVideoIcon
        "mp3", "wav", "m4a", "flac" -> PebbleAudioIcon
        "pdf" -> PebblePdfIcon
        "zip", "rar", "7z", "tar", "gz" -> PebbleZipIcon
        "js", "ts", "tsx", "json", "py", "kt", "html", "css" -> PebbleCodeIcon
        else -> PebbleOtherIcon
    }
}
