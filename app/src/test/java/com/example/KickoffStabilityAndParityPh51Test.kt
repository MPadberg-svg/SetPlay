package com.example

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.repository.FootballMatch
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchFullDossier
import com.example.data.repository.MatchLineupsData
import com.example.data.repository.MatchStatus
import com.example.data.repository.MenaChannelMatchResult
import com.example.data.repository.UserZoneRegistry
import com.example.ui.home.FlashscoreMatchCard
import com.example.ui.home.KickoffScoreVisibilityPolicy
import com.example.ui.home.KickoffUiPreferences
import com.example.ui.home.PinnedMatchesStickyRail
import com.example.ui.home.TvFocusRestorationTarget
import com.example.ui.home.formatKickoffDisplayTime
import com.example.ui.home.resolveKickoffBroadcasterOptions
import com.example.ui.home.resolveMatchCenterKickoffTime
import com.example.ui.home.resolveTvBroadcasterOptions
import com.example.ui.home.resolveTvFocusRestorationTarget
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
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h720dp-land")
class KickoffStabilityAndParityPh51Test {

    @get:Rule
    val composeRule = createComposeRule()

    private fun playlist(id: Long, name: String = "Playlist $id") = PlaylistEntity(
        id = id, name = name, serverUrl = "https://iptv.example.test/$id",
        username = "u", password = "p", isActive = true
    )

    private fun stream(id: Long, playlistId: Long, name: String = "AR | SSC 1 FHD", isFavorite: Boolean = false) =
        StreamEntity(
            id = id, playlistId = playlistId, streamId = id * 10L, categoryId = "1",
            name = name, streamType = "live", isFavorite = isFavorite
        )

    private fun matchFixture(
        matchId: String = "st_m1",
        tournamentId: String = "premier_league",
        status: MatchStatus = MatchStatus.LIVE,
        homeScore: Int? = 2,
        awayScore: Int? = 1,
        kickoffEpochMs: Long = Instant.parse("2026-01-15T20:00:00Z").toEpochMilli(),
        kickoffFormatted: String = "20:00",
        beinChannel: String = "beIN Sports 1 HD",
        sourceTvChannels: List<String> = emptyList(),
        fallbackMenaChannels: List<String> = emptyList(),
        userPlaylistChannels: List<String> = emptyList(),
        menaProviderName: String = ""
    ) = FootballMatch(
        matchId = matchId, tournamentId = tournamentId, tournamentName = "Premier League",
        tournamentRegion = "England", stageOrRound = "Round 20", dayTab = MatchDayTab.TODAY,
        kickoffTimeFormatted = kickoffFormatted, kickoffDateFormatted = "Today",
        kickoffEpochMs = kickoffEpochMs, status = status,
        liveMinuteOrBadge = if (status == MatchStatus.LIVE) "55'" else "",
        homeTeamId = "h1", homeTeamName = "Arsenal", homeTeamBadge = "", homeScore = homeScore,
        awayTeamId = "a1", awayTeamName = "Liverpool", awayTeamBadge = "", awayScore = awayScore,
        stadiumName = "Emirates Stadium", cityName = "London",
        beinChannel = beinChannel, beinChannelNumberHint = "1",
        menaProviderName = menaProviderName,
        fallbackMenaChannels = fallbackMenaChannels,
        sourceTvChannels = sourceTvChannels,
        userPlaylistChannels = userPlaylistChannels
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
    fun def03_pinnedMatchesRail_masksScores_formatsUnifiedTime_andSeparates48dpTargets() {
        val parisZone = UserZoneRegistry.getZoneByCode("FR")
        val liveWithChannel = matchFixture(matchId = "pin_live", status = MatchStatus.LIVE, homeScore = 3, awayScore = 2)
        val upcomingNoChannel = matchFixture(
            matchId = "pin_up", status = MatchStatus.UPCOMING, homeScore = null, awayScore = null,
            kickoffEpochMs = Instant.parse("2026-01-15T20:00:00Z").toEpochMilli(),
            beinChannel = "beIN Sports", menaProviderName = "beIN Sports"
        )
        val unpinned = mutableListOf<String>()
        val opened = mutableListOf<String>()
        val watched = mutableListOf<Pair<String, String>>()

        composeRule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                PinnedMatchesStickyRail(
                    pinnedMatches = listOf(liveWithChannel, upcomingNoChannel),
                    selectedCountryZone = parisZone,
                    manualTimeOffsetMinutes = 60,
                    uiPreferences = KickoffUiPreferences(hideLiveAndFinalScores = true, use24HourFormat = false),
                    liveClockTickMs = Instant.parse("2026-01-15T18:00:00Z").toEpochMilli(),
                    onWatchMatch = { m, ch -> watched.add(m.matchId to ch) },
                    onOpenDossier = { opened.add(it.matchId) },
                    onUnpinMatch = { unpinned.add(it) }
                )
            }
        }
        composeRule.waitForIdle()

        // Masked score + accessible full team names (no raw "3-2" leaked)
        assertTrue(composeRule.onAllNodesWithText("3-2", substring = true).fetchSemanticsNodes().isEmpty())
        val openSemantics = composeRule.onNodeWithTag("pinned_open_btn_pin_live")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
        assertTrue(openSemantics?.any { it.contains("Arsenal") && it.contains("Liverpool") && it.contains("Score hidden") } == true)

        // Upcoming match uses unified kickoff formatter (20:00 UTC -> FR UTC+1 + 60m offset = 10:00 PM) and omits fabricated Watch button
        assertTrue(composeRule.onAllNodesWithText("10:00 PM", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeRule.onAllNodesWithTag("pinned_watch_btn_pin_up").fetchSemanticsNodes().isEmpty())

        // Clicking Unpin fires ONLY unpin (never triggers open or watch)
        composeRule.onNodeWithTag("pinned_unpin_btn_pin_live")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(listOf("pin_live"), unpinned)
        assertTrue(opened.isEmpty())
        assertTrue(watched.isEmpty())

        // Clicking Open fires ONLY open; clicking Watch passes resolved channel
        composeRule.onNodeWithTag("pinned_open_btn_pin_live").performClick()
        assertEquals(listOf("pin_live"), opened)
        composeRule.onNodeWithTag("pinned_watch_btn_pin_live")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(listOf("pin_live" to "beIN Sports 1 HD"), watched)
    }

    @Test
    fun def04_phoneAndTvBroadcasterResolutionParity_rejectsGenericAndUsesAllSources() {
        val mixedMatch = matchFixture(
            beinChannel = "beIN Sports", // generic provider-only -> rejected
            menaProviderName = "beIN Sports",
            sourceTvChannels = listOf("SSC 1 HD", "TBD", "Sky Sports Main Event"),
            fallbackMenaChannels = listOf("SSC 1 HD", "DAZN 1"),
            userPlaylistChannels = listOf("AR | SSC 1 FHD", "DAZN 1")
        )
        val shared = resolveKickoffBroadcasterOptions(mixedMatch)
        val tv = resolveTvBroadcasterOptions(mixedMatch)

        assertEquals(shared.options.map { it.displayLabel }, tv.options.map { it.displayLabel })
        assertEquals(shared.additionalCount, tv.additionalCount)
        assertEquals("SSC 1 HD", shared.primary?.displayLabel)
        assertEquals(shared.options.size - 1, shared.additionalCount)
        assertTrue(shared.options.none { it.displayLabel.equals("beIN Sports", ignoreCase = true) || it.displayLabel.equals("TBD", ignoreCase = true) })

        // Match with ONLY generic provider produces zero broadcasters and never triggers fabricated watch target
        val noValidBroadcaster = matchFixture(beinChannel = "beIN Sports", menaProviderName = "beIN Sports")
        assertNull(resolveKickoffBroadcasterOptions(noValidBroadcaster).primary)

        var watchClicks = 0
        composeRule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                FlashscoreMatchCard(
                    match = noValidBroadcaster,
                    selectedCountryZone = UserZoneRegistry.getZoneByCode("GB"),
                    isHomeTeamFavorite = false,
                    isAwayTeamFavorite = false,
                    onToggleHomeFavorite = {},
                    onToggleAwayFavorite = {},
                    onOpenDossier = {},
                    onWatchBeinClicked = { watchClicks++ },
                    onTogglePinMatch = {}
                )
            }
        }
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("TV TBA", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertEquals(0, watchClicks)
    }

    @Test
    fun def05_unifiedKickoffTimeFormatting_handlesOffsets12h24hMidnightAndDst() {
        val parisZone = UserZoneRegistry.getZoneByCode("FR") // Europe/Paris (UTC+1 winter, UTC+2 summer)
        val winterEpoch = Instant.parse("2026-01-15T22:30:00Z").toEpochMilli() // 23:30 CET
        val summerEpoch = Instant.parse("2026-07-15T20:00:00Z").toEpochMilli() // 22:00 CEST

        // Winter + 60 min manual offset rolls cleanly past midnight
        assertEquals("00:30", formatKickoffDisplayTime(winterEpoch, "", parisZone, manualOffsetMinutes = 60, use24Hour = true))
        assertEquals("12:30 AM", formatKickoffDisplayTime(winterEpoch, "", parisZone, manualOffsetMinutes = 60, use24Hour = false))
        // Negative offset (-30 min)
        assertEquals("23:00", formatKickoffDisplayTime(winterEpoch, "", parisZone, manualOffsetMinutes = -30, use24Hour = true))
        // Summer DST automatically uses UTC+2 without double-applying offset
        assertEquals("22:00", formatKickoffDisplayTime(summerEpoch, "", parisZone, manualOffsetMinutes = 0, use24Hour = true))
        // Missing kickoff returns truthful empty string (never fake "20:00")
        assertEquals("", formatKickoffDisplayTime(0L, "TBD", parisZone, manualOffsetMinutes = 0, use24Hour = true))

        // Match Center uses the exact same formatter as cards
        val dossier = MatchFullDossier(
            match = matchFixture(kickoffEpochMs = summerEpoch),
            halfTimeScoreLabel = "", fullTimeScoreLabel = null, refereeName = "",
            attendanceLabel = "", pitchConditionLabel = "", timelineEvents = emptyList(),
            lineups = MatchLineupsData(false, "", "", "", "", emptyList(), emptyList(), emptyList(), emptyList(), emptyList()),
            stats = emptyList(), homeFormLast5 = emptyList(), awayFormLast5 = emptyList(),
            h2hMeetings = emptyList(), standingsTable = emptyList(), menaBroadcastGuide = emptyList(),
            countryZone = parisZone
        )
        assertEquals(
            formatKickoffDisplayTime(summerEpoch, "", parisZone, manualOffsetMinutes = -30, use24Hour = false),
            resolveMatchCenterKickoffTime(dossier, manualTimeOffsetMinutes = -30, use24HourFormat = false)
        )
    }

    @Test
    fun def06_tvFocusRestoration_timeModeIgnoresCollapsedTournaments_leagueModeRespectsThem() {
        val collapsedMatch = matchFixture(matchId = "m_pl", tournamentId = "premier_league")
        val otherMatch = matchFixture(matchId = "m_ll", tournamentId = "laliga")

        // In flat Time mode, collapsing premier_league does NOT hide m_pl or target nonexistent TournamentHeader
        val timeTarget = resolveTvFocusRestorationTarget(
            preferredMatchId = "m_pl",
            preferredTournamentId = "premier_league",
            lastKnownMatchIndex = 0,
            visibleMatches = listOf(collapsedMatch, otherMatch),
            visibleSectionTournamentIds = listOf("premier_league", "laliga"),
            collapsedTournamentIds = setOf("premier_league"),
            selectedDay = MatchDayTab.TODAY,
            sortByKickoffTime = true
        )
        assertEquals(TvFocusRestorationTarget.Match("m_pl"), timeTarget)

        // In flat Time mode with empty visible matches, falls directly to SelectedDate (never TournamentHeader)
        val emptyTimeTarget = resolveTvFocusRestorationTarget(
            preferredMatchId = "m_pl",
            preferredTournamentId = "premier_league",
            lastKnownMatchIndex = 0,
            visibleMatches = emptyList(),
            visibleSectionTournamentIds = listOf("premier_league"),
            collapsedTournamentIds = setOf("premier_league"),
            selectedDay = MatchDayTab.TODAY,
            sortByKickoffTime = true
        )
        assertEquals(TvFocusRestorationTarget.SelectedDate(MatchDayTab.TODAY), emptyTimeTarget)

        // Switching back to League mode respects collapsed premier_league
        val leagueTarget = resolveTvFocusRestorationTarget(
            preferredMatchId = "m_pl",
            preferredTournamentId = "premier_league",
            lastKnownMatchIndex = 0,
            visibleMatches = listOf(collapsedMatch),
            visibleSectionTournamentIds = listOf("premier_league"),
            collapsedTournamentIds = setOf("premier_league"),
            selectedDay = MatchDayTab.TODAY,
            sortByKickoffTime = false
        )
        assertEquals(TvFocusRestorationTarget.TournamentHeader("premier_league"), leagueTarget)
    }

    @Test
    fun def07_externalPlaylistInvalidation_cancelsStaleLookupAndSave_preservesSameIdAndNewRequests() {
        withMainViewModel(SetPlayEdition.PHONE) { vm ->
            var activePl: PlaylistEntity? = playlist(1L)
            vm.matcherActivePlaylistOverride = { activePl }
            val match = matchFixture()
            val played = mutableListOf<StreamEntity>()
            val pendingLookup = CompletableDeferred<MenaChannelMatchResult>()
            vm.matcherLookupExecutorOverride = { _, _, _ -> pendingLookup.await() }

            // 1. Metadata-only update for same playlist ID preserves active matcher
            vm.onWatchMatchOnBeinClicked(match, "beIN Sports 1 HD") { played.add(it) }
            assertEquals(true, vm.beinChannelMatcherState.value?.isLoading)
            vm.onObservedActivePlaylistIdChanged(1L)
            assertNotNull(vm.beinChannelMatcherState.value)

            // 2. External playlist switch during suspended lookup dismisses matcher & prevents stale playback
            activePl = playlist(2L)
            vm.onObservedActivePlaylistIdChanged(2L)
            pendingLookup.complete(
                MenaChannelMatchResult(
                    favoriteMatches = listOf(stream(10L, 1L, isFavorite = true)),
                    livePlaylistCandidates = emptyList(),
                    resolvedChannelLabel = "beIN Sports 1 HD",
                    resolvedProviderName = "beIN",
                    usedMenaFallbackProvider = false,
                    availableMenaChannelOptions = listOf("beIN Sports 1 HD")
                )
            )
            ShadowLooper.idleMainLooper()
            assertNull(vm.beinChannelMatcherState.value)
            assertTrue(played.isEmpty())

            // 3. External deletion during suspended Favorite persistence cancels & prevents playback
            val candidate = stream(20L, 2L, isFavorite = false)
            vm.matcherLookupExecutorOverride = { _, _, _ ->
                MenaChannelMatchResult(
                    favoriteMatches = emptyList(),
                    livePlaylistCandidates = listOf(candidate),
                    resolvedChannelLabel = "beIN Sports 1 HD",
                    resolvedProviderName = "beIN",
                    usedMenaFallbackProvider = false,
                    availableMenaChannelOptions = listOf("beIN Sports 1 HD")
                )
            }
            val pendingSave = CompletableDeferred<Unit>()
            vm.matcherPersistFavoriteOverride = { _, _ -> pendingSave.await() }
            vm.onWatchMatchOnBeinClicked(match, "beIN Sports 1 HD") { played.add(it) }
            ShadowLooper.idleMainLooper()
            vm.pinToFavoritesAndPlayStream(candidate) { played.add(it) }
            assertEquals(20L, vm.beinChannelMatcherState.value?.savingStreamId)
            activePl = null
            vm.onObservedActivePlaylistIdChanged(null)
            pendingSave.complete(Unit)
            ShadowLooper.idleMainLooper()
            assertNull(vm.beinChannelMatcherState.value)
            assertTrue(played.isEmpty())

            // 4. Intentional no-active-playlist state is preserved when active playlist remains null
            vm.onWatchMatchOnBeinClicked(match, "beIN Sports 1 HD") { played.add(it) }
            assertFalse(vm.beinChannelMatcherState.value?.hasActivePlaylist ?: true)
            vm.onObservedActivePlaylistIdChanged(null)
            assertNotNull(vm.beinChannelMatcherState.value)

            // 5. Rapid playlist switch never cancels a newer valid request already opened for playlist 3
            activePl = playlist(3L)
            vm.matcherLookupExecutorOverride = { _, _, _ ->
                MenaChannelMatchResult(
                    favoriteMatches = emptyList(),
                    livePlaylistCandidates = listOf(stream(30L, 3L)),
                    resolvedChannelLabel = "beIN Sports 1 HD",
                    resolvedProviderName = "beIN",
                    usedMenaFallbackProvider = false,
                    availableMenaChannelOptions = listOf("beIN Sports 1 HD")
                )
            }
            vm.onWatchMatchOnBeinClicked(match, "beIN Sports 1 HD") { played.add(it) }
            ShadowLooper.idleMainLooper()
            vm.onObservedActivePlaylistIdChanged(3L)
            assertEquals(3L, vm.beinChannelMatcherState.value?.activePlaylistId)
        }
    }
}
