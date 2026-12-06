package com.example

import com.example.data.repository.FootballMatch
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchStatus
import com.example.ui.home.TodayReturnDirection
import com.example.ui.home.computeLiveProgressFraction
import com.example.ui.home.filterKickoffMatchesByQuery
import com.example.ui.home.resolveTodayReturnDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class KickoffMobileUxPh15Test {

    private fun sampleMatch(
        id: String,
        home: String,
        away: String,
        tournament: String,
        broadcaster: String
    ): FootballMatch = FootballMatch(
        matchId = id,
        tournamentId = "test_comp",
        tournamentName = tournament,
        tournamentRegion = "Europe",
        dayTab = MatchDayTab.TODAY,
        kickoffTimeFormatted = "20:00",
        kickoffDateFormatted = "Today",
        status = MatchStatus.UPCOMING,
        liveMinuteOrBadge = "20:00",
        homeTeamId = "h_$id",
        homeTeamName = home,
        homeTeamBadge = "",
        homeScore = null,
        awayTeamId = "a_$id",
        awayTeamName = away,
        awayTeamBadge = "",
        awayScore = null,
        stadiumName = "Stadium",
        cityName = "City",
        beinChannel = broadcaster,
        beinChannelNumberHint = "1",
        kickoffEpochMs = 1_730_000_000_000L
    )

    @Test
    fun `resolveTodayReturnDirection maps YESTERDAY to RIGHT, TODAY to NONE, and future days to LEFT`() {
        assertEquals(TodayReturnDirection.RIGHT, resolveTodayReturnDirection(MatchDayTab.YESTERDAY))
        assertEquals(TodayReturnDirection.NONE, resolveTodayReturnDirection(MatchDayTab.TODAY))
        assertEquals(TodayReturnDirection.LEFT, resolveTodayReturnDirection(MatchDayTab.TOMORROW))
        assertEquals(TodayReturnDirection.LEFT, resolveTodayReturnDirection(MatchDayTab.DAY_PLUS_2))
        assertEquals(TodayReturnDirection.LEFT, resolveTodayReturnDirection(MatchDayTab.DAY_PLUS_3))
        assertEquals(TodayReturnDirection.LEFT, resolveTodayReturnDirection(MatchDayTab.DAY_PLUS_4))
        assertEquals(TodayReturnDirection.LEFT, resolveTodayReturnDirection(MatchDayTab.DAY_PLUS_5))
        assertEquals(TodayReturnDirection.LEFT, resolveTodayReturnDirection(MatchDayTab.DAY_PLUS_6))
    }

    @Test
    fun `filterKickoffMatchesByQuery matches home, away, competition, and sanitized broadcaster`() {
        val fixtures = listOf(
            sampleMatch(
                id = "m1",
                home = "Real Madrid",
                away = "FC Barcelona",
                tournament = "LaLiga",
                broadcaster = "beIN Sports 1 HD"
            ),
            sampleMatch(
                id = "m2",
                home = "Raja Casablanca",
                away = "Wydad AC",
                tournament = "Botola Pro Inwi",
                broadcaster = "Arryadia HD"
            ),
            sampleMatch(
                id = "m3",
                home = "Arsenal",
                away = "Liverpool",
                tournament = "Premier League",
                broadcaster = "VIP | Sky Sports Main Event 4K"
            )
        )

        // Blank query returns all fixtures unchanged
        assertEquals(3, filterKickoffMatchesByQuery(fixtures, "").size)
        assertEquals(3, filterKickoffMatchesByQuery(fixtures, "   ").size)

        // Case-insensitive home & away team matching
        assertEquals(listOf("m1"), filterKickoffMatchesByQuery(fixtures, "real madrid").map { it.matchId })
        assertEquals(listOf("m2"), filterKickoffMatchesByQuery(fixtures, "WYDAD").map { it.matchId })

        // Competition name matching
        assertEquals(listOf("m2"), filterKickoffMatchesByQuery(fixtures, "botola").map { it.matchId })

        // Sanitized broadcaster matching
        assertEquals(listOf("m2"), filterKickoffMatchesByQuery(fixtures, "arryadia").map { it.matchId })
        assertEquals(listOf("m1"), filterKickoffMatchesByQuery(fixtures, "bein sports 1").map { it.matchId })
    }

    @Test
    fun `computeLiveProgressFraction clamps live minutes into 0_05 to 1_00 range`() {
        assertEquals(0.05f, computeLiveProgressFraction(null), 0.001f)
        assertEquals(0.05f, computeLiveProgressFraction(0), 0.001f)
        assertEquals(0.50f, computeLiveProgressFraction(45), 0.001f)
        assertEquals(1.00f, computeLiveProgressFraction(90), 0.001f)
        assertEquals(1.00f, computeLiveProgressFraction(95), 0.001f)
    }

    @Test
    fun `HomeScreen removes dead timeline composables and per-card LiveMinuteBadge delay loop`() {
        val homeScreenFile = listOf(
            File("src/main/java/com/example/ui/home/HomeScreen.kt"),
            File("app/src/main/java/com/example/ui/home/HomeScreen.kt")
        ).first { it.exists() }
        val source = homeScreenFile.readText()

        assertFalse(
            "Dead FiveDayMatchTimelineRibbon composable must be removed from HomeScreen.kt",
            source.contains("fun FiveDayMatchTimelineRibbon(")
        )
        assertFalse(
            "Dead TournamentFilterRow composable must be removed from HomeScreen.kt",
            source.contains("fun TournamentFilterRow(")
        )

        val liveMinuteBadgeSlice = source.substringAfter("private fun LiveMinuteBadge(")
            .substringBefore("@Composable\ninternal fun MatchCardBroadcastScoreStage(")
        assertFalse(
            "LiveMinuteBadge must consume hoisted liveClockTickMs instead of spawning per-card delay(1000L) loops",
            liveMinuteBadgeSlice.contains("delay(1000L)")
        )
        assertTrue(
            "LiveMinuteBadge must accept hoisted liveClockTickMs parameter",
            liveMinuteBadgeSlice.contains("liveClockTickMs: Long")
        )
    }
}
