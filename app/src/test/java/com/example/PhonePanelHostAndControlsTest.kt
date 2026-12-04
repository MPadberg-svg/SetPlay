package com.example

import com.example.ui.player.phone.PhoneBackAction
import com.example.ui.player.phone.PhoneBottomChip
import com.example.ui.player.phone.PhonePanel
import com.example.ui.player.phone.resolvePhoneBackAction
import com.example.ui.player.phone.resolvePhoneBottomChips
import com.example.ui.player.phone.resolvePhoneLandscapePanelWidthDp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PhonePanelHostAndControlsTest {

    private fun readSource(relPath: String): String {
        val candidates = listOf(
            File(relPath),
            File("app/$relPath"),
            File("../$relPath")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Source file not found for $relPath (cwd=${File(".").absolutePath})")
        return file.readText()
    }

    @Test
    fun `resolvePhoneBackAction enforces panel then controls then exit priority`() {
        assertEquals(
            PhoneBackAction.CLOSE_PANEL,
            resolvePhoneBackAction(activePanel = PhonePanel.SETTINGS, isControlsVisible = true)
        )
        assertEquals(
            PhoneBackAction.CLOSE_PANEL,
            resolvePhoneBackAction(activePanel = PhonePanel.CHANNELS, isControlsVisible = false)
        )
        assertEquals(
            PhoneBackAction.HIDE_CONTROLS,
            resolvePhoneBackAction(activePanel = PhonePanel.NONE, isControlsVisible = true)
        )
        assertEquals(
            PhoneBackAction.EXIT_PLAYER,
            resolvePhoneBackAction(activePanel = PhonePanel.NONE, isControlsVisible = false)
        )
    }

    @Test
    fun `resolvePhoneLandscapePanelWidthDp clamps between 360 and 400 across phone and tablet widths`() {
        assertEquals(360, resolvePhoneLandscapePanelWidthDp(640))
        assertEquals(360, resolvePhoneLandscapePanelWidthDp(840))
        assertEquals(386, resolvePhoneLandscapePanelWidthDp(920))
        assertEquals(400, resolvePhoneLandscapePanelWidthDp(1200))

        listOf(480, 640, 720, 840, 900, 920, 1024, 1200, 1600).forEach { widthDp ->
            val resolved = resolvePhoneLandscapePanelWidthDp(widthDp)
            assertTrue(
                "Expected width in 360..400 for screenWidthDp=$widthDp but got $resolved",
                resolved in 360..400
            )
        }
    }

    @Test
    fun `resolvePhoneBottomChips enforces max 4 primary chips across Live Movie and Series states`() {
        // Live with feeds, catchup, and multi-audio -> 4 chips
        val liveFull = resolvePhoneBottomChips(
            isLive = true,
            isSeries = false,
            hasEpisodes = false,
            audioTrackCount = 2,
            alternateFeedCount = 3,
            hasCatchupArchive = true
        )
        assertEquals(
            listOf(
                PhoneBottomChip.QUALITY,
                PhoneBottomChip.CATCHUP,
                PhoneBottomChip.AUDIO,
                PhoneBottomChip.LOCK
            ),
            liveFull
        )
        assertTrue(liveFull.size <= 4)

        // Live with single feed, no archive, single audio -> 1 chip (LOCK)
        val liveMinimal = resolvePhoneBottomChips(
            isLive = true,
            isSeries = false,
            hasEpisodes = false,
            audioTrackCount = 1,
            alternateFeedCount = 1,
            hasCatchupArchive = false
        )
        assertEquals(listOf(PhoneBottomChip.LOCK), liveMinimal)
        assertTrue(liveMinimal.size <= 4)

        // Series with episodes and multi-audio -> 4 chips
        val seriesFull = resolvePhoneBottomChips(
            isLive = false,
            isSeries = true,
            hasEpisodes = true,
            audioTrackCount = 3,
            alternateFeedCount = 0,
            hasCatchupArchive = false
        )
        assertEquals(
            listOf(
                PhoneBottomChip.EPISODES,
                PhoneBottomChip.SUBTITLES,
                PhoneBottomChip.AUDIO,
                PhoneBottomChip.LOCK
            ),
            seriesFull
        )
        assertTrue(seriesFull.size <= 4)

        // Series without episodes and single audio -> 2 chips
        val seriesMinimal = resolvePhoneBottomChips(
            isLive = false,
            isSeries = true,
            hasEpisodes = false,
            audioTrackCount = 1,
            alternateFeedCount = 0,
            hasCatchupArchive = false
        )
        assertEquals(
            listOf(PhoneBottomChip.SUBTITLES, PhoneBottomChip.LOCK),
            seriesMinimal
        )
        assertTrue(seriesMinimal.size <= 4)

        // Movie with multi-audio -> 4 chips
        val movieFull = resolvePhoneBottomChips(
            isLive = false,
            isSeries = false,
            hasEpisodes = false,
            audioTrackCount = 2,
            alternateFeedCount = 0,
            hasCatchupArchive = false
        )
        assertEquals(
            listOf(
                PhoneBottomChip.SUBTITLES,
                PhoneBottomChip.AUDIO,
                PhoneBottomChip.SPEED,
                PhoneBottomChip.LOCK
            ),
            movieFull
        )
        assertTrue(movieFull.size <= 4)

        // Movie with single audio -> 3 chips
        val movieSingleAudio = resolvePhoneBottomChips(
            isLive = false,
            isSeries = false,
            hasEpisodes = false,
            audioTrackCount = 1,
            alternateFeedCount = 0,
            hasCatchupArchive = false
        )
        assertEquals(
            listOf(
                PhoneBottomChip.SUBTITLES,
                PhoneBottomChip.SPEED,
                PhoneBottomChip.LOCK
            ),
            movieSingleAudio
        )
        assertTrue(movieSingleAudio.size <= 4)
    }

    @Test
    fun `PlayerScreen replaces 8 legacy boolean sheet flags with single PhonePanel state`() {
        val playerScreenSrc = readSource("src/main/java/com/example/ui/player/PlayerScreen.kt")
        val legacyBooleanFlags = listOf(
            "showAudioSheet",
            "showSubtitleSheet",
            "showSpeedSheet",
            "showCatchupSheet",
            "showSleepTimerSheet",
            "showFeedSwitcherSheet",
            "showLiveChannelZapperDrawer",
            "showSeriesEpisodesSheet"
        )
        legacyBooleanFlags.forEach { flag ->
            assertFalse(
                "Expected legacy boolean sheet flag '$flag' to be removed from PlayerScreen.kt",
                playerScreenSrc.contains(flag)
            )
        }
        assertTrue(
            "Expected PlayerScreen.kt to use rememberSaveable PhonePanel.NONE",
            playerScreenSrc.contains("PhonePanel.NONE")
        )
        assertTrue(
            "Expected PlayerScreen.kt to mount PhonePanelHost",
            playerScreenSrc.contains("PhonePanelHost(")
        )
        assertTrue(
            "Expected PlayerScreen.kt to use PhonePlayerBottomActionBar",
            playerScreenSrc.contains("PhonePlayerBottomActionBar(")
        )
    }
}
