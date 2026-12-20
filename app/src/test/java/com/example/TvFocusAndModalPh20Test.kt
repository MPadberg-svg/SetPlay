package com.example

import com.example.ui.theme.TvBackResolution
import com.example.ui.theme.TvKeyDebounceGate
import com.example.ui.theme.resolveClampedTvPaneWidthDp
import com.example.ui.theme.resolveTvBackAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for PH-20 Phase 1 (T-071) unified Android TV focus & modal helpers:
 * - Multi-resolution TV pane clamping (`resolveClampedTvPaneWidthDp`) across 720p / 1080p / 4K
 * - 6-layer TV Back precedence (`resolveTvBackAction`), verifying overlay always wins
 * - D-Pad repeat coalescing (`TvKeyDebounceGate` / `TvDpadThrottle`)
 */
class TvFocusAndModalPh20Test {

    @Test
    fun resolveClampedTvPaneWidthDp_scalesAcross720p1080pAnd4KAndClampsBounds() {
        // 720p viewport (640dp): 640 * 0.25 = 160dp -> clamped up to minDp (180dp)
        assertEquals(180, resolveClampedTvPaneWidthDp(640, 0.25f, minDp = 180, maxDp = 320))
        // 1080p viewport (800dp): 800 * 0.28 = 224dp -> proportional inside [180, 320]
        assertEquals(224, resolveClampedTvPaneWidthDp(800, 0.28f, minDp = 180, maxDp = 320))
        // 4K / ultrawide viewport (1200dp): 1200 * 0.30 = 360dp -> clamped down to maxDp (320dp)
        assertEquals(320, resolveClampedTvPaneWidthDp(1200, 0.30f, minDp = 180, maxDp = 320))
    }

    @Test
    fun resolveTvBackAction_overlayAlwaysTakesHighestPrecedence() {
        assertEquals(
            TvBackResolution.CLOSE_OVERLAY,
            resolveTvBackAction(
                hasOpenOverlay = true,
                isFullScreenPlayer = true,
                hasSubView = true,
                isFocusInLeftRail = false,
                isOnHomeScreen = false
            )
        )
        assertEquals(
            TvBackResolution.CLOSE_OVERLAY,
            resolveTvBackAction(
                hasOpenOverlay = true,
                isFullScreenPlayer = false,
                hasSubView = false,
                isFocusInLeftRail = true,
                isOnHomeScreen = true
            )
        )
    }

    @Test
    fun resolveTvBackAction_followsDeterministicSixLayerPrecedence() {
        assertEquals(
            TvBackResolution.STOP_TV_PLAYER,
            resolveTvBackAction(false, isFullScreenPlayer = true, hasSubView = true, isFocusInLeftRail = false, isOnHomeScreen = false)
        )
        assertEquals(
            TvBackResolution.POP_SUBVIEW,
            resolveTvBackAction(false, isFullScreenPlayer = false, hasSubView = true, isFocusInLeftRail = false, isOnHomeScreen = false)
        )
        assertEquals(
            TvBackResolution.FOCUS_LEFT_RAIL,
            resolveTvBackAction(false, isFullScreenPlayer = false, hasSubView = false, isFocusInLeftRail = false, isOnHomeScreen = true)
        )
        assertEquals(
            TvBackResolution.NAVIGATE_HOME,
            resolveTvBackAction(false, isFullScreenPlayer = false, hasSubView = false, isFocusInLeftRail = true, isOnHomeScreen = false)
        )
        assertEquals(
            TvBackResolution.SHOW_EXIT_DIALOG,
            resolveTvBackAction(false, isFullScreenPlayer = false, hasSubView = false, isFocusInLeftRail = true, isOnHomeScreen = true)
        )
    }

    @Test
    fun tvKeyDebounceGate_coalescesRapidRepeatsAndAllowsInstantReversal() {
        var fakeNowMs = 1_000L
        val gate = TvKeyDebounceGate(minIntervalMs = 120L, nowMs = { fakeNowMs })
        val keyDown = 20
        val keyUp = 19

        assertTrue(gate.shouldAccept(keyDown))
        fakeNowMs += 50L
        assertFalse(gate.shouldAccept(keyDown))
        fakeNowMs += 69L // total 119ms
        assertFalse(gate.shouldAccept(keyDown))
        fakeNowMs += 1L // total 120ms
        assertTrue(gate.shouldAccept(keyDown))
        // Direction reversal within 120ms is accepted immediately
        fakeNowMs += 10L
        assertTrue(gate.shouldAccept(keyUp))
        // Reset clears prior key state immediately
        gate.reset()
        assertTrue(gate.shouldAccept(keyUp))
    }
}
