package com.example.data.sync

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.example.data.local.StreamVaultDatabase
import com.example.data.local.SyncSectionStateDao
import com.example.data.model.SyncSectionStateEntity
import com.example.data.repository.IptvRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Single Room-draining WorkManager runner for serialized per-section catalog synchronization.
 *
 * Always pulls work strictly from Room via [CatalogTaskOrchestrator.claimNextTask], maintains
 * a 5-second lease heartbeat while running, never strands queued sections on single-section
 * failure, and never enters WorkManager exponential backoff while other tasks are ready.
 */
class CatalogSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo {
        ensureNotificationChannel(applicationContext)
        val notification = NotificationCompat.Builder(applicationContext, SYNC_NOTIFICATION_CHANNEL_ID)
            .setContentTitle("SetPlay")
            .setContentText("Syncing catalog in background…")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setSilent(true)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                SYNC_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(SYNC_NOTIFICATION_ID, notification)
        }
    }

    private fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (manager != null && manager.getNotificationChannel(SYNC_NOTIFICATION_CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    SYNC_NOTIFICATION_CHANNEL_ID,
                    SYNC_NOTIFICATION_CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    override suspend fun doWork(): Result {
        runCatching {
            setForeground(getForegroundInfo())
        }.onFailure { err ->
            Log.w(TAG, "Unable to promote CatalogSyncWorker to foreground service: ${err.message}")
        }

        val workerId = id.toString()
        val repository = IptvRepository.getInstance(applicationContext)
        val dao = StreamVaultDatabase.getInstance(applicationContext).syncSectionStateDao()

        coroutineScope {
            val liveLaneJob = launch {
                drainLane(
                    lane = CatalogTaskOrchestrator.LANE_LIVE,
                    workerId = "$workerId:${CatalogTaskOrchestrator.LANE_LIVE}",
                    repository = repository,
                    dao = dao
                )
            }
            val catalogLaneJob = launch {
                drainLane(
                    lane = CatalogTaskOrchestrator.LANE_CATALOG,
                    workerId = "$workerId:${CatalogTaskOrchestrator.LANE_CATALOG}",
                    repository = repository,
                    dao = dao
                )
            }
            liveLaneJob.join()
            catalogLaneJob.join()
        }

        // Race-free re-check: if a new task arrived as the drain loops exited, chain a follow-up drain worker
        // via APPEND_OR_REPLACE so it executes after this RUNNING worker completes instead of hitting alreadyRunning.
        if (CatalogTaskOrchestrator.hasPendingTasks(applicationContext)) {
            CatalogTaskOrchestrator.enqueueChainedDrainWorker(applicationContext)
        }

        return Result.success()
    }

    private suspend fun drainLane(
        lane: String,
        workerId: String,
        repository: IptvRepository,
        dao: SyncSectionStateDao
    ) {
        while (true) {
            val task = CatalogTaskOrchestrator.claimNextTaskForLane(
                context = applicationContext,
                workerId = workerId,
                lane = lane
            ) ?: break

            executeClaimedTask(
                task = task,
                workerId = workerId,
                repository = repository,
                dao = dao
            )
        }
    }

    private suspend fun executeClaimedTask(
        task: SyncSectionStateEntity,
        workerId: String,
        repository: IptvRepository,
        dao: SyncSectionStateDao
    ) {
        val playlistId = task.playlistId
        val normalizedSection = SyncTelemetry.normalizeSyncSectionType(task.sectionType)

        coroutineScope {
            val heartbeatJob = launch(Dispatchers.IO) {
                while (isActive) {
                    delay(CatalogTaskOrchestrator.HEARTBEAT_INTERVAL_MS)
                    runCatching {
                        dao.updateHeartbeat(
                            playlistId = playlistId,
                            sectionType = normalizedSection,
                            ownerWorkerId = workerId,
                            heartbeatMs = System.currentTimeMillis()
                        )
                    }
                }
            }

            try {
                val playlist = repository.getPlaylistById(playlistId)
                if (playlist == null) {
                    Log.w(TAG, "Playlist $playlistId not found for $normalizedSection sync")
                    CatalogTaskOrchestrator.markTaskTerminal(
                        context = applicationContext,
                        playlistId = playlistId,
                        sectionType = normalizedSection,
                        workerId = workerId,
                        terminalStatus = SyncStatus.FAILED,
                        errorMessage = "Playlist $playlistId not found"
                    )
                    return@coroutineScope
                }

                val categoryId = task.requestedCategoryId.trim().takeIf { it.isNotEmpty() }
                val syncResult = withContext(PlaybackResourceGovernor.syncDispatcher) {
                    repository.syncPlaylistSection(
                        playlist = playlist,
                        sectionType = normalizedSection,
                        categoryId = categoryId,
                        forceFullReconcile = task.forceFullReconcile
                    )
                }

                if (syncResult.isSuccess) {
                    CatalogTaskOrchestrator.releaseLeaseIfStillRunning(
                        context = applicationContext,
                        playlistId = playlistId,
                        sectionType = normalizedSection,
                        workerId = workerId
                    )
                } else {
                    val err = syncResult.exceptionOrNull()
                    val yielded = err as? CatalogSyncYieldedException
                    if (yielded != null) {
                        Log.i(
                            TAG,
                            "Section $normalizedSection cooperatively yielded at ${yielded.checkpointStage}; re-queueing behind higher-priority task"
                        )
                        CatalogTaskOrchestrator.yieldRunningCatalogTask(
                            context = applicationContext,
                            playlistId = playlistId,
                            sectionType = normalizedSection,
                            checkpointStage = yielded.checkpointStage,
                            workerId = workerId
                        )
                    } else {
                        val terminalStatus = if (isTransientNetworkFailure(err)) {
                            SyncStatus.INTERRUPTED
                        } else {
                            SyncStatus.FAILED
                        }
                        val msg = err?.message ?: "Sync failed for $normalizedSection"
                        Log.w(TAG, "Section $normalizedSection ended with $terminalStatus (continuing queue): $msg")
                        CatalogTaskOrchestrator.markTaskTerminal(
                            context = applicationContext,
                            playlistId = playlistId,
                            sectionType = normalizedSection,
                            workerId = workerId,
                            terminalStatus = terminalStatus,
                            errorMessage = msg
                        )
                    }
                }
            } catch (yielded: CatalogSyncYieldedException) {
                Log.i(
                    TAG,
                    "Section $normalizedSection cooperatively yielded at ${yielded.checkpointStage}; re-queueing behind higher-priority task"
                )
                CatalogTaskOrchestrator.yieldRunningCatalogTask(
                    context = applicationContext,
                    playlistId = playlistId,
                    sectionType = normalizedSection,
                    checkpointStage = yielded.checkpointStage,
                    workerId = workerId
                )
            } catch (ce: CancellationException) {
                withContext(NonCancellable) {
                    CatalogTaskOrchestrator.markTaskTerminal(
                        context = applicationContext,
                        playlistId = playlistId,
                        sectionType = normalizedSection,
                        workerId = workerId,
                        terminalStatus = SyncStatus.INTERRUPTED,
                        errorMessage = ""
                    )
                }
                throw ce
            } catch (ioe: IOException) {
                val msg = ioe.message ?: "Network error during $normalizedSection sync"
                Log.w(TAG, "Transient network error for $normalizedSection (marking INTERRUPTED and continuing queue): $msg")
                CatalogTaskOrchestrator.markTaskTerminal(
                    context = applicationContext,
                    playlistId = playlistId,
                    sectionType = normalizedSection,
                    workerId = workerId,
                    terminalStatus = SyncStatus.INTERRUPTED,
                    errorMessage = msg
                )
            } catch (e: Exception) {
                val msg = e.message ?: "Unexpected error during $normalizedSection sync"
                Log.e(TAG, "Unexpected error during $normalizedSection sync (marking FAILED and continuing queue): $msg")
                CatalogTaskOrchestrator.markTaskTerminal(
                    context = applicationContext,
                    playlistId = playlistId,
                    sectionType = normalizedSection,
                    workerId = workerId,
                    terminalStatus = SyncStatus.FAILED,
                    errorMessage = msg
                )
            } finally {
                heartbeatJob.cancel()
            }
        }
    }

    private fun isTransientNetworkFailure(error: Throwable?): Boolean {
        if (error == null) return false
        var cursor: Throwable? = error
        var depth = 0
        while (cursor != null && depth < 5) {
            if (cursor is IOException) return true
            val msg = cursor.message.orEmpty()
            if (msg.contains("timeout", ignoreCase = true) ||
                msg.contains("Unable to reach", ignoreCase = true) ||
                msg.contains("Failed to connect", ignoreCase = true) ||
                msg.contains("Socket", ignoreCase = true) ||
                msg.contains("HTTP 5", ignoreCase = true) ||
                msg.contains("HTTP 429", ignoreCase = true)
            ) {
                return true
            }
            cursor = cursor.cause
            depth++
        }
        return false
    }

    companion object {
        private const val TAG = "CatalogSyncWorker"

        internal const val SYNC_NOTIFICATION_CHANNEL_ID = "setplay_catalog_sync"
        internal const val SYNC_NOTIFICATION_CHANNEL_NAME = "Catalog Sync"
        internal const val SYNC_NOTIFICATION_ID = 4017

        const val KEY_PLAYLIST_ID = "playlist_id"
        const val KEY_SECTION_TYPE = "section_type"
        const val KEY_CATEGORY_ID = "category_id"
        const val KEY_FORCE_FULL = "force_full"
        const val KEY_PRIORITY = "priority"
        const val KEY_ERROR = "error"

        fun uniqueWorkName(playlistId: Long, sectionType: String): String {
            val normalized = SyncTelemetry.normalizeSyncSectionType(sectionType)
            return "setplay_sync_${playlistId}_$normalized"
        }

        /**
         * Delegates all section sync requests through [CatalogSyncScheduler] ->
         * [CatalogTaskOrchestrator]'s Room-backed serialized queue.
         */
        fun enqueueSectionSync(
            context: Context,
            playlistId: Long,
            sectionType: String,
            categoryId: String? = null,
            forceFull: Boolean = false,
            expedited: Boolean = false
        ): String {
            return CatalogSyncScheduler.enqueueSectionSync(
                context = context,
                playlistId = playlistId,
                sectionType = sectionType,
                categoryId = categoryId,
                forceFull = forceFull,
                priority = CatalogSyncScheduler.defaultPriorityFor(sectionType, categoryId),
                expedited = expedited
            )
        }
    }
}
