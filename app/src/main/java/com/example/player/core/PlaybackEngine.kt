package com.example.player.core

import android.app.ActivityManager
import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.data.repository.IptvRepository
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
import java.util.concurrent.ConcurrentHashMap

/**
 * Process-scoped in-process [ExoPlayer] holder (ADR-014, D2).
 *
 * Provides synchronous [getOrCreatePlayer] access for `PlayerViewModel`, `PlayerView`,
 * Sync v2 `TvPlaybackSwitchCoordinator`, and Robolectric tests while allowing
 * [PlaybackService] to wrap the exact same player instance in a Media3 `MediaSession`.
 */
@OptIn(UnstableApi::class)
object PlaybackEngine {

    private const val MAX_HEADER_CACHE_ENTRIES = 16

    private val lock = Any()
    private val streamHeaderCache = ConcurrentHashMap<String, Map<String, String>>()

    @Volatile
    private var activePlaybackHeaders: Map<String, String> = emptyMap()

    @Volatile
    private var playerInstance: ExoPlayer? = null

    fun registerStreamHeaders(streamUrl: String, headers: Map<String, String>) {
        if (headers.isEmpty()) {
            activePlaybackHeaders = emptyMap()
            streamHeaderCache.remove(streamUrl)
            return
        }
        val clean = headers
            .filterKeys { it.isNotBlank() }
            .filterValues { it.isNotBlank() }
            .toMap()
        if (clean.isEmpty()) {
            activePlaybackHeaders = emptyMap()
            streamHeaderCache.remove(streamUrl)
            return
        }
        if (streamHeaderCache.size >= MAX_HEADER_CACHE_ENTRIES) {
            streamHeaderCache.clear()
        }
        streamHeaderCache[streamUrl] = clean
        activePlaybackHeaders = clean
    }

    fun clearStreamHeaders() {
        streamHeaderCache.clear()
        activePlaybackHeaders = emptyMap()
    }

    internal fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
        val headers = streamHeaderCache[dataSpec.uri.toString()] ?: activePlaybackHeaders
        if (headers.isEmpty()) return dataSpec
        return dataSpec.withAdditionalHeaders(headers)
    }

    fun getOrCreatePlayer(context: Context): ExoPlayer {
        playerInstance?.let { return it }
        return synchronized(lock) {
            playerInstance?.let { return@synchronized it }
            val appContext = context.applicationContext
            val okHttpDataSourceFactory = OkHttpDataSource.Factory(IptvRepository.playbackOkHttpClient)
                .setUserAgent("SetPlay-IPTV/3.0")

            val resolvingDataSourceFactory = ResolvingDataSource.Factory(okHttpDataSourceFactory) { dataSpec ->
                resolveDataSpec(dataSpec)
            }
            val dataSourceFactory = DefaultDataSource.Factory(appContext, resolvingDataSourceFactory)
            val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

            val renderersFactory = DefaultRenderersFactory(appContext)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
                .setEnableDecoderFallback(true)

            val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val isTvOrLowRam = EditionResolver.resolveEdition(appContext) == SetPlayEdition.TV ||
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

            ExoPlayer.Builder(appContext, renderersFactory)
                .setMediaSourceFactory(mediaSourceFactory)
                .setLoadControl(loadControl)
                .setAudioAttributes(audioAttributes, true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .setSeekBackIncrementMs(10_000L)
                .setSeekForwardIncrementMs(10_000L)
                .build().apply {
                    playWhenReady = true
                }.also { created ->
                    playerInstance = created
                }
        }
    }

    fun currentPlayerOrNull(): ExoPlayer? = playerInstance

    fun releasePlayer() {
        synchronized(lock) {
            clearStreamHeaders()
            val existing = playerInstance
            playerInstance = null
            if (existing != null) {
                runCatching {
                    existing.stop()
                    existing.clearMediaItems()
                    existing.release()
                }
            }
        }
    }
}
