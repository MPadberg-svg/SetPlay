package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CategoryEntity
import com.example.data.local.StreamEntity
import com.example.data.local.StreamVaultDatabase
import com.example.player.core.PlayerTrackManager
import com.example.ui.player.AspectRatioMode
import com.example.ui.player.PlayerViewModel
import com.example.ui.player.tv.formatTvAspectRatioLabel
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * PH-13 Phase 1 (T-048) Correctness, Removals & Copy Cleanup Verification Tests:
 * (a) `loadTvDualRailBrowser` loads `CategoryEntity(type = "LIVE")` from Room (uppercase "LIVE" fix),
 * (b) `setVolumePercent(175)` and `adjustVolumeBySteps(50)` clamp strictly to `0..100`,
 * (c) `"und"` / `"unknown"` language formatting returns `"Unknown language"`,
 * (d) TV aspect ratio display helper maps `RATIO_16_9 -> "16:9"` and `FIT -> "Fit"`,
 * (e) static checks confirming `TvLiveChannelZapperOverlay`, `LoudnessEnhancer`, `"PiP LIVE"`,
 *     `"15m HT Timer"`, and `"Sleep & Match Timers"` are absent from main sources.
 */
@RunWith(RobolectricTestRunner::class)
class PlayerPhase1CorrectnessTest {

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
    fun loadTvDualRailBrowser_loadsUppercaseLiveCategoriesFromRoom() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = StreamVaultDatabase.getDatabase(app)
        val playlistId = 4801L
        val playerViewModel = PlayerViewModel(app)
        try {
            db.categoryDao().deleteCategoriesForPlaylist(playlistId, "LIVE")
            db.streamDao().deleteStreamsByType(playlistId, "LIVE")

            val sportsCat = CategoryEntity(
                playlistId = playlistId,
                categoryId = "cat_sports_live",
                categoryName = "UK | Sports HD",
                type = "LIVE",
                providerSortOrder = 1
            )
            val newsCat = CategoryEntity(
                playlistId = playlistId,
                categoryId = "cat_news_live",
                categoryName = "UK | News",
                type = "LIVE",
                providerSortOrder = 2
            )
            db.categoryDao().insertCategories(listOf(sportsCat, newsCat))

            val ch1 = StreamEntity(
                playlistId = playlistId,
                streamId = 9001L,
                name = "Sky Sports Main Event FHD",
                streamType = "LIVE",
                categoryId = "cat_sports_live",
                providerSortOrder = 1
            )
            db.streamDao().insertStreams(listOf(ch1))

            playerViewModel.loadTvDualRailBrowser(
                playlistId = playlistId,
                currentCategoryId = "cat_sports_live"
            )

            // Wait briefly for IO coroutine to populate tvBrowserState
            var attempts = 0
            while (playerViewModel.tvBrowserState.value.categories.isEmpty() && attempts < 40) {
                delay(25L)
                attempts++
            }

            val browserState = playerViewModel.tvBrowserState.value
            assertEquals(
                listOf("cat_sports_live", "cat_news_live"),
                browserState.categories.map { it.categoryId }
            )
            assertEquals("cat_sports_live", browserState.selectedCategoryId)
            assertEquals(listOf(9001L), browserState.channelsInCategory.map { it.streamId })
        } finally {
            playerViewModel.stopAndClosePlayer()
            db.categoryDao().deleteCategoriesForPlaylist(playlistId, "LIVE")
            db.streamDao().deleteStreamsByType(playlistId, "LIVE")
        }
    }

    @Test
    fun volumeControls_clampStrictlyTo0To100WithoutBoost() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val playerViewModel = PlayerViewModel(app)
        try {
            playerViewModel.setVolumePercent(175, showHudBadge = true)
            assertEquals(100, playerViewModel.uiState.value.volumePercent)
            assertEquals(100, playerViewModel.uiState.value.gestureVolume)

            playerViewModel.adjustVolumeBySteps(50)
            assertEquals(100, playerViewModel.uiState.value.volumePercent)

            playerViewModel.setVolumePercent(-25, showHudBadge = true)
            assertEquals(0, playerViewModel.uiState.value.volumePercent)

            playerViewModel.adjustVolumeBySteps(-50)
            assertEquals(0, playerViewModel.uiState.value.volumePercent)

            playerViewModel.setVolumePercent(80, showHudBadge = false)
            playerViewModel.onVolumeSwipeRatio(deltaRatio = 0.8f)
            assertEquals(100, playerViewModel.uiState.value.volumePercent)
        } finally {
            playerViewModel.stopAndClosePlayer()
        }
    }

    @Test
    fun unknownLanguageCodes_formatToUnknownLanguage() {
        assertEquals("Unknown language", PlayerTrackManager.formatTrackLanguageDisplay("und"))
        assertEquals("Unknown language", PlayerTrackManager.formatTrackLanguageDisplay("UND"))
        assertEquals("Unknown language", PlayerTrackManager.formatTrackLanguageDisplay("unknown"))
        assertEquals("Unknown language", PlayerTrackManager.formatTrackLanguageDisplay(""))
        assertEquals("Unknown language", PlayerTrackManager.formatTrackLanguageDisplay(null))
        assertEquals("English", PlayerTrackManager.formatTrackLanguageDisplay("en"))
    }

    @Test
    fun tvAspectRatioDisplayHelper_mapsModesToCleanHumanLabels() {
        assertEquals("Fit", formatTvAspectRatioLabel(AspectRatioMode.FIT))
        assertEquals("Fill", formatTvAspectRatioLabel(AspectRatioMode.FILL))
        assertEquals("16:9", formatTvAspectRatioLabel(AspectRatioMode.RATIO_16_9))
        assertEquals("Zoom", formatTvAspectRatioLabel(AspectRatioMode.ZOOM))
    }

    @Test
    fun staticSourceChecks_removedArtifactsAndCopyCleanupsHold() {
        val sourceFiles = listOf(
            resolveMainFile("ui/player/PlayerViewModel.kt"),
            resolveMainFile("ui/player/PlayerScreen.kt"),
            resolveMainFile("ui/player/phone/PhonePlayerScreen.kt"),
            resolveMainFile("ui/player/tv/TvPlayerScreen.kt"),
            resolveMainFile("MainActivity.kt")
        )

        val forbiddenTokens = listOf(
            "TvLiveChannelZapperOverlay",
            "LoudnessEnhancer",
            "PiP LIVE",
            "15m HT Timer",
            "Sleep & Match Timers"
        )

        sourceFiles.forEach { file ->
            val text = file.readText()
            forbiddenTokens.forEach { forbidden ->
                assertFalse(
                    "Expected '${file.name}' not to contain '$forbidden'",
                    text.contains(forbidden)
                )
            }
        }

        val playerVmText = resolveMainFile("ui/player/PlayerViewModel.kt").readText()
        assertTrue(
            "Expected loadTvDualRailBrowser to query uppercase LIVE categories",
            playerVmText.contains("getCategoriesInProviderOrderOnce(playlistId, \"LIVE\")") &&
                playerVmText.contains("getCategoriesOnce(playlistId, \"LIVE\")")
        )
    }
}
