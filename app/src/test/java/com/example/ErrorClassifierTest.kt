package com.example

import androidx.media3.common.PlaybackException
import com.example.player.core.ErrorClassifier
import com.example.player.core.PlaybackRecoveryAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorClassifierTest {

    @Test
    fun http401And403MapToAccountOrLinkExpiredWithZeroRetries() {
        val action401 = ErrorClassifier.classifyCodes(
            errorCode = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            httpStatusCode = 401,
            attemptIndex = 0
        )
        assertTrue(action401 is PlaybackRecoveryAction.AccountOrLinkExpired)
        val expired401 = action401 as PlaybackRecoveryAction.AccountOrLinkExpired
        assertEquals(401, expired401.httpStatusCode)
        assertTrue(expired401.userMessage.contains("401"))

        val action403 = ErrorClassifier.classifyCodes(
            errorCode = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            httpStatusCode = 403,
            attemptIndex = 0
        )
        assertTrue(action403 is PlaybackRecoveryAction.AccountOrLinkExpired)
        assertEquals(403, (action403 as PlaybackRecoveryAction.AccountOrLinkExpired).httpStatusCode)
    }

    @Test
    fun http404And410MapToStreamUnavailablePreferringAlternateFeed() {
        val action404 = ErrorClassifier.classifyCodes(
            errorCode = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            httpStatusCode = 404,
            attemptIndex = 0
        )
        assertTrue(action404 is PlaybackRecoveryAction.StreamUnavailable)
        val unavailable404 = action404 as PlaybackRecoveryAction.StreamUnavailable
        assertEquals(404, unavailable404.httpStatusCode)
        assertTrue(unavailable404.preferAlternateFeed)

        val action410 = ErrorClassifier.classifyCodes(
            errorCode = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            httpStatusCode = 410,
            attemptIndex = 0
        )
        assertTrue(action410 is PlaybackRecoveryAction.StreamUnavailable)
        assertEquals(410, (action410 as PlaybackRecoveryAction.StreamUnavailable).httpStatusCode)
    }

    @Test
    fun behindLiveWindowMapsToBehindLiveWindowAction() {
        val action = ErrorClassifier.classifyCodes(
            errorCode = PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW,
            httpStatusCode = null,
            attemptIndex = 0
        )
        assertTrue(action is PlaybackRecoveryAction.BehindLiveWindow)
    }

    @Test
    fun decoderAndAudioTrackErrorsMapToDecoderFallback() {
        val decoderCodes = listOf(
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED
        )
        for (code in decoderCodes) {
            val action = ErrorClassifier.classifyCodes(
                errorCode = code,
                httpStatusCode = null,
                attemptIndex = 0
            )
            assertTrue("Expected DecoderFallback for code=$code", action is PlaybackRecoveryAction.DecoderFallback)
            assertTrue((action as PlaybackRecoveryAction.DecoderFallback).suggestAlternateQuality)
        }
    }

    @Test
    fun transientNetworkErrorsUseBoundedExponentialBackoffThenFatal() {
        val attempt0 = ErrorClassifier.classifyCodes(
            errorCode = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            httpStatusCode = null,
            attemptIndex = 0
        )
        assertTrue(attempt0 is PlaybackRecoveryAction.TransientNetwork)
        assertEquals(1_000L, (attempt0 as PlaybackRecoveryAction.TransientNetwork).retryDelayMs)
        assertEquals(0, attempt0.attemptIndex)
        assertEquals(3, attempt0.maxRetries)

        val attempt1 = ErrorClassifier.classifyCodes(
            errorCode = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            httpStatusCode = null,
            attemptIndex = 1
        )
        assertTrue(attempt1 is PlaybackRecoveryAction.TransientNetwork)
        assertEquals(2_000L, (attempt1 as PlaybackRecoveryAction.TransientNetwork).retryDelayMs)

        val attempt2 = ErrorClassifier.classifyCodes(
            errorCode = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            httpStatusCode = 503,
            attemptIndex = 2
        )
        assertTrue(attempt2 is PlaybackRecoveryAction.TransientNetwork)
        assertEquals(4_000L, (attempt2 as PlaybackRecoveryAction.TransientNetwork).retryDelayMs)

        val attempt3 = ErrorClassifier.classifyCodes(
            errorCode = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            httpStatusCode = null,
            attemptIndex = 3,
            fallbackMessage = "Timed out"
        )
        assertTrue(attempt3 is PlaybackRecoveryAction.FatalError)
        assertEquals("Timed out", (attempt3 as PlaybackRecoveryAction.FatalError).userMessage)
    }

    @Test
    fun extractHttpStatusCodeReturnsNullForNonHttpThrowables() {
        assertNull(ErrorClassifier.extractHttpStatusCode(null))
        assertNull(ErrorClassifier.extractHttpStatusCode(IllegalStateException("generic", RuntimeException("cause"))))
    }
}
