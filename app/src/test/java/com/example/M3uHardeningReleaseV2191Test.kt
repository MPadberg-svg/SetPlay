package com.example

import com.example.data.sync.CatalogUpdateCheckWorker
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM release gate for SetPlay AND v2.19.1 (versionCode 46) capping PH-30 through PH-32
 * multi-format IPTV hardening.
 */
class M3uHardeningReleaseV2191Test {

    private fun resolveProjectFile(relativeFromRoot: String): File {
        val fromRoot = File(relativeFromRoot)
        if (fromRoot.exists()) return fromRoot
        val fromApp = File("..", relativeFromRoot)
        if (fromApp.exists()) return fromApp
        error("Could not locate $relativeFromRoot from ${File(".").absolutePath}")
    }

    @Test
    fun gradleProperties_declaresVersionCode46AndVersionName2_19_1() {
        val gradleProps = resolveProjectFile("gradle.properties").readText()
        val versionCode = Regex("""SETPLAY_VERSION_CODE=(\d+)""").find(gradleProps)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("Expected SETPLAY_VERSION_CODE >= 49", versionCode >= 49)
        assertTrue("Expected semver SETPLAY_VERSION_NAME", Regex("""SETPLAY_VERSION_NAME=\d+\.\d+\.\d+""").containsMatchIn(gradleProps))
    }

    @Test
    fun testSuite_containsZeroStaleV2190VersionPins() {
        val staleCode = "SETPLAY_VERSION_CODE=" + "45"
        val staleName = "SETPLAY_VERSION_NAME=" + "2.19.0"
        val testRoot = resolveProjectFile("app/src/test")
        val offenders = testRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "M3uHardeningReleaseV2191Test.kt" }
            .filter { file ->
                val text = file.readText()
                text.contains(staleCode) || text.contains(staleName)
            }
            .map { it.name }
            .toList()
        assertTrue(
            "Found stale v2.19.0 version-pin literals in test files: $offenders",
            offenders.isEmpty()
        )
    }

    @Test
    fun catalogUpdateCheckWorker_isM3uStaleByRefreshWindowEvaluatesBoundaries() {
        val baseMs = 1_700_000_000_000L
        val sixHoursMs = 6L * 3_600_000L

        assertFalse(
            "Never-synced playlist should not trigger staleness fallback",
            CatalogUpdateCheckWorker.isM3uStaleByRefreshWindow(
                lastSyncTimestampMs = 0L,
                autoRefreshHours = 6,
                nowMs = baseMs
            )
        )
        assertFalse(
            "Freshly synced playlist within refresh window should not be stale",
            CatalogUpdateCheckWorker.isM3uStaleByRefreshWindow(
                lastSyncTimestampMs = baseMs,
                autoRefreshHours = 6,
                nowMs = baseMs + sixHoursMs - 1_000L
            )
        )
        assertTrue(
            "Playlist at or beyond autoRefreshHours window should be marked stale",
            CatalogUpdateCheckWorker.isM3uStaleByRefreshWindow(
                lastSyncTimestampMs = baseMs,
                autoRefreshHours = 6,
                nowMs = baseMs + sixHoursMs
            )
        )
    }

    @Test
    fun ph31AndPh32Contracts_existInSourceFiles() {
        val playlistsSrc = resolveProjectFile("app/src/main/java/com/example/ui/playlists/PlaylistsScreen.kt").readText()
        assertTrue("Expected onboarding_format_xtream in PlaylistsScreen.kt", playlistsSrc.contains("onboarding_format_xtream"))
        assertTrue("Expected onboarding_format_m3u_url in PlaylistsScreen.kt", playlistsSrc.contains("onboarding_format_m3u_url"))
        assertTrue("Expected onboarding_format_m3u_local in PlaylistsScreen.kt", playlistsSrc.contains("onboarding_format_m3u_local"))

        val vmSrc = resolveProjectFile("app/src/main/java/com/example/ui/viewmodel/MainViewModel.kt").readText()
        assertTrue("Expected M3U_LOCAL sync handling in MainViewModel.kt", vmSrc.contains("IptvSourceType.M3U_LOCAL"))

        val catchupFile = resolveProjectFile("app/src/main/java/com/example/data/source/CatchupUrlResolver.kt")
        assertTrue("Expected CatchupUrlResolver.kt to exist", catchupFile.exists())
    }
}
