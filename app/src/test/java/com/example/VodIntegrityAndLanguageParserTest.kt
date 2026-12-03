package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamIndexProjection
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.model.VodGroupingNormalizer
import com.example.data.repository.IptvRepository
import com.example.data.sync.CatalogDiffEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class VodIntegrityAndLanguageParserTest {

    private fun projection(
        id: Long,
        streamId: Long = id,
        name: String,
        tmdbId: String = "",
        streamIcon: String = "",
        releaseYear: Int = 0,
        categoryId: String = "cat_1",
        rating: String = "7.5",
        ratingNumeric: Double = 7.5
    ): StreamIndexProjection = StreamIndexProjection(
        id = id,
        streamId = streamId,
        categoryId = categoryId,
        name = name,
        streamIcon = streamIcon,
        rating = rating,
        ratingNumeric = ratingNumeric,
        containerExtension = "mp4",
        tmdbId = tmdbId,
        canonicalGroupKey = "",
        versionTag = "",
        addedEpoch = 1_700_000_000L,
        releaseYear = releaseYear,
        genres = "Sci-Fi"
    )

    private fun resolveGroupKeyByStreamId(result: com.example.data.sync.LosslessGroupingResult): Map<Long, String> {
        val map = LinkedHashMap<Long, String>()
        for (group in result.groups) {
            map[group.representativeStreamId] = group.groupKey
        }
        for (member in result.members) {
            map[member.streamDbId] = member.groupKey
        }
        return map
    }

    @Test
    fun t037_conflictingTmdbIdsSharingSamePosterHashStayInSeparateGroups() {
        val sharedPoster = "https://image.tmdb.org/t/p/w600_and_h900_bestv2/sharedHash123456.jpg"
        val streams = listOf(
            projection(id = 1L, name = "Dune (2021)", tmdbId = "438631", streamIcon = sharedPoster, releaseYear = 2021),
            projection(id = 2L, name = "Dune (2021) Alternate", tmdbId = "999999", streamIcon = sharedPoster, releaseYear = 2021)
        )

        val result = CatalogDiffEngine.buildLosslessGroups(
            playlistId = 1L,
            streamType = "movie",
            streams = streams,
            categoryNameMap = emptyMap()
        )

        assertEquals(2, result.groups.size)
        val groupByStream = resolveGroupKeyByStreamId(result)
        assertTrue(groupByStream[1L] != null && groupByStream[2L] != null)
        assertTrue(groupByStream[1L] != groupByStream[2L])
    }

    @Test
    fun t037_remakesAndSequelsStaySeparateEvenWithSharedPosterHash() {
        val sharedDunePoster = "https://image.tmdb.org/t/p/w600_and_h900_bestv2/duneSharedPoster99.jpg"
        val sharedFrozenPoster = "https://image.tmdb.org/t/p/w600_and_h900_bestv2/frozenSharedPoster99.jpg"
        val sharedPartPoster = "https://image.tmdb.org/t/p/w600_and_h900_bestv2/partSharedPoster99.jpg"

        val streams = listOf(
            projection(id = 10L, name = "Dune (1984)", streamIcon = sharedDunePoster, releaseYear = 1984),
            projection(id = 11L, name = "Dune (2021)", streamIcon = sharedDunePoster, releaseYear = 2021),
            projection(id = 20L, name = "Frozen (2013)", streamIcon = sharedFrozenPoster, releaseYear = 2013),
            projection(id = 21L, name = "Frozen II (2019)", streamIcon = sharedFrozenPoster, releaseYear = 2019),
            projection(id = 30L, name = "Rebel Moon (2023)", streamIcon = sharedPartPoster, releaseYear = 2023),
            projection(id = 31L, name = "Rebel Moon Part 2 (2024)", streamIcon = sharedPartPoster, releaseYear = 2024)
        )

        val result = CatalogDiffEngine.buildLosslessGroups(
            playlistId = 1L,
            streamType = "movie",
            streams = streams,
            categoryNameMap = emptyMap()
        )

        assertEquals(6, result.groups.size)
        val groupByStream = resolveGroupKeyByStreamId(result)
        assertTrue("Dune 1984 and Dune 2021 must never merge", groupByStream[10L] != null && groupByStream[11L] != null && groupByStream[10L] != groupByStream[11L])
        assertTrue("Frozen and Frozen II must never merge", groupByStream[20L] != null && groupByStream[21L] != null && groupByStream[20L] != groupByStream[21L])
        assertTrue("Rebel Moon and Part 2 must never merge", groupByStream[30L] != null && groupByStream[31L] != null && groupByStream[30L] != groupByStream[31L])
    }

    @Test
    fun t037_conflictingMovieEditionsDoNotSilentlyCollapse() {
        val sharedPoster = "https://image.tmdb.org/t/p/w600_and_h900_bestv2/bladeRunnerPoster82.jpg"
        val streams = listOf(
            // Same TMDB ID + same year + same poster, but Theatrical vs Final Cut
            projection(id = 100L, name = "Blade Runner (1982)", tmdbId = "78", streamIcon = sharedPoster, releaseYear = 1982),
            projection(id = 101L, name = "Blade Runner Final Cut (1982)", tmdbId = "78", streamIcon = sharedPoster, releaseYear = 1982),
            // Duplicate of theatrical version SHOULD still merge with 100L
            projection(id = 102L, name = "EN | Blade Runner (1982) 4K", tmdbId = "78", streamIcon = sharedPoster, releaseYear = 1982)
        )

        val result = CatalogDiffEngine.buildLosslessGroups(
            playlistId = 1L,
            streamType = "movie",
            streams = streams,
            categoryNameMap = emptyMap()
        )

        assertEquals(2, result.groups.size)
        val groupByStream = resolveGroupKeyByStreamId(result)
        assertEquals("Theatrical copies should group together", groupByStream[100L], groupByStream[102L])
        assertTrue("Theatrical and Final Cut must stay distinct", groupByStream[100L] != groupByStream[101L])
    }

    @Test
    fun t037_groupingIsDeterministicAcrossShuffledInputOrders() {
        val posterA = "https://image.tmdb.org/t/p/w500/posterAlpha9001.jpg"
        val posterB = "https://image.tmdb.org/t/p/w500/posterBeta9002.jpg"
        val baseStreams = listOf(
            projection(id = 1L, name = "EN | Inception (2010) 4K", tmdbId = "27205", streamIcon = posterA, releaseYear = 2010),
            projection(id = 2L, name = "AR | Inception (2010) FHD", tmdbId = "27205", streamIcon = posterA, releaseYear = 2010),
            projection(id = 3L, name = "Inception (2010)", tmdbId = "", streamIcon = posterA, releaseYear = 2010),
            projection(id = 4L, name = "Blade Runner (1982)", tmdbId = "78", streamIcon = posterB, releaseYear = 1982),
            projection(id = 5L, name = "Blade Runner Final Cut (1982)", tmdbId = "78", streamIcon = posterB, releaseYear = 1982),
            projection(id = 6L, name = "Dune (1984)", tmdbId = "", streamIcon = "", releaseYear = 1984),
            projection(id = 7L, name = "Dune (2021)", tmdbId = "", streamIcon = "", releaseYear = 2021)
        )

        val baseline = CatalogDiffEngine.buildLosslessGroups(1L, "movie", baseStreams, emptyMap())
        val baselineGroupKeys = baseline.groups.map { it.groupKey to it.representativeStreamId }
        val baselineMemberMap = resolveGroupKeyByStreamId(baseline)

        listOf(11, 42, 99, 777).forEach { seed ->
            val shuffled = baseStreams.shuffled(Random(seed))
            val run = CatalogDiffEngine.buildLosslessGroups(1L, "movie", shuffled, emptyMap())
            assertEquals("Group keys/reps must match for seed=$seed", baselineGroupKeys, run.groups.map { it.groupKey to it.representativeStreamId })
            assertEquals("Member map must match for seed=$seed", baselineMemberMap, resolveGroupKeyByStreamId(run))
        }
    }

    @Test
    fun t037_detailsFallbackRequiresExactNonZeroYearAndRejectsYearZeroCandidate() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, StreamVaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val playlistId = db.playlistDao().insertPlaylist(
                PlaylistEntity(
                    name = "Test IPTV",
                    serverUrl = "http://example.invalid:8080",
                    username = "u",
                    password = "p",
                    isActive = true
                )
            )
            // Legacy un-rewritten DB rows (blank canonicalGroupKey) so cleanTitle fallback executes
            val halloween2018Db = StreamEntity(
                playlistId = playlistId,
                streamId = 1001L,
                name = "Halloween (2018)",
                streamType = "movie",
                categoryId = "1",
                tmdbId = "",
                releaseYear = 2018,
                canonicalGroupKey = ""
            )
            val halloween2018Fr = StreamEntity(
                playlistId = playlistId,
                streamId = 1002L,
                name = "FR | Halloween (2018)",
                streamType = "movie",
                categoryId = "1",
                tmdbId = "",
                releaseYear = 2018,
                canonicalGroupKey = ""
            )
            val halloweenYearZero = StreamEntity(
                playlistId = playlistId,
                streamId = 1003L,
                name = "Halloween",
                streamType = "movie",
                categoryId = "1",
                tmdbId = "",
                releaseYear = 0,
                canonicalGroupKey = ""
            )
            val halloween1978 = StreamEntity(
                playlistId = playlistId,
                streamId = 1004L,
                name = "Halloween (1978)",
                streamType = "movie",
                categoryId = "1",
                tmdbId = "948",
                releaseYear = 1978,
                canonicalGroupKey = ""
            )
            val halloweenConflictTmdb = StreamEntity(
                playlistId = playlistId,
                streamId = 1005L,
                name = "EN | Halloween (2018)",
                streamType = "movie",
                categoryId = "1",
                tmdbId = "999999",
                releaseYear = 2018,
                canonicalGroupKey = ""
            )

            db.streamDao().insertStreamsBatch(
                listOf(
                    halloween2018Db,
                    halloween2018Fr,
                    halloweenYearZero,
                    halloween1978,
                    halloweenConflictTmdb
                )
            )

            val repository = IptvRepository(
                playlistDao = db.playlistDao(),
                categoryDao = db.categoryDao(),
                streamDao = db.streamDao(),
                epgDao = db.epgDao(),
                parentalDao = db.parentalSettingsDao(),
                vodGroupDao = db.vodGroupDao(),
                database = db,
                appContext = context
            )

            // Fallback stream carries known tmdbId 424139 (not stored on legacy DB rows),
            // so getVersionsByGroupKey & getVersionsByTmdbId return empty and cleanTitle fallback runs
            val fallbackQueryStream = halloween2018Db.copy(tmdbId = "424139")
            val versions = repository.getVodVersionsForGroup(
                playlistId = playlistId,
                streamType = "movie",
                canonicalGroupKey = "tmdb_movie_424139",
                fallbackStream = fallbackQueryStream
            )
            val streamIds = versions.map { it.streamId }.toSet()

            assertTrue("Fallback primary 2018 stream must be present", 1001L in streamIds)
            assertTrue("Exact-year 2018 version must be included", 1002L in streamIds)
            assertFalse("Year-0 candidate must NOT merge into dated title", 1003L in streamIds)
            assertFalse("1978 original must NOT merge into 2018 remake", 1004L in streamIds)
            assertFalse("Conflicting non-empty TMDB ID must NOT merge", 1005L in streamIds)
        } finally {
            db.close()
        }
    }

    @Test
    fun t037_structuredLanguageParserEliminatesFalsePositivesAndSubMislabeling() {
        // Free-title 2-letter English words must never be misclassified as language codes
        assertEquals("", VodGroupingNormalizer.extractVersionTagWithCategory("It (2017)", "HORROR MOVIES"))
        assertEquals("", VodGroupingNormalizer.extractVersionTagWithCategory("US (2019)", "THRILLER"))

        val in4kTag = VodGroupingNormalizer.extractVersionTagWithCategory("Dune (2024)", "MOVIES IN 4K")
        assertFalse("'MOVIES IN 4K' must not be parsed as Hindi: $in4kTag", in4kTag.contains("Hindi", ignoreCase = true))

        // Plain Arabic structured tags must NOT append "(Sub)"
        assertEquals("Arabic", VodGroupingNormalizer.extractVersionTagWithCategory("AR | Dune (2024)", ""))
        assertEquals("Arabic", VodGroupingNormalizer.extractVersionTagWithCategory("[AR] Dune (2024)", ""))

        // Explicit subtitle markers MUST append "(Sub)"
        assertEquals("French (Sub)", VodGroupingNormalizer.extractVersionTagWithCategory("VOSTFR | Dune (2024)", ""))
        assertEquals("Arabic (Sub)", VodGroupingNormalizer.extractVersionTagWithCategory("AR SUB | Dune (2024)", ""))

        // Structured prefix + quality + category prefix
        assertEquals("English • 4K", VodGroupingNormalizer.extractVersionTagWithCategory("EN | Dune (2024) 4K", ""))
        assertEquals("French", VodGroupingNormalizer.extractVersionTagWithCategory("Dune (2024)", "FR | NETFLIX MOVIES"))
    }
}
