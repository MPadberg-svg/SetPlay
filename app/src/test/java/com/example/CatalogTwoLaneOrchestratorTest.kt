package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.CategoryEntity
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.model.SyncSectionStateEntity
import com.example.data.remote.XtreamClient
import com.example.data.repository.IptvRepository
import com.example.data.sync.CatalogSyncYieldedException
import com.example.data.sync.CatalogTaskOrchestrator
import com.example.data.sync.CatalogTaskStateMachine
import com.example.data.sync.SyncStatus
import com.example.data.sync.TaskPriority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CatalogTwoLaneOrchestratorTest {

    @Test
    fun t039_liveLaneClaimsConcurrentlyWhileCatalogMovieIsRunning() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = StreamVaultDatabase.getInstance(context)
        val dao = db.syncSectionStateDao()
        val playlistId = 99101L
        try {
            CatalogTaskOrchestrator.clearForTest(context)
            db.openHelper.writableDatabase.execSQL(
                "DELETE FROM sync_section_state WHERE playlistId = ?",
                arrayOf(playlistId)
            )

            assertTrue(
                CatalogTaskOrchestrator.enqueueSection(
                    context = context,
                    playlistId = playlistId,
                    sectionType = "MOVIE",
                    priority = TaskPriority.INITIAL_ACCOUNT_SYNC
                )
            )
            assertTrue(
                CatalogTaskOrchestrator.enqueueSection(
                    context = context,
                    playlistId = playlistId,
                    sectionType = "LIVE",
                    priority = TaskPriority.INITIAL_ACCOUNT_SYNC
                )
            )

            val claimedMovie = CatalogTaskOrchestrator.claimNextTaskForLane(
                context = context,
                workerId = "worker-1:CATALOG",
                lane = CatalogTaskOrchestrator.LANE_CATALOG
            )
            assertNotNull("MOVIE must be claimed on CATALOG lane", claimedMovie)
            assertEquals("MOVIE", claimedMovie!!.sectionType)
            assertEquals(CatalogTaskOrchestrator.LANE_CATALOG, claimedMovie.lane)
            assertEquals(SyncStatus.RUNNING.name, claimedMovie.status)

            val claimedLive = CatalogTaskOrchestrator.claimNextTaskForLane(
                context = context,
                workerId = "worker-1:LIVE",
                lane = CatalogTaskOrchestrator.LANE_LIVE
            )
            assertNotNull("LIVE must claim concurrently on LIVE lane while MOVIE is RUNNING", claimedLive)
            assertEquals("LIVE", claimedLive!!.sectionType)
            assertEquals(CatalogTaskOrchestrator.LANE_LIVE, claimedLive.lane)
            assertEquals(SyncStatus.RUNNING.name, claimedLive.status)

            val runningLive = dao.getRunningByLane(CatalogTaskOrchestrator.LANE_LIVE)
            val runningCatalog = dao.getRunningByLane(CatalogTaskOrchestrator.LANE_CATALOG)
            assertEquals(1, runningLive.size)
            assertEquals(1, runningCatalog.size)
        } finally {
            CatalogTaskOrchestrator.clearForTest(context)
            db.openHelper.writableDatabase.execSQL(
                "DELETE FROM sync_section_state WHERE playlistId = ?",
                arrayOf(playlistId)
            )
        }
    }

    @Test
    fun t039_catalogLaneEnforcesSingleRunningExclusionBetweenMovieAndSeries() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = StreamVaultDatabase.getInstance(context)
        val playlistId = 99102L
        try {
            CatalogTaskOrchestrator.clearForTest(context)
            db.openHelper.writableDatabase.execSQL(
                "DELETE FROM sync_section_state WHERE playlistId = ?",
                arrayOf(playlistId)
            )

            assertTrue(
                CatalogTaskOrchestrator.enqueueSection(
                    context = context,
                    playlistId = playlistId,
                    sectionType = "MOVIE",
                    priority = TaskPriority.INITIAL_ACCOUNT_SYNC
                )
            )
            assertTrue(
                CatalogTaskOrchestrator.enqueueSection(
                    context = context,
                    playlistId = playlistId,
                    sectionType = "SERIES",
                    priority = TaskPriority.INITIAL_ACCOUNT_SYNC
                )
            )

            val firstCatalog = CatalogTaskOrchestrator.claimNextTaskForLane(
                context = context,
                workerId = "worker-cat-1",
                lane = CatalogTaskOrchestrator.LANE_CATALOG
            )
            assertNotNull(firstCatalog)
            assertEquals("MOVIE", firstCatalog!!.sectionType)

            val overlappingSeries = CatalogTaskOrchestrator.claimNextTaskForLane(
                context = context,
                workerId = "worker-cat-2",
                lane = CatalogTaskOrchestrator.LANE_CATALOG
            )
            assertNull(
                "SERIES must NOT be claimed on CATALOG lane while MOVIE is RUNNING",
                overlappingSeries
            )

            CatalogTaskOrchestrator.markTaskTerminal(
                context = context,
                playlistId = playlistId,
                sectionType = "MOVIE",
                workerId = "worker-cat-1",
                terminalStatus = SyncStatus.COMPLETED
            )

            val secondCatalog = CatalogTaskOrchestrator.claimNextTaskForLane(
                context = context,
                workerId = "worker-cat-1",
                lane = CatalogTaskOrchestrator.LANE_CATALOG
            )
            assertNotNull("SERIES must claim after MOVIE completes", secondCatalog)
            assertEquals("SERIES", secondCatalog!!.sectionType)
        } finally {
            CatalogTaskOrchestrator.clearForTest(context)
            db.openHelper.writableDatabase.execSQL(
                "DELETE FROM sync_section_state WHERE playlistId = ?",
                arrayOf(playlistId)
            )
        }
    }

    @Test
    fun t039_higherPriorityCatalogPreemptsViaYieldAndFsmInterruptedToPendingPreservingCheckpoint() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = StreamVaultDatabase.getInstance(context)
        val dao = db.syncSectionStateDao()
        val playlistId = 99103L
        try {
            CatalogTaskOrchestrator.clearForTest(context)
            db.openHelper.writableDatabase.execSQL(
                "DELETE FROM sync_section_state WHERE playlistId = ?",
                arrayOf(playlistId)
            )

            // FSM invariant guard: RUNNING -> PENDING is strictly forbidden
            assertFalse(
                "CatalogTaskStateMachine must forbid direct RUNNING -> PENDING",
                CatalogTaskStateMachine.canTransition(SyncStatus.RUNNING, SyncStatus.PENDING)
            )
            assertTrue(
                CatalogTaskStateMachine.canTransition(SyncStatus.RUNNING, SyncStatus.INTERRUPTED)
            )
            assertTrue(
                CatalogTaskStateMachine.canTransition(SyncStatus.INTERRUPTED, SyncStatus.PENDING)
            )

            // 1. Start lower-priority SERIES task on CATALOG lane
            assertTrue(
                CatalogTaskOrchestrator.enqueueSection(
                    context = context,
                    playlistId = playlistId,
                    sectionType = "SERIES",
                    priority = TaskPriority.INITIAL_ACCOUNT_SYNC
                )
            )
            val runningSeries = CatalogTaskOrchestrator.claimNextTaskForLane(
                context = context,
                workerId = "worker-cat",
                lane = CatalogTaskOrchestrator.LANE_CATALOG
            )
            assertNotNull(runningSeries)
            assertEquals("SERIES", runningSeries!!.sectionType)
            assertFalse(runningSeries.yieldRequested)

            // 2. Enqueue higher-priority MOVIE task on CATALOG lane -> must set yieldRequested = true on SERIES
            assertTrue(
                CatalogTaskOrchestrator.enqueueSection(
                    context = context,
                    playlistId = playlistId,
                    sectionType = "MOVIE",
                    priority = TaskPriority.USER_SECTION_SYNC
                )
            )
            val seriesAfterPreemptRequest = dao.getSectionOnce(playlistId, "SERIES")!!
            assertTrue(
                "Higher-priority MOVIE enqueue must set yieldRequested=true on running SERIES",
                seriesAfterPreemptRequest.yieldRequested
            )

            // 3. Yield running SERIES via RUNNING -> INTERRUPTED -> PENDING preserving DOWNLOADED checkpoint
            val yielded = CatalogTaskOrchestrator.yieldRunningCatalogTask(
                context = context,
                playlistId = playlistId,
                sectionType = "SERIES",
                checkpointStage = CatalogTaskOrchestrator.CHECKPOINT_DOWNLOADED,
                workerId = "worker-cat"
            )
            assertTrue("yieldRunningCatalogTask must succeed", yielded)

            val seriesYieldedRow = dao.getSectionOnce(playlistId, "SERIES")!!
            assertEquals(SyncStatus.PENDING.name, seriesYieldedRow.status)
            assertEquals(CatalogTaskOrchestrator.CHECKPOINT_DOWNLOADED, seriesYieldedRow.checkpointStage)
            assertFalse(seriesYieldedRow.yieldRequested)
            assertEquals("", seriesYieldedRow.ownerWorkerId)
            assertEquals(0L, seriesYieldedRow.heartbeatMs)
            assertEquals(TaskPriority.INITIAL_ACCOUNT_SYNC.rank, seriesYieldedRow.queuePriority)

            // 4. Higher-priority MOVIE claims next
            val claimedMovie = CatalogTaskOrchestrator.claimNextTaskForLane(
                context = context,
                workerId = "worker-cat",
                lane = CatalogTaskOrchestrator.LANE_CATALOG
            )
            assertNotNull(claimedMovie)
            assertEquals("MOVIE", claimedMovie!!.sectionType)

            CatalogTaskOrchestrator.markTaskTerminal(
                context = context,
                playlistId = playlistId,
                sectionType = "MOVIE",
                workerId = "worker-cat",
                terminalStatus = SyncStatus.COMPLETED
            )

            // 5. Yielded SERIES resumes afterward with checkpointStage == DOWNLOADED intact
            val resumedSeries = CatalogTaskOrchestrator.claimNextTaskForLane(
                context = context,
                workerId = "worker-cat",
                lane = CatalogTaskOrchestrator.LANE_CATALOG
            )
            assertNotNull(resumedSeries)
            assertEquals("SERIES", resumedSeries!!.sectionType)
            assertEquals(CatalogTaskOrchestrator.CHECKPOINT_DOWNLOADED, resumedSeries.checkpointStage)
        } finally {
            CatalogTaskOrchestrator.clearForTest(context)
            db.openHelper.writableDatabase.execSQL(
                "DELETE FROM sync_section_state WHERE playlistId = ?",
                arrayOf(playlistId)
            )
        }
    }

    @Test
    fun t039_resumingFromDownloadedCheckpointSkipsNetworkAndPublishesVodGroups() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = StreamVaultDatabase.getInstance(context)
        val playlistId = 99104L
        val httpCallCount = AtomicInteger(0)

        try {
            CatalogTaskOrchestrator.clearForTest(context)
            db.openHelper.writableDatabase.execSQL("DELETE FROM sync_section_state WHERE playlistId = ?", arrayOf(playlistId))
            db.openHelper.writableDatabase.execSQL("DELETE FROM vod_catalog_groups WHERE playlistId = ?", arrayOf(playlistId))
            db.openHelper.writableDatabase.execSQL("DELETE FROM vod_group_members WHERE playlistId = ?", arrayOf(playlistId))
            db.openHelper.writableDatabase.execSQL("DELETE FROM streams WHERE playlistId = ?", arrayOf(playlistId))
            db.openHelper.writableDatabase.execSQL("DELETE FROM categories WHERE playlistId = ?", arrayOf(playlistId))
            db.openHelper.writableDatabase.execSQL("DELETE FROM playlists WHERE id = ?", arrayOf(playlistId))

            val playlist = PlaylistEntity(
                id = playlistId,
                name = "Checkpoint Test Playlist",
                serverUrl = "https://mock-xtream.invalid",
                username = "demo",
                password = "secret",
                isActive = true
            )
            db.playlistDao().insertPlaylist(playlist)
            db.categoryDao().insertCategories(
                listOf(
                    CategoryEntity(
                        playlistId = playlistId,
                        categoryId = "cat_1",
                        categoryName = "EN | Action Movies",
                        type = "MOVIE"
                    )
                )
            )
            db.streamDao().insertStreamsBatch(
                listOf(
                    StreamEntity(
                        playlistId = playlistId,
                        streamId = 1001L,
                        name = "EN | Inception (2010) 4K",
                        streamType = "movie",
                        categoryId = "cat_1",
                        streamIcon = "https://img.example/inception.jpg",
                        tmdbId = "27205",
                        canonicalGroupKey = "inception_2010",
                        releaseYear = 2010,
                        ratingNumeric = 8.8
                    ),
                    StreamEntity(
                        playlistId = playlistId,
                        streamId = 1002L,
                        name = "FR | Inception (2010) HD",
                        streamType = "movie",
                        categoryId = "cat_1",
                        streamIcon = "https://img.example/inception.jpg",
                        tmdbId = "27205",
                        canonicalGroupKey = "inception_2010",
                        releaseYear = 2010,
                        ratingNumeric = 8.8
                    )
                )
            )
            db.syncSectionStateDao().upsert(
                SyncSectionStateEntity(
                    playlistId = playlistId,
                    sectionType = "MOVIE",
                    status = SyncStatus.PENDING.name,
                    stage = "PENDING",
                    lane = CatalogTaskOrchestrator.LANE_CATALOG,
                    checkpointStage = CatalogTaskOrchestrator.CHECKPOINT_DOWNLOADED,
                    yieldRequested = false,
                    queuePriority = TaskPriority.INITIAL_ACCOUNT_SYNC.rank
                )
            )

            val failOnNetworkClient = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    httpCallCount.incrementAndGet()
                    throw AssertionError("Network must NOT be invoked when resuming from DOWNLOADED checkpoint: ${chain.request().url}")
                }
                .build()

            val repo = IptvRepository(
                playlistDao = db.playlistDao(),
                categoryDao = db.categoryDao(),
                streamDao = db.streamDao(),
                epgDao = db.epgDao(),
                parentalDao = db.parentalSettingsDao(),
                xtreamClient = XtreamClient(failOnNetworkClient),
                vodGroupDao = db.vodGroupDao(),
                database = db,
                appContext = context,
                syncSectionStateDao = db.syncSectionStateDao()
            )

            val result = repo.syncPlaylistSection(
                playlist = playlist,
                sectionType = "MOVIE",
                categoryId = null,
                forceFullReconcile = false
            )

            assertTrue("Checkpoint resume sync must succeed: ${result.exceptionOrNull()}", result.isSuccess)
            assertEquals("Zero HTTP calls expected on DOWNLOADED checkpoint resume", 0, httpCallCount.get())
            assertTrue(
                "vod_catalog_groups must be populated from checkpoint resume",
                db.vodGroupDao().countGroupsByType(playlistId, "movie") > 0
            )
            val finalState = db.syncSectionStateDao().getSectionOnce(playlistId, "MOVIE")!!
            assertEquals(SyncStatus.COMPLETED.name, finalState.status)
            assertEquals(CatalogTaskOrchestrator.CHECKPOINT_NONE, finalState.checkpointStage)
            assertFalse(finalState.yieldRequested)
        } finally {
            CatalogTaskOrchestrator.clearForTest(context)
            db.openHelper.writableDatabase.execSQL("DELETE FROM sync_section_state WHERE playlistId = ?", arrayOf(playlistId))
            db.openHelper.writableDatabase.execSQL("DELETE FROM vod_catalog_groups WHERE playlistId = ?", arrayOf(playlistId))
            db.openHelper.writableDatabase.execSQL("DELETE FROM vod_group_members WHERE playlistId = ?", arrayOf(playlistId))
            db.openHelper.writableDatabase.execSQL("DELETE FROM streams WHERE playlistId = ?", arrayOf(playlistId))
            db.openHelper.writableDatabase.execSQL("DELETE FROM categories WHERE playlistId = ?", arrayOf(playlistId))
            db.openHelper.writableDatabase.execSQL("DELETE FROM playlists WHERE id = ?", arrayOf(playlistId))
        }
    }

    @Test
    fun t039_catalogSyncYieldsCleanlyWhenYieldRequestedIsTrue() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = StreamVaultDatabase.getInstance(context)
        val playlistId = 99105L

        try {
            CatalogTaskOrchestrator.clearForTest(context)
            db.openHelper.writableDatabase.execSQL("DELETE FROM sync_section_state WHERE playlistId = ?", arrayOf(playlistId))
            db.openHelper.writableDatabase.execSQL("DELETE FROM streams WHERE playlistId = ?", arrayOf(playlistId))
            db.openHelper.writableDatabase.execSQL("DELETE FROM playlists WHERE id = ?", arrayOf(playlistId))

            val playlist = PlaylistEntity(
                id = playlistId,
                name = "Yield Test Playlist",
                serverUrl = "https://mock-xtream.invalid",
                username = "demo",
                password = "secret",
                isActive = true
            )
            db.playlistDao().insertPlaylist(playlist)
            db.streamDao().insertStreamsBatch(
                listOf(
                    StreamEntity(
                        playlistId = playlistId,
                        streamId = 2001L,
                        name = "Dune (2021)",
                        streamType = "movie",
                        categoryId = "cat_1",
                        tmdbId = "438631",
                        canonicalGroupKey = "dune_2021",
                        releaseYear = 2021
                    )
                )
            )
            db.syncSectionStateDao().upsert(
                SyncSectionStateEntity(
                    playlistId = playlistId,
                    sectionType = "MOVIE",
                    status = SyncStatus.RUNNING.name,
                    stage = "PARSING_AND_VALIDATING",
                    lane = CatalogTaskOrchestrator.LANE_CATALOG,
                    checkpointStage = CatalogTaskOrchestrator.CHECKPOINT_DOWNLOADED,
                    yieldRequested = true,
                    ownerWorkerId = "worker-yield",
                    heartbeatMs = System.currentTimeMillis(),
                    queuePriority = TaskPriority.INITIAL_ACCOUNT_SYNC.rank
                )
            )

            val repo = IptvRepository(
                playlistDao = db.playlistDao(),
                categoryDao = db.categoryDao(),
                streamDao = db.streamDao(),
                epgDao = db.epgDao(),
                parentalDao = db.parentalSettingsDao(),
                xtreamClient = XtreamClient(),
                vodGroupDao = db.vodGroupDao(),
                database = db,
                appContext = context,
                syncSectionStateDao = db.syncSectionStateDao()
            )

            val result = repo.syncPlaylistSection(playlist = playlist, sectionType = "MOVIE")
            assertTrue("Yielded sync must return CatalogSyncYieldedException failure", result.isFailure)
            val err = result.exceptionOrNull()
            assertTrue(
                "Exception must be CatalogSyncYieldedException but was $err",
                err is CatalogSyncYieldedException
            )
            assertEquals(
                CatalogTaskOrchestrator.CHECKPOINT_DOWNLOADED,
                (err as CatalogSyncYieldedException).checkpointStage
            )
            val rowAfterYield = db.syncSectionStateDao().getSectionOnce(playlistId, "MOVIE")!!
            assertEquals(
                "Repository must keep row RUNNING for orchestrator RUNNING -> INTERRUPTED -> PENDING",
                SyncStatus.RUNNING.name,
                rowAfterYield.status
            )
        } finally {
            CatalogTaskOrchestrator.clearForTest(context)
            db.openHelper.writableDatabase.execSQL("DELETE FROM sync_section_state WHERE playlistId = ?", arrayOf(playlistId))
            db.openHelper.writableDatabase.execSQL("DELETE FROM streams WHERE playlistId = ?", arrayOf(playlistId))
            db.openHelper.writableDatabase.execSQL("DELETE FROM playlists WHERE id = ?", arrayOf(playlistId))
        }
    }

    @Test
    fun t039_xtreamClientEnforcesMaxRequestsPerHostTwoAndSingleFlightInteractiveDetails() = runBlocking {
        // 1. Default XtreamClient enforces maxRequestsPerHost == 2
        val defaultClient = XtreamClient()
        assertEquals(2, defaultClient.maxRequestsPerHost())

        // 2. Concurrent fetchVodMovieDetails and fetchSeriesDetails deduplicate in-flight requests
        val movieCalls = AtomicInteger(0)
        val seriesCalls = AtomicInteger(0)
        val movieStartedLatch = CountDownLatch(1)
        val seriesStartedLatch = CountDownLatch(1)

        val mockHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                val jsonBody = when {
                    url.contains("action=get_vod_info") -> {
                        movieCalls.incrementAndGet()
                        movieStartedLatch.countDown()
                        Thread.sleep(150L)
                        """{"info":{"name":"Interstellar","plot":"Space epic","cast":"Matthew McConaughey","backdrop_path":["https://img.example/bg.jpg"],"tmdb_id":"157336"},"movie_data":{"container_extension":"mp4"}}"""
                    }
                    url.contains("action=get_series_info") -> {
                        seriesCalls.incrementAndGet()
                        seriesStartedLatch.countDown()
                        Thread.sleep(150L)
                        """{"info":{"name":"Severance","plot":"Lumon Industries","tmdb_id":"95396"},"episodes":{"1":[{"id":"501","episode_num":1,"title":"Good News About Hell","container_extension":"mp4"}]}}"""
                    }
                    else -> "{}"
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(jsonBody.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val client = XtreamClient(mockHttp)

        val movieDeferred1 = async(Dispatchers.IO) {
            client.fetchVodMovieDetails(
                serverUrl = "https://provider.example",
                username = "user",
                password = "pw",
                vodId = 777L,
                fallbackTitle = "Interstellar",
                fallbackCover = "https://img.example/cover.jpg",
                fallbackRating = "8.7"
            )
        }
        assertTrue(movieStartedLatch.await(2, TimeUnit.SECONDS))
        val movieDeferred2 = async(Dispatchers.IO) {
            client.fetchVodMovieDetails(
                serverUrl = "https://provider.example",
                username = "user",
                password = "pw",
                vodId = 777L,
                fallbackTitle = "Interstellar",
                fallbackCover = "https://img.example/cover.jpg",
                fallbackRating = "8.7"
            )
        }
        val movieResults = awaitAll(movieDeferred1, movieDeferred2)
        assertEquals(1, movieCalls.get())
        assertEquals("Interstellar", movieResults[0].title)
        assertEquals("Interstellar", movieResults[1].title)

        // Subsequent call after completion must issue a fresh request (verifying finally cleanup)
        client.fetchVodMovieDetails(
            serverUrl = "https://provider.example",
            username = "user",
            password = "pw",
            vodId = 777L,
            fallbackTitle = "Interstellar",
            fallbackCover = "https://img.example/cover.jpg",
            fallbackRating = "8.7"
        )
        assertEquals(2, movieCalls.get())

        val seriesDeferred1 = async(Dispatchers.IO) {
            client.fetchSeriesDetails(
                serverUrl = "https://provider.example",
                username = "user",
                password = "pw",
                seriesId = 888L,
                fallbackTitle = "Severance",
                fallbackCover = "https://img.example/sev.jpg",
                fallbackRating = "8.7"
            )
        }
        assertTrue(seriesStartedLatch.await(2, TimeUnit.SECONDS))
        val seriesDeferred2 = async(Dispatchers.IO) {
            client.fetchSeriesDetails(
                serverUrl = "https://provider.example",
                username = "user",
                password = "pw",
                seriesId = 888L,
                fallbackTitle = "Severance",
                fallbackCover = "https://img.example/sev.jpg",
                fallbackRating = "8.7"
            )
        }
        val seriesResults = awaitAll(seriesDeferred1, seriesDeferred2)
        assertEquals(1, seriesCalls.get())
        assertEquals("Severance", seriesResults[0].title)
        assertEquals("Severance", seriesResults[1].title)
    }
}
