package com.example

import com.example.player.core.PlaybackLoadGenerationGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pure-JVM JUnit 4 tests for T-043 (ADR-013, ADR-015):
 * - Monotonic loadId generation guard rejecting stale live metadata results from load A after load B starts.
 * - Verification that http://localhost fake playlist fallbacks are removed and AndroidView onRelease +
 *   Phone gesture pixel accumulator & rememberUpdatedState are wired.
 */
class PlayerLiveRaceGuardTest {

    private fun readProjectSource(relativeFromApp: String): String {
        val direct = File(relativeFromApp)
        if (direct.exists()) return direct.readText()
        val fromRoot = File("app", relativeFromApp)
        if (fromRoot.exists()) return fromRoot.readText()
        throw IllegalStateException("Could not locate source file: $relativeFromApp")
    }

    @Test
    fun loadGenerationGuard_discardsStaleAsyncResultsWhenNewLoadStarts() {
        val guard = PlaybackLoadGenerationGuard()
        val appliedChannels = mutableListOf<String>()

        // Channel A starts loading
        val loadIdA = guard.beginNextLoad()
        assertTrue(guard.isCurrent(loadIdA))

        // Before Channel A's async siblings/feeds DB fetch finishes, user zaps to Channel B
        val loadIdB = guard.beginNextLoad()
        assertTrue("Monotonic loadId must strictly increase", loadIdB > loadIdA)
        assertFalse("Load A must be rejected once Load B starts", guard.isCurrent(loadIdA))
        assertTrue("Load B must be current", guard.isCurrent(loadIdB))

        // Simulate async Channel A completing late -> MUST be discarded
        if (guard.isCurrent(loadIdA)) {
            appliedChannels.add("Channel A")
        }
        // Simulate async Channel B completing -> MUST be applied
        if (guard.isCurrent(loadIdB)) {
            appliedChannels.add("Channel B")
        }
        assertEquals(listOf("Channel B"), appliedChannels)

        // Player closed -> invalidate rejects Load B as well
        val closedId = guard.invalidate()
        assertTrue(closedId > loadIdB)
        assertFalse(guard.isCurrent(loadIdB))
    }

    @Test
    fun playerViewModelAndScreen_enforceRaceGuardNoLocalhostAndGestureSafety() {
        val vmSrc = readProjectSource("src/main/java/com/example/ui/player/PlayerViewModel.kt")
        assertFalse(
            "PlayerViewModel must not contain fake http://localhost playlist fallbacks",
            vmSrc.contains("http://localhost")
        )
        assertFalse(
            "PlayerViewModel must not call removed cross-series getNextSeriesStreamFallback",
            vmSrc.contains("getNextSeriesStreamFallback")
        )
        assertTrue(
            "PlayerViewModel must cancel and track metadataLoadJob with loadGenerationGuard",
            vmSrc.contains("metadataLoadJob?.cancel()") && vmSrc.contains("loadGenerationGuard.isCurrent(expectedLoadId)")
        )

        val daoSrc = readProjectSource("src/main/java/com/example/data/local/StreamVaultDao.kt")
        assertFalse(
            "StreamVaultDao must not define getNextSeriesStreamFallback",
            daoSrc.contains("getNextSeriesStreamFallback")
        )

        val screenSrc = readProjectSource("src/main/java/com/example/ui/player/PlayerScreen.kt")
        assertTrue(
            "PlayerScreen AndroidView must detach player in onRelease",
            screenSrc.contains("onRelease = { playerView ->") && screenSrc.contains("playerView.player = null")
        )
        assertTrue(
            "PlayerScreen gestures must use rememberUpdatedState for zoom/live/touchLock",
            screenSrc.contains("rememberUpdatedState(uiState.videoZoomScale)") &&
                screenSrc.contains("rememberUpdatedState(uiState.isLive)") &&
                screenSrc.contains("rememberUpdatedState(uiState.isTouchLocked)")
        )
        assertTrue(
            "PlayerScreen must delegate Phone drag gestures to phoneSafeDragGestures",
            screenSrc.contains("phoneSafeDragGestures(")
        )
        assertFalse(
            "PlayerScreen must not truncate per-event dragAmount.x directly to Long",
            screenSrc.contains("(dragAmount.x / 10f).toLong()")
        )

        val gestureZonesSrc = readProjectSource("src/main/java/com/example/ui/player/phone/GestureZones.kt")
        assertTrue(
            "GestureZones must define FloatScrubAccumulator",
            gestureZonesSrc.contains("class FloatScrubAccumulator")
        )

        val accumulator = com.example.ui.player.phone.FloatScrubAccumulator()
        repeat(4) {
            accumulator.addDeltaPx(4f)
        }
        assertEquals(16f, accumulator.currentAccumulatedPx(), 0.001f)
        assertTrue(
            "Sub-threshold float deltas must accumulate into non-zero seek seconds",
            accumulator.consumeAndReset(density = 1f) > 0L
        )
        assertEquals(0f, accumulator.currentAccumulatedPx(), 0.001f)
    }
}
