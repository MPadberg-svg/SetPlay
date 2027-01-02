package com.example.player.core

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.data.repository.IptvRepository
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.math.abs

/**
 * Process-scoped in-process [ExoPlayer] holder (ADR-014, D2).
 *
 * Provides synchronous [getOrCreatePlayer] access for `PlayerViewModel`, `PlayerView`,
 * Sync v2 `TvPlaybackSwitchCoordinator`, and Robolectric tests while allowing
 * [PlaybackService] to wrap the exact same player instance in a Media3 `MediaSession`.
 */
@OptIn(UnstableApi::class)
object PlaybackEngine {

    private const val MAX_HEADER_CACHE_ENTRIES = 64

    private val lock = Any()
    private val headerLock = Any()

    private val streamHeaderCache = object : LinkedHashMap<String, Map<String, String>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Map<String, String>>?): Boolean {
            return size > MAX_HEADER_CACHE_ENTRIES
        }
    }

    private val hostHeaderCache = object : LinkedHashMap<String, Map<String, String>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Map<String, String>>?): Boolean {
            return size > MAX_HEADER_CACHE_ENTRIES
        }
    }

    private var lastRegisteredUrl: String? = null
    private var lastRegisteredOrigin: String? = null

    @Volatile
    private var activePlaybackHeaders: Map<String, String> = emptyMap()

    @Volatile
    private var playerInstance: ExoPlayer? = null

    private val audioSyncDelayProcessor = AudioSyncDelayProcessor()

    @Volatile
    private var tvAutoFrameRateEnabled: Boolean = false

    private fun extractOrigin(uri: Uri?): String? {
        val host = uri?.host?.trim()?.lowercase(Locale.US)
        if (host.isNullOrEmpty()) return null
        val scheme = uri.scheme?.trim()?.lowercase(Locale.US).orEmpty()
        val port = uri.port
        return buildString {
            if (scheme.isNotEmpty()) {
                append(scheme)
                append("://")
            }
            append(host)
            if (port != -1) {
                append(':')
                append(port)
            }
        }
    }

    private fun extractOrigin(url: String): String? {
        if (url.isBlank()) return null
        return runCatching { extractOrigin(Uri.parse(url)) }.getOrNull()
    }

    fun registerStreamHeaders(streamUrl: String, headers: Map<String, String>) {
        val clean = headers
            .filterKeys { it.isNotBlank() }
            .filterValues { it.isNotBlank() }
            .toMap()
        val origin = extractOrigin(streamUrl)
        synchronized(headerLock) {
            if (clean.isEmpty()) {
                streamHeaderCache.remove(streamUrl)
                if (origin != null) {
                    hostHeaderCache.remove(origin)
                }
                if (lastRegisteredUrl == streamUrl || (origin != null && origin == lastRegisteredOrigin)) {
                    activePlaybackHeaders = emptyMap()
                    lastRegisteredUrl = null
                    lastRegisteredOrigin = null
                }
                return
            }
            streamHeaderCache[streamUrl] = clean
            if (origin != null) {
                hostHeaderCache[origin] = clean
            }
            lastRegisteredUrl = streamUrl
            lastRegisteredOrigin = origin
            activePlaybackHeaders = clean
        }
    }

    fun clearStreamHeaders() {
        synchronized(headerLock) {
            streamHeaderCache.clear()
            hostHeaderCache.clear()
            lastRegisteredUrl = null
            lastRegisteredOrigin = null
            activePlaybackHeaders = emptyMap()
        }
    }

    internal fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
        val uriString = dataSpec.uri.toString()
        val origin = extractOrigin(dataSpec.uri)
        val headers = synchronized(headerLock) {
            streamHeaderCache[uriString]
                ?: origin?.let { hostHeaderCache[it] }
                ?: if (origin == null || origin == lastRegisteredOrigin) activePlaybackHeaders else emptyMap()
        }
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

            val renderersFactory = object : DefaultRenderersFactory(appContext) {
                override fun buildAudioSink(
                    context: Context,
                    enableFloatOutput: Boolean,
                    enableAudioTrackPlaybackParams: Boolean
                ): AudioSink {
                    return DefaultAudioSink.Builder(appContext)
                        .setAudioProcessors(arrayOf(audioSyncDelayProcessor))
                        .build()
                }
            }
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
                    if (EditionResolver.resolveEdition(appContext) == SetPlayEdition.TV) {
                        runCatching {
                            videoChangeFrameRateStrategy = if (tvAutoFrameRateEnabled) {
                                C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS
                            } else {
                                C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF
                            }
                        }
                    }
                }.also { created ->
                    playerInstance = created
                }
        }
    }

    fun setAudioSyncOffsetMs(offsetMs: Int) {
        audioSyncDelayProcessor.setOffsetMs(offsetMs)
    }

    fun setTvAutoFrameRateEnabled(enabled: Boolean) {
        tvAutoFrameRateEnabled = enabled
        runCatching {
            playerInstance?.videoChangeFrameRateStrategy = if (enabled) {
                C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS
            } else {
                C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF
            }
        }
    }

    fun currentPlayerOrNull(): ExoPlayer? = playerInstance

    fun releasePlayer() {
        synchronized(lock) {
            clearStreamHeaders()
            audioSyncDelayProcessor.setOffsetMs(0)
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

/**
 * Lightweight PCM 16-bit audio-sync offset processor (`-500ms` to `+500ms`).
 * Positive offsets prepend bounded silence samples so audio plays later; negative offsets skip
 * incoming PCM frames so audio plays earlier. Zero-offset with no pending delta is a direct copy.
 */
@OptIn(UnstableApi::class)
internal class AudioSyncDelayProcessor : BaseAudioProcessor() {

    @Volatile
    private var targetOffsetMs: Int = 0

    private var appliedOffsetMs: Int = 0
    private var pendingSilenceBytes: Int = 0
    private var pendingSkipBytes: Int = 0

    fun setOffsetMs(offsetMs: Int) {
        targetOffsetMs = PlayerTrackManager.clampAudioSyncOffsetMs(offsetMs)
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val supportedEncoding = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        if (!supportedEncoding ||
            inputAudioFormat.sampleRate <= 0 ||
            inputAudioFormat.channelCount <= 0
        ) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remainingInput = inputBuffer.remaining()
        if (remainingInput <= 0) return

        val bytesPerSample = if (inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val bytesPerFrame = (inputAudioFormat.channelCount * bytesPerSample).coerceAtLeast(bytesPerSample)
        val bytesPerMs = ((inputAudioFormat.sampleRate.toLong() * bytesPerFrame) / 1000L).toInt()
            .coerceAtLeast(bytesPerFrame)

        val desiredOffsetMs = targetOffsetMs
        if (desiredOffsetMs != appliedOffsetMs) {
            val deltaMs = desiredOffsetMs - appliedOffsetMs
            appliedOffsetMs = desiredOffsetMs
            val deltaBytes = alignToFrame(abs(deltaMs) * bytesPerMs, bytesPerFrame)
            if (deltaMs > 0) {
                if (pendingSkipBytes >= deltaBytes) {
                    pendingSkipBytes -= deltaBytes
                } else {
                    val netSilence = deltaBytes - pendingSkipBytes
                    pendingSkipBytes = 0
                    pendingSilenceBytes += netSilence
                }
            } else if (deltaMs < 0) {
                if (pendingSilenceBytes >= deltaBytes) {
                    pendingSilenceBytes -= deltaBytes
                } else {
                    val netSkip = deltaBytes - pendingSilenceBytes
                    pendingSilenceBytes = 0
                    pendingSkipBytes += netSkip
                }
            }
        }

        // Fast zero-overhead passthrough when aligned
        if (pendingSilenceBytes == 0 && pendingSkipBytes == 0) {
            val out = replaceOutputBuffer(remainingInput)
            out.put(inputBuffer)
            out.flip()
            return
        }

        if (pendingSkipBytes > 0) {
            val skippable = alignToFrame(minOf(inputBuffer.remaining(), pendingSkipBytes), bytesPerFrame)
            if (skippable > 0) {
                inputBuffer.position(inputBuffer.position() + skippable)
                pendingSkipBytes -= skippable
            }
            if (inputBuffer.remaining() <= 0) return
        }

        val inputAfterSkip = inputBuffer.remaining()
        if (pendingSilenceBytes > 0) {
            val silenceToEmit = alignToFrame(
                minOf(pendingSilenceBytes, MAX_SILENCE_CHUNK_BYTES),
                bytesPerFrame
            )
            val out = replaceOutputBuffer(silenceToEmit + inputAfterSkip)
            for (i in 0 until silenceToEmit) {
                out.put(0)
            }
            pendingSilenceBytes -= silenceToEmit
            out.put(inputBuffer)
            out.flip()
            return
        }

        if (inputAfterSkip > 0) {
            val out = replaceOutputBuffer(inputAfterSkip)
            out.put(inputBuffer)
            out.flip()
        }
    }

    override fun onFlush() {
        pendingSilenceBytes = 0
        pendingSkipBytes = 0
        appliedOffsetMs = 0
    }

    override fun onReset() {
        pendingSilenceBytes = 0
        pendingSkipBytes = 0
        appliedOffsetMs = 0
    }

    private fun alignToFrame(bytes: Int, bytesPerFrame: Int): Int {
        if (bytes <= 0) return 0
        return (bytes / bytesPerFrame) * bytesPerFrame
    }

    companion object {
        private const val MAX_SILENCE_CHUNK_BYTES = 16 * 1024
    }
}
