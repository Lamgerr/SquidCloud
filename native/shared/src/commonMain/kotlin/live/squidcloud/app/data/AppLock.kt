package live.squidcloud.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Device-local app lock: a six-digit passcode plus optional system biometrics.
 * Only a salted PBKDF2 hash is persisted; the passcode itself never is.
 */
object AppLock {
    private const val ITERATIONS = 120_000
    private const val MAX_ATTEMPTS = 5
    private const val LOCKOUT_MS = 30_000L

    data class Challenge(val reason: String, val setup: Boolean, val cancellable: Boolean) {
        internal val result = CompletableDeferred<Boolean>()
    }

    var configured by mutableStateOf(false)
        private set
    var locked by mutableStateOf(false)
        private set
    var biometricEnabled by mutableStateOf(false)
        private set
    var prompt by mutableStateOf<Challenge?>(null)
        private set
    var attempts by mutableStateOf(0)
        private set
    var lockedUntilMs by mutableStateOf(0L)
        private set

    private var userId: String? = null

    private fun key(name: String): String = "sq_app_lock_${userId.orEmpty()}_$name"

    private fun hashPref() = runCatching { AppPrefs.getString(key("hash")) }.getOrNull()
    private fun saltPref() = runCatching { AppPrefs.getString(key("salt")) }.getOrNull()

    val pinHash: String? get() = hashPref()
    val pinSalt: String? get() = saltPref()

    fun bind(nextUserId: String?) {
        if (userId == nextUserId) return
        userId = nextUserId
        configured = !nextUserId.isNullOrBlank() && !hashPref().isNullOrBlank() && !saltPref().isNullOrBlank()
        biometricEnabled = configured && runCatching { AppPrefs.getBool(key("biometric")) }.getOrDefault(false)
        attempts = runCatching { AppPrefs.getString(key("attempts"))?.toIntOrNull() }.getOrNull() ?: 0
        lockedUntilMs = runCatching { AppPrefs.getString(key("locked_until"))?.toLongOrNull() }.getOrNull() ?: 0L
        locked = configured
        if (configured && lockedUntilMs in 1 until nowEpochMs()) lockedUntilMs = 0L
    }

    fun onBackground() {
        if (configured) locked = true
    }

    fun unlockNow() {
        locked = false
        attempts = 0
        lockedUntilMs = 0
        persistAttempts()
    }

    fun setBiometric(on: Boolean) {
        biometricEnabled = on
        runCatching { AppPrefs.setBool(key("biometric"), on) }
    }

    suspend fun savePasscode(pin: String): Boolean {
        if (pin.length != 6 || pin.any { !it.isDigit() }) return false
        val salt = randomBytes(16)
        val hash = withContext(Dispatchers.Default) {
            pbkdf2Sha256(pin.encodeToByteArray(), salt, ITERATIONS, 32)
        }
        runCatching {
            AppPrefs.setString(key("salt"), base64UrlEncode(salt))
            AppPrefs.setString(key("hash"), base64UrlEncode(hash))
            if (biometricEnabled.not()) AppPrefs.setBool(key("biometric"), false)
        }
        salt.fill(0)
        hash.fill(0)
        configured = true
        locked = false
        attempts = 0
        lockedUntilMs = 0
        persistAttempts()
        return true
    }

    suspend fun verify(pin: String): Boolean {
        val saltText = saltPref() ?: return false
        val hashText = hashPref() ?: return false
        val salt = runCatching { base64UrlDecode(saltText) }.getOrNull() ?: return false
        val expected = runCatching { base64UrlDecode(hashText) }.getOrNull() ?: return false
        val candidate = withContext(Dispatchers.Default) {
            pbkdf2Sha256(pin.encodeToByteArray(), salt, ITERATIONS, 32)
        }
        var diff = candidate.size xor expected.size
        for (i in 0 until minOf(candidate.size, expected.size)) {
            diff = diff or (candidate[i].toInt() xor expected[i].toInt())
        }
        salt.fill(0)
        candidate.fill(0)
        if (diff == 0) {
            unlockNow()
            return true
        }
        attempts++
        if (attempts >= MAX_ATTEMPTS) {
            attempts = 0
            lockedUntilMs = nowEpochMs() + LOCKOUT_MS
        }
        persistAttempts()
        return false
    }

    fun disable() {
        runCatching {
            AppPrefs.setString(key("hash"), "")
            AppPrefs.setString(key("salt"), "")
            AppPrefs.setBool(key("biometric"), false)
        }
        configured = false
        locked = false
        biometricEnabled = false
        attempts = 0
        lockedUntilMs = 0
        persistAttempts()
    }

    suspend fun requireUnlock(reason: String, cancellable: Boolean = true): Boolean {
        if (!configured) return true
        val challenge = Challenge(reason, setup = false, cancellable = cancellable)
        prompt = challenge
        return challenge.result.await()
    }

    suspend fun requireSetup(): Boolean {
        val challenge = Challenge("Create a passcode", setup = true, cancellable = true)
        prompt = challenge
        return challenge.result.await()
    }

    fun finish(challenge: Challenge, success: Boolean) {
        if (!challenge.result.isCompleted) challenge.result.complete(success)
        if (prompt === challenge) prompt = null
    }

    fun cancelPrompt() {
        prompt?.let { finish(it, false) }
    }

    fun lockoutSeconds(): Int {
        val left = lockedUntilMs - nowEpochMs()
        return if (left > 0) ((left + 999) / 1000).toInt() else 0
    }

    private fun persistAttempts() {
        runCatching {
            AppPrefs.setString(key("attempts"), attempts.toString())
            AppPrefs.setString(key("locked_until"), lockedUntilMs.toString())
        }
    }
}
