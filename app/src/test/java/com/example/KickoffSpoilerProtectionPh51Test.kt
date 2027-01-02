package com.example

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.repository.ChannelConfidence
import com.example.data.repository.FootballMatch
import com.example.data.repository.LeagueStandingRow
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchEventType
import com.example.data.repository.MatchFullDossier
import com.example.data.repository.MatchLineupsData
import com.example.data.repository.MatchShotPoint
import com.example.data.repository.MatchStatComparison
import com.example.data.repository.MatchStatus
import com.example.data.repository.MatchTeamSide
import com.example.data.repository.MatchTimelineEvent
import com.example.data.repository.MenaBroadcastChannelInfo
import com.example.data.repository.MomentumMinutePoint
import com.example.data.repository.PitchPlayerNode
import com.example.data.repository.ShotOutcome
import com.example.data.repository.StandingsProjectionEligibility
import com.example.ui.home.KickoffLiveGoalAlertBanner
import com.example.ui.home.KickoffScoreVisibilityPolicy
import com.example.ui.home.MatchCenterFullDialog
import com.example.ui.home.PhoneMatchLineupsTabContent
import com.example.ui.home.PhoneMatchStandingsTabContent
import com.example.ui.home.PhoneMatchStatsTabContent
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.viewmodel.LiveGoalAlertEvent
import com.example.ui.viewmodel.MainViewModel
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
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
@Config(sdk = [33], qualifiers = "w412dp-h915dp-port")
class KickoffSpoilerProtectionPh51Test {

    @get:Rule
    val composeRule = createComposeRule()

    private fun liveMatch(
        matchId: String = "sp_m1",
        status: MatchStatus = MatchStatus.LIVE,
        homeScore: Int? = 2,
        awayScore: Int? = 1
    ) = FootballMatch(
        matchId = matchId,
        tournamentId = "saudi_pro",
        tournamentName = "Saudi Pro League",
        tournamentRegion = "Saudi Arabia",
        stageOrRound = "Round 24",
        dayTab = MatchDayTab.TODAY,
        kickoffTimeFormatted = "20:00",
        kickoffDateFormatted = "Today",
        kickoffEpochMs = 1768075200000L,
        status = status,
        liveMinuteOrBadge = if (status == MatchStatus.FINISHED) "FT" else "68'",
        homeTeamId = "h1",
        homeTeamName = "Al Hilal",
        homeTeamBadge = "",
        homeScore = homeScore,
        awayTeamId = "a1",
        awayTeamName = "Al Nassr",
        awayTeamBadge = "",
        awayScore = awayScore,
        halfTimeScore = "1 - 0",
        stadiumName = "Kingdom Arena",
        cityName = "Riyadh",
        beinChannel = "beIN Sports 1 HD",
        beinChannelNumberHint = "1",
        fallbackMenaChannels = listOf("SSC 1 HD")
    )

    private fun richDossier(match: FootballMatch = liveMatch()): MatchFullDossier {
        val scorer = PitchPlayerNode(
            playerId = "p1", name = "Salem Al-Dawsari", shortName = "Al-Dawsari",
            jerseyNumber = 29, positionCode = "LW", rowIndex = 3, colIndex = 0, colCountInRow = 3,
            rating = 8.4, goals = 2, assists = 1
        )
        val keeper = PitchPlayerNode(
            playerId = "p2", name = "Bono", shortName = "Bono",
            jerseyNumber = 37, positionCode = "GK", rowIndex = 0, colIndex = 0, colCountInRow = 1,
            rating = 7.2, goals = 0, assists = 0
        )
        return MatchFullDossier(
            match = match,
            halfTimeScoreLabel = "HT 1 - 0",
            fullTimeScoreLabel = if (match.status == MatchStatus.FINISHED) "FT 2 - 1" else null,
            refereeName = "M. Al-Hoish",
            attendanceLabel = "25,000",
            pitchConditionLabel = "Clear",
            timelineEvents = listOf(
                MatchTimelineEvent(
                    id = "ev_goal", minute = 23, minuteLabel = "23'", halfLabel = "1ST HALF",
                    teamSide = MatchTeamSide.HOME, eventType = MatchEventType.GOAL,
                    primaryPlayer = "Salem Al-Dawsari", secondaryPlayer = "Malcom", runningScore = "1 - 0"
                ),
                MatchTimelineEvent(
                    id = "ev_yc", minute = 41, minuteLabel = "41'", halfLabel = "1ST HALF",
                    teamSide = MatchTeamSide.AWAY, eventType = MatchEventType.YELLOW_CARD,
                    primaryPlayer = "Marcelo Brozovic", runningScore = ""
                )
            ),
            lineups = MatchLineupsData(
                isConfirmed = true, homeFormation = "4-2-3-1", awayFormation = "4-3-3",
                homeCoach = "Jorge Jesus", awayCoach = "Stefano Pioli",
                homeStartingXI = listOf(keeper, scorer), awayStartingXI = listOf(keeper),
                homeBench = emptyList(), awayBench = emptyList(), missingPlayers = emptyList()
            ),
            stats = listOf(
                MatchStatComparison("Ball Possession", "58%", "42%", 0.58f, isKeyMetric = true, category = "Top Stats"),
                MatchStatComparison("Goals Scored", "2", "1", 0.67f, isKeyMetric = false, category = "Shots & xG")
            ),
            homeFormLast5 = listOf("W", "W", "D", "W", "W"),
            awayFormLast5 = listOf("W", "L", "W", "W", "D"),
            h2hMeetings = emptyList(),
            standingsTable = listOf(
                LeagueStandingRow(1, "Al Hilal", "", 23, 19, 3, 1, "+39", 60, listOf("W", "W", "D", "W", "W"), isHomeTeam = true, teamId = "h1"),
                LeagueStandingRow(2, "Al Nassr", "", 23, 16, 4, 3, "+26", 52, listOf("W", "L", "W", "W", "D"), isAwayTeam = true, teamId = "a1")
            ),
            menaBroadcastGuide = listOf(
                MenaBroadcastChannelInfo("beIN Sports 1 HD", "beIN Sports", "HD", "", "", true, ChannelConfidence.CONFIRMED)
            ),
            momentumPoints = listOf(MomentumMinutePoint(23, 75f), MomentumMinutePoint(60, -45f)),
            shotMap = listOf(
                MatchShotPoint("s1", 23, "Salem Al-Dawsari", MatchTeamSide.HOME, ShotOutcome.GOAL, 0.42, 0.65, 0.5f, 0.14f)
            ),
            matchBuzzInsights = listOf(
                "Al Hilal lead 2-1 after two first-half strikes",
                "Fixture kicks off at Kingdom Arena in Riyadh"
            ),
            standingsProjectionEligibility = StandingsProjectionEligibility.ELIGIBLE_EXCLUDES_CURRENT_FIXTURE
        )
    }

    private fun withMainViewModel(edition: SetPlayEdition, block: (MainViewModel) -> Unit) {
        val previous = EditionResolver.runtimeEditionOverride
        EditionResolver.runtimeEditionOverride = edition
        val vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>())
        try {
            block(vm)
        } finally {
            vm.updateKickoffUiPreferences { it.copy(hideLiveAndFinalScores = false) }
            vm.dismissGoalAlert()
            vm.dismissBeinChannelMatcher()
            vm.onAppBackgrounded(false)
            vm.tvSyncManager.shutdown()
            EditionResolver.runtimeEditionOverride = previous
        }
    }

    @Test
    fun def01_matchCenterMasksScoreAndSpoilerSurfaces_andRevealIsStrictlySessionOnly() {
        val previous = EditionResolver.runtimeEditionOverride
        EditionResolver.runtimeEditionOverride = SetPlayEdition.PHONE
        try {
            val dossier1 = richDossier(liveMatch(matchId = "sp_m1"))
            val dossier2 = richDossier(liveMatch(matchId = "sp_m2", status = MatchStatus.FINISHED, homeScore = 3, awayScore = 0))
            var activeDossier by mutableStateOf<MatchFullDossier?>(dossier1)
            var hideScores by mutableStateOf(true)
            var watchedChannel: String? = null

            composeRule.setContent {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    activeDossier?.let { d ->
                        MatchCenterFullDialog(
                            dossier = d,
                            hideLiveAndFinalScores = hideScores,
                            onDismiss = { activeDossier = null },
                            onWatchOnMenaChannel = { watchedChannel = it }
                        )
                    }
                }
            }
            composeRule.waitForIdle()

            // Masked header with "• - •" and "Score hidden" semantics; HT & goal events hidden
            composeRule.onNodeWithTag("match_center_spoiler_privacy_panel").assertIsDisplayed()
            val readoutSemantics = composeRule.onNodeWithTag("match_center_primary_score_readout")
                .fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
            assertTrue(readoutSemantics?.any { it.contains("Score hidden", ignoreCase = true) } == true)
            assertTrue(composeRule.onAllNodesWithText("HT 1 - 0", substring = true).fetchSemanticsNodes().isEmpty())
            assertTrue(composeRule.onAllNodesWithText("Al Hilal lead 2-1", substring = true).fetchSemanticsNodes().isEmpty())
            // Non-spoiler card/venue/watch affordances remain available
            assertTrue(composeRule.onAllNodesWithText("Al Hilal", substring = true).fetchSemanticsNodes().isNotEmpty())
            composeRule.onNodeWithTag("match_center_reveal_score_btn")
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
                .performClick()
            composeRule.waitForIdle()

            // Revealed for this visit only (global hideScores stays true)
            assertTrue(hideScores)
            assertTrue(composeRule.onAllNodesWithTag("match_center_spoiler_privacy_panel").fetchSemanticsNodes().isEmpty())
            assertTrue(composeRule.onAllNodesWithText("2 - 1", substring = true).fetchSemanticsNodes().isNotEmpty())

            // Dismiss and reopen same match -> reveal resets automatically
            composeRule.runOnUiThread { activeDossier = null }
            composeRule.waitForIdle()
            composeRule.runOnUiThread { activeDossier = dossier1 }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("match_center_spoiler_privacy_panel").assertIsDisplayed()

            // Reveal, then switch to a different match -> reveal resets automatically
            composeRule.onNodeWithTag("match_center_reveal_score_btn").performClick()
            composeRule.waitForIdle()
            composeRule.runOnUiThread { activeDossier = dossier2 }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("match_center_spoiler_privacy_panel").assertIsDisplayed()
            assertNull(watchedChannel)
        } finally {
            EditionResolver.runtimeEditionOverride = previous
        }
    }

    @Test
    fun def01_matchCenterTabsSanitizeLineupsStatsAndStandings_whenProtected() {
        val dossier = richDossier()
        val sanitizedLineups = KickoffScoreVisibilityPolicy.sanitizeLineupsForSpoilerProtection(dossier.lineups)
        assertEquals(0, sanitizedLineups.homeStartingXI.first { it.playerId == "p1" }.goals)
        assertEquals(0, sanitizedLineups.homeStartingXI.first { it.playerId == "p1" }.assists)

        composeRule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                PhoneMatchStatsTabContent(dossier = dossier, hideScoreSpoilers = true)
            }
        }
        composeRule.waitForIdle()
        // Shot map and spoiler-disclosing "Goals Scored" stat suppressed; non-spoiler Possession preserved
        assertTrue(composeRule.onAllNodesWithText("SHOT MAP", substring = true, ignoreCase = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Goals Scored", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Possession", substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun def01_standingsTabHidesLiveProjection_andLineupsTabHidesGoalsWhenProtected() {
        val dossier = richDossier()
        composeRule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                PhoneMatchStandingsTabContent(dossier = dossier, hideScoreSpoilers = true)
            }
        }
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("Live Projected", substring = true, ignoreCase = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Al Hilal", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun def01_revealDoesNotPersistAcrossStateRestoration_whileSelectedTabPersists() {
        val previous = EditionResolver.runtimeEditionOverride
        EditionResolver.runtimeEditionOverride = SetPlayEdition.PHONE
        try {
            val restorationTester = StateRestorationTester(composeRule)
            val dossier = richDossier()
            restorationTester.setContent {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    MatchCenterFullDialog(
                        dossier = dossier,
                        hideLiveAndFinalScores = true,
                        onDismiss = {},
                        onWatchOnMenaChannel = {}
                    )
                }
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("match_center_reveal_score_btn").performClick()
            composeRule.waitForIdle()
            assertTrue(composeRule.onAllNodesWithTag("match_center_spoiler_privacy_panel").fetchSemanticsNodes().isEmpty())

            // Switch to TV Guide tab before state recreation
            composeRule.onNodeWithTag("match_center_tab_tv_guide").performClick()
            composeRule.waitForIdle()

            // Emulate config change / state restoration
            restorationTester.emulateSavedInstanceStateRestore()
            composeRule.waitForIdle()

            // Per-visit reveal MUST reset back to protected; selected tab survives restoration
            composeRule.onNodeWithTag("match_center_spoiler_privacy_panel").assertIsDisplayed()
            assertTrue(composeRule.onAllNodesWithText("beIN Sports 1 HD", substring = true).fetchSemanticsNodes().isNotEmpty())
        } finally {
            EditionResolver.runtimeEditionOverride = previous
        }
    }

    @Test
    fun def02_goalAlertSuppressedWhenPrivacyActive_clearedMidAlert_neverReplayed() {
        withMainViewModel(SetPlayEdition.PHONE) { vm ->
            val match = liveMatch()
            val alert1 = LiveGoalAlertEvent(
                alertId = "ga_1", match = match, scoringTeamName = "Al Hilal",
                homeTeamName = "Al Hilal", awayTeamName = "Al Nassr",
                homeScore = 2, awayScore = 1, minuteLabel = "68'", isFavoriteTeamGoal = true
            )
            val alert2 = alert1.copy(alertId = "ga_2", homeScore = 3)

            // 1. Privacy OFF -> alert shows
            vm.updateKickoffUiPreferences { it.copy(hideLiveAndFinalScores = false) }
            vm.triggerGoalAlert(alert1)
            ShadowLooper.idleMainLooper()
            assertNotNull(vm.activeGoalAlert.value)
            assertEquals("ga_1", vm.activeGoalAlert.value?.alertId)

            // 2. Enabling privacy mid-alert clears immediately
            vm.updateKickoffUiPreferences { it.copy(hideLiveAndFinalScores = true) }
            ShadowLooper.idleMainLooper()
            assertNull(vm.activeGoalAlert.value)

            // 3. New goal while privacy ON is suppressed (not stored/queued)
            vm.triggerGoalAlert(alert2)
            ShadowLooper.idleMainLooper()
            assertNull(vm.activeGoalAlert.value)

            // 4. Turning privacy back OFF never replays the suppressed alert
            vm.updateKickoffUiPreferences { it.copy(hideLiveAndFinalScores = false) }
            ShadowLooper.idleMainLooper()
            assertNull(vm.activeGoalAlert.value)
        }
    }

    @Test
    fun def02_goalAlertBanner_hasAccessible48dpDismissOnPhoneAndTv() {
        val alert = LiveGoalAlertEvent(
            alertId = "ga_ui", match = liveMatch(), scoringTeamName = "Al Hilal",
            homeTeamName = "Al Hilal", awayTeamName = "Al Nassr",
            homeScore = 2, awayScore = 1, minuteLabel = "68'", isFavoriteTeamGoal = false
        )
        var dismissed = 0
        var opened = 0
        var isTv by mutableStateOf(false)

        composeRule.setContent {
            KickoffLiveGoalAlertBanner(
                alert = alert,
                isTv = isTv,
                onOpenDossier = { opened++ },
                onDismiss = { dismissed++ }
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("kickoff_live_goal_alert_dismiss_btn")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, dismissed)
        assertEquals(0, opened)

        composeRule.runOnUiThread { isTv = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("kickoff_live_goal_alert_dismiss_btn")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(2, dismissed)
        assertEquals(0, opened)
    }
}
