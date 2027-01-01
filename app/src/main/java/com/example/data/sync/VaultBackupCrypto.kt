package com.example.data.sync

import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import okio.Buffer
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.of
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Arrays
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Portable, passphrase-encrypted `.setplay` vault envelope crypto engine.
 *
 * Wire format (UTF-8 JSON envelope):
 * - Compression: GZIP over UTF-8 plaintext JSON
 * - KDF: PBKDF2WithHmacSHA256 (16-byte random salt, 256-bit derived key)
 * - Cipher: AES-256-GCM (12-byte random IV, 128-bit auth tag, AAD = "setplay-vault-backup-v1")
 *
 * Uses Moshi [JsonReader]/[JsonWriter] and Okio [okio.ByteString] Base64 so this module is
 * compatible with Android API 24+ and runs natively on pure JVM unit tests without Robolectric.
 */
object VaultBackupCrypto {
    const val MAGIC: String = "SETPLAY_VAULT"
    const val FORMAT_VERSION: Int = 1
    const val KDF_ALGORITHM: String = "PBKDF2WithHmacSHA256"
    const val DEFAULT_ITERATIONS: Int = 120_000
    const val MIN_ITERATIONS: Int = 10_000
    const val MAX_ITERATIONS: Int = 500_000
    const val MIN_PASSPHRASE_LENGTH: Int = 6

    private const val AAD_TEXT: String = "setplay-vault-backup-v1"
    private const val SALT_BYTES: Int = 16
    private const val IV_BYTES: Int = 12
    private const val KEY_BITS: Int = 256
    private const val GCM_TAG_BITS: Int = 128
    private const val MAX_DECOMPRESSED_BYTES: Int = 32 * 1024 * 1024

    private val secureRandom = SecureRandom()

    fun encryptVaultJson(
        plaintextJson: String,
        passphrase: String,
        appVersion: String = "",
        createdAtMs: Long = System.currentTimeMillis(),
        iterations: Int = DEFAULT_ITERATIONS
    ): String {
        require(passphrase.length >= MIN_PASSPHRASE_LENGTH) {
            "Passphrase must be at least $MIN_PASSPHRASE_LENGTH characters."
        }
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) {
            "KDF iterations must be between $MIN_ITERATIONS and $MAX_ITERATIONS."
        }

        val compressed = gzipCompress(plaintextJson.toByteArray(Charsets.UTF_8))
        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }

        val keyBytes = deriveKeyBytes(passphrase, salt, iterations)
        val ciphertext = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val secretKey = SecretKeySpec(keyBytes, "AES")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(AAD_TEXT.toByteArray(Charsets.UTF_8))
            cipher.doFinal(compressed)
        } finally {
            Arrays.fill(keyBytes, 0.toByte())
        }

        val buffer = Buffer()
        JsonWriter.of(buffer).use { writer ->
            writer.beginObject()
            writer.name("magic").value(MAGIC)
            writer.name("formatVersion").value(FORMAT_VERSION.toLong())
            writer.name("createdAtMs").value(createdAtMs)
            writer.name("appVersion").value(appVersion)
            writer.name("kdf").value(KDF_ALGORITHM)
            writer.name("iterations").value(iterations.toLong())
            writer.name("saltBase64").value(of(*salt).base64())
            writer.name("ivBase64").value(of(*iv).base64())
            writer.name("ciphertextBase64").value(of(*ciphertext).base64())
            writer.endObject()
        }
        return buffer.readUtf8()
    }

    fun decryptVaultJson(
        envelopeJson: String,
        passphrase: String
    ): Result<String> {
        if (passphrase.isEmpty()) {
            return Result.failure(IllegalArgumentException("Passphrase cannot be empty."))
        }
        if (envelopeJson.isBlank()) {
            return Result.failure(IllegalArgumentException("Backup file is empty."))
        }

        val envelope = parseEnvelope(envelopeJson).getOrElse { err ->
            return Result.failure(err)
        }

        if (envelope.magic != MAGIC) {
            return Result.failure(IllegalArgumentException("Unrecognized backup file format."))
        }
        if (envelope.formatVersion != FORMAT_VERSION) {
            return Result.failure(
                IllegalArgumentException("Unsupported backup version (${envelope.formatVersion}).")
            )
        }
        if (envelope.kdf != KDF_ALGORITHM) {
            return Result.failure(IllegalArgumentException("Unsupported key derivation algorithm."))
        }
        if (envelope.iterations !in MIN_ITERATIONS..MAX_ITERATIONS) {
            return Result.failure(IllegalArgumentException("Invalid backup encryption parameters."))
        }

        val salt = envelope.saltBase64.decodeBase64()?.toByteArray()
            ?: return Result.failure(IllegalArgumentException("Corrupted backup salt."))
        val iv = envelope.ivBase64.decodeBase64()?.toByteArray()
            ?: return Result.failure(IllegalArgumentException("Corrupted backup IV."))
        val ciphertext = envelope.ciphertextBase64.decodeBase64()?.toByteArray()
            ?: return Result.failure(IllegalArgumentException("Corrupted backup payload."))

        if (salt.size != SALT_BYTES || iv.size != IV_BYTES || ciphertext.size < GCM_TAG_BITS / 8) {
            return Result.failure(IllegalArgumentException("Corrupted backup file."))
        }

        val keyBytes = deriveKeyBytes(passphrase, salt, envelope.iterations)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val secretKey = SecretKeySpec(keyBytes, "AES")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(AAD_TEXT.toByteArray(Charsets.UTF_8))
            val compressed = cipher.doFinal(ciphertext)
            val plaintextBytes = gzipDecompress(compressed)
            Result.success(String(plaintextBytes, Charsets.UTF_8))
        } catch (_: AEADBadTagException) {
            Result.failure(IllegalArgumentException("Incorrect passphrase or corrupted backup file."))
        } catch (_: GeneralSecurityException) {
            Result.failure(IllegalArgumentException("Incorrect passphrase or corrupted backup file."))
        } catch (err: Exception) {
            Result.failure(
                IllegalArgumentException(
                    err.message?.takeIf { it.isNotBlank() }
                        ?: "Corrupted backup file."
                )
            )
        } finally {
            Arrays.fill(keyBytes, 0.toByte())
        }
    }

    private data class ParsedEnvelope(
        val magic: String,
        val formatVersion: Int,
        val kdf: String,
        val iterations: Int,
        val saltBase64: String,
        val ivBase64: String,
        val ciphertextBase64: String
    )

    private fun parseEnvelope(envelopeJson: String): Result<ParsedEnvelope> = runCatching {
        var magic = ""
        var formatVersion = -1
        var kdf = ""
        var iterations = -1
        var saltBase64 = ""
        var ivBase64 = ""
        var ciphertextBase64 = ""

        val buffer = Buffer().writeUtf8(envelopeJson)
        JsonReader.of(buffer).use { reader ->
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "magic" -> magic = reader.nextString()
                    "formatVersion" -> formatVersion = reader.nextInt()
                    "kdf" -> kdf = reader.nextString()
                    "iterations" -> iterations = reader.nextInt()
                    "saltBase64" -> saltBase64 = reader.nextString()
                    "ivBase64" -> ivBase64 = reader.nextString()
                    "ciphertextBase64" -> ciphertextBase64 = reader.nextString()
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
        }

        ParsedEnvelope(
            magic = magic,
            formatVersion = formatVersion,
            kdf = kdf,
            iterations = iterations,
            saltBase64 = saltBase64,
            ivBase64 = ivBase64,
            ciphertextBase64 = ciphertextBase64
        )
    }.recoverCatching {
        throw IllegalArgumentException("Invalid or corrupted .setplay backup file.")
    }

    private fun deriveKeyBytes(passphrase: String, salt: ByteArray, iterations: Int): ByteArray {
        val factory = SecretKeyFactory.getInstance(KDF_ALGORITHM)
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, KEY_BITS)
        return try {
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun gzipCompress(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { gzip ->
            gzip.write(input)
        }
        return out.toByteArray()
    }

    private fun gzipDecompress(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPInputStream(ByteArrayInputStream(input)).use { gzip ->
            val chunk = ByteArray(8192)
            var total = 0
            while (true) {
                val read = gzip.read(chunk)
                if (read <= 0) break
                total += read
                if (total > MAX_DECOMPRESSED_BYTES) {
                    throw IllegalArgumentException("Backup payload exceeds maximum supported size.")
                }
                out.write(chunk, 0, read)
            }
        }
        return out.toByteArray()
    }
}
