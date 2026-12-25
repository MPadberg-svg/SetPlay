package com.example.data.repository

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.room.withTransaction
import com.example.data.local.CategoryDao
import com.example.data.local.EpgDao
import com.example.data.local.ParentalSettingsDao
import com.example.data.local.PlaylistDao
import com.example.data.local.StreamDao
import com.example.data.local.StreamIndexProjection
import com.example.data.local.StreamVaultDatabase
import com.example.data.local.SyncSectionStateDao
import com.example.data.local.VodCatalogGroupDao
import com.example.data.model.CategoryEntity
import com.example.data.model.CategoryWithCount
import com.example.data.model.EpgProgramEntity
import com.example.data.model.GroupedVodStream
import com.example.data.model.ParentalSettingsEntity
import com.example.data.model.PlaybackProgressEntity
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.model.SyncSectionStateEntity
import com.example.data.model.TitleUserStateEntity
import com.example.data.model.VodCatalogGroupEntity
import com.example.data.model.VodCollectionEntity
import com.example.data.model.VodGroupingNormalizer
import com.example.data.remote.GlobalCollectionsIndexManager
import com.example.data.remote.GlobalPopularityIndexManager
import com.example.data.remote.SeriesDetails
import com.example.data.remote.SeriesEpisode
import com.example.data.remote.SeriesSeason
import com.example.data.remote.XtreamAuthResponse
import com.example.data.remote.XtreamClient
import com.example.data.source.IptvSourcePolicy
import com.example.data.source.IptvSourceType
import com.example.data.source.M3uSourceAdapter
import com.example.data.source.SourceValidationResult
import com.example.data.sync.CatalogDiffEngine
import com.example.data.sync.CatalogSyncScheduler
import com.example.data.sync.CatalogSyncYieldedException
import com.example.data.sync.CatalogTaskOrchestrator
import com.example.data.sync.CatalogTaskStateMachine
import com.example.data.sync.CatalogUpdateCheckWorker
import com.example.data.sync.PlaybackResourceGovernor
import com.example.data.sync.SyncPriority
import com.example.data.sync.SyncStage
import com.example.data.sync.SyncStatus
import com.example.data.sync.SyncTelemetry
import com.example.data.sync.TaskPriority
import com.example.data.sync.TitleIdentityEngine
import com.example.data.sync.toSyncTelemetry
import com.example.util.SecurityManager
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class SyncProgress(
    val isSyncing: Boolean = false,
    val phase: String = "",
    val itemsProcessed: Int = 0,
    val error: String? = null
)

enum class VodPipelinePhase {
    IDLE,
    DOWNLOADING,
    ORGANIZING,
    READY,
    ERROR
}

data class VodPipelineState(
    val phase: VodPipelinePhase = VodPipelinePhase.IDLE,
    val progressPercent: Int = 0,
    val processedCount: Int = 0,
    val totalCount: Int = 0,
    val statusText: String = "",
    val error: String? = null
)

data class EpisodeResumeInfo(
    val positionMs: Long,
    val durationMs: Long = 0L,
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class DeletionGuardDecision(
    val allowDeletion: Boolean,
    val nextConsecutiveDropRuns: Int,
    val warningMessage: String
)

class IptvRepository(
    private val playlistDao: PlaylistDao,
    private val categoryDao: CategoryDao,
    private val streamDao: StreamDao,
    private val epgDao: EpgDao,
    private val parentalDao: ParentalSettingsDao,
    private val xtreamClient: XtreamClient = XtreamClient(syncOkHttpClient),
    private val vodGroupDao: VodCatalogGroupDao? = null,
    private val database: StreamVaultDatabase? = null,
    private val appContext: Context? = null,
    private val syncSectionStateDao: SyncSectionStateDao? = database?.syncSectionStateDao()
) {
    private val _syncProgress = MutableStateFlow(SyncProgress())
    val syncProgress = _syncProgress.asStateFlow()

    private val _moviesPipelineState = MutableStateFlow(VodPipelineState())
    val moviesPipelineState: StateFlow<VodPipelineState> = _moviesPipelineState.asStateFlow()

    private val _seriesPipelineState = MutableStateFlow(VodPipelineState())
    val seriesPipelineState: StateFlow<VodPipelineState> = _seriesPipelineState.asStateFlow()

    val preferredVodLanguage: StateFlow<String> = _preferredVodLanguageFlow.asStateFlow()

    internal val adultPurgeInvocationCount = AtomicInteger(0)

    private val isSyncInProgress = AtomicBoolean(false)
    private val liveSyncLock = AtomicBoolean(false)
    private val moviesSyncLock = AtomicBoolean(false)
    private val seriesSyncLock = AtomicBoolean(false)
    private val liveLock = Mutex()
    private val catalogLock = Mutex()
    private val m3uSyncMutex = Mutex()
    private val indexingScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val activeIndexJobs = ConcurrentHashMap<String, AtomicBoolean>()
    private val m3uSourceAdapter: M3uSourceAdapter = M3uSourceAdapter(syncOkHttpClient)

    // PH-42: Decoupled Sync v3 delta producer hook (wired by MainViewModel)
    @Volatile
    var onLocalSyncDeltaEvent: (suspend (domain: String, recordKey: String, payloadJson: String, isDeleted: Boolean) -> Unit)? = null
    private val lastWatchDeltaEmitMsByKey = ConcurrentHashMap<String, Long>()

    init {
        appContext?.let {
            SecurityManager.initPersistence(it.applicationContext)
            initPreferredVodLanguage(it.applicationContext)
        }
        val stateDao = syncSectionStateDao
        if (stateDao != null) {
            indexingScope.launch(Dispatchers.IO) {
                runCatching {
                    val now = System.currentTimeMillis()
                    stateDao.recoverOrphanedRunningOnStartup(
                        staleBeforeMs = now - CatalogTaskOrchestrator.STALE_LEASE_TIMEOUT_MS,
                        nowMs = now
                    )
                }
            }
        }
    }

    fun setPreferredVodLanguage(languageCode: String) {
        val ctx = appContext ?: cachedAppContext
        if (ctx != null) {
            setPreferredVodLanguage(ctx, languageCode)
        } else {
            val normalized = VodGroupingNormalizer.normalizePreferredVodLanguageCode(languageCode)
            VodGroupingNormalizer.activePreferredVodLanguage = normalized
            _preferredVodLanguageFlow.value = normalized
        }
    }

    fun getEffectivePreferredVodLanguage(): String {
        return VodGroupingNormalizer.resolveEffectivePreferredLanguage(_preferredVodLanguageFlow.value)
    }

    fun observeSectionSyncState(playlistId: Long, sectionType: String): Flow<SyncTelemetry> {
        val normalized = SyncTelemetry.normalizeSyncSectionType(sectionType)
        val dao = syncSectionStateDao ?: return flowOf(
            SyncTelemetry(playlistId = playlistId, sectionType = normalized)
        )
        return dao.observeSection(playlistId, normalized).map { entity ->
            entity?.toSyncTelemetry() ?: SyncTelemetry(playlistId = playlistId, sectionType = normalized)
        }
    }

    /**
     * Ensures direct non-worker invocations (such as unit tests or manual Stage 2 indexers)
     * enter [SyncStatus.RUNNING] via legal FSM steps (`IDLE/COMPLETED/FAILED/INTERRUPTED ->
     * PENDING -> RUNNING`) without overwriting an active worker's lease metadata.
     */
    private suspend fun ensureRunningStateForDirectExecution(telemetry: SyncTelemetry) {
        val dao = syncSectionStateDao ?: return
        val normalized = SyncTelemetry.normalizeSyncSectionType(telemetry.sectionType)
        runCatching {
            val existing = dao.getSectionOnce(telemetry.playlistId, normalized)
            val currentStatus = CatalogTaskStateMachine.parseStatus(existing?.status)
            if (currentStatus == SyncStatus.RUNNING) {
                return
            }
            if (currentStatus != SyncStatus.PENDING) {
                if (!CatalogTaskStateMachine.requireValidTransition(
                        currentStatus,
                        SyncStatus.PENDING,
                        "ensureRunning-step1(${telemetry.playlistId},$normalized)"
                    )
                ) {
                    return
                }
                val baseEntity = existing ?: telemetry.toEntity(telemetry.playlistId, normalized)
                dao.upsert(
                    baseEntity.copy(
                        status = SyncStatus.PENDING.name,
                        stage = "PENDING",
                        lastAttemptedSyncMs = System.currentTimeMillis(),
                        lane = CatalogTaskOrchestrator.laneForSection(normalized),
                        checkpointStage = existing?.checkpointStage.orEmpty().ifBlank { CatalogTaskOrchestrator.CHECKPOINT_NONE },
                        yieldRequested = false,
                        consecutiveDropRuns = existing?.consecutiveDropRuns ?: 0
                    )
                )
            }
            val pendingRow = dao.getSectionOnce(telemetry.playlistId, normalized)
            val pendingStatus = CatalogTaskStateMachine.parseStatus(pendingRow?.status)
            if (!CatalogTaskStateMachine.requireValidTransition(
                    pendingStatus,
                    SyncStatus.RUNNING,
                    "ensureRunning-step2(${telemetry.playlistId},$normalized)"
                )
            ) {
                return
            }
            val runningEntity = telemetry.toEntity(telemetry.playlistId, normalized).copy(
                status = SyncStatus.RUNNING.name,
                queuePriority = pendingRow?.queuePriority ?: 99,
                queueSequence = pendingRow?.queueSequence ?: 0L,
                requestedCategoryId = pendingRow?.requestedCategoryId.orEmpty(),
                forceFullReconcile = pendingRow?.forceFullReconcile ?: false,
                ownerWorkerId = pendingRow?.ownerWorkerId.orEmpty(),
                heartbeatMs = pendingRow?.heartbeatMs ?: 0L,
                lane = CatalogTaskOrchestrator.laneForSection(normalized),
                checkpointStage = pendingRow?.checkpointStage.orEmpty().ifBlank { CatalogTaskOrchestrator.CHECKPOINT_NONE },
                yieldRequested = pendingRow?.yieldRequested ?: false,
                consecutiveDropRuns = pendingRow?.consecutiveDropRuns ?: 0
            )
            dao.upsert(runningEntity)
        }
    }

    private suspend fun persistSyncTelemetry(telemetry: SyncTelemetry) {
        val dao = syncSectionStateDao ?: return
        val normalized = SyncTelemetry.normalizeSyncSectionType(telemetry.sectionType)
        runCatching {
            val existing = dao.getSectionOnce(telemetry.playlistId, normalized)
            val currentStatus = CatalogTaskStateMachine.parseStatus(existing?.status)

            // Guard against cancelled/stale runs overwriting PENDING or IDLE rows
            if (existing != null && currentStatus == SyncStatus.PENDING &&
                existing.sessionId.isNotBlank() &&
                telemetry.sessionId.isNotBlank() &&
                existing.sessionId != telemetry.sessionId
            ) {
                return
            }

            if (!CatalogTaskStateMachine.requireValidTransition(
                    currentStatus,
                    telemetry.status,
                    "persistSyncTelemetry(${telemetry.playlistId},$normalized)"
                )
            ) {
                return
            }

            val isTerminal = telemetry.status == SyncStatus.COMPLETED ||
                telemetry.status == SyncStatus.FAILED ||
                telemetry.status == SyncStatus.INTERRUPTED ||
                telemetry.status == SyncStatus.IDLE

            val entity = telemetry.toEntity(telemetry.playlistId, normalized).copy(
                queuePriority = if (isTerminal) 99 else (existing?.queuePriority ?: 99),
                queueSequence = existing?.queueSequence ?: 0L,
                requestedCategoryId = if (isTerminal) "" else existing?.requestedCategoryId.orEmpty(),
                forceFullReconcile = if (isTerminal) false else (existing?.forceFullReconcile ?: false),
                ownerWorkerId = if (isTerminal) "" else existing?.ownerWorkerId.orEmpty(),
                heartbeatMs = if (isTerminal) 0L else (existing?.heartbeatMs ?: 0L),
                lane = CatalogTaskOrchestrator.laneForSection(normalized),
                checkpointStage = if (telemetry.status == SyncStatus.COMPLETED) {
                    CatalogTaskOrchestrator.CHECKPOINT_NONE
                } else {
                    existing?.checkpointStage.orEmpty().ifBlank { CatalogTaskOrchestrator.CHECKPOINT_NONE }
                },
                yieldRequested = if (isTerminal) false else (existing?.yieldRequested ?: false),
                consecutiveDropRuns = existing?.consecutiveDropRuns ?: 0
            )
            dao.upsert(entity)
        }
    }

    suspend fun markSectionInterrupted(playlistId: Long, sectionType: String) {
        val dao = syncSectionStateDao ?: return
        val normalized = SyncTelemetry.normalizeSyncSectionType(sectionType)
        runCatching {
            val existing = dao.getSectionOnce(playlistId, normalized)
            val currentStatus = CatalogTaskStateMachine.parseStatus(existing?.status)
            if (!CatalogTaskStateMachine.requireValidTransition(
                    currentStatus,
                    SyncStatus.INTERRUPTED,
                    "markSectionInterrupted($playlistId,$normalized)"
                )
            ) {
                return
            }
            val base = existing?.toSyncTelemetry()
                ?: SyncTelemetry(playlistId = playlistId, sectionType = normalized)
            dao.upsert(
                base.copy(
                    status = SyncStatus.INTERRUPTED,
                    isIndeterminate = false,
                    lastAttemptedSyncMs = System.currentTimeMillis()
                ).toEntity(playlistId, normalized).copy(
                    queuePriority = 99,
                    queueSequence = existing?.queueSequence ?: 0L,
                    requestedCategoryId = "",
                    forceFullReconcile = false,
                    ownerWorkerId = "",
                    heartbeatMs = 0L,
                    lane = CatalogTaskOrchestrator.laneForSection(normalized),
                    checkpointStage = existing?.checkpointStage.orEmpty().ifBlank { CatalogTaskOrchestrator.CHECKPOINT_NONE },
                    yieldRequested = false,
                    consecutiveDropRuns = existing?.consecutiveDropRuns ?: 0
                )
            )
        }
    }

    suspend fun markPendingUpdate(playlistId: Long, sectionType: String, summary: String) {
        val dao = syncSectionStateDao ?: return
        val normalized = SyncTelemetry.normalizeSyncSectionType(sectionType)
        runCatching {
            val existing = dao.getSectionOnce(playlistId, normalized)
            val base = existing?.toSyncTelemetry()
                ?: SyncTelemetry(playlistId = playlistId, sectionType = normalized)
            dao.upsert(
                base.copy(
                    pendingUpdateAvailable = summary.isNotBlank(),
                    pendingUpdateSummary = summary
                ).toEntity(playlistId, normalized).copy(
                    queuePriority = existing?.queuePriority ?: 99,
                    queueSequence = existing?.queueSequence ?: 0L,
                    requestedCategoryId = existing?.requestedCategoryId.orEmpty(),
                    forceFullReconcile = existing?.forceFullReconcile ?: false,
                    ownerWorkerId = existing?.ownerWorkerId.orEmpty(),
                    heartbeatMs = existing?.heartbeatMs ?: 0L
                )
            )
        }
    }

    internal fun notifySectionQueued(sectionType: String, statusText: String) {
        when (SyncTelemetry.normalizeSyncSectionType(sectionType)) {
            "MOVIE" -> {
                val cur = _moviesPipelineState.value
                if (cur.phase != VodPipelinePhase.DOWNLOADING && cur.phase != VodPipelinePhase.ORGANIZING) {
                    _moviesPipelineState.value = VodPipelineState(
                        phase = VodPipelinePhase.IDLE,
                        progressPercent = 0,
                        statusText = statusText
                    )
                }
            }
            "SERIES" -> {
                val cur = _seriesPipelineState.value
                if (cur.phase != VodPipelinePhase.DOWNLOADING && cur.phase != VodPipelinePhase.ORGANIZING) {
                    _seriesPipelineState.value = VodPipelineState(
                        phase = VodPipelinePhase.IDLE,
                        progressPercent = 0,
                        statusText = statusText
                    )
                }
            }
        }
    }

    private fun updateVodPipelineState(streamType: String, state: VodPipelineState) {
        when (streamType.trim().lowercase(Locale.US)) {
            "movie", "movies", "vod" -> _moviesPipelineState.value = state
            "series" -> _seriesPipelineState.value = state
        }
    }

    private suspend fun runInDbTransaction(block: suspend () -> Unit) {
        val db = database
        if (db != null) {
            db.withTransaction { block() }
        } else {
            block()
        }
    }

    private fun PlaylistEntity.decrypted(): PlaylistEntity {
        return copy(password = SecurityManager.decryptCredential(password))
    }

    private fun PlaylistEntity.encryptedForStorage(): PlaylistEntity {
        return copy(
            serverUrl = serverUrl.trim(),
            username = username.trim(),
            password = SecurityManager.encryptCredential(password.trim())
        )
    }

    // Playlists (decrypted transparently off-main, encrypted with AES-GCM at rest in SQLite)
    val allPlaylists: Flow<List<PlaylistEntity>> = playlistDao.getAllPlaylists()
        .map { list -> list.map { it.decrypted() } }
        .flowOn(Dispatchers.Default)
    val activePlaylist: Flow<PlaylistEntity?> = playlistDao.getActivePlaylist()
        .map { it?.decrypted() }
        .flowOn(Dispatchers.Default)

    suspend fun getActivePlaylistOnce(): PlaylistEntity? = playlistDao.getActivePlaylistOnce()?.decrypted()

    suspend fun getPlaylistById(id: Long): PlaylistEntity? = playlistDao.getPlaylistById(id)?.decrypted()

    suspend fun addOrUpdatePlaylist(playlist: PlaylistEntity): Long {
        return playlistDao.insertPlaylist(playlist.encryptedForStorage())
    }

    suspend fun updatePlaylistCredentials(
        id: Long,
        name: String,
        serverUrl: String,
        username: String,
        password: String
    ) {
        val plainPass = SecurityManager.decryptCredential(password.trim())
        val encryptedPass = SecurityManager.encryptCredential(plainPass)
        playlistDao.updatePlaylistCredentials(
            id = id,
            name = name.ifBlank { "Xtream Account" },
            serverUrl = serverUrl.trim(),
            username = username.trim(),
            password = encryptedPass
        )
    }

    suspend fun testAccountConnection(
        serverUrl: String,
        username: String,
        password: String
    ): Result<XtreamAuthResponse> {
        return xtreamClient.authenticate(
            serverUrl = serverUrl.trim(),
            username = username.trim(),
            password = SecurityManager.decryptCredential(password.trim())
        )
    }

    suspend fun updateXtreamAccountMeta(
        id: Long,
        status: String,
        expDate: String,
        maxConnections: String
    ) {
        playlistDao.updateXtreamAccountMeta(
            id = id,
            status = status,
            expDate = expDate,
            maxConnections = maxConnections
        )
    }

    suspend fun refreshXtreamAccountMeta(playlist: PlaylistEntity): Result<XtreamAuthResponse> {
        val plainPassword = SecurityManager.decryptCredential(playlist.password.trim())
        val authResult = xtreamClient.authenticate(
            serverUrl = playlist.serverUrl.trim(),
            username = playlist.username.trim(),
            password = plainPassword
        )
        authResult.onSuccess { auth ->
            val info = auth.userInfo
            playlistDao.updateXtreamAccountMeta(
                id = playlist.id,
                status = info?.status?.takeIf { it.isNotBlank() } ?: "Active",
                expDate = info?.expDate.orEmpty(),
                maxConnections = info?.maxConnections?.takeIf { it.isNotBlank() } ?: "1"
            )
        }
        return authResult
    }

    suspend fun findProviderAccountInfoStream(playlistId: Long): StreamEntity? {
        return streamDao.findProviderAccountInfoStream(playlistId)
    }

    suspend fun setActivePlaylist(id: Long) {
        playlistDao.setActivePlaylist(id)
    }

    suspend fun deletePlaylist(id: Long) {
        val ctx = appContext ?: cachedAppContext
        val existingPlaylist = runCatching { playlistDao.getPlaylistById(id) }.getOrNull()
        if (ctx != null) {
            runCatching {
                CatalogTaskOrchestrator.cancelPlaylistTasks(ctx, id)
            }
        }
        vodGroupDao?.deleteGroupsByType(id, "movie")
        vodGroupDao?.deleteGroupsByType(id, "series")
        vodGroupDao?.deleteGroupMembersByType(id, "movie")
        vodGroupDao?.deleteGroupMembersByType(id, "series")
        vodGroupDao?.deleteCollectionsForPlaylist(id)
        database?.playbackProgressDao()?.deleteForPlaylist(id)
        streamDao.clearStreamsForPlaylist(id)
        categoryDao.clearCategoriesForPlaylist(id)
        epgDao.clearEpgForPlaylist(id)
        playlistDao.deletePlaylist(id)
        clearEpisodePositionsForPlaylist(id)

        // F-09: Delete app-private imported M3U file when strictly confined under filesDir/m3u_imports
        val localPath = existingPlaylist?.localFilePath?.trim().orEmpty()
        if (ctx != null && localPath.isNotEmpty()) {
            runCatching {
                val importsRoot = File(ctx.filesDir, "m3u_imports").canonicalPath + File.separator
                val targetFile = File(localPath)
                if (targetFile.exists() && targetFile.isFile && targetFile.canonicalPath.startsWith(importsRoot)) {
                    targetFile.delete()
                }
            }
        }
    }

    // Categories
    fun getCategories(playlistId: Long, type: String): Flow<List<CategoryEntity>> {
        return categoryDao.getCategories(playlistId, type)
    }

    /**
     * Combines the <2ms indexed category lookup with an index-only GROUP BY count scan.
     * Emits categories immediately via onStart on counts so UI never waits or flashes empty.
     */
    fun searchCategoriesWithCounts(playlistId: Long, type: String, query: String): Flow<List<CategoryWithCount>> {
        val streamType = when (type.uppercase()) {
            "LIVE" -> "live"
            "MOVIE" -> "movie"
            else -> "series"
        }
        val categoriesFlow = categoryDao.searchCategoriesFast(playlistId, type, query.trim())
        val countsFlow = streamDao.getCategoryStreamCounts(playlistId, streamType)
            .onStart { emit(emptyList()) }

        return combine(categoriesFlow, countsFlow) { cats, counts ->
            val countMap = counts.associate { it.categoryId to it.streamCount }
            cats.map { cat ->
                CategoryWithCount(
                    categoryId = cat.categoryId,
                    categoryName = cat.categoryName,
                    type = cat.type,
                    isLocked = cat.isLocked,
                    streamCount = countMap[cat.categoryId] ?: 0
                )
            }
        }
    }

    suspend fun getCategoriesOnce(playlistId: Long, type: String): List<CategoryEntity> {
        return categoryDao.getCategoriesOnce(playlistId, type)
    }

    // Streams & Fast Indexed Queries (with progressive dynamic limit & deterministic ORDER BY id ASC)
    fun queryStreamsFast(
        playlistId: Long,
        streamType: String,
        categoryId: String?,
        query: String,
        limit: Int = DEFAULT_PAGE_SIZE
    ): Flow<List<StreamEntity>> {
        val cleanQuery = query.trim()
        val hasCategory = !categoryId.isNullOrBlank()
        val hasQuery = cleanQuery.isNotEmpty()
        val safeLimit = limit.coerceAtLeast(1)

        return when {
            !hasCategory && !hasQuery -> streamDao.getStreamsInitial(playlistId, streamType, limit = safeLimit)
            hasCategory && !hasQuery -> streamDao.getStreamsByCategoryFast(playlistId, streamType, categoryId!!, limit = safeLimit)
            !hasCategory && hasQuery -> streamDao.searchStreamsByTypeFast(playlistId, streamType, cleanQuery, limit = safeLimit)
            else -> streamDao.searchStreamsInCategoryFast(playlistId, streamType, categoryId!!, cleanQuery, limit = safeLimit)
        }
    }

    // --- Materialized <5ms Movies & Series Catalog, Versions, Discovery Shelves & Stage 2 Indexer ---

    private fun VodCatalogGroupEntity.toGroupedVodStream(): GroupedVodStream {
        return GroupedVodStream(
            stream = StreamEntity(
                id = representativeStreamDbId,
                playlistId = playlistId,
                streamId = representativeStreamId,
                categoryId = primaryCategoryId,
                name = cleanTitle,
                streamType = streamType,
                streamIcon = posterUrl,
                rating = rating,
                containerExtension = containerExtension.ifBlank { "mp4" },
                canonicalGroupKey = groupKey,
                versionTag = defaultVersionTag,
                addedEpoch = addedEpoch,
                ratingNumeric = ratingNumeric,
                releaseYear = releaseYear,
                genres = genres
            ),
            versionCount = versionCount.coerceAtLeast(1)
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun queryGroupsWithFallback(
        playlistId: Long,
        streamType: String,
        primary: (VodCatalogGroupDao) -> Flow<List<VodCatalogGroupEntity>>,
        fallback: () -> Flow<List<GroupedVodStream>>
    ): Flow<List<GroupedVodStream>> {
        val dao = vodGroupDao ?: return fallback()
        return primary(dao).flatMapLatest { groups ->
            if (groups.isNotEmpty()) {
                flowOf(groups.map { it.toGroupedVodStream() })
            } else {
                val hasIndexedCatalog = withContext(Dispatchers.IO) {
                    dao.countGroupsByType(playlistId, streamType) > 0
                }
                if (hasIndexedCatalog) {
                    flowOf(emptyList())
                } else {
                    fallback()
                }
            }
        }
    }

    /**
     * Stage 2 Asynchronous Background Indexer (100% Read-Only on `streams`):
     * Streams lightweight [StreamIndexProjection] rows for [streamType] (`"movie"` or `"series"`)
     * in bounded 10,000-row chunks on [Dispatchers.Default], runs O(N) lossless multi-bridge
     * Union-Find grouping via [CatalogDiffEngine.buildLosslessGroups], and atomically writes
     * materialized rows into BOTH `vod_catalog_groups` and `vod_group_members` while emitting
     * determinate progress into that section's independent [VodPipelineState].
     */
    suspend fun rebuildVodCatalogGroups(
        playlistId: Long,
        streamType: String,
        emitSyncStatus: Boolean = false
    ) {
        val dao = vodGroupDao ?: return
        val normalizedType = streamType.trim().lowercase(Locale.US)
        if (normalizedType != "movie" && normalizedType != "series") return

        val lockKey = "${playlistId}_$normalizedType"
        val lock = activeIndexJobs.computeIfAbsent(lockKey) { AtomicBoolean(false) }
        if (!lock.compareAndSet(false, true)) return

        val sectionLabel = if (normalizedType == "movie") "Movies" else "Series"
        withContext(Dispatchers.Default) {
            var processed = 0
            var totalCount = 0
            try {
                catalogLock.withLock {
                totalCount = streamDao.countStreams(playlistId, normalizedType)
                if (totalCount <= 0) {
                    runInDbTransaction {
                        dao.deleteGroupsByType(playlistId, normalizedType)
                        dao.deleteGroupMembersByType(playlistId, normalizedType)
                        if (normalizedType == "movie") {
                            dao.deleteCollectionsForPlaylist(playlistId)
                        }
                    }
                    updateVodPipelineState(
                        normalizedType,
                        VodPipelineState(
                            phase = VodPipelinePhase.READY,
                            progressPercent = 100,
                            processedCount = 0,
                            totalCount = 0,
                            statusText = "$sectionLabel ready"
                        )
                    )
                    return@withContext
                }

                updateVodPipelineState(
                    normalizedType,
                    VodPipelineState(
                        phase = VodPipelinePhase.ORGANIZING,
                        progressPercent = 5,
                        processedCount = 0,
                        totalCount = totalCount,
                        statusText = "Organizing $sectionLabel (0 / $totalCount)…"
                    )
                )

                val catType = if (normalizedType == "movie") "MOVIE" else "SERIES"
                val categoryNameMap = categoryDao.getCategoriesOnce(playlistId, catType)
                    .associate { it.categoryId to it.categoryName }
                val existingSectionTelemetry = syncSectionStateDao
                    ?.getSectionOnce(playlistId, catType)
                    ?.toSyncTelemetry()
                    ?: SyncTelemetry(playlistId = playlistId, sectionType = catType)
                var latestGroupTelemetry = existingSectionTelemetry.copy(
                    playlistId = playlistId,
                    sectionType = catType,
                    status = SyncStatus.RUNNING,
                    stage = SyncStage.GROUPING_AND_ORGANIZING,
                    isIndeterminate = false,
                    progressPercent = SyncStage.GROUPING_AND_ORGANIZING.startPct,
                    totalDiscovered = maxOf(existingSectionTelemetry.totalDiscovered, totalCount),
                    itemsGrouped = 0,
                    errorMessage = ""
                )
                ensureRunningStateForDirectExecution(latestGroupTelemetry)
                persistSyncTelemetry(latestGroupTelemetry)

                val allProjections = ArrayList<StreamIndexProjection>(totalCount)
                val chunkSize = 10_000
                var lastSeenId = 0L

                while (true) {
                    val chunk = streamDao.getStreamIndexProjectionsAfterId(
                        playlistId = playlistId,
                        streamType = normalizedType,
                        lastId = lastSeenId,
                        limit = chunkSize
                    )
                    if (chunk.isEmpty()) break

                    allProjections.addAll(chunk)
                    processed += chunk.size
                    lastSeenId = chunk.last().id

                    val progressPct = ((processed.toLong() * 65L) / totalCount.coerceAtLeast(1).toLong())
                        .toInt()
                        .coerceIn(5, 65)
                    updateVodPipelineState(
                        normalizedType,
                        VodPipelineState(
                            phase = VodPipelinePhase.ORGANIZING,
                            progressPercent = progressPct,
                            processedCount = processed,
                            totalCount = totalCount,
                            statusText = "Organizing $sectionLabel ($processed / $totalCount)…"
                        )
                    )
                    PlaybackResourceGovernor.throttleIfPlaybackActive()
                    if (chunk.size < chunkSize) break
                }

                // Best-effort load of V15/V16 Inverted Cloud Global Popularity & Collections Indexes (fail-silent if offline)
                val ctx = appContext ?: cachedAppContext
                if (ctx != null) {
                    runCatching {
                        GlobalPopularityIndexManager.ensureLoaded(ctx, syncOkHttpClient)
                    }
                    runCatching {
                        GlobalCollectionsIndexManager.ensureLoaded(ctx, syncOkHttpClient)
                    }
                }

                val previousMembershipMap = buildPreviousMembershipMap(
                    playlistId = playlistId,
                    streamType = normalizedType,
                    projections = allProjections
                )

                var groupPersistJob: Job? = null
                var lastGroupDbWriteMs = 0L

                val (materializedGroups, materializedMembers, materializedCollections) = CatalogDiffEngine.buildLosslessGroups(
                    playlistId = playlistId,
                    streamType = normalizedType,
                    streams = allProjections,
                    categoryNameMap = categoryNameMap,
                    previousMembershipMap = previousMembershipMap,
                    onProgress = { groupedCount, totalItems ->
                        val mappedPct = SyncTelemetry.computeStageProgress(
                            stage = SyncStage.GROUPING_AND_ORGANIZING,
                            processed = groupedCount,
                            total = totalItems,
                            previousPercent = latestGroupTelemetry.progressPercent
                        )
                        latestGroupTelemetry = latestGroupTelemetry.copy(
                            status = SyncStatus.RUNNING,
                            stage = SyncStage.GROUPING_AND_ORGANIZING,
                            isIndeterminate = false,
                            progressPercent = mappedPct,
                            totalDiscovered = maxOf(latestGroupTelemetry.totalDiscovered, totalItems),
                            itemsGrouped = groupedCount
                        )
                        updateVodPipelineState(
                            normalizedType,
                            VodPipelineState(
                                phase = VodPipelinePhase.ORGANIZING,
                                progressPercent = mappedPct,
                                processedCount = groupedCount,
                                totalCount = totalItems,
                                statusText = "Grouping $sectionLabel ($groupedCount / $totalItems)…"
                            )
                        )
                        val nowMs = System.currentTimeMillis()
                        if (groupedCount >= totalItems || (nowMs - lastGroupDbWriteMs) >= 500L) {
                            lastGroupDbWriteMs = nowMs
                            val snapshot = latestGroupTelemetry
                            val prevJob = groupPersistJob
                            groupPersistJob = indexingScope.launch(Dispatchers.IO) {
                                prevJob?.join()
                                persistSyncTelemetry(snapshot)
                            }
                        }
                    }
                )
                groupPersistJob?.join()

                latestGroupTelemetry = latestGroupTelemetry.copy(
                    stage = SyncStage.PERSISTING_DATABASE,
                    progressPercent = 90,
                    itemsGrouped = materializedGroups.size
                )
                persistSyncTelemetry(latestGroupTelemetry)

                updateVodPipelineState(
                    normalizedType,
                    VodPipelineState(
                        phase = VodPipelinePhase.ORGANIZING,
                        progressPercent = 90,
                        processedCount = processed,
                        totalCount = totalCount,
                        statusText = "Saving ${materializedGroups.size} $sectionLabel titles…"
                    )
                )

                runInDbTransaction {
                    dao.deleteGroupsByType(playlistId, normalizedType)
                    dao.deleteGroupMembersByType(playlistId, normalizedType)
                    if (normalizedType == "movie") {
                        dao.deleteCollectionsForPlaylist(playlistId)
                    }
                    for (batch in materializedGroups.chunked(2_000)) {
                        dao.insertGroupsBatch(batch)
                    }
                    for (batch in materializedMembers.chunked(2_000)) {
                        dao.insertGroupMembersBatch(batch)
                    }
                    if (normalizedType == "movie" && materializedCollections.isNotEmpty()) {
                        for (batch in materializedCollections.chunked(500)) {
                            dao.insertCollectionsBatch(batch)
                        }
                    }
                }
                val userStateDao = database?.titleUserStateDao()
                if (userStateDao != null) {
                    val hasPersistedUserState =
                        userStateDao.getFavoriteTitleKeys(playlistId, normalizedType).isNotEmpty() ||
                            userStateDao.getRecentWatchStates(playlistId, normalizedType, limit = 1).isNotEmpty()
                    if (hasPersistedUserState) {
                        hydrateStreamUserStateFromTitleState(playlistId, normalizedType)
                    }
                }

                val doneMs = System.currentTimeMillis()
                persistSyncTelemetry(
                    latestGroupTelemetry.copy(
                        status = SyncStatus.COMPLETED,
                        stage = SyncStage.FINALIZING,
                        isIndeterminate = false,
                        progressPercent = 100,
                        itemsGrouped = materializedGroups.size,
                        lastSuccessfulSyncMs = latestGroupTelemetry.lastSuccessfulSyncMs.takeIf { it > 0L } ?: doneMs,
                        errorMessage = ""
                    )
                )

                updateVodPipelineState(
                    normalizedType,
                    VodPipelineState(
                        phase = VodPipelinePhase.READY,
                        progressPercent = 100,
                        processedCount = totalCount,
                        totalCount = totalCount,
                        statusText = "${materializedGroups.size} $sectionLabel ready"
                    )
                )
                }
            } catch (e: Exception) {
                val safeErr = SecurityManager.redactSensitiveText(e.message ?: "Indexing failed")
                Log.e("IptvRepository", "Stage 2 VOD indexing failed for $normalizedType: $safeErr")
                updateVodPipelineState(
                    normalizedType,
                    VodPipelineState(
                        phase = VodPipelinePhase.ERROR,
                        progressPercent = 0,
                        processedCount = processed,
                        totalCount = totalCount,
                        statusText = "Failed to organize $sectionLabel",
                        error = safeErr
                    )
                )
            } finally {
                lock.set(false)
            }
        }
    }

    private suspend fun buildPreviousMembershipMap(
        playlistId: Long,
        streamType: String,
        projections: List<StreamIndexProjection>
    ): Map<Long, String> {
        val dao = vodGroupDao ?: return emptyMap()
        val map = HashMap<Long, String>(projections.size)
        for (p in projections) {
            if (p.canonicalGroupKey.isNotBlank()) {
                map[p.streamId] = p.canonicalGroupKey
            }
        }
        val existingGroups = runCatching {
            dao.getAllGroupsPaged(playlistId, streamType, limit = 100_000).first()
        }.getOrDefault(emptyList())
        for (g in existingGroups) {
            if (g.groupKey.isNotBlank() && g.representativeStreamId > 0L) {
                map[g.representativeStreamId] = g.groupKey
            }
        }
        return map
    }

    /**
     * Partial incremental Stage 2 recompute for small Smart Diff deltas (`1..2_000` changed rows).
     * Re-groups affected canonical keys + connected siblings via [TitleIdentityEngine] so full
     * rebuild and incremental recompute produce identical group keys and membership sets.
     */
    internal suspend fun recomputeAffectedVodGroups(
        playlistId: Long,
        streamType: String,
        dirtyGroupKeys: Set<String>,
        categoryNameMap: Map<String, String>
    ): Pair<Int, Int> {
        val dao = vodGroupDao ?: return 0 to 0
        if (dirtyGroupKeys.isEmpty()) return 0 to 0

        val normalizedType = streamType.trim().lowercase(Locale.US)
        val projectionsById = LinkedHashMap<Long, StreamIndexProjection>()
        val keysToReplace = LinkedHashSet<String>(dirtyGroupKeys)
        val previousMembershipMap = HashMap<Long, String>()

        fun StreamEntity.toIndexProjection(): StreamIndexProjection = StreamIndexProjection(
            id = id,
            streamId = streamId,
            categoryId = categoryId,
            name = name,
            streamIcon = streamIcon,
            rating = rating,
            ratingNumeric = ratingNumeric,
            containerExtension = containerExtension,
            tmdbId = tmdbId,
            canonicalGroupKey = canonicalGroupKey,
            versionTag = versionTag,
            addedEpoch = addedEpoch,
            releaseYear = releaseYear,
            genres = genres
        )

        for (keyChunk in dirtyGroupKeys.chunked(500)) {
            val rows = streamDao.getStreamsByCanonicalKeys(playlistId, normalizedType, keyChunk)
            for (row in rows) {
                projectionsById[row.id] = row
                if (row.canonicalGroupKey.isNotBlank()) {
                    keysToReplace.add(row.canonicalGroupKey)
                }
            }
        }

        // Include any surviving member streams previously attached to these group keys
        for (groupKey in dirtyGroupKeys) {
            var existingMembers = dao.getMemberStreamsForGroup(playlistId, normalizedType, groupKey)
            if (existingMembers.isEmpty()) {
                val repId = dao.getGroupByKey(playlistId, normalizedType, groupKey)?.representativeStreamDbId ?: 0L
                val repStream = if (repId > 0L) streamDao.getStreamByDbId(repId) else null
                if (repStream != null) {
                    existingMembers = listOf(repStream)
                }
            }
            for (member in existingMembers) {
                previousMembershipMap[member.streamId] = groupKey
                if (!projectionsById.containsKey(member.id)) {
                    projectionsById[member.id] = member.toIndexProjection()
                }
                if (member.canonicalGroupKey.isNotBlank()) {
                    keysToReplace.add(member.canonicalGroupKey)
                }
            }
        }

        // Expand closure to any sibling streams sharing numeric TMDB ID or normalized title (L1/L2/L3 parity)
        val initialSnapshot = projectionsById.values.toList()
        val queriedTmdbIds = HashSet<String>()
        val queriedTitles = HashSet<String>()
        for (proj in initialSnapshot) {
            val cleanTmdb = TitleIdentityEngine.normalizeNumericTmdbId(proj.tmdbId)
            if (cleanTmdb.isNotEmpty() && queriedTmdbIds.add(cleanTmdb)) {
                val tmdbSiblings = streamDao.getVersionsByTmdbId(playlistId, normalizedType, cleanTmdb)
                for (sib in tmdbSiblings) {
                    if (!projectionsById.containsKey(sib.id)) {
                        projectionsById[sib.id] = sib.toIndexProjection()
                    }
                    if (sib.canonicalGroupKey.isNotBlank()) {
                        keysToReplace.add(sib.canonicalGroupKey)
                    }
                }
            }
            val cleanTitle = VodGroupingNormalizer.extractCleanDisplayTitle(proj.name)
            val normTitle = TitleIdentityEngine.normalizeAccentFoldedTitle(cleanTitle)
            if (cleanTitle.length >= 2 && normTitle.isNotEmpty() && queriedTitles.add(normTitle)) {
                val titleSiblings = streamDao.getVersionsByTitleLike(playlistId, normalizedType, cleanTitle)
                for (sib in titleSiblings) {
                    val sibClean = VodGroupingNormalizer.extractCleanDisplayTitle(sib.name)
                    val sibNorm = TitleIdentityEngine.normalizeAccentFoldedTitle(sibClean)
                    if (sibNorm == normTitle) {
                        if (!projectionsById.containsKey(sib.id)) {
                            projectionsById[sib.id] = sib.toIndexProjection()
                        }
                        if (sib.canonicalGroupKey.isNotBlank()) {
                            keysToReplace.add(sib.canonicalGroupKey)
                        }
                    }
                }
            }
        }

        val groupingResult = CatalogDiffEngine.buildLosslessGroups(
            playlistId = playlistId,
            streamType = normalizedType,
            streams = projectionsById.values.toList(),
            categoryNameMap = categoryNameMap,
            previousMembershipMap = previousMembershipMap
        )
        val newGroups = groupingResult.groups.toMutableList()
        val newMembers = groupingResult.members
        val collectionsToUpsert = LinkedHashMap<String, VodCollectionEntity>()
        for (c in groupingResult.collections) {
            collectionsToUpsert[c.collectionId] = c
        }
        for (g in newGroups) {
            keysToReplace.add(g.groupKey)
        }

        // Preserve Level-2 collection linkage for dirty movie groups belonging to an existing franchise
        if (normalizedType == "movie" && newGroups.isNotEmpty()) {
            val dirtyMatchByCol = HashMap<String, ArrayList<Pair<Int, com.example.data.remote.CollectionMatch>>>()
            for (idx in newGroups.indices) {
                val g = newGroups[idx]
                val repTmdb = projectionsById[g.representativeStreamDbId]?.tmdbId.orEmpty()
                val colMatch = GlobalCollectionsIndexManager.lookupCollection(
                    tmdbId = repTmdb,
                    cleanTitle = g.cleanTitle,
                    releaseYear = g.releaseYear
                )
                if (colMatch != null) {
                    var bucket = dirtyMatchByCol[colMatch.collectionId]
                    if (bucket == null) {
                        bucket = ArrayList(2)
                        dirtyMatchByCol[colMatch.collectionId] = bucket
                    }
                    bucket.add(idx to colMatch)
                }
            }
            for ((colId, dirtyEntries) in dirtyMatchByCol) {
                val existingSiblings = dao.getGroupsByCollection(playlistId, colId).first()
                    .filter { it.groupKey !in keysToReplace }
                val totalDistinctCount = existingSiblings.size + dirtyEntries.size
                if (totalDistinctCount >= 2) {
                    var colName = ""
                    var officialPoster = ""
                    var fallbackPoster = ""
                    var bestScore = Double.NEGATIVE_INFINITY
                    val scores = ArrayList<Double>(totalDistinctCount)

                    for (sib in existingSiblings) {
                        if (colName.isEmpty() && sib.collectionName.isNotBlank()) colName = sib.collectionName
                        if (sib.popularityScore > bestScore && sib.posterUrl.isNotBlank()) {
                            bestScore = sib.popularityScore
                            fallbackPoster = sib.posterUrl
                        }
                        scores.add(sib.popularityScore)
                    }
                    for ((idx, match) in dirtyEntries) {
                        val updatedGroup = newGroups[idx].copy(
                            collectionId = match.collectionId,
                            collectionName = match.collectionName,
                            collectionOrder = match.releaseOrder
                        )
                        newGroups[idx] = updatedGroup
                        if (colName.isEmpty() && match.collectionName.isNotBlank()) colName = match.collectionName
                        if (officialPoster.isEmpty() && match.posterUrl.isNotBlank()) officialPoster = match.posterUrl
                        if (updatedGroup.popularityScore > bestScore && updatedGroup.posterUrl.isNotBlank()) {
                            bestScore = updatedGroup.popularityScore
                            fallbackPoster = updatedGroup.posterUrl
                        }
                        scores.add(updatedGroup.popularityScore)
                    }
                    if (colName.isNotEmpty()) {
                        scores.sortDescending()
                        val topSlice = scores.size.coerceAtMost(3)
                        var topSum = 0.0
                        for (k in 0 until topSlice) topSum += scores[k]
                        val avgTop = if (topSlice > 0) topSum / topSlice else 0.0
                        val colScore = avgTop + kotlin.math.ln(totalDistinctCount.toDouble() + 1.0) * 2.5
                        collectionsToUpsert[colId] = VodCollectionEntity(
                            playlistId = playlistId,
                            collectionId = colId,
                            name = colName,
                            posterUrl = officialPoster.ifBlank { fallbackPoster },
                            movieCount = totalDistinctCount,
                            popularityScore = colScore
                        )
                    }
                }
            }
        }

        runInDbTransaction {
            for (keyChunk in keysToReplace.chunked(500)) {
                dao.deleteGroupsByKeys(playlistId, normalizedType, keyChunk)
                dao.deleteGroupMembersByKeys(playlistId, normalizedType, keyChunk)
            }
            for (batch in newGroups.chunked(2_000)) {
                dao.insertGroupsBatch(batch)
            }
            for (batch in newMembers.chunked(4_000)) {
                dao.insertGroupMembersBatch(batch)
            }
            if (normalizedType == "movie" && collectionsToUpsert.isNotEmpty()) {
                dao.insertCollectionsBatch(collectionsToUpsert.values.toList())
            }
        }
        return newGroups.size to newMembers.size
    }

    /**
     * Returns `true` when raw [StreamEntity] rows exist for [streamType] (`"movie"` or `"series"`)
     * without materialized `vod_catalog_groups` rows yet.
     */
    suspend fun needsVodCatalogIndex(playlistId: Long, streamType: String): Boolean {
        val dao = vodGroupDao ?: return false
        val normalizedType = streamType.trim().lowercase(Locale.US)
        if (normalizedType != "movie" && normalizedType != "series") return false
        val (groupCount, rawCount) = withContext(Dispatchers.IO) {
            dao.countGroupsByType(playlistId, normalizedType) to streamDao.countStreams(playlistId, normalizedType)
        }
        return groupCount == 0 && rawCount > 0
    }

    /**
     * Automatically builds `vod_catalog_groups` in the background for upgraded databases where
     * raw [StreamEntity] rows exist but materialized group rows have not yet been populated.
     */
    suspend fun ensureVodCatalogIndexed(playlistId: Long, streamType: String) {
        val dao = vodGroupDao ?: return
        val normalizedType = streamType.trim().lowercase(Locale.US)
        if (normalizedType != "movie" && normalizedType != "series") return

        val (groupCount, rawCount) = withContext(Dispatchers.IO) {
            dao.countGroupsByType(playlistId, normalizedType) to streamDao.countStreams(playlistId, normalizedType)
        }
        if (groupCount == 0 && rawCount > 0) {
            val anotherCatalogSyncActive = catalogLock.isLocked ||
                moviesSyncLock.get() ||
                seriesSyncLock.get() ||
                isSyncInProgress.get()
            val ctx = appContext ?: cachedAppContext
            if (anotherCatalogSyncActive && ctx != null) {
                val sectionType = if (normalizedType == "movie") "MOVIE" else "SERIES"
                CatalogTaskOrchestrator.enqueueSection(
                    context = ctx,
                    playlistId = playlistId,
                    sectionType = sectionType,
                    priority = TaskPriority.BACKGROUND_CHECK
                )
                return
            }
            rebuildVodCatalogGroups(playlistId, normalizedType, emitSyncStatus = false)
        }
    }

    private fun buildFtsPrefixQuery(rawQuery: String): String? {
        if (rawQuery.isBlank()) return null
        var asciiAlnumCount = 0
        for (ch in rawQuery) {
            if (ch.code > 127 && ch.isLetter()) {
                return null
            }
            if ((ch in 'a'..'z') || (ch in 'A'..'Z') || (ch in '0'..'9')) {
                asciiAlnumCount++
            }
        }
        if (asciiAlnumCount < 3) return null

        val tokens = ArrayList<String>()
        val currentToken = StringBuilder()
        for (ch in rawQuery) {
            if ((ch in 'a'..'z') || (ch in 'A'..'Z') || (ch in '0'..'9')) {
                currentToken.append(ch.lowercaseChar())
            } else if (currentToken.isNotEmpty()) {
                tokens.add(currentToken.toString())
                currentToken.setLength(0)
            }
        }
        if (currentToken.isNotEmpty()) {
            tokens.add(currentToken.toString())
        }
        if (tokens.isEmpty()) return null
        return tokens.joinToString(" ") { "$it*" }
    }

    fun queryDeduplicatedVodStreams(
        playlistId: Long,
        streamType: String,
        categoryId: String?,
        query: String,
        limit: Int = DEFAULT_PAGE_SIZE
    ): Flow<List<GroupedVodStream>> {
        val cleanQuery = query.trim()
        val hasCategory = !categoryId.isNullOrBlank()
        val hasQuery = cleanQuery.isNotEmpty()
        val safeLimit = limit.coerceAtLeast(1)
        val ftsQuery = if (hasQuery) buildFtsPrefixQuery(cleanQuery) else null

        return queryGroupsWithFallback(
            playlistId = playlistId,
            streamType = streamType,
            primary = { dao ->
                when {
                    hasQuery && ftsQuery != null -> dao.searchGroupsFts(
                        playlistId = playlistId,
                        streamType = streamType,
                        categoryId = categoryId?.takeIf { it.isNotBlank() },
                        ftsQuery = ftsQuery,
                        limit = safeLimit
                    )
                    hasQuery -> dao.searchGroups(
                        playlistId = playlistId,
                        streamType = streamType,
                        categoryId = categoryId?.takeIf { it.isNotBlank() },
                        query = cleanQuery,
                        limit = safeLimit
                    )
                    hasCategory -> dao.getGroupsByCategory(
                        playlistId = playlistId,
                        streamType = streamType,
                        categoryId = categoryId!!,
                        limit = safeLimit
                    )
                    else -> dao.getAllGroupsPaged(
                        playlistId = playlistId,
                        streamType = streamType,
                        limit = safeLimit
                    )
                }
            },
            fallback = {
                when {
                    hasQuery -> streamDao.searchDeduplicatedStreams(
                        playlistId = playlistId,
                        streamType = streamType,
                        categoryId = categoryId?.takeIf { it.isNotBlank() },
                        query = cleanQuery,
                        limit = safeLimit
                    )
                    hasCategory -> streamDao.getDeduplicatedStreamsByCategory(
                        playlistId = playlistId,
                        streamType = streamType,
                        categoryId = categoryId!!,
                        limit = safeLimit
                    )
                    else -> streamDao.getDeduplicatedStreams(
                        playlistId = playlistId,
                        streamType = streamType,
                        limit = safeLimit
                    )
                }
            }
        )
    }

    suspend fun getStreamByDbId(id: Long): StreamEntity? {
        return streamDao.getStreamByDbId(id)
    }

    suspend fun getVodVersionsForGroup(
        playlistId: Long,
        streamType: String,
        canonicalGroupKey: String,
        fallbackStream: StreamEntity
    ): List<StreamEntity> = withContext(Dispatchers.IO) {
        val catType = if (streamType.equals("movie", ignoreCase = true)) "MOVIE" else "SERIES"
        val categoryNameMap = categoryDao.getCategoriesOnce(playlistId, catType)
            .associate { it.categoryId to it.categoryName }

        fun enrichVersionTag(entity: StreamEntity): StreamEntity {
            val catName = categoryNameMap[entity.categoryId].orEmpty()
            val computed = VodGroupingNormalizer.extractVersionTagWithCategory(entity.name, catName)
            val resolvedTag = computed.ifBlank { entity.versionTag }
            return if (resolvedTag != entity.versionTag) entity.copy(versionTag = resolvedTag) else entity
        }

        if (canonicalGroupKey.isBlank()) {
            val dbRep = fallbackStream.id.takeIf { it > 0L }?.let { streamDao.getStreamByDbId(it) }
            return@withContext listOf(enrichVersionTag(dbRep ?: fallbackStream))
        }

        // Lossless Phase 5B/7A lookup: resolve exact Union-Find members via vod_group_members FIRST
        var versions = vodGroupDao?.getMemberStreamsForGroup(playlistId, streamType, canonicalGroupKey).orEmpty()

        if (versions.isEmpty()) {
            // Phase 7A O(1) singleton fast-path: singleton groups omit vod_group_members rows
            val groupRow = vodGroupDao?.getGroupByKey(playlistId, streamType, canonicalGroupKey)
            if (groupRow != null && groupRow.versionCount <= 1 && groupRow.representativeStreamDbId > 0L) {
                val repRow = streamDao.getStreamByDbId(groupRow.representativeStreamDbId)
                if (repRow != null) {
                    return@withContext listOf(enrichVersionTag(repRow))
                }
            }
            versions = streamDao.getVersionsByGroupKey(playlistId, streamType, canonicalGroupKey)
        }

        // Legacy fallback for un-rewritten databases where streams.canonicalGroupKey may be blank:
        // match by tmdbId, clean title, or representativeStreamDbId from vod_catalog_groups.
        if (versions.isEmpty()) {
            val groupRow = vodGroupDao?.getGroupByKey(playlistId, streamType, canonicalGroupKey)
            val tmdbPrefix = "tmdb_${streamType.lowercase(Locale.US)}_"
            val tmdbFromKey = if (canonicalGroupKey.startsWith(tmdbPrefix)) {
                canonicalGroupKey.removePrefix(tmdbPrefix).trim()
            } else {
                ""
            }
            val effectiveTmdbId = fallbackStream.tmdbId.trim().ifBlank { tmdbFromKey }

            if (effectiveTmdbId.isNotBlank()) {
                versions = streamDao.getVersionsByTmdbId(playlistId, streamType, effectiveTmdbId)
            }

            if (versions.isEmpty()) {
                val targetCleanTitle = groupRow?.cleanTitle?.trim()?.ifBlank { null }
                    ?: VodGroupingNormalizer.extractCleanDisplayTitle(fallbackStream.name)
                if (targetCleanTitle.length >= 2) {
                    val candidates = streamDao.getVersionsByTitleLike(playlistId, streamType, targetCleanTitle)
                    val exactKeyMatches = ArrayList<StreamEntity>()
                    val cleanTitleMatches = ArrayList<StreamEntity>()
                    for (candidate in candidates) {
                        val candidateYear = if (candidate.releaseYear > 0) {
                            candidate.releaseYear
                        } else {
                            VodGroupingNormalizer.extractReleaseYear(candidate.name, "")
                        }
                        val computedKey = candidate.canonicalGroupKey.ifBlank {
                            VodGroupingNormalizer.computeCanonicalGroupKey(
                                streamType = streamType,
                                rawName = candidate.name,
                                tmdbId = candidate.tmdbId,
                                releaseYear = candidateYear,
                                streamId = candidate.streamId,
                                posterUrl = candidate.streamIcon
                            )
                        }
                        if (computedKey == canonicalGroupKey) {
                            exactKeyMatches.add(candidate)
                        } else {
                            val candidateClean = VodGroupingNormalizer.extractCleanDisplayTitle(candidate.name)
                            val targetTmdb = effectiveTmdbId.takeIf { it.isNotEmpty() && it != "0" && it.all(Char::isDigit) }.orEmpty()
                            val candidateTmdb = candidate.tmdbId.trim().takeIf { it.isNotEmpty() && it != "0" && it.all(Char::isDigit) }.orEmpty()
                            val tmdbCompatible = targetTmdb.isEmpty() || candidateTmdb.isEmpty() || targetTmdb == candidateTmdb
                            val yearCompatible = fallbackStream.releaseYear > 0 &&
                                candidateYear > 0 &&
                                candidateYear == fallbackStream.releaseYear
                            if (candidateClean.equals(targetCleanTitle, ignoreCase = true) && yearCompatible && tmdbCompatible) {
                                cleanTitleMatches.add(candidate)
                            }
                        }
                    }
                    versions = if (exactKeyMatches.isNotEmpty()) exactKeyMatches else cleanTitleMatches
                }
            }

            if (versions.isEmpty()) {
                val repId = groupRow?.representativeStreamDbId ?: fallbackStream.id
                val repRow = if (repId > 0L) streamDao.getStreamByDbId(repId) else null
                if (repRow != null) {
                    versions = listOf(repRow)
                }
            }
        }

        if (versions.isEmpty()) {
            return@withContext listOf(enrichVersionTag(fallbackStream))
        }
        val preferredLang = getEffectivePreferredVodLanguage()
        versions
            .map { enrichVersionTag(it) }
            .sortedWith(
                compareByDescending<StreamEntity> {
                    VodGroupingNormalizer.scoreVersionPreference(
                        versionTag = it.versionTag,
                        hasPoster = it.streamIcon.isNotBlank(),
                        containerExt = it.containerExtension,
                        ratingNumeric = it.ratingNumeric,
                        rawName = it.name,
                        preferredLanguageCode = preferredLang
                    )
                }.thenBy { it.id }
            )
    }

    fun getPreferredLanguageVod(
        playlistId: Long,
        streamType: String,
        preferredLanguageCode: String = _preferredVodLanguageFlow.value,
        limit: Int = 20
    ): Flow<List<GroupedVodStream>> {
        val safeLimit = limit.coerceAtLeast(1)
        val oversampleLimit = (safeLimit * 6).coerceIn(60, 240)
        val effectiveLang = VodGroupingNormalizer.resolveEffectivePreferredLanguage(preferredLanguageCode)
        return queryGroupsWithFallback(
            playlistId = playlistId,
            streamType = streamType,
            primary = { dao ->
                dao.getTopPopularGroups(
                    playlistId = playlistId,
                    streamType = streamType,
                    limit = oversampleLimit
                )
            },
            fallback = {
                streamDao.getTopRatedDeduplicated(
                    playlistId = playlistId,
                    streamType = streamType,
                    limit = oversampleLimit
                )
            }
        ).map { items ->
            items
                .filter { grouped ->
                    VodGroupingNormalizer.matchesPreferredLanguage(
                        versionTag = grouped.stream.versionTag,
                        rawName = grouped.stream.name,
                        preferredLanguageCode = effectiveLang
                    )
                }
                .sortedWith(
                    compareByDescending<GroupedVodStream> { grouped ->
                        VodGroupingNormalizer.scoreVersionPreference(
                            versionTag = grouped.stream.versionTag,
                            hasPoster = grouped.stream.streamIcon.isNotBlank(),
                            containerExt = grouped.stream.containerExtension,
                            ratingNumeric = grouped.stream.ratingNumeric,
                            rawName = grouped.stream.name,
                            preferredLanguageCode = effectiveLang
                        )
                    }.thenByDescending { it.stream.ratingNumeric }
                )
                .take(safeLimit)
        }
    }

    fun getRecentlyAddedVod(
        playlistId: Long,
        streamType: String,
        limit: Int = 20
    ): Flow<List<GroupedVodStream>> {
        val safeLimit = limit.coerceAtLeast(1)
        return queryGroupsWithFallback(
            playlistId = playlistId,
            streamType = streamType,
            primary = { dao ->
                dao.getRecentlyAddedGroups(
                    playlistId = playlistId,
                    streamType = streamType,
                    limit = safeLimit
                )
            },
            fallback = {
                streamDao.getRecentlyAddedDeduplicated(
                    playlistId = playlistId,
                    streamType = streamType,
                    limit = safeLimit
                )
            }
        )
    }

    fun getTopRatedVod(
        playlistId: Long,
        streamType: String,
        limit: Int = 20
    ): Flow<List<GroupedVodStream>> {
        val safeLimit = limit.coerceAtLeast(1)
        return queryGroupsWithFallback(
            playlistId = playlistId,
            streamType = streamType,
            primary = { dao ->
                dao.getTopPopularGroups(
                    playlistId = playlistId,
                    streamType = streamType,
                    limit = safeLimit
                )
            },
            fallback = {
                streamDao.getTopRatedDeduplicated(
                    playlistId = playlistId,
                    streamType = streamType,
                    limit = safeLimit
                )
            }
        )
    }

    fun getGenreShelfVod(
        playlistId: Long,
        streamType: String,
        genreKeyword: String,
        limit: Int = 20
    ): Flow<List<GroupedVodStream>> {
        val cleanGenre = genreKeyword.trim()
        if (cleanGenre.isEmpty()) return flowOf(emptyList())
        val safeLimit = limit.coerceAtLeast(1)
        return queryGroupsWithFallback(
            playlistId = playlistId,
            streamType = streamType,
            primary = { dao ->
                dao.getGenreShelfGroups(
                    playlistId = playlistId,
                    streamType = streamType,
                    genreKeyword = cleanGenre,
                    limit = safeLimit
                )
            },
            fallback = {
                streamDao.getGenreShelfDeduplicated(
                    playlistId = playlistId,
                    streamType = streamType,
                    genreKeyword = cleanGenre,
                    limit = safeLimit
                )
            }
        )
    }

    fun getPlatformShelfVod(
        playlistId: Long,
        streamType: String,
        platformKeyword: String,
        limit: Int = 24
    ): Flow<List<GroupedVodStream>> {
        val rawKeyword = platformKeyword.trim()
        if (rawKeyword.isEmpty()) return flowOf(emptyList())
        val sqlKeyword = when (rawKeyword.lowercase(Locale.US)) {
            "prime video" -> "Prime"
            "apple tv+" -> "Apple"
            "disney+" -> "Disney"
            else -> rawKeyword
        }
        val safeLimit = limit.coerceAtLeast(1)
        return queryGroupsWithFallback(
            playlistId = playlistId,
            streamType = streamType,
            primary = { dao ->
                dao.getPlatformShelfGroups(
                    playlistId = playlistId,
                    streamType = streamType,
                    platformKeyword = sqlKeyword,
                    limit = safeLimit
                )
            },
            fallback = {
                streamDao.getGenreShelfDeduplicated(
                    playlistId = playlistId,
                    streamType = streamType,
                    genreKeyword = sqlKeyword,
                    limit = safeLimit
                )
            }
        )
    }

    fun observeMovieCollections(
        playlistId: Long,
        limit: Int = 40
    ): Flow<List<VodCollectionEntity>> {
        val dao = vodGroupDao ?: return flowOf(emptyList())
        return dao.observeCollections(playlistId, limit.coerceAtLeast(1))
    }

    fun getCollectionMovies(
        playlistId: Long,
        collectionId: String
    ): Flow<List<GroupedVodStream>> {
        val cleanCollectionId = collectionId.trim()
        if (cleanCollectionId.isEmpty()) return flowOf(emptyList())
        val dao = vodGroupDao ?: return flowOf(emptyList())
        return dao.getGroupsByCollection(playlistId, cleanCollectionId).map { groups ->
            groups.map { it.toGroupedVodStream() }
        }
    }

    fun getCollectionMovieGroups(
        playlistId: Long,
        collectionId: String
    ): Flow<List<VodCatalogGroupEntity>> {
        val cleanCollectionId = collectionId.trim()
        if (cleanCollectionId.isEmpty()) return flowOf(emptyList())
        val dao = vodGroupDao ?: return flowOf(emptyList())
        return dao.getGroupsByCollection(playlistId, cleanCollectionId)
    }

    suspend fun getSimilarVodTitles(
        playlistId: Long,
        streamType: String,
        genreKeyword: String,
        excludeGroupKey: String,
        limit: Int = 15
    ): List<GroupedVodStream> = withContext(Dispatchers.IO) {
        val cleanGenre = genreKeyword.trim()
        if (cleanGenre.isEmpty()) return@withContext emptyList()
        val safeLimit = limit.coerceAtLeast(1)
        val dao = vodGroupDao
        if (dao != null && dao.countGroupsByType(playlistId, streamType) > 0) {
            return@withContext dao.getSimilarGroupsByGenre(
                playlistId = playlistId,
                streamType = streamType,
                genreKeyword = cleanGenre,
                excludeGroupKey = excludeGroupKey,
                limit = safeLimit
            ).map { it.toGroupedVodStream() }
        }
        streamDao.getSimilarTitlesDeduplicated(
            playlistId = playlistId,
            streamType = streamType,
            genreKeyword = cleanGenre,
            excludeGroupKey = excludeGroupKey,
            limit = safeLimit
        ).first()
    }

    fun getCategoryStreamCounts(playlistId: Long, streamType: String): Flow<Map<String, Int>> {
        return streamDao.getCategoryStreamCounts(playlistId, streamType).map { tuples ->
            tuples.associate { it.categoryId to it.streamCount }
        }
    }

    suspend fun countStreamsByType(playlistId: Long, streamType: String): Int = withContext(Dispatchers.IO) {
        streamDao.countStreams(playlistId, streamType)
    }

    /**
     * Extracts canonical recommendation genres (`Action`, `Crime`, `Drama`, `Thriller`,
     * `Sci-Fi`, `Comedy`, `Documentary`) from a stream's raw genre metadata string.
     */
    private fun extractNormalizedRecommendationGenres(rawGenres: String): List<String> {
        if (rawGenres.isBlank()) return emptyList()
        val found = LinkedHashSet<String>()
        val tokens = rawGenres.split(Regex("[,/|•&;]+"))
        for (token in tokens) {
            val lower = token.trim().lowercase(Locale.US)
            if (lower.isEmpty()) continue
            if (lower.contains("action")) found.add("Action")
            if (lower.contains("crime")) found.add("Crime")
            if (lower.contains("drama")) found.add("Drama")
            if (lower.contains("thriller")) found.add("Thriller")
            if (lower.contains("sci-fi") || lower.contains("scifi") || lower.contains("sci fi") || lower.contains("science fiction")) {
                found.add("Sci-Fi")
            }
            if (lower.contains("comedy") || lower.contains("comed")) found.add("Comedy")
            if (lower.contains("documentary") || lower.contains("docu")) found.add("Documentary")
        }
        return found.toList()
    }

    /**
     * Generates personalized VOD/Series recommendations strictly from the normalized genres
     * (`Action`, `Crime`, `Drama`, `Thriller`, `Sci-Fi`, `Comedy`, `Documentary`) of the user's
     * real watch history and favorites of the same [streamType]. Never matches raw broad
     * `categoryId`s and never fabricates items when no genre signals exist.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun getRecommendedVodForUser(
        playlistId: Long,
        streamType: String,
        limit: Int = 20
    ): Flow<List<GroupedVodStream>> {
        val safeLimit = limit.coerceAtLeast(1)
        val watchedFlow = streamDao.getRecentlyWatched(playlistId)
            .map { list -> list.filter { it.streamType == streamType } }
        val favoritesFlow = streamDao.getFavoriteStreamsByType(playlistId, streamType)

        return combine(watchedFlow, favoritesFlow) { watched, favorites ->
            watched + favorites
        }.flatMapLatest { signals ->
            if (signals.isEmpty()) {
                flowOf(emptyList())
            } else {
                val normalizedGenres = signals
                    .flatMap { stream -> extractNormalizedRecommendationGenres(stream.genres) }
                    .groupingBy { it }
                    .eachCount()
                    .entries
                    .sortedByDescending { it.value }
                    .take(4)
                    .map { it.key }

                if (normalizedGenres.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    val dao = vodGroupDao
                    val useIndexed = dao != null && withContext(Dispatchers.IO) {
                        dao.countGroupsByType(playlistId, streamType) > 0
                    }
                    if (useIndexed) {
                        val indexedDao = dao!!
                        val excludeIds = signals.map { it.streamId }.distinct()
                        val excludeIdSet = excludeIds.toHashSet()
                        val excludeGroupKeys = signals
                            .mapNotNull { it.canonicalGroupKey.takeIf(String::isNotBlank) }
                            .toHashSet()

                        val byGenre = withContext(Dispatchers.IO) {
                            indexedDao.getRecommendedGroupsByGenre(
                                playlistId = playlistId,
                                streamType = streamType,
                                genreKeywords = normalizedGenres,
                                excludeStreamIds = excludeIds,
                                limit = safeLimit
                            )
                        }
                        val filtered = byGenre
                            .filter { g ->
                                g.groupKey !in excludeGroupKeys &&
                                    g.representativeStreamId !in excludeIdSet
                            }
                            .take(safeLimit)
                            .map { it.toGroupedVodStream() }
                        flowOf(filtered)
                    } else {
                        streamDao.getRecommendedByCategoriesOrGenres(
                            playlistId = playlistId,
                            streamType = streamType,
                            categoryIds = listOf("__NO_CATEGORY_SIGNAL__"),
                            genreKeyword = normalizedGenres.first(),
                            limit = safeLimit
                        )
                    }
                }
            }
        }
    }

    fun searchLiveChannels(
        playlistId: Long,
        query: String,
        categoryId: String?,
        limit: Int = DEFAULT_PAGE_SIZE
    ): Flow<List<StreamEntity>> {
        return queryStreamsFast(playlistId, "live", categoryId, query, limit = limit)
    }

    private fun searchMaterializedVodAsStreams(
        playlistId: Long,
        streamType: String,
        query: String,
        limit: Int = 80
    ): Flow<List<StreamEntity>> {
        val normalizedType = streamType.trim().lowercase(Locale.US)
        return queryDeduplicatedVodStreams(
            playlistId = playlistId,
            streamType = normalizedType,
            categoryId = null,
            query = query,
            limit = limit
        ).map { groupedList ->
            withContext(Dispatchers.IO) {
                groupedList.map { grouped ->
                    val base = grouped.stream
                    val materializedKey = base.canonicalGroupKey.ifBlank {
                        TitleIdentityEngine.computeCanonicalTitleKey(
                            streamType = normalizedType,
                            rawName = base.name,
                            tmdbId = base.tmdbId,
                            releaseYear = base.releaseYear,
                            streamId = base.streamId,
                            posterUrl = base.streamIcon
                        )
                    }
                    val hydrated = if (base.id > 0L) streamDao.getStreamByDbId(base.id) else null
                    if (hydrated != null) {
                        hydrated.copy(canonicalGroupKey = materializedKey)
                    } else {
                        base.copy(canonicalGroupKey = materializedKey)
                    }
                }
            }
        }
    }

    fun searchAllStreams(playlistId: Long, query: String, streamType: String?): Flow<List<StreamEntity>> {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return flowOf(emptyList())
        return when (streamType?.trim()?.lowercase(Locale.US)) {
            "live" -> queryStreamsFast(playlistId, "live", null, cleanQuery)
            "movie" -> searchMaterializedVodAsStreams(playlistId, "movie", cleanQuery)
            "series" -> searchMaterializedVodAsStreams(playlistId, "series", cleanQuery)
            else -> {
                val liveFlow = queryStreamsFast(playlistId, "live", null, cleanQuery, limit = 60)
                val movieFlow = searchMaterializedVodAsStreams(playlistId, "movie", cleanQuery, limit = 60)
                val seriesFlow = searchMaterializedVodAsStreams(playlistId, "series", cleanQuery, limit = 60)
                combine(liveFlow, movieFlow, seriesFlow) { live, movies, series ->
                    live + movies + series
                }
            }
        }
    }

    /**
     * Resolves the canonical materialized `vod_catalog_groups.groupKey` (`titleKey`) for a VOD
     * [StreamEntity] so details navigation and `title_user_state` dual-writes hit canonical keys.
     */
    suspend fun resolveCanonicalTitleKeyForStream(stream: StreamEntity): String = withContext(Dispatchers.IO) {
        val cleanType = stream.streamType.trim().lowercase(Locale.US)
        if (cleanType != "movie" && cleanType != "series") return@withContext stream.canonicalGroupKey

        if (stream.canonicalGroupKey.isNotBlank()) {
            val matchedGroup = vodGroupDao?.getGroupByKey(stream.playlistId, cleanType, stream.canonicalGroupKey)
            if (matchedGroup != null) {
                return@withContext matchedGroup.groupKey
            }
        }

        val computed = TitleIdentityEngine.computeCanonicalTitleKey(
            streamType = cleanType,
            rawName = stream.name,
            tmdbId = stream.tmdbId,
            releaseYear = stream.releaseYear,
            streamId = stream.streamId,
            posterUrl = stream.streamIcon
        )
        val computedGroup = vodGroupDao?.getGroupByKey(stream.playlistId, cleanType, computed)
        if (computedGroup != null) {
            return@withContext computedGroup.groupKey
        }
        stream.canonicalGroupKey.ifBlank { computed }
    }

    fun getStreamsByCategory(
        playlistId: Long,
        type: String,
        categoryId: String,
        limit: Int = DEFAULT_PAGE_SIZE
    ): Flow<List<StreamEntity>> {
        return streamDao.getStreamsByCategoryFast(playlistId, type, categoryId, limit = limit.coerceAtLeast(1))
    }

    suspend fun getStreamsByCategoryOnce(playlistId: Long, type: String, categoryId: String): List<StreamEntity> {
        return streamDao.getStreamsByCategoryOnce(playlistId, type, categoryId)
    }

    fun getFavoriteStreams(playlistId: Long): Flow<List<StreamEntity>> {
        return streamDao.getFavoriteStreams(playlistId)
    }

    fun getRecentlyWatched(playlistId: Long): Flow<List<StreamEntity>> {
        return streamDao.getRecentlyWatched(playlistId)
    }

    suspend fun toggleFavorite(streamId: Long, isFavorite: Boolean) {
        streamDao.toggleFavorite(streamId, isFavorite)
        val stream = streamDao.getStreamByDbId(streamId)
        if (stream != null && stream.streamId > 0L) {
            val cleanWireType = stream.streamType.trim().lowercase(Locale.ROOT).ifBlank { "live" }
            val deltaPayload = JSONObject()
                .put("streamId", stream.streamId)
                .put("streamType", stream.streamType)
                .toString()
            runCatching {
                onLocalSyncDeltaEvent?.invoke(
                    "FAVORITE",
                    "fav:$cleanWireType:${stream.streamId}",
                    deltaPayload,
                    !isFavorite
                )
            }
        }
        val userStateDao = database?.titleUserStateDao() ?: return
        if (stream == null) return
        val cleanType = stream.streamType.trim().lowercase(Locale.US)
        if (cleanType != "movie" && cleanType != "series") return

        val titleKey = resolveCanonicalTitleKeyForStream(stream)
        if (titleKey.isBlank()) return
        val now = System.currentTimeMillis()
        val existing = userStateDao.getState(stream.playlistId, cleanType, titleKey, 0, 0)
        userStateDao.upsert(
            TitleUserStateEntity(
                playlistId = stream.playlistId,
                streamType = cleanType,
                titleKey = titleKey,
                seasonNumber = 0,
                episodeNumber = 0,
                isFavorite = isFavorite,
                lastPositionMs = existing?.lastPositionMs ?: stream.lastPositionMs,
                durationMs = existing?.durationMs ?: 0L,
                watchHistoryTimestamp = existing?.watchHistoryTimestamp ?: stream.watchHistoryTimestamp,
                lastPlayedStreamId = existing?.lastPlayedStreamId?.takeIf { it > 0L } ?: stream.streamId,
                updatedAtMs = now
            )
        )
    }

    suspend fun updateWatchHistory(streamId: Long) {
        val now = System.currentTimeMillis()
        streamDao.updateWatchHistory(streamId, now)
        val userStateDao = database?.titleUserStateDao() ?: return
        val stream = streamDao.getStreamByDbId(streamId) ?: return
        val cleanType = stream.streamType.trim().lowercase(Locale.US)
        if (cleanType != "movie" && cleanType != "series") return

        val titleKey = resolveCanonicalTitleKeyForStream(stream)
        if (titleKey.isBlank()) return
        val existing = userStateDao.getState(stream.playlistId, cleanType, titleKey, 0, 0)
        userStateDao.upsert(
            TitleUserStateEntity(
                playlistId = stream.playlistId,
                streamType = cleanType,
                titleKey = titleKey,
                seasonNumber = 0,
                episodeNumber = 0,
                isFavorite = existing?.isFavorite ?: stream.isFavorite,
                lastPositionMs = maxOf(existing?.lastPositionMs ?: 0L, stream.lastPositionMs),
                durationMs = existing?.durationMs ?: 0L,
                watchHistoryTimestamp = now,
                lastPlayedStreamId = stream.streamId,
                updatedAtMs = now
            )
        )
    }

    internal fun isPlaybackConsideredFinished(positionMs: Long, durationMs: Long): Boolean {
        return durationMs >= 60_000L && positionMs >= (durationMs * 0.92).toLong()
    }

    suspend fun updatePlaybackPosition(
        streamId: Long,
        positionMs: Long,
        durationMs: Long = 0L
    ) {
        if (streamId <= 0L) return
        val clampedPos = positionMs.coerceAtLeast(0L)
        val clampedDur = durationMs.coerceAtLeast(0L)
        val stream = streamDao.getStreamByDbId(streamId)
        val cleanType = stream?.streamType?.trim()?.lowercase(Locale.US).orEmpty()

        if (stream != null && (cleanType == "movie" || cleanType == "series") &&
            isPlaybackConsideredFinished(clampedPos, clampedDur)
        ) {
            removeFromContinueWatching(stream)
            return
        }

        val now = System.currentTimeMillis()
        streamDao.updatePlaybackPosition(streamId, clampedPos, now)

        val userStateDao = database?.titleUserStateDao() ?: return
        if (stream == null || (cleanType != "movie" && cleanType != "series")) return

        val titleKey = resolveCanonicalTitleKeyForStream(stream)
        if (titleKey.isBlank()) return
        val existing = userStateDao.getState(stream.playlistId, cleanType, titleKey, 0, 0)
        val effectiveDuration = if (clampedDur > 0L) clampedDur else (existing?.durationMs ?: 0L)
        userStateDao.upsert(
            TitleUserStateEntity(
                playlistId = stream.playlistId,
                streamType = cleanType,
                titleKey = titleKey,
                seasonNumber = 0,
                episodeNumber = 0,
                isFavorite = existing?.isFavorite ?: stream.isFavorite,
                lastPositionMs = clampedPos,
                durationMs = effectiveDuration,
                watchHistoryTimestamp = now,
                lastPlayedStreamId = stream.streamId,
                updatedAtMs = now
            )
        )
    }

    suspend fun removeFromContinueWatching(stream: StreamEntity, emitSyncDelta: Boolean = true) {
        if (stream.id > 0L) {
            streamDao.clearWatchHistoryForStream(stream.id)
        }
        val cleanType = stream.streamType.trim().lowercase(Locale.US)
        if (stream.canonicalGroupKey.isNotBlank() && (cleanType == "movie" || cleanType == "series")) {
            streamDao.clearWatchHistoryForCanonicalGroup(stream.playlistId, cleanType, stream.canonicalGroupKey)
        }
        if (cleanType == "movie" || cleanType == "series") {
            val titleKey = resolveCanonicalTitleKeyForStream(stream)
            if (titleKey.isNotBlank()) {
                database?.titleUserStateDao()?.clearWatchProgress(stream.playlistId, cleanType, titleKey)
            }
        }
        if (emitSyncDelta && stream.streamId > 0L) {
            val wireType = stream.streamType.trim().lowercase(Locale.ROOT).ifBlank { "movie" }
            val recordKey = "resume:$wireType:${stream.streamId}"
            lastWatchDeltaEmitMsByKey.remove(recordKey)
            val deltaPayload = JSONObject()
                .put("streamId", stream.streamId)
                .put("streamType", stream.streamType)
                .put("positionMs", 0L)
                .toString()
            runCatching {
                onLocalSyncDeltaEvent?.invoke("RESUME", recordKey, deltaPayload, true)
            }
        }
    }

    suspend fun removeFromRecentlyWatched(streamId: Long) {
        if (streamId > 0L) {
            streamDao.clearWatchHistoryForStream(streamId)
        }
    }

    suspend fun clearRecentlyWatchedLive(playlistId: Long) {
        if (playlistId > 0L) {
            streamDao.clearLiveWatchHistoryForPlaylist(playlistId)
        }
    }

    fun buildPlaybackProgressKey(playlistId: Long, streamId: Long, streamType: String): String {
        val cleanType = streamType.trim().lowercase(Locale.ROOT).ifBlank { "vod" }
        return "$playlistId:$cleanType:$streamId"
    }

    /**
     * Persists a 5-second VOD/episode playback progress tick into the dedicated `playback_progress`
     * table AND dual-writes movie progress into `title_user_state` (ADR-010) so progress survives
     * provider streamId re-numbering and language switching without mutating `streams`.
     */
    suspend fun savePlaybackProgressTick(
        playlistId: Long,
        streamId: Long,
        streamType: String,
        positionMs: Long,
        durationMs: Long,
        nowMs: Long = System.currentTimeMillis(),
        emitSyncDelta: Boolean = true
    ) {
        if (playlistId <= 0L || streamId <= 0L) return
        val normalizedType = streamType.trim().lowercase(Locale.ROOT).ifBlank { "vod" }
        val clampedPos = positionMs.coerceAtLeast(0L)
        val clampedDur = durationMs.coerceAtLeast(0L)
        val key = buildPlaybackProgressKey(playlistId, streamId, normalizedType)
        database?.playbackProgressDao()?.upsert(
            PlaybackProgressEntity(
                progressKey = key,
                playlistId = playlistId,
                streamId = streamId,
                streamType = normalizedType,
                positionMs = clampedPos,
                durationMs = clampedDur,
                updatedAtMs = nowMs
            )
        )

        if (emitSyncDelta) {
            val isCompleted = isPlaybackConsideredFinished(clampedPos, clampedDur)
            val deltaKey = "resume:$normalizedType:$streamId"
            val lastEmitMs = lastWatchDeltaEmitMsByKey[deltaKey]
            val shouldEmit = isCompleted ||
                clampedPos == 0L ||
                lastEmitMs == null ||
                (nowMs - lastEmitMs) >= 30_000L
            if (shouldEmit) {
                lastWatchDeltaEmitMsByKey[deltaKey] = nowMs
                val payload = JSONObject()
                    .put("streamId", streamId)
                    .put("streamType", normalizedType)
                    .put("positionMs", clampedPos)
                    .put("durationMs", clampedDur)
                    .put("isCompleted", isCompleted)
                if (normalizedType.equals("series", ignoreCase = true)) {
                    payload.put("episodeId", streamId)
                }
                runCatching {
                    onLocalSyncDeltaEvent?.invoke("RESUME", deltaKey, payload.toString(), false)
                }
            }
        }

        if (normalizedType == "movie" || normalizedType == "vod") {
            val userStateDao = database?.titleUserStateDao() ?: return
            val stream = streamDao.getStreamByProviderId(playlistId, streamId) ?: return
            val titleKey = resolveCanonicalTitleKeyForStream(stream)
            if (titleKey.isNotBlank()) {
                val existing = userStateDao.getState(playlistId, "movie", titleKey, 0, 0)
                userStateDao.upsert(
                    TitleUserStateEntity(
                        playlistId = playlistId,
                        streamType = "movie",
                        titleKey = titleKey,
                        seasonNumber = 0,
                        episodeNumber = 0,
                        isFavorite = existing?.isFavorite ?: stream.isFavorite,
                        lastPositionMs = clampedPos,
                        durationMs = if (clampedDur > 0L) clampedDur else (existing?.durationMs ?: 0L),
                        watchHistoryTimestamp = nowMs,
                        lastPlayedStreamId = streamId,
                        updatedAtMs = nowMs
                    )
                )
            }
        }
    }

    /**
     * Reads saved playback progress from the dedicated `playback_progress` table first, falling
     * back to SharedPreferences (for series episodes), legacy `StreamEntity.lastPositionMs`, and
     * canonical `title_user_state` read-through (surviving provider streamId re-numbering).
     */
    suspend fun getSavedPlaybackProgressMs(
        playlistId: Long,
        streamId: Long,
        streamType: String
    ): Long {
        if (playlistId <= 0L || streamId <= 0L) return 0L
        val normalizedType = streamType.trim().lowercase(Locale.ROOT).ifBlank { "vod" }
        val key = buildPlaybackProgressKey(playlistId, streamId, normalizedType)
        val fromDedicatedTable = database?.playbackProgressDao()?.getByKey(key)?.positionMs ?: 0L
        if (fromDedicatedTable > 0L) return fromDedicatedTable

        if (normalizedType == "series") {
            val fromEpisodePrefs = getEpisodePositionMs(playlistId, streamId)
            if (fromEpisodePrefs > 0L) return fromEpisodePrefs
        }
        val stream = streamDao.getStreamByProviderId(playlistId, streamId)
        val fromLegacyColumn = stream?.lastPositionMs ?: 0L
        if (fromLegacyColumn > 0L) return fromLegacyColumn

        if (stream != null && (normalizedType == "movie" || normalizedType == "vod")) {
            val titleKey = resolveCanonicalTitleKeyForStream(stream)
            if (titleKey.isNotBlank()) {
                val fromTitleState = database?.titleUserStateDao()
                    ?.getState(playlistId, "movie", titleKey, 0, 0)
                    ?.lastPositionMs ?: 0L
                if (fromTitleState > 0L) return fromTitleState
            }
        }
        return 0L
    }

    suspend fun getTitleUserState(
        playlistId: Long,
        streamType: String,
        titleKey: String,
        seasonNumber: Int = 0,
        episodeNumber: Int = 0
    ): TitleUserStateEntity? {
        val cleanType = streamType.trim().lowercase(Locale.US)
        if (playlistId <= 0L || titleKey.isBlank()) return null
        return database?.titleUserStateDao()?.getState(
            playlistId = playlistId,
            streamType = cleanType,
            titleKey = titleKey,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber
        )
    }

    /**
     * Dual-writes series episode playback resume to BOTH `title_user_state` (keyed by show
     * `titleKey + seasonNumber + episodeNumber`, surviving EN <-> AR version switches) AND
     * legacy episode SharedPreferences.
     */
    suspend fun saveEpisodeResume(
        playlistId: Long,
        showTitleKey: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long,
        positionMs: Long,
        durationMs: Long = 0L,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (playlistId <= 0L) return
        val clampedPos = positionMs.coerceAtLeast(0L)
        val clampedDur = durationMs.coerceAtLeast(0L)

        if (episodeId > 0L) {
            saveEpisodePositionMs(playlistId, episodeId, clampedPos, clampedDur)
        }

        val cleanKey = showTitleKey.trim()
        val safeSeason = seasonNumber.coerceAtLeast(1)
        val safeEpisode = episodeNumber.coerceAtLeast(1)
        val userStateDao = database?.titleUserStateDao()
        if (userStateDao != null && cleanKey.isNotEmpty()) {
            val existing = userStateDao.getState(
                playlistId = playlistId,
                streamType = "series",
                titleKey = cleanKey,
                seasonNumber = safeSeason,
                episodeNumber = safeEpisode
            )
            val effectiveDur = if (clampedDur > 0L) clampedDur else (existing?.durationMs ?: 0L)
            userStateDao.upsert(
                TitleUserStateEntity(
                    playlistId = playlistId,
                    streamType = "series",
                    titleKey = cleanKey,
                    seasonNumber = safeSeason,
                    episodeNumber = safeEpisode,
                    isFavorite = existing?.isFavorite ?: false,
                    lastPositionMs = clampedPos,
                    durationMs = effectiveDur,
                    watchHistoryTimestamp = nowMs,
                    lastPlayedStreamId = episodeId,
                    updatedAtMs = nowMs
                )
            )
        }
    }

    /**
     * Reads series episode resume position from `title_user_state` first (so switching between
     * EN and AR versions of the same show preserves exact S/E resume position), falling back to
     * legacy episode SharedPreferences when not yet migrated.
     */
    suspend fun getEpisodeResumeForShow(
        playlistId: Long,
        showTitleKey: String,
        seasonNumber: Int,
        episodeNumber: Int,
        fallbackEpisodeId: Long = 0L
    ): EpisodeResumeInfo? {
        val cleanKey = showTitleKey.trim()
        val userStateDao = database?.titleUserStateDao()
        if (userStateDao != null && playlistId > 0L && cleanKey.isNotEmpty() && seasonNumber > 0 && episodeNumber > 0) {
            val state = userStateDao.getState(
                playlistId = playlistId,
                streamType = "series",
                titleKey = cleanKey,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber
            )
            if (state != null && state.lastPositionMs > 0L) {
                return EpisodeResumeInfo(
                    positionMs = state.lastPositionMs,
                    durationMs = state.durationMs,
                    updatedAtMs = state.updatedAtMs
                )
            }
        }
        return if (fallbackEpisodeId > 0L) {
            getEpisodeResumeInfo(playlistId, fallbackEpisodeId)
        } else {
            null
        }
    }

    suspend fun getEpisodeStatesForShow(
        playlistId: Long,
        showTitleKey: String
    ): Map<Pair<Int, Int>, EpisodeResumeInfo> {
        val cleanKey = showTitleKey.trim()
        val userStateDao = database?.titleUserStateDao() ?: return emptyMap()
        if (playlistId <= 0L || cleanKey.isEmpty()) return emptyMap()
        val rows = userStateDao.getEpisodeStatesForShow(playlistId, cleanKey)
        val result = LinkedHashMap<Pair<Int, Int>, EpisodeResumeInfo>(rows.size)
        for (row in rows) {
            if (row.lastPositionMs > 0L) {
                result[row.seasonNumber to row.episodeNumber] = EpisodeResumeInfo(
                    positionMs = row.lastPositionMs,
                    durationMs = row.durationMs,
                    updatedAtMs = row.updatedAtMs
                )
            }
        }
        return result
    }

    /**
     * Background backfill helper carrying existing `streams.isFavorite`, `streams.lastPositionMs`,
     * and `playback_progress` rows into `title_user_state` without blocking Room migration.
     */
    suspend fun backfillTitleUserStateIfNeeded(playlistId: Long): Int = withContext(Dispatchers.IO) {
        if (playlistId <= 0L) return@withContext 0
        var totalUpserted = 0
        totalUpserted += snapshotVodUserStateToTitleStore(playlistId, "movie")
        totalUpserted += snapshotVodUserStateToTitleStore(playlistId, "series")
        totalUpserted
    }

    private suspend fun snapshotVodUserStateToTitleStore(
        playlistId: Long,
        streamType: String
    ): Int {
        val userStateDao = database?.titleUserStateDao() ?: return 0
        val cleanType = streamType.trim().lowercase(Locale.US)
        if (cleanType != "movie" && cleanType != "series") return 0

        val mergedByKey = LinkedHashMap<String, TitleUserStateEntity>()
        val now = System.currentTimeMillis()

        suspend fun mergeStreamState(
            stream: StreamEntity,
            isFavorite: Boolean,
            positionMs: Long,
            durationMs: Long,
            watchTs: Long
        ) {
            val titleKey = resolveCanonicalTitleKeyForStream(stream)
            if (titleKey.isBlank()) return
            val existingInDb = mergedByKey[titleKey]
                ?: userStateDao.getState(playlistId, cleanType, titleKey, 0, 0)
            val combinedFav = isFavorite || (existingInDb?.isFavorite == true) || stream.isFavorite
            val combinedPos = maxOf(positionMs, existingInDb?.lastPositionMs ?: 0L, stream.lastPositionMs)
            val combinedDur = maxOf(durationMs, existingInDb?.durationMs ?: 0L)
            val combinedTs = maxOf(watchTs, existingInDb?.watchHistoryTimestamp ?: 0L, stream.watchHistoryTimestamp)
            if (!combinedFav && combinedPos <= 0L && combinedTs <= 0L) return
            mergedByKey[titleKey] = TitleUserStateEntity(
                playlistId = playlistId,
                streamType = cleanType,
                titleKey = titleKey,
                seasonNumber = 0,
                episodeNumber = 0,
                isFavorite = combinedFav,
                lastPositionMs = combinedPos,
                durationMs = combinedDur,
                watchHistoryTimestamp = combinedTs,
                lastPlayedStreamId = stream.streamId,
                updatedAtMs = maxOf(existingInDb?.updatedAtMs ?: 0L, now)
            )
        }

        val favStreams = streamDao.getFavoriteStreamsByType(playlistId, cleanType).first()
        for (s in favStreams) {
            mergeStreamState(s, isFavorite = true, positionMs = s.lastPositionMs, durationMs = 0L, watchTs = s.watchHistoryTimestamp)
        }

        val savedPositions = streamDao.getSavedStreamPositions(playlistId, cleanType)
        for (pos in savedPositions) {
            val stream = streamDao.getStreamByProviderId(playlistId, pos.streamId) ?: continue
            mergeStreamState(
                stream = stream,
                isFavorite = stream.isFavorite,
                positionMs = pos.lastPositionMs,
                durationMs = 0L,
                watchTs = pos.watchHistoryTimestamp
            )
        }

        val progressDao = database?.playbackProgressDao()
        if (progressDao != null && cleanType == "movie") {
            val progressRows = progressDao.getByPlaylist(playlistId).filter {
                val t = it.streamType.trim().lowercase(Locale.US)
                t == "movie" || t == "vod"
            }
            for (prog in progressRows) {
                if (prog.positionMs <= 0L) continue
                val stream = streamDao.getStreamByProviderId(playlistId, prog.streamId) ?: continue
                mergeStreamState(
                    stream = stream,
                    isFavorite = stream.isFavorite,
                    positionMs = prog.positionMs,
                    durationMs = prog.durationMs,
                    watchTs = prog.updatedAtMs
                )
            }
        }

        if (mergedByKey.isNotEmpty()) {
            userStateDao.upsertAll(mergedByKey.values.toList())
        }
        return mergedByKey.size
    }

    private suspend fun resolveCurrentStreamsForTitleKey(
        playlistId: Long,
        streamType: String,
        titleKey: String
    ): List<StreamEntity> {
        val byId = LinkedHashMap<Long, StreamEntity>()
        val members = vodGroupDao?.getMemberStreamsForGroup(playlistId, streamType, titleKey).orEmpty()
        for (m in members) {
            byId[m.id] = m
        }
        if (byId.isEmpty()) {
            val groupRow = vodGroupDao?.getGroupByKey(playlistId, streamType, titleKey)
            if (groupRow != null && groupRow.representativeStreamDbId > 0L) {
                val rep = streamDao.getStreamByDbId(groupRow.representativeStreamDbId)
                if (rep != null) {
                    byId[rep.id] = rep
                }
            }
        }
        if (byId.isEmpty()) {
            val byKey = streamDao.getVersionsByGroupKey(playlistId, streamType, titleKey)
            for (s in byKey) {
                byId[s.id] = s
            }
        }
        return byId.values.toList()
    }

    private suspend fun hydrateStreamUserStateFromTitleState(
        playlistId: Long,
        streamType: String
    ) {
        val userStateDao = database?.titleUserStateDao() ?: return
        val cleanType = streamType.trim().lowercase(Locale.US)
        if (cleanType != "movie" && cleanType != "series") return

        val favKeys = userStateDao.getFavoriteTitleKeys(playlistId, cleanType)
        if (favKeys.isNotEmpty()) {
            val favProviderIds = LinkedHashSet<Long>()
            for (titleKey in favKeys) {
                val streams = resolveCurrentStreamsForTitleKey(playlistId, cleanType, titleKey)
                for (s in streams) {
                    if (!s.isFavorite) {
                        favProviderIds.add(s.streamId)
                    }
                }
            }
            if (favProviderIds.isNotEmpty()) {
                for (chunk in favProviderIds.chunked(500)) {
                    streamDao.restoreFavorites(playlistId, cleanType, chunk)
                }
            }
        }

        val recentStates = userStateDao.getRecentWatchStates(playlistId, cleanType, limit = 500)
        val progressDao = database?.playbackProgressDao()
        for (state in recentStates) {
            if (state.seasonNumber != 0 || state.episodeNumber != 0) continue
            if (state.lastPositionMs <= 0L && state.watchHistoryTimestamp <= 0L) continue
            val streams = resolveCurrentStreamsForTitleKey(playlistId, cleanType, state.titleKey)
            for (s in streams) {
                if (s.lastPositionMs < state.lastPositionMs || s.watchHistoryTimestamp < state.watchHistoryTimestamp) {
                    streamDao.restoreStreamPosition(
                        playlistId = playlistId,
                        type = cleanType,
                        streamId = s.streamId,
                        lastPositionMs = maxOf(s.lastPositionMs, state.lastPositionMs),
                        watchHistoryTimestamp = maxOf(s.watchHistoryTimestamp, state.watchHistoryTimestamp)
                    )
                }
                if (progressDao != null && cleanType == "movie" && state.lastPositionMs > 0L) {
                    val movieKey = buildPlaybackProgressKey(playlistId, s.streamId, "movie")
                    val existingProg = progressDao.getByKey(movieKey)
                    if (existingProg == null || existingProg.positionMs < state.lastPositionMs) {
                        progressDao.upsert(
                            PlaybackProgressEntity(
                                progressKey = movieKey,
                                playlistId = playlistId,
                                streamId = s.streamId,
                                streamType = "movie",
                                positionMs = state.lastPositionMs,
                                durationMs = state.durationMs,
                                updatedAtMs = state.updatedAtMs
                            )
                        )
                    }
                }
            }
        }
    }

    // Per-Episode Playback Resume Tracking keyed by "${playlistId}_ep_${episodeId}"
    val episodeResumeMap: StateFlow<Map<String, EpisodeResumeInfo>> = _episodeResumeStateFlow.asStateFlow()

    fun buildEpisodeResumeKey(playlistId: Long, episodeId: Long): String {
        return "${playlistId}_ep_${episodeId}"
    }

    fun getEpisodeResumeInfo(playlistId: Long, episodeId: Long): EpisodeResumeInfo? {
        val key = buildEpisodeResumeKey(playlistId, episodeId)
        episodeResumeCache[key]?.let { return it }
        val prefs = episodePrefs ?: return null
        val savedPos = prefs.getLong("${key}_pos", 0L)
        if (savedPos <= 0L) return null
        val savedDur = prefs.getLong("${key}_dur", 0L)
        val savedAt = prefs.getLong("${key}_ts", 0L)
        val info = EpisodeResumeInfo(positionMs = savedPos, durationMs = savedDur, updatedAtMs = savedAt)
        episodeResumeCache[key] = info
        _episodeResumeStateFlow.value = episodeResumeCache.toMap()
        return info
    }

    fun getEpisodePositionMs(playlistId: Long, episodeId: Long): Long {
        return getEpisodeResumeInfo(playlistId, episodeId)?.positionMs ?: 0L
    }

    fun getEpisodeDurationMs(playlistId: Long, episodeId: Long): Long {
        return getEpisodeResumeInfo(playlistId, episodeId)?.durationMs ?: 0L
    }

    fun saveEpisodePositionMs(
        playlistId: Long,
        episodeId: Long,
        positionMs: Long,
        durationMs: Long = 0L
    ) {
        val key = buildEpisodeResumeKey(playlistId, episodeId)
        val clampedPos = positionMs.coerceAtLeast(0L)
        val existingDur = episodeResumeCache[key]?.durationMs ?: episodePrefs?.getLong("${key}_dur", 0L) ?: 0L
        val effectiveDur = if (durationMs > 0L) durationMs else existingDur
        val now = System.currentTimeMillis()
        val info = EpisodeResumeInfo(
            positionMs = clampedPos,
            durationMs = effectiveDur,
            updatedAtMs = now
        )
        episodeResumeCache[key] = info
        _episodeResumeStateFlow.value = episodeResumeCache.toMap()
        episodePrefs?.edit()
            ?.putLong("${key}_pos", clampedPos)
            ?.putLong("${key}_dur", effectiveDur)
            ?.putLong("${key}_ts", now)
            ?.apply()
    }

    fun clearEpisodePositionsForPlaylist(playlistId: Long) {
        val prefix = "${playlistId}_ep_"
        val keysToRemove = episodeResumeCache.keys.filter { it.startsWith(prefix) }
        keysToRemove.forEach { episodeResumeCache.remove(it) }
        _episodeResumeStateFlow.value = episodeResumeCache.toMap()
        episodePrefs?.let { prefs ->
            val editor = prefs.edit()
            prefs.all.keys.filter { it.startsWith(prefix) }.forEach { editor.remove(it) }
            editor.apply()
        }
    }

    suspend fun getSiblingLiveChannels(playlistId: Long, categoryId: String): List<StreamEntity> {
        return streamDao.getSiblingLiveChannels(playlistId, categoryId)
    }

    suspend fun getStreamById(id: Long): StreamEntity? {
        return streamDao.getStreamById(id)
    }

    // EPG
    fun getUpcomingEpg(playlistId: Long, streamId: Long): Flow<List<EpgProgramEntity>> {
        val now = System.currentTimeMillis() / 1000
        return epgDao.getUpcomingPrograms(playlistId, streamId, now)
    }

    suspend fun getCurrentEpg(playlistId: Long, streamId: Long): EpgProgramEntity? {
        val now = System.currentTimeMillis() / 1000
        return epgDao.getCurrentProgram(playlistId, streamId, now)
    }

    suspend fun getCatchupEpg(playlistId: Long, streamId: Long): List<EpgProgramEntity> {
        val now = System.currentTimeMillis() / 1000
        return epgDao.getCatchupPrograms(playlistId, streamId, now)
    }

    suspend fun refreshEpgForStream(playlist: PlaylistEntity, streamId: Long) {
        if (IptvSourcePolicy.isM3uPlaylist(playlist)) return
        val epgList = xtreamClient.fetchShortEpg(
            serverUrl = playlist.serverUrl,
            username = playlist.username,
            password = SecurityManager.decryptCredential(playlist.password),
            streamId = streamId,
            playlistId = playlist.id
        )
        if (epgList.isNotEmpty()) {
            epgDao.insertEpgPrograms(epgList)
        }
    }

    suspend fun fetchSeriesDetails(
        playlist: PlaylistEntity,
        seriesStream: StreamEntity
    ): SeriesDetails {
        if (IptvSourcePolicy.isM3uPlaylist(playlist)) {
            return withContext(Dispatchers.IO) {
                val rawEpisodes = if (seriesStream.seriesParentKey.isNotBlank()) {
                    streamDao.getSeriesEpisodesByParentKey(playlist.id, seriesStream.seriesParentKey)
                } else {
                    emptyList()
                }.ifEmpty { listOf(seriesStream) }

                val grouped = rawEpisodes.groupBy { ep -> ep.seasonNumber.takeIf { it > 0 } ?: 1 }
                val seasons = grouped.entries
                    .sortedBy { it.key }
                    .map { (seasonNum, seasonStreams) ->
                        val episodes = seasonStreams.mapIndexed { idx, ep ->
                            SeriesEpisode(
                                episodeId = ep.streamId,
                                seasonNumber = seasonNum,
                                episodeNumber = ep.episodeNumber.takeIf { it > 0 } ?: (idx + 1),
                                title = ep.name,
                                containerExtension = ep.containerExtension.ifBlank { "mp4" },
                                thumbnail = ep.streamIcon,
                                rating = ep.rating
                            )
                        }
                        SeriesSeason(
                            seasonNumber = seasonNum,
                            name = "Season $seasonNum",
                            episodes = episodes
                        )
                    }

                SeriesDetails(
                    seriesId = seriesStream.streamId,
                    title = seriesStream.name,
                    coverUrl = seriesStream.streamIcon,
                    plot = "",
                    genre = seriesStream.genres,
                    cast = "",
                    releaseDate = if (seriesStream.releaseYear > 0) seriesStream.releaseYear.toString() else "",
                    rating = seriesStream.rating,
                    seasons = seasons
                )
            }
        }
        return xtreamClient.fetchSeriesDetails(
            serverUrl = playlist.serverUrl,
            username = playlist.username,
            password = SecurityManager.decryptCredential(playlist.password),
            seriesId = seriesStream.streamId,
            fallbackTitle = seriesStream.name,
            fallbackCover = seriesStream.streamIcon,
            fallbackRating = seriesStream.rating
        )
    }

    suspend fun validateM3uSource(playlist: PlaylistEntity): SourceValidationResult =
        m3uSourceAdapter.validateSource(playlist)

    suspend fun syncM3uPlaylist(playlist: PlaylistEntity): Result<Unit> =
        withContext(PlaybackResourceGovernor.syncDispatcher) {
            val db = database
                ?: return@withContext Result.failure(IllegalStateException("Database not initialized"))

            // F-07: Prevent concurrent M3U catalog syncs from interleaving Room writes
            if (!m3uSyncMutex.tryLock()) {
                return@withContext Result.failure(IllegalStateException("An M3U synchronization job is already running"))
            }

            try {
                _syncProgress.value = SyncProgress(isSyncing = true, phase = "Syncing M3U playlist…")

                var capturedEtag = ""
                var capturedLastModified = ""
                var capturedContentLength = -1L

                val syncResult = when (IptvSourceType.fromWireValue(playlist.sourceType)) {
                    IptvSourceType.M3U_LOCAL -> {
                        val localPath = playlist.localFilePath.trim()
                        val localFile = File(localPath)
                        if (localPath.isBlank() || !localFile.exists() || !localFile.canRead()) {
                            val err = "Local M3U file is unavailable"
                            _syncProgress.value = SyncProgress(isSyncing = false, error = err)
                            return@withContext Result.failure(IOException(err))
                        }
                        capturedContentLength = localFile.length()
                        m3uSourceAdapter.syncM3uCatalog(
                            playlist = playlist,
                            database = db,
                            inputStreamProvider = { localFile.inputStream() }
                        )
                    }
                    IptvSourceType.M3U_URL -> {
                        val url = playlist.serverUrl.trim()
                        if (url.isBlank()) {
                            val err = "M3U playlist URL is empty"
                            _syncProgress.value = SyncProgress(isSyncing = false, error = err)
                            return@withContext Result.failure(IllegalArgumentException(err))
                        }
                        val reqBuilder = Request.Builder().url(url).get()
                        if (playlist.customUserAgent.isNotBlank()) {
                            reqBuilder.header("User-Agent", playlist.customUserAgent.trim())
                        }
                        syncOkHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                            if (!response.isSuccessful) {
                                val err = "M3U HTTP ${response.code}"
                                _syncProgress.value = SyncProgress(isSyncing = false, error = err)
                                return@withContext Result.failure(IOException(err))
                            }
                            val body = response.body
                                ?: run {
                                    val err = "Empty M3U response body"
                                    _syncProgress.value = SyncProgress(isSyncing = false, error = err)
                                    return@withContext Result.failure(IOException(err))
                                }
                            capturedEtag = response.header("ETag")?.trim().orEmpty()
                            capturedLastModified = response.header("Last-Modified")?.trim().orEmpty()
                            capturedContentLength = response.header("Content-Length")?.trim()?.toLongOrNull()
                                ?: body.contentLength()
                            m3uSourceAdapter.syncM3uCatalog(
                                playlist = playlist,
                                database = db,
                                inputStreamProvider = { body.byteStream() }
                            )
                        }
                    }
                    IptvSourceType.XTREAM -> {
                        val err = "Playlist is not an M3U source"
                        _syncProgress.value = SyncProgress(isSyncing = false, error = err)
                        return@withContext Result.failure(IllegalArgumentException(err))
                    }
                }

                if (!syncResult.success) {
                    val err = syncResult.errorMessage ?: "M3U synchronization failed"
                    _syncProgress.value = SyncProgress(isSyncing = false, error = err)
                    return@withContext Result.failure(Exception(err))
                }

                // F-02: Re-apply parental category locks after fresh M3U category ingestion
                runCatching {
                    restoreLockedCategories(playlist.id)
                }.onFailure { err ->
                    Log.w("IptvRepository", "Failed to restore locked categories after M3U sync: ${err.message}")
                }

                // F-01: Rebuild materialized VOD catalog groups so Movies/Series hubs stay in sync
                if (syncResult.vodCount > 0) {
                    runCatching {
                        rebuildVodCatalogGroups(playlist.id, "movie", emitSyncStatus = false)
                    }.onFailure { err ->
                        Log.w("IptvRepository", "M3U movie group rebuild failed: ${err.message}")
                    }
                }
                if (syncResult.seriesCount > 0) {
                    runCatching {
                        rebuildVodCatalogGroups(playlist.id, "series", emitSyncStatus = false)
                    }.onFailure { err ->
                        Log.w("IptvRepository", "M3U series group rebuild failed: ${err.message}")
                    }
                }

                val nowMs = System.currentTimeMillis()
                syncSectionStateDao?.upsert(
                    SyncSectionStateEntity(
                        playlistId = playlist.id,
                        sectionType = "LIVE",
                        status = "COMPLETED",
                        stage = "COMPLETED",
                        progressPercent = 100,
                        totalDiscovered = syncResult.channelCount,
                        itemsDownloaded = syncResult.channelCount,
                        itemsProcessed = syncResult.channelCount,
                        itemsPersisted = syncResult.channelCount,
                        lastSuccessfulSyncMs = nowMs,
                        lastAttemptedSyncMs = nowMs,
                        pendingUpdateAvailable = false,
                        pendingUpdateSummary = "",
                        etag = capturedEtag,
                        lastModified = capturedLastModified,
                        lastContentLength = capturedContentLength,
                        lane = "LIVE",
                        checkpointStage = "PUBLISHED"
                    )
                )

                val latestPlaylist = runCatching { playlistDao.getPlaylistById(playlist.id) }.getOrNull() ?: playlist
                val configuredEpg = latestPlaylist.epgUrl.trim()
                val epgUrlList = LinkedHashSet<String>().apply {
                    if (configuredEpg.isNotBlank() && !configuredEpg.equals(syncResult.detectedEpgUrl, ignoreCase = true)) {
                        configuredEpg.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { add(it) }
                    } else if (syncResult.detectedEpgUrls.isNotEmpty()) {
                        syncResult.detectedEpgUrls.map { it.trim() }.filter { it.isNotEmpty() }.forEach { add(it) }
                    } else if (configuredEpg.isNotBlank()) {
                        configuredEpg.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { add(it) }
                    } else if (syncResult.detectedEpgUrl.isNotBlank()) {
                        add(syncResult.detectedEpgUrl.trim())
                    }
                }.toList()

                var clearedPriorEpg = false
                epgUrlList.forEachIndexed { index, url ->
                    runCatching {
                        val epgResult = syncXmltvEpgForPlaylist(
                            playlist = latestPlaylist.copy(epgUrl = url),
                            clearExistingBeforeFirstMatch = (index == 0 || !clearedPriorEpg)
                        )
                        if (epgResult.isSuccess && (epgResult.getOrNull() ?: 0) > 0) {
                            clearedPriorEpg = true
                        }
                    }.onFailure { err ->
                        Log.w("IptvRepository", "Non-fatal XMLTV EPG sync failure for $url: ${err.message}")
                    }
                }

                val totalSynced = syncResult.channelCount + syncResult.vodCount + syncResult.seriesCount
                _syncProgress.value = SyncProgress(
                    isSyncing = false,
                    phase = "Complete! Synced ${syncResult.channelCount} Live, ${syncResult.vodCount} Movies, ${syncResult.seriesCount} Series.",
                    itemsProcessed = totalSynced
                )
                Result.success(Unit)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                val err = e.message ?: "M3U synchronization failed"
                Log.e("IptvRepository", "M3U sync failed: $err")
                _syncProgress.value = SyncProgress(isSyncing = false, error = err)
                Result.failure(e)
            } finally {
                m3uSyncMutex.unlock()
            }
        }

    suspend fun syncXmltvEpgForPlaylist(
        playlist: PlaylistEntity,
        clearExistingBeforeFirstMatch: Boolean = true
    ): Result<Int> =
        withContext(Dispatchers.IO) {
            val epgUrl = playlist.epgUrl.trim()
            val db = database
            if (epgUrl.isBlank() || db == null) {
                return@withContext Result.success(0)
            }
            val liveStreams = streamDao.getLiveStreamsOnce(playlist.id)
            if (liveStreams.isEmpty()) {
                return@withContext Result.success(0)
            }

            try {
                val reqBuilder = Request.Builder().url(epgUrl).get()
                if (playlist.customUserAgent.isNotBlank()) {
                    reqBuilder.header("User-Agent", playlist.customUserAgent.trim())
                }
                syncOkHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(IOException("XMLTV HTTP ${response.code}"))
                    }
                    val body = response.body ?: return@withContext Result.success(0)
                    val parseResult = m3uSourceAdapter.syncXmltvEpg(
                        playlist = playlist,
                        database = db,
                        liveStreams = liveStreams,
                        inputStreamProvider = { body.byteStream() },
                        clearExistingBeforeFirstMatch = clearExistingBeforeFirstMatch
                    )
                    Result.success(parseResult.programsMatched)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w("IptvRepository", "XMLTV EPG sync failed: ${e.message}")
                Result.failure(e)
            }
        }

    suspend fun fetchVodMovieDetails(
        playlist: PlaylistEntity?,
        movieStream: StreamEntity
    ): com.example.data.remote.VodMovieDetails = withContext(Dispatchers.IO) {
        if (playlist == null || playlist.username.isBlank()) {
            val base = com.example.data.remote.VodMovieDetails(
                vodId = movieStream.streamId,
                title = movieStream.name,
                coverUrl = movieStream.streamIcon,
                backdropUrl = movieStream.streamIcon,
                rating = movieStream.rating,
                containerExtension = movieStream.containerExtension.ifBlank { "mp4" }
            )
            return@withContext xtreamClient.enrichVodMovieDetailsWithTmdb(
                baseDetails = base,
                rawTitle = movieStream.name
            )
        }
        xtreamClient.fetchVodMovieDetails(
            serverUrl = playlist.serverUrl,
            username = playlist.username,
            password = SecurityManager.decryptCredential(playlist.password),
            vodId = movieStream.streamId,
            fallbackTitle = movieStream.name,
            fallbackCover = movieStream.streamIcon,
            fallbackRating = movieStream.rating,
            fallbackExtension = movieStream.containerExtension
        )
    }

    // Parental Controls (Salted SHA-256 PIN Hashing + Rate Limiting)
    val parentalSettings: Flow<ParentalSettingsEntity?> = parentalDao.getSettings()

    suspend fun getParentalSettingsOnce(): ParentalSettingsEntity {
        return parentalDao.getSettingsOnce() ?: ParentalSettingsEntity()
    }

    suspend fun updateParentalPin(pin: String) {
        val current = getParentalSettingsOnce()
        val hashedPin = SecurityManager.hashPin(pin.trim())
        parentalDao.saveSettings(current.copy(pin = hashedPin))
    }

    suspend fun verifyParentalPin(candidatePin: String): Boolean {
        val current = getParentalSettingsOnce()
        val isMatch = SecurityManager.verifyPin(candidatePin, current.pin)
        // Migrate legacy plaintext PIN to salted SHA-256 hash on successful verification
        if (isMatch && !current.pin.startsWith(SecurityManager.HASHED_PIN_PREFIX)) {
            parentalDao.saveSettings(current.copy(pin = SecurityManager.hashPin(candidatePin)))
        }
        return isMatch
    }

    suspend fun toggleParentalEnabled(enabled: Boolean) {
        val current = getParentalSettingsOnce()
        parentalDao.saveSettings(current.copy(isEnabled = enabled))
        if (enabled) {
            purgeAllAdultContent()
        }
    }

    suspend fun setCategoryLocked(playlistId: Long, categoryId: String, isLocked: Boolean) {
        val current = getParentalSettingsOnce()
        val currentList = try {
            val arr = JSONArray(current.lockedCategoriesJson)
            val list = mutableListOf<String>()
            for (i in 0 until arr.length()) list.add(arr.getString(i))
            list
        } catch (_: Exception) {
            mutableListOf()
        }

        if (isLocked && !currentList.contains(categoryId)) {
            currentList.add(categoryId)
        } else if (!isLocked) {
            currentList.remove(categoryId)
        }

        val jsonArr = JSONArray(currentList)
        parentalDao.saveSettings(current.copy(lockedCategoriesJson = jsonArr.toString()))
        categoryDao.setCategoryLocked(playlistId, categoryId, isLocked)
    }

    suspend fun isCategoryLocked(categoryId: String): Boolean {
        val current = getParentalSettingsOnce()
        if (!current.isEnabled) return false
        return try {
            val arr = JSONArray(current.lockedCategoriesJson)
            for (i in 0 until arr.length()) {
                if (arr.getString(i) == categoryId) return true
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Re-applies persisted category locks from ParentalSettingsEntity.lockedCategoriesJson
     * to CategoryEntity rows after a catalog re-sync (which uses OnConflictStrategy.REPLACE).
     */
    suspend fun restoreLockedCategories(playlistId: Long) {
        val current = getParentalSettingsOnce()
        val lockedIds = try {
            val arr = JSONArray(current.lockedCategoriesJson)
            val list = mutableListOf<String>()
            for (i in 0 until arr.length()) list.add(arr.getString(i))
            list
        } catch (_: Exception) {
            emptyList()
        }
        lockedIds.forEach { catId ->
            categoryDao.setCategoryLocked(playlistId, catId, true)
        }
    }

    /**
     * Permanently purges any Adult/+18 categories and streams from the local SQLite database.
     * Gated to startup housekeeping and parental/adult filter toggles (not routine section syncs).
     */
    suspend fun purgeAllAdultContent() = withContext(Dispatchers.IO) {
        adultPurgeInvocationCount.incrementAndGet()
        val purgedAdultCats = categoryDao.purgeAdultCategories()
        if (purgedAdultCats > 0) {
            streamDao.purgeStreamsInDeletedCategories()
        }
        streamDao.purgeAdultStreamsByName()
    }

    /**
     * Executes automatic SQLite database housekeeping:
     * 1. Clears watch history and resume positions older than 60 days without deleting catalog streams.
     * 2. Deletes orphan streams and categories belonging to deleted playlists.
     * 3. Deletes expired EPG program cache rows (`endEpoch < nowEpochSec`).
     * 4. Purges any cached adult/+18 categories and streams.
     */
    suspend fun purgeExpiredHousekeepingData(nowEpochMs: Long = System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        val sixtyDaysAgoMs = nowEpochMs - 60L * 24L * 60L * 60L * 1000L
        val nowEpochSec = nowEpochMs / 1000L
        streamDao.clearExpiredWatchHistory(sixtyDaysAgoMs)
        database?.playbackProgressDao()?.pruneOlderThan(sixtyDaysAgoMs)
        streamDao.purgeOrphanStreams()
        categoryDao.purgeOrphanCategories()
        epgDao.purgeExpiredEpgPrograms(nowEpochSec)
        purgeAllAdultContent()
    }

    /**
     * Full account synchronization: authenticates & updates account metadata, then delegates
     * `LIVE` -> `SERIES` -> `MOVIE` scheduling atomically to [CatalogTaskOrchestrator.enqueueAccountSync]
     * so all catalog downloads execute strictly through the single WorkManager runner with zero
     * competing inline loops.
     */
    suspend fun syncPlaylist(playlist: PlaylistEntity): Result<Unit> = withContext(PlaybackResourceGovernor.syncDispatcher) {
        if (!isSyncInProgress.compareAndSet(false, true)) {
            return@withContext Result.failure(IllegalStateException("A synchronization job is already running"))
        }

        _syncProgress.value = SyncProgress(isSyncing = true, phase = "Connecting to server…")
        val plainPassword = SecurityManager.decryptCredential(playlist.password)

        try {
            if (IptvSourcePolicy.isM3uPlaylist(playlist)) {
                return@withContext syncM3uPlaylist(playlist)
            }

            // 1. Authenticate & refresh account metadata
            val authResult = xtreamClient.authenticate(
                playlist.serverUrl,
                playlist.username,
                plainPassword
            )

            if (authResult.isFailure) {
                val rawErr = authResult.exceptionOrNull()?.message ?: "Authentication failed"
                val safeErr = SecurityManager.redactSensitiveText(rawErr, playlist.username, plainPassword)
                _syncProgress.value = SyncProgress(isSyncing = false, error = safeErr)
                return@withContext Result.failure(Exception(safeErr))
            }

            val authData = authResult.getOrNull()
            val userInfo = authData?.userInfo
            val resolvedServerUrl = authData?.resolvedServerUrl?.takeIf { it.isNotBlank() } ?: playlist.serverUrl.trim()
            val updatedPlaylist = playlist.copy(serverUrl = resolvedServerUrl).encryptedForStorage().copy(
                status = userInfo?.status ?: "Active",
                expDate = userInfo?.expDate ?: "",
                maxConnections = userInfo?.maxConnections ?: "1",
                lastSyncTimestamp = System.currentTimeMillis()
            )
            playlistDao.updatePlaylist(updatedPlaylist)
            val workingPlaylist = updatedPlaylist.decrypted()

            // 2. Delegate LIVE -> SERIES -> MOVIE to the Room-backed single WorkManager orchestrator
            val ctx = appContext ?: cachedAppContext
            if (ctx != null) {
                CatalogTaskOrchestrator.enqueueAccountSync(ctx, workingPlaylist.id)
                _syncProgress.value = SyncProgress(
                    isSyncing = false,
                    phase = "Catalog sync queued (Live TV, Series, Movies)…"
                )
                return@withContext Result.success(Unit)
            }

            // Fallback ONLY for isolated context-free unit tests
            val orderedSections = listOf("LIVE", "SERIES", "MOVIE")
            var firstFailure: Throwable? = null
            for (sec in orderedSections) {
                val sectionResult = syncPlaylistSection(
                    playlist = workingPlaylist,
                    sectionType = sec,
                    categoryId = null,
                    forceFullReconcile = false
                )
                if (sectionResult.isFailure && firstFailure == null) {
                    firstFailure = sectionResult.exceptionOrNull()
                }
            }

            val liveCount = streamDao.countStreams(playlist.id, "live")
            val vodCount = streamDao.countStreams(playlist.id, "movie")
            val seriesCount = streamDao.countStreams(playlist.id, "series")

            val latestStored = playlistDao.getPlaylistById(playlist.id) ?: updatedPlaylist
            playlistDao.updatePlaylist(
                latestStored.copy(
                    channelCount = liveCount,
                    vodCount = vodCount,
                    seriesCount = seriesCount,
                    lastSyncTimestamp = System.currentTimeMillis()
                )
            )

            if (firstFailure != null) {
                val safeErr = SecurityManager.redactSensitiveText(
                    firstFailure.message ?: "Catalog synchronization failed",
                    playlist.username,
                    plainPassword
                )
                _syncProgress.value = SyncProgress(isSyncing = false, error = safeErr)
                Result.failure(Exception(safeErr))
            } else {
                _syncProgress.value = SyncProgress(
                    isSyncing = false,
                    phase = "Complete! Synced $liveCount Live, $vodCount Movies, $seriesCount Series.",
                    itemsProcessed = liveCount + vodCount + seriesCount
                )
                Result.success(Unit)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val safeErr = SecurityManager.redactSensitiveText(e.message, playlist.username, plainPassword)
            Log.e("IptvRepository", "Sync failed: $safeErr")
            _syncProgress.value = SyncProgress(isSyncing = false, error = safeErr)
            Result.failure(Exception(safeErr))
        } finally {
            isSyncInProgress.set(false)
        }
    }

    /**
     * Granular per-section Smart Incremental Diff synchronization (`"LIVE"`, `"MOVIE"`, or `"SERIES"`).
     *
     * Key architectural guarantees:
     * - Independent locks (`liveSyncLock`, `moviesSyncLock`, `seriesSyncLock`) allow LIVE, MOVIES,
     *   and SERIES to sync without blocking one another.
     * - Never calls `deleteStreamsByType`: preserves `isFavorite`, `isLocked`, `watchHistoryTimestamp`,
     *   and `lastPositionMs` in-place via `updateStreamMetadataByProviderId`, skipping unchanged rows
     *   with 0 SQLite writes via 64-bit FNV-1a `metadataHash`.
     * - Conditional HTTP (`If-None-Match` / `If-Modified-Since` / HTTP 304) short-circuits unchanged
     *   catalogs with zero writes unless [forceFullReconcile] or [categoryId] is set.
     * - Safe Removal Validation protects against truncated/partial provider responses.
     * - Truthful 6-stage monotonic telemetry persisted to `sync_section_state` (`100%` emitted ONLY
     *   after the final database commit in [SyncStage.FINALIZING]).
     */
    suspend fun syncPlaylistSection(
        playlist: PlaylistEntity,
        sectionType: String,
        categoryId: String? = null,
        forceFullReconcile: Boolean = false
    ): Result<Unit> = withContext(PlaybackResourceGovernor.syncDispatcher) {
        val normalizedSection = sectionType.trim().uppercase(Locale.US)
        val (catAction, catType, streamAction, streamType, sectionLabel) = when (normalizedSection) {
            "LIVE", "LIVE_TV" -> SectionSyncSpec("get_live_categories", "LIVE", "get_live_streams", "live", "Live TV")
            "MOVIE", "MOVIES", "VOD" -> SectionSyncSpec("get_vod_categories", "MOVIE", "get_vod_streams", "movie", "Movies")
            "SERIES" -> SectionSyncSpec("get_series_categories", "SERIES", "get_series", "series", "Series")
            else -> return@withContext Result.failure(IllegalArgumentException("Unsupported sectionType: $sectionType"))
        }

        if (IptvSourcePolicy.isM3uPlaylist(playlist)) {
            return@withContext if (normalizedSection == "LIVE" || normalizedSection == "LIVE_TV") {
                syncM3uPlaylist(playlist)
            } else {
                Result.success(Unit)
            }
        }

        val isVodSection = streamType == "movie" || streamType == "series"
        val sectionLock = when (streamType) {
            "movie" -> moviesSyncLock
            "series" -> seriesSyncLock
            else -> liveSyncLock
        }

        if (!sectionLock.compareAndSet(false, true)) {
            return@withContext Result.failure(IllegalStateException("A $sectionLabel synchronization job is already running"))
        }

        val laneMutex = if (isVodSection) catalogLock else liveLock
        try {
        laneMutex.withLock {
        if (catType == "LIVE" && IptvSourceType.fromWireValue(playlist.sourceType) == IptvSourceType.XTREAM) {
            runCatching { refreshXtreamAccountMeta(playlist) }
        }
        val cleanCategoryId = categoryId?.trim()?.takeIf { it.isNotEmpty() }
        val isCategoryScoped = cleanCategoryId != null
        val existingSyncState = syncSectionStateDao?.getSectionOnce(playlist.id, catType)
        val initialCheckpoint = existingSyncState?.checkpointStage.orEmpty()
            .trim()
            .uppercase(Locale.US)
            .ifBlank { CatalogTaskOrchestrator.CHECKPOINT_NONE }
        val priorLastSuccessMs = existingSyncState?.lastSuccessfulSyncMs ?: 0L
        val priorEtag = existingSyncState?.etag.orEmpty()
        val priorLastModified = existingSyncState?.lastModified.orEmpty()
        val sendEtag = if (!forceFullReconcile && !isCategoryScoped && priorEtag.isNotBlank()) priorEtag else null
        val sendLastModified = if (!forceFullReconcile && !isCategoryScoped && priorLastModified.isNotBlank()) priorLastModified else null

        fun currentDbBatchSize(): Int {
            val otherLaneActive = if (isVodSection) liveLock.isLocked else catalogLock.isLocked
            val baseBatch = PlaybackResourceGovernor.recommendedDbBatchSize()
            return if (otherLaneActive) baseBatch.coerceAtMost(250) else baseBatch
        }

        suspend fun checkCatalogYieldRequested(checkpointStage: String) {
            if (!isVodSection) return
            val stateDao = syncSectionStateDao ?: return
            val row = stateDao.getSectionOnce(playlist.id, catType)
            if (row?.yieldRequested == true) {
                stateDao.updateCheckpointStage(playlist.id, catType, checkpointStage)
                throw CatalogSyncYieldedException(checkpointStage)
            }
        }

        val sessionId = UUID.randomUUID().toString()
        val attemptStartMs = System.currentTimeMillis()
        var lastPersistedAtMs = 0L
        var lastPersistedStage = SyncStage.IDLE
        var lastPersistedStatus = SyncStatus.IDLE

        var telemetry = SyncTelemetry(
            playlistId = playlist.id,
            sectionType = catType,
            status = SyncStatus.RUNNING,
            stage = SyncStage.CONNECTING_AND_CHECKING,
            sessionId = sessionId,
            isIndeterminate = false,
            progressPercent = 1,
            lastSuccessfulSyncMs = priorLastSuccessMs,
            lastAttemptedSyncMs = attemptStartMs,
            etag = priorEtag,
            lastModified = priorLastModified,
            lastContentLength = existingSyncState?.lastContentLength ?: -1L
        )

        fun mirrorLegacyUiState(t: SyncTelemetry, statusText: String) {
            if (isVodSection) {
                val mappedPhase = when (t.status) {
                    SyncStatus.COMPLETED -> VodPipelinePhase.READY
                    SyncStatus.FAILED -> VodPipelinePhase.ERROR
                    SyncStatus.RUNNING, SyncStatus.PENDING -> when (t.stage) {
                        SyncStage.GROUPING_AND_ORGANIZING,
                        SyncStage.PERSISTING_DATABASE,
                        SyncStage.FINALIZING -> VodPipelinePhase.ORGANIZING
                        else -> VodPipelinePhase.DOWNLOADING
                    }
                    else -> VodPipelinePhase.IDLE
                }
                val displayedPct = when {
                    t.status == SyncStatus.COMPLETED -> 100
                    t.status == SyncStatus.FAILED -> 0
                    t.isIndeterminate -> 0
                    else -> t.progressPercent.coerceIn(0, 99)
                }
                updateVodPipelineState(
                    streamType,
                    VodPipelineState(
                        phase = mappedPhase,
                        progressPercent = displayedPct,
                        processedCount = t.itemsProcessed,
                        totalCount = t.totalDiscovered,
                        statusText = statusText,
                        error = t.errorMessage.takeIf { it.isNotBlank() }
                    )
                )
            } else {
                _syncProgress.value = SyncProgress(
                    isSyncing = t.status == SyncStatus.RUNNING || t.status == SyncStatus.PENDING,
                    phase = statusText,
                    itemsProcessed = t.itemsProcessed,
                    error = t.errorMessage.takeIf { it.isNotBlank() }
                )
            }
        }

        suspend fun emitTelemetry(
            updated: SyncTelemetry,
            statusText: String,
            forceDbWrite: Boolean = false
        ) {
            val isTerminal = updated.status == SyncStatus.COMPLETED ||
                updated.status == SyncStatus.FAILED ||
                updated.status == SyncStatus.INTERRUPTED
            val monotonicPct = when (updated.status) {
                SyncStatus.COMPLETED -> 100
                SyncStatus.FAILED -> updated.progressPercent.coerceIn(0, 99)
                else -> maxOf(telemetry.progressPercent, updated.progressPercent).coerceIn(0, 99)
            }
            val normalizedTelemetry = updated.copy(
                progressPercent = monotonicPct,
                itemsRemaining = if (updated.totalDiscovered > 0) {
                    (updated.totalDiscovered - updated.itemsProcessed).coerceAtLeast(0)
                } else {
                    0
                }
            )
            telemetry = normalizedTelemetry
            mirrorLegacyUiState(normalizedTelemetry, statusText)

            val now = System.currentTimeMillis()
            val stageChanged = normalizedTelemetry.stage != lastPersistedStage ||
                normalizedTelemetry.status != lastPersistedStatus
            if (forceDbWrite || isTerminal || stageChanged || (now - lastPersistedAtMs >= 500L)) {
                persistSyncTelemetry(normalizedTelemetry)
                lastPersistedAtMs = now
                lastPersistedStage = normalizedTelemetry.stage
                lastPersistedStatus = normalizedTelemetry.status
            }
        }

        val plainPassword = SecurityManager.decryptCredential(playlist.password)

        try {
            // Ensure direct non-worker calls enter RUNNING cleanly via the FSM
            ensureRunningStateForDirectExecution(telemetry)

            var responseEtag: String? = null
            var responseLastModified: String? = null
            var streamCompletedCleanly = false
            var itemsDownloaded = 0
            var itemsAdded = 0
            var itemsUpdated = 0
            var itemsUnchanged = 0
            var itemsSkipped = 0
            var itemsPersisted = 0
            var itemsRemoved = 0
            var totalDiscovered = 0
            var pendingWarning = ""
            var forceFullVodRebuildFromRemovals = false
            var isInitialSync = false
            val dirtyGroupKeys = LinkedHashSet<String>()
            var sectionCategoryNameMap: Map<String, String> = emptyMap()

            val existingRawStreamCount = if (isVodSection) {
                streamDao.countStreams(playlist.id, streamType)
            } else {
                0
            }
            val resumeFromDownloadedCheckpoint = isVodSection &&
                !isCategoryScoped &&
                !forceFullReconcile &&
                (initialCheckpoint == CatalogTaskOrchestrator.CHECKPOINT_DOWNLOADED ||
                    initialCheckpoint == CatalogTaskOrchestrator.CHECKPOINT_GROUPED) &&
                existingRawStreamCount > 0

            if (resumeFromDownloadedCheckpoint) {
                // Checkpoint resume: skip network download & stream upsert and jump straight to grouping/publish
                sectionCategoryNameMap = categoryDao.getCategoriesOnce(playlist.id, catType)
                    .associate { it.categoryId to it.categoryName }
                totalDiscovered = existingRawStreamCount
                itemsDownloaded = existingRawStreamCount
                isInitialSync = initialCheckpoint == CatalogTaskOrchestrator.CHECKPOINT_DOWNLOADED
                emitTelemetry(
                    updated = telemetry.copy(
                        status = SyncStatus.RUNNING,
                        stage = SyncStage.PARSING_AND_VALIDATING,
                        isIndeterminate = false,
                        progressPercent = SyncStage.PARSING_AND_VALIDATING.endPct,
                        totalDiscovered = existingRawStreamCount,
                        itemsDownloaded = existingRawStreamCount,
                        itemsProcessed = existingRawStreamCount
                    ),
                    statusText = "Resuming $sectionLabel organization from checkpoint…",
                    forceDbWrite = true
                )
                checkCatalogYieldRequested(initialCheckpoint)
            } else {
                // Stage 1: CONNECTING_AND_CHECKING (0..5%)
                emitTelemetry(
                    updated = telemetry.copy(
                        status = SyncStatus.RUNNING,
                        stage = SyncStage.CONNECTING_AND_CHECKING,
                        progressPercent = 1,
                        isIndeterminate = false
                    ),
                    statusText = "Connecting to sync $sectionLabel…",
                    forceDbWrite = true
                )

                val authResult = xtreamClient.authenticate(
                    playlist.serverUrl,
                    playlist.username,
                    plainPassword
                )
                if (authResult.isFailure) {
                    val authErr = authResult.exceptionOrNull()
                    val rawErr = authErr?.message ?: "Authentication failed"
                    val safeErr = SecurityManager.redactSensitiveText(rawErr, playlist.username, plainPassword)
                    val terminalStatus = if (isTransientNetworkError(authErr)) {
                        SyncStatus.INTERRUPTED
                    } else {
                        SyncStatus.FAILED
                    }
                    emitTelemetry(
                        updated = telemetry.copy(
                            status = terminalStatus,
                            isIndeterminate = false,
                            errorMessage = safeErr
                        ),
                        statusText = if (terminalStatus == SyncStatus.INTERRUPTED) {
                            "$sectionLabel sync interrupted"
                        } else {
                            "$sectionLabel sync failed"
                        },
                        forceDbWrite = true
                    )
                    return@withContext Result.failure(Exception(safeErr))
                }

                val authData = authResult.getOrNull()
                val resolvedServerUrl = authData?.resolvedServerUrl?.takeIf { it.isNotBlank() } ?: playlist.serverUrl.trim()

                emitTelemetry(
                    updated = telemetry.copy(
                        stage = SyncStage.CONNECTING_AND_CHECKING,
                        progressPercent = 3
                    ),
                    statusText = "Fetching $sectionLabel categories…",
                    forceDbWrite = false
                )

                val (sectionCatsRaw, adultCatIds) = xtreamClient.fetchCategoriesWithAdultIds(
                    resolvedServerUrl, playlist.username, plainPassword,
                    action = catAction, categoryType = catType, playlistId = playlist.id
                )
                val sectionCats = sectionCatsRaw.filterNot { SecurityManager.isAdultContent(it.categoryName) }
                if (!isCategoryScoped && sectionCats.isNotEmpty()) {
                    runInDbTransaction {
                        categoryDao.clearCategoriesByType(playlist.id, catType)
                        categoryDao.insertCategories(sectionCats)
                    }
                    restoreLockedCategories(playlist.id)
                }
                sectionCategoryNameMap = if (isVodSection) {
                    val sourceCats = if (sectionCats.isNotEmpty()) sectionCats else categoryDao.getCategoriesOnce(playlist.id, catType)
                    sourceCats.associate { it.categoryId to it.categoryName }
                } else {
                    emptyMap()
                }

                val hashRows = if (isCategoryScoped) {
                    streamDao.getStreamHashesByCategory(playlist.id, streamType, cleanCategoryId!!)
                } else {
                    streamDao.getStreamHashesByType(playlist.id, streamType)
                }
                val existingHashes = HashMap<Long, Long>(hashRows.size * 2 + 16)
                for (row in hashRows) {
                    existingHashes[row.streamId] = row.metadataHash
                }
                isInitialSync = existingHashes.isEmpty()

                emitTelemetry(
                    updated = telemetry.copy(
                        stage = SyncStage.CONNECTING_AND_CHECKING,
                        progressPercent = 5
                    ),
                    statusText = "Checking $sectionLabel catalog updates…",
                    forceDbWrite = true
                )

                // Stage 2: DOWNLOADING_AND_DIFFING (5..55%)
                var responseContentLength = -1L
                var httpNotModified = false
                val latestBytesRead = AtomicLong(0L)

                var lastDownloadTelemetryItems = 0
                var lastDownloadTelemetryMs = 0L
                val seenStreamIds = HashSet<Long>(existingHashes.size + 256)

                suspend fun maybeEmitDownloadTelemetry() {
                    val nowMs = System.currentTimeMillis()
                    val itemsDelta = itemsDownloaded - lastDownloadTelemetryItems
                    if (itemsDelta >= 5_000 || (nowMs - lastDownloadTelemetryMs) >= 500L) {
                        lastDownloadTelemetryItems = itemsDownloaded
                        lastDownloadTelemetryMs = nowMs
                        val (dlPct, isIndet) = SyncTelemetry.computeDownloadStageProgress(
                            bytesRead = latestBytesRead.get(),
                            contentLength = responseContentLength,
                            previousPercent = telemetry.progressPercent
                        )
                        emitTelemetry(
                            updated = telemetry.copy(
                                stage = SyncStage.DOWNLOADING_AND_DIFFING,
                                progressPercent = dlPct,
                                isIndeterminate = isIndet,
                                itemsDownloaded = itemsDownloaded,
                                itemsProcessed = itemsDownloaded,
                                itemsUnchanged = itemsUnchanged,
                                itemsAdded = itemsAdded,
                                itemsUpdated = itemsUpdated,
                                itemsSkipped = itemsSkipped,
                                itemsPersisted = itemsPersisted,
                                lastContentLength = responseContentLength
                            ),
                            statusText = "Downloading $sectionLabel ($itemsDownloaded items)…"
                        )
                    }
                }

                val streamResult = xtreamClient.streamCatalogEntries(
                    serverUrl = resolvedServerUrl,
                    username = playlist.username,
                    password = plainPassword,
                    action = streamAction,
                    streamType = streamType,
                    playlistId = playlist.id,
                    batchSize = 2000,
                    categoryNameMap = sectionCategoryNameMap,
                    categoryId = cleanCategoryId,
                    etag = sendEtag,
                    lastModified = sendLastModified,
                    onHttpMeta = { contentLength, respEtag, respLastMod, notModified ->
                        responseContentLength = contentLength
                        responseEtag = respEtag
                        responseLastModified = respLastMod
                        httpNotModified = notModified
                        if (!notModified) {
                            val isIndet = contentLength <= 0L
                            val nextState = telemetry.copy(
                                stage = SyncStage.DOWNLOADING_AND_DIFFING,
                                progressPercent = maxOf(telemetry.progressPercent, SyncStage.DOWNLOADING_AND_DIFFING.startPct),
                                isIndeterminate = isIndet,
                                lastContentLength = contentLength
                            )
                            telemetry = nextState
                            mirrorLegacyUiState(nextState, "Downloading $sectionLabel…")
                        }
                    },
                    onBytesRead = { bytes ->
                        latestBytesRead.set(bytes)
                        if (responseContentLength > 0L) {
                            val (pct, isIndet) = SyncTelemetry.computeDownloadStageProgress(
                                bytesRead = bytes,
                                contentLength = responseContentLength,
                                previousPercent = telemetry.progressPercent
                            )
                            if (pct > telemetry.progressPercent) {
                                val nextState = telemetry.copy(
                                    stage = SyncStage.DOWNLOADING_AND_DIFFING,
                                    progressPercent = pct,
                                    isIndeterminate = isIndet
                                )
                                telemetry = nextState
                                mirrorLegacyUiState(
                                    nextState,
                                    "Downloading $sectionLabel ($itemsDownloaded items)…"
                                )
                            }
                        }
                    },
                    existingHashes = existingHashes,
                    onUnchangedBatch = { unchangedIds ->
                        seenStreamIds.addAll(unchangedIds)
                        itemsDownloaded += unchangedIds.size
                        itemsUnchanged += unchangedIds.size
                        maybeEmitDownloadTelemetry()
                        PlaybackResourceGovernor.throttleIfPlaybackActive()
                        checkCatalogYieldRequested(CatalogTaskOrchestrator.CHECKPOINT_NONE)
                    }
                ) { batch, _ ->
                    val toInsert = ArrayList<StreamEntity>(batch.size / 2 + 16)
                    val toUpdate = ArrayList<StreamEntity>(batch.size / 4 + 16)

                    for (item in batch) {
                        val isAdultItem = SecurityManager.isAdultContent(item.name) ||
                            (item.categoryId.isNotBlank() && item.categoryId in adultCatIds)
                        if (isAdultItem) {
                            itemsSkipped++
                        } else {
                            itemsDownloaded++
                            seenStreamIds.add(item.streamId)
                            val oldHash = existingHashes[item.streamId]
                            if (oldHash == null) {
                                toInsert.add(item)
                                itemsAdded++
                                if (isVodSection && item.canonicalGroupKey.isNotBlank()) {
                                    dirtyGroupKeys.add(item.canonicalGroupKey)
                                }
                            } else if (oldHash != item.metadataHash) {
                                toUpdate.add(item)
                                itemsUpdated++
                                if (isVodSection && item.canonicalGroupKey.isNotBlank()) {
                                    dirtyGroupKeys.add(item.canonicalGroupKey)
                                }
                            } else {
                                itemsUnchanged++
                            }
                        }
                    }

                    if (toInsert.isNotEmpty() || toUpdate.isNotEmpty()) {
                        persistStreamDeltaBatch(
                            toInsert = toInsert,
                            toUpdate = toUpdate,
                            dbBatchSize = currentDbBatchSize(),
                            onYieldCheck = { checkCatalogYieldRequested(CatalogTaskOrchestrator.CHECKPOINT_NONE) }
                        )
                        itemsPersisted += toInsert.size + toUpdate.size
                    } else {
                        PlaybackResourceGovernor.throttleIfPlaybackActive()
                        checkCatalogYieldRequested(CatalogTaskOrchestrator.CHECKPOINT_NONE)
                    }

                    maybeEmitDownloadTelemetry()
                }
                streamCompletedCleanly = streamResult.completedCleanly

                // Fast-path HTTP 304 Not Modified: zero stream writes
                if (streamResult.notModified || httpNotModified) {
                    val existingGroupCount = if (isVodSection && vodGroupDao != null) {
                        vodGroupDao.countGroupsByType(playlist.id, streamType)
                    } else {
                        0
                    }
                    val needsInitialMaterialization = isVodSection && vodGroupDao != null &&
                        existingGroupCount == 0 && existingHashes.isNotEmpty()
                    if (!needsInitialMaterialization) {
                        val nowMs = System.currentTimeMillis()
                        val finalCount = streamDao.countStreams(playlist.id, streamType)
                        emitTelemetry(
                            updated = telemetry.copy(
                                status = SyncStatus.COMPLETED,
                                stage = SyncStage.FINALIZING,
                                isIndeterminate = false,
                                progressPercent = 100,
                                totalDiscovered = finalCount,
                                itemsProcessed = finalCount,
                                itemsUnchanged = finalCount,
                                itemsGrouped = existingGroupCount,
                                lastSuccessfulSyncMs = nowMs,
                                etag = responseEtag ?: priorEtag,
                                lastModified = responseLastModified ?: priorLastModified,
                                pendingUpdateAvailable = false,
                                pendingUpdateSummary = "",
                                errorMessage = ""
                            ),
                            statusText = "$sectionLabel up to date",
                            forceDbWrite = true
                        )
                        return@withContext Result.success(Unit)
                    }
                }

                // Stage 3: PARSING_AND_VALIDATING (55..65%)
                itemsSkipped += streamResult.skippedAdult
                totalDiscovered = itemsDownloaded
                emitTelemetry(
                    updated = telemetry.copy(
                        stage = SyncStage.PARSING_AND_VALIDATING,
                        isIndeterminate = false,
                        progressPercent = maxOf(telemetry.progressPercent, SyncStage.PARSING_AND_VALIDATING.startPct),
                        totalDiscovered = totalDiscovered,
                        itemsDownloaded = itemsDownloaded,
                        itemsProcessed = itemsDownloaded,
                        itemsUnchanged = itemsUnchanged,
                        itemsAdded = itemsAdded,
                        itemsUpdated = itemsUpdated,
                        itemsSkipped = itemsSkipped,
                        itemsPersisted = itemsPersisted
                    ),
                    statusText = "Validating $sectionLabel changes…",
                    forceDbWrite = true
                )

                // Safe Removal Validation (D2: 85% retention + 2 consecutive confirmed runs)
                if (!isCategoryScoped && streamResult.completedCleanly && !streamResult.notModified) {
                    val outcome = applySafeRemovalValidation(
                        playlistId = playlist.id,
                        catType = catType,
                        streamType = streamType,
                        sectionLabel = sectionLabel,
                        isVodSection = isVodSection,
                        existingHashes = existingHashes,
                        seenStreamIds = seenStreamIds,
                        priorDropRuns = existingSyncState?.consecutiveDropRuns ?: 0,
                        dirtyGroupKeys = dirtyGroupKeys,
                        deleteBatchSize = currentDbBatchSize().coerceAtMost(500),
                        onYieldCheck = { checkCatalogYieldRequested(CatalogTaskOrchestrator.CHECKPOINT_NONE) }
                    )
                    itemsRemoved = outcome.itemsRemoved
                    itemsPersisted += outcome.itemsRemoved
                    if (outcome.pendingWarning.isNotEmpty()) {
                        pendingWarning = outcome.pendingWarning
                    }
                    if (outcome.forceFullVodRebuild) {
                        forceFullVodRebuildFromRemovals = true
                    }
                }

                // MS-14: Adult rows are already skipped during ingest; purgeAllAdultContent() is
                // gated to startup housekeeping and parental/adult filter toggles.

                emitTelemetry(
                    updated = telemetry.copy(
                        stage = SyncStage.PARSING_AND_VALIDATING,
                        progressPercent = SyncStage.PARSING_AND_VALIDATING.endPct,
                        itemsRemoved = itemsRemoved,
                        itemsPersisted = itemsPersisted,
                        pendingUpdateAvailable = pendingWarning.isNotEmpty(),
                        pendingUpdateSummary = pendingWarning
                    ),
                    statusText = "Validated $sectionLabel catalog…",
                    forceDbWrite = true
                )

                if (isVodSection) {
                    syncSectionStateDao?.updateCheckpointStage(
                        playlist.id,
                        catType,
                        CatalogTaskOrchestrator.CHECKPOINT_DOWNLOADED
                    )
                    checkCatalogYieldRequested(CatalogTaskOrchestrator.CHECKPOINT_DOWNLOADED)
                }
            }

            // Stage 4 & 5: GROUPING_AND_ORGANIZING (65..85%) & PERSISTING_DATABASE (85..95%)
            var itemsGrouped = 0
            if (isVodSection && vodGroupDao != null) {
                val ctx = appContext ?: cachedAppContext
                val popularityUpdated = if (ctx != null) {
                    runCatching {
                        GlobalPopularityIndexManager.ensureLoaded(ctx, syncOkHttpClient)
                    }.getOrDefault(false)
                } else {
                    false
                }
                val collectionsUpdated = if (ctx != null) {
                    runCatching {
                        GlobalCollectionsIndexManager.ensureLoaded(ctx, syncOkHttpClient)
                    }.getOrDefault(false)
                } else {
                    false
                }
                val cloudIndexUpdated = popularityUpdated || (streamType == "movie" && collectionsUpdated)

                val existingGroupCount = vodGroupDao.countGroupsByType(playlist.id, streamType)
                val dirtyCount = itemsAdded + itemsUpdated + itemsRemoved

                val canSkipStage2 = !isInitialSync &&
                    !forceFullReconcile &&
                    !cloudIndexUpdated &&
                    !forceFullVodRebuildFromRemovals &&
                    dirtyCount == 0 &&
                    existingGroupCount > 0

                val canPartialRecompute = !isInitialSync &&
                    !forceFullReconcile &&
                    !cloudIndexUpdated &&
                    !forceFullVodRebuildFromRemovals &&
                    dirtyCount in 1..2_000 &&
                    existingGroupCount > 0 &&
                    dirtyGroupKeys.isNotEmpty()

                if (canSkipStage2) {
                    itemsGrouped = existingGroupCount
                    emitTelemetry(
                        updated = telemetry.copy(
                            stage = SyncStage.GROUPING_AND_ORGANIZING,
                            progressPercent = SyncStage.GROUPING_AND_ORGANIZING.endPct,
                            itemsGrouped = itemsGrouped
                        ),
                        statusText = "$sectionLabel catalog unchanged",
                        forceDbWrite = false
                    )
                    emitTelemetry(
                        updated = telemetry.copy(
                            stage = SyncStage.PERSISTING_DATABASE,
                            progressPercent = SyncStage.PERSISTING_DATABASE.endPct,
                            itemsGrouped = itemsGrouped
                        ),
                        statusText = "Saving $sectionLabel metadata…",
                        forceDbWrite = false
                    )
                } else if (canPartialRecompute) {
                    emitTelemetry(
                        updated = telemetry.copy(
                            stage = SyncStage.GROUPING_AND_ORGANIZING,
                            progressPercent = 72
                        ),
                        statusText = "Updating ${dirtyGroupKeys.size} changed $sectionLabel groups…",
                        forceDbWrite = true
                    )

                    val (updatedGroups, _) = withContext(Dispatchers.Default) {
                        recomputeAffectedVodGroups(
                            playlistId = playlist.id,
                            streamType = streamType,
                            dirtyGroupKeys = dirtyGroupKeys,
                            categoryNameMap = sectionCategoryNameMap
                        )
                    }
                    itemsGrouped = vodGroupDao.countGroupsByType(playlist.id, streamType)
                    itemsPersisted += updatedGroups

                    emitTelemetry(
                        updated = telemetry.copy(
                            stage = SyncStage.PERSISTING_DATABASE,
                            progressPercent = SyncStage.PERSISTING_DATABASE.endPct,
                            itemsGrouped = itemsGrouped,
                            itemsPersisted = itemsPersisted
                        ),
                        statusText = "Saved $updatedGroups updated $sectionLabel titles…",
                        forceDbWrite = true
                    )
                } else {
                    // Full lossless Union-Find grouping (read-only on streams)
                    val totalStreamRows = streamDao.countStreams(playlist.id, streamType)
                    emitTelemetry(
                        updated = telemetry.copy(
                            stage = SyncStage.GROUPING_AND_ORGANIZING,
                            progressPercent = SyncStage.GROUPING_AND_ORGANIZING.startPct,
                            totalDiscovered = maxOf(totalDiscovered, totalStreamRows),
                            itemsGrouped = 0
                        ),
                        statusText = "Organizing $sectionLabel (0 / $totalStreamRows)…",
                        forceDbWrite = true
                    )

                    if (totalStreamRows <= 0) {
                        replaceVodCatalogGroupsInDb(
                            dao = vodGroupDao,
                            playlistId = playlist.id,
                            streamType = streamType,
                            groups = emptyList(),
                            members = emptyList(),
                            collections = emptyList()
                        )
                        itemsGrouped = 0
                    } else {
                        val allProjections = ArrayList<StreamIndexProjection>(totalStreamRows)
                        val chunkSize = 10_000
                        var lastSeenId = 0L
                        while (true) {
                            val chunk = streamDao.getStreamIndexProjectionsAfterId(
                                playlistId = playlist.id,
                                streamType = streamType,
                                lastId = lastSeenId,
                                limit = chunkSize
                            )
                            if (chunk.isEmpty()) break
                            allProjections.addAll(chunk)
                            lastSeenId = chunk.last().id

                            val readPct = (SyncStage.GROUPING_AND_ORGANIZING.startPct +
                                ((allProjections.size.toLong() * 2L) / maxOf(totalStreamRows, allProjections.size).toLong()).toInt())
                                .coerceIn(SyncStage.GROUPING_AND_ORGANIZING.startPct, 67)
                            emitTelemetry(
                                updated = telemetry.copy(
                                    stage = SyncStage.GROUPING_AND_ORGANIZING,
                                    progressPercent = maxOf(telemetry.progressPercent, readPct),
                                    itemsGrouped = 0
                                ),
                                statusText = "Loading $sectionLabel (${allProjections.size} / $totalStreamRows)…"
                            )
                            PlaybackResourceGovernor.throttleIfPlaybackActive()
                            checkCatalogYieldRequested(CatalogTaskOrchestrator.CHECKPOINT_DOWNLOADED)
                            if (chunk.size < chunkSize) break
                        }

                        val previousMembershipMap = buildPreviousMembershipMap(
                            playlistId = playlist.id,
                            streamType = streamType,
                            projections = allProjections
                        )

                        var groupingPersistJob: Job? = null
                        var lastGroupPersistAtMs = 0L

                        val (materializedGroups, materializedMembers, materializedCollections) = withContext(Dispatchers.Default) {
                            CatalogDiffEngine.buildLosslessGroups(
                                playlistId = playlist.id,
                                streamType = streamType,
                                streams = allProjections,
                                categoryNameMap = sectionCategoryNameMap,
                                previousMembershipMap = previousMembershipMap,
                                onProgress = { groupedCount, totalItems ->
                                    val mappedPct = SyncTelemetry.computeStageProgress(
                                        stage = SyncStage.GROUPING_AND_ORGANIZING,
                                        processed = groupedCount,
                                        total = totalItems,
                                        previousPercent = telemetry.progressPercent
                                    )
                                    val nextState = telemetry.copy(
                                        stage = SyncStage.GROUPING_AND_ORGANIZING,
                                        isIndeterminate = false,
                                        progressPercent = mappedPct,
                                        totalDiscovered = maxOf(telemetry.totalDiscovered, totalItems),
                                        itemsGrouped = groupedCount
                                    )
                                    telemetry = nextState
                                    mirrorLegacyUiState(
                                        nextState,
                                        "Grouping $sectionLabel ($groupedCount / $totalItems)…"
                                    )
                                    val nowMs = System.currentTimeMillis()
                                    if (groupedCount >= totalItems || (nowMs - lastGroupPersistAtMs) >= 500L) {
                                        lastGroupPersistAtMs = nowMs
                                        val prevJob = groupingPersistJob
                                        groupingPersistJob = indexingScope.launch(Dispatchers.IO) {
                                            prevJob?.join()
                                            persistSyncTelemetry(nextState)
                                        }
                                    }
                                }
                            )
                        }
                        groupingPersistJob?.join()
                        itemsGrouped = materializedGroups.size

                        emitTelemetry(
                            updated = telemetry.copy(
                                stage = SyncStage.PERSISTING_DATABASE,
                                progressPercent = SyncStage.PERSISTING_DATABASE.startPct + 2,
                                itemsGrouped = itemsGrouped
                            ),
                            statusText = "Saving ${materializedGroups.size} $sectionLabel titles…",
                            forceDbWrite = true
                        )

                        replaceVodCatalogGroupsInDb(
                            dao = vodGroupDao,
                            playlistId = playlist.id,
                            streamType = streamType,
                            groups = materializedGroups,
                            members = materializedMembers,
                            collections = materializedCollections
                        )
                        itemsPersisted += materializedGroups.size
                    }

                    emitTelemetry(
                        updated = telemetry.copy(
                            stage = SyncStage.PERSISTING_DATABASE,
                            progressPercent = SyncStage.PERSISTING_DATABASE.endPct,
                            itemsGrouped = itemsGrouped,
                            itemsPersisted = itemsPersisted
                        ),
                        statusText = "Saved $itemsGrouped $sectionLabel titles…",
                        forceDbWrite = true
                    )
                }

                // Carry over title-level favorites & movie resume positions onto current member streams (ADR-010)
                hydrateStreamUserStateFromTitleState(playlist.id, streamType)

                syncSectionStateDao?.updateCheckpointStage(
                    playlist.id,
                    catType,
                    CatalogTaskOrchestrator.CHECKPOINT_GROUPED
                )
                checkCatalogYieldRequested(CatalogTaskOrchestrator.CHECKPOINT_GROUPED)
            } else {
                emitTelemetry(
                    updated = telemetry.copy(
                        stage = SyncStage.PERSISTING_DATABASE,
                        progressPercent = SyncStage.PERSISTING_DATABASE.endPct,
                        itemsPersisted = itemsPersisted
                    ),
                    statusText = "Saving $sectionLabel channels…",
                    forceDbWrite = false
                )
            }

            // Stage 6: FINALIZING (95..100%) — emit 100% ONLY after final commit
            emitTelemetry(
                updated = telemetry.copy(
                    stage = SyncStage.FINALIZING,
                    progressPercent = 96
                ),
                statusText = "Finalizing $sectionLabel catalog…",
                forceDbWrite = true
            )

            val finalSectionCount = streamDao.countStreams(playlist.id, streamType)
            val completedAtMs = System.currentTimeMillis()
            val currentStored = playlistDao.getPlaylistById(playlist.id) ?: playlist.encryptedForStorage()
            val updatedPlaylist = when (catType) {
                "LIVE" -> currentStored.copy(channelCount = finalSectionCount, lastSyncTimestamp = completedAtMs)
                "MOVIE" -> currentStored.copy(vodCount = finalSectionCount, lastSyncTimestamp = completedAtMs)
                else -> currentStored.copy(seriesCount = finalSectionCount, lastSyncTimestamp = completedAtMs)
            }
            playlistDao.updatePlaylist(updatedPlaylist)

            if (isVodSection) {
                syncSectionStateDao?.updateCheckpointStage(
                    playlist.id,
                    catType,
                    CatalogTaskOrchestrator.CHECKPOINT_PUBLISHED
                )
            }

            val savedEtag = if (!isCategoryScoped && streamCompletedCleanly) {
                responseEtag ?: priorEtag
            } else {
                priorEtag
            }
            val savedLastModified = if (!isCategoryScoped && streamCompletedCleanly) {
                responseLastModified ?: priorLastModified
            } else {
                priorLastModified
            }

            val completionText = if (isVodSection) {
                "${if (itemsGrouped > 0) itemsGrouped else finalSectionCount} $sectionLabel ready"
            } else {
                "Complete! Refreshed $finalSectionCount $sectionLabel items."
            }

            emitTelemetry(
                updated = telemetry.copy(
                    status = SyncStatus.COMPLETED,
                    stage = SyncStage.FINALIZING,
                    isIndeterminate = false,
                    progressPercent = 100,
                    totalDiscovered = finalSectionCount,
                    itemsDownloaded = itemsDownloaded,
                    itemsProcessed = finalSectionCount,
                    itemsUnchanged = itemsUnchanged,
                    itemsAdded = itemsAdded,
                    itemsUpdated = itemsUpdated,
                    itemsRemoved = itemsRemoved,
                    itemsSkipped = itemsSkipped,
                    itemsGrouped = itemsGrouped,
                    itemsPersisted = itemsPersisted,
                    lastSuccessfulSyncMs = completedAtMs,
                    etag = savedEtag,
                    lastModified = savedLastModified,
                    pendingUpdateAvailable = pendingWarning.isNotEmpty(),
                    pendingUpdateSummary = pendingWarning,
                    errorMessage = ""
                ),
                statusText = completionText,
                forceDbWrite = true
            )

            Result.success(Unit)
        } catch (yielded: CatalogSyncYieldedException) {
            Log.i("IptvRepository", "Section sync ($sectionType) cooperatively yielded at ${yielded.checkpointStage}")
            Result.failure(yielded)
        } catch (ce: CancellationException) {
            withContext(NonCancellable) {
                emitTelemetry(
                    updated = telemetry.copy(
                        status = SyncStatus.INTERRUPTED,
                        isIndeterminate = false,
                        lastSuccessfulSyncMs = priorLastSuccessMs,
                        etag = priorEtag,
                        lastModified = priorLastModified
                    ),
                    statusText = "$sectionLabel sync interrupted",
                    forceDbWrite = true
                )
            }
            throw ce
        } catch (e: Exception) {
            val safeErr = SecurityManager.redactSensitiveText(e.message, playlist.username, plainPassword)
            Log.e("IptvRepository", "Section sync ($sectionType) failed: $safeErr")
            val terminalStatus = if (isTransientNetworkError(e)) {
                SyncStatus.INTERRUPTED
            } else {
                SyncStatus.FAILED
            }
            emitTelemetry(
                updated = telemetry.copy(
                    status = terminalStatus,
                    isIndeterminate = false,
                    lastSuccessfulSyncMs = priorLastSuccessMs,
                    etag = priorEtag,
                    lastModified = priorLastModified,
                    errorMessage = safeErr
                ),
                statusText = if (terminalStatus == SyncStatus.INTERRUPTED) {
                    "$sectionLabel sync interrupted"
                } else {
                    "$sectionLabel sync failed"
                },
                forceDbWrite = true
            )
            Result.failure(Exception(safeErr))
        }
        }
        } finally {
            sectionLock.set(false)
        }
    }

    private fun isTransientNetworkError(error: Throwable?): Boolean {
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

    private data class SectionSyncSpec(
        val catAction: String,
        val catType: String,
        val streamAction: String,
        val streamType: String,
        val sectionLabel: String
    )

    private data class SafeRemovalOutcome(
        val itemsRemoved: Int = 0,
        val pendingWarning: String = "",
        val forceFullVodRebuild: Boolean = false
    )

    private suspend fun persistStreamDeltaBatch(
        toInsert: List<StreamEntity>,
        toUpdate: List<StreamEntity>,
        dbBatchSize: Int,
        onYieldCheck: suspend () -> Unit
    ) {
        if (toInsert.isNotEmpty()) {
            for (insertChunk in toInsert.chunked(dbBatchSize)) {
                runInDbTransaction {
                    streamDao.insertStreamsBatch(insertChunk)
                }
                PlaybackResourceGovernor.throttleIfPlaybackActive()
                onYieldCheck()
            }
        }
        if (toUpdate.isNotEmpty()) {
            for (updateChunk in toUpdate.chunked(dbBatchSize)) {
                runInDbTransaction {
                    for (u in updateChunk) {
                        streamDao.updateStreamMetadataByProviderId(
                            playlistId = u.playlistId,
                            streamType = u.streamType,
                            streamId = u.streamId,
                            categoryId = u.categoryId,
                            name = u.name,
                            streamIcon = u.streamIcon,
                            epgChannelId = u.epgChannelId,
                            rating = u.rating,
                            tvArchive = u.tvArchive,
                            tvArchiveDuration = u.tvArchiveDuration,
                            containerExtension = u.containerExtension,
                            tmdbId = u.tmdbId,
                            canonicalGroupKey = u.canonicalGroupKey,
                            versionTag = u.versionTag,
                            addedEpoch = u.addedEpoch,
                            ratingNumeric = u.ratingNumeric,
                            releaseYear = u.releaseYear,
                            genres = u.genres,
                            metadataHash = u.metadataHash
                        )
                    }
                }
                PlaybackResourceGovernor.throttleIfPlaybackActive()
                onYieldCheck()
            }
        }
    }

    private suspend fun applySafeRemovalValidation(
        playlistId: Long,
        catType: String,
        streamType: String,
        sectionLabel: String,
        isVodSection: Boolean,
        existingHashes: Map<Long, Long>,
        seenStreamIds: Set<Long>,
        priorDropRuns: Int,
        dirtyGroupKeys: MutableSet<String>,
        deleteBatchSize: Int,
        onYieldCheck: suspend () -> Unit
    ): SafeRemovalOutcome {
        val missingIds = ArrayList<Long>()
        for (existingId in existingHashes.keys) {
            if (existingId !in seenStreamIds) {
                missingIds.add(existingId)
            }
        }
        if (missingIds.isEmpty()) {
            syncSectionStateDao?.updateConsecutiveDropRuns(
                playlistId = playlistId,
                sectionType = catType,
                consecutiveDropRuns = 0
            )
            return SafeRemovalOutcome()
        }

        val guardDecision = evaluateDeletionGuard(
            previousCount = existingHashes.size,
            returnedCount = seenStreamIds.size,
            previousConsecutiveDropRuns = priorDropRuns,
            sectionLabel = sectionLabel
        )
        syncSectionStateDao?.updateConsecutiveDropRuns(
            playlistId = playlistId,
            sectionType = catType,
            consecutiveDropRuns = guardDecision.nextConsecutiveDropRuns
        )
        if (!guardDecision.allowDeletion) {
            Log.w("IptvRepository", guardDecision.warningMessage)
            return SafeRemovalOutcome(pendingWarning = guardDecision.warningMessage)
        }

        var forceFullRebuild = false
        if (isVodSection) {
            snapshotVodUserStateToTitleStore(playlistId, streamType)
            if (missingIds.size <= 200) {
                for (missingId in missingIds) {
                    val oldStream = streamDao.getStreamByProviderId(playlistId, missingId)
                    if (oldStream != null && oldStream.canonicalGroupKey.isNotBlank()) {
                        dirtyGroupKeys.add(oldStream.canonicalGroupKey)
                    }
                }
            } else {
                forceFullRebuild = true
            }
        }
        for (chunk in missingIds.chunked(deleteBatchSize)) {
            runInDbTransaction {
                streamDao.deleteStreamsByProviderIds(playlistId, streamType, chunk)
            }
            PlaybackResourceGovernor.throttleIfPlaybackActive()
            onYieldCheck()
        }
        return SafeRemovalOutcome(
            itemsRemoved = missingIds.size,
            forceFullVodRebuild = forceFullRebuild
        )
    }

    private suspend fun replaceVodCatalogGroupsInDb(
        dao: VodCatalogGroupDao,
        playlistId: Long,
        streamType: String,
        groups: List<VodCatalogGroupEntity>,
        members: List<com.example.data.model.VodGroupMemberEntity>,
        collections: List<VodCollectionEntity>
    ) {
        runInDbTransaction {
            dao.deleteGroupsByType(playlistId, streamType)
            dao.deleteGroupMembersByType(playlistId, streamType)
            if (streamType == "movie") {
                dao.deleteCollectionsForPlaylist(playlistId)
            }
            for (batch in groups.chunked(2_000)) {
                dao.insertGroupsBatch(batch)
            }
            for (batch in members.chunked(2_000)) {
                dao.insertGroupMembersBatch(batch)
            }
            if (streamType == "movie" && collections.isNotEmpty()) {
                for (batch in collections.chunked(500)) {
                    dao.insertCollectionsBatch(batch)
                }
            }
        }
    }

    companion object {
        const val DEFAULT_PAGE_SIZE = 180
        private const val EPISODE_RESUME_PREFS_NAME = "setplay_episode_resume_prefs"
        private const val VOD_PREFS_NAME = "setplay_vod_prefs_v1"
        private const val KEY_PREFERRED_VOD_LANGUAGE = "preferred_vod_language"

        /**
         * Dedicated OkHttpClient with an isolated [Dispatcher] and [ConnectionPool] reserved
         * exclusively for ExoPlayer video transport and [com.example.data.remote.WyzieSubtitleService].
         * Zero socket or dispatcher contention with background Xtream catalog sync.
         */
        val playbackOkHttpClient: OkHttpClient by lazy {
            val playbackDispatcher = Dispatcher().apply {
                maxRequests = 32
                maxRequestsPerHost = 8
            }
            OkHttpClient.Builder()
                .dispatcher(playbackDispatcher)
                .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }

        /**
         * Dedicated low-concurrency OkHttpClient for Xtream catalog synchronization and
         * [GlobalPopularityIndexManager] background downloads (`maxRequestsPerHost = 2`,
         * `readTimeout = 150s`), isolated from live/VOD video playback sockets.
         */
        val syncOkHttpClient: OkHttpClient by lazy {
            val syncDispatcher = Dispatcher().apply {
                maxRequests = 8
                maxRequestsPerHost = 2
            }
            OkHttpClient.Builder()
                .dispatcher(syncDispatcher)
                .connectionPool(ConnectionPool(4, 3, TimeUnit.MINUTES))
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(150, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }

        /**
         * Backward-compatible alias pointing to [playbackOkHttpClient].
         */
        val sharedOkHttpClient: OkHttpClient
            get() = playbackOkHttpClient

        @Volatile
        private var INSTANCE: IptvRepository? = null

        @Volatile
        private var cachedAppContext: Context? = null

        fun getInstance(context: Context): IptvRepository {
            val appContext = context.applicationContext
            cachedAppContext = appContext
            initEpisodePreferences(appContext)
            initPreferredVodLanguage(appContext)
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: run {
                    val db = StreamVaultDatabase.getInstance(appContext)
                    val repo = IptvRepository(
                        playlistDao = db.playlistDao(),
                        categoryDao = db.categoryDao(),
                        streamDao = db.streamDao(),
                        epgDao = db.epgDao(),
                        parentalDao = db.parentalSettingsDao(),
                        xtreamClient = XtreamClient(syncOkHttpClient),
                        vodGroupDao = db.vodGroupDao(),
                        database = db,
                        appContext = appContext,
                        syncSectionStateDao = db.syncSectionStateDao()
                    )
                    INSTANCE = repo
                    runCatching {
                        CatalogUpdateCheckWorker.schedulePeriodicUpdateCheck(appContext)
                    }
                    repo
                }
            }
        }

        @Volatile
        private var episodePrefs: SharedPreferences? = null
        private val episodeResumeCache = ConcurrentHashMap<String, EpisodeResumeInfo>()
        private val _episodeResumeStateFlow = MutableStateFlow<Map<String, EpisodeResumeInfo>>(emptyMap())

        fun initEpisodePreferences(context: Context) {
            cachedAppContext = context.applicationContext
            if (episodePrefs == null) {
                synchronized(this) {
                    if (episodePrefs == null) {
                        val prefs = context.applicationContext.getSharedPreferences(
                            EPISODE_RESUME_PREFS_NAME,
                            Context.MODE_PRIVATE
                        )
                        episodePrefs = prefs
                        loadEpisodePreferencesIntoCache(prefs)
                    }
                }
            }
        }

        private fun loadEpisodePreferencesIntoCache(prefs: SharedPreferences) {
            val allEntries = prefs.all
            for ((rawKey, value) in allEntries) {
                if (rawKey.endsWith("_pos") && value is Long && value > 0L) {
                    val baseKey = rawKey.removeSuffix("_pos")
                    val dur = prefs.getLong("${baseKey}_dur", 0L)
                    val ts = prefs.getLong("${baseKey}_ts", 0L)
                    episodeResumeCache[baseKey] = EpisodeResumeInfo(
                        positionMs = value,
                        durationMs = dur,
                        updatedAtMs = ts
                    )
                }
            }
            _episodeResumeStateFlow.value = episodeResumeCache.toMap()
        }

        fun resetEpisodePreferencesForTesting() {
            episodeResumeCache.clear()
            _episodeResumeStateFlow.value = emptyMap()
            episodePrefs?.edit()?.clear()?.apply()
        }

        internal const val DELETION_GUARD_MIN_CATALOG_SIZE = 100
        internal const val DELETION_GUARD_RETENTION_PERCENT = 85L
        internal const val DELETION_GUARD_REQUIRED_CONSECUTIVE_RUNS = 2

        /**
         * D2 85% Retention 2-Run Deletion Guard:
         * - Catalogs <= 100 rows or responses returning >= 85% of previous items proceed normally
         *   and reset `consecutiveDropRuns` to 0.
         * - Sudden >15% drops (`returnedCount < previousCount * 0.85`) on catalogs > 100 rows skip
         *   deletion on Run 1 (`consecutiveDropRuns -> 1`) and emit a non-fatal warning; only if
         *   confirmed on a 2nd consecutive run (`consecutiveDropRuns -> 2`) are deletions allowed
         *   and `consecutiveDropRuns` is reset to 0.
         */
        fun evaluateDeletionGuard(
            previousCount: Int,
            returnedCount: Int,
            previousConsecutiveDropRuns: Int,
            sectionLabel: String = "Catalog"
        ): DeletionGuardDecision {
            val missingCount = (previousCount - returnedCount).coerceAtLeast(0)
            val isSuddenDrop = previousCount > DELETION_GUARD_MIN_CATALOG_SIZE &&
                returnedCount.toLong() * 100L < previousCount.toLong() * DELETION_GUARD_RETENTION_PERCENT
            if (!isSuddenDrop) {
                return DeletionGuardDecision(
                    allowDeletion = true,
                    nextConsecutiveDropRuns = 0,
                    warningMessage = ""
                )
            }
            val nextDropRuns = previousConsecutiveDropRuns.coerceAtLeast(0) + 1
            return if (nextDropRuns < DELETION_GUARD_REQUIRED_CONSECUTIVE_RUNS) {
                DeletionGuardDecision(
                    allowDeletion = false,
                    nextConsecutiveDropRuns = nextDropRuns,
                    warningMessage = "Skipped removing $missingCount $sectionLabel items: provider returned partial catalog ($returnedCount/$previousCount, drop run $nextDropRuns/$DELETION_GUARD_REQUIRED_CONSECUTIVE_RUNS)"
                )
            } else {
                DeletionGuardDecision(
                    allowDeletion = true,
                    nextConsecutiveDropRuns = 0,
                    warningMessage = ""
                )
            }
        }

        @Volatile
        private var vodPrefs: SharedPreferences? = null
        private val _preferredVodLanguageFlow = MutableStateFlow(VodGroupingNormalizer.VOD_LANG_AUTO)
        val preferredVodLanguageFlow: StateFlow<String> = _preferredVodLanguageFlow.asStateFlow()

        fun initPreferredVodLanguage(context: Context) {
            val appCtx = context.applicationContext
            cachedAppContext = appCtx
            val prefs = vodPrefs ?: synchronized(this) {
                vodPrefs ?: appCtx.getSharedPreferences(VOD_PREFS_NAME, Context.MODE_PRIVATE).also {
                    vodPrefs = it
                }
            }
            val stored = VodGroupingNormalizer.normalizePreferredVodLanguageCode(
                prefs.getString(KEY_PREFERRED_VOD_LANGUAGE, VodGroupingNormalizer.VOD_LANG_AUTO)
            )
            VodGroupingNormalizer.activePreferredVodLanguage = stored
            _preferredVodLanguageFlow.value = stored
        }

        fun setPreferredVodLanguage(context: Context, languageCode: String) {
            val appCtx = context.applicationContext
            cachedAppContext = appCtx
            val prefs = vodPrefs ?: synchronized(this) {
                vodPrefs ?: appCtx.getSharedPreferences(VOD_PREFS_NAME, Context.MODE_PRIVATE).also {
                    vodPrefs = it
                }
            }
            val normalized = VodGroupingNormalizer.normalizePreferredVodLanguageCode(languageCode)
            prefs.edit().putString(KEY_PREFERRED_VOD_LANGUAGE, normalized).apply()
            VodGroupingNormalizer.activePreferredVodLanguage = normalized
            _preferredVodLanguageFlow.value = normalized
        }

        fun getPreferredVodLanguageCode(): String = _preferredVodLanguageFlow.value

        fun getEffectivePreferredVodLanguage(deviceLocale: Locale = Locale.getDefault()): String {
            return VodGroupingNormalizer.resolveEffectivePreferredLanguage(
                preferredCode = _preferredVodLanguageFlow.value,
                deviceLocale = deviceLocale
            )
        }

        internal fun resetPreferredVodLanguageForTesting(context: Context? = null) {
            val prefs = vodPrefs ?: context?.applicationContext?.getSharedPreferences(
                VOD_PREFS_NAME,
                Context.MODE_PRIVATE
            )
            prefs?.edit()?.clear()?.apply()
            vodPrefs = null
            VodGroupingNormalizer.activePreferredVodLanguage = VodGroupingNormalizer.VOD_LANG_AUTO
            _preferredVodLanguageFlow.value = VodGroupingNormalizer.VOD_LANG_AUTO
        }
    }
}
