package live.squidcloud.app.data

/**
 * The public share URL carries a 64-char secret in its fragment. The owner
 * wraps the file key with the first 32 characters of that secret so the BFF
 * never sees a usable key and the recipient can decrypt after the guard.
 *
 * Wire format (web: encryptData in src/lib/encryption.ts):
 *   u32le(aad length) | aad | iv(12) | AES-GCM ciphertext+tag
 * The key is the UTF-8 secret prefix padded with '0' to 32 bytes.
 */
internal fun wrapShareKey(rawKey: String, shareSecret: String): String {
    val key = shareKeyBytes(shareSecret)
    val aad = "res54-v2-${nowEpochMs()}".encodeToByteArray()
    val iv = randomBytes(12)
    val cipher = AesGcm.encrypt(key, iv, rawKey.encodeToByteArray(), aad)
    val combined = ByteArray(4 + aad.size + iv.size + cipher.size)
    combined[0] = (aad.size and 0xFF).toByte()
    combined[1] = ((aad.size ushr 8) and 0xFF).toByte()
    combined[2] = ((aad.size ushr 16) and 0xFF).toByte()
    combined[3] = ((aad.size ushr 24) and 0xFF).toByte()
    aad.copyInto(combined, 4)
    iv.copyInto(combined, 4 + aad.size)
    cipher.copyInto(combined, 4 + aad.size + iv.size)
    return base64Encode(combined)
}

/** True when [raw] is a `wrapShareKey` envelope rather than a usable key. */
internal fun isWrappedShareKey(raw: String): Boolean {
    val bytes = runCatching { base64UrlDecode(raw) }.getOrNull() ?: return false
    if (bytes.size < 4 + 12 + 16) return false
    val aadLen = (bytes[0].toInt() and 0xFF) or
        ((bytes[1].toInt() and 0xFF) shl 8) or
        ((bytes[2].toInt() and 0xFF) shl 16) or
        ((bytes[3].toInt() and 0xFF) shl 24)
    if (aadLen <= 0 || 4 + aadLen + 12 + 16 > bytes.size) return false
    return runCatching {
        bytes.copyOfRange(4, 4 + aadLen).decodeToString().startsWith("res54-v2-")
    }.getOrDefault(false)
}

internal fun unwrapShareKey(wrapped: String, shareSecret: String): String? {
    val bytes = runCatching { base64UrlDecode(wrapped) }.getOrNull() ?: return null
    if (bytes.size < 4 + 12 + 16) return null
    val aadLen = (bytes[0].toInt() and 0xFF) or
        ((bytes[1].toInt() and 0xFF) shl 8) or
        ((bytes[2].toInt() and 0xFF) shl 16) or
        ((bytes[3].toInt() and 0xFF) shl 24)
    if (aadLen <= 0 || 4 + aadLen + 12 + 16 > bytes.size) return null
    val aad = bytes.copyOfRange(4, 4 + aadLen)
    val iv = bytes.copyOfRange(4 + aadLen, 4 + aadLen + 12)
    val cipher = bytes.copyOfRange(4 + aadLen + 12, bytes.size)
    val plain = AesGcm.decrypt(shareKeyBytes(shareSecret), iv, cipher, aad) ?: return null
    return plain.decodeToString()
}

private fun shareKeyBytes(secret: String): ByteArray =
    secret.take(32).padEnd(32, '0').encodeToByteArray()
