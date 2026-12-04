package com.example

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TvPlayerPhase5PolishTest {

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
    fun `gradle properties declares SETPLAY_VERSION_CODE 36 and SETPLAY_VERSION_NAME 2_12_0`() {
        val gradleProps = resolveProjectFile("gradle.properties").readText()
        assertTrue(
            "Expected SETPLAY_VERSION_CODE=36 in gradle.properties",
            gradleProps.contains("SETPLAY_VERSION_CODE=36")
        )
        assertTrue(
            "Expected SETPLAY_VERSION_NAME=2.12.0 in gradle.properties",
            gradleProps.contains("SETPLAY_VERSION_NAME=2.12.0")
        )
    }

    @Test
    fun `zero ModalBottomSheet references exist across all Kotlin files in ui player tv`() {
        val tvDir = resolveProjectFile("src/main/java/com/example/ui/player/tv")
        val ktFiles = tvDir.listFiles { file -> file.isFile && file.name.endsWith(".kt") }.orEmpty()
        assertTrue("Expected Kotlin files in ui/player/tv", ktFiles.isNotEmpty())

        ktFiles.forEach { file ->
            val src = file.readText()
            assertFalse(
                "Expected zero ModalBottomSheet references in ${file.name}",
                src.contains("ModalBottomSheet")
            )
        }
    }

    @Test
    fun `TvSubtitleDrawer and TvEpisodeDrawer use PlayerCommonRows helpers and TvPlayerScreen has clean copy`() {
        val tvSubSrc = resolveProjectFile("src/main/java/com/example/ui/player/tv/TvSubtitleDrawer.kt").readText()
        assertTrue(
            "Expected TvSubtitleDrawer.kt to use formatOnlineSubtitleLabel",
            tvSubSrc.contains("formatOnlineSubtitleLabel(")
        )
        assertTrue(
            "Expected TvSubtitleDrawer.kt to render inside TvRightSideDrawer",
            tvSubSrc.contains("TvRightSideDrawer(")
        )

        val tvEpSrc = resolveProjectFile("src/main/java/com/example/ui/player/tv/TvEpisodeDrawer.kt").readText()
        assertTrue(
            "Expected TvEpisodeDrawer.kt to use cleanEpisodeDisplayTitle",
            tvEpSrc.contains("cleanEpisodeDisplayTitle(")
        )
        assertTrue(
            "Expected TvEpisodeDrawer.kt to be a 560.dp D-pad drawer",
            tvEpSrc.contains("560.dp")
        )

        val tvPlayerSrc = resolveProjectFile("src/main/java/com/example/ui/player/tv/TvPlayerScreen.kt").readText()
        assertFalse(
            "Expected 'Subtitles Studio' removed from TvPlayerScreen.kt",
            tvPlayerSrc.contains("Subtitles Studio")
        )
        assertFalse(
            "Expected 'Sleep & Match Timers' absent from TvPlayerScreen.kt",
            tvPlayerSrc.contains("Sleep & Match Timers")
        )
        assertTrue(
            "Expected TvPlayerScreen.kt to wire TvSubtitleDrawer",
            tvPlayerSrc.contains("TvSubtitleDrawer(")
        )
        assertTrue(
            "Expected TvPlayerScreen.kt to wire TvEpisodeDrawer",
            tvPlayerSrc.contains("TvEpisodeDrawer(")
        )
        assertTrue(
            "Expected TvPlayerScreen.kt to use cleanChannelDisplayName",
            tvPlayerSrc.contains("cleanChannelDisplayName(")
        )
    }

    @Test
    fun `TvDualRailBrowser uses cleanChannelDisplayName and formatChannelCountLabel`() {
        val dualRailSrc = resolveProjectFile("src/main/java/com/example/ui/player/tv/TvDualRailBrowser.kt").readText()
        assertTrue(
            "Expected TvDualRailBrowser.kt to use cleanChannelDisplayName",
            dualRailSrc.contains("cleanChannelDisplayName(")
        )
        assertTrue(
            "Expected TvDualRailBrowser.kt to use formatChannelCountLabel",
            dualRailSrc.contains("formatChannelCountLabel(")
        )
    }
}
