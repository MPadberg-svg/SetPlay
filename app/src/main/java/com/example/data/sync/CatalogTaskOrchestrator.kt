package com.example.data.sync

import android.content.Context
import android.os.Looper
import android.util.Log
import androidx.room.withTransaction
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.SyncSectionStateEntity
import com.example.data.repository.IptvRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Typed signal thrown by [IptvRepository.syncPlaylistSection] when a `CATALOG` lane task
 * observes `yieldRequested == true` at a batch or stage boundary and persists its latest
 * [checkpointStage] so [CatalogSyncWorker] can transition it `RUNNING -> INTERRUPTED -> PENDING`.
 */
class CatalogSyncYieldedException(
    val checkpointStage: String
) : Exception("Catalog sync cooperatively yielded at checkpoint $checkpointStage")

/**
 * Room-backed Single Source of Truth (SSOT) catalog task orchestrator.
 *
 * Eliminates RAM-only pending queues, split-brain inline sync loops, and Resume priority
 * inversions by persisting every task's lane, priority, FIFO sequence, checkpoint, lease owner,
 * and heartbeat atomically in Room (`sync_section_state`) behind [orchestrationMutex].
 */
object CatalogTaskOrchestrator {
    private const val TAG = "CatalogTaskOrchestrator"

    const val UNIQUE_RUNNER_NAME = "setplay_catalog_sync_queue"
    const val LANE_LIVE = "LIVE"
    const val LANE_CATALOG = "CATALOG"
    const val CHECKPOINT_NONE = "NONE"
    const val CHECKPOINT_DOWNLOADED = "DOWNLOADED"
    const val CHECKPOINT_GROUPED = "GROUPED"
    const val CHECKPOINT_PUBLISHED = "PUBLISHED"
    const val STALE_LEASE_TIMEOUT_MS = 45_000L
    const val HEARTBEAT_INTERVAL_MS = 5_000L
    const val DEFAULT_MAX_AUTO_RETRIES = 3
    const val STATUS_QUEUED_WAITING = "Queued (waiting for active sync…)"
    const val STATUS_STARTING = "Starting sync…"
    private const val PREFS_RETRY_COUNTS = "setplay_catalog_sync_retry_counts"
    private val MANAGED_SECTIONS = listOf("LIVE", "SERIES", "MOVIE")

    private val orchestrationMutex = Mutex()
    private val sequenceCounter = AtomicLong(0L)

    fun laneForSection(sectionType: String): String {
        val normalized = SyncTelemetry.normalizeSyncSectionType(sectionType)
        return if (normalized == "LIVE") LANE_LIVE else LANE_CATALOG
    }
    private val runnerWakeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    internal var lastAppContext: Context? = null

    private fun nextMonotonicSeq(): Long {
        while (true) {
            val prev = sequenceCounter.get()
            val candidate = maxOf(prev + 1L, System.currentTimeMillis())
            if (sequenceCounter.compareAndSet(prev, candidate)) {
                return candidate
            }
        }
    }

    /**
     * Atomically enqueues or upgrades a single `(playlistId, sectionType)` task in Room
     * and wakes the single WorkManager runner strictly AFTER the Room write commits.
     */
    suspend fun enqueueSection(
        context: Context,
        playlistId: Long,
        sectionType: String,
        priority: TaskPriority,
        categoryId: String? = null,
        forceFull: Boolean = false
    ): Boolean = withContext(Dispatchers.IO) {
        if (playlistId <= 0L) return@withContext false
        val appContext = context.applicationContext
        lastAppContext = appContext
        val normalizedSection = SyncTelemetry.normalizeSyncSectionType(sectionType)
        val cleanCategoryId = categoryId?.trim().orEmpty()

        var committedSummary: String? = null
        var committed = false

        orchestrationMutex.withLock {
            val now = System.currentTimeMillis()
            val dao = StreamVaultDatabase.getInstance(appContext).syncSectionStateDao()

            // 1. Recover any stale worker leases (> 45s without heartbeat)
            dao.recoverStaleRunningTasks(
                staleBeforeMs = now - STALE_LEASE_TIMEOUT_MS,
                nowMs = now
            )

            // 2. Inspect authoritative Room state
            val existing = dao.getSectionOnce(playlistId, normalizedSection)
            val currentStatus = CatalogTaskStateMachine.parseStatus(existing?.status)

            // 3. Idempotent no-op if already RUNNING (strictly forbids RUNNING -> PENDING)
            if (currentStatus == SyncStatus.RUNNING) {
                return@withContext false
            }

            val lane = laneForSection(normalizedSection)
            val runningTasks = dao.getRunningTasks()
            val anotherSectionRunning = runningTasks.any { running ->
                running.playlistId != playlistId || running.sectionType != normalizedSection
            }
            val summary = if (anotherSectionRunning) STATUS_QUEUED_WAITING else STATUS_STARTING

            // 4. If already PENDING, upgrade priority/category/forceFull in-place
            val effectivePriority: Int
            if (currentStatus == SyncStatus.PENDING && existing != null) {
                if (!CatalogTaskStateMachine.requireValidTransition(
                        currentStatus,
                        SyncStatus.PENDING,
                        "enqueueSection-upgrade($playlistId,$normalizedSection)"
                    )
                ) {
                    return@withContext false
                }
                val upgradedPriority = if (priority.rank < existing.queuePriority) {
                    priority.rank
                } else {
                    existing.queuePriority
                }
                val upgradedCategory = if (cleanCategoryId.isNotEmpty()) {
                    cleanCategoryId
                } else {
                    existing.requestedCategoryId
                }
                val upgradedForceFull = existing.forceFullReconcile || forceFull
                effectivePriority = upgradedPriority
                dao.upsert(
                    existing.copy(
                        lane = lane,
                        queuePriority = upgradedPriority,
                        requestedCategoryId = upgradedCategory,
                        forceFullReconcile = upgradedForceFull,
                        checkpointStage = if (upgradedForceFull) {
                            CHECKPOINT_NONE
                        } else {
                            existing.checkpointStage.ifBlank { CHECKPOINT_NONE }
                        },
                        yieldRequested = false,
                        pendingUpdateSummary = summary,
                        lastAttemptedSyncMs = now,
                        errorMessage = ""
                    )
                )
                committedSummary = summary
                committed = true
            } else {
                // 5. Validate FSM transition into PENDING and persist synchronously to Room
                if (!CatalogTaskStateMachine.requireValidTransition(
                        currentStatus,
                        SyncStatus.PENDING,
                        "enqueueSection($playlistId,$normalizedSection)"
                    )
                ) {
                    return@withContext false
                }
                effectivePriority = priority.rank
                val preservedCheckpoint = if (forceFull || currentStatus == SyncStatus.COMPLETED) {
                    CHECKPOINT_NONE
                } else {
                    existing?.checkpointStage.orEmpty().ifBlank { CHECKPOINT_NONE }
                }
                val pendingEntity = SyncSectionStateEntity(
                    playlistId = playlistId,
                    sectionType = normalizedSection,
                    status = SyncStatus.PENDING.name,
                    stage = "PENDING",
                    sessionId = existing?.sessionId.orEmpty(),
                    isIndeterminate = true,
                    progressPercent = 0,
                    totalDiscovered = existing?.totalDiscovered ?: 0,
                    itemsDownloaded = 0,
                    itemsProcessed = 0,
                    itemsUnchanged = 0,
                    itemsAdded = 0,
                    itemsUpdated = 0,
                    itemsRemoved = 0,
                    itemsSkipped = 0,
                    itemsGrouped = 0,
                    itemsPersisted = 0,
                    lastSuccessfulSyncMs = existing?.lastSuccessfulSyncMs ?: 0L,
                    lastAttemptedSyncMs = now,
                    pendingUpdateAvailable = false,
                    pendingUpdateSummary = summary,
                    etag = existing?.etag.orEmpty(),
                    lastModified = existing?.lastModified.orEmpty(),
                    lastContentLength = existing?.lastContentLength ?: -1L,
                    errorMessage = "",
                    queuePriority = priority.rank,
                    queueSequence = nextMonotonicSeq(),
                    requestedCategoryId = cleanCategoryId,
                    forceFullReconcile = forceFull,
                    ownerWorkerId = "",
                    heartbeatMs = 0L,
                    lane = lane,
                    checkpointStage = preservedCheckpoint,
                    yieldRequested = false,
                    consecutiveDropRuns = existing?.consecutiveDropRuns ?: 0
                )
                dao.upsert(pendingEntity)
                committedSummary = summary
                committed = true
            }

            // 6. Cooperative preemption: if a strictly higher-priority CATALOG task arrives
            // while a lower-priority CATALOG task is RUNNING, ask the running task to yield cleanly.
            if (committed && lane == LANE_CATALOG) {
                val runningCatalogTasks = dao.getRunningByLane(LANE_CATALOG)
                for (running in runningCatalogTasks) {
                    val isDifferentTask = running.playlistId != playlistId || running.sectionType != normalizedSection
                    if (isDifferentTask && effectivePriority < running.queuePriority) {
                        dao.setYieldRequested(running.playlistId, running.sectionType, true)
                    }
                }
            }
        }

        if (!committed) return@withContext false

        committedSummary?.let { text ->
            runCatching {
                IptvRepository.getInstance(appContext).notifySectionQueued(
                    sectionType = normalizedSection,
                    statusText = text
                )
            }
        }

        // 6. Wake the single WorkManager runner ONLY AFTER Room upsert has committed
        val forceWake = priority == TaskPriority.USER_RESUME ||
            priority == TaskPriority.CATEGORY_REFRESH ||
            priority == TaskPriority.USER_SECTION_SYNC
        ensureRunnerActive(appContext, forceWakeIfIdle = forceWake)
        true
    }

    /**
     * Explicit user Resume entry point. Always assigns [TaskPriority.USER_RESUME] (rank 0)
     * so a resumed section NEVER loses priority to waiting lower-priority sections.
     */
    suspend fun resumeSection(
        context: Context,
        playlistId: Long,
        sectionType: String
    ): Boolean {
        val appContext = context.applicationContext
        val normalizedSection = SyncTelemetry.normalizeSyncSectionType(sectionType)
        setInterruptedRetryCount(appContext, playlistId, normalizedSection, 0)
        return enqueueSection(
            context = appContext,
            playlistId = playlistId,
            sectionType = sectionType,
            priority = TaskPriority.USER_RESUME,
            categoryId = null,
            forceFull = false
        )
    }

    internal fun getInterruptedRetryCount(
        context: Context,
        playlistId: Long,
        sectionType: String
    ): Int {
        val normalizedSection = SyncTelemetry.normalizeSyncSectionType(sectionType)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_RETRY_COUNTS, Context.MODE_PRIVATE)
        return prefs.getInt(retryCountKey(playlistId, normalizedSection), 0).coerceAtLeast(0)
    }

    private fun setInterruptedRetryCount(
        context: Context,
        playlistId: Long,
        sectionType: String,
        count: Int
    ) {
        val normalizedSection = SyncTelemetry.normalizeSyncSectionType(sectionType)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_RETRY_COUNTS, Context.MODE_PRIVATE)
        val key = retryCountKey(playlistId, normalizedSection)
        if (count <= 0) {
            prefs.edit().remove(key).apply()
        } else {
            prefs.edit().putInt(key, count).apply()
        }
    }

    private fun retryCountKey(playlistId: Long, normalizedSection: String): String {
        return "retry_${playlistId}_$normalizedSection"
    }

    /**
     * Bounded auto-retry helper (DEF-11): transitions `INTERRUPTED` sections for [playlistId]
     * whose retry count is below [maxAutoRetries] back to `PENDING` (incrementing retry count
     * and obeying [CatalogTaskStateMachine]), then wakes the single WorkManager runner if any
     * tasks were re-queued.
     */
    suspend fun requeueInterruptedTasksIfEligible(
        playlistId: Long,
        maxAutoRetries: Int = DEFAULT_MAX_AUTO_RETRIES
    ): Int {
        val appContext = lastAppContext ?: return 0
        return requeueInterruptedTasksIfEligible(
            context = appContext,
            playlistId = playlistId,
            maxAutoRetries = maxAutoRetries
        )
    }

    suspend fun requeueInterruptedTasksIfEligible(
        context: Context,
        playlistId: Long,
        maxAutoRetries: Int = DEFAULT_MAX_AUTO_RETRIES
    ): Int = withContext(Dispatchers.IO) {
        if (playlistId <= 0L || maxAutoRetries <= 0) return@withContext 0
        val appContext = context.applicationContext
        lastAppContext = appContext

        var requeuedCount = 0
        orchestrationMutex.withLock {
            val now = System.currentTimeMillis()
            val dao = StreamVaultDatabase.getInstance(appContext).syncSectionStateDao()

            dao.recoverStaleRunningTasks(
                staleBeforeMs = now - STALE_LEASE_TIMEOUT_MS,
                nowMs = now
            )

            val hasAnyRunning = dao.getRunningTasks().isNotEmpty()
            for (section in MANAGED_SECTIONS) {
                val existing = dao.getSectionOnce(playlistId, section)
                if (existing != null) {
                    val currentStatus = CatalogTaskStateMachine.parseStatus(existing.status)
                    if (currentStatus == SyncStatus.INTERRUPTED) {
                        val currentRetries = getInterruptedRetryCount(appContext, playlistId, section)
                        if (currentRetries < maxAutoRetries &&
                            CatalogTaskStateMachine.requireValidTransition(
                                currentStatus,
                                SyncStatus.PENDING,
                                "requeueInterruptedTasksIfEligible($playlistId,$section)"
                            )
                        ) {
                            val summary = if (hasAnyRunning || requeuedCount > 0) {
                                STATUS_QUEUED_WAITING
                            } else {
                                STATUS_STARTING
                            }
                            setInterruptedRetryCount(appContext, playlistId, section, currentRetries + 1)
                            dao.upsert(
                                existing.copy(
                                    status = SyncStatus.PENDING.name,
                                    stage = "PENDING",
                                    isIndeterminate = true,
                                    progressPercent = 0,
                                    lastAttemptedSyncMs = now,
                                    pendingUpdateAvailable = false,
                                    pendingUpdateSummary = summary,
                                    errorMessage = "",
                                    queuePriority = TaskPriority.INITIAL_ACCOUNT_SYNC.rank,
                                    queueSequence = nextMonotonicSeq(),
                                    ownerWorkerId = "",
                                    heartbeatMs = 0L,
                                    lane = laneForSection(section),
                                    checkpointStage = existing.checkpointStage.ifBlank { CHECKPOINT_NONE },
                                    yieldRequested = false
                                )
                            )
                            requeuedCount += 1
                        }
                    }
                }
            }
        }

        if (requeuedCount > 0) {
            ensureRunnerActive(appContext, forceWakeIfIdle = false)
        }
        requeuedCount
    }

    /**
     * Atomically enqueues `LIVE` (seq+1), `SERIES` (seq+2), and `MOVIE` (seq+3) at
     * [TaskPriority.INITIAL_ACCOUNT_SYNC] in a single Room transaction, then wakes the runner.
     */
    suspend fun enqueueAccountSync(
        context: Context,
        playlistId: Long
    ) = withContext(Dispatchers.IO) {
        if (playlistId <= 0L) return@withContext
        val appContext = context.applicationContext
        lastAppContext = appContext

        val queuedNotifications = ArrayList<Pair<String, String>>(3)

        orchestrationMutex.withLock {
            val now = System.currentTimeMillis()
            val db = StreamVaultDatabase.getInstance(appContext)
            val dao = db.syncSectionStateDao()

            dao.recoverStaleRunningTasks(
                staleBeforeMs = now - STALE_LEASE_TIMEOUT_MS,
                nowMs = now
            )

            val runningTasks = dao.getRunningTasks()
            val hasAnyRunning = runningTasks.isNotEmpty()
            val sections = listOf("LIVE", "SERIES", "MOVIE")

            db.withTransaction {
                var queuedEarlierInBatch = false
                for (section in sections) {
                    val existing = dao.getSectionOnce(playlistId, section)
                    val currentStatus = CatalogTaskStateMachine.parseStatus(existing?.status)
                    if (currentStatus == SyncStatus.RUNNING) {
                        queuedEarlierInBatch = true
                    } else {
                        val summary = if (hasAnyRunning || queuedEarlierInBatch) {
                            STATUS_QUEUED_WAITING
                        } else {
                            STATUS_STARTING
                        }

                        val lane = laneForSection(section)
                        if (currentStatus == SyncStatus.PENDING && existing != null) {
                            val upgradedPriority = minOf(existing.queuePriority, TaskPriority.INITIAL_ACCOUNT_SYNC.rank)
                            dao.upsert(
                                existing.copy(
                                    lane = lane,
                                    queuePriority = upgradedPriority,
                                    checkpointStage = existing.checkpointStage.ifBlank { CHECKPOINT_NONE },
                                    yieldRequested = false,
                                    pendingUpdateSummary = summary,
                                    lastAttemptedSyncMs = now,
                                    errorMessage = ""
                                )
                            )
                            queuedNotifications.add(section to summary)
                            queuedEarlierInBatch = true
                        } else if (CatalogTaskStateMachine.requireValidTransition(
                                currentStatus,
                                SyncStatus.PENDING,
                                "enqueueAccountSync($playlistId,$section)"
                            )
                        ) {
                            val preservedCheckpoint = if (currentStatus == SyncStatus.COMPLETED) {
                                CHECKPOINT_NONE
                            } else {
                                existing?.checkpointStage.orEmpty().ifBlank { CHECKPOINT_NONE }
                            }
                            val pendingEntity = SyncSectionStateEntity(
                                playlistId = playlistId,
                                sectionType = section,
                                status = SyncStatus.PENDING.name,
                                stage = "PENDING",
                                sessionId = existing?.sessionId.orEmpty(),
                                isIndeterminate = true,
                                progressPercent = 0,
                                totalDiscovered = existing?.totalDiscovered ?: 0,
                                itemsDownloaded = 0,
                                itemsProcessed = 0,
                                itemsUnchanged = 0,
                                itemsAdded = 0,
                                itemsUpdated = 0,
                                itemsRemoved = 0,
                                itemsSkipped = 0,
                                itemsGrouped = 0,
                                itemsPersisted = 0,
                                lastSuccessfulSyncMs = existing?.lastSuccessfulSyncMs ?: 0L,
                                lastAttemptedSyncMs = now,
                                pendingUpdateAvailable = false,
                                pendingUpdateSummary = summary,
                                etag = existing?.etag.orEmpty(),
                                lastModified = existing?.lastModified.orEmpty(),
                                lastContentLength = existing?.lastContentLength ?: -1L,
                                errorMessage = "",
                                queuePriority = TaskPriority.INITIAL_ACCOUNT_SYNC.rank,
                                queueSequence = nextMonotonicSeq(),
                                requestedCategoryId = "",
                                forceFullReconcile = false,
                                ownerWorkerId = "",
                                heartbeatMs = 0L,
                                lane = lane,
                                checkpointStage = preservedCheckpoint,
                                yieldRequested = false,
                                consecutiveDropRuns = existing?.consecutiveDropRuns ?: 0
                            )
                            dao.upsert(pendingEntity)
                            queuedNotifications.add(section to summary)
                            queuedEarlierInBatch = true
                        }
                    }
                }
            }
        }

        val repo = runCatching { IptvRepository.getInstance(appContext) }.getOrNull()
        if (repo != null) {
            for ((section, summary) in queuedNotifications) {
                repo.notifySectionQueued(sectionType = section, statusText = summary)
            }
        }

        ensureRunnerActive(appContext, forceWakeIfIdle = true)
    }

    /**
     * Cancels all `PENDING` and `RUNNING` tasks for [playlistId] in Room, cancels the active
     * WorkManager runner if that playlist owned it, and wakes the runner again if other playlists
     * still have pending work.
     */
    suspend fun cancelPlaylistTasks(
        context: Context,
        playlistId: Long
    ) = withContext(Dispatchers.IO) {
        if (playlistId <= 0L) return@withContext
        val appContext = context.applicationContext
        lastAppContext = appContext

        var playlistOwnedRunningWorker = false
        var remainingPending = false

        orchestrationMutex.withLock {
            val dao = StreamVaultDatabase.getInstance(appContext).syncSectionStateDao()
            val runningTasks = dao.getRunningTasks()
            playlistOwnedRunningWorker = runningTasks.any { running -> running.playlistId == playlistId }
            dao.cancelAllForPlaylist(playlistId)
            remainingPending = dao.countPending() > 0
        }

        if (playlistOwnedRunningWorker) {
            runCatching {
                WorkManager.getInstance(appContext).cancelUniqueWork(UNIQUE_RUNNER_NAME)
            }.onFailure { err ->
                Log.w(TAG, "Unable to cancel WorkManager runner for playlist $playlistId: ${err.message}")
            }
        }
        if (remainingPending) {
            ensureRunnerActive(appContext, forceWakeIfIdle = true)
        }
    }

    /**
     * Atomically claims the highest-priority `PENDING` task from Room for [workerId].
     *
     * 1. Recovers stale leases older than 45 seconds.
     * 2. Verifies no other live worker holds a `RUNNING` row (strict single-lane exclusion).
     * 3. Picks `getNextPendingTask()` (`ORDER BY queuePriority ASC, queueSequence ASC LIMIT 1`).
     * 4. Validates `PENDING -> RUNNING` via [CatalogTaskStateMachine].
     * 5. Atomically persists `status = RUNNING`, `ownerWorkerId = workerId`, `heartbeatMs = now`.
     */
    suspend fun claimNextTask(
        context: Context,
        workerId: String
    ): SyncSectionStateEntity? = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        lastAppContext = appContext

        orchestrationMutex.withLock {
            val now = System.currentTimeMillis()
            val dao = StreamVaultDatabase.getInstance(appContext).syncSectionStateDao()

            dao.recoverStaleRunningTasks(
                staleBeforeMs = now - STALE_LEASE_TIMEOUT_MS,
                nowMs = now
            )

            val runningTasks = dao.getRunningTasks()
            if (runningTasks.isNotEmpty()) {
                return@withLock null
            }

            val next = dao.getNextPendingTask() ?: return@withLock null
            val currentStatus = CatalogTaskStateMachine.parseStatus(next.status)
            if (!CatalogTaskStateMachine.requireValidTransition(
                    currentStatus,
                    SyncStatus.RUNNING,
                    "claimNextTask(${next.playlistId},${next.sectionType})"
                )
            ) {
                return@withLock null
            }

            val claimed = next.copy(
                status = SyncStatus.RUNNING.name,
                stage = SyncStage.CONNECTING_AND_CHECKING.name,
                lane = laneForSection(next.sectionType),
                yieldRequested = false,
                ownerWorkerId = workerId,
                heartbeatMs = now,
                lastAttemptedSyncMs = now,
                errorMessage = ""
            )
            dao.upsert(claimed)
            claimed
        }
    }

    /**
     * Two-lane claim helper (ADR-011): atomically claims the highest-priority `PENDING` task
     * in [lane] (`LANE_LIVE` or `LANE_CATALOG`) while permitting at most ONE `RUNNING` row per
     * lane so Live TV sync never stalls behind Movies/Series and `MOVIE`/`SERIES` never overlap.
     */
    suspend fun claimNextTaskForLane(
        context: Context,
        workerId: String,
        lane: String
    ): SyncSectionStateEntity? = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        lastAppContext = appContext
        val normalizedLane = if (lane.trim().equals(LANE_LIVE, ignoreCase = true)) {
            LANE_LIVE
        } else {
            LANE_CATALOG
        }

        orchestrationMutex.withLock {
            val now = System.currentTimeMillis()
            val dao = StreamVaultDatabase.getInstance(appContext).syncSectionStateDao()

            dao.recoverStaleRunningTasksByLane(
                lane = normalizedLane,
                staleBeforeMs = now - STALE_LEASE_TIMEOUT_MS,
                nowMs = now
            )

            val runningInLane = dao.getRunningByLane(normalizedLane)
            if (runningInLane.isNotEmpty()) {
                return@withLock null
            }

            val next = dao.getNextPendingByLane(normalizedLane) ?: return@withLock null
            val currentStatus = CatalogTaskStateMachine.parseStatus(next.status)
            if (!CatalogTaskStateMachine.requireValidTransition(
                    currentStatus,
                    SyncStatus.RUNNING,
                    "claimNextTaskForLane($normalizedLane,${next.playlistId},${next.sectionType})"
                )
            ) {
                return@withLock null
            }

            val claimed = next.copy(
                status = SyncStatus.RUNNING.name,
                stage = SyncStage.CONNECTING_AND_CHECKING.name,
                lane = laneForSection(next.sectionType),
                yieldRequested = false,
                ownerWorkerId = workerId,
                heartbeatMs = now,
                lastAttemptedSyncMs = now,
                errorMessage = ""
            )
            dao.upsert(claimed)
            claimed
        }
    }

    /**
     * Cooperatively yields a currently `RUNNING` `CATALOG` lane task so a higher-priority
     * `CATALOG` task can execute immediately.
     *
     * Preserves the strict [CatalogTaskStateMachine] invariant by persisting
     * `RUNNING -> INTERRUPTED` first and then `INTERRUPTED -> PENDING` (NEVER `RUNNING -> PENDING`),
     * preserving [checkpointStage] and original resume priority while releasing the worker lease.
     */
    suspend fun yieldRunningCatalogTask(
        context: Context,
        playlistId: Long,
        sectionType: String,
        checkpointStage: String,
        workerId: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        lastAppContext = appContext
        val normalizedSection = SyncTelemetry.normalizeSyncSectionType(sectionType)
        val normalizedCheckpoint = checkpointStage.trim().uppercase(Locale.US)
            .takeIf { it.isNotEmpty() } ?: CHECKPOINT_NONE

        orchestrationMutex.withLock {
            val dao = StreamVaultDatabase.getInstance(appContext).syncSectionStateDao()
            val existing = dao.getSectionOnce(playlistId, normalizedSection) ?: return@withLock false
            val currentStatus = CatalogTaskStateMachine.parseStatus(existing.status)
            if (currentStatus != SyncStatus.RUNNING) {
                return@withLock false
            }
            if (!workerId.isNullOrBlank() &&
                existing.ownerWorkerId.isNotBlank() &&
                existing.ownerWorkerId != workerId
            ) {
                return@withLock false
            }

            // Step 1: Strictly validate RUNNING -> INTERRUPTED
            if (!CatalogTaskStateMachine.requireValidTransition(
                    currentStatus,
                    SyncStatus.INTERRUPTED,
                    "yieldRunningCatalogTask-step1($playlistId,$normalizedSection)"
                )
            ) {
                return@withLock false
            }
            val now = System.currentTimeMillis()
            val interruptedRow = existing.copy(
                status = SyncStatus.INTERRUPTED.name,
                isIndeterminate = false,
                lastAttemptedSyncMs = now,
                lane = laneForSection(normalizedSection),
                checkpointStage = normalizedCheckpoint,
                yieldRequested = false,
                ownerWorkerId = "",
                heartbeatMs = 0L
            )
            dao.upsert(interruptedRow)

            // Step 2: Strictly validate INTERRUPTED -> PENDING (preserving priority & checkpoint)
            if (!CatalogTaskStateMachine.requireValidTransition(
                    SyncStatus.INTERRUPTED,
                    SyncStatus.PENDING,
                    "yieldRunningCatalogTask-step2($playlistId,$normalizedSection)"
                )
            ) {
                return@withLock false
            }
            val resumePriority = existing.queuePriority.takeIf { it in 0..98 }
                ?: TaskPriority.INITIAL_ACCOUNT_SYNC.rank
            val pendingRow = interruptedRow.copy(
                status = SyncStatus.PENDING.name,
                stage = "PENDING",
                isIndeterminate = true,
                pendingUpdateSummary = STATUS_QUEUED_WAITING,
                queuePriority = resumePriority,
                queueSequence = nextMonotonicSeq(),
                checkpointStage = normalizedCheckpoint,
                yieldRequested = false,
                ownerWorkerId = "",
                heartbeatMs = 0L
            )
            dao.upsert(pendingRow)
            true
        }
    }

    /**
     * Inspects WorkManager's unique runner ([UNIQUE_RUNNER_NAME]):
     * - If called on the Main thread, dispatches onto [runnerWakeScope] (`Dispatchers.IO`) so
     *   UI ViewModels never block the main looper waiting on WorkManager's ListenableFuture.
     * - If already on a background thread (Worker or unit test), executes synchronously inline.
     */
    fun ensureRunnerActive(
        context: Context,
        forceWakeIfIdle: Boolean
    ) {
        val appContext = context.applicationContext
        lastAppContext = appContext

        if (Looper.myLooper() == Looper.getMainLooper()) {
            runnerWakeScope.launch {
                ensureRunnerActiveInternal(appContext, forceWakeIfIdle)
            }
        } else {
            ensureRunnerActiveInternal(appContext, forceWakeIfIdle)
        }
    }

    /**
     * Pure enqueue policy resolver (REL-04): returns [ExistingWorkPolicy.KEEP] whenever the
     * unique runner probe timed out/failed (`!runnerStateKnown`) OR a runner is `RUNNING`,
     * and returns [ExistingWorkPolicy.REPLACE] ONLY when the probe confirmed no active runner
     * AND [forceWakeIfIdle] is requested.
     */
    internal fun resolveEnqueuePolicyForRunnerProbe(
        runnerStateKnown: Boolean,
        alreadyRunning: Boolean,
        forceWakeIfIdle: Boolean
    ): ExistingWorkPolicy {
        if (!runnerStateKnown || alreadyRunning) {
            return ExistingWorkPolicy.KEEP
        }
        return if (forceWakeIfIdle) {
            ExistingWorkPolicy.REPLACE
        } else {
            ExistingWorkPolicy.KEEP
        }
    }

    private fun ensureRunnerActiveInternal(
        appContext: Context,
        forceWakeIfIdle: Boolean
    ) {
        runCatching {
            val wm = WorkManager.getInstance(appContext)
            val probeResult = runCatching {
                wm.getWorkInfosForUniqueWork(UNIQUE_RUNNER_NAME).get(2L, TimeUnit.SECONDS)
            }
            val runnerStateKnown = probeResult.isSuccess
            val infos = probeResult.getOrNull().orEmpty()

            val alreadyRunning = runnerStateKnown && infos.any { info -> info.state == WorkInfo.State.RUNNING }
            if (alreadyRunning) {
                return
            }

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val requestBuilder = OneTimeWorkRequestBuilder<CatalogSyncWorker>()
                .setInputData(Data.EMPTY)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.SECONDS)
                .addTag(UNIQUE_RUNNER_NAME)

            if (forceWakeIfIdle) {
                requestBuilder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            }

            val policy = resolveEnqueuePolicyForRunnerProbe(
                runnerStateKnown = runnerStateKnown,
                alreadyRunning = alreadyRunning,
                forceWakeIfIdle = forceWakeIfIdle
            )

            wm.enqueueUniqueWork(UNIQUE_RUNNER_NAME, policy, requestBuilder.build())
        }.onFailure { err ->
            Log.w(TAG, "Unable to ensure CatalogSyncWorker active: ${err.message}")
        }
    }

    /**
     * Chains a follow-up [CatalogSyncWorker] using [ExistingWorkPolicy.APPEND_OR_REPLACE] so a
     * currently `RUNNING` worker can safely schedule a post-loop drain without hitting an
     * `alreadyRunning` no-op.
     */
    internal fun enqueueChainedDrainWorker(context: Context) {
        val appContext = context.applicationContext
        lastAppContext = appContext

        runCatching {
            val wm = WorkManager.getInstance(appContext)
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<CatalogSyncWorker>()
                .setInputData(Data.EMPTY)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.SECONDS)
                .addTag(UNIQUE_RUNNER_NAME)
                .build()

            wm.enqueueUniqueWork(
                UNIQUE_RUNNER_NAME,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request
            )
        }.onFailure { err ->
            Log.w(TAG, "Unable to enqueue chained CatalogSyncWorker drain: ${err.message}")
        }
    }

    /**
     * Marks a claimed task as terminal (`COMPLETED`, `FAILED`, or `INTERRUPTED`) and releases
     * its lease atomically if it is still `RUNNING` under [workerId] (or unowned).
     */
    suspend fun markTaskTerminal(
        context: Context,
        playlistId: Long,
        sectionType: String,
        workerId: String?,
        terminalStatus: SyncStatus,
        errorMessage: String = ""
    ) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        lastAppContext = appContext
        val normalizedSection = SyncTelemetry.normalizeSyncSectionType(sectionType)

        orchestrationMutex.withLock {
            val dao = StreamVaultDatabase.getInstance(appContext).syncSectionStateDao()
            val existing = dao.getSectionOnce(playlistId, normalizedSection) ?: return@withLock
            val currentStatus = CatalogTaskStateMachine.parseStatus(existing.status)

            // If another process/cancel already moved this row out of RUNNING (e.g., to IDLE or PENDING
            // or already terminal with released lease), do not corrupt it.
            if (currentStatus != SyncStatus.RUNNING) {
                return@withLock
            }
            if (!workerId.isNullOrBlank() &&
                existing.ownerWorkerId.isNotBlank() &&
                existing.ownerWorkerId != workerId
            ) {
                return@withLock
            }
            if (!CatalogTaskStateMachine.requireValidTransition(
                    currentStatus,
                    terminalStatus,
                    "markTaskTerminal($playlistId,$normalizedSection)"
                )
            ) {
                return@withLock
            }

            val now = System.currentTimeMillis()
            if (terminalStatus == SyncStatus.COMPLETED) {
                setInterruptedRetryCount(appContext, playlistId, normalizedSection, 0)
            }
            dao.upsert(
                existing.copy(
                    status = terminalStatus.name,
                    isIndeterminate = false,
                    progressPercent = if (terminalStatus == SyncStatus.COMPLETED) 100 else existing.progressPercent.coerceIn(0, 99),
                    lastSuccessfulSyncMs = if (terminalStatus == SyncStatus.COMPLETED) {
                        existing.lastSuccessfulSyncMs.takeIf { it > 0L } ?: now
                    } else {
                        existing.lastSuccessfulSyncMs
                    },
                    lastAttemptedSyncMs = now,
                    errorMessage = if (errorMessage.isNotBlank()) errorMessage else existing.errorMessage,
                    queuePriority = 99,
                    requestedCategoryId = "",
                    forceFullReconcile = false,
                    ownerWorkerId = "",
                    heartbeatMs = 0L,
                    lane = laneForSection(normalizedSection),
                    checkpointStage = if (terminalStatus == SyncStatus.COMPLETED) {
                        CHECKPOINT_NONE
                    } else {
                        existing.checkpointStage.ifBlank { CHECKPOINT_NONE }
                    },
                    yieldRequested = false
                )
            )
        }
    }

    suspend fun releaseLeaseIfStillRunning(
        context: Context,
        playlistId: Long,
        sectionType: String,
        workerId: String
    ) {
        markTaskTerminal(
            context = context,
            playlistId = playlistId,
            sectionType = sectionType,
            workerId = workerId,
            terminalStatus = SyncStatus.COMPLETED,
            errorMessage = ""
        )
    }

    suspend fun hasActiveOrPendingTasks(context: Context): Boolean = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        lastAppContext = appContext
        orchestrationMutex.withLock {
            val now = System.currentTimeMillis()
            val dao = StreamVaultDatabase.getInstance(appContext).syncSectionStateDao()
            dao.recoverStaleRunningTasks(
                staleBeforeMs = now - STALE_LEASE_TIMEOUT_MS,
                nowMs = now
            )
            dao.countActiveOrPending() > 0
        }
    }

    suspend fun hasPendingTasks(context: Context): Boolean = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        lastAppContext = appContext
        orchestrationMutex.withLock {
            val dao = StreamVaultDatabase.getInstance(appContext).syncSectionStateDao()
            dao.countPending() > 0
        }
    }

    suspend fun isSectionQueuedOrRunning(
        context: Context,
        playlistId: Long,
        sectionType: String
    ): Boolean = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        lastAppContext = appContext
        val normalizedSection = SyncTelemetry.normalizeSyncSectionType(sectionType)
        orchestrationMutex.withLock {
            val dao = StreamVaultDatabase.getInstance(appContext).syncSectionStateDao()
            val row = dao.getSectionOnce(playlistId, normalizedSection) ?: return@withLock false
            val status = CatalogTaskStateMachine.parseStatus(row.status)
            status == SyncStatus.PENDING || status == SyncStatus.RUNNING
        }
    }

    internal suspend fun clearForTest(context: Context? = lastAppContext) {
        val appContext = context?.applicationContext ?: return
        orchestrationMutex.withLock {
            runCatching {
                StreamVaultDatabase.getInstance(appContext)
                    .syncSectionStateDao()
                    .clearPendingAndRunningForTest()
            }
            runCatching {
                appContext.getSharedPreferences(PREFS_RETRY_COUNTS, Context.MODE_PRIVATE)
                    .edit()
                    .clear()
                    .commit()
            }
        }
    }
}
