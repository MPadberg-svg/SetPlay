package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.PlaylistEntity
import com.example.data.repository.IptvRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class DeletionGuardTest {

    @Test
    fun evaluateDeletionGuardCovers40Percent80PercentAnd95PercentFixtures() {
        // 40% returned (80/200) -> Run 1 blocked (consecutiveDropRuns -> 1), Run 2 confirmed (allowed, resets to 0)
        val drop40Run1 = IptvRepository.evaluateDeletionGuard(
            previousCount = 200,
            returnedCount = 80,
            previousConsecutiveDropRuns = 0,
            sectionLabel = "Movies"
        )
        assertFalse("40% return on run 1 must block deletion", drop40Run1.allowDeletion)
        assertEquals(1, drop40Run1.nextConsecutiveDropRuns)
        assertTrue(drop40Run1.warningMessage.contains("80/200"))

        val drop40Run2 = IptvRepository.evaluateDeletionGuard(
            previousCount = 200,
            returnedCount = 80,
            previousConsecutiveDropRuns = drop40Run1.nextConsecutiveDropRuns,
            sectionLabel = "Movies"
        )
        assertTrue("40% return confirmed on 2nd consecutive run must allow deletion", drop40Run2.allowDeletion)
        assertEquals(0, drop40Run2.nextConsecutiveDropRuns)
        assertEquals("", drop40Run2.warningMessage)

        // 80% returned (160/200) -> still < 85% retention! Run 1 blocked, Run 2 confirmed
        val drop80Run1 = IptvRepository.evaluateDeletionGuard(
            previousCount = 200,
            returnedCount = 160,
            previousConsecutiveDropRuns = 0,
            sectionLabel = "Movies"
        )
        assertFalse("80% return (< 85% retention) on run 1 must block deletion", drop80Run1.allowDeletion)
        assertEquals(1, drop80Run1.nextConsecutiveDropRuns)

        val drop80Run2 = IptvRepository.evaluateDeletionGuard(
            previousCount = 200,
            returnedCount = 160,
            previousConsecutiveDropRuns = drop80Run1.nextConsecutiveDropRuns,
            sectionLabel = "Movies"
        )
        assertTrue("80% return confirmed on run 2 must allow deletion", drop80Run2.allowDeletion)
        assertEquals(0, drop80Run2.nextConsecutiveDropRuns)

        // 95% returned (190/200) -> >= 85% retention: allowed immediately & resets prior drop streak to 0
        val retain95 = IptvRepository.evaluateDeletionGuard(
            previousCount = 200,
            returnedCount = 190,
            previousConsecutiveDropRuns = 1,
            sectionLabel = "Movies"
        )
        assertTrue("95% return (>= 85% retention) must allow normal deletion immediately", retain95.allowDeletion)
        assertEquals("Clean >=85% run must reset consecutiveDropRuns to 0", 0, retain95.nextConsecutiveDropRuns)
        assertEquals("", retain95.warningMessage)
    }

    @Test
    fun syncPlaylistSectionEnforces85PercentRetentionAndTwoConsecutiveRunConfirmationEndToEnd() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, StreamVaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        // Returned count controlled per sync phase (baseline = 120 movies, > 100 guard threshold)
        val returnedCountControl = AtomicInteger(120)
        val server = ServerSocket(0)
        val port = server.localPort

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
                            val body = when {
                                reqLine.contains("get_vod_categories") ->
                                    """[{"category_id":"10","category_name":"EN | Movies"}]"""
                                reqLine.contains("get_vod_streams") -> {
                                    val count = returnedCountControl.get()
                                    val sb = StringBuilder("[")
                                    for (i in 1..count) {
                                        if (i > 1) sb.append(',')
                                        sb.append(
                                            """{"stream_id":${20_000 + i},"name":"Guard Movie $i (2024)","stream_type":"movie","stream_icon":"https://img/g$i.jpg","rating":"7.0","added":"1710000000","category_id":"10","container_extension":"mp4","tmdb":"${900_000 + i}"}"""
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
                    name = "Deletion Guard E2E",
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

            // Baseline: 120 movies synced cleanly
            returnedCountControl.set(120)
            assertTrue(repo.syncPlaylistSection(playlist, "MOVIE").isSuccess)
            assertEquals(120, db.streamDao().countStreams(playlistId, "movie"))
            assertEquals(0, db.syncSectionStateDao().getSectionOnce(playlistId, "MOVIE")!!.consecutiveDropRuns)

            // Fixture 1 (40% = 48/120) Run 1 -> MUST skip deletion, increment consecutiveDropRuns = 1, set warning
            returnedCountControl.set(48)
            assertTrue(repo.syncPlaylistSection(playlist, "MOVIE").isSuccess)
            assertEquals("40% partial response on Run 1 must preserve all 120 rows", 120, db.streamDao().countStreams(playlistId, "movie"))
            val stateAfter40Run1 = db.syncSectionStateDao().getSectionOnce(playlistId, "MOVIE")!!
            assertEquals(0, stateAfter40Run1.itemsRemoved)
            assertEquals(1, stateAfter40Run1.consecutiveDropRuns)
            assertTrue(stateAfter40Run1.pendingUpdateAvailable)

            // Recovery (95% = 114/120) -> >= 85% retention: deletes the 6 missing movies AND resets consecutiveDropRuns = 0
            returnedCountControl.set(114)
            assertTrue(repo.syncPlaylistSection(playlist, "MOVIE").isSuccess)
            assertEquals("95% response must cleanly remove 6 missing rows", 114, db.streamDao().countStreams(playlistId, "movie"))
            val stateAfter95 = db.syncSectionStateDao().getSectionOnce(playlistId, "MOVIE")!!
            assertEquals(6, stateAfter95.itemsRemoved)
            assertEquals(0, stateAfter95.consecutiveDropRuns)
            assertFalse(stateAfter95.pendingUpdateAvailable)

            // Fixture 2 (80% = 91/114 -> 79.8% < 85%) Run 1 -> blocked, consecutiveDropRuns = 1
            returnedCountControl.set(91)
            assertTrue(repo.syncPlaylistSection(playlist, "MOVIE").isSuccess)
            assertEquals("80% response on Run 1 must NOT delete rows", 114, db.streamDao().countStreams(playlistId, "movie"))
            val stateAfter80Run1 = db.syncSectionStateDao().getSectionOnce(playlistId, "MOVIE")!!
            assertEquals(0, stateAfter80Run1.itemsRemoved)
            assertEquals(1, stateAfter80Run1.consecutiveDropRuns)
            assertTrue(stateAfter80Run1.pendingUpdateAvailable)

            // Fixture 2 Run 2 (confirmed 80% = 91/114) -> 2nd consecutive run confirms deletion & resets counter to 0
            returnedCountControl.set(91)
            assertTrue(repo.syncPlaylistSection(playlist, "MOVIE").isSuccess)
            assertEquals("Confirmed 2nd consecutive drop run must delete missing rows", 91, db.streamDao().countStreams(playlistId, "movie"))
            val stateAfter80Run2 = db.syncSectionStateDao().getSectionOnce(playlistId, "MOVIE")!!
            assertEquals(23, stateAfter80Run2.itemsRemoved)
            assertEquals(0, stateAfter80Run2.consecutiveDropRuns)
            assertFalse(stateAfter80Run2.pendingUpdateAvailable)
        } finally {
            runCatching { server.close() }
            db.close()
        }
    }
}
