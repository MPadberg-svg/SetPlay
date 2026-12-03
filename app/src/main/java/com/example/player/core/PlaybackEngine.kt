package com.example.player.core

import android.app.ActivityManager
import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.data.repository.IptvRepository
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition

/**
 * Process-scoped in-process [ExoPlayer] holder (ADR-014, D2).
 *
 * Provides synchronous [getOrCreatePlayer] access for `PlayerViewModel`, `PlayerView`,
 * `LoudnessEnhancer(player.audioSessionId)`, Sync v2 `TvPlaybackSwitchCoordinator`, and
 * Robolectric tests while allowing [PlaybackService] to wrap the exact same player instance
 * in a Media3 `MediaSession`.
 */
@OptIn(UnstableApi::class)
object PlaybackEngine {

    private val lock = Any()

    @Volatile
    private var playerInstance: ExoPlayer? = null

    fun getOrCreatePlayer(context: Context): ExoPlayer {
        playerInstance?.let { return it }
        return synchronized(lock) {
            playerInstance?.let { return@synchronized it }
            val appContext = context.applicationContext
            val okHttpDataSourceFactory = OkHttpDataSource.Factory(IptvRepository.playbackOkHttpClient)
                .setUserAgent("SetPlay-IPTV/3.0")

            val dataSourceFactory = DefaultDataSource.Factory(appContext, okHttpDataSourceFactory)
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
