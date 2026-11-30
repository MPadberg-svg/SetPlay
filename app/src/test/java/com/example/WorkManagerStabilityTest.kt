package com.example

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.work.ExistingWorkPolicy
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.SyncSectionStateEntity
import com.example.data.sync.CatalogSyncWorker
import com.example.data.sync.CatalogTaskOrchestrator
import com.example.data.sync.CatalogTaskStateMachine
import com.example.data.sync.SyncStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WorkManagerStabilityTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        runCatching { WorkManagerTestInitHelper.initializeTestWorkManager(app) }
    }

    @Test
    fun t019_catalogSyncWorkerProvidesForegroundInfoOnApi28AndApi34() = runBlocking {
        val worker = TestListenableWorkerBuilder.from(app, CatalogSyncWorker::class.java).build()

        // 1. Verify API 34+ returns ForegroundInfo with FOREGROUND_SERVICE_TYPE_DATA_SYNC
        val infoApi34 = worker.getForegroundInfo()
        assertEquals(CatalogSyncWorker.SYNC_NOTIFICATION_ID, infoApi34.notificationId)
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC, infoApi34.foregroundServiceType)
        assertNotNull(infoApi34.notification)
        assertTrue(
            "Sync notification should be ongoing",
            (infoApi34.notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
        )
        assertEquals(CatalogSyncWorker.SYNC_NOTIFICATION_CHANNEL_ID, infoApi34.notification.channelId)

        val notificationManager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = notificationManager.getNotificationChannel(CatalogSyncWorker.SYNC_NOTIFICATION_CHANNEL_ID)
        assertNotNull("Expected silent catalog sync notification channel on API 26+", channel)
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel!!.importance)

        // 2. Verify API 28 (pre-Q) returns valid ForegroundInfo without Q+ foregroundServiceType
        val originalSdk = Build.VERSION.SDK_INT
        try {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 28)
            val infoApi28 = worker.getForegroundInfo()
            assertEquals(CatalogSyncWorker.SYNC_NOTIFICATION_ID, infoApi28.notificationId)
            assertEquals(0, infoApi28.foregroundServiceType)
            assertNotNull(infoApi28.notification)
            assertTrue(
                "API 28 sync notification should be ongoing",
                (infoApi28.notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
            )
            assertEquals(CatalogSyncWorker.SYNC_NOTIFICATION_CHANNEL_ID, infoApi28.notification.channelId)
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", originalSdk)
        }
    }

    @Test
    fun t019_workInfoTimeoutDefaultsToKeepInsteadOfCancelingRunningWorker() {
        // Timeout / failure probing runner state MUST always resolve to KEEP, even when forceWakeIfIdle = true
        assertEquals(
            ExistingWorkPolicy.KEEP,
            CatalogTaskOrchestrator.resolveEnqueuePolicyForRunnerProbe(
                runnerStateKnown = false,
                alreadyRunning = false,
                forceWakeIfIdle = true
            )
        )
        assertEquals(
            ExistingWorkPolicy.KEEP,
            CatalogTaskOrchestrator.resolveEnqueuePolicyForRunnerProbe(
                runnerStateKnown = false,
                alreadyRunning = false,
                forceWakeIfIdle = false
            )
        )
        // Confirmed running worker MUST resolve to KEEP
        assertEquals(
            ExistingWorkPolicy.KEEP,
            CatalogTaskOrchestrator.resolveEnqueuePolicyForRunnerProbe(
                runnerStateKnown = true,
                alreadyRunning = true,
                forceWakeIfIdle = true
            )
        )
        // Confirmed idle runner with non-force wake resolves to KEEP
        assertEquals(
            ExistingWorkPolicy.KEEP,
            CatalogTaskOrchestrator.resolveEnqueuePolicyForRunnerProbe(
                runnerStateKnown = true,
                alreadyRunning = false,
                forceWakeIfIdle = false
            )
        )
        // Confirmed idle runner with explicit forceWakeIfIdle resolves to REPLACE
        assertEquals(
            ExistingWorkPolicy.REPLACE,
            CatalogTaskOrchestrator.resolveEnqueuePolicyForRunnerProbe(
                runnerStateKnown = true,
                alreadyRunning = false,
                forceWakeIfIdle = true
            )
        )
    }

    @Test
    fun t019_interruptedTasksAutoRequeueUpToBoundedRetryLimit() = runBlocking {
        CatalogTaskOrchestrator.clearForTest(app)
        val playlistId = 9091L
        val dao = StreamVaultDatabase.getInstance(app).syncSectionStateDao()

        try {
            // Seed a LIVE section interrupted by system stop/network loss
            dao.upsert(
                SyncSectionStateEntity(
                    playlistId = playlistId,
                    sectionType = "LIVE",
                    status = SyncStatus.INTERRUPTED.name,
                    stage = "INTERRUPTED",
                    errorMessage = "System stopped worker"
                )
            )

            // Attempts 1, 2, 3 must re-queue INTERRUPTED -> PENDING and increment retryCount
            for (expectedRetry in 1..3) {
                val requeued = CatalogTaskOrchestrator.requeueInterruptedTasksIfEligible(
                    context = app,
                    playlistId = playlistId,
                    maxAutoRetries = 3
                )
                assertEquals("Attempt #$expectedRetry should requeue 1 interrupted section", 1, requeued)
                assertEquals(
                    expectedRetry,
                    CatalogTaskOrchestrator.getInterruptedRetryCount(app, playlistId, "LIVE")
                )

                val pendingRow = dao.getSectionOnce(playlistId, "LIVE")
                assertNotNull(pendingRow)
                assertEquals(SyncStatus.PENDING, CatalogTaskStateMachine.parseStatus(pendingRow!!.status))

                // Simulate worker claiming and getting interrupted again (PENDING -> RUNNING -> INTERRUPTED)
                val workerId = "test-worker-$expectedRetry"
                val claimed = CatalogTaskOrchestrator.claimNextTask(app, workerId)
                assertNotNull(claimed)
                assertEquals("LIVE", claimed!!.sectionType)
                CatalogTaskOrchestrator.markTaskTerminal(
                    context = app,
                    playlistId = playlistId,
                    sectionType = "LIVE",
                    workerId = workerId,
                    terminalStatus = SyncStatus.INTERRUPTED,
                    errorMessage = "Interrupted #$expectedRetry"
                )
            }

            // Attempt 4 (retryCount == 3 >= maxAutoRetries) MUST NOT auto-requeue
            val fourthAttempt = CatalogTaskOrchestrator.requeueInterruptedTasksIfEligible(
                playlistId = playlistId,
                maxAutoRetries = 3
            )
            assertEquals("Retry budget exhausted at 3; must stop auto-requeuing", 0, fourthAttempt)
            assertEquals(3, CatalogTaskOrchestrator.getInterruptedRetryCount(app, playlistId, "LIVE"))

            val finalRow = dao.getSectionOnce(playlistId, "LIVE")
            assertNotNull(finalRow)
            assertEquals(SyncStatus.INTERRUPTED, CatalogTaskStateMachine.parseStatus(finalRow!!.status))
        } finally {
            CatalogTaskOrchestrator.clearForTest(app)
            dao.cancelAllForPlaylist(playlistId)
        }
    }
}
