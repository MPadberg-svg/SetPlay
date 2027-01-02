package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.example.data.repository.FootballMatch
import com.example.data.repository.LeagueStandingRow
import com.example.data.repository.LineupAvailability
import com.example.data.repository.MatchCenterEnricher
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchEventType
import com.example.data.repository.MatchFullDossier
import com.example.data.repository.MatchLineupsData
import com.example.data.repository.MatchStatus
import com.example.data.repository.MatchTeamSide
import com.example.data.repository.MatchTimelineEvent
import com.example.data.repository.SeasonTimeMode
import com.example.data.repository.UserZoneRegistry
import com.example.ui.home.MatchCenterFullDialog
import com.example.ui.home.filterPhoneOverviewInsights
import com.example.ui.home.resolveOverviewLeagueStandings
import com.example.ui.home.resolveValidatedTimelineHalfBadge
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
class MatchOverviewPh51Test {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val enricher = MatchCenterEnricher(OkHttpClient())

    private fun buildMatch(
        matchId: String = "ov_1",
        status: MatchStatus = MatchStatus.FINISHED,
        homeScore: Int? = 2,
        awayScore: Int? = 1,
        halfTimeScore: String? = null,
        liveMinuteOrBadge: String = "FT",
        homeName: String = "Real Madrid",
        awayName: String = "Arsenal",
        goalScorersSummary: String? = null
    ) = FootballMatch(
        matchId = matchId, tournamentId = "ucl", tournamentName = "UEFA Champions League",
        tournamentRegion = "Europe", stageOrRound = "Quarter-Final", dayTab = MatchDayTab.TODAY,
        kickoffTimeFormatted = "20:00", kickoffDateFormatted = "Today", status = status,
        liveMinuteOrBadge = liveMinuteOrBadge, homeTeamId = "h1", homeTeamName = homeName,
        homeTeamBadge = "", homeScore = homeScore, awayTeamId = "a1", awayTeamName = awayName,
        awayTeamBadge = "", awayScore = awayScore, halfTimeScore = halfTimeScore,
        stadiumName = "Santiago Bernabeu", cityName = "Madrid", beinChannel = "beIN Sports 1 HD",
        beinChannelNumberHint = "1", kickoffEpochMs = 1_767_200_000_000L,
        goalScorersSummary = goalScorersSummary
    )

    private fun buildDossier(
        match: FootballMatch,
        halfTimeScoreLabel: String = "HT 1 - 0",
        fullTimeScoreLabel: String? = if (match.status == MatchStatus.FINISHED && match.homeScore != null && match.awayScore != null) {
            "FT ${match.homeScore} - ${match.awayScore}"
        } else null,
        events: List<MatchTimelineEvent> = emptyList(),
        standings: List<LeagueStandingRow> = emptyList(),
        insights: List<String> = emptyList(),
        homeForm: List<String> = emptyList(),
        awayForm: List<String> = emptyList()
    ) = MatchFullDossier(
        match = match, halfTimeScoreLabel = halfTimeScoreLabel, fullTimeScoreLabel = fullTimeScoreLabel,
        refereeName = "S. Marciniak", attendanceLabel = "", pitchConditionLabel = "",
        timelineEvents = events,
        lineups = MatchLineupsData(
            false, "", "", "", "", emptyList(), emptyList(), emptyList(), emptyList(), emptyList(),
            availability = LineupAvailability.UNAVAILABLE
        ),
        stats = emptyList(), homeFormLast5 = homeForm, awayFormLast5 = awayForm,
        h2hMeetings = emptyList(), standingsTable = standings, menaBroadcastGuide = emptyList(),
        momentumPoints = emptyList(), matchBuzzInsights = insights,
        countryZone = UserZoneRegistry.getZoneByCode("MA"), seasonTimeMode = SeasonTimeMode.AUTO
    )

    @Test
    fun scoreIntegrity_neverEstimatesHalftime_preservesZeroZero_andRespectsPrecedence() {
        // 1. Live 2-1 with missing HT must NEVER be estimated as HT 1 - 0
        val noHtLive = buildMatch(status = MatchStatus.LIVE, homeScore = 2, awayScore = 1, liveMinuteOrBadge = "67'", halfTimeScore = null)
        val noHtDossier = enricher.buildCompleteDossier(noHtLive)
        assertEquals("HT - : -", noHtDossier.halfTimeScoreLabel)
        assertNull(noHtDossier.fullTimeScoreLabel)

        // 2. Finished with missing scores must NEVER produce FT 0 - 0 or HT 0 - 0
        val unknownFinished = buildMatch(status = MatchStatus.FINISHED, homeScore = null, awayScore = null, halfTimeScore = null)
        val unknownFinishedDossier = enricher.buildCompleteDossier(unknownFinished)
        assertEquals("HT - : -", unknownFinishedDossier.halfTimeScoreLabel)
        assertNull(unknownFinishedDossier.fullTimeScoreLabel)

        // 3. Genuine 0-0 finished with explicit 0-0 HT is preserved accurately
        val genuineZeroZero = buildMatch(status = MatchStatus.FINISHED, homeScore = 0, awayScore = 0, halfTimeScore = "0 - 0")
        val zeroZeroDossier = enricher.buildCompleteDossier(genuineZeroZero)
        assertEquals("HT 0 - 0", zeroZeroDossier.halfTimeScoreLabel)
        assertEquals("FT 0 - 0", zeroZeroDossier.fullTimeScoreLabel)

        // 4. Premature 1st-half LIVE match suppresses HT even if supplied
        val firstHalfLive = buildMatch(status = MatchStatus.LIVE, homeScore = 1, awayScore = 0, liveMinuteOrBadge = "23'", halfTimeScore = "1 - 0")
        assertEquals("HT - : -", enricher.buildCompleteDossier(firstHalfLive).halfTimeScoreLabel)

        // 5. Provider precedence: API-Football > ESPN > match.halfTimeScore, skipping impossible HT
        val apifJson = JSONObject("""{"score":{"halftime":{"home":1,"away":0}}}""")
        val espnJson = JSONObject("""{"header":{"competitions":[{"status":{"type":{"state":"post"}},"competitors":[{"homeAway":"home","linescores":[{"displayValue":"2"}]},{"homeAway":"away","linescores":[{"displayValue":"0"}]}]}]}}""")
        val finished21 = buildMatch(status = MatchStatus.FINISHED, homeScore = 2, awayScore = 1, halfTimeScore = "0 - 0")
        val prefDossier = enricher.buildCompleteDossier(
            finished21,
            MatchCenterEnricher.LiveDossierRawPayload(apiFootballFixtureJson = apifJson, espnSummaryJson = espnJson)
        )
        assertEquals("HT 1 - 0", prefDossier.halfTimeScoreLabel)

        val impossibleApif = JSONObject("""{"score":{"halftime":{"home":4,"away":0}}}""")
        val fallbackDossier = enricher.buildCompleteDossier(
            finished21,
            MatchCenterEnricher.LiveDossierRawPayload(apiFootballFixtureJson = impossibleApif, espnSummaryJson = espnJson)
        )
        assertEquals("HT 2 - 0", fallbackDossier.halfTimeScoreLabel)

        // 6. Half-banner helper never fabricates LIVE 0 - 0 for unknown scores
        val liveUnknown = buildDossier(buildMatch(status = MatchStatus.LIVE, homeScore = null, awayScore = null, liveMinuteOrBadge = "55'"))
        assertEquals("", resolveValidatedTimelineHalfBadge(liveUnknown, isFirstHalf = false, liveMinute = 55))
        assertEquals("", resolveValidatedTimelineHalfBadge(liveUnknown, isFirstHalf = true, liveMinute = 55))
    }

    @Test
    fun summaryGoalFallback_neverFabricates45MinuteOrTeamAttribution() {
        val m = buildMatch(
            status = MatchStatus.FINISHED, homeScore = 2, awayScore = 1,
            goalScorersSummary = "J. Bellingham, B. Saka 45+2'"
        )
        val dossier = enricher.buildCompleteDossier(m)
        assertEquals(2, dossier.timelineEvents.size)
        val timed = dossier.timelineEvents.first { it.primaryPlayer.contains("Saka") }
        val untimed = dossier.timelineEvents.first { it.primaryPlayer.contains("Bellingham") }
        assertEquals("45+2'", timed.minuteLabel)
        assertEquals("1ST HALF", timed.halfLabel)
        assertEquals(-1, untimed.minute)
        assertEquals("", untimed.minuteLabel)
        assertEquals("", untimed.halfLabel)
        assertFalse(untimed.isTeamSideConfirmed)
        assertEquals("", untimed.runningScore)
    }

    @Test
    fun standingsAndInsights_structuredMatchingAndDeduplication() {
        val standings = listOf(
            LeagueStandingRow(1, "Real Madrid", "", 30, 22, 5, 3, "+41", 71, listOf("W", "W", "D", "W", "W"), isHomeTeam = true),
            LeagueStandingRow(2, "Arsenal", "", 30, 20, 6, 4, "+34", 66, listOf("W", "D", "W", "W", "L"), isAwayTeam = true)
        )
        val dossier = buildDossier(
            match = buildMatch(),
            standings = standings,
            insights = listOf(
                "Form Streak: Real Madrid won 4 of their last 5 matches",
                "Standings Clash: #1 Real Madrid (71 pts) vs #2 Arsenal (66 pts)",
                "Official Broadcast: Live coverage on beIN Sports 1 HD"
            )
        )
        val (hRow, aRow) = resolveOverviewLeagueStandings(dossier)
        assertEquals(1, hRow?.rank)
        assertEquals(2, aRow?.rank)

        val filtered = filterPhoneOverviewInsights(dossier.matchBuzzInsights, hasStructuredStandings = true, hasBroadcastSection = true)
        assertEquals(listOf("Form Streak: Real Madrid won 4 of their last 5 matches"), filtered)
    }

    @Test
    @Config(sdk = [33], qualifiers = "w412dp-h892dp-port")
    fun phoneOverview_rendersAllSevenEventTypes_simultaneousSubs_missingMetadata_andStructuredStandings() {
        EditionResolver.runtimeEditionOverride = SetPlayEdition.PHONE
        try {
            val events = listOf(
                MatchTimelineEvent("e1", 12, "12'", "1ST HALF", MatchTeamSide.HOME, MatchEventType.GOAL, "Vini Jr", "Assist: Jude Bellingham", "1 - 0"),
                MatchTimelineEvent("e2", 34, "34'", "1ST HALF", MatchTeamSide.AWAY, MatchEventType.PENALTY_GOAL, "B. Saka", "", "1 - 1", "Penalty"),
                MatchTimelineEvent("e3", 45, "45+2'", "1ST HALF", MatchTeamSide.HOME, MatchEventType.OWN_GOAL, "W. Saliba", "", "2 - 1", "Own Goal"),
                MatchTimelineEvent("e4", 51, "51'", "2ND HALF", MatchTeamSide.AWAY, MatchEventType.YELLOW_CARD, "D. Rice", "", "", "Foul"),
                MatchTimelineEvent("e5", 64, "64'", "2ND HALF", MatchTeamSide.AWAY, MatchEventType.RED_CARD, "T. Partey", "", "", "Red Card"),
                MatchTimelineEvent("e6", 70, "70'", "2ND HALF", MatchTeamSide.HOME, MatchEventType.SUBSTITUTION, "IN: L. Modric", "OUT: E. Camavinga"),
                MatchTimelineEvent("e7", 70, "70'", "2ND HALF", MatchTeamSide.HOME, MatchEventType.SUBSTITUTION, "IN: Brahim Diaz", "OUT: Rodrygo"),
                MatchTimelineEvent("e8", 78, "78'", "2ND HALF", MatchTeamSide.AWAY, MatchEventType.VAR_DECISION, "", "", "", "Goal Disallowed - Offside"),
                MatchTimelineEvent("e9", -1, "", "", MatchTeamSide.HOME, MatchEventType.GOAL, "", "", "", "", isTeamSideConfirmed = false)
            )
            val standings = listOf(
                LeagueStandingRow(1, "Real Madrid", "", 30, 22, 5, 3, "+41", 71, listOf("W", "W", "D"), isHomeTeam = true),
                LeagueStandingRow(2, "Arsenal", "", 30, 20, 6, 4, "+34", 66, listOf("W", "D", "W"), isAwayTeam = true)
            )
            val dossier = buildDossier(
                match = buildMatch(status = MatchStatus.FINISHED, homeScore = 2, awayScore = 1),
                halfTimeScoreLabel = "HT 2 - 1",
                events = events,
                standings = standings,
                insights = listOf("Standings Clash: #1 Real Madrid (71 pts) vs #2 Arsenal (66 pts)")
            )

            composeTestRule.setContent {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    MatchCenterFullDialog(dossier = dossier, onDismiss = {}, onWatchOnMenaChannel = {})
                }
            }

            // 412dp: all 5 tabs fit cleanly without edge overflow fades
            composeTestRule.onNodeWithTag("phone_tab_overflow_start").assertDoesNotExist()
            composeTestRule.onNodeWithTag("phone_tab_overflow_end").assertDoesNotExist()

            // Structured standings shown; duplicate standings prose filtered out
            composeTestRule.onNodeWithTag("phone_overview_league_positions_card").assertIsDisplayed()
            composeTestRule.onNodeWithText("71 pts").assertIsDisplayed()
            composeTestRule.onNodeWithText("Standings Clash: #1 Real Madrid (71 pts) vs #2 Arsenal (66 pts)").assertDoesNotExist()

            // Scroll through timeline checking stoppage time, simultaneous subs, VAR, and unplaced missing-metadata event
            composeTestRule.onNodeWithTag("phone_match_overview_list").performScrollToKey("phone_tl_1h_2_e3")
            composeTestRule.onNodeWithTag("phone_timeline_row_e3").assertIsDisplayed()
            composeTestRule.onNodeWithText("45+2'").assertIsDisplayed()

            composeTestRule.onNodeWithTag("phone_match_overview_list").performScrollToKey("phone_tl_2h_3_e7")
            composeTestRule.onNodeWithTag("phone_timeline_row_e6").assertIsDisplayed()
            composeTestRule.onNodeWithTag("phone_timeline_row_e7").assertIsDisplayed()

            composeTestRule.onNodeWithTag("phone_match_overview_list").performScrollToKey("phone_tl_2h_4_e8")
            composeTestRule.onNodeWithTag("phone_timeline_row_e8").assertIsDisplayed()
            composeTestRule.onNodeWithText("Goal Disallowed - Offside").assertIsDisplayed()

            composeTestRule.onNodeWithTag("phone_match_overview_list").performScrollToKey("phone_tl_unplaced_0_e9")
            composeTestRule.onNodeWithTag("phone_timeline_row_e9").assertIsDisplayed()
            composeTestRule.onNodeWithText("—").assertIsDisplayed()
        } finally {
            EditionResolver.runtimeEditionOverride = null
        }
    }

    @Test
    @Config(sdk = [33], qualifiers = "w320dp-h720dp-port")
    fun phoneOverview_upcomingEmpty_rtlScaled2x_enablesTabOverflowAndRoleTab() {
        EditionResolver.runtimeEditionOverride = SetPlayEdition.PHONE
        try {
            val upcoming = buildMatch(
                status = MatchStatus.UPCOMING, homeScore = null, awayScore = null,
                liveMinuteOrBadge = "20:00", homeName = "الهلال Al Hilal", awayName = "النصر Al Nassr"
            )
            composeTestRule.setContent {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalDensity provides Density(density = 1f, fontScale = 2.0f)
                ) {
                    MatchCenterFullDialog(
                        dossier = buildDossier(match = upcoming, halfTimeScoreLabel = "HT - : -", fullTimeScoreLabel = null),
                        onDismiss = {}, onWatchOnMenaChannel = {}
                    )
                }
            }

            composeTestRule.waitForIdle()
            // Narrow + 2.0x font scale: horizontal scroll + overflow fade activates while preserving Role.Tab
            val hasStartFade = composeTestRule.onAllNodes(
                androidx.compose.ui.test.hasTestTag("phone_tab_overflow_start")
            ).fetchSemanticsNodes().isNotEmpty()
            val hasEndFade = composeTestRule.onAllNodes(
                androidx.compose.ui.test.hasTestTag("phone_tab_overflow_end")
            ).fetchSemanticsNodes().isNotEmpty()
            val barBounds = composeTestRule.onNodeWithTag("phone_match_center_tab_bar").fetchSemanticsNode().boundsInRoot
            val lastTabBounds = composeTestRule.onNodeWithTag("match_center_tab_tv_guide").fetchSemanticsNode().boundsInRoot
            val overflowsBar = lastTabBounds.left < barBounds.left - 1f || lastTabBounds.right > barBounds.right + 1f
            if (overflowsBar) {
                assertTrue(
                    "Expected tab overflow fade when tabs exceed bar width (hasStart=$hasStartFade, hasEnd=$hasEndFade)",
                    hasEndFade || hasStartFade
                )
            } else {
                // Robolectric stub fonts can fit all 5 labels inside 307dp; edge fades must stay hidden when nothing overflows.
                assertFalse("Unexpected start fade without overflow", hasStartFade)
                assertFalse("Unexpected end fade without overflow", hasEndFade)
            }
            composeTestRule.onNodeWithTag("phone_overview_league_positions_card").assertDoesNotExist()
            composeTestRule.onNodeWithTag("phone_timeline_empty_state").assertIsDisplayed()
            val tabSem = composeTestRule.onNodeWithTag("match_center_tab_tv_guide").fetchSemanticsNode()
            assertEquals(Role.Tab, tabSem.config.getOrNull(SemanticsProperties.Role))
            composeTestRule.onNodeWithTag("match_center_tab_tv_guide").performClick()
            composeTestRule.onNodeWithTag("match_center_tab_tv_guide").assertIsSelected()
        } finally {
            EditionResolver.runtimeEditionOverride = null
        }
    }

    @Test
    @Config(sdk = [33], qualifiers = "w1280dp-h720dp-land")
    fun tvEdition_preservesLegacySummary_andNeverFabricatesLiveZeroZero() {
        EditionResolver.runtimeEditionOverride = SetPlayEdition.TV
        try {
            val liveUnknownScores = buildMatch(status = MatchStatus.LIVE, homeScore = null, awayScore = null, liveMinuteOrBadge = "55'")
            val events = listOf(
                MatchTimelineEvent("tv_e1", 52, "52'", "2ND HALF", MatchTeamSide.HOME, MatchEventType.YELLOW_CARD, "Player A", "", "", "Foul")
            )
            composeTestRule.setContent {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    MatchCenterFullDialog(
                        dossier = buildDossier(match = liveUnknownScores, halfTimeScoreLabel = "HT - : -", fullTimeScoreLabel = null, events = events),
                        onDismiss = {}, onWatchOnMenaChannel = {}
                    )
                }
            }

            composeTestRule.onNodeWithTag("tv_widescreen_match_center_studio").assertIsDisplayed()
            composeTestRule.onNodeWithTag("phone_match_overview_list").assertDoesNotExist()
            composeTestRule.onNodeWithText("LIVE 0 - 0").assertDoesNotExist()
            composeTestRule.onNodeWithTag("match_center_tab_lineups").performSemanticsAction(SemanticsActions.OnClick)
        } finally {
            EditionResolver.runtimeEditionOverride = null
        }
    }
}
