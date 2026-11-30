package com.example

import android.app.Application
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.repository.IptvRepository
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
}
