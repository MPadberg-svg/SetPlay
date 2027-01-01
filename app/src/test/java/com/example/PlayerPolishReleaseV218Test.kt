package com.example

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pure JVM release verification for PH-22 Stage 3 (updated for AND v2.19.0 / versionCode 45):
 * - Confirms `gradle.properties` declares `SETPLAY_VERSION_CODE >= 49` and a valid semver `SETPLAY_VERSION_NAME`.
 * - Confirms `TvPlayerScreen.kt` aligns all 5 TV player drawers to the translucent hairline
 *   rhythm (`0.05f` / `0.10f` / `0.14f`) while preserving PH-20 focus restoration, `tvFocusRegion`,
 *   `executeThreeStepTvBack`, and feed switcher / Other Regions tags.
 */
class PlayerPolishReleaseV218Test {

    private fun readProjectFile(relativeFromApp: String, relativeFromRoot: String): String {
        val candidates = listOf(File(relativeFromApp), File(relativeFromRoot))
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Unable to locate $relativeFromRoot from ${File(".").absolutePath}")
        return file.readText()
    }

    @Test
    fun gradleProperties_declaresAndV2190ReleaseCut() {
        val gradleProps = readProjectFile("../gradle.properties", "gradle.properties")
        val versionCode = Regex("""SETPLAY_VERSION_CODE=(\d+)""").find(gradleProps)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("Expected SETPLAY_VERSION_CODE >= 49", versionCode >= 49)
        assertTrue("Expected semver SETPLAY_VERSION_NAME", Regex("""SETPLAY_VERSION_NAME=\d+\.\d+\.\d+""").containsMatchIn(gradleProps))
    }

    @Test
    fun tvPlayerScreen_appliesTranslucentDrawerRhythmAndPreservesFocusContracts() {
        val tvSrc = readProjectFile(
            "src/main/java/com/example/ui/player/tv/TvPlayerScreen.kt",
            "app/src/main/java/com/example/ui/player/tv/TvPlayerScreen.kt"
        )
        assertTrue(
            "Expected refined translucent resting fill (0.05f) and hairline border (0.10f) in TvPlayerScreen.kt",
            tvSrc.contains("Color.White.copy(alpha = 0.05f)") &&
                tvSrc.contains("Color.White.copy(alpha = 0.10f)") &&
                tvSrc.contains("AmberGold.copy(alpha = 0.14f)")
        )
        assertFalse(
            "Expected redundant Sources drawer boilerplate subtitle removed from TvPlayerScreen.kt",
            tvSrc.contains("Switch bouquet, quality, or backup source without exiting")
        )
        listOf(
            "restoreFocusRequester",
            "tvFocusRegion",
            "executeThreeStepTvBack",
            "player_feed_switcher_sheet",
            "player_other_regions_toggle"
        ).forEach { token ->
            assertTrue("Expected '$token' preserved in TvPlayerScreen.kt", tvSrc.contains(token))
        }
    }
}
