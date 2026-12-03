package com.example.ui.player.tv

import android.view.KeyEvent

/**
 * 3-Step Android TV Player Back choreography (ADR-006 extended):
 * 1) Close any open overlay (Dual-Rail Browser, Episode Strip, Settings/Info Drawer) while video plays.
 * 2) Hide visible player controls.
 * 3) Stop and close the player immediately (stops PlaybackService; zero background TV audio).
 */
enum class TvPlayerBackResult {
    CLOSE_OVERLAY,
    HIDE_CONTROLS,
    STOP_AND_CLOSE_PLAYER
}

/**
 * Pure-JVM decision model for all Android TV & IPTV remote control keys.
 */
sealed interface TvRemoteCommand {
    data object Play : TvRemoteCommand
    data object Pause : TvRemoteCommand
    data object TogglePlayPause : TvRemoteCommand
    data object ShowControls : TvRemoteCommand
    data object ShowControlsOrTogglePlay : TvRemoteCommand
    data object ShowControlsFocusedOnTimeline : TvRemoteCommand
    data object RecallLastChannel : TvRemoteCommand
    data object ToggleCaptions : TvRemoteCommand
    data object OpenDualRailBrowser : TvRemoteCommand
    data object ToggleInfoOrSettingsDrawer : TvRemoteCommand
    data object NextMedia : TvRemoteCommand
    data object PreviousMedia : TvRemoteCommand
    data class ZapChannel(val offset: Int) : TvRemoteCommand
    data class SeekRelative(val deltaSeconds: Long) : TvRemoteCommand
    data class NumericDigit(val digit: Int) : TvRemoteCommand
    data object CommitNumericJump : TvRemoteCommand
    data class BackAction(val result: TvPlayerBackResult) : TvRemoteCommand
    data object Unhandled : TvRemoteCommand
}

/**
 * Accumulates numeric channel digits (`KEYCODE_0..KEYCODE_9`) within a 1.5s settle window.
 */
class TvNumericChannelAccumulator(
    private val settleWindowMs: Long = DEFAULT_SETTLE_WINDOW_MS,
    private val maxDigits: Int = 4
) {
    private var buffer: String = ""
    private var lastInputAtMs: Long = -1L

    fun currentBuffer(): String = buffer

    fun appendDigit(digit: Int, nowMs: Long): String {
        if (digit !in 0..9) return buffer
        if (lastInputAtMs >= 0L && (nowMs - lastInputAtMs) > settleWindowMs) {
            buffer = ""
        }
        buffer = (buffer + digit.toString()).takeLast(maxDigits)
        lastInputAtMs = nowMs
        return buffer
    }

    fun parseChannelNumber(): Int? = buffer.toIntOrNull()?.takeIf { it > 0 }

    fun commitAndClear(): Int? {
        val parsed = parseChannelNumber()
        clear()
        return parsed
    }

    fun clear() {
        buffer = ""
        lastInputAtMs = -1L
    }

    companion object {
        const val DEFAULT_SETTLE_WINDOW_MS = 1_500L
    }
}

/**
 * Hold-to-accelerate RW/FF step calculator (`10s -> 30s -> 60s`) on repeated key events.
 */
object TvSeekStepAccelerator {
    const val STEP_BASE_SECONDS = 10L
    const val STEP_MEDIUM_SECONDS = 30L
    const val STEP_FAST_SECONDS = 60L

    fun computeSeekStepSeconds(repeatCount: Int): Long {
        val safeRepeat = repeatCount.coerceAtLeast(0)
        return when {
            safeRepeat >= 7 -> STEP_FAST_SECONDS
            safeRepeat >= 3 -> STEP_MEDIUM_SECONDS
            else -> STEP_BASE_SECONDS
        }
    }
}

object TvKeyMap {

    const val CONTROLS_AUTO_HIDE_TIMEOUT_MS = 4_500L

    fun resolveTvPlayerBack(
        hasOpenOverlay: Boolean,
        isControlsVisible: Boolean
    ): TvPlayerBackResult = when {
        hasOpenOverlay -> TvPlayerBackResult.CLOSE_OVERLAY
        isControlsVisible -> TvPlayerBackResult.HIDE_CONTROLS
        else -> TvPlayerBackResult.STOP_AND_CLOSE_PLAYER
    }

    fun shouldResetControlsAutoHide(isControlsVisible: Boolean): Boolean = isControlsVisible

    fun digitFromKeyCode(keyCode: Int): Int? = when (keyCode) {
        KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> 0
        KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_NUMPAD_1 -> 1
        KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_NUMPAD_2 -> 2
        KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_NUMPAD_3 -> 3
        KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_NUMPAD_4 -> 4
        KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_NUMPAD_5 -> 5
        KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_NUMPAD_6 -> 6
        KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_NUMPAD_7 -> 7
        KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_NUMPAD_8 -> 8
        KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_NUMPAD_9 -> 9
        else -> null
    }

    fun mapKeyEvent(
        keyCode: Int,
        repeatCount: Int = 0,
        isLive: Boolean,
        isControlsVisible: Boolean,
        hasOpenOverlay: Boolean,
        hasPendingNumericBuffer: Boolean = false
    ): TvRemoteCommand {
        // 1. Back / Escape always obeys the 3-Step TV Player Back contract
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            return TvRemoteCommand.BackAction(
                resolveTvPlayerBack(
                    hasOpenOverlay = hasOpenOverlay,
                    isControlsVisible = isControlsVisible
                )
            )
        }

        // 2. Dedicated transport & IPTV remote keys work regardless of controls visibility
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY -> return TvRemoteCommand.Play
            KeyEvent.KEYCODE_MEDIA_PAUSE -> return TvRemoteCommand.Pause
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> return TvRemoteCommand.TogglePlayPause
            KeyEvent.KEYCODE_LAST_CHANNEL -> return TvRemoteCommand.RecallLastChannel
            KeyEvent.KEYCODE_CAPTIONS -> return TvRemoteCommand.ToggleCaptions
            KeyEvent.KEYCODE_GUIDE -> return TvRemoteCommand.OpenDualRailBrowser
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_INFO -> {
                return TvRemoteCommand.ToggleInfoOrSettingsDrawer
            }
            KeyEvent.KEYCODE_MEDIA_NEXT -> return TvRemoteCommand.NextMedia
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> return TvRemoteCommand.PreviousMedia
            KeyEvent.KEYCODE_CHANNEL_UP -> return TvRemoteCommand.ZapChannel(+1)
            KeyEvent.KEYCODE_CHANNEL_DOWN -> return TvRemoteCommand.ZapChannel(-1)
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                val step = TvSeekStepAccelerator.computeSeekStepSeconds(repeatCount)
                return TvRemoteCommand.SeekRelative(+step)
            }
            KeyEvent.KEYCODE_MEDIA_REWIND -> {
                val step = TvSeekStepAccelerator.computeSeekStepSeconds(repeatCount)
                return TvRemoteCommand.SeekRelative(-step)
            }
        }

        // 3. When a drawer/browser overlay is open, let overlay focus & keys handle navigation
        if (hasOpenOverlay) {
            return TvRemoteCommand.Unhandled
        }

        // 4. Numeric keys (0..9) on Live TV accumulate the 1.5s channel-jump buffer
        val digit = digitFromKeyCode(keyCode)
        if (digit != null && isLive) {
            return TvRemoteCommand.NumericDigit(digit)
        }

        // 5. Center / Enter confirms pending numeric buffer, or shows controls when hidden
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
            keyCode == KeyEvent.KEYCODE_ENTER ||
            keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
        ) {
            if (hasPendingNumericBuffer) {
                return TvRemoteCommand.CommitNumericJump
            }
            if (!isControlsVisible) {
                return TvRemoteCommand.ShowControlsOrTogglePlay
            }
            return TvRemoteCommand.Unhandled
        }

        // 6. D-pad shortcuts when player controls are hidden
        if (!isControlsVisible) {
            return if (isLive) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> TvRemoteCommand.OpenDualRailBrowser
                    KeyEvent.KEYCODE_DPAD_RIGHT -> TvRemoteCommand.ToggleInfoOrSettingsDrawer
                    KeyEvent.KEYCODE_DPAD_UP -> TvRemoteCommand.ZapChannel(+1)
                    KeyEvent.KEYCODE_DPAD_DOWN -> TvRemoteCommand.ZapChannel(-1)
                    else -> TvRemoteCommand.Unhandled
                }
            } else {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        val step = TvSeekStepAccelerator.computeSeekStepSeconds(repeatCount)
                        TvRemoteCommand.SeekRelative(-step)
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        val step = TvSeekStepAccelerator.computeSeekStepSeconds(repeatCount)
                        TvRemoteCommand.SeekRelative(+step)
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> TvRemoteCommand.ShowControlsFocusedOnTimeline
                    KeyEvent.KEYCODE_DPAD_UP -> TvRemoteCommand.ShowControls
                    else -> TvRemoteCommand.Unhandled
                }
            }
        }

        return TvRemoteCommand.Unhandled
    }
}
