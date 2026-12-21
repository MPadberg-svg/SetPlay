package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.ParentalSettingsEntity
import com.example.data.model.PlaylistEntity
import com.example.data.model.VodCatalogGroupEntity
import com.example.data.repository.IptvRepository
import com.example.data.source.IptvSourceType
import com.example.data.source.M3uSourceAdapter
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class M3uIntegrityAndSafetyPh30Test {

    private lateinit var context: Context
    private lateinit var db: StreamVaultDatabase
    private lateinit var repository: IptvRepository
    private lateinit var adapter: M3uSourceAdapter
    private val tempFiles = mutableListOf<File>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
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
            appContext = context,
            database = db,
            syncSectionStateDao = db.syncSectionStateDao()
        )
        adapter = M3uSourceAdapter(OkHttpClient())
    }

    @After
    fun tearDown() {
        db.close()
        tempFiles.forEach { runCatching { it.delete() } }
        tempFiles.clear()
    }

    private fun utf8Stream(text: String) = ByteArrayInputStream(text.toByteArray(StandardCharsets.UTF_8))

    private suspend fun insertM3uPlaylist(
        name: String,
        sourceType: IptvSourceType = IptvSourceType.M3U_URL,
        serverUrl: String = "https://example.invalid/list.m3u",
        localFilePath: String = ""
    ): PlaylistEntity {
        val id = db.playlistDao().insertPlaylist(
            PlaylistEntity(
                name = name,
                serverUrl = serverUrl,
                username = "",
                password = "",
                sourceType = sourceType.wireValue,
                localFilePath = localFilePath,
                isActive = true
            )
        )
        return db.playlistDao().getPlaylistById(id)!!
    }

    @Test
    fun adultEntriesFilteredAndParentalCategoryLocksSurviveM3uResync() = runBlocking {
        val m3uFile = File.createTempFile("setplay_ph30_safety_", ".m3u").apply {
            writeText(
                """
                #EXTM3U
                #EXTINF:-1 tvg-id="bbc.one" group-title="Sports",BBC Sport HD
                https://cdn.example.invalid/live/bbc_sport.m3u8
                #EXTINF:-1 group-title="General",XXX Adult Channel
                https://cdn.example.invalid/live/adult_one.m3u8
                #EXTINF:-1 group-title="+18 Adult",Late Night Show
                https://cdn.example.invalid/live/adult_two.m3u8
                """.trimIndent()
            )
            tempFiles.add(this)
        }
        val playlist = insertM3uPlaylist("Safety M3U", IptvSourceType.M3U_LOCAL, "", m3uFile.absolutePath)

        assertTrue(repository.syncM3uPlaylist(playlist).isSuccess)
        val liveStreams = db.streamDao().getLiveStreamsOnce(playlist.id)
        assertEquals(1, liveStreams.size)
        assertEquals("BBC Sport HD", liveStreams.first().name)

        val sportsCatId = db.categoryDao().getCategoriesOnce(playlist.id, "LIVE").single().categoryId
        db.parentalSettingsDao().saveSettings(
            ParentalSettingsEntity(id = 1, pin = "1234", isEnabled = true, lockedCategoriesJson = "[\"$sportsCatId\"]")
        )

        assertTrue(repository.syncM3uPlaylist(playlist).isSuccess)
        assertTrue(db.categoryDao().getCategoriesOnce(playlist.id, "LIVE").first { it.categoryId == sportsCatId }.isLocked)
    }

    @Test
    fun staleVodCatalogGroupsClearedOnM3uSync() = runBlocking {
        val playlist = insertM3uPlaylist("Vod Cleanup M3U")
        db.vodGroupDao().insertGroupsBatch(
            listOf(
                VodCatalogGroupEntity(
                    playlistId = playlist.id,
                    streamType = "movie",
                    groupKey = "stale_movie_key",
                    representativeStreamDbId = 99L,
                    representativeStreamId = 99L,
                    cleanTitle = "Stale Movie"
                )
            )
        )
        assertEquals(1, db.vodGroupDao().countGroupsByType(playlist.id, "movie"))

        val m3u = "#EXTM3U\n#EXTINF:-1 group-title=\"News\",World News HD\nhttps://cdn.example.invalid/live/news.m3u8"
        assertTrue(adapter.syncM3uCatalog(playlist, db, { utf8Stream(m3u) }).success)
        assertEquals(0, db.vodGroupDao().countGroupsByType(playlist.id, "movie"))
    }

    @Test
    fun targetedSyncStatsUpdatePreservesConcurrentUserEdits() = runBlocking {
        val staleSnapshot = insertM3uPlaylist("Original Name")
        db.playlistDao().updatePlaylist(
            staleSnapshot.copy(name = "Renamed By User", customUserAgent = "SetPlay-Custom/2.19")
        )

        val m3u = "#EXTM3U url-tvg=\"https://epg.example.invalid/guide.xml\"\n" +
            "#EXTINF:-1 group-title=\"News\",Channel One\nhttps://cdn.example.invalid/live/ch1.m3u8"
        assertTrue(adapter.syncM3uCatalog(staleSnapshot, db, { utf8Stream(m3u) }).success)

        val updated = db.playlistDao().getPlaylistById(staleSnapshot.id)!!
        assertEquals("Renamed By User", updated.name)
        assertEquals("SetPlay-Custom/2.19", updated.customUserAgent)
        assertEquals(1, updated.channelCount)
        assertEquals("https://epg.example.invalid/guide.xml", updated.epgUrl)
    }

    @Test
    fun duplicateBackupFeedsDisambiguatedAndExactUrlsDeduplicated() = runBlocking {
        val playlist = insertM3uPlaylist("Backup Feeds M3U")
        val m3u = """
            #EXTM3U
            #EXTINF:-1 group-title="Sports",beIN Sports 1
            https://cdn1.example.invalid/live/bein1.m3u8
            #EXTINF:-1 group-title="Sports",beIN Sports 1
            https://cdn2.example.invalid/live/bein1.m3u8
            #EXTINF:-1 group-title="Sports",beIN Sports 1
            https://cdn1.example.invalid/live/bein1.m3u8
        """.trimIndent()

        val result = adapter.syncM3uCatalog(playlist, db, { utf8Stream(m3u) })
        assertTrue(result.success)
        assertEquals(2, result.channelCount)

        val liveStreams = db.streamDao().getLiveStreamsOnce(playlist.id)
        assertEquals(2, liveStreams.size)
        assertNotEquals(liveStreams[0].streamId, liveStreams[1].streamId)
        assertEquals(
            setOf("https://cdn1.example.invalid/live/bein1.m3u8", "https://cdn2.example.invalid/live/bein1.m3u8"),
            liveStreams.map { it.directStreamUrl }.toSet()
        )
    }

    @Test
    fun suspendXmltvSyncAndConfinedLocalM3uDeletionWorkSafely() = runBlocking {
        val importsDir = File(context.filesDir, "m3u_imports").apply { mkdirs() }
        val confinedFile = File(importsDir, "ph30_confined.m3u").apply {
            writeText("#EXTM3U\n#EXTINF:-1 tvg-id=\"bbc.one\",BBC One\nhttps://cdn.example.invalid/bbc.m3u8\n")
            tempFiles.add(this)
        }
        val outsideFile = File.createTempFile("ph30_outside_", ".m3u").apply {
            writeText("#EXTM3U\n")
            tempFiles.add(this)
        }

        val playlist = insertM3uPlaylist("Confined Local", IptvSourceType.M3U_LOCAL, "", confinedFile.absolutePath)
        assertTrue(repository.syncM3uPlaylist(playlist).isSuccess)
        val liveStreams = db.streamDao().getLiveStreamsOnce(playlist.id)

        val nowEpochSec = 1767268800L // 2026-01-01 12:00:00 UTC
        val xmltv = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tv>
              <programme start="20260101113000 +0000" stop="20260101123000 +0000" channel="bbc.one">
                <title>Midday News</title>
              </programme>
            </tv>
        """.trimIndent()
        val epgResult = adapter.syncXmltvEpg(playlist, db, liveStreams, { utf8Stream(xmltv) }, nowEpochSec)
        assertEquals(1, epgResult.programsMatched)
        assertEquals("Midday News", db.epgDao().getCurrentProgram(playlist.id, liveStreams.first().streamId, nowEpochSec)?.title)

        repository.deletePlaylist(playlist.id)
        assertFalse(confinedFile.exists())

        val outside = insertM3uPlaylist("Outside Local", IptvSourceType.M3U_LOCAL, "", outsideFile.absolutePath)
        repository.deletePlaylist(outside.id)
        assertTrue(outsideFile.exists())
    }
}
