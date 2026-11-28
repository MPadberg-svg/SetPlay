package com.example

import android.app.Application
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.PlaylistEntity
import com.example.data.repository.UserZoneRegistry
import com.example.data.sync.TvSyncSessionState
import com.example.ui.home.UserCountryZoneBottomSheet
import com.example.ui.player.PlayerScreen
import com.example.ui.player.PlayerViewModel
import com.example.ui.player.handlePlayerRemoteKeyEvent
import com.example.ui.player.shouldShowMobilePlayerControls
import com.example.ui.sync.TvSyncModalSheet
import com.example.ui.theme.MyApplicationTheme
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-land-television")
class TvRightSideDrawerMigrationTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @After
    fun tearDown() {
        EditionResolver.runtimeEditionOverride = null
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun t008_tvPlayerHidesMobilePipAndTouchLockControls() {
        // 1. Pure edition gate check (ADR-007)
        assertTrue(shouldShowMobilePlayerControls(SetPlayEdition.PHONE))
        assertFalse(shouldShowMobilePlayerControls(SetPlayEdition.TV))

        // 2. Hardware MENU and INFO keys toggle/open the TV right-side settings drawer;
        //    unhandled OEM keys return false.
        var drawerToggles = 0
        assertTrue(
            handlePlayerRemoteKeyEvent(
                keyCode = KeyEvent.KEYCODE_MENU,
                isLive = true,
                isControlsVisible = false,
                isTouchLocked = false,
                onShowControlsOrTogglePlay = {},
                onTogglePlayPause = {},
                onZapChannel = {},
                onSeekRelative = {},
                onToggleTvSettingsDrawer = { drawerToggles++ }
            )
        )
        assertTrue(
            handlePlayerRemoteKeyEvent(
                keyCode = KeyEvent.KEYCODE_INFO,
                isLive = false,
                isControlsVisible = true,
                isTouchLocked = false,
                onShowControlsOrTogglePlay = {},
                onTogglePlayPause = {},
                onZapChannel = {},
                onSeekRelative = {},
                onToggleTvSettingsDrawer = { drawerToggles++ }
            )
        )
        assertEquals(2, drawerToggles)

        assertFalse(
            handlePlayerRemoteKeyEvent(
                keyCode = KeyEvent.KEYCODE_F12,
                isLive = true,
                isControlsVisible = true,
                isTouchLocked = false,
                onShowControlsOrTogglePlay = {},
                onTogglePlayPause = {},
                onZapChannel = {},
                onSeekRelative = {},
                onToggleTvSettingsDrawer = { drawerToggles++ }
            )
        )
        assertEquals(2, drawerToggles)

        // 3. Rendered TV PlayerScreen omits mobile-only PiP / Rotate / Touch-Lock buttons
        //    and renders player overlays inside TvRightSideDrawer instead of ModalBottomSheet.
        val application = ApplicationProvider.getApplicationContext<Application>()
        EditionResolver.runtimeEditionOverride = SetPlayEdition.TV
        val playerVm = PlayerViewModel(application)
        val playlist = PlaylistEntity(
            name = "TV Vault",
            serverUrl = "http://live.example.com:8080",
            username = "u",
            password = "p",
            isActive = true
        )

        try {
            composeRule.setContent {
                MyApplicationTheme {
                    PlayerScreen(
                        viewModel = playerVm,
                        playlist = playlist,
                        onBack = {},
                        onToggleFavorite = {},
                        activeEdition = SetPlayEdition.TV
                    )
                }
            }
            composeRule.waitForIdle()

            // Mobile-only chrome must not exist on SetPlayEdition.TV
            composeRule.onNodeWithTag("player_pip_button").assertDoesNotExist()
            composeRule.onNodeWithTag("player_touch_lock_button").assertDoesNotExist()
            composeRule.onNodeWithTag("player_rotate_button").assertDoesNotExist()
            composeRule.onNodeWithTag("player_unlock_touch_button").assertDoesNotExist()

            // Opening an overlay (Audio & Boost) on TV renders inside TvRightSideDrawer
            composeRule.onNodeWithTag("player_audio_tracks").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("tv_right_side_drawer").assertIsDisplayed()
            composeRule.onNodeWithText("Audio & Volume").assertIsDisplayed()
        } finally {
            playerVm.stopAndClosePlayer()
        }
    }

    @Test
    fun t008_tvSyncModalSheetRendersInsideTvRightSideDrawerOnTvEdition() {
        EditionResolver.runtimeEditionOverride = SetPlayEdition.TV
        var dismissed = false
        val syncState = TvSyncSessionState(
            localIpAddress = "192.168.1.45",
            serverPort = 8765,
            pairingPin = "482913"
        )

        composeRule.setContent {
            MyApplicationTheme {
                TvSyncModalSheet(
                    syncState = syncState,
                    qrPayload = "setplay://pair?host=192.168.1.45&port=8765&pin=482913",
                    hasSavedTvHost = false,
                    savedTvHostName = "",
                    savedTvHostSummary = null,
                    statusErrorMessage = null,
                    activeEdition = SetPlayEdition.TV,
                    isHomeLanConnected = true,
                    onStartTvHostMode = {},
                    onStartPhoneDiscovery = {},
                    onConnectToTv = { _, _, _ -> },
                    onReconnectLastTv = {},
                    onLeaveSyncMode = {},
                    onDismiss = { dismissed = true }
                )
            }
        }
        composeRule.waitForIdle()

        // Existing testTag preserved AND hosted inside TvRightSideDrawer on TV edition
        composeRule.onNodeWithTag("tv_sync_modal_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_right_side_drawer").assertIsDisplayed()
        composeRule.onNodeWithText("Phone-to-TV Sync").assertIsDisplayed()

        // Pressing Back dismisses the TV right-side drawer cleanly
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        assertTrue(dismissed)
    }

    @Test
    fun t008_tvKickoffSettingsRendersInsideTvRightSideDrawerOnTvEdition() {
        EditionResolver.runtimeEditionOverride = SetPlayEdition.TV
        var dismissed = false
        val defaultZone = UserZoneRegistry.ALL_COUNTRY_ZONES.first()

        composeRule.setContent {
            MyApplicationTheme {
                UserCountryZoneBottomSheet(
                    selectedZone = defaultZone,
                    onSelectCountryZone = {},
                    onAutoDetectCountryZone = {},
                    onDismiss = { dismissed = true },
                    activeEdition = SetPlayEdition.TV
                )
            }
        }
        composeRule.waitForIdle()

        // Existing testTag preserved AND hosted inside TvRightSideDrawer on TV edition
        composeRule.onNodeWithTag("user_country_zone_bottom_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_right_side_drawer").assertIsDisplayed()
        composeRule.onNodeWithText("KickOff Settings Center").assertIsDisplayed()

        // Pressing Back dismisses the KickOff Settings Center drawer cleanly
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        assertTrue(dismissed)
    }
}
