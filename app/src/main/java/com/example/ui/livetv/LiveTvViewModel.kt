package com.example.ui.livetv

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.CategoryWithCount
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.repository.IptvRepository
import com.example.data.sync.CatalogTaskOrchestrator
import com.example.data.sync.SyncStatus
import com.example.data.sync.SyncTelemetry
import com.example.data.sync.TaskPriority
import com.example.util.StreamMetadataParser
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LiveTvQuickBucket {
    CATEGORY,
    FAVORITES,
    RECENTLY_WATCHED
}

/**
 * Pure helper converting a 1-based TV remote numeric entry ("1".."9999") into a valid
 * 0-based index within [channelList], or `null` if blank, non-numeric, out of range, or empty.
 */
fun resolveDirectChannelNumberJump(digits: String, channelList: List<StreamEntity>): Int? {
    if (channelList.isEmpty()) return null
    val trimmed = digits.trim()
    if (trimmed.isEmpty() || !trimmed.all { it.isDigit() }) return null
    val oneBased = trimmed.toIntOrNull() ?: return null
    if (oneBased !in 1..9999) return null
    val zeroBased = oneBased - 1
    return if (zeroBased in channelList.indices) zeroBased else null
}

data class BouquetClusterGroup(
    val groupKey: String,
    val displayName: String,
    val bouquets: List<CategoryWithCount>,
    val totalChannelCount: Int
)

private val BOUQUET_CLUSTER_PRIORITY_ORDER = listOf(
    "mena",
    "africa",
    "sports",
    "24_7",
    "france",
    "uk",
    "north_america",
    "spanish",
    "europe_intl",
    "general"
)

/**
 * Groups large Live TV bouquet directories (`categories.size > clusterThreshold`) into deterministic
 * regional and thematic clusters. Returns empty list for small playlists (`<= clusterThreshold`)
 * so they render directly as a flat list without extra nesting.
 */
fun groupBouquetsForDirectory(
    categories: List<CategoryWithCount>,
    clusterThreshold: Int = 15
): List<BouquetClusterGroup> {
    if (categories.size <= clusterThreshold) return emptyList()

    val classified = categories.map { category ->
        category to StreamMetadataParser.classifyBouquetIdentity(category.categoryName)
    }
    val groupedByKey = classified.groupBy { (_, identity) -> identity.groupKey }

    val orderedKeys = buildList {
        BOUQUET_CLUSTER_PRIORITY_ORDER.forEach { key ->
            if (groupedByKey.containsKey(key)) add(key)
        }
        groupedByKey.keys.forEach { key ->
            if (key !in BOUQUET_CLUSTER_PRIORITY_ORDER) add(key)
        }
    }

    return orderedKeys.mapNotNull { key ->
        val entries = groupedByKey[key].orEmpty()
        if (entries.isEmpty()) return@mapNotNull null
        val sortedBouquets = entries
            .sortedBy { (_, identity) -> identity.cleanedTitle.lowercase(Locale.ROOT) }
            .map { (cat, _) -> cat }
        BouquetClusterGroup(
            groupKey = key,
            displayName = entries.first().second.groupDisplayName,
            bouquets = sortedBouquets,
            totalChannelCount = sortedBouquets.sumOf { it.streamCount }
        )
    }
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class LiveTvViewModel(application: Application) : AndroidViewModel(application) {
    val repository = IptvRepository.getInstance(application)
    private val directoryPrefs = application.getSharedPreferences(DIRECTORY_PREFS_NAME, Context.MODE_PRIVATE)
    private var activePlaylistIdForPrefs: Long = -1L

    // Stage 1: Category Search Query (searches Live TV categories by name)
    private val _categorySearchQuery = MutableStateFlow("")
    val categorySearchQuery: StateFlow<String> = _categorySearchQuery.asStateFlow()

    // Stage 2: Currently selected category (null = Stage 1 Category Directory; non-null = Stage 2 Category Channels)
    private val _selectedCategory = MutableStateFlow<CategoryWithCount?>(null)
    val selectedCategory: StateFlow<CategoryWithCount?> = _selectedCategory.asStateFlow()

    // Stage 2 Phone Channel View Mode (false = Open-Canvas Broadcast Rail, true = Frameless Logo Wall)
    private val _isLogoWallMode = MutableStateFlow(false)
    val isLogoWallMode: StateFlow<Boolean> = _isLogoWallMode.asStateFlow()

    // TV 3-Pane quick bucket & focused channel tracking (ADR-008)
    private val _activeQuickBucket = MutableStateFlow(LiveTvQuickBucket.CATEGORY)
    val activeQuickBucket: StateFlow<LiveTvQuickBucket> = _activeQuickBucket.asStateFlow()

    private val _focusedChannelId = MutableStateFlow<Long?>(null)
    val focusedChannelId: StateFlow<Long?> = _focusedChannelId.asStateFlow()

    // Stage 2: In-category channel filter query
    private val _channelFilterQuery = MutableStateFlow("")
    val channelFilterQuery: StateFlow<String> = _channelFilterQuery.asStateFlow()

    // Progressive paging limit (starts at 180, resets on category/query change, increments by +180 on scroll)
    val pageSize: Int = PAGE_SIZE
    private val _currentLimit = MutableStateFlow(PAGE_SIZE)
    val currentLimit: StateFlow<Int> = _currentLimit.asStateFlow()
    val limit: StateFlow<Int> = _currentLimit.asStateFlow()

    // Live TV categories StateFlow with debounced search and WhileSubscribed lifecycle pausing
    val categories: StateFlow<List<CategoryWithCount>> = combine(
        repository.activePlaylist,
        _categorySearchQuery.debounce(250L).distinctUntilChanged()
    ) { playlist, query ->
        Pair(playlist?.id, query)
    }.flatMapLatest { (playlistId, query) ->
        if (playlistId == null) {
            flowOf(emptyList())
        } else {
            repository.searchCategoriesWithCounts(playlistId, "LIVE", query)
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000L),
        emptyList()
    )

    // Channels StateFlow for the selected category or TV quick bucket with debounced search and progressive paging
    val channels: StateFlow<List<StreamEntity>> = combine(
        repository.activePlaylist,
        _selectedCategory,
        _activeQuickBucket,
        _channelFilterQuery.debounce(250L).distinctUntilChanged(),
        _currentLimit
    ) { playlist, selectedCat, quickBucket, filterQuery, limit ->
        ChannelQueryParams(
            playlistId = playlist?.id,
            selectedCategory = selectedCat,
            quickBucket = quickBucket,
            filterQuery = filterQuery,
            limit = limit
        )
    }.flatMapLatest { params ->
        val playlistId = params.playlistId
        if (playlistId == null) {
            flowOf(emptyList())
        } else {
            val trimmedQuery = params.filterQuery.trim()
            when (params.quickBucket) {
                LiveTvQuickBucket.FAVORITES -> {
                    repository.getFavoriteStreams(playlistId).map { list ->
                        list.filter { stream ->
                            stream.streamType.equals("live", ignoreCase = true) &&
                                stream.isFavorite &&
                                (trimmedQuery.isEmpty() || stream.name.contains(trimmedQuery, ignoreCase = true))
                        }.take(params.limit)
                    }
                }
                LiveTvQuickBucket.RECENTLY_WATCHED -> {
                    repository.getRecentlyWatched(playlistId).map { list ->
                        list.filter { stream ->
                            stream.streamType.equals("live", ignoreCase = true) &&
                                stream.watchHistoryTimestamp > 0L &&
                                (trimmedQuery.isEmpty() || stream.name.contains(trimmedQuery, ignoreCase = true))
                        }.sortedByDescending { it.watchHistoryTimestamp }
                            .take(params.limit)
                    }
                }
                LiveTvQuickBucket.CATEGORY -> {
                    val selectedCat = params.selectedCategory
                    if (selectedCat == null) {
                        flowOf(emptyList())
                    } else {
                        val categoryFilterId = if (selectedCat.categoryId == ALL_CHANNELS_CATEGORY_ID) {
                            null
                        } else {
                            selectedCat.categoryId
                        }
                        repository.searchLiveChannels(
                            playlistId = playlistId,
                            query = trimmedQuery,
                            categoryId = categoryFilterId,
                            limit = params.limit
                        )
                    }
                }
            }
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000L),
        emptyList()
    )

    // Stage 1 Phone 3-Tier Directory Personalization & Cluster State (Zero Room Migration)
    private val _pinnedBouquetIds = MutableStateFlow<Set<String>>(emptySet())
    val pinnedBouquetIds: StateFlow<Set<String>> = _pinnedBouquetIds.asStateFlow()

    private val _recentBouquetIds = MutableStateFlow<List<String>>(emptyList())
    val recentBouquetIds: StateFlow<List<String>> = _recentBouquetIds.asStateFlow()

    private val _isFlatDirectoryMode = MutableStateFlow(false)
    val isFlatDirectoryMode: StateFlow<Boolean> = _isFlatDirectoryMode.asStateFlow()

    private val _userExpandedGroupKeys = MutableStateFlow<Set<String>?>(null)
    val expandedGroupKeys: StateFlow<Set<String>> = combine(
        categories,
        _userExpandedGroupKeys
    ) { currentCategories, userSelection ->
        if (userSelection != null) {
            userSelection
        } else {
            val firstGroupKey = groupBouquetsForDirectory(currentCategories).firstOrNull()?.groupKey
            if (firstGroupKey != null) setOf(firstGroupKey) else emptySet()
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000L),
        emptySet()
    )

    val recentLiveChannels: StateFlow<List<StreamEntity>> = repository.activePlaylist
        .flatMapLatest { playlist ->
            if (playlist == null) {
                flowOf(emptyList())
            } else {
                repository.getRecentlyWatched(playlist.id).map { list ->
                    list.filter { stream ->
                        stream.streamType.equals("live", ignoreCase = true) &&
                            stream.watchHistoryTimestamp > 0L &&
                            !StreamMetadataParser.isProviderSeparatorRow(stream.name)
                    }
                        .sortedByDescending { it.watchHistoryTimestamp }
                        .take(10)
                }
            }
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000L),
            emptyList()
        )

    val favoriteLiveCount: StateFlow<Int> = repository.activePlaylist
        .flatMapLatest { playlist ->
            if (playlist == null) {
                flowOf(0)
            } else {
                repository.getFavoriteStreams(playlist.id).map { list ->
                    list.count { stream ->
                        stream.streamType.equals("live", ignoreCase = true) && stream.isFavorite
                    }
                }
            }
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000L),
            0
        )

    fun onCategorySearchQueryChanged(query: String) {
        _categorySearchQuery.value = query
    }

    fun toggleChannelViewMode() {
        _isLogoWallMode.value = !_isLogoWallMode.value
    }

    fun selectQuickBucket(bucket: LiveTvQuickBucket) {
        _activeQuickBucket.value = bucket
        _channelFilterQuery.value = ""
        _currentLimit.value = pageSize
    }

    fun updateFocusedChannel(streamId: Long?) {
        _focusedChannelId.value = streamId
    }

    fun selectCategory(category: CategoryWithCount?) {
        if (category?.categoryId == FAVORITES_CATEGORY_ID) {
            _activeQuickBucket.value = LiveTvQuickBucket.FAVORITES
            _selectedCategory.value = category
            _channelFilterQuery.value = ""
            _currentLimit.value = pageSize
            return
        }
        _activeQuickBucket.value = LiveTvQuickBucket.CATEGORY
        _selectedCategory.value = category
        _channelFilterQuery.value = ""
        _currentLimit.value = pageSize

        if (category != null &&
            category.categoryId != ALL_CHANNELS_CATEGORY_ID &&
            category.categoryId != FAVORITES_CATEGORY_ID
        ) {
            recordRecentBouquet(category.categoryId)
        }
    }

    fun togglePinBouquet(categoryId: String) {
        val cleanedId = categoryId.trim()
        if (cleanedId.isEmpty() ||
            cleanedId == ALL_CHANNELS_CATEGORY_ID ||
            cleanedId == FAVORITES_CATEGORY_ID
        ) return
        val current = _pinnedBouquetIds.value.toMutableSet()
        if (!current.add(cleanedId)) {
            current.remove(cleanedId)
        }
        _pinnedBouquetIds.value = current
        val playlistId = activePlaylistIdForPrefs
        if (playlistId > 0L) {
            directoryPrefs.edit()
                .putString("pinned_$playlistId", current.joinToString(","))
                .apply()
        }
    }

    fun toggleGroupExpanded(groupKey: String) {
        val base = _userExpandedGroupKeys.value ?: expandedGroupKeys.value
        val updated = base.toMutableSet()
        if (!updated.add(groupKey)) {
            updated.remove(groupKey)
        }
        _userExpandedGroupKeys.value = updated
    }

    fun toggleFlatDirectoryMode() {
        _isFlatDirectoryMode.value = !_isFlatDirectoryMode.value
    }

    private fun recordRecentBouquet(categoryId: String) {
        val cleanedId = categoryId.trim()
        if (cleanedId.isEmpty()) return
        val updated = buildList {
            add(cleanedId)
            _recentBouquetIds.value.forEach { existing ->
                if (existing != cleanedId && size < MAX_RECENT_BOUQUETS) {
                    add(existing)
                }
            }
        }
        _recentBouquetIds.value = updated
        val playlistId = activePlaylistIdForPrefs
        if (playlistId > 0L) {
            directoryPrefs.edit()
                .putString("recent_$playlistId", updated.joinToString(","))
                .apply()
        }
    }

    private fun loadDirectoryPrefsForPlaylist(playlistId: Long?) {
        val resolvedId = playlistId ?: -1L
        if (resolvedId == activePlaylistIdForPrefs) return
        activePlaylistIdForPrefs = resolvedId
        if (resolvedId <= 0L) {
            _pinnedBouquetIds.value = emptySet()
            _recentBouquetIds.value = emptyList()
            return
        }
        val rawPinned = directoryPrefs.getString("pinned_$resolvedId", "").orEmpty()
        _pinnedBouquetIds.value = rawPinned
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()

        val rawRecent = directoryPrefs.getString("recent_$resolvedId", "").orEmpty()
        _recentBouquetIds.value = rawRecent
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_RECENT_BOUQUETS)
    }

    fun onChannelFilterQueryChanged(query: String) {
        _channelFilterQuery.value = query
        _currentLimit.value = pageSize
    }

    fun loadMore() {
        _currentLimit.value += pageSize
    }

    fun loadNextPage() {
        loadMore()
    }

    // Persistent Live TV sync telemetry (shared architecture with Movies & Series)
    val liveSyncTelemetry: StateFlow<SyncTelemetry> = repository.activePlaylist
        .flatMapLatest { playlist ->
            if (playlist == null) {
                flowOf(SyncTelemetry(sectionType = "LIVE"))
            } else {
                repository.observeSectionSyncState(playlist.id, "LIVE")
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), SyncTelemetry(sectionType = "LIVE"))

    private val _isRefreshingTrigger = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = combine(
        _isRefreshingTrigger,
        liveSyncTelemetry
    ) { trigger, telemetry ->
        trigger || telemetry.isActive
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), false)

    private var livePendingWakePlaylistId: Long = -1L

    init {
        viewModelScope.launch {
            repository.activePlaylist.collect { playlist ->
                loadDirectoryPrefsForPlaylist(playlist?.id)
            }
        }
        viewModelScope.launch {
            liveSyncTelemetry.collect { telemetry ->
                if (telemetry.status == SyncStatus.PENDING && telemetry.playlistId > 0L) {
                    if (livePendingWakePlaylistId != telemetry.playlistId) {
                        livePendingWakePlaylistId = telemetry.playlistId
                        CatalogTaskOrchestrator.ensureRunnerActive(
                            context = getApplication(),
                            forceWakeIfIdle = false
                        )
                    }
                } else {
                    livePendingWakePlaylistId = -1L
                }
            }
        }
    }

    fun refreshLiveTv(
        playlist: PlaylistEntity? = null,
        categoryId: String? = null,
        force: Boolean = false
    ) {
        val currentStatus = liveSyncTelemetry.value.status
        if (currentStatus == SyncStatus.RUNNING || _isRefreshingTrigger.value) return
        val isResumingInterrupted = currentStatus == SyncStatus.INTERRUPTED
        val isResumingFailed = currentStatus == SyncStatus.FAILED
        val resolvedCatId = if (isResumingInterrupted || isResumingFailed) {
            null
        } else {
            categoryId?.trim()?.takeIf {
                it.isNotEmpty() &&
                    it != ALL_CHANNELS_CATEGORY_ID &&
                    it != FAVORITES_CATEGORY_ID
            }
        }
        viewModelScope.launch {
            val target = playlist ?: repository.getActivePlaylistOnce() ?: return@launch
            _isRefreshingTrigger.value = true
            try {
                if (isResumingInterrupted || (isResumingFailed && resolvedCatId == null)) {
                    CatalogTaskOrchestrator.resumeSection(
                        context = getApplication(),
                        playlistId = target.id,
                        sectionType = "LIVE"
                    )
                } else if (resolvedCatId != null) {
                    CatalogTaskOrchestrator.enqueueSection(
                        context = getApplication(),
                        playlistId = target.id,
                        sectionType = "LIVE",
                        priority = TaskPriority.CATEGORY_REFRESH,
                        categoryId = resolvedCatId,
                        forceFull = force
                    )
                } else {
                    CatalogTaskOrchestrator.enqueueSection(
                        context = getApplication(),
                        playlistId = target.id,
                        sectionType = "LIVE",
                        priority = TaskPriority.USER_SECTION_SYNC,
                        categoryId = null,
                        forceFull = force
                    )
                }
            } finally {
                _isRefreshingTrigger.value = false
            }
        }
    }

    fun resumeLiveTv(playlist: PlaylistEntity? = null) {
        if (liveSyncTelemetry.value.status == SyncStatus.RUNNING || _isRefreshingTrigger.value) return
        viewModelScope.launch {
            val target = playlist ?: repository.getActivePlaylistOnce() ?: return@launch
            _isRefreshingTrigger.value = true
            try {
                CatalogTaskOrchestrator.resumeSection(
                    context = getApplication(),
                    playlistId = target.id,
                    sectionType = "LIVE"
                )
            } finally {
                _isRefreshingTrigger.value = false
            }
        }
    }

    fun dismissPendingUpdate(playlist: PlaylistEntity? = null) {
        viewModelScope.launch {
            val target = playlist ?: repository.getActivePlaylistOnce() ?: return@launch
            repository.markPendingUpdate(target.id, "LIVE", "")
        }
    }

    fun toggleFavorite(streamId: Long, currentFav: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.toggleFavorite(streamId, !currentFav)
        }
    }

    fun removeFromRecentlyWatched(stream: StreamEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.removeFromRecentlyWatched(stream.id)
        }
    }

    fun clearRecentlyWatched() {
        viewModelScope.launch(Dispatchers.IO) {
            val playlistId = repository.getActivePlaylistOnce()?.id ?: return@launch
            repository.clearRecentlyWatchedLive(playlistId)
        }
    }

    private data class ChannelQueryParams(
        val playlistId: Long?,
        val selectedCategory: CategoryWithCount?,
        val quickBucket: LiveTvQuickBucket,
        val filterQuery: String,
        val limit: Int
    )

    companion object {
        const val PAGE_SIZE = 180
        const val ALL_CHANNELS_CATEGORY_ID = "__ALL_LIVE_CHANNELS__"
        const val FAVORITES_CATEGORY_ID = "__FAVORITES__"
        private const val DIRECTORY_PREFS_NAME = "setplay_livetv_directory_prefs"
        private const val MAX_RECENT_BOUQUETS = 6
    }
}
