package com.example

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.repository.FootballMatch
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchStatus
import com.example.data.repository.MenaChannelMatchResult
import com.example.ui.home.BeinChannelMatcherBottomSheet
import com.example.ui.home.PhoneKickoffStreamPickerContent
import com.example.ui.home.buildPhoneStreamDisplayMetadata
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.viewmodel.BeinChannelMatcherState
import com.example.ui.viewmodel.MainViewModel
import com.example.util.SetPlayEdition
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class KickoffStreamPickerPh51Test {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun pl(id: Long = 1L, name: String = "Main IPTV") = PlaylistEntity(
        id = id, name = name, serverUrl = "https://iptv.example.test", username = "u", password = "p", isActive = true
    )

    private fun stream(id: Long, playlistId: Long = 1L, name: String = "AR | beIN Sports 1 FHD", fav: Boolean = false) =
        StreamEntity(id = id, playlistId = playlistId, streamId = id * 10L, categoryId = "1", name = name, streamType = "live", isFavorite = fav)

    private fun match(home: String = "Real Madrid", away: String = "Barcelona", ch: String = "beIN Sports 1 HD") = FootballMatch(
        matchId = "m_128", tournamentId = "laliga", tournamentName = "LaLiga", tournamentRegion = "Spain",
        stageOrRound = "Round 28", dayTab = MatchDayTab.TODAY, kickoffTimeFormatted = "20:00", kickoffDateFormatted = "Today",
        status = MatchStatus.LIVE, liveMinuteOrBadge = "62'", homeTeamId = "h1", homeTeamName = home, homeTeamBadge = "",
        homeScore = 1, awayTeamId = "a1", awayTeamName = away, awayTeamBadge = "", awayScore = 1,
        stadiumName = "Bernabeu", cityName = "Madrid", beinChannel = ch, beinChannelNumberHint = "1",
        fallbackMenaChannels = listOf("SSC 1 HD", "AD Sports 1")
    )

    private fun lookupResult(
        ch: String,
        favs: List<StreamEntity> = emptyList(),
        cands: List<StreamEntity> = emptyList(),
        provider: String = "beIN Sports",
        options: List<String> = listOf(ch),
        favOptions: Set<String> = if (favs.isNotEmpty()) setOf(ch) else emptySet()
    ) = MenaChannelMatchResult(favs, cands, ch, provider, false, options, favOptions)

    private fun withViewModel(block: (MainViewModel) -> Unit) {
        val vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>())
        try {
            block(vm)
        } finally {
            vm.dismissBeinChannelMatcher()
            vm.onAppBackgrounded(isInSystemPip = false)
            vm.tvSyncManager.shutdown()
        }
    }

    @Test
    fun singleFavorite_autoPlaysExactlyOnce_andMetadataStaysHonest() {
        val plain = buildPhoneStreamDisplayMetadata("beIN Sports News", "beIN Sports")
        assertNull(plain.qualityTag)
        assertNull(plain.regionTag)
        assertNull(plain.secondaryMetadataLine)

        val deduped = buildPhoneStreamDisplayMetadata("AR | beIN Sports 1 4K UHD", "beIN Sports")
        assertEquals("AR", deduped.regionTag)
        assertNull(deduped.qualityTag)

        withViewModel { vm ->
            val fav = stream(1L, name = "beIN Sports 1 4K", fav = true)
            vm.matcherActivePlaylistOverride = { pl(1L) }
            vm.matcherLookupExecutorOverride = { _, _, ch -> lookupResult(ch, favs = listOf(fav)) }
            val played = mutableListOf<StreamEntity>()
            vm.onWatchMatchOnBeinClicked(match(), "beIN Sports 1 HD") { played.add(it) }
            ShadowLooper.idleMainLooper()
            assertEquals(listOf(fav), played)
            assertNull(vm.beinChannelMatcherState.value)
        }
    }

    @Test
    fun playOnce_doesNotMutateFavorites_andSaveAndPlay_persistsBeforePlaybackAndPreventsDoubleActivation() {
        withViewModel { vm ->
            val cat1 = stream(10L, name = "beIN Sports 1 HD")
            val cat2 = stream(11L, name = "beIN Sports 1 FHD")
            vm.matcherActivePlaylistOverride = { pl(1L) }
            vm.matcherLookupExecutorOverride = { _, _, ch -> lookupResult(ch, cands = listOf(cat1, cat2)) }

            val events = mutableListOf<String>()
            vm.matcherPersistFavoriteOverride = { id, fav -> events.add("persist:$id:$fav") }
            vm.onWatchMatchOnBeinClicked(match(), "beIN Sports 1 HD") {}
            ShadowLooper.idleMainLooper()

            // Play once: zero favorite mutation + rapid double activation fires once
            vm.playStreamFromMatcherOnce(cat1) { events.add("play:${it.id}:fav=${it.isFavorite}") }
            vm.playStreamFromMatcherOnce(cat1) { events.add("play:${it.id}:fav=${it.isFavorite}") }
            ShadowLooper.idleMainLooper()
            assertEquals(listOf("play:10:fav=false"), events)
            assertNull(vm.beinChannelMatcherState.value)

            // Save & play: persists BEFORE playback; rapid second tap ignored while in-flight
            events.clear()
            val saveGate = CompletableDeferred<Unit>()
            vm.matcherPersistFavoriteOverride = { id, fav ->
                events.add("persist_start:$id:$fav")
                saveGate.await()
                events.add("persist_done:$id:$fav")
            }
            vm.onWatchMatchOnBeinClicked(match(), "beIN Sports 1 HD") {}
            ShadowLooper.idleMainLooper()

            vm.pinToFavoritesAndPlayStream(cat2) { events.add("play:${it.id}:fav=${it.isFavorite}") }
            vm.pinToFavoritesAndPlayStream(cat2) { events.add("play:${it.id}:fav=${it.isFavorite}") }
            ShadowLooper.idleMainLooper()
            assertEquals(11L, vm.beinChannelMatcherState.value?.savingStreamId)
            assertEquals(listOf("persist_start:11:true"), events)

            saveGate.complete(Unit)
            ShadowLooper.idleMainLooper()
            assertEquals(listOf("persist_start:11:true", "persist_done:11:true", "play:11:fav=true"), events)
            assertNull(vm.beinChannelMatcherState.value)
        }
    }

    @Test
    fun asyncIntegrity_delayedLookupA_dismissalDuringLookup_andPlaylistSwitchDuringLookup() {
        withViewModel { vm ->
            var activePlaylist: PlaylistEntity? = pl(1L)
            vm.matcherActivePlaylistOverride = { activePlaylist }

            // 1. Delayed lookup A followed by faster lookup B -> B wins; A never overwrites or autoplays
            val gateA = CompletableDeferred<MenaChannelMatchResult>()
            val gateB = CompletableDeferred<MenaChannelMatchResult>()
            vm.matcherLookupExecutorOverride = { _, _, ch -> if (ch.contains("beIN", ignoreCase = true)) gateA.await() else gateB.await() }
            val played = mutableListOf<StreamEntity>()
            vm.onWatchMatchOnBeinClicked(match(), "beIN Sports 1 HD") { played.add(it) }
            ShadowLooper.idleMainLooper()
            assertTrue(vm.beinChannelMatcherState.value?.isLoading == true)

            vm.selectMenaChannelOptionInMatcher("SSC 1 HD") { played.add(it) }
            ShadowLooper.idleMainLooper()
            gateB.complete(lookupResult("SSC 1 HD", favs = listOf(stream(20L, fav = true), stream(21L, fav = true)), provider = "SSC", options = listOf("beIN Sports 1 HD", "SSC 1 HD")))
            ShadowLooper.idleMainLooper()
            assertEquals("SSC 1 HD", vm.beinChannelMatcherState.value?.resolvedChannelLabel)

            gateA.complete(lookupResult("beIN Sports 1 HD", favs = listOf(stream(1L, fav = true)), options = listOf("beIN Sports 1 HD", "SSC 1 HD")))
            ShadowLooper.idleMainLooper()
            assertEquals("SSC 1 HD", vm.beinChannelMatcherState.value?.resolvedChannelLabel)
            assertTrue(played.isEmpty())

            // 2. Dismissal during lookup -> never autoplays or re-opens sheet
            val dismissGate = CompletableDeferred<MenaChannelMatchResult>()
            vm.matcherLookupExecutorOverride = { _, _, _ -> dismissGate.await() }
            vm.onWatchMatchOnBeinClicked(match(), "beIN Sports 1 HD") { played.add(it) }
            ShadowLooper.idleMainLooper()
            vm.dismissBeinChannelMatcher()
            dismissGate.complete(lookupResult("beIN Sports 1 HD", favs = listOf(stream(2L, fav = true))))
            ShadowLooper.idleMainLooper()
            assertNull(vm.beinChannelMatcherState.value)
            assertTrue(played.isEmpty())

            // 3. Playlist switch during lookup -> stale playlist 1 result rejected
            val switchGate = CompletableDeferred<MenaChannelMatchResult>()
            vm.matcherLookupExecutorOverride = { _, _, _ -> switchGate.await() }
            vm.onWatchMatchOnBeinClicked(match(), "beIN Sports 1 HD") { played.add(it) }
            ShadowLooper.idleMainLooper()
            activePlaylist = pl(2L, name = "Secondary IPTV")
            switchGate.complete(lookupResult("beIN Sports 1 HD", favs = listOf(stream(3L, playlistId = 1L, fav = true))))
            ShadowLooper.idleMainLooper()
            assertTrue(played.isEmpty())
            assertTrue(vm.beinChannelMatcherState.value?.favoriteMatchedStreams.isNullOrEmpty())
        }
    }

    @Test
    fun lookupAndSaveFailures_surfaceErrorsWithoutPlayback_andRetryRecovers() {
        withViewModel { vm ->
            vm.matcherActivePlaylistOverride = { pl(1L) }
            var failLookup = true
            val cat = stream(30L, name = "beIN Sports 1 HD")
            vm.matcherLookupExecutorOverride = { _, _, ch -> if (failLookup) error("network down") else lookupResult(ch, cands = listOf(cat)) }

            vm.onWatchMatchOnBeinClicked(match(), "beIN Sports 1 HD") {}
            ShadowLooper.idleMainLooper()
            assertNotNull(vm.beinChannelMatcherState.value?.lookupErrorMessage)
            assertFalse(vm.beinChannelMatcherState.value?.isLoading == true)

            failLookup = false
            vm.retryBeinChannelLookup()
            ShadowLooper.idleMainLooper()
            assertNull(vm.beinChannelMatcherState.value?.lookupErrorMessage)
            assertEquals(1, vm.beinChannelMatcherState.value?.livePlaylistCandidates?.size)

            var failSave = true
            vm.matcherPersistFavoriteOverride = { _, _ -> if (failSave) error("disk full") }
            val played = mutableListOf<StreamEntity>()
            vm.pinToFavoritesAndPlayStream(cat) { played.add(it) }
            ShadowLooper.idleMainLooper()
            assertTrue(played.isEmpty())
            assertNotNull(vm.beinChannelMatcherState.value?.saveErrorMessage)
            assertNull(vm.beinChannelMatcherState.value?.savingStreamId)

            failSave = false
            vm.pinToFavoritesAndPlayStream(cat) { played.add(it) }
            ShadowLooper.idleMainLooper()
            assertEquals(1, played.size)
            assertTrue(played.first().isFavorite)
            assertNull(vm.beinChannelMatcherState.value)
        }
    }

    @Test
    @Config(sdk = [33], qualifiers = "w412dp-h892dp-port")
    fun phoneUi_multiFavoritesSelectionAndPlayFirstFavorite() {
        val fav1 = stream(1L, name = "AR | beIN Sports 1 4K", fav = true)
        val fav2 = stream(2L, name = "AR | beIN Sports 1 FHD", fav = true)
        val played = mutableListOf<StreamEntity>()
        composeTestRule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                PhoneKickoffStreamPickerContent(
                    state = BeinChannelMatcherState(
                        match = match(), favoriteMatchedStreams = listOf(fav1, fav2), matchedStreams = listOf(fav1, fav2),
                        resolvedChannelLabel = "beIN Sports 1 HD",
                        availableMenaChannelOptions = listOf("beIN Sports 1 HD", "SSC 1 HD"),
                        optionsAvailableInFavorites = setOf("beIN Sports 1 HD")
                    ),
                    activePlaylist = pl(), onPlayStreamOnce = { played.add(it) }, onSaveAndPlayCatalogStream = {},
                    onSelectMenaChannelOption = {}, onRetryLookup = {}, onConnectPlaylist = {},
                    onOpenFavoritesScreen = {}, onDismiss = {}
                )
            }
        }
        composeTestRule.onNodeWithText("Choose a stream").assertIsDisplayed()
        composeTestRule.onNodeWithTag("phone_broadcaster_chip_0").assertIsSelected()
        composeTestRule.onNodeWithTag("phone_play_first_favorite_btn").performClick()
        composeTestRule.onNodeWithTag("bein_matched_stream_2").performClick()
        assertEquals(listOf(fav1, fav2), played)
    }

    @Test
    @Config(sdk = [33], qualifiers = "w320dp-h720dp-port")
    fun phoneUi_narrowRtlFontScale2x_catalogActionsStackAndAccessible() {
        val cat = stream(40L, name = "بي إن سبورتس 1 HD")
        var playOnceCount = 0
        var savePlayCount = 0
        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalReducedMotion provides true,
                LocalLayoutDirection provides LayoutDirection.Rtl,
                LocalDensity provides Density(density = 1f, fontScale = 2.0f)
            ) {
                PhoneKickoffStreamPickerContent(
                    state = BeinChannelMatcherState(
                        match = match(home = "الهلال", away = "النصر"), livePlaylistCandidates = listOf(cat),
                        resolvedChannelLabel = "SSC 1 HD", availableMenaChannelOptions = listOf("SSC 1 HD", "beIN Sports 1 HD"),
                        optionsAvailableInFavorites = setOf("beIN Sports 1 HD"),
                        saveErrorMessage = "Couldn't save this stream to Favorites."
                    ),
                    activePlaylist = pl(), onPlayStreamOnce = { playOnceCount++ }, onSaveAndPlayCatalogStream = { savePlayCount++ },
                    onSelectMenaChannelOption = {}, onRetryLookup = {}, onConnectPlaylist = {},
                    onOpenFavoritesScreen = {}, onDismiss = {}
                )
            }
        }
        val chipSem = composeTestRule.onNodeWithTag("phone_broadcaster_chip_0").fetchSemanticsNode()
        assertEquals(Role.Tab, chipSem.config.getOrNull(SemanticsProperties.Role))
        composeTestRule.onNodeWithTag("catalog_candidate_streams_list").performScrollToKey("save_error_banner")
        composeTestRule.onNodeWithTag("phone_stream_picker_save_error").assertExists()
        composeTestRule.onNodeWithTag("catalog_candidate_streams_list").performScrollToKey("cat_40")
        composeTestRule.onNodeWithTag("phone_catalog_play_once_btn_40").performClick()
        composeTestRule.onNodeWithTag("phone_catalog_save_and_play_btn_40").performClick()
        assertEquals(1, playOnceCount)
        assertEquals(1, savePlayCount)
    }

    @Test
    @Config(sdk = [33], qualifiers = "w412dp-h892dp-port")
    fun phoneUi_noPlaylist_unavailable_andLookupErrorRenderHonestActions() {
        var connectClicked = false
        var retryClicked = false
        var altSwitched: String? = null
        var activePl by mutableStateOf<PlaylistEntity?>(null)
        var uiState by mutableStateOf(BeinChannelMatcherState(match = match(), hasActivePlaylist = false, requiresAddToFavoritesPrompt = true))
        composeTestRule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                PhoneKickoffStreamPickerContent(
                    state = uiState, activePlaylist = activePl, onPlayStreamOnce = {}, onSaveAndPlayCatalogStream = {},
                    onSelectMenaChannelOption = { altSwitched = it }, onRetryLookup = { retryClicked = true },
                    onConnectPlaylist = { connectClicked = true }, onOpenFavoritesScreen = {}, onDismiss = {}
                )
            }
        }
        composeTestRule.onNodeWithTag("phone_stream_picker_no_playlist").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bein_sheet_connect_playlist_btn").performClick()
        assertTrue(connectClicked)

        activePl = pl()
        uiState = BeinChannelMatcherState(
            match = match(), hasActivePlaylist = true, resolvedChannelLabel = "beIN Sports 1 HD",
            availableMenaChannelOptions = listOf("beIN Sports 1 HD", "SSC 1 HD"), optionsAvailableInFavorites = setOf("SSC 1 HD")
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("phone_stream_picker_alt_favorite_state").assertIsDisplayed()
        composeTestRule.onNodeWithTag("phone_alt_favorite_broadcaster_btn").performClick()
        assertEquals("SSC 1 HD", altSwitched)

        uiState = uiState.copy(lookupErrorMessage = "Unable to search your playlist right now.")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("phone_stream_picker_error").assertIsDisplayed()
        composeTestRule.onNodeWithTag("phone_stream_picker_retry_btn").performClick()
        assertTrue(retryClicked)
    }

    @Test
    @Config(sdk = [33], qualifiers = "w1280dp-h720dp-land")
    fun tvMatcher_preservesDrawerPresentationAndWatchAndPinBehavior() {
        val cat = stream(50L, name = "AR | beIN Sports 1 FHD")
        val pinned = mutableListOf<StreamEntity>()
        composeTestRule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                BeinChannelMatcherBottomSheet(
                    state = BeinChannelMatcherState(match = match(), livePlaylistCandidates = listOf(cat), resolvedChannelLabel = "beIN Sports 1 HD"),
                    activePlaylist = pl(), activeEdition = SetPlayEdition.TV, onPlayMatchedFavoriteStream = {},
                    onWatchAndPinCatalogStream = { pinned.add(it) }, onSelectMenaChannelOption = {},
                    onConnectPlaylist = {}, onOpenFavoritesScreen = {}, onDismiss = {}
                )
            }
        }
        composeTestRule.onNodeWithTag("bein_channel_matcher_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithText("Press OK to Watch", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("phone_catalog_play_once_btn_50").assertDoesNotExist()
        composeTestRule.onNodeWithTag("catalog_candidate_stream_50").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf(cat), pinned)
    }
}
