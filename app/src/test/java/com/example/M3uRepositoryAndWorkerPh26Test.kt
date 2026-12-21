package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.PlaylistEntity
import com.example.data.repository.IptvRepository
import com.example.data.source.IptvSourceType
import com.example.data.sync.CatalogUpdateCheckWorker
import java.io.File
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class M3uRepositoryAndWorkerPh26Test {

    private lateinit var db: StreamVaultDatabase
    private lateinit var repository: IptvRepository
    private val tempFiles = mutableListOf<File>()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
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
            syncSectionStateDao = db.syncSectionStateDao()
        )
    }

    @After
    fun tearDown() {
        db.close()
        tempFiles.forEach { runCatching { it.delete() } }
        tempFiles.clear()
    }

    private fun writeTempM3u(content: String): File {
        val file = File.createTempFile("setplay_ph26_", ".m3u")
        file.writeText(content)
        tempFiles.add(file)
        return file
    }

    @Test
    fun syncPlaylist_m3uLocal_persistsCatalogAndLiveSyncStateWithoutXtream() = runBlocking {
        val m3uFile = writeTempM3u(
            """
            #EXTM3U
            #EXTINF:-1 tvg-id="bbc.one" group-title="UK News",BBC One HD
            https://stream.example.invalid/live/bbc1.m3u8
            #EXTINF:-1 tvg-id="sky.sports" group-title="UK Sports",Sky Sports Main
            https://stream.example.invalid/live/skysports.m3u8
            #EXTINF:-1 group-title="Movies Action",Inception (2010)
            https://stream.example.invalid/vod/inception.mp4
            #EXTINF:-1 group-title="Series Drama",Breaking Bad S01E01
            https://stream.example.invalid/series/bb_s01e01.mkv
            #EXTINF:-1 group-title="Series Drama",Breaking Bad S01E02
            https://stream.example.invalid/series/bb_s01e02.mkv
            #EXTINF:-1 group-title="Series Drama",Breaking Bad S02E01
            https://stream.example.invalid/series/bb_s02e01.mkv
            """.trimIndent()
        )

        val playlistId = db.playlistDao().insertPlaylist(
            PlaylistEntity(
                name = "Local M3U",
                serverUrl = "",
                username = "",
                password = "",
                sourceType = IptvSourceType.M3U_LOCAL.wireValue,
                localFilePath = m3uFile.absolutePath,
                isActive = true
            )
        )
        val playlist = db.playlistDao().getPlaylistById(playlistId)!!

        val syncResult = repository.syncPlaylist(playlist)
        assertTrue("Expected local M3U sync to succeed: ${syncResult.exceptionOrNull()}", syncResult.isSuccess)

        assertEquals(2, db.streamDao().countStreams(playlistId, "live"))
        assertEquals(1, db.streamDao().countStreams(playlistId, "movie"))
        assertEquals(3, db.streamDao().countStreams(playlistId, "series"))
        assertEquals(2, db.streamDao().getLiveStreamsOnce(playlistId).size)

        val liveState = db.syncSectionStateDao().getSectionOnce(playlistId, "LIVE")
        assertNotNull(liveState)
        assertEquals("COMPLETED", liveState?.status)
        assertEquals(100, liveState?.progressPercent)
        assertEquals(2, liveState?.totalDiscovered)

        // Non-LIVE section requests on M3U playlists should short-circuit cleanly without Xtream calls
        assertTrue(repository.syncPlaylistSection(playlist, "MOVIE").isSuccess)
        assertTrue(repository.syncPlaylistSection(playlist, "SERIES").isSuccess)
    }

    @Test
    fun fetchSeriesDetails_m3uLocal_groupsSeasonsAndEpisodesLocallyFromRoom() = runBlocking {
        val m3uFile = writeTempM3u(
            """
            #EXTM3U
            #EXTINF:-1 group-title="Sci-Fi Series",Dark S01E01
            https://stream.example.invalid/series/dark_s01e01.mp4
            #EXTINF:-1 group-title="Sci-Fi Series",Dark S01E02
            https://stream.example.invalid/series/dark_s01e02.mp4
            #EXTINF:-1 group-title="Sci-Fi Series",Dark S02E01
            https://stream.example.invalid/series/dark_s02e01.mp4
            """.trimIndent()
        )

        val playlistId = db.playlistDao().insertPlaylist(
            PlaylistEntity(
                name = "Local Series M3U",
                serverUrl = "",
                username = "",
                password = "",
                sourceType = IptvSourceType.M3U_LOCAL.wireValue,
                localFilePath = m3uFile.absolutePath,
                isActive = true
            )
        )
        val playlist = db.playlistDao().getPlaylistById(playlistId)!!
        assertTrue(repository.syncPlaylist(playlist).isSuccess)

        val seriesList = db.streamDao().getSeriesEpisodesByParentKey(playlistId, "dark")
        assertEquals(3, seriesList.size)

        val details = repository.fetchSeriesDetails(playlist, seriesList.first())
        assertEquals(2, details.seasons.size)
        assertEquals(1, details.seasons[0].seasonNumber)
        assertEquals(2, details.seasons[0].episodes.size)
        assertEquals(1, details.seasons[0].episodes[0].episodeNumber)
        assertEquals(2, details.seasons[0].episodes[1].episodeNumber)
        assertEquals(2, details.seasons[1].seasonNumber)
        assertEquals(1, details.seasons[1].episodes.size)
        assertEquals(1, details.seasons[1].episodes[0].episodeNumber)
    }

    @Test
    fun refreshEpgForStream_m3uPlaylist_skipsXtreamShortEpgCleanly() = runBlocking {
        val playlistId = db.playlistDao().insertPlaylist(
            PlaylistEntity(
                name = "Remote M3U",
                serverUrl = "http://127.0.0.1:1/unreachable.m3u",
                username = "",
                password = "",
                sourceType = IptvSourceType.M3U_URL.wireValue,
                isActive = true
            )
        )
        val playlist = db.playlistDao().getPlaylistById(playlistId)!!

        // Must be a no-op with zero network calls or exceptions
        repository.refreshEpgForStream(playlist, streamId = 42L)
        assertTrue(db.epgDao().getNowAndNextProgramsOnce(playlistId, 42L, 0L).isEmpty())
    }

    @Test
    fun evaluateM3uHeadChange_handles304MatchingAndChangedHeaders() {
        assertFalse(CatalogUpdateCheckWorker.evaluateM3uHeadChange("\"v1\"", "Mon, 01 Jan 2026 00:00:00 GMT", 4096L, 304, "\"v2\"", "Tue, 02 Jan 2026 00:00:00 GMT", 8192L))
        assertFalse(CatalogUpdateCheckWorker.evaluateM3uHeadChange("\"v1\"", "Mon, 01 Jan 2026 00:00:00 GMT", 4096L, 200, "\"v1\"", "Mon, 01 Jan 2026 00:00:00 GMT", 4096L))
        assertTrue(CatalogUpdateCheckWorker.evaluateM3uHeadChange("\"v1\"", "", -1L, 200, "\"v2\"", "", -1L))
        assertTrue(CatalogUpdateCheckWorker.evaluateM3uHeadChange("", "Mon, 01 Jan 2026 00:00:00 GMT", -1L, 200, "", "Wed, 03 Jan 2026 00:00:00 GMT", -1L))
        assertTrue(CatalogUpdateCheckWorker.evaluateM3uHeadChange("", "", 4096L, 200, "", "", 5120L))
        assertFalse(CatalogUpdateCheckWorker.evaluateM3uHeadChange("\"v1\"", "", 4096L, 503, "\"v2\"", "", 9999L))
        assertFalse(CatalogUpdateCheckWorker.evaluateM3uHeadChange("", "", -1L, 200, "\"v2\"", "Wed, 03 Jan 2026 00:00:00 GMT", 5120L))
    }
}
