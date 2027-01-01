package com.example

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM release gate for SetPlay AND v2.20.0 (versionCode 49), capping PH-39..PH-43:
 * - Confirms gradle.properties declares SETPLAY_VERSION_CODE >= 49 and a valid semver SETPLAY_VERSION_NAME.
 * - Verifies PH-39 (Hold-and-Slide Speed Boost) and PH-40..PH-43 (Sync v3) production contracts.
 */
class SyncV3AndHoldSpeedReleaseV2200Test {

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
    fun gradleProperties_declaresVersion49And2_20_0_withZeroStalePreviousPins() {
        val gradleProps = resolveProjectFile("gradle.properties").readText()
        val versionCode = Regex("""SETPLAY_VERSION_CODE=(\d+)""").find(gradleProps)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("Expected SETPLAY_VERSION_CODE >= 49", versionCode >= 49)
        assertTrue("Expected semver SETPLAY_VERSION_NAME", Regex("""SETPLAY_VERSION_NAME=\d+\.\d+\.\d+""").containsMatchIn(gradleProps))

        val staleCode = "SETPLAY_VERSION_CODE=" + "48"
        val staleName = "SETPLAY_VERSION_NAME=" + "2.19." + "3"
        val testDir = resolveProjectFile("src/test/java/com/example")
        val offendingFiles = testDir.listFiles()
            ?.filter { it.isFile && it.extension == "kt" }
            ?.filter { file ->
                val text = file.readText()
                text.contains(staleCode) || text.contains(staleName)
            }
            ?.map { it.name }
            .orEmpty()
        assertTrue(
            "Found stale 48 / previous version pins in tests: $offendingFiles",
            offendingFiles.isEmpty()
        )
    }

    @Test
    fun ph39HoldSpeedGestureContracts_remainIntact() {
        val gestureZonesSrc = resolveProjectFile("src/main/java/com/example/ui/player/phone/GestureZones.kt").readText()
        val phonePlayerSrc = resolveProjectFile("src/main/java/com/example/ui/player/phone/PhonePlayerScreen.kt").readText()

        assertTrue(gestureZonesSrc.contains("class HoldSpeedGestureController"))
        assertTrue(gestureZonesSrc.contains("fun isInHoldSpeedZone("))

        assertTrue(phonePlayerSrc.contains("phoneHoldSpeedGesture"))
        assertTrue(phonePlayerSrc.contains("phone_hold_speed_boost_pill"))
        assertFalse(
            "PhonePlayerScreen.kt must not regress to shadowElevation = 10.dp",
            phonePlayerSrc.contains("shadowElevation = 10.dp")
        )
    }

    @Test
    fun ph40ToPh43SyncV3Contracts_remainIntact() {
        val deltaEngineSrc = resolveProjectFile("src/main/java/com/example/data/sync/SyncDeltaEngine.kt").readText()
        val capabilitiesSrc = resolveProjectFile("src/main/java/com/example/data/sync/SyncCapabilities.kt").readText()
        val coordinatorSrc = resolveProjectFile("src/main/java/com/example/data/sync/SyncCoordinator.kt").readText()
        val transportSrc = resolveProjectFile("src/main/java/com/example/data/sync/SyncTransport.kt").readText()
        val sheetSrc = resolveProjectFile("src/main/java/com/example/ui/sync/TvSyncCompanionSheet.kt").readText()

        assertTrue(deltaEngineSrc.contains("class HybridLogicalClock"))
        assertTrue(deltaEngineSrc.contains("fun receive("))
        assertTrue(deltaEngineSrc.contains("FRAME_KIND_ACK"))
        assertTrue(deltaEngineSrc.contains("excludeOriginDeviceId"))

        assertTrue(capabilitiesSrc.contains("FRAME_KIND_HELLO"))
        assertTrue(capabilitiesSrc.contains("object SyncCapabilityRegistry"))
        assertTrue(capabilitiesSrc.contains("data class SyncDiagnosticsState"))
        assertTrue(coordinatorSrc.contains("class SyncCoordinator"))
        assertTrue(coordinatorSrc.contains("fun filterOutgoingEntries("))

        assertTrue(transportSrc.contains("HEADER_DEVICE_ID"))
        assertTrue(transportSrc.contains("clientKeyResolver"))

        assertTrue(sheetSrc.contains("sync_v3_diagnostics_card"))
        assertTrue(sheetSrc.contains("sync_now_button"))
    }
}
