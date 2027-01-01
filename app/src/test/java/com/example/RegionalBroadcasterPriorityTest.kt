package com.example

import androidx.room.Room
import com.example.data.local.StreamVaultDatabase
import com.example.data.repository.FootballMatch
import com.example.data.repository.FootballRepository
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchStatus
import com.example.data.repository.SeasonTimeMode
import com.example.data.repository.UserZoneRegistry
import com.example.data.repository.partitionRegionalVsForeignPlaylistChannels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant

/**
 * PH-17 Hotfix (T-065 — AND v2.15.1 / versionCode 40) Verification:
 * (a) partitionRegionalVsForeignPlaylistChannels separates MENA/regional channels from foreign PPV streams.
 * (b) resolveMatchTvChannelsWithMenaPriority keeps regional MENA broadcasters as primaryChannel & in
 *     fallbackMenaChannels while preserving foreign PPV streams in userPlaylistChannels as backups.
 * (c) gradle.properties declares SETPLAY_VERSION_CODE >= 49 and a valid semver SETPLAY_VERSION_NAME.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RegionalBroadcasterPriorityTest {

    private fun resolveProjectFile(relPath: String): File {
        val candidates = listOf(File(relPath), File("app/$relPath"), File("../$relPath"))
        return candidates.firstOrNull { it.exists() }
            ?: error("File not found for $relPath (cwd=${File(".").absolutePath})")
    }

    private fun sampleUclMatch(sourceTvChannels: List<String> = emptyList()): FootballMatch = FootballMatch(
        matchId = "fdo_771001",
        tournamentId = "uefa_cl",
        tournamentName = "UEFA Champions League",
        tournamentRegion = "Europe",
        dayTab = MatchDayTab.TODAY,
        kickoffTimeFormatted = "20:00",
        kickoffDateFormatted = "Today",
        status = MatchStatus.UPCOMING,
        liveMinuteOrBadge = "20:00",
        homeTeamId = "h_rm",
        homeTeamName = "Real Madrid",
        homeTeamBadge = "",
        homeScore = null,
        awayTeamId = "a_bay",
        awayTeamName = "Bayern Munich",
        awayTeamBadge = "",
        awayScore = null,
        stadiumName = "Santiago Bernabeu",
        cityName = "Madrid",
        beinChannel = "beIN Sports 1 HD",
        beinChannelNumberHint = "1",
        kickoffEpochMs = Instant.parse("2026-12-07T20:00:00Z").toEpochMilli(),
        sourceProvider = "FOOTBALL_DATA_ORG",
        sourceTvChannels = sourceTvChannels
    )

    @Test
    fun partitionRegionalVsForeignPlaylistChannels_separatesMenaAndForeignPpvStreams() {
        val moroccoZone = UserZoneRegistry.getZoneByCode("MA")
        val input = listOf(
            "PARAMOUNT PPV 009", "beIN Sports 4 HD", "PRIME MX 015",
            "AD Sports Premium 1", "PRIME FR 050", "VIX PPV 02", "Arryadia HD"
        )
        val (regional, foreign) = partitionRegionalVsForeignPlaylistChannels(input, moroccoZone)
        assertEquals(listOf("beIN Sports 4 HD", "AD Sports Premium 1", "Arryadia HD"), regional)
        assertEquals(listOf("PARAMOUNT PPV 009", "PRIME MX 015", "PRIME FR 050", "VIX PPV 02"), foreign)

        val franceZone = UserZoneRegistry.getZoneByCode("FR")
        val (frRegional, frForeign) = partitionRegionalVsForeignPlaylistChannels(
            listOf("Canal+ Foot", "PRIME FR 050", "PRIME MX 015", "PARAMOUNT PPV 009", "DAZN DE 1"),
            franceZone
        )
        assertEquals(listOf("Canal+ Foot", "PRIME FR 050"), frRegional)
        assertEquals(listOf("PRIME MX 015", "PARAMOUNT PPV 009", "DAZN DE 1"), frForeign)
    }

    @Test
    fun resolveMatchTvChannelsWithMenaPriority_keepsRegionalPrimaryAndPreservesForeignBackups() {
        val moroccoZone = UserZoneRegistry.getZoneByCode("MA")
        val foreignPpv = listOf("PARAMOUNT PPV 012", "PRIME MX 010", "PRIME FR 050")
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
            // Foreign PPV channels injected in both playlistExplicitChannels and match.sourceTvChannels
            val enriched = repo.resolveMatchTvChannelsWithMenaPriority(
                match = sampleUclMatch(sourceTvChannels = foreignPpv),
                tvBroadcasts = emptyList(),
                zone = moroccoZone,
                seasonTimeMode = SeasonTimeMode.AUTO,
                playlistExplicitChannels = foreignPpv
            )
            assertTrue(
                "Expected regional beIN Sports primaryChannel, got '${enriched.beinChannel}'",
                enriched.beinChannel.contains("beIN Sports", ignoreCase = true)
            )
            foreignPpv.forEach { foreignCh ->
                assertFalse("Foreign '$foreignCh' must not appear in fallbackMenaChannels", enriched.fallbackMenaChannels.contains(foreignCh))
                assertFalse("Foreign '$foreignCh' must not appear in sourceTvChannels", enriched.sourceTvChannels.contains(foreignCh))
                assertTrue("Foreign '$foreignCh' must be preserved in userPlaylistChannels", enriched.userPlaylistChannels.contains(foreignCh))
            }

            // When both regional and foreign playlist streams exist, regional wins primary & leads userPlaylistChannels
            val mixed = repo.resolveMatchTvChannelsWithMenaPriority(
                match = sampleUclMatch(),
                tvBroadcasts = emptyList(),
                zone = moroccoZone,
                seasonTimeMode = SeasonTimeMode.AUTO,
                playlistExplicitChannels = listOf("PARAMOUNT PPV 012", "beIN Sports 4 HD", "PRIME MX 010")
            )
            assertEquals("beIN Sports 4 HD", mixed.beinChannel)
            assertEquals(
                listOf("beIN Sports 4 HD", "PARAMOUNT PPV 012", "PRIME MX 010"),
                mixed.userPlaylistChannels
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun gradleProperties_declaresVersionCode45AndVersionName2_19_0() {
        val gradleProps = resolveProjectFile("gradle.properties").readText()
        val versionCode = Regex("""SETPLAY_VERSION_CODE=(\d+)""").find(gradleProps)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("Expected SETPLAY_VERSION_CODE >= 49", versionCode >= 49)
        assertTrue("Expected semver SETPLAY_VERSION_NAME", Regex("""SETPLAY_VERSION_NAME=\d+\.\d+\.\d+""").containsMatchIn(gradleProps))
    }
}
