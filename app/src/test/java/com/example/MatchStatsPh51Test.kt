package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.example.data.repository.FootballMatch
import com.example.data.repository.LineupAvailability
import com.example.data.repository.MatchCenterEnricher
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchEventType
import com.example.data.repository.MatchFullDossier
import com.example.data.repository.MatchLineupsData
import com.example.data.repository.MatchShotPoint
import com.example.data.repository.MatchStatComparison
import com.example.data.repository.MatchStatus
import com.example.data.repository.MatchTeamSide
import com.example.data.repository.MatchTimelineEvent
import com.example.data.repository.PitchPlayerNode
import com.example.data.repository.SeasonTimeMode
import com.example.data.repository.ShotOutcome
import com.example.data.repository.StatComparisonKind
import com.example.data.repository.UserZoneRegistry
import com.example.ui.home.MatchCenterFullDialog
import com.example.ui.home.PhoneMatchStatsTabContent
import com.example.ui.home.computePhoneStatBarGeometry
import com.example.ui.home.extractTrustworthyPossession
import com.example.ui.home.resolveShotMapDisplayMetrics
import com.example.ui.theme.LocalReducedMotion
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
import okhttp3.OkHttpClient
import org.json.JSONObject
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MatchStatsPh51Test {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val enricher = MatchCenterEnricher(OkHttpClient())

    private fun buildMatch(
        matchId: String = "st_1",
        status: MatchStatus = MatchStatus.FINISHED,
        homeName: String = "Al Kholood",
        awayName: String = "Al Hazem"
    ) = FootballMatch(
        matchId = matchId, tournamentId = "spl", tournamentName = "Saudi Pro League",
        tournamentRegion = "Asia", stageOrRound = "Matchday 28", dayTab = MatchDayTab.TODAY,
        kickoffTimeFormatted = "19:00", kickoffDateFormatted = "Today", status = status,
        liveMinuteOrBadge = if (status == MatchStatus.FINISHED) "FT" else "64'",
        homeTeamId = "h1", homeTeamName = homeName, homeTeamBadge = "", homeScore = 2,
        awayTeamId = "a1", awayTeamName = awayName, awayTeamBadge = "", awayScore = 1,
        halfTimeScore = "1 - 0", stadiumName = "Ar Rass Stadium", cityName = "Ar Rass",
        beinChannel = "SSC 1 HD", beinChannelNumberHint = "1", kickoffEpochMs = 1_767_200_000_000L
    )

    private fun buildDossier(
        match: FootballMatch = buildMatch(),
        stats: List<MatchStatComparison> = emptyList(),
        shotMap: List<MatchShotPoint> = emptyList()
    ) = MatchFullDossier(
        match = match, halfTimeScoreLabel = "HT 1 - 0",
        fullTimeScoreLabel = if (match.status == MatchStatus.FINISHED) "FT 2 - 1" else null,
        refereeName = "Referee", attendanceLabel = "", pitchConditionLabel = "",
        timelineEvents = emptyList(),
        lineups = MatchLineupsData(
            false, "", "", "", "", emptyList(), emptyList(), emptyList(), emptyList(), emptyList(),
            availability = LineupAvailability.UNAVAILABLE
        ),
        stats = stats, homeFormLast5 = emptyList(), awayFormLast5 = emptyList(),
        h2hMeetings = emptyList(), standingsTable = emptyList(), menaBroadcastGuide = emptyList(),
        momentumPoints = emptyList(), matchBuzzInsights = emptyList(),
        countryZone = UserZoneRegistry.getZoneByCode("MA"), seasonTimeMode = SeasonTimeMode.AUTO,
        shotMap = shotMap
    )

    @Test
    fun shotMapIntegrity_noSyntheticShots_andStrictCoordinateTeamOutcomeValidation() {
        val match = buildMatch()
        val goalTimeline = listOf(
            MatchTimelineEvent(
                id = "g1", minute = 18, minuteLabel = "18'", halfLabel = "1ST HALF", teamSide = MatchTeamSide.HOME,
                eventType = MatchEventType.GOAL, primaryPlayer = "Striker A"
            ),
            MatchTimelineEvent(
                id = "g2", minute = 55, minuteLabel = "55'", halfLabel = "2ND HALF", teamSide = MatchTeamSide.AWAY,
                eventType = MatchEventType.PENALTY_GOAL, primaryPlayer = "Striker B"
            )
        )
        val lineupsWithShots = MatchLineupsData(
            isConfirmed = true, homeFormation = "4-3-3", awayFormation = "4-4-2",
            homeCoach = "", awayCoach = "",
            homeStartingXI = listOf(
                PitchPlayerNode(
                    playerId = "p1", name = "Striker A", shortName = "Striker A", jerseyNumber = 9,
                    positionCode = "ST", rowIndex = 3, colIndex = 0, colCountInRow = 1,
                    rating = 7.8, goals = 1, shotsTotal = 4, shotsOnTarget = 2, expectedGoals = 0.88
                )
            ),
            awayStartingXI = emptyList(), homeBench = emptyList(), awayBench = emptyList(),
            missingPlayers = emptyList()
        )

        // No provider shotmap -> MUST return emptyList(), never synthetic shots from goals or player totals
        val built = enricher.buildShotMapForMatch(
            match = match, sofascoreShotmapJson = null,
            timelineEvents = goalTimeline, lineups = lineupsWithShots, isPlayedOrLive = true
        )
        assertTrue("Synthetic fallback shots must never be generated", built.isEmpty())

        // Strict provider parsing validation
        val mixedShotJson = """
            {
              "shotmap": [
                { "id": "missing_team", "shotType": "goal", "xg": 0.4, "time": 12, "playerCoordinates": { "x": 10.0, "y": 50.0 } },
                { "id": "missing_coords", "isHome": true, "shotType": "save", "xg": 0.2, "time": 20 },
                { "id": "nan_coords", "isHome": false, "shotType": "miss", "playerCoordinates": { "x": "bad", "y": 40.0 } },
                { "id": "valid_zero_xg_unknown", "isHome": true, "shotType": "deflection_weird", "xg": 0.0, "playerCoordinates": { "x": 12.0, "y": 48.0 } },
                { "id": "valid_no_xg", "isHome": false, "shotType": "miss", "time": 61, "playerCoordinates": { "x": 18.0, "y": 62.0 } }
              ]
            }
        """.trimIndent()

        val parsed = enricher.parseSofascoreShotMapJson(mixedShotJson)
        assertEquals(2, parsed.size)

        val noXgShot = parsed.first { it.id == "valid_no_xg" }
        assertEquals(MatchTeamSide.AWAY, noXgShot.teamSide)
        assertEquals(ShotOutcome.OFF_TARGET, noXgShot.outcome)
        assertFalse("Missing xG must not be treated as explicit or defaulted to 0.08", noXgShot.hasExplicitXg)
        assertEquals(0.0, noXgShot.xg, 0.0001)
        assertEquals(61, noXgShot.minute)

        val zeroXgUnknown = parsed.first { it.id == "valid_zero_xg_unknown" }
        assertEquals(MatchTeamSide.HOME, zeroXgUnknown.teamSide)
        assertEquals(ShotOutcome.UNKNOWN, zeroXgUnknown.outcome)
        assertTrue("Genuine 0.0 xG must remain distinguished from missing", zeroXgUnknown.hasExplicitXg)
        assertEquals(0.0, zeroXgUnknown.xg, 0.0001)
        assertFalse("Missing minute must not default to 45", zeroXgUnknown.hasExplicitMinute)
        assertEquals(0, zeroXgUnknown.minute)
    }

    @Test
    fun statsAccuracy_possession99TotalShotsInsideBoxRatiosAndAggregateXgPrecedence() {
        val match = buildMatch()
        val apifJson = JSONObject(
            """
            {"statistics":[
              {"team":{"name":"Al Hazem"},"statistics":[
                {"type":"Ball Possession","value":"35%"},{"type":"Total Shots","value":"9"},
                {"type":"Shots insidebox","value":"4"},{"type":"Touches in Penalty Box","value":"14"},
                {"type":"Big Chances","value":"0"},{"type":"Corner Kicks","value":"4"},
                {"type":"Passes %","value":"82%"},{"type":"Fouls","value":"9"},
                {"type":"Red Cards","value":0},{"type":"expected_goals","value":"0.94"},
                {"type":"Offsides","value":null},{"type":"Goalkeeper Saves","value":"N/A"}
              ]},
              {"team":{"name":"Al Kholood"},"statistics":[
                {"type":"Ball Possession","value":"64%"},{"type":"Total Shots","value":"15"},
                {"type":"Shots insidebox","value":"11"},{"type":"Touches in Penalty Box","value":"27"},
                {"type":"Big Chances","value":"4"},{"type":"Corner Kicks","value":"0"},
                {"type":"Passes %","value":"88%"},{"type":"Fouls","value":"14"},
                {"type":"Red Cards","value":0},{"type":"expected_goals","value":"2.18"},
                {"type":"Offsides","value":"2"},{"type":"Goalkeeper Saves","value":"3"}
              ]}
            ]}
            """.trimIndent()
        )
        val dossier = enricher.buildCompleteDossier(
            match = match,
            raw = MatchCenterEnricher.LiveDossierRawPayload(apiFootballFixtureJson = apifJson)
        )

        // Team order resolved safely by club name (Al Kholood = HOME, Al Hazem = AWAY)
        val poss = extractTrustworthyPossession(dossier.stats)
        assertNotNull(poss)
        assertEquals(64f, poss!!.homePct, 0.01f)
        assertEquals(35f, poss.awayPct, 0.01f)
        assertEquals("64%", poss.homeDisplayText)
        assertEquals("35%", poss.awayDisplayText)

        // Shots insidebox -> Shots Inside Box (distinct from Touches in Penalty Box)
        assertTrue(dossier.stats.any { it.statLabel == "Shots Inside Box" && it.homeValueText == "11" && it.awayValueText == "4" })
        assertTrue(dossier.stats.any { it.statLabel == "Touches in Penalty Box" && it.homeValueText == "27" && it.awayValueText == "14" })

        // Null / malformed stats omitted (never converted to 0)
        assertFalse(dossier.stats.any { it.statLabel == "Offsides" })
        assertFalse(dossier.stats.any { it.statLabel == "Goalkeeper Saves" })

        // Genuine 4-0, 0-4, 0-0, equal, negative discipline, and independent percentage geometry
        val fourZero = computePhoneStatBarGeometry(dossier.stats.first { it.statLabel == "Big Chances" })
        assertEquals(1.0f, fourZero.homeFraction, 0.001f)
        assertEquals(0.0f, fourZero.awayFraction, 0.001f)
        assertTrue(fourZero.homeAdvantage)

        val zeroFour = computePhoneStatBarGeometry(dossier.stats.first { it.statLabel == "Corner Kicks" })
        assertEquals(0.0f, zeroFour.homeFraction, 0.001f)
        assertEquals(1.0f, zeroFour.awayFraction, 0.001f)
        assertTrue(zeroFour.awayAdvantage)

        val zeroZero = computePhoneStatBarGeometry(dossier.stats.first { it.statLabel == "Red Cards" })
        assertEquals(0.0f, zeroZero.homeFraction, 0.001f)
        assertEquals(0.0f, zeroZero.awayFraction, 0.001f)
        assertTrue(zeroZero.isTie)

        val fouls = computePhoneStatBarGeometry(dossier.stats.first { it.statLabel == "Fouls Committed" })
        assertTrue(fouls.isNegativeMetric)
        assertFalse("More fouls must never be highlighted as superior", fouls.homeAdvantage)
        assertFalse(fouls.awayAdvantage)

        val passAcc = computePhoneStatBarGeometry(dossier.stats.first { it.statLabel == "Pass Accuracy" })
        assertTrue(passAcc.isIndependentPercentage)
        assertEquals(0.88f, passAcc.homeFraction, 0.001f)
        assertEquals(0.82f, passAcc.awayFraction, 0.001f)

        // Aggregate xG exists without shot map -> map hidden, aggregate stat preserved
        assertNull(resolveShotMapDisplayMetrics(dossier))

        // Partial shot map must NOT replace complete provider aggregate xG (2.18 vs 0.94)
        val withPartialShots = dossier.copy(
            shotMap = listOf(
                MatchShotPoint("s1", 21, "Player", MatchTeamSide.HOME, ShotOutcome.GOAL, 0.42, 0.65, 0.5f, 0.2f),
                MatchShotPoint("s2", 44, "Player 2", MatchTeamSide.AWAY, ShotOutcome.OFF_TARGET, 0.0, 0.0, 0.3f, 0.4f, hasExplicitXg = false, hasExplicitXgot = false)
            )
        )
        val metrics = resolveShotMapDisplayMetrics(withPartialShots)
        assertNotNull(metrics)
        assertEquals(2.18, metrics!!.homeXg, 0.001)
        assertEquals(0.94, metrics.awayXg, 0.001)
        assertTrue(metrics.isIncompleteCoverage)
        assertEquals(24, metrics.expectedTotalShots)

        // Verified shot locations WITHOUT xG remain renderable without fabricating xG
        val locationsOnly = buildDossier(
            shotMap = listOf(
                MatchShotPoint("loc1", 15, "P", MatchTeamSide.HOME, ShotOutcome.ON_TARGET_SAVED, 0.0, 0.0, 0.45f, 0.25f, hasExplicitXg = false, hasExplicitXgot = false)
            )
        )
        val locMetrics = resolveShotMapDisplayMetrics(locationsOnly)
        assertNotNull(locMetrics)
        assertFalse(locMetrics!!.hasAnyXgOrXgot)

        // Partial single-stat TheSportsDB payload retained (no arbitrary >=3 cutoff)
        val partialTsdb = JSONObject("""{ "eventstats": [ { "strStat": "Total Shots", "intHome": "5", "intAway": "5" } ] }""")
        val partialDossier = enricher.buildCompleteDossier(
            match = match,
            raw = MatchCenterEnricher.LiveDossierRawPayload(tsdbStatsJson = partialTsdb)
        )
        assertEquals(1, partialDossier.stats.size)
        assertTrue(computePhoneStatBarGeometry(partialDossier.stats.first()).isTie)
    }

    @Test
    fun phoneStats_possessionRingsGroupedSectionsRefreshCategoryFilterAndRtl2x() {
        val baseStats = listOf(
            MatchStatComparison("Ball Possession", "64%", "35%", 0.646f, isKeyMetric = true, category = "Top Stats", homeNumericValue = 64.0, awayNumericValue = 35.0, comparisonKind = StatComparisonKind.POSSESSION_PERCENTAGE),
            MatchStatComparison("Expected Goals (xG)", "2.18", "0.94", 0.698f, isKeyMetric = true, category = "Shots & xG", homeNumericValue = 2.18, awayNumericValue = 0.94),
            MatchStatComparison("Shots Inside Box", "11", "4", 0.733f, category = "Shots & xG", homeNumericValue = 11.0, awayNumericValue = 4.0),
            MatchStatComparison("Big Chances", "4", "0", 1.0f, isKeyMetric = true, category = "Shots & xG", homeNumericValue = 4.0, awayNumericValue = 0.0),
            MatchStatComparison("Pass Accuracy", "88%", "82%", 0.88f, category = "Passes", homeNumericValue = 88.0, awayNumericValue = 82.0, comparisonKind = StatComparisonKind.INDEPENDENT_PERCENTAGE),
            MatchStatComparison("Corner Kicks", "0", "4", 0.0f, isKeyMetric = true, category = "Top Stats", homeNumericValue = 0.0, awayNumericValue = 4.0),
            MatchStatComparison("Red Cards", "0", "0", 0.5f, category = "Defense & Duels", homeNumericValue = 0.0, awayNumericValue = 0.0)
        )
        val dossierState = mutableStateOf(buildDossier(stats = baseStats, shotMap = emptyList()))

        composeTestRule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                PhoneMatchStatsTabContent(dossier = dossierState.value)
            }
        }

        // Possession rings displayed with independent 64% and 35%, and NOT duplicated as a row
        composeTestRule.onNodeWithTag("phone_possession_hero_card").assertIsDisplayed()
        assertEquals(1, composeTestRule.onAllNodesWithText("64%").fetchSemanticsNodes().size)
        assertEquals(1, composeTestRule.onAllNodesWithText("35%").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithTag("match_shotmap_canvas").assertDoesNotExist()
        composeTestRule.onNodeWithTag("phone_stats_group_shooting").assertIsDisplayed()

        // Filter to Passes category -> Possession card hides, Passing group shown
        composeTestRule.onNodeWithTag("stat_cat_chip_passes").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("phone_possession_hero_card").assertDoesNotExist()
        composeTestRule.onNodeWithTag("phone_stats_group_passing").assertIsDisplayed()
        composeTestRule.onNodeWithText("88%").assertIsDisplayed()
        composeTestRule.onNodeWithText("82%").assertIsDisplayed()

        // Live refresh adds verified shots; switch to Shots & xG -> shot map & filters appear
        dossierState.value = dossierState.value.copy(
            shotMap = listOf(
                MatchShotPoint("s1", 20, "A", MatchTeamSide.HOME, ShotOutcome.GOAL, 0.45, 0.72, 0.48f, 0.22f),
                MatchShotPoint("s2", 52, "B", MatchTeamSide.AWAY, ShotOutcome.BLOCKED, 0.11, 0.0, 0.62f, 0.35f)
            )
        )
        composeTestRule.onNodeWithTag("stat_cat_chip_shots_and_xg").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("match_shotmap_canvas").assertIsDisplayed()
        composeTestRule.onNodeWithTag("phone_shotmap_filter_home").performClick()
        composeTestRule.onNodeWithTag("phone_shotmap_filter_away").performClick()
        composeTestRule.onNodeWithTag("phone_shotmap_filter_all").performClick()
    }

    @Test
    fun phoneStats_emptyAndRtl2xArabicLatinStability() {
        val showEmpty = mutableStateOf(true)
        val rtlDossier = buildDossier(
            match = buildMatch(homeName = "الخلود", awayName = "Al Hazem"),
            stats = listOf(
                MatchStatComparison("Ball Possession", "64%", "35%", 0.646f, isKeyMetric = true, category = "Top Stats", homeNumericValue = 64.0, awayNumericValue = 35.0, comparisonKind = StatComparisonKind.POSSESSION_PERCENTAGE),
                MatchStatComparison("Big Chances", "4", "0", 1.0f, category = "Shots & xG", homeNumericValue = 4.0, awayNumericValue = 0.0),
                MatchStatComparison("Goalkeeper Saves", "3", "3", 0.5f, category = "Goalkeeping", homeNumericValue = 3.0, awayNumericValue = 3.0)
            )
        )

        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalReducedMotion provides true,
                LocalLayoutDirection provides LayoutDirection.Rtl,
                LocalDensity provides Density(density = 2f, fontScale = 2.0f)
            ) {
                PhoneMatchStatsTabContent(dossier = if (showEmpty.value) buildDossier() else rtlDossier)
            }
        }

        composeTestRule.onNodeWithTag("phone_stats_empty_state").assertIsDisplayed()

        showEmpty.value = false
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("phone_possession_hero_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("phone_match_stats_list").performScrollToKey("group_GOALKEEPING")
        composeTestRule.onNodeWithTag("phone_stats_group_goalkeeping").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp-land")
    fun tvStats_preservesLegacyTvPresentationWithSharedCorrections() {
        EditionResolver.runtimeEditionOverride = SetPlayEdition.TV
        try {
            val dossier = buildDossier(
                stats = listOf(
                    MatchStatComparison("Ball Possession", "64%", "35%", 0.646f, isKeyMetric = true, category = "Top Stats", homeNumericValue = 64.0, awayNumericValue = 35.0, comparisonKind = StatComparisonKind.POSSESSION_PERCENTAGE),
                    MatchStatComparison("Shots Inside Box", "4", "0", 1.0f, category = "Shots & xG", homeNumericValue = 4.0, awayNumericValue = 0.0),
                    MatchStatComparison("Corner Kicks", "0", "4", 0.0f, category = "Top Stats", homeNumericValue = 0.0, awayNumericValue = 4.0)
                )
            )
            composeTestRule.setContent {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    MatchCenterFullDialog(
                        dossier = dossier, onDismiss = {}, onWatchOnMenaChannel = {}
                    )
                }
            }

            composeTestRule.onNodeWithTag("match_center_tab_stats")
                .performSemanticsAction(SemanticsActions.OnClick)
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag("phone_match_stats_list").assertDoesNotExist()
            composeTestRule.onNodeWithTag("phone_possession_hero_card").assertDoesNotExist()
            composeTestRule.onNodeWithTag("match_stats_category_row").assertExists()
            composeTestRule.onNodeWithText("Shots Inside Box").assertExists()
        } finally {
            EditionResolver.runtimeEditionOverride = null
        }
    }
}
