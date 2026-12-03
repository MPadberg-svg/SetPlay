package com.example

import com.example.ui.player.phone.DoubleTapSeekAccumulator
import com.example.ui.player.phone.DragCommitDirection
import com.example.ui.player.phone.FloatScrubAccumulator
import com.example.ui.player.phone.GestureZones
import com.example.ui.player.phone.MiniPlayerCorner
import com.example.ui.player.phone.MiniPlayerHost
import com.example.ui.player.phone.PhoneGestureZone
import com.example.ui.player.phone.PipController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneGestureZonesTest {

    @Test
    fun landscapeZonesSplit30Percent40Percent30PercentAndExclude48DpEdges() {
        val width = 1000f
        val height = 500f
        val density = 1f // 1px = 1dp -> 48dp edge dead zone = 48px

        // Top and bottom 48dp dead edges
        assertEquals(
            PhoneGestureZone.DEAD_ZONE,
            GestureZones.classifyZone(touchX = 200f, touchY = 20f, containerWidthPx = width, containerHeightPx = height, isLandscape = true, density = density)
        )
        assertEquals(
            PhoneGestureZone.DEAD_ZONE,
            GestureZones.classifyZone(touchX = 200f, touchY = 470f, containerWidthPx = width, containerHeightPx = height, isLandscape = true, density = density)
        )

        // Left 30% -> BRIGHTNESS, Middle 40% -> CENTER_SCRUB_OR_TAP, Right 30% -> VOLUME
        assertEquals(
            PhoneGestureZone.BRIGHTNESS,
            GestureZones.classifyZone(touchX = 150f, touchY = 250f, containerWidthPx = width, containerHeightPx = height, isLandscape = true, density = density)
        )
        assertEquals(
            PhoneGestureZone.CENTER_SCRUB_OR_TAP,
            GestureZones.classifyZone(touchX = 500f, touchY = 250f, containerWidthPx = width, containerHeightPx = height, isLandscape = true, density = density)
        )
        assertEquals(
            PhoneGestureZone.VOLUME,
            GestureZones.classifyZone(touchX = 850f, touchY = 250f, containerWidthPx = width, containerHeightPx = height, isLandscape = true, density = density)
        )
    }

    @Test
    fun portraitVideoBoxUnder180DpDisablesBrightnessAndVolumeSwipes() {
        val width = 400f
        val height = 800f
        val density = 1f

        // Video box height = 150dp (< 180dp minimum) -> DEAD_ZONE
        assertEquals(
            PhoneGestureZone.DEAD_ZONE,
            GestureZones.classifyZone(
                touchX = 100f,
                touchY = 200f,
                containerWidthPx = width,
                containerHeightPx = height,
                isLandscape = false,
                density = density,
                videoBoxTopPx = 120f,
                videoBoxBottomPx = 270f
            )
        )

        // Video box height = 220dp (>= 180dp): Left 40% / Middle 20% / Right 40%
        assertEquals(
            PhoneGestureZone.BRIGHTNESS,
            GestureZones.classifyZone(
                touchX = 100f,
                touchY = 200f,
                containerWidthPx = width,
                containerHeightPx = height,
                isLandscape = false,
                density = density,
                videoBoxTopPx = 100f,
                videoBoxBottomPx = 320f
            )
        )
        assertEquals(
            PhoneGestureZone.CENTER_SCRUB_OR_TAP,
            GestureZones.classifyZone(
                touchX = 200f,
                touchY = 200f,
                containerWidthPx = width,
                containerHeightPx = height,
                isLandscape = false,
                density = density,
                videoBoxTopPx = 100f,
                videoBoxBottomPx = 320f
            )
        )
        assertEquals(
            PhoneGestureZone.VOLUME,
            GestureZones.classifyZone(
                touchX = 320f,
                touchY = 200f,
                containerWidthPx = width,
                containerHeightPx = height,
                isLandscape = false,
                density = density,
                videoBoxTopPx = 100f,
                videoBoxBottomPx = 320f
            )
        )
    }

    @Test
    fun thirtyDegreeAngleLockAcceptsVerticalDragsAndRejectsDiagonals() {
        val density = 1f
        // Pure vertical 30dp drag -> accepted
        assertTrue(GestureZones.isVerticalDragWithinAngleLock(totalDxPx = 5f, totalDyPx = -30f, density = density))
        assertEquals(
            DragCommitDirection.VERTICAL,
            GestureZones.evaluateDragCommit(PhoneGestureZone.VOLUME, totalDxPx = 5f, totalDyPx = -30f, density = density, isLive = true)
        )

        // 45-degree diagonal drag (dx=35, dy=35) -> rejected (> 30 degrees from vertical)
        assertFalse(GestureZones.isVerticalDragWithinAngleLock(totalDxPx = 35f, totalDyPx = 35f, density = density))
        assertEquals(
            DragCommitDirection.REJECTED_DIAGONAL,
            GestureZones.evaluateDragCommit(PhoneGestureZone.BRIGHTNESS, totalDxPx = 35f, totalDyPx = 35f, density = density, isLive = false)
        )

        // Horizontal VOD scrub in middle zone (>= 32dp)
        assertEquals(
            DragCommitDirection.HORIZONTAL,
            GestureZones.evaluateDragCommit(PhoneGestureZone.CENTER_SCRUB_OR_TAP, totalDxPx = 40f, totalDyPx = 4f, density = density, isLive = false)
        )
    }

    @Test
    fun doubleTapAndFloatScrubAccumulatorsPreserveSubThresholdAndWindowedSteps() {
        val tapAccumulator = DoubleTapSeekAccumulator(windowMs = 700L, stepSeconds = 10L)
        assertEquals(10L, tapAccumulator.onSeekTap(directionSign = +1, nowMs = 1_000L))
        assertEquals(20L, tapAccumulator.onSeekTap(directionSign = +1, nowMs = 1_400L))
        assertEquals(30L, tapAccumulator.onSeekTap(directionSign = +1, nowMs = 1_850L))
        // Tap after 700ms window resets to +10s
        assertEquals(10L, tapAccumulator.onSeekTap(directionSign = +1, nowMs = 3_000L))
        // Opposite direction resets to -10s
        assertEquals(-10L, tapAccumulator.onSeekTap(directionSign = -1, nowMs = 3_200L))

        val scrub = FloatScrubAccumulator(dpPerSecond = 8f)
        // 3 sub-threshold 3px drags at density=1f -> 9px total = +1s (1s per 8dp)
        scrub.addDeltaPx(3f)
        scrub.addDeltaPx(3f)
        assertEquals(0L, scrub.currentDeltaSeconds(density = 1f))
        scrub.addDeltaPx(3f)
        assertEquals(1L, scrub.currentDeltaSeconds(density = 1f))
        assertEquals(1L, scrub.consumeAndReset(density = 1f))
        assertEquals(0L, scrub.currentDeltaSeconds(density = 1f))
    }

    @Test
    fun miniPlayerCornerSnapsToNearestQuadrantAndPipClampsAspectRatios() {
        assertEquals(
            MiniPlayerCorner.TOP_START,
            MiniPlayerHost.nearestCorner(currentX = 20f, currentY = 30f, pipWidthPx = 200f, pipHeightPx = 120f, containerWidthPx = 1080f, containerHeightPx = 1920f)
        )
        assertEquals(
            MiniPlayerCorner.TOP_END,
            MiniPlayerHost.nearestCorner(currentX = 760f, currentY = 40f, pipWidthPx = 200f, pipHeightPx = 120f, containerWidthPx = 1080f, containerHeightPx = 1920f)
        )
        assertEquals(
            MiniPlayerCorner.BOTTOM_START,
            MiniPlayerHost.nearestCorner(currentX = 30f, currentY = 1600f, pipWidthPx = 200f, pipHeightPx = 120f, containerWidthPx = 1080f, containerHeightPx = 1920f)
        )
        assertEquals(
            MiniPlayerCorner.BOTTOM_END,
            MiniPlayerHost.nearestCorner(currentX = 800f, currentY = 1650f, pipWidthPx = 200f, pipHeightPx = 120f, containerWidthPx = 1080f, containerHeightPx = 1920f)
        )

        // Unknown 0x0 -> 16:9 fallback
        assertEquals(16 to 9, PipController.computeClampedAspectRatioPair(0, 0))
        // Standard 1920x1080 -> 1920:1080 (1.777 within [0.4184, 2.39])
        assertEquals(1920 to 1080, PipController.computeClampedAspectRatioPair(1920, 1080))
        // Ultrawide 32:9 (3.555 > 2.39) -> clamped to 2.39
        val (wideNum, wideDen) = PipController.computeClampedAspectRatioPair(3200, 900)
        assertTrue((wideNum.toDouble() / wideDen.toDouble()) <= PipController.MAX_PIP_ASPECT_RATIO + 1e-4)
        // Extreme tall 1:4 (0.25 < 1/2.39) -> clamped to >= 1/2.39
        val (tallNum, tallDen) = PipController.computeClampedAspectRatioPair(500, 2000)
        assertTrue((tallNum.toDouble() / tallDen.toDouble()) >= PipController.MIN_PIP_ASPECT_RATIO - 1e-4)
    }
}
