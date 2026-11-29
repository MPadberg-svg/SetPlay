package com.example

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.TvRightSideDrawer
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.TV_MIN_BADGE_SP
import com.example.ui.theme.TV_MIN_BODY_SP
import com.example.ui.theme.TvBackResolution
import com.example.ui.theme.TvDpadThrottle
import com.example.ui.theme.resolveTvBackAction
import com.example.ui.theme.tvFocusableAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-land")
class TvNavigationAndFocusTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun t006_resolveTvBackActionEnforcesExactSixLayerPrecedenceLadder() {
        // Layer 1: Open overlay always wins over player, subview, focus, and home state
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

        // Layer 2: Active fullscreen TV player stops cleanly before popping subviews or rail focus
        assertEquals(
            TvBackResolution.STOP_TV_PLAYER,
            resolveTvBackAction(
                hasOpenOverlay = false,
                isFullScreenPlayer = true,
                hasSubView = true,
                isFocusInLeftRail = false,
                isOnHomeScreen = false
            )
        )

        // Layer 3: Active subview pops before shifting focus to left rail
        assertEquals(
            TvBackResolution.POP_SUBVIEW,
            resolveTvBackAction(
                hasOpenOverlay = false,
                isFullScreenPlayer = false,
                hasSubView = true,
                isFocusInLeftRail = false,
                isOnHomeScreen = false
            )
        )

        // Layer 4: Focus inside content area moves back to Left Rail instead of teleporting Home
        assertEquals(
            TvBackResolution.FOCUS_LEFT_RAIL,
            resolveTvBackAction(
                hasOpenOverlay = false,
                isFullScreenPlayer = false,
                hasSubView = false,
                isFocusInLeftRail = false,
                isOnHomeScreen = false
            )
        )
        assertEquals(
            TvBackResolution.FOCUS_LEFT_RAIL,
            resolveTvBackAction(
                hasOpenOverlay = false,
                isFullScreenPlayer = false,
                hasSubView = false,
                isFocusInLeftRail = false,
                isOnHomeScreen = true
            )
        )

        // Layer 5: Focus already in Left Rail on non-Home screen returns to Home
        assertEquals(
            TvBackResolution.NAVIGATE_HOME,
            resolveTvBackAction(
                hasOpenOverlay = false,
                isFullScreenPlayer = false,
                hasSubView = false,
                isFocusInLeftRail = true,
                isOnHomeScreen = false
            )
        )

        // Layer 6: Focus in Left Rail on Home opens clean Exit Confirmation Dialog
        assertEquals(
            TvBackResolution.SHOW_EXIT_DIALOG,
            resolveTvBackAction(
                hasOpenOverlay = false,
                isFullScreenPlayer = false,
                hasSubView = false,
                isFocusInLeftRail = true,
                isOnHomeScreen = true
            )
        )
    }

    @Test
    fun t006_tvRightSideDrawerRendersTrappedContentAndDismissesOnBack() {
        var isVisible by mutableStateOf(true)
        var dismissCount = 0
        var actionClicked = false

        composeRule.setContent {
            MyApplicationTheme {
                TvRightSideDrawer(
                    visible = isVisible,
                    title = "Stream Options",
                    subtitle = "Use D-Pad to select an option",
                    onDismiss = {
                        dismissCount += 1
                        isVisible = false
                    }
                ) {
                    Text(
                        text = "Add to Favorites",
                        color = Color.White,
                        fontSize = TV_MIN_BODY_SP.sp,
                        modifier = Modifier
                            .tvFocusableAction(
                                onClick = { actionClicked = true }
                            )
                            .padding(12.dp)
                            .testTag("drawer_action_item")
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv_right_side_drawer").assertIsDisplayed()
        composeRule.onNodeWithText("Stream Options").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_action_item").assertIsDisplayed()

        // Action inside drawer works normally
        composeRule.onNodeWithTag("drawer_action_item").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertTrue(actionClicked)

        // System Back dismisses the drawer cleanly via BackHandler
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        assertEquals(1, dismissCount)
        assertFalse(isVisible)
        composeRule.onNodeWithTag("tv_right_side_drawer").assertDoesNotExist()
    }

    @Test
    fun t006_tvDpadThrottleCoalescesRapidHoldEventsCleanly() {
        var fakeClockMs = 1_000L
        val throttle = TvDpadThrottle(
            minIntervalMs = 120L,
            nowMs = { fakeClockMs }
        )

        // First press is accepted immediately
        assertTrue(throttle.shouldAccept(KeyEvent.KEYCODE_DPAD_DOWN))

        // Rapid hold repeats within 120ms are coalesced/dropped
        fakeClockMs += 40L
        assertFalse(throttle.shouldAccept(KeyEvent.KEYCODE_DPAD_DOWN))
        fakeClockMs += 50L // total 90ms elapsed
        assertFalse(throttle.shouldAccept(KeyEvent.KEYCODE_DPAD_DOWN))
        fakeClockMs += 29L // total 119ms elapsed
        assertFalse(throttle.shouldAccept(KeyEvent.KEYCODE_DPAD_DOWN))

        // Once 120ms interval elapses, next repeat is accepted
        fakeClockMs += 1L // total 120ms elapsed
        assertTrue(throttle.shouldAccept(KeyEvent.KEYCODE_DPAD_DOWN))

        // Changing direction is accepted immediately without waiting 120ms
        fakeClockMs += 15L
        assertTrue(throttle.shouldAccept(KeyEvent.KEYCODE_DPAD_RIGHT))

        // Reset clears throttle memory
        throttle.reset()
        assertTrue(throttle.shouldAccept(KeyEvent.KEYCODE_DPAD_RIGHT))
    }

    @Test
    fun t006_tvExitPolicyStopsActivePlayerAndPreservesTypographyFloors() {
        // Verify 10-foot TV typography floor constants (ADR-005 / ADR-007)
        assertTrue("TV body floor must be >= 14sp", TV_MIN_BODY_SP >= 14f)
        assertTrue("TV badge floor must be >= 12sp", TV_MIN_BADGE_SP >= 12f)

        // Verify clean exit ordering: stopPlayer -> shutdownSync -> finishActivity
        val executionOrder = mutableListOf<String>()
        executeTvCleanExit(
            stopPlayer = { executionOrder.add("stop_player") },
            shutdownSync = { executionOrder.add("shutdown_sync") },
            finishActivity = { executionOrder.add("finish_activity") }
        )
        assertEquals(
            listOf("stop_player", "shutdown_sync", "finish_activity"),
            executionOrder
        )

        // Verify TvExitConfirmationDialog defaults focus to Cancel and executes clean exit on confirm
        var canceled = false
        val dialogExitSteps = mutableListOf<String>()

        composeRule.setContent {
            MyApplicationTheme {
                TvExitConfirmationDialog(
                    onCancel = { canceled = true },
                    onConfirmExit = {
                        executeTvCleanExit(
                            stopPlayer = { dialogExitSteps.add("stop_player") },
                            shutdownSync = { dialogExitSteps.add("shutdown_sync") },
                            finishActivity = { dialogExitSteps.add("finish_activity") }
                        )
                    }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv_exit_confirm_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_exit_cancel_btn").assertIsDisplayed().assertIsFocused()
        composeRule.onNodeWithTag("tv_exit_confirm_btn").assertIsDisplayed()

        composeRule.onNodeWithTag("tv_exit_cancel_btn").performClick()
        composeRule.waitForIdle()
        assertTrue(canceled)

        composeRule.onNodeWithTag("tv_exit_confirm_btn").performClick()
        composeRule.waitForIdle()
        assertEquals(
            listOf("stop_player", "shutdown_sync", "finish_activity"),
            dialogExitSteps
        )
    }
}
