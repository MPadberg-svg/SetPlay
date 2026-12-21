package com.example

import android.app.Application
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.source.IptvCapabilities
import com.example.data.source.IptvSourcePolicy
import com.example.data.source.IptvSourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * PH-25 (T-086) verification for Room v14 -> v15 additive schema, entity defaults,
 * and unified IptvSourceAdapter/IptvSourcePolicy contracts.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IptvSchemaAndAdapterPh25Test {

    @Test
    fun entityDefaults_preserveBackwardCompatibleXtreamContract() {
        val playlist = PlaylistEntity(
            name = "Primary Xtream",
            serverUrl = "https://xtream.example.test",
            username = "user",
            password = "secret"
        )
        assertEquals("XTREAM", playlist.sourceType)
        assertEquals("", playlist.epgUrl)
        assertEquals("", playlist.customUserAgent)
        assertEquals("", playlist.localFilePath)
        assertEquals(24, playlist.autoRefreshHours)

        val stream = StreamEntity(
            playlistId = 1L,
            streamId = 101L,
            categoryId = "cat_1",
            name = "BBC One HD",
            streamType = "live"
        )
        assertEquals("", stream.directStreamUrl)
        assertEquals("", stream.httpHeadersJson)
        assertEquals("", stream.seriesParentKey)
        assertEquals(0, stream.seasonNumber)
        assertEquals(0, stream.episodeNumber)
        assertEquals("", stream.catchupSourceTemplate)
    }

    @Test
    fun migration14To15_preservesExistingXtreamRowsAndCreatesSeriesParentIndex() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dbName = "ph25_migration_14_15_test.db"
        app.deleteDatabase(dbName)

        val config = SupportSQLiteOpenHelper.Configuration.builder(app)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(14) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE playlists (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "name TEXT NOT NULL, serverUrl TEXT NOT NULL, username TEXT NOT NULL, " +
                            "password TEXT NOT NULL, isActive INTEGER NOT NULL, status TEXT NOT NULL, " +
                            "expDate TEXT NOT NULL, maxConnections TEXT NOT NULL, lastSyncTimestamp INTEGER NOT NULL, " +
                            "channelCount INTEGER NOT NULL, vodCount INTEGER NOT NULL, seriesCount INTEGER NOT NULL)"
                    )
                    db.execSQL(
                        "CREATE TABLE streams (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "playlistId INTEGER NOT NULL, streamId INTEGER NOT NULL, categoryId TEXT NOT NULL, " +
                            "name TEXT NOT NULL, streamType TEXT NOT NULL, streamIcon TEXT NOT NULL, " +
                            "epgChannelId TEXT NOT NULL, rating TEXT NOT NULL, tvArchive INTEGER NOT NULL, " +
                            "tvArchiveDuration INTEGER NOT NULL, containerExtension TEXT NOT NULL, " +
                            "isFavorite INTEGER NOT NULL, isLocked INTEGER NOT NULL, watchHistoryTimestamp INTEGER NOT NULL, " +
                            "lastPositionMs INTEGER NOT NULL, tmdbId TEXT NOT NULL, canonicalGroupKey TEXT NOT NULL, " +
                            "versionTag TEXT NOT NULL, addedEpoch INTEGER NOT NULL, ratingNumeric REAL NOT NULL, " +
                            "releaseYear INTEGER NOT NULL, genres TEXT NOT NULL, metadataHash INTEGER NOT NULL)"
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        try {
            val db = helper.writableDatabase
            db.execSQL("INSERT INTO playlists VALUES (1, 'Legacy Xtream', 'https://tv.test', 'u', 'p', 1, 'Active', '', '1', 0, 10, 20, 5)")
            db.execSQL("INSERT INTO streams VALUES (7, 1, 500, 'c1', 'Sky Sports', 'live', '', '', '', 0, 0, 'ts', 1, 0, 0, 0, '', '', '', 0, 0.0, 0, '', 0)")

            StreamVaultDatabase.MIGRATION_14_15.migrate(db)

            db.query("SELECT sourceType, epgUrl, customUserAgent, localFilePath, autoRefreshHours FROM playlists WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("XTREAM", c.getString(0))
                assertEquals("", c.getString(1))
                assertEquals("", c.getString(2))
                assertEquals("", c.getString(3))
                assertEquals(24, c.getInt(4))
            }

            db.query("SELECT directStreamUrl, httpHeadersJson, seriesParentKey, seasonNumber, episodeNumber, catchupSourceTemplate FROM streams WHERE id = 7").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("", c.getString(0))
                assertEquals("", c.getString(1))
                assertEquals("", c.getString(2))
                assertEquals(0, c.getInt(3))
                assertEquals(0, c.getInt(4))
                assertEquals("", c.getString(5))
            }

            var hasSeriesParentIndex = false
            db.query("PRAGMA index_list('streams')").use { c ->
                while (c.moveToNext()) {
                    if (c.getString(1) == "index_streams_playlistId_seriesParentKey") hasSeriesParentIndex = true
                }
            }
            assertTrue("Expected index_streams_playlistId_seriesParentKey after MIGRATION_14_15", hasSeriesParentIndex)
        } finally {
            helper.close()
            app.deleteDatabase(dbName)
        }
    }

    @Test
    fun sourceTypeCapabilitiesAndHeaderCodec_handleAllFormatsSafely() {
        assertEquals(IptvSourceType.XTREAM, IptvSourceType.fromWireValue("XTREAM"))
        assertEquals(IptvSourceType.M3U_URL, IptvSourceType.fromWireValue("m3u_url"))
        assertEquals(IptvSourceType.M3U_LOCAL, IptvSourceType.fromWireValue(" M3U_LOCAL "))
        assertEquals(IptvSourceType.XTREAM, IptvSourceType.fromWireValue("UNKNOWN"))
        assertEquals(IptvSourceType.XTREAM, IptvSourceType.fromWireValue(null))
        assertFalse(IptvSourceType.XTREAM.isM3u)
        assertTrue(IptvSourceType.M3U_URL.isM3u && IptvSourceType.M3U_LOCAL.isM3u)

        val xtream = PlaylistEntity(name = "X", serverUrl = "https://x.test", username = "u", password = "p")
        val m3uNoEpg = xtream.copy(sourceType = "M3U_URL", epgUrl = "")
        val m3uWithEpg = xtream.copy(sourceType = "M3U_URL", epgUrl = "https://epg.test/guide.xml")
        val m3uLocal = xtream.copy(sourceType = "M3U_LOCAL", epgUrl = "")

        val xtreamCaps = IptvCapabilities.forPlaylist(xtream)
        assertTrue(xtreamCaps.supportsServerVodMetadata && xtreamCaps.supportsAccountExpiryInfo && xtreamCaps.supportsAutoRefresh)
        assertFalse(IptvSourcePolicy.isM3uPlaylist(xtream))

        val m3uNoEpgCaps = IptvCapabilities.forPlaylist(m3uNoEpg)
        assertFalse(m3uNoEpgCaps.supportsServerVodMetadata || m3uNoEpgCaps.supportsAccountExpiryInfo || m3uNoEpgCaps.supportsXmltvEpg)
        assertTrue(m3uNoEpgCaps.supportsAutoRefresh && IptvSourcePolicy.isM3uPlaylist(m3uNoEpg))
        assertTrue(IptvCapabilities.forPlaylist(m3uWithEpg).supportsXmltvEpg)
        assertFalse(IptvCapabilities.forPlaylist(m3uLocal).supportsAutoRefresh)

        val encoded = IptvSourcePolicy.encodeHttpHeadersJson(
            mapOf("User-Agent" to "SetPlay/2.19", "Referer" to "https://stream.test/")
        )
        assertEquals(
            mapOf("Referer" to "https://stream.test/", "User-Agent" to "SetPlay/2.19"),
            IptvSourcePolicy.parseHttpHeadersJson(encoded)
        )
        assertEquals("", IptvSourcePolicy.encodeHttpHeadersJson(emptyMap()))
        assertEquals(emptyMap<String, String>(), IptvSourcePolicy.parseHttpHeadersJson("{not-valid-json"))
        assertEquals(emptyMap<String, String>(), IptvSourcePolicy.parseHttpHeadersJson("   "))
    }
}
