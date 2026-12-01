package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.remote.KickoffEdgeClient
import com.example.data.repository.FootballMatch
import com.example.data.repository.FootballRepository
import com.example.data.repository.MatchClockEngine
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchStatus
import com.example.data.repository.ProviderAuthorityEngine
import com.example.data.repository.UserZoneRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class KickoffReconciliationAuthorityTest {

    private fun sampleMatch(
        matchId: String = "apif_1001",
        status: MatchStatus = MatchStatus.LIVE,
        liveMinuteOrBadge: String = "67'",
        homeScore: Int? = 1,
        awayScore: Int? = 1,
        homeRedCards: Int = 0,
        awayRedCards: Int = 0,
        sourceProvider: String = "api_football",
        fetchedAtEpochMs: Long = 2_000L
    ): FootballMatch = FootballMatch(
        matchId = matchId,
        tournamentId = "uefa_cl",
        tournamentName = "UEFA Champions League",
        tournamentRegion = "Europe",
        dayTab = MatchDayTab.TODAY,
        kickoffTimeFormatted = "20:00",
        kickoffDateFormatted = "Today • UTC+0",
        status = status,
        liveMinuteOrBadge = liveMinuteOrBadge,
        homeTeamId = "541",
        homeTeamName = "Real Madrid",
        homeTeamBadge = "https://example.com/rm.png",
        homeScore = homeScore,
        awayTeamId = "40",
        awayTeamName = "Liverpool",
        awayTeamBadge = "https://example.com/liv.png",
        awayScore = awayScore,
        stadiumName = "Santiago Bernabeu",
        cityName = "Madrid",
        beinChannel = "beIN Sports 1 HD",
        beinChannelNumberHint = "1",
        homeRedCards = homeRedCards,
        awayRedCards = awayRedCards,
        sourceProvider = sourceProvider,
        fetchedAtEpochMs = fetchedAtEpochMs
    )

    @Test
    fun t030_varDisallowedGoalRollsBackWhenHigherOrNewerAuthorityReportsLowerScore() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, StreamVaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = FootballRepository(
                context = context,
                favoriteTeamDao = db.favoriteTeamDao(),
                tournamentPreferenceDao = db.tournamentPreferenceDao(),
                streamDao = db.streamDao()
            )

            // 1. Higher-authority provider (api_football) rolls back a VAR-disallowed goal (2-1 -> 1-1)
            //    and a rescinded red card (1 -> 0) reported by a lower-authority feed (thesportsdb).
            val staleTsdbPreVar = sampleMatch(
                matchId = "tsdb_1001",
                homeScore = 2,
                awayScore = 1,
                homeRedCards = 1,
                awayRedCards = 0,
                sourceProvider = "thesportsdb",
                fetchedAtEpochMs = 1_000L
            )
            val authoritativeVarRollback = sampleMatch(
                matchId = "apif_1001",
                homeScore = 1,
                awayScore = 1,
                homeRedCards = 0,
                awayRedCards = 0,
                sourceProvider = "api_football",
                fetchedAtEpochMs = 2_000L
            )

            val pairwiseHigher = ProviderAuthorityEngine.resolvePairwiseScores(
                existing = staleTsdbPreVar,
                candidate = authoritativeVarRollback
            )
            assertEquals(1, pairwiseHigher.homeScore)
            assertEquals(1, pairwiseHigher.awayScore)
            assertEquals(0, pairwiseHigher.homeRedCards)
            assertEquals("api_football", pairwiseHigher.winningProvider)

            val mergedHigher = repo.mergeMatchRecords(
                primaryLive = authoritativeVarRollback,
                badgeAndTvSource = staleTsdbPreVar
            )
            assertEquals(1, mergedHigher.homeScore)
            assertEquals(1, mergedHigher.awayScore)
            assertEquals(0, mergedHigher.homeRedCards)

            // 2. Same-provider newer observation rolls back a VAR-disallowed goal (2-1 -> 1-1).
            val olderApiFootball = sampleMatch(
                matchId = "apif_1001",
                homeScore = 2,
                awayScore = 1,
                homeRedCards = 1,
                sourceProvider = "api_football",
                fetchedAtEpochMs = 1_000L
            )
            val newerApiFootball = sampleMatch(
                matchId = "apif_1001",
                homeScore = 1,
                awayScore = 1,
                homeRedCards = 0,
                sourceProvider = "api_football",
                fetchedAtEpochMs = 3_000L
            )

            val pairwiseNewer = ProviderAuthorityEngine.resolvePairwiseScores(
                existing = olderApiFootball,
                candidate = newerApiFootball
            )
            assertEquals(1, pairwiseNewer.homeScore)
            assertEquals(1, pairwiseNewer.awayScore)
            assertEquals(0, pairwiseNewer.homeRedCards)

            val mergedSameProvider = repo.mergeMatchRecords(
                primaryLive = newerApiFootball,
                badgeAndTvSource = olderApiFootball
            )
            assertEquals(1, mergedSameProvider.homeScore)
            assertEquals(1, mergedSameProvider.awayScore)
            assertEquals(0, mergedSameProvider.homeRedCards)
        } finally {
            db.close()
        }
    }

    @Test
    fun t030_weakerProviderCannotOverwriteHigherAuthorityScore() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, StreamVaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = FootballRepository(
                context = context,
                favoriteTeamDao = db.favoriteTeamDao(),
                tournamentPreferenceDao = db.tournamentPreferenceDao(),
                streamDao = db.streamDao()
            )

            val primaryApiFootball = sampleMatch(
                matchId = "apif_2002",
                homeScore = 1,
                awayScore = 1,
                homeRedCards = 0,
                awayRedCards = 0,
                sourceProvider = "api_football",
                fetchedAtEpochMs = 1_000L
            )
            val weakerHigherScoreTsdb = sampleMatch(
                matchId = "tsdb_2002",
                homeScore = 2,
                awayScore = 1,
                homeRedCards = 1,
                awayRedCards = 0,
                sourceProvider = "thesportsdb",
                fetchedAtEpochMs = 9_000L
            )

            val pairwise = ProviderAuthorityEngine.resolvePairwiseScores(
                existing = primaryApiFootball,
                candidate = weakerHigherScoreTsdb
            )
            assertEquals(1, pairwise.homeScore)
            assertEquals(1, pairwise.awayScore)
            assertEquals(0, pairwise.homeRedCards)
            assertEquals("api_football", pairwise.winningProvider)

            // Even if weaker feed is passed as primaryLive, mergeMatchRecords must not let it overwrite higher authority
            val merged = repo.mergeMatchRecords(
                primaryLive = weakerHigherScoreTsdb,
                badgeAndTvSource = primaryApiFootball
            )
            assertEquals(1, merged.homeScore)
            assertEquals(1, merged.awayScore)
            assertEquals(0, merged.homeRedCards)

            // Null-score adoption: when existing has null scores and candidate has scores, adopt candidate
            val nullScorePrimary = primaryApiFootball.copy(homeScore = null, awayScore = null)
            val adopted = ProviderAuthorityEngine.resolvePairwiseScores(
                existing = nullScorePrimary,
                candidate = weakerHigherScoreTsdb
            )
            assertEquals(2, adopted.homeScore)
            assertEquals(1, adopted.awayScore)
        } finally {
            db.close()
        }
    }

    @Test
    fun t030_edgeClientMapsUnknownStatusToUpcomingNeverLive() {
        assertEquals(MatchStatus.LIVE, KickoffEdgeClient.parseMatchStatus("LIVE"))
        assertEquals(MatchStatus.HALFTIME, KickoffEdgeClient.parseMatchStatus("HT"))
        assertEquals(MatchStatus.FINISHED, KickoffEdgeClient.parseMatchStatus("FT"))
        assertEquals(MatchStatus.POSTPONED, KickoffEdgeClient.parseMatchStatus("PPD"))
        assertEquals(MatchStatus.CANCELLED, KickoffEdgeClient.parseMatchStatus("CANC"))
        assertEquals(MatchStatus.UPCOMING, KickoffEdgeClient.parseMatchStatus("UPCOMING"))

        // Unrecognized/blank upstream statuses must default safely to UPCOMING, never LIVE
        listOf("", "   ", "TBD", "SUSPENDED", "INTERRUPTED", "UNKNOWN_STATUS").forEach { raw ->
            assertEquals(
                "Expected '$raw' to map to UPCOMING",
                MatchStatus.UPCOMING,
                KickoffEdgeClient.parseMatchStatus(raw)
            )
        }

        val moroccoZone = UserZoneRegistry.getZoneByCode("MA")
        val json = """
            {
              "schemaVersion": 1,
              "generatedAtEpochMs": 1795719600000,
              "sourceProvider": "edge_worker",
              "matches": [
                {
                  "tournamentId": "laliga",
                  "tournamentName": "LaLiga",
                  "tournamentRegion": "Spain",
                  "kickoffEpochMs": 1795723200000,
                  "status": "AWAITING_DECISION",
                  "homeTeamName": "Real Madrid",
                  "awayTeamName": "Barcelona"
                },
                {
                  "tournamentId": "laliga",
                  "tournamentName": "LaLiga",
                  "tournamentRegion": "Spain",
                  "kickoffEpochMs": 1795723200000,
                  "homeTeamName": "Atletico Madrid",
                  "awayTeamName": "Sevilla"
                }
              ]
            }
        """.trimIndent()

        val parsed = KickoffEdgeClient.parseLiveDeltaJson(
            rawJson = json,
            zone = moroccoZone,
            manualOffsetMinutes = 0
        )
        assertEquals(2, parsed.size)
        assertEquals(MatchStatus.UPCOMING, parsed[0].status)
        assertEquals(MatchStatus.UPCOMING, parsed[1].status)
    }

    @Test
    fun t030_matchClockAuthorityDoesNotLockHigherScoreOverAuthoritativeRollback() {
        // 1. Higher-authority VAR rollback (1-1 from api_football) beats higher-score stale weaker feed (2-1 from thesportsdb)
        val staleTsdbHigherScore = sampleMatch(
            matchId = "tsdb_3003",
            liveMinuteOrBadge = "67'",
            homeScore = 2,
            awayScore = 1,
            sourceProvider = "thesportsdb",
            fetchedAtEpochMs = 1_000L
        )
        val authoritativeRollback = sampleMatch(
            matchId = "apif_3003",
            liveMinuteOrBadge = "67'",
            homeScore = 1,
            awayScore = 1,
            sourceProvider = "api_football",
            fetchedAtEpochMs = 2_000L
        )
        assertTrue(
            MatchClockEngine.shouldPreferCandidateByAuthority(
                existing = staleTsdbHigherScore,
                candidate = authoritativeRollback
            )
        )
        assertFalse(
            MatchClockEngine.shouldPreferCandidateByAuthority(
                existing = authoritativeRollback,
                candidate = staleTsdbHigherScore
            )
        )

        // 2. Same-provider newer VAR rollback (1-1 at t=3000) beats older higher score (2-1 at t=1000)
        val olderApiFootballHigherScore = sampleMatch(
            matchId = "apif_3003",
            liveMinuteOrBadge = "67'",
            homeScore = 2,
            awayScore = 1,
            sourceProvider = "api_football",
            fetchedAtEpochMs = 1_000L
        )
        val newerApiFootballRollback = sampleMatch(
            matchId = "apif_3003",
            liveMinuteOrBadge = "67'",
            homeScore = 1,
            awayScore = 1,
            sourceProvider = "api_football",
            fetchedAtEpochMs = 3_000L
        )
        assertTrue(
            MatchClockEngine.shouldPreferCandidateByAuthority(
                existing = olderApiFootballHigherScore,
                candidate = newerApiFootballRollback
            )
        )
        assertFalse(
            MatchClockEngine.shouldPreferCandidateByAuthority(
                existing = newerApiFootballRollback,
                candidate = olderApiFootballHigherScore
            )
        )
    }
}
