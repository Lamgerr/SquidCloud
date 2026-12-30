package live.squidcloud.app.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.libtorrent4j.AddTorrentParams
import org.libtorrent4j.FileStorage
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionManager
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.swig.torrent_flags_t
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

actual fun createTorrentSession(): TorrentSession = TorrentSession()

actual class TorrentSession internal constructor() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(TorrentState())
    actual val state: StateFlow<TorrentState> = _state.asStateFlow()

    private var manager: SessionManager? = null
    private var handle: TorrentHandle? = null
    private var info: TorrentInfo? = null
    private var saveDir: File? = null
    private var server: TorrentHttpServer? = null
    private var pollJob: Job? = null

    actual suspend fun start(source: TorrentSource) = withContext(Dispatchers.IO) {
        close()
        _state.value = TorrentState(title = source.title())
        val root = File(AndroidHost.context?.cacheDir ?: File("/data/local/tmp"), "torrent-stream")
        val dir = File(root, "s-${System.currentTimeMillis()}").apply { mkdirs() }
        saveDir = dir
        try {
            val session = SessionManager().apply { start() }
            manager = session
            val handle = when (source) {
                is TorrentSource.Magnet -> {
                    val params = AddTorrentParams.parseMagnetUri(source.uri)
                    val hash = params.infoHashes.best
                    session.download(source.uri, dir, torrent_flags_t())
                    awaitMetadata(session, hash)
                }
                is TorrentSource.TorrentFile -> {
                    val torrent = TorrentInfo(source.bytes)
                    session.download(torrent, dir)
                    awaitMetadata(session, torrent.infoHash())
                }
            }
            val torrent = handle.torrentFile()
            this@TorrentSession.handle = handle
            info = torrent
            val files = listFiles(torrent)
            _state.update {
                it.copy(
                    title = torrent.name().ifBlank { it.title },
                    files = files,
                    metadataReady = true
                )
            }
            val initial = files
                .filter { it.playable && it.sizeBytes > 0 }
                .maxByOrNull { it.sizeBytes }
                ?.index
                ?: files.firstOrNull { it.sizeBytes > 0 }?.index
                ?: -1
            if (initial >= 0) select(initial)
            pollJob = scope.launch { poll(handle, torrent) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            close()
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(error = e.message ?: "Could not open this torrent.") }
            close()
        } catch (e: Throwable) {
            _state.update { it.copy(error = e.message ?: "Torrent support is not available on this device.") }
            close()
        }
    }

    private suspend fun awaitMetadata(session: SessionManager, hash: org.libtorrent4j.Sha1Hash): TorrentHandle =
        withTimeout(45_000) {
            while (true) {
                val found = session.find(hash)
                if (found != null && found.status().hasMetadata()) return@withTimeout found
                delay(250)
            }
            @Suppress("UNREACHABLE_CODE")
            error("metadata timeout")
        }

    private fun listFiles(torrent: TorrentInfo): List<TorrentFileEntry> {
        val storage = torrent.files()
        return (0 until storage.numFiles()).mapNotNull { index ->
            val size = storage.fileSize(index)
            val name = storage.filePath(index).ifBlank { storage.fileName(index) }
            if (size <= 0 || name.endsWith(".pad")) return@mapNotNull null
            TorrentFileEntry(index, name, size, torrentMime(name))
        }
    }

    actual fun select(index: Int) {
        val torrent = info ?: return
        val handle = handle ?: return
        val storage = torrent.files()
        if (index !in 0 until storage.numFiles()) return
        runCatching {
            val priorities = Array(storage.numFiles()) { Priority.IGNORE }
            priorities[index] = Priority.TOP_PRIORITY
            handle.prioritizeFiles(priorities)
            val first = storage.pieceIndexAtFile(index)
            val last = storage.lastPieceIndexAtFile(index)
            if (first >= 0 && last >= first) handle.setSequentialRange(first, last)
        }
        _state.update { it.copy(selectedIndex = index, selectedProgress = 0f, selectedReady = false) }
    }

    actual fun streamUrl(index: Int): String? {
        val torrent = info ?: return null
        val handle = handle ?: return null
        val dir = saveDir ?: return null
        val existing = server
        if (existing != null) return "http://127.0.0.1:${existing.port}/media/$index"
        return try {
            val created = TorrentHttpServer(torrent, handle, dir).also { it.start() }
            server = created
            "http://127.0.0.1:${created.port}/media/$index"
        } catch (e: Exception) {
            _state.update { it.copy(error = e.message ?: "Could not start the torrent stream.") }
            null
        }
    }

    actual fun localPath(index: Int): String? {
        val torrent = info ?: return null
        val handle = handle ?: return null
        val dir = saveDir ?: return null
        val storage = torrent.files()
        if (index !in 0 until storage.numFiles()) return null
        if (!fileComplete(storage, handle, index)) return null
        return safeTorrentFile(dir, storage.filePath(index)).absolutePath
    }

    actual fun close() {
        pollJob?.cancel()
        pollJob = null
        server?.stop()
        server = null
        val session = manager
        val handle = handle
        runCatching {
            if (session != null && handle != null && handle.isValid) session.remove(handle)
        }
        runCatching { session?.stop() }
        manager = null
        this.handle = null
        info = null
        saveDir?.deleteRecursively()
        saveDir = null
    }

    private suspend fun poll(handle: TorrentHandle, torrent: TorrentInfo) {
        while (true) {
            val status = runCatching { handle.status() }.getOrNull() ?: break
            val selected = _state.value.selectedIndex
            val storage = torrent.files()
            val selectedProgress = if (selected in 0 until storage.numFiles()) {
                progressFor(storage, handle, selected)
            } else 0f
            val selectedReady = selected in 0 until storage.numFiles() &&
                fileComplete(storage, handle, selected)
            _state.update {
                it.copy(
                    progress = status.progress().coerceIn(0f, 1f),
                    downloadRate = status.downloadPayloadRate().toLong().coerceAtLeast(0L),
                    peers = status.numPeers(),
                    selectedProgress = selectedProgress,
                    selectedReady = selectedReady
                )
            }
            delay(500)
        }
    }

    private fun progressFor(storage: FileStorage, handle: TorrentHandle, index: Int): Float {
        val first = storage.pieceIndexAtFile(index)
        val last = storage.lastPieceIndexAtFile(index)
        if (first < 0 || last < first) return 0f
        var have = 0
        for (piece in first..last) if (handle.havePiece(piece)) have++
        return have.toFloat() / (last - first + 1)
    }

    private fun fileComplete(storage: FileStorage, handle: TorrentHandle, index: Int): Boolean {
        val first = storage.pieceIndexAtFile(index)
        val last = storage.lastPieceIndexAtFile(index)
        if (first < 0 || last < first) return false
        for (piece in first..last) if (!handle.havePiece(piece)) return false
        return true
    }

    private fun TorrentSource.title(): String = when (this) {
        is TorrentSource.Magnet -> "Magnet stream"
        is TorrentSource.TorrentFile -> name
    }
}

private fun safeTorrentFile(dir: File, relative: String): File {
    val clean = relative.replace('\\', '/')
        .split('/')
        .filter { it.isNotBlank() && it != "." && it != ".." }
        .joinToString("/")
    return File(dir, clean)
}

private fun torrentMime(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "gif" -> "image/gif"
    "webp" -> "image/webp"
    "bmp" -> "image/bmp"
    "heic", "heif" -> "image/heic"
    "avif" -> "image/avif"
    "mp4", "m4v" -> "video/mp4"
    "mov" -> "video/quicktime"
    "webm" -> "video/webm"
    "mkv" -> "video/x-matroska"
    "avi" -> "video/x-msvideo"
    "ts" -> "video/mp2t"
    "mp3" -> "audio/mpeg"
    "m4a", "aac" -> "audio/mp4"
    "flac" -> "audio/flac"
    "wav" -> "audio/wav"
    "ogg", "oga" -> "audio/ogg"
    "opus" -> "audio/opus"
    else -> "application/octet-stream"
}

/**
 * Loopback HTTP server for ExoPlayer. It answers Range requests and blocks
 * until libtorrent reports the covering piece as downloaded, so playback can
 * begin while the torrent is still arriving.
 */
private class TorrentHttpServer(
    private val torrent: TorrentInfo,
    private val handle: TorrentHandle,
    private val saveDir: File
) {
    private val socket = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"))
    private var acceptThread: Thread? = null
    val port: Int get() = socket.localPort

    fun start() {
        acceptThread = Thread {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                Thread { runCatching { serve(client) }.onFailure { runCatching { client.close() } } }
                    .apply { isDaemon = true }
                    .start()
            }
        }.apply {
            isDaemon = true
            name = "SquidTorrentHttp"
            start()
        }
    }

    fun stop() {
        runCatching { socket.close() }
        acceptThread = null
    }

    private fun serve(client: Socket) {
        client.use { cn ->
            cn.soTimeout = 20_000
            val input = BufferedInputStream(cn.getInputStream())
            val request = readRequestLine(input)
            val parts = request.split(' ')
            if (parts.size < 2 || parts[0] != "GET") {
                writeError(cn, "405 Method Not Allowed")
                return
            }
            val path = parts[1].substringBefore('?')
            val index = path.removePrefix("/media/").toIntOrNull()
                ?: path.removePrefix("/media").toIntOrNull()
                ?: -1
            val storage = torrent.files()
            if (index !in 0 until storage.numFiles()) {
                writeError(cn, "404 Not Found")
                return
            }
            val headers = readHeaders(input)
            val size = storage.fileSize(index)
            val range = headers["range"]?.let { parseRange(it, size) }
            val start = range?.first ?: 0L
            val end = range?.second ?: (size - 1).coerceAtLeast(0)
            val length = (end - start + 1).coerceAtLeast(0)
            val mime = torrentMime(storage.filePath(index))
            val out = cn.getOutputStream()
            val head = buildString {
                append(if (range != null) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
                append("Content-Type: $mime\r\n")
                append("Accept-Ranges: bytes\r\n")
                append("Content-Length: $length\r\n")
                if (range != null) append("Content-Range: bytes $start-$end/$size\r\n")
                append("Connection: close\r\n\r\n")
            }
            out.write(head.encodeToByteArray())
            out.flush()
            if (length == 0L || size == 0L) return

            val file = safeTorrentFile(saveDir, storage.filePath(index))
            val base = storage.fileOffset(index)
            val pieceLength = torrent.pieceLength().coerceAtLeast(1).toLong()
            awaitPiece(((base + start) / pieceLength).toInt())
            awaitFile(file, base + start)
            RandomAccessFile(file, "r").use { raf ->
                var offset = start
                var remaining = length
                val buffer = ByteArray(64 * 1024)
                while (remaining > 0) {
                    val absolute = base + offset
                    val piece = (absolute / pieceLength).toInt()
                    awaitPiece(piece)
                    val untilNext = (piece + 1) * pieceLength - absolute
                    val want = minOf(remaining, untilNext, buffer.size.toLong()).toInt()
                    raf.seek(absolute)
                    raf.readFully(buffer, 0, want)
                    out.write(buffer, 0, want)
                    out.flush()
                    offset += want
                    remaining -= want
                }
            }
        }
    }

    private fun awaitPiece(piece: Int) {
        val deadline = System.currentTimeMillis() + 120_000
        while (!handle.havePiece(piece)) {
            if (System.currentTimeMillis() > deadline) throw IOException("Torrent piece timeout")
            if (!handle.isValid) throw IOException("Torrent stopped")
            Thread.sleep(200)
        }
    }

    /** libtorrent reports a piece as have before the file length catches up. */
    private fun awaitFile(file: File, neededLength: Long) {
        val deadline = System.currentTimeMillis() + 30_000
        while (!file.exists() || file.length() < neededLength) {
            if (System.currentTimeMillis() > deadline) throw IOException("Torrent file was not written")
            if (!handle.isValid) throw IOException("Torrent stopped")
            Thread.sleep(100)
        }
    }

    private fun readRequestLine(input: BufferedInputStream): String {
        val line = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) break
            if (b == '\n'.code) break
            if (b != '\r'.code) line.append(b.toChar())
        }
        return line.toString()
    }

    private fun readHeaders(input: BufferedInputStream): Map<String, String> {
        val headers = mutableMapOf<String, String>()
        while (true) {
            val line = readRequestLine(input)
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
        }
        return headers
    }

    private fun parseRange(value: String, size: Long): Pair<Long, Long>? {
        if (!value.startsWith("bytes=")) return null
        val spec = value.removePrefix("bytes=").substringBefore(',')
        val dash = spec.indexOf('-')
        if (dash < 0) return null
        val first = spec.substring(0, dash).trim().toLongOrNull()
        val second = spec.substring(dash + 1).trim().toLongOrNull()
        return when {
            first == null && second != null -> {
                val start = (size - second).coerceAtLeast(0)
                start to (size - 1).coerceAtLeast(0)
            }
            first != null && second == null -> first to (size - 1).coerceAtLeast(0)
            first != null && second != null -> first to second.coerceAtMost(size - 1)
            else -> null
        }
    }

    private fun writeError(client: Socket, status: String) {
        val body = status.encodeToByteArray()
        val head = "HTTP/1.1 $status\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
        client.getOutputStream().apply {
            write(head.encodeToByteArray())
            write(body)
            flush()
        }
    }
}
