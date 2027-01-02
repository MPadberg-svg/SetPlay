package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.example.data.repository.FootballMatch
import com.example.data.repository.H2HMeetingItem
import com.example.data.repository.LeagueStandingRow
import com.example.data.repository.LineupAvailability
import com.example.data.repository.MatchCenterEnricher
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchFullDossier
import com.example.data.repository.MatchLineupsData
import com.example.data.repository.MatchStatus
import com.example.data.repository.SeasonTimeMode
import com.example.data.repository.StandingsDisplayMode
import com.example.data.repository.StandingsProjectionEligibility
import com.example.data.repository.UserZoneRegistry
import com.example.ui.home.MatchCenterFullDialog
import com.example.ui.home.PhoneMatchStandingsTabContent
import com.example.ui.home.buildPhoneH2HSummary
import com.example.ui.home.resolveOverviewLeagueStandings
import com.example.ui.theme.LocalReducedMotion
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
import okhttp3.OkHttpClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MatchStandingsPh51Test {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val enricher = MatchCenterEnricher(OkHttpClient())

    private fun buildMatch(
        matchId: String = "match_ett_1",
        status: MatchStatus = MatchStatus.FINISHED,
        homeScore: Int? = 2,
        awayScore: Int? = 1,
        homeTeamId: String = "101",
        homeTeamName: String = "Al Ettifaq",
        awayTeamId: String = "202",
        awayTeamName: String = "Al Hazem",
        kickoffEpochMs: Long = 1_767_200_000_000L
    ) = FootballMatch(
        matchId = matchId, tournamentId = "spl", tournamentName = "Saudi Pro League",
        tournamentRegion = "Saudi Arabia", stageOrRound = "Round 20", dayTab = MatchDayTab.TODAY,
        kickoffTimeFormatted = "18:00", kickoffDateFormatted = "Today", status = status,
        liveMinuteOrBadge = if (status == MatchStatus.FINISHED) "FT" else if (status == MatchStatus.HALFTIME) "HT" else "68'",
        homeTeamId = homeTeamId, homeTeamName = homeTeamName, homeTeamBadge = "",
        homeScore = homeScore, awayTeamId = awayTeamId, awayTeamName = awayTeamName,
        awayTeamBadge = "", awayScore = awayScore, halfTimeScore = "1 - 0",
        stadiumName = "EGO Stadium", cityName = "Dammam", beinChannel = "SSC 1 HD",
        beinChannelNumberHint = "1", kickoffEpochMs = kickoffEpochMs
    )

    private fun espnStandingsSummary(
        metaFields: String = "",
        ettifaqPts: Int = 25,
        ettifaqPlayed: Int = 20,
        hazemPts: Int = 16,
        hazemPlayed: Int = 20
    ): JSONObject {
        val meta = if (metaFields.isNotBlank()) "$metaFields," else ""
        return JSONObject(
            """{"standings":{$meta"header":"Saudi Pro League","groups":[{"header":"Saudi Pro League","standings":{"entries":[
            {"team":{"id":"101","displayName":"Al Ettifaq","logos":[{"href":"https://img/ett.png"}]},"note":{"description":"AFC Champions League"},
            "stats":[{"name":"rank","value":7},{"name":"gamesPlayed","value":$ettifaqPlayed},{"name":"wins","value":7},{"name":"ties","value":4},{"name":"losses","value":9},{"name":"pointDifferential","value":-2},{"name":"points","value":$ettifaqPts}]},
            {"team":{"id":"202","displayName":"Al Hazem","logos":[{"href":"https://img/haz.png"}]},
            "stats":[{"name":"rank","value":14},{"name":"gamesPlayed","value":$hazemPlayed},{"name":"wins","value":4},{"name":"ties","value":4},{"name":"losses","value":12},{"name":"pointDifferential","value":-14},{"name":"points","value":$hazemPts}]}
            ]}}]}}"""
        )
    }

    private fun buildDossier(
        match: FootballMatch,
        standings: List<LeagueStandingRow> = emptyList(),
        eligibility: StandingsProjectionEligibility = StandingsProjectionEligibility.UNKNOWN,
        h2h: List<H2HMeetingItem> = emptyList(),
        homeForm: List<String> = emptyList(),
        awayForm: List<String> = emptyList()
    ) = MatchFullDossier(
        match = match, halfTimeScoreLabel = "HT 1 - 0",
        fullTimeScoreLabel = if (match.status == MatchStatus.FINISHED) "FT ${match.homeScore} - ${match.awayScore}" else null,
        refereeName = "", attendanceLabel = "", pitchConditionLabel = "", timelineEvents = emptyList(),
        lineups = MatchLineupsData(false, "", "", "", "", emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), availability = LineupAvailability.UNAVAILABLE),
        stats = emptyList(), homeFormLast5 = homeForm, awayFormLast5 = awayForm, h2hMeetings = h2h,
        standingsTable = standings, menaBroadcastGuide = emptyList(), momentumPoints = emptyList(),
        matchBuzzInsights = emptyList(), countryZone = UserZoneRegistry.getZoneByCode("MA"),
        seasonTimeMode = SeasonTimeMode.AUTO, standingsProjectionEligibility = eligibility,
        standingsCompetitionName = match.tournamentName
    )

    @Test
    fun finishedMatch_alEttifaq25PtsWin_neverDoubleCountsOrOffersLiveProjection() {
        val finished = buildMatch(status = MatchStatus.FINISHED, homeScore = 2, awayScore = 1)
        val dossier = enricher.buildCompleteDossier(
            finished, MatchCenterEnricher.LiveDossierRawPayload(espnSummaryJson = espnStandingsSummary())
        )

        val ettPublished = dossier.standingsTable.first { it.isHomeTeam }
        assertEquals(25, ettPublished.points)
        assertEquals(20, ettPublished.played)
        assertFalse(ettPublished.isProjected)

        val resolved = MatchCenterEnricher.resolveStandingsState(dossier)
        assertFalse(resolved.canProjectLive)
        assertEquals(25, resolved.rowsFor(StandingsDisplayMode.PUBLISHED).first { it.isHomeTeam }.points)
        assertEquals(25, resolved.rowsFor(StandingsDisplayMode.PROJECTED).first { it.isHomeTeam }.points)
        assertEquals(25, MatchCenterEnricher.computeLiveInPlayStandings(dossier.standingsTable, finished).first { it.isHomeTeam }.points)
        assertEquals(25, resolveOverviewLeagueStandings(dossier).first?.points)

        composeTestRule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                PhoneMatchStandingsTabContent(dossier = dossier)
            }
        }
        composeTestRule.onNodeWithTag("phone_standings_header_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Published standings").assertIsDisplayed()
        composeTestRule.onNodeWithTag("standings_live_table_toggle").assertDoesNotExist()
        assertTrue(composeTestRule.onAllNodesWithText("25").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeTestRule.onAllNodesWithText("28").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun liveAndHalftimeProjection_singleApplication_immutablePublished_scoreChanges_andEligibilityGuards() {
        val liveWin = buildMatch(status = MatchStatus.LIVE, homeScore = 2, awayScore = 1)
        val liveDossier = enricher.buildCompleteDossier(
            liveWin, MatchCenterEnricher.LiveDossierRawPayload(espnSummaryJson = espnStandingsSummary(""""includesLiveMatches":false"""))
        )

        // Published snapshot stays immutable at 25 pts; projection applies exactly once (28 pts)
        assertEquals(25, liveDossier.standingsTable.first { it.isHomeTeam }.points)
        val resolved = MatchCenterEnricher.resolveStandingsState(liveDossier)
        assertTrue(resolved.canProjectLive)
        val projected = resolved.rowsFor(StandingsDisplayMode.PROJECTED)
        assertEquals(28, projected.first { it.isHomeTeam }.points)
        assertEquals(21, projected.first { it.isHomeTeam }.played)
        assertTrue(projected.first { it.isHomeTeam }.isProjected)

        // Re-applying projection on already-projected rows is strictly a no-op (never 31)
        assertEquals(28, MatchCenterEnricher.computeLiveInPlayStandings(projected, liveWin).first { it.isHomeTeam }.points)

        // Overview and Standings agree in both PUBLISHED and PROJECTED modes
        assertEquals(25, resolveOverviewLeagueStandings(liveDossier, StandingsDisplayMode.PUBLISHED).first?.points)
        assertEquals(28, resolveOverviewLeagueStandings(liveDossier, StandingsDisplayMode.PROJECTED).first?.points)

        // Score transitions recalculate cleanly from original published snapshot: 2-1 -> 1-1 -> 0-1
        val liveDraw = liveDossier.copy(match = liveWin.copy(homeScore = 1, awayScore = 1))
        val liveLoss = liveDossier.copy(match = liveWin.copy(homeScore = 0, awayScore = 1))
        assertEquals(26, MatchCenterEnricher.resolveStandingsState(liveDraw).rowsFor(StandingsDisplayMode.PROJECTED).first { it.isHomeTeam }.points)
        assertEquals(25, MatchCenterEnricher.resolveStandingsState(liveLoss).rowsFor(StandingsDisplayMode.PROJECTED).first { it.isHomeTeam }.points)

        // HALFTIME with pre-kickoff timestamp is eligible
        val htMatch = buildMatch(status = MatchStatus.HALFTIME, homeScore = 1, awayScore = 0, kickoffEpochMs = 2_000_000_000L)
        val htDossier = enricher.buildCompleteDossier(
            htMatch, MatchCenterEnricher.LiveDossierRawPayload(espnSummaryJson = espnStandingsSummary(""""asOfEpochMs":1999990000"""))
        )
        assertTrue(MatchCenterEnricher.resolveStandingsState(htDossier).canProjectLive)

        // Already-included and unknown tables refuse live projection
        val alreadyIncluded = enricher.buildCompleteDossier(
            liveWin, MatchCenterEnricher.LiveDossierRawPayload(espnSummaryJson = espnStandingsSummary(""""includesLiveMatches":true"""))
        )
        assertEquals(StandingsProjectionEligibility.ALREADY_INCLUDED_OR_FINAL, alreadyIncluded.standingsProjectionEligibility)
        assertFalse(MatchCenterEnricher.resolveStandingsState(alreadyIncluded).canProjectLive)

        val unknownMeta = enricher.buildCompleteDossier(
            liveWin, MatchCenterEnricher.LiveDossierRawPayload(espnSummaryJson = espnStandingsSummary())
        )
        assertEquals(StandingsProjectionEligibility.UNKNOWN, unknownMeta.standingsProjectionEligibility)
        assertFalse(MatchCenterEnricher.resolveStandingsState(unknownMeta).canProjectLive)
    }

    @Test
    fun standingsDataQuality_nestedTeamObject_multiGroup_dedupe_negativePts_noFakeTop4Zone_andClubMatching() {
        val multiGroupJson = JSONObject(
            """{"standings":{"groups":[
            {"header":"Group A","standings":{"entries":[{"team":{"id":"901","displayName":"Manchester City"},"stats":[{"name":"rank","value":1},{"name":"gamesPlayed","value":5},{"name":"points","value":15}]}]}},
            {"header":"Group B","standings":{"entries":[
            {"team":{"id":"101","displayName":"Al Ettifaq","logos":[{"href":"https://img/ett.png"}]},"note":{"description":"Knockout Stage"},"stats":[{"name":"rank","value":1},{"name":"gamesPlayed","value":4},{"name":"wins","value":3},{"name":"ties","value":1},{"name":"losses","value":0},{"name":"pointDifferential","value":5},{"name":"points","value":10}]},
            {"team":{"id":"101","displayName":"Al Ettifaq"},"stats":[{"name":"rank","value":1},{"name":"gamesPlayed","value":4},{"name":"points","value":10}]},
            {"team":"Al Hazem","stats":[{"name":"rank","value":2},{"name":"gamesPlayed","value":4},{"name":"wins","value":0},{"name":"ties","value":0},{"name":"losses","value":4},{"name":"pointDifferential","value":-9},{"name":"points","value":-4}]},
            {"team":{"id":"999","displayName":"Corrupt FC"},"stats":[{"name":"rank","value":3}]}
            ]}}
            ]}}"""
        )
        val dossier = enricher.buildCompleteDossier(
            buildMatch(status = MatchStatus.UPCOMING, homeScore = null, awayScore = null),
            MatchCenterEnricher.LiveDossierRawPayload(espnSummaryJson = multiGroupJson)
        )
        assertEquals("Group B", dossier.standingsGroupLabel)
        assertEquals(2, dossier.standingsTable.size)
        assertEquals("Al Ettifaq", dossier.standingsTable[0].teamName)
        assertEquals("Knockout Stage", dossier.standingsTable[0].zoneLabel)
        assertEquals("Al Hazem", dossier.standingsTable[1].teamName)
        assertEquals(-4, dossier.standingsTable[1].points)
        assertEquals(0, dossier.standingsTable[1].wins)
        assertNull(dossier.standingsTable[1].zoneLabel)

        val manCityMatch = buildMatch(status = MatchStatus.LIVE, homeScore = 2, awayScore = 0, homeTeamId = "mc", homeTeamName = "Manchester City", awayTeamId = "ars", awayTeamName = "Arsenal")
        val table = listOf(
            LeagueStandingRow(1, "Manchester United", "", 10, 6, 2, 2, "+5", 20, emptyList(), teamId = "mu"),
            LeagueStandingRow(2, "Arsenal", "", 10, 6, 1, 3, "+4", 19, emptyList(), teamId = "ars")
        )
        val projected = MatchCenterEnricher.computeLiveInPlayStandings(table, manCityMatch)
        val manUtd = projected.first { it.teamName == "Manchester United" }
        assertEquals(20, manUtd.points)
        assertEquals(10, manUtd.played)
        assertEquals(0, manUtd.liveRankDelta)
        assertFalse(manUtd.isHomeTeam)
        assertFalse(manUtd.isAwayTeam)
    }

    @Test
    fun h2hValidationAndForm_matchesClubIdentity_excludesInvalid_sortsAndCountsReversedOrientations() {
        val espnH2hJson = JSONObject(
            """{"boxscore":{"form":[
            {"team":{"id":"202","displayName":"Al Hazem"},"homeAway":"away","events":[{"id":"f1","gameDate":"2025-12-01","gameResult":"L"},{"id":"f2","gameDate":"2025-12-10","gameResult":"W"}]},
            {"team":{"id":"101","displayName":"Al Ettifaq"},"homeAway":"home","events":[{"id":"f3","gameDate":"2025-12-01","gameResult":"D"},{"id":"f4","gameDate":"2025-12-10","gameResult":"W"}]}
            ]},"headToHeadGames":[{"team":{"id":"101","displayName":"Al Ettifaq"},"events":[
            {"id":"match_ett_1","gameDate":"2026-01-01","homeTeam":{"id":"101","displayName":"Al Ettifaq"},"awayTeam":{"id":"202","displayName":"Al Hazem"},"score":"2-1"},
            {"id":"future_1","gameDate":"2026-05-01","status":{"type":{"state":"pre"}},"homeTeam":{"id":"101","displayName":"Al Ettifaq"},"awayTeam":{"id":"202","displayName":"Al Hazem"},"score":"0-0"},
            {"id":"unrel_1","gameDate":"2025-11-01","homeTeam":{"id":"101","displayName":"Al Ettifaq"},"awayTeam":{"id":"888","displayName":"Al Hilal"},"score":"1-3"},
            {"id":"bad_1","gameDate":"2025-10-01","homeTeam":{"id":"101","displayName":"Al Ettifaq"},"awayTeam":{"id":"202","displayName":"Al Hazem"},"score":"-"},
            {"id":"m1","gameDate":"2025-09-15","leagueName":"Saudi Pro League","homeTeam":{"id":"202","displayName":"Al Hazem"},"awayTeam":{"id":"101","displayName":"Al Ettifaq"},"score":"1-2"},
            {"id":"m1_dup","gameDate":"2025-09-15","leagueName":"Saudi Pro League","homeTeam":{"id":"202","displayName":"Al Hazem"},"awayTeam":{"id":"101","displayName":"Al Ettifaq"},"score":"1-2"},
            {"id":"m2","gameDate":"2025-04-10","leagueName":"Saudi Pro League","homeTeam":{"id":"101","displayName":"Al Ettifaq"},"awayTeam":{"id":"202","displayName":"Al Hazem"},"score":"1-1"},
            {"id":"m3","gameDate":"2024-11-02","leagueName":"Saudi Pro League","homeTeam":{"id":"202","displayName":"Al Hazem"},"awayTeam":{"id":"101","displayName":"Al Ettifaq"},"score":"2-0"},
            {"id":"m4","gameDate":"2024-03-18","leagueName":"King Cup","homeTeam":{"id":"101","displayName":"Al Ettifaq"},"awayTeam":{"id":"202","displayName":"Al Hazem"},"score":"3-0"},
            {"id":"m5","gameDate":"2023-08-22","leagueName":"Saudi Pro League","homeTeam":{"id":"202","displayName":"Al Hazem"},"awayTeam":{"id":"101","displayName":"Al Ettifaq"},"score":"0-0"},
            {"id":"m6_old","gameDate":"2021-01-01","leagueName":"Saudi Pro League","homeTeam":{"id":"101","displayName":"Al Ettifaq"},"awayTeam":{"id":"202","displayName":"Al Hazem"},"score":"4-0"}
            ]}]}"""
        )
        val match = buildMatch(matchId = "match_ett_1", status = MatchStatus.FINISHED, homeScore = 2, awayScore = 1)
        val dossier = enricher.buildCompleteDossier(
            match, MatchCenterEnricher.LiveDossierRawPayload(espnSummaryJson = espnH2hJson)
        )

        assertEquals(listOf("D", "W"), dossier.homeFormLast5)
        assertEquals(listOf("L", "W"), dossier.awayFormLast5)
        assertEquals(5, dossier.h2hMeetings.size)
        assertEquals("2025-09-15", dossier.h2hMeetings.first().dateLabel)
        assertEquals("2023-08-22", dossier.h2hMeetings.last().dateLabel)

        val summary = buildPhoneH2HSummary(match, dossier.h2hMeetings)
        assertEquals(5, summary.totalMeetings)
        assertEquals(2, summary.homeClubWins)
        assertEquals(2, summary.draws)
        assertEquals(1, summary.awayClubWins)
    }

    @Test
    @Config(sdk = [33], qualifiers = "w412dp-h892dp-port")
    fun phoneUi_liveToggle_inlineExpansion_andH2hSegment() {
        val liveMatch = buildMatch(status = MatchStatus.LIVE, homeScore = 2, awayScore = 1)
        val standings = listOf(
            LeagueStandingRow(1, "Al Ettifaq", "", 20, 7, 4, 9, "-2", 25, listOf("D", "W"), isHomeTeam = true, zoneLabel = "AFC Champions League", teamId = "101"),
            LeagueStandingRow(2, "Al Hazem", "", 20, 4, 4, 12, "-14", 16, listOf("L", "W"), isAwayTeam = true, teamId = "202")
        )
        val h2h = listOf(
            H2HMeetingItem("2025-09-15", "Saudi Pro League", "Al Hazem", "Al Ettifaq", 1, 2),
            H2HMeetingItem("2025-04-10", "Saudi Pro League", "Al Ettifaq", "Al Hazem", 1, 1)
        )
        val dossier = buildDossier(
            match = liveMatch, standings = standings,
            eligibility = StandingsProjectionEligibility.ELIGIBLE_EXCLUDES_CURRENT_FIXTURE,
            h2h = h2h, homeForm = listOf("D", "W"), awayForm = listOf("L", "W")
        )

        composeTestRule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                PhoneMatchStandingsTabContent(dossier = dossier)
            }
        }
        composeTestRule.onNodeWithTag("standings_live_table_toggle").assertIsDisplayed()
        assertTrue(composeTestRule.onAllNodesWithText("28").fetchSemanticsNodes().isNotEmpty())
        composeTestRule.onNodeWithTag("standings_live_table_toggle").performClick()
        assertTrue(composeTestRule.onAllNodesWithText("25").fetchSemanticsNodes().isNotEmpty())

        composeTestRule.onNodeWithTag("phone_standing_row_1_Al Ettifaq").performClick()
        composeTestRule.onNodeWithText("AFC Champions League").assertIsDisplayed()

        composeTestRule.onNodeWithTag("phone_standings_segment_h2h").performClick()
        composeTestRule.onNodeWithTag("phone_standings_segment_h2h").assertIsSelected()
        composeTestRule.onNodeWithTag("phone_h2h_summary_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("phone_h2h_distribution_bar", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithTag("phone_h2h_form_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Oldest → Latest").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [33], qualifiers = "w320dp-h720dp-port")
    fun phoneUi_rtlScaled2x_emptyStatesRemainHonest() {
        val arabicMatch = buildMatch(homeTeamName = "الاتفاق", awayTeamName = "Al Hazem")
        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalReducedMotion provides true,
                LocalLayoutDirection provides LayoutDirection.Rtl,
                LocalDensity provides Density(density = 1f, fontScale = 2.0f)
            ) {
                PhoneMatchStandingsTabContent(dossier = buildDossier(match = arabicMatch))
            }
        }
        composeTestRule.onNodeWithTag("phone_standings_empty_state").assertIsDisplayed()
        composeTestRule.onNodeWithTag("phone_standings_segment_h2h").performClick()
        composeTestRule.onNodeWithTag("phone_h2h_empty_state").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [33], qualifiers = "w1280dp-h720dp-land")
    fun tvEdition_preservesTvLayout_andNeverDoubleCountsFinishedStandings() {
        EditionResolver.runtimeEditionOverride = SetPlayEdition.TV
        try {
            val finished = buildMatch(status = MatchStatus.FINISHED, homeScore = 2, awayScore = 1)
            val dossier = enricher.buildCompleteDossier(
                finished, MatchCenterEnricher.LiveDossierRawPayload(espnSummaryJson = espnStandingsSummary())
            )
            composeTestRule.setContent {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    MatchCenterFullDialog(dossier = dossier, onDismiss = {}, onWatchOnMenaChannel = {})
                }
            }
            composeTestRule.onNodeWithTag("tv_widescreen_match_center_studio").assertIsDisplayed()
            composeTestRule.onNodeWithTag("match_center_tab_h2h_table").performSemanticsAction(SemanticsActions.OnClick)
            composeTestRule.onNodeWithTag("phone_match_standings_root").assertDoesNotExist()
            composeTestRule.onNodeWithTag("standings_live_table_toggle").assertDoesNotExist()
            assertTrue(composeTestRule.onAllNodesWithText("25").fetchSemanticsNodes().isNotEmpty())
            assertTrue(composeTestRule.onAllNodesWithText("28").fetchSemanticsNodes().isEmpty())
        } finally {
            EditionResolver.runtimeEditionOverride = null
        }
    }
}
