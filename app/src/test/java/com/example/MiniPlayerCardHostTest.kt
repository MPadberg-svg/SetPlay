package com.example

import com.example.ui.player.phone.MiniPlayerCorner
import com.example.ui.player.phone.MiniPlayerHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MiniPlayerCardHostTest {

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
    fun `resolveSafeCornerOffsetPx respects topInsetPx and bottomInsetPx across all 4 corners`() {
        val pipW = 216f
        val pipH = 122f
        val containerW = 1080f
        val containerH = 2400f
        val margin = 12f
        val topInset = 100f
        val bottomInset = 140f

        val topStart = MiniPlayerHost.resolveSafeCornerOffsetPx(
            corner = MiniPlayerCorner.TOP_START,
            pipWidthPx = pipW,
            pipHeightPx = pipH,
            containerWidthPx = containerW,
            containerHeightPx = containerH,
            marginPx = margin,
            topInsetPx = topInset,
            bottomInsetPx = bottomInset
        )
        assertEquals(12f, topStart.xPx, 0.01f)
        assertEquals(112f, topStart.yPx, 0.01f)

        val topEnd = MiniPlayerHost.resolveSafeCornerOffsetPx(
            corner = MiniPlayerCorner.TOP_END,
            pipWidthPx = pipW,
            pipHeightPx = pipH,
            containerWidthPx = containerW,
            containerHeightPx = containerH,
            marginPx = margin,
            topInsetPx = topInset,
            bottomInsetPx = bottomInset
        )
        assertEquals(1080f - 216f - 12f, topEnd.xPx, 0.01f)
        assertEquals(112f, topEnd.yPx, 0.01f)

        val bottomStart = MiniPlayerHost.resolveSafeCornerOffsetPx(
            corner = MiniPlayerCorner.BOTTOM_START,
            pipWidthPx = pipW,
            pipHeightPx = pipH,
            containerWidthPx = containerW,
            containerHeightPx = containerH,
            marginPx = margin,
            topInsetPx = topInset,
            bottomInsetPx = bottomInset
        )
        assertEquals(12f, bottomStart.xPx, 0.01f)
        assertEquals(2400f - 140f - 122f - 12f, bottomStart.yPx, 0.01f)

        val bottomEnd = MiniPlayerHost.resolveSafeCornerOffsetPx(
            corner = MiniPlayerCorner.BOTTOM_END,
            pipWidthPx = pipW,
            pipHeightPx = pipH,
            containerWidthPx = containerW,
            containerHeightPx = containerH,
            marginPx = margin,
            topInsetPx = topInset,
            bottomInsetPx = bottomInset
        )
        assertEquals(1080f - 216f - 12f, bottomEnd.xPx, 0.01f)
        assertEquals(2400f - 140f - 122f - 12f, bottomEnd.yPx, 0.01f)
    }

    @Test
    fun `resolveCornerWithVelocity snaps to velocity-projected corner on fast flick`() {
        val pipW = 216f
        val pipH = 122f
        val containerW = 1080f
        val containerH = 2400f

        // Card is still in top-left quadrant (x=250, y=400), but flicked fast toward bottom-right
        val projectedCorner = MiniPlayerHost.resolveCornerWithVelocity(
            currentX = 250f,
            currentY = 400f,
            velocityXPxPerSec = 3500f,
            velocityYPxPerSec = 8500f,
            pipWidthPx = pipW,
            pipHeightPx = pipH,
            containerWidthPx = containerW,
            containerHeightPx = containerH
        )
        assertEquals(MiniPlayerCorner.BOTTOM_END, projectedCorner)

        // Card is in bottom-right quadrant (x=700, y=1800), flicked fast toward top-left
        val flickTopStart = MiniPlayerHost.resolveCornerWithVelocity(
            currentX = 700f,
            currentY = 1800f,
            velocityXPxPerSec = -4500f,
            velocityYPxPerSec = -9000f,
            pipWidthPx = pipW,
            pipHeightPx = pipH,
            containerWidthPx = containerW,
            containerHeightPx = containerH
        )
        assertEquals(MiniPlayerCorner.TOP_START, flickTopStart)
    }

    @Test
    fun `shouldFlingDismiss returns true on fast edge fling or over 45 percent edge drag and false on normal slow drags`() {
        val pipW = 216f
        val containerW = 1080f
        val density = 2.0f // threshold = 2400 px/s

        // Fast fling toward right edge from right half
        assertTrue(
            MiniPlayerHost.shouldFlingDismiss(
                currentX = 700f,
                velocityXPxPerSec = 2600f,
                pipWidthPx = pipW,
                containerWidthPx = containerW,
                density = density
            )
        )

        // Fast fling toward left edge from left half
        assertTrue(
            MiniPlayerHost.shouldFlingDismiss(
                currentX = 120f,
                velocityXPxPerSec = -2600f,
                pipWidthPx = pipW,
                containerWidthPx = containerW,
                density = density
            )
        )

        // Dragged > 45% past left edge with zero velocity (-100 < -97.2)
        assertTrue(
            MiniPlayerHost.shouldFlingDismiss(
                currentX = -105f,
                velocityXPxPerSec = 0f,
                pipWidthPx = pipW,
                containerWidthPx = containerW,
                density = density
            )
        )

        // Dragged > 45% past right edge with zero velocity (985 + 216 = 1201 > 1080 + 97.2)
        assertTrue(
            MiniPlayerHost.shouldFlingDismiss(
                currentX = 985f,
                velocityXPxPerSec = 0f,
                pipWidthPx = pipW,
                containerWidthPx = containerW,
                density = density
            )
        )

        // Normal slow drag inside bounds -> false
        assertFalse(
            MiniPlayerHost.shouldFlingDismiss(
                currentX = 600f,
                velocityXPxPerSec = 400f,
                pipWidthPx = pipW,
                containerWidthPx = containerW,
                density = density
            )
        )
    }

    @Test
    fun `MainActivity removes FloatingInAppPipWindow and wires MiniPlayerCard under allowInAppPip`() {
        val mainActivitySrc = readSource("src/main/java/com/example/MainActivity.kt")
        assertFalse(
            "Expected FloatingInAppPipWindow to be completely removed from MainActivity.kt",
            mainActivitySrc.contains("FloatingInAppPipWindow")
        )
        assertTrue(
            "Expected MiniPlayerCard to be wired in MainActivity.kt",
            mainActivitySrc.contains("MiniPlayerCard(")
        )
        assertTrue(
            "Expected editionPolicy.allowInAppPip guard in MainActivity.kt",
            mainActivitySrc.contains("if (editionPolicy.allowInAppPip && playerUiState.currentStream != null)")
        )
        assertTrue(
            "Expected mini_player_undo_snackbar in MainActivity.kt",
            mainActivitySrc.contains("mini_player_undo_snackbar")
        )
    }
}
