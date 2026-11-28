package com.example.data.sync

import android.util.Base64
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Arrays
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Zero-dependency cryptographic engine for SetPlay Phone-to-TV Sync v2:
 * - Ephemeral ECDH P-256 (secp256r1) key agreement
 * - RFC-5869 HKDF-SHA256 32-byte AES-256 key derivation
 * - Authenticated AES-256-GCM framing (12-byte SecureRandom IV, 128-bit tag, optional AAD)
 * - Human-friendly Crockford Base32 pairing codes and short visual key fingerprints
 */
object SyncCryptoEngine {

    const val CROCKFORD_ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    private const val EC_CURVE_NAME = "secp256r1"
    private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val AES_256_KEY_BYTES = 32
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val GCM_TAG_BYTES = 16
    private const val HMAC_SHA256_ALGO = "HmacSHA256"
    private const val WS_RFC6455_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
    private val HKDF_INFO = "SetPlay-Sync-v2-AES256-GCM".toByteArray(Charsets.UTF_8)

    private val secureRandom = SecureRandom()

    fun generateEcdhKeyPair(): KeyPair {
        val generator = KeyPairGenerator.getInstance("EC")
        generator.initialize(ECGenParameterSpec(EC_CURVE_NAME), secureRandom)
        return generator.generateKeyPair()
    }

    fun encodePublicKeyBase64(pub: PublicKey): String {
        return Base64.encodeToString(
            pub.encoded,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
    }

    fun decodePublicKeyBase64(b64: String): PublicKey {
        val trimmed = b64.trim()
        if (trimmed.isEmpty()) {
            throw SecurityException("Empty public key payload")
        }
        return try {
            val encoded = Base64.decode(trimmed, Base64.URL_SAFE or Base64.NO_WRAP)
            val keySpec = X509EncodedKeySpec(encoded)
            KeyFactory.getInstance("EC").generatePublic(keySpec)
        } catch (e: Exception) {
            throw SecurityException("Invalid EC public key", e)
        }
    }

    fun encodeKeyBase64(keyBytes: ByteArray): String {
        return Base64.encodeToString(keyBytes, Base64.NO_WRAP)
    }

    fun decodeKeyBase64(b64: String): ByteArray {
        val trimmed = b64.trim()
        if (trimmed.isEmpty()) {
            throw SecurityException("Empty symmetric key payload")
        }
        return try {
            Base64.decode(trimmed, Base64.NO_WRAP)
        } catch (e: Exception) {
            throw SecurityException("Invalid symmetric key encoding", e)
        }
    }

    /**
     * Performs ECDH key agreement and expands the shared secret with RFC-5869 HKDF-SHA256
     * into a 32-byte AES-256 session key.
     */
    fun deriveSharedAesKey(
        localPrivate: PrivateKey,
        remotePublic: PublicKey,
        salt: ByteArray
    ): ByteArray {
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(localPrivate)
        agreement.doPhase(remotePublic, true)
        val sharedSecret = agreement.generateSecret()
        var prk: ByteArray? = null
        return try {
            // HKDF-Extract(salt, IKM)
            val effectiveSalt = if (salt.isEmpty()) ByteArray(AES_256_KEY_BYTES) else salt
            prk = hmacSha256(effectiveSalt, sharedSecret)
            // HKDF-Expand(PRK, info, L = 32) -> single HMAC block T(1) = HMAC(PRK, info || 0x01)
            val expandInput = ByteArray(HKDF_INFO.size + 1)
            System.arraycopy(HKDF_INFO, 0, expandInput, 0, HKDF_INFO.size)
            expandInput[HKDF_INFO.size] = 0x01
            val okm = hmacSha256(prk, expandInput)
            okm.copyOf(AES_256_KEY_BYTES)
        } finally {
            Arrays.fill(sharedSecret, 0)
            prk?.let { Arrays.fill(it, 0) }
        }
    }

    /**
     * Encrypts UTF-8 [plaintext] using AES-256-GCM with a fresh 12-byte SecureRandom IV
     * and 128-bit authentication tag, returning Base64(iv || ciphertext_with_tag).
     */
    fun encryptAesGcm(key: ByteArray, plaintext: String, aad: String = ""): String {
        if (key.size != AES_256_KEY_BYTES) {
            throw SecurityException("AES-256 key must be 32 bytes")
        }
        val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        val secretKey = SecretKeySpec(key, "AES")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        if (aad.isNotEmpty()) {
            cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        }
        val cipherBytes = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + cipherBytes.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    /**
     * Decrypts a Base64(iv || ciphertext_with_tag) payload produced by [encryptAesGcm].
     * Throws [SecurityException] if the authentication tag fails, AAD mismatches, or payload is malformed.
     */
    fun decryptAesGcm(key: ByteArray, encodedPayload: String, aad: String = ""): String {
        if (key.size != AES_256_KEY_BYTES) {
            throw SecurityException("AES-256 key must be 32 bytes")
        }
        val trimmed = encodedPayload.trim()
        if (trimmed.isEmpty()) {
            throw SecurityException("Empty encrypted frame")
        }
        val combined = try {
            Base64.decode(trimmed, Base64.NO_WRAP)
        } catch (e: Exception) {
            throw SecurityException("Malformed Base64 frame payload", e)
        }
        if (combined.size < GCM_IV_BYTES + GCM_TAG_BYTES) {
            throw SecurityException("Truncated encrypted frame payload")
        }

        val iv = combined.copyOfRange(0, GCM_IV_BYTES)
        val cipherBytes = combined.copyOfRange(GCM_IV_BYTES, combined.size)
        return try {
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            val secretKey = SecretKeySpec(key, "AES")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            if (aad.isNotEmpty()) {
                cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
            }
            val plainBytes = cipher.doFinal(cipherBytes)
            String(plainBytes, Charsets.UTF_8)
        } catch (e: Exception) {
            throw SecurityException("Frame authentication failed", e)
        }
    }

    /**
     * Generates a cryptographically random Crockford Base32 pairing code omitting ambiguous I, L, O, U.
     */
    fun generateCrockfordPairingCode(length: Int = 6): String {
        val safeLength = length.coerceAtLeast(1)
        val chars = CharArray(safeLength) {
            CROCKFORD_ALPHABET[secureRandom.nextInt(CROCKFORD_ALPHABET.length)]
        }
        return String(chars)
    }

    /**
     * Formats a normalized Crockford code into human-readable hyphenated groups (e.g. "XXX-XXX").
     */
    fun formatCrockfordCode(code: String): String {
        val normalized = normalizeCrockfordCode(code)
        if (normalized.length <= 3) return normalized
        return normalized.chunked(3).joinToString("-")
    }

    /**
     * Normalizes user-entered Crockford Base32 input: strips hyphens/spaces, uppercases,
     * and maps visually ambiguous O->0 and I/L->1.
     */
    fun normalizeCrockfordCode(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw.uppercase(Locale.ROOT)) {
            when (ch) {
                '-', ' ', '\t', '\n', '\r' -> Unit
                'O' -> sb.append('0')
                'I', 'L' -> sb.append('1')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * Computes a deterministic 4-character uppercase hex short fingerprint of a Base64 public key
     * for visual out-of-band confirmation on Phone and TV.
     */
    fun computeKeyFingerprint(publicKeyBase64: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(publicKeyBase64.trim().toByteArray(Charsets.UTF_8))
        return String.format(
            Locale.ROOT,
            "%02X%02X",
            digest[0].toInt() and 0xFF,
            digest[1].toInt() and 0xFF
        )
    }

    /**
     * Computes the RFC-6455 Sec-WebSocket-Accept header value from a client's Sec-WebSocket-Key.
     */
    fun computeWebSocketAcceptKey(secWebSocketKey: String): String {
        val combined = secWebSocketKey.trim() + WS_RFC6455_GUID
        val sha1 = MessageDigest.getInstance("SHA-1").digest(combined.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(sha1, Base64.NO_WRAP)
    }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance(HMAC_SHA256_ALGO)
        mac.init(SecretKeySpec(key, HMAC_SHA256_ALGO))
        return mac.doFinal(data)
    }
}
