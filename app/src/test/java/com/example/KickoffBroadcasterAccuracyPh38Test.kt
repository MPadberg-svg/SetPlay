package com.example

import com.example.data.repository.FootballMatch
import com.example.data.repository.FootballRepository
import com.example.data.repository.MatchCenterEnricher
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchStatus
import com.example.data.repository.UserZoneRegistry
import java.io.File
import java.util.Calendar
import java.util.TimeZone
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PH-38 verification for Kickoff broadcaster accuracy: stale PPV ISO-date rejection,
 * regional-vs-foreign playlist partitioning in MatchCenterEnricher.buildMenaBroadcastGuide,
 * and MatchCenterDialog confidence / backup separation contracts.
 */
class KickoffBroadcasterAccuracyPh38Test {

    private fun utcEpochMs(year: Int, month: Int, day: Int, hour: Int = 15): Long {
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun resolveProjectFile(relativeFromRoot: String): File {
        val fromRoot = File(relativeFromRoot)
        if (fromRoot.exists()) return fromRoot
        val fromApp = File("..", relativeFromRoot)
        if (fromApp.exists()) return fromApp
        error("Could not locate $relativeFromRoot from ${File(".").absolutePath}")
    }

    @Test
    fun isPlaylistStreamDateCompatibleWithMatch_rejectsStalePpvAndAllowsCurrentOrUndated() {
        val kickoffMs = utcEpochMs(2026, 12, 17, 15)

        assertTrue(
            FootballRepository.isPlaylistStreamDateCompatibleWithMatch(
                streamName = "PEACOCK PPV 018 [Ipswich vs Brentford (2026-12-17 15:00:00)]",
                matchKickoffEpochMs = kickoffMs
            )
        )
        assertTrue(
            FootballRepository.isPlaylistStreamDateCompatibleWithMatch(
                streamName = "PEACOCK PPV 018 [Ipswich vs Brentford (2026-12-16 15:00:00)]",
                matchKickoffEpochMs = kickoffMs
            )
        )
        assertFalse(
            FootballRepository.isPlaylistStreamDateCompatibleWithMatch(
                streamName = "PEACOCK PPV 018 [Ipswich vs Brentford (2026-12-10 15:00:00)]",
                matchKickoffEpochMs = kickoffMs
            )
        )
        assertTrue(
            FootballRepository.isPlaylistStreamDateCompatibleWithMatch(
                streamName = "beIN Sports 3 HD : Ipswich vs Brentford",
                matchKickoffEpochMs = kickoffMs
            )
        )
        assertTrue(
            FootballRepository.isPlaylistStreamDateCompatibleWithMatch(
                streamName = "PEACOCK PPV 018 [Ipswich vs Brentford (2026-12-10 15:00:00)]",
                matchKickoffEpochMs = 0L
            )
        )
    }

    @Test
    fun buildMenaBroadcastGuide_prioritizesRegionalOverForeignPpvBackup() {
        val moroccoZone = UserZoneRegistry.getZoneByCode("MA")
        val match = FootballMatch(
            matchId = "ph38_test_1",
            tournamentId = "premier_league",
            tournamentName = "Premier League",
            tournamentRegion = "England",
            dayTab = MatchDayTab.TODAY,
            kickoffTimeFormatted = "15:00",
            kickoffDateFormatted = "Today • GMT+1",
            status = MatchStatus.UPCOMING,
            liveMinuteOrBadge = "15:00",
            homeTeamId = "h1",
            homeTeamName = "Ipswich Town",
            homeTeamBadge = "",
            homeScore = null,
            awayTeamId = "a1",
            awayTeamName = "Brentford",
            awayTeamBadge = "",
            awayScore = null,
            stadiumName = "Portman Road",
            cityName = "Ipswich",
            beinChannel = "beIN Sports 3 HD",
            beinChannelNumberHint = "3",
            fallbackMenaChannels = listOf("beIN Sports 4 HD"),
            userPlaylistChannels = listOf("PEACOCK PPV 018")
        )

        val enricher = MatchCenterEnricher(OkHttpClient())
        val guide = enricher.buildMenaBroadcastGuide(
            match = match,
            seed = 1,
            countryZone = moroccoZone
        )

        val beinIdx = guide.indexOfFirst { it.channelName == "beIN Sports 3 HD" }
        val peacockIdx = guide.indexOfFirst { it.channelName == "PEACOCK PPV 018" }
        assertTrue("Expected beIN Sports 3 HD in guide", beinIdx >= 0)
        assertTrue("Expected PEACOCK PPV 018 in guide", peacockIdx >= 0)
        assertTrue("Regional beIN must precede foreign PPV backup", beinIdx < peacockIdx)

        val bein = guide[beinIdx]
        val peacock = guide[peacockIdx]
        assertFalse(bein.isForeignBackup)
        assertTrue(bein.isPrimaryBroadcaster)

        assertTrue(peacock.isForeignBackup)
        assertFalse(peacock.isPrimaryBroadcaster)
        assertEquals("Other Playlist Feed", peacock.providerGroup)
    }

    @Test
    fun ph38Contracts_dialogTagsAndVersionUnchanged() {
        val dialogSrc = resolveProjectFile("app/src/main/java/com/example/ui/home/MatchCenterDialog.kt").readText()
        assertTrue(dialogSrc.contains("kickoff_unconfirmed_rights_note"))
        assertTrue(dialogSrc.contains("kickoff_foreign_playlist_row"))
        assertTrue(dialogSrc.contains("OTHER PLAYLIST FEEDS (NON-REGIONAL)"))

        val gradleProps = resolveProjectFile("gradle.properties").readText()
        val versionCode = Regex("""SETPLAY_VERSION_CODE=(\d+)""").find(gradleProps)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("Expected SETPLAY_VERSION_CODE >= 49", versionCode >= 49)
        assertTrue("Expected semver SETPLAY_VERSION_NAME", Regex("""SETPLAY_VERSION_NAME=\d+\.\d+\.\d+""").containsMatchIn(gradleProps))
    }
}
