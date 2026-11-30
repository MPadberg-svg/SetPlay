package com.example.util

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import com.example.BuildConfig

enum class SetPlayEdition {
    PHONE,
    TV
}

data class EditionPolicy(
    val edition: SetPlayEdition,
    val allowInAppPip: Boolean,
    val allowSystemPip: Boolean,
    val enableTvHostAutoStart: Boolean,
    val coilMemoryCachePercent: Double,
    val enableCrossfade: Boolean,
    val minBodySp: Float,
    val minBadgeSp: Float
)

object EditionResolver {
    @Volatile
    var runtimeEditionOverride: SetPlayEdition? = null

    private val PHONE_POLICY = EditionPolicy(
        edition = SetPlayEdition.PHONE,
        allowInAppPip = true,
        allowSystemPip = true,
        enableTvHostAutoStart = false,
        coilMemoryCachePercent = 0.18,
        enableCrossfade = true,
        minBodySp = 12f,
        minBadgeSp = 10f
    )

    private val TV_POLICY = EditionPolicy(
        edition = SetPlayEdition.TV,
        allowInAppPip = false,
        allowSystemPip = false,
        enableTvHostAutoStart = true,
        coilMemoryCachePercent = 0.10,
        enableCrossfade = false,
        minBodySp = 14f,
        minBadgeSp = 12f
    )

    fun resolveEdition(context: Context): SetPlayEdition {
        runtimeEditionOverride?.let { return it }

        if (BuildConfig.DEVICE_EDITION.equals("TV", ignoreCase = true)) {
            return SetPlayEdition.TV
        }

        val uiModeManager = runCatching {
            context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        }.getOrNull()
        if (uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) {
            return SetPlayEdition.TV
        }

        return SetPlayEdition.PHONE
    }

    fun policyFor(edition: SetPlayEdition): EditionPolicy {
        return when (edition) {
            SetPlayEdition.PHONE -> PHONE_POLICY
            SetPlayEdition.TV -> TV_POLICY
        }
    }

    fun resolvePolicy(context: Context): EditionPolicy {
        return policyFor(resolveEdition(context))
    }
}
