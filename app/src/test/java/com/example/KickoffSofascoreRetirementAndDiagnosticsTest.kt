package com.example

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.repository.FootballMatch
import com.example.data.repository.FootballRepository
import com.example.data.repository.KickoffProviderId
import com.example.data.repository.KickoffSourceMonitor
import com.example.data.repository.KickoffTimeEngine
import com.example.data.repository.LineupAvailability
import com.example.data.repository.MatchCenterEnricher
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchStatus
import com.example.data.repository.SourceHealthStatus
import com.example.data.repository.UserZoneRegistry
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class KickoffSofascoreRetirementAndDiagnosticsTest {

    private fun buildSpyOkHttpClient(
        recordedUrls: MutableList<String>,
        sofascoreRequestCount: AtomicInteger
    ): OkHttpClient {
        val jsonMediaType = "application/json; charset=utf-8".toMediaType()
        return OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                recordedUrls.add(url)
                if (req.url.host.contains("sofascore.com", ignoreCase = true) ||
                    url.contains("sofascore.com", ignoreCase = true)
                ) {
                    sofascoreRequestCount.incrementAndGet()
                }
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"events":[],"teams":[],"games":[],"response":[]}""".toResponseBody(jsonMediaType))
                    .build()
            }
            .build()
    }

    private fun buildSampleMatch(): FootballMatch = FootballMatch(
        matchId = "t035_sample_match",
        tournamentId = "laliga",
        tournamentName = "LaLiga",
        tournamentRegion = "Spain",
        dayTab = MatchDayTab.TODAY,
        kickoffTimeFormatted = "20:00",
        kickoffDateFormatted = "Today • UTC+0",
        status = MatchStatus.UPCOMING,
        liveMinuteOrBadge = "20:00",
        homeTeamId = "real_madrid",
        homeTeamName = "Real Madrid",
        homeTeamBadge = "",
        homeScore = null,
        awayTeamId = "barcelona",
        awayTeamName = "Barcelona",
        awayTeamBadge = "",
        awayScore = null,
        stadiumName = "Santiago Bernabeu",
        cityName = "Madrid",
        beinChannel = "beIN Sports 3 HD",
        beinChannelNumberHint = "3",
        fallbackMenaChannels = listOf("SSC 1 HD"),
        sourceTvChannels = emptyList(),
        userPlaylistChannels = emptyList()
    )

    @Test
    fun t035_sofascoreProviderIsBlockedFromRuntimeRequestsAndHealthProbes() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences(KickoffSourceMonitor.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()

        val recordedUrls = CopyOnWriteArrayList<String>()
        val sofascoreHits = AtomicInteger(0)
        val spyClient = buildSpyOkHttpClient(recordedUrls, sofascoreHits)

        val monitor = KickoffSourceMonitor(app, spyClient)

        assertFalse(
            "Retired Sofascore provider must never be allowed for runtime requests",
            monitor.isProviderAllowed(KickoffProviderId.SOFASCORE_LIVE)
        )

        val initialSofascoreState = monitor.sourceHealthFlow.value
            .firstOrNull { it.provider == KickoffProviderId.SOFASCORE_LIVE }
        assertTrue("SOFASCORE_LIVE enum must remain present for backward compatibility", initialSofascoreState != null)
        assertEquals(SourceHealthStatus.UNCONFIGURED, initialSofascoreState?.status)
        assertFalse(initialSofascoreState?.isEnabled ?: true)
        assertEquals(KickoffSourceMonitor.SOFASCORE_RETIRED_DETAIL, initialSofascoreState?.statusDetail)
        assertEquals("Retired", initialSofascoreState?.remainingQuotaLabel)

        val probedStates = runBlocking { monitor.checkAllSourcesHealth() }
        val probedSofascore = probedStates.firstOrNull { it.provider == KickoffProviderId.SOFASCORE_LIVE }
        assertEquals(
            "checkAllSourcesHealth must issue zero HTTP requests to api.sofascore.com",
            0,
            sofascoreHits.get()
        )
        assertTrue(
            "No recorded probe URL may target sofascore.com: $recordedUrls",
            recordedUrls.none { it.contains("sofascore.com", ignoreCase = true) }
        )
        assertEquals(SourceHealthStatus.UNCONFIGURED, probedSofascore?.status)
        assertFalse(probedSofascore?.isEnabled ?: true)
        assertEquals(KickoffSourceMonitor.SOFASCORE_RETIRED_DETAIL, probedSofascore?.statusDetail)

        val db = Room.inMemoryDatabaseBuilder(app, StreamVaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repository = FootballRepository(
                context = app,
                favoriteTeamDao = db.favoriteTeamDao(),
                tournamentPreferenceDao = db.tournamentPreferenceDao(),
                streamDao = db.streamDao(),
                injectedSnapshotDao = db.kickoffDaySnapshotDao()
            )
            val maZone = UserZoneRegistry.getZoneByCode("MA")
            assertTrue(repository.fetchSofascoreDayTvListings("2026-12-01", maZone).isEmpty())
            assertTrue(repository.fetchSofascoreEventTvChannels(123456L, maZone).isEmpty())
            assertNull(
                repository.fetchSofascoreJsonWithBrowserHeaders(
                    "https://api.sofascore.com/api/v1/sport/football/events/live"
                )
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun t035_pipelineDiagnosticsFlagsStaticIndexStaleAfterTwelveHoursAndReportsCoverage() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val monitor = KickoffSourceMonitor(app)
        val nowMs = 1_796_000_000_000L
        val oneHourMs = 3_600_000L

        val fresh = monitor.buildPipelineDiagnosticsSummary(
            staticGeneratedAtMs = nowMs - 3L * oneHourMs,
            coveredCount = 13,
            totalCount = 13,
            isEdgeConfigured = true,
            nowMs = nowMs
        )
        assertEquals(3L, fresh.staticIndexAgeHours)
        assertFalse(fresh.isStaticIndexStale)
        assertEquals(13, fresh.coveredTournamentCount)
        assertEquals(13, fresh.totalTournamentCount)
        assertTrue(fresh.isEdgeWorkerConfigured)
        assertEquals(KickoffTimeEngine.isDeviceTzDataStale(), fresh.isDeviceTzDataStale)

        val exactBoundary = monitor.buildPipelineDiagnosticsSummary(
            staticGeneratedAtMs = nowMs - 12L * oneHourMs,
            coveredCount = 10,
            totalCount = 13,
            isEdgeConfigured = true,
            nowMs = nowMs
        )
        assertEquals(12L, exactBoundary.staticIndexAgeHours)
        assertFalse(exactBoundary.isStaticIndexStale)

        val stale = monitor.buildPipelineDiagnosticsSummary(
            staticGeneratedAtMs = nowMs - 13L * oneHourMs,
            coveredCount = 5,
            totalCount = 13,
            isEdgeConfigured = false,
            nowMs = nowMs
        )
        assertEquals(13L, stale.staticIndexAgeHours)
        assertTrue(stale.isStaticIndexStale)
        assertEquals(5, stale.coveredTournamentCount)
        assertEquals(13, stale.totalTournamentCount)
        assertFalse(stale.isEdgeWorkerConfigured)

        val missing = monitor.buildPipelineDiagnosticsSummary(
            staticGeneratedAtMs = 0L,
            coveredCount = 0,
            totalCount = 13,
            isEdgeConfigured = false,
            nowMs = nowMs
        )
        assertNull(missing.staticIndexAgeHours)
        assertTrue(missing.isStaticIndexStale)
        assertEquals(0, missing.coveredTournamentCount)
        assertEquals(13, missing.totalTournamentCount)
    }

    @Test
    fun t035_matchCenterDoesNotIssueSofascoreRequestsAndFallsBackHonestly() {
        val recordedUrls = CopyOnWriteArrayList<String>()
        val sofascoreHits = AtomicInteger(0)
        val spyClient = buildSpyOkHttpClient(recordedUrls, sofascoreHits)

        val enricher = MatchCenterEnricher(
            httpClient = spyClient,
            canAcquireSportsDbPermit = { false }
        )
        val sampleMatch = buildSampleMatch()
        val maZone = UserZoneRegistry.getZoneByCode("MA")

        val directSofascoreResult = enricher.fetchSofascoreEventLineupsAndTv(sampleMatch, maZone)
        assertNull(directSofascoreResult)
        assertEquals(0, sofascoreHits.get())

        val dossier = runBlocking {
            enricher.fetchMatchFullDossier(
                match = sampleMatch,
                forceRefresh = true,
                countryZone = maZone
            )
        }

        assertEquals(
            "Match Center full dossier enrichment must make zero calls to api.sofascore.com",
            0,
            sofascoreHits.get()
        )
        assertTrue(
            "No Match Center network request may target sofascore.com: $recordedUrls",
            recordedUrls.none { it.contains("sofascore.com", ignoreCase = true) }
        )
        assertEquals(LineupAvailability.UNAVAILABLE, dossier.lineups.availability)
        assertFalse(dossier.lineups.isConfirmed)
        assertTrue(dossier.lineups.homeStartingXI.isEmpty())
        assertTrue(dossier.lineups.awayStartingXI.isEmpty())
        assertTrue(dossier.lineups.homeBench.isEmpty())
        assertTrue(dossier.lineups.awayBench.isEmpty())
    }
}
