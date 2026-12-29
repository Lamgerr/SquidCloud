package live.squidcloud.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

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
        val providerId: String?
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
                providerId = o.str("providerId").ifBlank { null }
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
