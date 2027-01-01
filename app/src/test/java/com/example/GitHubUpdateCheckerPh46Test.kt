package com.example

import com.example.data.remote.GitHubUpdateChecker
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PH-46 (T-115): Pure JVM unit & source-contract tests for the GitHub Releases Update Checker
 * (Google Play Creator Program-compliant zero-permission release-page flow).
 */
class GitHubUpdateCheckerPh46Test {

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
    fun semVerHelpers_normalizeAndCompareAccurately() {
        assertEquals("2.21.0", GitHubUpdateChecker.normalizeSemVer("v2.21.0"))
        assertEquals("2.20.1", GitHubUpdateChecker.normalizeSemVer("AND v2.20.1"))
        assertEquals("2.20.0", GitHubUpdateChecker.normalizeSemVer("V2.20.0-beta.1"))

        assertTrue(GitHubUpdateChecker.isNewerVersion("v2.21.0", "2.20.0"))
        assertTrue(GitHubUpdateChecker.isNewerVersion("2.20.1", "2.20.0"))
        assertTrue(GitHubUpdateChecker.isNewerVersion("2.10.0", "2.9.9"))
        assertEquals(0, GitHubUpdateChecker.compareSemVer("2.20.0", "v2.20.0"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("2.20.0", "v2.20.0"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("2.19.4", "2.20.0"))
        assertTrue(GitHubUpdateChecker.compareSemVer("2.19.4", "2.20.0") < 0)
    }

    @Test
    fun parseLatestReleaseJson_selectsMatchingEditionAssetAndRejectsDraftOrPrerelease() {
        val releaseJson = """
            {
              "tag_name": "v2.21.0",
              "body": "### What's New\n- Sync v3 diagnostics polish",
              "html_url": "https://github.com/MPadberg-svg/SetPlay/releases/tag/v2.21.0",
              "draft": false,
              "prerelease": false,
              "published_at": "2026-12-26T12:00:00Z",
              "assets": [
                {
                  "name": "SetPlay-Phone.apk",
                  "browser_download_url": "https://github.com/MPadberg-svg/SetPlay/releases/download/v2.21.0/SetPlay-Phone.apk",
                  "size": 41234567
                },
                {
                  "name": "SetPlay-TV.apk",
                  "browser_download_url": "https://github.com/MPadberg-svg/SetPlay/releases/download/v2.21.0/SetPlay-TV.apk",
                  "size": 42345678
                }
              ]
            }
        """.trimIndent()

        val phoneRelease = GitHubUpdateChecker.parseLatestReleaseJson(releaseJson, isTv = false)
        assertNotNull(phoneRelease)
        assertEquals("2.21.0", phoneRelease!!.versionName)
        assertEquals(GitHubUpdateChecker.PHONE_APK_NAME, phoneRelease.apkFileName)
        assertTrue(phoneRelease.apkDownloadUrl.endsWith("/SetPlay-Phone.apk"))
        assertEquals(41234567L, phoneRelease.apkSizeBytes)

        val tvRelease = GitHubUpdateChecker.parseLatestReleaseJson(releaseJson, isTv = true)
        assertNotNull(tvRelease)
        assertEquals(GitHubUpdateChecker.TV_APK_NAME, tvRelease!!.apkFileName)
        assertTrue(tvRelease.apkDownloadUrl.endsWith("/SetPlay-TV.apk"))
        assertEquals(42345678L, tvRelease.apkSizeBytes)

        val draftJson = releaseJson.replace("\"draft\": false", "\"draft\": true")
        assertNull(GitHubUpdateChecker.parseLatestReleaseJson(draftJson, isTv = false))

        val preReleaseJson = releaseJson.replace("\"prerelease\": false", "\"prerelease\": true")
        assertNull(GitHubUpdateChecker.parseLatestReleaseJson(preReleaseJson, isTv = true))

        val missingAssetJson = """
            {
              "tag_name": "v2.21.0",
              "body": "Release notes only",
              "html_url": "https://github.com/MPadberg-svg/SetPlay/releases/tag/v2.21.0",
              "draft": false,
              "prerelease": false,
              "published_at": "2026-12-26T12:00:00Z",
              "assets": []
            }
        """.trimIndent()
        val fallbackRelease = GitHubUpdateChecker.parseLatestReleaseJson(missingAssetJson, isTv = false)
        assertNotNull(fallbackRelease)
        assertEquals("", fallbackRelease!!.apkDownloadUrl)
        assertEquals("https://github.com/MPadberg-svg/SetPlay/releases/tag/v2.21.0", fallbackRelease.htmlUrl)
    }

    @Test
    fun sourceContracts_wireViewModelUiAndPreserveCreatorProgramManifestCompliance() {
        val manifestSrc = resolveProjectFile("src/main/AndroidManifest.xml").readText()
        val vmSrc = resolveProjectFile("src/main/java/com/example/ui/viewmodel/MainViewModel.kt").readText()
        val activitySrc = resolveProjectFile("src/main/java/com/example/MainActivity.kt").readText()
        val gradleProps = resolveProjectFile("gradle.properties").readText()

        assertFalse(
            "Creator Program compliance: AndroidManifest.xml must not declare REQUEST_INSTALL_PACKAGES without explicit user opt-in",
            manifestSrc.contains("REQUEST_INSTALL_PACKAGES")
        )
        assertTrue(vmSrc.contains("val appUpdateState: StateFlow<AppUpdateState>"))
        assertTrue(vmSrc.contains("fun checkForAppUpdates("))
        assertTrue(activitySrc.contains("app_update_dialog"))
        assertTrue(activitySrc.contains("app_update_download_btn"))
        val versionCode = Regex("""SETPLAY_VERSION_CODE=(\d+)""").find(gradleProps)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("Expected SETPLAY_VERSION_CODE >= 49", versionCode >= 49)
        assertTrue("Expected semver SETPLAY_VERSION_NAME", Regex("""SETPLAY_VERSION_NAME=\d+\.\d+\.\d+""").containsMatchIn(gradleProps))
    }
}
