package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.remote.KickoffStaticIndexManager
import com.example.data.repository.BroadcastMacroRegion
import com.example.data.repository.FootballRepository
import com.example.data.repository.KickoffTimeEngine
import com.example.data.repository.MatchDayTab
import com.example.data.repository.SeasonTimeMode
import com.example.data.repository.UserCountryZone
import com.example.data.repository.UserZoneRegistry
import com.example.data.repository.formatDynamicKickoffTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class KickoffTimezone2026cTest {

    @After
    fun tearDown() {
        KickoffStaticIndexManager.clearForTest()
    }

    private fun utcEpochMs(year: Int, month1Based: Int, day: Int, hour: Int, minute: Int = 0): Long {
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month1Based - 1, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun t028_moroccoPostSept2026IsPermanentUtc0EvenOnStaleDeviceTzData() {
        // Stale tzdata detection checks against MIN_REQUIRED_TZDATA ("2026c")
        assertTrue(KickoffTimeEngine.isDeviceTzDataStale(""))
        assertTrue(KickoffTimeEngine.isDeviceTzDataStale("2024a"))
        assertTrue(KickoffTimeEngine.isDeviceTzDataStale("2025b"))
        assertTrue(KickoffTimeEngine.isDeviceTzDataStale("2026a"))
        assertTrue(KickoffTimeEngine.isDeviceTzDataStale("2026b"))
        assertFalse(KickoffTimeEngine.isDeviceTzDataStale("2026c"))
        assertFalse(KickoffTimeEngine.isDeviceTzDataStale("2026d"))
        assertFalse(KickoffTimeEngine.isDeviceTzDataStale("2027a"))

        // Exact transition instant: 2026-09-20T00:00:00Z
        val exactCutoffMs = utcEpochMs(2026, 9, 20, 0, 0)
        assertEquals(KickoffTimeEngine.MOROCCO_UTC0_EFFECTIVE_EPOCH_MS, exactCutoffMs)

        // Post-Sept-2026 dates MUST be permanent UTC+0 even when deviceTzVersion is stale ("2024a" / "2026b")
        val oct15KickoffMs = utcEpochMs(2026, 10, 15, 20, 0)
        val dec01KickoffMs = utcEpochMs(2026, 12, 1, 19, 30)

        assertEquals(
            0,
            KickoffTimeEngine.resolveOffsetMillis(
                timeZoneId = "Africa/Casablanca",
                epochMs = exactCutoffMs,
                deviceTzVersion = "2024a"
            )
        )
        assertEquals(
            0,
            KickoffTimeEngine.resolveOffsetMillis(
                timeZoneId = "Africa/Casablanca",
                epochMs = oct15KickoffMs,
                deviceTzVersion = "2026b"
            )
        )
        assertEquals(
            "20:00",
            KickoffTimeEngine.formatLocalKickoffTime(
                epochMs = oct15KickoffMs,
                timeZoneId = "Africa/Casablanca",
                deviceTzVersion = "2024a"
            )
        )
        assertEquals(
            "19:30",
            KickoffTimeEngine.formatLocalKickoffTime(
                epochMs = dec01KickoffMs,
                timeZoneId = "Africa/Casablanca",
                deviceTzVersion = "2025b"
            )
        )
        assertEquals("GMT+0", KickoffTimeEngine.formatOffsetLabel(0))

        // Historical pre-Sept-20-2026 instant (July 15, 2026 20:00 UTC) stays GMT+1 (21:00)
        val july15KickoffMs = utcEpochMs(2026, 7, 15, 20, 0)
        assertEquals(
            60 * 60_000,
            KickoffTimeEngine.resolveOffsetMillis(
                timeZoneId = "Africa/Casablanca",
                epochMs = july15KickoffMs,
                deviceTzVersion = "2026c"
            )
        )
        assertEquals(
            "21:00",
            KickoffTimeEngine.formatLocalKickoffTime(
                epochMs = july15KickoffMs,
                timeZoneId = "Africa/Casablanca",
                deviceTzVersion = "2026c"
            )
        )
    }

    @Test
    fun t028_riyadhAndChicagoCrossMidnightFixturesMapToCorrectLocalDayBuckets() {
        // Riyadh (Asia/Riyadh, UTC+3):
        // - 2026-10-14T22:00:00Z is 2026-10-15 01:00 in Riyadh -> MUST appear on 2026-10-15
        // - 2026-10-15T22:00:00Z is 2026-10-16 01:00 in Riyadh -> MUST NOT appear on 2026-10-15
        val riyadhEarlyLocalOct15UtcMs = utcEpochMs(2026, 10, 14, 22, 0)
        val riyadhNextDayLocalOct16UtcMs = utcEpochMs(2026, 10, 15, 22, 0)

        // Chicago (America/Chicago, UTC-6 in December):
        // - 2026-12-01T02:00:00Z is 2026-11-30 20:00 in Chicago -> MUST NOT appear on 2026-12-01
        // - 2026-12-02T02:00:00Z is 2026-12-01 20:00 in Chicago -> MUST appear on 2026-12-01
        val chicagoPrevDayLocalNov30UtcMs = utcEpochMs(2026, 12, 1, 2, 0)
        val chicagoEveningLocalDec01UtcMs = utcEpochMs(2026, 12, 2, 2, 0)

        val generatedAtMs = riyadhEarlyLocalOct15UtcMs - 3_600_000L
        val scheduleJson = """
            {
              "schemaVersion": 1,
              "generatedAtEpochMs": $generatedAtMs,
              "windowStartDate": "2026-10-14",
              "windowEndDate": "2026-12-02",
              "days": {
                "2026-10-14": [
                  {
                    "canonicalId": "saudi_pro|2026-10-14|al hilal|al nassr",
                    "tournamentId": "saudi_pro",
                    "tournamentName": "Roshn Saudi League",
                    "tournamentRegion": "Saudi Arabia",
                    "kickoffEpochMs": $riyadhEarlyLocalOct15UtcMs,
                    "status": "UPCOMING",
                    "liveMinuteOrBadge": "",
                    "homeTeamId": "1",
                    "homeTeamName": "Al-Hilal",
                    "homeTeamBadge": "",
                    "homeScore": null,
                    "awayTeamId": "2",
                    "awayTeamName": "Al-Nassr",
                    "awayTeamBadge": "",
                    "awayScore": null,
                    "stadiumName": "Kingdom Arena",
                    "espnEventId": "1001",
                    "sourceProvider": "espn_soccer"
                  }
                ],
                "2026-10-15": [
                  {
                    "canonicalId": "saudi_pro|2026-10-15|al ittihad|al ahli",
                    "tournamentId": "saudi_pro",
                    "tournamentName": "Roshn Saudi League",
                    "tournamentRegion": "Saudi Arabia",
                    "kickoffEpochMs": $riyadhNextDayLocalOct16UtcMs,
                    "status": "UPCOMING",
                    "liveMinuteOrBadge": "",
                    "homeTeamId": "3",
                    "homeTeamName": "Al-Ittihad",
                    "homeTeamBadge": "",
                    "homeScore": null,
                    "awayTeamId": "4",
                    "awayTeamName": "Al-Ahli",
                    "awayTeamBadge": "",
                    "awayScore": null,
                    "stadiumName": "King Abdullah Sports City",
                    "espnEventId": "1002",
                    "sourceProvider": "espn_soccer"
                  }
                ],
                "2026-12-01": [
                  {
                    "canonicalId": "uefa_cl|2026-12-01|arsenal|bayern",
                    "tournamentId": "uefa_cl",
                    "tournamentName": "UEFA Champions League",
                    "tournamentRegion": "Europe",
                    "kickoffEpochMs": $chicagoPrevDayLocalNov30UtcMs,
                    "status": "UPCOMING",
                    "liveMinuteOrBadge": "",
                    "homeTeamId": "5",
                    "homeTeamName": "Arsenal",
                    "homeTeamBadge": "",
                    "homeScore": null,
                    "awayTeamId": "6",
                    "awayTeamName": "Bayern Munich",
                    "awayTeamBadge": "",
                    "awayScore": null,
                    "stadiumName": "Emirates Stadium",
                    "espnEventId": "1003",
                    "sourceProvider": "football_data"
                  }
                ],
                "2026-12-02": [
                  {
                    "canonicalId": "uefa_cl|2026-12-02|real madrid|barcelona",
                    "tournamentId": "uefa_cl",
                    "tournamentName": "UEFA Champions League",
                    "tournamentRegion": "Europe",
                    "kickoffEpochMs": $chicagoEveningLocalDec01UtcMs,
                    "status": "UPCOMING",
                    "liveMinuteOrBadge": "",
                    "homeTeamId": "7",
                    "homeTeamName": "Real Madrid",
                    "homeTeamBadge": "",
                    "homeScore": null,
                    "awayTeamId": "8",
                    "awayTeamName": "FC Barcelona",
                    "awayTeamBadge": "",
                    "awayScore": null,
                    "stadiumName": "Santiago Bernabeu",
                    "espnEventId": "1004",
                    "sourceProvider": "football_data"
                  }
                ]
              }
            }
        """.trimIndent()

        KickoffStaticIndexManager.loadFromJsonStringForTest(scheduleJson)

        val riyadhZone = UserZoneRegistry.getZoneByCode("SA")
        val riyadhRange = KickoffTimeEngine.computeLocalDayUtcRange("2026-10-15", riyadhZone.timeZoneId)
        assertEquals(
            listOf("2026-10-14", "2026-10-15"),
            KickoffTimeEngine.utcDateKeysCoveringRange(riyadhRange.first, riyadhRange.second)
        )

        val riyadhOct15Matches = KickoffStaticIndexManager.getMatchesForIsoDate(
            isoDate = "2026-10-15",
            dayTab = MatchDayTab.TODAY,
            zone = riyadhZone,
            manualOffsetMinutes = 0,
            nowMs = riyadhEarlyLocalOct15UtcMs
        )
        assertEquals(1, riyadhOct15Matches.size)
        assertEquals("Al-Hilal", riyadhOct15Matches.first().homeTeamName)
        assertEquals("01:00", riyadhOct15Matches.first().kickoffTimeFormatted)
        assertTrue(riyadhOct15Matches.first().kickoffDateFormatted.contains("GMT+3"))

        val chicagoZone = UserCountryZone(
            countryCode = "US_CHI",
            countryName = "United States (Chicago)",
            shortIso3 = "USA",
            flagEmoji = "🇺🇸",
            regionSubtitle = "Central Time",
            macroRegion = BroadcastMacroRegion.AMERICAS,
            timeZoneId = "America/Chicago",
            fixedOrStandardUtcOffsetLabel = "GMT-6",
            hasSeasonalTimeChange = true,
            winterUtcOffsetMinutes = -360,
            summerUtcOffsetMinutes = -300,
            winterTimeCode = "CST",
            summerTimeCode = "CDT",
            iptvCategoryPrefixes = listOf("US|"),
            satelliteOrPlatformInfo = "Paramount+",
            commentaryLanguageLabel = "English",
            primaryBroadcastersSummary = "CBS / Paramount+",
            spotlightTournamentId = "uefa_cl",
            sportsDbCountryMatchers = setOf("usa"),
            suggestedClubIds = emptyList()
        )
        val chicagoRange = KickoffTimeEngine.computeLocalDayUtcRange("2026-12-01", chicagoZone.timeZoneId)
        assertEquals(
            listOf("2026-12-01", "2026-12-02"),
            KickoffTimeEngine.utcDateKeysCoveringRange(chicagoRange.first, chicagoRange.second)
        )

        val chicagoDec01Matches = KickoffStaticIndexManager.getMatchesForIsoDate(
            isoDate = "2026-12-01",
            dayTab = MatchDayTab.TODAY,
            zone = chicagoZone,
            manualOffsetMinutes = 0,
            nowMs = chicagoEveningLocalDec01UtcMs
        )
        assertEquals(1, chicagoDec01Matches.size)
        assertEquals("Real Madrid", chicagoDec01Matches.first().homeTeamName)
        assertEquals("20:00", chicagoDec01Matches.first().kickoffTimeFormatted)
        assertTrue(chicagoDec01Matches.first().kickoffDateFormatted.contains("GMT-6"))
    }

    @Test
    fun t028_europeDstSpringAndAutumnTransitionsFormatAccurately() {
        val parisTz = "Europe/Paris"

        // Spring forward on Sunday 2026-03-29 at 01:00 UTC (CET UTC+1 -> CEST UTC+2)
        val beforeSpringUtcMs = utcEpochMs(2026, 3, 28, 20, 0)
        val afterSpringUtcMs = utcEpochMs(2026, 3, 29, 20, 0)
        assertEquals(1 * 3_600_000, KickoffTimeEngine.resolveOffsetMillis(parisTz, beforeSpringUtcMs))
        assertEquals("21:00", KickoffTimeEngine.formatLocalKickoffTime(beforeSpringUtcMs, parisTz))
        assertEquals(2 * 3_600_000, KickoffTimeEngine.resolveOffsetMillis(parisTz, afterSpringUtcMs))
        assertEquals("22:00", KickoffTimeEngine.formatLocalKickoffTime(afterSpringUtcMs, parisTz))

        val springDayRange = KickoffTimeEngine.computeLocalDayUtcRange("2026-03-29", parisTz)
        assertEquals(23L * 3_600_000L, springDayRange.second - springDayRange.first)

        // Autumn fall back on Sunday 2026-10-25 at 01:00 UTC (CEST UTC+2 -> CET UTC+1)
        val beforeAutumnUtcMs = utcEpochMs(2026, 10, 24, 20, 0)
        val afterAutumnUtcMs = utcEpochMs(2026, 10, 25, 20, 0)
        assertEquals(2 * 3_600_000, KickoffTimeEngine.resolveOffsetMillis(parisTz, beforeAutumnUtcMs))
        assertEquals("22:00", KickoffTimeEngine.formatLocalKickoffTime(beforeAutumnUtcMs, parisTz))
        assertEquals(1 * 3_600_000, KickoffTimeEngine.resolveOffsetMillis(parisTz, afterAutumnUtcMs))
        assertEquals("21:00", KickoffTimeEngine.formatLocalKickoffTime(afterAutumnUtcMs, parisTz))

        val autumnDayRange = KickoffTimeEngine.computeLocalDayUtcRange("2026-10-25", parisTz)
        assertEquals(25L * 3_600_000L, autumnDayRange.second - autumnDayRange.first)
    }

    @Test
    fun t028_albertaPermanentUtcMinus6EnforcedOnStaleTzData() {
        val edmontonTz = "America/Edmonton"

        // Exact effective instant: 2026-11-01T08:00:00Z
        val exactAlbertaCutoffMs = utcEpochMs(2026, 11, 1, 8, 0)
        assertEquals(KickoffTimeEngine.ALBERTA_UTC_MINUS_6_EFFECTIVE_EPOCH_MS, exactAlbertaCutoffMs)

        // Post-2026-11-01 winter date on stale device tzdata (< 2026c): MUST stay permanent UTC-6 (14:00, NOT 13:00 MST)
        val nov15UtcMs = utcEpochMs(2026, 11, 15, 20, 0)
        assertEquals(
            -6 * 3_600_000,
            KickoffTimeEngine.resolveOffsetMillis(
                timeZoneId = edmontonTz,
                epochMs = nov15UtcMs,
                deviceTzVersion = "2026a"
            )
        )
        assertEquals(
            "14:00",
            KickoffTimeEngine.formatLocalKickoffTime(
                epochMs = nov15UtcMs,
                timeZoneId = edmontonTz,
                deviceTzVersion = "2025b"
            )
        )
        assertEquals("GMT-6", KickoffTimeEngine.formatOffsetLabel(-6 * 3_600_000))

        // Prior winter before the law change (Jan 15, 2026 20:00 UTC) remains historical MST UTC-7 (13:00)
        val jan15UtcMs = utcEpochMs(2026, 1, 15, 20, 0)
        assertEquals(
            -7 * 3_600_000,
            KickoffTimeEngine.resolveOffsetMillis(
                timeZoneId = edmontonTz,
                epochMs = jan15UtcMs,
                deviceTzVersion = "2026a"
            )
        )
        assertEquals(
            "13:00",
            KickoffTimeEngine.formatLocalKickoffTime(
                epochMs = jan15UtcMs,
                timeZoneId = edmontonTz,
                deviceTzVersion = "2026a"
            )
        )
    }

    @Test
    fun t028_userCountryZoneOffsetAndFormattedTimeAlwaysAgreeForMorocco() {
        val moroccoZone = UserZoneRegistry.getZoneByCode("MA")
        val post2026cInstants = listOf(
            utcEpochMs(2026, 9, 20, 0, 0) to "00:00",
            utcEpochMs(2026, 10, 15, 20, 0) to "20:00",
            utcEpochMs(2026, 12, 1, 19, 45) to "19:45"
        )

        for ((epochMs, expectedTime) in post2026cInstants) {
            assertFalse(moroccoZone.isSummerTimeActive(SeasonTimeMode.AUTO, epochMs))
            assertEquals(0, moroccoZone.getAutoIanaOffsetMinutes(epochMs))
            assertEquals(0, moroccoZone.getEffectiveOffsetMinutes(SeasonTimeMode.AUTO, epochMs))
            assertEquals(0, moroccoZone.getEffectiveOffsetMinutes(epochMs, 0))
            assertEquals("GMT+0", moroccoZone.getUtcOffsetBadge(epochMs, SeasonTimeMode.AUTO))
            assertEquals("GMT+0", moroccoZone.getUtcOffsetBadge(epochMs, 0))
            assertEquals("Auto (Fixed)", moroccoZone.getClockStatusLabel(epochMs, 0))
            assertEquals(expectedTime, moroccoZone.formatLocalTime(epochMs, 0, true))
            assertEquals(expectedTime, moroccoZone.formatCurrentLocalClock(epochMs, SeasonTimeMode.AUTO))
            assertEquals(expectedTime, formatDynamicKickoffTime(epochMs, moroccoZone, 0))
            assertEquals(expectedTime, formatDynamicKickoffTime(epochMs, moroccoZone, SeasonTimeMode.AUTO))
            assertEquals(
                expectedTime,
                KickoffTimeEngine.formatLocalKickoffTime(epochMs, moroccoZone.timeZoneId)
            )
        }

        // Verify FootballRepository one-time Morocco 2026c legacy manual offset reset guard
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("setplay_football_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .clear()
            .putString("user_selected_country_code_v1", "MA")
            .putInt("user_manual_time_offset_minutes_v1", -60)
            .putBoolean(FootballRepository.KEY_MA_2026C_OFFSET_MIGRATED, false)
            .commit()

        val db = Room.inMemoryDatabaseBuilder(context, StreamVaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = FootballRepository(
                context = context,
                favoriteTeamDao = db.favoriteTeamDao(),
                tournamentPreferenceDao = db.tournamentPreferenceDao(),
                streamDao = db.streamDao(),
                injectedSnapshotDao = db.kickoffDaySnapshotDao()
            )
            // Legacy -60m Ramadan workaround is automatically cleared once for MA users
            assertEquals(0, repo.getManualTimeOffsetMinutes())
            assertTrue(prefs.getBoolean(FootballRepository.KEY_MA_2026C_OFFSET_MIGRATED, false))

            // Explicit subsequent user overrides are preserved once the guard flag is set
            assertEquals(-60, repo.setManualTimeOffsetMinutes(-60))
            val repoAfterRestart = FootballRepository(
                context = context,
                favoriteTeamDao = db.favoriteTeamDao(),
                tournamentPreferenceDao = db.tournamentPreferenceDao(),
                streamDao = db.streamDao(),
                injectedSnapshotDao = db.kickoffDaySnapshotDao()
            )
            assertEquals(-60, repoAfterRestart.getManualTimeOffsetMinutes())
        } finally {
            prefs.edit().clear().commit()
            db.close()
        }
    }
}
