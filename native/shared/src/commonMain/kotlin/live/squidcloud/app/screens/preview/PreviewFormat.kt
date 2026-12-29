package live.squidcloud.app.screens.preview

import live.squidcloud.app.data.FileItem

enum class PreviewKind { Image, Video, Audio, Pdf, Text, Office, Model3D, Archive, Torrent, Generic }

private val imageExt = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif")
private val videoExt = setOf("mp4", "m4v", "mov", "webm", "mkv", "3gp", "avi", "ts")
private val audioExt = setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "oga", "opus", "aiff", "wma")
private val textExt = setOf(
    "txt", "md", "markdown", "log", "json", "jsonl", "csv", "tsv", "xml", "yaml", "yml",
    "toml", "ini", "kt", "kts", "java", "ts", "tsx", "js", "jsx", "html", "css", "scss",
    "sql", "sh", "bash", "py", "rb", "go", "rs", "c", "h", "cpp", "swift", "gradle", "properties"
)
private val archiveExt = setOf("zip", "7z", "rar", "tar", "gz", "bz2", "xz")
private val officeExt = setOf("docx", "xlsx", "pptx", "odt", "ods", "odp", "rtf")
private val modelExt = setOf("obj", "stl", "glb", "gltf", "fbx", "3ds", "dae", "ply")

fun extensionOf(name: String): String =
    name.substringAfterLast('.', "").lowercase().take(8)

fun previewKind(file: FileItem): PreviewKind {
    val mime = file.type.lowercase()
    val ext = extensionOf(file.name)
    return when {
        mime.startsWith("image/") && !mime.contains("svg") || ext in imageExt -> PreviewKind.Image
        mime.startsWith("video/") || ext in videoExt -> PreviewKind.Video
        mime.startsWith("audio/") || ext in audioExt -> PreviewKind.Audio
        mime == "application/pdf" || ext == "pdf" -> PreviewKind.Pdf
        mime.startsWith("text/") || mime.contains("json") || mime.contains("xml") ||
            mime.contains("csv") || ext in textExt -> PreviewKind.Text
        ext in officeExt || mime.contains("wordprocessingml") || mime.contains("spreadsheetml") ||
            mime.contains("presentationml") || mime == "application/rtf" -> PreviewKind.Office
        ext in modelExt || mime.contains("model/") || mime.contains("gltf") -> PreviewKind.Model3D
        ext == "torrent" || mime.contains("bittorrent") -> PreviewKind.Torrent
        mime.contains("zip") || mime.contains("archive") || mime.contains("compressed") ||
            ext in archiveExt -> PreviewKind.Archive
        else -> PreviewKind.Generic
    }
}

fun previewLabel(kind: PreviewKind): String = when (kind) {
    PreviewKind.Image -> "Image"
    PreviewKind.Video -> "Video"
    PreviewKind.Audio -> "Audio"
    PreviewKind.Pdf -> "PDF"
    PreviewKind.Text -> "Text"
    PreviewKind.Office -> "Document"
    PreviewKind.Model3D -> "3D model"
    PreviewKind.Archive -> "Archive"
    PreviewKind.Torrent -> "Torrent"
    PreviewKind.Generic -> "File"
}

/** `1:04:09` or `04:09`, matching the web player's clock. */
fun formatClock(ms: Long): String {
    val total = (ms.coerceAtLeast(0) / 1000).toInt()
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    fun two(n: Int) = n.toString().padStart(2, '0')
    return if (h > 0) "$h:${two(m)}:${two(s)}" else "${two(m)}:${two(s)}"
}

fun formatBitrate(bytesPerSecond: Long): String = when {
    bytesPerSecond >= 1_048_576 -> "${(bytesPerSecond / 1_048_576.0).round1()} MB/s"
    bytesPerSecond >= 1024 -> "${(bytesPerSecond / 1024.0).round1()} KB/s"
    else -> "$bytesPerSecond B/s"
}

private fun Double.round1(): String {
    val scaled = (this * 10).toLong()
    return "${scaled / 10}.${scaled % 10}"
}
