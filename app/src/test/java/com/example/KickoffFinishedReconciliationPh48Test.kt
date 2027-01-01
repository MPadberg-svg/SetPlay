package com.example

import com.example.data.repository.FootballMatch
import com.example.data.repository.FootballRepository
import com.example.data.repository.MatchClockEngine
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchPeriodPhase
import com.example.data.repository.MatchStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class KickoffFinishedReconciliationPh48Test {

    private fun resolveRepoFile(relativePath: String): File {
        val candidates = listOf(File(relativePath), File("..", relativePath))
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate $relativePath from ${File(".").absolutePath}")
    }

    private fun sampleMatch(
        id: String,
        tournamentId: String,
        status: MatchStatus,
        badge: String,
        kickoffEpochMs: Long
    ): FootballMatch = FootballMatch(
        matchId = id,
        tournamentId = tournamentId,
        tournamentName = tournamentId,
        tournamentRegion = "Europe",
        dayTab = MatchDayTab.TODAY,
        kickoffTimeFormatted = "18:00",
        kickoffDateFormatted = "Today",
        status = status,
        liveMinuteOrBadge = badge,
        homeTeamId = "h_$id",
        homeTeamName = "Home $id",
        homeTeamBadge = "",
        homeScore = if (status == MatchStatus.UPCOMING) null else 2,
        awayTeamId = "a_$id",
        awayTeamName = "Away $id",
        awayTeamBadge = "",
        awayScore = if (status == MatchStatus.UPCOMING) null else 1,
        stadiumName = "",
        cityName = "",
        beinChannel = "beIN Sports 1 HD",
        beinChannelNumberHint = "1",
        kickoffEpochMs = kickoffEpochMs
    )

    @Test
    fun findTournamentsNeedingReconciliation_flagsPastUpcomingAndStaleLiveOnly() {
        val nowMs = 1_750_000_000_000L
        val minMs = 60_000L

        val matches = listOf(
            // Flagged: UPCOMING > 15 min past kickoff
            sampleMatch("m1", "premier_league", MatchStatus.UPCOMING, "18:00", nowMs - 25 * minMs),
            // Flagged: LIVE > 210 min past kickoff without ET/PEN
            sampleMatch("m2", "la_liga", MatchStatus.LIVE, "LIVE", nowMs - 240 * minMs),
            // Ignored: future UPCOMING
            sampleMatch("m3", "serie_a", MatchStatus.UPCOMING, "21:00", nowMs + 60 * minMs),
            // Ignored: UPCOMING within 15 min grace window
            sampleMatch("m4", "bundesliga", MatchStatus.UPCOMING, "18:00", nowMs - 10 * minMs),
            // Ignored: active LIVE < 210 min
            sampleMatch("m5", "ligue_1", MatchStatus.LIVE, "67'", nowMs - 80 * minMs),
            // Ignored: extended LIVE with ET/PEN badge
            sampleMatch("m6", "uefa_cl", MatchStatus.LIVE, "ET 115'", nowMs - 240 * minMs),
            // Ignored: already FINISHED
            sampleMatch("m7", "botola_pro", MatchStatus.FINISHED, "FT", nowMs - 300 * minMs)
        )

        val flagged = FootballRepository.findTournamentsNeedingReconciliation(matches, nowMs)
        assertEquals(setOf("premier_league", "la_liga"), flagged)
    }

    @Test
    fun deriveAnchorFromMatch_staleLiveWithoutMinuteDoesNotFabricate15thMinute() {
        val nowMs = 1_750_000_000_000L
        val staleLiveMatch = sampleMatch(
            id = "stale_1",
            tournamentId = "premier_league",
            status = MatchStatus.LIVE,
            badge = "LIVE",
            kickoffEpochMs = nowMs - 240L * 60_000L
        )

        val anchor = MatchClockEngine.deriveAnchorFromMatch(
            match = staleLiveMatch,
            nowEpochMs = nowMs,
            deterministicSubMinuteSeed = false
        )

        assertEquals(MatchPeriodPhase.SECOND_HALF_STOPPAGE, anchor.phase)
        assertEquals(90, anchor.verifiedMinuteAtSync)
        assertEquals(1, anchor.officialAddedMinutes)
        assertNotEquals(MatchPeriodPhase.FIRST_HALF, anchor.phase)
        assertNotEquals(15, anchor.verifiedMinuteAtSync)
    }

    @Test
    fun cloudflareWorker_emitsFinishedMatchesGuardsStaleLiveAndPreservesKvContracts() {
        val workerSource = resolveRepoFile("cloudflare-worker/src/index.ts").readText()

        // New PH-48 reconciliation & stale-live contracts
        assertTrue(workerSource.contains("state === \"post\""))
        assertTrue(workerSource.contains("canonicalStatus = \"FINISHED\""))
        assertTrue(workerSource.contains("status=IN_PLAY,PAUSED,FINISHED,POSTPONED"))
        assertTrue(workerSource.contains("const STALE_LIVE_MAX_AGE_MS = 210 * 60 * 1000"))
        assertTrue(workerSource.contains("function isStaleLiveMatch("))
        assertTrue(workerSource.contains("const hasActiveLiveMatches ="))

        // Existing Worker KV / quota / stale-fallback preservation guards
        val preservedMarkers = listOf(
            "KICKOFF_KV?: KVNamespace",
            "async scheduled(",
            "runScheduledAggregation",
            "\"live:v1\"",
            "\"health:v1\"",
            "env.KICKOFF_KV.put(KV_LIVE_KEY",
            "env.KICKOFF_KV.put(KV_HEALTH_KEY",
            "quota:api_football:",
            "API_FOOTBALL_DAILY_QUOTA_CAP = 85",
            "KV_LIVE_FRESHNESS_MS = 10 * 60 * 1000",
            "KV-HIT-304",
            "KV-HIT",
            "extractApiFootballErrors(payload.errors)",
            "if (matches.length === 0 && !upstreamOk)",
            "lastGoodCacheKey",
            "stale: true",
            "STALE-FALLBACK",
            "if (upstreamOk || matches.length > 0)"
        )
        for (marker in preservedMarkers) {
            assertTrue("Missing preserved Worker marker: $marker", workerSource.contains(marker))
        }
    }
}
