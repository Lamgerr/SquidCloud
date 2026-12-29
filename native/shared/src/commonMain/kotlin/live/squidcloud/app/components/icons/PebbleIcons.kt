package live.squidcloud.app.components.icons

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.unit.Dp
import live.squidcloud.app.resources.Res
import live.squidcloud.app.resources.pebble_file_app
import live.squidcloud.app.resources.pebble_file_archive
import live.squidcloud.app.resources.pebble_file_audio
import live.squidcloud.app.resources.pebble_file_calendar
import live.squidcloud.app.resources.pebble_file_code
import live.squidcloud.app.resources.pebble_file_csv
import live.squidcloud.app.resources.pebble_file_database
import live.squidcloud.app.resources.pebble_file_design
import live.squidcloud.app.resources.pebble_file_doc
import live.squidcloud.app.resources.pebble_file_email
import live.squidcloud.app.resources.pebble_file_file
import live.squidcloud.app.resources.pebble_file_font
import live.squidcloud.app.resources.pebble_file_image
import live.squidcloud.app.resources.pebble_file_json
import live.squidcloud.app.resources.pebble_file_key
import live.squidcloud.app.resources.pebble_file_link
import live.squidcloud.app.resources.pebble_file_map
import live.squidcloud.app.resources.pebble_file_markdown
import live.squidcloud.app.resources.pebble_file_model
import live.squidcloud.app.resources.pebble_file_pdf
import live.squidcloud.app.resources.pebble_file_sheet
import live.squidcloud.app.resources.pebble_file_slides
import live.squidcloud.app.resources.pebble_file_text
import live.squidcloud.app.resources.pebble_file_video
import live.squidcloud.app.resources.pebble_folder_blue
import live.squidcloud.app.resources.pebble_folder_green
import live.squidcloud.app.resources.pebble_folder_orange
import live.squidcloud.app.resources.pebble_folder_pink
import live.squidcloud.app.resources.pebble_folder_purple
import live.squidcloud.app.resources.pebble_folder_red
import live.squidcloud.app.resources.pebble_folder_slate
import live.squidcloud.app.resources.pebble_folder_teal
import live.squidcloud.app.resources.pebble_folder_yellow
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/** Real Pebble artwork (GPL-3.0, mirrored from public/icons/pebble). */
fun pebbleDrawableForName(name: String): DrawableResource {
    val ext = name.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "png", "jpg", "jpeg", "gif", "webp", "heic", "svg", "avif", "tif", "tiff" -> Res.drawable.pebble_file_image
        "mp4", "mov", "mkv", "webm", "avi", "m4v" -> Res.drawable.pebble_file_video
        "mp3", "wav", "m4a", "flac", "aac", "ogg", "opus" -> Res.drawable.pebble_file_audio
        "pdf" -> Res.drawable.pebble_file_pdf
        "zip", "rar", "7z", "tar", "gz", "bz2", "xz" -> Res.drawable.pebble_file_archive
        "js", "ts", "tsx", "jsx", "py", "kt", "kts", "java", "html", "css", "scss", "sh", "yml", "yaml", "toml" -> Res.drawable.pebble_file_code
        "json" -> Res.drawable.pebble_file_json
        "xml" -> Res.drawable.pebble_file_code
        "doc", "docx", "rtf", "odt", "pages" -> Res.drawable.pebble_file_doc
        "xls", "xlsx", "ods", "numbers" -> Res.drawable.pebble_file_sheet
        "csv", "tsv" -> Res.drawable.pebble_file_csv
        "ppt", "pptx", "odp", "keynote" -> Res.drawable.pebble_file_slides
        "md", "markdown" -> Res.drawable.pebble_file_markdown
        "txt", "log" -> Res.drawable.pebble_file_text
        "sql", "db", "sqlite", "sqlite3", "mdb" -> Res.drawable.pebble_file_database
        "psd", "ai", "sketch", "fig", "xd", "blend" -> Res.drawable.pebble_file_design
        "obj", "fbx", "stl", "gltf", "glb" -> Res.drawable.pebble_file_model
        "ttf", "otf", "woff", "woff2" -> Res.drawable.pebble_file_font
        "pem", "key", "cer", "crt", "p12", "pfx" -> Res.drawable.pebble_file_key
        "eml", "msg" -> Res.drawable.pebble_file_email
        "gpx", "kml", "geojson" -> Res.drawable.pebble_file_map
        "ics" -> Res.drawable.pebble_file_calendar
        "apk", "ipa", "exe", "dmg", "msi", "deb", "rpm" -> Res.drawable.pebble_file_app
        "url", "webloc", "link" -> Res.drawable.pebble_file_link
        else -> Res.drawable.pebble_file_file
    }
}

@Composable
fun PebbleFileIcon(name: String, size: Dp, modifier: Modifier = Modifier, tint: Color? = PebbleIconStyle.fileTint) {
    Image(
        painter = painterResource(pebbleDrawableForName(name)),
        contentDescription = null,
        modifier = modifier.size(size),
        colorFilter = tint?.let { ColorFilter.tint(it) }
    )
}

@Composable
fun PebbleFolderGlyph(size: Dp, modifier: Modifier = Modifier, color: String = PebbleIconStyle.folderColor) {
    val res = when (color) {
        "blue" -> Res.drawable.pebble_folder_blue
        "orange" -> Res.drawable.pebble_folder_orange
        "pink" -> Res.drawable.pebble_folder_pink
        "purple" -> Res.drawable.pebble_folder_purple
        "red" -> Res.drawable.pebble_folder_red
        "slate" -> Res.drawable.pebble_folder_slate
        "teal" -> Res.drawable.pebble_folder_teal
        "yellow" -> Res.drawable.pebble_folder_yellow
        else -> Res.drawable.pebble_folder_green
    }
    Image(
        painter = painterResource(res),
        contentDescription = null,
        modifier = modifier.size(size)
    )
}
