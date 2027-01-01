package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.repository.IptvRepository
import com.example.data.source.IptvSourceType
import com.example.ui.vod.deduplicateContinueWatching
import com.example.ui.vod.extractContinueWatchingVersionBadge
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * PH-37 verification for Continue Watching / Recently Watched management, multi-version badge
 * extraction, >=92% auto-complete, and deduplication hardening.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WatchHistoryAndVersionIdentityPh37Test {

    private lateinit var db: StreamVaultDatabase
    private lateinit var repository: IptvRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, StreamVaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = IptvRepository(
            playlistDao = db.playlistDao(),
            categoryDao = db.categoryDao(),
            streamDao = db.streamDao(),
            epgDao = db.epgDao(),
            parentalDao = db.parentalSettingsDao(),
            vodGroupDao = db.vodGroupDao(),
            database = db,
            appContext = context
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun resolveProjectFile(relativeFromRoot: String): File {
        val fromRoot = File(relativeFromRoot)
        if (fromRoot.exists()) return fromRoot
        val fromApp = File("..", relativeFromRoot)
        if (fromApp.exists()) return fromApp
        error("Could not locate $relativeFromRoot from ${File(".").absolutePath}")
    }

    @Test
    fun extractContinueWatchingVersionBadge_parsesLanguageAndQualityCleanly() {
        assertTrue(extractContinueWatchingVersionBadge("ES| Prison Break S01E02").contains("ES"))
        assertEquals("IT · 4K", extractContinueWatchingVersionBadge("IT | Beekeeper (2024) 4K"))
        assertEquals("VOSTFR · 1080p", extractContinueWatchingVersionBadge("VOSTFR - Nobody 1080p"))
        assertEquals("", extractContinueWatchingVersionBadge("Inception (2010)"))
    }

    @Test
    fun isPlaybackConsideredFinished_enforcesNinetyTwoPercentThreshold() {
        assertTrue(repository.isPlaybackConsideredFinished(93L * 60_000L, 100L * 60_000L))
        assertFalse(repository.isPlaybackConsideredFinished(12L * 60_000L, 100L * 60_000L))
        assertFalse(repository.isPlaybackConsideredFinished(50L * 60_000L, 0L))
    }

    @Test
    fun deduplicateContinueWatching_collapsesYearVariantKeysKeepingMostRecent() {
        val older = StreamEntity(
            id = 1L, playlistId = 1L, streamId = 1001L, categoryId = "10",
            name = "Nobody", streamType = "movie", canonicalGroupKey = "",
            watchHistoryTimestamp = 1_000L, lastPositionMs = 600_000L
        )
        val newer = StreamEntity(
            id = 2L, playlistId = 1L, streamId = 1002L, categoryId = "10",
            name = "IT | Nobody (2021) 4K", streamType = "movie", canonicalGroupKey = "nobody_2021",
            watchHistoryTimestamp = 2_000L, lastPositionMs = 1_200_000L
        )
        val deduped = deduplicateContinueWatching(listOf(older, newer), "movie")
        assertEquals(1, deduped.size)
        assertEquals(1002L, deduped.first().streamId)
    }

    @Test
    fun watchHistoryManagement_removesContinueWatchingAndLiveRecentsSafely() = runBlocking {
        val playlistId = db.playlistDao().insertPlaylist(
            PlaylistEntity(
                name = "Test Source", serverUrl = "https://example.invalid",
                username = "u", password = "p", sourceType = IptvSourceType.XTREAM.wireValue, isActive = true
            )
        )
        db.streamDao().insertStreamsBatch(listOf(
            StreamEntity(playlistId = playlistId, streamId = 501L, categoryId = "m1", name = "IT | Beekeeper (2024) 4K", streamType = "movie", canonicalGroupKey = "beekeeper_2024", isFavorite = true),
            StreamEntity(playlistId = playlistId, streamId = 601L, categoryId = "l1", name = "beIN Sports 1 HD", streamType = "live"),
            StreamEntity(playlistId = playlistId, streamId = 602L, categoryId = "l1", name = "Sky Sports Premier League", streamType = "live")
        ))
        val movie = db.streamDao().getStreamByProviderId(playlistId, 501L)!!
        val live1 = db.streamDao().getStreamByProviderId(playlistId, 601L)!!
        val live2 = db.streamDao().getStreamByProviderId(playlistId, 602L)!!

        repository.updatePlaybackPosition(movie.id, 18L * 60_000L, 105L * 60_000L)
        repository.updatePlaybackPosition(live1.id, 0L, 0L)
        repository.updatePlaybackPosition(live2.id, 0L, 0L)

        // Verify persisted duration + removeFromContinueWatching clears both tables while preserving favorite
        val stateBefore = db.titleUserStateDao().getState(playlistId, "movie", "beekeeper_2024")
        assertNotNull(stateBefore)
        assertEquals(105L * 60_000L, stateBefore?.durationMs)

        repository.removeFromContinueWatching(movie)
        val movieAfter = db.streamDao().getStreamById(movie.id)!!
        assertEquals(0L, movieAfter.watchHistoryTimestamp)
        assertEquals(0L, movieAfter.lastPositionMs)
        assertTrue(movieAfter.isFavorite)
        val stateAfter = db.titleUserStateDao().getState(playlistId, "movie", "beekeeper_2024")!!
        assertEquals(0L, stateAfter.watchHistoryTimestamp)
        assertEquals(0L, stateAfter.lastPositionMs)
        assertTrue(stateAfter.isFavorite)

        // Restore movie CW, verify >=92% auto-complete clears CW while preserving favorite
        repository.updatePlaybackPosition(movie.id, 20L * 60_000L, 105L * 60_000L)
        repository.updatePlaybackPosition(movie.id, 98L * 60_000L, 105L * 60_000L)
        val autoCompleted = db.streamDao().getStreamById(movie.id)!!
        assertEquals(0L, autoCompleted.watchHistoryTimestamp)
        assertTrue(autoCompleted.isFavorite)

        // Restore movie CW, then verify Live single remove + clearAll leave movie untouched
        repository.updatePlaybackPosition(movie.id, 20L * 60_000L, 105L * 60_000L)
        repository.removeFromRecentlyWatched(live1.id)
        val recentAfterSingle = db.streamDao().getRecentlyWatched(playlistId).first()
        assertFalse(recentAfterSingle.any { it.streamId == 601L })
        assertTrue(recentAfterSingle.any { it.streamId == 602L })
        assertNotNull(db.streamDao().getStreamById(live1.id))

        repository.clearRecentlyWatchedLive(playlistId)
        val recentAfterClear = db.streamDao().getRecentlyWatched(playlistId).first()
        assertFalse(recentAfterClear.any { it.streamType == "live" })
        assertTrue(recentAfterClear.any { it.streamId == 501L })
    }

    @Test
    fun ph37Contracts_preserveVersionAndCardDimensions() {
        val gradleProps = resolveProjectFile("gradle.properties").readText()
        val versionCode = Regex("""SETPLAY_VERSION_CODE=(\d+)""").find(gradleProps)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("Expected SETPLAY_VERSION_CODE >= 49", versionCode >= 49)
        assertTrue("Expected semver SETPLAY_VERSION_NAME", Regex("""SETPLAY_VERSION_NAME=\d+\.\d+\.\d+""").containsMatchIn(gradleProps))

        val vodDiscoverySrc = resolveProjectFile("app/src/main/java/com/example/ui/vod/VodDiscoveryComponents.kt").readText()
        assertTrue(vodDiscoverySrc.contains(".width(248.dp)"))
        assertTrue(vodDiscoverySrc.contains(".height(96.dp)"))
        assertTrue(vodDiscoverySrc.contains("cw_remove_"))
        assertTrue(vodDiscoverySrc.contains("cw_version_badge_"))
    }
}
