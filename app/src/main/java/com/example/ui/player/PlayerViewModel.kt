package com.example.ui.player

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.media.audiofx.LoudnessEnhancer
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
import com.example.data.model.EpgProgramEntity
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.remote.ResolvedMediaQuery
import com.example.data.remote.SubtitleCue
import com.example.data.remote.WyzieLanguageGroup
import com.example.data.remote.WyzieSubtitleOption
import com.example.data.remote.WyzieSubtitleService
import com.example.data.remote.XtreamClient
import com.example.data.repository.IptvRepository
import com.example.data.sync.PlaybackResourceGovernor
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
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
    val trackIndex: Int
)

data class PlaybackProgressState(
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L
)

data class PlayerUiState(
    val currentStream: StreamEntity? = null,
    val previousStream: StreamEntity? = null,
    val siblingChannels: List<StreamEntity> = emptyList(),
    val alternateQualityFeeds: List<StreamEntity> = emptyList(),
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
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
    // VLC & MX Player Pro states
    val volumePercent: Int = 75,         // 0..200 (101..200 uses LoudnessEnhancer Audio Boost)
    val brightnessPercent: Int = 65,     // 1..100
    val videoZoomScale: Float = 1.0f,    // 1.0f..3.0f pinch-to-zoom
    val videoPanOffsetX: Float = 0f,
    val videoPanOffsetY: Float = 0f,
    val isLandscapeLocked: Boolean = false,
    // Gesture HUD overlay states
    val gestureBrightness: Float? = null, // 0..1
    val gestureVolume: Int? = null,       // 0..200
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
    val showSubtitleLanguagePrompt: Boolean = false,
    val subtitlePromptRemainingSeconds: Int = 12,
    val lastSelectedSubtitleLanguageCode: String? = null,
    val pendingPreferredSubtitleLanguageCode: String? = null,
    val subtitleActivationBannerMessage: String? = null,
    // 15-Minute Halftime Explorer Timer
    val halftimeTimerRemainingSeconds: Int? = null,
    val halftimeSavedStream: StreamEntity? = null,
    val halftimeSavedPlaylist: PlaylistEntity? = null,
    val showHalftimeReturnPrompt: Boolean = false,
    // 3-Stage ExoPlayer Auto-Reconnect & Quality-Tier Step-Down
    val reconnectStage: Int = 0,
    val qualityFallbackNotice: String? = null,
    // Series 90% "Up Next" 10-Second Countdown & Auto-Play
    val nextSeriesEpisodeStream: StreamEntity? = null,
    val showNextEpisodePrompt: Boolean = false,
    val nextEpisodeCountdownSec: Int = 10
)

@OptIn(UnstableApi::class)
class PlayerViewModel(application: Application) : AndroidViewModel(application) {
    private val database = StreamVaultDatabase.getInstance(application)
    val repository = IptvRepository.getInstance(application)
    private val wyzieSubtitleService = WyzieSubtitleService(IptvRepository.playbackOkHttpClient)
    private val subtitlePrefs = application.getSharedPreferences(SUBTITLE_PREFS_NAME, Context.MODE_PRIVATE)

    private val audioManager = application.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var activePlaylistCache: PlaylistEntity? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var volumeFloatAccumulator: Float = 75f
    private var brightnessFloatAccumulator: Float = 65f
    private var subtitleSearchJob: Job? = null
    private var subtitleDownloadJob: Job? = null
    private var subtitleBannerFadeJob: Job? = null
    private var subtitlePromptCountdownJob: Job? = null
    private var liveAutoReconnectJob: Job? = null
    private var qualityFallbackNoticeFadeJob: Job? = null
    private var nextEpisodeCountdownJob: Job? = null
    private var halftimeTimerJob: Job? = null
    private var hasAutoRetriedCurrentLiveStream: Boolean = false
    private val triedFallbackStreamIds = mutableSetOf<Long>()
    private var seriesEpisodeQueue: List<StreamEntity> = emptyList()
    private var dismissedUpNextForStreamId: Long? = null

    val player: ExoPlayer by lazy {
        val okHttpDataSourceFactory = OkHttpDataSource.Factory(IptvRepository.playbackOkHttpClient)
            .setUserAgent("SetPlay-IPTV/3.0")

        val dataSourceFactory = DefaultDataSource.Factory(application, okHttpDataSourceFactory)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

        val renderersFactory = DefaultRenderersFactory(application)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            .setEnableDecoderFallback(true)

        val activityManager = application.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isTvOrLowRam = EditionResolver.resolveEdition(application) == SetPlayEdition.TV ||
            activityManager?.isLowRamDevice == true

        val loadControl = if (isTvOrLowRam) {
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 10_000,
                    /* maxBufferMs = */ 25_000,
                    /* bufferForPlaybackMs = */ 1_500,
                    /* bufferForPlaybackAfterRebufferMs = */ 3_000
                )
                .setTargetBufferBytes(24 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build()
        } else {
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 15_000,
                    /* maxBufferMs = */ 45_000,
                    /* bufferForPlaybackMs = */ 1_500,
                    /* bufferForPlaybackAfterRebufferMs = */ 3_000
                )
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        ExoPlayer.Builder(application, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(10000)
            .setSeekForwardIncrementMs(10000)
            .build().apply {
                playWhenReady = true
                addListener(playerListener)
            }
    }

    fun pausePlayback() {
        val state = _uiState.value
        if (state.currentStream != null && state.isPlaying) {
            player.pause()
        }
        flushCurrentPlaybackProgressToStorage(state)
    }

    private fun flushCurrentPlaybackProgressToStorage(state: PlayerUiState = _uiState.value) {
        val stream = state.currentStream ?: return
        if (state.isLive) return
        val pos = _playbackProgress.value.currentPositionMs
            .takeIf { it > 0L }
            ?: state.currentPositionMs
        val dur = _playbackProgress.value.durationMs
            .takeIf { it > 0L }
            ?: state.durationMs
        if (pos <= 0L) return
        if (stream.streamType.equals("series", ignoreCase = true)) {
            repository.saveEpisodePositionMs(stream.playlistId, stream.streamId, pos, dur)
        }
        viewModelScope.launch {
            repository.savePlaybackProgressTick(
                playlistId = stream.playlistId,
                streamId = stream.streamId,
                streamType = stream.streamType,
                positionMs = pos,
                durationMs = dur
            )
            if (stream.id > 0L) {
                repository.updatePlaybackPosition(stream.id, pos)
            }
        }
    }

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _playbackProgress = MutableStateFlow(PlaybackProgressState())
    val playbackProgress: StateFlow<PlaybackProgressState> = _playbackProgress.asStateFlow()

    private val _zapperChannelList = MutableStateFlow<List<StreamEntity>>(emptyList())
    val zapperChannelList: StateFlow<List<StreamEntity>> = _zapperChannelList.asStateFlow()

    private var progressTrackingJob: Job? = null
    private var controlsFadeJob: Job? = null
    private var gestureFadeJob: Job? = null
    private var sleepTimerJob: Job? = null

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            PlaybackResourceGovernor.setPlaybackActive(isPlaying)
            _uiState.value = _uiState.value.copy(isPlaying = isPlaying)
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            setupAudioBoostEnhancer(audioSessionId)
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
                    if (player.audioSessionId != C.AUDIO_SESSION_ID_UNSET) {
                        setupAudioBoostEnhancer(player.audioSessionId)
                    }
                }
                Player.STATE_ENDED -> {
                    _uiState.value = _uiState.value.copy(isPlaying = false, isBuffering = false)
                }
                Player.STATE_IDLE -> {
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
            handlePlayerErrorRecovery(error.localizedMessage ?: "Tap Retry to reconnect")
        }
    }

    internal fun buildMediaItemForStream(
        stream: StreamEntity,
        playlist: PlaylistEntity,
        catchupStartEpoch: Long? = null,
        catchupDurationMin: Int? = null
    ): Pair<MediaItem, Boolean> {
        val streamUrl = if (catchupStartEpoch != null && catchupDurationMin != null) {
            XtreamClient.buildCatchupUrl(
                serverUrl = playlist.serverUrl,
                username = playlist.username,
                password = playlist.password,
                streamId = stream.streamId,
                startEpochSeconds = catchupStartEpoch,
                durationMinutes = catchupDurationMin
            )
        } else {
            XtreamClient.buildStreamUrl(
                serverUrl = playlist.serverUrl,
                username = playlist.username,
                password = playlist.password,
                streamType = stream.streamType,
                streamId = stream.streamId,
                containerExtension = stream.containerExtension
            )
        }
        val isLiveStream = stream.streamType.equals("live", ignoreCase = true) && catchupStartEpoch == null
        val mediaItemBuilder = MediaItem.Builder()
            .setUri(Uri.parse(streamUrl))
            .setMediaId("${stream.id}_${stream.streamId}")

        if (isLiveStream) {
            val targetOffsetMs = when (_uiState.value.bufferProfile) {
                BufferProfile.FAST_ZAP -> 1_500L
                BufferProfile.BALANCED -> 5_000L
                BufferProfile.STABLE_4K -> 15_000L
            }
            mediaItemBuilder.setLiveConfiguration(
                MediaItem.LiveConfiguration.Builder()
                    .setTargetOffsetMs(targetOffsetMs)
                    .setMinPlaybackSpeed(0.97f)
                    .setMaxPlaybackSpeed(1.03f)
                    .build()
            )
        }
        return mediaItemBuilder.build() to isLiveStream
    }

    /**
     * 3-Stage Auto-Recovery State Machine for ExoPlayer `PlaybackException`:
     * - Stage 1 (800ms Immediate Re-Arm): `reconnectStage = 1`, wait 800ms, `player.prepare(); player.play()`.
     * - Stage 2 (1800ms Fresh Session & Header Rebuild): `reconnectStage = 2`, wait 1800ms, rebuild `MediaItem` from `currentStream` and `activePlaylist`, `player.setMediaItem(mediaItem); player.prepare(); player.play()`.
     * - Stage 3 (Automatic Quality-Tier Step-Down: `4K UHD` -> `1080p FHD` -> `HD` -> `SD`): switch seamlessly to the next lower-tier feed in `alternateQualityFeeds` without closing `PlayerScreen`, setting `qualityFallbackNotice`.
     * - Only surfaces a user-facing `error` banner if all 3 stages (and available alternate feeds) fail.
     */
    internal fun handlePlayerErrorRecovery(
        errorReason: String = "Tap Retry to reconnect",
        skipDelaysForTesting: Boolean = false
    ) {
        val state = _uiState.value
        val current = state.currentStream
        val playlist = activePlaylistCache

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
                _uiState.value = state.copy(
                    reconnectStage = 2,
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
                        delay(1800L)
                        rebuildBlock()
                    }
                }
            }
            else -> {
                // Stage 3: Automatic Quality-Tier Step-Down (4K UHD -> 1080p FHD -> HD -> SD)
                val feeds = state.alternateQualityFeeds
                if (current != null && feeds.size > 1) {
                    triedFallbackStreamIds.add(current.streamId)
                    val currentIdx = feeds.indexOfFirst { it.streamId == current.streamId }
                    val afterCurrent = if (currentIdx >= 0 && currentIdx + 1 < feeds.size) {
                        feeds.subList(currentIdx + 1, feeds.size).firstOrNull { it.streamId !in triedFallbackStreamIds }
                    } else {
                        null
                    }
                    val fallbackFeed = afterCurrent ?: feeds.firstOrNull {
                        it.streamId != current.streamId && it.streamId !in triedFallbackStreamIds
                    }

                    if (fallbackFeed != null) {
                        triedFallbackStreamIds.add(fallbackFeed.streamId)
                        val badge = com.example.util.StreamMetadataParser.extractCompactQualityBadge(fallbackFeed.name)
                            ?: "Backup Feed"
                        val notice = "⚡ Quality adjusted to $badge for stream stability"
                        val resolvedPlaylist = playlist ?: PlaylistEntity(
                            id = fallbackFeed.playlistId,
                            name = "Active Vault",
                            serverUrl = "http://localhost",
                            username = "user",
                            password = "pass",
                            isActive = true
                        )
                        val (fallbackMediaItem, isLiveFallback) = buildMediaItemForStream(fallbackFeed, resolvedPlaylist)
                        _uiState.value = state.copy(
                            currentStream = fallbackFeed,
                            previousStream = current,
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
                        return
                    }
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
        val savedSubLang = subtitlePrefs.getString(KEY_LAST_SUBTITLE_LANG, null)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        if (savedSubLang != null) {
            _uiState.value = _uiState.value.copy(lastSelectedSubtitleLanguageCode = savedSubLang)
        }
        syncInitialSystemVolume()
        startProgressTracking()
    }

    private fun saveLastSelectedSubtitleLanguage(languageCode: String?) {
        val normalized = languageCode?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return
        subtitlePrefs.edit().putString(KEY_LAST_SUBTITLE_LANG, normalized).apply()
        _uiState.value = _uiState.value.copy(lastSelectedSubtitleLanguageCode = normalized)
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

    private fun setupAudioBoostEnhancer(audioSessionId: Int) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId <= 0) return
        try {
            loudnessEnhancer?.release()
            loudnessEnhancer = LoudnessEnhancer(audioSessionId).apply {
                val boostPercent = (_uiState.value.volumePercent - 100).coerceAtLeast(0)
                if (boostPercent > 0) {
                    setTargetGain(boostPercent * 12) // up to +1200 mB (+12 dB) at 200%
                    enabled = true
                } else {
                    setTargetGain(0)
                    enabled = false
                }
            }
        } catch (_: Exception) {}
    }

    fun playStream(
        stream: StreamEntity,
        playlist: PlaylistEntity,
        catchupStartEpoch: Long? = null,
        catchupDurationMin: Int? = null
    ) {
        flushCurrentPlaybackProgressToStorage(_uiState.value)
        activePlaylistCache = playlist
        hasAutoRetriedCurrentLiveStream = false
        liveAutoReconnectJob?.cancel()
        val previous = _uiState.value.currentStream?.takeIf { it.id != stream.id } ?: _uiState.value.previousStream

        val streamUrl = if (catchupStartEpoch != null && catchupDurationMin != null) {
            XtreamClient.buildCatchupUrl(
                serverUrl = playlist.serverUrl,
                username = playlist.username,
                password = playlist.password,
                streamId = stream.streamId,
                startEpochSeconds = catchupStartEpoch,
                durationMinutes = catchupDurationMin
            )
        } else {
            XtreamClient.buildStreamUrl(
                serverUrl = playlist.serverUrl,
                username = playlist.username,
                password = playlist.password,
                streamType = stream.streamType,
                streamId = stream.streamId,
                containerExtension = stream.containerExtension
            )
        }

        val isLiveStream = stream.streamType.equals("live", ignoreCase = true) && catchupStartEpoch == null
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

        // Reset playback speed to 1.0x when switching to a Live TV stream
        if (isLiveStream && _uiState.value.playbackSpeed != 1.0f) {
            player.playbackParameters = PlaybackParameters(1.0f)
        }

        val mediaItemBuilder = MediaItem.Builder()
            .setUri(Uri.parse(streamUrl))
            .setMediaId("${stream.id}_${stream.streamId}")

        if (isLiveStream) {
            val targetOffsetMs = when (_uiState.value.bufferProfile) {
                BufferProfile.FAST_ZAP -> 1_500L
                BufferProfile.BALANCED -> 5_000L
                BufferProfile.STABLE_4K -> 15_000L
            }
            mediaItemBuilder.setLiveConfiguration(
                MediaItem.LiveConfiguration.Builder()
                    .setTargetOffsetMs(targetOffsetMs)
                    .setMinPlaybackSpeed(0.97f)
                    .setMaxPlaybackSpeed(1.03f)
                    .build()
            )
        }

        val isReturningToHalftimeStream = _uiState.value.halftimeSavedStream?.streamId == stream.streamId
        subtitleBannerFadeJob?.cancel()
        subtitlePromptCountdownJob?.cancel()
        qualityFallbackNoticeFadeJob?.cancel()
        nextEpisodeCountdownJob?.cancel()
        triedFallbackStreamIds.clear()
        if (dismissedUpNextForStreamId != stream.streamId) {
            dismissedUpNextForStreamId = null
        }
        val initialPosMs = if (!isLiveStream && resolvedResumePositionMs > 5000L) resolvedResumePositionMs else 0L
        _playbackProgress.value = PlaybackProgressState(
            currentPositionMs = initialPosMs,
            durationMs = resolvedDurationMs,
            bufferedPositionMs = 0L
        )
        _uiState.value = _uiState.value.copy(
            currentStream = effectiveStream,
            previousStream = previous,
            isLive = isLiveStream,
            alternateQualityFeeds = if (isLiveStream) listOf(effectiveStream) else emptyList(),
            currentPositionMs = initialPosMs,
            durationMs = resolvedDurationMs,
            playbackSpeed = if (isLiveStream) 1.0f else _uiState.value.playbackSpeed,
            error = null,
            reconnectStage = 0,
            qualityFallbackNotice = null,
            nextSeriesEpisodeStream = if (isSeriesStream) findNextEpisodeInMemoryQueue(effectiveStream) else null,
            showNextEpisodePrompt = false,
            nextEpisodeCountdownSec = 10,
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
            showSubtitleLanguagePrompt = !isLiveStream,
            subtitlePromptRemainingSeconds = SUBTITLE_PROMPT_AUTO_HIDE_SECONDS,
            lastSelectedSubtitleLanguageCode = _uiState.value.lastSelectedSubtitleLanguageCode
                ?: subtitlePrefs.getString(KEY_LAST_SUBTITLE_LANG, null)?.trim()?.takeIf { it.isNotEmpty() },
            pendingPreferredSubtitleLanguageCode = null,
            subtitleActivationBannerMessage = null,
            showHalftimeReturnPrompt = if (isReturningToHalftimeStream) false else _uiState.value.showHalftimeReturnPrompt
        )
        if (isLiveStream) {
            _zapperChannelList.value = listOf(effectiveStream)
        } else {
            _zapperChannelList.value = emptyList()
            startSubtitleLanguagePromptCountdown()
            if (isSeriesStream) {
                viewModelScope.launch {
                    val resolvedNext = resolveNextEpisodeForCurrentStream(effectiveStream)
                    if (resolvedNext != null && _uiState.value.currentStream?.streamId == effectiveStream.streamId) {
                        _uiState.value = _uiState.value.copy(nextSeriesEpisodeStream = resolvedNext)
                    }
                }
            }
        }

        player.setMediaItem(mediaItemBuilder.build())
        player.prepare()
        if (!isLiveStream && resolvedResumePositionMs > 5000L) {
            player.seekTo(resolvedResumePositionMs)
        }
        player.play()

        // Update watch history, sibling channels & alternate quality feeds for fast zapping, or Wyzie VOD subtitles (no EPG network overhead)
        viewModelScope.launch {
            if (stream.id > 0L) {
                repository.updateWatchHistory(stream.id)
            }
            if (stream.streamType.equals("live", ignoreCase = true)) {
                val categorySiblings = repository.getSiblingLiveChannels(playlist.id, stream.categoryId)
                val fallbackAllLive = if (categorySiblings.size <= 1) {
                    runCatching {
                        repository.queryStreamsFast(playlist.id, "live", null, "").firstOrNull().orEmpty()
                    }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                val combinedSiblings = (categorySiblings + fallbackAllLive + listOf(effectiveStream))
                    .distinctBy { it.streamId }
                    .take(180)
                val catchupList = if (stream.tvArchive == 1) {
                    repository.getCatchupEpg(playlist.id, stream.streamId)
                } else {
                    emptyList()
                }
                val searchKeyword = extractPrimaryChannelSearchKeyword(stream.name)
                val crossCategoryMatches = if (searchKeyword.length >= 2) {
                    runCatching {
                        database.streamDao().searchLiveStreamsByKeyword(playlist.id, searchKeyword)
                    }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                val feeds = resolveAlternateQualityFeeds(
                    current = effectiveStream,
                    candidates = (combinedSiblings + crossCategoryMatches)
                )
                _zapperChannelList.value = combinedSiblings
                _uiState.value = _uiState.value.copy(
                    siblingChannels = combinedSiblings,
                    alternateQualityFeeds = feeds,
                    catchupPrograms = catchupList
                )
            } else {
                // Hydrate newer resume point from dedicated playback_progress table if needed
                if (resolvedResumePositionMs <= 5000L) {
                    val savedMs = runCatching {
                        repository.getSavedPlaybackProgressMs(playlist.id, stream.streamId, stream.streamType)
                    }.getOrDefault(0L)
                    if (savedMs > 5000L && _uiState.value.currentStream?.streamId == stream.streamId) {
                        player.seekTo(savedMs)
                        _playbackProgress.value = _playbackProgress.value.copy(currentPositionMs = savedMs)
                        _uiState.value = _uiState.value.copy(currentPositionMs = savedMs)
                    }
                }
                // Pre-resolve and fetch Wyzie online subtitles for Movies & Series
                searchOnlineSubtitles()
            }
        }

        scheduleControlsFade()
    }

    internal fun normalizeChannelIdentityForFeedGrouping(rawName: String): String {
        val cleaned = com.example.util.StreamMetadataParser.cleanDisplayTitle(rawName)
            .lowercase(java.util.Locale.ROOT)
        // Strip quality / codec / server / region suffixes while keeping channel brand & channel number (and max/premium distinction)
        val withoutQuality = cleaned.replace(
            Regex("""\b(4k|uhd|2160p?|fhd|1080[pi]?|hd|720p?|sd|hevc|h\.?265|h\.?264|aac|mp4a|latm|raw|vip|multi|50fps|60fps|server\s*\d+|backup|bk|feed\s*\d+)\b"""),
            " "
        )
        // Normalize leading zeros on channel numbers ("01" -> "1", "02" -> "2")
        val normalizedDigits = withoutQuality.replace(Regex("""\b0+(\d+)\b"""), "$1")
        return normalizedDigits
            .replace(Regex("""[^a-z0-9]+"""), " ")
            .trim()
    }

    private fun extractPrimaryChannelSearchKeyword(rawName: String): String {
        val norm = normalizeChannelIdentityForFeedGrouping(rawName)
        val tokens = norm.split(" ").filter { it.isNotBlank() }
        return when {
            tokens.isEmpty() -> ""
            tokens.first() == "bein" -> "bein"
            tokens.size >= 2 -> "${tokens[0]} ${tokens[1]}"
            else -> tokens.first()
        }
    }

    internal fun resolveAlternateQualityFeeds(
        current: StreamEntity,
        candidates: List<StreamEntity>
    ): List<StreamEntity> {
        val targetIdentity = normalizeChannelIdentityForFeedGrouping(current.name)
        if (targetIdentity.isBlank()) return listOf(current)

        val matched = (listOf(current) + candidates)
            .distinctBy { it.streamId }
            .filter { candidate ->
                candidate.streamId == current.streamId ||
                    normalizeChannelIdentityForFeedGrouping(candidate.name) == targetIdentity
            }

        return matched.sortedWith(
            compareByDescending<StreamEntity> { stream ->
                val badge = com.example.util.StreamMetadataParser.extractQualityBadge(stream.name).orEmpty().uppercase(java.util.Locale.ROOT)
                when {
                    badge.contains("4K") || badge.contains("UHD") -> 4
                    badge.contains("FHD") || badge.contains("1080") -> 3
                    badge.contains("HD") || badge.contains("720") -> 2
                    badge.contains("SD") -> 1
                    else -> 0
                }
            }.thenByDescending { it.isFavorite }
                .thenBy { it.name }
        )
    }

    /**
     * Starts or cancels the 15-Minute Halftime Explorer Timer on Live TV.
     * Remembers the current match channel while the user zaps to other channels or browses VOD,
     * and shows a 1-tap "⚽ 2nd Half Starting — Return to [Channel]" banner when finished.
     */
    fun startOrToggleHalftimeTimer(durationSeconds: Int = 15 * 60) {
        if (_uiState.value.halftimeTimerRemainingSeconds != null) {
            halftimeTimerJob?.cancel()
            _uiState.value = _uiState.value.copy(
                halftimeTimerRemainingSeconds = null,
                halftimeSavedStream = null,
                halftimeSavedPlaylist = null,
                showHalftimeReturnPrompt = false
            )
            return
        }

        val currentStream = _uiState.value.currentStream ?: return
        val currentPlaylist = activePlaylistCache
        halftimeTimerJob?.cancel()
        val safeSeconds = durationSeconds.coerceAtLeast(1)
        _uiState.value = _uiState.value.copy(
            halftimeTimerRemainingSeconds = safeSeconds,
            halftimeSavedStream = currentStream,
            halftimeSavedPlaylist = currentPlaylist,
            showHalftimeReturnPrompt = false
        )

        halftimeTimerJob = viewModelScope.launch {
            var remaining = safeSeconds
            while (remaining > 0 && isActive) {
                delay(1000L)
                remaining--
                _uiState.value = _uiState.value.copy(halftimeTimerRemainingSeconds = remaining)
            }
            if (remaining <= 0) {
                _uiState.value = _uiState.value.copy(
                    halftimeTimerRemainingSeconds = null,
                    showHalftimeReturnPrompt = true
                )
            }
        }
    }

    fun returnToHalftimeChannel() {
        val savedStream = _uiState.value.halftimeSavedStream ?: return
        val savedPlaylist = _uiState.value.halftimeSavedPlaylist ?: activePlaylistCache ?: return
        halftimeTimerJob?.cancel()
        _uiState.value = _uiState.value.copy(
            halftimeTimerRemainingSeconds = null,
            showHalftimeReturnPrompt = false
        )
        playStream(savedStream, savedPlaylist)
    }

    fun dismissHalftimeReturnPrompt() {
        halftimeTimerJob?.cancel()
        _uiState.value = _uiState.value.copy(
            halftimeTimerRemainingSeconds = null,
            halftimeSavedStream = null,
            halftimeSavedPlaylist = null,
            showHalftimeReturnPrompt = false
        )
    }

    /**
     * Completely stops playback and clears `currentStream` so closing the floating PiP window
     * or playback bar immediately dismisses the player UI.
     */
    fun stopAndClosePlayer() {
        flushCurrentPlaybackProgressToStorage(_uiState.value)
        sleepTimerJob?.cancel()
        controlsFadeJob?.cancel()
        gestureFadeJob?.cancel()
        subtitleSearchJob?.cancel()
        subtitleDownloadJob?.cancel()
        subtitleBannerFadeJob?.cancel()
        subtitlePromptCountdownJob?.cancel()
        liveAutoReconnectJob?.cancel()
        qualityFallbackNoticeFadeJob?.cancel()
        nextEpisodeCountdownJob?.cancel()
        halftimeTimerJob?.cancel()
        hasAutoRetriedCurrentLiveStream = false
        triedFallbackStreamIds.clear()
        dismissedUpNextForStreamId = null
        try {
            loudnessEnhancer?.enabled = false
        } catch (_: Exception) {}
        player.stop()
        player.clearMediaItems()
        PlaybackResourceGovernor.setPlaybackActive(false)
        _playbackProgress.value = PlaybackProgressState()
        _uiState.value = _uiState.value.copy(
            currentStream = null,
            alternateQualityFeeds = emptyList(),
            isPlaying = false,
            isBuffering = false,
            error = null,
            reconnectStage = 0,
            qualityFallbackNotice = null,
            nextSeriesEpisodeStream = null,
            showNextEpisodePrompt = false,
            nextEpisodeCountdownSec = 10,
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
            subtitleActivationBannerMessage = null,
            halftimeTimerRemainingSeconds = null,
            halftimeSavedStream = null,
            halftimeSavedPlaylist = null,
            showHalftimeReturnPrompt = false
        )
    }

    /**
     * Populates the ordered list of episodes across all seasons for the active series
     * so 90% / last-45s "Up Next" auto-play can advance seamlessly from episode to episode
     * (including across season boundaries).
     */
    fun setSeriesEpisodeQueue(episodes: List<StreamEntity>) {
        seriesEpisodeQueue = episodes
        val current = _uiState.value.currentStream
        if (current != null && current.streamType.equals("series", ignoreCase = true)) {
            val nextInMemory = findNextEpisodeInMemoryQueue(current)
            if (nextInMemory != null) {
                _uiState.value = _uiState.value.copy(nextSeriesEpisodeStream = nextInMemory)
            }
        }
    }

    internal fun setAlternateQualityFeedsForTesting(feeds: List<StreamEntity>) {
        _uiState.value = _uiState.value.copy(alternateQualityFeeds = feeds)
    }

    private fun extractSeriesEpisodeTripletKey(epgChannelId: String): String {
        val parts = epgChannelId.trim().split(":")
        return if (parts.size >= 3) "${parts[0]}:${parts[1]}:${parts[2]}" else ""
    }

    private fun findNextEpisodeInMemoryQueue(current: StreamEntity): StreamEntity? {
        if (seriesEpisodeQueue.isEmpty()) return null
        val targetTriplet = extractSeriesEpisodeTripletKey(current.epgChannelId)
        val idx = seriesEpisodeQueue.indexOfFirst { candidate ->
            candidate.streamId == current.streamId ||
                (targetTriplet.isNotEmpty() && extractSeriesEpisodeTripletKey(candidate.epgChannelId) == targetTriplet)
        }
        return if (idx >= 0 && idx + 1 < seriesEpisodeQueue.size) {
            seriesEpisodeQueue[idx + 1]
        } else {
            null
        }
    }

    suspend fun resolveNextEpisodeForCurrentStream(current: StreamEntity? = _uiState.value.currentStream): StreamEntity? {
        val target = current ?: return null
        if (!target.streamType.equals("series", ignoreCase = true)) return null
        findNextEpisodeInMemoryQueue(target)?.let { return it }
        return runCatching {
            database.streamDao().getNextSeriesStreamFallback(
                playlistId = target.playlistId,
                categoryId = target.categoryId,
                currentStreamId = target.streamId
            )
        }.getOrNull()
    }

    /**
     * Evaluates whether a Series episode has reached >= 90% completion (or the final 45 seconds),
     * resolves `nextSeriesEpisodeStream` if needed, displays the "Up Next" prompt card, and starts
     * the 10-second auto-play countdown.
     */
    fun evaluateSeriesUpNextTrigger(positionMs: Long, durationMs: Long) {
        val state = _uiState.value
        val current = state.currentStream ?: return
        if (!current.streamType.equals("series", ignoreCase = true) || durationMs <= 0L) return
        if (dismissedUpNextForStreamId == current.streamId) return
        if (state.showNextEpisodePrompt) return

        val progressRatio = positionMs.toDouble() / durationMs.toDouble()
        val remainingMs = durationMs - positionMs
        val shouldTrigger = progressRatio >= 0.90 || remainingMs in 1..45_000L
        if (!shouldTrigger) return

        val immediateNext = state.nextSeriesEpisodeStream ?: findNextEpisodeInMemoryQueue(current)
        if (immediateNext != null) {
            _uiState.value = _uiState.value.copy(
                nextSeriesEpisodeStream = immediateNext,
                showNextEpisodePrompt = true,
                nextEpisodeCountdownSec = 10
            )
            startNextEpisodeCountdown(current.streamId)
        } else {
            viewModelScope.launch {
                val resolved = resolveNextEpisodeForCurrentStream(current) ?: return@launch
                if (_uiState.value.currentStream?.streamId == current.streamId &&
                    dismissedUpNextForStreamId != current.streamId &&
                    !_uiState.value.showNextEpisodePrompt
                ) {
                    _uiState.value = _uiState.value.copy(
                        nextSeriesEpisodeStream = resolved,
                        showNextEpisodePrompt = true,
                        nextEpisodeCountdownSec = 10
                    )
                    startNextEpisodeCountdown(current.streamId)
                }
            }
        }
    }

    private fun startNextEpisodeCountdown(forStreamId: Long) {
        nextEpisodeCountdownJob?.cancel()
        nextEpisodeCountdownJob = viewModelScope.launch {
            var remaining = 10
            while (remaining > 0 && isActive) {
                delay(1000L)
                val currentState = _uiState.value
                if (!currentState.showNextEpisodePrompt || currentState.currentStream?.streamId != forStreamId) {
                    return@launch
                }
                remaining--
                _uiState.value = currentState.copy(nextEpisodeCountdownSec = remaining)
            }
            if (remaining <= 0 && _uiState.value.showNextEpisodePrompt && _uiState.value.currentStream?.streamId == forStreamId) {
                playNextSeriesEpisode()
            }
        }
    }

    fun playNextSeriesEpisode() {
        nextEpisodeCountdownJob?.cancel()
        val nextEpisode = _uiState.value.nextSeriesEpisodeStream ?: return
        val playlist = activePlaylistCache ?: PlaylistEntity(
            id = nextEpisode.playlistId,
            name = "Active Vault",
            serverUrl = "http://localhost",
            username = "user",
            password = "pass",
            isActive = true
        )
        dismissedUpNextForStreamId = null
        _uiState.value = _uiState.value.copy(
            showNextEpisodePrompt = false,
            nextEpisodeCountdownSec = 10
        )
        playStream(nextEpisode, playlist)
    }

    fun cancelNextEpisodePrompt() {
        nextEpisodeCountdownJob?.cancel()
        dismissedUpNextForStreamId = _uiState.value.currentStream?.streamId
        _uiState.value = _uiState.value.copy(
            showNextEpisodePrompt = false,
            nextEpisodeCountdownSec = 10
        )
    }

    fun retryCurrentStream() {
        val stream = _uiState.value.currentStream ?: return
        val playlist = activePlaylistCache ?: return
        playStream(stream, playlist)
    }

    fun recallPreviousChannel() {
        val prev = _uiState.value.previousStream ?: return
        val playlist = activePlaylistCache ?: return
        playStream(prev, playlist)
    }

    fun zapChannelOffset(offset: Int) {
        val current = _uiState.value.currentStream ?: return
        val siblings = _uiState.value.siblingChannels
        val playlist = activePlaylistCache ?: return
        if (siblings.isEmpty()) return

        val currentIndex = siblings.indexOfFirst { it.id == current.id }
        val nextIndex = if (currentIndex == -1) {
            0
        } else {
            (currentIndex + offset + siblings.size) % siblings.size
        }
        playStream(siblings[nextIndex], playlist)
    }

    fun setBufferProfile(profile: BufferProfile) {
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

    fun toggleScreenOrientation(activity: Activity?) {
        val nextLandscape = !_uiState.value.isLandscapeLocked
        _uiState.value = _uiState.value.copy(isLandscapeLocked = nextLandscape)
        activity?.requestedOrientation = if (nextLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        showControls()
    }

    fun resetScreenOrientationToPortrait(activity: Activity?) {
        if (_uiState.value.isLandscapeLocked) {
            _uiState.value = _uiState.value.copy(isLandscapeLocked = false)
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
        if (player.isPlaying) {
            player.pause()
        } else {
            player.play()
        }
        showControls()
    }

    fun seekRelative(seconds: Long) {
        if (_uiState.value.isLive) return
        val target = (player.currentPosition + seconds * 1000).coerceAtLeast(0)
        player.seekTo(target)
        _playbackProgress.value = _playbackProgress.value.copy(currentPositionMs = target)
        showControls()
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
                        repository.updatePlaybackPosition(s.id, clamped)
                    }
                }
            }
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        if (_uiState.value.isLive) return
        player.playbackParameters = PlaybackParameters(speed)
        _uiState.value = _uiState.value.copy(playbackSpeed = speed)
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
        val trackGroup = player.currentTracks.groups.getOrNull(track.groupIndex) ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setOverrideForType(
                TrackSelectionOverride(trackGroup.mediaTrackGroup, track.trackIndex)
            )
            .build()
    }

    fun selectSubtitleTrack(track: TrackItem?) {
        // When selecting an embedded track or turning all subtitles off, clear active online Wyzie cues
        _uiState.value = _uiState.value.copy(
            activeWyzieOption = null,
            activeWyzieCues = emptyList(),
            currentSubtitleText = null
        )
        val paramsBuilder = player.trackSelectionParameters.buildUpon()
        if (track == null) {
            paramsBuilder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            val trackGroup = player.currentTracks.groups.getOrNull(track.groupIndex) ?: return
            paramsBuilder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(
                    TrackSelectionOverride(trackGroup.mediaTrackGroup, track.trackIndex)
                )
        }
        player.trackSelectionParameters = paramsBuilder.build()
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
        _uiState.value = _uiState.value.copy(subtitleScaleFactor = scale.coerceIn(0.8f, 1.5f))
    }

    /**
     * Direct setter for Volume & VLC 200% Audio Boost (0..200%).
     */
    fun setVolumePercent(targetPercent: Int, showHudBadge: Boolean = true) {
        if (_uiState.value.isTouchLocked) return
        val clamped = targetPercent.coerceIn(0, 200)
        volumeFloatAccumulator = clamped.toFloat()

        try {
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val systemRatio = (clamped.coerceAtMost(100) / 100f)
            val newSystemVol = (systemRatio * maxVol).roundToInt().coerceIn(0, maxVol)
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newSystemVol, 0)
        } catch (_: Exception) {}

        // Apply VLC-style Audio Boost for 101%..200%
        val boostPercent = (clamped - 100).coerceAtLeast(0)
        try {
            if (loudnessEnhancer == null && player.audioSessionId != C.AUDIO_SESSION_ID_UNSET) {
                setupAudioBoostEnhancer(player.audioSessionId)
            }
            loudnessEnhancer?.let { enhancer ->
                if (boostPercent > 0) {
                    enhancer.setTargetGain(boostPercent * 12) // +1200 mB max
                    enhancer.enabled = true
                } else {
                    enhancer.setTargetGain(0)
                    enhancer.enabled = false
                }
            }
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
        volumeFloatAccumulator = (volumeFloatAccumulator + deltaNormalized * 160f).coerceIn(0f, 200f)
        setVolumePercent(volumeFloatAccumulator.roundToInt(), showHudBadge = true)
    }

    fun onVolumeSwipe(deltaSteps: Int) {
        if (_uiState.value.isTouchLocked) return
        val next = (_uiState.value.volumePercent + deltaSteps * 5).coerceIn(0, 200)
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

    fun toggleControls() {
        if (_uiState.value.isControlsVisible) {
            _uiState.value = _uiState.value.copy(isControlsVisible = false)
        } else {
            showControls()
        }
    }

    private fun scheduleControlsFade() {
        controlsFadeJob?.cancel()
        controlsFadeJob = viewModelScope.launch {
            delay(4500)
            if (_uiState.value.isPlaying && !_uiState.value.isChannelZapperOpen) {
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
        val audioList = mutableListOf<TrackItem>()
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
                    val lang = format.language ?: "Default"
                    val codecTag = formatMimeToCodecBadge(format.sampleMimeType)
                    if (group.isTrackSelected(tIndex)) {
                        aCodec = codecTag
                    }
                    val channelsLabel = if (format.channelCount >= 6) "5.1ch" else if (format.channelCount == 2) "Stereo" else ""
                    val label = buildString {
                        append(format.label ?: "Audio ${audioList.size + 1}")
                        append(" ($lang")
                        if (codecTag.isNotEmpty()) append(" • $codecTag")
                        if (channelsLabel.isNotEmpty()) append(" $channelsLabel")
                        append(")")
                    }
                    audioList.add(
                        TrackItem(
                            id = format.id ?: "$gIndex-$tIndex",
                            name = label,
                            language = lang,
                            isSelected = group.isTrackSelected(tIndex),
                            groupIndex = gIndex,
                            trackIndex = tIndex
                        )
                    )
                }
            } else if (group.type == C.TRACK_TYPE_TEXT) {
                for (tIndex in 0 until group.length) {
                    val format = group.getTrackFormat(tIndex)
                    val lang = format.language ?: "Sub"
                    val label = format.label ?: "Subtitle ${subtitleList.size + 1} ($lang)"
                    subtitleList.add(
                        TrackItem(
                            id = format.id ?: "$gIndex-$tIndex",
                            name = label,
                            language = lang,
                            isSelected = group.isTrackSelected(tIndex),
                            groupIndex = gIndex,
                            trackIndex = tIndex
                        )
                    )
                }
            }
        }

        _uiState.value = _uiState.value.copy(
            audioTracks = audioList,
            subtitleTracks = subtitleList,
            videoCodecLabel = vCodec,
            audioCodecLabel = aCodec,
            fpsLabel = fps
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
        }
    }

    private fun startProgressTracking() {
        progressTrackingJob?.cancel()
        progressTrackingJob = viewModelScope.launch {
            var tickCount = 0
            while (isActive) {
                if (player.isPlaying) {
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
                    if (tickCount % 20 == 0 && !state.isLive) {
                        state.currentStream?.let { s ->
                            if (s.streamType.equals("series", ignoreCase = true)) {
                                repository.saveEpisodePositionMs(s.playlistId, s.streamId, pos, dur)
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
                }
                delay(250)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        PlaybackResourceGovernor.setPlaybackActive(false)
        progressTrackingJob?.cancel()
        controlsFadeJob?.cancel()
        gestureFadeJob?.cancel()
        sleepTimerJob?.cancel()
        subtitleSearchJob?.cancel()
        subtitleDownloadJob?.cancel()
        subtitleBannerFadeJob?.cancel()
        subtitlePromptCountdownJob?.cancel()
        liveAutoReconnectJob?.cancel()
        qualityFallbackNoticeFadeJob?.cancel()
        nextEpisodeCountdownJob?.cancel()
        halftimeTimerJob?.cancel()
        try {
            loudnessEnhancer?.release()
        } catch (_: Exception) {}
        player.removeListener(playerListener)
        player.release()
    }

    companion object {
        internal const val SUBTITLE_PREFS_NAME = "setplay_subtitle_prefs"
        internal const val KEY_LAST_SUBTITLE_LANG = "last_selected_subtitle_lang"
        internal const val SUBTITLE_PROMPT_AUTO_HIDE_SECONDS = 12
    }
}

