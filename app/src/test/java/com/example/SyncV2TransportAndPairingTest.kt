package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.sync.LanWebSocketClient
import com.example.data.sync.LanWebSocketServer
import com.example.data.sync.PairedDeviceRecord
import com.example.data.sync.PairingQrPayloadV2
import com.example.data.sync.PairingVerificationResult
import com.example.data.sync.SyncCryptoEngine
import com.example.data.sync.SyncPairingController
import com.example.data.sync.TransportConnectionState
import com.example.data.sync.TvSyncManager
import com.example.util.SecurityManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncV2TransportAndPairingTest {

    @Test
    fun t001_ecdhKeyExchangeAndAesGcmRoundTripRejectsTampering() {
        val tvKeyPair = SyncCryptoEngine.generateEcdhKeyPair()
        val phoneKeyPair = SyncCryptoEngine.generateEcdhKeyPair()

        val tvPubB64 = SyncCryptoEngine.encodePublicKeyBase64(tvKeyPair.public)
        val phonePubB64 = SyncCryptoEngine.encodePublicKeyBase64(phoneKeyPair.public)

        val decodedTvPub = SyncCryptoEngine.decodePublicKeyBase64(tvPubB64)
        val decodedPhonePub = SyncCryptoEngine.decodePublicKeyBase64(phonePubB64)

        val salt = "A7K9M2".toByteArray(Charsets.UTF_8)
        val tvAesKey = SyncCryptoEngine.deriveSharedAesKey(tvKeyPair.private, decodedPhonePub, salt)
        val phoneAesKey = SyncCryptoEngine.deriveSharedAesKey(phoneKeyPair.private, decodedTvPub, salt)

        assertEquals(32, tvAesKey.size)
        assertArrayEquals("Both peers must derive identical AES-256 session keys", tvAesKey, phoneAesKey)

        // Crockford code generation, formatting, normalization, and 4-char key fingerprint
        val code = SyncCryptoEngine.generateCrockfordPairingCode(6)
        assertEquals(6, code.length)
        assertTrue(code.all { it in SyncCryptoEngine.CROCKFORD_ALPHABET })
        assertFalse(code.any { it in setOf('I', 'L', 'O', 'U') })
        val formatted = SyncCryptoEngine.formatCrockfordCode(code)
        assertEquals(7, formatted.length)
        assertEquals('-', formatted[3])
        assertEquals("AB0119", SyncCryptoEngine.normalizeCrockfordCode("abO-iL9"))

        val fp1 = SyncCryptoEngine.computeKeyFingerprint(tvPubB64)
        val fp2 = SyncCryptoEngine.computeKeyFingerprint(tvPubB64)
        assertEquals(4, fp1.length)
        assertEquals(fp1, fp2)
        assertTrue(fp1.all { it in '0'..'9' || it in 'A'..'F' })

        // AES-256-GCM round-trip with AAD
        val aad = "setplay-sync-v2-test"
        val plaintext = """{"seq":1,"type":"PLAY","streamId":"1024","title":"beIN Sports 1"}"""
        val encrypted = SyncCryptoEngine.encryptAesGcm(tvAesKey, plaintext, aad)
        val decrypted = SyncCryptoEngine.decryptAesGcm(phoneAesKey, encrypted, aad)
        assertEquals(plaintext, decrypted)

        // Tamper ciphertext byte -> must throw SecurityException
        val rawBytes = android.util.Base64.decode(encrypted, android.util.Base64.NO_WRAP)
        rawBytes[rawBytes.lastIndex] = (rawBytes[rawBytes.lastIndex].toInt() xor 0xFF).toByte()
        val tamperedPayload = android.util.Base64.encodeToString(rawBytes, android.util.Base64.NO_WRAP)
        try {
            SyncCryptoEngine.decryptAesGcm(phoneAesKey, tamperedPayload, aad)
            fail("Expected SecurityException on tampered AES-GCM ciphertext")
        } catch (_: SecurityException) {
            // Expected
        }

        // Wrong AAD -> must throw SecurityException
        try {
            SyncCryptoEngine.decryptAesGcm(phoneAesKey, encrypted, "wrong-aad")
            fail("Expected SecurityException on mismatched AAD")
        } catch (_: SecurityException) {
            // Expected
        }

        // Wrong key -> must throw SecurityException
        val wrongKey = ByteArray(32) { 0x42 }
        try {
            SyncCryptoEngine.decryptAesGcm(wrongKey, encrypted, aad)
            fail("Expected SecurityException on wrong AES key")
        } catch (_: SecurityException) {
            // Expected
        }
    }

    @Test
    fun t001_ephemeralPairingCodeExpiresAt90sAndLocksOutAfterFiveFailures() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var fakeNow = 1_000_000L
        val controller = SyncPairingController(
            context = context,
            nowMs = { fakeNow },
            prefsName = "test_sync_v2_expiry_lockout_prefs"
        )
        controller.clearAllDevices()

        // 1. 90-second ephemeral expiration window
        val session1 = controller.startOrRotatePairingSession()
        assertEquals(fakeNow + SyncPairingController.PAIRING_TTL_MS, session1.expiresAtMs)
        assertNotNull(controller.getActivePairingSession())

        fakeNow += 89_999L
        assertFalse(controller.isPairingSessionExpired())
        assertTrue(controller.verifyPairingCode(session1.formattedCode))

        fakeNow += 1L // exactly 90_000ms elapsed
        assertTrue(controller.isPairingSessionExpired())
        assertNull(controller.getActivePairingSession())
        assertFalse(controller.verifyPairingCode(session1.code))

        // 2. 5 failed attempts trigger 60-second lockout and immediate code rotation
        val session2 = controller.startOrRotatePairingSession()
        val wrongCode = if (session2.code == "000000") "999999" else "000000"
        val phoneKeyPair = SyncCryptoEngine.generateEcdhKeyPair()
        val phonePubB64 = SyncCryptoEngine.encodePublicKeyBase64(phoneKeyPair.public)

        repeat(4) { attemptIndex ->
            val res = controller.verifyAndCompletePairing(
                candidateCode = wrongCode,
                remotePublicKeyBase64 = phonePubB64,
                remoteDeviceId = "phone_1",
                remoteDeviceName = "Pixel 9"
            )
            assertTrue(res is PairingVerificationResult.InvalidCode)
            assertEquals(4 - attemptIndex, (res as PairingVerificationResult.InvalidCode).remainingAttempts)
            assertFalse(controller.isLockedOut())
            assertEquals(session2.code, controller.getActivePairingSession()?.code)
        }

        // 5th failed attempt locks out for 60s and rotates code immediately
        val fifthRes = controller.verifyAndCompletePairing(
            candidateCode = wrongCode,
            remotePublicKeyBase64 = phonePubB64,
            remoteDeviceId = "phone_1",
            remoteDeviceName = "Pixel 9"
        )
        assertTrue(fifthRes is PairingVerificationResult.LockedOut)
        assertEquals(SyncPairingController.LOCKOUT_MS, (fifthRes as PairingVerificationResult.LockedOut).retryAfterMs)
        assertTrue(controller.isLockedOut())

        val rotatedSession = controller.getCurrentPairingSessionRaw()
        assertNotNull(rotatedSession)
        assertNotEquals("Ephemeral code must rotate immediately on lockout", session2.code, rotatedSession!!.code)

        // Even the newly rotated valid code must be rejected during lockout
        fakeNow += 59_999L
        assertTrue(controller.isLockedOut())
        assertFalse(controller.verifyPairingCode(rotatedSession.code))

        // Once 60s lockout elapses, rotated code is accepted
        fakeNow += 1L
        assertFalse(controller.isLockedOut())
        assertTrue(controller.verifyPairingCode(rotatedSession.code))
    }

    @Test
    fun t001_pairingUriV2RoundTripAndEncryptedDeviceStorePersistence() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_sync_v2_uri_and_store_prefs"
        var fakeNow = 5_000_000L
        val controller = SyncPairingController(
            context = context,
            nowMs = { fakeNow },
            prefsName = prefsName
        )
        controller.clearAllDevices()

        val session = controller.startOrRotatePairingSession()
        val payload = PairingQrPayloadV2(
            ip = "192.168.1.42",
            port = 8766,
            code = session.code,
            publicKeyBase64 = session.publicKeyBase64,
            fingerprint = session.fingerprint,
            tvName = "Living Room Google TV"
        )
        val uri = SyncPairingController.buildPairingUriV2(payload)
        assertTrue(uri.startsWith("setplay://pair?v=2&"))

        val parsed = SyncPairingController.parsePairingUriV2(uri)
        assertNotNull(parsed)
        assertEquals(payload, parsed)

        // Reject legacy or tampered-fingerprint URIs
        assertNull(SyncPairingController.parsePairingUriV2("setplay://sync?ip=192.168.1.42&port=8765&pin=123456"))
        assertNull(SyncPairingController.parsePairingUriV2(uri.replace("fp=${payload.fingerprint}", "fp=0000")))

        // Save 6 devices -> verify encrypted at rest and capped at 5 most recent
        for (idx in 1..6) {
            fakeNow += 1_000L
            controller.savePairedDevice(
                PairedDeviceRecord(
                    deviceId = "phone_$idx",
                    deviceName = "Owner Phone $idx",
                    sharedKeyBase64 = "c2VjcmV0LWtleS1iYXNlNjQtMDAwMDAwMDAwMDAwMDAw$idx",
                    pairedAtMs = fakeNow,
                    lastSeenMs = fakeNow
                )
            )
        }

        // Inspect raw SharedPreferences value to confirm zero plaintext leakage
        val rawStored = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
            .getString(SyncPairingController.KEY_ENCRYPTED_DEVICES, "")
            .orEmpty()
        assertTrue(
            "Stored device blob must be encrypted via SecurityManager",
            rawStored.startsWith(SecurityManager.ENCRYPTED_PREFIX) || rawStored.startsWith(SecurityManager.FALLBACK_PREFIX)
        )
        assertFalse("Raw prefs must never contain plaintext device name", rawStored.contains("Owner Phone 6"))
        assertFalse("Raw prefs must never contain plaintext shared key", rawStored.contains("c2VjcmV0LWtleS1iYXNlNjQt"))

        // Reload in a fresh controller instance and verify 5-device cap (phone_1 evicted)
        val reloaded = SyncPairingController(
            context = context,
            nowMs = { fakeNow },
            prefsName = prefsName
        )
        val devices = reloaded.getPairedDevices()
        assertEquals(5, devices.size)
        assertNull("Oldest device should be evicted when exceeding 5", reloaded.getPairedDevice("phone_1"))
        assertNotNull(reloaded.getPairedDevice("phone_6"))

        // Single-Phone Session Lease + revoke + clear
        reloaded.grantControlLease("phone_6")
        assertEquals("phone_6", reloaded.getActiveControllerDeviceId())
        assertTrue(reloaded.revokeDevice("phone_6"))
        assertNull("Revoking active controller must release lease", reloaded.getActiveControllerDeviceId())
        assertEquals(4, reloaded.getPairedDevices().size)

        reloaded.clearAllDevices()
        assertTrue(reloaded.getPairedDevices().isEmpty())
    }

    @Test
    fun t001_lanWebSocketServerAndClientExchangeEncryptedFramesOverLoopback() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tvPair = SyncCryptoEngine.generateEcdhKeyPair()
        val phonePair = SyncCryptoEngine.generateEcdhKeyPair()
        val salt = "W4R8T2".toByteArray(Charsets.UTF_8)
        val sharedKey = SyncCryptoEngine.deriveSharedAesKey(tvPair.private, phonePair.public, salt)

        val syncManager = TvSyncManager(context)
        val client = LanWebSocketClient(
            sharedKeyProvider = { sharedKey },
            reconnectInitialDelayMs = 200L,
            maxReconnectAttempts = 1
        )
        try {
            val bindResult = syncManager.bindV2WebSocketEndpoint(
                sharedKeyProvider = { sharedKey },
                preferredPort = 0,
                bindAddress = "127.0.0.1"
            )
            assertTrue("bindV2WebSocketEndpoint should succeed", bindResult.isSuccess)
            val boundPort = bindResult.getOrThrow()
            assertTrue(boundPort > 0)
            val server: LanWebSocketServer = requireNotNull(syncManager.getV2WebSocketServer())
            assertEquals(TransportConnectionState.CONNECTED, server.connectionState.value)

            val serverReceived = CompletableDeferred<String>()
            val clientReceived = CompletableDeferred<String>()

            val serverCollector = launch(Dispatchers.IO, start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                serverReceived.complete(server.incomingFrames.first())
            }
            val clientCollector = launch(Dispatchers.IO, start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                clientReceived.complete(client.incomingFrames.first())
            }

            client.connect("ws://127.0.0.1:$boundPort/ws/sync/v2")
            withTimeout(5_000L) {
                client.connectionState.first { it == TransportConnectionState.CONNECTED }
            }

            // Client -> Server encrypted frame
            val clientPayload = """{"seq":10,"cmd":"ZAP_NEXT","source":"phone"}"""
            val sendToServer = client.sendEncryptedFrame(clientPayload)
            assertTrue("Client sendEncryptedFrame must succeed", sendToServer.isSuccess)
            assertEquals(clientPayload, withTimeout(5_000L) { serverReceived.await() })

            // Server -> Client encrypted frame
            val serverPayload = """{"seq":11,"state":"PLAYING","title":"Al Aoula HD"}"""
            val sendToClient = server.sendEncryptedFrame(serverPayload)
            assertTrue("Server sendEncryptedFrame must succeed", sendToClient.isSuccess)
            assertEquals(serverPayload, withTimeout(5_000L) { clientReceived.await() })

            serverCollector.cancel()
            clientCollector.cancel()
        } finally {
            client.disconnect()
            syncManager.stopV2WebSocketTransport()
            syncManager.shutdown()
        }

        assertEquals(TransportConnectionState.DISCONNECTED, client.connectionState.value)
        assertNull(syncManager.getV2WebSocketServer())
    }
}
