package com.example.ui.theme

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

/**
 * Reactive composition local reporting whether Android's system reduced-motion setting
 * (`Settings.Global.ANIMATOR_DURATION_SCALE == 0f`) is enabled.
 */
val LocalReducedMotion = staticCompositionLocalOf { false }

private fun readAnimatorScaleIsReduced(contentResolver: android.content.ContentResolver): Boolean {
    return runCatching {
        Settings.Global.getFloat(
            contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f
    }.getOrDefault(false)
}

/**
 * Observes `Settings.Global.ANIMATOR_DURATION_SCALE` reactively via a [ContentObserver]
 * with a safe `runCatching` fallback to `false`.
 */
@Composable
fun rememberReducedMotionState(): Boolean {
    val context = LocalContext.current
    var isReducedMotion by remember(context) {
        mutableStateOf(readAnimatorScaleIsReduced(context.contentResolver))
    }

    DisposableEffect(context) {
        val resolver = context.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                isReducedMotion = readAnimatorScaleIsReduced(resolver)
            }
        }
        val uri = runCatching {
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        }.getOrNull()

        if (uri != null) {
            runCatching {
                resolver.registerContentObserver(uri, false, observer)
            }
        }

        onDispose {
            runCatching {
                resolver.unregisterContentObserver(observer)
            }
        }
    }

    return isReducedMotion
}
