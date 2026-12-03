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
import com.example.data.sync.TitleIdentityEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TitleIdentityEngineTest {

    private fun candidate(
        idx: Int,
        streamId: Long,
        rawName: String,
        streamType: String = "movie",
        tmdbId: String = "",
        imdbId: String = "",
        releaseYear: Int = 0,
        posterUrl: String = ""
    ) = TitleIdentityEngine.TitleCandidate(
        originalIndex = idx,
        dbId = streamId,
        providerStreamId = streamId,
        streamType = streamType,
        rawName = rawName,
        tmdbId = tmdbId,
        imdbId = imdbId,
        releaseYear = releaseYear,
        posterUrl = posterUrl
    )

    @Test
    fun conflictingTmdbIdsSharingPosterStaySeparate() {
        val sharedPoster = "https://image.tmdb.org/t/p/w500/sharedPosterHash999999.jpg"
        val items = listOf(
            candidate(0, 1001L, "The Killer (2023)", tmdbId = "800158", releaseYear = 2023, posterUrl = sharedPoster),
            candidate(1, 1002L, "The Killer (2024)", tmdbId = "1029955", releaseYear = 2024, posterUrl = sharedPoster)
        )

        val clusters = TitleIdentityEngine.clusterCandidates("movie", items)
        assertEquals("Conflicting numeric TMDB IDs must never merge even with shared poster", 2, clusters.size)
        assertEquals(setOf("tmdb_movie_800158", "tmdb_movie_1029955"), clusters.map { it.titleKey }.toSet())
    }

    @Test
    fun remakesSequelsEditionsAndRegionalRemakesStaySeparatedAndTagged() {
        val sharedPoster = "https://image.tmdb.org/t/p/w500/genericFranchisePoster12345.jpg"
        val movies = listOf(
            // Remakes
            candidate(0, 2001L, "Dune (1984)", releaseYear = 1984, posterUrl = sharedPoster),
            candidate(1, 2002L, "Dune (2021)", releaseYear = 2021, posterUrl = sharedPoster),
            // Sequels
            candidate(2, 2003L, "Frozen (2013)", releaseYear = 2013, posterUrl = sharedPoster),
            candidate(3, 2004L, "Frozen II (2019)", releaseYear = 2019, posterUrl = sharedPoster),
            candidate(4, 2005L, "Dune: Part Two (2024)", releaseYear = 2024, posterUrl = sharedPoster),
            // Distinct editions (even with matching TMDB ID!)
            candidate(5, 2006L, "Blade Runner (1982)", tmdbId = "78", releaseYear = 1982, posterUrl = sharedPoster),
            candidate(6, 2007L, "Blade Runner: Final Cut (1982)", tmdbId = "78", releaseYear = 1982, posterUrl = sharedPoster),
            candidate(7, 2008L, "Blade Runner Director's Cut (1982)", tmdbId = "78", releaseYear = 1982, posterUrl = sharedPoster),
            candidate(8, 2009L, "Avatar (2009)", tmdbId = "19995", releaseYear = 2009),
            candidate(9, 2010L, "Avatar Extended Edition (2009)", tmdbId = "19995", releaseYear = 2009),
            candidate(10, 2011L, "Avatar 3D (2009)", tmdbId = "19995", releaseYear = 2009),
            candidate(11, 2012L, "Avatar IMAX (2009)", tmdbId = "19995", releaseYear = 2009),
            candidate(12, 2013L, "Avatar Unrated (2009)", tmdbId = "19995", releaseYear = 2009)
        )

        val movieClusters = TitleIdentityEngine.clusterCandidates("movie", movies)
        assertEquals("Every remake, sequel, and edition must remain a distinct cluster", movies.size, movieClusters.size)
        val finalCutCluster = movieClusters.first { it.members.any { m -> m.providerStreamId == 2007L } }
        assertEquals("FINAL_CUT", finalCutCluster.editionTag)
        assertEquals("tmdb_movie_78_ed_final_cut", finalCutCluster.titleKey)
        val directorsCutCluster = movieClusters.first { it.members.any { m -> m.providerStreamId == 2008L } }
        assertEquals("DIRECTORS_CUT", directorsCutCluster.editionTag)

        // Regional remakes: UK vs US "The Office" stay separated even with missing years & shared poster
        val officeSeries = listOf(
            candidate(0, 3001L, "[EN] The Office (UK)", streamType = "series", posterUrl = sharedPoster),
            candidate(1, 3002L, "[EN] The Office (US)", streamType = "series", posterUrl = sharedPoster),
            candidate(2, 3003L, "[AR] The Office UK", streamType = "series", releaseYear = 2001, posterUrl = sharedPoster),
            candidate(3, 3004L, "[AR] The Office (US) (2005)", streamType = "series", releaseYear = 2005, posterUrl = sharedPoster)
        )
        val seriesClusters = TitleIdentityEngine.clusterCandidates("series", officeSeries)
        assertEquals("UK and US versions of The Office must stay in 2 distinct clusters", 2, seriesClusters.size)
        val ukCluster = seriesClusters.first { it.regionVariant == "UK" }
        val usCluster = seriesClusters.first { it.regionVariant == "US" }
        assertEquals(setOf(3001L, 3003L), ukCluster.members.map { it.providerStreamId }.toSet())
        assertEquals(setOf(3002L, 3004L), usCluster.members.map { it.providerStreamId }.toSet())
        assertNotEquals(ukCluster.titleKey, usCluster.titleKey)
    }

    @Test
    fun accentedTransliterationMergesUnderL3AndRecordsMatchLevels() {
        val items = listOf(
            StreamIndexProjection(
                id = 1L,
                streamId = 4001L,
                categoryId = "c1",
                name = "[EN] Amelie (2001)",
                streamIcon = "",
                rating = "8.3",
                ratingNumeric = 8.3,
                containerExtension = "mkv",
                tmdbId = "",
                canonicalGroupKey = "",
                versionTag = "English",
                addedEpoch = 100L,
                releaseYear = 2001,
                genres = "Comedy"
            ),
            StreamIndexProjection(
                id = 2L,
                streamId = 4002L,
                categoryId = "c2",
                name = "[FR] Amélie (2001)",
                streamIcon = "",
                rating = "8.3",
                ratingNumeric = 8.3,
                containerExtension = "mp4",
                tmdbId = "",
                canonicalGroupKey = "",
                versionTag = "French",
                addedEpoch = 90L,
                releaseYear = 2001,
                genres = "Comedy"
            )
        )

        val result = CatalogDiffEngine.buildLosslessGroups(
            playlistId = 1L,
            streamType = "movie",
            streams = items,
            categoryNameMap = mapOf("c1" to "EN Movies", "c2" to "FR Movies")
        )
        assertEquals("Accented Amélie and ASCII Amelie (2001) must merge into 1 L3 group", 1, result.groups.size)
        assertEquals(2, result.groups.first().versionCount)
        assertTrue(result.groups.first().groupKey.startsWith("title_movie_"))
        assertEquals(2, result.members.size)
        assertTrue(result.members.all { it.matchLevel == TitleIdentityEngine.MATCH_LEVEL_L3 })
        assertTrue(result.members.all { it.editionTag.isEmpty() })
    }

    @Test
    fun shuffledInputOrderProducesByteIdenticalTitleKeysAndGroups() {
        val posterA = "https://image.tmdb.org/t/p/w500/posterAlpha1234567890.jpg"
        val baseline = listOf(
            candidate(0, 5001L, "[EN] Inception (2010) 4K", tmdbId = "27205", releaseYear = 2010),
            candidate(1, 5002L, "[AR] Inception (2010)", tmdbId = "27205", releaseYear = 2010),
            candidate(2, 5003L, "[FR] Amélie (2001)", releaseYear = 2001),
            candidate(3, 5004L, "[EN] Amelie (2001)", releaseYear = 2001),
            candidate(4, 5005L, "[EN] The Beekeeper (2024)", releaseYear = 2024, posterUrl = posterA),
            candidate(5, 5006L, "[AR] The Beekeeper", releaseYear = 0, posterUrl = posterA),
            candidate(6, 5007L, "Blade Runner (1982)", tmdbId = "78", releaseYear = 1982),
            candidate(7, 5008L, "Blade Runner: Final Cut (1982)", tmdbId = "78", releaseYear = 1982),
            candidate(8, 5009L, "Midnight Run (1988)", imdbId = "tt0095631", releaseYear = 1988),
            candidate(9, 5010L, "[FR] Midnight Run (1988)", imdbId = "tt0095631", releaseYear = 1988)
        )

        val expected = TitleIdentityEngine.clusterCandidates("movie", baseline)
            .map { it.titleKey to it.members.map { m -> m.providerStreamId }.toSet() }

        for (seed in 1..15) {
            val shuffled = baseline.shuffled(Random(seed)).mapIndexed { idx, c -> c.copy(originalIndex = idx) }
            val actual = TitleIdentityEngine.clusterCandidates("movie", shuffled)
                .map { it.titleKey to it.members.map { m -> m.providerStreamId }.toSet() }
            assertEquals("Shuffled seed=$seed must yield byte-identical titleKeys and memberships", expected, actual)
        }
        // Verify zero _streamId suffix drift
        for ((key, _) in expected) {
            assertFalse("Key $key must not contain raw streamId suffix", key.contains("_500"))
        }
    }

    @Test
    fun titleKeyInheritancePreservesKeysAcrossRegroupingAndL4SuggestionsAreExposed() {
        val previousMembership = mapOf(
            6001L to "title_movie_legacy_stable_01",
            6002L to "title_movie_legacy_stable_01"
        )
        // Variant 6002 drops out and 6003 joins the same non-TMDB title -> cluster inherits previous key
        val items = listOf(
            candidate(0, 6001L, "[EN] Hidden Gem (2020)", releaseYear = 2020),
            candidate(1, 6003L, "[FR] Hidden Gem (2020)", releaseYear = 2020),
            // L4 missing-year candidate: must NOT auto-merge, MUST appear in findPossibleOtherVersions
            candidate(2, 6004L, "[AR] Hidden Gem", releaseYear = 0)
        )

        val clusters = TitleIdentityEngine.clusterCandidates(
            streamType = "movie",
            candidates = items,
            previousMembershipMap = previousMembership
        )
        assertEquals("L4 missing-year item must NOT auto-merge with year-2020 cluster", 2, clusters.size)
        val mergedCluster = clusters.first { it.members.size == 2 }
        assertEquals(
            "Surviving non-TMDB cluster must inherit previous titleKey without churn",
            "title_movie_legacy_stable_01",
            mergedCluster.titleKey
        )

        val suggestions = TitleIdentityEngine.findPossibleOtherVersions(items[0], items)
        assertEquals(1, suggestions.size)
        assertEquals(6004L, suggestions.first().candidate.providerStreamId)
        assertEquals(TitleIdentityEngine.MATCH_LEVEL_L4, suggestions.first().reason)
    }

    @Test
    fun computeMetadataHashChangesWhenNormalizedCategoryNameChanges() {
        val h1 = CatalogDiffEngine.computeMetadataHash(
            name = "Inception (2010)",
            categoryId = "cat_1",
            streamIcon = "https://img/p.jpg",
            rating = "8.8",
            tmdbId = "27205",
            addedEpoch = 1710000000L,
            genres = "Sci-Fi",
            containerExtension = "mkv",
            categoryName = "EN | Action Movies"
        )
        val h2 = CatalogDiffEngine.computeMetadataHash(
            name = "Inception (2010)",
            categoryId = "cat_1",
            streamIcon = "https://img/p.jpg",
            rating = "8.8",
            tmdbId = "27205",
            addedEpoch = 1710000000L,
            genres = "Sci-Fi",
            containerExtension = "mkv",
            categoryName = "4K ARABIC"
        )
        val h2SameNormalized = CatalogDiffEngine.computeMetadataHash(
            name = "Inception (2010)",
            categoryId = "cat_1",
            streamIcon = "https://img/p.jpg",
            rating = "8.8",
            tmdbId = "27205",
            addedEpoch = 1710000000L,
            genres = "Sci-Fi",
            containerExtension = "mkv",
            categoryName = "  4k arabic  "
        )
        assertNotEquals("Renaming categoryName must change metadataHash", h1, h2)
        assertEquals("Case/whitespace-only difference in categoryName must hash identically", h2, h2SameNormalized)
    }

    @Test
    fun fullRebuildAndIncrementalRecomputeProduceIdenticalTitleKeysAndGroupCounts() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, StreamVaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val playlistId = db.playlistDao().insertPlaylist(
                PlaylistEntity(
                    name = "Parity Test",
                    serverUrl = "http://parity.example.com",
                    username = "u",
                    password = "p",
                    isActive = true
                )
            )
            val repo = IptvRepository(
                playlistDao = db.playlistDao(),
                categoryDao = db.categoryDao(),
                streamDao = db.streamDao(),
                epgDao = db.epgDao(),
                parentalDao = db.parentalSettingsDao(),
                vodGroupDao = db.vodGroupDao(),
                database = db,
                appContext = context,
                syncSectionStateDao = db.syncSectionStateDao()
            )

            fun mkMovie(streamId: Long, name: String, tmdbId: String, year: Int, catId: String = "cat_en"): StreamEntity {
                val key = VodGroupingNormalizer.computeCanonicalGroupKey("movie", name, tmdbId, year, streamId)
                return StreamEntity(
                    playlistId = playlistId,
                    streamId = streamId,
                    categoryId = catId,
                    name = name,
                    streamType = "movie",
                    tmdbId = tmdbId,
                    canonicalGroupKey = key,
                    releaseYear = year,
                    containerExtension = "mp4",
                    addedEpoch = 1710000000L + streamId
                )
            }

            // Seed initial 3 movies -> full rebuild
            db.streamDao().insertStreamsBatch(
                listOf(
                    mkMovie(7001L, "[EN] Inception (2010)", "27205", 2010),
                    mkMovie(7002L, "[EN] Amelie (2001)", "", 2001),
                    mkMovie(7003L, "Blade Runner (1982)", "78", 1982)
                )
            )
            repo.rebuildVodCatalogGroups(playlistId, "movie")

            // Add 3 new streams incrementally (L1 sibling for Inception, L3 accented sibling for Amélie, distinct Final Cut edition)
            val newStreams = listOf(
                mkMovie(7004L, "[AR] Inception (2010)", "27205", 2010, "cat_ar"),
                mkMovie(7005L, "[FR] Amélie (2001)", "", 2001, "cat_fr"),
                mkMovie(7006L, "Blade Runner: Final Cut (1982)", "78", 1982, "cat_en")
            )
            db.streamDao().insertStreamsBatch(newStreams)

            val categoryMap = mapOf("cat_en" to "EN Movies", "cat_ar" to "AR Movies", "cat_fr" to "FR Movies")
            repo.recomputeAffectedVodGroups(
                playlistId = playlistId,
                streamType = "movie",
                dirtyGroupKeys = newStreams.map { it.canonicalGroupKey }.toSet(),
                categoryNameMap = categoryMap
            )

            val incrementalGroups = db.vodGroupDao().getAllGroupsPaged(playlistId, "movie", 100).first()
                .associate { it.groupKey to it.versionCount }

            // Now run full rebuild from scratch and compare
            repo.rebuildVodCatalogGroups(playlistId, "movie")
            val fullGroups = db.vodGroupDao().getAllGroupsPaged(playlistId, "movie", 100).first()
                .associate { it.groupKey to it.versionCount }

            assertEquals("Full rebuild and incremental recompute must produce identical group keys and counts", fullGroups, incrementalGroups)
            assertEquals(4, fullGroups.size)
            assertEquals(2, fullGroups["tmdb_movie_27205"])
            assertEquals(1, fullGroups["tmdb_movie_78"])
            assertEquals(1, fullGroups["tmdb_movie_78_ed_final_cut"])
        } finally {
            db.close()
        }
    }
}
