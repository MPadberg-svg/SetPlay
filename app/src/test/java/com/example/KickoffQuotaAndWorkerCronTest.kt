package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.repository.IptvRepository
import com.example.data.repository.KickoffProviderId
import com.example.data.repository.KickoffSourceMonitor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class KickoffQuotaAndWorkerCronTest {

    @Before
    fun clearQuotaPrefs() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences(KickoffSourceMonitor.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    private fun utcMillis(
        year: Int,
        monthZeroBased: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int
    ): Long {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.clear()
        cal.set(year, monthZeroBased, day, hour, minute, second)
        return cal.timeInMillis
    }

    private fun resolveRepoFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("..", relativePath),
            File("../..", relativePath)
        )
        return candidates.firstOrNull { it.exists() && it.isFile }
            ?: error("Could not locate repo file '$relativePath' from cwd=${File(".").absolutePath}")
    }

    @Test
    fun t034_quotaLedgerPersistsAcrossMonitorRestartsAndResetsAtUtcMidnight() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val day1Late = utcMillis(2026, Calendar.NOVEMBER, 28, 23, 55, 0)
        val day1LastSecond = utcMillis(2026, Calendar.NOVEMBER, 28, 23, 59, 59)
        val day2Midnight = utcMillis(2026, Calendar.NOVEMBER, 29, 0, 0, 0)

        val monitorBeforeRestart = KickoffSourceMonitor(
            context = app,
            httpClient = IptvRepository.sharedOkHttpClient
        )
        assertEquals("2026-11-28", monitorBeforeRestart.currentUtcDateKey(day1Late))
        assertEquals("2026-11-29", monitorBeforeRestart.currentUtcDateKey(day2Midnight))
        assertEquals(0, monitorBeforeRestart.getProviderDailyRequestCount(KickoffProviderId.API_FOOTBALL, day1Late))

        // Record 3 requests for API_FOOTBALL and 1 for FOOTBALL_DATA_ORG before simulated process restart
        assertEquals(1, monitorBeforeRestart.recordProviderRequestCount(KickoffProviderId.API_FOOTBALL, day1Late))
        assertEquals(2, monitorBeforeRestart.recordProviderRequestCount(KickoffProviderId.API_FOOTBALL, day1Late + 10_000L))
        assertEquals(3, monitorBeforeRestart.recordProviderRequestCount(KickoffProviderId.API_FOOTBALL, day1Late + 20_000L))
        assertEquals(1, monitorBeforeRestart.recordProviderRequestCount(KickoffProviderId.FOOTBALL_DATA_ORG, day1Late))

        // Instantiate a fresh KickoffSourceMonitor to simulate an Android process restart
        val monitorAfterRestart = KickoffSourceMonitor(
            context = app,
            httpClient = IptvRepository.sharedOkHttpClient
        )
        assertEquals(
            "API_FOOTBALL count must persist across monitor restarts on the same UTC day",
            3,
            monitorAfterRestart.getProviderDailyRequestCount(KickoffProviderId.API_FOOTBALL, day1LastSecond)
        )
        assertEquals(
            "FOOTBALL_DATA_ORG count must persist independently per provider",
            1,
            monitorAfterRestart.getProviderDailyRequestCount(KickoffProviderId.FOOTBALL_DATA_ORG, day1LastSecond)
        )

        // Immediately after 00:00 UTC rollover, count must report 0 and next recorded request resets to 1
        assertEquals(
            "Daily request count must reset to 0 after 00:00 UTC rollover",
            0,
            monitorAfterRestart.getProviderDailyRequestCount(KickoffProviderId.API_FOOTBALL, day2Midnight)
        )
        assertEquals(
            "First request on the new UTC day must reset persisted counter to 1",
            1,
            monitorAfterRestart.recordProviderRequestCount(KickoffProviderId.API_FOOTBALL, day2Midnight + 1_000L)
        )
        assertEquals(
            1,
            monitorAfterRestart.getProviderDailyRequestCount(KickoffProviderId.API_FOOTBALL, day2Midnight + 60_000L)
        )
    }

    @Test
    fun t034_dailyBudgetGateBlocksRequestsOnceCapIsReachedAndResetsNextUtcDay() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val day1Noon = utcMillis(2026, Calendar.DECEMBER, 1, 12, 0, 0)
        val day1Evening = utcMillis(2026, Calendar.DECEMBER, 1, 21, 30, 0)
        val day2Early = utcMillis(2026, Calendar.DECEMBER, 2, 0, 0, 1)
        val cap = 3

        val monitor = KickoffSourceMonitor(
            context = app,
            httpClient = IptvRepository.sharedOkHttpClient
        )

        assertFalse(
            "Zero or negative daily limits must never allow requests",
            monitor.isWithinDailyQuotaBudget(KickoffProviderId.API_FOOTBALL, 0, day1Noon)
        )
        assertTrue(monitor.isWithinDailyQuotaBudget(KickoffProviderId.API_FOOTBALL, cap, day1Noon))

        monitor.recordProviderRequestCount(KickoffProviderId.API_FOOTBALL, day1Noon)
        assertTrue(monitor.isWithinDailyQuotaBudget(KickoffProviderId.API_FOOTBALL, cap, day1Noon))

        monitor.recordProviderRequestCount(KickoffProviderId.API_FOOTBALL, day1Noon + 1_000L)
        assertTrue(monitor.isWithinDailyQuotaBudget(KickoffProviderId.API_FOOTBALL, cap, day1Noon + 1_000L))

        // 3rd request hits daily cap (3 / 3)
        monitor.recordProviderRequestCount(KickoffProviderId.API_FOOTBALL, day1Noon + 2_000L)
        assertFalse(
            "Budget gate must block once daily cap is reached",
            monitor.isWithinDailyQuotaBudget(KickoffProviderId.API_FOOTBALL, cap, day1Evening)
        )

        // Fresh monitor instance on the same UTC day must remain blocked
        val restartedMonitor = KickoffSourceMonitor(
            context = app,
            httpClient = IptvRepository.sharedOkHttpClient
        )
        assertFalse(
            "Budget block must survive process restart on the same UTC day",
            restartedMonitor.isWithinDailyQuotaBudget(KickoffProviderId.API_FOOTBALL, cap, day1Evening)
        )

        // Other providers remain unaffected
        assertTrue(
            restartedMonitor.isWithinDailyQuotaBudget(KickoffProviderId.ESPN_SOCCER, cap, day1Evening)
        )

        // After 00:00 UTC rollover, budget gate re-opens automatically
        assertTrue(
            "Budget gate must re-open automatically on the next UTC day",
            restartedMonitor.isWithinDailyQuotaBudget(KickoffProviderId.API_FOOTBALL, cap, day2Early)
        )
    }

    @Test
    fun t034_workerDefinesFreeTierCronTriggerKvStorageAndGlobalQuotaCap() {
        val wranglerToml = resolveRepoFile("cloudflare-worker/wrangler.toml").readText(Charsets.UTF_8)
        val workerSrc = resolveRepoFile("cloudflare-worker/src/index.ts").readText(Charsets.UTF_8)
        val workerReadme = resolveRepoFile("cloudflare-worker/README.md").readText(Charsets.UTF_8)

        // 1. wrangler.toml declares */2 free-tier cron and documents optional KICKOFF_KV binding
        assertTrue(
            "wrangler.toml must declare [triggers] block",
            wranglerToml.contains("[triggers]")
        )
        assertTrue(
            "wrangler.toml must declare every-2-minutes free-tier cron schedule",
            wranglerToml.contains("crons = [\"*/2 * * * *\"]")
        )
        assertTrue(
            "wrangler.toml must document optional [[kv_namespaces]] KICKOFF_KV binding",
            wranglerToml.contains("[[kv_namespaces]]") && wranglerToml.contains("binding = \"KICKOFF_KV\"")
        )

        // 2. Worker index.ts declares KICKOFF_KV, scheduled() handler, KV live:v1/health:v1, and 85/day quota cap
        assertTrue(
            "Worker Env must declare optional KICKOFF_KV?: KVNamespace",
            workerSrc.contains("KICKOFF_KV?: KVNamespace")
        )
        assertTrue(
            "Worker must export scheduled(event, env, ctx) cron handler",
            workerSrc.contains("async scheduled(") && workerSrc.contains("runScheduledAggregation")
        )
        assertTrue(
            "Worker must store and serve live:v1 and health:v1 keys in KICKOFF_KV",
            workerSrc.contains("\"live:v1\"") &&
                workerSrc.contains("\"health:v1\"") &&
                workerSrc.contains("env.KICKOFF_KV.put(KV_LIVE_KEY") &&
                workerSrc.contains("env.KICKOFF_KV.put(KV_HEALTH_KEY")
        )
        assertTrue(
            "Worker must enforce a UTC-day KV quota cap of 85/day on API-Football",
            workerSrc.contains("quota:api_football:") &&
                workerSrc.contains("API_FOOTBALL_DAILY_QUOTA_CAP = 85")
        )
        assertTrue(
            "Worker GET /v1/live must serve fresh KV snapshots (< 10 min) with ETag/304 support",
            workerSrc.contains("KV_LIVE_FRESHNESS_MS = 10 * 60 * 1000") &&
                workerSrc.contains("KV-HIT-304") &&
                workerSrc.contains("KV-HIT")
        )

        // 3. README documents the 4-step $0 free-tier deployment flow
        assertTrue(
            "README must include wrangler kv namespace create KICKOFF_KV",
            workerReadme.contains("wrangler kv namespace create KICKOFF_KV")
        )
        assertTrue(
            "README must include wrangler secret put, wrangler deploy, and SETPLAY_KICKOFF_EDGE_URL",
            workerReadme.contains("wrangler secret put") &&
                workerReadme.contains("wrangler deploy") &&
                workerReadme.contains("SETPLAY_KICKOFF_EDGE_URL")
        )
    }
}
