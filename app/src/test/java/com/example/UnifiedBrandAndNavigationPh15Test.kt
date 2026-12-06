package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalBottomOverlayPadding
import com.example.ui.theme.resolveSectionPalette
import com.example.ui.viewmodel.AppScreen
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * PH-15 Phase 3 (T-060) Unified Brand, Theme & Navigation Verification:
 * (a) Automated WCAG 2.1 sRGB contrast math verifying primaryAccent vs baseSurface >= 4.0:1
 *     across ALL 7 AppScreen values (including LIVE_TV #FF4D5E and SERIES #4CD4CF).
 * (b) LocalBottomOverlayPadding is overridden to 0.dp on the Android TV shell.
 * (c) Static architecture assertions for drawWithCache, IntrinsicSize.Max (zero .width(96.dp)),
 *     rememberSaveableStateHolder, and TvOverscanContainer (48.dp / 27.dp).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UnifiedBrandAndNavigationPh15Test {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun resolveMainFile(relPath: String): File {
        val candidates = listOf(
            File("app/src/main/java/com/example/$relPath"),
            File("src/main/java/com/example/$relPath"),
            File("../app/src/main/java/com/example/$relPath")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate main source file: $relPath")
    }

    private fun srgbChannelToLinear(channel: Float): Double {
        val c = channel.toDouble().coerceIn(0.0, 1.0)
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun relativeLuminance(color: Color): Double {
        val r = srgbChannelToLinear(color.red)
        val g = srgbChannelToLinear(color.green)
        val b = srgbChannelToLinear(color.blue)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun wcagContrastRatio(foreground: Color, background: Color): Double {
        val l1 = relativeLuminance(foreground)
        val l2 = relativeLuminance(background)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    @Test
    fun resolveSectionPalette_meetsWcagContrastAcrossAll7AppScreens() {
        assertEquals(7, AppScreen.entries.size)

        // Verify explicit WCAG-upgraded Live TV & Series accents
        assertEquals(Color(0xFFFF4D5E), resolveSectionPalette(AppScreen.LIVE_TV).primaryAccent)
        assertEquals(Color(0xFF4CD4CF), resolveSectionPalette(AppScreen.SERIES).primaryAccent)

        AppScreen.entries.forEach { screen ->
            val palette = resolveSectionPalette(screen)
            val ratio = wcagContrastRatio(palette.primaryAccent, palette.baseSurface)
            assertTrue(
                "WCAG 2.1 contrast failed for ${screen.name}: ratio=${"%.2f".format(ratio)} (< 4.0:1)",
                ratio >= 4.0
            )
        }
    }

    @Test
    fun tvShell_overridesLocalBottomOverlayPaddingToZeroDp() {
        var observedPadding: Dp = (-1).dp
        composeTestRule.setContent {
            CompositionLocalProvider(LocalBottomOverlayPadding provides 0.dp) {
                TvOverscanContainer {
                    observedPadding = LocalBottomOverlayPadding.current
                }
            }
        }
        composeTestRule.waitForIdle()
        assertEquals(0.dp, observedPadding)

        val mainActivityText = resolveMainFile("MainActivity.kt").readText()
        assertTrue(
            "Expected TV shell in MainActivity.kt to provide LocalBottomOverlayPadding = 0.dp",
            mainActivityText.contains("CompositionLocalProvider(LocalBottomOverlayPadding provides 0.dp)")
        )
    }

    @Test
    fun staticChecks_brandLogoNavIconsAndShellInvariants() {
        val brandLogoSrc = resolveMainFile("ui/components/SetPlayBrandLogo.kt").readText()
        val navIconsSrc = resolveMainFile("ui/components/SetPlayNavIcons.kt").readText()
        val mainActivitySrc = resolveMainFile("MainActivity.kt").readText()

        // SetPlayBrandLogo.kt: L1 Faceted Prism Core via drawWithCache + IntrinsicSize.Max, no .width(96.dp)
        assertTrue(
            "SetPlayBrandLogo.kt must render prism inside Modifier.drawWithCache",
            brandLogoSrc.contains("drawWithCache")
        )
        assertTrue(
            "SetPlayBrandLogo.kt must size underline via IntrinsicSize.Max",
            brandLogoSrc.contains("IntrinsicSize.Max")
        )
        assertFalse(
            "SetPlayBrandLogo.kt must not contain hardcoded overhanging .width(96.dp)",
            brandLogoSrc.contains(".width(96.dp)")
        )

        // MainActivity.kt: rememberSaveableStateHolder + TvOverscanContainer (48.dp / 27.dp) + zero-reflow overlay rail
        assertTrue(
            "MainActivity.kt must retain tab scroll state with rememberSaveableStateHolder",
            mainActivitySrc.contains("rememberSaveableStateHolder()")
        )
        assertTrue(
            "MainActivity.kt must define and use TvOverscanContainer with 48.dp horizontal / 27.dp vertical padding",
            mainActivitySrc.contains("fun TvOverscanContainer(") &&
                mainActivitySrc.contains("horizontal = 48.dp, vertical = 27.dp")
        )
        assertTrue(
            "MainActivity.kt must preserve all locked navigation testTags",
            mainActivitySrc.contains("testTag(\"bottom_nav\")") &&
                mainActivitySrc.contains("testTag(\"tv_left_navigation_rail\")") &&
                mainActivitySrc.contains("testTag(\"top_tv_sync_btn\")") &&
                mainActivitySrc.contains("testTag(\"top_playlists_btn\")") &&
                mainActivitySrc.contains("testTag(\"tv_rail_parental_lock_btn\")") &&
                mainActivitySrc.contains("testTag(\"tv_rail_sync_status_pod\")")
        )

        // SetPlayNavIcons.kt: all 5 Canvas nav icons cached via drawWithCache & honor LocalReducedMotion
        assertTrue(
            "SetPlayNavIcons.kt must cache geometry via drawWithCache",
            navIconsSrc.contains("drawWithCache")
        )
        assertTrue(
            "SetPlayNavIcons.kt must honor LocalReducedMotion",
            navIconsSrc.contains("LocalReducedMotion.current")
        )
    }
}
