package com.example

import com.example.ui.player.phone.GestureZones
import com.example.ui.player.phone.HoldSpeedGestureController
import com.example.ui.player.phone.formatHoldSpeedLabel
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit & source-contract tests for Mobile VOD Hold-and-Slide Temporary Playback Speed
 * Boost (PH-39 / T-106).
 */
class PhoneHoldSpeedGesturePh39Test {

    private fun resolveProjectFile(relativeFromRoot: String): File {
        val fromRoot = File(relativeFromRoot)
        if (fromRoot.exists()) return fromRoot
        val fromApp = File("..", relativeFromRoot)
        if (fromApp.exists()) return fromApp
        error("Could not locate $relativeFromRoot from ${File(".").absolutePath}")
    }

    @Test
    fun isInHoldSpeedZone_acceptsRightHandAndRejectsLeftCenterEdgesAndShortPortraitBox() {
        val density = 2f
        // Landscape: accepts >= 65% X, rejects < 65% X
        assertTrue(GestureZones.isInHoldSpeedZone(700f, 250f, 1000f, 500f, true, density))
        assertFalse(GestureZones.isInHoldSpeedZone(600f, 250f, 1000f, 500f, true, density))

        // Portrait: accepts >= 60% X inside >= 180dp video box, rejects < 60% X
        assertTrue(GestureZones.isInHoldSpeedZone(650f, 300f, 1000f, 1800f, false, density, 100f, 700f))
        assertFalse(GestureZones.isInHoldSpeedZone(550f, 300f, 1000f, 1800f, false, density, 100f, 700f))

        // Rejects 48dp + systemGestures edge dead zones (top/bottom/right)
        assertFalse(
            GestureZones.isInHoldSpeedZone(
                touchX = 750f, touchY = 110f, containerWidthPx = 1000f, containerHeightPx = 500f,
                isLandscape = true, density = density, topSystemGestureInsetPx = 24f
            )
        )
        assertFalse(
            GestureZones.isInHoldSpeedZone(
                touchX = 960f, touchY = 250f, containerWidthPx = 1000f, containerHeightPx = 500f,
                isLandscape = true, density = density, rightSystemGestureInsetPx = 60f
            )
        )

        // Rejects portrait video box shorter than 180dp (300px / 2f = 150dp)
        assertFalse(GestureZones.isInHoldSpeedZone(750f, 250f, 1000f, 1800f, false, density, 100f, 400f))
    }

    @Test
    fun resolveEntrySpeed_uses2xBelow175AndBoostsPlusHalfCappedAt3x() {
        val controller = HoldSpeedGestureController()
        assertEquals(2.0f, controller.resolveEntrySpeed(0.75f), 0.001f)
        assertEquals(2.0f, controller.resolveEntrySpeed(1.0f), 0.001f)
        assertEquals(2.0f, controller.resolveEntrySpeed(1.25f), 0.001f)
        assertEquals(2.0f, controller.resolveEntrySpeed(1.5f), 0.001f)
        assertEquals(2.25f, controller.resolveEntrySpeed(1.75f), 0.001f)
        assertEquals(2.5f, controller.resolveEntrySpeed(2.0f), 0.001f)
        assertEquals(3.0f, controller.resolveEntrySpeed(2.5f), 0.001f)
        assertEquals(3.0f, controller.resolveEntrySpeed(3.0f), 0.001f)
    }

    @Test
    fun updateDragX_respectsDeadbandStepsClampsAndFormatsLabels() {
        val controller = HoldSpeedGestureController()
        val density = 2f
        val anchorX = 500f
        assertEquals(2.0f, controller.begin(baseSpeed = 1.0f, anchorX = anchorX), 0.001f)
        assertTrue(controller.isActive())

        // Inside 14dp deadband (+/-26px at density 2f) -> stays at 2.0x
        assertEquals(2.0f, controller.updateDragX(anchorX + 20f, density), 0.001f)
        assertEquals(2.0f, controller.updateDragX(anchorX - 26f, density), 0.001f)

        // Rightward past 14dp deadband: +28dp -> 2.25x, +56dp -> 2.5x, +112dp -> 3.0x, clamped
        assertEquals(2.25f, controller.updateDragX(anchorX + (14f + 28f) * density, density), 0.001f)
        assertEquals(2.5f, controller.updateDragX(anchorX + (14f + 56f) * density, density), 0.001f)
        assertEquals(3.0f, controller.updateDragX(anchorX + (14f + 112f) * density, density), 0.001f)
        assertEquals(3.0f, controller.updateDragX(anchorX + 500f, density), 0.001f)

        // Leftward past 14dp deadband: -28dp -> 1.75x, -84dp -> 1.25x, clamped at 1.25x
        assertEquals(1.75f, controller.updateDragX(anchorX - (14f + 28f) * density, density), 0.001f)
        assertEquals(1.25f, controller.updateDragX(anchorX - (14f + 84f) * density, density), 0.001f)
        assertEquals(1.25f, controller.updateDragX(anchorX - 400f, density), 0.001f)

        controller.reset()
        assertFalse(controller.isActive())

        assertEquals("1.25×", formatHoldSpeedLabel(1.25f))
        assertEquals("1.5×", formatHoldSpeedLabel(1.5f))
        assertEquals("2.0×", formatHoldSpeedLabel(2.0f))
        assertEquals("2.25×", formatHoldSpeedLabel(2.25f))
        assertEquals("3.0×", formatHoldSpeedLabel(3.0f))
    }

    @Test
    fun sourceContracts_gateHoldSpeedToPhoneVodWithSystemGesturesAndKeepTvIsolated() {
        val playerScreen = resolveProjectFile("app/src/main/java/com/example/ui/player/PlayerScreen.kt").readText()
        assertTrue(playerScreen.contains("WindowInsets.systemGestures"))
        assertTrue(playerScreen.contains(".phoneHoldSpeedGesture("))
        assertTrue(playerScreen.contains("enabled = activeEdition == SetPlayEdition.PHONE"))

        val viewModel = resolveProjectFile("app/src/main/java/com/example/ui/player/PlayerViewModel.kt").readText()
        assertTrue(viewModel.contains("val temporaryBoostSpeed: Float? = null"))
        assertTrue(viewModel.contains("private fun isVodHoldSpeedEligible"))
        assertTrue(viewModel.contains("!state.isLive"))

        val phonePlayer = resolveProjectFile("app/src/main/java/com/example/ui/player/phone/PhonePlayerScreen.kt").readText()
        assertTrue(phonePlayer.contains("phone_hold_speed_boost_pill"))

        val tvPlayer = resolveProjectFile("app/src/main/java/com/example/ui/player/tv/TvPlayerScreen.kt").readText()
        assertFalse(tvPlayer.contains("phoneHoldSpeedGesture"))
    }
}
