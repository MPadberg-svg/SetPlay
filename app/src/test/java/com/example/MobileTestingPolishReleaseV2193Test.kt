package com.example

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM release gate for SetPlay AND v2.20.0 (versionCode 49; capping PH-35..PH-38):
 * - Confirms gradle.properties declares SETPLAY_VERSION_CODE=49 and SETPLAY_VERSION_NAME=2.20.0.
 * - Guards against stale 47 / 2.19.2 version pins anywhere under app/src/test/.
 * - Verifies PH-35, PH-36, PH-37, and PH-38 contract markers remain intact in main sources.
 */
class MobileTestingPolishReleaseV2193Test {

    private fun resolveProjectFile(relativeFromRoot: String): File {
        val fromRoot = File(relativeFromRoot)
        if (fromRoot.exists()) return fromRoot
        val fromApp = File("..", relativeFromRoot)
        if (fromApp.exists()) return fromApp
        error("Could not locate $relativeFromRoot from ${File(".").absolutePath}")
    }

    @Test
    fun gradleProperties_declaresVersion48And2_19_3_andZeroStaleV2192Pins() {
        val gradleProps = resolveProjectFile("gradle.properties").readText()
        assertTrue(
            "Expected SETPLAY_VERSION_CODE=49 in gradle.properties",
            gradleProps.contains("SETPLAY_VERSION_CODE=49")
        )
        assertTrue(
            "Expected SETPLAY_VERSION_NAME=2.20.0 in gradle.properties",
            gradleProps.contains("SETPLAY_VERSION_NAME=2.20.0")
        )

        val staleCode = "SETPLAY_VERSION_CODE=" + "47"
        val staleName = "SETPLAY_VERSION_NAME=" + "2.19.2"
        val testRoot = resolveProjectFile("app/src/test")
        val offendingFiles = testRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "MobileTestingPolishReleaseV2193Test.kt" }
            .filter { file ->
                val text = file.readText()
                text.contains(staleCode) || text.contains(staleName)
            }
            .map { it.name }
            .toList()
        assertTrue(
            "Found stale 47 / 2.19.2 version pins in: $offendingFiles",
            offendingFiles.isEmpty()
        )
    }

    @Test
    fun releaseV2193_preservesPh35ThroughPh38ContractMarkers() {
        // PH-35: Xtream expiration & account info stream shortcut
        val daoSrc = resolveProjectFile("app/src/main/java/com/example/data/local/StreamVaultDao.kt").readText()
        assertTrue(daoSrc.contains("updateXtreamAccountMeta"))
        assertTrue(daoSrc.contains("findProviderAccountInfoStream"))
        val playlistsSrc = resolveProjectFile("app/src/main/java/com/example/ui/playlists/PlaylistsScreen.kt").readText()
        assertTrue(playlistsSrc.contains("active_account_info_stream_btn"))

        // PH-36: Subtitles matching, scale persistence, and Media3 SubtitleView fractional size
        val wyzieSrc = resolveProjectFile("app/src/main/java/com/example/data/remote/WyzieSubtitleService.kt").readText()
        assertTrue(wyzieSrc.contains("extractMediaHints"))
        val trackMgrSrc = resolveProjectFile("app/src/main/java/com/example/player/core/PlayerTrackManager.kt").readText()
        assertTrue(trackMgrSrc.contains("saveSubtitleScaleFactor"))
        val playerScreenSrc = resolveProjectFile("app/src/main/java/com/example/ui/player/PlayerScreen.kt").readText()
        assertTrue(playerScreenSrc.contains("setFractionalTextSize"))
        val tvPlayerScreenSrc = resolveProjectFile("app/src/main/java/com/example/ui/player/tv/TvPlayerScreen.kt").readText()
        assertTrue(tvPlayerScreenSrc.contains("setFractionalTextSize"))

        // PH-37: Continue Watching / Recently Watched management & version badges
        val repoSrc = resolveProjectFile("app/src/main/java/com/example/data/repository/IptvRepository.kt").readText()
        assertTrue(repoSrc.contains("removeFromContinueWatching"))
        assertTrue(repoSrc.contains("removeFromRecentlyWatched"))
        val vodScreenSrc = resolveProjectFile("app/src/main/java/com/example/ui/vod/VodScreen.kt").readText()
        assertTrue(vodScreenSrc.contains("extractContinueWatchingVersionBadge"))

        // PH-38: Kickoff stale PPV date guard & non-regional backup separation
        val footballRepoSrc = resolveProjectFile("app/src/main/java/com/example/data/repository/FootballRepository.kt").readText()
        assertTrue(footballRepoSrc.contains("isPlaylistStreamDateCompatibleWithMatch"))
        val matchDialogSrc = resolveProjectFile("app/src/main/java/com/example/ui/home/MatchCenterDialog.kt").readText()
        assertTrue(matchDialogSrc.contains("kickoff_foreign_playlist_row"))
    }
}
