package live.squidcloud.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

actual suspend fun captureFileSnapshot(name: String, mime: String, bytes: ByteArray): ByteArray? =
    withContext(Dispatchers.IO) {
        runCatching {
            val lower = name.lowercase()
            when {
                mime.startsWith("image/") || lower.endsWithAny(".jpg", ".jpeg", ".png", ".webp", ".gif", ".bmp", ".heic", ".avif") ->
                    imageSnapshot(bytes)
                mime.startsWith("video/") || lower.endsWithAny(".mp4", ".mkv", ".webm", ".mov", ".m4v", ".avi") ->
                    videoSnapshot(name, bytes)
                mime == "application/pdf" || lower.endsWith(".pdf") -> pdfSnapshot(name, bytes)
                else -> null
            }
        }.getOrNull()
    }

actual suspend fun captureFileSnapshotFromUri(name: String, mime: String, uri: String): ByteArray? =
    withContext(Dispatchers.IO) {
        val ctx = AndroidHost.context ?: return@withContext null
        runCatching {
            val lower = name.lowercase()
            when {
                mime.startsWith("image/") || lower.endsWithAny(".jpg", ".jpeg", ".png", ".webp", ".gif", ".bmp", ".heic", ".avif") ->
                    ctx.contentResolver.openInputStream(android.net.Uri.parse(uri))?.use { input ->
                        imageSnapshot(input.readBytes())
                    }
                mime.startsWith("video/") || lower.endsWithAny(".mp4", ".mkv", ".webm", ".mov", ".m4v", ".avi") -> {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(ctx, android.net.Uri.parse(uri))
                        val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                            ?.toLongOrNull() ?: 0L
                        val frame = retriever.getFrameAtTime(
                            (duration * 500).coerceAtLeast(0L),
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                        ) ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        frame?.scaled(360)?.jpeg()
                    } finally {
                        retriever.release()
                    }
                }
                mime == "application/pdf" || lower.endsWith(".pdf") ->
                    ctx.contentResolver.openFileDescriptor(android.net.Uri.parse(uri), "r")?.use { pfd ->
                        PdfRenderer(pfd).use { renderer ->
                            if (renderer.pageCount == 0) null
                            else renderer.openPage(0).use { page ->
                                val width = 420
                                val height = (width * page.height.toFloat() / page.width.toFloat())
                                    .toInt().coerceAtLeast(1)
                                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                                bitmap.eraseColor(android.graphics.Color.WHITE)
                                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                bitmap.scaled(420).jpeg()
                            }
                        }
                    }
                else -> null
            }
        }.getOrNull()
    }

private fun String.endsWithAny(vararg suffixes: String): Boolean = suffixes.any { endsWith(it) }

private fun imageSnapshot(bytes: ByteArray): ByteArray? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > 720 || bounds.outHeight / sample > 720) sample *= 2
    val decoded = BitmapFactory.decodeByteArray(
        bytes, 0, bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample }
    ) ?: return null
    return decoded.scaled(360).jpeg()
}

private fun videoSnapshot(name: String, bytes: ByteArray): ByteArray? {
    val ctx = AndroidHost.context ?: return null
    val file = File.createTempFile("sq-snap-", "-${name.substringAfterLast('.', "mp4")}", ctx.cacheDir)
    return try {
        file.writeBytes(bytes)
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val frame = retriever.getFrameAtTime(
                (duration * 500).coerceAtLeast(0L),
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            ) ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
            frame.scaled(360).jpeg()
        } finally {
            retriever.release()
        }
    } finally {
        file.delete()
    }
}

private fun pdfSnapshot(name: String, bytes: ByteArray): ByteArray? {
    val ctx = AndroidHost.context ?: return null
    val file = File.createTempFile("sq-snap-", ".pdf", ctx.cacheDir)
    return try {
        file.writeBytes(bytes)
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (renderer.pageCount == 0) return null
                renderer.openPage(0).use { page ->
                    val width = 420
                    val height = (width * page.height.toFloat() / page.width.toFloat()).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap.scaled(420).jpeg()
                }
            }
        }
    } finally {
        file.delete()
    }
}

private fun Bitmap.scaled(max: Int): Bitmap {
    val longest = maxOf(width, height)
    if (longest <= max) return this
    val ratio = max.toFloat() / longest
    val out = Bitmap.createScaledBitmap(
        this,
        (width * ratio).toInt().coerceAtLeast(1),
        (height * ratio).toInt().coerceAtLeast(1),
        true
    )
    if (out !== this) recycle()
    return out
}

private fun Bitmap.jpeg(): ByteArray {
    val out = ByteArrayOutputStream()
    compress(Bitmap.CompressFormat.JPEG, 72, out)
    recycle()
    return out.toByteArray()
}
