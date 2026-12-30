package live.squidcloud.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Vault cryptography in pure Kotlin so the exact web formats work on
 * both platforms with no JS engine and no platform crypto guessing:
 *
 *  - Master-key wrapping: PBKDF2-HMAC-SHA256 → AES-256-GCM(raw wrap),
 *    iterations 600k at creation / 310k at rewrap (key-derivation.ts,
 *    master-key-rewrap.ts). Stored as "wrappedB64:ivB64" + salt/iterations.
 *  - Recovery master: BIP39 seed (PBKDF2-HMAC-SHA512, 2048, salt
 *    "mnemonic") first 32 bytes → HKDF-SHA256(salt = 32 zero bytes,
 *    info = "sq-v2/master") — zk/recovery-master.ts verbatim.
 *  - ZK vault key: PBKDF2-HMAC-SHA256, legacy salt `squidcloud-vault|<userId>`
 *    @310k, v2 random salt @600k (zk-vault-session.ts).
 *
 * AES-GCM here encrypts raw bytes only (forward cipher — GCM needs no
 * inverse cipher). S-box is generated, not table-copied.
 * Vectors: FIPS-197 AES-256 key 000102…1f / pt 00112233…ff →
 * 8ea2b7ca516745bfeafc49904b496089. GCM zero case (128-bit): zero key/IV,
 * 16 zero plaintext bytes → cea7403d4d606b6e074ec5d3baf39d18 +
 * tag d0d1c8a799996bf0265b98b5d48ab919.
 */
internal object AesGcm {
    private fun gfMul(a: Int, b: Int): Int {
        var r = 0
        var aa = a and 0xFF
        var bb = b
        while (bb != 0) {
            if (bb and 1 != 0) r = r xor aa
            val hi = aa and 0x80
            aa = (aa shl 1) and 0xFF
            if (hi != 0) aa = aa xor 0x1B
            bb = bb ushr 1
        }
        return r
    }

    private fun rotl8(v: Int, n: Int): Int = ((v shl n) or (v ushr (8 - n))) and 0xFF

    private val sbox: ByteArray = ByteArray(256) { i ->
        var inv = 0
        if (i != 0) {
            for (candidate in 1..255) {
                if (gfMul(i, candidate) == 1) {
                    inv = candidate
                    break
                }
            }
        }
        (inv xor rotl8(inv, 1) xor rotl8(inv, 2) xor rotl8(inv, 3) xor rotl8(inv, 4) xor 0x63).toByte()
    }

    private fun expandKey(key: ByteArray): Array<IntArray> {
        val nk = key.size / 4
        require(nk == 4 || nk == 6 || nk == 8) { "AES key must be 16, 24 or 32 bytes" }
        val nr = nk + 6
        val w = Array(4 * (nr + 1)) { IntArray(4) }
        for (i in 0 until nk) {
            for (j in 0 until 4) w[i][j] = key[4 * i + j].toInt() and 0xFF
        }
        var rcon = 1
        fun S(value: Int): Int = sbox[value and 0xFF].toInt() and 0xFF
        for (i in nk until w.size) {
            var t = w[i - 1].copyOf()
            if (i % nk == 0) {
                t = intArrayOf(
                    S(t[1]) xor rcon,
                    S(t[2]),
                    S(t[3]),
                    S(t[0])
                )
                rcon = gfMul(rcon, 2)
            } else if (nk > 6 && i % nk == 4) {
                t = IntArray(4) { S(t[it]) }
            }
            w[i] = IntArray(4) { w[i - nk][it] xor t[it] }
        }
        return w
    }

    private fun encryptBlock(words: Array<IntArray>, input: ByteArray): ByteArray {
        val nr = words.size / 4 - 1
        val state = input.copyOf(16)

        fun addRoundKey(round: Int) {
            for (c in 0 until 4) {
                for (r in 0 until 4) {
                    state[r + 4 * c] = (state[r + 4 * c].toInt() xor words[round * 4 + c][r]).toByte()
                }
            }
        }

        fun subBytes() {
            for (i in 0 until 16) state[i] = sbox[state[i].toInt() and 0xFF]
        }

        fun shiftRows() {
            val old = state.copyOf()
            for (r in 0 until 4) {
                for (c in 0 until 4) {
                    state[r + 4 * c] = old[r + 4 * ((c + r) % 4)]
                }
            }
        }

        fun mixColumns() {
            for (c in 0 until 4) {
                val a = IntArray(4) { state[it + 4 * c].toInt() and 0xFF }
                val x2 = IntArray(4) { gfMul(a[it], 2) }
                val x3 = IntArray(4) { x2[it] xor a[it] }
                state[0 + 4 * c] = (x2[0] xor x3[1] xor a[2] xor a[3]).toByte()
                state[1 + 4 * c] = (a[0] xor x2[1] xor x3[2] xor a[3]).toByte()
                state[2 + 4 * c] = (a[0] xor a[1] xor x2[2] xor x3[3]).toByte()
                state[3 + 4 * c] = (x3[0] xor a[1] xor a[2] xor x2[3]).toByte()
            }
        }

        addRoundKey(0)
        for (round in 1..nr) {
            subBytes()
            shiftRows()
            if (round < nr) mixColumns()
            addRoundKey(round)
        }
        return state
    }

    private fun ghashMul(x: ByteArray, h: ByteArray): ByteArray {
        val z = ByteArray(16)
        var v = h.copyOf()
        for (i in 0 until 16) {
            for (j in 7 downTo 0) {
                if ((x[i].toInt() shr j) and 1 == 1) {
                    for (k in 0 until 16) z[k] = (z[k].toInt() xor v[k].toInt()).toByte()
                }
                val lsb = v[15].toInt() and 1
                var carry = 0
                for (k in 0 until 16) {
                    val t = v[k].toInt() and 0xFF
                    v[k] = ((t ushr 1) or (carry shl 7)).toByte()
                    carry = t and 1
                }
                if (lsb == 1) v[0] = (v[0].toInt() xor 0xE1).toByte()
            }
        }
        return z
    }

    private fun ghash(words: Array<IntArray>, aad: ByteArray, ciphertext: ByteArray): ByteArray {
        val h = encryptBlock(words, ByteArray(16))
        var y = ByteArray(16)

        fun absorb(data: ByteArray) {
            var offset = 0
            while (offset < data.size) {
                val block = ByteArray(16)
                val take = minOf(16, data.size - offset)
                data.copyInto(block, 0, offset, offset + take)
                for (k in 0 until 16) block[k] = (block[k].toInt() xor y[k].toInt()).toByte()
                y = ghashMul(block, h)
                offset += take
            }
        }

        absorb(aad)
        absorb(ciphertext)
        val lenBlock = ByteArray(16)
        val aadBits = aad.size.toLong() * 8
        val cBits = ciphertext.size.toLong() * 8
        for (i in 0 until 8) {
            lenBlock[i] = (aadBits ushr (56 - 8 * i)).toByte()
            lenBlock[8 + i] = (cBits ushr (56 - 8 * i)).toByte()
        }
        for (k in 0 until 16) lenBlock[k] = (lenBlock[k].toInt() xor y[k].toInt()).toByte()
        return ghashMul(lenBlock, h)
    }

    private fun inc32(counter: ByteArray): ByteArray {
        val out = counter.copyOf()
        var carry = 1
        for (i in 15 downTo 12) {
            val v = (out[i].toInt() and 0xFF) + carry
            out[i] = (v and 0xFF).toByte()
            carry = if (v > 0xFF) 1 else 0
        }
        return out
    }

    private fun crypt(words: Array<IntArray>, j0: ByteArray, data: ByteArray): ByteArray {
        val out = ByteArray(data.size)
        var counter = j0
        var offset = 0
        while (offset < data.size) {
            counter = inc32(counter)
            val keystream = encryptBlock(words, counter)
            val take = minOf(16, data.size - offset)
            for (i in 0 until take) {
                out[offset + i] = (data[offset + i].toInt() xor keystream[i].toInt()).toByte()
            }
            offset += take
        }
        return out
    }

    fun encrypt(key: ByteArray, iv: ByteArray, plaintext: ByteArray, aad: ByteArray = ByteArray(0)): ByteArray {
        require(iv.size == 12) { "AES-GCM IV must be 12 bytes" }
        platformAesGcmEncrypt(key, iv, plaintext, aad)?.let { return it }
        val words = expandKey(key)
        val j0 = ByteArray(16)
        iv.copyInto(j0)
        j0[15] = 1
        val ciphertext = crypt(words, j0, plaintext)
        val s = ghash(words, aad, ciphertext)
        val ej0 = encryptBlock(words, j0)
        val tag = ByteArray(16) { (ej0[it].toInt() xor s[it].toInt()).toByte() }
        return ciphertext + tag
    }

    fun decrypt(key: ByteArray, iv: ByteArray, ciphertextAndTag: ByteArray, aad: ByteArray = ByteArray(0)): ByteArray? {
        if (ciphertextAndTag.size < 16) return null
        require(iv.size == 12) { "AES-GCM IV must be 12 bytes" }
        platformAesGcmDecrypt(key, iv, ciphertextAndTag, aad)?.let { return it }
        val words = expandKey(key)
        val j0 = ByteArray(16)
        iv.copyInto(j0)
        j0[15] = 1
        val ciphertext = ciphertextAndTag.copyOfRange(0, ciphertextAndTag.size - 16)
        val tag = ciphertextAndTag.copyOfRange(ciphertextAndTag.size - 16, ciphertextAndTag.size)
        val s = ghash(words, aad, ciphertext)
        val ej0 = encryptBlock(words, j0)
        var diff = 0
        for (i in 0 until 16) {
            diff = diff or (ej0[i].toInt() xor s[i].toInt() xor tag[i].toInt())
        }
        if (diff != 0) return null
        return crypt(words, j0, ciphertext)
    }
}

fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
    val prk = hmacSha256(salt, ikm)
    val out = mutableListOf<Byte>()
    var t = byteArrayOf()
    var counter = 1
    while (out.size < length) {
        t = hmacSha256(prk, t + info + byteArrayOf(counter.toByte()))
        out.addAll(t.toList())
        counter++
    }
    return out.toByteArray().copyOf(length)
}

/** zk/recovery-master.ts verbatim (no wordlist validation, as on web). */
fun masterFromRecoveryPhrase(phrase: String): ByteArray {
    val normalized = phrase.trim().lowercase().replace(Regex("\\s+"), " ")
    if (normalized.isEmpty()) throw SquidApiException("Recovery phrase required")
    val seed = pbkdf2Sha512(
        normalized.encodeToByteArray(),
        "mnemonic".encodeToByteArray(),
        2048,
        64
    )
    return try {
        hkdfSha256(
            seed.copyOfRange(0, 32),
            ByteArray(32),
            "sq-v2/master".encodeToByteArray(),
            32
        )
    } finally {
        seed.fill(0)
    }
}

/**
 * In-memory vault session (web: e2e-v4-session setV4Master + zk-vault-session).
 * Keys live only here; lock() zeroes and drops them. Never persisted.
 */
object VaultSession {
    private var master: ByteArray? = null
    private var vaultKey: ByteArray? = null
    private var fallbackKey: ByteArray? = null

    // Compose reads this revision through the getters below, so lock/unlock
    // instantly repaint every vault badge and preview gate on all screens.
    private var revision by mutableStateOf(0)

    val isUnlocked: Boolean get() { revision; return master != null }
    val hasVaultKey: Boolean get() { revision; return vaultKey != null }

    /** Copy for local key derivation; callers should zero it after use. */
    fun masterCopy(): ByteArray? = master?.copyOf()

    /** Copy of the vault key (snapshot encryption); zero it after use. */
    fun vaultKeyCopy(): ByteArray? = vaultKey?.copyOf()

    fun setMaster(bytes: ByteArray) {
        master = bytes.copyOf()
        revision++
    }

    fun setVaultKey(primary: ByteArray, fallback: ByteArray?) {
        vaultKey = primary.copyOf()
        fallbackKey = fallback?.copyOf()
        revision++
    }

    fun lock() {
        master?.fill(0)
        vaultKey?.fill(0)
        fallbackKey?.fill(0)
        master = null
        vaultKey = null
        fallbackKey = null
        FileSnapshotStore.clear()
        revision++
    }
}


/** Native AES-GCM fast path. Returns null when the platform has no provider. */
internal expect fun platformAesGcmEncrypt(
    key: ByteArray, iv: ByteArray, plaintext: ByteArray, aad: ByteArray
): ByteArray?

internal expect fun platformAesGcmDecrypt(
    key: ByteArray, iv: ByteArray, ciphertextAndTag: ByteArray, aad: ByteArray
): ByteArray?
