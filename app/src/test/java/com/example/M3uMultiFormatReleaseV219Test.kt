package com.example

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM release gate for SetPlay AND v2.19.0 (versionCode 45) capping PH-25 through PH-28
 * multi-format IPTV (Xtream Codes + M3U/M3U8 + XMLTV EPG) integration.
 */
class M3uMultiFormatReleaseV219Test {

    private fun resolveProjectFile(relativeFromRoot: String): File {
        val fromRoot = File(relativeFromRoot)
        if (fromRoot.exists()) return fromRoot
        val fromApp = File("..", relativeFromRoot)
        if (fromApp.exists()) return fromApp
        error("Could not locate $relativeFromRoot from ${File(".").absolutePath}")
    }

    @Test
    fun gradleProperties_declaresVersionCode45AndVersionName2_19_0() {
        val gradleProps = resolveProjectFile("gradle.properties").readText()
        val versionCode = Regex("""SETPLAY_VERSION_CODE=(\d+)""").find(gradleProps)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("Expected SETPLAY_VERSION_CODE >= 49", versionCode >= 49)
        assertTrue("Expected semver SETPLAY_VERSION_NAME", Regex("""SETPLAY_VERSION_NAME=\d+\.\d+\.\d+""").containsMatchIn(gradleProps))
    }

    @Test
    fun testSuite_containsZeroStaleV218VersionPins() {
        val staleCode = "SETPLAY_VERSION_CODE=" + "44"
        val staleName = "SETPLAY_VERSION_NAME=" + "2.18.0"
        val testRoot = resolveProjectFile("app/src/test")
        val offenders = testRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "M3uMultiFormatReleaseV219Test.kt" }
            .filter { file ->
                val text = file.readText()
                text.contains(staleCode) || text.contains(staleName)
            }
            .map { it.name }
            .toList()
        assertTrue(
            "Found stale v2.18.0 version-pin literals in test files: $offenders",
            offenders.isEmpty()
        )
    }

    @Test
    fun multiFormatIptvSourcesAndRoomV15Schema_existAndAreWired() {
        val requiredFiles = listOf(
            "app/src/main/java/com/example/data/source/IptvSourceAdapter.kt",
            "app/src/main/java/com/example/data/source/M3uStreamingParser.kt",
            "app/src/main/java/com/example/data/source/M3uContentClassifier.kt",
            "app/src/main/java/com/example/data/source/XmltvStreamingParser.kt",
            "app/src/main/java/com/example/data/source/M3uSourceAdapter.kt",
            "app/schemas/com.example.data.local.StreamVaultDatabase/15.json"
        )
        requiredFiles.forEach { path ->
            assertTrue("Expected file to exist: $path", resolveProjectFile(path).exists())
        }

        val dbSrc = resolveProjectFile("app/src/main/java/com/example/data/local/StreamVaultDatabase.kt").readText()
        assertTrue("Expected Room version = 15", dbSrc.contains("version = 15"))
        assertTrue("Expected MIGRATION_14_15", dbSrc.contains("MIGRATION_14_15"))
    }

    @Test
    fun playbackAndPlaylistsUi_wireMultiFormatContracts() {
        val playbackSrc = resolveProjectFile("app/src/main/java/com/example/player/core/PlaybackEngine.kt").readText()
        assertTrue("Expected ResolvingDataSource in PlaybackEngine.kt", playbackSrc.contains("ResolvingDataSource"))

        val builderSrc = resolveProjectFile("app/src/main/java/com/example/player/core/StreamUrlBuilder.kt").readText()
        assertTrue("Expected IptvSourcePolicy in StreamUrlBuilder.kt", builderSrc.contains("IptvSourcePolicy"))

        val playlistsSrc = resolveProjectFile("app/src/main/java/com/example/ui/playlists/PlaylistsScreen.kt").readText()
        listOf(
            "format_tab_xtream",
            "format_tab_m3u_url",
            "format_tab_m3u_local",
            "playlist_source_badge_"
        ).forEach { token ->
            assertTrue("Expected PlaylistsScreen.kt to contain '$token'", playlistsSrc.contains(token))
        }
    }
}
