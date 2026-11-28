package com.example.data.sync

import android.content.Context
import com.example.util.SecurityManager
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.KeyPair
import java.security.MessageDigest
import java.security.PrivateKey
import java.util.Locale

data class EphemeralPairingSession(
    val code: String,
    val formattedCode: String,
    val expiresAtMs: Long,
    val publicKeyBase64: String,
    val fingerprint: String
)

data class PairedDeviceRecord(
    val deviceId: String,
    val deviceName: String,
    val sharedKeyBase64: String,
    val pairedAtMs: Long,
    val lastSeenMs: Long
)

data class PairingQrPayloadV2(
    val ip: String,
    val port: Int,
    val code: String,
    val publicKeyBase64: String,
    val fingerprint: String,
    val tvName: String
)

sealed class PairingVerificationResult {
    data class Accepted(
        val session: EphemeralPairingSession,
        val sharedKeyBytes: ByteArray
    ) : PairingVerificationResult()

    data object Expired : PairingVerificationResult()
    data class InvalidCode(val remainingAttempts: Int) : PairingVerificationResult()
    data class LockedOut(val retryAfterMs: Long) : PairingVerificationResult()
}

/**
 * Ephemeral Pairing & Persistent Device Trust Manager for SetPlay Sync v2:
 * - 90-second ephemeral pairing sessions backed by per-session ECDH P-256 keys & Crockford Base32 codes
 * - Brute-force guard: locks pairing for 60 seconds and immediately rotates the ephemeral code after 5 failed attempts
 * - Encrypted-at-rest paired device store (up to 5 trusted devices via SecurityManager.encryptSecret / decryptSecret)
 * - Single-Phone Session Lease tracking the active controller device ID
 */
class SyncPairingController(
    context: Context,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    prefsName: String = PREFS_NAME
) {
    private val prefs = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    private val lock = Any()

    private var currentKeyPair: KeyPair? = null
    private var currentSession: EphemeralPairingSession? = null
    private var failedAttempts: Int = 0
    private var lockoutUntilMs: Long = 0L
    private var activeControllerDeviceId: String? = null

    fun startOrRotatePairingSession(): EphemeralPairingSession = synchronized(lock) {
        rotateSessionLocked()
    }

    fun getActivePairingSession(): EphemeralPairingSession? = synchronized(lock) {
        val session = currentSession ?: return null
        if (nowMs() >= session.expiresAtMs) null else session
    }

    fun getCurrentPairingSessionRaw(): EphemeralPairingSession? = synchronized(lock) {
        currentSession
    }

    fun isPairingSessionExpired(): Boolean = synchronized(lock) {
        val session = currentSession ?: return true
        nowMs() >= session.expiresAtMs
    }

    fun getRemainingPairingTtlMs(): Long = synchronized(lock) {
        val session = currentSession ?: return 0L
        (session.expiresAtMs - nowMs()).coerceAtLeast(0L)
    }

    fun isLockedOut(): Boolean = synchronized(lock) {
        nowMs() < lockoutUntilMs
    }

    fun getLockoutRemainingMs(): Long = synchronized(lock) {
        (lockoutUntilMs - nowMs()).coerceAtLeast(0L)
    }

    fun getFailedAttemptCount(): Int = synchronized(lock) {
        failedAttempts
    }

    internal fun getActivePrivateKey(): PrivateKey? = synchronized(lock) {
        val session = currentSession ?: return null
        if (nowMs() >= session.expiresAtMs) null else currentKeyPair?.private
    }

    /**
     * Validates a candidate Crockford pairing code against the active 90-second ephemeral session,
     * enforcing constant-time comparison and 5-failure 60-second lockout with immediate code rotation.
     */
    fun verifyPairingCode(candidateCode: String): Boolean = synchronized(lock) {
        val now = nowMs()
        if (now < lockoutUntilMs) {
            return false
        }
        val session = currentSession ?: return false
        if (now >= session.expiresAtMs) {
            return false
        }
        val normalizedCandidate = SyncCryptoEngine.normalizeCrockfordCode(candidateCode)
        val isMatch = normalizedCandidate.isNotEmpty() && MessageDigest.isEqual(
            session.code.toByteArray(Charsets.UTF_8),
            normalizedCandidate.toByteArray(Charsets.UTF_8)
        )
        if (isMatch) {
            failedAttempts = 0
            return true
        }
        recordFailedAttemptLocked(now)
        return false
    }

    /**
     * Verifies [candidateCode], derives the shared AES-256 session key via ECDH + HKDF-SHA256,
     * persists the encrypted [PairedDeviceRecord], grants the Single-Phone Session Lease,
     * and rotates the consumed ephemeral pairing code so it cannot be replayed.
     */
    fun verifyAndCompletePairing(
        candidateCode: String,
        remotePublicKeyBase64: String,
        remoteDeviceId: String,
        remoteDeviceName: String
    ): PairingVerificationResult = synchronized(lock) {
        val now = nowMs()
        if (now < lockoutUntilMs) {
            return PairingVerificationResult.LockedOut(lockoutUntilMs - now)
        }
        val session = currentSession ?: return PairingVerificationResult.Expired
        val localPrivate = currentKeyPair?.private ?: return PairingVerificationResult.Expired
        if (now >= session.expiresAtMs) {
            return PairingVerificationResult.Expired
        }

        val normalizedCandidate = SyncCryptoEngine.normalizeCrockfordCode(candidateCode)
        val isMatch = normalizedCandidate.isNotEmpty() && MessageDigest.isEqual(
            session.code.toByteArray(Charsets.UTF_8),
            normalizedCandidate.toByteArray(Charsets.UTF_8)
        )
        if (!isMatch) {
            val lockedOut = recordFailedAttemptLocked(now)
            return if (lockedOut) {
                PairingVerificationResult.LockedOut(LOCKOUT_MS)
            } else {
                PairingVerificationResult.InvalidCode((MAX_FAILED_ATTEMPTS - failedAttempts).coerceAtLeast(0))
            }
        }

        val remotePublic = SyncCryptoEngine.decodePublicKeyBase64(remotePublicKeyBase64)
        val sharedKey = SyncCryptoEngine.deriveSharedAesKey(
            localPrivate = localPrivate,
            remotePublic = remotePublic,
            salt = session.code.toByteArray(Charsets.UTF_8)
        )

        failedAttempts = 0
        val cleanDeviceId = remoteDeviceId.trim().ifEmpty { "device_${now}" }
        val cleanDeviceName = remoteDeviceName.trim().ifEmpty { "SetPlay Phone" }
        savePairedDeviceLocked(
            PairedDeviceRecord(
                deviceId = cleanDeviceId,
                deviceName = cleanDeviceName,
                sharedKeyBase64 = SyncCryptoEngine.encodeKeyBase64(sharedKey),
                pairedAtMs = now,
                lastSeenMs = now
            )
        )
        activeControllerDeviceId = cleanDeviceId
        rotateSessionLocked()
        return PairingVerificationResult.Accepted(session = session, sharedKeyBytes = sharedKey)
    }

    fun buildPairingUriV2(payload: PairingQrPayloadV2): String =
        Companion.buildPairingUriV2(payload)

    fun parsePairingUriV2(raw: String): PairingQrPayloadV2? =
        Companion.parsePairingUriV2(raw)

    /**
     * Persists a trusted device record encrypted at rest via [SecurityManager.encryptSecret],
     * capping the store at [MAX_PAIRED_DEVICES] (5) most-recently-seen devices.
     */
    fun savePairedDevice(record: PairedDeviceRecord): List<PairedDeviceRecord> = synchronized(lock) {
        savePairedDeviceLocked(record)
    }

    fun getPairedDevices(): List<PairedDeviceRecord> = synchronized(lock) {
        loadPairedDevicesLocked()
    }

    fun getPairedDevice(deviceId: String): PairedDeviceRecord? = synchronized(lock) {
        val cleanId = deviceId.trim()
        loadPairedDevicesLocked().firstOrNull { it.deviceId == cleanId }
    }

    fun touchDeviceLastSeen(deviceId: String): PairedDeviceRecord? = synchronized(lock) {
        val cleanId = deviceId.trim()
        val existing = loadPairedDevicesLocked().firstOrNull { it.deviceId == cleanId } ?: return null
        val updated = existing.copy(lastSeenMs = nowMs())
        savePairedDeviceLocked(updated)
        updated
    }

    fun revokeDevice(deviceId: String): Boolean = synchronized(lock) {
        val cleanId = deviceId.trim()
        val existing = loadPairedDevicesLocked()
        val remaining = existing.filterNot { it.deviceId == cleanId }
        if (remaining.size == existing.size) {
            return false
        }
        persistPairedDevicesLocked(remaining)
        if (activeControllerDeviceId == cleanId) {
            activeControllerDeviceId = null
        }
        true
    }

    fun clearAllDevices() = synchronized(lock) {
        prefs.edit().remove(KEY_ENCRYPTED_DEVICES).apply()
        activeControllerDeviceId = null
    }

    fun grantControlLease(deviceId: String) = synchronized(lock) {
        val cleanId = deviceId.trim()
        if (cleanId.isNotEmpty()) {
            activeControllerDeviceId = cleanId
        }
    }

    fun getActiveControllerDeviceId(): String? = synchronized(lock) {
        activeControllerDeviceId
    }

    fun releaseControlLease(deviceId: String? = null) = synchronized(lock) {
        if (deviceId == null || activeControllerDeviceId == deviceId.trim()) {
            activeControllerDeviceId = null
        }
    }

    fun hasControlLease(deviceId: String): Boolean = synchronized(lock) {
        val cleanId = deviceId.trim()
        cleanId.isNotEmpty() && activeControllerDeviceId == cleanId
    }

    private fun recordFailedAttemptLocked(now: Long): Boolean {
        failedAttempts += 1
        if (failedAttempts >= MAX_FAILED_ATTEMPTS) {
            lockoutUntilMs = now + LOCKOUT_MS
            failedAttempts = 0
            rotateSessionLocked()
            return true
        }
        return false
    }

    private fun rotateSessionLocked(): EphemeralPairingSession {
        val previousCode = currentSession?.code
        val keyPair = SyncCryptoEngine.generateEcdhKeyPair()
        val pubB64 = SyncCryptoEngine.encodePublicKeyBase64(keyPair.public)
        val fp = SyncCryptoEngine.computeKeyFingerprint(pubB64)
        var code = SyncCryptoEngine.generateCrockfordPairingCode(6)
        if (previousCode != null && code == previousCode) {
            code = SyncCryptoEngine.generateCrockfordPairingCode(6)
        }
        val session = EphemeralPairingSession(
            code = code,
            formattedCode = SyncCryptoEngine.formatCrockfordCode(code),
            expiresAtMs = nowMs() + PAIRING_TTL_MS,
            publicKeyBase64 = pubB64,
            fingerprint = fp
        )
        currentKeyPair = keyPair
        currentSession = session
        return session
    }

    private fun savePairedDeviceLocked(record: PairedDeviceRecord): List<PairedDeviceRecord> {
        val existing = loadPairedDevicesLocked().filterNot { it.deviceId == record.deviceId }
        val merged = (existing + record)
            .sortedByDescending { it.lastSeenMs }
            .take(MAX_PAIRED_DEVICES)
        persistPairedDevicesLocked(merged)
        return merged
    }

    private fun loadPairedDevicesLocked(): List<PairedDeviceRecord> {
        val encrypted = prefs.getString(KEY_ENCRYPTED_DEVICES, "").orEmpty()
        if (encrypted.isBlank()) return emptyList()
        val decryptedJson = SecurityManager.decryptSecret(encrypted)
        if (decryptedJson.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(decryptedJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("deviceId", "").trim()
                    val keyB64 = obj.optString("sharedKeyBase64", "").trim()
                    if (id.isNotEmpty() && keyB64.isNotEmpty()) {
                        add(
                            PairedDeviceRecord(
                                deviceId = id,
                                deviceName = obj.optString("deviceName", "SetPlay Device"),
                                sharedKeyBase64 = keyB64,
                                pairedAtMs = obj.optLong("pairedAtMs", 0L),
                                lastSeenMs = obj.optLong("lastSeenMs", 0L)
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persistPairedDevicesLocked(records: List<PairedDeviceRecord>) {
        if (records.isEmpty()) {
            prefs.edit().remove(KEY_ENCRYPTED_DEVICES).apply()
            return
        }
        val arr = JSONArray()
        for (rec in records) {
            arr.put(
                JSONObject().apply {
                    put("deviceId", rec.deviceId)
                    put("deviceName", rec.deviceName)
                    put("sharedKeyBase64", rec.sharedKeyBase64)
                    put("pairedAtMs", rec.pairedAtMs)
                    put("lastSeenMs", rec.lastSeenMs)
                }
            )
        }
        val encrypted = SecurityManager.encryptSecret(arr.toString())
        prefs.edit().putString(KEY_ENCRYPTED_DEVICES, encrypted).apply()
    }

    companion object {
        const val PAIRING_TTL_MS: Long = 90_000L
        const val LOCKOUT_MS: Long = 60_000L
        const val MAX_FAILED_ATTEMPTS: Int = 5
        const val MAX_PAIRED_DEVICES: Int = 5

        internal const val PREFS_NAME = "setplay_sync_v2_trust_store"
        internal const val KEY_ENCRYPTED_DEVICES = "paired_devices_enc_v2"

        fun buildPairingUriV2(payload: PairingQrPayloadV2): String {
            val encIp = URLEncoder.encode(payload.ip.trim(), "UTF-8")
            val encCode = URLEncoder.encode(SyncCryptoEngine.normalizeCrockfordCode(payload.code), "UTF-8")
            val encPub = URLEncoder.encode(payload.publicKeyBase64.trim(), "UTF-8")
            val encFp = URLEncoder.encode(payload.fingerprint.trim().uppercase(Locale.ROOT), "UTF-8")
            val encName = URLEncoder.encode(payload.tvName.trim(), "UTF-8")
            return "setplay://pair?v=2&ip=$encIp&port=${payload.port}&code=$encCode&pub=$encPub&fp=$encFp&name=$encName"
        }

        fun parsePairingUriV2(raw: String): PairingQrPayloadV2? {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("setplay://pair", ignoreCase = true)) return null
            val query = trimmed.substringAfter("?", "")
            if (query.isEmpty()) return null

            val params = mutableMapOf<String, String>()
            for (pair in query.split("&")) {
                val eqIdx = pair.indexOf('=')
                if (eqIdx > 0) {
                    val key = pair.substring(0, eqIdx).lowercase(Locale.ROOT)
                    val rawVal = pair.substring(eqIdx + 1)
                    val decoded = runCatching { URLDecoder.decode(rawVal, "UTF-8") }.getOrDefault(rawVal)
                    params[key] = decoded
                }
            }

            if (params["v"] != "2") return null
            val ip = params["ip"].orEmpty().trim()
            val port = params["port"]?.toIntOrNull() ?: return null
            if (port !in 1..65535) return null
            val code = SyncCryptoEngine.normalizeCrockfordCode(params["code"].orEmpty())
            val pub = params["pub"].orEmpty().trim()
            val fp = params["fp"].orEmpty().trim().uppercase(Locale.ROOT)
            val tvName = params["name"].orEmpty().trim()

            if (ip.isEmpty() || code.isEmpty() || pub.isEmpty() || fp.isEmpty()) {
                return null
            }
            val expectedFp = SyncCryptoEngine.computeKeyFingerprint(pub)
            if (fp != expectedFp) {
                return null
            }

            return PairingQrPayloadV2(
                ip = ip,
                port = port,
                code = code,
                publicKeyBase64 = pub,
                fingerprint = fp,
                tvName = tvName
            )
        }
    }
}
