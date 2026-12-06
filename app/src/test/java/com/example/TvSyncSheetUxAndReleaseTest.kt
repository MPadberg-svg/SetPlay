package com.example

import com.example.data.sync.PairingQrPayloadV2
import com.example.data.sync.SyncCryptoEngine
import com.example.data.sync.SyncPairingController
import com.example.ui.sync.parseAnyPairingUri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TvSyncSheetUxAndReleaseTest {

    private fun resolveProjectFile(relPath: String): File {
        val candidates = listOf(
            File(relPath),
            File("app/$relPath"),
            File("../$relPath")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("File not found for $relPath (cwd=${File(".").absolutePath})")
    }

    @Test
    fun `gradle properties declares SETPLAY_VERSION_CODE 39 and SETPLAY_VERSION_NAME 2_15_0`() {
        val gradleProps = resolveProjectFile("gradle.properties").readText()
        val codeMatch = Regex("""SETPLAY_VERSION_CODE=(\d+)""").find(gradleProps)
        val versionCode = codeMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue(
            "Expected SETPLAY_VERSION_CODE >= 39 in gradle.properties, found $versionCode",
            versionCode >= 39
        )
        assertTrue(
            "Expected SETPLAY_VERSION_NAME=2.15.0 in gradle.properties",
            gradleProps.contains("SETPLAY_VERSION_NAME=2.15.0")
        )
    }

    @Test
    fun `TvSyncCompanionSheet removes triple close button and protocol URI jargon while preserving SetPlayOutlinedTextField`() {
        val sheetSrc = resolveProjectFile("src/main/java/com/example/ui/sync/TvSyncCompanionSheet.kt").readText()

        assertFalse(
            "Expected leaked protocol URI jargon removed from TvSyncCompanionSheet.kt UI copy",
            sheetSrc.contains("Supports encrypted Sync v2 (setplay://pair?v=2)")
        )
        assertFalse(
            "Expected redundant 'Close Camera QR Scanner' toggle label removed from TvSyncCompanionSheet.kt",
            sheetSrc.contains("Close Camera QR Scanner")
        )
        assertFalse(
            "Expected legacy '6-Digit Pairing PIN / Code' label removed from TvSyncCompanionSheet.kt",
            sheetSrc.contains("6-Digit Pairing PIN / Code")
        )

        assertTrue(
            "Expected friendly QR scanner subtitle in TvSyncCompanionSheet.kt",
            sheetSrc.contains("Point your camera at the QR code shown on SetPlay TV")
        )
        assertTrue(
            "Expected unified manual pairing header in TvSyncCompanionSheet.kt",
            sheetSrc.contains("Manual Pairing (IP & 6-Character Code)")
        )
        assertTrue(
            "Expected SetPlayOutlinedTextField in TvSyncCompanionSheet.kt",
            sheetSrc.contains("SetPlayOutlinedTextField(")
        )
        assertTrue(
            "Expected single Cancel Scan action inside camera scanner card",
            sheetSrc.contains("Cancel Scan")
        )
        assertTrue(
            "Expected parseAnyPairingUri preserved in TvSyncCompanionSheet.kt",
            sheetSrc.contains("fun parseAnyPairingUri(")
        )
    }

    @Test
    fun `MainViewModel and TvSyncManager replace port validation jargon with 6-character pairing code message`() {
        val vmSrc = resolveProjectFile("src/main/java/com/example/ui/viewmodel/MainViewModel.kt").readText()
        val mgrSrc = resolveProjectFile("src/main/java/com/example/data/sync/TvSyncManager.kt").readText()

        assertFalse(
            "Expected legacy port validation message absent from MainViewModel.kt",
            vmSrc.contains("Please enter a valid TV IP address, port, and pairing code.")
        )
        assertFalse(
            "Expected legacy port validation message absent from TvSyncManager.kt",
            mgrSrc.contains("Please enter a valid TV IP address, port, and pairing code.")
        )
        assertTrue(
            "Expected clean validation message in MainViewModel.kt",
            vmSrc.contains("Enter a valid TV IP address and 6-character pairing code.")
        )
        assertTrue(
            "Expected clean validation message in TvSyncManager.kt",
            mgrSrc.contains("Enter a valid TV IP address and 6-character pairing code.")
        )
    }

    @Test
    fun `parseAnyPairingUri parses both Sync v2 and legacy pairing URIs`() {
        val keyPair = SyncCryptoEngine.generateEcdhKeyPair()
        val pubB64 = SyncCryptoEngine.encodePublicKeyBase64(keyPair.public)
        val fp = SyncCryptoEngine.computeKeyFingerprint(pubB64)
        val payload = PairingQrPayloadV2(
            ip = "192.168.1.50",
            port = 8765,
            code = "ABC-234",
            publicKeyBase64 = pubB64,
            fingerprint = fp,
            tvName = "Living Room Google TV"
        )
        val v2Uri = SyncPairingController.buildPairingUriV2(payload)
        val v2Parsed = parseAnyPairingUri(v2Uri)
        assertNotNull("Expected Sync v2 pairing URI to parse", v2Parsed)
        assertEquals("192.168.1.50", v2Parsed?.ip)
        assertEquals(8765, v2Parsed?.port)
        assertEquals("ABC234", v2Parsed?.codeOrPin)

        val legacyParsed = parseAnyPairingUri("setplay://sync?ip=192.168.1.77&port=8765&pin=943746")
        assertNotNull("Expected legacy pairing URI to parse", legacyParsed)
        assertEquals("192.168.1.77", legacyParsed?.ip)
        assertEquals(8765, legacyParsed?.port)
        assertEquals("943746", legacyParsed?.codeOrPin)
    }
}
