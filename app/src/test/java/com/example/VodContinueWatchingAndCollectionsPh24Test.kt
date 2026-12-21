package com.example

import com.example.ui.vod.formatContinueWatchingMeta
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM & static verification for PH-24 (T-084):
 * - Continue Watching metadata formatter (elapsed/remaining + Sxx · Exx series prefix).
 * - Horizontal 248x96 Continue Watching cards (64x96 2:3 poster) and 124x186 2:3 Collection cards.
 */
class VodContinueWatchingAndCollectionsPh24Test {

    private fun readVodDiscoverySource(): String {
        val candidates = listOf(
            File("src/main/java/com/example/ui/vod/VodDiscoveryComponents.kt"),
            File("app/src/main/java/com/example/ui/vod/VodDiscoveryComponents.kt")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Unable to locate VodDiscoveryComponents.kt from ${File(".").absolutePath}")
        return file.readText()
    }

    @Test
    fun formatContinueWatchingMeta_formatsMoviesAndSeriesAccurately() {
        assertEquals(
            "15m in · 1h 30m left",
            formatContinueWatchingMeta("Inception (2010)", 15L * 60_000L, isMovies = true)
        )
        assertEquals(
            "45m in · 1h left",
            formatContinueWatchingMeta("Inception (2010)", 45L * 60_000L, isMovies = true)
        )
        assertEquals(
            "Resume playback",
            formatContinueWatchingMeta("Inception (2010)", 0L, isMovies = true)
        )
        assertEquals(
            "S01 · E01 · 44m left",
            formatContinueWatchingMeta("Narcos S01E01", 60_000L, isMovies = false)
        )
        assertEquals(
            "S01 · E02 · Resume",
            formatContinueWatchingMeta("Narcos S01E02", 0L, isMovies = false)
        )
        assertEquals(
            "1m in · 44m left",
            formatContinueWatchingMeta("Narcos", 60_000L, isMovies = false)
        )
    }

    @Test
    fun vodDiscoveryComponents_preservesTagsAndUsesTrueAspectRatioCards() {
        val src = readVodDiscoverySource()
        listOf(
            "continue_watching_rail",
            "continue_watching_card_",
            "continue_watching_progress_",
            "vod_collections_shelf",
            "vod_collection_card_"
        ).forEach { tag ->
            assertTrue("Expected testTag '$tag' to remain in VodDiscoveryComponents.kt", src.contains(tag))
        }
        assertFalse(
            "Expected VodMobileCollectionsShelfRow to remove 'Explore Collection ›'",
            src.contains("Explore Collection ›")
        )
        assertTrue(
            "Expected 248.dp horizontal Continue Watching card with 64.dp x 96.dp 2:3 poster",
            src.contains(".width(248.dp)") && src.contains(".height(96.dp)") && src.contains(".width(64.dp)")
        )
        assertTrue(
            "Expected 124.dp x 186.dp 2:3 Collection poster dimensions",
            src.contains(".width(124.dp)") && src.contains(".height(186.dp)")
        )
    }
}
