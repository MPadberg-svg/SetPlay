package com.example

import com.example.data.repository.FootballMatch
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchStatus
import com.example.ui.home.DayMatchStats
import com.example.ui.home.computePerDayMatchStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class KickoffReworkPhase1Test {

    private fun fixture(
        id: String,
        dayTab: MatchDayTab,
        status: MatchStatus
    ): FootballMatch = FootballMatch(
        matchId = id,
        tournamentId = "premier_league",
        tournamentName = "Premier League",
        tournamentRegion = "England",
        dayTab = dayTab,
        kickoffTimeFormatted = "20:00",
        kickoffDateFormatted = "Today",
        status = status,
        liveMinuteOrBadge = if (status == MatchStatus.LIVE) "62'" else "20:00",
        homeTeamId = "h_$id",
        homeTeamName = "Arsenal",
        homeTeamBadge = "",
        homeScore = if (status == MatchStatus.UPCOMING) null else 1,
        awayTeamId = "a_$id",
        awayTeamName = "Liverpool",
        awayTeamBadge = "",
        awayScore = if (status == MatchStatus.UPCOMING) null else 1,
        stadiumName = "Emirates Stadium",
        cityName = "London",
        beinChannel = "beIN Sports 1 HD",
        beinChannelNumberHint = "1",
        kickoffEpochMs = 1_733_515_200_000L
    )

    @Test
    fun `computePerDayMatchStats calculates totalCount and liveCount strictly per day`() {
        val todayMatches = listOf(
            fixture("t1", MatchDayTab.TODAY, MatchStatus.LIVE),
            fixture("t2", MatchDayTab.TODAY, MatchStatus.HALFTIME),
            fixture("t3", MatchDayTab.TODAY, MatchStatus.FINISHED),
            fixture("t4", MatchDayTab.TODAY, MatchStatus.UPCOMING),
            fixture("t5", MatchDayTab.TODAY, MatchStatus.POSTPONED)
        )
        val tomorrowMatches = (1..12).map { idx ->
            fixture("tom_$idx", MatchDayTab.TOMORROW, MatchStatus.UPCOMING)
        }
        val yesterdayMatches = listOf(
            fixture("y1", MatchDayTab.YESTERDAY, MatchStatus.FINISHED),
            fixture("y2", MatchDayTab.YESTERDAY, MatchStatus.FINISHED),
            fixture("y3", MatchDayTab.YESTERDAY, MatchStatus.CANCELLED)
        )

        assertEquals(DayMatchStats(totalCount = 5, liveCount = 2), computePerDayMatchStats(todayMatches))
        assertEquals(DayMatchStats(totalCount = 12, liveCount = 0), computePerDayMatchStats(tomorrowMatches))
        assertEquals(DayMatchStats(totalCount = 3, liveCount = 0), computePerDayMatchStats(yesterdayMatches))
        assertEquals(DayMatchStats(totalCount = 0, liveCount = 0), computePerDayMatchStats(emptyList()))
    }

    @Test
    fun `HomeScreen and KickoffMobileComponents remove command bar, Today button, and crest plaques`() {
        val homeScreenFile = listOf(
            File("src/main/java/com/example/ui/home/HomeScreen.kt"),
            File("app/src/main/java/com/example/ui/home/HomeScreen.kt")
        ).first { it.exists() }
        val homeSource = homeScreenFile.readText()

        val mobileComponentsFile = listOf(
            File("src/main/java/com/example/ui/home/KickoffMobileComponents.kt"),
            File("app/src/main/java/com/example/ui/home/KickoffMobileComponents.kt")
        ).first { it.exists() }
        val mobileComponentsSource = mobileComponentsFile.readText()

        // 1. KickoffMobileCommandBar and KickoffAnchoredMatchDaysRail are completely removed
        assertFalse(
            "KickoffMobileCommandBar must be absent from HomeScreen.kt",
            homeSource.contains("KickoffMobileCommandBar")
        )
        assertFalse(
            "KickoffAnchoredMatchDaysRail must be absent from HomeScreen.kt",
            homeSource.contains("KickoffAnchoredMatchDaysRail")
        )
        assertFalse(
            "KickoffMobileCommandBar must be removed from KickoffMobileComponents.kt",
            mobileComponentsSource.contains("fun KickoffMobileCommandBar(")
        )
        assertFalse(
            "KickoffAnchoredMatchDaysRail must be removed from KickoffMobileComponents.kt",
            mobileComponentsSource.contains("fun KickoffAnchoredMatchDaysRail(")
        )

        // 2. InstantSevenDayDateStrip has no Today shortcut button and uses computePerDayMatchStats
        val dateStripSlice = homeSource
            .substringAfter("internal fun InstantSevenDayDateStrip(")
            .substringBefore("internal fun KickoffDateSelectorModal(")
        assertTrue(
            "InstantSevenDayDateStrip must preserve testTag(\"five_day_timeline_ribbon\")",
            dateStripSlice.contains("testTag(\"five_day_timeline_ribbon\")")
        )
        assertTrue(
            "InstantSevenDayDateStrip must compute per-day stats via computePerDayMatchStats",
            dateStripSlice.contains("computePerDayMatchStats(")
        )
        assertFalse(
            "InstantSevenDayDateStrip must not render a Today shortcut button (kickoff_reset_today_btn)",
            dateStripSlice.contains("kickoff_reset_today_btn")
        )

        // 3. AdaptiveCrestIvoryPlaque and usesIvoryAdaptiveCrestPlaque are completely removed
        assertFalse(
            "AdaptiveCrestIvoryPlaque must be removed from HomeScreen.kt",
            homeSource.contains("AdaptiveCrestIvoryPlaque")
        )
        assertFalse(
            "usesIvoryAdaptiveCrestPlaque must be removed from HomeScreen.kt",
            homeSource.contains("usesIvoryAdaptiveCrestPlaque")
        )

        // 4. TournamentLogoMedallion and TeamCrestImage render frameless ContentScale.Fit images
        val medallionSlice = homeSource
            .substringAfter("internal fun TournamentLogoMedallion(")
            .substringBefore("private fun LuxuryLeagueCapsule(")
        assertTrue(
            "TournamentLogoMedallion must render competition logo with ContentScale.Fit",
            medallionSlice.contains("ContentScale.Fit")
        )
        assertFalse(
            "TournamentLogoMedallion must have zero decorative borders",
            medallionSlice.contains(".border(")
        )

        val crestSlice = homeSource
            .substringAfter("fun TeamCrestImage(")
            .substringBefore("private fun TeamShieldMonogramFallback(")
        assertTrue(
            "TeamCrestImage must render club crest with ContentScale.Fit",
            crestSlice.contains("ContentScale.Fit")
        )
        assertFalse(
            "TeamCrestImage must have zero decorative borders or radial gradient halos",
            crestSlice.contains(".border(") || crestSlice.contains("Brush.radialGradient")
        )
    }
}
