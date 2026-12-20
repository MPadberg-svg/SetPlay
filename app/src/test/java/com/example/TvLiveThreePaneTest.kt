package com.example

import android.app.Application
import android.os.Looper
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent as ComposeKeyEvent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.CategoryEntity
import com.example.data.model.CategoryWithCount
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.sync.SyncTelemetry
import com.example.ui.livetv.LiveTvQuickBucket
import com.example.ui.livetv.LiveTvScreen
import com.example.ui.livetv.LiveTvViewModel
import com.example.ui.livetv.TvLiveThreePaneLayout
import com.example.ui.livetv.resolveDirectChannelNumberJump
import com.example.ui.theme.MyApplicationTheme
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-land")
class TvLiveThreePaneTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var application: Application

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        EditionResolver.runtimeEditionOverride = SetPlayEdition.TV
    }

    @After
    fun tearDown() {
        EditionResolver.runtimeEditionOverride = null
    }

    private fun sampleChannel(
        id: Long,
        streamId: Long,
        name: String,
        isFavorite: Boolean = false,
        tvArchive: Int = 0,
        tvArchiveDuration: Int = 0
    ): StreamEntity = StreamEntity(
        id = id,
        playlistId = 1L,
        streamId = streamId,
        categoryId = "cat_sports",
        name = name,
        streamType = "live",
        isFavorite = isFavorite,
        tvArchive = tvArchive,
        tvArchiveDuration = tvArchiveDuration
    )

    @Test
    fun t007_directChannelNumberJumpResolvesValidOneBasedIndicesAndRejectsOutOfBounds() {
        val channels = listOf(
            sampleChannel(1L, 101L, "beIN Sports 1 4K UHD"),
            sampleChannel(2L, 102L, "beIN Sports 2 FHD"),
            sampleChannel(3L, 103L, "Sky Sports Premier League HD")
        )

        // Valid 1-based numbers resolve to 0-based indices
        assertEquals(0, resolveDirectChannelNumberJump("1", channels))
        assertEquals(1, resolveDirectChannelNumberJump("2", channels))
        assertEquals(2, resolveDirectChannelNumberJump("3", channels))
        assertEquals(1, resolveDirectChannelNumberJump("002", channels))
        assertEquals(0, resolveDirectChannelNumberJump(" 1 ", channels))

        // Invalid, zero, negative, non-numeric, empty, or out-of-bounds return null
        assertNull(resolveDirectChannelNumberJump("0", channels))
        assertNull(resolveDirectChannelNumberJump("-1", channels))
        assertNull(resolveDirectChannelNumberJump("4", channels))
        assertNull(resolveDirectChannelNumberJump("10000", channels))
        assertNull(resolveDirectChannelNumberJump("abc", channels))
        assertNull(resolveDirectChannelNumberJump("", channels))
        assertNull(resolveDirectChannelNumberJump("1", emptyList()))
    }

    @Test
    fun t007_tvLiveThreePaneRendersCategoriesChannelsAndInfoPreviewSimultaneously() {
        val viewModel = LiveTvViewModel(application)
        val playlist = PlaylistEntity(
            id = 1L,
            name = "SetPlay Sports TV",
            serverUrl = "http://tv.example.com",
            username = "demo",
            password = "secret",
            channelCount = 2
        )
        val sportsCat = CategoryWithCount(
            categoryId = "cat_sports",
            categoryName = "AR | Sports VIP",
            type = "LIVE",
            isLocked = false,
            streamCount = 2
        )
        val channels = listOf(
            sampleChannel(
                id = 10L,
                streamId = 101L,
                name = "AR | beIN Sports 1 4K UHD HEVC",
                isFavorite = true,
                tvArchive = 1,
                tvArchiveDuration = 7
            ),
            sampleChannel(
                id = 11L,
                streamId = 102L,
                name = "UK | Sky Sports Main Event FHD",
                isFavorite = false
            )
        )

        composeRule.setContent {
            MyApplicationTheme {
                TvLiveThreePaneLayout(
                    viewModel = viewModel,
                    activePlaylist = playlist,
                    categories = listOf(sportsCat),
                    selectedCategory = sportsCat,
                    activeQuickBucket = LiveTvQuickBucket.CATEGORY,
                    focusedChannelId = 101L,
                    channels = channels,
                    currentLimit = LiveTvViewModel.PAGE_SIZE,
                    isRefreshing = false,
                    liveSyncTelemetry = SyncTelemetry(sectionType = "LIVE"),
                    isParentalUnlocked = false,
                    onRequestUnlockCategory = null,
                    onChannelClick = {},
                    modifier = Modifier.size(1280.dp, 720.dp)
                )
            }
        }

        composeRule.waitForIdle()

        // All 3 panes are rendered simultaneously
        composeRule.onNodeWithTag("tv_live_three_pane").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_live_pane_categories").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_live_pane_channels").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_live_pane_preview").assertIsDisplayed()

        // Pane 1 pinned buckets + category
        composeRule.onNodeWithTag("tv_live_bucket_favorites").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_live_bucket_recent").assertIsDisplayed()
        composeRule.onNodeWithTag("category_card_cat_sports").assertIsDisplayed()

        // Pane 2 virtualized channel rows
        composeRule.onNodeWithTag("tv_channel_row_101").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_channel_row_102").assertIsDisplayed()

        // Pane 3 live channel info preview metadata & remote hints
        composeRule.onNodeWithText("HEVC").assertIsDisplayed()
        composeRule.onNodeWithText("7d Archive").assertIsDisplayed()
        composeRule.onNodeWithText("OK: Watch · Hold OK: Options · 0-9: Jump · Search: Bouquets").assertIsDisplayed()
    }

    @Test
    fun t007_tvLiveLongPressContextDrawerOpensAndTogglesFavoriteWithoutLosingScreen() {
        val db = StreamVaultDatabase.getInstance(application)
        val playlistId = runBlocking {
            val pid = db.playlistDao().insertPlaylist(
                PlaylistEntity(
                    name = "TV Test Server",
                    serverUrl = "http://live.example.com",
                    username = "tvuser",
                    password = "tvpass",
                    isActive = true,
                    channelCount = 1
                )
            )
            db.playlistDao().setActivePlaylist(pid)
            db.categoryDao().insertCategories(
                listOf(
                    CategoryEntity(
                        playlistId = pid,
                        categoryId = "cat_tv_sports",
                        categoryName = "Sports Live",
                        type = "LIVE",
                        isLocked = false
                    )
                )
            )
            db.streamDao().insertStreamsBatch(
                listOf(
                    StreamEntity(
                        playlistId = pid,
                        streamId = 777L,
                        categoryId = "cat_tv_sports",
                        name = "beIN Sports Premium 1 FHD",
                        streamType = "live",
                        isFavorite = false,
                        tvArchive = 1,
                        tvArchiveDuration = 3
                    )
                )
            )
            pid
        }

        val activePlaylist = runBlocking { db.playlistDao().getActivePlaylistOnce()!! }
        val seededStream = runBlocking {
            db.streamDao().getStreamsByCategoryOnce(playlistId, "live", "cat_tv_sports").first()
        }
        val viewModel = LiveTvViewModel(application)
        val category = CategoryWithCount(
            categoryId = "cat_tv_sports",
            categoryName = "Sports Live",
            type = "LIVE",
            isLocked = false,
            streamCount = 1
        )
        viewModel.selectCategory(category)

        var currentChannels by mutableStateOf(listOf(seededStream))

        composeRule.setContent {
            MyApplicationTheme {
                TvLiveThreePaneLayout(
                    viewModel = viewModel,
                    activePlaylist = activePlaylist,
                    categories = listOf(category),
                    selectedCategory = category,
                    activeQuickBucket = LiveTvQuickBucket.CATEGORY,
                    focusedChannelId = 777L,
                    channels = currentChannels,
                    currentLimit = LiveTvViewModel.PAGE_SIZE,
                    isRefreshing = false,
                    liveSyncTelemetry = SyncTelemetry(sectionType = "LIVE"),
                    isParentalUnlocked = false,
                    onRequestUnlockCategory = null,
                    onChannelClick = {},
                    modifier = Modifier.size(1280.dp, 720.dp)
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv_channel_row_777").assertIsDisplayed().requestFocus()
        composeRule.waitForIdle()

        // Simulate Hold-OK (long-press D-Pad Center with repeatCount >= 3)
        val longPressEvent = ComposeKeyEvent(
            KeyEvent(0L, 600L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 3)
        )
        composeRule.onNodeWithTag("tv_channel_row_777").performKeyPress(longPressEvent)
        composeRule.waitForIdle()

        // Verify TvRightSideDrawer opened with all 3 quick actions while 3-pane screen remains mounted
        composeRule.onNodeWithTag("tv_right_side_drawer").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_drawer_watch_now").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_drawer_toggle_fav").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_drawer_refresh_live").assertIsDisplayed()
        composeRule.onNodeWithText("Add to Favorites").assertIsDisplayed()

        // Toggle Favorite inside drawer
        composeRule.onNodeWithTag("tv_drawer_toggle_fav").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        // Wait for async Room write while pumping Robolectric Main Looper & Compose clock (CI-safe 5s deadline)
        var persistedFav = false
        val deadlineMs = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadlineMs) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
            persistedFav = runBlocking {
                db.streamDao().getStreamsByCategoryOnce(playlistId, "live", "cat_tv_sports")
                    .firstOrNull { it.streamId == 777L }?.isFavorite == true
            }
            if (persistedFav) {
                currentChannels = currentChannels.map { it.copy(isFavorite = true) }
                break
            }
            Thread.sleep(50L)
        }
        assertTrue("Favorite toggle inside TV context drawer must persist to Room", persistedFav)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Remove Favorite").assertIsDisplayed()

        // Dismiss drawer via Back button and confirm 3-pane Live TV screen stays intact
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv_right_side_drawer").assertDoesNotExist()
        composeRule.onNodeWithTag("tv_live_three_pane").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_channel_row_777").assertIsDisplayed()

        // Confirm focus and bucket state remained intact throughout drawer interaction
        assertEquals(777L, viewModel.focusedChannelId.value)
        assertEquals(LiveTvQuickBucket.CATEGORY, viewModel.activeQuickBucket.value)
    }
}
