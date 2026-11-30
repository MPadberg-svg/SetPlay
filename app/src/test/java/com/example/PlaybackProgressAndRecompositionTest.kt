package com.example

import android.app.Application
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.repository.IptvRepository
import com.example.ui.player.PlayerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaybackProgressAndRecompositionTest {

    @Test
    fun t023_roomMigration12To13CreatesPlaybackProgressTableAndExportsSchema13Json() {
        val relativeSchemaPath = "schemas/com.example.data.local.StreamVaultDatabase/13.json"
        val candidatePaths = listOf(
            File(relativeSchemaPath),
            File("app/$relativeSchemaPath")
        )
        val schemaFile = candidatePaths.firstOrNull { it.exists() && it.isFile }
        assertNotNull(
            "Expected KSP-exported Room v13 schema JSON at $relativeSchemaPath",
            schemaFile
        )
        val root = JSONObject(schemaFile!!.readText(Charsets.UTF_8))
        val databaseObj = root.getJSONObject("database")
        assertEquals(13, databaseObj.getInt("version"))

        val entitiesArray = databaseObj.getJSONArray("entities")
        var playbackProgressTableObj: JSONObject? = null
        for (i in 0 until entitiesArray.length()) {
            val entityObj = entitiesArray.getJSONObject(i)
            if (entityObj.getString("tableName") == "playback_progress") {
                playbackProgressTableObj = entityObj
            }
        }
        assertNotNull("Expected playback_progress table in exported v13 schema JSON", playbackProgressTableObj)

        val app = ApplicationProvider.getApplicationContext<Application>()
        val dbName = "t023_migration_12_13_test.db"
        app.deleteDatabase(dbName)

        val helperConfig = SupportSQLiteOpenHelper.Configuration.builder(app)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(12) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `streams` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `playlistId` INTEGER NOT NULL,
                            `streamId` INTEGER NOT NULL,
                            `name` TEXT NOT NULL,
                            `lastPositionMs` INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val openHelper = FrameworkSQLiteOpenHelperFactory().create(helperConfig)
        try {
            val db = openHelper.writableDatabase
            db.execSQL(
                "INSERT INTO streams (id, playlistId, streamId, name, lastPositionMs) " +
                    "VALUES (1, 10, 777, 'Existing Movie', 12000)"
            )

            StreamVaultDatabase.MIGRATION_12_13.migrate(db)

            db.execSQL(
                "INSERT INTO playback_progress (progressKey, playlistId, streamId, streamType, positionMs, durationMs, updatedAtMs) " +
                    "VALUES ('10:movie:777', 10, 777, 'movie', 95000, 7200000, 1764400000000)"
            )

            db.query("SELECT positionMs, durationMs FROM playback_progress WHERE progressKey = '10:movie:777'").use { cursor ->
                assertTrue("Expected playback_progress row after MIGRATION_12_13", cursor.moveToFirst())
                assertEquals(95_000L, cursor.getLong(0))
                assertEquals(7_200_000L, cursor.getLong(1))
            }

            // Confirm index exists
            var foundIndex = false
            db.query("PRAGMA index_list('playback_progress')").use { cursor ->
                while (cursor.moveToNext()) {
                    if (cursor.getString(1) == "index_playback_progress_playlistId_updatedAtMs") {
                        foundIndex = true
                    }
                }
            }
            assertTrue("Expected composite index index_playback_progress_playlistId_updatedAtMs", foundIndex)
        } finally {
            openHelper.close()
            app.deleteDatabase(dbName)
        }
    }

    @Test
    fun t023_playbackProgressUpsertAnd60DayPruningLeavesStreamsTableUntouched() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = StreamVaultDatabase.getInstance(app)
        val repository = IptvRepository.getInstance(app)

        val playlistId = db.playlistDao().insertPlaylist(
            PlaylistEntity(
                name = "T023 Progress Test Vault",
                serverUrl = "https://t023.setplay.test",
                username = "t023_user",
                password = "enc_password",
                isActive = true
            )
        )
        try {
            val initialStreamPos = 15_000L
            db.streamDao().insertStreamsBatch(
                listOf(
                    StreamEntity(
                        playlistId = playlistId,
                        streamId = 9001L,
                        categoryId = "movies_1",
                        name = "Inception 4K",
                        streamType = "movie",
                        lastPositionMs = initialStreamPos
                    )
                )
            )

            val nowMs = 1_800_000_000_000L
            val staleTimestampMs = nowMs - (65L * 24L * 60L * 60L * 1000L)
            val freshTimestampMs = nowMs - (2L * 24L * 60L * 60L * 1000L)

            // Save a fresh tick for stream 9001 and an expired tick for stream 9002
            repository.savePlaybackProgressTick(
                playlistId = playlistId,
                streamId = 9001L,
                streamType = "movie",
                positionMs = 420_000L,
                durationMs = 8_880_000L,
                nowMs = freshTimestampMs
            )
            repository.savePlaybackProgressTick(
                playlistId = playlistId,
                streamId = 9002L,
                streamType = "movie",
                positionMs = 310_000L,
                durationMs = 5_400_000L,
                nowMs = staleTimestampMs
            )

            // 1. Streams table row must remain completely untouched by periodic ticks
            val untouchedStream = db.streamDao().getStreamByProviderId(playlistId, 9001L)
            assertNotNull(untouchedStream)
            assertEquals(
                "Periodic savePlaybackProgressTick must NOT mutate streams.lastPositionMs",
                initialStreamPos,
                untouchedStream!!.lastPositionMs
            )

            // 2. Repository read prefers dedicated playback_progress table
            assertEquals(
                420_000L,
                repository.getSavedPlaybackProgressMs(playlistId, 9001L, "movie")
            )

            // 3. Housekeeping prunes >60 day rows while retaining recent rows
            repository.purgeExpiredHousekeepingData(nowEpochMs = nowMs)
            val retainedKey = repository.buildPlaybackProgressKey(playlistId, 9001L, "movie")
            val prunedKey = repository.buildPlaybackProgressKey(playlistId, 9002L, "movie")
            assertNotNull("Fresh playback progress entry must be retained", db.playbackProgressDao().getByKey(retainedKey))
            assertNull("Playback progress entry older than 60 days must be pruned", db.playbackProgressDao().getByKey(prunedKey))
        } finally {
            db.playbackProgressDao().deleteForPlaylist(playlistId)
            db.streamDao().clearStreamsForPlaylist(playlistId)
            db.playlistDao().deletePlaylist(playlistId)
        }
    }

    @Test
    fun t023_progressTickUpdatesPlaybackProgressFlowWithoutEmittingCoarseUiState() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val playerViewModel = PlayerViewModel(app)

        val coarseUiEmissions = AtomicInteger(0)
        val progressEmissions = AtomicInteger(0)

        val uiJob = launch(Dispatchers.Unconfined) {
            playerViewModel.uiState.collect {
                coarseUiEmissions.incrementAndGet()
            }
        }
        val progressJob = launch(Dispatchers.Unconfined) {
            playerViewModel.playbackProgress.collect {
                progressEmissions.incrementAndGet()
            }
        }

        try {
            // Initial StateFlow replay emits once for each collector
            assertEquals(1, coarseUiEmissions.get())
            assertEquals(1, progressEmissions.get())

            // Simulate 12 consecutive 250ms ticks (3 seconds of playback at 4 Hz)
            for (step in 1..12) {
                playerViewModel.applyPlaybackProgressTick(
                    positionMs = step * 250L,
                    durationMs = 5_400_000L,
                    bufferedPositionMs = step * 250L + 10_000L
                )
            }

            assertEquals(
                "250ms playback progress ticks must NEVER re-emit coarse PlayerUiState",
                1,
                coarseUiEmissions.get()
            )
            assertEquals(
                "Each distinct 250ms tick must update dedicated playbackProgress flow",
                13,
                progressEmissions.get()
            )
            assertEquals(3_000L, playerViewModel.playbackProgress.value.currentPositionMs)
            assertEquals(5_400_000L, playerViewModel.playbackProgress.value.durationMs)
            assertEquals(13_000L, playerViewModel.playbackProgress.value.bufferedPositionMs)
        } finally {
            uiJob.cancel()
            progressJob.cancel()
        }
    }
}
