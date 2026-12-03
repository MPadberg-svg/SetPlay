package com.example.ui.player.phone

import kotlin.math.abs
import kotlin.math.atan2

/**
 * Horizontal zone classification for mobile touch gestures (ADR-016):
 * - Landscape: Left 30% = [BRIGHTNESS], Middle 40% = [CENTER_SCRUB_OR_TAP], Right 30% = [VOLUME].
 * - Portrait: Left 40% = [BRIGHTNESS], Middle 20% = [CENTER_SCRUB_OR_TAP], Right 40% = [VOLUME]
 *   strictly inside the video box bounds; [DEAD_ZONE] if video box height < 180dp.
 * - Top/Bottom 48dp + system-gesture insets are classified as [DEAD_ZONE] so pulling down the
 *   notification shade or swiping the system home bar never alters brightness or volume.
 */
enum class PhoneGestureZone {
    BRIGHTNESS,
    CENTER_SCRUB_OR_TAP,
    VOLUME,
    DEAD_ZONE
}

enum class DragCommitDirection {
    NONE,
    VERTICAL,
    HORIZONTAL,
    REJECTED_DIAGONAL
}

/**
 * Pure, unit-testable gesture geometry & threshold rules for Phone player touch interaction.
 */
object GestureZones {

    const val EDGE_DEAD_ZONE_DP = 48f
    const val MIN_PORTRAIT_VIDEO_BOX_HEIGHT_DP = 180f
    const val VERTICAL_ACTIVATION_THRESHOLD_DP = 24f
    const val HORIZONTAL_SCRUB_ACTIVATION_THRESHOLD_DP = 32f
    const val MAX_VERTICAL_DEVIATION_DEGREES = 30.0
    const val SCRUB_DP_PER_SECOND = 8f
    const val DOUBLE_TAP_WINDOW_MS = 700L
    const val HUD_FADE_DELAY_MS = 800L
    const val TOUCH_LOCK_HOLD_DURATION_MS = 600L
    const val TOUCH_LOCK_PILL_VISIBLE_MS = 3_000L

    fun isInEdgeDeadZone(
        touchX: Float,
        touchY: Float,
        containerWidthPx: Float,
        containerHeightPx: Float,
        density: Float,
        topSystemGestureInsetPx: Float = 0f,
        bottomSystemGestureInsetPx: Float = 0f,
        leftSystemGestureInsetPx: Float = 0f,
        rightSystemGestureInsetPx: Float = 0f
    ): Boolean {
        if (containerWidthPx <= 0f || containerHeightPx <= 0f || density <= 0f) return true
        val deadMarginPx = EDGE_DEAD_ZONE_DP * density
        val topGuard = deadMarginPx + topSystemGestureInsetPx.coerceAtLeast(0f)
        val bottomGuard = deadMarginPx + bottomSystemGestureInsetPx.coerceAtLeast(0f)
        val leftGuard = leftSystemGestureInsetPx.coerceAtLeast(0f)
        val rightGuard = rightSystemGestureInsetPx.coerceAtLeast(0f)

        return touchY < topGuard ||
            touchY > (containerHeightPx - bottomGuard) ||
            touchX < leftGuard ||
            touchX > (containerWidthPx - rightGuard)
    }

    fun classifyZone(
        touchX: Float,
        touchY: Float,
        containerWidthPx: Float,
        containerHeightPx: Float,
        isLandscape: Boolean,
        density: Float,
        videoBoxTopPx: Float = 0f,
        videoBoxBottomPx: Float = containerHeightPx,
        topSystemGestureInsetPx: Float = 0f,
        bottomSystemGestureInsetPx: Float = 0f,
        leftSystemGestureInsetPx: Float = 0f,
        rightSystemGestureInsetPx: Float = 0f
    ): PhoneGestureZone {
        if (containerWidthPx <= 0f || containerHeightPx <= 0f || density <= 0f) {
            return PhoneGestureZone.DEAD_ZONE
        }

        if (isInEdgeDeadZone(
                touchX = touchX,
                touchY = touchY,
                containerWidthPx = containerWidthPx,
                containerHeightPx = containerHeightPx,
                density = density,
                topSystemGestureInsetPx = topSystemGestureInsetPx,
                bottomSystemGestureInsetPx = bottomSystemGestureInsetPx,
                leftSystemGestureInsetPx = leftSystemGestureInsetPx,
                rightSystemGestureInsetPx = rightSystemGestureInsetPx
            )
        ) {
            return PhoneGestureZone.DEAD_ZONE
        }

        if (!isLandscape) {
            val videoBoxHeightPx = (videoBoxBottomPx - videoBoxTopPx).coerceAtLeast(0f)
            val minVideoBoxHeightPx = MIN_PORTRAIT_VIDEO_BOX_HEIGHT_DP * density
            if (videoBoxHeightPx < minVideoBoxHeightPx ||
                touchY < videoBoxTopPx ||
                touchY > videoBoxBottomPx
            ) {
                return PhoneGestureZone.DEAD_ZONE
            }
        }

        val xFraction = (touchX / containerWidthPx).coerceIn(0f, 1f)
        return if (isLandscape) {
            // Landscape: Left 30% Brightness, Middle 40% Tap/Scrub, Right 30% Volume
            when {
                xFraction < 0.30f -> PhoneGestureZone.BRIGHTNESS
                xFraction <= 0.70f -> PhoneGestureZone.CENTER_SCRUB_OR_TAP
                else -> PhoneGestureZone.VOLUME
            }
        } else {
            // Portrait: Left 40% Brightness, Middle 20% Tap/Scrub, Right 40% Volume
            when {
                xFraction < 0.40f -> PhoneGestureZone.BRIGHTNESS
                xFraction <= 0.60f -> PhoneGestureZone.CENTER_SCRUB_OR_TAP
                else -> PhoneGestureZone.VOLUME
            }
        }
    }

    /**
     * Returns true when the drag vector `(totalDxPx, totalDyPx)` has traveled at least `24dp`
     * AND its angle is within `30 degrees` of the vertical axis.
     */
    fun isVerticalDragWithinAngleLock(
        totalDxPx: Float,
        totalDyPx: Float,
        density: Float
    ): Boolean {
        if (density <= 0f) return false
        val absDx = abs(totalDxPx)
        val absDy = abs(totalDyPx)
        val minVerticalPx = VERTICAL_ACTIVATION_THRESHOLD_DP * density
        if (absDy < minVerticalPx) return false
        val angleFromVerticalDeg = Math.toDegrees(atan2(absDx.toDouble(), absDy.toDouble()))
        return angleFromVerticalDeg <= MAX_VERTICAL_DEVIATION_DEGREES
    }

    /**
     * Evaluates whether an in-progress drag should commit to vertical level adjustment,
     * horizontal VOD scrubbing, remain undecided, or be rejected as diagonal.
     */
    fun evaluateDragCommit(
        zone: PhoneGestureZone,
        totalDxPx: Float,
        totalDyPx: Float,
        density: Float,
        isLive: Boolean
    ): DragCommitDirection {
        if (zone == PhoneGestureZone.DEAD_ZONE || density <= 0f) {
            return DragCommitDirection.NONE
        }
        val absDx = abs(totalDxPx)
        val absDy = abs(totalDyPx)
        val verticalThresholdPx = VERTICAL_ACTIVATION_THRESHOLD_DP * density
        val horizontalThresholdPx = HORIZONTAL_SCRUB_ACTIVATION_THRESHOLD_DP * density

        if (zone == PhoneGestureZone.BRIGHTNESS || zone == PhoneGestureZone.VOLUME) {
            if (absDy < verticalThresholdPx && absDx < verticalThresholdPx) {
                return DragCommitDirection.NONE
            }
            return if (isVerticalDragWithinAngleLock(totalDxPx, totalDyPx, density)) {
                DragCommitDirection.VERTICAL
            } else {
                DragCommitDirection.REJECTED_DIAGONAL
            }
        }

        // CENTER_SCRUB_OR_TAP zone: supports horizontal VOD scrub (>= 32dp)
        if (isLive) return DragCommitDirection.NONE
        if (absDx < horizontalThresholdPx && absDy < horizontalThresholdPx) {
            return DragCommitDirection.NONE
        }
        val angleFromHorizontalDeg = Math.toDegrees(atan2(absDy.toDouble(), absDx.toDouble()))
        return if (absDx >= horizontalThresholdPx && angleFromHorizontalDeg <= MAX_VERTICAL_DEVIATION_DEGREES) {
            DragCommitDirection.HORIZONTAL
        } else {
            DragCommitDirection.REJECTED_DIAGONAL
        }
    }
}

/**
 * Sub-threshold Float pixel accumulator for horizontal VOD scrubbing (`1s per 8dp`,
 * committed on finger release).
 */
class FloatScrubAccumulator(
    private val dpPerSecond: Float = GestureZones.SCRUB_DP_PER_SECOND
) {
    private var accumulatedPx: Float = 0f

    fun addDeltaPx(deltaX: Float) {
        accumulatedPx += deltaX
    }

    fun currentAccumulatedPx(): Float = accumulatedPx

    fun currentDeltaSeconds(density: Float): Long {
        val pxPerSec = (dpPerSecond * density).coerceAtLeast(1f)
        return (accumulatedPx / pxPerSec).toLong()
    }

    fun consumeAndReset(density: Float): Long {
        val deltaSec = currentDeltaSeconds(density)
        reset()
        return deltaSec
    }

    fun reset() {
        accumulatedPx = 0f
    }
}

/**
 * Consecutive double-tap seek accumulator (`+10s -> +20s -> +30s` or `-10s -> -20s -> -30s`)
 * within a 700ms window.
 */
class DoubleTapSeekAccumulator(
    private val windowMs: Long = GestureZones.DOUBLE_TAP_WINDOW_MS,
    private val stepSeconds: Long = 10L
) {
    private var accumulatedSeconds: Long = 0L
    private var lastTapAtMs: Long = -1L
    private var lastDirectionSign: Int = 0

    fun currentAccumulatedSeconds(): Long = accumulatedSeconds

    /**
     * Records a double-tap or follow-up tap in [directionSign] (`-1` for left/rewind, `+1` for right/forward)
     * and returns the updated cumulative seek delta in seconds.
     */
    fun onSeekTap(directionSign: Int, nowMs: Long): Long {
        val normalizedSign = if (directionSign < 0) -1 else 1
        val isWithinWindow = lastTapAtMs >= 0L &&
            (nowMs - lastTapAtMs) <= windowMs &&
            lastDirectionSign == normalizedSign

        accumulatedSeconds = if (isWithinWindow) {
            accumulatedSeconds + (normalizedSign * stepSeconds)
        } else {
            normalizedSign * stepSeconds
        }
        lastTapAtMs = nowMs
        lastDirectionSign = normalizedSign
        return accumulatedSeconds
    }

    fun reset() {
        accumulatedSeconds = 0L
        lastTapAtMs = -1L
        lastDirectionSign = 0
    }
}
