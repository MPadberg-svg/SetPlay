package com.example

import android.content.pm.ActivityInfo
import com.example.ui.player.PlayerUiState
import com.example.ui.player.phone.resolveDistinctEpisodeDisplayTitle
import com.example.ui.player.resolvePlayerRequestedOrientation
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM & static verification for PH-24 (T-083):
 * 1. Phone media player sensor-based Auto-Rotation enabled by default with lock toggle.
 * 2. PhoneEpisodePanel deduplication of repeated series-name titles + PH-22 frameless hairline rows.
 */
class PlayerAutoRotateAndEpisodesPh24Test {

    private fun readMainFile(relativePath: String): String {
        val candidates = listOf(
            File("src/main/java/com/example/$relativePath"),
            File("app/src/main/java/com/example/$relativePath")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Unable to locate $relativePath from ${File(".").absolutePath}")
        return file.readText()
    }

    @Test
    fun resolvePlayerRequestedOrientation_mapsAutoRotateAndLockedStates() {
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR,
            resolvePlayerRequestedOrientation(isAutoRotateEnabled = true)
        )
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_LOCKED,
            resolvePlayerRequestedOrientation(isAutoRotateEnabled = false)
        )
        assertTrue(
            "PlayerUiState must default isAutoRotateEnabled to true",
            PlayerUiState().isAutoRotateEnabled
        )
    }

    @Test
    fun resolveDistinctEpisodeDisplayTitle_collapsesRepeatedSeriesTitlesAndPreservesRealTitles() {
        val repeatedTitles = listOf("Narcos", "Narcos", "Narcos")
        assertEquals("Episode 1", resolveDistinctEpisodeDisplayTitle("Narcos", repeatedTitles, 1))
        assertEquals("Episode 2", resolveDistinctEpisodeDisplayTitle("Narcos", repeatedTitles, 2))
        assertEquals("Episode 3", resolveDistinctEpisodeDisplayTitle("Narcos", repeatedTitles, 3))

        val caseWhitespaceRepeated = listOf("Narcos", " narcos ", "NARCOS")
        assertEquals("Episode 2", resolveDistinctEpisodeDisplayTitle(" narcos ", caseWhitespaceRepeated, 2))

        val blankTitleList = listOf("", "Pilot")
        assertEquals("Episode 1", resolveDistinctEpisodeDisplayTitle("   ", blankTitleList, 1))

        val distinctTitles = listOf("Descenso", "The Sword of Simón Bolívar")
        assertEquals(
            "Descenso",
            resolveDistinctEpisodeDisplayTitle("Descenso", distinctTitles, 1)
        )
        assertEquals(
            "The Sword of Simón Bolívar",
            resolveDistinctEpisodeDisplayTitle("The Sword of Simón Bolívar", distinctTitles, 2)
        )
    }

    @Test
    fun playerScreenAndPhonePanels_wireAutoRotateAndFramelessHairlineEpisodeRows() {
        val playerScreenSrc = readMainFile("ui/player/PlayerScreen.kt")
        val panelHostSrc = readMainFile("ui/player/phone/PhonePanelHost.kt")
        val episodePanelSrc = readMainFile("ui/player/phone/PhoneEpisodePanel.kt")

        assertTrue(
            "PlayerScreen.kt must apply player orientation policy on Phone entry",
            playerScreenSrc.contains("applyPlayerOrientationPolicy(activity)")
        )
        assertTrue(
            "PlayerScreen.kt must pass isAutoRotateEnabled into PhoneSettingsPanel",
            playerScreenSrc.contains("isAutoRotateEnabled = uiState.isAutoRotateEnabled")
        )

        assertTrue(
            "PhonePanelHost.kt must preserve player_rotate_button with Auto-Rotate and Rotation Locked labels",
            panelHostSrc.contains("player_rotate_button") &&
                panelHostSrc.contains("\"Auto-Rotate\"") &&
                panelHostSrc.contains("\"Rotation Locked\"")
        )

        assertTrue(
            "PhoneEpisodePanel.kt must use HorizontalDivider and frameless transparent resting rows",
            episodePanelSrc.contains("HorizontalDivider(") &&
                episodePanelSrc.contains("Color.Transparent") &&
                episodePanelSrc.contains("phone_series_episodes_sheet") &&
                episodePanelSrc.contains("phone_episode_item_\${ep.streamId}")
        )
        assertFalse(
            "PhoneEpisodePanel.kt must remove full-bordered episode row boxes (.border)",
            episodePanelSrc.contains(".border(")
        )
    }
}
