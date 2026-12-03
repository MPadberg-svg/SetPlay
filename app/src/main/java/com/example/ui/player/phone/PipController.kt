package com.example.ui.player.phone

import android.app.Activity
import android.app.PictureInPictureParams
import android.os.Build
import android.util.Rational
import com.example.util.EditionPolicy

/**
 * Native Android 8+ / Android 12+ System Picture-in-Picture controller for Phone/Tablet
 * (`EditionPolicy.allowSystemPip == true`, strictly disabled on Android TV).
 *
 * Clamps arbitrary video dimensions (e.g. ultrawide 21:9, vertical 9:16, or 0x0 unknown)
 * into Android's mandatory PiP aspect ratio range `[1/2.39, 2.39]` so `PictureInPictureParams`
 * never throws `IllegalArgumentException`.
 */
object PipController {

    const val MIN_PIP_ASPECT_RATIO = 1.0 / 2.39 // ~0.41841
    const val MAX_PIP_ASPECT_RATIO = 2.39
    const val DEFAULT_NUMERATOR = 16
    const val DEFAULT_DENOMINATOR = 9
    private const val CLAMP_SCALE = 1000

    /**
     * Pure JVM-testable helper returning a `(numerator, denominator)` pair guaranteed to fall
     * within Android's valid PiP aspect ratio bounds `[1/2.39, 2.39]`, defaulting to `16:9`
     * when video dimensions are unknown (`<= 0`).
     */
    fun computeClampedAspectRatioPair(
        videoWidth: Int,
        videoHeight: Int
    ): Pair<Int, Int> {
        if (videoWidth <= 0 || videoHeight <= 0) {
            return DEFAULT_NUMERATOR to DEFAULT_DENOMINATOR
        }
        val ratio = videoWidth.toDouble() / videoHeight.toDouble()
        return when {
            ratio > MAX_PIP_ASPECT_RATIO -> {
                (MAX_PIP_ASPECT_RATIO * CLAMP_SCALE).toInt() to CLAMP_SCALE
            }
            ratio < MIN_PIP_ASPECT_RATIO -> {
                CLAMP_SCALE to (MAX_PIP_ASPECT_RATIO * CLAMP_SCALE).toInt()
            }
            else -> videoWidth to videoHeight
        }
    }

    fun computeClampedRational(
        videoWidth: Int,
        videoHeight: Int
    ): Rational {
        val (num, den) = computeClampedAspectRatioPair(videoWidth, videoHeight)
        return Rational(num, den)
    }

    fun shouldAutoEnterSystemPip(
        editionPolicy: EditionPolicy,
        hasActiveStream: Boolean,
        isPlaying: Boolean
    ): Boolean {
        return editionPolicy.allowSystemPip && hasActiveStream && isPlaying
    }

    fun updateActivityPipParams(
        activity: Activity?,
        editionPolicy: EditionPolicy,
        hasActiveStream: Boolean,
        isPlaying: Boolean,
        videoWidth: Int = 0,
        videoHeight: Int = 0
    ) {
        if (activity == null || !editionPolicy.allowSystemPip) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        runCatching {
            val builder = PictureInPictureParams.Builder()
                .setAspectRatio(computeClampedRational(videoWidth, videoHeight))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                builder.setAutoEnterEnabled(
                    shouldAutoEnterSystemPip(
                        editionPolicy = editionPolicy,
                        hasActiveStream = hasActiveStream,
                        isPlaying = isPlaying
                    )
                )
                builder.setSeamlessResizeEnabled(true)
            }
            activity.setPictureInPictureParams(builder.build())
        }
    }

    fun enterSystemPipNow(
        activity: Activity?,
        editionPolicy: EditionPolicy,
        hasActiveStream: Boolean,
        isPlaying: Boolean = true,
        videoWidth: Int = 0,
        videoHeight: Int = 0
    ): Boolean {
        if (activity == null || !editionPolicy.allowSystemPip || !hasActiveStream) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false

        return runCatching {
            val builder = PictureInPictureParams.Builder()
                .setAspectRatio(computeClampedRational(videoWidth, videoHeight))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                builder.setAutoEnterEnabled(
                    shouldAutoEnterSystemPip(
                        editionPolicy = editionPolicy,
                        hasActiveStream = hasActiveStream,
                        isPlaying = isPlaying
                    )
                )
                builder.setSeamlessResizeEnabled(true)
            }
            activity.enterPictureInPictureMode(builder.build())
        }.getOrDefault(false)
    }
}
