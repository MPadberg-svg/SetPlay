package com.example.ui.player

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import androidx.annotation.OptIn
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.CategoryEntity
import com.example.data.model.EpgProgramEntity
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.remote.ResolvedMediaQuery
import com.example.data.remote.SubtitleCue
import com.example.data.remote.WyzieLanguageGroup
import com.example.data.remote.WyzieSubtitleOption
import com.example.data.remote.WyzieSubtitleService
import com.example.data.repository.IptvRepository
import com.example.data.sync.PlaybackResourceGovernor
import com.example.data.sync.TitleIdentityEngine
import androidx.media3.common.TrackGroup
import com.example.player.core.AudioTrackCandidate
import com.example.player.core.EpisodeAdvanceController
import com.example.player.core.EpisodeResolver
import com.example.player.core.ErrorClassifier
import com.example.player.core.LiveSessionController
import com.example.player.core.PlaybackEngine
import com.example.player.core.PlaybackLoadGenerationGuard
import com.example.player.core.PlaybackRecoveryAction
import com.example.player.core.PlaybackService
import com.example.player.core.PlayerTrackManager
import com.example.player.core.StreamUrlBuilder
import com.example.player.core.SubtitleAppearancePreset
import com.example.ui.player.phone.GestureZones
import com.example.ui.player.phone.HoldSpeedGestureController
import com.example.util.BouquetArchetype
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
import com.example.util.StreamMetadataParser
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

enum class AspectRatioMode {
    FIT,
    FILL,
    RATIO_16_9,
    ZOOM
}

enum class BufferProfile(val label: String, val description: String) {
    FAST_ZAP("Fast Zap (1.5s)", "Sub-second channel switching"),
    BALANCED("Balanced (5s)", "Optimal stability & speed"),
    STABLE_4K("Ultra Stable 4K (15s)", "Prevents freeze on heavy 4K streams")
}

data class TrackItem(
    val id: String,
    val name: String,
    val language: String,
    val isSelected: Boolean,
    val groupIndex: Int,
    val trackIndex: Int,
    val mediaTrackGroup: TrackGroup? = null,
    val isSupported: Boolean = true
)

data class PlaybackProgressState(
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L
)

enum class TvBrowserSortMode {
    PROVIDER_ORDER,
    ALPHABETICAL
}

data class TvBrowserState(
    val categories: List<CategoryEntity> = emptyList(),
    val selectedCategoryId: String? = null,
    val channels: List<StreamEntity> = emptyList(),
    val isLoadingChannels: Boolean = false,
    val sortMode: TvBrowserSortMode = TvBrowserSortMode.PROVIDER_ORDER,
    val searchQuery: String = "",
    val focusedChannel: StreamEntity? = null,
    val focusedChannelNowProgram: EpgProgramEntity? = null,
    val focusedChannelNextProgram: EpgProgramEntity? = null
)

data class ResolvedChannelSource(
    val stream: StreamEntity,
    val bouquetId: String,
    val bouquetName: String,
    val archetype: BouquetArchetype,
    val qualityBadge: String?,
    val codecBadge: String?,
    val isCurrent: Boolean,
    val isSameBouquet: Boolean,
    val regionKey: StreamMetadataParser.ChannelRegionKey = StreamMetadataParser.ChannelRegionKey.UNKNOWN,
    val regionLabel: String = regionKey.shortLabel
)

internal data class PartitionedChannelSources(
    val primarySources: List<ResolvedChannelSource>,
    val otherRegionSources: List<ResolvedChannelSource>
)

private val CODEC_HEVC_REGEX = Regex("""\b(hevc|h\.?265|x265)\b""", RegexOption.IGNORE_CASE)
private val CODEC_FPS_REGEX = Regex("""\b(50|60)\s*fps\b""", RegexOption.IGNORE_CASE)

private fun channelQualityRank(streamName: String): Int {
    val badge = (StreamMetadataParser.extractQualityBadge(streamName)
        ?: StreamMetadataParser.extractCompactQualityBadge(streamName))
        .orEmpty()
        .uppercase(Locale.ROOT)
    return when {
        badge.contains("4K") || badge.contains("UHD") || badge.contains("2160") -> 4
        badge.contains("FHD") || badge.contains("1080") -> 3
        badge.contains("HD") || badge.contains("720") -> 2
        badge.contains("SD") -> 1
        else -> 0
    }
}

internal fun extractChannelCodecBadge(rawName: String): String? {
    if (rawName.isBlank()) return null
    val parts = mutableListOf<String>()
    if (CODEC_HEVC_REGEX.containsMatchIn(rawName)) {
        parts.add("HEVC")
    }
    val fpsMatch = CODEC_FPS_REGEX.find(rawName)
    if (fpsMatch != null) {
        parts.add("${fpsMatch.groupValues[1]}fps")
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" • ")
}

internal fun resolveAlternateQualityFeedsPure(
    current: StreamEntity,
    candidates: List<StreamEntity>
): List<StreamEntity> {
    val targetIdentity = StreamMetadataParser.normalizeChannelIdentityForFeedGrouping(current.name)
    val currentEpgId = current.epgChannelId.trim()
    if (targetIdentity.isBlank() && currentEpgId.isBlank()) return listOf(current)

    val matched = (listOf(current) + candidates)
        .distinctBy { it.streamId }
        .filter { candidate ->
            if (candidate.streamId == current.streamId) {
                true
            } else if (StreamMetadataParser.isProviderSeparatorRow(candidate.name)) {
                false
            } else {
                val epgMatch = currentEpgId.isNotBlank() &&
                    candidate.epgChannelId.trim().equals(currentEpgId, ignoreCase = true)
                val identityMatch = targetIdentity.isNotBlank() &&
                    StreamMetadataParser.normalizeChannelIdentityForFeedGrouping(candidate.name) == targetIdentity
                epgMatch || identityMatch
            }
        }

    return matched.sortedWith(
        compareByDescending<StreamEntity> { channelQualityRank(it.name) }
            .thenByDescending { it.isFavorite }
            .thenBy { it.name }
    )
}

internal fun buildResolvedChannelSources(
    current: StreamEntity,
    feeds: List<StreamEntity>,
    categoryMap: Map<String, String>
): List<ResolvedChannelSource> {
    return feeds.map { stream ->
        val rawBouquetName = categoryMap[stream.categoryId].orEmpty()
        val identity = StreamMetadataParser.classifyBouquetIdentity(rawBouquetName)
        val bouquetName = if (rawBouquetName.isNotBlank()) {
            StreamMetadataParser.cleanBouquetTitle(rawBouquetName).ifBlank { rawBouquetName.trim() }
        } else {
            ""
        }
        val qualityBadge = StreamMetadataParser.extractQualityBadge(stream.name)
            ?: StreamMetadataParser.extractCompactQualityBadge(stream.name)
        val streamRegion = StreamMetadataParser.resolveChannelRegionKey(
            rawChannelName = stream.name,
            rawBouquetName = rawBouquetName,
            epgChannelId = stream.epgChannelId
        )
        ResolvedChannelSource(
            stream = stream,
            bouquetId = stream.categoryId,
            bouquetName = bouquetName,
            archetype = identity.archetype,
            qualityBadge = qualityBadge,
            codecBadge = extractChannelCodecBadge(stream.name),
            isCurrent = stream.streamId == current.streamId,
            isSameBouquet = stream.categoryId.isNotBlank() && stream.categoryId == current.categoryId,
            regionKey = streamRegion,
            regionLabel = streamRegion.shortLabel
        )
    }
}

/**
 * Partitions matched multi-source streams into primary (same-region) vs secondary (other-region)
 * lists without deleting or merging any IPTV stream (PH-21 Phase 1).
 */
internal fun partitionResolvedChannelSourcesByRegion(
    current: StreamEntity,
    matchedStreams: List<StreamEntity>,
    categoryMap: Map<String, String>
): PartitionedChannelSources {
    val currentRawBouquet = categoryMap[current.categoryId].orEmpty()
    val currentRegion = StreamMetadataParser.resolveChannelRegionKey(
        rawChannelName = current.name,
        rawBouquetName = currentRawBouquet,
        epgChannelId = current.epgChannelId
    )
    val currentEpg = current.epgChannelId.trim()

    val primary = mutableListOf<ResolvedChannelSource>()
    val otherRegion = mutableListOf<ResolvedChannelSource>()

    matchedStreams
        .distinctBy { it.streamId }
        .forEach { stream ->
            val rawBouquet = categoryMap[stream.categoryId].orEmpty()
            val streamRegion = StreamMetadataParser.resolveChannelRegionKey(
                rawChannelName = stream.name,
                rawBouquetName = rawBouquet,
                epgChannelId = stream.epgChannelId
            )
            val identity = StreamMetadataParser.classifyBouquetIdentity(rawBouquet)
            val bouquetName = if (rawBouquet.isNotBlank()) {
                StreamMetadataParser.cleanBouquetTitle(rawBouquet).ifBlank { rawBouquet.trim() }
            } else {
                ""
            }
            val qualityBadge = StreamMetadataParser.extractQualityBadge(stream.name)
                ?: StreamMetadataParser.extractCompactQualityBadge(stream.name)
            val isCurrentStream = if (current.id > 0L && stream.id > 0L) {
                stream.id == current.id
            } else {
                stream.streamId == current.streamId
            }
            val isSameBouquet = stream.categoryId.isNotBlank() && stream.categoryId == current.categoryId

            val resolved = ResolvedChannelSource(
                stream = stream,
                bouquetId = stream.categoryId,
                bouquetName = bouquetName,
                archetype = identity.archetype,
                qualityBadge = qualityBadge,
                codecBadge = extractChannelCodecBadge(stream.name),
                isCurrent = isCurrentStream,
                isSameBouquet = isSameBouquet,
                regionKey = streamRegion,
                regionLabel = streamRegion.shortLabel
            )

            val belongsToPrimary = when {
                isCurrentStream -> true
                currentRegion != StreamMetadataParser.ChannelRegionKey.UNKNOWN -> {
                    streamRegion == currentRegion ||
                        (
                            streamRegion == StreamMetadataParser.ChannelRegionKey.UNKNOWN &&
                                (
                                    stream.categoryId == current.categoryId ||
                                        (currentEpg.isNotBlank() && stream.epgChannelId.trim().equals(currentEpg, ignoreCase = true))
                                    )
                            )
                }
                else -> {
                    stream.categoryId == current.categoryId ||
                        streamRegion == StreamMetadataParser.ChannelRegionKey.UNKNOWN
                }
            }

            if (belongsToPrimary) {
                primary.add(resolved)
            } else {
                otherRegion.add(resolved)
            }
        }

    val rankedPrimary = primary.sortedWith(
        compareByDescending<ResolvedChannelSource> { channelQualityRank(it.stream.name) }
            .thenByDescending { it.isSameBouquet }
            .thenByDescending { it.stream.isFavorite }
            .thenBy { it.stream.name }
    )
    val rankedOther = otherRegion.sortedWith(
        compareBy<ResolvedChannelSource> { it.regionLabel }
            .thenByDescending { channelQualityRank(it.stream.name) }
            .thenBy { it.stream.name }
    )

    return PartitionedChannelSources(
        primarySources = rankedPrimary,
        otherRegionSources = rankedOther
    )
}

data class PlayerUiState(
    val currentStream: StreamEntity? = null,
    val previousStream: StreamEntity? = null,
    val siblingChannels: List<StreamEntity> = emptyList(),
    val alternateQualityFeeds: List<StreamEntity> = emptyList(),
    val resolvedChannelSources: List<ResolvedChannelSource> = emptyList(),
    val otherRegionChannelSources: List<ResolvedChannelSource> = emptyList(),
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val temporaryBoostSpeed: Float? = null,
    val aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT,
    val bufferProfile: BufferProfile = BufferProfile.BALANCED,
    val resolutionLabel: String = "",
    val videoCodecLabel: String = "",
    val audioCodecLabel: String = "",
    val fpsLabel: String = "",
    val is4K: Boolean = false,
    val isLive: Boolean = true,
    val isTouchLocked: Boolean = false,
    val isChannelZapperOpen: Boolean = false,
    val sleepTimerRemainingMinutes: Int? = null,
    val audioTracks: List<TrackItem> = emptyList(),
    val subtitleTracks: List<TrackItem> = emptyList(),
    val currentProgram: EpgProgramEntity? = null,
    val upcomingPrograms: List<EpgProgramEntity> = emptyList(),
    val catchupPrograms: List<EpgProgramEntity> = emptyList(),
    val error: String? = null,
    // Volume & brightness states
    val volumePercent: Int = 75,         // 0..100
    val brightnessPercent: Int = 65,     // 1..100
    val videoZoomScale: Float = 1.0f,    // 1.0f..3.0f pinch-to-zoom
    val videoPanOffsetX: Float = 0f,
    val videoPanOffsetY: Float = 0f,
    val isAutoRotateEnabled: Boolean = true,
    val isLandscapeLocked: Boolean = false,
    // Gesture HUD overlay states
    val gestureBrightness: Float? = null, // 0..1
    val gestureVolume: Int? = null,       // 0..100
    val gestureSeekSeconds: Long? = null, // relative scrub seconds
    val isControlsVisible: Boolean = true,
    // Wyzie Online Subtitles (Movies & Series)
    val wyzieLanguageGroups: List<WyzieLanguageGroup> = emptyList(),
    val selectedWyzieLanguageCode: String? = null,
    val activeWyzieOption: WyzieSubtitleOption? = null,
    val activeWyzieCues: List<SubtitleCue> = emptyList(),
    val currentSubtitleText: String? = null,
    val isSearchingOnlineSubtitles: Boolean = false,
    val isDownloadingSubtitle: Boolean = false,
    val onlineSubtitleStatusMessage: String? = null,
    val resolvedMediaQuery: ResolvedMediaQuery? = null,
    val subtitleSyncOffsetMs: Long = 0L,
    val subtitleScaleFactor: Float = 1.0f,
    val subtitleAppearancePreset: SubtitleAppearancePreset = SubtitleAppearancePreset.CLASSIC,
    val audioSyncOffsetMs: Int = 0,
    val tvAutoFrameRateEnabled: Boolean = false,
    val showSubtitleLanguagePrompt: Boolean = false,
    val subtitlePromptRemainingSeconds: Int = 12,
    val preferredAudioLanguageCode: String? = null,
    val lastSelectedSubtitleLanguageCode: String? = null,
    val subtitlesEnabled: Boolean = false,
    val unsupportedAudioNotice: String? = null,
    val pendingPreferredSubtitleLanguageCode: String? = null,
    val subtitleActivationBannerMessage: String? = null,
    // 3-Stage ExoPlayer Auto-Reconnect & Quality-Tier Step-Down
    val reconnectStage: Int = 0,
    val qualityFallbackNotice: String? = null,
    // Series "Up Next" 10-Second Countdown & Auto-Play (ADR-013)
    val nextSeriesEpisodeStream: StreamEntity? = null,
    val showNextEpisodePrompt: Boolean = false,
    val nextEpisodeCountdownSec: Int = EpisodeAdvanceController.DEFAULT_COUNTDOWN_SEC,
    val isSeriesComplete: Boolean = false,
    // Movie completion & Live TV debounced zap preview (ADR-014, ADR-017)
    val isMovieComplete: Boolean = false,
    val zapPreviewLabel: String? = null
) {
    val isHoldSpeedBoostActive: Boolean
        get() = temporaryBoostSpeed != null
}

/**
 * Pure orientation policy resolver for the Phone media player:
 * - Auto-Rotate enabled (`true`): uses [ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR] so the player
 *   follows device rotation even when system portrait lock is active.
 * - Auto-Rotate disabled (`false`): uses [ActivityInfo.SCREEN_ORIENTATION_LOCKED] to freeze the
 *   current orientation until the user re-enables Auto-Rotate or exits the player.
 */
fun resolvePlayerRequestedOrientation(isAutoRotateEnabled: Boolean): Int =
    if (isAutoRotateEnabled) {
        ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
    } else {
        ActivityInfo.SCREEN_ORIENTATION_LOCKED
    }

@OptIn(UnstableApi::class)
class PlayerViewModel(application: Application) : AndroidViewModel(application) {
    private val database = StreamVaultDatabase.getInstance(application)
    val repository = IptvRepository.getInstance(application)
    private val wyzieSubtitleService = WyzieSubtitleService(IptvRepository.playbackOkHttpClient)
    private val subtitlePrefs = application.getSharedPreferences(SUBTITLE_PREFS_NAME, Context.MODE_PRIVATE)
    private val playerPrefs = application.getSharedPreferences(PLAYER_PREFS_NAME, Context.MODE_PRIVATE)

    private val audioManager = application.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var activePlaylistCache: PlaylistEntity? = null
    private var volumeFloatAccumulator: Float = 75f
    private var brightnessFloatAccumulator: Float = 65f
    private var subtitleSearchJob: Job? = null
    private var subtitleDownloadJob: Job? = null
    private var subtitleBannerFadeJob: Job? = null
    private var subtitlePromptCountdownJob: Job? = null
    private var liveAutoReconnectJob: Job? = null
    private var qualityFallbackNoticeFadeJob: Job? = null
    private var nextEpisodeCountdownJob: Job? = null
    private var metadataLoadJob: Job? = null
    private var nextEpisodeResolveJob: Job? = null
    private var hasAutoRetriedCurrentLiveStream: Boolean = false
    private var hasMarkedCurrentMovieCompleted: Boolean = false
    private val triedFallbackStreamIds = mutableSetOf<Long>()
    private var seriesEpisodeQueue: List<StreamEntity> = emptyList()
    private val loadGenerationGuard = PlaybackLoadGenerationGuard()
    internal val episodeAdvanceController = EpisodeAdvanceController()
    internal val liveSessionController = LiveSessionController()
    private var isOverlayDrawerOpen: Boolean = false
    private var cachedLiveCategoryPlaylistId: Long = -1L
    private var cachedLiveCategoryMap: Map<String, String> = emptyMap()

    private suspend fun getOrLoadLiveCategoryMap(playlistId: Long): Map<String, String> {
        if (cachedLiveCategoryPlaylistId == playlistId && cachedLiveCategoryMap.isNotEmpty()) {
            return cachedLiveCategoryMap
        }
        val loaded = runCatching {
            database.categoryDao().getCategoriesOnce(playlistId, "LIVE")
                .associate { it.categoryId to it.categoryName }
        }.getOrDefault(emptyMap())
        if (loaded.isNotEmpty()) {
            cachedLiveCategoryPlaylistId = playlistId
            cachedLiveCategoryMap = loaded
        }
        return loaded
    }

    fun setOverlayDrawerOpen(isOpen: Boolean) {
        isOverlayDrawerOpen = isOpen
    }

    internal fun currentActiveLoadId(): Long = loadGenerationGuard.currentLoadId()

    fun isBackgroundLiveAudioEnabled(): Boolean {
        return playerPrefs.getBoolean(KEY_BACKGROUND_LIVE_AUDIO_ENABLED, false)
    }

    fun setBackgroundLiveAudioEnabled(enabled: Boolean) {
        playerPrefs.edit().putBoolean(KEY_BACKGROUND_LIVE_AUDIO_ENABLED, enabled).apply()
    }

    fun isBackgroundLiveAudioPermitted(): Boolean {
        val state = _uiState.value
        return isBackgroundLiveAudioEnabled() &&
            state.currentStream != null &&
            state.isLive &&
            state.isPlaying
    }

    val player: ExoPlayer by lazy {
        PlaybackEngine.getOrCreatePlayer(getApplication()).apply {
            removeListener(playerListener)
            addListener(playerListener)
        }
    }

    fun pausePlayback() {
        val state = _uiState.value
        if (state.currentStream != null && state.isPlaying) {
            player.pause()
        }
        stopProgressTracking()
        flushCurrentPlaybackProgressToStorage(state)
    }

    private fun resolveSeriesTitleKey(stream: StreamEntity): String {
        if (stream.canonicalGroupKey.isNotBlank()) return stream.canonicalGroupKey
        val showBaseName = stream.name
            .substringBefore(" • S")
            .substringBefore(" - S")
            .trim()
            .ifBlank { stream.name }
        return TitleIdentityEngine.computeCanonicalTitleKey(
            streamType = "series",
            rawName = showBaseName,
            tmdbId = stream.tmdbId,
            releaseYear = stream.releaseYear,
            streamId = stream.id
        )
    }

    private fun flushCurrentPlaybackProgressToStorage(state: PlayerUiState = _uiState.value) {
        val stream = state.currentStream ?: return
        if (state.isLive || hasMarkedCurrentMovieCompleted) return
        val pos = _playbackProgress.value.currentPositionMs
            .takeIf { it > 0L }
            ?: state.currentPositionMs
        val dur = _playbackProgress.value.durationMs
            .takeIf { it > 0L }
            ?: state.durationMs
        if (pos <= 0L) return
        val isSeries = stream.streamType.equals("series", ignoreCase = true)
        if (isSeries) {
            repository.saveEpisodePositionMs(stream.playlistId, stream.streamId, pos, dur)
        }
        viewModelScope.launch {
            if (isSeries) {
                val parsed = EpisodeResolver.parseEpisode(stream)
                if (parsed.seasonNumber > 0 && parsed.episodeNumber > 0) {
                    repository.saveEpisodeResume(
                        playlistId = stream.playlistId,
                        showTitleKey = resolveSeriesTitleKey(stream),
                        seasonNumber = parsed.seasonNumber,
                        episodeNumber = parsed.episodeNumber,
                        episodeId = stream.streamId,
                        positionMs = pos,
                        durationMs = dur
                    )
                }
            }
            repository.savePlaybackProgressTick(
                playlistId = stream.playlistId,
                streamId = stream.streamId,
                streamType = stream.streamType,
                positionMs = pos,
                durationMs = dur
            )
            if (stream.id > 0L) {
                repository.updatePlaybackPosition(stream.id, pos, dur.coerceAtLeast(0L))
            }
        }
    }

    private fun markCurrentMovieCompleted(stream: StreamEntity, durationMs: Long) {
        if (hasMarkedCurrentMovieCompleted) return
        hasMarkedCurrentMovieCompleted = true
        _uiState.value = _uiState.value.copy(isMovieComplete = true)
        val safeDur = durationMs.coerceAtLeast(0L)
        viewModelScope.launch {
            repository.savePlaybackProgressTick(
                playlistId = stream.playlistId,
                streamId = stream.streamId,
                streamType = stream.streamType,
                positionMs = 0L,
                durationMs = safeDur
            )
            if (stream.id > 0L) {
                repository.updatePlaybackPosition(stream.id, 0L)
                repository.updateWatchHistory(stream.id)
            }
        }
    }

    fun replayCurrentMovie() {
        val stream = _uiState.value.currentStream ?: return
        if (_uiState.value.isLive) return
        hasMarkedCurrentMovieCompleted = false
        _playbackProgress.value = _playbackProgress.value.copy(currentPositionMs = 0L)
        _uiState.value = _uiState.value.copy(
            isMovieComplete = false,
            currentPositionMs = 0L,
            error = null
        )
        runCatching {
            player.seekTo(0L)
            player.prepare()
            player.play()
        }
        startProgressTracking()
    }

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _playbackProgress = MutableStateFlow(PlaybackProgressState())
    val playbackProgress: StateFlow<PlaybackProgressState> = _playbackProgress.asStateFlow()

    private val _zapperChannelList = MutableStateFlow<List<StreamEntity>>(emptyList())
    val zapperChannelList: StateFlow<List<StreamEntity>> = _zapperChannelList.asStateFlow()

    private val _tvBrowserState = MutableStateFlow(TvBrowserState())
    val tvBrowserState: StateFlow<TvBrowserState> = _tvBrowserState.asStateFlow()

    private val _seriesEpisodes = MutableStateFlow<List<StreamEntity>>(emptyList())
    val seriesEpisodes: StateFlow<List<StreamEntity>> = _seriesEpisodes.asStateFlow()

    private val _numericChannelBuffer = MutableStateFlow("")
    val numericChannelBuffer: StateFlow<String> = _numericChannelBuffer.asStateFlow()

    private var progressTrackingJob: Job? = null
    private var controlsFadeJob: Job? = null
    private var gestureFadeJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var tvBrowserCategoryLoadJob: Job? = null
    private var tvBrowserEpgJob: Job? = null
    private var numericChannelJumpJob: Job? = null

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            PlaybackResourceGovernor.setPlaybackActive(isPlaying)
            _uiState.value = _uiState.value.copy(isPlaying = isPlaying)
            if (isPlaying) {
                startProgressTracking()
            } else {
                endTemporarySpeedBoost()
                stopProgressTracking()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    _uiState.value = _uiState.value.copy(isBuffering = true, error = null)
                }
                Player.STATE_READY -> {
                    hasAutoRetriedCurrentLiveStream = false
                    triedFallbackStreamIds.clear()
                    val duration = if (player.duration > 0 && player.duration != C.TIME_UNSET) player.duration else 0L
                    _playbackProgress.value = _playbackProgress.value.copy(durationMs = duration)
                    _uiState.value = _uiState.value.copy(
                        isBuffering = false,
                        durationMs = duration,
                        reconnectStage = 0,
                        error = null
                    )
                    extractTracks(player.currentTracks)
                    if (player.isPlaying) {
                        startProgressTracking()
                    }
                }
                Player.STATE_ENDED -> {
                    endTemporarySpeedBoost()
                    stopProgressTracking()
                    _uiState.value = _uiState.value.copy(isPlaying = false, isBuffering = false)
                    val endedState = _uiState.value
                    val endedStream = endedState.currentStream
                    val pos = _playbackProgress.value.currentPositionMs.takeIf { it > 0L }
                        ?: endedState.currentPositionMs
                    val dur = _playbackProgress.value.durationMs.takeIf { it > 0L }
                        ?: endedState.durationMs
                    if (endedStream != null && endedStream.streamType.equals("series", ignoreCase = true)) {
                        evaluateSeriesUpNextTrigger(positionMs = pos, durationMs = dur, playbackEnded = true)
                    } else if (endedStream != null && !endedState.isLive) {
                        markCurrentMovieCompleted(endedStream, dur)
                    }
                }
                Player.STATE_IDLE -> {
                    stopProgressTracking()
                    _uiState.value = _uiState.value.copy(isBuffering = false)
                }
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            val width = videoSize.width
            val height = videoSize.height
            val is4k = width >= 3840 || height >= 2160
            val label = when {
                width == 0 || height == 0 -> ""
                is4k -> "4K UHD"
                width >= 1920 || height >= 1080 -> "1080p FHD"
                width >= 1280 || height >= 720 -> "720p HD"
                else -> "${height}p SD"
            }
            _uiState.value = _uiState.value.copy(
                resolutionLabel = label,
                is4K = is4k
            )
        }

        override fun onTracksChanged(tracks: Tracks) {
            extractTracks(tracks)
        }

        override fun onPlayerError(error: PlaybackException) {
            handlePlayerErrorRecovery(
                errorReason = error.localizedMessage ?: "Tap Retry to reconnect",
                skipDelaysForTesting = false,
                playbackException = error
            )
        }
    }

    internal fun buildMediaItemForStream(
        stream: StreamEntity,
        playlist: PlaylistEntity,
        catchupStartEpoch: Long? = null,
        catchupDurationMin: Int? = null
    ): Pair<MediaItem, Boolean> {
        val built = StreamUrlBuilder.buildMediaItem(
            stream = stream,
            playlist = playlist,
            bufferProfile = _uiState.value.bufferProfile,
            catchupStartEpoch = catchupStartEpoch,
            catchupDurationMin = catchupDurationMin
        )
        return built.mediaItem to built.isLive
    }

    private fun trySwitchToAlternateQualityFeed(
        state: PlayerUiState,
        current: StreamEntity?,
        playlist: PlaylistEntity?
    ): Boolean {
        val feeds = state.alternateQualityFeeds
        if (current == null || feeds.size <= 1) return false
        triedFallbackStreamIds.add(current.streamId)
        val currentIdx = feeds.indexOfFirst { it.streamId == current.streamId }
        val afterCurrent = if (currentIdx >= 0 && currentIdx + 1 < feeds.size) {
            feeds.subList(currentIdx + 1, feeds.size).firstOrNull { it.streamId !in triedFallbackStreamIds }
        } else {
            null
        }
        val fallbackFeed = afterCurrent ?: feeds.firstOrNull {
            it.streamId != current.streamId && it.streamId !in triedFallbackStreamIds
        } ?: return false

        triedFallbackStreamIds.add(fallbackFeed.streamId)
        val badge = StreamMetadataParser.extractCompactQualityBadge(fallbackFeed.name)
            ?: "Backup Feed"
        val notice = "⚡ Quality adjusted to $badge for stream stability"
        val applyQualityFallback: (PlaylistEntity) -> Unit = { resolvedPlaylist ->
            val (fallbackMediaItem, isLiveFallback) = buildMediaItemForStream(fallbackFeed, resolvedPlaylist)
            _uiState.value = _uiState.value.copy(
                currentStream = fallbackFeed,
                previousStream = current,
                resolvedChannelSources = state.resolvedChannelSources.map { src ->
                    src.copy(
                        isCurrent = src.stream.streamId == fallbackFeed.streamId,
                        isSameBouquet = src.stream.categoryId.isNotBlank() &&
                            src.stream.categoryId == fallbackFeed.categoryId
                    )
                },
                otherRegionChannelSources = state.otherRegionChannelSources.map { src ->
                    src.copy(
                        isCurrent = src.stream.streamId == fallbackFeed.streamId,
                        isSameBouquet = src.stream.categoryId.isNotBlank() &&
                            src.stream.categoryId == fallbackFeed.categoryId
                    )
                },
                reconnectStage = 3,
                isBuffering = true,
                error = null,
                qualityFallbackNotice = notice
            )
            runCatching {
                player.setMediaItem(fallbackMediaItem)
                player.prepare()
                val resumePos = _playbackProgress.value.currentPositionMs.takeIf { it > 0L }
                    ?: state.currentPositionMs
                if (!isLiveFallback && resumePos > 5_000L) {
                    player.seekTo(resumePos)
                }
                player.play()
            }
            qualityFallbackNoticeFadeJob?.cancel()
            qualityFallbackNoticeFadeJob = viewModelScope.launch {
                delay(5000L)
                if (_uiState.value.qualityFallbackNotice == notice) {
                    _uiState.value = _uiState.value.copy(qualityFallbackNotice = null)
                }
            }
        }

        if (playlist != null) {
            applyQualityFallback(playlist)
        } else {
            val expectedLoadId = loadGenerationGuard.currentLoadId()
            viewModelScope.launch {
                val resolvedPlaylist = runCatching {
                    database.playlistDao().getPlaylistById(fallbackFeed.playlistId)
                        ?: database.playlistDao().getActivePlaylistOnce()
                }.getOrNull()
                if (!loadGenerationGuard.isCurrent(expectedLoadId)) return@launch
                if (resolvedPlaylist != null) {
                    activePlaylistCache = resolvedPlaylist
                    applyQualityFallback(resolvedPlaylist)
                } else {
                    _uiState.value = _uiState.value.copy(
                        isBuffering = false,
                        error = "Stream quality switch failed: active playlist unavailable."
                    )
                }
            }
        }
        return true
    }

    private fun scheduleMediaSessionRebuild(
        state: PlayerUiState,
        current: StreamEntity?,
        playlist: PlaylistEntity?,
        nextStage: Int,
        delayMs: Long,
        skipDelaysForTesting: Boolean
    ) {
        _uiState.value = state.copy(
            reconnectStage = nextStage,
            isBuffering = true,
            error = null
        )
        liveAutoReconnectJob?.cancel()
        val rebuildBlock: () -> Unit = {
            runCatching {
                if (current != null && playlist != null) {
                    val (freshMediaItem, isLiveStream) = buildMediaItemForStream(current, playlist)
                    player.setMediaItem(freshMediaItem)
                    player.prepare()
                    val resumePos = _playbackProgress.value.currentPositionMs.takeIf { it > 0L }
                        ?: state.currentPositionMs
                    if (!isLiveStream && resumePos > 5_000L) {
                        player.seekTo(resumePos)
                    }
                    player.play()
                } else {
                    player.prepare()
                    player.play()
                }
            }
        }
        if (skipDelaysForTesting) {
            rebuildBlock()
        } else {
            liveAutoReconnectJob = viewModelScope.launch {
                delay(delayMs)
                rebuildBlock()
            }
        }
    }

    /**
     * Structured ErrorClassifier & 3-Stage Auto-Recovery State Machine (ADR-014):
     * - When [playbackException] is supplied, classifies HTTP 401/403 (0 retries), HTTP 404/410
     *   (alternate feed step-down), `BehindLiveWindow` (auto live-edge re-sync), decoder fallback,
     *   and bounded transient backoff (`1s / 2s / 4s`, max 3).
     * - When [playbackException] is null (legacy test path), executes Stage 1 (800ms re-arm) ->
     *   Stage 2 (1800ms session rebuild) -> Stage 3 (quality-tier step-down).
     */
    internal fun handlePlayerErrorRecovery(
        errorReason: String = "Tap Retry to reconnect",
        skipDelaysForTesting: Boolean = false,
        playbackException: PlaybackException? = null
    ) {
        val state = _uiState.value
        val current = state.currentStream
        val playlist = activePlaylistCache

        if (playbackException != null) {
            when (val action = ErrorClassifier.classify(playbackException, attemptIndex = state.reconnectStage)) {
                is PlaybackRecoveryAction.AccountOrLinkExpired -> {
                    liveAutoReconnectJob?.cancel()
                    _uiState.value = state.copy(
                        isBuffering = false,
                        error = action.userMessage
                    )
                    return
                }
                is PlaybackRecoveryAction.StreamUnavailable -> {
                    liveAutoReconnectJob?.cancel()
                    if (!trySwitchToAlternateQualityFeed(state, current, playlist)) {
                        _uiState.value = state.copy(
                            isBuffering = false,
                            error = action.userMessage
                        )
                    }
                    return
                }
                is PlaybackRecoveryAction.BehindLiveWindow -> {
                    liveAutoReconnectJob?.cancel()
                    _uiState.value = state.copy(
                        isBuffering = true,
                        error = null
                    )
                    runCatching {
                        player.seekToDefaultPosition()
                        player.prepare()
                        player.play()
                    }
                    return
                }
                is PlaybackRecoveryAction.DecoderFallback -> {
                    liveAutoReconnectJob?.cancel()
                    if (!trySwitchToAlternateQualityFeed(state, current, playlist)) {
                        _uiState.value = state.copy(
                            isBuffering = false,
                            error = action.userMessage
                        )
                    }
                    return
                }
                is PlaybackRecoveryAction.TransientNetwork -> {
                    when (action.attemptIndex) {
                        0 -> {
                            hasAutoRetriedCurrentLiveStream = true
                            _uiState.value = state.copy(
                                reconnectStage = 1,
                                isBuffering = true,
                                error = null
                            )
                            liveAutoReconnectJob?.cancel()
                            if (skipDelaysForTesting) {
                                runCatching {
                                    player.prepare()
                                    player.play()
                                }
                            } else {
                                liveAutoReconnectJob = viewModelScope.launch {
                                    delay(action.retryDelayMs)
                                    runCatching {
                                        player.prepare()
                                        player.play()
                                    }
                                }
                            }
                        }
                        1 -> {
                            scheduleMediaSessionRebuild(
                                state = state,
                                current = current,
                                playlist = playlist,
                                nextStage = 2,
                                delayMs = action.retryDelayMs,
                                skipDelaysForTesting = skipDelaysForTesting
                            )
                        }
                        else -> {
                            if (!trySwitchToAlternateQualityFeed(state, current, playlist)) {
                                scheduleMediaSessionRebuild(
                                    state = state,
                                    current = current,
                                    playlist = playlist,
                                    nextStage = action.attemptIndex + 1,
                                    delayMs = action.retryDelayMs,
                                    skipDelaysForTesting = skipDelaysForTesting
                                )
                            }
                        }
                    }
                    return
                }
                is PlaybackRecoveryAction.FatalError -> {
                    liveAutoReconnectJob?.cancel()
                    if (!trySwitchToAlternateQualityFeed(state, current, playlist)) {
                        _uiState.value = state.copy(
                            isBuffering = false,
                            error = action.userMessage
                        )
                    }
                    return
                }
            }
        }

        when (state.reconnectStage) {
            0 -> {
                // Stage 1: 800ms Immediate Re-Arm without showing error banner
                hasAutoRetriedCurrentLiveStream = true
                _uiState.value = state.copy(
                    reconnectStage = 1,
                    isBuffering = true,
                    error = null
                )
                liveAutoReconnectJob?.cancel()
                if (skipDelaysForTesting) {
                    runCatching {
                        player.prepare()
                        player.play()
                    }
                } else {
                    liveAutoReconnectJob = viewModelScope.launch {
                        delay(800L)
                        runCatching {
                            player.prepare()
                            player.play()
                        }
                    }
                }
            }
            1 -> {
                // Stage 2: 1800ms Fresh Session & Header Rebuild
                scheduleMediaSessionRebuild(
                    state = state,
                    current = current,
                    playlist = playlist,
                    nextStage = 2,
                    delayMs = 1800L,
                    skipDelaysForTesting = skipDelaysForTesting
                )
            }
            else -> {
                // Stage 3: Automatic Quality-Tier Step-Down (4K UHD -> 1080p FHD -> HD -> SD)
                if (trySwitchToAlternateQualityFeed(state, current, playlist)) {
                    return
                }
                // All 3 stages (and all available alternate feeds) failed — surface user-facing error banner
                _uiState.value = state.copy(
                    isBuffering = false,
                    error = "Stream interrupted: $errorReason"
                )
            }
        }
    }

    init {
        val persistedPrefs = PlayerTrackManager.readTrackPreferences(playerPrefs, subtitlePrefs)
        val persistedBuffer = PlayerTrackManager.readBufferProfile(playerPrefs)
        val persistedSubtitleScale = PlayerTrackManager.readSubtitleScaleFactor(playerPrefs)
        val persistedSubtitlePreset = PlayerTrackManager.readSubtitleAppearancePreset(playerPrefs)
        val persistedTvAfr = PlayerTrackManager.readTvAutoFrameRateEnabled(playerPrefs)
        _uiState.value = _uiState.value.copy(
            preferredAudioLanguageCode = persistedPrefs.preferredAudioLanguage,
            lastSelectedSubtitleLanguageCode = persistedPrefs.preferredSubtitleLanguage,
            subtitlesEnabled = persistedPrefs.subtitlesEnabled,
            bufferProfile = persistedBuffer,
            subtitleScaleFactor = persistedSubtitleScale,
            subtitleAppearancePreset = persistedSubtitlePreset,
            tvAutoFrameRateEnabled = persistedTvAfr
        )
        if (EditionResolver.resolveEdition(getApplication()) == SetPlayEdition.TV) {
            PlaybackEngine.setTvAutoFrameRateEnabled(persistedTvAfr)
        }
        syncInitialSystemVolume()
    }

    private fun saveLastSelectedSubtitleLanguage(languageCode: String?, enabled: Boolean = true) {
        val normalized = languageCode?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val updated = PlayerTrackManager.savePreferredSubtitlePreference(
            playerPrefs = playerPrefs,
            legacySubtitlePrefs = subtitlePrefs,
            languageCode = normalized,
            enabled = enabled
        )
        _uiState.value = _uiState.value.copy(
            lastSelectedSubtitleLanguageCode = normalized ?: updated.preferredSubtitleLanguage,
            subtitlesEnabled = updated.subtitlesEnabled
        )
    }

    private fun syncInitialSystemVolume() {
        try {
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val pct = ((currentVol.toFloat() / maxVol) * 100f).roundToInt().coerceIn(0, 100)
            volumeFloatAccumulator = pct.toFloat()
            _uiState.value = _uiState.value.copy(volumePercent = pct)
        } catch (_: Exception) {}
    }

    fun playStream(
        stream: StreamEntity,
        playlist: PlaylistEntity,
        catchupStartEpoch: Long? = null,
        catchupDurationMin: Int? = null
    ) {
        flushCurrentPlaybackProgressToStorage(_uiState.value)
        liveSessionController.cancelPendingZap()
        val expectedLoadId = loadGenerationGuard.beginNextLoad()
        metadataLoadJob?.cancel()
        nextEpisodeResolveJob?.cancel()
        activePlaylistCache = playlist
        hasAutoRetriedCurrentLiveStream = false
        hasMarkedCurrentMovieCompleted = false
        liveAutoReconnectJob?.cancel()
        val previous = _uiState.value.currentStream?.takeIf { it.id != stream.id } ?: _uiState.value.previousStream

        val persistedTrackPrefs = PlayerTrackManager.readTrackPreferences(playerPrefs, subtitlePrefs)
        val persistedBufferProfile = PlayerTrackManager.readBufferProfile(playerPrefs)
        val effectiveBufferProfile = if (_uiState.value.bufferProfile != BufferProfile.BALANCED) {
            _uiState.value.bufferProfile
        } else {
            persistedBufferProfile
        }
        val builtMedia = StreamUrlBuilder.buildMediaItem(
            stream = stream,
            playlist = playlist,
            bufferProfile = effectiveBufferProfile,
            catchupStartEpoch = catchupStartEpoch,
            catchupDurationMin = catchupDurationMin
        )
        val isLiveStream = builtMedia.isLive
        val isSeriesStream = stream.streamType.equals("series", ignoreCase = true)

        // Resolve per-episode resume timestamp for Series using stream.streamId (episodeId),
        // or movie resume timestamp from stream.lastPositionMs
        val resolvedResumePositionMs = when {
            isLiveStream -> 0L
            isSeriesStream -> {
                val savedEpPos = repository.getEpisodePositionMs(playlist.id, stream.streamId)
                if (savedEpPos > 0L) {
                    savedEpPos
                } else if (!stream.epgChannelId.contains(":")) {
                    stream.lastPositionMs
                } else {
                    0L
                }
            }
            else -> stream.lastPositionMs
        }
        val resolvedDurationMs = if (isSeriesStream) {
            repository.getEpisodeDurationMs(playlist.id, stream.streamId)
        } else {
            0L
        }
        val effectiveStream = stream.copy(lastPositionMs = resolvedResumePositionMs)

        // Clear any active temporary speed boost and align player speed to the stream's base speed
        val targetBaseSpeed = if (isLiveStream) 1.0f else _uiState.value.playbackSpeed
        if (_uiState.value.temporaryBoostSpeed != null || (isLiveStream && _uiState.value.playbackSpeed != 1.0f)) {
            player.playbackParameters = PlaybackParameters(targetBaseSpeed)
        }
        if (isLiveStream) {
            liveSessionController.onChannelPlaying(effectiveStream)
        }

        subtitleBannerFadeJob?.cancel()
        subtitlePromptCountdownJob?.cancel()
        qualityFallbackNoticeFadeJob?.cancel()
        nextEpisodeCountdownJob?.cancel()
        triedFallbackStreamIds.clear()
        val resolvedNextInMemory = if (isSeriesStream) {
            EpisodeResolver.resolveNextEpisode(effectiveStream, seriesEpisodeQueue)
        } else {
            null
        }
        episodeAdvanceController.onEpisodeStarted(
            episodeId = effectiveStream.streamId,
            nextEpisodeId = resolvedNextInMemory?.streamId
        )
        val initialPosMs = if (!isLiveStream && resolvedResumePositionMs > 5000L) resolvedResumePositionMs else 0L
        _playbackProgress.value = PlaybackProgressState(
            currentPositionMs = initialPosMs,
            durationMs = resolvedDurationMs,
            bufferedPositionMs = 0L
        )
        PlaybackEngine.setAudioSyncOffsetMs(0)
        _uiState.value = _uiState.value.copy(
            currentStream = effectiveStream,
            previousStream = previous,
            isLive = isLiveStream,
            temporaryBoostSpeed = null,
            bufferProfile = effectiveBufferProfile,
            alternateQualityFeeds = if (isLiveStream) listOf(effectiveStream) else emptyList(),
            resolvedChannelSources = if (isLiveStream) {
                buildResolvedChannelSources(
                    current = effectiveStream,
                    feeds = listOf(effectiveStream),
                    categoryMap = if (cachedLiveCategoryPlaylistId == playlist.id) cachedLiveCategoryMap else emptyMap()
                )
            } else {
                emptyList()
            },
            otherRegionChannelSources = emptyList(),
            currentPositionMs = initialPosMs,
            durationMs = resolvedDurationMs,
            playbackSpeed = if (isLiveStream) 1.0f else _uiState.value.playbackSpeed,
            error = null,
            reconnectStage = 0,
            qualityFallbackNotice = null,
            unsupportedAudioNotice = null,
            nextSeriesEpisodeStream = resolvedNextInMemory,
            showNextEpisodePrompt = false,
            nextEpisodeCountdownSec = EpisodeAdvanceController.DEFAULT_COUNTDOWN_SEC,
            isSeriesComplete = false,
            isMovieComplete = false,
            zapPreviewLabel = null,
            isBuffering = true,
            resolutionLabel = "",
            videoCodecLabel = "",
            audioCodecLabel = "",
            fpsLabel = "",
            currentProgram = null,
            videoZoomScale = 1.0f,
            videoPanOffsetX = 0f,
            videoPanOffsetY = 0f,
            wyzieLanguageGroups = emptyList(),
            selectedWyzieLanguageCode = null,
            activeWyzieOption = null,
            activeWyzieCues = emptyList(),
            currentSubtitleText = null,
            isSearchingOnlineSubtitles = false,
            isDownloadingSubtitle = false,
            onlineSubtitleStatusMessage = null,
            resolvedMediaQuery = null,
            subtitleSyncOffsetMs = 0L,
            audioSyncOffsetMs = 0,
            showSubtitleLanguagePrompt = !isLiveStream,
            subtitlePromptRemainingSeconds = SUBTITLE_PROMPT_AUTO_HIDE_SECONDS,
            preferredAudioLanguageCode = persistedTrackPrefs.preferredAudioLanguage,
            lastSelectedSubtitleLanguageCode = _uiState.value.lastSelectedSubtitleLanguageCode
                ?: persistedTrackPrefs.preferredSubtitleLanguage,
            subtitlesEnabled = persistedTrackPrefs.subtitlesEnabled,
            pendingPreferredSubtitleLanguageCode = null,
            subtitleActivationBannerMessage = null
        )
        if (isLiveStream) {
            _zapperChannelList.value = listOf(effectiveStream)
        } else {
            _zapperChannelList.value = emptyList()
            if (isSeriesStream && resolvedNextInMemory == null) {
                nextEpisodeResolveJob = viewModelScope.launch {
                    val resolvedNext = resolveNextEpisodeForCurrentStream(effectiveStream)
                    if (!loadGenerationGuard.isCurrent(expectedLoadId)) return@launch
                    if (resolvedNext != null && _uiState.value.currentStream?.streamId == effectiveStream.streamId) {
                        episodeAdvanceController.armNextEpisode(effectiveStream.streamId, resolvedNext.streamId)
                        _uiState.value = _uiState.value.copy(nextSeriesEpisodeStream = resolvedNext)
                    }
                }
            }
        }

        PlaybackService.startForPlayback(getApplication())
        player.trackSelectionParameters = PlayerTrackManager.applyTrackPreferencesToParameters(
            baseParameters = player.trackSelectionParameters,
            prefs = persistedTrackPrefs
        )
        player.setMediaItem(builtMedia.mediaItem)
        player.prepare()
        if (!isLiveStream && resolvedResumePositionMs > 5000L) {
            player.seekTo(resolvedResumePositionMs)
        }
        player.play()

        // Update watch history, sibling channels & alternate quality feeds for fast zapping, or Wyzie VOD subtitles (no EPG network overhead)
        metadataLoadJob = viewModelScope.launch {
            if (stream.id > 0L) {
                repository.updateWatchHistory(stream.id)
            }
            if (!loadGenerationGuard.isCurrent(expectedLoadId)) return@launch
            if (stream.streamType.equals("live", ignoreCase = true)) {
                val categorySiblings = repository.getSiblingLiveChannels(playlist.id, stream.categoryId)
                if (!loadGenerationGuard.isCurrent(expectedLoadId)) return@launch
                val fallbackAllLive = if (categorySiblings.size <= 1) {
                    runCatching {
                        repository.queryStreamsFast(playlist.id, "live", null, "").firstOrNull().orEmpty()
                    }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                if (!loadGenerationGuard.isCurrent(expectedLoadId)) return@launch
                val combinedSiblings = (categorySiblings + fallbackAllLive + listOf(effectiveStream))
                    .distinctBy { it.streamId }
                    .take(180)
                val catchupList = if (stream.tvArchive == 1) {
                    repository.getCatchupEpg(playlist.id, stream.streamId)
                } else {
                    emptyList()
                }
                if (!loadGenerationGuard.isCurrent(expectedLoadId)) return@launch
                // Tier 1: Exact EPG channel ID match across ALL bouquets
                val trimmedEpgId = effectiveStream.epgChannelId.trim()
                val epgMatches = if (trimmedEpgId.isNotBlank()) {
                    runCatching {
                        database.streamDao().getLiveStreamsByEpgChannelId(playlist.id, trimmedEpgId)
                    }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                if (!loadGenerationGuard.isCurrent(expectedLoadId)) return@launch
                // Tier 2: Two-token SQL match (eliminates LIMIT 200 single-keyword truncation)
                val (token1, token2) = StreamMetadataParser.extractMultiSourceSearchTokens(effectiveStream.name)
                val tokenMatches = when {
                    token1.length >= 2 && !token2.isNullOrBlank() -> runCatching {
                        database.streamDao().searchLiveStreamsByTwoTokens(
                            playlistId = playlist.id,
                            token1 = token1,
                            token2 = token2,
                            limit = 300
                        )
                    }.getOrDefault(emptyList())
                    token1.length >= 2 -> runCatching {
                        database.streamDao().searchLiveStreamsByKeyword(playlist.id, token1)
                    }.getOrDefault(emptyList())
                    else -> emptyList()
                }
                if (!loadGenerationGuard.isCurrent(expectedLoadId)) return@launch
                // Tier 3: Shared identity normalization + cached bouquet name resolution + regional partitioning
                val liveCategoryMap = getOrLoadLiveCategoryMap(playlist.id)
                val matchedFeeds = resolveAlternateQualityFeeds(
                    current = effectiveStream,
                    candidates = (combinedSiblings + epgMatches + tokenMatches)
                )
                val partitioned = partitionResolvedChannelSourcesByRegion(
                    current = effectiveStream,
                    matchedStreams = matchedFeeds,
                    categoryMap = liveCategoryMap
                )
                if (!loadGenerationGuard.isCurrent(expectedLoadId)) return@launch
                liveSessionController.setChannelRing(combinedSiblings, effectiveStream)
                _zapperChannelList.value = combinedSiblings
                _uiState.value = _uiState.value.copy(
                    siblingChannels = combinedSiblings,
                    alternateQualityFeeds = partitioned.primarySources.map { it.stream },
                    resolvedChannelSources = partitioned.primarySources,
                    otherRegionChannelSources = partitioned.otherRegionSources,
                    catchupPrograms = catchupList
                )
            } else {
                // Hydrate newer resume point from playback_progress and Room v14 title_user_state (ADR-017)
                if (resolvedResumePositionMs <= 5000L) {
                    var savedMs = runCatching {
                        repository.getSavedPlaybackProgressMs(playlist.id, stream.streamId, stream.streamType)
                    }.getOrDefault(0L)
                    if (savedMs <= 5000L && isSeriesStream) {
                        val parsed = EpisodeResolver.parseEpisode(stream)
                        if (parsed.seasonNumber > 0 && parsed.episodeNumber > 0) {
                            savedMs = runCatching {
                                repository.getEpisodeResumeForShow(
                                    playlistId = playlist.id,
                                    showTitleKey = resolveSeriesTitleKey(stream),
                                    seasonNumber = parsed.seasonNumber,
                                    episodeNumber = parsed.episodeNumber,
                                    fallbackEpisodeId = stream.streamId
                                )?.positionMs ?: 0L
                            }.getOrDefault(0L)
                        }
                    }
                    if (!loadGenerationGuard.isCurrent(expectedLoadId)) return@launch
                    if (savedMs > 5000L && _uiState.value.currentStream?.streamId == stream.streamId) {
                        player.seekTo(savedMs)
                        _playbackProgress.value = _playbackProgress.value.copy(currentPositionMs = savedMs)
                        _uiState.value = _uiState.value.copy(currentPositionMs = savedMs)
                    }
                }
                if (!loadGenerationGuard.isCurrent(expectedLoadId)) return@launch
                if (PlayerTrackManager.shouldAutoSearchOnlineSubtitlesOnVodStart()) {
                    searchOnlineSubtitles()
                }
            }
        }

        scheduleControlsFade()
    }

    internal fun normalizeChannelIdentityForFeedGrouping(rawName: String): String {
        return StreamMetadataParser.normalizeChannelIdentityForFeedGrouping(rawName)
    }

    internal fun resolveAlternateQualityFeeds(
        current: StreamEntity,
        candidates: List<StreamEntity>
    ): List<StreamEntity> {
        return resolveAlternateQualityFeedsPure(current = current, candidates = candidates)
    }

    /**
     * Completely stops playback and clears `currentStream` so closing the floating PiP window
     * or playback bar immediately dismisses the player UI.
     */
    fun stopAndClosePlayer() {
        flushCurrentPlaybackProgressToStorage(_uiState.value)
        stopProgressTracking()
        sleepTimerJob?.cancel()
        controlsFadeJob?.cancel()
        gestureFadeJob?.cancel()
        subtitleSearchJob?.cancel()
        subtitleDownloadJob?.cancel()
        subtitleBannerFadeJob?.cancel()
        subtitlePromptCountdownJob?.cancel()
        liveAutoReconnectJob?.cancel()
        qualityFallbackNoticeFadeJob?.cancel()
        loadGenerationGuard.invalidate()
        metadataLoadJob?.cancel()
        nextEpisodeResolveJob?.cancel()
        nextEpisodeCountdownJob?.cancel()
        tvBrowserCategoryLoadJob?.cancel()
        tvBrowserEpgJob?.cancel()
        numericChannelJumpJob?.cancel()
        _numericChannelBuffer.value = ""
        hasAutoRetriedCurrentLiveStream = false
        hasMarkedCurrentMovieCompleted = false
        triedFallbackStreamIds.clear()
        episodeAdvanceController.resetAll()
        liveSessionController.reset()
        player.stop()
        player.clearMediaItems()
        PlaybackService.stopServiceIfRunning(getApplication())
        PlaybackResourceGovernor.setPlaybackActive(false)
        _playbackProgress.value = PlaybackProgressState()
        _uiState.value = _uiState.value.copy(
            currentStream = null,
            alternateQualityFeeds = emptyList(),
            resolvedChannelSources = emptyList(),
            otherRegionChannelSources = emptyList(),
            isPlaying = false,
            isBuffering = false,
            error = null,
            reconnectStage = 0,
            qualityFallbackNotice = null,
            nextSeriesEpisodeStream = null,
            showNextEpisodePrompt = false,
            nextEpisodeCountdownSec = EpisodeAdvanceController.DEFAULT_COUNTDOWN_SEC,
            isSeriesComplete = false,
            isMovieComplete = false,
            zapPreviewLabel = null,
            isChannelZapperOpen = false,
            isTouchLocked = false,
            videoZoomScale = 1.0f,
            videoPanOffsetX = 0f,
            videoPanOffsetY = 0f,
            sleepTimerRemainingMinutes = null,
            wyzieLanguageGroups = emptyList(),
            selectedWyzieLanguageCode = null,
            activeWyzieOption = null,
            activeWyzieCues = emptyList(),
            currentSubtitleText = null,
            isSearchingOnlineSubtitles = false,
            isDownloadingSubtitle = false,
            onlineSubtitleStatusMessage = null,
            showSubtitleLanguagePrompt = false,
            subtitlePromptRemainingSeconds = SUBTITLE_PROMPT_AUTO_HIDE_SECONDS,
            pendingPreferredSubtitleLanguageCode = null,
            subtitleActivationBannerMessage = null
        )
    }

    /**
     * Populates the ordered list of episodes across all seasons for the active series
     * so final-window "Up Next" auto-play can advance strictly within the same series
     * (including across season boundaries).
     */
    fun setSeriesEpisodeQueue(episodes: List<StreamEntity>) {
        seriesEpisodeQueue = episodes
        _seriesEpisodes.value = episodes
        val current = _uiState.value.currentStream
        if (current != null && current.streamType.equals("series", ignoreCase = true)) {
            val nextInMemory = EpisodeResolver.resolveNextEpisode(current, episodes)
            episodeAdvanceController.armNextEpisode(current.streamId, nextInMemory?.streamId)
            _uiState.value = _uiState.value.copy(nextSeriesEpisodeStream = nextInMemory)
        }
    }

    internal fun setAlternateQualityFeedsForTesting(feeds: List<StreamEntity>) {
        val current = _uiState.value.currentStream ?: feeds.firstOrNull()
        val resolved = if (current != null && feeds.isNotEmpty()) {
            buildResolvedChannelSources(
                current = current,
                feeds = feeds,
                categoryMap = cachedLiveCategoryMap
            )
        } else {
            emptyList()
        }
        _uiState.value = _uiState.value.copy(
            alternateQualityFeeds = feeds,
            resolvedChannelSources = resolved,
            otherRegionChannelSources = emptyList()
        )
    }

    suspend fun resolveNextEpisodeForCurrentStream(current: StreamEntity? = _uiState.value.currentStream): StreamEntity? {
        val target = current ?: return null
        if (!target.streamType.equals("series", ignoreCase = true)) return null
        return EpisodeResolver.resolveNextEpisode(target, seriesEpisodeQueue)
    }

    /**
     * Evaluates whether a Series episode has entered its final Up Next trigger window
     * (`1..max(20s, min(45s, 3% of duration))`) or reached `Player.STATE_ENDED`, resolves
     * `nextSeriesEpisodeStream` strictly within the same series, and drives the 10-second
     * countdown via [EpisodeAdvanceController].
     */
    fun evaluateSeriesUpNextTrigger(
        positionMs: Long,
        durationMs: Long,
        playbackEnded: Boolean = false
    ) {
        val state = _uiState.value
        val current = state.currentStream ?: return
        if (!current.streamType.equals("series", ignoreCase = true)) return
        if (!playbackEnded && durationMs <= 0L) return
        if (!EpisodeAdvanceController.shouldTriggerUpNext(positionMs, durationMs, playbackEnded)) return

        val anyOverlayOpen = isOverlayDrawerOpen || state.isChannelZapperOpen
        val nextEpisode = state.nextSeriesEpisodeStream
            ?: EpisodeResolver.resolveNextEpisode(current, seriesEpisodeQueue)

        if (nextEpisode == null) {
            if (playbackEnded) {
                _uiState.value = state.copy(
                    nextSeriesEpisodeStream = null,
                    showNextEpisodePrompt = false,
                    isSeriesComplete = true
                )
            }
            return
        }

        val started = episodeAdvanceController.tryStartCountdown(
            currentEpisodeId = current.streamId,
            nextEpisodeId = nextEpisode.streamId,
            positionMs = positionMs,
            durationMs = durationMs,
            playbackEnded = playbackEnded,
            isOverlayOpen = anyOverlayOpen
        )
        if (!started) return

        _uiState.value = _uiState.value.copy(
            nextSeriesEpisodeStream = nextEpisode,
            showNextEpisodePrompt = true,
            isSeriesComplete = false,
            nextEpisodeCountdownSec = EpisodeAdvanceController.DEFAULT_COUNTDOWN_SEC
        )
        startNextEpisodeCountdown(current.streamId)
    }

    private fun startNextEpisodeCountdown(forStreamId: Long) {
        nextEpisodeCountdownJob?.cancel()
        nextEpisodeCountdownJob = viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                val currentState = _uiState.value
                if (!currentState.showNextEpisodePrompt || currentState.currentStream?.streamId != forStreamId) {
                    return@launch
                }
                if (isOverlayDrawerOpen || currentState.isChannelZapperOpen) {
                    continue
                }
                val remaining = episodeAdvanceController.onCountdownTick(forStreamId) ?: return@launch
                _uiState.value = currentState.copy(nextEpisodeCountdownSec = remaining)
                if (remaining <= 0) {
                    playNextSeriesEpisode()
                    return@launch
                }
            }
        }
    }

    fun playNextSeriesEpisode() {
        val state = _uiState.value
        val currentStreamId = state.currentStream?.streamId ?: -1L
        val nextEpisode = state.nextSeriesEpisodeStream ?: return
        if (!episodeAdvanceController.requestAdvance(currentStreamId, nextEpisode.streamId)) {
            return
        }
        nextEpisodeCountdownJob?.cancel()
        _uiState.value = state.copy(
            showNextEpisodePrompt = false,
            isSeriesComplete = false,
            nextEpisodeCountdownSec = EpisodeAdvanceController.DEFAULT_COUNTDOWN_SEC
        )
        val cachedPlaylist = activePlaylistCache
        if (cachedPlaylist != null) {
            playStream(nextEpisode, cachedPlaylist)
        } else {
            val expectedLoadId = loadGenerationGuard.currentLoadId()
            viewModelScope.launch {
                val resolvedPlaylist = runCatching {
                    database.playlistDao().getPlaylistById(nextEpisode.playlistId)
                        ?: database.playlistDao().getActivePlaylistOnce()
                }.getOrNull()
                if (!loadGenerationGuard.isCurrent(expectedLoadId)) return@launch
                if (resolvedPlaylist != null) {
                    activePlaylistCache = resolvedPlaylist
                    playStream(nextEpisode, resolvedPlaylist)
                } else {
                    episodeAdvanceController.onAdvanceFailed()
                    _uiState.value = _uiState.value.copy(
                        showNextEpisodePrompt = false,
                        isBuffering = false,
                        error = "Unable to play next episode: active playlist unavailable."
                    )
                }
            }
        }
    }

    fun cancelNextEpisodePrompt() {
        nextEpisodeCountdownJob?.cancel()
        episodeAdvanceController.cancelCountdown(_uiState.value.currentStream?.streamId)
        _uiState.value = _uiState.value.copy(
            showNextEpisodePrompt = false,
            nextEpisodeCountdownSec = EpisodeAdvanceController.DEFAULT_COUNTDOWN_SEC
        )
    }

    fun retryCurrentStream() {
        val stream = _uiState.value.currentStream ?: return
        val playlist = activePlaylistCache ?: return
        playStream(stream, playlist)
    }

    fun recallPreviousChannel() {
        val prev = liveSessionController.recallPreviousChannel() ?: _uiState.value.previousStream ?: return
        val playlist = activePlaylistCache ?: return
        _uiState.value = _uiState.value.copy(zapPreviewLabel = null)
        playStream(prev, playlist)
    }

    fun zapChannelOffset(offset: Int) {
        val current = _uiState.value.currentStream ?: return
        val siblings = _uiState.value.siblingChannels
        val playlist = activePlaylistCache ?: return
        if (siblings.isEmpty()) return

        liveSessionController.setChannelRing(siblings, current)
        val target = liveSessionController.zapByOffset(
            offset = offset,
            scope = viewModelScope
        ) { settledChannel ->
            _uiState.value = _uiState.value.copy(zapPreviewLabel = null)
            playStream(settledChannel, playlist)
        }
        val preview = liveSessionController.pendingZapPreview.value
        if (preview != null && target != null) {
            val cleanName = StreamMetadataParser.cleanDisplayTitle(target.name).ifBlank { target.name }
            _uiState.value = _uiState.value.copy(
                zapPreviewLabel = "#${preview.channelNumber} $cleanName"
            )
        }
    }

    fun setBufferProfile(profile: BufferProfile) {
        PlayerTrackManager.saveBufferProfile(playerPrefs, profile)
        _uiState.value = _uiState.value.copy(bufferProfile = profile)
        if (_uiState.value.isLive) {
            retryCurrentStream()
        }
    }

    fun toggleTouchLock() {
        val locked = !_uiState.value.isTouchLocked
        _uiState.value = _uiState.value.copy(
            isTouchLocked = locked,
            isControlsVisible = true
        )
        scheduleControlsFade()
    }

    fun toggleChannelZapper(open: Boolean? = null) {
        val nextState = open ?: !_uiState.value.isChannelZapperOpen
        _uiState.value = _uiState.value.copy(isChannelZapperOpen = nextState)
    }

    fun applyPlayerOrientationPolicy(activity: Activity?) {
        activity?.requestedOrientation = resolvePlayerRequestedOrientation(_uiState.value.isAutoRotateEnabled)
    }

    fun toggleScreenOrientation(activity: Activity?) {
        val nextAutoRotate = !_uiState.value.isAutoRotateEnabled
        _uiState.value = _uiState.value.copy(
            isAutoRotateEnabled = nextAutoRotate,
            isLandscapeLocked = !nextAutoRotate
        )
        activity?.requestedOrientation = resolvePlayerRequestedOrientation(nextAutoRotate)
        showControls()
    }

    fun resetScreenOrientationToPortrait(activity: Activity?) {
        if (!_uiState.value.isAutoRotateEnabled || _uiState.value.isLandscapeLocked) {
            _uiState.value = _uiState.value.copy(
                isAutoRotateEnabled = true,
                isLandscapeLocked = false
            )
        }
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    fun onTransformGesture(zoomChange: Float, panX: Float, panY: Float) {
        if (_uiState.value.isTouchLocked) return
        val currentZoom = _uiState.value.videoZoomScale
        val newZoom = (currentZoom * zoomChange).coerceIn(1.0f, 3.0f)
        if (newZoom <= 1.01f) {
            _uiState.value = _uiState.value.copy(
                videoZoomScale = 1.0f,
                videoPanOffsetX = 0f,
                videoPanOffsetY = 0f
            )
        } else {
            val maxPan = (newZoom - 1.0f) * 420f
            val nextX = (_uiState.value.videoPanOffsetX + panX).coerceIn(-maxPan, maxPan)
            val nextY = (_uiState.value.videoPanOffsetY + panY).coerceIn(-maxPan, maxPan)
            _uiState.value = _uiState.value.copy(
                videoZoomScale = newZoom,
                videoPanOffsetX = nextX,
                videoPanOffsetY = nextY
            )
        }
    }

    fun resetZoomAndPan() {
        _uiState.value = _uiState.value.copy(
            videoZoomScale = 1.0f,
            videoPanOffsetX = 0f,
            videoPanOffsetY = 0f
        )
    }

    fun setSleepTimer(minutes: Int?) {
        sleepTimerJob?.cancel()
        _uiState.value = _uiState.value.copy(sleepTimerRemainingMinutes = minutes)
        if (minutes != null && minutes > 0) {
            sleepTimerJob = viewModelScope.launch {
                var remaining = minutes
                while (remaining > 0 && isActive) {
                    delay(60_000L)
                    remaining--
                    _uiState.value = _uiState.value.copy(sleepTimerRemainingMinutes = remaining)
                }
                if (remaining <= 0) {
                    player.pause()
                    _uiState.value = _uiState.value.copy(sleepTimerRemainingMinutes = null)
                }
            }
        }
    }

    fun togglePlayPause() {
        endTemporarySpeedBoost()
        if (player.isPlaying) {
            player.pause()
        } else {
            player.play()
        }
        showControls()
    }

    fun seekRelative(seconds: Long, revealControls: Boolean = true) {
        if (_uiState.value.isLive) return
        val durationMs = player.duration.takeIf { it > 0L }
            ?: _playbackProgress.value.durationMs.takeIf { it > 0L }
            ?: _uiState.value.durationMs
        val rawTarget = (player.currentPosition + seconds * 1000L).coerceAtLeast(0L)
        val target = if (durationMs > 0L) rawTarget.coerceAtMost(durationMs) else rawTarget
        player.seekTo(target)
        _playbackProgress.value = _playbackProgress.value.copy(currentPositionMs = target)
        _uiState.value = _uiState.value.copy(currentPositionMs = target)
        if (revealControls) {
            showControls()
        }
    }

    fun seekToPosition(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        player.seekTo(clamped)
        val state = _uiState.value
        val dur = _playbackProgress.value.durationMs.takeIf { it > 0L } ?: state.durationMs
        _playbackProgress.value = _playbackProgress.value.copy(
            currentPositionMs = clamped,
            durationMs = dur
        )
        _uiState.value = state.copy(currentPositionMs = clamped)
        if (!state.isLive) {
            state.currentStream?.let { s ->
                if (s.streamType.equals("series", ignoreCase = true)) {
                    repository.saveEpisodePositionMs(s.playlistId, s.streamId, clamped, dur)
                }
                viewModelScope.launch {
                    repository.savePlaybackProgressTick(
                        playlistId = s.playlistId,
                        streamId = s.streamId,
                        streamType = s.streamType,
                        positionMs = clamped,
                        durationMs = dur
                    )
                    if (s.id > 0L) {
                        repository.updatePlaybackPosition(s.id, clamped, dur.coerceAtLeast(0L))
                    }
                }
            }
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        if (_uiState.value.isLive) return
        player.playbackParameters = PlaybackParameters(speed)
        _uiState.value = _uiState.value.copy(
            playbackSpeed = speed,
            temporaryBoostSpeed = null
        )
    }

    private fun isVodHoldSpeedEligible(state: PlayerUiState): Boolean {
        return !state.isLive &&
            state.currentStream?.streamType?.let {
                it.equals("movie", ignoreCase = true) || it.equals("series", ignoreCase = true)
            } == true
    }

    fun beginTemporarySpeedBoost(): Float? {
        val state = _uiState.value
        if (!isVodHoldSpeedEligible(state) || !state.isPlaying || state.isTouchLocked) {
            return null
        }
        val entrySpeed = HoldSpeedGestureController().resolveEntrySpeed(state.playbackSpeed)
        player.playbackParameters = PlaybackParameters(entrySpeed)
        _uiState.value = state.copy(temporaryBoostSpeed = entrySpeed)
        return entrySpeed
    }

    fun updateTemporarySpeedBoost(speed: Float) {
        val state = _uiState.value
        val activeBoost = state.temporaryBoostSpeed
        if (activeBoost == null || !isVodHoldSpeedEligible(state) || !state.isPlaying || state.isTouchLocked) {
            endTemporarySpeedBoost()
            return
        }
        val clamped = speed.coerceIn(GestureZones.HOLD_SPEED_MIN, GestureZones.HOLD_SPEED_MAX)
        if (kotlin.math.abs(clamped - activeBoost) >= 0.01f) {
            player.playbackParameters = PlaybackParameters(clamped)
            _uiState.value = state.copy(temporaryBoostSpeed = clamped)
        }
    }

    fun endTemporarySpeedBoost() {
        val state = _uiState.value
        if (state.temporaryBoostSpeed == null) return
        val baseSpeed = if (state.isLive) 1.0f else state.playbackSpeed
        player.playbackParameters = PlaybackParameters(baseSpeed)
        _uiState.value = state.copy(temporaryBoostSpeed = null)
    }

    fun toggleAspectRatio() {
        val nextMode = when (_uiState.value.aspectRatioMode) {
            AspectRatioMode.FIT -> AspectRatioMode.FILL
            AspectRatioMode.FILL -> AspectRatioMode.RATIO_16_9
            AspectRatioMode.RATIO_16_9 -> AspectRatioMode.ZOOM
            AspectRatioMode.ZOOM -> AspectRatioMode.FIT
        }
        _uiState.value = _uiState.value.copy(aspectRatioMode = nextMode)
    }

    fun selectAudioTrack(track: TrackItem) {
        val updatedPrefs = PlayerTrackManager.savePreferredAudioLanguage(playerPrefs, track.language)
        _uiState.value = _uiState.value.copy(
            preferredAudioLanguageCode = updatedPrefs.preferredAudioLanguage
        )
        val override = PlayerTrackManager.buildTrackOverride(player.currentTracks, track) ?: return
        val paramsBuilder = player.trackSelectionParameters.buildUpon()
            .setOverrideForType(override)
        if (updatedPrefs.preferredAudioLanguage != null) {
            paramsBuilder.setPreferredAudioLanguage(updatedPrefs.preferredAudioLanguage)
        }
        player.trackSelectionParameters = paramsBuilder.build()
    }

    fun selectSubtitleTrack(track: TrackItem?) {
        // When selecting an embedded track or turning all subtitles off, clear active online Wyzie cues
        val updatedPrefs = PlayerTrackManager.savePreferredSubtitlePreference(
            playerPrefs = playerPrefs,
            legacySubtitlePrefs = subtitlePrefs,
            languageCode = track?.language,
            enabled = track != null
        )
        _uiState.value = _uiState.value.copy(
            activeWyzieOption = null,
            activeWyzieCues = emptyList(),
            currentSubtitleText = null,
            lastSelectedSubtitleLanguageCode = updatedPrefs.preferredSubtitleLanguage
                ?: _uiState.value.lastSelectedSubtitleLanguageCode,
            subtitlesEnabled = updatedPrefs.subtitlesEnabled
        )
        val paramsBuilder = player.trackSelectionParameters.buildUpon()
        if (track == null) {
            paramsBuilder
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            val override = PlayerTrackManager.buildTrackOverride(player.currentTracks, track) ?: return
            paramsBuilder
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(override)
            if (updatedPrefs.preferredSubtitleLanguage != null) {
                paramsBuilder.setPreferredTextLanguage(updatedPrefs.preferredSubtitleLanguage)
            }
        }
        player.trackSelectionParameters = paramsBuilder.build()
    }

    /**
     * Triggered when the user opens the Subtitles sheet/drawer. Searches online subtitles
     * on demand ONLY when no matching embedded subtitle track is active.
     */
    fun onSubtitlesMenuOpened() {
        val state = _uiState.value
        val shouldSearch = PlayerTrackManager.shouldTriggerOnDemandOnlineSubtitleSearch(
            isLive = state.isLive,
            embeddedSubtitleTracks = state.subtitleTracks,
            preferredSubtitleLanguage = state.lastSelectedSubtitleLanguageCode,
            hasActiveOnlineSubtitle = state.activeWyzieOption != null || state.activeWyzieCues.isNotEmpty(),
            existingOnlineLanguageGroupsCount = state.wyzieLanguageGroups.size,
            isSearchingOnlineSubtitles = state.isSearchingOnlineSubtitles
        )
        if (shouldSearch) {
            searchOnlineSubtitles()
        }
    }

    /**
     * Searches Wyzie Subs API (with OpenSubtitles v3 zero-key fallback) for the current Movie or Series stream.
     */
    fun searchOnlineSubtitles(
        customQuery: String? = null,
        season: Int? = null,
        episode: Int? = null
    ) {
        val stream = _uiState.value.currentStream ?: return
        if (stream.streamType.equals("live", ignoreCase = true)) return

        subtitleSearchJob?.cancel()
        subtitleSearchJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isSearchingOnlineSubtitles = true,
                onlineSubtitleStatusMessage = null
            )

            val response = wyzieSubtitleService.fetchSubtitlesForStream(
                stream = stream,
                playlist = activePlaylistCache,
                customSearchQuery = customQuery,
                overrideSeason = season,
                overrideEpisode = episode
            )

            val pendingLang = _uiState.value.pendingPreferredSubtitleLanguageCode
            val preferredLang = _uiState.value.lastSelectedSubtitleLanguageCode
            val currentSelectedLang = pendingLang
                ?: _uiState.value.selectedWyzieLanguageCode
                ?: preferredLang
            val resolvedSelectedLang = when {
                currentSelectedLang != null && response.languageGroups.any { it.languageCode.equals(currentSelectedLang, ignoreCase = true) } -> {
                    response.languageGroups.first { it.languageCode.equals(currentSelectedLang, ignoreCase = true) }.languageCode
                }
                else -> response.languageGroups.firstOrNull()?.languageCode
            }

            _uiState.value = _uiState.value.copy(
                isSearchingOnlineSubtitles = false,
                resolvedMediaQuery = response.resolvedQuery,
                wyzieLanguageGroups = response.languageGroups,
                selectedWyzieLanguageCode = resolvedSelectedLang,
                onlineSubtitleStatusMessage = response.statusMessage,
                pendingPreferredSubtitleLanguageCode = null
            )

            // If the user already tapped a language on the auto-prompt while search was completing,
            // automatically download and activate the #1 top-ranked option for that language!
            if (pendingLang != null) {
                val matchingGroup = response.languageGroups.find {
                    it.languageCode.equals(pendingLang, ignoreCase = true)
                }
                val topOption = matchingGroup?.options?.firstOrNull()
                if (topOption != null) {
                    applyOnlineSubtitleOption(topOption)
                }
            }
        }
    }

    internal fun startSubtitleLanguagePromptCountdown(durationSeconds: Int = SUBTITLE_PROMPT_AUTO_HIDE_SECONDS) {
        subtitlePromptCountdownJob?.cancel()
        val safeSeconds = durationSeconds.coerceAtLeast(1)
        _uiState.value = _uiState.value.copy(
            showSubtitleLanguagePrompt = true,
            subtitlePromptRemainingSeconds = safeSeconds
        )
        subtitlePromptCountdownJob = viewModelScope.launch {
            var remaining = safeSeconds
            while (remaining > 0 && isActive && _uiState.value.showSubtitleLanguagePrompt) {
                delay(1000L)
                remaining--
                if (_uiState.value.showSubtitleLanguagePrompt) {
                    _uiState.value = _uiState.value.copy(subtitlePromptRemainingSeconds = remaining)
                }
            }
            if (remaining <= 0 && _uiState.value.showSubtitleLanguagePrompt) {
                dismissSubtitleLanguagePrompt()
            }
        }
    }

    fun dismissSubtitleLanguagePrompt() {
        subtitlePromptCountdownJob?.cancel()
        _uiState.value = _uiState.value.copy(
            showSubtitleLanguagePrompt = false,
            pendingPreferredSubtitleLanguageCode = null
        )
    }

    /**
     * Handles 1-tap language selection from the floating "Choose Subtitle Language" glass prompt.
     * Pass `null` for `🚫 Off`.
     */
    fun chooseSubtitleLanguageFromPrompt(languageCode: String?) {
        subtitlePromptCountdownJob?.cancel()
        if (languageCode == null) {
            selectSubtitleTrack(null)
            clearOnlineSubtitles()
            _uiState.value = _uiState.value.copy(
                showSubtitleLanguagePrompt = false,
                pendingPreferredSubtitleLanguageCode = null,
                subtitleActivationBannerMessage = null
            )
            return
        }

        saveLastSelectedSubtitleLanguage(languageCode)

        val existingGroup = _uiState.value.wyzieLanguageGroups.find {
            it.languageCode.equals(languageCode, ignoreCase = true)
        }
        val topOption = existingGroup?.options?.firstOrNull()

        if (topOption != null) {
            _uiState.value = _uiState.value.copy(
                selectedWyzieLanguageCode = existingGroup.languageCode,
                showSubtitleLanguagePrompt = false,
                pendingPreferredSubtitleLanguageCode = null
            )
            applyOnlineSubtitleOption(topOption)
        } else {
            _uiState.value = _uiState.value.copy(
                selectedWyzieLanguageCode = languageCode,
                showSubtitleLanguagePrompt = false,
                pendingPreferredSubtitleLanguageCode = languageCode
            )
            if (!_uiState.value.isSearchingOnlineSubtitles) {
                searchOnlineSubtitles()
            }
        }
    }

    /**
     * Selects a language in the Wyzie Subtitle Studio to display all subtitle options for that language.
     */
    fun selectOnlineSubtitleLanguage(languageCode: String?) {
        if (languageCode != null) {
            saveLastSelectedSubtitleLanguage(languageCode)
        }
        _uiState.value = _uiState.value.copy(selectedWyzieLanguageCode = languageCode)
    }

    /**
     * Downloads and activates the chosen [WyzieSubtitleOption] so playback immediately displays subtitles.
     */
    fun applyOnlineSubtitleOption(option: WyzieSubtitleOption, onReady: () -> Unit = {}) {
        saveLastSelectedSubtitleLanguage(option.languageCode)
        subtitleDownloadJob?.cancel()
        subtitleDownloadJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isDownloadingSubtitle = true,
                onlineSubtitleStatusMessage = null
            )

            val result = wyzieSubtitleService.downloadAndParseSubtitle(option)
            result.fold(
                onSuccess = { cues ->
                    // Disable embedded ExoPlayer text track so it doesn't overlap with Wyzie subtitles
                    try {
                        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                            .build()
                    } catch (_: Exception) {}

                    val currentPos = player.currentPosition + _uiState.value.subtitleSyncOffsetMs
                    val immediateCue = findCueAtTime(cues, currentPos)
                    val cleanLangName = option.languageDisplay.substringBefore(" (").trim().ifBlank { option.languageCode.uppercase() }
                    val confirmMsg = "✓ $cleanLangName Subtitles Active — Tap Subtitles to change option or sync"
                    _uiState.value = _uiState.value.copy(
                        isDownloadingSubtitle = false,
                        activeWyzieOption = option,
                        activeWyzieCues = cues,
                        currentSubtitleText = immediateCue,
                        onlineSubtitleStatusMessage = null,
                        showSubtitleLanguagePrompt = false,
                        subtitleActivationBannerMessage = confirmMsg
                    )
                    subtitleBannerFadeJob?.cancel()
                    subtitleBannerFadeJob = viewModelScope.launch {
                        delay(4500L)
                        _uiState.value = _uiState.value.copy(subtitleActivationBannerMessage = null)
                    }
                    onReady()
                },
                onFailure = { err ->
                    _uiState.value = _uiState.value.copy(
                        isDownloadingSubtitle = false,
                        onlineSubtitleStatusMessage = err.localizedMessage ?: "Failed to load subtitle option"
                    )
                }
            )
        }
    }

    fun clearOnlineSubtitles() {
        subtitleBannerFadeJob?.cancel()
        _uiState.value = _uiState.value.copy(
            activeWyzieOption = null,
            activeWyzieCues = emptyList(),
            currentSubtitleText = null,
            subtitleActivationBannerMessage = null
        )
    }

    fun adjustSubtitleSyncOffset(deltaMs: Long) {
        val nextOffset = (_uiState.value.subtitleSyncOffsetMs + deltaMs).coerceIn(-30_000L, 30_000L)
        val cues = _uiState.value.activeWyzieCues
        val updatedText = if (cues.isNotEmpty()) {
            findCueAtTime(cues, player.currentPosition + nextOffset)
        } else {
            null
        }
        _uiState.value = _uiState.value.copy(
            subtitleSyncOffsetMs = nextOffset,
            currentSubtitleText = updatedText
        )
    }

    fun resetSubtitleSyncOffset() {
        val cues = _uiState.value.activeWyzieCues
        val updatedText = if (cues.isNotEmpty()) {
            findCueAtTime(cues, player.currentPosition)
        } else {
            null
        }
        _uiState.value = _uiState.value.copy(
            subtitleSyncOffsetMs = 0L,
            currentSubtitleText = updatedText
        )
    }

    fun setSubtitleScaleFactor(scale: Float) {
        val saved = PlayerTrackManager.saveSubtitleScaleFactor(playerPrefs, scale)
        _uiState.value = _uiState.value.copy(subtitleScaleFactor = saved)
    }

    fun stepSubtitleScaleFactor(delta: Float) {
        val target = ((_uiState.value.subtitleScaleFactor + delta) * 100f).roundToInt() / 100f
        setSubtitleScaleFactor(target)
    }

    fun resetSubtitleScaleFactor() {
        setSubtitleScaleFactor(PlayerTrackManager.DEFAULT_SUBTITLE_SCALE)
    }

    fun selectSubtitleAppearancePreset(preset: SubtitleAppearancePreset) {
        val saved = PlayerTrackManager.saveSubtitleAppearancePreset(playerPrefs, preset)
        _uiState.value = _uiState.value.copy(subtitleAppearancePreset = saved)
    }

    fun adjustAudioSyncOffsetMs(deltaMs: Int) {
        val target = PlayerTrackManager.clampAudioSyncOffsetMs(_uiState.value.audioSyncOffsetMs + deltaMs)
        _uiState.value = _uiState.value.copy(audioSyncOffsetMs = target)
        PlaybackEngine.setAudioSyncOffsetMs(target)
    }

    fun resetAudioSyncOffset() {
        _uiState.value = _uiState.value.copy(audioSyncOffsetMs = 0)
        PlaybackEngine.setAudioSyncOffsetMs(0)
    }

    fun setTvAutoFrameRateEnabled(enabled: Boolean) {
        val saved = PlayerTrackManager.saveTvAutoFrameRateEnabled(playerPrefs, enabled)
        _uiState.value = _uiState.value.copy(tvAutoFrameRateEnabled = saved)
        PlaybackEngine.setTvAutoFrameRateEnabled(saved)
    }

    /**
     * Direct setter for system Media Volume clamped strictly to 0..100%.
     */
    fun setVolumePercent(targetPercent: Int, showHudBadge: Boolean = true) {
        if (_uiState.value.isTouchLocked) return
        val clamped = targetPercent.coerceIn(0, 100)
        volumeFloatAccumulator = clamped.toFloat()

        try {
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val systemRatio = clamped / 100f
            val newSystemVol = (systemRatio * maxVol).roundToInt().coerceIn(0, maxVol)
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newSystemVol, 0)
        } catch (_: Exception) {}

        _uiState.value = _uiState.value.copy(
            volumePercent = clamped,
            gestureVolume = if (showHudBadge) clamped else _uiState.value.gestureVolume,
            gestureBrightness = if (showHudBadge) null else _uiState.value.gestureBrightness,
            gestureSeekSeconds = if (showHudBadge) null else _uiState.value.gestureSeekSeconds
        )
        if (showHudBadge) {
            scheduleGestureFade()
        }
    }

    /**
     * Direct setter for Screen Brightness (1..100%).
     */
    fun setBrightnessPercent(targetPercent: Int, activity: Activity?, showHudBadge: Boolean = true) {
        if (_uiState.value.isTouchLocked) return
        val clamped = targetPercent.coerceIn(1, 100)
        brightnessFloatAccumulator = clamped.toFloat()
        val normalized = clamped / 100f

        activity?.window?.let { window ->
            val attributes = window.attributes
            attributes.screenBrightness = normalized
            window.attributes = attributes
        }

        _uiState.value = _uiState.value.copy(
            brightnessPercent = clamped,
            gestureBrightness = if (showHudBadge) normalized else _uiState.value.gestureBrightness,
            gestureVolume = if (showHudBadge) null else _uiState.value.gestureVolume,
            gestureSeekSeconds = if (showHudBadge) null else _uiState.value.gestureSeekSeconds
        )
        if (showHudBadge) {
            scheduleGestureFade()
        }
    }

    // Smooth vertical swipe gesture handlers
    fun onBrightnessSwipe(deltaNormalized: Float, activity: Activity?) {
        if (_uiState.value.isTouchLocked) return
        brightnessFloatAccumulator = (brightnessFloatAccumulator + deltaNormalized * 120f).coerceIn(1f, 100f)
        setBrightnessPercent(brightnessFloatAccumulator.roundToInt(), activity, showHudBadge = true)
    }

    fun onVolumeSwipeRatio(deltaNormalized: Float) {
        if (_uiState.value.isTouchLocked) return
        volumeFloatAccumulator = (volumeFloatAccumulator + deltaNormalized * 120f).coerceIn(0f, 100f)
        setVolumePercent(volumeFloatAccumulator.roundToInt(), showHudBadge = true)
    }

    fun onVolumeSwipe(deltaSteps: Int) {
        adjustVolumeBySteps(deltaSteps)
    }

    fun adjustVolumeBySteps(deltaSteps: Int) {
        if (_uiState.value.isTouchLocked) return
        val next = (_uiState.value.volumePercent + deltaSteps * 5).coerceIn(0, 100)
        setVolumePercent(next, showHudBadge = true)
    }

    fun onScrubSwipe(deltaSeconds: Long) {
        if (_uiState.value.isTouchLocked || _uiState.value.isLive) return
        val current = _uiState.value.gestureSeekSeconds ?: 0L
        val updated = current + deltaSeconds
        _uiState.value = _uiState.value.copy(gestureSeekSeconds = updated, gestureBrightness = null, gestureVolume = null)
        scheduleGestureFade()
    }

    fun onScrubComplete() {
        if (_uiState.value.isTouchLocked || _uiState.value.isLive) return
        val seekSec = _uiState.value.gestureSeekSeconds ?: return
        seekRelative(seekSec)
        _uiState.value = _uiState.value.copy(gestureSeekSeconds = null)
    }

    fun showControls() {
        _uiState.value = _uiState.value.copy(isControlsVisible = true)
        scheduleControlsFade()
    }

    fun hideControls() {
        controlsFadeJob?.cancel()
        _uiState.value = _uiState.value.copy(isControlsVisible = false)
    }

    fun resetControlsAutoHideTimer(timeoutMs: Long = 4500L) {
        if (_uiState.value.isControlsVisible) {
            scheduleControlsFade(timeoutMs)
        }
    }

    fun toggleControls() {
        if (_uiState.value.isControlsVisible) {
            hideControls()
        } else {
            showControls()
        }
    }

    fun playExplicit() {
        if (!player.isPlaying) {
            player.play()
        }
        showControls()
    }

    fun pauseExplicit() {
        pausePlayback()
        showControls()
    }

    fun toggleSubtitlesQuick(): Boolean {
        val state = _uiState.value
        if (state.isLive) return false
        val hasActiveOnline = state.activeWyzieOption != null || state.activeWyzieCues.isNotEmpty()
        val hasActiveEmbedded = state.subtitleTracks.any { it.isSelected }
        if (hasActiveOnline || hasActiveEmbedded) {
            selectSubtitleTrack(null)
            return true
        }
        val firstEmbedded = state.subtitleTracks.firstOrNull()
        if (firstEmbedded != null) {
            selectSubtitleTrack(firstEmbedded)
            return true
        }
        val preferredCode = state.lastSelectedSubtitleLanguageCode
        val group = state.wyzieLanguageGroups.firstOrNull {
            preferredCode != null && it.languageCode.equals(preferredCode, ignoreCase = true)
        } ?: state.wyzieLanguageGroups.firstOrNull()
        val option = group?.options?.firstOrNull()
        if (option != null) {
            applyOnlineSubtitleOption(option)
            return true
        }
        return false
    }

    fun stepNextMedia() {
        val state = _uiState.value
        if (state.isLive) {
            zapChannelOffset(+1)
            return
        }
        val current = state.currentStream ?: return
        if (current.streamType.equals("series", ignoreCase = true)) {
            val next = state.nextSeriesEpisodeStream ?: EpisodeResolver.resolveNextEpisode(current, seriesEpisodeQueue)
            val playlist = activePlaylistCache
            if (next != null && playlist != null) {
                playStream(next, playlist)
            }
        }
    }

    fun stepPreviousMedia() {
        val state = _uiState.value
        if (state.isLive) {
            zapChannelOffset(-1)
            return
        }
        val current = state.currentStream ?: return
        val playlist = activePlaylistCache ?: return
        if (current.streamType.equals("series", ignoreCase = true) && seriesEpisodeQueue.isNotEmpty()) {
            val idx = seriesEpisodeQueue.indexOfFirst { it.streamId == current.streamId }
            if (idx > 0) {
                playStream(seriesEpisodeQueue[idx - 1], playlist)
            }
        }
    }

    fun onTvNumericDigitPressed(digit: Int) {
        if (digit !in 0..9 || !_uiState.value.isLive) return
        val updated = (_numericChannelBuffer.value + digit.toString()).takeLast(4)
        _numericChannelBuffer.value = updated
        numericChannelJumpJob?.cancel()
        numericChannelJumpJob = viewModelScope.launch {
            delay(NUMERIC_JUMP_SETTLE_MS)
            commitNumericChannelJump()
        }
    }

    fun clearNumericChannelBuffer() {
        numericChannelJumpJob?.cancel()
        _numericChannelBuffer.value = ""
    }

    fun commitNumericChannelJump(): Boolean {
        numericChannelJumpJob?.cancel()
        val raw = _numericChannelBuffer.value
        _numericChannelBuffer.value = ""
        val number = raw.toIntOrNull() ?: return false
        if (number <= 0) return false
        val playlist = activePlaylistCache ?: return false
        val ring = _uiState.value.siblingChannels
            .ifEmpty { _tvBrowserState.value.channels }
        if (ring.isEmpty()) return false
        val target = ring.getOrNull(number - 1)
            ?: ring.firstOrNull { it.streamId == number.toLong() }
            ?: return false
        playStream(target, playlist)
        return true
    }

    fun loadTvDualRailBrowser(playlistId: Long, currentStream: StreamEntity? = _uiState.value.currentStream) {
        if (playlistId <= 0L) return
        val activeCategoryId = currentStream?.categoryId?.takeIf { it.isNotBlank() }
        val sortMode = _tvBrowserState.value.sortMode
        _tvBrowserState.value = _tvBrowserState.value.copy(
            selectedCategoryId = activeCategoryId ?: _tvBrowserState.value.selectedCategoryId,
            searchQuery = "",
            isLoadingChannels = true,
            focusedChannel = currentStream
        )
        tvBrowserCategoryLoadJob?.cancel()
        tvBrowserCategoryLoadJob = viewModelScope.launch {
            val rawCategories = runCatching {
                when (sortMode) {
                    TvBrowserSortMode.PROVIDER_ORDER ->
                        database.categoryDao().getCategoriesInProviderOrderOnce(playlistId, "LIVE")
                    TvBrowserSortMode.ALPHABETICAL ->
                        database.categoryDao().getCategoriesOnce(playlistId, "LIVE")
                }
            }.getOrDefault(emptyList())

            val pinnedCategories = if (activeCategoryId != null) {
                val activeCat = rawCategories.firstOrNull { it.categoryId == activeCategoryId }
                if (activeCat != null) {
                    listOf(activeCat) + rawCategories.filterNot { it.categoryId == activeCategoryId }
                } else {
                    rawCategories
                }
            } else {
                rawCategories
            }

            val resolvedCategoryId = activeCategoryId ?: pinnedCategories.firstOrNull()?.categoryId
            val channels = queryTvBrowserChannels(
                playlistId = playlistId,
                categoryId = resolvedCategoryId,
                sortMode = sortMode,
                searchQuery = "",
                pinCurrentStream = currentStream
            )
            _tvBrowserState.value = _tvBrowserState.value.copy(
                categories = pinnedCategories,
                selectedCategoryId = resolvedCategoryId,
                channels = channels,
                isLoadingChannels = false,
                focusedChannel = currentStream ?: channels.firstOrNull()
            )
            (currentStream ?: channels.firstOrNull())?.let { focused ->
                onTvBrowserChannelFocused(playlistId, focused)
            }
        }
    }

    fun onTvBrowserCategoryFocused(
        playlistId: Long,
        categoryId: String?,
        debounceMs: Long = 250L
    ) {
        if (playlistId <= 0L) return
        if (_tvBrowserState.value.selectedCategoryId == categoryId &&
            _tvBrowserState.value.searchQuery.isBlank() &&
            _tvBrowserState.value.channels.isNotEmpty()
        ) {
            return
        }
        tvBrowserCategoryLoadJob?.cancel()
        _tvBrowserState.value = _tvBrowserState.value.copy(
            selectedCategoryId = categoryId,
            searchQuery = "",
            isLoadingChannels = true
        )
        tvBrowserCategoryLoadJob = viewModelScope.launch {
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            val channels = queryTvBrowserChannels(
                playlistId = playlistId,
                categoryId = categoryId,
                sortMode = _tvBrowserState.value.sortMode,
                searchQuery = "",
                pinCurrentStream = _uiState.value.currentStream
            )
            _tvBrowserState.value = _tvBrowserState.value.copy(
                channels = channels,
                isLoadingChannels = false
            )
        }
    }

    fun toggleTvBrowserSortMode(playlistId: Long) {
        val nextSort = if (_tvBrowserState.value.sortMode == TvBrowserSortMode.PROVIDER_ORDER) {
            TvBrowserSortMode.ALPHABETICAL
        } else {
            TvBrowserSortMode.PROVIDER_ORDER
        }
        _tvBrowserState.value = _tvBrowserState.value.copy(sortMode = nextSort)
        loadTvDualRailBrowser(playlistId, _uiState.value.currentStream)
    }

    fun setTvBrowserSearchQuery(playlistId: Long, query: String) {
        val trimmed = query.trim()
        _tvBrowserState.value = _tvBrowserState.value.copy(
            searchQuery = query,
            isLoadingChannels = true
        )
        tvBrowserCategoryLoadJob?.cancel()
        tvBrowserCategoryLoadJob = viewModelScope.launch {
            if (trimmed.isNotEmpty()) {
                delay(200L)
            }
            val channels = queryTvBrowserChannels(
                playlistId = playlistId,
                categoryId = if (trimmed.isNotEmpty()) null else _tvBrowserState.value.selectedCategoryId,
                sortMode = _tvBrowserState.value.sortMode,
                searchQuery = trimmed,
                pinCurrentStream = if (trimmed.isEmpty()) _uiState.value.currentStream else null
            )
            _tvBrowserState.value = _tvBrowserState.value.copy(
                channels = channels,
                isLoadingChannels = false
            )
        }
    }

    fun onTvBrowserChannelFocused(playlistId: Long, channel: StreamEntity) {
        _tvBrowserState.value = _tvBrowserState.value.copy(focusedChannel = channel)
        tvBrowserEpgJob?.cancel()
        tvBrowserEpgJob = viewModelScope.launch {
            val nowSec = System.currentTimeMillis() / 1000L
            val programs = runCatching {
                database.epgDao().getNowAndNextProgramsOnce(playlistId, channel.streamId, nowSec)
            }.getOrDefault(emptyList())
            if (_tvBrowserState.value.focusedChannel?.streamId == channel.streamId) {
                _tvBrowserState.value = _tvBrowserState.value.copy(
                    focusedChannelNowProgram = programs.getOrNull(0),
                    focusedChannelNextProgram = programs.getOrNull(1)
                )
            }
        }
    }

    private suspend fun queryTvBrowserChannels(
        playlistId: Long,
        categoryId: String?,
        sortMode: TvBrowserSortMode,
        searchQuery: String,
        pinCurrentStream: StreamEntity?
    ): List<StreamEntity> {
        val raw = runCatching {
            if (searchQuery.isNotBlank()) {
                database.streamDao().searchLiveChannelsOnce(
                    playlistId = playlistId,
                    query = searchQuery,
                    categoryId = categoryId,
                    limit = 200
                )
            } else {
                when (sortMode) {
                    TvBrowserSortMode.PROVIDER_ORDER ->
                        database.streamDao().getLiveChannelsByCategoryProviderOrder(
                            playlistId = playlistId,
                            categoryId = categoryId,
                            limit = 200
                        )
                    TvBrowserSortMode.ALPHABETICAL ->
                        database.streamDao().getLiveChannelsByCategoryAlphabetical(
                            playlistId = playlistId,
                            categoryId = categoryId,
                            limit = 200
                        )
                }
            }
        }.getOrDefault(emptyList())

        val fallback = if (raw.isEmpty() && searchQuery.isBlank()) {
            _uiState.value.siblingChannels
        } else {
            raw
        }

        return if (pinCurrentStream != null &&
            (categoryId == null || pinCurrentStream.categoryId == categoryId)
        ) {
            val match = fallback.firstOrNull { it.streamId == pinCurrentStream.streamId }
            if (match != null) {
                listOf(match) + fallback.filterNot { it.streamId == pinCurrentStream.streamId }
            } else if (pinCurrentStream.categoryId == categoryId) {
                listOf(pinCurrentStream) + fallback
            } else {
                fallback
            }
        } else {
            fallback
        }
    }

    fun isCurrentStreamSportsChannel(): Boolean {
        val state = _uiState.value
        val stream = state.currentStream ?: return false
        if (!state.isLive) return false
        val categoryName = _tvBrowserState.value.categories
            .firstOrNull { it.categoryId == stream.categoryId }
            ?.categoryName
            .orEmpty()
        return isSportsLiveChannel(stream.name, categoryName)
    }

    private fun scheduleControlsFade(timeoutMs: Long = 4500L) {
        controlsFadeJob?.cancel()
        controlsFadeJob = viewModelScope.launch {
            delay(timeoutMs)
            if (_uiState.value.isPlaying && !_uiState.value.isChannelZapperOpen && !isOverlayDrawerOpen) {
                _uiState.value = _uiState.value.copy(isControlsVisible = false)
            }
        }
    }

    private fun scheduleGestureFade() {
        gestureFadeJob?.cancel()
        gestureFadeJob = viewModelScope.launch {
            delay(1300)
            _uiState.value = _uiState.value.copy(
                gestureBrightness = null,
                gestureVolume = null,
                gestureSeekSeconds = null
            )
        }
    }

    private fun extractTracks(tracks: Tracks) {
        val audioCandidates = mutableListOf<AudioTrackCandidate>()
        val subtitleList = mutableListOf<TrackItem>()
        var vCodec = ""
        var aCodec = ""
        var fps = ""

        for (gIndex in 0 until tracks.groups.size) {
            val group = tracks.groups[gIndex]
            if (group.type == C.TRACK_TYPE_VIDEO) {
                for (tIndex in 0 until group.length) {
                    if (group.isTrackSelected(tIndex)) {
                        val format = group.getTrackFormat(tIndex)
                        vCodec = formatMimeToCodecBadge(format.sampleMimeType)
                        if (format.frameRate > 0) {
                            fps = "${format.frameRate.toInt()} FPS"
                        }
                    }
                }
            } else if (group.type == C.TRACK_TYPE_AUDIO) {
                for (tIndex in 0 until group.length) {
                    val format = group.getTrackFormat(tIndex)
                    val displayLang = PlayerTrackManager.formatTrackLanguageDisplay(format.language)
                    val lang = PlayerTrackManager.normalizeLanguageCode(format.language) ?: displayLang
                    val codecTag = formatMimeToCodecBadge(format.sampleMimeType)
                    val isSupported = group.isTrackSupported(tIndex)
                    val isSelected = group.isTrackSelected(tIndex)
                    if (isSelected && isSupported) {
                        aCodec = codecTag
                    }
                    val channelsLabel = if (format.channelCount >= 6) "5.1ch" else if (format.channelCount == 2) "Stereo" else ""
                    val rawLabel = format.label?.trim()?.takeIf {
                        it.isNotEmpty() &&
                            !it.equals("und", ignoreCase = true) &&
                            !it.equals("unknown", ignoreCase = true)
                    }
                    val label = buildString {
                        append(rawLabel ?: "Audio ${audioCandidates.size + 1}")
                        append(" ($displayLang")
                        if (codecTag.isNotEmpty()) append(" • $codecTag")
                        if (channelsLabel.isNotEmpty()) append(" $channelsLabel")
                        append(")")
                    }
                    audioCandidates.add(
                        AudioTrackCandidate(
                            id = format.id ?: "$gIndex-$tIndex",
                            label = label,
                            language = lang,
                            sampleMimeType = format.sampleMimeType,
                            channelCount = format.channelCount,
                            isSupported = isSupported,
                            isSelected = isSelected,
                            groupIndex = gIndex,
                            trackIndex = tIndex,
                            mediaTrackGroup = group.mediaTrackGroup
                        )
                    )
                }
            } else if (group.type == C.TRACK_TYPE_TEXT) {
                val streamLangHint = WyzieSubtitleService.extractMediaHints(
                    _uiState.value.currentStream?.name.orEmpty()
                ).detectedLanguageTag?.let { tag ->
                    PlayerTrackManager.formatTrackLanguageDisplay(tag)
                        .takeIf { it != PlayerTrackManager.UNKNOWN_LANGUAGE_LABEL }
                }
                for (tIndex in 0 until group.length) {
                    if (!group.isTrackSupported(tIndex)) continue
                    val format = group.getTrackFormat(tIndex)
                    val displayLang = PlayerTrackManager.formatTrackLanguageDisplay(format.language)
                    val lang = PlayerTrackManager.normalizeLanguageCode(format.language) ?: displayLang
                    val rawLabel = format.label?.trim()?.takeIf {
                        it.isNotEmpty() &&
                            !it.equals("und", ignoreCase = true) &&
                            !it.equals("unknown", ignoreCase = true)
                    }
                    val displayQualifier = if (displayLang == PlayerTrackManager.UNKNOWN_LANGUAGE_LABEL && streamLangHint != null) {
                        "Likely $streamLangHint"
                    } else {
                        displayLang
                    }
                    val label = rawLabel ?: "Subtitle ${subtitleList.size + 1} ($displayQualifier)"
                    subtitleList.add(
                        TrackItem(
                            id = format.id ?: "$gIndex-$tIndex",
                            name = label,
                            language = lang,
                            isSelected = group.isTrackSelected(tIndex),
                            groupIndex = gIndex,
                            trackIndex = tIndex,
                            mediaTrackGroup = group.mediaTrackGroup,
                            isSupported = true
                        )
                    )
                }
            }
        }

        val filteredAudio = PlayerTrackManager.filterSupportedAudioTracks(
            candidates = audioCandidates,
            preferredAudioLanguage = _uiState.value.preferredAudioLanguageCode
        )
        val hasSelectedSupportedAudio = filteredAudio.supportedTracks.any { it.isSelected }
        val fallbackSupportedAudio = if (!hasSelectedSupportedAudio) filteredAudio.preferredTrack else null
        if (fallbackSupportedAudio?.mediaTrackGroup != null) {
            runCatching {
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setOverrideForType(
                        TrackSelectionOverride(
                            fallbackSupportedAudio.mediaTrackGroup,
                            fallbackSupportedAudio.trackIndex
                        )
                    )
                    .build()
            }
            if (aCodec.isEmpty()) {
                aCodec = formatMimeToCodecBadge(fallbackSupportedAudio.sampleMimeType)
            }
        }

        val audioList = filteredAudio.supportedTracks.map { candidate ->
            TrackItem(
                id = candidate.id,
                name = candidate.label,
                language = candidate.language,
                isSelected = candidate.isSelected || (fallbackSupportedAudio?.id == candidate.id),
                groupIndex = candidate.groupIndex,
                trackIndex = candidate.trackIndex,
                mediaTrackGroup = candidate.mediaTrackGroup,
                isSupported = true
            )
        }

        _uiState.value = _uiState.value.copy(
            audioTracks = audioList,
            subtitleTracks = subtitleList,
            videoCodecLabel = vCodec,
            audioCodecLabel = aCodec,
            fpsLabel = fps,
            unsupportedAudioNotice = filteredAudio.unsupportedCodecNotice
        )
    }

    internal fun formatMimeToCodecBadge(mime: String?): String {
        if (mime == null) return ""
        return when {
            mime.contains("hevc", true) || mime.contains("h265", true) -> "HEVC"
            mime.contains("avc", true) || mime.contains("h264", true) -> "H.264"
            mime.contains("av01", true) -> "AV1"
            mime.contains("vp9", true) -> "VP9"
            mime.contains("eac3", true) -> "EAC3+"
            mime.contains("ac-4", true) || mime.contains("ac4", true) -> "AC4"
            mime.contains("ac3", true) -> "AC3"
            mime.contains("dts", true) -> "DTS"
            mime.contains("aac", true) || mime.contains("mp4a", true) -> "AAC"
            mime.contains("mp3", true) -> "MP3"
            mime.contains("opus", true) -> "OPUS"
            else -> mime.substringAfterLast("/").uppercase()
        }
    }

    private fun findCueAtTime(cues: List<SubtitleCue>, positionMs: Long): String? {
        if (cues.isEmpty() || positionMs < 0L) return null
        var low = 0
        var high = cues.lastIndex
        while (low <= high) {
            val mid = (low + high) ushr 1
            val cue = cues[mid]
            when {
                positionMs < cue.startTimeMs -> high = mid - 1
                positionMs > cue.endTimeMs -> low = mid + 1
                else -> return cue.text
            }
        }
        return null
    }

    /**
     * Applies a 250ms playback progress sample strictly to [playbackProgress] without emitting
     * a new copy of the coarse [uiState] flow, eliminating 4 Hz root recompositions in MainActivity.
     * Coarse [uiState] is only touched when subtitle cue text actually transitions.
     */
    internal fun applyPlaybackProgressTick(
        positionMs: Long,
        durationMs: Long,
        bufferedPositionMs: Long = 0L
    ) {
        val safePos = positionMs.coerceAtLeast(0L)
        val prevProgress = _playbackProgress.value
        val state = _uiState.value
        val safeDur = if (durationMs > 0L && durationMs != C.TIME_UNSET) {
            durationMs
        } else {
            prevProgress.durationMs.takeIf { it > 0L } ?: state.durationMs
        }
        val safeBuf = bufferedPositionMs.coerceAtLeast(0L)
        if (prevProgress.currentPositionMs != safePos ||
            prevProgress.durationMs != safeDur ||
            prevProgress.bufferedPositionMs != safeBuf
        ) {
            _playbackProgress.value = PlaybackProgressState(
                currentPositionMs = safePos,
                durationMs = safeDur,
                bufferedPositionMs = safeBuf
            )
        }
        val activeCueText = if (state.activeWyzieCues.isNotEmpty() && !state.isLive) {
            findCueAtTime(state.activeWyzieCues, safePos + state.subtitleSyncOffsetMs)
        } else {
            null
        }
        if (state.currentSubtitleText != activeCueText) {
            _uiState.value = state.copy(currentSubtitleText = activeCueText)
        }
        if (!state.isLive && safeDur > 0L) {
            evaluateSeriesUpNextTrigger(safePos, safeDur)
            val currentStream = state.currentStream
            if (currentStream != null &&
                !currentStream.streamType.equals("series", ignoreCase = true) &&
                !hasMarkedCurrentMovieCompleted &&
                safePos.toDouble() / safeDur.toDouble() >= MOVIE_COMPLETION_THRESHOLD_RATIO
            ) {
                markCurrentMovieCompleted(currentStream, safeDur)
            }
        }
    }

    private fun stopProgressTracking() {
        progressTrackingJob?.cancel()
        progressTrackingJob = null
    }

    private fun startProgressTracking() {
        if (progressTrackingJob?.isActive == true) return
        progressTrackingJob = viewModelScope.launch {
            var tickCount = 0
            while (isActive && player.isPlaying) {
                val pos = player.currentPosition
                val rawDur = player.duration
                val dur = if (rawDur > 0 && rawDur != C.TIME_UNSET) {
                    rawDur
                } else {
                    _playbackProgress.value.durationMs.takeIf { it > 0L } ?: _uiState.value.durationMs
                }
                val buf = player.bufferedPosition.coerceAtLeast(0L)
                applyPlaybackProgressTick(positionMs = pos, durationMs = dur, bufferedPositionMs = buf)
                tickCount++
                val state = _uiState.value
                if (tickCount % 20 == 0 && !state.isLive && !hasMarkedCurrentMovieCompleted) {
                    state.currentStream?.let { s ->
                        val isSeries = s.streamType.equals("series", ignoreCase = true)
                        if (isSeries) {
                            repository.saveEpisodePositionMs(s.playlistId, s.streamId, pos, dur)
                            val parsed = EpisodeResolver.parseEpisode(s)
                            if (parsed.seasonNumber > 0 && parsed.episodeNumber > 0) {
                                repository.saveEpisodeResume(
                                    playlistId = s.playlistId,
                                    showTitleKey = resolveSeriesTitleKey(s),
                                    seasonNumber = parsed.seasonNumber,
                                    episodeNumber = parsed.episodeNumber,
                                    episodeId = s.streamId,
                                    positionMs = pos,
                                    durationMs = dur
                                )
                            }
                        }
                        repository.savePlaybackProgressTick(
                            playlistId = s.playlistId,
                            streamId = s.streamId,
                            streamType = s.streamType,
                            positionMs = pos,
                            durationMs = dur
                        )
                    }
                }
                delay(250)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        endTemporarySpeedBoost()
        PlaybackResourceGovernor.setPlaybackActive(false)
        stopProgressTracking()
        controlsFadeJob?.cancel()
        gestureFadeJob?.cancel()
        sleepTimerJob?.cancel()
        subtitleSearchJob?.cancel()
        subtitleDownloadJob?.cancel()
        subtitleBannerFadeJob?.cancel()
        subtitlePromptCountdownJob?.cancel()
        liveAutoReconnectJob?.cancel()
        qualityFallbackNoticeFadeJob?.cancel()
        metadataLoadJob?.cancel()
        nextEpisodeResolveJob?.cancel()
        nextEpisodeCountdownJob?.cancel()
        tvBrowserCategoryLoadJob?.cancel()
        tvBrowserEpgJob?.cancel()
        numericChannelJumpJob?.cancel()
        liveSessionController.reset()
        player.removeListener(playerListener)
        val isTvEdition = EditionResolver.resolveEdition(getApplication()) == SetPlayEdition.TV
        if (isTvEdition || !PlaybackService.isRunning()) {
            PlaybackEngine.releasePlayer()
        }
    }

    companion object {
        internal const val SUBTITLE_PREFS_NAME = "setplay_subtitle_prefs"
        internal const val KEY_LAST_SUBTITLE_LANG = "last_selected_subtitle_lang"
        internal const val SUBTITLE_PROMPT_AUTO_HIDE_SECONDS = 12
        internal const val PLAYER_PREFS_NAME = "setplay_player_prefs"
        internal const val KEY_BACKGROUND_LIVE_AUDIO_ENABLED = "background_live_audio_enabled"
        internal const val MOVIE_COMPLETION_THRESHOLD_RATIO = 0.95
        internal const val NUMERIC_JUMP_SETTLE_MS = 1500L

        private val SPORTS_CHANNEL_REGEX = Regex(
            """(?i)\b(sport|sports|bein|espn|dazn|ssc|alkass|sky\s*sport|tnt\s*sport|bt\s*sport|eurosport|fox\s*sport|cbs\s*sport|nbc\s*sport|supersport|canal\+?\s*sport|rmc\s*sport|sportklub|arena\s*sport|movistar\s*(liga|deportes)|football|soccer|premier\s*league|champions|laliga|bundesliga|serie\s*a|nba|nfl|ufc|f1|formula\s*1|tennis|golf|cricket|match\s*tv)\b|(رياض|سبورت|الكأس|الكاس|بين\s*سبورت)"""
        )

        fun isSportsLiveChannel(channelName: String, categoryName: String = ""): Boolean {
            return SPORTS_CHANNEL_REGEX.containsMatchIn(channelName) ||
                (categoryName.isNotBlank() && SPORTS_CHANNEL_REGEX.containsMatchIn(categoryName))
        }
    }
}

