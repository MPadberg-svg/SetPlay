package com.example

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.repository.CircuitState
import com.example.data.repository.FootballMatch
import com.example.data.repository.FootballRepository
import com.example.data.repository.IptvRepository
import com.example.data.repository.KickoffProviderId
import com.example.data.repository.KickoffSourceMonitor
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchStatus
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class KickoffConcurrencyAndBreakerTest {

    private fun sampleMatch(
        matchId: String,
        dayTab: MatchDayTab = MatchDayTab.TODAY,
        status: MatchStatus = MatchStatus.UPCOMING,
        kickoffEpochMs: Long = 0L,
        homeTeam: String = "Real Madrid",
        awayTeam: String = "Barcelona",
        homeScore: Int? = null,
        awayScore: Int? = null,
        liveBadge: String = "20:00",
        sourceProvider: String = "football_data"
    ): FootballMatch = FootballMatch(
        matchId = matchId,
        tournamentId = "laliga",
        tournamentName = "LaLiga EA Sports",
        tournamentRegion = "Spain",
        dayTab = dayTab,
        kickoffTimeFormatted = "20:00",
        kickoffDateFormatted = "Today • UTC+0",
        status = status,
        liveMinuteOrBadge = liveBadge,
        homeTeamId = "541",
        homeTeamName = homeTeam,
        homeTeamBadge = "",
        homeScore = homeScore,
        awayTeamId = "529",
        awayTeamName = awayTeam,
        awayTeamBadge = "",
        awayScore = awayScore,
        stadiumName = "Santiago Bernabeu",
        cityName = "Madrid",
        beinChannel = "beIN Sports 1 HD",
        beinChannelNumberHint = "1",
        kickoffEpochMs = kickoffEpochMs,
        sourceProvider = sourceProvider
    )

    @Test
    fun t032_halfOpenCircuitBreakerAdmitsExactlyOneConcurrentProbe() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val monitor = KickoffSourceMonitor(
            context = app,
            httpClient = IptvRepository.sharedOkHttpClient
        )
        val provider = KickoffProviderId.ESPN_SOCCER
        val t0 = 1_795_000_000_000L

        // Open circuit via HTTP 429 with 60s cooldown
        monitor.recordRuntimeResponse(
            provider = provider,
            httpCode = 429,
            remainingQuota = 0,
            retryAfterSeconds = 60L,
            nowMs = t0
        )
        assertEquals(CircuitState.OPEN, monitor.getCircuitState(provider))
        assertFalse(monitor.isProviderAllowed(provider, t0 + 30_000L))

        // At cooldown expiry, 16 concurrent callers race into isProviderAllowed(...)
        val threadCount = 16
        val startBarrier = CountDownLatch(1)
        val doneLatch = CountDownLatch(threadCount)
        val admittedCount = AtomicInteger(0)
        val rejectedCount = AtomicInteger(0)
        val executor = Executors.newFixedThreadPool(threadCount)
        val expiryMs = t0 + 60_000L

        try {
            repeat(threadCount) {
                executor.submit {
                    try {
                        startBarrier.await(3, TimeUnit.SECONDS)
                        if (monitor.isProviderAllowed(provider, expiryMs)) {
                            admittedCount.incrementAndGet()
                        } else {
                            rejectedCount.incrementAndGet()
                        }
                    } finally {
                        doneLatch.countDown()
                    }
                }
            }
            startBarrier.countDown()
            assertTrue("All probe threads must complete", doneLatch.await(5, TimeUnit.SECONDS))
        } finally {
            executor.shutdownNow()
        }

        // Exactly ONE caller may enter HALF_OPEN while all 15 peers are rejected
        assertEquals(1, admittedCount.get())
        assertEquals(threadCount - 1, rejectedCount.get())
        assertEquals(CircuitState.HALF_OPEN, monitor.getCircuitState(provider))
        assertFalse(
            "Subsequent caller while HALF_OPEN probe is in-flight must be blocked",
            monitor.isProviderAllowed(provider, expiryMs + 500L)
        )

        // Probe failure re-opens circuit and clears in-flight flag
        monitor.recordRuntimeResponse(
            provider = provider,
            httpCode = 503,
            nowMs = expiryMs + 1_000L
        )
        assertEquals(CircuitState.OPEN, monitor.getCircuitState(provider))
        assertFalse(monitor.isProviderAllowed(provider, expiryMs + 10_000L))

        // After exponential backoff (60s), again exactly one probe is admitted, and HTTP 200 closes circuit
        val nextExpiryMs = expiryMs + 61_000L
        assertTrue(monitor.isProviderAllowed(provider, nextExpiryMs))
        assertFalse(monitor.isProviderAllowed(provider, nextExpiryMs + 10L))
        assertEquals(CircuitState.HALF_OPEN, monitor.getCircuitState(provider))

        monitor.recordRuntimeResponse(
            provider = provider,
            httpCode = 200,
            nowMs = nextExpiryMs + 500L
        )
        assertEquals(CircuitState.CLOSED, monitor.getCircuitState(provider))
        assertTrue(monitor.isProviderAllowed(provider, nextExpiryMs + 1_000L))
        assertTrue(monitor.isProviderAllowed(provider, nextExpiryMs + 1_001L))
    }

    @Test
    fun t032_shouldPollLiveWindowSkipsIdleSchedulesAndPollsLiveOrImminentMatches() {
        val context = ApplicationProvider.getApplicationContext<Context>()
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
            val nowMs = 1_795_720_000_000L

            // Empty schedule -> idle
            assertFalse(repo.shouldPollLiveWindow(emptyList(), nowMs))

            // All finished matches -> idle
            val finishedOnly = listOf(
                sampleMatch("m_ft", status = MatchStatus.FINISHED, kickoffEpochMs = nowMs - 7_200_000L, liveBadge = "FT")
            )
            assertFalse(repo.shouldPollLiveWindow(finishedOnly, nowMs))

            // Upcoming match > 15 min away (2 hours from now) -> idle
            val farUpcoming = listOf(
                sampleMatch("m_far", status = MatchStatus.UPCOMING, kickoffEpochMs = nowMs + 7_200_000L)
            )
            assertFalse(repo.shouldPollLiveWindow(farUpcoming, nowMs))

            // Stale upcoming match > 3 hours past kickoff -> idle
            val staleUpcoming = listOf(
                sampleMatch("m_old", status = MatchStatus.UPCOMING, kickoffEpochMs = nowMs - 11_000_000L)
            )
            assertFalse(repo.shouldPollLiveWindow(staleUpcoming, nowMs))

            // Imminent upcoming match starting in 10 minutes -> poll active
            val imminentUpcoming = listOf(
                sampleMatch("m_imminent", status = MatchStatus.UPCOMING, kickoffEpochMs = nowMs + 600_000L)
            )
            assertTrue(repo.shouldPollLiveWindow(imminentUpcoming, nowMs))

            // Upcoming match whose kickoff passed 45 minutes ago (awaiting feed flip to LIVE) -> poll active
            val startedAwaitingFlip = listOf(
                sampleMatch("m_started", status = MatchStatus.UPCOMING, kickoffEpochMs = nowMs - 2_700_000L)
            )
            assertTrue(repo.shouldPollLiveWindow(startedAwaitingFlip, nowMs))

            // LIVE match -> poll active
            val liveList = listOf(
                sampleMatch("m_live", status = MatchStatus.LIVE, kickoffEpochMs = nowMs - 3_000_000L, liveBadge = "42'")
            )
            assertTrue(repo.shouldPollLiveWindow(liveList, nowMs))

            // HALFTIME match -> poll active
            val htList = listOf(
                sampleMatch("m_ht", status = MatchStatus.HALFTIME, kickoffEpochMs = nowMs - 3_300_000L, liveBadge = "HT")
            )
            assertTrue(repo.shouldPollLiveWindow(htList, nowMs))
        } finally {
            db.close()
        }
    }

    @Test
    fun t032_nonShrinkingSnapshotGuardPreventsDegradedPartialRunFromOverwritingRicherCache() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, StreamVaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val snapshotDao = db.kickoffDaySnapshotDao()
            val repo = FootballRepository(
                context = context,
                favoriteTeamDao = db.favoriteTeamDao(),
                tournamentPreferenceDao = db.tournamentPreferenceDao(),
                streamDao = db.streamDao(),
                injectedSnapshotDao = snapshotDao
            )
            val t0 = 1_795_720_000_000L

            // Pure guard matrix checks
            assertTrue(
                "Always persist when no existing snapshot exists",
                repo.shouldPersistSnapshotUpdate(0, 0L, 3, t0, isDegradedRun = true)
            )
            assertTrue(
                "Always persist when incoming count >= existing count",
                repo.shouldPersistSnapshotUpdate(10, t0 - 60_000L, 12, t0, isDegradedRun = true)
            )
            assertFalse(
                "Degraded partial run must NOT overwrite a richer recent (< 6h) snapshot",
                repo.shouldPersistSnapshotUpdate(10, t0 - 3_600_000L, 2, t0, isDegradedRun = true)
            )
            assertTrue(
                "Stale snapshot (>= 6h) may be replaced even during a degraded run",
                repo.shouldPersistSnapshotUpdate(10, t0 - 7L * 3_600_000L, 2, t0, isDegradedRun = true)
            )
            assertTrue(
                "Healthy non-degraded run may update count normally",
                repo.shouldPersistSnapshotUpdate(10, t0 - 3_600_000L, 8, t0, isDegradedRun = false)
            )

            // End-to-end Room verification: richer 5-match snapshot survives a degraded 1-match write
            val isoDate = "2026-11-28"
            val richSlate = (1..5).map { idx ->
                sampleMatch(
                    matchId = "rich_$idx",
                    homeTeam = "Home $idx",
                    awayTeam = "Away $idx",
                    kickoffEpochMs = t0 + idx * 1_800_000L,
                    sourceProvider = if (idx % 2 == 0) "football_data" else "espn_soccer"
                )
            }
            repo.persistDaySnapshot(isoDate, richSlate, fetchedAtMs = t0, isDegradedRun = false)
            val savedRich = snapshotDao.getSnapshotOnce(isoDate)
            assertNotNull(savedRich)
            assertEquals(5, savedRich!!.matchCount)

            val partialDegradedSlate = listOf(
                sampleMatch(
                    matchId = "partial_1",
                    homeTeam = "Home 1",
                    awayTeam = "Away 1",
                    kickoffEpochMs = t0 + 1_800_000L,
                    sourceProvider = "espn_soccer"
                )
            )
            repo.persistDaySnapshot(
                isoDateStr = isoDate,
                matches = partialDegradedSlate,
                fetchedAtMs = t0 + 600_000L, // 10 minutes later (< 6h)
                isDegradedRun = true
            )
            val afterDegradedAttempt = snapshotDao.getSnapshotOnce(isoDate)
            assertNotNull(afterDegradedAttempt)
            assertEquals(
                "Richer 5-match Room snapshot must remain intact after degraded 1-match run",
                5,
                afterDegradedAttempt!!.matchCount
            )
            assertEquals(t0, afterDegradedAttempt.fetchedAtEpochMs)
        } finally {
            db.close()
        }
    }

    @Test
    fun t032_atomicMatchesByDayUpdatePreservesConcurrentOtherDayRefreshWithoutLostUpdates() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = MainViewModel(app)

        val initialToday = listOf(
            sampleMatch("today_init", dayTab = MatchDayTab.TODAY, status = MatchStatus.LIVE, homeScore = 0, awayScore = 0, liveBadge = "12'")
        )
        val initialTomorrow = listOf(
            sampleMatch("tom_init", dayTab = MatchDayTab.TOMORROW, status = MatchStatus.UPCOMING)
        )
        viewModel.seedMatchesByDayForTesting(
            mapOf(
                MatchDayTab.TODAY to initialToday,
                MatchDayTab.TOMORROW to initialTomorrow
            )
        )

        val updatedToday = listOf(
            sampleMatch("today_polled", dayTab = MatchDayTab.TODAY, status = MatchStatus.LIVE, homeScore = 2, awayScore = 1, liveBadge = "68'")
        )
        val refreshedTomorrow = listOf(
            sampleMatch("tom_refreshed_1", dayTab = MatchDayTab.TOMORROW, status = MatchStatus.UPCOMING),
            sampleMatch("tom_refreshed_2", dayTab = MatchDayTab.TOMORROW, status = MatchStatus.UPCOMING)
        )
        val refreshedDayPlus2 = listOf(
            sampleMatch("d2_refreshed", dayTab = MatchDayTab.DAY_PLUS_2, status = MatchStatus.UPCOMING)
        )

        val startBarrier = CountDownLatch(1)
        val doneLatch = CountDownLatch(2)
        val executor = Executors.newFixedThreadPool(2)

        try {
            // Thread A: simulates live poller updating ONLY TODAY
            executor.submit {
                try {
                    startBarrier.await(3, TimeUnit.SECONDS)
                    repeat(25) {
                        viewModel.applyAtomicDayMatchesPatch(
                            mapOf(MatchDayTab.TODAY to updatedToday)
                        )
                    }
                } finally {
                    doneLatch.countDown()
                }
            }
            // Thread B: simulates concurrent schedule refresh updating TOMORROW & DAY_PLUS_2
            executor.submit {
                try {
                    startBarrier.await(3, TimeUnit.SECONDS)
                    repeat(25) {
                        viewModel.applyAtomicDayMatchesPatch(
                            mapOf(
                                MatchDayTab.TOMORROW to refreshedTomorrow,
                                MatchDayTab.DAY_PLUS_2 to refreshedDayPlus2
                            )
                        )
                    }
                } finally {
                    doneLatch.countDown()
                }
            }

            startBarrier.countDown()
            assertTrue("Concurrent atomic updates must complete", doneLatch.await(5, TimeUnit.SECONDS))
        } finally {
            executor.shutdownNow()
        }

        val finalMap = viewModel.matchesByDay.value
        assertEquals(listOf("today_polled"), finalMap[MatchDayTab.TODAY]?.map { it.matchId })
        assertEquals(
            listOf("tom_refreshed_1", "tom_refreshed_2"),
            finalMap[MatchDayTab.TOMORROW]?.map { it.matchId }
        )
        assertEquals(listOf("d2_refreshed"), finalMap[MatchDayTab.DAY_PLUS_2]?.map { it.matchId })

        // Verify _todayMatches and _tomorrowMatches stayed synchronized with the atomically updated map
        assertEquals(listOf("today_polled"), viewModel.todayMatches.value.map { it.matchId })
        assertEquals(
            listOf("tom_refreshed_1", "tom_refreshed_2"),
            viewModel.tomorrowMatches.value.map { it.matchId }
        )
    }
}
