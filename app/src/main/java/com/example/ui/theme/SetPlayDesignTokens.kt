package com.example.ui.theme

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.dp
import com.example.ui.viewmodel.AppScreen

/**
 * Shared dynamic bottom overlay clearance measured from the Phone shell
 * (`LiquidPrismBottomNav` + `TvSyncCompanionBar` + `WindowInsets.navigationBars`).
 */
val LocalBottomOverlayPadding = compositionLocalOf { 96.dp }

object SetPlaySpacing {
    val Xs = 4.dp
    val Sm = 8.dp
    val Md = 12.dp
    val Lg = 16.dp
    val Xl = 24.dp
}

object SetPlayRadius {
    val Sm = 10.dp
    val Md = 14.dp
    val Lg = 20.dp
}

/**
 * Returns true ONLY for primary bottom-tab destinations (`HOME`, `LIVE_TV`, `MOVIES`, `SERIES`, `FAVORITES`),
 * and false for utility destinations (`PLAYLISTS`, `PARENTAL_SETTINGS`).
 */
fun shouldShowPhoneBottomNav(screen: AppScreen): Boolean = when (screen) {
    AppScreen.HOME,
    AppScreen.LIVE_TV,
    AppScreen.MOVIES,
    AppScreen.SERIES,
    AppScreen.FAVORITES -> true
    AppScreen.PLAYLISTS,
    AppScreen.PARENTAL_SETTINGS -> false
}

/**
 * Pure JVM-testable helper resolving effective bottom clearance in dp:
 * - On primary tabs: `(measuredOverlayDp + extraClearanceDp).coerceAtLeast(navBarInsetDp + 24f)`
 * - On utility pages: `(navBarInsetDp + 24f)`
 */
fun resolveEffectiveBottomPaddingDp(
    isPrimaryTab: Boolean,
    measuredOverlayDp: Float,
    navBarInsetDp: Float,
    extraClearanceDp: Float = 16f
): Float {
    val minNavClearance = navBarInsetDp + 24f
    return if (isPrimaryTab) {
        (measuredOverlayDp + extraClearanceDp).coerceAtLeast(minNavClearance)
    } else {
        minNavClearance
    }
}
