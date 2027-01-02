package com.example

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.repository.FootballMatch
import com.example.data.repository.LeagueStandingRow
import com.example.data.repository.MatchCenterEnricher
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchLineupsData
import com.example.data.repository.MatchStatus
import com.example.data.repository.MenaChannelMatchResult
import com.example.data.repository.ProviderPercentageUnit
import com.example.data.repository.SeasonTimeMode
import com.example.data.repository.StandingsDisplayMode
import com.example.data.repository.StandingsProjectionEligibility
import com.example.data.repository.UserZoneRegistry
import com.example.ui.home.FlashscoreMatchCard
import com.example.ui.home.KickoffUiPreferences
import com.example.ui.home.PhoneKickoffStreamPickerContent
import com.example.ui.home.TvKickoffStreamPicker
import com.example.ui.home.TvMatchBroadcasterPickerDrawer
import com.example.ui.home.TvWidescreenMatchGridCard
import com.example.ui.home.resolveTvBroadcasterOptions
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.viewmodel.MainViewModel
import com.example.util.EditionResolver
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
import okhttp3.OkHttpClient
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h720dp-land")
class KickoffIntegrationPh51Test {

    @get:Rule
    val composeRule = createComposeRule()

    private fun playlist(id: Long = 1L, name: String = "Main IPTV") = PlaylistEntity(
        id = id, name = name, serverUrl = "https://iptv.example.test", username = "u", password = "p", isActive = true
    )

    private fun stream(id: Long, playlistId: Long = 1L, name: String = "AR | SSC 1 FHD", isFavorite: Boolean = false, isLocked: Boolean = false) =
        StreamEntity(id = id, playlistId = playlistId, streamId = id * 10L, categoryId = "1", name = name, streamType = "live", isFavorite = isFavorite, isLocked = isLocked)

    private fun sampleMatch(
        matchId: String = "int_m1",
        status: MatchStatus = MatchStatus.LIVE,
        homeScore: Int? = 2,
        awayScore: Int? = 1,
        minute: String = "64'",
        beinChannel: String = "beIN Sports 1 HD",
        fallbackChannels: List<String> = listOf("SSC 1 HD", "beIN Sports 1 HD")
    ) = FootballMatch(
        matchId = matchId, tournamentId = "saudi_pro", tournamentName = "Saudi Pro League",
        tournamentRegion = "Saudi Arabia", stageOrRound = "Round 24", dayTab = MatchDayTab.TODAY,
        kickoffTimeFormatted = "20:00", kickoffDateFormatted = "Today", status = status,
        liveMinuteOrBadge = minute, homeTeamId = "h1", homeTeamName = "Al Hilal", homeTeamBadge = "",
        homeScore = homeScore, awayTeamId = "a1", awayTeamName = "Al Nassr", awayTeamBadge = "",
        awayScore = awayScore, stadiumName = "Kingdom Arena", cityName = "Riyadh",
        beinChannel = beinChannel, beinChannelNumberHint = "1", fallbackMenaChannels = fallbackChannels
    )

    private fun withMainViewModel(edition: SetPlayEdition, block: (MainViewModel) -> Unit) {
        val previous = EditionResolver.runtimeEditionOverride
        EditionResolver.runtimeEditionOverride = edition
        val vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>())
        try {
            block(vm)
        } finally {
            vm.dismissBeinChannelMatcher()
            vm.onAppBackgrounded(false)
            vm.tvSyncManager.shutdown()
            vm.matcherActivePlaylistOverride = null
            vm.matcherLookupExecutorOverride = null
            vm.matcherPersistFavoriteOverride = null
            EditionResolver.runtimeEditionOverride = previous
        }
    }

    @Test
    fun tvEndToEnd_broadcasterDrawerToViewModelToTvStreamPicker_saveAndPlayAndDismissCancel() {
        withMainViewModel(SetPlayEdition.TV) { vm ->
            val pl = playlist(1L)
            val catalogStream = stream(id = 42L, playlistId = 1L, name = "AR | SSC 1 FHD", isFavorite = false)
            val match = sampleMatch()
            val events = mutableListOf<String>()
            val pendingLookup = CompletableDeferred<MenaChannelMatchResult>()
            var lookupCalls = 0
            var showBroadcasterDrawer by mutableStateOf(true)

            vm.matcherActivePlaylistOverride = { pl }
            vm.matcherLookupExecutorOverride = { _, _, channel ->
                lookupCalls++
                if (lookupCalls == 1) {
                    MenaChannelMatchResult(
                        emptyList(), listOf(catalogStream), channel, "SSC Sports", false,
                        listOf("beIN Sports 1 HD", "SSC 1 HD"), emptySet()
                    )
                } else {
                    pendingLookup.await()
                }
            }
            vm.matcherPersistFavoriteOverride = { id, fav -> events += "persist:$id:$fav" }

            composeRule.setContent {
                val matcherState by vm.beinChannelMatcherState.collectAsState()
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    if (showBroadcasterDrawer) {
                        TvMatchBroadcasterPickerDrawer(
                            match = match,
                            restoreFocusRequester = null,
                            onSelectChannel = { chosen ->
                                showBroadcasterDrawer = false
                                vm.onWatchMatchOnBeinClicked(match, chosen) { s -> events += "play:${s.id}" }
                            },
                            onDismiss = { showBroadcasterDrawer = false }
                        )
                    }
                    matcherState?.let { st ->
                        TvKickoffStreamPicker(
                            state = st,
                            activePlaylist = pl,
                            onPlayStreamOnce = { s -> vm.playStreamFromMatcherOnce(s) { p -> events += "playOnce:${p.id}" } },
                            onSaveAndPlayCatalogStream = { s -> vm.pinToFavoritesAndPlayStream(s) { p -> events += "savePlay:${p.id}" } },
                            onSelectMenaChannelOption = { ch -> vm.selectMenaChannelOptionInMatcher(ch) { p -> events += "auto:${p.id}" } },
                            onRetryLookup = {},
                            onConnectPlaylist = {},
                            onOpenFavoritesScreen = {},
                            onDismiss = { vm.dismissBeinChannelMatcher() }
                        )
                    }
                }
            }

            composeRule.onNodeWithTag("tv_picker_channel_1").performSemanticsAction(SemanticsActions.OnClick)
            ShadowLooper.idleMainLooper()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bein_channel_matcher_sheet").assertIsDisplayed()

            composeRule.onNodeWithTag("watch_and_pin_btn_42").performSemanticsAction(SemanticsActions.OnClick)
            ShadowLooper.idleMainLooper()
            composeRule.waitForIdle()
            assertEquals(listOf("persist:42:true", "savePlay:42"), events)
            assertNull(vm.beinChannelMatcherState.value)

            vm.onWatchMatchOnBeinClicked(match, "beIN Sports 1 HD") { s -> events += "late:${s.id}" }
            ShadowLooper.idleMainLooper()
            vm.dismissBeinChannelMatcher()
            pendingLookup.complete(
                MenaChannelMatchResult(
                    listOf(stream(99L, 1L, "beIN Sports 1 HD", isFavorite = true)), emptyList(),
                    "beIN Sports 1 HD", "beIN Sports", false, listOf("beIN Sports 1 HD"), setOf("beIN Sports 1 HD")
                )
            )
            ShadowLooper.idleMainLooper()
            assertEquals(listOf("persist:42:true", "savePlay:42"), events)
        }
    }

    @Test
    fun phoneEndToEnd_viewModelToPhoneStreamPicker_parentalLockGateBlocksLockedAndPlaysUnlocked() {
        withMainViewModel(SetPlayEdition.PHONE) { vm ->
            val pl = playlist(1L)
            val lockedStream = stream(id = 10L, playlistId = 1L, name = "beIN Sports 1 Locked", isFavorite = true, isLocked = true)
            val unlockedStream = stream(id = 11L, playlistId = 1L, name = "beIN Sports 1 Open", isFavorite = true, isLocked = false)
            val match = sampleMatch()
            val playedIds = mutableListOf<Long>()
            val pinPromptedIds = mutableListOf<Long>()

            fun gatedPlay(s: StreamEntity, categoryLocked: Boolean = false, unlocked: Boolean = false) {
                if (isRemotePlayBlockedByParentalLock(s.isLocked, categoryLocked, unlocked)) pinPromptedIds += s.id
                else playedIds += s.id
            }

            vm.matcherActivePlaylistOverride = { pl }
            vm.matcherLookupExecutorOverride = { _, _, channel ->
                MenaChannelMatchResult(
                    listOf(lockedStream, unlockedStream), emptyList(), channel, "beIN Sports", false,
                    listOf("beIN Sports 1 HD"), setOf("beIN Sports 1 HD")
                )
            }

            vm.onWatchMatchOnBeinClicked(match, "beIN Sports 1 HD") { gatedPlay(it) }
            ShadowLooper.idleMainLooper()

            composeRule.setContent {
                val matcherState by vm.beinChannelMatcherState.collectAsState()
                matcherState?.let { st ->
                    PhoneKickoffStreamPickerContent(
                        state = st,
                        activePlaylist = pl,
                        onPlayStreamOnce = { s -> vm.playStreamFromMatcherOnce(s) { gatedPlay(it) } },
                        onSaveAndPlayCatalogStream = {},
                        onSelectMenaChannelOption = {},
                        onRetryLookup = {},
                        onConnectPlaylist = {},
                        onOpenFavoritesScreen = {},
                        onDismiss = { vm.dismissBeinChannelMatcher() }
                    )
                }
            }

            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bein_matched_stream_10").performSemanticsAction(SemanticsActions.OnClick)
            ShadowLooper.idleMainLooper()
            assertEquals(listOf(10L), pinPromptedIds)
            assertTrue(playedIds.isEmpty())

            vm.onWatchMatchOnBeinClicked(match, "beIN Sports 1 HD") { gatedPlay(it) }
            ShadowLooper.idleMainLooper()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bein_matched_stream_11").performSemanticsAction(SemanticsActions.OnClick)
            ShadowLooper.idleMainLooper()
            assertEquals(listOf(11L), playedIds)
            assertTrue(isRemotePlayBlockedByParentalLock(streamIsLocked = false, categoryIsLocked = true, isParentalUnlocked = false))
            assertFalse(isRemotePlayBlockedByParentalLock(streamIsLocked = true, categoryIsLocked = true, isParentalUnlocked = true))
        }
    }

    @Test
    fun crossEdition_playlistSwitchAndDeletionInvalidateActivePickerWithoutPlayback() {
        withMainViewModel(SetPlayEdition.TV) { vm ->
            var active: PlaylistEntity? = playlist(1L, "Server A")
            val staleStream = stream(id = 77L, playlistId = 1L, name = "beIN 1 Server A", isFavorite = false)
            val played = mutableListOf<Long>()
            val persisted = mutableListOf<Long>()

            vm.matcherActivePlaylistOverride = { active }
            vm.matcherPersistFavoriteOverride = { id, _ -> persisted += id }
            vm.matcherLookupExecutorOverride = { _, _, channel ->
                MenaChannelMatchResult(emptyList(), listOf(staleStream), channel, "beIN Sports", false, listOf(channel), emptySet())
            }

            vm.onWatchMatchOnBeinClicked(sampleMatch(), "beIN Sports 1 HD") { played += it.id }
            ShadowLooper.idleMainLooper()
            assertNotNull(vm.beinChannelMatcherState.value)
            active = playlist(2L, "Server B")
            vm.playStreamFromMatcherOnce(staleStream) { played += it.id }
            ShadowLooper.idleMainLooper()
            assertNull(vm.beinChannelMatcherState.value)
            assertTrue(played.isEmpty())

            vm.onWatchMatchOnBeinClicked(sampleMatch(), "beIN Sports 1 HD") { played += it.id }
            ShadowLooper.idleMainLooper()
            assertNotNull(vm.beinChannelMatcherState.value)
            active = null
            vm.pinToFavoritesAndPlayStream(staleStream) { played += it.id }
            ShadowLooper.idleMainLooper()
            assertNull(vm.beinChannelMatcherState.value)
            assertTrue(persisted.isEmpty())
            assertTrue(played.isEmpty())
        }
    }

    @Test
    fun crossEdition_cardsPreserveMissingScoresGenuineZeroZeroAndHideScoresSemantics() {
        val previous = EditionResolver.runtimeEditionOverride
        val app = ApplicationProvider.getApplicationContext<Application>()
        try {
            EditionResolver.runtimeEditionOverride = SetPlayEdition.PHONE
            assertEquals(SetPlayEdition.PHONE, EditionResolver.resolveEdition(app))
            EditionResolver.runtimeEditionOverride = SetPlayEdition.TV
            assertEquals(SetPlayEdition.TV, EditionResolver.resolveEdition(app))

            val missingScoreLive = sampleMatch(matchId = "m_null", status = MatchStatus.LIVE, homeScore = null, awayScore = null)
            val zeroZeroLive = sampleMatch(matchId = "m_zero", status = MatchStatus.LIVE, homeScore = 0, awayScore = 0)
            val hiddenScoreLive = sampleMatch(matchId = "m_hide", status = MatchStatus.LIVE, homeScore = 3, awayScore = 2)

            assertEquals(2, resolveTvBroadcasterOptions(missingScoreLive).options.size)
            assertEquals(1, resolveTvBroadcasterOptions(missingScoreLive).additionalCount)

            composeRule.setContent {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    Column {
                        TvWidescreenMatchGridCard(
                            match = missingScoreLive,
                            selectedCountryZone = UserZoneRegistry.defaultCountryZone,
                            selectedSeasonTimeMode = SeasonTimeMode.AUTO,
                            hideScores = false,
                            onWatchClick = {}
                        )
                        TvWidescreenMatchGridCard(
                            match = hiddenScoreLive,
                            selectedCountryZone = UserZoneRegistry.defaultCountryZone,
                            selectedSeasonTimeMode = SeasonTimeMode.AUTO,
                            hideScores = true,
                            onWatchClick = {}
                        )
                        FlashscoreMatchCard(
                            match = zeroZeroLive,
                            isHomeTeamFavorite = false,
                            isAwayTeamFavorite = false,
                            onToggleHomeFavorite = {},
                            onToggleAwayFavorite = {},
                            onOpenDossier = {},
                            onWatchBeinClicked = {},
                            uiPreferences = KickoffUiPreferences(hideLiveAndFinalScores = false)
                        )
                    }
                }
            }

            composeRule.waitForIdle()
            assertEquals(0, composeRule.onAllNodesWithText("3", substring = false).fetchSemanticsNodes().size)
            val tvDesc = composeRule.onNodeWithTag("match_card_m_hide").fetchSemanticsNode()
                .config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty()
            assertTrue("TV hidden card semantics must announce hidden score", tvDesc.contains("Score hidden"))
            assertFalse("TV hidden card semantics must not leak score", tvDesc.contains("3 - 2"))
            composeRule.onNodeWithTag("match_card_m_zero").assertIsDisplayed()
            assertTrue(composeRule.onAllNodesWithText("0 - 0", substring = false).fetchSemanticsNodes().isNotEmpty())
        } finally {
            EditionResolver.runtimeEditionOverride = previous
        }
    }

    @Test
    fun sharedDataIntegrity_standingsShotMapHalftimeAndPercentagePipelineStayHonest() {
        val repo = MatchCenterEnricher(OkHttpClient())
        val liveMatch = sampleMatch(matchId = "m_s1", status = MatchStatus.LIVE, homeScore = 2, awayScore = 0, minute = "30'")
        val finishedMatch = liveMatch.copy(matchId = "m_s2", status = MatchStatus.FINISHED, liveMinuteOrBadge = "FT")
        val rows = listOf(
            LeagueStandingRow(1, "Al Hilal", "", 20, 15, 3, 2, "+25", 48, emptyList(), isHomeTeam = true, teamId = "h1"),
            LeagueStandingRow(2, "Al Nassr", "", 20, 14, 4, 2, "+20", 46, emptyList(), isAwayTeam = true, teamId = "a1")
        )

        val finishedState = MatchCenterEnricher.resolveStandingsState(rows, finishedMatch, StandingsProjectionEligibility.ELIGIBLE_EXCLUDES_CURRENT_FIXTURE)
        assertFalse(finishedState.canProjectLive)
        assertEquals(48, finishedState.rowsFor(StandingsDisplayMode.PROJECTED).first().points)

        val liveState = MatchCenterEnricher.resolveStandingsState(rows, liveMatch, StandingsProjectionEligibility.ELIGIBLE_EXCLUDES_CURRENT_FIXTURE)
        assertTrue(liveState.canProjectLive)
        assertEquals(48, liveState.rowsFor(StandingsDisplayMode.PUBLISHED).first().points)
        assertEquals(51, liveState.rowsFor(StandingsDisplayMode.PROJECTED).first().points)
        assertEquals(51, MatchCenterEnricher.computeLiveInPlayStandings(liveState.projectedRows!!, liveMatch).first().points)

        val emptyLineups = MatchLineupsData(false, "", "", "", "", emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        assertTrue(repo.buildShotMapForMatch(finishedMatch, null, emptyList(), emptyLineups, true).isEmpty())
        assertNull(repo.resolveValidatedHalfTimeScore(finishedMatch, null, null))
        assertNull(repo.resolveValidatedHalfTimeScore(liveMatch, 1 to 0, null))

        val normalized = repo.normalizeProviderPercentage("0.9", 0.88, ProviderPercentageUnit.CONFIRMED_FRACTIONAL_RATIO, 396.0, 450.0)
        assertEquals("88%", normalized?.displayText)
        assertEquals(true, normalized?.countsCompatible)
        val mismatch = repo.normalizeProviderPercentage("87.3%", 87.3, ProviderPercentageUnit.EXPLICIT_PERCENT_STRING_OR_POINTS, 396.0, 450.0)
        assertEquals(false, mismatch?.countsCompatible)
    }

    @Test
    fun releaseWorkflow_preflightAndTestCoversBothPhoneAndTvWithExactDeviceEditionGuard() {
        val workflowFile = File("../.github/workflows/android-apk-release.yml").let { if (it.exists()) it else File(".github/workflows/android-apk-release.yml") }
        assertTrue("Release workflow must exist", workflowFile.exists())
        val preflight = workflowFile.readText().substringAfter("preflight-and-test:").substringBefore("build-apks:")
        assertTrue("preflight-and-test must declare [PHONE, TV] matrix", preflight.contains("edition: [PHONE, TV]"))
        assertTrue("preflight-and-test must pass -PSETPLAY_TARGET", preflight.contains("-PSETPLAY_TARGET=\${{ matrix.edition }}"))
        assertTrue("preflight-and-test must verify exact DEVICE_EDITION", preflight.contains("DEVICE_EDITION[[:space:]]*="))
        assertTrue("preflight-and-test must execute unit tests", preflight.contains(":app:testDebugUnitTest"))
    }
}
