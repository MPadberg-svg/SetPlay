package com.example

import android.app.Application
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.SyncSectionStateEntity
import com.example.data.model.TitleUserStateEntity
import com.example.data.repository.IptvRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReferenceArray

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoomSchemaAndMigrationSafetyTest {

    private fun resetDatabaseAndRepositorySingletons() {
        val repoInstanceField = IptvRepository::class.java.getDeclaredField("INSTANCE")
        repoInstanceField.isAccessible = true
        repoInstanceField.set(null, null)

        val dbInstanceField = StreamVaultDatabase::class.java.getDeclaredField("INSTANCE")
        dbInstanceField.isAccessible = true
        (dbInstanceField.get(null) as? StreamVaultDatabase)?.close()
        dbInstanceField.set(null, null)
    }

    @Test
    fun t017_roomSchemaV12JsonExportedAndContainsAllCoreUserTables() {
        val relativeSchemaPath = "schemas/com.example.data.local.StreamVaultDatabase/13.json"
        val candidatePaths = listOf(
            File(relativeSchemaPath),
            File("app/$relativeSchemaPath")
        )
        val schemaFile = candidatePaths.firstOrNull { it.exists() && it.isFile }
        assertNotNull(
            "Expected KSP-exported Room v13 schema JSON at $relativeSchemaPath (checked: ${candidatePaths.map { it.absolutePath }})",
            schemaFile
        )
        val jsonText = schemaFile!!.readText(Charsets.UTF_8)
        assertTrue("Exported schema JSON must not be empty", jsonText.isNotBlank())

        val root = JSONObject(jsonText)
        assertTrue("Exported schema must specify positive formatVersion", root.getInt("formatVersion") >= 1)
        val databaseObj = root.getJSONObject("database")
        assertEquals(13, databaseObj.getInt("version"))

        val entitiesArray = databaseObj.getJSONArray("entities")
        val tableNames = mutableSetOf<String>()
        for (i in 0 until entitiesArray.length()) {
            tableNames.add(entitiesArray.getJSONObject(i).getString("tableName"))
        }

        val requiredCoreTables = listOf(
            "playlists",
            "streams",
            "parental_settings",
            "favorite_teams",
            "sync_delta_records",
            "kickoff_day_snapshots",
            "playback_progress"
        )
        for (tableName in requiredCoreTables) {
            assertTrue(
                "Expected table '$tableName' in exported Room v13 schema, found: $tableNames",
                tableName in tableNames
            )
        }
    }

    @Test
    fun t017_getInstanceConcurrentCallsReturnSingleDatabaseInstance() {
        val app = ApplicationProvider.getApplicationContext<Application>()

        // Clear both repository and database singleton references before racing 8 cold-start threads
        resetDatabaseAndRepositorySingletons()

        try {
            val threadCount = 8
            val readyLatch = CountDownLatch(threadCount)
            val startGate = CountDownLatch(1)
            val doneLatch = CountDownLatch(threadCount)
            val results = AtomicReferenceArray<StreamVaultDatabase>(threadCount)
            val errors = AtomicReferenceArray<Throwable>(threadCount)

            val threads = List(threadCount) { idx ->
                Thread {
                    try {
                        readyLatch.countDown()
                        startGate.await(5, TimeUnit.SECONDS)
                        results.set(idx, StreamVaultDatabase.getInstance(app))
                    } catch (t: Throwable) {
                        errors.set(idx, t)
                    } finally {
                        doneLatch.countDown()
                    }
                }
            }
            threads.forEach { it.start() }
            assertTrue("All worker threads should reach start barrier", readyLatch.await(5, TimeUnit.SECONDS))
            startGate.countDown()
            assertTrue("All worker threads should finish getInstance()", doneLatch.await(10, TimeUnit.SECONDS))

            for (i in 0 until threadCount) {
                val err = errors.get(i)
                assertTrue("Thread $i threw unexpected error: $err", err == null)
            }

            val firstInstance = results.get(0)
            assertNotNull("Expected non-null StreamVaultDatabase singleton", firstInstance)
            for (i in 1 until threadCount) {
                assertSame(
                    "Concurrent getInstance() call #$i returned a different database instance",
                    firstInstance,
                    results.get(i)
                )
            }
        } finally {
            // Reset both singletons so subsequent tests in the same Robolectric JVM open a fresh pair
            resetDatabaseAndRepositorySingletons()
        }
    }

    @Test
    fun t017_migrationChainV3ToV12IsUnbrokenAndMigrationsPreserveUserRows() {
        val migrations = listOf(
            StreamVaultDatabase.MIGRATION_3_4,
            StreamVaultDatabase.MIGRATION_4_5,
            StreamVaultDatabase.MIGRATION_5_6,
            StreamVaultDatabase.MIGRATION_6_7,
            StreamVaultDatabase.MIGRATION_7_8,
            StreamVaultDatabase.MIGRATION_8_9,
            StreamVaultDatabase.MIGRATION_9_10,
            StreamVaultDatabase.MIGRATION_10_11,
            StreamVaultDatabase.MIGRATION_11_12
        )

        assertEquals(9, migrations.size)
        assertEquals(3, migrations.first().startVersion)
        assertEquals(12, migrations.last().endVersion)
        for (i in migrations.indices) {
            val current = migrations[i]
            assertEquals(
                "Each migration step must increment version by 1",
                current.startVersion + 1,
                current.endVersion
            )
            if (i > 0) {
                assertEquals(
                    "Migration chain gap between ${migrations[i - 1].endVersion} and ${current.startVersion}",
                    migrations[i - 1].endVersion,
                    current.startVersion
                )
            }
        }

        val app = ApplicationProvider.getApplicationContext<Application>()
        val dbName = "t017_migration_safety_test.db"
        app.deleteDatabase(dbName)

        val helperConfig = SupportSQLiteOpenHelper.Configuration.builder(app)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(10) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `playlists` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `name` TEXT NOT NULL,
                            `serverUrl` TEXT NOT NULL,
                            `username` TEXT NOT NULL,
                            `password` TEXT NOT NULL,
                            `isActive` INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `streams` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `playlistId` INTEGER NOT NULL,
                            `streamId` INTEGER NOT NULL,
                            `categoryId` TEXT NOT NULL,
                            `name` TEXT NOT NULL,
                            `streamType` TEXT NOT NULL,
                            `isFavorite` INTEGER NOT NULL,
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
                "INSERT INTO playlists (id, name, serverUrl, username, password, isActive) " +
                    "VALUES (1, 'Living Room VIP', 'https://xtream.setplay.test', 'vip_user', 'enc_pass', 1)"
            )
            db.execSQL(
                "INSERT INTO streams (id, playlistId, streamId, categoryId, name, streamType, isFavorite, lastPositionMs) " +
                    "VALUES (10, 1, 5001, 'sports_1', 'beIN Sports 1 HD', 'live', 1, 145000)"
            )

            // Run MIGRATION_10_11 and MIGRATION_11_12 against real SupportSQLiteDatabase
            StreamVaultDatabase.MIGRATION_10_11.migrate(db)
            StreamVaultDatabase.MIGRATION_11_12.migrate(db)

            // Verify new v11 and v12 tables exist and accept writes
            db.execSQL(
                "INSERT INTO kickoff_day_snapshots (dateKey, payloadJson, sourceSummary, fetchedAtEpochMs, matchCount) " +
                    "VALUES ('2026-11-29', '[]', 'edge', 1764400000000, 0)"
            )
            db.execSQL(
                "INSERT INTO sync_delta_records (recordKey, domain, payloadJson, isDeleted, hlcTimestampMs, hlcCounter, originDeviceId, revision) " +
                    "VALUES ('fav:live:5001', 'FAVORITE', '{\"streamId\":5001}', 0, 1764400000001, 1, 'tv-1', 1)"
            )

            // Verify pre-existing playlist row survived intact
            db.query("SELECT id, name, serverUrl, username, isActive FROM playlists WHERE id = 1").use { cursor ->
                assertTrue("Expected playlist row to survive migrations 10->12", cursor.moveToFirst())
                assertEquals(1L, cursor.getLong(0))
                assertEquals("Living Room VIP", cursor.getString(1))
                assertEquals("https://xtream.setplay.test", cursor.getString(2))
                assertEquals("vip_user", cursor.getString(3))
                assertEquals(1, cursor.getInt(4))
            }

            // Verify pre-existing stream row survived intact
            db.query("SELECT streamId, name, isFavorite, lastPositionMs FROM streams WHERE id = 10").use { cursor ->
                assertTrue("Expected stream row to survive migrations 10->12", cursor.moveToFirst())
                assertEquals(5001L, cursor.getLong(0))
                assertEquals("beIN Sports 1 HD", cursor.getString(1))
                assertEquals(1, cursor.getInt(2))
                assertEquals(145_000L, cursor.getLong(3))
            }
        } finally {
            openHelper.close()
            app.deleteDatabase(dbName)
        }
    }

    private fun resolveSchemaFile(version: Int): File? {
        val relativeSchemaPath = "schemas/com.example.data.local.StreamVaultDatabase/$version.json"
        val candidatePaths = listOf(
            File(relativeSchemaPath),
            File("app/$relativeSchemaPath")
        )
        return candidatePaths.firstOrNull { it.exists() && it.isFile }
    }

    private fun createTablesFromExportedSchema(db: SupportSQLiteDatabase, schemaFile: File) {
        val root = JSONObject(schemaFile.readText(Charsets.UTF_8))
        val entities = root.getJSONObject("database").getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            val tableName = entity.getString("tableName")
            val createSql = entity.getString("createSql").replace("\${TABLE_NAME}", tableName)
            db.execSQL(createSql)
            if (entity.has("indices")) {
                val indices = entity.getJSONArray("indices")
                for (j in 0 until indices.length()) {
                    val idxSql = indices.getJSONObject(j)
                        .getString("createSql")
                        .replace("\${TABLE_NAME}", tableName)
                    db.execSQL(idxSql)
                }
            }
            if (entity.has("contentSyncTriggers")) {
                val triggers = entity.getJSONArray("contentSyncTriggers")
                for (j in 0 until triggers.length()) {
                    db.execSQL(triggers.getString(j))
                }
            }
        }
    }

    @Test
    fun t038_roomSchemaV14JsonExportedAndContainsAllAdditiveTablesColumnsAndIndexes() {
        val schemaFile = resolveSchemaFile(14)
        assertNotNull("Expected KSP-exported Room v14 schema JSON (14.json)", schemaFile)

        val root = JSONObject(schemaFile!!.readText(Charsets.UTF_8))
        val databaseObj = root.getJSONObject("database")
        assertEquals(14, databaseObj.getInt("version"))

        val entitiesArray = databaseObj.getJSONArray("entities")
        val entityByTable = HashMap<String, JSONObject>()
        for (i in 0 until entitiesArray.length()) {
            val obj = entitiesArray.getJSONObject(i)
            entityByTable[obj.getString("tableName")] = obj
        }

        // Verify all v13 tables remain intact plus new title_user_state
        val requiredTables = listOf(
            "playlists",
            "categories",
            "streams",
            "vod_catalog_groups",
            "vod_group_members",
            "sync_section_state",
            "playback_progress",
            "title_user_state"
        )
        for (table in requiredTables) {
            assertTrue("Missing expected table '$table' in 14.json", entityByTable.containsKey(table))
        }

        // Verify title_user_state columns, PK, and exact indexes
        val titleState = entityByTable["title_user_state"]!!
        val titleCols = (0 until titleState.getJSONArray("fields").length())
            .map { titleState.getJSONArray("fields").getJSONObject(it).getString("columnName") }
            .toSet()
        assertEquals(
            setOf(
                "playlistId", "streamType", "titleKey", "seasonNumber", "episodeNumber",
                "isFavorite", "lastPositionMs", "durationMs", "watchHistoryTimestamp",
                "lastPlayedStreamId", "updatedAtMs"
            ),
            titleCols
        )
        val titleIndexes = (0 until titleState.getJSONArray("indices").length())
            .map { titleState.getJSONArray("indices").getJSONObject(it).getString("name") }
            .toSet()
        assertTrue("index_title_user_state_playlistId_streamType_isFavorite" in titleIndexes)
        assertTrue("index_title_user_state_playlistId_streamType_watchHistoryTimestamp" in titleIndexes)

        // Verify additive columns & lane index on sync_section_state
        val syncState = entityByTable["sync_section_state"]!!
        val syncCols = (0 until syncState.getJSONArray("fields").length())
            .map { syncState.getJSONArray("fields").getJSONObject(it).getString("columnName") }
            .toSet()
        assertTrue(setOf("lane", "checkpointStage", "yieldRequested", "consecutiveDropRuns").all { it in syncCols })
        val syncIndexes = (0 until syncState.getJSONArray("indices").length())
            .map { syncState.getJSONArray("indices").getJSONObject(it).getString("name") }
            .toSet()
        assertTrue("index_sync_section_state_lane_status_queuePriority_queueSequence" in syncIndexes)

        // Verify additive columns on vod_group_members
        val members = entityByTable["vod_group_members"]!!
        val memberCols = (0 until members.getJSONArray("fields").length())
            .map { members.getJSONArray("fields").getJSONObject(it).getString("columnName") }
            .toSet()
        assertTrue("matchLevel" in memberCols)
        assertTrue("editionTag" in memberCols)

        // Verify StreamVaultDatabase opens cleanly at version 15
        val app = ApplicationProvider.getApplicationContext<Application>()
        resetDatabaseAndRepositorySingletons()
        try {
            val db = StreamVaultDatabase.getInstance(app)
            assertEquals(15, db.openHelper.readableDatabase.version)
        } finally {
            resetDatabaseAndRepositorySingletons()
        }
    }

    @Test
    fun t038_migration13To14PreservesAllExistingRowsBackfillsLiveLaneAndPassesRoomValidation() = runBlocking {
        // Verify full unbroken chain 3 -> 15
        val migrations = listOf(
            StreamVaultDatabase.MIGRATION_3_4,
            StreamVaultDatabase.MIGRATION_4_5,
            StreamVaultDatabase.MIGRATION_5_6,
            StreamVaultDatabase.MIGRATION_6_7,
            StreamVaultDatabase.MIGRATION_7_8,
            StreamVaultDatabase.MIGRATION_8_9,
            StreamVaultDatabase.MIGRATION_9_10,
            StreamVaultDatabase.MIGRATION_10_11,
            StreamVaultDatabase.MIGRATION_11_12,
            StreamVaultDatabase.MIGRATION_12_13,
            StreamVaultDatabase.MIGRATION_13_14,
            StreamVaultDatabase.MIGRATION_14_15
        )
        assertEquals(12, migrations.size)
        assertEquals(3, migrations.first().startVersion)
        assertEquals(15, migrations.last().endVersion)
        for (i in 1 until migrations.size) {
            assertEquals(migrations[i - 1].endVersion, migrations[i].startVersion)
        }

        val v13SchemaFile = resolveSchemaFile(13)
        assertNotNull("Expected Room v13 schema JSON (13.json) to build real v13 DB", v13SchemaFile)

        val app = ApplicationProvider.getApplicationContext<Application>()
        val dbName = "t038_real_v13_to_v14_migration.db"
        app.deleteDatabase(dbName)

        // 1. Create a real SQLite v13 database matching 13.json verbatim and seed user data
        val helperConfig = SupportSQLiteOpenHelper.Configuration.builder(app)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(13) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    createTablesFromExportedSchema(db, v13SchemaFile!!)
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val v13Helper = FrameworkSQLiteOpenHelperFactory().create(helperConfig)
        try {
            val rawDb = v13Helper.writableDatabase
            rawDb.execSQL(
                "INSERT INTO playlists (id, name, serverUrl, username, password, isActive, status, expDate, maxConnections, lastSyncTimestamp, channelCount, vodCount, seriesCount) " +
                    "VALUES (1, 'Primary Xtream', 'https://iptv.example.test', 'user1', 'pass1', 1, 'Active', '1893456000', '2', 1764000000000, 120, 500, 90)"
            )
            rawDb.execSQL(
                "INSERT INTO streams (id, playlistId, streamId, categoryId, name, streamType, streamIcon, epgChannelId, rating, tvArchive, tvArchiveDuration, containerExtension, isFavorite, isLocked, watchHistoryTimestamp, lastPositionMs, tmdbId, canonicalGroupKey, versionTag, addedEpoch, ratingNumeric, releaseYear, genres, metadataHash) " +
                    "VALUES (101, 1, 7001, 'cat_m', 'EN | Dune (2021) 4K', 'movie', 'https://image.tmdb.org/t/p/w500/dune.jpg', '', '8.1', 0, 0, 'mp4', 1, 0, 1764000100000, 240000, '438631', 'tmdb_movie_438631', 'English • 4K', 1760000000, 8.1, 2021, 'Sci-Fi', 42)"
            )
            rawDb.execSQL(
                "INSERT INTO vod_catalog_groups (id, playlistId, streamType, groupKey, representativeStreamDbId, representativeStreamId, cleanTitle, posterUrl, rating, ratingNumeric, releaseYear, addedEpoch, genres, primaryCategoryId, categoryIdsCsv, versionCount, defaultVersionTag, containerExtension, popularityScore, platformTags, collectionId, collectionName, collectionOrder) " +
                    "VALUES (10, 1, 'movie', 'tmdb_movie_438631', 101, 7001, 'Dune', 'https://image.tmdb.org/t/p/w500/dune.jpg', '8.1', 8.1, 2021, 1760000000, 'Sci-Fi', 'cat_m', ',cat_m,', 2, 'English • 4K', 'mp4', 95.5, ',HBO,', '', '', 0)"
            )
            rawDb.execSQL(
                "INSERT INTO vod_group_members (playlistId, streamType, groupKey, streamDbId) " +
                    "VALUES (1, 'movie', 'tmdb_movie_438631', 101)"
            )
            rawDb.execSQL(
                "INSERT INTO playback_progress (progressKey, playlistId, streamId, streamType, positionMs, durationMs, updatedAtMs) " +
                    "VALUES ('1:movie:7001', 1, 7001, 'movie', 240000, 9300000, 1764000100000)"
            )
            rawDb.execSQL(
                "INSERT INTO sync_section_state (playlistId, sectionType, status, stage, sessionId, isIndeterminate, progressPercent, totalDiscovered, itemsDownloaded, itemsProcessed, itemsUnchanged, itemsAdded, itemsUpdated, itemsRemoved, itemsSkipped, itemsGrouped, itemsPersisted, lastSuccessfulSyncMs, lastAttemptedSyncMs, pendingUpdateAvailable, pendingUpdateSummary, etag, lastModified, lastContentLength, errorMessage, queuePriority, queueSequence, requestedCategoryId, forceFullReconcile, ownerWorkerId, heartbeatMs) " +
                    "VALUES (1, 'LIVE', 'COMPLETED', 'COMPLETED', 's1', 0, 100, 120, 120, 120, 120, 0, 0, 0, 0, 0, 120, 1764000000000, 1764000000000, 0, '', '', '', -1, '', 1, 1, '', 0, '', 0)"
            )
            rawDb.execSQL(
                "INSERT INTO sync_section_state (playlistId, sectionType, status, stage, sessionId, isIndeterminate, progressPercent, totalDiscovered, itemsDownloaded, itemsProcessed, itemsUnchanged, itemsAdded, itemsUpdated, itemsRemoved, itemsSkipped, itemsGrouped, itemsPersisted, lastSuccessfulSyncMs, lastAttemptedSyncMs, pendingUpdateAvailable, pendingUpdateSummary, etag, lastModified, lastContentLength, errorMessage, queuePriority, queueSequence, requestedCategoryId, forceFullReconcile, ownerWorkerId, heartbeatMs) " +
                    "VALUES (1, 'MOVIE', 'COMPLETED', 'COMPLETED', 's2', 0, 100, 500, 500, 500, 500, 0, 0, 0, 0, 420, 500, 1764000000000, 1764000000000, 0, '', '', '', -1, '', 2, 2, '', 0, '', 0)"
            )
            rawDb.execSQL(
                "INSERT INTO sync_section_state (playlistId, sectionType, status, stage, sessionId, isIndeterminate, progressPercent, totalDiscovered, itemsDownloaded, itemsProcessed, itemsUnchanged, itemsAdded, itemsUpdated, itemsRemoved, itemsSkipped, itemsGrouped, itemsPersisted, lastSuccessfulSyncMs, lastAttemptedSyncMs, pendingUpdateAvailable, pendingUpdateSummary, etag, lastModified, lastContentLength, errorMessage, queuePriority, queueSequence, requestedCategoryId, forceFullReconcile, ownerWorkerId, heartbeatMs) " +
                    "VALUES (1, 'SERIES', 'PENDING', 'IDLE', 's3', 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, '', '', '', -1, '', 3, 3, '', 0, '', 0)"
            )
        } finally {
            v13Helper.close()
        }

        // 2. Open with Room at v15 using MIGRATION_13_14 + MIGRATION_14_15 (triggers full Room schema verification)
        val migratedDb = Room.databaseBuilder(app, StreamVaultDatabase::class.java, dbName)
            .addMigrations(
                StreamVaultDatabase.MIGRATION_13_14,
                StreamVaultDatabase.MIGRATION_14_15
            )
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(15, migratedDb.openHelper.writableDatabase.version)

            // Playlists survived with XTREAM default sourceType
            val playlist = migratedDb.playlistDao().getPlaylistById(1L)
            assertNotNull(playlist)
            assertEquals("Primary Xtream", playlist!!.name)
            assertEquals("XTREAM", playlist.sourceType)

            // Streams survived with isFavorite & lastPositionMs intact
            val stream = migratedDb.streamDao().getStreamByDbId(101L)
            assertNotNull(stream)
            assertTrue(stream!!.isFavorite)
            assertEquals(240_000L, stream.lastPositionMs)

            // vod_catalog_groups survived
            val group = migratedDb.vodGroupDao().getGroupByKey(1L, "movie", "tmdb_movie_438631")
            assertNotNull(group)
            assertEquals("Dune", group!!.cleanTitle)

            // vod_group_members survived with additive defaults matchLevel='LEGACY', editionTag=''
            migratedDb.openHelper.readableDatabase.query(
                "SELECT matchLevel, editionTag FROM vod_group_members WHERE playlistId = 1 AND streamDbId = 101"
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("LEGACY", cursor.getString(0))
                assertEquals("", cursor.getString(1))
            }

            // playback_progress survived
            val progress = migratedDb.playbackProgressDao().getByKey("1:movie:7001")
            assertNotNull(progress)
            assertEquals(240_000L, progress!!.positionMs)

            // sync_section_state survived with LIVE -> lane='LIVE', MOVIE/SERIES -> lane='CATALOG'
            val liveSync = migratedDb.syncSectionStateDao().getSectionOnce(1L, "LIVE")!!
            val movieSync = migratedDb.syncSectionStateDao().getSectionOnce(1L, "MOVIE")!!
            val seriesSync = migratedDb.syncSectionStateDao().getSectionOnce(1L, "SERIES")!!
            assertEquals("LIVE", liveSync.lane)
            assertEquals("CATALOG", movieSync.lane)
            assertEquals("CATALOG", seriesSync.lane)
            assertEquals("NONE", liveSync.checkpointStage)
            assertFalse(movieSync.yieldRequested)
            assertEquals(0, seriesSync.consecutiveDropRuns)
        } finally {
            migratedDb.close()
            app.deleteDatabase(dbName)
            resetDatabaseAndRepositorySingletons()
        }
    }

    @Test
    fun t038_titleUserStateDaoAndLaneSyncHelpersSupportMoviesShowsAndEpisodes() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, StreamVaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val titleDao = db.titleUserStateDao()

            // Movie-level (S=0, E=0) favorite + watch progress
            val duneMovie = TitleUserStateEntity(
                playlistId = 1L,
                streamType = "movie",
                titleKey = "tmdb:movie:438631",
                seasonNumber = 0,
                episodeNumber = 0,
                isFavorite = true,
                lastPositionMs = 1_200_000L,
                durationMs = 9_300_000L,
                watchHistoryTimestamp = 1_764_000_200_000L,
                lastPlayedStreamId = 7001L,
                updatedAtMs = 1_764_000_200_000L
            )
            titleDao.upsert(duneMovie)

            val fetchedMovie = titleDao.getState(1L, "movie", "tmdb:movie:438631")
            assertNotNull(fetchedMovie)
            assertTrue(fetchedMovie!!.isFavorite)
            assertEquals(1_200_000L, fetchedMovie.lastPositionMs)
            assertEquals(listOf("tmdb:movie:438631"), titleDao.getFavoriteTitleKeys(1L, "movie"))
            assertEquals(listOf("tmdb:movie:438631"), titleDao.observeFavoriteTitleKeys(1L, "movie").first())

            // Series show-level favorite (S=0, E=0) + episode-level progress (S>0, E>0)
            val showFav = TitleUserStateEntity(
                playlistId = 1L,
                streamType = "series",
                titleKey = "tmdb:tv:1399",
                seasonNumber = 0,
                episodeNumber = 0,
                isFavorite = true,
                updatedAtMs = 1_764_000_100_000L
            )
            val ep1 = TitleUserStateEntity(
                playlistId = 1L,
                streamType = "series",
                titleKey = "tmdb:tv:1399",
                seasonNumber = 1,
                episodeNumber = 1,
                lastPositionMs = 1_800_000L,
                durationMs = 3_600_000L,
                watchHistoryTimestamp = 1_764_000_300_000L,
                lastPlayedStreamId = 9001L,
                updatedAtMs = 1_764_000_300_000L
            )
            val ep2 = TitleUserStateEntity(
                playlistId = 1L,
                streamType = "series",
                titleKey = "tmdb:tv:1399",
                seasonNumber = 1,
                episodeNumber = 2,
                lastPositionMs = 450_000L,
                durationMs = 3_500_000L,
                watchHistoryTimestamp = 1_764_000_400_000L,
                lastPlayedStreamId = 9002L,
                updatedAtMs = 1_764_000_400_000L
            )
            titleDao.upsertAll(listOf(showFav, ep2, ep1))

            assertEquals(listOf("tmdb:tv:1399"), titleDao.getFavoriteTitleKeys(1L, "series"))
            val episodes = titleDao.getEpisodeStatesForShow(1L, "tmdb:tv:1399")
            assertEquals(2, episodes.size)
            assertEquals(1, episodes[0].episodeNumber)
            assertEquals(2, episodes[1].episodeNumber)

            val recentSeries = titleDao.getRecentWatchStates(1L, "series", limit = 10)
            assertEquals(2, recentSeries.size)
            assertEquals(2, recentSeries[0].episodeNumber) // newest watchHistoryTimestamp first

            titleDao.deleteByPlaylist(1L)
            assertNull(titleDao.getState(1L, "movie", "tmdb:movie:438631"))
            assertTrue(titleDao.getEpisodeStatesForShow(1L, "tmdb:tv:1399").isEmpty())

            // Lane-aware SyncSectionStateDao helper verification
            val syncDao = db.syncSectionStateDao()
            syncDao.upsert(
                SyncSectionStateEntity(
                    playlistId = 1L,
                    sectionType = "LIVE",
                    status = "PENDING",
                    queuePriority = 1,
                    queueSequence = 1L,
                    lane = "LIVE"
                )
            )
            syncDao.upsert(
                SyncSectionStateEntity(
                    playlistId = 1L,
                    sectionType = "MOVIE",
                    status = "RUNNING",
                    queuePriority = 2,
                    queueSequence = 2L,
                    lane = "CATALOG",
                    checkpointStage = "DOWNLOADED"
                )
            )
            assertEquals("LIVE", syncDao.getNextPendingByLane("LIVE")?.sectionType)
            assertNull(syncDao.getNextPendingByLane("CATALOG"))
            assertEquals(1, syncDao.getRunningByLane("CATALOG").size)

            syncDao.setYieldRequested(1L, "MOVIE", true)
            syncDao.updateCheckpointStage(1L, "MOVIE", "GROUPED")
            syncDao.updateConsecutiveDropRuns(1L, "MOVIE", 1)
            val updatedMovieSync = syncDao.getSectionOnce(1L, "MOVIE")!!
            assertTrue(updatedMovieSync.yieldRequested)
            assertEquals("GROUPED", updatedMovieSync.checkpointStage)
            assertEquals(1, updatedMovieSync.consecutiveDropRuns)
        } finally {
            db.close()
        }
    }
}

