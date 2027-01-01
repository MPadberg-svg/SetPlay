package com.example

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pure JVM verification for PH-21 Phase 2 (updated for AND v2.19.0 / versionCode 45):
 * - Confirms `gradle.properties` declares `SETPLAY_VERSION_CODE >= 49` and a valid semver `SETPLAY_VERSION_NAME`.
 * - Confirms both Phone (`PlayerScreen.kt`) and Android TV (`TvPlayerScreen.kt`) wire
 *   `otherRegionChannelSources`, collapsed-by-default `"Other Regions ("` toggles,
 *   `player_other_regions_toggle`, and preserve existing feed switcher tags.
 */
class PlayerRegionalSourcesUiV2171Test {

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
    fun phonePlayerScreen_wiresOtherRegionSourcesToggleAndPreservesFeedSwitcherTags() {
        val phoneSrc = readProjectFile(
            "src/main/java/com/example/ui/player/PlayerScreen.kt",
            "app/src/main/java/com/example/ui/player/PlayerScreen.kt"
        )
        assertTrue(
            "Expected PlayerScreen.kt to read uiState.otherRegionChannelSources",
            phoneSrc.contains("otherRegionChannelSources")
        )
        assertTrue(
            "Expected PlayerScreen.kt to render collapsed-by-default Other Regions toggle",
            phoneSrc.contains("Other Regions (") &&
                phoneSrc.contains("remember(uiState.currentStream?.id) { mutableStateOf(false) }")
        )
        assertTrue(
            "Expected PlayerScreen.kt to tag Other Regions toggle and preserve player_feed_switcher_sheet",
            phoneSrc.contains("player_other_regions_toggle") &&
                phoneSrc.contains("player_feed_switcher_sheet")
        )
    }

    @Test
    fun tvPlayerScreen_wiresFocusableOtherRegionSourcesToggleAndPreservesFeedDrawerTags() {
        val tvSrc = readProjectFile(
            "src/main/java/com/example/ui/player/tv/TvPlayerScreen.kt",
            "app/src/main/java/com/example/ui/player/tv/TvPlayerScreen.kt"
        )
        assertTrue(
            "Expected TvPlayerScreen.kt to read uiState.otherRegionChannelSources",
            tvSrc.contains("otherRegionChannelSources")
        )
        assertTrue(
            "Expected TvPlayerScreen.kt to render D-pad focusable collapsed-by-default Other Regions toggle",
            tvSrc.contains("Other Regions (") &&
                tvSrc.contains("remember(uiState.currentStream?.id) { mutableStateOf(false) }") &&
                tvSrc.contains(".tvFocusableAction(")
        )
        assertTrue(
            "Expected TvPlayerScreen.kt to tag Other Regions toggle and preserve feed switcher tags",
            tvSrc.contains("player_other_regions_toggle") &&
                tvSrc.contains("player_feed_switcher_button") &&
                tvSrc.contains("player_feed_switcher_sheet")
        )
    }
}
