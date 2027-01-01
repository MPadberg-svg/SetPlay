package com.example

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Single authoritative pure-JVM release gate for SetPlay AND v2.21.0 (versionCode 50).
 *
 * Replaces per-file exact version pins across legacy test suites so future release cuts
 * update only `gradle.properties` and this gate.
 */
class ReleaseVersionGateTest {

    private fun resolveRepoFile(relativePath: String): File {
        val candidates = listOf(File(relativePath), File("..", relativePath))
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate $relativePath from ${File(".").absolutePath}")
    }

    @Test
    fun gradleProperties_declaresExactV2210ReleaseCut() {
        val gradleProps = resolveRepoFile("gradle.properties").readText()
        assertTrue(
            "Expected SETPLAY_VERSION_CODE=50 in gradle.properties",
            gradleProps.contains("SETPLAY_VERSION_CODE=50")
        )
        assertTrue(
            "Expected SETPLAY_VERSION_NAME=2.21.0 in gradle.properties",
            gradleProps.contains("SETPLAY_VERSION_NAME=2.21.0")
        )

        val staleCode = "SETPLAY_VERSION_CODE=" + "49"
        val staleName = "SETPLAY_VERSION_NAME=" + "2.20.0"
        assertFalse(
            "Found stale versionCode in gradle.properties",
            gradleProps.contains(staleCode)
        )
        assertFalse(
            "Found stale versionName in gradle.properties",
            gradleProps.contains(staleName)
        )
    }

    @Test
    fun androidManifest_remainsFreeOfRequestInstallPackages() {
        val manifest = resolveRepoFile("app/src/main/AndroidManifest.xml").readText()
        assertFalse(
            "AndroidManifest.xml must not request REQUEST_INSTALL_PACKAGES (Play Creator Program compliance)",
            manifest.contains("REQUEST_INSTALL_PACKAGES")
        )
    }

    @Test
    fun v2210MilestoneDeliverables_existWithExpectedContracts() {
        // PH-46: In-App GitHub Release Update Checker
        val updateChecker = resolveRepoFile(
            "app/src/main/java/com/example/data/remote/GitHubUpdateChecker.kt"
        )
        assertTrue("Expected GitHubUpdateChecker.kt to exist", updateChecker.exists())

        // PH-47: Encrypted .setplay Vault Backup & Restore
        val vaultCrypto = resolveRepoFile(
            "app/src/main/java/com/example/data/sync/VaultBackupCrypto.kt"
        )
        val vaultManager = resolveRepoFile(
            "app/src/main/java/com/example/data/sync/VaultBackupManager.kt"
        )
        assertTrue("Expected VaultBackupCrypto.kt to exist", vaultCrypto.exists())
        assertTrue("Expected VaultBackupManager.kt to exist", vaultManager.exists())

        // PH-48: KickOff Finished-Match Reconciliation & Live Clock Guard
        val workerSrc = resolveRepoFile("cloudflare-worker/src/index.ts").readText()
        assertTrue(
            "Expected cloudflare-worker/src/index.ts to define STALE_LIVE_MAX_AGE_MS",
            workerSrc.contains("STALE_LIVE_MAX_AGE_MS")
        )
        assertTrue(
            "Expected cloudflare-worker/src/index.ts to define hasActiveLiveMatches",
            workerSrc.contains("hasActiveLiveMatches")
        )

        // PH-49: Cinema & Android TV Playback Polish runtime wiring
        val tvPlayerSrc = resolveRepoFile(
            "app/src/main/java/com/example/ui/player/tv/TvPlayerScreen.kt"
        ).readText()
        assertTrue(
            "Expected TvPlayerScreen.kt to wire TvCinemaPlaybackSettingsSection",
            tvPlayerSrc.contains("TvCinemaPlaybackSettingsSection")
        )
        assertTrue(
            "Expected TvPlayerScreen.kt to wire toCaptionStyleCompat()",
            tvPlayerSrc.contains("toCaptionStyleCompat()")
        )
    }
}
