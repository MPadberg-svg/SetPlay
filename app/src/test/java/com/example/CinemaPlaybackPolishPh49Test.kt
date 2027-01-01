package com.example

import com.example.player.core.PlayerTrackManager
import com.example.player.core.SubtitleAppearancePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CinemaPlaybackPolishPh49Test {

    private fun resolveRepoFile(relativePath: String): File {
        val candidates = listOf(File(relativePath), File("..", relativePath))
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate $relativePath from ${File(".").absolutePath}")
    }

    @Test
    fun subtitleAppearancePreset_resolvesAllPresetsAndHasDistinctColors() {
        assertEquals(SubtitleAppearancePreset.CLASSIC, SubtitleAppearancePreset.fromId("classic"))
        assertEquals(SubtitleAppearancePreset.CINEMA_YELLOW, SubtitleAppearancePreset.fromId("cinema_yellow"))
        assertEquals(SubtitleAppearancePreset.CINEMA_YELLOW, SubtitleAppearancePreset.fromId(" CINEMA_YELLOW "))
        assertEquals(SubtitleAppearancePreset.HIGH_CONTRAST, SubtitleAppearancePreset.fromId("high_contrast"))
        assertEquals(SubtitleAppearancePreset.CLASSIC, SubtitleAppearancePreset.fromId(null))
        assertEquals(SubtitleAppearancePreset.CLASSIC, SubtitleAppearancePreset.fromId(""))
        assertEquals(SubtitleAppearancePreset.CLASSIC, SubtitleAppearancePreset.fromId("unknown_preset"))

        assertNotEquals(
            SubtitleAppearancePreset.CLASSIC.textColorArgb,
            SubtitleAppearancePreset.CINEMA_YELLOW.textColorArgb
        )
        assertNotEquals(
            SubtitleAppearancePreset.CLASSIC.backgroundColorArgb,
            SubtitleAppearancePreset.HIGH_CONTRAST.backgroundColorArgb
        )
        assertEquals(0xFFFFE066.toInt(), SubtitleAppearancePreset.CINEMA_YELLOW.textColorArgb)
        assertEquals(0xCC000000.toInt(), SubtitleAppearancePreset.HIGH_CONTRAST.backgroundColorArgb)
    }

    @Test
    fun audioSyncOffset_clampsSnapsAndFormatsCleanly() {
        assertEquals(-500, PlayerTrackManager.clampAudioSyncOffsetMs(-900))
        assertEquals(-500, PlayerTrackManager.clampAudioSyncOffsetMs(-500))
        assertEquals(500, PlayerTrackManager.clampAudioSyncOffsetMs(850))
        assertEquals(500, PlayerTrackManager.clampAudioSyncOffsetMs(500))
        assertEquals(0, PlayerTrackManager.clampAudioSyncOffsetMs(0))
        assertEquals(150, PlayerTrackManager.clampAudioSyncOffsetMs(140))
        assertEquals(150, PlayerTrackManager.clampAudioSyncOffsetMs(160))
        assertEquals(-100, PlayerTrackManager.clampAudioSyncOffsetMs(-120))

        assertEquals("0 ms", PlayerTrackManager.formatAudioSyncOffsetLabel(0))
        assertEquals("+150 ms", PlayerTrackManager.formatAudioSyncOffsetLabel(150))
        assertEquals("-100 ms", PlayerTrackManager.formatAudioSyncOffsetLabel(-100))
    }

    @Test
    fun playbackEngineAndUiPanels_exposeCinemaPolishContracts() {
        val engineSrc = resolveRepoFile(
            "app/src/main/java/com/example/player/core/PlaybackEngine.kt"
        ).readText()
        assertTrue(engineSrc.contains("class AudioSyncDelayProcessor"))
        assertTrue(engineSrc.contains("setAudioProcessors(arrayOf(audioSyncDelayProcessor))"))
        assertTrue(engineSrc.contains("VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS"))
        assertTrue(engineSrc.contains("fun setAudioSyncOffsetMs("))
        assertTrue(engineSrc.contains("fun setTvAutoFrameRateEnabled("))

        val panelHostSrc = resolveRepoFile(
            "app/src/main/java/com/example/ui/player/phone/PhonePanelHost.kt"
        ).readText()
        assertTrue(
            "PhonePanelHost must preserve translucent glass background required by PhonePlayerPanelsPh22Test",
            panelHostSrc.contains(".background(Color(0xB80E121A))")
        )
        assertTrue(panelHostSrc.contains("phone_audio_sync_controls"))

        val playerScreenSrc = resolveRepoFile(
            "app/src/main/java/com/example/ui/player/PlayerScreen.kt"
        ).readText()
        assertTrue(playerScreenSrc.contains("CaptionStyleCompat"))
        assertTrue(playerScreenSrc.contains("tv_audio_sync_controls"))
        assertTrue(playerScreenSrc.contains("tv_afr_toggle"))

        val phoneSubSrc = resolveRepoFile(
            "app/src/main/java/com/example/ui/player/phone/PhoneSubtitlePanel.kt"
        ).readText()
        assertTrue(phoneSubSrc.contains("subtitle_preset_row"))

        val tvSubSrc = resolveRepoFile(
            "app/src/main/java/com/example/ui/player/tv/TvSubtitleDrawer.kt"
        ).readText()
        assertTrue(tvSubSrc.contains("subtitle_preset_row"))

        val tvPlayerSrc = resolveRepoFile(
            "app/src/main/java/com/example/ui/player/tv/TvPlayerScreen.kt"
        ).readText()
        assertTrue(tvPlayerSrc.contains("toCaptionStyleCompat()"))
        assertTrue(tvPlayerSrc.contains("TvCinemaPlaybackSettingsSection"))
        assertTrue(tvPlayerSrc.contains("selectSubtitleAppearancePreset"))
    }
}
