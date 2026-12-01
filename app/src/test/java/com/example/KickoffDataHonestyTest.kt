package com.example

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.repository.ChannelConfidence
import com.example.data.repository.FootballMatch
import com.example.data.repository.LineupAvailability
import com.example.data.repository.MatchCenterEnricher
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchEventType
import com.example.data.repository.MatchFullDossier
import com.example.data.repository.MatchLineupsData
import com.example.data.repository.MatchStatComparison
import com.example.data.repository.MatchStatus
import com.example.data.repository.MatchTeamSide
import com.example.data.repository.MatchTimelineEvent
import com.example.data.repository.MenaBroadcastChannelInfo
import com.example.data.repository.UserZoneRegistry
import com.example.ui.home.MatchCenterFullDialog
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
import okhttp3.OkHttpClient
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
class KickoffDataHonestyTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun buildSampleMatch(
        status: MatchStatus = MatchStatus.UPCOMING,
        homeScore: Int? = null,
        awayScore: Int? = null,
        beinChannel: String = "beIN Sports 3 HD",
        fallbackMenaChannels: List<String> = listOf("SSC 1 HD"),
        sourceTvChannels: List<String> = emptyList(),
        userPlaylistChannels: List<String> = emptyList()
    ): FootballMatch = FootballMatch(
        matchId = "honesty_test_1",
        tournamentId = "laliga",
        tournamentName = "LaLiga",
        tournamentRegion = "Spain",
        dayTab = MatchDayTab.TODAY,
        kickoffTimeFormatted = "20:00",
        kickoffDateFormatted = "Today • UTC+0",
        status = status,
        liveMinuteOrBadge = if (status == MatchStatus.LIVE) "55'" else "20:00",
        homeTeamId = "real_madrid",
        homeTeamName = "Real Madrid",
        homeTeamBadge = "",
        homeScore = homeScore,
        awayTeamId = "barcelona",
        awayTeamName = "Barcelona",
        awayTeamBadge = "",
        awayScore = awayScore,
        stadiumName = "Santiago Bernabeu",
        cityName = "Madrid",
        beinChannel = beinChannel,
        beinChannelNumberHint = "3",
        fallbackMenaChannels = fallbackMenaChannels,
        sourceTvChannels = sourceTvChannels,
        userPlaylistChannels = userPlaylistChannels
    )

    @Test
    fun t029_missingProviderLineupReturnsUnavailableEmptyLineupsNeverClubTemplate() {
        val enricher = MatchCenterEnricher(OkHttpClient())

        val upcomingMatch = buildSampleMatch(status = MatchStatus.UPCOMING)
        val upcomingLineups = enricher.buildLineupsForMatch(
            match = upcomingMatch,
            apiFootballFixtureJson = null,
            tsdbLineupJson = null,
            espnSummaryJson = null,
            sofascoreLineupsJson = null,
            seed = 42,
            homeGoals = 0,
            awayGoals = 0,
            isPlayedOrLive = false
        )

        assertEquals(LineupAvailability.UNAVAILABLE, upcomingLineups.availability)
        assertFalse(upcomingLineups.isConfirmed)
        assertTrue(upcomingLineups.homeStartingXI.isEmpty())
        assertTrue(upcomingLineups.awayStartingXI.isEmpty())
        assertTrue(upcomingLineups.homeBench.isEmpty())
        assertTrue(upcomingLineups.awayBench.isEmpty())
        assertTrue(upcomingLineups.missingPlayers.isEmpty())
        assertEquals("Lineups not published yet", upcomingLineups.lineupStatusHeadline)
        assertEquals("", upcomingLineups.homeCoach)
        assertEquals("", upcomingLineups.awayCoach)

        val liveMatch = buildSampleMatch(status = MatchStatus.LIVE, homeScore = 2, awayScore = 1)
        val liveLineups = enricher.buildLineupsForMatch(
            match = liveMatch,
            apiFootballFixtureJson = null,
            tsdbLineupJson = null,
            espnSummaryJson = null,
            sofascoreLineupsJson = null,
            seed = 42,
            homeGoals = 2,
            awayGoals = 1,
            isPlayedOrLive = true
        )

        assertEquals(LineupAvailability.UNAVAILABLE, liveLineups.availability)
        assertFalse(liveLineups.isConfirmed)
        assertTrue(liveLineups.homeStartingXI.isEmpty())
        assertTrue(liveLineups.awayStartingXI.isEmpty())
        assertTrue(liveLineups.homeBench.isEmpty())
        assertTrue(liveLineups.awayBench.isEmpty())
    }

    @Test
    fun t029_missingRatingsAndMomentumReturnZeroAndEmptyNeverHashOrSineWave() {
        val enricher = MatchCenterEnricher(OkHttpClient())
        val unratedEntries = (1..11).map { idx ->
            MatchCenterEnricher.RawPlayerEntry(
                name = "Player $idx",
                jersey = idx,
                positionAbbr = when (idx) {
                    1 -> "GK"
                    in 2..5 -> "DF"
                    in 6..8 -> "MF"
                    else -> "FW"
                },
                sofascoreRating = null
            )
        }

        val pitchNodes = enricher.mapFormationToPitchNodesFromEntries(
            teamKey = "home",
            formation = "4-3-3",
            entries = unratedEntries,
            goalsScored = 2,
            seed = 99,
            isPlayedOrLive = true
        )

        assertEquals(11, pitchNodes.size)
        assertTrue(
            "Expected all missing provider ratings to be 0.0, found ${pitchNodes.map { it.rating }}",
            pitchNodes.all { it.rating == 0.0 }
        )

        val liveMatch = buildSampleMatch(status = MatchStatus.LIVE, homeScore = 2, awayScore = 1)
        val momentum = enricher.buildMomentumPointsForMatch(
            match = liveMatch,
            sofascoreGraphJson = null,
            timelineEvents = listOf(
                MatchTimelineEvent(
                    id = "g1",
                    minute = 23,
                    minuteLabel = "23'",
                    halfLabel = "1ST HALF",
                    teamSide = MatchTeamSide.HOME,
                    eventType = MatchEventType.GOAL,
                    primaryPlayer = "Player 9",
                    runningScore = "1 - 0"
                )
            ),
            stats = listOf(
                MatchStatComparison(
                    statLabel = "Ball Possession",
                    homeValueText = "58%",
                    awayValueText = "42%",
                    homeRatio = 0.58f
                )
            ),
            isPlayedOrLive = true
        )

        assertTrue("Expected empty momentum points when provider graph is null", momentum.isEmpty())
    }

    @Test
    fun t029_sofascoreSubstringFallbackRemovedAndBroadcastConfidenceMarksInferredHonest() {
        val enricher = MatchCenterEnricher(OkHttpClient())

        // 1. Substring portrait fallback table must be completely removed
        val riskyNames = listOf("Fred", "Frederic", "Pepe", "Nunez", "Mbappe", "Hakimi", "Salah")
        riskyNames.forEach { name ->
            assertEquals(
                "Substring fallback must return empty string for '$name'",
                "",
                enricher.resolveSofascoreFallbackPlayerPhoto(name)
            )
        }

        // 2. Player photo cache must be strictly scoped by team/match key to prevent namesake collisions
        val fenerbahceFredUrl = "https://cdn.example.com/players/fenerbahce_fred.png"
        val manUtdFredUrl = "https://cdn.example.com/players/manutd_fred.png"
        enricher.cachePlayerPhoto("Fred", fenerbahceFredUrl, scopeKey = "Fenerbahce")
        assertEquals(fenerbahceFredUrl, enricher.resolveCuratedOrCachedPlayerPhoto("Fred", scopeKey = "Fenerbahce"))
        assertEquals("", enricher.resolveCuratedOrCachedPlayerPhoto("Fred", scopeKey = "Manchester United"))

        enricher.cachePlayerPhoto("Fred", manUtdFredUrl, scopeKey = "Manchester United")
        assertEquals(fenerbahceFredUrl, enricher.resolveCuratedOrCachedPlayerPhoto("Fred", scopeKey = "Fenerbahce"))
        assertEquals(manUtdFredUrl, enricher.resolveCuratedOrCachedPlayerPhoto("Fred", scopeKey = "Manchester United"))

        // 3. Broadcast guide provenance tags USER_PLAYLIST, CONFIRMED, INFERRED honestly without fabricated commentary/satellite
        val match = buildSampleMatch(
            beinChannel = "beIN Sports 3 HD",
            fallbackMenaChannels = listOf("SSC 1 HD"),
            sourceTvChannels = listOf("Arryadia TNT"),
            userPlaylistChannels = listOf("beIN Sports 1 HD")
        )
        val guide = enricher.buildMenaBroadcastGuide(
            match = match,
            seed = 7,
            countryZone = UserZoneRegistry.getZoneByCode("MA"),
            sofascoreTvChannels = listOf("beIN Sports 2 HD")
        )

        val byName = guide.associateBy { it.channelName }
        assertEquals(ChannelConfidence.USER_PLAYLIST, byName["beIN Sports 1 HD"]?.confidence)
        assertEquals(ChannelConfidence.CONFIRMED, byName["beIN Sports 2 HD"]?.confidence)
        assertEquals(ChannelConfidence.CONFIRMED, byName["Arryadia TNT"]?.confidence)
        assertEquals(ChannelConfidence.INFERRED, byName["beIN Sports 3 HD"]?.confidence)
        assertEquals("Typical broadcaster", byName["beIN Sports 3 HD"]?.providerGroup)
        assertEquals(ChannelConfidence.INFERRED, byName["SSC 1 HD"]?.confidence)
        assertEquals("Typical broadcaster", byName["SSC 1 HD"]?.providerGroup)

        guide.forEach { ch ->
            assertEquals("Commentary must never be fabricated for ${ch.channelName}", "", ch.commentaryInfo)
            assertEquals("Satellite frequency must never be fabricated for ${ch.channelName}", "", ch.satelliteInfo)
        }
    }

    @Test
    @Config(sdk = [33], qualifiers = "w1280dp-h720dp-land-television")
    fun t029_tvMatchCenterEmptyLineupsRendersFocusableRefreshActionWithoutTrap() {
        val previousOverride = EditionResolver.runtimeEditionOverride
        EditionResolver.runtimeEditionOverride = SetPlayEdition.TV
        try {
            var refreshClicks = 0
            val match = buildSampleMatch(
                status = MatchStatus.UPCOMING,
                beinChannel = "beIN Sports 1 HD",
                userPlaylistChannels = listOf("beIN Sports 1 HD")
            )
            val dossier = MatchFullDossier(
                match = match,
                halfTimeScoreLabel = "KO 20:00",
                fullTimeScoreLabel = null,
                refereeName = "",
                attendanceLabel = "",
                pitchConditionLabel = "",
                timelineEvents = emptyList(),
                lineups = MatchLineupsData(
                    isConfirmed = false,
                    homeFormation = "",
                    awayFormation = "",
                    homeCoach = "",
                    awayCoach = "",
                    homeStartingXI = emptyList(),
                    awayStartingXI = emptyList(),
                    homeBench = emptyList(),
                    awayBench = emptyList(),
                    missingPlayers = emptyList(),
                    availability = LineupAvailability.UNAVAILABLE
                ),
                stats = emptyList(),
                homeFormLast5 = emptyList(),
                awayFormLast5 = emptyList(),
                h2hMeetings = emptyList(),
                standingsTable = emptyList(),
                menaBroadcastGuide = listOf(
                    MenaBroadcastChannelInfo(
                        channelName = "beIN Sports 1 HD",
                        providerGroup = "beIN Sports MENA",
                        qualityBadge = "HD",
                        commentaryInfo = "",
                        satelliteInfo = "",
                        isPrimaryBroadcaster = true,
                        confidence = ChannelConfidence.USER_PLAYLIST
                    ),
                    MenaBroadcastChannelInfo(
                        channelName = "beIN Sports 3 HD",
                        providerGroup = "Typical broadcaster",
                        qualityBadge = "HD",
                        commentaryInfo = "",
                        satelliteInfo = "",
                        isPrimaryBroadcaster = false,
                        confidence = ChannelConfidence.INFERRED
                    )
                ),
                momentumPoints = emptyList()
            )

            composeTestRule.setContent {
                MatchCenterFullDialog(
                    dossier = dossier,
                    onDismiss = {},
                    onWatchOnMenaChannel = {},
                    onRefreshLineups = { refreshClicks++ }
                )
            }

            // Switch to Lineups tab on TV Studio layout
            composeTestRule.onNodeWithTag("match_center_tab_lineups").performClick()

            // Verify honest empty state and D-pad-focusable Refresh Lineups action
            composeTestRule.onNodeWithTag("match_center_lineups_empty").assertIsDisplayed()
            composeTestRule.onNodeWithText("Lineups not published yet").assertIsDisplayed()
            composeTestRule.onNodeWithTag("match_center_refresh_lineups_btn")
                .assertIsDisplayed()
                .assert(isFocusable())
                .performClick()

            assertEquals(1, refreshClicks)

            // Confirm TV Studio Broadcast Feeds sidebar renders honest provenance tags without fabricated metadata
            composeTestRule.onNodeWithText("PLAYLIST").assertIsDisplayed()
            composeTestRule.onNodeWithText("TYPICAL").assertIsDisplayed()
        } finally {
            EditionResolver.runtimeEditionOverride = previousOverride
        }
    }
}
