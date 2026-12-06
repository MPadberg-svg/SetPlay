package com.example

import com.example.data.repository.FootballMatch
import com.example.data.repository.LeagueStandingRow
import com.example.data.repository.LineupStatus
import com.example.data.repository.MatchCenterEnricher
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchLineupsData
import com.example.data.repository.MatchStatus
import com.example.ui.home.WatchActionKind
import com.example.ui.home.WatchActionResolver
import com.example.ui.home.resolveBroadcastProviderBadgeStyle
import com.example.ui.home.sanitizeBroadcastChannelLabel
import okhttp3.OkHttpClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WatchActionResolverAndLineupsTest {

    private val nowMs = 1_765_000_000_000L

    @Test
    fun watchActionResolver_coversAll12ScenariosWithStrictPrecedence() {
        // 1. Upcoming >30m -> REMIND
        val upcomingFar = WatchActionResolver.resolve(
            status = MatchStatus.UPCOMING,
            kickoffEpochMs = nowMs + 90L * 60_000L,
            nowEpochMs = nowMs,
            sanitizedBroadcaster = "beIN Sports 1 HD",
            playableSourceCount = 2
        )
        assertEquals(WatchActionKind.REMIND, upcomingFar.kind)
        assertEquals("Remind", upcomingFar.label)
        assertFalse(upcomingFar.isPrimaryWatch)

        // 2. Upcoming <=30m with broadcaster & source -> PRE_MATCH
        val upcomingPreMatch = WatchActionResolver.resolve(
            status = MatchStatus.UPCOMING,
            kickoffEpochMs = nowMs + 15L * 60_000L,
            nowEpochMs = nowMs,
            sanitizedBroadcaster = "beIN Sports 1 HD",
            playableSourceCount = 1
        )
        assertEquals(WatchActionKind.PRE_MATCH, upcomingPreMatch.kind)
        assertEquals("Pre-Match", upcomingPreMatch.label)
        assertTrue(upcomingPreMatch.isPlayableAction)

        // 3. Upcoming <=30m without source or blank broadcaster -> REMIND
        val upcomingNoSource = WatchActionResolver.resolve(
            status = MatchStatus.UPCOMING,
            kickoffEpochMs = nowMs + 10L * 60_000L,
            nowEpochMs = nowMs,
            sanitizedBroadcaster = "beIN Sports 1 HD",
            playableSourceCount = 0
        )
        assertEquals(WatchActionKind.REMIND, upcomingNoSource.kind)

        // 4. Live with 1 source -> WATCH_LIVE
        val liveSingle = WatchActionResolver.resolve(
            status = MatchStatus.LIVE,
            kickoffEpochMs = nowMs - 30L * 60_000L,
            nowEpochMs = nowMs,
            sanitizedBroadcaster = "ESPN 2",
            playableSourceCount = 1
        )
        assertEquals(WatchActionKind.WATCH_LIVE, liveSingle.kind)
        assertEquals("Watch Live", liveSingle.label)
        assertTrue(liveSingle.isPrimaryWatch)
        assertTrue(liveSingle.isPlayableAction)

        // 5. Live with >1 sources -> WATCH_MULTI
        val liveMulti = WatchActionResolver.resolve(
            status = MatchStatus.LIVE,
            kickoffEpochMs = nowMs - 30L * 60_000L,
            nowEpochMs = nowMs,
            sanitizedBroadcaster = "DAZN 1",
            playableSourceCount = 3
        )
        assertEquals(WatchActionKind.WATCH_MULTI, liveMulti.kind)
        assertEquals("Watch (3)", liveMulti.label)
        assertTrue(liveMulti.isPrimaryWatch)

        // 6. Live with 0 sources + broadcaster -> FIND_STREAM
        val liveFind = WatchActionResolver.resolve(
            status = MatchStatus.LIVE,
            kickoffEpochMs = nowMs - 20L * 60_000L,
            nowEpochMs = nowMs,
            sanitizedBroadcaster = "Paramount+",
            playableSourceCount = 0
        )
        assertEquals(WatchActionKind.FIND_STREAM, liveFind.kind)
        assertEquals("Find Stream", liveFind.label)
        assertFalse(liveFind.isPlayableAction)

        // 7. Live with 0 sources + blank broadcaster -> NONE
        val liveBlank = WatchActionResolver.resolve(
            status = MatchStatus.LIVE,
            kickoffEpochMs = nowMs - 20L * 60_000L,
            nowEpochMs = nowMs,
            sanitizedBroadcaster = "",
            playableSourceCount = 0
        )
        assertEquals(WatchActionKind.NONE, liveBlank.kind)
        assertEquals("", liveBlank.label)

        // 8. Live with dead link error (0 sources vs >0 backup sources)
        val deadOffline = WatchActionResolver.resolve(
            status = MatchStatus.LIVE,
            kickoffEpochMs = nowMs - 20L * 60_000L,
            nowEpochMs = nowMs,
            sanitizedBroadcaster = "beIN Sports 1",
            playableSourceCount = 0,
            hasDeadLinkError = true
        )
        assertEquals(WatchActionKind.STREAM_OFFLINE, deadOffline.kind)
        assertEquals("Stream Offline", deadOffline.label)
        assertFalse(deadOffline.isPlayableAction)

        val deadBackup = WatchActionResolver.resolve(
            status = MatchStatus.LIVE,
            kickoffEpochMs = nowMs - 20L * 60_000L,
            nowEpochMs = nowMs,
            sanitizedBroadcaster = "beIN Sports 1",
            playableSourceCount = 2,
            hasDeadLinkError = true
        )
        assertEquals(WatchActionKind.STREAM_OFFLINE, deadBackup.kind)
        assertEquals("Try Backup (2)", deadBackup.label)
        assertTrue(deadBackup.isPlayableAction)

        // 9. Halftime with 1 source -> WATCH_LIVE ("Live TV")
        val halftime = WatchActionResolver.resolve(
            status = MatchStatus.HALFTIME,
            kickoffEpochMs = nowMs - 50L * 60_000L,
            nowEpochMs = nowMs,
            sanitizedBroadcaster = "CBS Sports",
            playableSourceCount = 1
        )
        assertEquals(WatchActionKind.WATCH_LIVE, halftime.kind)
        assertEquals("Live TV", halftime.label)
        assertTrue(halftime.isPrimaryWatch)

        // 10. Finished -> STATS
        val finished = WatchActionResolver.resolve(
            status = MatchStatus.FINISHED,
            kickoffEpochMs = nowMs - 150L * 60_000L,
            nowEpochMs = nowMs,
            sanitizedBroadcaster = "beIN Sports 1",
            playableSourceCount = 2
        )
        assertEquals(WatchActionKind.STATS, finished.kind)
        assertEquals("Stats ›", finished.label)

        // 11. Postponed -> DETAILS
        val postponed = WatchActionResolver.resolve(
            status = MatchStatus.POSTPONED,
            kickoffEpochMs = nowMs,
            nowEpochMs = nowMs,
            sanitizedBroadcaster = "beIN Sports 1",
            playableSourceCount = 1
        )
        assertEquals(WatchActionKind.DETAILS, postponed.kind)
        assertEquals("Details ›", postponed.label)

        // 12. Cancelled -> NONE & Suspended -> STATUS
        val cancelled = WatchActionResolver.resolve(
            status = MatchStatus.CANCELLED,
            kickoffEpochMs = nowMs,
            nowEpochMs = nowMs,
            sanitizedBroadcaster = "beIN Sports 1",
            playableSourceCount = 1
        )
        assertEquals(WatchActionKind.NONE, cancelled.kind)
        assertEquals("", cancelled.label)

        val suspended = WatchActionResolver.resolve(
            status = MatchStatus.SUSPENDED,
            kickoffEpochMs = nowMs,
            nowEpochMs = nowMs,
            sanitizedBroadcaster = "beIN Sports 1",
            playableSourceCount = 1
        )
        assertEquals(WatchActionKind.STATUS, suspended.kind)
        assertEquals("Status ›", suspended.label)
    }

    @Test
    fun sanitizeBroadcastChannelLabel_stripsIptvPrefixesAndBracketedPayloads() {
        assertEquals(
            "VIX PPV 07",
            sanitizeBroadcastChannelLabel("US| VIX PPV 07 [Osasuna vs. Elche (2026-12-06 07:55:00)]")
        )
        assertEquals(
            "DAZN 45",
            sanitizeBroadcastChannelLabel("FR| DAZN 45 [Alaves vs. Espanyol]")
        )
        assertEquals("", sanitizeBroadcastChannelLabel("   "))
        assertEquals("", sanitizeBroadcastChannelLabel("Live Broadcast"))
    }

    @Test
    fun resolveBroadcastProviderBadgeStyle_mapsParamountCbsEspnAccuratelyWithoutSkyFallback() {
        assertEquals("PARA+", resolveBroadcastProviderBadgeStyle("US| PARAMOUNT PPV 022").providerTag)
        assertEquals("CBS", resolveBroadcastProviderBadgeStyle("CBS Sports Golazo").providerTag)
        assertEquals("ESPN", resolveBroadcastProviderBadgeStyle("ESPN 2 HD").providerTag)
        assertEquals("PEACOCK", resolveBroadcastProviderBadgeStyle("Peacock Premium").providerTag)
        assertEquals("VIX", resolveBroadcastProviderBadgeStyle("ViX+").providerTag)
        assertEquals("PRIME", resolveBroadcastProviderBadgeStyle("Prime Video").providerTag)
        assertEquals("DAZN", resolveBroadcastProviderBadgeStyle("DAZN 1").providerTag)
        assertEquals("beIN", resolveBroadcastProviderBadgeStyle("beIN Sports 1").providerTag)
        assertEquals("TNT", resolveBroadcastProviderBadgeStyle("TNT Sports 1").providerTag)
        assertEquals("SKY", resolveBroadcastProviderBadgeStyle("Sky Sports Main Event").providerTag)
    }

    @Test
    fun lineupsAndEnricher_parseRealSubMinutesRemoveSofascoreAndComputeStatelessStandings() {
        val enricher = MatchCenterEnricher(OkHttpClient())

        // Retired Sofascore portrait URL builder must return blank
        assertEquals("", enricher.buildSofascorePlayerPhotoUrl(814594L))

        // LineupStatus enum exposes all 4 explicit states & defaults safely
        val emptyLineups = MatchLineupsData(
            isConfirmed = false,
            homeFormation = "",
            awayFormation = "",
            homeCoach = "",
            awayCoach = "",
            homeStartingXI = emptyList(),
            awayStartingXI = emptyList(),
            homeBench = emptyList(),
            awayBench = emptyList(),
            missingPlayers = emptyList()
        )
        assertEquals(LineupStatus.UNAVAILABLE, emptyLineups.lineupStatus)
        assertEquals(4, LineupStatus.entries.size)

        // Real substitution minutes parsed from ESPN keyEvents (never hardcoded "68'")
        val espnSummary = JSONObject(
            """
            {
              "keyEvents": [
                {
                  "type": { "text": "Substitution" },
                  "clock": { "displayValue": "74'" },
                  "participants": [
                    { "athlete": { "displayName": "Lamine Yamal" } },
                    { "athlete": { "displayName": "Ferran Torres" } }
                  ]
                }
              ]
            }
            """.trimIndent()
        )
        val parsedMinutes = enricher.extractEspnSubstitutionMinutes(espnSummary)
        assertEquals("74'", parsedMinutes["lamine yamal"])
        assertEquals("74'", parsedMinutes["ferran torres"])
        assertNull(parsedMinutes["pedri"])
        assertTrue(enricher.extractEspnSubstitutionMinutes(null).isEmpty())

        // Stateless computeLiveInPlayStandings updates table without creating an OkHttpClient
        val match = FootballMatch(
            matchId = "m1",
            tournamentId = "laliga",
            tournamentName = "LaLiga",
            tournamentRegion = "Spain",
            dayTab = MatchDayTab.TODAY,
            kickoffTimeFormatted = "20:00",
            kickoffDateFormatted = "Today",
            status = MatchStatus.LIVE,
            liveMinuteOrBadge = "65'",
            homeTeamId = "bar",
            homeTeamName = "Barcelona",
            homeTeamBadge = "",
            homeScore = 2,
            awayTeamId = "rma",
            awayTeamName = "Real Madrid",
            awayTeamBadge = "",
            awayScore = 1,
            stadiumName = "",
            cityName = "",
            beinChannel = "beIN Sports 1",
            beinChannelNumberHint = "1"
        )
        val baseRows = listOf(
            LeagueStandingRow(1, "Real Madrid", "", 10, 8, 1, 1, "+12", 25, listOf("W", "W", "W", "D", "L")),
            LeagueStandingRow(2, "Barcelona", "", 10, 7, 2, 1, "+13", 23, listOf("W", "W", "D", "W", "W"))
        )
        val liveRows = MatchCenterEnricher.computeLiveInPlayStandings(baseRows, match)
        assertEquals("Barcelona", liveRows.first().teamName)
        assertEquals(26, liveRows.first().points)
    }
}
