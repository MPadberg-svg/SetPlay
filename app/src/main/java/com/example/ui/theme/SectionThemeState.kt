package com.example.ui.theme

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.example.ui.viewmodel.AppScreen

/**
 * WCAG-verified per-section color tokens for SetPlay's unified surface, floating glass dock,
 * section-adaptive wordmark ("Set" + "Play"), central section brand icon, and gradient accent bar.
 */
@Immutable
data class SectionPaletteTokens(
    val baseSurface: Color,
    val dockGlassSurface: Color,
    val primaryAccent: Color,
    val highlightAccent: Color,
    val labelOnPill: Color,
    val logoSetColor: Color,
    val logoPlayColor: Color,
    val accentBarStart: Color,
    val accentBarEnd: Color
)

@Immutable
data class SectionThemeState(
    val screen: AppScreen,
    val baseSurface: Color,
    val dockGlassSurface: Color,
    val primaryAccent: Color,
    val highlightAccent: Color,
    val labelOnPill: Color,
    val logoSetColor: Color,
    val logoPlayColor: Color,
    val accentBarStart: Color,
    val accentBarEnd: Color
)

fun resolveSectionPalette(screen: AppScreen): SectionPaletteTokens = when (screen) {
    AppScreen.HOME -> SectionPaletteTokens(
        baseSurface = Color(0xFF070B0A),
        dockGlassSurface = Color(0xFF071915),
        primaryAccent = Color(0xFF10B981),
        highlightAccent = Color(0xFFD4FF33),
        labelOnPill = Color(0xFF070B0A),
        logoSetColor = Color(0xFFECFDF5),
        logoPlayColor = Color(0xFFA3E635),
        accentBarStart = Color(0xFF10B981),
        accentBarEnd = Color(0xFFD4FF33)
    )
    AppScreen.LIVE_TV -> SectionPaletteTokens(
        baseSurface = Color(0xFF1F313B),
        dockGlassSurface = Color(0xFF241016),
        primaryAccent = Color(0xFFFF4D5E),
        highlightAccent = Color(0xFFF5B041),
        labelOnPill = Color(0xFFFFFFFF),
        logoSetColor = Color(0xFFFFF1F2),
        logoPlayColor = Color(0xFFFF6B7A),
        accentBarStart = Color(0xFFFF4D5E),
        accentBarEnd = Color(0xFFF5B041)
    )
    AppScreen.MOVIES -> SectionPaletteTokens(
        baseSurface = Color(0xFF213A58),
        dockGlassSurface = Color(0xFF0B1B2E),
        primaryAccent = Color(0xFF09D1C7),
        highlightAccent = Color(0xFF46DFB1),
        labelOnPill = Color(0xFF07131A),
        logoSetColor = Color(0xFFECFEFF),
        logoPlayColor = Color(0xFF38BDF8),
        accentBarStart = Color(0xFF09D1C7),
        accentBarEnd = Color(0xFF46DFB1)
    )
    AppScreen.SERIES -> SectionPaletteTokens(
        baseSurface = Color(0xFF113B3A),
        dockGlassSurface = Color(0xFF09201F),
        primaryAccent = Color(0xFF4CD4CF),
        highlightAccent = Color(0xFFB7E6E5),
        labelOnPill = Color(0xFF071A1A),
        logoSetColor = Color(0xFFF0FDFA),
        logoPlayColor = Color(0xFF5EEAD4),
        accentBarStart = Color(0xFF4CD4CF),
        accentBarEnd = Color(0xFFB7E6E5)
    )
    AppScreen.FAVORITES -> SectionPaletteTokens(
        baseSurface = Color(0xFF051F20),
        dockGlassSurface = Color(0xFF0A1E19),
        primaryAccent = Color(0xFF8EB69B),
        highlightAccent = Color(0xFFF6E8C8),
        labelOnPill = Color(0xFF071412),
        logoSetColor = Color(0xFFFEFCE8),
        logoPlayColor = Color(0xFFEAB308),
        accentBarStart = Color(0xFF8EB69B),
        accentBarEnd = Color(0xFFF6E8C8)
    )
    AppScreen.PLAYLISTS,
    AppScreen.PARENTAL_SETTINGS -> SectionPaletteTokens(
        baseSurface = Color(0xFF141619),
        dockGlassSurface = Color(0xFF141619),
        primaryAccent = Color(0xFFD4A238),
        highlightAccent = Color(0xFFF6E8C8),
        labelOnPill = Color(0xFF141619),
        logoSetColor = Color(0xFFF8FAFC),
        logoPlayColor = Color(0xFFD4A238),
        accentBarStart = Color(0xFFD4A238),
        accentBarEnd = Color(0xFFF6E8C8)
    )
}

fun resolveSectionThemeDurationMs(isTv: Boolean, reducedMotion: Boolean): Int {
    if (reducedMotion) return 0
    return if (isTv) 180 else 280
}

private fun SectionPaletteTokens.toState(screen: AppScreen): SectionThemeState = SectionThemeState(
    screen = screen,
    baseSurface = baseSurface,
    dockGlassSurface = dockGlassSurface,
    primaryAccent = primaryAccent,
    highlightAccent = highlightAccent,
    labelOnPill = labelOnPill,
    logoSetColor = logoSetColor,
    logoPlayColor = logoPlayColor,
    accentBarStart = accentBarStart,
    accentBarEnd = accentBarEnd
)

val LocalSectionTheme = compositionLocalOf {
    resolveSectionPalette(AppScreen.HOME).toState(AppScreen.HOME)
}

/**
 * Single coordinated `updateTransition(currentScreen)` driving all section palette colors in lockstep
 * (280ms Mobile / 180ms TV / 0ms reducedMotion).
 */
@Composable
fun rememberSectionThemeState(
    currentScreen: AppScreen,
    isTv: Boolean,
    reducedMotion: Boolean
): SectionThemeState {
    val durationMs = remember(isTv, reducedMotion) {
        resolveSectionThemeDurationMs(isTv = isTv, reducedMotion = reducedMotion)
    }
    val transition = updateTransition(
        targetState = currentScreen,
        label = "setplay_section_theme_transition"
    )
    val baseSurface by transition.animateColor(
        transitionSpec = { tween(durationMillis = durationMs) },
        label = "section_base_surface"
    ) { screen -> resolveSectionPalette(screen).baseSurface }

    val dockGlassSurface by transition.animateColor(
        transitionSpec = { tween(durationMillis = durationMs) },
        label = "section_dock_glass_surface"
    ) { screen -> resolveSectionPalette(screen).dockGlassSurface }

    val primaryAccent by transition.animateColor(
        transitionSpec = { tween(durationMillis = durationMs) },
        label = "section_primary_accent"
    ) { screen -> resolveSectionPalette(screen).primaryAccent }

    val highlightAccent by transition.animateColor(
        transitionSpec = { tween(durationMillis = durationMs) },
        label = "section_highlight_accent"
    ) { screen -> resolveSectionPalette(screen).highlightAccent }

    val labelOnPill by transition.animateColor(
        transitionSpec = { tween(durationMillis = durationMs) },
        label = "section_label_on_pill"
    ) { screen -> resolveSectionPalette(screen).labelOnPill }

    val logoSetColor by transition.animateColor(
        transitionSpec = { tween(durationMillis = durationMs) },
        label = "section_logo_set_color"
    ) { screen -> resolveSectionPalette(screen).logoSetColor }

    val logoPlayColor by transition.animateColor(
        transitionSpec = { tween(durationMillis = durationMs) },
        label = "section_logo_play_color"
    ) { screen -> resolveSectionPalette(screen).logoPlayColor }

    val accentBarStart by transition.animateColor(
        transitionSpec = { tween(durationMillis = durationMs) },
        label = "section_accent_bar_start"
    ) { screen -> resolveSectionPalette(screen).accentBarStart }

    val accentBarEnd by transition.animateColor(
        transitionSpec = { tween(durationMillis = durationMs) },
        label = "section_accent_bar_end"
    ) { screen -> resolveSectionPalette(screen).accentBarEnd }

    return SectionThemeState(
        screen = currentScreen,
        baseSurface = baseSurface,
        dockGlassSurface = dockGlassSurface,
        primaryAccent = primaryAccent,
        highlightAccent = highlightAccent,
        labelOnPill = labelOnPill,
        logoSetColor = logoSetColor,
        logoPlayColor = logoPlayColor,
        accentBarStart = accentBarStart,
        accentBarEnd = accentBarEnd
    )
}
