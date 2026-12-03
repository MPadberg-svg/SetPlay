package com.example

import android.view.KeyEvent
import com.example.ui.player.PlayerViewModel
import com.example.ui.player.tv.TvKeyMap
import com.example.ui.player.tv.TvNumericChannelAccumulator
import com.example.ui.player.tv.TvPlayerBackResult
import com.example.ui.player.tv.TvRemoteCommand
import com.example.ui.player.tv.TvSeekStepAccelerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvPlayerKeyMapAndBackTest {

    @Test
    fun dedicatedMediaAndIptvKeysMapToExpectedCommands() {
        assertEquals(
            TvRemoteCommand.Play,
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_MEDIA_PLAY, isLive = true, isControlsVisible = false, hasOpenOverlay = false)
        )
        assertEquals(
            TvRemoteCommand.Pause,
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_MEDIA_PAUSE, isLive = false, isControlsVisible = true, hasOpenOverlay = false)
        )
        assertEquals(
            TvRemoteCommand.TogglePlayPause,
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, isLive = false, isControlsVisible = false, hasOpenOverlay = false)
        )
        assertEquals(
            TvRemoteCommand.RecallLastChannel,
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_LAST_CHANNEL, isLive = true, isControlsVisible = false, hasOpenOverlay = false)
        )
        assertEquals(
            TvRemoteCommand.ToggleCaptions,
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_CAPTIONS, isLive = false, isControlsVisible = false, hasOpenOverlay = false)
        )
        assertEquals(
            TvRemoteCommand.OpenDualRailBrowser,
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_GUIDE, isLive = true, isControlsVisible = false, hasOpenOverlay = false)
        )
        assertEquals(
            TvRemoteCommand.ToggleInfoOrSettingsDrawer,
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_MENU, isLive = true, isControlsVisible = false, hasOpenOverlay = false)
        )
        assertEquals(
            TvRemoteCommand.ToggleInfoOrSettingsDrawer,
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_INFO, isLive = true, isControlsVisible = false, hasOpenOverlay = false)
        )
        assertEquals(
            TvRemoteCommand.NextMedia,
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_MEDIA_NEXT, isLive = false, isControlsVisible = false, hasOpenOverlay = false)
        )
        assertEquals(
            TvRemoteCommand.PreviousMedia,
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_MEDIA_PREVIOUS, isLive = false, isControlsVisible = false, hasOpenOverlay = false)
        )
    }

    @Test
    fun numericDigitsAccumulateChannelNumberWithinSettleWindowAndCommitOnCenter() {
        assertEquals(
            TvRemoteCommand.NumericDigit(1),
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_1, isLive = true, isControlsVisible = false, hasOpenOverlay = false)
        )
        assertEquals(
            TvRemoteCommand.NumericDigit(0),
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_0, isLive = true, isControlsVisible = false, hasOpenOverlay = false)
        )
        assertEquals(
            TvRemoteCommand.NumericDigit(5),
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_5, isLive = true, isControlsVisible = false, hasOpenOverlay = false)
        )
        assertEquals(
            TvRemoteCommand.CommitNumericJump,
            TvKeyMap.mapKeyEvent(
                keyCode = KeyEvent.KEYCODE_DPAD_CENTER,
                isLive = true,
                isControlsVisible = false,
                hasOpenOverlay = false,
                hasPendingNumericBuffer = true
            )
        )

        val accumulator = TvNumericChannelAccumulator(settleWindowMs = 1_500L)
        assertEquals("1", accumulator.appendDigit(1, nowMs = 1_000L))
        assertEquals("10", accumulator.appendDigit(0, nowMs = 1_400L))
        assertEquals("105", accumulator.appendDigit(5, nowMs = 1_900L))
        assertEquals(105, accumulator.parseChannelNumber())
        assertEquals(105, accumulator.commitAndClear())
        assertNull(accumulator.parseChannelNumber())

        // Digits arriving after 1.5s settle window start a fresh channel buffer
        accumulator.appendDigit(4, nowMs = 5_000L)
        assertEquals("7", accumulator.appendDigit(7, nowMs = 6_600L))
        assertEquals(7, accumulator.parseChannelNumber())
    }

    @Test
    fun rewindAndFastForwardAccelerateFrom10sTo30sTo60s() {
        assertEquals(10L, TvSeekStepAccelerator.computeSeekStepSeconds(0))
        assertEquals(10L, TvSeekStepAccelerator.computeSeekStepSeconds(2))
        assertEquals(30L, TvSeekStepAccelerator.computeSeekStepSeconds(3))
        assertEquals(30L, TvSeekStepAccelerator.computeSeekStepSeconds(6))
        assertEquals(60L, TvSeekStepAccelerator.computeSeekStepSeconds(7))
        assertEquals(60L, TvSeekStepAccelerator.computeSeekStepSeconds(12))

        assertEquals(
            TvRemoteCommand.SeekRelative(+10L),
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, repeatCount = 0, isLive = false, isControlsVisible = false, hasOpenOverlay = false)
        )
        assertEquals(
            TvRemoteCommand.SeekRelative(+30L),
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, repeatCount = 4, isLive = false, isControlsVisible = false, hasOpenOverlay = false)
        )
        assertEquals(
            TvRemoteCommand.SeekRelative(-60L),
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_MEDIA_REWIND, repeatCount = 8, isLive = false, isControlsVisible = false, hasOpenOverlay = false)
        )
    }

    @Test
    fun hiddenControlsDpadShortcutsDifferForLiveAndVod() {
        // Live hidden controls: Left -> Dual-Rail Browser, Right -> Info, Up/Down -> Zap
        assertEquals(
            TvRemoteCommand.OpenDualRailBrowser,
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_DPAD_LEFT, isLive = true, isControlsVisible = false, hasOpenOverlay = false)
        )
        assertEquals(
            TvRemoteCommand.ToggleInfoOrSettingsDrawer,
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_DPAD_RIGHT, isLive = true, isControlsVisible = false, hasOpenOverlay = false)
        )
        assertEquals(
            TvRemoteCommand.ZapChannel(+1),
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_DPAD_UP, isLive = true, isControlsVisible = false, hasOpenOverlay = false)
        )
        assertEquals(
            TvRemoteCommand.ZapChannel(-1),
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_DPAD_DOWN, isLive = true, isControlsVisible = false, hasOpenOverlay = false)
        )

        // VOD hidden controls: Left/Right -> Seek +/-10s, Down -> Show Controls focused on Timeline
        assertEquals(
            TvRemoteCommand.SeekRelative(-10L),
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_DPAD_LEFT, isLive = false, isControlsVisible = false, hasOpenOverlay = false)
        )
        assertEquals(
            TvRemoteCommand.SeekRelative(+10L),
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_DPAD_RIGHT, isLive = false, isControlsVisible = false, hasOpenOverlay = false)
        )
        assertEquals(
            TvRemoteCommand.ShowControlsFocusedOnTimeline,
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_DPAD_DOWN, isLive = false, isControlsVisible = false, hasOpenOverlay = false)
        )
    }

    @Test
    fun threeStepTvBackTransitionsOverlayThenControlsThenStopAndClose() {
        // Step 1: Overlay open -> close overlay (video continues)
        assertEquals(
            TvPlayerBackResult.CLOSE_OVERLAY,
            TvKeyMap.resolveTvPlayerBack(hasOpenOverlay = true, isControlsVisible = true)
        )
        assertEquals(
            TvRemoteCommand.BackAction(TvPlayerBackResult.CLOSE_OVERLAY),
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_BACK, isLive = true, isControlsVisible = false, hasOpenOverlay = true)
        )

        // Step 2: Controls visible, no overlay -> hide controls
        assertEquals(
            TvPlayerBackResult.HIDE_CONTROLS,
            TvKeyMap.resolveTvPlayerBack(hasOpenOverlay = false, isControlsVisible = true)
        )
        assertEquals(
            TvRemoteCommand.BackAction(TvPlayerBackResult.HIDE_CONTROLS),
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_BACK, isLive = true, isControlsVisible = true, hasOpenOverlay = false)
        )

        // Step 3: Controls hidden, no overlay -> stopAndClosePlayer (zero background TV audio)
        assertEquals(
            TvPlayerBackResult.STOP_AND_CLOSE_PLAYER,
            TvKeyMap.resolveTvPlayerBack(hasOpenOverlay = false, isControlsVisible = false)
        )
        assertEquals(
            TvRemoteCommand.BackAction(TvPlayerBackResult.STOP_AND_CLOSE_PLAYER),
            TvKeyMap.mapKeyEvent(KeyEvent.KEYCODE_BACK, isLive = true, isControlsVisible = false, hasOpenOverlay = false)
        )

        assertTrue(TvKeyMap.shouldResetControlsAutoHide(isControlsVisible = true))
        assertFalse(TvKeyMap.shouldResetControlsAutoHide(isControlsVisible = false))
    }

    @Test
    fun sportsChannelDetectionGatesHalftimeAndGoalAlerts() {
        assertTrue(PlayerViewModel.isSportsLiveChannel("beIN Sports 1 4K"))
        assertTrue(PlayerViewModel.isSportsLiveChannel("Sky Sports Premier League HD"))
        assertTrue(PlayerViewModel.isSportsLiveChannel("Channel 7", categoryName = "VIP Sports"))
        assertFalse(PlayerViewModel.isSportsLiveChannel("BBC World News HD", categoryName = "News"))
        assertFalse(PlayerViewModel.isSportsLiveChannel("Cartoon Network", categoryName = "Kids"))
    }
}
