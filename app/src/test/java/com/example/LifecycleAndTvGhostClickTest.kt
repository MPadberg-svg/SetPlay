package com.example

import android.app.Application
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEvent as ComposeKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.sync.RemotePlayCommand
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.tvFocusableAction
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-land")
class LifecycleAndTvGhostClickTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun t020_tvFocusableActionIgnoresOrphanedKeyUpWithoutPriorKeyDown() {
        var clickCount = 0
        var longPressCount = 0

        composeRule.setContent {
            val focusRequester = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                focusRequester.requestFocus()
            }
            MyApplicationTheme {
                Text(
                    text = "Confirm Action",
                    color = Color.White,
                    modifier = Modifier
                        .focusRequester(focusRequester)
                        .tvFocusableAction(
                            onClick = { clickCount += 1 },
                            onLongPress = { longPressCount += 1 }
                        )
                        .padding(12.dp)
                        .testTag("t020_ghost_click_target")
                )
            }
        }

        composeRule.waitForIdle()
        val targetNode = composeRule.onNodeWithTag("t020_ghost_click_target")
        targetNode.requestFocus()
        composeRule.waitForIdle()
        targetNode.assertIsFocused()

        // Dispatch a lone orphaned DPAD_CENTER KeyUp without any matching KeyDown on this element
        targetNode.performKeyPress(
            ComposeKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
        )
        composeRule.waitForIdle()

        assertEquals("Orphaned KeyUp must never invoke onClick", 0, clickCount)
        assertEquals("Orphaned KeyUp must never invoke onLongPress", 0, longPressCount)

        // Dispatch a valid KeyDown + KeyUp pair and verify onClick fires exactly once
        targetNode.performKeyPress(
            ComposeKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        )
        targetNode.performKeyPress(
            ComposeKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
        )
        composeRule.waitForIdle()

        assertEquals("Valid KeyDown + KeyUp pair must invoke onClick once", 1, clickCount)
        assertEquals(0, longPressCount)

        // A trailing orphaned KeyUp must remain ignored
        targetNode.performKeyPress(
            ComposeKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
        )
        composeRule.waitForIdle()

        assertEquals("Subsequent orphaned KeyUp must remain ignored", 1, clickCount)
    }

    @Test
    fun t020_transientFallbackStreamEntityUsesZeroPrimaryKeyNeverProviderId() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = StreamVaultDatabase.getInstance(app)

        val playlistId = db.playlistDao().insertPlaylist(
            PlaylistEntity(
                name = "T020 Test Account",
                serverUrl = "http://t020.example.test:8080",
                username = "tester",
                password = "secret",
                isActive = true
            )
        )
        db.playlistDao().setActivePlaylist(playlistId)

        // Insert an unrelated local stream so Room has a populated primary key row
        db.streamDao().insertStreamsBatch(
            listOf(
                StreamEntity(
                    playlistId = playlistId,
                    streamId = 1001L,
                    categoryId = "1",
                    name = "Unrelated Local Channel",
                    streamType = "live"
                )
            )
        )

        val viewModel = MainViewModel(app)
        try {
            val missingProviderStreamId = 987654L
            val resolved = viewModel.resolveOrBuildStreamForTvCommand(
                RemotePlayCommand(
                    streamId = missingProviderStreamId.toString(),
                    streamName = "Transient TV Channel",
                    streamType = "live",
                    categoryId = "42",
                    containerExtension = "ts",
                    resumePositionMs = 15_000L
                )
            )

            assertNotNull("Fallback StreamEntity should be built for active playlist", resolved)
            val (streamEntity, playlistEntity) = resolved!!
            assertEquals(playlistId, playlistEntity.id)
            assertEquals(
                "Transient fallback StreamEntity must use Room primary key id == 0L",
                0L,
                streamEntity.id
            )
            assertEquals(
                "Transient fallback StreamEntity must preserve provider streamId",
                missingProviderStreamId,
                streamEntity.streamId
            )
            assertEquals("Transient TV Channel", streamEntity.name)
            assertEquals(15_000L, streamEntity.lastPositionMs)
        } finally {
            viewModel.onAppBackgrounded(isInSystemPip = false)
            viewModel.tvSyncManager.shutdown()
        }
    }

    @Test
    fun t020_lifecycleStopPolicyPausesWhenNotInPipAndPreservesDuringPipOrConfigChange() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = MainViewModel(app)
        try {
            // Verify pause decision matrix on ON_STOP
            assertTrue(
                "Normal backgrounding (no PiP, no config change) must pause playback",
                viewModel.shouldPauseOnStop(isInSystemPip = false, isChangingConfigurations = false)
            )
            assertFalse(
                "Active System PiP must preserve playback on ON_STOP",
                viewModel.shouldPauseOnStop(isInSystemPip = true, isChangingConfigurations = false)
            )
            assertFalse(
                "Configuration changes (rotation/fold) must preserve playback on ON_STOP",
                viewModel.shouldPauseOnStop(isInSystemPip = false, isChangingConfigurations = true)
            )
            assertFalse(
                "PiP + config change must preserve playback on ON_STOP",
                viewModel.shouldPauseOnStop(isInSystemPip = true, isChangingConfigurations = true)
            )

            // Foreground starts/keeps conditional live football polling active
            viewModel.onAppForegrounded(isTvEdition = false)
            assertTrue(
                "Conditional live polling should be active after onAppForegrounded",
                viewModel.isLivePollingActiveForTesting()
            )

            // Backgrounding cancels live football polling
            viewModel.onAppBackgrounded(isInSystemPip = false)
            assertFalse(
                "Conditional live polling must be canceled after onAppBackgrounded",
                viewModel.isLivePollingActiveForTesting()
            )
            assertFalse(
                "liveScoreSyncState.isPollingActive must be false when backgrounded",
                viewModel.liveScoreSyncState.value.isPollingActive
            )

            // Returning to foreground restarts conditional live football polling cleanly
            viewModel.onAppForegrounded(isTvEdition = false)
            assertTrue(
                "Conditional live polling must restart cleanly after returning to foreground",
                viewModel.isLivePollingActiveForTesting()
            )

            // Backgrounding even while in PiP cancels background football score polling
            viewModel.onAppBackgrounded(isInSystemPip = true)
            assertFalse(
                "Conditional live polling must stay suspended while backgrounded in PiP",
                viewModel.isLivePollingActiveForTesting()
            )
        } finally {
            viewModel.onAppBackgrounded(isInSystemPip = false)
            viewModel.tvSyncManager.shutdown()
        }
    }
}
