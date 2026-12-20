package com.example

import com.example.data.model.CategoryWithCount
import com.example.ui.livetv.filterTvBouquetsOnly
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pure JVM unit tests for PH-20 Phase 4 (T-074) Android TV Live TV Bouquet-Only Search
 * and Multi-Resolution 3-Pane Rebalancing (`LiveTvScreen.kt`).
 */
class TvLiveBouquetSearchPh20Test {

    private fun bouquet(id: String, name: String, count: Int = 25): CategoryWithCount =
        CategoryWithCount(
            categoryId = id,
            categoryName = name,
            type = "LIVE",
            isLocked = false,
            streamCount = count
        )

    private fun readLiveTvScreen(): String {
        val candidates = listOf(
            File("src/main/java/com/example/ui/livetv/LiveTvScreen.kt"),
            File("app/src/main/java/com/example/ui/livetv/LiveTvScreen.kt")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Unable to locate LiveTvScreen.kt from ${File(".").absolutePath}")
        return file.readText()
    }

    @Test
    fun filterTvBouquetsOnly_beinQueryReturnsOnlyMatchingBouquets() {
        val sampleBouquets = listOf(
            bouquet("1", "AF | ETHIOPIA", 42),
            bouquet("2", "AR beIN Sports", 30),
            bouquet("3", "24/7 ARABE", 18),
            bouquet("4", "AR beIN Sports FHD /", 24),
            bouquet("5", "AR beIN Sports PREMIUM", 12),
            bouquet("6", "AR BEIN ENTERTAINMENT", 15),
            bouquet("7", "UK | GENERAL", 60)
        )

        val result = filterTvBouquetsOnly(sampleBouquets, "bein")
        val names = result.map { it.categoryName }

        assertEquals(4, result.size)
        assertTrue(names.contains("AR beIN Sports"))
        assertTrue(names.contains("AR beIN Sports FHD /"))
        assertTrue(names.contains("AR beIN Sports PREMIUM"))
        assertTrue(names.contains("AR BEIN ENTERTAINMENT"))
        assertFalse(names.contains("AF | ETHIOPIA"))
        assertFalse(names.contains("24/7 ARABE"))
        assertFalse(names.contains("UK | GENERAL"))
    }

    @Test
    fun filterTvBouquetsOnly_ranksStartsWithBeforeMidStringAndReturnsAllOnBlank() {
        val sampleBouquets = listOf(
            bouquet("10", "SPORTS | beIN MAX", 14),
            bouquet("11", "AR beIN Sports PREMIUM", 12),
            bouquet("12", "AR beIN Sports", 30),
            bouquet("13", "EU | GLOBAL beIN FEED", 9)
        )

        assertEquals(sampleBouquets, filterTvBouquetsOnly(sampleBouquets, ""))
        assertEquals(sampleBouquets, filterTvBouquetsOnly(sampleBouquets, "   "))

        val ranked = filterTvBouquetsOnly(sampleBouquets, "bein")
        assertEquals(
            listOf(
                "AR beIN Sports",
                "AR beIN Sports PREMIUM",
                "EU | GLOBAL beIN FEED",
                "SPORTS | beIN MAX"
            ),
            ranked.map { it.categoryName }
        )
    }

    @Test
    fun tvLiveThreePaneLayout_wiresBouquetOnlySearchModalClampedWidthsAndDebouncedPreview() {
        val src = readLiveTvScreen()
        val tvSlice = src.substringAfter("private fun TvLiveThreePaneLayout(")

        assertTrue(
            "Expected Search Bouquets pill testTag in TV Pane 1",
            tvSlice.contains("testTag(\"tv_live_bouquet_search_btn\")")
        )
        assertTrue(
            "Expected Bouquet-Only Search TvModalHost testTag",
            tvSlice.contains("modalTestTag = \"tv_live_bouquet_search_modal\"")
        )
        assertTrue(
            "Expected Bouquet-Only Search input & results testTags",
            tvSlice.contains("testTag(\"tv_live_bouquet_search_input\")") &&
                tvSlice.contains("testTag(\"tv_live_bouquet_search_results\")")
        )
        assertTrue(
            "Expected clamped multi-resolution Pane 1 & Pane 3 widths via resolveClampedTvPaneWidthDp",
            tvSlice.contains("resolveClampedTvPaneWidthDp(availableWidthDpInt, 0.25f, 196, 224)") &&
                tvSlice.contains("resolveClampedTvPaneWidthDp(availableWidthDpInt, 0.26f, 200, 232)")
        )
        assertTrue(
            "Expected 120ms debounced Pane 3 preview channel update",
            tvSlice.contains("delay(120L)")
        )
        assertFalse(
            "Expected zero hardcoded 240.dp or 300.dp pane widths in TvLiveThreePaneLayout",
            tvSlice.contains(".width(240.dp)") || tvSlice.contains(".width(300.dp)")
        )
    }
}
