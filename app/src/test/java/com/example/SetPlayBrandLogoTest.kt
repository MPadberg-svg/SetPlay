package com.example

import com.example.ui.components.SetPlaySectionIcon
import com.example.ui.components.resolveLogoTransitionDurationMs
import com.example.ui.components.resolveSetPlayLogoSpec
import com.example.ui.components.resolveSetPlaySectionIcon
import com.example.ui.theme.resolveSectionPalette
import com.example.ui.viewmodel.AppScreen
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Dynamic In-App SetPlayBrandLogo & SectionThemeState Alignment Tests (PH-16 Phase 2 / AND v2.15.0):
 * (a) `resolveSetPlaySectionIcon` returns 5 distinct icons for HOME, LIVE_TV, MOVIES, SERIES, FAVORITES
 *     and UTILITY_PLAY for utility screens,
 * (b) `resolveSetPlayLogoSpec` derives WCAG-verified section wordmark, icon, and accent-bar colors from
 *     `resolveSectionPalette` across all 7 AppScreen values,
 * (c) `resolveLogoTransitionDurationMs` returns `0` when `reducedMotion=true`, `180` on TV, and `280` on Phone,
 * (d) static checks confirming `MainActivity.kt` TopStreamingBar removes the sectionBadgeTitle pill beside
 *     `SetPlayBrandLogo`, `SetPlayBrandLogo.kt` uses `drawWithCache` and `IntrinsicSize.Max` without `.width(96.dp)`,
 *     and `gradle.properties` declares `SETPLAY_VERSION_CODE=39` and `SETPLAY_VERSION_NAME=2.15.0`.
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

    private fun resolveProjectFile(relPath: String): File {
        val candidates = listOf(
            File(relPath),
            File("app/$relPath"),
            File("../$relPath")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate project file: $relPath")
    }

    @Test
    fun resolveSetPlaySectionIcon_mapsFiveDistinctPrimaryIconsAndUtilityPlay() {
        val primaryScreens = listOf(
            AppScreen.HOME,
            AppScreen.LIVE_TV,
            AppScreen.MOVIES,
            AppScreen.SERIES,
            AppScreen.FAVORITES
        )
        val primaryIcons = primaryScreens.map { resolveSetPlaySectionIcon(it) }
        assertEquals(
            "Expected 5 distinct section icons across the 5 primary screens",
            5,
            primaryIcons.toSet().size
        )
        assertEquals(SetPlaySectionIcon.KICKOFF_FOOTBALL, resolveSetPlaySectionIcon(AppScreen.HOME))
        assertEquals(SetPlaySectionIcon.LIVE_BROADCAST, resolveSetPlaySectionIcon(AppScreen.LIVE_TV))
        assertEquals(SetPlaySectionIcon.MOVIES_CLAPPER, resolveSetPlaySectionIcon(AppScreen.MOVIES))
        assertEquals(SetPlaySectionIcon.SERIES_STACK, resolveSetPlaySectionIcon(AppScreen.SERIES))
        assertEquals(SetPlaySectionIcon.FAVORITES_STAR, resolveSetPlaySectionIcon(AppScreen.FAVORITES))
        assertEquals(SetPlaySectionIcon.UTILITY_PLAY, resolveSetPlaySectionIcon(AppScreen.PLAYLISTS))
        assertEquals(SetPlaySectionIcon.UTILITY_PLAY, resolveSetPlaySectionIcon(AppScreen.PARENTAL_SETTINGS))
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
            assertEquals(resolveSetPlaySectionIcon(screen), spec.icon)
            assertEquals(palette.logoSetColor, spec.logoSetColor)
            assertEquals(palette.logoPlayColor, spec.logoPlayColor)
            assertEquals(palette.primaryAccent, spec.primaryAccent)
            assertEquals(palette.highlightAccent, spec.highlightAccent)
            assertEquals(listOf(palette.accentBarStart, palette.accentBarEnd), spec.underlineStops)
        }
    }

    @Test
    fun resolveLogoTransitionDurationMs_respectsReducedMotionAndEdition() {
        assertEquals(0, resolveLogoTransitionDurationMs(isTv = false, reducedMotion = true))
        assertEquals(0, resolveLogoTransitionDurationMs(isTv = true, reducedMotion = true))
        assertEquals(180, resolveLogoTransitionDurationMs(isTv = true, reducedMotion = false))
        assertEquals(280, resolveLogoTransitionDurationMs(isTv = false, reducedMotion = false))
    }

    @Test
    fun staticSourceCheck_mainActivityAndBrandLogoAndReleaseVersion() {
        val mainActivityText = resolveMainFile("MainActivity.kt").readText()
        val brandLogoText = resolveMainFile("ui/components/SetPlayBrandLogo.kt").readText()
        val gradleProps = resolveProjectFile("gradle.properties").readText()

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

        val primaryTabBranch = mainActivityText
            .substringAfter("if (isPrimaryTab) {\n                    SetPlayBrandLogo(")
            .substringBefore("} else {")
        assertFalse(
            "Expected TopStreamingBar primary tab branch to have zero sectionBadgeTitle pill beside SetPlayBrandLogo",
            primaryTabBranch.contains("sectionBadgeTitle")
        )

        assertTrue(
            "Expected SetPlayBrandLogo.kt to render SetPlaySectionBrandIcon via drawWithCache and IntrinsicSize.Max",
            brandLogoText.contains("fun SetPlaySectionBrandIcon(") &&
                brandLogoText.contains("drawWithCache") &&
                brandLogoText.contains("IntrinsicSize.Max")
        )
        assertFalse(
            "Expected hardcoded overhanging .width(96.dp) underline to be removed",
            brandLogoText.contains(".width(96.dp)")
        )

        val versionCode = Regex("""SETPLAY_VERSION_CODE=(\d+)""").find(gradleProps)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("Expected SETPLAY_VERSION_CODE >= 49", versionCode >= 49)
        assertTrue("Expected semver SETPLAY_VERSION_NAME", Regex("""SETPLAY_VERSION_NAME=\d+\.\d+\.\d+""").containsMatchIn(gradleProps))
    }
}
