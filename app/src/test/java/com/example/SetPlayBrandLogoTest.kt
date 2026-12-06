package com.example

import com.example.ui.components.resolveLogoTransitionDurationMs
import com.example.ui.components.resolveSetPlayLogoSpec
import com.example.ui.theme.resolveSectionPalette
import com.example.ui.viewmodel.AppScreen
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Shared SetPlayBrandLogo (L1 Faceted Prism Core) & SectionThemeState Alignment Tests:
 * (a) `resolveSetPlayLogoSpec` derives WCAG-verified accents from `resolveSectionPalette` across all 7 AppScreen values,
 * (b) `resolveLogoTransitionDurationMs` returns `0` when `reducedMotion=true`, `180` on TV, and `240` on Phone,
 * (c) static checks confirming `MainActivity.kt` uses `SetPlayBrandLogo` and `SetPlayCompactEmblem`,
 *     wires wordmark tap to `onNavigateHome()`, and `SetPlayBrandLogo.kt` uses `IntrinsicSize.Max` without `.width(96.dp)`.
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
    fun resolveSetPlayLogoSpec_alignsWithUnifiedSectionPaletteAndLabels() {
        val expectedLabels = mapOf(
            AppScreen.HOME to "KICKOFF",
            AppScreen.LIVE_TV to "LIVE TV",
            AppScreen.MOVIES to "MOVIES",
            AppScreen.SERIES to "SERIES",
            AppScreen.FAVORITES to "FAVORITES",
            AppScreen.PLAYLISTS to "ACCOUNTS",
            AppScreen.PARENTAL_SETTINGS to "PARENTAL"
        )

        AppScreen.entries.forEach { screen ->
            val spec = resolveSetPlayLogoSpec(screen)
            val palette = resolveSectionPalette(screen)
            assertEquals(expectedLabels[screen], spec.sectionLabel)
            assertEquals(palette.primaryAccent, spec.primaryAccent)
            assertEquals(palette.highlightAccent, spec.highlightAccent)
            assertEquals(listOf(palette.primaryAccent, palette.highlightAccent), spec.underlineStops)
        }
    }

    @Test
    fun resolveLogoTransitionDurationMs_respectsReducedMotionAndEdition() {
        assertEquals(0, resolveLogoTransitionDurationMs(isTv = false, reducedMotion = true))
        assertEquals(0, resolveLogoTransitionDurationMs(isTv = true, reducedMotion = true))
        assertEquals(180, resolveLogoTransitionDurationMs(isTv = true, reducedMotion = false))
        assertEquals(240, resolveLogoTransitionDurationMs(isTv = false, reducedMotion = false))
    }

    @Test
    fun staticSourceCheck_mainActivityUsesSetPlayBrandLogoAndFacetedPrismCore() {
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
        assertTrue(
            "Expected SetPlayBrandLogo.kt to use L1 Faceted Prism Core inside drawWithCache",
            brandLogoText.contains("drawWithCache") && brandLogoText.contains("IntrinsicSize.Max")
        )
        assertFalse(
            "Expected hardcoded overhanging .width(96.dp) underline to be removed",
            brandLogoText.contains(".width(96.dp)")
        )
    }
}
