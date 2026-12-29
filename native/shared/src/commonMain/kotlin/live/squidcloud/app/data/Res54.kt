package live.squidcloud.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Client-side reader for the web's RES54 pipeline (`src/lib/res54.ts`).
 *
 * Chunks are fetched with the user's Supabase session and decrypted on the
 * phone, so previews no longer need a `cloudbliss-api` developer key. Vault
 * sealed v4 files need [VaultSession]'s master; v2 files use the existing
 * `file-key` function to unwrap their server-escrowed key.
 */
internal object Res54 {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private const val V4_LABEL = "e2e_v4"

    data class Chunk(
        val index: Int,
        val path: String,
        val repo: String?,
        val clusterId: String?,
        val bucket: String?,
        val providerId: String?,
        val offset: Long? = null,
        val size: Long? = null
    )

    data class V4Meta(
        val fileId: String,
        val saltB64: String,
        val userId: String?,
        val originalSize: Long,
        val originalType: String,
        val chunkSize: Int,
        val totalChunks: Int
    )

    data class Meta(
        val chunks: List<Chunk>,
        val encryptionKey: String,
        val fileType: String,
        val fileSize: Long,
        val v4: V4Meta?
    )

    fun hasV4(file: FileItem): Boolean = parse(file)?.v4 != null

    fun requiresVault(file: FileItem): Boolean = hasV4(file)

    /**
     * Returns the owner-side key material a public share may carry. v4 files
     * get the per-file key derived from the vault master (prefixed `v4k:`);
     * v2 files get the raw file key. The caller wraps it with the share secret.
     */
    suspend fun resolveShareKeyMaterial(config: SquidConfig, session: AuthSession, file: FileItem): String? {
        val meta = parse(file)
        if (meta == null) {
            if (file.encryptionKey == V4_LABEL) {
                throw SquidApiException("This file's vault metadata is unreadable. Try again.")
            }
            return null
        }
        val v4 = meta.v4
        if (v4 == null) return resolveKey(config, session, file, meta)
        val master = VaultSession.masterCopy()
            ?: throw SquidApiException("Unlock your vault to share this file")
        return try {
            val key = deriveV4FileKey(master, v4)
            try { "v4k:" + base64Encode(key) } finally { key.fill(0) }
        } finally {
            master.fill(0)
        }
    }

    private fun deriveV4FileKey(master: ByteArray, v4: V4Meta): ByteArray {
        val salt = base64UrlDecode(v4.saltB64)
        return hkdfSha256(
            master, salt,
            "squidcloud/e2e-v4/file|${v4.userId.orEmpty()}|${v4.fileId}".encodeToByteArray(), 32
        )
    }

    fun parse(file: FileItem): Meta? {
        var best: Meta? = null
        for (tag in file.tags) {
            val parsed = parseLoose(tag) ?: continue
            val meta = fromShape(parsed, file) ?: continue
            if (meta.chunks.any { it.path.isNotBlank() }) return meta
            best = best ?: meta
        }
        return best
    }

    suspend fun download(
        config: SquidConfig,
        session: AuthSession,
        file: FileItem,
        maxChunks: Int? = null,
        onProgress: (Float) -> Unit = {}
    ): ByteArray {
        val meta = parse(file)
        if (meta == null) return downloadRaw(config, session, file, onProgress)

        if (meta.v4 != null) {
            val v4 = meta.v4
            val target = maxChunks?.coerceAtLeast(1)?.let { minOf(it, meta.chunks.size) } ?: meta.chunks.size
            val sealed = merge(fetchChunks(config, session, meta.chunks.take(target), 0f, 0.75f, onProgress))
            val master = VaultSession.masterCopy()
                ?: throw SquidApiException("Unlock your vault to view this file")
            return try {
                decryptV4(sealed, master, v4)
            } finally {
                master.fill(0)
            }
        }

        val key = resolveKey(config, session, file, meta)
        val target = maxChunks?.coerceAtLeast(1)?.let { minOf(it, meta.chunks.size) } ?: meta.chunks.size
        val encrypted = fetchChunks(config, session, meta.chunks.take(target), 0f, 0.6f, onProgress)
        val output = ArrayList<ByteArray>(target)
        for ((i, chunk) in encrypted.withIndex()) {
            onProgress(0.6f + (i + 1f) / target * 0.35f)
            output += decryptChunk(chunk, key)
        }
        onProgress(1f)
        return merge(output)
    }

    /**
     * Streams decrypted bytes to an app cache file. Video and PDF previews use
     * this so the whole plaintext never lands on the heap.
     */
    suspend fun downloadToFile(
        config: SquidConfig,
        session: AuthSession,
        file: FileItem,
        cacheName: String,
        maxChunks: Int? = null,
        onProgress: (Float) -> Unit = {}
    ): String {
        val meta = parse(file)
        if (meta == null) {
            val bytes = downloadRaw(config, session, file, onProgress)
            return writeCacheFile(cacheName, bytes)
        }

        if (meta.v4 != null) {
            val v4 = meta.v4
            val target = maxChunks?.coerceAtLeast(1)?.let { minOf(it, meta.chunks.size) } ?: meta.chunks.size
            val selected = meta.chunks.take(target)
            val first = fetchChunk(config, session, selected.first())
            val chunked = first.size >= 3 && first[0] == 0x52.toByte() &&
                first[1] == 0x45.toByte() && first[2] == 0x05.toByte()
            if (!chunked) {
                // Legacy single-frame v4 seal: the header lives in one object.
                val sealed = download(config, session, file, maxChunks, onProgress)
                return writeCacheFile(cacheName, sealed)
            }

            val master = VaultSession.masterCopy()
                ?: throw SquidApiException("Unlock your vault to view this file")
            val writer = CacheFileWriter(cacheName)
            var key: ByteArray? = null
            try {
                val headerSize = 43
                if (first.size < headerSize) throw SquidApiException("Incomplete v4 header")
                val salt = first.copyOfRange(3, 35)
                val chunkSize = u32le(first, 35)
                val totalChunks = u32le(first, 39)
                if (chunkSize <= 0 || totalChunks <= 0) throw SquidApiException("Invalid v4 header")
                val saltB64 = base64Encode(salt)
                val cryptoUser = v4.userId ?: ""
                key = hkdfSha256(
                    master, salt,
                    "squidcloud/e2e-v4/file|$cryptoUser|${v4.fileId}".encodeToByteArray(), 32
                )

                selected.forEachIndexed { position, chunk ->
                    val data = if (position == 0) first else fetchChunk(config, session, chunk)
                    val payload = if (position == 0) data.copyOfRange(headerSize, data.size) else data
                    val index = chunk.index
                    val expected = if (v4.originalSize > 0) {
                        minOf(chunkSize.toLong(), v4.originalSize - index.toLong() * chunkSize)
                    } else chunkSize.toLong()
                    if (expected <= 0) return@forEachIndexed
                    val frameLen = 12 + expected.toInt() + 16
                    if (payload.size < frameLen) {
                        throw SquidApiException("v4 chunk $index is incomplete")
                    }
                    val iv = payload.copyOfRange(0, 12)
                    val cipher = payload.copyOfRange(12, frameLen)
                    val aad = "e2e-v4|$cryptoUser|${v4.fileId}|$saltB64|1|$index|$totalChunks"
                        .encodeToByteArray()
                    val plain = AesGcm.decrypt(key!!, iv, cipher, aad)
                        ?: throw SquidApiException("v4 chunk $index failed authentication")
                    writer.write(plain)
                    onProgress(0.05f + (position + 1f) / selected.size * 0.9f)
                }
                writer.close()
                onProgress(1f)
                return writer.path
            } catch (e: Exception) {
                runCatching { writer.close() }
                deleteLocalFile(writer.path)
                throw e
            } finally {
                key?.fill(0)
                master.fill(0)
            }
        }

        val keyText = resolveKey(config, session, file, meta)
        val target = maxChunks?.coerceAtLeast(1)?.let { minOf(it, meta.chunks.size) } ?: meta.chunks.size
        val selected = meta.chunks.take(target)
        val writer = CacheFileWriter(cacheName)
        try {
            selected.forEachIndexed { position, chunk ->
                val plain = decryptChunk(fetchChunk(config, session, chunk), keyText)
                writer.write(plain)
                onProgress(0.05f + (position + 1f) / selected.size * 0.9f)
            }
            writer.close()
            onProgress(1f)
            return writer.path
        } catch (e: Exception) {
            runCatching { writer.close() }
            deleteLocalFile(writer.path)
            throw e
        }
    }

    /**
     * Downloads one file through a public share. The share page never holds a
     * session; the BFF releases the chunk index only after re-running the
     * share guard, and the cluster signs each object for [shareId].
     */
    suspend fun downloadShared(
        config: SquidConfig,
        item: PublicShareDownload,
        shareId: String,
        password: String? = null,
        country: String? = null,
        onProgress: (Float) -> Unit = {}
    ): ByteArray {
        val file = FileItem(
            id = item.fileId,
            name = item.fileName,
            type = item.fileType,
            sizeBytes = item.fileSize,
            storagePath = item.storagePath,
            encryptionKey = item.encryptionKey,
            tags = item.tags
        )
        val meta = parse(file)
        if (meta == null) return downloadSharedRaw(config, item, shareId, password, country, onProgress)
        if (meta.v4 != null) {
            val marker = item.encryptionKey
            val explicit = if (marker.startsWith("v4k:")) base64UrlDecode(marker.removePrefix("v4k:")) else null
            // Shares created before the native v4 share flow carry the literal
            // `e2e_v4` label. The owner's own device can still open its own
            // link while the vault is unlocked.
            val key = explicit ?: VaultSession.masterCopy()?.let { master ->
                try { deriveV4FileKey(master, meta.v4) } finally { master.fill(0) }
            } ?: throw SquidApiException(
                "This link does not contain the file key. Ask the owner to share it again from the latest SquidCloud app."
            )
            val sealed = ArrayList<ByteArray>(meta.chunks.size)
            meta.chunks.forEachIndexed { index, chunk ->
                sealed += fetchSharedChunk(config, chunk, shareId, password, country)
                onProgress((index + 1f) / meta.chunks.size * 0.9f)
            }
            return try {
                decryptV4WithKey(merge(sealed), key, meta.v4).also { onProgress(1f) }
            } finally {
                key.fill(0)
            }
        }
        val key = listOf(item.encryptionKey, meta.encryptionKey)
            .firstOrNull { it.isNotBlank() && it != V4_LABEL && it != "managed_key" && !it.startsWith("sha256:") }
            ?: throw SquidApiException("The owner's file key is not included in this share.")
        val target = meta.chunks
        if (target.isEmpty()) throw SquidApiException("This share has no downloadable chunks.")
        val out = ArrayList<ByteArray>(target.size)
        target.forEachIndexed { index, chunk ->
            val encrypted = fetchSharedChunk(config, chunk, shareId, password, country)
            out += decryptChunk(encrypted, key)
            onProgress((index + 1f) / target.size)
        }
        onProgress(1f)
        return merge(out)
    }

    private suspend fun downloadSharedRaw(
        config: SquidConfig,
        item: PublicShareDownload,
        shareId: String,
        password: String?,
        country: String?,
        onProgress: (Float) -> Unit
    ): ByteArray {
        if (item.storagePath.isBlank()) throw SquidApiException("This share has no storage location.")
        if (item.storagePath.startsWith("tebi_external") || item.storagePath == "sde") {
            throw SquidApiException("This legacy share can only be downloaded from the web.")
        }
        val body = buildJsonObject {
            put("action", "download")
            put("path", item.storagePath)
            put("repo", "b2")
            put("shareId", shareId)
            password?.takeIf { it.isNotBlank() }?.let { put("password", it) }
            country?.takeIf { it.isNotBlank() }?.let { put("country", it) }
        }.toString()
        val res = HttpTransport.execute(
            HttpRequest(
                "POST", "${config.supabaseUrl}/functions/v1/share-chunk",
                anonHeaders(config), body
            )
        )
        if (res.statusCode in 200..299) {
            onProgress(0.4f)
            val url = parseUrl(res.body)
            val bytes = getBytesAnon(url)
            onProgress(1f)
            return bytes
        }
        // Raw objects migrated into the Supabase files bucket.
        val bytes = getBytesAnon(storageObjectUrl(config, item.storagePath), config)
        onProgress(1f)
        return bytes
    }

    private suspend fun fetchSharedChunk(
        config: SquidConfig,
        chunk: Chunk,
        shareId: String,
        password: String?,
        country: String?
    ): ByteArray {
        if (chunk.path.isBlank()) throw SquidApiException("This file is missing a chunk location.")
        if (chunk.providerId != null) {
            val res = HttpTransport.execute(
                HttpRequest(
                    "POST", "${config.supabaseUrl}/functions/v1/s3-storage",
                    anonHeaders(config),
                    buildJsonObject {
                        put("action", "get-download-url")
                        put("providerId", chunk.providerId)
                        put("path", chunk.path)
                        put("shareId", shareId)
                    }.toString()
                )
            )
            if (res.statusCode !in 200..299) throw SquidApiException("Storage refused this chunk (${res.statusCode})", res.statusCode)
            return getBytesAnon(parseUrl(res.body))
        }
        if (chunk.repo == "supabase") {
            return getBytesAnon(storageObjectUrl(config, chunk.path), config)
        }
        val body = buildJsonObject {
            put("action", "download")
            put("path", chunk.path)
            put("repo", chunk.repo ?: "b2")
            chunk.clusterId?.takeIf { it.isNotBlank() }?.let { put("clusterId", it) }
            chunk.bucket?.takeIf { it.isNotBlank() }?.let { put("bucket", it) }
            put("shareId", shareId)
            password?.takeIf { it.isNotBlank() }?.let { put("password", it) }
            country?.takeIf { it.isNotBlank() }?.let { put("country", it) }
        }.toString()
        val res = HttpTransport.execute(
            HttpRequest(
                "POST", "${config.supabaseUrl}/functions/v1/share-chunk",
                anonHeaders(config), body
            )
        )
        if (res.statusCode !in 200..299) {
            val message = runCatching {
                json.parseToJsonElement(res.body).jsonObject["error"]?.jsonPrimitive?.contentOrNull
            }.getOrNull()
            throw SquidApiException(message ?: "Storage refused this chunk (${res.statusCode})", res.statusCode)
        }
        val root = runCatching { json.parseToJsonElement(res.body).jsonObject }.getOrNull()
        val content = root?.get("content")?.jsonPrimitive?.contentOrNull
        if (!content.isNullOrBlank()) return base64UrlDecode(content)
        return getBytesAnon(parseUrl(res.body))
    }

    private fun anonHeaders(config: SquidConfig) = mapOf(
        "apikey" to config.anonKey,
        "Authorization" to "Bearer ${config.anonKey}",
        "Content-Type" to "application/json"
    )

    private suspend fun getBytesAnon(url: String, config: SquidConfig? = null): ByteArray {
        val headers = if (config != null) mapOf(
            "apikey" to config.anonKey,
            "Authorization" to "Bearer ${config.anonKey}"
        ) else emptyMap()
        val res = HttpTransport.execute(HttpRequest("GET", url, headers))
        if (res.statusCode !in 200..299) {
            throw SquidApiException("Storage refused this file (HTTP ${res.statusCode})", res.statusCode)
        }
        return res.bodyBytes ?: res.body.toByteArray(Charsets.UTF_8)
    }

    /**
     * Opens a random-access stream over the encrypted chunks. The player asks
     * for byte ranges; only the covering 1 MiB chunks are fetched and
     * decrypted. A tiny FIFO keeps the current play window in memory.
     */
    suspend fun openStream(
        config: SquidConfig,
        session: AuthSession,
        file: FileItem
    ): MediaStream {
        val meta = parse(file) ?: throw SquidApiException("This file has no streaming metadata")
        if (meta.chunks.isEmpty()) throw SquidApiException("This file has no chunks")

        if (meta.v4 != null) {
            val v4 = meta.v4
            val firstChunk = meta.chunks.first()
            val first = fetchChunk(config, session, firstChunk)
            val chunked = first.size >= 3 && first[0] == 0x52.toByte() &&
                first[1] == 0x45.toByte() && first[2] == 0x05.toByte()
            if (!chunked) {
                throw SquidApiException("This v4 file uses the legacy single-frame seal")
            }
            val headerSize = 43
            if (first.size < headerSize) throw SquidApiException("Incomplete v4 header")
            val salt = first.copyOfRange(3, 35)
            val chunkSize = u32le(first, 35)
            val totalChunks = u32le(first, 39)
            if (chunkSize <= 0 || totalChunks <= 0) throw SquidApiException("Invalid v4 header")
            val cryptoUser = v4.userId.orEmpty()
            val saltB64 = base64Encode(salt)
            val master = VaultSession.masterCopy()
                ?: throw SquidApiException("Unlock your vault to view this file")
            val key = try {
                hkdfSha256(
                    master, salt,
                    "squidcloud/e2e-v4/file|$cryptoUser|${v4.fileId}".encodeToByteArray(), 32
                )
            } finally {
                master.fill(0)
            }
            val length = when {
                v4.originalSize > 0 -> v4.originalSize
                meta.fileSize > 0 -> meta.fileSize
                else -> chunkSize.toLong() * totalChunks
            }
            val cache = mutableMapOf<Int, ByteArray>()
            val order = ArrayDeque<Int>()
            var cacheBytes = 0L
            val mutex = Mutex()

            fun remember(index: Int, bytes: ByteArray) {
                cache[index] = bytes
                order.addLast(index)
                cacheBytes += bytes.size
                while (order.size > 1 && cacheBytes > 12L * 1024 * 1024) {
                    val evicted = order.removeFirst()
                    cacheBytes -= cache.remove(evicted)?.size ?: 0
                }
            }

            suspend fun load(index: Int): ByteArray {
                cache[index]?.let { return it }
                val raw = if (index == 0) first else {
                    val chunk = meta.chunks.firstOrNull { it.index == index }
                        ?: throw SquidApiException("Missing v4 chunk $index")
                    fetchChunk(config, session, chunk)
                }
                val payload = if (index == 0) raw.copyOfRange(headerSize, raw.size) else raw
                val expected = minOf(chunkSize.toLong(), length - index.toLong() * chunkSize)
                if (expected <= 0) throw SquidApiException("v4 chunk $index is outside the file")
                val frameLen = 12 + expected.toInt() + 16
                if (payload.size < frameLen) throw SquidApiException("v4 chunk $index is incomplete")
                val iv = payload.copyOfRange(0, 12)
                val cipher = payload.copyOfRange(12, frameLen)
                val aad = "e2e-v4|$cryptoUser|${v4.fileId}|$saltB64|1|$index|$totalChunks"
                    .encodeToByteArray()
                val plain = AesGcm.decrypt(key, iv, cipher, aad)
                    ?: throw SquidApiException("v4 chunk $index failed authentication")
                remember(index, plain)
                return plain
            }

            return MediaStream(
                length = length,
                reader = { offset, size ->
                    mutex.withLock {
                        val out = ByteArray(size)
                        var written = 0
                        var position = offset
                        while (written < size && position < length) {
                            val index = (position / chunkSize).toInt()
                            if (index >= totalChunks) break
                            val plain = load(index)
                            val inside = (position - index.toLong() * chunkSize).toInt()
                            if (inside >= plain.size) break
                            val take = minOf(size - written, plain.size - inside)
                            plain.copyInto(out, written, inside, inside + take)
                            written += take
                            position += take
                        }
                        if (written == 0) null else if (written == size) out else out.copyOf(written)
                    }
                },
                closer = {}
            )
        }

        val keyText = resolveKey(config, session, file, meta)
        val count = meta.chunks.size
        val firstOffset = meta.chunks.getOrNull(0)?.offset
        val secondOffset = meta.chunks.getOrNull(1)?.offset
        val chunkSize = when {
            firstOffset != null && secondOffset != null && secondOffset > firstOffset ->
                secondOffset - firstOffset
            meta.chunks.firstOrNull()?.size?.let { it > 0 } == true ->
                meta.chunks.first().size!!
            meta.fileSize > 0 -> ((meta.fileSize + count - 1) / count).coerceAtLeast(1)
            else -> 1L
        }
        val length = when {
            meta.fileSize > 0 -> meta.fileSize
            file.sizeBytes > 0 -> file.sizeBytes
            else -> chunkSize * count
        }
        val starts = LongArray(count) { i -> meta.chunks[i].offset ?: (i * chunkSize) }
        val cache = mutableMapOf<Int, ByteArray>()
        val order = ArrayDeque<Int>()
        var cacheBytes = 0L
        val mutex = Mutex()

        fun remember(index: Int, bytes: ByteArray) {
            cache[index] = bytes
            order.addLast(index)
            cacheBytes += bytes.size
            while (order.size > 1 && cacheBytes > 12L * 1024 * 1024) {
                val evicted = order.removeFirst()
                cacheBytes -= cache.remove(evicted)?.size ?: 0
            }
        }

        suspend fun load(position: Int): ByteArray {
            cache[position]?.let { return it }
            val plain = decryptChunk(fetchChunk(config, session, meta.chunks[position]), keyText)
            remember(position, plain)
            return plain
        }

        fun positionFor(offset: Long): Int {
            var low = 0
            var high = count - 1
            while (low < high) {
                val mid = (low + high + 1) / 2
                if (starts[mid] <= offset) low = mid else high = mid - 1
            }
            return low
        }

        return MediaStream(
            length = length,
            reader = { offset, size ->
                mutex.withLock {
                    val out = ByteArray(size)
                    var written = 0
                    var position = offset
                    while (written < size && position < length) {
                        val index = positionFor(position)
                        val plain = load(index)
                        val inside = (position - starts[index]).toInt()
                        if (inside >= plain.size) break
                        val take = minOf(size - written, plain.size - inside)
                        plain.copyInto(out, written, inside, inside + take)
                        written += take
                        position += take
                    }
                    if (written == 0) null else if (written == size) out else out.copyOf(written)
                }
            },
            closer = {}
        )
    }

    /** Same v4 writer as `src/lib/e2e-v4-upload.ts` + `uploadFileWithRes54`. */
    suspend fun uploadBytes(
        config: SquidConfig,
        session: AuthSession,
        name: String,
        mime: String,
        bytes: ByteArray,
        parentFolder: String?,
        workspaceId: String?,
        onProgress: (Int) -> Unit
    ): FileItem {
        if (bytes.isEmpty()) throw SquidApiException("File is empty")
        return upload(
            config, session, name, mime, bytes.size.toLong(), parentFolder, workspaceId, onProgress,
            read = { offset, length ->
                val start = offset.toInt().coerceIn(0, bytes.size)
                val end = (start + length).coerceAtMost(bytes.size)
                if (end <= start) null else bytes.copyOfRange(start, end)
            },
            sha256 = { sha256Hex(bytes) }
        )
    }

    suspend fun uploadUri(
        config: SquidConfig,
        session: AuthSession,
        name: String,
        mime: String,
        sizeBytes: Long,
        uri: String,
        parentFolder: String?,
        workspaceId: String?,
        onProgress: (Int) -> Unit
    ): FileItem {
        if (sizeBytes <= 0) throw SquidApiException("File is empty")
        return upload(
            config, session, name, mime, sizeBytes, parentFolder, workspaceId, onProgress,
            read = { offset, length -> readUriChunk(uri, offset, length) },
            sha256 = { if (sizeBytes <= 64L * 1024 * 1024) sha256Uri(uri) else null }
        )
    }

    private suspend fun upload(
        config: SquidConfig,
        session: AuthSession,
        name: String,
        mime: String,
        originalSize: Long,
        parentFolder: String?,
        workspaceId: String?,
        onProgress: (Int) -> Unit,
        read: suspend (offset: Long, length: Int) -> ByteArray?,
        sha256: suspend () -> String?
    ): FileItem {
        if (originalSize <= 0) throw SquidApiException("File is empty")
        if (originalSize > MAX_UPLOAD_BYTES) {
            throw SquidApiException("Files over ${MAX_UPLOAD_BYTES / (1024 * 1024)} MB need the web uploader")
        }
        val master = VaultSession.masterCopy()
            ?: throw SquidApiException("Unlock your vault before uploading")
        val fileId = uuidV4()
        val salt = randomBytes(32)
        val saltB64 = base64Encode(salt)
        val plainChunk = 1024 * 1024
        val totalChunks = ((originalSize + plainChunk - 1) / plainChunk).toInt()
        if (totalChunks <= 0) throw SquidApiException("File is empty")
        val fileKey = hkdfSha256(
            master, salt,
            "squidcloud/e2e-v4/file|${session.userId}|$fileId".encodeToByteArray(), 32
        )
        master.fill(0)
        val header = ByteArray(43).also {
            it[0] = 0x52; it[1] = 0x45; it[2] = 0x05
            salt.copyInto(it, 3)
            putU32le(it, 35, plainChunk)
            putU32le(it, 39, totalChunks)
        }
        val safeMime = mime.ifBlank { mimeTypeForName(name) }
        val sha = runCatching { sha256() }.getOrNull()
        val magicBytes = runCatching { read(0, 16) }.getOrNull()
            ?.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        onProgress(1)
        val screening = screenUpload(config, session, name, originalSize, safeMime, magicBytes, sha)
        onProgress(4)
        val paths = (0 until totalChunks).map { index ->
            val chunkId = "res54_${nowEpochMs().toString(36)}_${randomBytes(5).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }}_$index"
            if (workspaceId.isNullOrBlank()) "${session.userId}/$chunkId.bin"
            else "${session.userId}/$workspaceId/$chunkId.bin"
        }
        val signed = signUploadUrls(config, session, paths, originalSize, screening)
        val byIndex = signed.associateBy { it.index }.toMutableMap()
        if (byIndex.size != totalChunks) throw SquidApiException("Storage did not sign every upload chunk")

        try {
            for (index in 0 until totalChunks) {
                val start = index.toLong() * plainChunk
                val plainLen = minOf(plainChunk.toLong(), originalSize - start).toInt()
                val plain = read(start, plainLen)
                    ?: throw SquidApiException("Could not read $name")
                if (plain.size != plainLen) throw SquidApiException("Could not read $name")
                val aad = "e2e-v4|${session.userId}|$fileId|$saltB64|1|$index|$totalChunks".encodeToByteArray()
                val iv = randomBytes(12)
                val cipher = AesGcm.encrypt(fileKey, iv, plain, aad)
                val frame = ByteArray(12 + cipher.size)
                iv.copyInto(frame, 0)
                cipher.copyInto(frame, 12)
                val payload = if (index == 0) {
                    ByteArray(header.size + frame.size).also {
                        header.copyInto(it, 0)
                        frame.copyInto(it, header.size)
                    }
                } else frame
                putChunkWithRecovery(
                    config, session, index, payload, paths, originalSize, screening, byIndex
                )
                onProgress(5 + ((index + 1) * 85 / totalChunks))
            }
        } finally {
            fileKey.fill(0)
        }

        onProgress(92)
        val metadata = buildJsonObject {
            put("fileName", name)
            put("fileType", safeMime)
            put("fileSize", originalSize)
            put("created", nowIsoUtc())
            put("previewAvailable", true)
            put("encryptionKey", V4_LABEL)
            put("chunks", buildJsonArray {
                for (index in 0 until totalChunks) {
                    val info = byIndex[index] ?: continue
                    add(buildJsonObject {
                        put("index", index)
                        put("path", info.path)
                        put("repo", "b2")
                        if (info.providerId.isNotBlank()) {
                            put("providerId", info.providerId)
                        } else {
                            put("clusterId", info.clusterId)
                            put("bucket", info.bucket)
                        }
                    })
                }
            })
            put("v4", buildJsonObject {
                put("fileId", fileId)
                put("saltB64", saltB64)
                put("userId", session.userId)
                put("originalSize", originalSize)
                put("originalName", name)
                put("originalType", safeMime)
                put("version", 4)
                put("chunkSize", plainChunk)
                put("totalChunks", totalChunks)
            })
        }.toString()

        val row = buildJsonObject {
            put("name", name)
            put("type", safeMime)
            put("size", originalSize)
            put("storage_path", "res54_distributed")
            put("user_id", session.userId)
            put("encrypted", true)
            put("shared", false)
            put("encryption_key", V4_LABEL)
            put("swk_manifest_hash", screening.manifestHash)
            put("swk_decision", screening.decision)
            put("swk_scanned_at", nowIsoUtc())
            put("tags", buildJsonArray { add(JsonPrimitive(metadata)) })
            put("processor", "res54")
            if (!workspaceId.isNullOrBlank()) put("workspace_id", workspaceId)
            if (parentFolder.isNullOrBlank()) put("parent_folder", JsonNull) else put("parent_folder", parentFolder)
        }.toString()
        val created = runCatching {
            http(
                config, session,
                HttpRequest(
                    "POST", "${config.supabaseUrl}/rest/v1/files",
                    jsonHeaders(config, session) + ("Prefer" to "return=representation"),
                    row
                )
            )
        }.getOrNull()
        val inserted = created?.let { res ->
            runCatching {
                json.parseToJsonElement(res.body).jsonArray.firstOrNull()?.jsonObject
            }.getOrNull()
        }
        // The web uploader falls back to this RPC when PostgREST rejects the
        // direct insert (workspace defaults / generated columns). Keep the
        // same path here so a schema change cannot strand uploaded chunks.
        val fileObj = inserted ?: run {
            val rpc = buildJsonObject {
                put("p_name", name)
                put("p_type", safeMime)
                put("p_size", originalSize)
                put("p_storage_path", "res54_distributed")
                put("p_user_id", session.userId)
                put("p_encrypted", true)
                put("p_encryption_key", V4_LABEL)
                put("p_metadata", metadata)
            }.toString()
            val res = http(
                config, session,
                HttpRequest(
                    "POST", "${config.supabaseUrl}/rest/v1/rpc/create_file_record",
                    jsonHeaders(config, session), rpc
                )
            )
            runCatching { json.parseToJsonElement(res.body).jsonObject }.getOrNull()
                ?: throw SquidApiException("File uploaded but its record could not be created")
        }
        if (fileObj["id"] == null) {
            throw SquidApiException("File uploaded but its record could not be created")
        }
        onProgress(100)
        return FileItem(
            id = fileObj.str("id"),
            name = fileObj.str("name").ifBlank { name },
            type = fileObj.str("type").ifBlank { safeMime },
            sizeBytes = fileObj.prim("size")?.contentOrNull?.toLongOrNull() ?: originalSize,
            createdAt = fileObj.str("created_at"),
            parentFolder = parentFolder?.takeIf { it.isNotBlank() },
            encrypted = true,
            isFolder = false
        )
    }

    private data class SignedChunk(
        val index: Int,
        val path: String,
        val uploadUrl: String,
        val clusterId: String,
        val bucket: String,
        val providerId: String
    )

    private data class Screening(val token: String, val manifestHash: String, val decision: String)

    private suspend fun screenUpload(
        config: SquidConfig,
        session: AuthSession,
        name: String,
        size: Long,
        mime: String,
        magicHex: String?,
        sha: String?
    ): Screening {
        val ext = name.substringAfterLast('.', "").lowercase()
        val slim = buildJsonObject {
            put("v", "swk_manifest_v1")
            put("n", name.take(255).lowercase())
            put("s", size)
            put("mt", mime.lowercase())
            put("e", ext)
            put("mg", magicHex?.lowercase().orEmpty())
            put("h", sha?.lowercase().orEmpty())
        }
        val manifestHash = sha256Hex(slim.toString())
        val manifest = buildJsonObject {
            put("manifest_version", "swk_manifest_v1")
            put("filename", name.take(255))
            put("size_bytes", size)
            put("declared_mime", mime)
            put("extension", ext)
            if (magicHex != null) put("magic_bytes", magicHex) else put("magic_bytes", JsonNull)
            put("sniffed_mime", JsonNull)
            put("width", JsonNull)
            put("height", JsonNull)
            put("duration_sec", JsonNull)
            put("codec", JsonNull)
            put("exif_software", JsonNull)
            put("id3_artist", JsonNull)
            put("id3_title", JsonNull)
            if (sha != null) put("sha256_plaintext", sha) else put("sha256_plaintext", JsonNull)
            put("phash", JsonNull)
            put("audio_fingerprint", JsonNull)
            put("archive_entries", JsonNull)
            put("doc_author", JsonNull)
            put("doc_producer", JsonNull)
            put("macro_enabled", JsonNull)
        }
        val body = buildJsonObject {
            put("action", "scan")
            put("manifest", manifest)
        }.toString()
        val res = http(
            config, session,
            HttpRequest(
                "POST", "${config.supabaseUrl}/functions/v1/kza-swk",
                jsonHeaders(config, session), body
            )
        )
        val root = json.parseToJsonElement(res.body).jsonObject
        val token = root.str("token")
        val decision = root.str("decision")
        if (token.isBlank() || decision == "reject") {
            val reasons = (root["reasons"] as? JsonArray).orEmpty().mapNotNull {
                (it as? JsonObject)?.str("message")?.takeIf { m -> m.isNotBlank() }
            }
            throw SquidApiException(reasons.firstOrNull() ?: "S-Hawk blocked this upload")
        }
        // Trust the server's canonical hash. Recomputing it from a Kotlin
        // JSON string can drift (number/escape formatting) and the cluster
        // mints only URL batches whose token hash matches exactly.
        val canonicalHash = root.str("manifest_hash").ifBlank { manifestHash }
        return Screening(token, canonicalHash, decision.ifBlank { "allow" })
    }

    private suspend fun signUploadUrls(
        config: SquidConfig,
        session: AuthSession,
        paths: List<String>,
        totalSize: Long,
        screening: Screening
    ): List<SignedChunk> {
        val body = buildJsonObject {
            put("action", "get-upload-urls")
            put("userId", session.userId)
            put("totalSize", totalSize)
            put("swkToken", screening.token)
            put("swkManifestHash", screening.manifestHash)
            put("chunks", buildJsonArray {
                paths.forEachIndexed { index, path ->
                    add(buildJsonObject { put("path", path); put("index", index) })
                }
            })
        }.toString()
        val res = http(
            config, session,
            HttpRequest(
                "POST", "${config.supabaseUrl}/functions/v1/squidcloud-cluster",
                jsonHeaders(config, session), body
            )
        )
        val urls = json.parseToJsonElement(res.body).jsonObject["urls"] as? JsonArray
            ?: throw SquidApiException("Storage did not return upload URLs")
        return urls.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val index = o.prim("index")?.contentOrNull?.toIntOrNull() ?: return@mapNotNull null
            val url = o.str("uploadUrl").ifBlank { o.str("upload_url") }
            if (url.isBlank()) return@mapNotNull null
            SignedChunk(
                index = index,
                path = o.str("path").ifBlank { paths.getOrNull(index).orEmpty() },
                uploadUrl = url,
                clusterId = o.str("clusterId").ifBlank { o.str("cluster_id") },
                bucket = o.str("bucket"),
                providerId = o.str("providerId").ifBlank { o.str("provider_id") }
            )
        }.sortedBy { it.index }
    }

    private suspend fun putChunkWithRecovery(
        config: SquidConfig,
        session: AuthSession,
        index: Int,
        payload: ByteArray,
        paths: List<String>,
        totalSize: Long,
        screening: Screening,
        byIndex: MutableMap<Int, SignedChunk>
    ) {
        var last: SquidApiException? = null
        repeat(4) { attempt ->
            val target = byIndex[index]
                ?: throw SquidApiException("Missing upload URL for chunk $index")
            val res = HttpTransport.execute(
                HttpRequest("PUT", target.uploadUrl, mapOf("Content-Type" to "application/octet-stream"), bodyBytes = payload)
            )
            if (res.statusCode in 200..299) return
            last = SquidApiException("Upload chunk $index failed (${res.statusCode})", res.statusCode)
            if (attempt == 3) return@repeat
            if (res.statusCode in 400..403) {
                val fresh = runCatching { signUploadUrls(config, session, paths, totalSize, screening) }
                    .getOrNull()
                if (!fresh.isNullOrEmpty()) {
                    byIndex.clear()
                    fresh.forEach { byIndex[it.index] = it }
                }
            }
            kotlinx.coroutines.delay(400L * (attempt + 1))
        }
        throw last ?: SquidApiException("Upload chunk $index failed")
    }

    private fun putU32le(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value and 0xFF).toByte()
        bytes[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        bytes[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        bytes[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    private const val MAX_UPLOAD_BYTES = 150L * 1024 * 1024

    private suspend fun resolveKey(
        config: SquidConfig,
        session: AuthSession,
        file: FileItem,
        meta: Meta
    ): String {
        val raw = meta.encryptionKey.ifBlank { file.encryptionKey }
        if (raw == V4_LABEL) throw SquidApiException("This v4 file has no vault metadata")
        if (raw.startsWith("sha256:") || raw == "byok_encrypted" || raw == "byok_protected") {
            throw SquidApiException("This file uses a BYOK key. Enter it on the web dashboard to preview.")
        }
        if (raw.isNotBlank() && raw != "managed_key") return raw
        val res = http(
            config, session,
            HttpRequest(
                "POST", "${config.supabaseUrl}/functions/v1/file-key",
                jsonHeaders(config, session), """{"fileId":"${file.id}"}"""
            )
        )
        val key = runCatching {
            json.parseToJsonElement(res.body).jsonObject["key"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()
        if (key.isNullOrBlank()) throw SquidApiException("This file's key is not available")
        return key
    }

    private suspend fun fetchChunks(
        config: SquidConfig,
        session: AuthSession,
        chunks: List<Chunk>,
        from: Float,
        to: Float,
        onProgress: (Float) -> Unit
    ): List<ByteArray> {
        val out = ArrayList<ByteArray>(chunks.size)
        for ((i, chunk) in chunks.withIndex()) {
            out += fetchChunk(config, session, chunk)
            onProgress(from + (i + 1f) / chunks.size * (to - from))
        }
        return out
    }

    private fun merge(parts: List<ByteArray>): ByteArray {
        val total = parts.sumOf { it.size }
        val merged = ByteArray(total)
        var offset = 0
        for (part in parts) {
            part.copyInto(merged, offset)
            offset += part.size
        }
        return merged
    }

    private suspend fun fetchChunk(config: SquidConfig, session: AuthSession, chunk: Chunk): ByteArray {
        if (chunk.path.isBlank()) throw SquidApiException("This file is missing a chunk location")
        if (chunk.providerId != null) {
            val res = http(
                config, session,
                HttpRequest(
                    "POST", "${config.supabaseUrl}/functions/v1/s3-storage",
                    jsonHeaders(config, session),
                    """{"action":"get-download-url","providerId":"${chunk.providerId}","path":"${escape(chunk.path)}"}"""
                )
            )
            return getBytes(parseUrl(res.body))
        }
        if (chunk.repo == "supabase") {
            val url = storageObjectUrl(config, chunk.path)
            return getBytes(url, session, config)
        }
        if (chunk.repo != null && chunk.repo != "b2" && chunk.repo.isNotBlank()) {
            val body = buildString {
                append("""{"action":"download","path":""").append('"').append(escape(chunk.path)).append('"')
                append(""","repo":"""").append(escape(chunk.repo)).append('"')
                append(""","userId":"""").append(session.userId).append('"')
                append('}')
            }
            val res = http(
                config, session,
                HttpRequest("POST", "${config.supabaseUrl}/functions/v1/squidcloud-cluster", jsonHeaders(config, session), body)
            )
            val root = runCatching { json.parseToJsonElement(res.body).jsonObject }.getOrNull()
                ?: throw SquidApiException("Storage did not return this chunk")
            val content = root["content"]?.jsonPrimitive?.contentOrNull
            return if (!content.isNullOrBlank()) base64UrlDecode(content) else getBytes(parseUrl(res.body))
        }
        val body = buildString {
            append("""{"action":"download","path":""").append('"').append(escape(chunk.path)).append('"')
            append(""","repo":"b2"""")
            if (!chunk.clusterId.isNullOrBlank()) append(""","clusterId":"""").append(escape(chunk.clusterId)).append('"')
            if (!chunk.bucket.isNullOrBlank()) append(""","bucket":"""").append(escape(chunk.bucket)).append('"')
            append(""","userId":"""").append(session.userId).append('"')
            append('}')
        }
        val res = http(
            config, session,
            HttpRequest("POST", "${config.supabaseUrl}/functions/v1/squidcloud-cluster", jsonHeaders(config, session), body)
        )
        return getBytes(parseUrl(res.body))
    }

    private suspend fun downloadRaw(
        config: SquidConfig,
        session: AuthSession,
        file: FileItem,
        onProgress: (Float) -> Unit
    ): ByteArray {
        if (file.storagePath.isBlank()) throw SquidApiException("This file has no storage location")
        if (file.storagePath == "sde" || file.processor == "sde") {
            throw SquidApiException(
                "This file is in the retired SDE network. Download it from the web dashboard; native downloads cannot read SDE chunks."
            )
        }
        if (file.storagePath == "tebi_external_encrypted") {
            throw SquidApiException("This legacy Tebi file is encrypted. Download it from the web dashboard.")
        }
        if (file.storagePath == "tebi_external") {
            val providerId = file.storageProviderId
            val objectKey = file.externalObjectKey
            if (providerId.isNullOrBlank() || objectKey.isNullOrBlank()) {
                throw SquidApiException("This Tebi file is missing its storage location.")
            }
            val body = buildJsonObject {
                put("action", "download")
                put("fileName", file.name)
                put("path", objectKey)
                put("providerId", providerId)
            }.toString()
            val res = http(
                config, session,
                HttpRequest(
                    "POST", "${config.supabaseUrl}/functions/v1/api-file-upload-tebi",
                    jsonHeaders(config, session), body
                )
            )
            val url = json.parseToJsonElement(res.body).jsonObject["downloadUrl"]
                ?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
                ?: throw SquidApiException("Storage did not return a download URL")
            onProgress(0.3f)
            val bytes = getBytes(url)
            onProgress(1f)
            return bytes
        }
        onProgress(0.3f)
        val bytes = getBytes(storageObjectUrl(config, file.storagePath), session, config)
        onProgress(1f)
        return bytes
    }

    private fun storageObjectUrl(config: SquidConfig, path: String): String =
        "${config.supabaseUrl}/storage/v1/object/files/${path.split('/').joinToString("/") { encode(it) }}"

    private suspend fun getBytes(url: String, session: AuthSession? = null, config: SquidConfig? = null): ByteArray {
        val headers = mutableMapOf<String, String>()
        if (session != null && config != null) {
            headers["apikey"] = config.anonKey
            headers["Authorization"] = "Bearer ${session.accessToken}"
        }
        val res = HttpTransport.execute(HttpRequest("GET", url, headers))
        if (res.statusCode !in 200..299) {
            throw SquidApiException("Storage refused this chunk (HTTP ${res.statusCode})", res.statusCode)
        }
        return res.bodyBytes ?: res.body.toByteArray(Charsets.UTF_8)
    }

    private suspend fun http(config: SquidConfig, session: AuthSession, request: HttpRequest): HttpResponse {
        val res = HttpTransport.execute(request)
        if (res.statusCode !in 200..299) {
            val msg = runCatching {
                val root = json.parseToJsonElement(res.body).jsonObject
                root["error"]?.jsonPrimitive?.contentOrNull
                    ?: root["msg"]?.jsonPrimitive?.contentOrNull
            }.getOrNull()
            throw SquidApiException(msg ?: "Storage request failed (${res.statusCode})", res.statusCode)
        }
        return res
    }

    private fun jsonHeaders(config: SquidConfig, session: AuthSession) = mapOf(
        "apikey" to config.anonKey,
        "Authorization" to "Bearer ${session.accessToken}",
        "Content-Type" to "application/json"
    )

    private fun parseUrl(body: String): String {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: throw SquidApiException("Storage did not return a download URL")
        return root["downloadUrl"]?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }
            ?: throw SquidApiException("Storage did not return a download URL")
    }

    private fun fromShape(parsed: JsonElement, file: FileItem): Meta? {
        val root = parsed as? JsonObject ?: run {
            val arr = parsed as? JsonArray ?: return null
            JsonObject(mapOf("chunks" to arr))
        }
        val container = (root["chunks"] as? JsonArray)?.let { root }
            ?: (root["metadata"] as? JsonObject)?.takeIf { it["chunks"] != null }
            ?: (root["chunkLocations"] as? JsonArray)?.let { JsonObject(mapOf("chunks" to it)) }
            ?: return null
        val rawChunks = container["chunks"] as? JsonArray ?: return null
        val chunks = rawChunks.mapIndexedNotNull { i, el ->
            val o = el as? JsonObject ?: return@mapIndexedNotNull null
            Chunk(
                index = o.prim("index")?.contentOrNull?.toIntOrNull() ?: i,
                path = o.str("path").ifBlank { o.str("key") },
                repo = o.str("repo").ifBlank { null },
                clusterId = o.str("clusterId").ifBlank { null },
                bucket = o.str("bucket").ifBlank { null },
                providerId = o.str("providerId").ifBlank { null },
                offset = o.prim("offset")?.contentOrNull?.toLongOrNull(),
                size = o.prim("size")?.contentOrNull?.toLongOrNull()
            )
        }.sortedBy { it.index }
        if (chunks.isEmpty()) return null
        val v4Obj = container["v4"] as? JsonObject ?: root["v4"] as? JsonObject
        val v4 = v4Obj?.let {
            val fileId = it.str("fileId")
            val salt = it.str("saltB64")
            if (fileId.isBlank() || salt.isBlank()) null else V4Meta(
                fileId = fileId,
                saltB64 = salt,
                userId = it.str("userId").ifBlank { file.userId }.ifBlank { null },
                originalSize = it.prim("originalSize")?.contentOrNull?.toLongOrNull() ?: 0L,
                originalType = it.str("originalType").ifBlank { file.type },
                chunkSize = it.prim("chunkSize")?.contentOrNull?.toIntOrNull() ?: 1024 * 1024,
                totalChunks = it.prim("totalChunks")?.contentOrNull?.toIntOrNull()
                    ?: (((it.prim("originalSize")?.contentOrNull?.toLongOrNull() ?: 0L) + 1024 * 1024 - 1) / (1024 * 1024)).toInt()
            )
        }
        return Meta(
            chunks = chunks,
            encryptionKey = container.str("encryptionKey").ifBlank { root.str("encryptionKey") }
                .ifBlank { file.encryptionKey },
            fileType = container.str("fileType").ifBlank { file.type },
            fileSize = container.prim("fileSize")?.contentOrNull?.toLongOrNull() ?: file.sizeBytes,
            v4 = v4
        )
    }

    private fun parseLoose(raw: String): JsonElement? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) return null
        runCatching { return json.parseToJsonElement(trimmed) }
        runCatching {
            val once = json.parseToJsonElement(trimmed).jsonPrimitive.contentOrNull ?: return null
            return json.parseToJsonElement(once)
        }
        return null
    }

    private fun decryptChunk(data: ByteArray, keyText: String): ByteArray {
        if (data.size < 8) throw SquidApiException("This file chunk is unreadable")
        if (data[0] == 0x52.toByte() && data[1] == 0x45.toByte() && data[2] == 0x03.toByte()) {
            throw SquidApiException("This v3 file needs the web client's v3 key")
        }
        val key = keyBytes(keyText)
        val headerLen = u32le(data, 0)
        if (headerLen in 8..512 && data.size > 4 + headerLen) {
            val header = runCatching {
                json.parseToJsonElement(data.copyOfRange(4, 4 + headerLen).decodeToString()).jsonObject
            }.getOrNull()
            if (header != null && (header.prim("chunks")?.contentOrNull?.toIntOrNull() ?: 0) > 0) {
                return decryptLarge(data, key, header)
            }
        }
        val aadLen = u32le(data, 0)
        if (aadLen >= 0 && aadLen <= data.size - 4 - 12 - 16) {
            val aad = data.copyOfRange(4, 4 + aadLen)
            val iv = data.copyOfRange(4 + aadLen, 4 + aadLen + 12)
            val cipher = data.copyOfRange(4 + aadLen + 12, data.size)
            AesGcm.decrypt(key, iv, cipher, aad)?.let { return it }
        }
        if (data.size > 12) {
            AesGcm.decrypt(key, data.copyOfRange(0, 12), data.copyOfRange(12, data.size))?.let { return it }
        }
        throw SquidApiException("Could not decrypt this file chunk")
    }

    private fun decryptLarge(data: ByteArray, key: ByteArray, header: JsonObject): ByteArray {
        val headerLen = u32le(data, 0)
        var offset = 4 + headerLen
        val totalSize = header.prim("totalSize")?.contentOrNull?.toLongOrNull() ?: 0L
        val chunks = header.prim("chunks")?.contentOrNull?.toIntOrNull() ?: 0
        val ivs = header["ivs"] as? JsonArray
        val singleIv = header["iv"] as? JsonArray
        val output = ByteArray(totalSize.toInt())
        var outOffset = 0
        for (i in 0 until chunks) {
            val ivArray = (ivs?.getOrNull(i) as? JsonArray) ?: singleIv ?: break
            val iv = ByteArray(ivArray.size) { (ivArray[it] as? JsonPrimitive)?.contentOrNull?.toInt()?.toByte() ?: 0 }
            if (offset + 4 > data.size) break
            val aadLen = u32le(data, offset); offset += 4
            if (offset + aadLen + 4 > data.size) break
            val aad = data.copyOfRange(offset, offset + aadLen); offset += aadLen
            val cipherLen = u32le(data, offset); offset += 4
            if (offset + cipherLen > data.size) break
            val cipher = data.copyOfRange(offset, offset + cipherLen); offset += cipherLen
            val plain = AesGcm.decrypt(key, iv, cipher, aad)
                ?: throw SquidApiException("Could not decrypt this file")
            plain.copyInto(output, outOffset)
            outOffset += plain.size
        }
        return output.copyOf(outOffset)
    }

    private fun decryptV4WithKey(sealed: ByteArray, key: ByteArray, meta: V4Meta): ByteArray {
        if (sealed.size < 3) throw SquidApiException("This shared file is empty")
        val chunked = sealed[0] == 0x52.toByte() && sealed[1] == 0x45.toByte() && sealed[2] == 0x05.toByte()
        val legacy = sealed[0] == 0x52.toByte() && sealed[1] == 0x45.toByte() && sealed[2] == 0x04.toByte()
        if (!chunked && !legacy) throw SquidApiException("This shared file is not sealed")
        val cryptoUser = meta.userId.orEmpty()
        if (chunked) {
            val headerSize = 3 + 32 + 4 + 4
            if (sealed.size < headerSize) throw SquidApiException("Incomplete shared file header")
            val salt = sealed.copyOfRange(3, 35)
            val chunkSize = u32le(sealed, 35)
            val totalChunks = u32le(sealed, 39)
            if (chunkSize <= 0 || totalChunks <= 0) throw SquidApiException("Invalid shared file header")
            val saltB64 = base64Encode(salt)
            val out = ArrayList<ByteArray>(totalChunks)
            var offset = headerSize
            for (index in 0 until totalChunks) {
                val expected = minOf(chunkSize.toLong(), meta.originalSize - index.toLong() * chunkSize)
                if (expected <= 0) break
                val frameLen = 12 + expected.toInt() + 16
                if (offset + frameLen > sealed.size) break
                val iv = sealed.copyOfRange(offset, offset + 12)
                val cipher = sealed.copyOfRange(offset + 12, offset + frameLen)
                val aad = "e2e-v4|$cryptoUser|${meta.fileId}|$saltB64|1|$index|$totalChunks"
                    .encodeToByteArray()
                out += AesGcm.decrypt(key, iv, cipher, aad)
                    ?: throw SquidApiException("Shared v4 chunk $index failed authentication")
                offset += frameLen
            }
            if (out.isEmpty()) throw SquidApiException("No complete v4 chunk in this shared file")
            return merge(out)
        }
        val salt = sealed.copyOfRange(3, 35)
        val iv = sealed.copyOfRange(35, 47)
        val cipher = sealed.copyOfRange(47, sealed.size)
        val aad = "e2e-v4|$cryptoUser|${meta.fileId}|${base64Encode(salt)}|1|0|1".encodeToByteArray()
        return AesGcm.decrypt(key, iv, cipher, aad)
            ?: throw SquidApiException("Shared v4 file failed authentication")
    }

    private fun decryptV4(sealed: ByteArray, master: ByteArray, meta: V4Meta): ByteArray {
        if (sealed.size < 3) throw SquidApiException("This v4 file is empty")
        val chunked = sealed[0] == 0x52.toByte() && sealed[1] == 0x45.toByte() && sealed[2] == 0x05.toByte()
        val legacy = sealed[0] == 0x52.toByte() && sealed[1] == 0x45.toByte() && sealed[2] == 0x04.toByte()
        if (!chunked && !legacy) throw SquidApiException("This v4 file is not sealed")
        val cryptoUser = meta.userId ?: ""
        if (chunked) {
            val headerSize = 3 + 32 + 4 + 4
            if (sealed.size < headerSize) throw SquidApiException("Incomplete v4 header")
            val salt = sealed.copyOfRange(3, 35)
            val chunkSize = u32le(sealed, 35)
            val totalChunks = u32le(sealed, 39)
            if (chunkSize <= 0 || totalChunks <= 0) throw SquidApiException("Invalid v4 header")
            val key = hkdfSha256(
                master, salt,
                "squidcloud/e2e-v4/file|$cryptoUser|${meta.fileId}".encodeToByteArray(), 32
            )
            val saltB64 = base64Encode(salt)
            val out = ArrayList<ByteArray>(totalChunks)
            var offset = headerSize
            for (index in 0 until totalChunks) {
                val expected = minOf(chunkSize.toLong(), meta.originalSize - index.toLong() * chunkSize)
                if (expected <= 0) break
                val frameLen = 12 + expected.toInt() + 16
                if (offset + frameLen > sealed.size) break
                val iv = sealed.copyOfRange(offset, offset + 12)
                val cipher = sealed.copyOfRange(offset + 12, offset + frameLen)
                val aad = "e2e-v4|$cryptoUser|${meta.fileId}|$saltB64|1|$index|$totalChunks"
                    .encodeToByteArray()
                val plain = AesGcm.decrypt(key, iv, cipher, aad)
                    ?: throw SquidApiException("v4 chunk $index failed authentication")
                out += plain
                offset += frameLen
            }
            key.fill(0)
            if (out.isEmpty()) throw SquidApiException("No complete v4 chunk in this file")
            return merge(out)
        }
        val salt = sealed.copyOfRange(3, 35)
        val iv = sealed.copyOfRange(35, 47)
        val cipher = sealed.copyOfRange(47, sealed.size)
        val key = hkdfSha256(
            master, salt,
            "squidcloud/e2e-v4/file|$cryptoUser|${meta.fileId}".encodeToByteArray(), 32
        )
        return try {
            val aad = "e2e-v4|$cryptoUser|${meta.fileId}|${base64Encode(salt)}|1|0|1".encodeToByteArray()
            AesGcm.decrypt(key, iv, cipher, aad) ?: throw SquidApiException("v4 file failed authentication")
        } finally {
            key.fill(0)
        }
    }

    private fun keyBytes(text: String): ByteArray =
        text.take(32).padEnd(32, '0').encodeToByteArray()

    private fun u32le(bytes: ByteArray, offset: Int): Int {
        if (offset + 4 > bytes.size) return -1
        return (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)
    }

    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun JsonObject.prim(key: String): JsonPrimitive? = this[key] as? JsonPrimitive

    private fun encode(value: String): String =
        value.replace("%", "%25").replace(" ", "%20").replace("&", "%26")

    private fun escape(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"")
}
