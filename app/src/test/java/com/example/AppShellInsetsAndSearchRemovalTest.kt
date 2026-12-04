package com.example

import com.example.ui.theme.resolveEffectiveBottomPaddingDp
import com.example.ui.theme.shouldShowPhoneBottomNav
import com.example.ui.viewmodel.AppScreen
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PH-14 Phase 1 (T-053) App Shell Insets, Utility Back Bar & General Search Removal Tests:
 * (a) `shouldShowPhoneBottomNav` returns true for primary tabs (`HOME`, `LIVE_TV`, `MOVIES`, `SERIES`, `FAVORITES`)
 *     and false for utility screens (`PLAYLISTS`, `PARENTAL_SETTINGS`),
 * (b) `resolveEffectiveBottomPaddingDp` clears measured overlay + extra clearance on primary tabs
 *     and `navBarInset + 24dp` on utility pages,
 * (c) static checks confirming `GlobalSearchScreen.kt` is deleted, zero `GLOBAL_SEARCH` references remain
 *     in `app/src/main/`, and zero `"SetPlay Luxury Suite"` or `"VIP SECURE"` strings remain in `MainActivity.kt`.
 */
class AppShellInsetsAndSearchRemovalTest {

    private fun resolveMainRootDir(): File {
        val candidates = listOf(
            File("app/src/main/java/com/example"),
            File("src/main/java/com/example"),
            File("../app/src/main/java/com/example")
        )
        return candidates.firstOrNull { it.exists() && it.isDirectory }
            ?: error("Could not locate main source directory")
    }

    @Test
    fun shouldShowPhoneBottomNav_trueOnlyForFivePrimaryTabs() {
        assertTrue(shouldShowPhoneBottomNav(AppScreen.HOME))
        assertTrue(shouldShowPhoneBottomNav(AppScreen.LIVE_TV))
        assertTrue(shouldShowPhoneBottomNav(AppScreen.MOVIES))
        assertTrue(shouldShowPhoneBottomNav(AppScreen.SERIES))
        assertTrue(shouldShowPhoneBottomNav(AppScreen.FAVORITES))

        assertFalse(shouldShowPhoneBottomNav(AppScreen.PLAYLISTS))
        assertFalse(shouldShowPhoneBottomNav(AppScreen.PARENTAL_SETTINGS))
    }

    @Test
    fun resolveEffectiveBottomPaddingDp_computesPrimaryOverlayAndUtilityNavClearance() {
        assertEquals(
            112f,
            resolveEffectiveBottomPaddingDp(
                isPrimaryTab = true,
                measuredOverlayDp = 96f,
                navBarInsetDp = 24f,
                extraClearanceDp = 16f
            ),
            0.001f
        )

        // When measuredOverlayDp is 0 (before first layout pass), still clears at least navBarInset + 24f
        assertEquals(
            48f,
            resolveEffectiveBottomPaddingDp(
                isPrimaryTab = true,
                measuredOverlayDp = 0f,
                navBarInsetDp = 24f,
                extraClearanceDp = 16f
            ),
            0.001f
        )

        // Utility screens ignore bottom nav overlay and use navBarInset + 24f
        assertEquals(
            48f,
            resolveEffectiveBottomPaddingDp(
                isPrimaryTab = false,
                measuredOverlayDp = 108f,
                navBarInsetDp = 24f,
                extraClearanceDp = 16f
            ),
            0.001f
        )
    }

    @Test
    fun staticSourceChecks_globalSearchDeletedAndQuickMenuSimplified() {
        val mainRoot = resolveMainRootDir()
        val globalSearchFile = File(mainRoot, "ui/search/GlobalSearchScreen.kt")
        assertFalse(
            "Expected GlobalSearchScreen.kt to be deleted",
            globalSearchFile.exists()
        )

        val allKotlinFiles = mainRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("Expected non-empty main source tree", allKotlinFiles.isNotEmpty())

        allKotlinFiles.forEach { file ->
            val content = file.readText()
            assertFalse(
                "Expected zero GLOBAL_SEARCH references in ${file.name}",
                content.contains("GLOBAL_SEARCH")
            )
        }

        val mainActivityText = File(mainRoot, "MainActivity.kt").readText()
        assertFalse(
            "Expected 'SetPlay Luxury Suite' removed from MainActivity.kt",
            mainActivityText.contains("SetPlay Luxury Suite")
        )
        assertFalse(
            "Expected 'VIP SECURE' removed from MainActivity.kt",
            mainActivityText.contains("VIP SECURE")
        )
        assertTrue(
            "Expected 'Account & Tools' header in MainActivity.kt",
            mainActivityText.contains("Account & Tools")
        )
        assertTrue(
            "Expected utility back button testTag 'top_back_btn' in MainActivity.kt",
            mainActivityText.contains("top_back_btn")
        )
    }
}
