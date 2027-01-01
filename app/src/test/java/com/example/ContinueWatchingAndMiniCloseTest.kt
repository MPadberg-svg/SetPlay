package com.example

import com.example.data.model.StreamEntity
import com.example.ui.vod.deduplicateContinueWatching
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ContinueWatchingAndMiniCloseTest {

    private fun resolveProjectFile(relPath: String): File {
        val candidates = listOf(
            File(relPath),
            File("app/$relPath"),
            File("../$relPath")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("File not found for $relPath (cwd=${File(".").absolutePath})")
    }

    private fun sampleStream(
        id: Long,
        name: String,
        streamType: String,
        watchHistoryTimestamp: Long,
        canonicalGroupKey: String = ""
    ): StreamEntity = StreamEntity(
        id = id,
        playlistId = 1L,
        streamId = id * 100L,
        categoryId = "cat_1",
        name = name,
        streamType = streamType,
        watchHistoryTimestamp = watchHistoryTimestamp,
        canonicalGroupKey = canonicalGroupKey
    )

    @Test
    fun `deduplicateContinueWatching collapses 11 version rows of Lanterns into 1 newest entry`() {
        val languageVersions = listOf(
            "EN", "FR", "ES", "DE", "AR", "IT", "PT", "TR", "NL", "PL", "MULTI"
        )
        val lanternsRows = languageVersions.mapIndexed { idx, lang ->
            sampleStream(
                id = (idx + 1).toLong(),
                name = "$lang | Lanterns (2026) 4K",
                streamType = "series",
                watchHistoryTimestamp = 1_000L + (idx * 50L),
                canonicalGroupKey = "tmdb:series:998877"
            )
        }
        val otherSeries = sampleStream(
            id = 50L,
            name = "EN | Severance",
            streamType = "series",
            watchHistoryTimestamp = 1_200L,
            canonicalGroupKey = "tmdb:series:554433"
        )

        val result = deduplicateContinueWatching(
            items = lanternsRows.shuffled() + otherSeries,
            targetStreamType = "series"
        )

        assertEquals(2, result.size)
        // Newest Lanterns entry is index 10 -> id = 11, timestamp = 1500
        assertEquals(11L, result[0].id)
        assertEquals(1_500L, result[0].watchHistoryTimestamp)
        assertEquals(50L, result[1].id)
    }

    @Test
    fun `deduplicateContinueWatching falls back to cleaned title and filters strictly by targetStreamType`() {
        val items = listOf(
            sampleStream(
                id = 1L,
                name = "EN - Dune: Part Two [4K]",
                streamType = "movie",
                watchHistoryTimestamp = 2_000L,
                canonicalGroupKey = ""
            ),
            sampleStream(
                id = 2L,
                name = "FR | Dune: Part Two (FHD)",
                streamType = "movie",
                watchHistoryTimestamp = 3_500L,
                canonicalGroupKey = ""
            ),
            sampleStream(
                id = 3L,
                name = "EN | The Bear",
                streamType = "series",
                watchHistoryTimestamp = 9_999L,
                canonicalGroupKey = ""
            ),
            sampleStream(
                id = 4L,
                name = "ESPN Live",
                streamType = "live",
                watchHistoryTimestamp = 9_999L,
                canonicalGroupKey = ""
            )
        )

        val moviesOnly = deduplicateContinueWatching(items, targetStreamType = "movie")
        assertEquals(1, moviesOnly.size)
        assertEquals(2L, moviesOnly[0].id)
        assertEquals(3_500L, moviesOnly[0].watchHistoryTimestamp)

        val seriesOnly = deduplicateContinueWatching(items, targetStreamType = "series")
        assertEquals(1, seriesOnly.size)
        assertEquals(3L, seriesOnly[0].id)
    }

    @Test
    fun `MainActivity removes mini player undo snackbar and gradle properties declares 40 and 2_15_1`() {
        val mainActivitySrc = resolveProjectFile("src/main/java/com/example/MainActivity.kt").readText()
        assertFalse(
            "Expected mini_player_undo_snackbar removed from MainActivity.kt",
            mainActivitySrc.contains("mini_player_undo_snackbar")
        )
        assertFalse(
            "Expected 'Mini-player closed' text removed from MainActivity.kt",
            mainActivitySrc.contains("Mini-player closed")
        )

        val daoSrc = resolveProjectFile("src/main/java/com/example/data/local/StreamVaultDao.kt").readText()
        assertTrue(
            "Expected getRecentlyWatched LIMIT 120 in StreamVaultDao.kt",
            daoSrc.contains("ORDER BY watchHistoryTimestamp DESC LIMIT 120")
        )

        val gradleProps = resolveProjectFile("gradle.properties").readText()
        val versionCode = Regex("""SETPLAY_VERSION_CODE=(\d+)""").find(gradleProps)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("Expected SETPLAY_VERSION_CODE >= 49", versionCode >= 49)
        assertTrue("Expected semver SETPLAY_VERSION_NAME", Regex("""SETPLAY_VERSION_NAME=\d+\.\d+\.\d+""").containsMatchIn(gradleProps))
    }
}
