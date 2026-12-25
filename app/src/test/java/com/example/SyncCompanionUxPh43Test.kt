package com.example

import com.example.data.sync.SyncCapabilityRegistry
import com.example.data.sync.SyncHelloFrame
import com.example.data.sync.formatLastSyncedRelativeLabel
import com.example.data.sync.formatSyncedDomainLabels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * PH-43 (T-111): Pure JVM unit & source-contract tests for Sync v3 Companion UX Diagnostics.
 */
class SyncCompanionUxPh43Test {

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
    fun formatSyncedDomainLabels_returnsExpectedLabelsForPhoneTvSessionAndEmptyForNull() {
        assertEquals(emptyList<String>(), formatSyncedDomainLabels(null))

        val phoneHello = SyncHelloFrame(
            protocolVersion = SyncHelloFrame.CURRENT_PROTOCOL_VERSION,
            deviceId = "phone-01",
            deviceName = "Pixel Phone",
            edition = "PHONE",
            installId = "inst-phone",
            capabilities = SyncCapabilityRegistry.defaultCapabilitiesForEdition("PHONE"),
            supportedMatchDays = SyncCapabilityRegistry.defaultSupportedMatchDaysForEdition("PHONE")
        )
        val tvHello = SyncHelloFrame(
            protocolVersion = SyncHelloFrame.CURRENT_PROTOCOL_VERSION,
            deviceId = "tv-01",
            deviceName = "Living Room TV",
            edition = "TV",
            installId = "inst-tv",
            capabilities = SyncCapabilityRegistry.defaultCapabilitiesForEdition("TV"),
            supportedMatchDays = SyncCapabilityRegistry.defaultSupportedMatchDaysForEdition("TV")
        )

        val expected = listOf(
            "Sources",
            "Favorites",
            "Watch History",
            "Subtitles",
            "Kickoff Region",
            "Kickoff Teams (1-Way)"
        )

        val phonePerspective = SyncCapabilityRegistry.negotiate(phoneHello, tvHello)
        val tvPerspective = SyncCapabilityRegistry.negotiate(tvHello, phoneHello)

        assertEquals(expected, formatSyncedDomainLabels(phonePerspective))
        assertEquals(expected, formatSyncedDomainLabels(tvPerspective))
    }

    @Test
    fun formatLastSyncedRelativeLabel_formatsTimestampsDeterministically() {
        val nowMs = 1_750_000_000_000L

        assertEquals("Not synced yet", formatLastSyncedRelativeLabel(0L, nowMs))
        assertEquals("Not synced yet", formatLastSyncedRelativeLabel(-100L, nowMs))
        assertEquals("Just now", formatLastSyncedRelativeLabel(nowMs - 20_000L, nowMs))
        assertEquals("5m ago", formatLastSyncedRelativeLabel(nowMs - (5L * 60_000L), nowMs))
        assertEquals("2h ago", formatLastSyncedRelativeLabel(nowMs - (2L * 3_600_000L), nowMs))
        assertEquals("3d ago", formatLastSyncedRelativeLabel(nowMs - (3L * 86_400_000L), nowMs))
    }

    @Test
    fun syncCompanionSheet_wiresDiagnosticsCardAndPreservesUxContracts() {
        val sheetSrc = resolveProjectFile("src/main/java/com/example/ui/sync/TvSyncCompanionSheet.kt").readText()

        assertTrue(
            "Expected sync_v3_diagnostics_card testTag in TvSyncCompanionSheet.kt",
            sheetSrc.contains("sync_v3_diagnostics_card")
        )
        assertTrue(
            "Expected sync_now_button testTag in TvSyncCompanionSheet.kt",
            sheetSrc.contains("sync_now_button")
        )
        assertTrue(
            "Expected QR scanner guidance preserved in TvSyncCompanionSheet.kt",
            sheetSrc.contains("Point your camera at the QR code shown on SetPlay TV")
        )
        assertTrue(
            "Expected manual pairing header preserved in TvSyncCompanionSheet.kt",
            sheetSrc.contains("Manual Pairing (IP & 6-Character Code)")
        )
        assertTrue(
            "Expected SetPlayOutlinedTextField preserved in TvSyncCompanionSheet.kt",
            sheetSrc.contains("SetPlayOutlinedTextField(")
        )
        assertTrue(
            "Expected Cancel Scan preserved in TvSyncCompanionSheet.kt",
            sheetSrc.contains("Cancel Scan")
        )
        assertTrue(
            "Expected parseAnyPairingUri preserved in TvSyncCompanionSheet.kt",
            sheetSrc.contains("fun parseAnyPairingUri(")
        )
    }

    @Test
    fun mainViewModelAndMainActivity_exposeAndWireSyncDiagnosticsAndManualSync() {
        val vmSrc = resolveProjectFile("src/main/java/com/example/ui/viewmodel/MainViewModel.kt").readText()
        val activitySrc = resolveProjectFile("src/main/java/com/example/MainActivity.kt").readText()

        assertTrue(
            "Expected syncDiagnostics StateFlow in MainViewModel.kt",
            vmSrc.contains("val syncDiagnostics: StateFlow<SyncDiagnosticsState>")
        )
        assertTrue(
            "Expected triggerManualSyncNow() in MainViewModel.kt",
            vmSrc.contains("fun triggerManualSyncNow()")
        )
        assertTrue(
            "Expected MainActivity.kt to collect syncDiagnostics",
            activitySrc.contains("mainViewModel.syncDiagnostics.collectAsStateWithLifecycle()")
        )
        assertTrue(
            "Expected MainActivity.kt to pass syncDiagnostics to TvSyncModalSheet",
            activitySrc.contains("syncDiagnostics = syncDiagnostics")
        )
        assertTrue(
            "Expected MainActivity.kt to wire onTriggerManualSyncNow to triggerManualSyncNow()",
            activitySrc.contains("onTriggerManualSyncNow = {") &&
                activitySrc.contains("mainViewModel.triggerManualSyncNow()")
        )
    }
}
