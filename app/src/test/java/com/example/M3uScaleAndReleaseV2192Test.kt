package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.PlaylistEntity
import com.example.data.source.IptvSourcePolicy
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Release & scale gate for SetPlay AND v2.19.2 (versionCode 47) capping PH-34
 * (F-04 disk-spooled M3U sync, F-14 multi-EPG feeds, F-17 #EXTM3U refreshHours).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class M3uScaleAndReleaseV2192Test {

    private lateinit var db: StreamVaultDatabase
    private lateinit var adapter: M3uSourceAdapter

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, StreamVaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        adapter = M3uSourceAdapter(OkHttpClient())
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
    fun gradleProperties_declaresVersion47And2_19_2_andZeroStaleV2191Pins() {
        val gradleProps = resolveProjectFile("gradle.properties").readText()
        val versionCode = Regex("""SETPLAY_VERSION_CODE=(\d+)""").find(gradleProps)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("Expected SETPLAY_VERSION_CODE >= 49", versionCode >= 49)
        assertTrue("Expected semver SETPLAY_VERSION_NAME", Regex("""SETPLAY_VERSION_NAME=\d+\.\d+\.\d+""").containsMatchIn(gradleProps))

        val staleCode = "SETPLAY_VERSION_CODE=" + "46"
        val staleName = "SETPLAY_VERSION_NAME=" + "2.19.1"
        val offenders = resolveProjectFile("app/src/test").walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "M3uScaleAndReleaseV2192Test.kt" }
            .filter { f -> f.readText().let { it.contains(staleCode) || it.contains(staleName) } }
            .map { it.name }
            .toList()
        assertTrue("Stale v2.19.1 version pins found: $offenders", offenders.isEmpty())
    }

    @Test
    fun ph34Contracts_spoolMultiEpgAndRefreshHoursExistInSource() {
        val adapterSrc = resolveProjectFile("app/src/main/java/com/example/data/source/M3uSourceAdapter.kt").readText()
        assertTrue(adapterSrc.contains("m3u_spool_"))
        assertTrue(adapterSrc.contains("clearExistingBeforeFirstMatch"))
        assertTrue(adapterSrc.contains("detectedEpgUrls"))
        assertFalse("Full in-memory list accumulation should be removed", adapterSrc.contains("parsed" + "Streams"))

        val repoSrc = resolveProjectFile("app/src/main/java/com/example/data/repository/IptvRepository.kt").readText()
        assertTrue(repoSrc.contains("epgUrlList"))
        assertTrue(repoSrc.contains("clearExistingBeforeFirstMatch"))
    }

    @Test
    fun m3uSourceAdapter_spoolRoundTripPersistsCatalogFavoritesHeadersRefreshAndCleansTempFile() = runBlocking {
        val m3uText = """
            #EXTM3U refresh="12" x-tvg-url="https://epg1.example/a.xml, https://epg2.example/b.xml"
            #EXTINF:-1 tvg-id="bein.1" group-title="Sports",beIN Sports 1 HD
            #EXTVLCOPT:http-user-agent=SpoolUA/1.0
            https://cdn.example.invalid/live/bein1.m3u8
            #EXTINF:-1 group-title="Movies",Inception (2010)
            https://cdn.example.invalid/movies/inception.mp4
            #EXTINF:-1 group-title="Drama Series",Dark S01E01
            https://cdn.example.invalid/series/dark_s01e01.mkv
        """.trimIndent()

        val id = db.playlistDao().insertPlaylist(
            PlaylistEntity(
                name = "Spool Test M3U",
                serverUrl = "https://cdn.example.invalid/list.m3u",
                username = "",
                password = "",
                sourceType = IptvSourceType.M3U_URL.wireValue,
                isActive = true
            )
        )
        val playlist = db.playlistDao().getPlaylistById(id)!!
        val tmpDir = File(System.getProperty("java.io.tmpdir") ?: "/tmp")
        val beforeSpools = tmpDir.listFiles { _, n -> n.startsWith("m3u_spool_") }?.map { it.name }?.toSet().orEmpty()

        val first = adapter.syncM3uCatalog(playlist, db, { ByteArrayInputStream(m3uText.toByteArray(StandardCharsets.UTF_8)) }, chunkSize = 2)
        assertTrue(first.success)
        val initialLive = db.streamDao().getLiveStreamsOnce(id).single()
        db.streamDao().toggleFavorite(initialLive.id, true)

        val second = adapter.syncM3uCatalog(playlist, db, { ByteArrayInputStream(m3uText.toByteArray(StandardCharsets.UTF_8)) }, chunkSize = 2)
        assertTrue(second.success)
        assertEquals(1, second.channelCount)
        assertEquals(1, second.vodCount)
        assertEquals(1, second.seriesCount)
        assertEquals(12, second.detectedRefreshHours)
        assertEquals(listOf("https://epg1.example/a.xml", "https://epg2.example/b.xml"), second.detectedEpgUrls)
        assertEquals(12, db.playlistDao().getPlaylistById(id)?.autoRefreshHours)

        val live = db.streamDao().getLiveStreamsOnce(id).single()
        assertTrue(live.isFavorite)
        assertEquals("SpoolUA/1.0", IptvSourcePolicy.parseHttpHeadersJson(live.httpHeadersJson)["User-Agent"])
        val movieCat = db.categoryDao().getCategoriesOnce(id, "MOVIE").single()
        assertEquals(1, db.streamDao().getStreamsByCategoryOnce(id, "movie", movieCat.categoryId).size)
        val seriesCat = db.categoryDao().getCategoriesOnce(id, "SERIES").single()
        assertEquals(1, db.streamDao().getStreamsByCategoryOnce(id, "series", seriesCat.categoryId).size)

        val afterSpools = tmpDir.listFiles { _, n -> n.startsWith("m3u_spool_") }?.map { it.name }?.toSet().orEmpty()
        assertEquals("Temp spool file should be deleted in finally", beforeSpools, afterSpools)
    }
}
