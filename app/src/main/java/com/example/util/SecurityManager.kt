package com.example.util

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

sealed class CredentialDecryptOutcome {
    data class Success(val value: String) : CredentialDecryptOutcome()
    object RequiresReauth : CredentialDecryptOutcome()
}

/**
 * Centralized security utility for SetPlay:
 * 1. Android Keystore AES-256-GCM encryption for saved IPTV credentials at rest.
 * 2. Salted SHA-256 hashing with constant-time comparison and persisted brute-force cooldown for Parental PINs.
 * 3. Strict URL validation, container extension whitelisting, and credential log redaction.
 */
object SecurityManager {

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "SetPlay_AES_MasterKey_v1"
    private const val AES_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_LENGTH_BYTES = 12
    private const val GCM_TAG_LENGTH_BITS = 128

    const val ENCRYPTED_PREFIX = "ENC:v1:"
    const val FALLBACK_PREFIX = "ENC_FALLBACK_V1:"
    const val HASHED_PIN_PREFIX = "HASH:v1:"

    private const val MAX_PIN_ATTEMPTS = 5
    private const val PIN_LOCKOUT_DURATION_MS = 30_000L
    private const val LOCKOUT_PREFS_NAME = "setplay_security_lockout_v1"
    private const val KEY_FAILED_ATTEMPTS = "failed_attempts"
    private const val KEY_LOCKOUT_UNTIL_EPOCH_MS = "lockout_until_epoch_ms"

    private val failedPinAttempts = AtomicInteger(0)
    private val pinLockoutUntilEpochMs = AtomicLong(0L)

    @Volatile
    private var lockoutPrefs: SharedPreferences? = null

    @Volatile
    private var cachedKeystoreKey: SecretKey? = null
    private val keystoreLock = Any()

    internal var allowTestJvmFallback: Boolean = isRunningUnderUnitTest()

    private val XTREAM_PATH_CREDENTIALS_REGEX = Regex(
        """/(live|movie|series)/[^/\s]+/[^/\s]+/""",
        RegexOption.IGNORE_CASE
    )

    private val ALLOWED_EXTENSIONS = setOf(
        "ts", "mp4", "mkv", "m3u8", "avi", "flv", "mov", "webm", "mpg", "mpeg", "mp3", "aac"
    )

    private val ADULT_WHOLE_WORD_REGEX = Regex(
        """\b(?:adult|adults|porn|porno|pornography|erotic|erotica|nsfw|playboy|brazzers|onlyfans|hentai|xvideos|xnxx|redtube|youporn|sex\s*cam|live\s*sex|arab\s*sex)\b""",
        RegexOption.IGNORE_CASE
    )

    private val ADULT_TAG_TOKEN_REGEX = Regex(
        """(?:^|[\s|\-_/┃¦\[\]()•✦●★:])(?:\+18|18\+|xxx|sex|ero|18\s*ans|للكبار)(?!\w)""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Centralized classifier that returns `true` for any Adult / +18 / XXX / NSFW category or stream.
     * Uses strict word/token boundaries so substrings inside normal words ("Hero", "Zero", "Romero", "Sussex")
     * are never false-flagged.
     */
    fun isAdultContent(
        name: String?,
        categoryName: String? = null,
        isAdultFlag: String? = null
    ): Boolean {
        val cleanFlag = isAdultFlag?.trim()
        if (cleanFlag == "1" || cleanFlag.equals("true", ignoreCase = true)) {
            return true
        }
        return matchesAdultToken(name) || matchesAdultToken(categoryName)
    }

    private fun matchesAdultToken(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        return ADULT_WHOLE_WORD_REGEX.containsMatchIn(text) ||
            ADULT_TAG_TOKEN_REGEX.containsMatchIn(text)
    }

    // Fallback in-memory/test key used only when running on local JVM unit tests without AndroidKeyStore hardware
    private val jvmFallbackKey: SecretKey by lazy {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("SetPlay-Local-JVM-Fallback-Key-2026".toByteArray(Charsets.UTF_8))
        SecretKeySpec(digest, "AES")
    }

    private val fallbackXorMask: ByteArray by lazy {
        MessageDigest.getInstance("SHA-256")
            .digest("SetPlay-Fallback-Obfuscation-Mask-v1".toByteArray(Charsets.UTF_8))
    }

    private fun obfuscateFallback(plaintext: String): String {
        val raw = plaintext.toByteArray(Charsets.UTF_8)
        val mask = fallbackXorMask
        val xored = ByteArray(raw.size) { i ->
            (raw[i].toInt() xor mask[i % mask.size].toInt()).toByte()
        }
        return FALLBACK_PREFIX + Base64.encodeToString(xored, Base64.NO_WRAP)
    }

    private fun isRunningUnderUnitTest(): Boolean {
        val fingerprint = runCatching { Build.FINGERPRINT }.getOrNull().orEmpty()
        if (fingerprint.equals("robolectric", ignoreCase = true)) return true
        val runtime = System.getProperty("java.runtime.name").orEmpty()
        if (!runtime.contains("Android", ignoreCase = true)) return true
        return runCatching {
            Class.forName("org.robolectric.Robolectric")
            true
        }.getOrDefault(false)
    }

    private fun deobfuscateFallbackOutcome(encoded: String): CredentialDecryptOutcome {
        return try {
            val payload = encoded.removePrefix(FALLBACK_PREFIX)
            val xored = Base64.decode(payload, Base64.NO_WRAP)
            val mask = fallbackXorMask
            val raw = ByteArray(xored.size) { i ->
                (xored[i].toInt() xor mask[i % mask.size].toInt()).toByte()
            }
            CredentialDecryptOutcome.Success(String(raw, Charsets.UTF_8))
        } catch (_: Exception) {
            CredentialDecryptOutcome.RequiresReauth
        }
    }

    private fun getOrCreateKeystoreKeyOrNull(): SecretKey? {
        cachedKeystoreKey?.let { return it }
        return synchronized(keystoreLock) {
            cachedKeystoreKey?.let { return@synchronized it }
            runCatching {
                val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
                val existingKey = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
                val resolved = existingKey ?: run {
                    val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
                    val spec = KeyGenParameterSpec.Builder(
                        KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build()
                    keyGenerator.init(spec)
                    keyGenerator.generateKey()
                }
                cachedKeystoreKey = resolved
                resolved
            }.getOrNull()
        }
    }

    private fun encryptWithKey(plaintext: String, secretKey: SecretKey, explicitIv: Boolean): String {
        val cipher = Cipher.getInstance(AES_TRANSFORMATION)
        if (explicitIv) {
            val iv = ByteArray(GCM_IV_LENGTH_BYTES).also { SecureRandom().nextBytes(it) }
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        } else {
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        }
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + cipherBytes.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
        return ENCRYPTED_PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    fun encryptSecret(plaintext: String): String = encryptCredential(plaintext)

    fun decryptSecret(stored: String): String = decryptCredential(stored)

    fun encryptString(plaintext: String): String = encryptCredential(plaintext)

    fun decryptString(stored: String): String = decryptCredential(stored)

    /**
     * Encrypts a plaintext credential using AES-256-GCM backed by AndroidKeyStore.
     * In production Android runs (`allowTestJvmFallback == false`), never silently encrypts
     * new credentials with the hardcoded `jvmFallbackKey` under [ENCRYPTED_PREFIX].
     * Idempotent: if input already starts with [ENCRYPTED_PREFIX] or [FALLBACK_PREFIX], returns it unchanged.
     */
    fun encryptCredential(plaintext: String): String {
        if (plaintext.isEmpty() || plaintext.startsWith(ENCRYPTED_PREFIX) || plaintext.startsWith(FALLBACK_PREFIX)) {
            return plaintext
        }
        val keystoreEncrypted = runCatching {
            val key = getOrCreateKeystoreKeyOrNull() ?: return@runCatching null
            encryptWithKey(plaintext, key, explicitIv = false)
        }.getOrNull() ?: runCatching {
            // Retry once after invalidating any stale cached Keystore key handle
            synchronized(keystoreLock) { cachedKeystoreKey = null }
            val key = getOrCreateKeystoreKeyOrNull() ?: return@runCatching null
            encryptWithKey(plaintext, key, explicitIv = false)
        }.getOrNull()

        if (keystoreEncrypted != null) {
            return keystoreEncrypted
        }

        if (allowTestJvmFallback) {
            return runCatching {
                encryptWithKey(plaintext, jvmFallbackKey, explicitIv = true)
            }.getOrElse {
                obfuscateFallback(plaintext)
            }
        }

        // Production Android Keystore unavailable: never masquerade under ENC:v1: with jvmFallbackKey
        return obfuscateFallback(plaintext)
    }

    /**
     * Decrypts a stored credential and distinguishes Keystore invalidation or corrupted ciphertext
     * via [CredentialDecryptOutcome.RequiresReauth] instead of silently returning an empty string.
     * Preserves a read-only legacy decrypt path for existing ciphertexts.
     */
    fun decryptCredentialOutcome(stored: String): CredentialDecryptOutcome {
        if (stored.isEmpty()) return CredentialDecryptOutcome.Success("")
        if (stored.startsWith(FALLBACK_PREFIX)) {
            return deobfuscateFallbackOutcome(stored)
        }
        if (!stored.startsWith(ENCRYPTED_PREFIX)) {
            return CredentialDecryptOutcome.Success(stored)
        }
        val encoded = stored.removePrefix(ENCRYPTED_PREFIX)
        val combined = try {
            Base64.decode(encoded, Base64.NO_WRAP)
        } catch (_: Exception) {
            return CredentialDecryptOutcome.RequiresReauth
        }
        if (combined.size <= GCM_IV_LENGTH_BYTES) {
            return CredentialDecryptOutcome.RequiresReauth
        }

        val iv = combined.copyOfRange(0, GCM_IV_LENGTH_BYTES)
        val cipherBytes = combined.copyOfRange(GCM_IV_LENGTH_BYTES, combined.size)
        val spec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)

        val keystorePlaintext = runCatching {
            val key = getOrCreateKeystoreKeyOrNull() ?: return@runCatching null
            val cipher = Cipher.getInstance(AES_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, spec)
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        }.getOrNull()
        if (keystorePlaintext != null) {
            return CredentialDecryptOutcome.Success(keystorePlaintext)
        }

        // Read-only legacy decrypt path for existing ciphertexts (and Robolectric/JVM unit tests)
        val legacyPlaintext = runCatching {
            val cipher = Cipher.getInstance(AES_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, jvmFallbackKey, spec)
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        }.getOrNull()
        if (legacyPlaintext != null) {
            return CredentialDecryptOutcome.Success(legacyPlaintext)
        }

        return CredentialDecryptOutcome.RequiresReauth
    }

    /**
     * Decrypts an AES-256-GCM encrypted credential prefixed with [ENCRYPTED_PREFIX]
     * or fallback-obfuscated credential prefixed with [FALLBACK_PREFIX].
     * Transparently returns plaintext if the string is not encrypted (seamless migration).
     */
    fun decryptCredential(stored: String): String {
        return when (val outcome = decryptCredentialOutcome(stored)) {
            is CredentialDecryptOutcome.Success -> outcome.value
            CredentialDecryptOutcome.RequiresReauth -> ""
        }
    }

    /**
     * Hashes a 4-digit Parental PIN using a 16-byte random salt and SHA-256.
     */
    fun hashPin(pin: String): String {
        val cleanPin = pin.trim()
        if (cleanPin.startsWith(HASHED_PIN_PREFIX)) return cleanPin
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val digest = computeSha256(salt, cleanPin.toByteArray(Charsets.UTF_8))
        val saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        val digestB64 = Base64.encodeToString(digest, Base64.NO_WRAP)
        return "$HASHED_PIN_PREFIX$saltB64:$digestB64"
    }

    /**
     * Initializes SharedPreferences persistence for Parental PIN lockout counters so force-stopping
     * the app does not reset an active brute-force lockout window.
     */
    fun initPersistence(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(
            LOCKOUT_PREFS_NAME,
            Context.MODE_PRIVATE
        )
        lockoutPrefs = prefs
        val persistedAttempts = prefs.getInt(KEY_FAILED_ATTEMPTS, 0).coerceAtLeast(0)
        val persistedLockoutUntil = prefs.getLong(KEY_LOCKOUT_UNTIL_EPOCH_MS, 0L).coerceAtLeast(0L)
        if (persistedLockoutUntil > pinLockoutUntilEpochMs.get()) {
            pinLockoutUntilEpochMs.set(persistedLockoutUntil)
        }
        if (persistedAttempts > failedPinAttempts.get()) {
            failedPinAttempts.set(persistedAttempts)
        }
    }

    private fun persistPinLockoutState() {
        lockoutPrefs?.edit()
            ?.putInt(KEY_FAILED_ATTEMPTS, failedPinAttempts.get())
            ?.putLong(KEY_LOCKOUT_UNTIL_EPOCH_MS, pinLockoutUntilEpochMs.get())
            ?.apply()
    }

    internal fun clearInMemoryPinLockoutStateForTest() {
        failedPinAttempts.set(0)
        pinLockoutUntilEpochMs.set(0L)
    }

    /**
     * Returns remaining lockout seconds if user exceeded [MAX_PIN_ATTEMPTS], or 0 if unlocked.
     */
    fun getPinLockoutRemainingSeconds(nowMs: Long = System.currentTimeMillis()): Int {
        val until = pinLockoutUntilEpochMs.get()
        if (until <= nowMs) return 0
        return (((until - nowMs) + 999L) / 1000L).toInt()
    }

    fun resetPinRateLimiter() {
        failedPinAttempts.set(0)
        pinLockoutUntilEpochMs.set(0L)
        persistPinLockoutState()
    }

    /**
     * Verifies a candidate PIN against a stored salted SHA-256 hash (or legacy plaintext default "0000")
     * using constant-time byte comparison and enforcing persisted brute-force rate limiting.
     */
    fun verifyPin(candidatePin: String, storedPinOrHash: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (getPinLockoutRemainingSeconds(nowMs) > 0) {
            return false
        }

        val cleanCandidate = candidatePin.trim()
        val isMatch = if (storedPinOrHash.startsWith(HASHED_PIN_PREFIX)) {
            val payload = storedPinOrHash.removePrefix(HASHED_PIN_PREFIX)
            val parts = payload.split(":")
            if (parts.size != 2) {
                false
            } else {
                try {
                    val salt = Base64.decode(parts[0], Base64.NO_WRAP)
                    val expectedDigest = Base64.decode(parts[1], Base64.NO_WRAP)
                    val actualDigest = computeSha256(salt, cleanCandidate.toByteArray(Charsets.UTF_8))
                    MessageDigest.isEqual(expectedDigest, actualDigest)
                } catch (_: Exception) {
                    false
                }
            }
        } else {
            val expectedBytes = storedPinOrHash.trim().toByteArray(Charsets.UTF_8)
            val actualBytes = cleanCandidate.toByteArray(Charsets.UTF_8)
            MessageDigest.isEqual(expectedBytes, actualBytes)
        }

        if (isMatch) {
            resetPinRateLimiter()
            return true
        } else {
            val failures = failedPinAttempts.incrementAndGet()
            if (failures >= MAX_PIN_ATTEMPTS) {
                pinLockoutUntilEpochMs.set(nowMs + PIN_LOCKOUT_DURATION_MS)
                failedPinAttempts.set(0)
            }
            persistPinLockoutState()
            return false
        }
    }

    private fun computeSha256(salt: ByteArray, data: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        return md.digest(data)
    }

    /**
     * Validates and normalizes an IPTV server URL.
     * Rejects dangerous schemes (file://, javascript:, content://, etc.) and strips trailing slashes.
     */
    fun sanitizeServerUrl(rawUrl: String, defaultScheme: String = "http"): String {
        val cleaned = rawUrl.trim().replace(Regex("[\\r\\n\\t]"), "")
        if (cleaned.isEmpty()) return ""

        val lower = cleaned.lowercase()
        if (lower.startsWith("file:") ||
            lower.startsWith("javascript:") ||
            lower.startsWith("content:") ||
            lower.startsWith("data:") ||
            lower.startsWith("ftp:")
        ) {
            return ""
        }

        val withScheme = when {
            lower.startsWith("https://") || lower.startsWith("http://") -> cleaned
            cleaned.contains("://") -> return "" // Block any unknown scheme
            else -> "$defaultScheme://$cleaned"
        }

        val parsed = withScheme.toHttpUrlOrNull() ?: return ""
        if (parsed.host.isBlank()) return ""

        val normalized = parsed.toString().trimEnd('/')
        return normalized
    }

    /**
     * Returns candidate base URLs for HTTPS-first connection attempts when a bare host is entered.
     */
    fun buildHttpsFirstCandidateUrls(rawUrl: String): List<String> {
        val cleaned = rawUrl.trim().replace(Regex("[\\r\\n\\t]"), "")
        if (cleaned.isEmpty()) return emptyList()
        val lower = cleaned.lowercase()

        return when {
            lower.startsWith("https://") -> {
                val primary = sanitizeServerUrl(cleaned, "https")
                if (primary.isEmpty()) emptyList() else listOf(primary)
            }
            lower.startsWith("http://") -> {
                val primary = sanitizeServerUrl(cleaned, "http")
                if (primary.isEmpty()) emptyList() else listOf(primary)
            }
            cleaned.contains("://") -> emptyList()
            else -> {
                // User entered bare host/domain: try HTTPS first, then fall back to HTTP
                val httpsCandidate = sanitizeServerUrl(cleaned, "https")
                val httpCandidate = sanitizeServerUrl(cleaned, "http")
                listOfNotNull(
                    httpsCandidate.takeIf { it.isNotEmpty() },
                    httpCandidate.takeIf { it.isNotEmpty() }
                ).distinct()
            }
        }
    }

    /**
     * Sanitizes a stream container extension against path traversal or injection.
     */
    fun sanitizeContainerExtension(rawExtension: String?, defaultExtension: String = "mp4"): String {
        val cleaned = (rawExtension ?: "")
            .trim()
            .trimStart('.')
            .lowercase()
            .replace(Regex("[^a-z0-9]"), "")
        return if (cleaned in ALLOWED_EXTENSIONS) cleaned else defaultExtension
    }

    /**
     * Scrubs Xtream URL path credentials, usernames, passwords, and sensitive query parameters
     * from logs and exception messages.
     */
    fun redactSensitiveText(message: String?, vararg secrets: String): String {
        if (message.isNullOrBlank()) return "Unknown error"
        var redacted = message
            .replace(XTREAM_PATH_CREDENTIALS_REGEX, "/$1/***:***/")
            .replace(Regex("(?i)(password=)[^&\\s]+"), "$1***")
            .replace(Regex("(?i)(username=)[^&\\s]+"), "$1***")
        secrets.forEach { secret ->
            val trimmed = secret.trim()
            if (trimmed.length >= 2) {
                redacted = redacted.replace(trimmed, "***")
            }
        }
        return redacted
    }
}
