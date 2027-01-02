package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.FavoriteTeamEntity
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.model.TournamentPreferenceEntity
import com.example.data.remote.AppUpdateState
import com.example.data.remote.GitHubUpdateChecker
import com.example.data.repository.ApiKeyValidationResult
import com.example.data.repository.CompetitionCategory
import com.example.data.repository.FootballMatch
import com.example.data.repository.FootballRepository
import com.example.data.repository.FootballTeam
import com.example.data.repository.IptvRepository
import com.example.data.repository.KickoffProviderId
import com.example.data.repository.KickoffSourceHealthState
import com.example.data.repository.LiveScoreSyncState
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchFullDossier
import com.example.data.repository.MatchLineupsData
import com.example.data.repository.MatchStatus
import com.example.data.repository.MenaChannelMatchResult
import com.example.data.repository.SeasonTimeMode
import com.example.data.repository.SyncProgress
import com.example.data.repository.UserCountryZone
import com.example.data.repository.UserZoneRegistry
import com.example.data.model.SyncDeltaRecordEntity
import com.example.data.source.IptvSourceType
import com.example.data.sync.CatalogTaskOrchestrator
import com.example.data.sync.EphemeralPairingSession
import com.example.data.sync.HybridLogicalClock
import com.example.data.sync.PairedDeviceRecord
import com.example.data.sync.RemoteControlCommand
import com.example.data.sync.RemoteNavMirrorCommand
import com.example.data.sync.RemotePlayCommand
import com.example.data.sync.SyncCapabilityRegistry
import com.example.data.sync.SyncCommandType
import com.example.data.sync.SyncCoordinator
import com.example.data.sync.SyncDeltaEngine
import com.example.data.sync.SyncDomainHandler
import com.example.data.sync.SyncDomainId
import com.example.data.sync.SyncHelloFrame
import com.example.data.sync.SyncPlaybackErrorCode
import com.example.data.sync.SyncRole
import com.example.data.sync.SyncSessionLifecycleState
import com.example.data.sync.TransportConnectionState
import com.example.data.sync.TvStateSnapshot
import com.example.data.sync.SyncDiagnosticsState
import com.example.data.sync.TvSyncManager
import com.example.data.sync.TvSyncSessionState
import com.example.data.sync.VaultBackupCrypto
import com.example.data.sync.VaultBackupManager
import com.example.data.sync.VaultBackupState
import com.example.data.sync.VaultRestoreMode
import com.example.data.sync.VaultSyncPayload
import com.example.data.sync.formatSyncedDomainLabels
import com.example.player.core.PlayerTrackManager
import com.example.ui.home.KickoffUiPreferences
import org.json.JSONObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import okhttp3.OkHttpClient

enum class AppScreen {
    HOME,
    LIVE_TV,
    MOVIES,
    SERIES,
    FAVORITES,
    PLAYLISTS,
    PARENTAL_SETTINGS
}

sealed class ConnectionTestState {
    data object Idle : ConnectionTestState()
    data object Testing : ConnectionTestState()
    data class Success(
        val status: String,
        val expDate: String,
        val activeCons: String,
        val maxConnections: String,
        val serverProtocol: String
    ) : ConnectionTestState()
    data class Error(val message: String) : ConnectionTestState()
}

data class BeinChannelMatcherState(
    val match: FootballMatch,
    val favoriteMatchedStreams: List<StreamEntity> = emptyList(),
    val livePlaylistCandidates: List<StreamEntity> = emptyList(),
    val matchedStreams: List<StreamEntity> = emptyList(),
    val resolvedChannelLabel: String = match.beinChannel,
    val resolvedProviderName: String = match.menaProviderName,
    val usedMenaFallbackProvider: Boolean = false,
    val availableMenaChannelOptions: List<String> = (listOf(match.beinChannel) + match.fallbackMenaChannels).distinct(),
    val optionsAvailableInFavorites: Set<String> = emptySet(),
    val requiresAddToFavoritesPrompt: Boolean = false,
    val missingFavoriteNotificationMessage: String =
        "\"${match.beinChannel}\" is not in your Favorites yet. Please test and add \"${match.beinChannel}\" to your Favorites first to watch this game.",
    val isLoading: Boolean = false,
    val activePlaylistId: Long? = null,
    val hasActivePlaylist: Boolean = true,
    val lookupErrorMessage: String? = null,
    val savingStreamId: Long? = null,
    val saveErrorMessage: String? = null,
    val requestSessionId: Long = 0L
)

data class LiveGoalAlertEvent(
    val alertId: String,
    val match: FootballMatch,
    val scoringTeamName: String,
    val homeTeamName: String,
    val awayTeamName: String,
    val homeScore: Int,
    val awayScore: Int,
    val minuteLabel: String,
    val isFavoriteTeamGoal: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val database = StreamVaultDatabase.getInstance(application)
    val repository = IptvRepository.getInstance(application)

    val footballRepository = FootballRepository(
        context = application,
        favoriteTeamDao = database.favoriteTeamDao(),
        tournamentPreferenceDao = database.tournamentPreferenceDao(),
        streamDao = database.streamDao()
    )

    val allPlaylists: StateFlow<List<PlaylistEntity>> = repository.allPlaylists.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        emptyList()
    )

    val activePlaylist: StateFlow<PlaylistEntity?> = repository.activePlaylist.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        null
    )

    val activeAccountInfoStream: StateFlow<StreamEntity?> = activePlaylist.flatMapLatest { playlist ->
        if (playlist == null || IptvSourceType.fromWireValue(playlist.sourceType) != IptvSourceType.XTREAM) {
            flowOf(null)
        } else {
            flow {
                emit(repository.findProviderAccountInfoStream(playlist.id))
            }.flowOn(Dispatchers.IO)
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        null
    )

    val recentlyWatched: StateFlow<List<StreamEntity>> = activePlaylist.flatMapLatest { playlist ->
        if (playlist == null) flowOf(emptyList()) else repository.getRecentlyWatched(playlist.id)
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        emptyList()
    )

    val favorites: StateFlow<List<StreamEntity>> = activePlaylist.flatMapLatest { playlist ->
        if (playlist == null) flowOf(emptyList()) else repository.getFavoriteStreams(playlist.id)
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        emptyList()
    )

    val syncProgress: StateFlow<SyncProgress> = repository.syncProgress

    private val _currentScreen = MutableStateFlow(AppScreen.HOME)
    val currentScreen: StateFlow<AppScreen> = _currentScreen.asStateFlow()

    // Parental PIN authorization session state (cleared when lock resets)
    private val _isParentalUnlockedThisSession = MutableStateFlow(false)
    val isParentalUnlockedThisSession: StateFlow<Boolean> = _isParentalUnlockedThisSession.asStateFlow()

    // Connection tester state for Add/Edit/Hero Dashboard
    private val _connectionTestState = MutableStateFlow<ConnectionTestState>(ConnectionTestState.Idle)
    val connectionTestState: StateFlow<ConnectionTestState> = _connectionTestState.asStateFlow()

    // =========================================================================
    // KickOff Arena State (USER's Zone, 5-Day Matchday Timeline, Broadcasters & Favorites Matcher)
    // =========================================================================
    private val _selectedCountryZone = MutableStateFlow(footballRepository.getSelectedCountryZone())
    val selectedCountryZone: StateFlow<UserCountryZone> = _selectedCountryZone.asStateFlow()

    private val _selectedSeasonTimeMode = MutableStateFlow(footballRepository.getSelectedSeasonTimeMode())
    val selectedSeasonTimeMode: StateFlow<SeasonTimeMode> = _selectedSeasonTimeMode.asStateFlow()

    private val _manualTimeOffsetMinutes = MutableStateFlow(footballRepository.getManualTimeOffsetMinutes())
    val manualTimeOffsetMinutes: StateFlow<Int> = _manualTimeOffsetMinutes.asStateFlow()

    private var zoneUpdateJob: Job? = null
    private val zoneUpdateGeneration = AtomicLong(0L)
    private val zonePrefsWriteMutex = Mutex()
    private var scheduleRefreshJob: Job? = null
    private var zoneChangedDuringOnboarding: Boolean = false

    internal suspend fun awaitPendingZoneUpdate() {
        zoneUpdateJob?.join()
    }

    private suspend fun persistLatestZoneClockPreferences(expectedGeneration: Long) {
        zonePrefsWriteMutex.withLock {
            if (zoneUpdateGeneration.get() != expectedGeneration) return@withLock
            val latestZone = _selectedCountryZone.value
            val latestOffset = _manualTimeOffsetMinutes.value
            val latestMode = _selectedSeasonTimeMode.value
            withContext(Dispatchers.IO) {
                footballRepository.saveZoneClockPreferences(
                    countryCode = latestZone.countryCode,
                    manualOffsetMinutes = latestOffset,
                    seasonTimeMode = latestMode
                )
            }
        }
    }

    private val _showCountryZoneModal = MutableStateFlow(false)
    val showCountryZoneModal: StateFlow<Boolean> = _showCountryZoneModal.asStateFlow()

    val favoriteTeams: StateFlow<List<FavoriteTeamEntity>> =
        footballRepository.favoriteTeamsFlow.stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            emptyList()
        )

    val tournamentPreferences: StateFlow<List<TournamentPreferenceEntity>> =
        footballRepository.tournamentPreferencesFlow.stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            emptyList()
        )

    private val _showFirstTimeTeamsOnboarding = MutableStateFlow(!footballRepository.hasCompletedTeamsOnboarding())
    val showFirstTimeTeamsOnboarding: StateFlow<Boolean> = _showFirstTimeTeamsOnboarding.asStateFlow()

    private val _showCustomizeTeamsModal = MutableStateFlow(false)
    val showCustomizeTeamsModal: StateFlow<Boolean> = _showCustomizeTeamsModal.asStateFlow()

    private val _kickoffUiPreferences = MutableStateFlow(footballRepository.getKickoffUiPreferences())
    val kickoffUiPreferences: StateFlow<KickoffUiPreferences> = _kickoffUiPreferences.asStateFlow()

    private val _kickoffSettingsInitialDomain = MutableStateFlow(0)
    val kickoffSettingsInitialDomain: StateFlow<Int> = _kickoffSettingsInitialDomain.asStateFlow()

    private val _selectedMatchDay = MutableStateFlow(MatchDayTab.TODAY)
    val selectedMatchDay: StateFlow<MatchDayTab> = _selectedMatchDay.asStateFlow()

    private val _selectedTournamentFilter = MutableStateFlow("ALL")
    val selectedTournamentFilter: StateFlow<String> = _selectedTournamentFilter.asStateFlow()

    private val _selectedCompetitionCategory = MutableStateFlow<CompetitionCategory?>(null)
    val selectedCompetitionCategory: StateFlow<CompetitionCategory?> = _selectedCompetitionCategory.asStateFlow()

    private val _collapsedTournamentIds = MutableStateFlow<Set<String>>(emptySet())
    val collapsedTournamentIds: StateFlow<Set<String>> = _collapsedTournamentIds.asStateFlow()

    private val kickoffPrefs = application.getSharedPreferences(KICKOFF_PINNED_PREFS_NAME, android.content.Context.MODE_PRIVATE)
    private val _pinnedMatchIds = MutableStateFlow<Set<String>>(
        kickoffPrefs.getStringSet(KEY_PINNED_MATCH_IDS, emptySet())?.toSet() ?: emptySet()
    )
    val pinnedMatchIds: StateFlow<Set<String>> = _pinnedMatchIds.asStateFlow()

    private val _matchesByDay = MutableStateFlow<Map<MatchDayTab, List<FootballMatch>>>(emptyMap())
    val matchesByDay: StateFlow<Map<MatchDayTab, List<FootballMatch>>> = _matchesByDay.asStateFlow()

    private val _todayMatches = MutableStateFlow<List<FootballMatch>>(emptyList())
    val todayMatches: StateFlow<List<FootballMatch>> = _todayMatches.asStateFlow()

    private val _tomorrowMatches = MutableStateFlow<List<FootballMatch>>(emptyList())
    val tomorrowMatches: StateFlow<List<FootballMatch>> = _tomorrowMatches.asStateFlow()

    private val _isLoadingMatches = MutableStateFlow(false)
    val isLoadingMatches: StateFlow<Boolean> = _isLoadingMatches.asStateFlow()

    private val dayFetchLock = Any()
    private val inFlightDayFetchJobs = mutableMapOf<MatchDayTab, Job>()

    @Volatile
    internal var dayMatchesFetcherOverrideForTesting: (suspend (MatchDayTab) -> List<FootballMatch>)? = null

    internal fun seedMatchesByDayForTesting(map: Map<MatchDayTab, List<FootballMatch>>) {
        initBootstrapJob?.cancel()
        scheduleRefreshJob?.cancel()
        livePollingJob?.cancel()
        synchronized(dayFetchLock) {
            inFlightDayFetchJobs.values.forEach { it.cancel() }
            inFlightDayFetchJobs.clear()
        }
        _isLoadingMatches.value = false
        _matchesByDay.value = map
        _todayMatches.value = map[MatchDayTab.TODAY].orEmpty()
        _tomorrowMatches.value = map[MatchDayTab.TOMORROW].orEmpty()
    }

    internal suspend fun awaitAllInFlightDayFetches() {
        val jobs = synchronized(dayFetchLock) { inFlightDayFetchJobs.values.toList() }
        jobs.forEach { it.join() }
    }

    private val _teamSearchQuery = MutableStateFlow("")
    val teamSearchQuery: StateFlow<String> = _teamSearchQuery.asStateFlow()

    private val _teamSearchResults = MutableStateFlow<List<FootballTeam>>(emptyList())
    val teamSearchResults: StateFlow<List<FootballTeam>> = _teamSearchResults.asStateFlow()

    private val _isSearchingTeams = MutableStateFlow(false)
    val isSearchingTeams: StateFlow<Boolean> = _isSearchingTeams.asStateFlow()

    private val _beinChannelMatcherState = MutableStateFlow<BeinChannelMatcherState?>(null)
    val beinChannelMatcherState: StateFlow<BeinChannelMatcherState?> = _beinChannelMatcherState.asStateFlow()

    private val matcherRequestGeneration = AtomicLong(0L)
    private val matcherPlaybackDispatchedGeneration = AtomicLong(-1L)
    private var matcherLookupJob: Job? = null
    private var matcherPinAndPlayJob: Job? = null
    private var hasObservedInitialActivePlaylist: Boolean = false
    private var lastObservedActivePlaylistId: Long? = null

    internal var matcherLookupExecutorOverride: (suspend (playlistId: Long, match: FootballMatch, channelLabel: String) -> MenaChannelMatchResult)? = null
    internal var matcherPersistFavoriteOverride: (suspend (streamId: Long, isFavorite: Boolean) -> Unit)? = null
    internal var matcherActivePlaylistOverride: (() -> PlaylistEntity?)? = null

    private val _selectedMatchDossier = MutableStateFlow<MatchFullDossier?>(null)
    val selectedMatchDossier: StateFlow<MatchFullDossier?> = _selectedMatchDossier.asStateFlow()

    private val _isLoadingMatchDossier = MutableStateFlow(false)
    val isLoadingMatchDossier: StateFlow<Boolean> = _isLoadingMatchDossier.asStateFlow()

    private val _liveScoreSyncState = MutableStateFlow(LiveScoreSyncState())
    val liveScoreSyncState: StateFlow<LiveScoreSyncState> = _liveScoreSyncState.asStateFlow()

    val kickoffSourceHealth: StateFlow<List<KickoffSourceHealthState>> =
        footballRepository.sourceMonitor.sourceHealthFlow

    val kickoffSourceAlert: StateFlow<String?> =
        footballRepository.sourceMonitor.activeSourceAlertFlow

    private val _isCheckingSourcesHealth = MutableStateFlow(false)
    val isCheckingSourcesHealth: StateFlow<Boolean> = _isCheckingSourcesHealth.asStateFlow()

    // In-Player Live Goal Alert State (auto-dismissed after 5 seconds)
    private val _activeGoalAlert = MutableStateFlow<LiveGoalAlertEvent?>(null)
    val activeGoalAlert: StateFlow<LiveGoalAlertEvent?> = _activeGoalAlert.asStateFlow()

    // Local Wi-Fi Phone ↔ TV QR Companion & Sync Engine
    val tvSyncManager = TvSyncManager(application)
    val tvSyncState: StateFlow<TvSyncSessionState> = tvSyncManager.sessionState
    val tvStateSnapshot: StateFlow<TvStateSnapshot> = tvSyncManager.tvStateSnapshot
    val tvSyncLifecycleState: StateFlow<SyncSessionLifecycleState> = tvSyncManager.lifecycleState

    private val _syncDiagnostics = MutableStateFlow(SyncDiagnosticsState())
    val syncDiagnostics: StateFlow<SyncDiagnosticsState> = _syncDiagnostics.asStateFlow()

    private val _appUpdateState = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val appUpdateState: StateFlow<AppUpdateState> = _appUpdateState.asStateFlow()

    private val _vaultBackupState = MutableStateFlow<VaultBackupState>(VaultBackupState.Idle)
    val vaultBackupState: StateFlow<VaultBackupState> = _vaultBackupState.asStateFlow()

    private val updateHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val _pairedDevices = MutableStateFlow(tvSyncManager.pairingController.getPairedDevices())
    val pairedDevices: StateFlow<List<PairedDeviceRecord>> = _pairedDevices.asStateFlow()

    private val _activePairingSession = MutableStateFlow<EphemeralPairingSession?>(
        if (tvSyncManager.getV2WebSocketServer() != null) {
            tvSyncManager.pairingController.getActivePairingSession()
                ?: tvSyncManager.pairingController.startOrRotatePairingSession()
        } else {
            null
        }
    )
    val activePairingSession: StateFlow<EphemeralPairingSession?> = _activePairingSession.asStateFlow()

    private val _tvSyncErrorMessage = MutableStateFlow<String?>(null)
    val tvSyncErrorMessage: StateFlow<String?> = _tvSyncErrorMessage.asStateFlow()

    private val _pendingIncomingAccountImport = MutableStateFlow<VaultSyncPayload?>(null)
    val pendingIncomingAccountImport: StateFlow<VaultSyncPayload?> = _pendingIncomingAccountImport.asStateFlow()

    private val hlcLock = Any()
    private var lastLocalHlc: HybridLogicalClock? = null

    private val localEditionName: String =
        if (com.example.util.EditionResolver.resolveEdition(application) == com.example.util.SetPlayEdition.TV) {
            "TV"
        } else {
            "PHONE"
        }
    @Volatile
    private var lastKnownLocalMaxRevision: Long = 0L
    @Volatile
    private var pendingLivePushMinRevision: Long = Long.MAX_VALUE
    @Volatile
    private var suppressSubtitlePrefDelta: Boolean = false
    @Volatile
    private var lastAppliedRemoteSubtitleLang: String? = null
    @Volatile
    private var lastAppliedRemoteSubtitleScale: Float? = null

    private val subtitlePrefs by lazy {
        getApplication<Application>().getSharedPreferences(
            com.example.ui.player.PlayerViewModel.SUBTITLE_PREFS_NAME,
            android.content.Context.MODE_PRIVATE
        )
    }
    private val playerPrefs by lazy {
        getApplication<Application>().getSharedPreferences(
            com.example.ui.player.PlayerViewModel.PLAYER_PREFS_NAME,
            android.content.Context.MODE_PRIVATE
        )
    }
    private val subtitlePrefChangeListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (suppressSubtitlePrefDelta) return@OnSharedPreferenceChangeListener
        when (key) {
            com.example.ui.player.PlayerViewModel.KEY_LAST_SUBTITLE_LANG -> {
                val lang = prefs.getString(key, "").orEmpty().trim()
                if (lang.isNotEmpty() && lang != lastAppliedRemoteSubtitleLang) {
                    viewModelScope.launch(Dispatchers.IO) {
                        runCatching {
                            recordSyncDeltaMutation(
                                domain = SyncDeltaEngine.DOMAIN_PREFERENCE,
                                recordKey = "pref:subtitle_lang",
                                payloadJson = JSONObject().put("value", lang).toString(),
                                isDeleted = false
                            )
                        }
                    }
                }
            }
            PlayerTrackManager.KEY_SUBTITLE_SCALE_FACTOR -> {
                val scale = prefs.getFloat(key, PlayerTrackManager.DEFAULT_SUBTITLE_SCALE)
                if (lastAppliedRemoteSubtitleScale == null || kotlin.math.abs(scale - (lastAppliedRemoteSubtitleScale ?: scale)) >= 0.001f) {
                    viewModelScope.launch(Dispatchers.IO) {
                        runCatching {
                            recordSyncDeltaMutation(
                                domain = SyncDeltaEngine.DOMAIN_PREFERENCE,
                                recordKey = "pref:subtitle_scale",
                                payloadJson = JSONObject().put("value", scale.toDouble()).toString(),
                                isDeleted = false
                            )
                        }
                    }
                }
            }
        }
    }

    private val syncCoordinator: SyncCoordinator = SyncCoordinator(
        handlers = listOf(
            object : SyncDomainHandler {
                override val domainId: String = SyncDomainId.LIBRARY_FAVORITES
                override fun matchesRecord(record: SyncDeltaRecordEntity): Boolean =
                    SyncDomainId.fromLegacyDomainAndKey(record.domain, record.recordKey) == domainId
                override suspend fun applyRecord(record: SyncDeltaRecordEntity) {
                    val activeId = (activePlaylist.value ?: repository.getActivePlaylistOnce())?.id ?: return
                    val payloadObj = runCatching { JSONObject(record.payloadJson) }.getOrNull()
                    val keyParts = record.recordKey.split(":")
                    val providerStreamId = payloadObj?.optLong("streamId", 0L)?.takeIf { it > 0L }
                        ?: keyParts.lastOrNull()?.toLongOrNull()
                    if (providerStreamId != null && providerStreamId > 0L) {
                        val localStream = database.streamDao().getStreamByProviderId(activeId, providerStreamId)
                        if (localStream != null) {
                            database.streamDao().toggleFavorite(localStream.id, !record.isDeleted)
                        }
                    }
                }
            },
            object : SyncDomainHandler {
                override val domainId: String = SyncDomainId.LIBRARY_WATCH_STATE
                override fun matchesRecord(record: SyncDeltaRecordEntity): Boolean =
                    SyncDomainId.fromLegacyDomainAndKey(record.domain, record.recordKey) == domainId
                override suspend fun applyRecord(record: SyncDeltaRecordEntity) {
                    val activeId = (activePlaylist.value ?: repository.getActivePlaylistOnce())?.id ?: return
                    val payloadObj = runCatching { JSONObject(record.payloadJson) }.getOrNull()
                    val keyParts = record.recordKey.split(":")
                    val inferredType = payloadObj?.optString("streamType", "")?.trim().orEmpty()
                        .ifBlank { keyParts.getOrNull(1).orEmpty() }
                        .lowercase(Locale.ROOT)
                    val providerStreamId = payloadObj?.optLong("streamId", 0L)?.takeIf { it > 0L }
                        ?: payloadObj?.optLong("episodeId", 0L)?.takeIf { it > 0L }
                        ?: keyParts.lastOrNull()?.toLongOrNull()
                        ?: return
                    if (providerStreamId <= 0L) return

                    val isCompleted = payloadObj?.optBoolean("isCompleted", false) == true
                    if (record.isDeleted || isCompleted) {
                        val localStream = database.streamDao().getStreamByProviderId(activeId, providerStreamId)
                        if (localStream != null) {
                            repository.removeFromContinueWatching(localStream, emitSyncDelta = false)
                        }
                        return
                    }

                    val posMs = (payloadObj?.optLong("positionMs", payloadObj.optLong("lastPositionMs", 0L)) ?: 0L)
                        .coerceAtLeast(0L)
                    val durMs = (payloadObj?.optLong("durationMs", 0L) ?: 0L).coerceAtLeast(0L)
                    val isSeries = inferredType == "series" || (payloadObj?.has("episodeId") == true)
                    if (isSeries) {
                        repository.saveEpisodePositionMs(activeId, providerStreamId, posMs)
                        repository.savePlaybackProgressTick(
                            playlistId = activeId,
                            streamId = providerStreamId,
                            streamType = "series",
                            positionMs = posMs,
                            durationMs = durMs,
                            emitSyncDelta = false
                        )
                    } else {
                        repository.savePlaybackProgressTick(
                            playlistId = activeId,
                            streamId = providerStreamId,
                            streamType = "movie",
                            positionMs = posMs,
                            durationMs = durMs,
                            emitSyncDelta = false
                        )
                        val localStream = database.streamDao().getStreamByProviderId(activeId, providerStreamId)
                        if (localStream != null) {
                            database.streamDao().updatePlaybackPosition(
                                id = localStream.id,
                                positionMs = posMs,
                                timestamp = System.currentTimeMillis()
                            )
                        }
                    }
                }
            },
            object : SyncDomainHandler {
                override val domainId: String = SyncDomainId.KICKOFF_TEAMS
                override fun matchesRecord(record: SyncDeltaRecordEntity): Boolean =
                    SyncDomainId.fromLegacyDomainAndKey(record.domain, record.recordKey) == domainId
                override suspend fun applyRecord(record: SyncDeltaRecordEntity) {
                    val payloadObj = runCatching { JSONObject(record.payloadJson) }.getOrNull()
                    val teamId = payloadObj?.optString("teamId", "")?.takeIf { it.isNotBlank() }
                        ?: record.recordKey.substringAfter("team:", "").trim()
                    if (teamId.isNotEmpty()) {
                        if (record.isDeleted) {
                            database.favoriteTeamDao().removeFavoriteTeam(teamId)
                        } else {
                            val teamName = payloadObj?.optString("teamName", "").orEmpty().ifBlank { teamId }
                            database.favoriteTeamDao().insertFavoriteTeam(
                                FavoriteTeamEntity(
                                    teamId = teamId,
                                    teamName = teamName,
                                    shortName = payloadObj?.optString("shortName", "").orEmpty(),
                                    badgeUrl = payloadObj?.optString("badgeUrl", "").orEmpty(),
                                    country = payloadObj?.optString("country", "").orEmpty(),
                                    primaryLeague = payloadObj?.optString("primaryLeague", "").orEmpty()
                                )
                            )
                        }
                    }
                }
            },
            object : SyncDomainHandler {
                override val domainId: String = SyncDomainId.KICKOFF_REGION
                override fun matchesRecord(record: SyncDeltaRecordEntity): Boolean =
                    SyncDomainId.fromLegacyDomainAndKey(record.domain, record.recordKey) == domainId
                override suspend fun applyRecord(record: SyncDeltaRecordEntity) {
                    if (record.isDeleted) return
                    val payloadObj = runCatching { JSONObject(record.payloadJson) }.getOrNull() ?: return
                    val zoneCode = payloadObj.optString("value", payloadObj.optString("countryCode", "")).trim()
                    if (zoneCode.isNotEmpty() && !zoneCode.equals(_selectedCountryZone.value.countryCode, ignoreCase = true)) {
                        selectCountryZone(zoneCode, recordDelta = false)
                    }
                }
            },
            object : SyncDomainHandler {
                override val domainId: String = SyncDomainId.PLAYER_PREFERENCES
                override fun matchesRecord(record: SyncDeltaRecordEntity): Boolean =
                    SyncDomainId.fromLegacyDomainAndKey(record.domain, record.recordKey) == domainId
                override suspend fun applyRecord(record: SyncDeltaRecordEntity) {
                    if (record.isDeleted) return
                    val payloadObj = runCatching { JSONObject(record.payloadJson) }.getOrNull() ?: return
                    val prefKey = record.recordKey.trim().lowercase(Locale.ROOT)
                    suppressSubtitlePrefDelta = true
                    try {
                        when (prefKey) {
                            "pref:subtitle_lang" -> {
                                val lang = payloadObj.optString("value", payloadObj.optString("lang", "")).trim()
                                if (lang.isNotEmpty()) {
                                    lastAppliedRemoteSubtitleLang = lang
                                    subtitlePrefs.edit()
                                        .putString(com.example.ui.player.PlayerViewModel.KEY_LAST_SUBTITLE_LANG, lang)
                                        .commit()
                                }
                            }
                            "pref:subtitle_scale" -> {
                                val rawScale = payloadObj.optDouble("value", Double.NaN)
                                if (!rawScale.isNaN() && rawScale > 0.0) {
                                    val clamped = rawScale.toFloat().coerceIn(
                                        PlayerTrackManager.MIN_SUBTITLE_SCALE,
                                        PlayerTrackManager.MAX_SUBTITLE_SCALE
                                    )
                                    lastAppliedRemoteSubtitleScale = clamped
                                    playerPrefs.edit()
                                        .putFloat(PlayerTrackManager.KEY_SUBTITLE_SCALE_FACTOR, clamped)
                                        .commit()
                                }
                            }
                        }
                    } finally {
                        suppressSubtitlePrefDelta = false
                    }
                }
            }
        )
    )

    private val _editionOverride = MutableStateFlow(com.example.util.EditionResolver.runtimeEditionOverride)
    val editionOverride: StateFlow<com.example.util.SetPlayEdition?> = _editionOverride.asStateFlow()

    @Volatile
    var isTvInFullScreenPlayback: Boolean = false

    private var teamSearchJob: Job? = null
    private var livePollingJob: Job? = null
    private var goalAlertDismissJob: Job? = null
    private var initBootstrapJob: Job? = null
    @Volatile
    private var isAppInBackground: Boolean = false

    init {
        repository.onLocalSyncDeltaEvent = { domain, recordKey, payloadJson, isDeleted ->
            recordSyncDeltaMutation(
                domain = domain,
                recordKey = recordKey,
                payloadJson = payloadJson,
                isDeleted = isDeleted
            )
        }
        subtitlePrefs.registerOnSharedPreferenceChangeListener(subtitlePrefChangeListener)
        playerPrefs.registerOnSharedPreferenceChangeListener(subtitlePrefChangeListener)
        tvSyncManager.localHelloProvider = {
            SyncHelloFrame(
                protocolVersion = SyncHelloFrame.CURRENT_PROTOCOL_VERSION,
                appVersionCode = BuildConfig.VERSION_CODE,
                deviceId = tvSyncManager.getLocalSyncDeviceId(),
                deviceName = TvSyncManager.getLocalDeviceName(),
                edition = localEditionName,
                installId = tvSyncManager.getLocalInstallId(),
                isFreshInstall = (lastKnownLocalMaxRevision == 0L),
                capabilities = SyncCapabilityRegistry.defaultCapabilitiesForEdition(localEditionName),
                supportedMatchDays = SyncCapabilityRegistry.defaultSupportedMatchDaysForEdition(localEditionName)
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                lastKnownLocalMaxRevision = database.syncDeltaDao().getMaxRevision() ?: 0L
                val pending = computePendingLocalChangesCount()
                _syncDiagnostics.update { it.copy(pendingLocalChangesCount = pending) }
            }
        }
        viewModelScope.launch {
            repository.activePlaylist
                .map { it?.id }
                .distinctUntilChanged()
                .collect { newPlaylistId ->
                    if (matcherActivePlaylistOverride == null) {
                        onObservedActivePlaylistIdChanged(newPlaylistId)
                    }
                }
        }
        viewModelScope.launch(Dispatchers.IO) {
            combine(
                tvSyncManager.negotiatedSession,
                tvSyncManager.lifecycleState
            ) { session, lifecycle ->
                session to lifecycle
            }.collect { (session, lifecycle) ->
                val isConnected = lifecycle == SyncSessionLifecycleState.CONNECTED ||
                    lifecycle == SyncSessionLifecycleState.TV_PLAYBACK_ACTIVE ||
                    lifecycle == SyncSessionLifecycleState.SWITCHING_MEDIA
                val protocolVersion = when {
                    session != null -> session.protocolVersion
                    isConnected && (tvSyncState.value.v2WsPort > 0 || isTvSyncV2ServerActive()) ->
                        SyncHelloFrame.MIN_SUPPORTED_PROTOCOL_VERSION
                    else -> 0
                }
                val pending = computePendingLocalChangesCount(session?.peerDeviceId)
                _syncDiagnostics.update { current ->
                    current.copy(
                        protocolVersion = protocolVersion,
                        isConnected = isConnected,
                        peerEdition = session?.peerEdition.orEmpty(),
                        syncedDomainLabels = formatSyncedDomainLabels(session),
                        pendingLocalChangesCount = pending
                    )
                }
            }
        }
        tvSyncManager.onV2PairingStateChanged = {
            _activePairingSession.value = if (tvSyncManager.syncV2Enabled && tvSyncManager.getV2WebSocketServer() != null) {
                tvSyncManager.pairingController.getActivePairingSession()
            } else {
                null
            }
            _pairedDevices.value = tvSyncManager.pairingController.getPairedDevices()
        }
        tvSyncManager.onVaultPayloadReceived = { incomingVault ->
            applyIncomingVaultPayload(incomingVault)
            buildCurrentVaultSyncPayload()
        }
        // T-004 / PH-40 / PH-41: Wire capability-aware incremental delta sync engine to Room sync_delta_records
        tvSyncManager.onDeltaSyncRequestReceived = { fromDeviceId, sinceRevision ->
            val rawPacket = SyncDeltaEngine.buildOutgoingPacket(
                dao = database.syncDeltaDao(),
                localDeviceId = tvSyncManager.getLocalSyncDeviceId(),
                sinceRevision = sinceRevision,
                excludeOriginDeviceId = fromDeviceId
            )
            rawPacket.copy(
                entries = syncCoordinator.filterOutgoingEntries(
                    entries = rawPacket.entries,
                    session = tvSyncManager.negotiatedSession.value
                )
            )
        }
        tvSyncManager.onDeltaAckReceived = { ack ->
            viewModelScope.launch(Dispatchers.IO) {
                val maxRev = runCatching { database.syncDeltaDao().getMaxRevision() ?: 0L }
                    .getOrDefault(lastKnownLocalMaxRevision)
                lastKnownLocalMaxRevision = maxOf(lastKnownLocalMaxRevision, maxRev)
                val peerId = ack.fromDeviceId.ifBlank { resolveCurrentSyncPeerId() }
                val ackedRev = maxOf(
                    ack.ackedRevision,
                    tvSyncManager.getLastSentAckedRevisionForPeer(peerId)
                )
                val pending = (maxRev - ackedRev).coerceAtLeast(0L).toInt()
                _syncDiagnostics.update { current ->
                    current.copy(
                        lastSyncedAtMs = System.currentTimeMillis(),
                        isSyncingNow = false,
                        pendingLocalChangesCount = pending
                    )
                }
            }
        }
        tvSyncManager.onDeltaPacketReceived = { incomingPacket ->
            if (incomingPacket.entries.isNotEmpty()) {
                val localDeviceId = tvSyncManager.getLocalSyncDeviceId()
                val nowMs = System.currentTimeMillis()
                synchronized(hlcLock) {
                    for (entry in incomingPacket.entries) {
                        lastLocalHlc = HybridLogicalClock.receive(
                            physicalNowMs = nowMs,
                            lastLocal = lastLocalHlc,
                            remote = HybridLogicalClock.fromRecord(entry),
                            localDeviceId = localDeviceId
                        )
                    }
                }
            }
            val mergeResult = SyncDeltaEngine.applyIncomingPacket(
                dao = database.syncDeltaDao(),
                packet = incomingPacket
            )
            if (mergeResult.mergedRecords.isNotEmpty()) {
                lastKnownLocalMaxRevision = mergeResult.mergedRecords.maxOfOrNull { it.revision }
                    ?.coerceAtLeast(lastKnownLocalMaxRevision)
                    ?: lastKnownLocalMaxRevision
                applyMergedDeltaRecordsLocally(mergeResult.mergedRecords)
            }
            runCatching { SyncDeltaEngine.pruneExpiredTombstones(database.syncDeltaDao()) }
            val pending = computePendingLocalChangesCount(incomingPacket.fromDeviceId)
            _syncDiagnostics.update { current ->
                current.copy(
                    lastSyncedAtMs = System.currentTimeMillis(),
                    isSyncingNow = false,
                    pendingLocalChangesCount = pending
                )
            }
            null
        }
        // Trigger Sync v3 HELLO handshake + incremental delta sync whenever Sync connects or reconnects
        viewModelScope.launch(Dispatchers.IO) {
            var previousLifecycle = tvSyncManager.lifecycleState.value
            tvSyncManager.lifecycleState.collect { nextLifecycle ->
                val enteredConnected = (nextLifecycle == SyncSessionLifecycleState.CONNECTED ||
                    nextLifecycle == SyncSessionLifecycleState.TV_PLAYBACK_ACTIVE) &&
                    previousLifecycle != SyncSessionLifecycleState.CONNECTED &&
                    previousLifecycle != SyncSessionLifecycleState.TV_PLAYBACK_ACTIVE
                previousLifecycle = nextLifecycle
                if (enteredConnected) {
                    runCatching {
                        val localMaxRev = database.syncDeltaDao().getMaxRevision() ?: 0L
                        lastKnownLocalMaxRevision = localMaxRev
                        tvSyncManager.localHelloProvider?.invoke()?.let { hello ->
                            tvSyncManager.sendHelloFrame(hello)
                        }
                        val peerId = tvSyncState.value.connectedPeerDeviceId
                            .ifBlank { tvSyncManager.getSavedTvV2Target()?.third.orEmpty() }
                            .ifBlank { "default_peer" }
                        val deferOutgoing = syncCoordinator.shouldDeferOutgoingPushForFreshInstall(
                            localIsFreshInstall = localMaxRev == 0L,
                            localMaxRevision = localMaxRev
                        )
                        if (deferOutgoing) {
                            tvSyncManager.requestDeltaSyncWithPeer(
                                peerDeviceId = peerId,
                                sinceRevisionOverride = 0L,
                                outgoingPacket = null
                            )
                        } else {
                            val sinceRev = tvSyncManager.getLastAckedRevisionForPeer(peerId)
                            val rawOutgoing = SyncDeltaEngine.buildOutgoingPacket(
                                dao = database.syncDeltaDao(),
                                localDeviceId = tvSyncManager.getLocalSyncDeviceId(),
                                sinceRevision = sinceRev,
                                excludeOriginDeviceId = peerId.takeIf { it != "default_peer" }
                            )
                            val filteredOutgoing = rawOutgoing.copy(
                                entries = syncCoordinator.filterOutgoingEntries(
                                    entries = rawOutgoing.entries,
                                    session = tvSyncManager.negotiatedSession.value
                                )
                            )
                            tvSyncManager.requestDeltaSyncWithPeer(
                                peerDeviceId = peerId,
                                sinceRevisionOverride = sinceRev,
                                outgoingPacket = filteredOutgoing.takeIf { it.entries.isNotEmpty() }
                            )
                        }
                    }
                    _pairedDevices.value = tvSyncManager.pairingController.getPairedDevices()
                }
            }
        }
        // Auto-Ready on Android TV Boot: automatically start TvSyncManager host server on Android TV devices
        runCatching {
            val uiModeManager = application.getSystemService(android.content.Context.UI_MODE_SERVICE) as? android.app.UiModeManager
            if (uiModeManager?.currentModeType == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION ||
                com.example.util.EditionResolver.resolveEdition(application) == com.example.util.SetPlayEdition.TV
            ) {
                tvSyncManager.startTvHostServer()
            }
        }
        tvSyncManager.onNavMirrorReceived = { cmd ->
            if (tvSyncState.value.role == SyncRole.TV_HOST && !isTvInFullScreenPlayback) {
                runCatching { AppScreen.valueOf(cmd.screenName) }.getOrNull()?.let { screen ->
                    _currentScreen.value = screen
                }
                val supportedDays = SyncCapabilityRegistry.defaultSupportedMatchDaysForEdition(localEditionName)
                cmd.matchDayName?.let { dayName ->
                    if (supportedDays.any { it.equals(dayName.trim(), ignoreCase = true) }) {
                        runCatching { MatchDayTab.valueOf(dayName.trim()) }.getOrNull()?.let { tab ->
                            if (_selectedMatchDay.value != tab) {
                                _selectedMatchDay.value = tab
                            }
                        }
                    }
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            delay(3_500L)
            runCatching { repository.purgeExpiredHousekeepingData() }
        }
        viewModelScope.launch(Dispatchers.IO) {
            delay(6_000L)
            checkForAppUpdates(force = false)
        }
        initBootstrapJob = viewModelScope.launch {
            runCatching { footballRepository.internationalRankingResolver.syncInternationalRankingsIfNeeded() }
            footballRepository.ensureDefaultTournamentsInitialized()
            refreshFootballSchedules()
            startConditionalLivePolling()
        }
    }

    /**
     * Checks whether any match in the provided list is currently in-play (`LIVE` or `HALFTIME`)
     * OR is an `UPCOMING` match on `TODAY` within the active kickoff window (-10 min to +140 min in the user's Country Zone time)
     * so upcoming games automatically transition to `LIVE` as soon as they kick off without manual refresh.
     */
    private fun hasLiveOrImminentKickoffMatches(
        matches: List<FootballMatch>,
        dayTab: MatchDayTab
    ): Boolean {
        if (matches.any { it.status == MatchStatus.LIVE || it.status == MatchStatus.HALFTIME }) {
            return true
        }
        if (dayTab != MatchDayTab.TODAY) return false

        val zoneTz = runCatching {
            _selectedCountryZone.value.getEffectiveTimeZone(_selectedSeasonTimeMode.value)
        }.getOrElse { TimeZone.getTimeZone("Africa/Casablanca") }
        val nowCal = Calendar.getInstance(zoneTz)
        val nowMinutes = nowCal.get(Calendar.HOUR_OF_DAY) * 60 + nowCal.get(Calendar.MINUTE)

        return matches.any { match ->
            if (match.status != MatchStatus.UPCOMING) return@any false
            val parts = match.kickoffTimeFormatted.trim().split(":")
            val h = parts.getOrNull(0)?.filter { it.isDigit() }?.toIntOrNull() ?: return@any false
            val m = parts.getOrNull(1)?.take(2)?.filter { it.isDigit() }?.toIntOrNull() ?: return@any false
            val koMinutes = h * 60 + m
            val diff = nowMinutes - koMinutes
            diff in -10..140
        }
    }

    private fun formatCurrentZoneSyncTime(epochMs: Long): String {
        val zone = _selectedCountryZone.value
        val mode = _selectedSeasonTimeMode.value
        val zoneTz = runCatching {
            val offsetMinutes = if (mode == SeasonTimeMode.AUTO) {
                zone.getEffectiveOffsetMinutes(epochMs, _manualTimeOffsetMinutes.value)
            } else {
                zone.getEffectiveOffsetMinutes(mode, epochMs)
            }
            val sign = if (offsetMinutes >= 0) "+" else "-"
            val absMins = kotlin.math.abs(offsetMinutes)
            TimeZone.getTimeZone(String.format(Locale.US, "GMT%s%02d:%02d", sign, absMins / 60, absMins % 60))
        }.getOrElse { TimeZone.getTimeZone("Africa/Casablanca") }
        return SimpleDateFormat("HH:mm:ss", Locale.US).apply {
            timeZone = zoneTz
        }.format(Date(epochMs))
    }

    /**
     * Compares `previousMatches` and `updatedMatches` on `TODAY` to detect live score increments.
     * Prioritizes pinned matches (`pinnedMatchIds`) and matches involving a user's Favorite Team first, or any live match on `TODAY`.
     */
    internal fun detectGoalScoredAlert(
        previousMatches: List<FootballMatch>,
        updatedMatches: List<FootballMatch>,
        favoriteTeamIds: Set<String> = favoriteTeams.value.map { it.teamId.lowercase(Locale.ROOT) }.toSet(),
        favoriteTeamNames: Set<String> = favoriteTeams.value.map { it.teamName.lowercase(Locale.ROOT) }.toSet(),
        pinnedIds: Set<String> = _pinnedMatchIds.value
    ): LiveGoalAlertEvent? {
        if (previousMatches.isEmpty() || updatedMatches.isEmpty()) return null

        val prevById = previousMatches.associateBy { it.matchId }
        val detectedAlerts = mutableListOf<Pair<Int, LiveGoalAlertEvent>>()

        for (updated in updatedMatches) {
            val prev = prevById[updated.matchId] ?: previousMatches.find {
                it.homeTeamName.equals(updated.homeTeamName, ignoreCase = true) &&
                    it.awayTeamName.equals(updated.awayTeamName, ignoreCase = true)
            } ?: continue

            val newHome = updated.homeScore ?: continue
            val newAway = updated.awayScore ?: continue
            val oldHome = prev.homeScore ?: 0
            val oldAway = prev.awayScore ?: 0

            val homeIncremented = newHome > oldHome
            val awayIncremented = newAway > oldAway
            if (!homeIncremented && !awayIncremented) continue

            val isPinned = updated.matchId in pinnedIds
            val isFavMatch = isPinned ||
                updated.homeTeamId.lowercase(Locale.ROOT) in favoriteTeamIds ||
                updated.awayTeamId.lowercase(Locale.ROOT) in favoriteTeamIds ||
                updated.homeTeamName.lowercase(Locale.ROOT) in favoriteTeamNames ||
                updated.awayTeamName.lowercase(Locale.ROOT) in favoriteTeamNames

            val priorityScore = when {
                isPinned -> 2
                isFavMatch -> 1
                else -> 0
            }

            val scoringTeam = if (homeIncremented) updated.homeTeamName else updated.awayTeamName
            detectedAlerts.add(
                priorityScore to LiveGoalAlertEvent(
                    alertId = "${updated.matchId}_${newHome}_${newAway}",
                    match = updated,
                    scoringTeamName = scoringTeam,
                    homeTeamName = updated.homeTeamName,
                    awayTeamName = updated.awayTeamName,
                    homeScore = newHome,
                    awayScore = newAway,
                    minuteLabel = updated.liveMinuteOrBadge.ifBlank { "LIVE" },
                    isFavoriteTeamGoal = isFavMatch
                )
            )
        }

        return detectedAlerts.sortedByDescending { it.first }.firstOrNull()?.second
    }

    fun triggerGoalAlert(alert: LiveGoalAlertEvent) {
        if (_kickoffUiPreferences.value.hideLiveAndFinalScores) {
            dismissGoalAlert()
            return
        }
        _activeGoalAlert.value = alert
        goalAlertDismissJob?.cancel()
        goalAlertDismissJob = viewModelScope.launch {
            delay(5000L)
            if (_activeGoalAlert.value?.alertId == alert.alertId) {
                _activeGoalAlert.value = null
            }
        }
    }

    fun dismissGoalAlert() {
        goalAlertDismissJob?.cancel()
        goalAlertDismissJob = null
        _activeGoalAlert.value = null
    }

    /**
     * Background SportAPI.ai Live Score & Match Minute Polling Engine:
     * - Automatically syncs live scores (`homeScore`, `awayScore`, `halfTimeScore`, `fullTimeScore`)
     *   and match minute clocks (`1H • 38'`, `HT`, `2H • 67'`, `90+3'`, `FT`) in the background without user refreshing.
     * - Emits `LiveGoalAlertEvent` whenever a match on `TODAY` increments `homeScore` or `awayScore`.
     */
    private fun startConditionalLivePolling() {
        if (isAppInBackground) return
        livePollingJob?.cancel()
        livePollingJob = viewModelScope.launch {
            while (true) {
                val activeDay = _selectedMatchDay.value
                val todayList = _matchesByDay.value[MatchDayTab.TODAY].orEmpty()
                val activeDayList = _matchesByDay.value[activeDay].orEmpty()

                val combinedCandidateList = if (activeDay == MatchDayTab.TODAY) {
                    todayList
                } else {
                    todayList + activeDayList
                }
                val adaptiveIntervalMs = footballRepository.calculateAdaptiveLivePollIntervalMs(combinedCandidateList)
                val isFastLiveWindow = adaptiveIntervalMs > 0L ||
                    hasLiveOrImminentKickoffMatches(todayList, MatchDayTab.TODAY) ||
                    hasLiveOrImminentKickoffMatches(activeDayList, activeDay)

                val pollIntervalMs = when {
                    adaptiveIntervalMs > 0L -> adaptiveIntervalMs
                    isFastLiveWindow -> 60_000L
                    else -> 180_000L
                }
                _liveScoreSyncState.value = _liveScoreSyncState.value.copy(
                    isPollingActive = _currentScreen.value == AppScreen.HOME || isFastLiveWindow,
                    activeLiveMatchesCount = todayList.count {
                        it.status == MatchStatus.LIVE || it.status == MatchStatus.HALFTIME
                    }
                )

                var remainingDelayMs = pollIntervalMs
                while (remainingDelayMs > 0L) {
                    val stepMs = minOf(remainingDelayMs, 60_000L)
                    delay(stepMs)
                    remainingDelayMs -= stepMs
                    if (remainingDelayMs > 0L && stepMs == 60_000L) {
                        var tickedTodaySnapshot: List<FootballMatch>? = null
                        _matchesByDay.update { latestMap ->
                            val currentToday = latestMap[MatchDayTab.TODAY].orEmpty()
                            if (currentToday.any { it.status == MatchStatus.LIVE }) {
                                val tickedToday = footballRepository.advanceClientSideLiveMatchClocks(currentToday)
                                tickedTodaySnapshot = tickedToday
                                latestMap + (MatchDayTab.TODAY to tickedToday)
                            } else {
                                tickedTodaySnapshot = null
                                latestMap
                            }
                        }
                        tickedTodaySnapshot?.let { _todayMatches.value = it }
                    }
                }

                val currentActiveDay = _selectedMatchDay.value
                val shouldPollToday = isFastLiveWindow || currentActiveDay == MatchDayTab.TODAY
                val shouldPollSelectedDay = _currentScreen.value == AppScreen.HOME &&
                    currentActiveDay != MatchDayTab.TODAY &&
                    hasLiveOrImminentKickoffMatches(_matchesByDay.value[currentActiveDay].orEmpty(), currentActiveDay)

                if (!shouldPollToday && !shouldPollSelectedDay) continue

                _liveScoreSyncState.value = _liveScoreSyncState.value.copy(
                    isPollingActive = true,
                    isSyncingDelta = true
                )

                try {
                    val polledUpdates = LinkedHashMap<MatchDayTab, List<FootballMatch>>()

                    if (shouldPollToday) {
                        val existingToday = _matchesByDay.value[MatchDayTab.TODAY].orEmpty()
                        val refreshedToday = footballRepository.pollLiveScoresAndMinutes(
                            dayTab = MatchDayTab.TODAY,
                            existingMatches = existingToday
                        )
                        val goalAlert = detectGoalScoredAlert(
                            previousMatches = existingToday,
                            updatedMatches = refreshedToday
                        )
                        if (goalAlert != null) {
                            triggerGoalAlert(goalAlert)
                        }
                        polledUpdates[MatchDayTab.TODAY] = refreshedToday
                    }

                    if (shouldPollSelectedDay) {
                        val existingSelected = _matchesByDay.value[currentActiveDay].orEmpty()
                        val refreshedSelected = footballRepository.pollLiveScoresAndMinutes(
                            dayTab = currentActiveDay,
                            existingMatches = existingSelected
                        )
                        polledUpdates[currentActiveDay] = refreshedSelected
                    }

                    val latestMapAfterPoll = if (polledUpdates.isNotEmpty()) {
                        applyAtomicDayMatchesPatch(polledUpdates)
                    } else {
                        _matchesByDay.value
                    }

                    // If the user has a match open in the 5-Tab Match Center, silently sync its live dossier too
                    val openDossier = _selectedMatchDossier.value
                    if (openDossier != null) {
                        val updatedMatch = latestMapAfterPoll.values.flatten().find { candidate ->
                            candidate.matchId == openDossier.match.matchId ||
                                (candidate.homeTeamName.equals(openDossier.match.homeTeamName, ignoreCase = true) &&
                                    candidate.awayTeamName.equals(openDossier.match.awayTeamName, ignoreCase = true))
                        }
                        if (updatedMatch != null) {
                            runCatching {
                                footballRepository.fetchMatchFullDossier(updatedMatch, forceRefresh = false)
                            }.onSuccess { refreshedDossier ->
                                _selectedMatchDossier.value = refreshedDossier
                            }
                        }
                    }

                    val nowMs = System.currentTimeMillis()
                    val liveCount = latestMapAfterPoll[currentActiveDay].orEmpty().count {
                        it.status == MatchStatus.LIVE || it.status == MatchStatus.HALFTIME
                    }
                    _liveScoreSyncState.value = LiveScoreSyncState(
                        isPollingActive = true,
                        isSyncingDelta = false,
                        lastSyncedEpochMs = nowMs,
                        lastSyncedTimeFormatted = formatCurrentZoneSyncTime(nowMs),
                        pollCycleCount = _liveScoreSyncState.value.pollCycleCount + 1,
                        activeLiveMatchesCount = liveCount,
                        primaryLiveSource = if (footballRepository.isSportApiKeyConfigured()) {
                            "SportAPI.ai Live"
                        } else {
                            "SportAPI.ai + Live Hybrid"
                        }
                    )
                } catch (_: Exception) {
                    _liveScoreSyncState.value = _liveScoreSyncState.value.copy(isSyncingDelta = false)
                }
            }
        }
    }

    /**
     * Atomically merges [updates] into [_matchesByDay] via [MutableStateFlow.update] so concurrent
     * schedule refreshes for other tabs are never overwritten by lost-update races, while keeping
     * [_todayMatches] and [_tomorrowMatches] synchronized from the merged map.
     */
    internal fun applyAtomicDayMatchesPatch(
        updates: Map<MatchDayTab, List<FootballMatch>>
    ): Map<MatchDayTab, List<FootballMatch>> {
        if (updates.isEmpty()) return _matchesByDay.value
        var mergedSnapshot: Map<MatchDayTab, List<FootballMatch>> = emptyMap()
        _matchesByDay.update { latestMap ->
            val merged = latestMap + updates
            mergedSnapshot = merged
            merged
        }
        _todayMatches.value = mergedSnapshot[MatchDayTab.TODAY].orEmpty()
        _tomorrowMatches.value = mergedSnapshot[MatchDayTab.TOMORROW].orEmpty()
        return mergedSnapshot
    }

    fun refreshFootballSchedules() {
        scheduleRefreshJob?.cancel()
        scheduleRefreshJob = viewModelScope.launch {
            _isLoadingMatches.value = true
            try {
                val updatedMap = coroutineScope {
                    MatchDayTab.ALL_NAVIGABLE_DAYS.map { tab ->
                        async {
                            val fetcher = dayMatchesFetcherOverrideForTesting
                            val list = if (fetcher != null) {
                                fetcher(tab)
                            } else {
                                footballRepository.fetchMatchesForDay(
                                    dayTab = tab,
                                    forceLiveRefresh = (tab == MatchDayTab.TODAY)
                                )
                            }
                            tab to list
                        }
                    }.awaitAll().toMap()
                }
                val mergedMap = applyAtomicDayMatchesPatch(updatedMap)
                val nowMs = System.currentTimeMillis()
                val liveCount = mergedMap[_selectedMatchDay.value].orEmpty().count {
                    it.status == MatchStatus.LIVE || it.status == MatchStatus.HALFTIME
                }
                _liveScoreSyncState.value = _liveScoreSyncState.value.copy(
                    isPollingActive = true,
                    isSyncingDelta = false,
                    lastSyncedEpochMs = nowMs,
                    lastSyncedTimeFormatted = formatCurrentZoneSyncTime(nowMs),
                    activeLiveMatchesCount = liveCount
                )
            } finally {
                _isLoadingMatches.value = false
            }
        }
    }

    /**
     * Granular KickOff section refresh: refreshes ONLY the football fixtures for [dayTab].
     */
    fun refreshKickOffMatches(dayTab: MatchDayTab = _selectedMatchDay.value) {
        viewModelScope.launch {
            _isLoadingMatches.value = true
            try {
                val refreshed = footballRepository.fetchMatchesForDay(
                    dayTab = dayTab,
                    forceLiveRefresh = true
                )
                _matchesByDay.update { prev -> prev + (dayTab to refreshed) }
                if (dayTab == MatchDayTab.TODAY) {
                    _todayMatches.value = refreshed
                } else if (dayTab == MatchDayTab.TOMORROW) {
                    _tomorrowMatches.value = refreshed
                }
                val nowMs = System.currentTimeMillis()
                val liveCount = refreshed.count {
                    it.status == MatchStatus.LIVE || it.status == MatchStatus.HALFTIME
                }
                _liveScoreSyncState.value = _liveScoreSyncState.value.copy(
                    isPollingActive = true,
                    isSyncingDelta = false,
                    lastSyncedEpochMs = nowMs,
                    lastSyncedTimeFormatted = formatCurrentZoneSyncTime(nowMs),
                    activeLiveMatchesCount = liveCount
                )
            } finally {
                _isLoadingMatches.value = false
            }
        }
    }

    /**
     * Switches the user's Country Zone (`MA`, `FR`, `ES`, `GB`, `SA`, `AE`, `EG`, `DZ`, `TN`, `QA`, `KW`, `DE`, `IT`, `PT`, `NL`, `TR`, `US`, `CA`, `BR`).
     * Immediately updates state on Main without blocking I/O, relocalizes all loaded schedules asynchronously
     * on [Dispatchers.Default], and debounces any background network refresh by 250ms so rapid taps never race.
     */
    fun selectCountryZone(
        countryCode: String,
        triggerNetworkRefresh: Boolean = true,
        recordDelta: Boolean = true
    ) {
        val newZone = UserZoneRegistry.getZoneByCode(countryCode)
        _selectedCountryZone.value = newZone
        if (_showFirstTimeTeamsOnboarding.value) {
            zoneChangedDuringOnboarding = true
        }
        val myGeneration = zoneUpdateGeneration.incrementAndGet()
        val activeOffset = _manualTimeOffsetMinutes.value
        val currentMapSnapshot = _matchesByDay.value
        val openDossierSnapshot = _selectedMatchDossier.value

        zoneUpdateJob?.cancel()
        zoneUpdateJob = viewModelScope.launch(Dispatchers.Default) {
            persistLatestZoneClockPreferences(myGeneration)
            if (recordDelta) {
                runCatching {
                    recordSyncDeltaMutation(
                        domain = SyncDeltaEngine.DOMAIN_PREFERENCE,
                        recordKey = "pref:country_zone",
                        payloadJson = JSONObject()
                            .put("value", newZone.countryCode)
                            .put("countryCode", newZone.countryCode)
                            .toString()
                    )
                }
            }
            if (zoneUpdateGeneration.get() != myGeneration) return@launch

            if (currentMapSnapshot.isNotEmpty()) {
                val relocalizedMap = LinkedHashMap<MatchDayTab, List<FootballMatch>>(currentMapSnapshot.size)
                for ((tab, list) in currentMapSnapshot) {
                    relocalizedMap[tab] = footballRepository.reapplyCountryZoneToMatchesAsync(
                        matches = list,
                        zone = newZone,
                        manualOffsetMinutes = activeOffset
                    )
                }
                if (zoneUpdateGeneration.get() == myGeneration) {
                    _matchesByDay.value = relocalizedMap
                    _todayMatches.value = relocalizedMap[MatchDayTab.TODAY].orEmpty()
                    _tomorrowMatches.value = relocalizedMap[MatchDayTab.TOMORROW].orEmpty()
                }
            }

            if (openDossierSnapshot != null && zoneUpdateGeneration.get() == myGeneration) {
                val relocalizedMatch = footballRepository.reapplyCountryZoneToMatchesAsync(
                    matches = listOf(openDossierSnapshot.match),
                    zone = newZone,
                    manualOffsetMinutes = activeOffset
                ).firstOrNull() ?: openDossierSnapshot.match
                if (zoneUpdateGeneration.get() == myGeneration) {
                    _selectedMatchDossier.value = openDossierSnapshot.copy(
                        match = relocalizedMatch,
                        countryZone = newZone
                    )
                }
                runCatching {
                    footballRepository.fetchMatchFullDossier(
                        match = relocalizedMatch,
                        forceRefresh = true,
                        countryZone = newZone
                    )
                }.onSuccess { updatedDossier ->
                    if (zoneUpdateGeneration.get() == myGeneration &&
                        _selectedCountryZone.value.countryCode == newZone.countryCode &&
                        _selectedMatchDossier.value?.match?.matchId == relocalizedMatch.matchId
                    ) {
                        _selectedMatchDossier.value = updatedDossier
                    }
                }
            }

            if (triggerNetworkRefresh && !_showFirstTimeTeamsOnboarding.value && zoneUpdateGeneration.get() == myGeneration) {
                delay(250L)
                if (zoneUpdateGeneration.get() == myGeneration) {
                    refreshFootballSchedules()
                }
            }
        }
    }

    /**
     * Adjusts the universal manual hour offset by [deltaMinutes] (clamped to `-180..+180` in 60-minute steps).
     */
    fun adjustManualTimeOffset(deltaMinutes: Int) {
        setManualTimeOffset(_manualTimeOffsetMinutes.value + deltaMinutes)
    }

    /**
     * Sets the universal manual time offset in minutes (clamped to `-180..+180` in 60-minute steps)
     * and relocalizes kickoff times purely in memory on [Dispatchers.Default] with zero DB or network I/O.
     */
    fun setManualTimeOffset(offsetMinutes: Int) {
        val snapped = (offsetMinutes / 60) * 60
        val clamped = snapped.coerceIn(-180, 180)
        _manualTimeOffsetMinutes.value = clamped
        if (clamped == 0 && _selectedSeasonTimeMode.value != SeasonTimeMode.AUTO) {
            _selectedSeasonTimeMode.value = SeasonTimeMode.AUTO
        }
        val myGeneration = zoneUpdateGeneration.incrementAndGet()
        val activeZone = _selectedCountryZone.value
        val currentMapSnapshot = _matchesByDay.value
        val openDossierSnapshot = _selectedMatchDossier.value

        zoneUpdateJob?.cancel()
        zoneUpdateJob = viewModelScope.launch(Dispatchers.Default) {
            persistLatestZoneClockPreferences(myGeneration)
            if (zoneUpdateGeneration.get() != myGeneration) return@launch

            if (currentMapSnapshot.isNotEmpty()) {
                val relocalizedMap = LinkedHashMap<MatchDayTab, List<FootballMatch>>(currentMapSnapshot.size)
                for ((tab, list) in currentMapSnapshot) {
                    relocalizedMap[tab] = footballRepository.relocalizeMatchTimesOnly(
                        matches = list,
                        zone = activeZone,
                        manualOffsetMinutes = clamped
                    )
                }
                if (zoneUpdateGeneration.get() == myGeneration) {
                    _matchesByDay.value = relocalizedMap
                    _todayMatches.value = relocalizedMap[MatchDayTab.TODAY].orEmpty()
                    _tomorrowMatches.value = relocalizedMap[MatchDayTab.TOMORROW].orEmpty()
                }
            }

            if (openDossierSnapshot != null && zoneUpdateGeneration.get() == myGeneration) {
                val relocalizedMatch = footballRepository.relocalizeMatchTimesOnly(
                    matches = listOf(openDossierSnapshot.match),
                    zone = activeZone,
                    manualOffsetMinutes = clamped
                ).firstOrNull() ?: openDossierSnapshot.match
                if (zoneUpdateGeneration.get() == myGeneration) {
                    _selectedMatchDossier.value = openDossierSnapshot.copy(match = relocalizedMatch)
                }
            }
        }
    }

    /**
     * Switches the seasonal clock mode ([SeasonTimeMode.AUTO], [SeasonTimeMode.WINTER], or [SeasonTimeMode.SUMMER])
     * off the Main thread via [zoneUpdateJob] on [Dispatchers.Default] and keeps [manualTimeOffsetMinutes] in sync.
     */
    fun selectSeasonTimeMode(mode: SeasonTimeMode) {
        _selectedSeasonTimeMode.value = mode
        val activeZone = _selectedCountryZone.value
        val syncedManualOffset = when (mode) {
            SeasonTimeMode.AUTO -> 0
            SeasonTimeMode.WINTER -> {
                val autoNow = activeZone.getAutoIanaOffsetMinutes()
                ((activeZone.winterUtcOffsetMinutes - autoNow) / 60 * 60).coerceIn(-180, 180)
            }
            SeasonTimeMode.SUMMER -> {
                val autoNow = activeZone.getAutoIanaOffsetMinutes()
                ((activeZone.summerUtcOffsetMinutes - autoNow) / 60 * 60).coerceIn(-180, 180)
            }
        }
        _manualTimeOffsetMinutes.value = syncedManualOffset
        val myGeneration = zoneUpdateGeneration.incrementAndGet()
        val currentMapSnapshot = _matchesByDay.value
        val openDossierSnapshot = _selectedMatchDossier.value

        zoneUpdateJob?.cancel()
        zoneUpdateJob = viewModelScope.launch(Dispatchers.Default) {
            persistLatestZoneClockPreferences(myGeneration)
            if (zoneUpdateGeneration.get() != myGeneration) return@launch

            if (currentMapSnapshot.isNotEmpty()) {
                val relocalizedMap = LinkedHashMap<MatchDayTab, List<FootballMatch>>(currentMapSnapshot.size)
                for ((tab, list) in currentMapSnapshot) {
                    relocalizedMap[tab] = if (mode == SeasonTimeMode.AUTO) {
                        footballRepository.relocalizeMatchTimesOnly(
                            matches = list,
                            zone = activeZone,
                            manualOffsetMinutes = 0
                        )
                    } else {
                        footballRepository.reapplyCountryZoneToMatches(list, activeZone, mode)
                    }
                }
                if (zoneUpdateGeneration.get() == myGeneration) {
                    _matchesByDay.value = relocalizedMap
                    _todayMatches.value = relocalizedMap[MatchDayTab.TODAY].orEmpty()
                    _tomorrowMatches.value = relocalizedMap[MatchDayTab.TOMORROW].orEmpty()
                }
            }

            if (openDossierSnapshot != null && zoneUpdateGeneration.get() == myGeneration) {
                val relocalizedMatch = if (mode == SeasonTimeMode.AUTO) {
                    footballRepository.relocalizeMatchTimesOnly(
                        matches = listOf(openDossierSnapshot.match),
                        zone = activeZone,
                        manualOffsetMinutes = 0
                    ).firstOrNull() ?: openDossierSnapshot.match
                } else {
                    footballRepository.reapplyCountryZoneToMatches(
                        listOf(openDossierSnapshot.match),
                        activeZone,
                        mode
                    ).firstOrNull() ?: openDossierSnapshot.match
                }
                if (zoneUpdateGeneration.get() == myGeneration) {
                    _selectedMatchDossier.value = openDossierSnapshot.copy(
                        match = relocalizedMatch,
                        seasonTimeMode = mode
                    )
                }
            }
        }
    }

    fun prioritizeCountrySpotlightLeague() {
        viewModelScope.launch {
            footballRepository.prioritizeCountrySpotlightTournament(_selectedCountryZone.value)
        }
    }

    fun autoDetectAndSelectCountryZone(): UserCountryZone {
        val detected = UserZoneRegistry.detectDeviceCountryZone()
        _selectedSeasonTimeMode.value = SeasonTimeMode.AUTO
        _manualTimeOffsetMinutes.value = 0
        selectCountryZone(detected.countryCode)
        return detected
    }

    fun openCountryZoneModal() {
        _showCountryZoneModal.value = true
    }

    fun closeCountryZoneModal() {
        _showCountryZoneModal.value = false
    }

    fun selectMatchDay(dayTab: MatchDayTab) {
        _selectedMatchDay.value = dayTab
        val existingDayList = _matchesByDay.value[dayTab].orEmpty()
        if (_kickoffUiPreferences.value.autoFallbackEmptyLeagueDay) {
            if (existingDayList.isNotEmpty() &&
                _selectedTournamentFilter.value !in setOf("ALL", "LIVE", "MY_TEAMS") &&
                existingDayList.none { it.tournamentId == _selectedTournamentFilter.value }
            ) {
                _selectedTournamentFilter.value = "ALL"
            }
        }
        // ADR-003: Phone matchday browsing is strictly independent and NEVER auto-mirrors to TV.
        if (existingDayList.isNotEmpty()) {
            val isSelectedFetching = synchronized(dayFetchLock) {
                inFlightDayFetchJobs[dayTab]?.isActive == true
            }
            _isLoadingMatches.value = isSelectedFetching
            return
        }

        var newJobToStart: Job? = null
        val launched = synchronized(dayFetchLock) {
            val existingJob = inFlightDayFetchJobs[dayTab]
            if (existingJob != null && existingJob.isActive) {
                false
            } else {
                var jobRef: Job? = null
                val createdJob = viewModelScope.launch(Dispatchers.IO, start = kotlinx.coroutines.CoroutineStart.LAZY) {
                    try {
                        val fetcher = dayMatchesFetcherOverrideForTesting
                        val fetchedResult = runCatching {
                            if (fetcher != null) {
                                fetcher(dayTab)
                            } else {
                                footballRepository.fetchMatchesForDay(dayTab)
                            }
                        }
                        val fetched = fetchedResult.getOrNull()
                        if (fetched != null) {
                            _matchesByDay.update { prev -> prev + (dayTab to fetched) }
                            if (dayTab == MatchDayTab.TODAY) {
                                _todayMatches.value = fetched
                            } else if (dayTab == MatchDayTab.TOMORROW) {
                                _tomorrowMatches.value = fetched
                            }
                            if (_kickoffUiPreferences.value.autoFallbackEmptyLeagueDay &&
                                _selectedMatchDay.value == dayTab &&
                                fetched.isNotEmpty() &&
                                _selectedTournamentFilter.value !in setOf("ALL", "LIVE", "MY_TEAMS") &&
                                fetched.none { it.tournamentId == _selectedTournamentFilter.value }
                            ) {
                                _selectedTournamentFilter.value = "ALL"
                            }
                        }
                    } finally {
                        val stillLoadingSelected = synchronized(dayFetchLock) {
                            if (inFlightDayFetchJobs[dayTab] === jobRef) {
                                inFlightDayFetchJobs.remove(dayTab)
                            }
                            inFlightDayFetchJobs[_selectedMatchDay.value]?.isActive == true
                        }
                        if (!stillLoadingSelected) {
                            _isLoadingMatches.value = false
                        }
                    }
                }
                jobRef = createdJob
                inFlightDayFetchJobs[dayTab] = createdJob
                newJobToStart = createdJob
                true
            }
        }
        if (!launched) {
            if (_selectedMatchDay.value == dayTab) {
                _isLoadingMatches.value = true
            }
            return
        }

        if (_selectedMatchDay.value == dayTab) {
            _isLoadingMatches.value = true
        }
        newJobToStart?.start()
    }

    fun selectTournamentFilter(filterId: String) {
        _selectedTournamentFilter.value = filterId
        when (filterId) {
            "CAT_EUROPEAN" -> {
                _selectedCompetitionCategory.value = CompetitionCategory.EUROPEAN
                return
            }
            "CAT_AFRICAN_ARAB" -> {
                _selectedCompetitionCategory.value = CompetitionCategory.AFRICAN_ARAB
                return
            }
            "CAT_INTERNATIONAL" -> {
                _selectedCompetitionCategory.value = CompetitionCategory.INTERNATIONAL
                return
            }
            "MY_TEAMS" -> {
                _selectedCompetitionCategory.value = null
                return
            }
        }
        val activePillar = _selectedCompetitionCategory.value
        if (activePillar != null && filterId != "ALL" && filterId != "LIVE" && filterId != "MY_TEAMS") {
            val catalogItem = FootballRepository.ALL_TOURNAMENTS.firstOrNull { it.tournamentId == filterId }
            if (catalogItem != null && catalogItem.category != activePillar) {
                _selectedCompetitionCategory.value = null
            }
        }
    }

    fun selectCompetitionCategory(category: CompetitionCategory?) {
        _selectedCompetitionCategory.value = category
        val currentFilter = _selectedTournamentFilter.value
        if (category == null) {
            if (currentFilter.startsWith("CAT_") || currentFilter == "MY_TEAMS") {
                _selectedTournamentFilter.value = "ALL"
            }
        } else {
            if (currentFilter != "ALL" && currentFilter != "LIVE") {
                val catalogItem = FootballRepository.ALL_TOURNAMENTS.firstOrNull { it.tournamentId == currentFilter }
                if (catalogItem == null || catalogItem.category != category) {
                    _selectedTournamentFilter.value = "ALL"
                }
            }
        }
    }

    fun toggleTournamentCollapsed(tournamentId: String) {
        val current = _collapsedTournamentIds.value.toMutableSet()
        if (current.contains(tournamentId)) {
            current.remove(tournamentId)
        } else {
            current.add(tournamentId)
        }
        _collapsedTournamentIds.value = current
    }

    fun togglePinMatch(matchId: String) {
        val cleanId = matchId.trim()
        if (cleanId.isBlank()) return
        val updated = _pinnedMatchIds.value.toMutableSet()
        if (updated.contains(cleanId)) {
            updated.remove(cleanId)
        } else {
            updated.add(cleanId)
        }
        _pinnedMatchIds.value = updated.toSet()
        kickoffPrefs.edit().putStringSet(KEY_PINNED_MATCH_IDS, updated.toSet()).apply()
    }

    companion object {
        const val KICKOFF_PINNED_PREFS_NAME = "setplay_kickoff_pinned_prefs"
        const val KEY_PINNED_MATCH_IDS = "pinned_match_ids"
        const val UPDATE_PREFS_NAME = "setplay_update_prefs"
        const val KEY_UPDATE_LAST_CHECKED_MS = "last_checked_ms"
        const val KEY_UPDATE_DISMISSED_VERSION = "dismissed_version"
    }

    fun updateTeamSearchQuery(query: String) {
        _teamSearchQuery.value = query
        teamSearchJob?.cancel()
        if (query.trim().isBlank()) {
            _teamSearchResults.value = emptyList()
            _isSearchingTeams.value = false
            return
        }
        teamSearchJob = viewModelScope.launch {
            _isSearchingTeams.value = true
            delay(180)
            val results = footballRepository.searchGlobalTeams(query)
            _teamSearchResults.value = results
            _isSearchingTeams.value = false
        }
    }

    fun toggleFavoriteTeam(team: FootballTeam) {
        viewModelScope.launch {
            footballRepository.toggleFavoriteTeam(team)
            val isNowFavorite = database.favoriteTeamDao()
                .getAllFavoriteTeamsOnce()
                .any { it.teamId.equals(team.teamId, ignoreCase = true) }
            val payloadJson = JSONObject().apply {
                put("teamId", team.teamId)
                put("teamName", team.name)
                put("shortName", team.shortName)
                put("badgeUrl", team.badgeUrl)
                put("country", team.country)
                put("primaryLeague", team.primaryLeague)
            }.toString()
            runCatching {
                recordSyncDeltaMutation(
                    domain = SyncDeltaEngine.DOMAIN_TEAM,
                    recordKey = "team:${team.teamId}",
                    payloadJson = payloadJson,
                    isDeleted = !isNowFavorite
                )
            }
        }
    }

    fun removeFavoriteTeam(teamId: String) {
        viewModelScope.launch {
            footballRepository.removeFavoriteTeam(teamId)
            val cleanId = teamId.trim()
            if (cleanId.isNotEmpty()) {
                runCatching {
                    recordSyncDeltaMutation(
                        domain = SyncDeltaEngine.DOMAIN_TEAM,
                        recordKey = "team:$cleanId",
                        payloadJson = JSONObject().put("teamId", cleanId).toString(),
                        isDeleted = true
                    )
                }
            }
        }
    }

    fun completeFirstTimeTeamsOnboarding() {
        footballRepository.setCountryZoneOnboardingCompleted(true)
        footballRepository.setTeamsOnboardingCompleted(true)
        _showFirstTimeTeamsOnboarding.value = false
        _teamSearchQuery.value = ""
        _teamSearchResults.value = emptyList()
        if (zoneChangedDuringOnboarding) {
            zoneChangedDuringOnboarding = false
            refreshFootballSchedules()
        }
    }

    fun updateKickoffUiPreferences(transform: (KickoffUiPreferences) -> KickoffUiPreferences) {
        val updated = footballRepository.saveKickoffUiPreferences(transform(_kickoffUiPreferences.value))
        _kickoffUiPreferences.value = updated
        if (updated.hideLiveAndFinalScores) {
            dismissGoalAlert()
        }
    }

    fun openKickoffSettingsCenter(domainIndex: Int = 0) {
        _kickoffSettingsInitialDomain.value = domainIndex.coerceIn(0, 3)
        _teamSearchQuery.value = ""
        _teamSearchResults.value = emptyList()
        _showCustomizeTeamsModal.value = true
    }

    fun openCustomizeTeamsModal() {
        _teamSearchQuery.value = ""
        _teamSearchResults.value = emptyList()
        _showCustomizeTeamsModal.value = true
    }

    fun closeCustomizeTeamsModal() {
        _showCustomizeTeamsModal.value = false
        _teamSearchQuery.value = ""
        _teamSearchResults.value = emptyList()
    }

    fun setTournamentEnabled(tournamentId: String, enabled: Boolean) {
        viewModelScope.launch {
            footballRepository.setTournamentEnabled(tournamentId, enabled)
        }
    }

    fun toggleTournamentPinned(tournamentId: String) {
        viewModelScope.launch {
            footballRepository.toggleTournamentPinned(tournamentId)
        }
    }

    fun enableAllTournaments() {
        viewModelScope.launch {
            footballRepository.enableAllTournaments()
        }
    }

    fun checkAllKickoffSourcesHealth() {
        if (_isCheckingSourcesHealth.value) return
        viewModelScope.launch {
            _isCheckingSourcesHealth.value = true
            try {
                footballRepository.sourceMonitor.checkAllSourcesHealth()
            } finally {
                _isCheckingSourcesHealth.value = false
            }
        }
    }

    fun validateAndUpdateKickoffApiKey(
        provider: KickoffProviderId,
        newKey: String,
        onResult: (ApiKeyValidationResult) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = footballRepository.sourceMonitor.validateAndSaveApiKey(
                provider = provider,
                candidateKey = newKey,
                saveIfValid = true
            )
            onResult(result)
            if (result.isValid) {
                refreshFootballSchedules()
                refreshKickOffMatches(_selectedMatchDay.value)
            }
        }
    }

    fun resetKickoffApiKey(provider: KickoffProviderId) {
        footballRepository.sourceMonitor.resetToDefaultKey(provider)
    }

    fun dismissKickoffSourceAlert() {
        footballRepository.sourceMonitor.dismissAlert()
    }

    /**
     * Triggered when the user taps a TV channel provider or "Watch" button on a match card in the Kickoff section.
     *
     * Workflow:
     * 1. Looks up `clickedChannelName` EXCLUSIVELY in the user's saved **Favorites** list (`favoriteMatches`).
     *    Does NOT search the full Xtream catalog.
     * 2. Case A — Match Found in Favorites:
     *    - If 1 match is found in Favorites (`favoriteMatches.size == 1`), immediately launches the video player.
     *    - If multiple matching versions of that same channel are in Favorites (e.g., both FHD and HD), opens the
     *      Favorites-only selector so the user can tap between those matched Favorites (or play immediately).
     * 3. Case B — No Match Found in Favorites (`favoriteMatches.isEmpty()`):
     *    - Displays a clear notification inside the Kickoff section:
     *      `"{channelName}" is not in your Favorites yet. Please test and add "{channelName}" to your Favorites first to watch this game.`
     */
    private fun currentMatcherPlaylist(): PlaylistEntity? =
        matcherActivePlaylistOverride?.invoke() ?: activePlaylist.value

    internal fun onObservedActivePlaylistIdChanged(newPlaylistId: Long?) {
        if (!hasObservedInitialActivePlaylist) {
            hasObservedInitialActivePlaylist = true
            lastObservedActivePlaylistId = newPlaylistId
            return
        }
        if (newPlaylistId == lastObservedActivePlaylistId) {
            return
        }
        lastObservedActivePlaylistId = newPlaylistId
        val current = _beinChannelMatcherState.value ?: return
        if (!current.hasActivePlaylist && current.activePlaylistId == null && newPlaylistId == null) {
            return
        }
        if (current.activePlaylistId == newPlaylistId && current.hasActivePlaylist == (newPlaylistId != null)) {
            return
        }
        dismissBeinChannelMatcher()
    }

    private fun claimMatcherPlayback(generation: Long): Boolean {
        while (true) {
            val prev = matcherPlaybackDispatchedGeneration.get()
            if (prev == generation) return false
            if (matcherPlaybackDispatchedGeneration.compareAndSet(prev, generation)) return true
        }
    }

    private fun isMatcherRequestStillValid(
        requestGeneration: Long,
        expectedMatchId: String,
        expectedChannelLabel: String,
        expectedPlaylistId: Long
    ): Boolean {
        if (matcherRequestGeneration.get() != requestGeneration) return false
        val currentPlaylistId = currentMatcherPlaylist()?.id ?: return false
        if (currentPlaylistId != expectedPlaylistId) return false
        val current = _beinChannelMatcherState.value ?: return false
        if (current.match.matchId != expectedMatchId) return false
        if (!current.resolvedChannelLabel.equals(expectedChannelLabel, ignoreCase = true)) return false
        return true
    }

    private fun isStreamValidForActivePlaylist(stream: StreamEntity, expectedPlaylistId: Long?): Boolean {
        val currentPlaylist = currentMatcherPlaylist() ?: return false
        if (expectedPlaylistId != null && currentPlaylist.id != expectedPlaylistId) return false
        if (stream.playlistId > 0L && stream.playlistId != currentPlaylist.id) return false
        return true
    }

    private suspend fun executeMatcherLookup(
        playlistId: Long,
        match: FootballMatch,
        channelLabel: String
    ): MenaChannelMatchResult {
        val override = matcherLookupExecutorOverride
        return if (override != null) {
            override(playlistId, match, channelLabel)
        } else {
            footballRepository.findMenaChannelsWithFavoritesPriority(
                playlistId = playlistId,
                match = match,
                overrideChannelLabel = channelLabel
            )
        }
    }

    private suspend fun persistMatcherFavorite(streamId: Long, isFavorite: Boolean) {
        val override = matcherPersistFavoriteOverride
        if (override != null) {
            override(streamId, isFavorite)
        } else {
            repository.toggleFavorite(streamId, isFavorite)
        }
    }

    fun onWatchMatchOnBeinClicked(
        match: FootballMatch,
        clickedChannelName: String = match.beinChannel,
        onAutoPlaySingleStream: (StreamEntity) -> Unit
    ) {
        val targetChannel = clickedChannelName.trim().ifBlank { match.beinChannel }
        val missingMessage =
            "\"$targetChannel\" is not in your Favorites yet. Please test and add \"$targetChannel\" to your Favorites first to watch this game."

        val requestGen = matcherRequestGeneration.incrementAndGet()
        matcherLookupJob?.cancel()
        matcherLookupJob = null
        matcherPinAndPlayJob?.cancel()
        matcherPinAndPlayJob = null

        val playlist = currentMatcherPlaylist()
        hasObservedInitialActivePlaylist = true
        lastObservedActivePlaylistId = playlist?.id
        if (playlist == null) {
            _beinChannelMatcherState.value = BeinChannelMatcherState(
                match = match,
                favoriteMatchedStreams = emptyList(),
                livePlaylistCandidates = emptyList(),
                matchedStreams = emptyList(),
                resolvedChannelLabel = targetChannel,
                resolvedProviderName = footballRepository.detectMenaProviderFromLabel(targetChannel),
                requiresAddToFavoritesPrompt = true,
                missingFavoriteNotificationMessage = missingMessage,
                isLoading = false,
                activePlaylistId = null,
                hasActivePlaylist = false,
                lookupErrorMessage = null,
                savingStreamId = null,
                saveErrorMessage = null,
                requestSessionId = requestGen
            )
            return
        }

        val expectedPlaylistId = playlist.id
        _beinChannelMatcherState.value = BeinChannelMatcherState(
            match = match,
            resolvedChannelLabel = targetChannel,
            resolvedProviderName = footballRepository.detectMenaProviderFromLabel(targetChannel),
            isLoading = true,
            activePlaylistId = expectedPlaylistId,
            hasActivePlaylist = true,
            lookupErrorMessage = null,
            savingStreamId = null,
            saveErrorMessage = null,
            requestSessionId = requestGen
        )

        matcherLookupJob = viewModelScope.launch {
            val result = try {
                executeMatcherLookup(
                    playlistId = expectedPlaylistId,
                    match = match,
                    channelLabel = targetChannel
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                if (isMatcherRequestStillValid(requestGen, match.matchId, targetChannel, expectedPlaylistId)) {
                    _beinChannelMatcherState.value = _beinChannelMatcherState.value?.copy(
                        isLoading = false,
                        lookupErrorMessage = "Unable to search your playlist right now. Please try again."
                    )
                } else if (matcherRequestGeneration.get() == requestGen && currentMatcherPlaylist()?.id != expectedPlaylistId) {
                    dismissBeinChannelMatcher()
                }
                return@launch
            }

            if (!isMatcherRequestStillValid(requestGen, match.matchId, targetChannel, expectedPlaylistId)) {
                if (matcherRequestGeneration.get() == requestGen && currentMatcherPlaylist()?.id != expectedPlaylistId) {
                    dismissBeinChannelMatcher()
                }
                return@launch
            }

            // Case A — Single Match Found in Favorites: immediately launch the video player once!
            if (result.favoriteMatches.size == 1) {
                val singleStream = result.favoriteMatches.first()
                if (!isStreamValidForActivePlaylist(singleStream, expectedPlaylistId)) {
                    _beinChannelMatcherState.value = null
                    return@launch
                }
                if (!claimMatcherPlayback(requestGen)) return@launch
                matcherRequestGeneration.incrementAndGet()
                _beinChannelMatcherState.value = null
                onAutoPlaySingleStream(singleStream)
            } else {
                // Either multiple versions of the channel exist in Favorites (Case A multi-version),
                // or no match was found in Favorites (Case B catalog candidates / missing-favorite).
                _beinChannelMatcherState.value = BeinChannelMatcherState(
                    match = match,
                    favoriteMatchedStreams = result.favoriteMatches,
                    livePlaylistCandidates = result.livePlaylistCandidates,
                    matchedStreams = result.favoriteMatches,
                    resolvedChannelLabel = result.resolvedChannelLabel,
                    resolvedProviderName = result.resolvedProviderName,
                    usedMenaFallbackProvider = result.usedMenaFallbackProvider,
                    availableMenaChannelOptions = result.availableMenaChannelOptions,
                    optionsAvailableInFavorites = result.optionsAvailableInFavorites,
                    requiresAddToFavoritesPrompt = result.favoriteMatches.isEmpty(),
                    missingFavoriteNotificationMessage =
                        "\"${result.resolvedChannelLabel}\" is not in your Favorites yet. Please test and add \"${result.resolvedChannelLabel}\" to your Favorites first to watch this game.",
                    isLoading = false,
                    activePlaylistId = expectedPlaylistId,
                    hasActivePlaylist = true,
                    lookupErrorMessage = null,
                    savingStreamId = null,
                    saveErrorMessage = null,
                    requestSessionId = requestGen
                )
            }
        }
    }

    /**
     * Switches between the match's MENA broadcaster options inside the Kickoff Channel dialog.
     * Looks up the selected channel in Favorites (Tier 1) and Live TV catalog (Tier 2).
     */
    fun selectMenaChannelOptionInMatcher(
        channelLabel: String,
        onAutoPlaySingleStream: ((StreamEntity) -> Unit)? = null
    ) {
        val currentState = _beinChannelMatcherState.value ?: return
        val targetChannel = channelLabel.trim().ifBlank { currentState.match.beinChannel }
        val missingMessage =
            "\"$targetChannel\" is not in your Favorites yet. Please test and add \"$targetChannel\" to your Favorites first to watch this game."

        val requestGen = matcherRequestGeneration.incrementAndGet()
        matcherLookupJob?.cancel()
        matcherLookupJob = null
        matcherPinAndPlayJob?.cancel()
        matcherPinAndPlayJob = null

        val playlist = currentMatcherPlaylist()
        hasObservedInitialActivePlaylist = true
        lastObservedActivePlaylistId = playlist?.id
        if (playlist == null) {
            _beinChannelMatcherState.value = currentState.copy(
                favoriteMatchedStreams = emptyList(),
                livePlaylistCandidates = emptyList(),
                matchedStreams = emptyList(),
                resolvedChannelLabel = targetChannel,
                resolvedProviderName = footballRepository.detectMenaProviderFromLabel(targetChannel),
                requiresAddToFavoritesPrompt = true,
                missingFavoriteNotificationMessage = missingMessage,
                isLoading = false,
                activePlaylistId = null,
                hasActivePlaylist = false,
                lookupErrorMessage = null,
                savingStreamId = null,
                saveErrorMessage = null
            )
            return
        }

        val expectedPlaylistId = playlist.id
        _beinChannelMatcherState.value = currentState.copy(
            favoriteMatchedStreams = emptyList(),
            livePlaylistCandidates = emptyList(),
            matchedStreams = emptyList(),
            resolvedChannelLabel = targetChannel,
            resolvedProviderName = footballRepository.detectMenaProviderFromLabel(targetChannel),
            isLoading = true,
            activePlaylistId = expectedPlaylistId,
            hasActivePlaylist = true,
            lookupErrorMessage = null,
            savingStreamId = null,
            saveErrorMessage = null
        )

        matcherLookupJob = viewModelScope.launch {
            val result = try {
                executeMatcherLookup(
                    playlistId = expectedPlaylistId,
                    match = currentState.match,
                    channelLabel = targetChannel
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                if (isMatcherRequestStillValid(requestGen, currentState.match.matchId, targetChannel, expectedPlaylistId)) {
                    _beinChannelMatcherState.value = _beinChannelMatcherState.value?.copy(
                        isLoading = false,
                        lookupErrorMessage = "Unable to search your playlist right now. Please try again."
                    )
                } else if (matcherRequestGeneration.get() == requestGen && currentMatcherPlaylist()?.id != expectedPlaylistId) {
                    dismissBeinChannelMatcher()
                }
                return@launch
            }

            if (!isMatcherRequestStillValid(requestGen, currentState.match.matchId, targetChannel, expectedPlaylistId)) {
                if (matcherRequestGeneration.get() == requestGen && currentMatcherPlaylist()?.id != expectedPlaylistId) {
                    dismissBeinChannelMatcher()
                }
                return@launch
            }

            if (result.favoriteMatches.size == 1 && onAutoPlaySingleStream != null) {
                val singleStream = result.favoriteMatches.first()
                if (!isStreamValidForActivePlaylist(singleStream, expectedPlaylistId)) {
                    _beinChannelMatcherState.value = null
                    return@launch
                }
                if (!claimMatcherPlayback(requestGen)) return@launch
                matcherRequestGeneration.incrementAndGet()
                _beinChannelMatcherState.value = null
                onAutoPlaySingleStream(singleStream)
            } else {
                _beinChannelMatcherState.value = BeinChannelMatcherState(
                    match = currentState.match,
                    favoriteMatchedStreams = result.favoriteMatches,
                    livePlaylistCandidates = result.livePlaylistCandidates,
                    matchedStreams = result.favoriteMatches,
                    resolvedChannelLabel = result.resolvedChannelLabel,
                    resolvedProviderName = result.resolvedProviderName,
                    usedMenaFallbackProvider = result.usedMenaFallbackProvider,
                    availableMenaChannelOptions = result.availableMenaChannelOptions,
                    optionsAvailableInFavorites = result.optionsAvailableInFavorites,
                    requiresAddToFavoritesPrompt = result.favoriteMatches.isEmpty(),
                    missingFavoriteNotificationMessage =
                        "\"${result.resolvedChannelLabel}\" is not in your Favorites yet. Please test and add \"${result.resolvedChannelLabel}\" to your Favorites first to watch this game.",
                    isLoading = false,
                    activePlaylistId = expectedPlaylistId,
                    hasActivePlaylist = true,
                    lookupErrorMessage = null,
                    savingStreamId = null,
                    saveErrorMessage = null,
                    requestSessionId = requestGen
                )
            }
        }
    }

    fun retryBeinChannelLookup(
        onAutoPlaySingleStream: ((StreamEntity) -> Unit)? = null
    ) {
        val currentState = _beinChannelMatcherState.value ?: return
        selectMenaChannelOptionInMatcher(
            channelLabel = currentState.resolvedChannelLabel,
            onAutoPlaySingleStream = onAutoPlaySingleStream
        )
    }

    fun playStreamFromMatcherOnce(
        stream: StreamEntity,
        onPlayStream: (StreamEntity) -> Unit
    ) {
        val currentState = _beinChannelMatcherState.value ?: return
        if (currentState.isLoading || currentState.savingStreamId != null) return
        val expectedPlaylistId = currentState.activePlaylistId
        if (expectedPlaylistId != null && !isStreamValidForActivePlaylist(stream, expectedPlaylistId)) {
            dismissBeinChannelMatcher()
            return
        }
        val requestGen = matcherRequestGeneration.get()
        if (!claimMatcherPlayback(requestGen)) return
        matcherRequestGeneration.incrementAndGet()
        matcherLookupJob?.cancel()
        matcherLookupJob = null
        matcherPinAndPlayJob?.cancel()
        matcherPinAndPlayJob = null
        _beinChannelMatcherState.value = null
        onPlayStream(stream)
    }

    fun toggleStreamFavoriteInMatcher(stream: StreamEntity) {
        val currentState = _beinChannelMatcherState.value ?: return
        val playlist = currentMatcherPlaylist() ?: return
        val expectedPlaylistId = playlist.id
        if (currentState.activePlaylistId != null && currentState.activePlaylistId != expectedPlaylistId) {
            dismissBeinChannelMatcher()
            return
        }
        val requestGen = matcherRequestGeneration.incrementAndGet()
        matcherLookupJob?.cancel()
        matcherLookupJob = viewModelScope.launch {
            try {
                persistMatcherFavorite(stream.id, !stream.isFavorite)
                val result = executeMatcherLookup(
                    playlistId = expectedPlaylistId,
                    match = currentState.match,
                    channelLabel = currentState.resolvedChannelLabel
                )
                if (!isMatcherRequestStillValid(requestGen, currentState.match.matchId, currentState.resolvedChannelLabel, expectedPlaylistId)) {
                    return@launch
                }
                _beinChannelMatcherState.value = currentState.copy(
                    favoriteMatchedStreams = result.favoriteMatches,
                    livePlaylistCandidates = result.livePlaylistCandidates,
                    matchedStreams = result.favoriteMatches,
                    optionsAvailableInFavorites = result.optionsAvailableInFavorites,
                    requiresAddToFavoritesPrompt = result.favoriteMatches.isEmpty(),
                    isLoading = false,
                    lookupErrorMessage = null,
                    saveErrorMessage = null
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                if (isMatcherRequestStillValid(requestGen, currentState.match.matchId, currentState.resolvedChannelLabel, expectedPlaylistId)) {
                    _beinChannelMatcherState.value = _beinChannelMatcherState.value?.copy(
                        saveErrorMessage = "Unable to update Favorites right now. Please try again."
                    )
                }
            }
        }
    }

    fun pinToFavoritesAndPlayStream(
        stream: StreamEntity,
        onPlayStream: (StreamEntity) -> Unit
    ) {
        val currentState = _beinChannelMatcherState.value
        if (currentState != null) {
            if (currentState.isLoading || currentState.savingStreamId != null) return
            val expectedPlaylistId = currentState.activePlaylistId
            if (expectedPlaylistId != null && !isStreamValidForActivePlaylist(stream, expectedPlaylistId)) {
                dismissBeinChannelMatcher()
                return
            }
            val requestGen = matcherRequestGeneration.get()
            _beinChannelMatcherState.value = currentState.copy(
                savingStreamId = stream.id,
                saveErrorMessage = null
            )
            matcherPinAndPlayJob?.cancel()
            matcherPinAndPlayJob = viewModelScope.launch {
                try {
                    persistMatcherFavorite(stream.id, true)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    if (matcherRequestGeneration.get() == requestGen && _beinChannelMatcherState.value != null) {
                        if (expectedPlaylistId != null && !isStreamValidForActivePlaylist(stream, expectedPlaylistId)) {
                            dismissBeinChannelMatcher()
                        } else {
                            _beinChannelMatcherState.value = _beinChannelMatcherState.value?.copy(
                                savingStreamId = null,
                                saveErrorMessage = "Couldn't save this stream to Favorites. Try again or use Play once."
                            )
                        }
                    }
                    return@launch
                }

                if (matcherRequestGeneration.get() != requestGen || _beinChannelMatcherState.value == null) {
                    return@launch
                }
                if (expectedPlaylistId != null && !isStreamValidForActivePlaylist(stream, expectedPlaylistId)) {
                    dismissBeinChannelMatcher()
                    return@launch
                }
                if (!claimMatcherPlayback(requestGen)) return@launch
                matcherRequestGeneration.incrementAndGet()
                _beinChannelMatcherState.value = null
                onPlayStream(stream.copy(isFavorite = true))
            }
            return
        }

        // Direct fallback when invoked outside an active matcher state (preserves backwards compatibility)
        if (matcherPinAndPlayJob?.isActive == true) return
        val requestGen = matcherRequestGeneration.incrementAndGet()
        matcherPinAndPlayJob = viewModelScope.launch {
            try {
                persistMatcherFavorite(stream.id, true)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                return@launch
            }
            if (matcherRequestGeneration.get() != requestGen) return@launch
            if (!claimMatcherPlayback(requestGen)) return@launch
            _beinChannelMatcherState.value = null
            onPlayStream(stream.copy(isFavorite = true))
        }
    }

    fun dismissBeinChannelMatcher() {
        matcherRequestGeneration.incrementAndGet()
        matcherLookupJob?.cancel()
        matcherLookupJob = null
        matcherPinAndPlayJob?.cancel()
        matcherPinAndPlayJob = null
        _beinChannelMatcherState.value = null
    }

    fun openMatchCenterDossier(match: FootballMatch) {
        if (_selectedMatchDossier.value?.match?.matchId != match.matchId) {
            _selectedMatchDossier.value = MatchFullDossier(
                match = match,
                halfTimeScoreLabel = match.halfTimeScore?.let { "HT $it" } ?: "HT - : -",
                fullTimeScoreLabel = null,
                refereeName = "",
                attendanceLabel = "",
                pitchConditionLabel = "",
                timelineEvents = emptyList(),
                lineups = MatchLineupsData(
                    isConfirmed = false,
                    homeFormation = "",
                    awayFormation = "",
                    homeCoach = "",
                    awayCoach = "",
                    homeStartingXI = emptyList(),
                    awayStartingXI = emptyList(),
                    homeBench = emptyList(),
                    awayBench = emptyList(),
                    missingPlayers = emptyList()
                ),
                stats = emptyList(),
                homeFormLast5 = emptyList(),
                awayFormLast5 = emptyList(),
                h2hMeetings = emptyList(),
                standingsTable = emptyList(),
                menaBroadcastGuide = emptyList(),
                countryZone = _selectedCountryZone.value,
                seasonTimeMode = _selectedSeasonTimeMode.value
            )
        }
        viewModelScope.launch {
            _isLoadingMatchDossier.value = true
            try {
                val dossier = footballRepository.fetchMatchFullDossier(match)
                _selectedMatchDossier.value = dossier
            } finally {
                _isLoadingMatchDossier.value = false
            }
        }
    }

    fun refreshActiveMatchDossier() {
        val currentMatch = _selectedMatchDossier.value?.match ?: return
        openMatchCenterDossier(currentMatch)
    }

    fun closeMatchCenterDossier() {
        _selectedMatchDossier.value = null
        _isLoadingMatchDossier.value = false
    }

    fun setScreen(screen: AppScreen) {
        // ADR-003: Ordinary phone navigation is strictly independent and NEVER auto-mirrors to TV.
        _currentScreen.value = screen
    }

    /**
     * ADR-003 Explicit Navigation: Sends the phone's current screen/filter/search context to the TV
     * ONLY when the user explicitly taps "Send Current Page to TV".
     */
    fun sendCurrentPageToTvExplicitly(
        categoryId: String? = _selectedTournamentFilter.value.takeIf { it != "ALL" },
        searchQuery: String = _teamSearchQuery.value
    ) {
        viewModelScope.launch {
            val payloadObj = JSONObject().apply {
                put("screenName", _currentScreen.value.name)
                put("categoryId", categoryId.orEmpty())
                put("searchQuery", searchQuery)
                put("matchDayName", _selectedMatchDay.value.name)
            }
            val v2Client = tvSyncManager.getV2WebSocketClient()
            if (v2Client != null && v2Client.connectionState.value == TransportConnectionState.CONNECTED) {
                val res = tvSyncManager.sendSequencedCommand(
                    type = SyncCommandType.CMD_NAVIGATE_EXPLICIT,
                    payloadJson = payloadObj.toString()
                )
                val ack = res.getOrNull()
                if (ack != null && !ack.accepted && ack.reason.isNotBlank()) {
                    _tvSyncErrorMessage.value = ack.reason
                }
            } else if (tvSyncState.value.role == SyncRole.PHONE_CONTROLLER && tvSyncState.value.isSyncActive) {
                tvSyncManager.sendNavMirror(
                    RemoteNavMirrorCommand(
                        screenName = _currentScreen.value.name,
                        categoryId = categoryId,
                        searchQuery = searchQuery,
                        matchDayName = _selectedMatchDay.value.name
                    )
                )
            }
        }
    }

    /**
     * Explicitly asks the TV Host to roll back to its previous stream after a playback error.
     */
    fun requestTvRollbackPreviousStream() {
        viewModelScope.launch {
            val res = tvSyncManager.sendSequencedCommand(
                type = SyncCommandType.CMD_ROLLBACK_PREVIOUS,
                payloadJson = "{}"
            )
            val ack = res.getOrNull()
            if (ack != null && !ack.accepted && ack.reason.isNotBlank()) {
                _tvSyncErrorMessage.value = ack.reason
            }
        }
    }

    /**
     * Explicitly requests the Single-Phone Active Control Lease when a second paired phone wants control.
     */
    fun requestTakeControlLease() {
        viewModelScope.launch {
            val res = tvSyncManager.sendSequencedCommand(
                type = SyncCommandType.CMD_TAKE_CONTROL,
                payloadJson = "{}"
            )
            val ack = res.getOrNull()
            if (ack != null && ack.accepted) {
                _tvSyncErrorMessage.value = null
            } else if (ack != null && ack.reason.isNotBlank()) {
                _tvSyncErrorMessage.value = ack.reason
            }
        }
    }

    /**
     * ADR-004 Explicit TV Profile Switch: Normal local playlist switching on the Phone NEVER interrupts
     * TV playback; this command is sent ONLY after explicit user confirmation to switch the TV's profile.
     */
    fun requestTvProfileSwitchExplicitly(playlistId: Long) {
        viewModelScope.launch {
            val playlist = allPlaylists.value.firstOrNull { it.id == playlistId }
                ?: repository.getPlaylistById(playlistId)
            val payloadObj = JSONObject().apply {
                put("playlistId", playlistId)
                if (playlist != null) {
                    put("playlistName", playlist.name)
                    put("serverUrl", playlist.serverUrl)
                    put("username", playlist.username)
                }
            }
            val res = tvSyncManager.sendSequencedCommand(
                type = SyncCommandType.CMD_SWITCH_PROFILE,
                payloadJson = payloadObj.toString()
            )
            val ack = res.getOrNull()
            if (ack != null && !ack.accepted && ack.reason.isNotBlank()) {
                _tvSyncErrorMessage.value = ack.reason
            }
        }
    }

    /**
     * Revokes local TV pairing trust on this phone and leaves Sync Mode without stopping TV playback.
     */
    fun forgetAndDisconnectTv() {
        _tvSyncErrorMessage.value = null
        tvSyncManager.pairingController.clearAllDevices()
        tvSyncManager.clearLastAckedRevisionsByPeer()
        val app = getApplication<Application>()
        app.getSharedPreferences("setplay_tv_sync_prefs", android.content.Context.MODE_PRIVATE)
            .edit()
            .remove("last_tv_ip")
            .remove("last_tv_port")
            .remove("last_tv_pin")
            .remove("last_tv_name")
            .apply()
        tvSyncManager.leaveSyncMode()
        _pairedDevices.value = tvSyncManager.pairingController.getPairedDevices()
    }

    fun revokePairedPhoneDevice(deviceId: String) {
        tvSyncManager.pairingController.revokeDevice(deviceId)
        _pairedDevices.value = tvSyncManager.pairingController.getPairedDevices()
    }

    fun refreshPairedDevicesList() {
        _pairedDevices.value = tvSyncManager.pairingController.getPairedDevices()
    }

    fun rotateTvHostPin(): String {
        _tvSyncErrorMessage.value = null
        return tvSyncManager.rotateTvHostPin()
    }

    fun isTvSyncV2ServerActive(): Boolean =
        tvSyncManager.getV2WebSocketServer() != null || tvSyncState.value.v2WsPort > 0

    fun rotateTvPairingSession() {
        if (tvSyncManager.syncV2Enabled || tvSyncManager.getV2WebSocketServer() != null) {
            _activePairingSession.value = tvSyncManager.pairingController.startOrRotatePairingSession()
        } else {
            _activePairingSession.value = null
            rotateTvHostPin()
        }
    }

    /**
     * Records a local Sync v2 HLC delta mutation into Room (`sync_delta_records`) so incremental
     * Phone ↔ TV synchronization exchanges real user mutations with monotonic revisions.
     */
    suspend fun recordSyncDeltaMutation(
        domain: String,
        recordKey: String,
        payloadJson: String,
        isDeleted: Boolean = false
    ): SyncDeltaRecordEntity? {
        val localDeviceId = tvSyncManager.getLocalSyncDeviceId()
        val tickedClock = synchronized(hlcLock) {
            val next = HybridLogicalClock.tick(
                physicalNowMs = System.currentTimeMillis(),
                lastLocal = lastLocalHlc,
                localDeviceId = localDeviceId
            )
            lastLocalHlc = next
            next
        }
        val recorded = SyncDeltaEngine.recordLocalMutation(
            dao = database.syncDeltaDao(),
            recordKey = recordKey,
            domain = domain,
            payloadJson = payloadJson,
            isDeleted = isDeleted,
            hlcTimestampMs = tickedClock.hlcTimestampMs,
            hlcCounter = tickedClock.hlcCounter,
            originDeviceId = tickedClock.originDeviceId
        )
        if (recorded != null) {
            lastKnownLocalMaxRevision = maxOf(lastKnownLocalMaxRevision, recorded.revision)
            val peerId = resolveCurrentSyncPeerId()
            val ackedRev = tvSyncManager.getLastSentAckedRevisionForPeer(peerId)
            val pending = (lastKnownLocalMaxRevision - ackedRev).coerceAtLeast(0L).toInt()
            _syncDiagnostics.update { it.copy(pendingLocalChangesCount = pending) }
            synchronized(hlcLock) {
                if (recorded.revision < pendingLivePushMinRevision) {
                    pendingLivePushMinRevision = recorded.revision
                }
            }
            tvSyncManager.scheduleDebouncedDeltaPush(400L) { pushPeerId ->
                val baseRevision = synchronized(hlcLock) {
                    val captured = pendingLivePushMinRevision
                    pendingLivePushMinRevision = Long.MAX_VALUE
                    captured
                }
                val sinceRev = ((if (baseRevision == Long.MAX_VALUE) recorded.revision else baseRevision) - 1L)
                    .coerceAtLeast(0L)
                val rawPacket = SyncDeltaEngine.buildOutgoingPacket(
                    dao = database.syncDeltaDao(),
                    localDeviceId = localDeviceId,
                    sinceRevision = sinceRev,
                    excludeOriginDeviceId = pushPeerId.takeIf { it.isNotBlank() && it != "default_peer" }
                )
                rawPacket.copy(
                    entries = syncCoordinator.filterOutgoingEntries(
                        entries = rawPacket.entries,
                        session = tvSyncManager.negotiatedSession.value
                    )
                )
            }
        }
        return recorded
    }

    private fun resolveCurrentSyncPeerId(): String {
        return tvSyncState.value.connectedPeerDeviceId
            .ifBlank { tvSyncManager.negotiatedSession.value?.peerDeviceId.orEmpty() }
            .ifBlank { tvSyncManager.getSavedTvV2Target()?.third.orEmpty() }
            .ifBlank { "default_peer" }
    }

    private suspend fun computePendingLocalChangesCount(peerIdOverride: String? = null): Int {
        val maxRev = runCatching { database.syncDeltaDao().getMaxRevision() ?: 0L }
            .getOrDefault(lastKnownLocalMaxRevision)
        lastKnownLocalMaxRevision = maxOf(lastKnownLocalMaxRevision, maxRev)
        val peerId = peerIdOverride?.takeIf { it.isNotBlank() } ?: resolveCurrentSyncPeerId()
        val ackedRev = tvSyncManager.getLastSentAckedRevisionForPeer(peerId)
        return (maxRev - ackedRev).coerceAtLeast(0L).toInt()
    }

    /**
     * Triggers an immediate encrypted Sync v3 delta exchange (pull + capability-filtered push)
     * with the currently paired peer and refreshes [syncDiagnostics].
     */
    fun triggerManualSyncNow() {
        viewModelScope.launch(Dispatchers.IO) {
            _syncDiagnostics.update { it.copy(isSyncingNow = true) }
            var syncSucceeded = false
            try {
                val peerId = resolveCurrentSyncPeerId()
                val pullSinceRev = tvSyncManager.getLastAckedRevisionForPeer(peerId)
                val pushSinceRev = tvSyncManager.getLastSentAckedRevisionForPeer(peerId)
                val rawOutgoing = SyncDeltaEngine.buildOutgoingPacket(
                    dao = database.syncDeltaDao(),
                    localDeviceId = tvSyncManager.getLocalSyncDeviceId(),
                    sinceRevision = pushSinceRev,
                    excludeOriginDeviceId = peerId.takeIf { it != "default_peer" }
                )
                val filteredOutgoing = rawOutgoing.copy(
                    entries = syncCoordinator.filterOutgoingEntries(
                        entries = rawOutgoing.entries,
                        session = tvSyncManager.negotiatedSession.value
                    )
                )
                val result = tvSyncManager.requestDeltaSyncWithPeer(
                    peerDeviceId = peerId,
                    sinceRevisionOverride = pullSinceRev,
                    outgoingPacket = filteredOutgoing.takeIf { it.entries.isNotEmpty() }
                )
                syncSucceeded = result.isSuccess
            } finally {
                val pending = computePendingLocalChangesCount()
                _syncDiagnostics.update { current ->
                    current.copy(
                        isSyncingNow = false,
                        pendingLocalChangesCount = pending,
                        lastSyncedAtMs = if (syncSucceeded) System.currentTimeMillis() else current.lastSyncedAtMs
                    )
                }
            }
        }
    }

    /**
     * Delegates winning merged incremental delta records to the capability-aware [SyncCoordinator]
     * so unsupported/unknown domains are ignored safely and ADR-004 device-local keys are never mutated.
     */
    private suspend fun applyMergedDeltaRecordsLocally(records: List<SyncDeltaRecordEntity>) {
        syncCoordinator.applyIncomingRecords(
            records = records,
            session = tvSyncManager.negotiatedSession.value
        )
    }

    // =========================================================================
    // Local Wi-Fi Phone ↔ TV QR Companion & Sync Operations
    // =========================================================================
    suspend fun buildCurrentVaultSyncPayload(): VaultSyncPayload {
        val playlist = activePlaylist.value ?: repository.getActivePlaylistOnce()
        val favIds = if (playlist != null) {
            val liveFavs = database.streamDao().getFavoriteProviderIds(playlist.id, "live").map { "live:$it" }
            val movieFavs = database.streamDao().getFavoriteProviderIds(playlist.id, "movie").map { "movie:$it" }
            val seriesFavs = database.streamDao().getFavoriteProviderIds(playlist.id, "series").map { "series:$it" }
            liveFavs + movieFavs + seriesFavs
        } else {
            emptyList()
        }
        val app = getApplication<Application>()
        val subPrefs = app.getSharedPreferences(com.example.ui.player.PlayerViewModel.SUBTITLE_PREFS_NAME, android.content.Context.MODE_PRIVATE)
        val prefSubLang = subPrefs.getString(com.example.ui.player.PlayerViewModel.KEY_LAST_SUBTITLE_LANG, "").orEmpty()
        val resumeMap = repository.episodeResumeMap.value.mapValues { it.value.positionMs }

        return VaultSyncPayload(
            playlistName = playlist?.name.orEmpty(),
            serverUrl = playlist?.serverUrl.orEmpty(),
            username = playlist?.username.orEmpty(),
            password = playlist?.password.orEmpty(),
            playlistType = playlist?.sourceType?.ifBlank { "XTREAM" } ?: "XTREAM",
            favoriteStreamIds = favIds,
            countryZoneCode = _selectedCountryZone.value.countryCode,
            preferredSubtitleLang = prefSubLang,
            episodeResumeMap = resumeMap,
            epgUrl = playlist?.epgUrl.orEmpty(),
            customUserAgent = playlist?.customUserAgent.orEmpty(),
            autoRefreshHours = playlist?.autoRefreshHours ?: 24
        )
    }

    suspend fun applyIncomingVaultPayload(payload: VaultSyncPayload) {
        if (payload.countryZoneCode.isNotBlank() &&
            !payload.countryZoneCode.equals(_selectedCountryZone.value.countryCode, ignoreCase = true)
        ) {
            selectCountryZone(payload.countryZoneCode, recordDelta = false)
        }

        if (payload.preferredSubtitleLang.isNotBlank()) {
            val app = getApplication<Application>()
            app.getSharedPreferences(
                com.example.ui.player.PlayerViewModel.SUBTITLE_PREFS_NAME,
                android.content.Context.MODE_PRIVATE
            ).edit()
                .putString(com.example.ui.player.PlayerViewModel.KEY_LAST_SUBTITLE_LANG, payload.preferredSubtitleLang)
                .apply()
        }

        var targetPlaylist = activePlaylist.value ?: repository.getActivePlaylistOnce()
        val previousActiveId = targetPlaylist?.id
        val incomingType = IptvSourceType.fromWireValue(payload.playlistType)
        if (incomingType == IptvSourceType.M3U_LOCAL) {
            val localSyncNotice = "Local M3U files stay on the sender device. Use an M3U URL to sync across Phone & TV."
            android.util.Log.i("MainViewModel", localSyncNotice)
            _connectionTestState.value = ConnectionTestState.Error(localSyncNotice)
        } else if (incomingType == IptvSourceType.M3U_URL && payload.serverUrl.isNotBlank()) {
            val incomingUrl = payload.serverUrl.trim()
            val knownPlaylists = allPlaylists.value.ifEmpty {
                database.playlistDao().getAllPlaylists().first()
            }
            val existing = knownPlaylists.find {
                it.serverUrl.equals(incomingUrl, ignoreCase = true) &&
                    IptvSourceType.fromWireValue(it.sourceType) == IptvSourceType.M3U_URL
            }
            if (existing != null) {
                val incomingEpg = payload.epgUrl.trim()
                val incomingUa = payload.customUserAgent.trim()
                val incomingRefresh = payload.autoRefreshHours
                val mergedEpg = if (incomingEpg.isNotBlank() && incomingEpg != existing.epgUrl) {
                    incomingEpg
                } else {
                    existing.epgUrl
                }
                val mergedUa = if (incomingUa.isNotBlank() && incomingUa != existing.customUserAgent) {
                    incomingUa
                } else {
                    existing.customUserAgent
                }
                val mergedRefresh = if (incomingRefresh >= 1 && incomingRefresh != existing.autoRefreshHours) {
                    incomingRefresh
                } else {
                    existing.autoRefreshHours
                }
                val updatedPlaylist = if (
                    mergedEpg != existing.epgUrl ||
                    mergedUa != existing.customUserAgent ||
                    mergedRefresh != existing.autoRefreshHours
                ) {
                    existing.copy(
                        epgUrl = mergedEpg,
                        customUserAgent = mergedUa,
                        autoRefreshHours = mergedRefresh
                    ).also { database.playlistDao().updatePlaylist(it) }
                } else {
                    existing
                }
                // ADR-004: preserve device-local active playlist unless none is active yet
                if (previousActiveId == null) {
                    repository.setActivePlaylist(updatedPlaylist.id)
                }
                targetPlaylist = updatedPlaylist
            } else {
                // Require explicit on-TV user confirmation before importing a foreign M3U URL
                _pendingIncomingAccountImport.value = payload
                return
            }
        } else if (payload.serverUrl.isNotBlank() && payload.username.isNotBlank()) {
            val incomingUrl = payload.serverUrl.trim()
            val incomingUser = payload.username.trim()
            val knownPlaylists = allPlaylists.value.ifEmpty {
                database.playlistDao().getAllPlaylists().first()
            }
            val existing = knownPlaylists.find {
                it.serverUrl.equals(incomingUrl, ignoreCase = true) &&
                    it.username.equals(incomingUser, ignoreCase = true)
            }
            if (existing != null) {
                // ADR-004: preserve device-local active playlist unless none is active yet
                if (previousActiveId == null) {
                    repository.setActivePlaylist(existing.id)
                }
                targetPlaylist = existing
            } else if (payload.password.isNotBlank()) {
                val isKnownServerUrl = knownPlaylists.any {
                    it.serverUrl.equals(incomingUrl, ignoreCase = true)
                }
                if (!isKnownServerUrl) {
                    // Require explicit on-TV user confirmation before importing a foreign provider serverUrl
                    _pendingIncomingAccountImport.value = payload
                    return
                }
                targetPlaylist = importAndActivateVaultPlaylist(payload, previousActiveId)
            }
        }

        val activeId = targetPlaylist?.id ?: return
        applyVaultFavoritesAndResume(activeId, payload)
    }

    fun confirmIncomingAccountImport() {
        val pending = _pendingIncomingAccountImport.value ?: return
        _pendingIncomingAccountImport.value = null
        viewModelScope.launch {
            val previousActiveId = (activePlaylist.value ?: repository.getActivePlaylistOnce())?.id
            val imported = importAndActivateVaultPlaylist(pending, previousActiveId)
            val activeId = imported?.id ?: return@launch
            applyVaultFavoritesAndResume(activeId, pending)
        }
    }

    fun dismissIncomingAccountImport() {
        _pendingIncomingAccountImport.value = null
    }

    private suspend fun importAndActivateVaultPlaylist(
        payload: VaultSyncPayload,
        previousActiveId: Long?
    ): PlaylistEntity? {
        val resolvedType = IptvSourceType.fromWireValue(payload.playlistType)
        val newPlaylist = PlaylistEntity(
            name = payload.playlistName.ifBlank {
                if (resolvedType.isM3u) "Synced M3U Playlist" else "Synced Xtream Account"
            },
            serverUrl = payload.serverUrl.trim(),
            username = payload.username.trim(),
            password = payload.password.trim(),
            isActive = true,
            sourceType = resolvedType.wireValue,
            epgUrl = payload.epgUrl.trim(),
            customUserAgent = payload.customUserAgent.trim(),
            autoRefreshHours = payload.autoRefreshHours.coerceAtLeast(1)
        )
        val newId = repository.addOrUpdatePlaylist(newPlaylist)
        if (previousActiveId != null && previousActiveId != newId) {
            CatalogTaskOrchestrator.cancelPlaylistTasks(getApplication(), previousActiveId)
        }
        repository.setActivePlaylist(newId)
        val created = repository.getPlaylistById(newId)
        if (created != null) {
            CatalogTaskOrchestrator.enqueueAccountSync(getApplication(), newId)
        }
        return created
    }

    private suspend fun applyVaultFavoritesAndResume(activeId: Long, payload: VaultSyncPayload) {
        val liveFavs = mutableListOf<Long>()
        val movieFavs = mutableListOf<Long>()
        val seriesFavs = mutableListOf<Long>()
        payload.favoriteStreamIds.forEach { token ->
            val type = token.substringBefore(":", "live").lowercase(Locale.ROOT)
            val idLong = token.substringAfter(":", token).toLongOrNull() ?: return@forEach
            when (type) {
                "movie" -> movieFavs.add(idLong)
                "series" -> seriesFavs.add(idLong)
                else -> liveFavs.add(idLong)
            }
        }
        if (liveFavs.isNotEmpty()) database.streamDao().restoreFavorites(activeId, "live", liveFavs)
        if (movieFavs.isNotEmpty()) database.streamDao().restoreFavorites(activeId, "movie", movieFavs)
        if (seriesFavs.isNotEmpty()) database.streamDao().restoreFavorites(activeId, "series", seriesFavs)

        payload.episodeResumeMap.forEach { (rawKey, posMs) ->
            val epId = rawKey.substringAfter("_ep_", "").toLongOrNull()
            if (epId != null && posMs > 0L) {
                repository.saveEpisodePositionMs(activeId, epId, posMs)
            }
        }
    }

    fun startTvHostMode() {
        _tvSyncErrorMessage.value = null
        tvSyncManager.startTvHostServer()
        _activePairingSession.value = if (tvSyncManager.syncV2Enabled || tvSyncManager.getV2WebSocketServer() != null) {
            if (tvSyncManager.pairingController.isPairingSessionExpired() || _activePairingSession.value == null) {
                tvSyncManager.pairingController.getActivePairingSession()
                    ?: tvSyncManager.pairingController.startOrRotatePairingSession()
            } else {
                _activePairingSession.value
            }
        } else {
            null
        }
        _pairedDevices.value = tvSyncManager.pairingController.getPairedDevices()
    }

    fun startPhoneSyncDiscovery() {
        _tvSyncErrorMessage.value = null
        tvSyncManager.startNsdDiscovery()
    }

    fun connectPhoneToTv(ip: String, port: Int, pin: String, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            _tvSyncErrorMessage.value = null
            val trimmedIp = ip.trim()
            val trimmedPin = pin.trim()
            if (trimmedIp.isEmpty() || trimmedPin.isEmpty() || port !in 1..65535) {
                _tvSyncErrorMessage.value = "Enter a valid TV IP address and 6-character pairing code."
                return@launch
            }
            val isLegacyNumericPin = trimmedPin.length == 6 && trimmedPin.all(Char::isDigit)

            if (tvSyncManager.syncV2Enabled) {
                val v2Result = tvSyncManager.pairAndConnectV2(
                    hostIp = trimmedIp,
                    bootstrapPort = port,
                    pairingCode = trimmedPin
                )
                if (v2Result.isSuccess) {
                    _pairedDevices.value = tvSyncManager.pairingController.getPairedDevices()
                    onSuccess()
                    return@launch
                }
                if (!isLegacyNumericPin) {
                    _tvSyncErrorMessage.value = v2Result.exceptionOrNull()?.message ?: "Could not pair with TV"
                    return@launch
                }
            }

            val localVault = buildCurrentVaultSyncPayload()
            val result = tvSyncManager.connectToTvHost(
                hostIp = ip,
                port = port,
                pin = trimmedPin,
                localVault = localVault,
                onRemoteVaultReceived = { remoteVault ->
                    applyIncomingVaultPayload(remoteVault)
                }
            )
            if (result.isSuccess) {
                onSuccess()
            } else {
                _tvSyncErrorMessage.value = result.exceptionOrNull()?.message ?: "Could not connect to TV"
            }
        }
    }

    fun reconnectToLastTv(onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            _tvSyncErrorMessage.value = null
            val localVault = buildCurrentVaultSyncPayload()
            val result = tvSyncManager.rejoinLastTvHost(
                localVault = localVault,
                onRemoteVaultReceived = { remoteVault ->
                    applyIncomingVaultPayload(remoteVault)
                }
            )
            if (result.isSuccess) {
                onSuccess()
            } else {
                _tvSyncErrorMessage.value = result.exceptionOrNull()?.message ?: "Could not reconnect to saved TV"
            }
        }
    }

    fun leaveTvSyncMode() {
        _tvSyncErrorMessage.value = null
        tvSyncManager.leaveSyncMode()
    }

    fun setEditionOverride(edition: com.example.util.SetPlayEdition?) {
        com.example.util.EditionResolver.runtimeEditionOverride = edition
        _editionOverride.value = edition
        if (com.example.util.EditionResolver.resolveEdition(getApplication()) == com.example.util.SetPlayEdition.TV) {
            tvSyncManager.startTvHostServer()
        }
    }

    fun playStreamOnSyncedTv(stream: StreamEntity, playlist: PlaylistEntity? = activePlaylist.value) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val subPrefs = app.getSharedPreferences(
                com.example.ui.player.PlayerViewModel.SUBTITLE_PREFS_NAME,
                android.content.Context.MODE_PRIVATE
            )
            val preferredSub = subPrefs.getString(com.example.ui.player.PlayerViewModel.KEY_LAST_SUBTITLE_LANG, "").orEmpty()
            val cmd = RemotePlayCommand(
                streamId = stream.streamId.toString(),
                streamName = stream.name,
                streamType = stream.streamType,
                categoryId = stream.categoryId,
                streamIcon = stream.streamIcon,
                epgChannelId = stream.epgChannelId,
                containerExtension = stream.containerExtension,
                resumePositionMs = stream.lastPositionMs,
                preferredSubtitleLang = preferredSub
            )
            val v2Client = tvSyncManager.getV2WebSocketClient()
            if (v2Client != null && v2Client.connectionState.value == TransportConnectionState.CONNECTED) {
                tvSyncManager.sendSequencedCommand(
                    type = SyncCommandType.CMD_PLAY,
                    payloadJson = cmd.toJson().toString()
                )
            } else {
                tvSyncManager.sendPlayOnTv(cmd)
            }
        }
    }

    fun sendControlToSyncedTv(action: String, value: String = "", seekSeconds: Int = 0) {
        val v2Client = tvSyncManager.getV2WebSocketClient()
        if (v2Client != null && v2Client.connectionState.value == TransportConnectionState.CONNECTED) {
            viewModelScope.launch {
                val normalized = action.trim().uppercase(Locale.ROOT)
                val (cmdType, payload) = when (normalized) {
                    "TOGGLE_PLAY_PAUSE" -> {
                        val isPlaying = tvStateSnapshot.value.isPlaying || tvSyncState.value.tvIsPlaying
                        (if (isPlaying) SyncCommandType.CMD_PAUSE else SyncCommandType.CMD_RESUME) to "{}"
                    }
                    "PAUSE" -> SyncCommandType.CMD_PAUSE to "{}"
                    "RESUME", "PLAY" -> SyncCommandType.CMD_RESUME to "{}"
                    "STOP" -> SyncCommandType.CMD_STOP to "{}"
                    "ZAP_NEXT" -> SyncCommandType.CMD_ZAP_NEXT to "{}"
                    "ZAP_PREV" -> SyncCommandType.CMD_ZAP_PREV to "{}"
                    "SEEK_RELATIVE" -> SyncCommandType.CMD_SEEK to JSONObject().put("seekSeconds", seekSeconds).toString()
                    "SET_SUBTITLE_LANG" -> SyncCommandType.CMD_SUBTITLE to JSONObject().put("lang", value).toString()
                    else -> null to "{}"
                }
                if (cmdType != null) {
                    tvSyncManager.sendSequencedCommand(type = cmdType, payloadJson = payload)
                }
            }
        } else {
            tvSyncManager.sendControlToTv(action = action, value = value, seekSeconds = seekSeconds)
        }
    }

    internal fun shouldPauseOnStop(
        isInSystemPip: Boolean,
        isChangingConfigurations: Boolean
    ): Boolean = !isInSystemPip && !isChangingConfigurations

    internal fun isLivePollingActiveForTesting(): Boolean = livePollingJob?.isActive == true

    fun onAppBackgrounded(isInSystemPip: Boolean) {
        isAppInBackground = true
        livePollingJob?.cancel()
        livePollingJob = null
        _liveScoreSyncState.value = _liveScoreSyncState.value.copy(
            isPollingActive = false,
            isSyncingDelta = false
        )
    }

    fun onAppForegrounded(isTvEdition: Boolean) {
        isAppInBackground = false
        if (livePollingJob?.isActive != true) {
            startConditionalLivePolling()
        }
        refreshTvSyncStatusOnResume()
        if (isTvEdition) {
            viewModelScope.launch(Dispatchers.IO) {
                val currentState = tvSyncState.value
                val detectedIp = runCatching { TvSyncManager.detectLocalLanIpv4() }.getOrDefault("")
                val ipChanged = detectedIp.isNotBlank() &&
                    detectedIp != "127.0.0.1" &&
                    currentState.localIpAddress.isNotBlank() &&
                    detectedIp != currentState.localIpAddress
                if (ipChanged && currentState.role == SyncRole.TV_HOST) {
                    tvSyncManager.leaveSyncMode()
                    delay(150L)
                    startTvHostMode()
                } else if (currentState.role != SyncRole.TV_HOST) {
                    startTvHostMode()
                }
            }
        }
    }

    fun refreshTvSyncStatusOnResume() {
        if (tvSyncState.value.role == SyncRole.PHONE_CONTROLLER && tvSyncState.value.isSyncActive) {
            viewModelScope.launch {
                tvSyncManager.refreshTvStatus()
            }
        }
    }

    fun refreshSyncedTvStatusOnResume() {
        refreshTvSyncStatusOnResume()
    }

    fun pullStreamFromTvToPhone(onPlayLocally: (StreamEntity, PlaylistEntity) -> Unit) {
        viewModelScope.launch {
            val result = tvSyncManager.pullTvStreamToPhone()
            val cmd = result.getOrNull() ?: return@launch
            // 300ms Single-Connection Guard: wait for the TV to release its IPTV socket before starting phone playback
            delay(300L)
            val resolved = resolveOrBuildStreamForTvCommand(cmd) ?: return@launch
            onPlayLocally(resolved.first, resolved.second)
        }
    }

    suspend fun resolveOrBuildStreamForTvCommand(cmd: RemotePlayCommand): Pair<StreamEntity, PlaylistEntity>? {
        val playlist = activePlaylist.value ?: repository.getActivePlaylistOnce() ?: return null
        val providerStreamId = cmd.streamId.toLongOrNull() ?: 0L
        if (cmd.streamType.equals("series", ignoreCase = true) && cmd.resumePositionMs > 0L && providerStreamId > 0L) {
            repository.saveEpisodePositionMs(playlist.id, providerStreamId, cmd.resumePositionMs)
        }
        val existing = if (providerStreamId > 0L) {
            database.streamDao().getStreamByProviderId(playlist.id, providerStreamId)
        } else {
            null
        }
        val resolvedStream = existing?.copy(
            lastPositionMs = if (cmd.resumePositionMs > 0L) cmd.resumePositionMs else existing.lastPositionMs
        ) ?: StreamEntity(
            id = 0L,
            playlistId = playlist.id,
            streamId = providerStreamId,
            categoryId = cmd.categoryId,
            name = cmd.streamName.ifBlank { "TV Stream" },
            streamType = cmd.streamType.ifBlank { "live" },
            streamIcon = cmd.streamIcon,
            epgChannelId = cmd.epgChannelId,
            containerExtension = cmd.containerExtension.ifBlank {
                if (cmd.streamType.equals("live", ignoreCase = true)) "ts" else "mp4"
            },
            lastPositionMs = cmd.resumePositionMs
        )
        return resolvedStream to playlist
    }

    fun unlockParentalSession() {
        _isParentalUnlockedThisSession.value = true
    }

    fun lockParentalSession() {
        _isParentalUnlockedThisSession.value = false
    }

    fun clearConnectionTestState() {
        _connectionTestState.value = ConnectionTestState.Idle
    }

    fun testConnection(
        serverUrl: String,
        username: String,
        password: String,
        playlistId: Long? = null
    ) {
        if (serverUrl.isBlank() || username.isBlank() || password.isBlank()) {
            _connectionTestState.value = ConnectionTestState.Error("Please fill in Server URL, Username, and Password.")
            return
        }
        viewModelScope.launch {
            _connectionTestState.value = ConnectionTestState.Testing
            val result = repository.testAccountConnection(serverUrl, username, password)
            if (result.isSuccess) {
                val auth = result.getOrNull()
                val userInfo = auth?.userInfo
                val serverInfo = auth?.serverInfo
                val resolvedStatus = userInfo?.status?.takeIf { it.isNotBlank() } ?: "Active"
                val resolvedExpDate = userInfo?.expDate.orEmpty()
                val resolvedMaxCons = userInfo?.maxConnections?.takeIf { it.isNotBlank() } ?: "1"
                val trimmedUrl = serverUrl.trim().trimEnd('/')
                val trimmedUser = username.trim()
                val candidates = allPlaylists.value.ifEmpty {
                    runCatching { repository.allPlaylists.first() }.getOrDefault(emptyList())
                }
                val targetPlaylistId = playlistId ?: candidates.firstOrNull { candidate ->
                    IptvSourceType.fromWireValue(candidate.sourceType) == IptvSourceType.XTREAM &&
                        candidate.serverUrl.trim().trimEnd('/').equals(trimmedUrl, ignoreCase = true) &&
                        candidate.username.trim() == trimmedUser
                }?.id
                if (targetPlaylistId != null) {
                    runCatching {
                        repository.updateXtreamAccountMeta(
                            id = targetPlaylistId,
                            status = resolvedStatus,
                            expDate = resolvedExpDate,
                            maxConnections = resolvedMaxCons
                        )
                    }
                }
                _connectionTestState.value = ConnectionTestState.Success(
                    status = resolvedStatus,
                    expDate = resolvedExpDate,
                    activeCons = userInfo?.activeCons ?: "0",
                    maxConnections = resolvedMaxCons,
                    serverProtocol = (serverInfo?.serverProtocol ?: if (serverUrl.startsWith("https", true)) "https" else "http").uppercase()
                )
            } else {
                _connectionTestState.value = ConnectionTestState.Error(
                    result.exceptionOrNull()?.message ?: "Unable to connect to Xtream server"
                )
            }
        }
    }

    fun syncActiveAccount() {
        viewModelScope.launch {
            val playlist = repository.getActivePlaylistOnce() ?: return@launch
            CatalogTaskOrchestrator.enqueueAccountSync(getApplication(), playlist.id)
        }
    }

    fun syncSpecificPlaylist(playlistId: Long) {
        viewModelScope.launch {
            val previousActiveId = repository.getActivePlaylistOnce()?.id
            if (previousActiveId != null && previousActiveId != playlistId) {
                CatalogTaskOrchestrator.cancelPlaylistTasks(getApplication(), previousActiveId)
            }
            repository.setActivePlaylist(playlistId)
            val playlist = repository.getPlaylistById(playlistId) ?: return@launch
            CatalogTaskOrchestrator.enqueueAccountSync(getApplication(), playlist.id)
        }
    }

    fun addCustomPlaylist(name: String, url: String, user: String, pass: String) {
        viewModelScope.launch {
            val previousActiveId = repository.getActivePlaylistOnce()?.id
            val newPlaylist = PlaylistEntity(
                name = name.trim().ifBlank { "Xtream Account" },
                serverUrl = url.trim(),
                username = user.trim(),
                password = pass.trim(),
                isActive = true
            )
            val id = repository.addOrUpdatePlaylist(newPlaylist)
            if (previousActiveId != null && previousActiveId != id) {
                CatalogTaskOrchestrator.cancelPlaylistTasks(getApplication(), previousActiveId)
            }
            repository.setActivePlaylist(id)
            _connectionTestState.value = ConnectionTestState.Idle
            if (repository.getPlaylistById(id) != null) {
                CatalogTaskOrchestrator.enqueueAccountSync(getApplication(), id)
            }
        }
    }

    fun updatePlaylist(id: Long, name: String, url: String, user: String, pass: String, syncAfterUpdate: Boolean) {
        viewModelScope.launch {
            repository.updatePlaylistCredentials(id, name, url, user, pass)
            _connectionTestState.value = ConnectionTestState.Idle
            if (syncAfterUpdate) {
                val previousActiveId = repository.getActivePlaylistOnce()?.id
                if (previousActiveId != null && previousActiveId != id) {
                    CatalogTaskOrchestrator.cancelPlaylistTasks(getApplication(), previousActiveId)
                }
                if (repository.getPlaylistById(id) != null) {
                    CatalogTaskOrchestrator.enqueueAccountSync(getApplication(), id)
                }
            }
        }
    }

    fun addM3uPlaylist(
        name: String,
        playlistUrl: String,
        epgUrl: String = "",
        customUserAgent: String = "",
        localFilePath: String = "",
        autoRefreshHours: Int = 24
    ) {
        viewModelScope.launch {
            val previousActiveId = repository.getActivePlaylistOnce()?.id
            val cleanLocalPath = localFilePath.trim()
            val sourceType = if (cleanLocalPath.isNotBlank()) {
                IptvSourceType.M3U_LOCAL.wireValue
            } else {
                IptvSourceType.M3U_URL.wireValue
            }
            val newPlaylist = PlaylistEntity(
                name = name.trim().ifBlank { "M3U Playlist" },
                serverUrl = playlistUrl.trim(),
                username = "",
                password = "",
                isActive = true,
                sourceType = sourceType,
                epgUrl = epgUrl.trim(),
                customUserAgent = customUserAgent.trim(),
                localFilePath = cleanLocalPath,
                autoRefreshHours = autoRefreshHours.coerceAtLeast(1)
            )
            val id = repository.addOrUpdatePlaylist(newPlaylist)
            if (previousActiveId != null && previousActiveId != id) {
                CatalogTaskOrchestrator.cancelPlaylistTasks(getApplication(), previousActiveId)
            }
            repository.setActivePlaylist(id)
            _connectionTestState.value = ConnectionTestState.Idle
            if (repository.getPlaylistById(id) != null) {
                CatalogTaskOrchestrator.enqueueAccountSync(getApplication(), id)
            }
        }
    }

    fun updateM3uPlaylist(
        id: Long,
        name: String,
        playlistUrl: String,
        epgUrl: String,
        customUserAgent: String,
        localFilePath: String,
        autoRefreshHours: Int,
        syncAfterUpdate: Boolean
    ) {
        viewModelScope.launch {
            val existing = repository.getPlaylistById(id) ?: return@launch
            val cleanLocalPath = localFilePath.trim()
            val resolvedType = if (cleanLocalPath.isNotBlank()) {
                IptvSourceType.M3U_LOCAL.wireValue
            } else {
                IptvSourceType.M3U_URL.wireValue
            }
            val updated = existing.copy(
                name = name.trim().ifBlank { existing.name.ifBlank { "M3U Playlist" } },
                serverUrl = playlistUrl.trim(),
                epgUrl = epgUrl.trim(),
                customUserAgent = customUserAgent.trim(),
                localFilePath = cleanLocalPath,
                autoRefreshHours = autoRefreshHours.coerceAtLeast(1),
                sourceType = resolvedType
            )
            database.playlistDao().updatePlaylist(updated)
            _connectionTestState.value = ConnectionTestState.Idle
            if (syncAfterUpdate) {
                val previousActiveId = repository.getActivePlaylistOnce()?.id
                if (previousActiveId != null && previousActiveId != id) {
                    CatalogTaskOrchestrator.cancelPlaylistTasks(getApplication(), previousActiveId)
                }
                CatalogTaskOrchestrator.enqueueAccountSync(getApplication(), id)
            }
        }
    }

    fun testM3uConnection(
        playlistUrl: String,
        customUserAgent: String = "",
        localFilePath: String = ""
    ) {
        viewModelScope.launch {
            _connectionTestState.value = ConnectionTestState.Testing
            val cleanLocalPath = localFilePath.trim()
            val sourceType = if (cleanLocalPath.isNotBlank()) {
                IptvSourceType.M3U_LOCAL
            } else {
                IptvSourceType.M3U_URL
            }
            val probePlaylist = PlaylistEntity(
                name = "M3U Probe",
                serverUrl = playlistUrl.trim(),
                username = "",
                password = "",
                sourceType = sourceType.wireValue,
                customUserAgent = customUserAgent.trim(),
                localFilePath = cleanLocalPath
            )
            val result = repository.validateM3uSource(probePlaylist)
            _connectionTestState.value = if (result.isValid) {
                val epgLabel = if (result.detectedEpgUrl.isNotBlank()) "EPG detected" else "No embedded EPG"
                ConnectionTestState.Success(
                    status = "Valid M3U (${result.sampleEntryCount}+ entries, $epgLabel)",
                    expDate = "",
                    activeCons = result.sampleEntryCount.toString(),
                    maxConnections = "",
                    serverProtocol = if (sourceType == IptvSourceType.M3U_LOCAL) "LOCAL" else "M3U"
                )
            } else {
                ConnectionTestState.Error(
                    result.statusMessage.ifBlank { "Unable to validate M3U playlist" }
                )
            }
        }
    }

    fun switchPlaylist(playlistId: Long) {
        viewModelScope.launch {
            val previousActiveId = repository.getActivePlaylistOnce()?.id
            if (previousActiveId != null && previousActiveId != playlistId) {
                dismissBeinChannelMatcher()
                CatalogTaskOrchestrator.cancelPlaylistTasks(getApplication(), previousActiveId)
            }
            repository.setActivePlaylist(playlistId)
            _connectionTestState.value = ConnectionTestState.Idle
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            val wasActive = repository.getActivePlaylistOnce()?.id == playlistId
            if (wasActive) {
                dismissBeinChannelMatcher()
            }
            CatalogTaskOrchestrator.cancelPlaylistTasks(getApplication(), playlistId)
            repository.deletePlaylist(playlistId)
            if (wasActive) {
                val remaining = allPlaylists.value.filter { it.id != playlistId }
                if (remaining.isNotEmpty()) {
                    repository.setActivePlaylist(remaining.first().id)
                }
            }
        }
    }

    fun checkForAppUpdates(force: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val prefs = app.getSharedPreferences(UPDATE_PREFS_NAME, android.content.Context.MODE_PRIVATE)
            val nowMs = System.currentTimeMillis()
            val lastCheckedMs = prefs.getLong(KEY_UPDATE_LAST_CHECKED_MS, 0L)
            if (!force && lastCheckedMs > 0L && (nowMs - lastCheckedMs) < GitHubUpdateChecker.CHECK_THROTTLE_MS) {
                return@launch
            }
            if (force || _appUpdateState.value is AppUpdateState.Idle || _appUpdateState.value is AppUpdateState.Error) {
                _appUpdateState.value = AppUpdateState.Checking
            }
            val isTv = com.example.util.EditionResolver.resolveEdition(app) == com.example.util.SetPlayEdition.TV
            val result = GitHubUpdateChecker.fetchLatestRelease(
                client = updateHttpClient,
                isTv = isTv
            )
            result.fold(
                onSuccess = { release ->
                    val checkedAtMs = System.currentTimeMillis()
                    prefs.edit().putLong(KEY_UPDATE_LAST_CHECKED_MS, checkedAtMs).apply()
                    val currentVersion = BuildConfig.VERSION_NAME
                    if (GitHubUpdateChecker.isNewerVersion(release.versionName, currentVersion)) {
                        val dismissedVersion = prefs.getString(KEY_UPDATE_DISMISSED_VERSION, "").orEmpty()
                        _appUpdateState.value = AppUpdateState.UpdateAvailable(
                            release = release,
                            isDismissed = !force && dismissedVersion.equals(release.versionName, ignoreCase = true)
                        )
                    } else {
                        _appUpdateState.value = AppUpdateState.UpToDate(
                            currentVersion = currentVersion,
                            checkedAtMs = checkedAtMs
                        )
                    }
                },
                onFailure = { err ->
                    if (force) {
                        _appUpdateState.value = AppUpdateState.Error(
                            err.message?.takeIf { it.isNotBlank() } ?: "Unable to check for updates right now."
                        )
                    } else if (_appUpdateState.value is AppUpdateState.Checking) {
                        _appUpdateState.value = AppUpdateState.Idle
                    }
                }
            )
        }
    }

    fun dismissUpdateBanner(versionName: String) {
        val cleanVersion = versionName.trim()
        if (cleanVersion.isNotEmpty()) {
            val app = getApplication<Application>()
            app.getSharedPreferences(UPDATE_PREFS_NAME, android.content.Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_UPDATE_DISMISSED_VERSION, cleanVersion)
                .apply()
        }
        val current = _appUpdateState.value
        if (current is AppUpdateState.UpdateAvailable) {
            _appUpdateState.value = current.copy(isDismissed = true)
        }
    }

    fun resetUpdateError() {
        if (_appUpdateState.value is AppUpdateState.Error) {
            _appUpdateState.value = AppUpdateState.Idle
        }
    }

    fun exportEncryptedVaultToUri(uri: Uri, passphrase: String) {
        viewModelScope.launch(Dispatchers.IO) {
            if (passphrase.length < VaultBackupCrypto.MIN_PASSPHRASE_LENGTH) {
                _vaultBackupState.value = VaultBackupState.Error(
                    "Passphrase must be at least ${VaultBackupCrypto.MIN_PASSPHRASE_LENGTH} characters."
                )
                return@launch
            }
            _vaultBackupState.value = VaultBackupState.Busy("Encrypting vault backup...")
            try {
                val app = getApplication<Application>()
                val (plaintextJson, summary) = VaultBackupManager.buildPlaintextBackupJson(
                    context = app,
                    db = database,
                    countryZoneCode = _selectedCountryZone.value.countryCode
                )
                val encryptedEnvelope = VaultBackupCrypto.encryptVaultJson(
                    plaintextJson = plaintextJson,
                    passphrase = passphrase,
                    appVersion = BuildConfig.VERSION_NAME
                )
                val outputStream = app.contentResolver.openOutputStream(uri, "wt")
                    ?: app.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Unable to open destination file for writing.")
                outputStream.use { stream ->
                    stream.write(encryptedEnvelope.toByteArray(Charsets.UTF_8))
                    stream.flush()
                }
                val skippedNote = if (summary.skippedLocalM3uCount > 0) {
                    " (${summary.skippedLocalM3uCount} local M3U file${if (summary.skippedLocalM3uCount == 1) "" else "s"} skipped — device-only)"
                } else {
                    ""
                }
                _vaultBackupState.value = VaultBackupState.Success(
                    message = "Encrypted backup saved$skippedNote.",
                    summary = summary
                )
            } catch (err: Exception) {
                _vaultBackupState.value = VaultBackupState.Error(
                    err.message?.takeIf { it.isNotBlank() }
                        ?: "Failed to export encrypted backup."
                )
            }
        }
    }

    fun importEncryptedVaultFromUri(
        uri: Uri,
        passphrase: String,
        mode: VaultRestoreMode = VaultRestoreMode.MERGE
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            if (passphrase.isEmpty()) {
                _vaultBackupState.value = VaultBackupState.Error("Please enter your backup passphrase.")
                return@launch
            }
            _vaultBackupState.value = VaultBackupState.Busy("Decrypting & restoring vault...")
            try {
                val app = getApplication<Application>()
                val envelopeBytes = app.contentResolver.openInputStream(uri)?.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > VaultBackupManager.MAX_BACKUP_FILE_BYTES) {
                            throw IllegalArgumentException("Backup file exceeds the 10 MB limit.")
                        }
                        out.write(buffer, 0, read)
                    }
                    out.toByteArray()
                } ?: throw IllegalStateException("Unable to read selected backup file.")

                val envelopeJson = String(envelopeBytes, Charsets.UTF_8)
                val decrypted = VaultBackupCrypto.decryptVaultJson(envelopeJson, passphrase)
                    .getOrElse { err ->
                        _vaultBackupState.value = VaultBackupState.Error(
                            err.message?.takeIf { it.isNotBlank() }
                                ?: "Incorrect passphrase or corrupted backup file."
                        )
                        return@launch
                    }

                val summary = VaultBackupManager.restoreFromPlaintextBackupJson(
                    context = app,
                    db = database,
                    repository = repository,
                    plaintextJson = decrypted,
                    mode = mode,
                    onCountryZoneRestored = { zoneCode ->
                        if (zoneCode.isNotBlank() &&
                            !zoneCode.equals(_selectedCountryZone.value.countryCode, ignoreCase = true)
                        ) {
                            selectCountryZone(zoneCode, recordDelta = false)
                        }
                    }
                )
                val modeLabel = if (mode == VaultRestoreMode.REPLACE) "replaced" else "merged"
                _vaultBackupState.value = VaultBackupState.Success(
                    message = "Vault restored ($modeLabel).",
                    summary = summary
                )
            } catch (err: Exception) {
                _vaultBackupState.value = VaultBackupState.Error(
                    err.message?.takeIf { it.isNotBlank() }
                        ?: "Failed to restore backup file."
                )
            }
        }
    }

    fun resetVaultBackupState() {
        _vaultBackupState.value = VaultBackupState.Idle
    }

    override fun onCleared() {
        super.onCleared()
        runCatching { subtitlePrefs.unregisterOnSharedPreferenceChangeListener(subtitlePrefChangeListener) }
        runCatching { playerPrefs.unregisterOnSharedPreferenceChangeListener(subtitlePrefChangeListener) }
        repository.onLocalSyncDeltaEvent = null
        tvSyncManager.shutdown()
    }
}
