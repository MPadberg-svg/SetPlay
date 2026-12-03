package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.CategoryEntity
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.model.VodGroupingNormalizer
import com.example.data.repository.IptvRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UserStateCarryOverTest {

    @Test
    fun providerStreamIdRenumberingPreserves100PercentOfFavoritesAndMovieResumePositions() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, StreamVaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val serverPhase = AtomicInteger(1)
        val server = ServerSocket(0)
        val port = server.localPort
        val totalMovies = 40
        // 30% of movies (12 of 40: indices 1..12) get completely re-numbered streamIds in Phase 2
        val renumberedCount = 12

        val serverThread = Thread {
            while (!server.isClosed) {
                try {
                    val socket = server.accept()
                    Thread {
                        socket.use { s ->
                            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                            val reqLine = reader.readLine().orEmpty()
                            while (true) {
                                val h = reader.readLine() ?: break
                                if (h.isEmpty()) break
                            }
                            val phase = serverPhase.get()
                            val body = when {
                                reqLine.contains("get_vod_categories") ->
                                    """[{"category_id":"10","category_name":"EN | Action"}]"""
                                reqLine.contains("get_vod_streams") -> {
                                    val sb = StringBuilder("[")
                                    for (i in 1..totalMovies) {
                                        if (i > 1) sb.append(',')
                                        val sid = if (phase == 2 && i <= renumberedCount) 50_000 + i else 10_000 + i
                                        val tmdb = if (i % 2 == 0) (800_000 + i).toString() else ""
                                        sb.append(
                                            """{"stream_id":$sid,"name":"[EN] CarryOver Film $i (2024)","stream_type":"movie","stream_icon":"https://img/f$i.jpg","rating":"7.5","added":"1710000000","category_id":"10","container_extension":"mp4","tmdb":"$tmdb"}"""
                                        )
                                    }
                                    sb.append(']')
                                    sb.toString()
                                }
                                else ->
                                    """{"user_info":{"auth":1,"status":"Active"},"server_info":{"url":"127.0.0.1","port":"$port","server_protocol":"http"}}"""
                            }
                            val bytes = body.toByteArray(Charsets.UTF_8)
                            val response = "HTTP/1.1 200 OK\r\n" +
                                "Content-Type: application/json\r\n" +
                                "Content-Length: ${bytes.size}\r\n" +
                                "Connection: close\r\n\r\n"
                            val out = s.getOutputStream()
                            out.write(response.toByteArray(Charsets.UTF_8))
                            out.write(bytes)
                            out.flush()
                        }
                    }.start()
                } catch (_: Exception) {
                    // Socket closed
                }
            }
        }
        serverThread.isDaemon = true
        serverThread.start()

        try {
            val playlistId = db.playlistDao().insertPlaylist(
                PlaylistEntity(
                    name = "Carry-Over Test",
                    serverUrl = "http://127.0.0.1:$port",
                    username = "u",
                    password = "p",
                    isActive = true
                )
            )
            val playlist = db.playlistDao().getPlaylistById(playlistId)!!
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

            // Sync 1: initial catalog (40 movies, streamIds 10001..10040)
            serverPhase.set(1)
            assertTrue(repo.syncPlaylistSection(playlist, "MOVIE").isSuccess)
            assertEquals(totalMovies, db.streamDao().countStreams(playlistId, "movie"))

            // Mark all 12 soon-to-be-renumbered movies (mix of TMDB & non-TMDB) as favorites with unique resume positions
            for (i in 1..renumberedCount) {
                val oldStream = db.streamDao().getStreamByProviderId(playlistId, (10_000 + i).toLong())!!
                repo.toggleFavorite(oldStream.id, true)
                repo.savePlaybackProgressTick(
                    playlistId = playlistId,
                    streamId = oldStream.streamId,
                    streamType = "movie",
                    positionMs = i * 45_000L,
                    durationMs = 5_400_000L
                )
            }

            // Sync 2: 30% of provider streamIds re-numbered (10001..10012 -> 50001..50012)
            serverPhase.set(2)
            assertTrue(repo.syncPlaylistSection(playlist, "MOVIE", forceFullReconcile = true).isSuccess)
            assertEquals(totalMovies, db.streamDao().countStreams(playlistId, "movie"))

            // Assert 100% of favourites & movie resume positions carried over to the brand-new streamIds
            for (i in 1..renumberedCount) {
                val newProviderId = (50_000 + i).toLong()
                val newStream = db.streamDao().getStreamByProviderId(playlistId, newProviderId)
                assertNotNull("Expected re-numbered stream $newProviderId to exist", newStream)
                assertTrue(
                    "Favorite must survive provider streamId re-numbering for film $i",
                    newStream!!.isFavorite
                )
                val expectedPos = i * 45_000L
                assertEquals(
                    "streams.lastPositionMs must carry over for film $i",
                    expectedPos,
                    newStream.lastPositionMs
                )
                assertEquals(
                    "getSavedPlaybackProgressMs must resolve carried-over position for film $i",
                    expectedPos,
                    repo.getSavedPlaybackProgressMs(playlistId, newProviderId, "movie")
                )
            }
        } finally {
            runCatching { server.close() }
            db.close()
        }
    }

    @Test
    fun seriesEpisodeResumeCarriesOverAcrossEnglishToArabicVersionSwitch() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        IptvRepository.initEpisodePreferences(context)
        val db = Room.inMemoryDatabaseBuilder(context, StreamVaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val playlistId = db.playlistDao().insertPlaylist(
                PlaylistEntity(
                    name = "Series Carry-Over",
                    serverUrl = "http://series.example.com",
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

            val showKey = VodGroupingNormalizer.computeCanonicalGroupKey(
                streamType = "series",
                rawName = "[EN] Severance (2022)",
                tmdbId = "95396",
                releaseYear = 2022,
                streamId = 8001L
            )
            db.streamDao().insertStreamsBatch(
                listOf(
                    StreamEntity(
                        playlistId = playlistId,
                        streamId = 8001L,
                        categoryId = "s_en",
                        name = "[EN] Severance (2022)",
                        streamType = "series",
                        tmdbId = "95396",
                        canonicalGroupKey = showKey,
                        releaseYear = 2022
                    ),
                    StreamEntity(
                        playlistId = playlistId,
                        streamId = 8002L,
                        categoryId = "s_ar",
                        name = "[AR] Severance (2022)",
                        streamType = "series",
                        tmdbId = "95396",
                        canonicalGroupKey = showKey,
                        releaseYear = 2022
                    )
                )
            )
            repo.rebuildVodCatalogGroups(playlistId, "series")

            val enShow = db.streamDao().getStreamByProviderId(playlistId, 8001L)!!
            val arShow = db.streamDao().getStreamByProviderId(playlistId, 8002L)!!
            val enKey = repo.resolveCanonicalTitleKeyForStream(enShow)
            val arKey = repo.resolveCanonicalTitleKeyForStream(arShow)
            assertEquals("EN and AR versions must share identical canonical show titleKey", enKey, arKey)

            // User watches S01E03 on EN version (episodeId = 900103) up to 18m 42s
            repo.saveEpisodeResume(
                playlistId = playlistId,
                showTitleKey = enKey,
                seasonNumber = 1,
                episodeNumber = 3,
                episodeId = 900_103L,
                positionMs = 1_122_000L,
                durationMs = 2_880_000L
            )

            // Legacy SharedPreferences dual-write preserved for EN episodeId
            assertEquals(1_122_000L, repo.getEpisodePositionMs(playlistId, 900_103L))

            // User switches to AR version (different provider episodeId = 999_803) -> exact S01E03 resume retrieved!
            val arResume = repo.getEpisodeResumeForShow(
                playlistId = playlistId,
                showTitleKey = arKey,
                seasonNumber = 1,
                episodeNumber = 3,
                fallbackEpisodeId = 999_803L
            )
            assertNotNull("AR version must retrieve carried-over S01E03 resume state", arResume)
            assertEquals(1_122_000L, arResume!!.positionMs)
            assertEquals(2_880_000L, arResume.durationMs)
        } finally {
            IptvRepository.resetEpisodePreferencesForTesting()
            db.close()
        }
    }

    @Test
    fun backfillTitleUserStateAndGlobalSearchCanonicalTitleKeyRouting() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, StreamVaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val playlistId = db.playlistDao().insertPlaylist(
                PlaylistEntity(
                    name = "Backfill & Search Test",
                    serverUrl = "http://search.example.com",
                    username = "u",
                    password = "p",
                    isActive = true
                )
            )
            db.categoryDao().insertCategories(
                listOf(
                    CategoryEntity(playlistId = playlistId, categoryId = "cat_en", categoryName = "EN | 4K Movies", type = "MOVIE"),
                    CategoryEntity(playlistId = playlistId, categoryId = "cat_ar", categoryName = "AR | Aflam", type = "MOVIE")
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

            // Seed legacy streams with direct isFavorite/lastPositionMs (simulating pre-v14 upgrade)
            db.streamDao().insertStreamsBatch(
                listOf(
                    StreamEntity(
                        playlistId = playlistId,
                        streamId = 3101L,
                        categoryId = "cat_en",
                        name = "[EN] Interstellar (2014) 4K",
                        streamType = "movie",
                        tmdbId = "157336",
                        canonicalGroupKey = "tmdb_movie_157336",
                        releaseYear = 2014,
                        isFavorite = true,
                        lastPositionMs = 640_000L,
                        watchHistoryTimestamp = 1715000000000L
                    ),
                    StreamEntity(
                        playlistId = playlistId,
                        streamId = 3102L,
                        categoryId = "cat_ar",
                        name = "[AR] Interstellar (2014)",
                        streamType = "movie",
                        tmdbId = "157336",
                        canonicalGroupKey = "tmdb_movie_157336",
                        releaseYear = 2014
                    )
                )
            )
            repo.rebuildVodCatalogGroups(playlistId, "movie")

            // 1. Background backfill populates title_user_state from legacy streams columns
            val backfilledCount = repo.backfillTitleUserStateIfNeeded(playlistId)
            assertEquals(1, backfilledCount)
            val state = repo.getTitleUserState(playlistId, "movie", "tmdb_movie_157336")
            assertNotNull(state)
            assertTrue(state!!.isFavorite)
            assertEquals(640_000L, state.lastPositionMs)

            // 2. Global Search VOD result carries canonical materialized vod_catalog_groups.groupKey
            val searchResults = repo.searchAllStreams(playlistId, "Interstellar", null).first()
            assertEquals("Global Search must return deduplicated materialized VOD group", 1, searchResults.size)
            val movieHit = searchResults.first()
            assertEquals("tmdb_movie_157336", movieHit.canonicalGroupKey)

            // Opening details via search hit resolves both EN & AR versions directly from vod_group_members
            val versions = repo.getVodVersionsForGroup(
                playlistId = playlistId,
                streamType = "movie",
                canonicalGroupKey = movieHit.canonicalGroupKey,
                fallbackStream = movieHit
            )
            assertEquals(setOf(3101L, 3102L), versions.map { it.streamId }.toSet())
        } finally {
            db.close()
        }
    }
}
