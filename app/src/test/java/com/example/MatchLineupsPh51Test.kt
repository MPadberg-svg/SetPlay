package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.repository.FootballMatch
import com.example.data.repository.LineupAvailability
import com.example.data.repository.MatchCenterEnricher
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchFullDossier
import com.example.data.repository.MatchLineupsData
import com.example.data.repository.MatchStatus
import com.example.data.repository.PitchPlayerNode
import com.example.data.repository.PlayerStatKeys
import com.example.data.repository.SeasonTimeMode
import com.example.data.repository.UserZoneRegistry
import com.example.ui.home.MatchCenterFullDialog
import com.example.ui.home.PhoneMatchLineupsTabContent
import com.example.ui.home.buildTruthfulPlayerStatItems
import com.example.ui.home.computeAdaptivePhonePitchLayout
import com.example.ui.home.computeFormationLineSegments
import com.example.ui.home.computeTeamRatingSummary
import com.example.ui.theme.LocalReducedMotion
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MatchLineupsPh51Test {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val enricher = MatchCenterEnricher(OkHttpClient())

    private fun buildMatch(
        matchId: String = "ln_1",
        status: MatchStatus = MatchStatus.FINISHED,
        homeName: String = "Real Madrid",
        awayName: String = "Arsenal"
    ) = FootballMatch(
        matchId = matchId, tournamentId = "ucl", tournamentName = "UEFA Champions League",
        tournamentRegion = "Europe", stageOrRound = "Quarter-Final", dayTab = MatchDayTab.TODAY,
        kickoffTimeFormatted = "20:00", kickoffDateFormatted = "Today", status = status,
        liveMinuteOrBadge = if (status == MatchStatus.FINISHED) "FT" else "67'",
        homeTeamId = "h1", homeTeamName = homeName, homeTeamBadge = "", homeScore = 2,
        awayTeamId = "a1", awayTeamName = awayName, awayTeamBadge = "", awayScore = 1,
        halfTimeScore = "1 - 0", stadiumName = "Santiago Bernabeu", cityName = "Madrid",
        beinChannel = "beIN Sports 1 HD", beinChannelNumberHint = "1",
        kickoffEpochMs = 1_767_200_000_000L
    )

    private fun buildFormationStarters(rows: List<Int>, prefix: String = "p"): List<PitchPlayerNode> {
        val list = mutableListOf<PitchPlayerNode>()
        var num = 1
        rows.forEachIndexed { rowIdx, count ->
            for (col in 0 until count) {
                val pos = when (rowIdx) { 0 -> "GK"; 1 -> "CB"; rows.lastIndex -> "ST"; else -> "CM" }
                list.add(
                    PitchPlayerNode(
                        playerId = "${prefix}_${rowIdx}_$col", name = "Player $num",
                        shortName = "Player$num", jerseyNumber = num, positionCode = pos,
                        rowIndex = rowIdx, colIndex = col, colCountInRow = count,
                        rating = if (num == 10) 8.4 else 0.0, isMvp = num == 10, isCaptain = num == 4,
                        goals = if (num == 10) 1 else 0, minutesPlayed = if (num == 10) 90 else 0,
                        shotsTotal = if (num == 10) 3 else 0,
                        availableStats = if (num == 10) setOf(PlayerStatKeys.RATING, PlayerStatKeys.MINUTES, PlayerStatKeys.SHOTS_TOTAL) else emptySet()
                    )
                )
                num++
            }
        }
        return list
    }

    private fun buildDossier(
        match: FootballMatch = buildMatch(),
        lineups: MatchLineupsData
    ) = MatchFullDossier(
        match = match, halfTimeScoreLabel = "HT 1 - 0",
        fullTimeScoreLabel = if (match.status == MatchStatus.FINISHED) "FT 2 - 1" else null,
        refereeName = "S. Marciniak", attendanceLabel = "", pitchConditionLabel = "",
        timelineEvents = emptyList(), lineups = lineups, stats = emptyList(),
        homeFormLast5 = emptyList(), awayFormLast5 = emptyList(), h2hMeetings = emptyList(),
        standingsTable = emptyList(), menaBroadcastGuide = emptyList(), momentumPoints = emptyList(),
        matchBuzzInsights = emptyList(), countryZone = UserZoneRegistry.getZoneByCode("MA"),
        seasonTimeMode = SeasonTimeMode.AUTO
    )

    @Test
    fun adaptivePitchLayout_noOverlapAcrossFormationsWidthsAndFontScales() {
        val formations = listOf(
            listOf(1, 4, 2, 3, 1), // 4-2-3-1
            listOf(1, 4, 3, 3),    // 4-3-3
            listOf(1, 3, 4, 3),    // 3-4-3
            listOf(1, 5, 3, 2),    // 5-3-2
            listOf(1, 3, 2, 1)     // uneven incomplete squad (7 players)
        )
        val widths = listOf(320f, 360f, 420f)
        val scales = listOf(1.0f, 1.3f, 2.0f)

        formations.forEach { rows ->
            val starters = buildFormationStarters(rows)
            widths.forEach { w ->
                scales.forEach { scale ->
                    val plan = computeAdaptivePhonePitchLayout(starters, w, scale)
                    assertFalse("Expected pitch layout on w=$w scale=$scale rows=$rows", plan.requiresAccessibleListFallback)
                    assertEquals(starters.size, plan.placements.size)
                    plan.placements.forEach { p ->
                        assertTrue("Width >= 48dp", p.markerWidth >= 48.dp)
                        assertTrue("Height >= 48dp", p.markerHeight >= 48.dp)
                        assertTrue("Left >= 0", p.touchBoundsLeft >= 0.dp)
                        assertTrue("Right <= width", p.touchBoundsRight <= w.dp)
                        assertTrue("Top >= 0", p.touchBoundsTop >= 0.dp)
                        assertTrue("Bottom <= pitchHeight", p.touchBoundsBottom <= plan.pitchHeight)
                    }
                    for (i in plan.placements.indices) {
                        for (j in i + 1 until plan.placements.size) {
                            val a = plan.placements[i]
                            val b = plan.placements[j]
                            val separatedX = a.touchBoundsRight <= b.touchBoundsLeft || b.touchBoundsRight <= a.touchBoundsLeft
                            val separatedY = a.touchBoundsBottom <= b.touchBoundsTop || b.touchBoundsBottom <= a.touchBoundsTop
                            assertTrue("Overlap between ${a.player.playerId} and ${b.player.playerId}", separatedX || separatedY)
                        }
                    }
                    assertTrue(computeFormationLineSegments(plan.placements).isNotEmpty())
                }
            }
        }

        val narrowFallback = computeAdaptivePhonePitchLayout(
            startingXI = buildFormationStarters(listOf(1, 5, 3, 2)),
            pitchWidthDp = 220f,
            fontScale = 1.0f
        )
        assertTrue(narrowFallback.requiresAccessibleListFallback)
    }

    @Test
    fun dataIntegrity_honestStatsPassAccuracyAssistsFinishedHeadlineAndSingleTeam() {
        val match = buildMatch(status = MatchStatus.FINISHED)
        val homeStartXI = JSONArray()
            .put(JSONObject().put("player", JSONObject().put("id", 101).put("name", "Jude Bellingham").put("number", 5).put("pos", "M").put("grid", "3:2")))
            .put(JSONObject().put("player", JSONObject().put("id", 102).put("name", "Luka Modric").put("number", 10).put("pos", "M").put("grid", "3:1")))
        val playersArr = JSONArray()
            .put(
                JSONObject().put("player", JSONObject().put("id", 101).put("name", "Jude Bellingham"))
                    .put(
                        "statistics",
                        JSONArray().put(
                            JSONObject()
                                .put("games", JSONObject().put("minutes", 90).put("rating", "7.9"))
                                .put("goals", JSONObject().put("total", 0).put("assists", 2))
                                .put("shots", JSONObject().put("total", 0))
                                .put("passes", JSONObject().put("total", 42).put("accuracy", "85%"))
                        )
                    )
            )
            .put(
                JSONObject().put("player", JSONObject().put("id", 102).put("name", "Luka Modric"))
                    .put(
                        "statistics",
                        JSONArray().put(
                            JSONObject()
                                .put("games", JSONObject().put("minutes", 78).put("rating", "7.6"))
                                .put("passes", JSONObject().put("total", 42).put("accuracy", "36"))
                        )
                    )
            )
        val fixtureJson = JSONObject()
            .put(
                "lineups",
                JSONArray().put(
                    JSONObject().put("team", JSONObject().put("name", "Real Madrid"))
                        .put("formation", "4-3-3").put("startXI", homeStartXI).put("substitutes", JSONArray())
                )
            )
            .put("players", JSONArray().put(JSONObject().put("team", JSONObject().put("name", "Real Madrid")).put("players", playersArr)))

        val lineups = enricher.buildLineupsForMatch(
            match = match, apiFootballFixtureJson = fixtureJson, tsdbLineupJson = null,
            espnSummaryJson = null, seed = 7, homeGoals = 0, awayGoals = 0, isPlayedOrLive = true
        )

        assertEquals(2, lineups.homeStartingXI.size)
        assertTrue(lineups.awayStartingXI.isEmpty())
        assertFalse(lineups.lineupStatusHeadline.contains("Live Pitch Telemetry", ignoreCase = true))

        val jude = lineups.homeStartingXI.first { it.name == "Jude Bellingham" }
        assertEquals(2, jude.assists)
        assertEquals(0, jude.passesAccurate)
        assertEquals(85, jude.passAccuracyPct)
        assertFalse(jude.hasStat(PlayerStatKeys.TOUCHES))
        assertEquals(0, jude.touches)
        assertTrue(jude.hasStat(PlayerStatKeys.SHOTS_TOTAL))

        val judeStats = buildTruthfulPlayerStatItems(jude)
        assertTrue(judeStats.any { it.label == "Passes" && it.value == "42 (85%)" })
        assertTrue(judeStats.any { it.label == "Shots" && it.value == "0" })
        assertFalse(judeStats.any { it.label == "Touches" })

        val luka = lineups.homeStartingXI.first { it.name == "Luka Modric" }
        assertEquals(36, luka.passesAccurate)
        assertEquals(42, luka.passesTotal)
        assertTrue(buildTruthfulPlayerStatItems(luka).any { it.label == "Passes" && it.value == "36/42" })

        assertFalse(computeTeamRatingSummary(listOf(jude.copy(rating = 0.0))).hasValidRatings)
        val partialSummary = computeTeamRatingSummary(listOf(jude, luka.copy(rating = 0.0)))
        assertEquals("Avg 7.9 (1/2 rated)", partialSummary.formatLabel())
    }

    @Test
    fun phoneLineups_inspectionSheetLiveRefreshDismissAndStatePreservation() {
        val starters = buildFormationStarters(listOf(1, 4, 3, 3), prefix = "h")
        val targetStarter = starters.first { it.jerseyNumber == 10 }
        val benchSub = PitchPlayerNode(
            playerId = "h_sub_0", name = "Brahim Diaz", shortName = "Brahim", jerseyNumber = 21,
            positionCode = "RW", rowIndex = -1, colIndex = 0, colCountInRow = 1, rating = 7.2,
            subbedOnMinute = "72'", minutesPlayed = 18,
            availableStats = setOf(PlayerStatKeys.RATING, PlayerStatKeys.MINUTES)
        )
        val dossierState = mutableStateOf(
            buildDossier(
                lineups = MatchLineupsData(
                    isConfirmed = true, homeFormation = "4-3-3", awayFormation = "4-2-3-1",
                    homeCoach = "", awayCoach = "Mikel Arteta", homeStartingXI = starters,
                    awayStartingXI = buildFormationStarters(listOf(1, 4, 2, 3, 1), prefix = "a"),
                    homeBench = listOf(benchSub), awayBench = emptyList(), missingPlayers = emptyList()
                )
            )
        )

        composeTestRule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                PhoneMatchLineupsTabContent(dossier = dossierState.value)
            }
        }

        composeTestRule.onNodeWithText("Both").assertIsDisplayed()
        composeTestRule.onNodeWithText("Formation lines").assertIsDisplayed()
        assertTrue(composeTestRule.onAllNodesWithText("Stacked 3D Dual View", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeTestRule.onAllNodesWithText("Passing network", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeTestRule.onAllNodesWithText("LIVE XI AVG 0.00", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeTestRule.onAllNodesWithText("Coach:", substring = true).fetchSemanticsNodes().isEmpty())

        composeTestRule.onNodeWithTag("toggle_passing_links_btn").performClick()
        composeTestRule.onNodeWithTag("pitch_player_${targetStarter.playerId}").performClick()
        composeTestRule.onNodeWithTag("player_detail_bottom_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithText("Player 10").assertIsDisplayed()
        composeTestRule.onNode(
            hasText("8.4") and hasAnyAncestor(hasTestTag("player_detail_bottom_sheet")),
            useUnmergedTree = true
        ).assertIsDisplayed()

        // Simulate live refresh updating the open inspected player
        val updatedStarters = starters.map {
            if (it.playerId == targetStarter.playerId) it.copy(rating = 9.1, goals = 2) else it
        }
        dossierState.value = dossierState.value.copy(
            lineups = dossierState.value.lineups.copy(homeStartingXI = updatedStarters)
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNode(
            hasText("9.1") and hasAnyAncestor(hasTestTag("player_detail_bottom_sheet")),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeTestRule.onNodeWithText("2 Goals").assertIsDisplayed()

        composeTestRule.onNodeWithTag("player_detail_back_btn").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.mainClock.advanceTimeBy(500L)
        composeTestRule.waitForIdle()
        assertTrue(composeTestRule.onAllNodesWithText("Back to lineup").fetchSemanticsNodes().isEmpty())

        composeTestRule.onNodeWithTag("phone_match_lineups_list").performScrollToKey("home_bench_section")
        composeTestRule.onNodeWithTag("bench_player_home_h_sub_0").performClick()
        composeTestRule.onNodeWithTag("player_detail_bottom_sheet").assertIsDisplayed()
        composeTestRule.onNode(
            hasText("Brahim Diaz") and hasAnyAncestor(hasTestTag("player_detail_bottom_sheet")),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeTestRule.onNode(
            hasText("Substitute") and hasAnyAncestor(hasTestTag("player_detail_bottom_sheet")),
            useUnmergedTree = true
        ).assertIsDisplayed()
    }

    @Test
    fun phoneLineups_emptyRefreshAndRtl2xArabicLatinStability() {
        var refreshClicks = 0
        val emptyDossier = buildDossier(
            lineups = MatchLineupsData(
                isConfirmed = false, availability = LineupAvailability.UNAVAILABLE,
                homeFormation = "", awayFormation = "", homeCoach = "", awayCoach = "",
                homeStartingXI = emptyList(), awayStartingXI = emptyList(),
                homeBench = emptyList(), awayBench = emptyList(), missingPlayers = emptyList()
            )
        )
        val showEmpty = mutableStateOf(true)
        val rtlDossier = buildDossier(
            match = buildMatch(homeName = "المغرب", awayName = "Liverpool"),
            lineups = MatchLineupsData(
                isConfirmed = true, homeFormation = "4-3-3", awayFormation = "",
                homeCoach = "Walid Regragui", awayCoach = "",
                homeStartingXI = buildFormationStarters(listOf(1, 4, 3, 3), prefix = "ar").mapIndexed { idx, p ->
                    if (idx == 1) p.copy(name = "أشرف حكيمي", shortName = "حكيمي") else p
                },
                awayStartingXI = emptyList(), homeBench = emptyList(),
                awayBench = emptyList(), missingPlayers = emptyList()
            )
        )

        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalReducedMotion provides true,
                LocalLayoutDirection provides LayoutDirection.Rtl,
                LocalDensity provides Density(density = 2f, fontScale = 2.0f)
            ) {
                PhoneMatchLineupsTabContent(
                    dossier = if (showEmpty.value) emptyDossier else rtlDossier,
                    onRefreshLineups = { refreshClicks++ }
                )
            }
        }

        composeTestRule.onNodeWithTag("match_center_lineups_empty").assertIsDisplayed()
        composeTestRule.onNodeWithTag("match_center_refresh_lineups_btn").performClick()
        assertEquals(1, refreshClicks)

        showEmpty.value = false
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("single_team_pitch_card_home").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pitch_player_ar_1_0").performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.mainClock.advanceTimeBy(1000L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("player_detail_bottom_sheet").assertExists()
        composeTestRule.onNode(
            hasText("أشرف حكيمي") and hasAnyAncestor(hasTestTag("player_detail_bottom_sheet")),
            useUnmergedTree = true
        ).assertExists()
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp-land")
    fun tvLineups_preservesLegacyTvPresentationWithoutModalBottomSheet() {
        EditionResolver.runtimeEditionOverride = SetPlayEdition.TV
        try {
            val dossier = buildDossier(
                lineups = MatchLineupsData(
                    isConfirmed = true, homeFormation = "4-3-3", awayFormation = "4-2-3-1",
                    homeCoach = "Carlo Ancelotti", awayCoach = "Mikel Arteta",
                    homeStartingXI = buildFormationStarters(listOf(1, 4, 3, 3), prefix = "tv_h"),
                    awayStartingXI = buildFormationStarters(listOf(1, 4, 2, 3, 1), prefix = "tv_a"),
                    homeBench = emptyList(), awayBench = emptyList(), missingPlayers = emptyList()
                )
            )
            composeTestRule.setContent {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    MatchCenterFullDialog(
                        dossier = dossier, onDismiss = {},
                        onWatchOnMenaChannel = {}, onRefreshLineups = {}
                    )
                }
            }

            composeTestRule.onNodeWithTag("match_center_tab_lineups")
                .performSemanticsAction(SemanticsActions.OnClick)
            composeTestRule.waitForIdle()

            assertTrue(composeTestRule.onAllNodesWithText("Back to lineup").fetchSemanticsNodes().isEmpty())
            composeTestRule.onNodeWithTag("phone_match_lineups_list").assertDoesNotExist()
            composeTestRule.onNodeWithTag("player_detail_bottom_sheet").assertDoesNotExist()
            composeTestRule.onNodeWithTag("single_team_pitch_card_home").assertExists()
        } finally {
            EditionResolver.runtimeEditionOverride = null
        }
    }
}
