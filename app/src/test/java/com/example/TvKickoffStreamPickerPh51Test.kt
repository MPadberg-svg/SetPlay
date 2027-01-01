package com.example

import android.app.Application
import android.view.KeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEvent as ComposeKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.repository.FootballMatch
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchStatus
import com.example.data.repository.MenaChannelMatchResult
import com.example.ui.home.TvKickoffStreamPicker
import com.example.ui.home.resolveTvStreamActionLayoutStacked
import com.example.ui.home.resolveTvStreamPickerFocusStreamId
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.tvFocusableAction
import com.example.ui.viewmodel.BeinChannelMatcherState
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h720dp-land")
class TvKickoffStreamPickerPh51Test {

    @get:Rule
    val composeRule = createComposeRule()

    private fun pl(id: Long = 1L) = PlaylistEntity(
        id = id, name = "Main IPTV", serverUrl = "https://iptv.example.test",
        username = "u", password = "p", isActive = true
    )

    private fun stream(id: Long, name: String = "AR | beIN Sports 1 FHD", fav: Boolean = false) = StreamEntity(
        id = id, playlistId = 1L, streamId = id * 10L, categoryId = "1",
        name = name, streamType = "live", isFavorite = fav
    )

    private fun match(home: String = "Real Madrid", away: String = "Barcelona", ch: String = "beIN Sports 1 HD") = FootballMatch(
        matchId = "tv_130", tournamentId = "laliga", tournamentName = "LaLiga", tournamentRegion = "Spain",
        stageOrRound = "Round 28", dayTab = MatchDayTab.TODAY, kickoffTimeFormatted = "20:00",
        kickoffDateFormatted = "Today", status = MatchStatus.LIVE, liveMinuteOrBadge = "62'",
        homeTeamId = "h1", homeTeamName = home, homeTeamBadge = "", homeScore = 1,
        awayTeamId = "a1", awayTeamName = away, awayTeamBadge = "", awayScore = 1,
        stadiumName = "Bernabeu", cityName = "Madrid", beinChannel = ch, beinChannelNumberHint = "1",
        fallbackMenaChannels = listOf("SSC 1 HD")
    )

    private fun lookupResult(
        ch: String,
        favs: List<StreamEntity> = emptyList(),
        cands: List<StreamEntity> = emptyList(),
        options: List<String> = listOf("beIN Sports 1 HD", "SSC 1 HD"),
        favOptions: Set<String> = if (favs.isNotEmpty()) setOf(ch) else emptySet()
    ) = MenaChannelMatchResult(favs, cands, ch, "beIN Sports", false, options, favOptions)

    private fun withViewModel(block: (MainViewModel) -> Unit) {
        val vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>())
        try { block(vm) } finally {
            vm.dismissBeinChannelMatcher()
            vm.onAppBackgrounded(isInSystemPip = false)
            vm.tvSyncManager.shutdown()
        }
    }

    @Test
    fun playOnce_zeroFavoriteMutation_andSaveAndPlay_persistsOnceBeforePlayback() {
        withViewModel { vm ->
            val cat1 = stream(10L, "AR | beIN Sports 1 HD")
            val cat2 = stream(11L, "AR | beIN Sports 1 4K")
            val events = mutableListOf<String>()
            val saveGate = CompletableDeferred<Unit>()
            vm.matcherActivePlaylistOverride = { pl(1L) }
            vm.matcherLookupExecutorOverride = { _, _, ch -> lookupResult(ch, cands = listOf(cat1, cat2)) }
            vm.matcherPersistFavoriteOverride = { id, fav ->
                events.add("persist_start:$id:$fav")
                saveGate.await()
                events.add("persist_done:$id:$fav")
            }
            vm.onWatchMatchOnBeinClicked(match(), "beIN Sports 1 HD") {}
            ShadowLooper.idleMainLooper()

            composeRule.setContent {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    MyApplicationTheme {
                        val st by vm.beinChannelMatcherState.collectAsState()
                        st?.let {
                            TvKickoffStreamPicker(
                                state = it, activePlaylist = pl(1L),
                                onPlayStreamOnce = { s -> vm.playStreamFromMatcherOnce(s) { p -> events.add("play:${p.id}:fav=${p.isFavorite}") } },
                                onSaveAndPlayCatalogStream = { s -> vm.pinToFavoritesAndPlayStream(s) { p -> events.add("play:${p.id}:fav=${p.isFavorite}") } },
                                onSelectMenaChannelOption = { ch -> vm.selectMenaChannelOptionInMatcher(ch) {} },
                                onRetryLookup = { vm.retryBeinChannelLookup {} },
                                onConnectPlaylist = {}, onOpenFavoritesScreen = {}, onDismiss = { vm.dismissBeinChannelMatcher() }
                            )
                        }
                    }
                }
            }

            composeRule.waitForIdle()
            composeRule.onNodeWithTag("catalog_candidate_stream_10").assertHasNoClickAction()
            composeRule.onNodeWithTag("tv_catalog_play_once_btn_10").assertIsDisplayed().assertIsFocused()
            composeRule.onNodeWithTag("tv_catalog_play_once_btn_10").performSemanticsAction(SemanticsActions.OnClick)
            ShadowLooper.idleMainLooper()
            assertEquals(listOf("play:10:fav=false"), events)

            // Reopen and test Save & play persists BEFORE playback
            events.clear()
            vm.onWatchMatchOnBeinClicked(match(), "beIN Sports 1 HD") {}
            ShadowLooper.idleMainLooper()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("watch_and_pin_btn_11").performSemanticsAction(SemanticsActions.OnClick)
            composeRule.onNodeWithTag("watch_and_pin_btn_11").performSemanticsAction(SemanticsActions.OnClick)
            ShadowLooper.idleMainLooper()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Saving...").assertIsDisplayed()
            assertEquals(listOf("persist_start:11:true"), events)

            saveGate.complete(Unit)
            ShadowLooper.idleMainLooper()
            assertEquals(listOf("persist_start:11:true", "persist_done:11:true", "play:11:fav=true"), events)
        }
    }

    @Test
    fun persistenceFailure_preventsPlayback_andAllowsPlayOnceRecovery() {
        withViewModel { vm ->
            val cat = stream(20L, "beIN Sports 1 FHD")
            val played = mutableListOf<StreamEntity>()
            vm.matcherActivePlaylistOverride = { pl(1L) }
            vm.matcherLookupExecutorOverride = { _, _, ch -> lookupResult(ch, cands = listOf(cat)) }
            vm.matcherPersistFavoriteOverride = { _, _ -> error("db write failed") }
            vm.onWatchMatchOnBeinClicked(match(), "beIN Sports 1 HD") {}
            ShadowLooper.idleMainLooper()

            composeRule.setContent {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    MyApplicationTheme {
                        val st by vm.beinChannelMatcherState.collectAsState()
                        st?.let {
                            TvKickoffStreamPicker(
                                state = it, activePlaylist = pl(1L),
                                onPlayStreamOnce = { s -> vm.playStreamFromMatcherOnce(s) { p -> played.add(p) } },
                                onSaveAndPlayCatalogStream = { s -> vm.pinToFavoritesAndPlayStream(s) { p -> played.add(p) } },
                                onSelectMenaChannelOption = {}, onRetryLookup = {},
                                onConnectPlaylist = {}, onOpenFavoritesScreen = {},
                                onDismiss = { vm.dismissBeinChannelMatcher() }
                            )
                        }
                    }
                }
            }

            composeRule.waitForIdle()
            composeRule.onNodeWithTag("watch_and_pin_btn_20").performSemanticsAction(SemanticsActions.OnClick)
            ShadowLooper.idleMainLooper()
            composeRule.waitForIdle()

            assertTrue(played.isEmpty())
            composeRule.onNodeWithTag("tv_stream_picker_save_error").assertIsDisplayed()

            composeRule.onNodeWithTag("tv_catalog_play_once_btn_20").performSemanticsAction(SemanticsActions.OnClick)
            ShadowLooper.idleMainLooper()
            assertEquals(listOf(cat), played)
        }
    }

    @Test
    fun multipleFavorites_precedenceRapidOkAndHeldKeyRelease_staySingleDispatch() {
        val fav1 = stream(1L, "beIN Sports 1 4K", fav = true)
        val fav2 = stream(2L, "beIN Sports 1 HD", fav = true)
        val played = mutableListOf<StreamEntity>()

        composeRule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                MyApplicationTheme {
                    TvKickoffStreamPicker(
                        state = BeinChannelMatcherState(
                            match = match(), favoriteMatchedStreams = listOf(fav1, fav2),
                            livePlaylistCandidates = listOf(stream(99L, "Catalog Only")),
                            resolvedChannelLabel = "beIN Sports 1 HD"
                        ),
                        activePlaylist = pl(1L), onPlayStreamOnce = { played.add(it) },
                        onSaveAndPlayCatalogStream = { error("Must not save from Favorites") },
                        onSelectMenaChannelOption = {}, onRetryLookup = {},
                        onConnectPlaylist = {}, onOpenFavoritesScreen = {}, onDismiss = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorite_matched_streams_list").assertIsDisplayed()
        composeRule.onNodeWithTag("catalog_candidate_streams_list").assertDoesNotExist()
        val row1 = composeRule.onNodeWithTag("bein_matched_stream_1")
        row1.assertIsDisplayed().assertIsFocused()
        composeRule.onNodeWithText("Press OK to Watch", substring = true).assertIsDisplayed()

        // Orphaned KeyUp and held-OK release must never double-dispatch; rapid short OK fires only once
        row1.performKeyPress(ComposeKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)))
        row1.performKeyPress(ComposeKeyEvent(KeyEvent(100L, 100L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0)))
        row1.performKeyPress(ComposeKeyEvent(KeyEvent(100L, 150L, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0)))
        row1.performKeyPress(ComposeKeyEvent(KeyEvent(200L, 200L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0)))
        row1.performKeyPress(ComposeKeyEvent(KeyEvent(200L, 760L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 3)))
        row1.performKeyPress(ComposeKeyEvent(KeyEvent(200L, 820L, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0)))
        composeRule.waitForIdle()
        assertEquals(listOf(fav1), played)
    }

    @Test
    fun siblingDpadTraversal_andBroadcasterSwitchingAndDismissalDuringPendingOps() {
        withViewModel { vm ->
            val gateA = CompletableDeferred<MenaChannelMatchResult>()
            val gateB = CompletableDeferred<MenaChannelMatchResult>()
            val played = mutableListOf<StreamEntity>()
            vm.matcherActivePlaylistOverride = { pl(1L) }
            vm.matcherLookupExecutorOverride = { _, _, ch -> if (ch.contains("beIN", true)) gateA.await() else gateB.await() }
            vm.onWatchMatchOnBeinClicked(match(), "beIN Sports 1 HD") { played.add(it) }
            ShadowLooper.idleMainLooper()

            composeRule.setContent {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    MyApplicationTheme {
                        val st by vm.beinChannelMatcherState.collectAsState()
                        st?.let {
                            TvKickoffStreamPicker(
                                state = it, activePlaylist = pl(1L),
                                onPlayStreamOnce = { s -> vm.playStreamFromMatcherOnce(s) { p -> played.add(p) } },
                                onSaveAndPlayCatalogStream = { s -> vm.pinToFavoritesAndPlayStream(s) { p -> played.add(p) } },
                                onSelectMenaChannelOption = { ch -> vm.selectMenaChannelOptionInMatcher(ch) { p -> played.add(p) } },
                                onRetryLookup = { vm.retryBeinChannelLookup { p -> played.add(p) } },
                                onConnectPlaylist = {}, onOpenFavoritesScreen = {},
                                onDismiss = { vm.dismissBeinChannelMatcher() }
                            )
                        }
                    }
                }
            }

            composeRule.waitForIdle()
            composeRule.onNodeWithTag("tv_stream_picker_loading").assertIsDisplayed()
            composeRule.onNodeWithTag("tv_broadcaster_chip_1").performSemanticsAction(SemanticsActions.OnClick)
            ShadowLooper.idleMainLooper()

            val s1 = stream(31L, "SSC 1 HD")
            val s2 = stream(32L, "SSC 1 FHD")
            gateB.complete(lookupResult("SSC 1 HD", cands = listOf(s1, s2)))
            ShadowLooper.idleMainLooper()
            gateA.complete(lookupResult("beIN Sports 1 HD", favs = listOf(stream(1L, fav = true))))
            ShadowLooper.idleMainLooper()
            composeRule.waitForIdle()

            assertTrue(played.isEmpty())
            composeRule.onNodeWithTag("tv_broadcaster_chip_1").assertIsSelected()
            composeRule.onNodeWithTag("tv_catalog_play_once_btn_31").assertIsFocused()
            composeRule.onNodeWithTag("tv_catalog_play_once_btn_31")
                .performKeyPress(ComposeKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("watch_and_pin_btn_31").assertIsFocused()
            composeRule.onNodeWithTag("watch_and_pin_btn_31")
                .performKeyPress(ComposeKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("watch_and_pin_btn_32").assertIsFocused()

            // Dismissal cancels pending save cleanly so playback never fires
            val pendingSave = CompletableDeferred<Unit>()
            vm.matcherPersistFavoriteOverride = { _, _ -> pendingSave.await() }
            composeRule.onNodeWithTag("watch_and_pin_btn_32").performSemanticsAction(SemanticsActions.OnClick)
            ShadowLooper.idleMainLooper()
            composeRule.onNodeWithTag("tv_right_side_drawer_close_btn").performSemanticsAction(SemanticsActions.OnClick)
            ShadowLooper.idleMainLooper()
            pendingSave.complete(Unit)
            ShadowLooper.idleMainLooper()
            assertNull(vm.beinChannelMatcherState.value)
            assertTrue(played.isEmpty())
        }
    }

    @Test
    fun operationalStates_rtlLargeFontFocusRestoration_andPhoneTvIsolation() {
        assertTrue(resolveTvStreamActionLayoutStacked(340.dp, 1.0f))
        assertTrue(resolveTvStreamActionLayoutStacked(460.dp, 1.8f))
        assertFalse(resolveTvStreamActionLayoutStacked(460.dp, 1.0f))
        assertEquals(22L, resolveTvStreamPickerFocusStreamId(22L, listOf(10L, 22L)))
        assertEquals(10L, resolveTvStreamPickerFocusStreamId(99L, listOf(10L, 22L)))

        var uiState by mutableStateOf(BeinChannelMatcherState(match = match(), hasActivePlaylist = false, resolvedChannelLabel = "beIN Sports 1 HD"))
        var playlist by mutableStateOf<PlaylistEntity?>(null)
        var drawerOpen by mutableStateOf(true)
        var connected = false; var retried = false; var altSwitched: String? = null

        composeRule.setContent {
            CompositionLocalProvider(
                LocalReducedMotion provides true,
                LocalDensity provides Density(1f, fontScale = 1.8f),
                LocalLayoutDirection provides LayoutDirection.Rtl
            ) {
                MyApplicationTheme {
                    val anchorRequester = remember { FocusRequester() }
                    Box(modifier = Modifier.size(1280.dp, 720.dp)) {
                        Text("Origin Fixture", modifier = Modifier.focusRequester(anchorRequester).tvFocusableAction(onClick = {}).testTag("origin_fixture"))
                        if (drawerOpen) {
                            TvKickoffStreamPicker(
                                state = uiState, activePlaylist = playlist,
                                onPlayStreamOnce = {}, onSaveAndPlayCatalogStream = {},
                                onSelectMenaChannelOption = { altSwitched = it }, onRetryLookup = { retried = true },
                                onConnectPlaylist = { connected = true }, onOpenFavoritesScreen = {},
                                onDismiss = { drawerOpen = false }, restoreFocusRequester = anchorRequester
                            )
                        }
                    }
                }
            }
        }

        // Missing playlist
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv_right_side_drawer").assertIsDisplayed()
        composeRule.onNodeWithTag("bein_sheet_connect_playlist_btn").performSemanticsAction(SemanticsActions.OnClick)
        assertTrue(connected)

        // Lookup error + retry
        playlist = pl(1L)
        uiState = uiState.copy(hasActivePlaylist = true, lookupErrorMessage = "Network offline")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv_stream_picker_error").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_stream_picker_retry_btn").performSemanticsAction(SemanticsActions.OnClick)
        assertTrue(retried)

        // Empty with alternative favorite broadcaster
        uiState = uiState.copy(lookupErrorMessage = null, optionsAvailableInFavorites = setOf("SSC 1 HD"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("add_channel_to_favorites_prompt_card").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_alt_favorite_broadcaster_btn").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals("SSC 1 HD", altSwitched)

        // Long RTL Arabic/Latin stream with stacked actions + Phone tag isolation + focus restoration on dismiss
        uiState = uiState.copy(livePlaylistCandidates = listOf(stream(70L, "العربية | beIN Sports 1 Premium Ultra Long Stream Title 4K")))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv_catalog_play_once_btn_70").assertIsDisplayed()
        composeRule.onNodeWithTag("watch_and_pin_btn_70").assertIsDisplayed()
        composeRule.onNodeWithTag("phone_catalog_play_once_btn_70").assertDoesNotExist()

        composeRule.onNodeWithTag("tv_right_side_drawer_close_btn").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("origin_fixture").assertIsFocused()
    }
}
