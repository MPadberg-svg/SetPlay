package com.example

import com.example.ui.components.SetPlayBrandSymbol
import com.example.ui.components.resolveLogoTransitionDurationMs
import com.example.ui.components.resolveSetPlayLogoSpec
import com.example.ui.viewmodel.AppScreen
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PH-14 Phase 2 (T-054) Shared SetPlayBrandLogo & Section-Aware Brand Motion Tests:
 * (a) `resolveSetPlayLogoSpec` returns distinct symbols for the 5 primary sections
 *     (`HOME`, `LIVE_TV`, `MOVIES`, `SERIES`, `FAVORITES`) and `CLASSIC_PLAY` for utility pages,
 * (b) `resolveLogoTransitionDurationMs` returns `0` when `reducedMotion=true`, `200` on TV, and `280` on Phone,
 * (c) static checks confirming `MainActivity.kt` uses `SetPlayBrandLogo` and `SetPlayCompactEmblem`
 *     and no longer wires `setplay_creative_wordmark` to `onCastOrAccountsClick`.
 */
class SetPlayBrandLogoTest {

    private fun resolveMainFile(relPath: String): File {
        val candidates = listOf(
            File("app/src/main/java/com/example/$relPath"),
            File("src/main/java/com/example/$relPath"),
            File("../app/src/main/java/com/example/$relPath")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate main source file: $relPath")
    }

    @Test
    fun resolveSetPlayLogoSpec_mapsDistinctSymbolsAndSectionLabels() {
        val homeSpec = resolveSetPlayLogoSpec(AppScreen.HOME)
        val liveSpec = resolveSetPlayLogoSpec(AppScreen.LIVE_TV)
        val moviesSpec = resolveSetPlayLogoSpec(AppScreen.MOVIES)
        val seriesSpec = resolveSetPlayLogoSpec(AppScreen.SERIES)
        val favoritesSpec = resolveSetPlayLogoSpec(AppScreen.FAVORITES)
        val playlistsSpec = resolveSetPlayLogoSpec(AppScreen.PLAYLISTS)
        val parentalSpec = resolveSetPlayLogoSpec(AppScreen.PARENTAL_SETTINGS)

        assertEquals(SetPlayBrandSymbol.KICKOFF_SPARK, homeSpec.symbol)
        assertEquals("KICKOFF", homeSpec.sectionLabel)

        assertEquals(SetPlayBrandSymbol.LIVE_BROADCAST, liveSpec.symbol)
        assertEquals("LIVE TV", liveSpec.sectionLabel)

        assertEquals(SetPlayBrandSymbol.MOVIES_APERTURE, moviesSpec.symbol)
        assertEquals("MOVIES", moviesSpec.sectionLabel)

        assertEquals(SetPlayBrandSymbol.SERIES_STACK, seriesSpec.symbol)
        assertEquals("SERIES", seriesSpec.sectionLabel)

        assertEquals(SetPlayBrandSymbol.FAVORITES_GLEAM, favoritesSpec.symbol)
        assertEquals("FAVORITES", favoritesSpec.sectionLabel)

        val primarySymbols = setOf(
            homeSpec.symbol,
            liveSpec.symbol,
            moviesSpec.symbol,
            seriesSpec.symbol,
            favoritesSpec.symbol
        )
        assertEquals("Expected 5 distinct symbols across the 5 primary tabs", 5, primarySymbols.size)

        assertEquals(SetPlayBrandSymbol.CLASSIC_PLAY, playlistsSpec.symbol)
        assertEquals("ACCOUNTS", playlistsSpec.sectionLabel)

        assertEquals(SetPlayBrandSymbol.CLASSIC_PLAY, parentalSpec.symbol)
        assertEquals("PARENTAL", parentalSpec.sectionLabel)
    }

    @Test
    fun resolveLogoTransitionDurationMs_respectsReducedMotionAndEdition() {
        assertEquals(0, resolveLogoTransitionDurationMs(isTv = false, reducedMotion = true))
        assertEquals(0, resolveLogoTransitionDurationMs(isTv = true, reducedMotion = true))
        assertEquals(200, resolveLogoTransitionDurationMs(isTv = true, reducedMotion = false))
        assertEquals(280, resolveLogoTransitionDurationMs(isTv = false, reducedMotion = false))
    }

    @Test
    fun staticSourceCheck_mainActivityUsesSetPlayBrandLogoAndNavigatesHome() {
        val mainActivityText = resolveMainFile("MainActivity.kt").readText()
        val brandLogoText = resolveMainFile("ui/components/SetPlayBrandLogo.kt").readText()

        assertTrue(
            "Expected MainActivity.kt to render SetPlayBrandLogo",
            mainActivityText.contains("SetPlayBrandLogo(")
        )
        assertTrue(
            "Expected MainActivity.kt to render SetPlayCompactEmblem in TvLeftNavigationRail",
            mainActivityText.contains("SetPlayCompactEmblem(")
        )
        assertTrue(
            "Expected SetPlayBrandLogo.kt to preserve testTag(\"setplay_creative_wordmark\")",
            brandLogoText.contains("testTag(\"setplay_creative_wordmark\")")
        )
        assertFalse(
            "Expected MainActivity.kt not to duplicate setplay_creative_wordmark inline",
            mainActivityText.contains("testTag(\"setplay_creative_wordmark\")")
        )
        assertTrue(
            "Expected TopStreamingBar wordmark tap to call onNavigateHome()",
            mainActivityText.contains("onNavigateHome()")
        )
    }
}
