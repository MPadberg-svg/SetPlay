package com.example.player.core

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource

/**
 * Structured recovery decisions emitted by [ErrorClassifier] so playback errors trigger
 * targeted, bounded recovery instead of blind retry loops (ADR-014).
 */
sealed interface PlaybackRecoveryAction {
    data class AccountOrLinkExpired(
        val httpStatusCode: Int,
        val userMessage: String
    ) : PlaybackRecoveryAction

    data class StreamUnavailable(
        val httpStatusCode: Int?,
        val userMessage: String,
        val preferAlternateFeed: Boolean = true
    ) : PlaybackRecoveryAction

    data class BehindLiveWindow(
        val userMessage: String = "Re-syncing live stream…"
    ) : PlaybackRecoveryAction

    data class TransientNetwork(
        val retryDelayMs: Long,
        val attemptIndex: Int,
        val maxRetries: Int = ErrorClassifier.MAX_TRANSIENT_RETRIES,
        val userMessage: String = "Connection interrupted. Reconnecting…"
    ) : PlaybackRecoveryAction

    data class DecoderFallback(
        val userMessage: String,
        val suggestAlternateQuality: Boolean = true
    ) : PlaybackRecoveryAction

    data class FatalError(
        val userMessage: String
    ) : PlaybackRecoveryAction
}

object ErrorClassifier {

    const val MAX_TRANSIENT_RETRIES = 3
    val TRANSIENT_BACKOFF_DELAYS_MS = longArrayOf(1_000L, 2_000L, 4_000L)

    fun extractHttpStatusCode(throwable: Throwable?): Int? {
        var current: Throwable? = throwable
        var depth = 0
        while (current != null && depth < 12) {
            if (current is HttpDataSource.InvalidResponseCodeException) {
                return current.responseCode
            }
            current = current.cause
            depth++
        }
        return null
    }

    fun classify(
        error: PlaybackException,
        attemptIndex: Int = 0
    ): PlaybackRecoveryAction {
        val httpCode = extractHttpStatusCode(error)
        return classifyCodes(
            errorCode = error.errorCode,
            httpStatusCode = httpCode,
            attemptIndex = attemptIndex,
            fallbackMessage = error.localizedMessage
        )
    }

    fun classifyCodes(
        errorCode: Int,
        httpStatusCode: Int? = null,
        attemptIndex: Int = 0,
        fallbackMessage: String? = null
    ): PlaybackRecoveryAction {
        // 1. Auth / Expired link (HTTP 401 / 403): 0 retries, clear user message
        if (httpStatusCode == 401 || httpStatusCode == 403) {
            return PlaybackRecoveryAction.AccountOrLinkExpired(
                httpStatusCode = httpStatusCode,
                userMessage = "Account authorization or stream link expired (HTTP $httpStatusCode). Refresh your playlist or verify credentials."
            )
        }

        // 2. Missing / Gone stream (HTTP 404 / 410): prefer alternate feed, no blind retry loop
        if (httpStatusCode == 404 || httpStatusCode == 410) {
            return PlaybackRecoveryAction.StreamUnavailable(
                httpStatusCode = httpStatusCode,
                userMessage = "Stream is currently unavailable on the server (HTTP $httpStatusCode).",
                preferAlternateFeed = true
            )
        }

        // 3. Behind Live Window: auto seekToDefaultPosition() + prepare()
        if (errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            return PlaybackRecoveryAction.BehindLiveWindow()
        }

        // 4. Decoder / AudioTrack failures: fallback renderer / suggest alternate quality
        if (isDecoderOrAudioTrackError(errorCode)) {
            return PlaybackRecoveryAction.DecoderFallback(
                userMessage = "Video or audio decoder failed for this feed. Switching to a compatible stream…",
                suggestAlternateQuality = true
            )
        }

        // 5. Transient network / IO / timeout / server 5xx errors: bounded exponential backoff (1s, 2s, 4s; max 3)
        if (isTransientNetworkError(errorCode, httpStatusCode)) {
            val safeAttempt = attemptIndex.coerceAtLeast(0)
            return if (safeAttempt < MAX_TRANSIENT_RETRIES) {
                val delayMs = TRANSIENT_BACKOFF_DELAYS_MS[safeAttempt.coerceAtMost(TRANSIENT_BACKOFF_DELAYS_MS.lastIndex)]
                PlaybackRecoveryAction.TransientNetwork(
                    retryDelayMs = delayMs,
                    attemptIndex = safeAttempt,
                    maxRetries = MAX_TRANSIENT_RETRIES,
                    userMessage = "Connection interrupted. Reconnecting…"
                )
            } else {
                PlaybackRecoveryAction.FatalError(
                    userMessage = fallbackMessage?.takeIf { it.isNotBlank() }
                        ?: "Stream interrupted after $MAX_TRANSIENT_RETRIES reconnect attempts."
                )
            }
        }

        // 6. Unclassified errors: still allow bounded transient retry if below cap, else fatal
        val safeAttempt = attemptIndex.coerceAtLeast(0)
        return if (safeAttempt < MAX_TRANSIENT_RETRIES) {
            val delayMs = TRANSIENT_BACKOFF_DELAYS_MS[safeAttempt.coerceAtMost(TRANSIENT_BACKOFF_DELAYS_MS.lastIndex)]
            PlaybackRecoveryAction.TransientNetwork(
                retryDelayMs = delayMs,
                attemptIndex = safeAttempt,
                maxRetries = MAX_TRANSIENT_RETRIES
            )
        } else {
            PlaybackRecoveryAction.FatalError(
                userMessage = fallbackMessage?.takeIf { it.isNotBlank() } ?: "Playback error. Tap Retry to reconnect."
            )
        }
    }

    private fun isDecoderOrAudioTrackError(errorCode: Int): Boolean {
        return errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
            errorCode == PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED ||
            errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
            errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ||
            errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
            errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
            errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ||
            errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_INIT_FAILED ||
            errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_WRITE_FAILED
    }

    private fun isTransientNetworkError(errorCode: Int, httpStatusCode: Int?): Boolean {
        if (httpStatusCode != null && (httpStatusCode == 408 || httpStatusCode == 429 || httpStatusCode >= 500)) {
            return true
        }
        return errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
            errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
            errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
            errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ||
            errorCode == PlaybackException.ERROR_CODE_TIMEOUT ||
            errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
            errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED
    }
}
