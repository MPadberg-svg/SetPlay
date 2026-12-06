package com.example

import androidx.compose.ui.graphics.Color
import androidx.room.Room
import com.example.data.local.StreamVaultDatabase
import com.example.data.repository.FootballMatch
import com.example.data.repository.FootballRepository
import com.example.data.repository.KickoffTimeEngine
import com.example.data.repository.MatchClockEngine
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchStatus
import com.example.data.repository.ProviderAuthorityEngine
import com.example.data.repository.SeasonTimeMode
import com.example.data.repository.UserZoneRegistry
import com.example.data.repository.formatDynamicKickoffTime
import com.example.ui.home.AdaptiveCrestIvoryPlaque
import com.example.ui.home.hasCustomCompetitionVectorEmblem
import com.example.ui.home.parseHalfTimePairFromLabel
import com.example.ui.home.resolveCompetitionAccentColor
import com.example.ui.home.shouldDisplayHalfTimeScore
import com.example.ui.home.usesIvoryAdaptiveCrestPlaque
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KickoffTimezoneAndAuthorityPh15Test {

    private fun sampleMatch(
        matchId: String,
        tournamentId: String = "uefa_cl",
        tournamentName: String = "UEFA Champions League",
        tournamentRegion: String = "Europe",
        homeTeamName: String = "Real Madrid",
        awayTeamName: String = "Bayern Munich",
        kickoffTimeFormatted: String = "20:00",
        kickoffEpochMs: Long = Instant.parse("2026-12-05T20:00:00Z").toEpochMilli(),
        status: MatchStatus = MatchStatus.UPCOMING,
        liveMinuteOrBadge: String = "20:00",
        homeScore: Int? = null,
        awayScore: Int? = null,
        sourceProvider: String = ""
    ): FootballMatch = FootballMatch(
        matchId = matchId,
        tournamentId = tournamentId,
        tournamentName = tournamentName,
        tournamentRegion = tournamentRegion,
        dayTab = MatchDayTab.TODAY,
        kickoffTimeFormatted = kickoffTimeFormatted,
        kickoffDateFormatted = "Today",
        status = status,
        liveMinuteOrBadge = liveMinuteOrBadge,
        homeTeamId = "h_$matchId",
        homeTeamName = homeTeamName,
        homeTeamBadge = "",
        homeScore = homeScore,
        awayTeamId = "a_$matchId",
        awayTeamName = awayTeamName,
        awayTeamBadge = "",
        awayScore = awayScore,
        stadiumName = "Stadium",
        cityName = "City",
        beinChannel = "beIN Sports 1 HD",
        beinChannelNumberHint = "1",
        kickoffEpochMs = kickoffEpochMs,
        sourceProvider = sourceProvider
    )

    @Test
    fun post2026cKickoffEpochMs_remainsImmutableAndFreeOfMinus1HourDrift() {
        // 2026-12-05T20:00:00Z (post-2026-09-20 tzdata 2026c where Africa/Casablanca is UTC+0)
        val utcEpochMs = Instant.parse("2026-12-05T20:00:00Z").toEpochMilli()
        val match = sampleMatch(
            matchId = "fdo_991001",
            kickoffEpochMs = utcEpochMs,
            sourceProvider = "FOOTBALL_DATA_ORG"
        )
        val parisZone = UserZoneRegistry.getZoneByCode("FR")

        val app = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(app, StreamVaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = FootballRepository(
                context = app,
                favoriteTeamDao = db.favoriteTeamDao(),
                tournamentPreferenceDao = db.tournamentPreferenceDao(),
                streamDao = db.streamDao(),
                injectedSnapshotDao = db.kickoffDaySnapshotDao()
            )
            val enriched = repo.resolveMatchTvChannelsWithMenaPriority(
                match = match,
                tvBroadcasts = emptyList(),
                zone = parisZone,
                seasonTimeMode = SeasonTimeMode.AUTO
            )
            assertEquals(
                "Valid kickoffEpochMs must never be overwritten by summer GMT+1 re-derivation",
                utcEpochMs,
                enriched.kickoffEpochMs
            )

            val formattedParisAuto = parisZone.convertMoroccoTimeToZoneTime(
                moroccoTimeHHmm = "20:00",
                mode = SeasonTimeMode.AUTO,
                epochMs = utcEpochMs
            )
            assertEquals("21:00", formattedParisAuto)

            val formattedFromEpoch = formatDynamicKickoffTime(
                kickoffEpochMs = enriched.kickoffEpochMs,
                zone = parisZone,
                manualOffsetMinutes = 0,
                use24Hour = true
            )
            assertEquals("21:00", formattedFromEpoch)
        } finally {
            db.close()
        }
    }

    @Test
    fun localDayBucketing_assignsLateUtcMatchesToActiveLocalDateAndDayTab() {
        // 2026-12-06T01:30:00Z is still 2026-12-05 20:30 in America/New_York (UTC-5)
        val startIso = "2026-12-06T01:30:00Z"
        val kickoffMs = Instant.parse(startIso).toEpochMilli()
        val nyZoneId = "America/New_York"

        assertTrue(
            KickoffTimeEngine.isEpochInLocalDay(
                kickoffEpochMs = kickoffMs,
                localIsoDate = "2026-12-05",
                timeZoneId = nyZoneId
            )
        )
        assertFalse(
            KickoffTimeEngine.isEpochInLocalDay(
                kickoffEpochMs = kickoffMs,
                localIsoDate = "2026-12-06",
                timeZoneId = nyZoneId
            )
        )

        assertTrue(
            FootballRepository.doesEventMatchExpectedIsoDate(
                rawIsoOrDate = startIso,
                expectedIsoDate = "2026-12-05",
                timeZoneId = nyZoneId
            )
        )
        assertFalse(
            FootballRepository.doesEventMatchExpectedIsoDate(
                rawIsoOrDate = startIso,
                expectedIsoDate = "2026-12-06",
                timeZoneId = nyZoneId
            )
        )

        // When "now" in New York is 2026-12-06 14:00 local (19:00Z), 2026-12-06T01:30:00Z was YESTERDAY in NY
        val nowEpochMs = Instant.parse("2026-12-06T19:00:00Z").toEpochMilli()
        assertEquals(
            MatchDayTab.YESTERDAY,
            KickoffTimeEngine.resolveDayTabForEpoch(
                kickoffEpochMs = kickoffMs,
                nowEpochMs = nowEpochMs,
                timeZoneId = nyZoneId
            )
        )
    }

    @Test
    fun unifiedProviderAuthorityAndSuspendedStatus_maintainsSingleRankTableAndFdoPrefix() {
        assertEquals(100, ProviderAuthorityEngine.AUTHORITY_API_FOOTBALL)
        assertEquals(95, ProviderAuthorityEngine.AUTHORITY_EDGE_WORKER)
        assertEquals(85, ProviderAuthorityEngine.AUTHORITY_ESPN)
        assertEquals(80, ProviderAuthorityEngine.AUTHORITY_SPORT_API_AI)
        assertEquals(75, ProviderAuthorityEngine.AUTHORITY_FOOTBALL_DATA_ORG)
        assertEquals(70, ProviderAuthorityEngine.AUTHORITY_SCORES_365)
        assertEquals(50, ProviderAuthorityEngine.AUTHORITY_THESPORTSDB)

        // fdo_ prefix must resolve to football_data (75) in both engines, never THESPORTSDB (50)
        val fdoMatch = sampleMatch(matchId = "fdo_55123", sourceProvider = "")
        assertEquals("football_data", ProviderAuthorityEngine.resolveProviderKey(fdoMatch))
        assertEquals(75, ProviderAuthorityEngine.authorityRankFor(fdoMatch))
        assertEquals(75, MatchClockEngine.resolveProviderAuthority(fdoMatch).second)

        val apiFootballLive = sampleMatch(
            matchId = "apif_1001",
            tournamentId = "premier_league",
            tournamentName = "Premier League",
            tournamentRegion = "England",
            homeTeamName = "Arsenal",
            awayTeamName = "Chelsea",
            status = MatchStatus.LIVE,
            liveMinuteOrBadge = "64'",
            homeScore = 2,
            awayScore = 1,
            sourceProvider = "API_FOOTBALL"
        )
        val sportApiCandidate = apiFootballLive.copy(
            matchId = "sportapi_1001",
            liveMinuteOrBadge = "61'",
            homeScore = 1,
            awayScore = 1,
            sourceProvider = "SPORT_API_AI"
        )
        assertFalse(
            "Lower-rank SportAPI live match must not overwrite higher-rank API-Football live state",
            ProviderAuthorityEngine.shouldPreferCandidateLiveState(
                existing = apiFootballLive,
                candidate = sportApiCandidate
            )
        )
        assertTrue(MatchStatus.entries.contains(MatchStatus.SUSPENDED))
    }

    @Test
    fun halfTimeScoreGuard_blocksImpossibleFirstHalfReadoutAndAllowsValidSecondHalfOrFinished() {
        // Impossible "0 : 0 (HT 1 - 0)" at 10' in 1st half must be suppressed
        assertFalse(
            shouldDisplayHalfTimeScore(
                status = MatchStatus.LIVE,
                liveMinute = 10,
                htHome = 1,
                htAway = 0,
                curHome = 0,
                curAway = 0
            )
        )
        // Valid 2nd-half live match at 58' where current score >= HT score
        assertTrue(
            shouldDisplayHalfTimeScore(
                status = MatchStatus.LIVE,
                liveMinute = 58,
                htHome = 1,
                htAway = 0,
                curHome = 2,
                curAway = 1
            )
        )
        // Valid FT match
        assertTrue(
            shouldDisplayHalfTimeScore(
                status = MatchStatus.FINISHED,
                liveMinute = 90,
                htHome = 1,
                htAway = 1,
                curHome = 2,
                curAway = 1
            )
        )
        assertEquals(1 to 0, parseHalfTimePairFromLabel("HT 1 - 0"))
    }

    @Test
    fun cafOfficialLogosAndAdaptiveCrestPlaque_enableRemoteArtworkAndDistinctAccents() {
        assertFalse(hasCustomCompetitionVectorEmblem("caf_cl"))
        assertFalse(hasCustomCompetitionVectorEmblem("caf_confed"))
        assertTrue(hasCustomCompetitionVectorEmblem("intl_official"))

        assertEquals(Color(0xFFF5C451), resolveCompetitionAccentColor("caf_cl"))
        assertEquals(Color(0xFF14B8A6), resolveCompetitionAccentColor("caf_confed"))

        assertEquals(Color(0xFFF4F7F6), AdaptiveCrestIvoryPlaque)
        assertTrue(usesIvoryAdaptiveCrestPlaque("bundesliga"))
        assertTrue(usesIvoryAdaptiveCrestPlaque("caf_cl"))
        assertTrue(usesIvoryAdaptiveCrestPlaque("Juventus"))
        assertTrue(usesIvoryAdaptiveCrestPlaque("Tottenham Hotspur"))
    }
}
