package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.PlaylistEntity
import com.example.data.source.IptvSourcePolicy
import com.example.data.source.M3uSourceAdapter
import com.example.data.source.XmltvStreamingParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * PH-26 (T-088) Robolectric + in-memory Room v15 verification for M3uSourceAdapter
 * and XmltvStreamingParser (plain XML + GZIP .xml.gz).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class M3uSyncAndXmltvPh26Test {

    private fun buildInMemoryDb(): StreamVaultDatabase {
        val app = ApplicationProvider.getApplicationContext<Application>()
        return Room.inMemoryDatabaseBuilder(app, StreamVaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    private fun gzipBytes(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(text.toByteArray(Charsets.UTF_8)) }
        return out.toByteArray()
    }

    @Test
    fun syncM3uCatalog_preservesFavoritesWatchHistoryAndEnforcesDeletionGuard() = runBlocking {
        val db = buildInMemoryDb()
        val adapter = M3uSourceAdapter(OkHttpClient())
        try {
            val playlistId = db.playlistDao().insertPlaylist(
                PlaylistEntity(
                    name = "Global M3U",
                    serverUrl = "https://provider.test/list.m3u",
                    username = "",
                    password = "",
                    sourceType = "M3U_URL",
                    customUserAgent = "SetPlayFallback/2.19"
                )
            )
            val playlist = db.playlistDao().getPlaylistById(playlistId)!!

            val initialM3u = """
                #EXTM3U x-tvg-url="https://epg.provider.test/guide.xml.gz"
                #EXTINF:-1 tvg-id="bbc1.uk" tvg-logo="https://img.test/bbc1.png" group-title="UK Live" catchup="default" catchup-days="3" catchup-source="https://catchup.test/bbc1?start=${'$'}{start}&duration=${'$'}{duration}",UK | BBC One HD
                #EXTVLCOPT:http-user-agent=VLC/3.0
                #EXTVLCOPT:http-referrer=https://ref.test/
                https://cdn.test/live/bbc1.m3u8?token=old_111&expires=1700000
                #EXTINF:-1 group-title="Movies",Inception (2010)
                https://cdn.test/movie/inception.mkv?token=old_222&expires=1700000
                #EXTINF:-1 group-title="Series",Breaking Bad S01E01
                https://cdn.test/series/bb_s01e01.mp4
                #EXTINF:-1 group-title="Series",Breaking Bad S01E02
                https://cdn.test/series/bb_s01e02.mp4
            """.trimIndent()

            val firstSync = adapter.syncM3uCatalog(playlist, db, { ByteArrayInputStream(initialM3u.toByteArray()) })
            assertTrue(firstSync.success)
            assertEquals(1, firstSync.channelCount)
            assertEquals(1, firstSync.vodCount)
            assertEquals(2, firstSync.seriesCount)
            assertEquals(3, firstSync.categoryCount)
            assertEquals("https://epg.provider.test/guide.xml.gz", firstSync.detectedEpgUrl)

            val updatedPlaylist = db.playlistDao().getPlaylistById(playlistId)!!
            assertEquals("https://epg.provider.test/guide.xml.gz", updatedPlaylist.epgUrl)
            assertEquals(1, updatedPlaylist.channelCount)
            assertEquals(1, updatedPlaylist.vodCount)
            assertEquals(2, updatedPlaylist.seriesCount)

            val live = db.streamDao().getStreamsChunkByType(playlistId, "live", 10, 0).single()
            val movie = db.streamDao().getStreamsChunkByType(playlistId, "movie", 10, 0).single()
            val series = db.streamDao().getStreamsChunkByType(playlistId, "series", 10, 0).sortedBy { it.episodeNumber }
            assertEquals("https://cdn.test/live/bbc1.m3u8?token=old_111&expires=1700000", live.directStreamUrl)
            assertEquals("VLC/3.0", IptvSourcePolicy.parseHttpHeadersJson(live.httpHeadersJson)["User-Agent"])
            assertEquals("breaking_bad", series[0].seriesParentKey)
            assertEquals(1, series[0].seasonNumber)
            assertEquals(1, series[0].episodeNumber)
            assertEquals(2, series[1].episodeNumber)

            // Mark live channel favorite + save movie playback progress
            db.streamDao().toggleFavorite(live.id, true)
            db.streamDao().updatePlaybackPosition(movie.id, 420_000L, 1_765_000_000_000L)

            // Re-sync with rotated token URLs
            val rotatedM3u = initialM3u
                .replace("token=old_111&expires=1700000", "token=rotated_999&expires=9999999")
                .replace("token=old_222&expires=1700000", "token=rotated_999&expires=9999999")
            val secondSync = adapter.syncM3uCatalog(updatedPlaylist, db, { ByteArrayInputStream(rotatedM3u.toByteArray()) })
            assertTrue(secondSync.success)

            val liveAfter = db.streamDao().getStreamsChunkByType(playlistId, "live", 10, 0).single()
            val movieAfter = db.streamDao().getStreamsChunkByType(playlistId, "movie", 10, 0).single()
            assertTrue("Favorite flag must survive token-rotated M3U re-sync", liveAfter.isFavorite)
            assertEquals("https://cdn.test/live/bbc1.m3u8?token=rotated_999&expires=9999999", liveAfter.directStreamUrl)
            assertEquals(420_000L, movieAfter.lastPositionMs)
            assertEquals("https://cdn.test/movie/inception.mkv?token=rotated_999&expires=9999999", movieAfter.directStreamUrl)

            // Deletion Guard: HTML 502 error must abort without deleting synced rows
            val htmlError = "<!DOCTYPE html><html><body>502 Bad Gateway</body></html>"
            val guarded = adapter.syncM3uCatalog(updatedPlaylist, db, { ByteArrayInputStream(htmlError.toByteArray()) })
            assertFalse(guarded.success)
            assertTrue(guarded.abortedByDeletionGuard)
            assertEquals(1, db.streamDao().getStreamsChunkByType(playlistId, "live", 10, 0).size)
            assertEquals(1, db.categoryDao().getCategoriesOnce(playlistId, "LIVE").size)

            // Playback Target Resolution: per-stream headers, playlist UA fallback, catchup expansion
            val liveTarget = adapter.resolvePlaybackTarget(liveAfter, updatedPlaylist)
            assertTrue(liveTarget.isLive)
            assertEquals("VLC/3.0", liveTarget.httpHeaders["User-Agent"])
            assertEquals("https://ref.test/", liveTarget.httpHeaders["Referer"])

            val catchupTarget = adapter.resolvePlaybackTarget(liveAfter, updatedPlaylist, catchupStartEpoch = 1766343600L, catchupDurationMin = 30)
            assertFalse(catchupTarget.isLive)
            assertEquals("https://catchup.test/bbc1?start=1766343600&duration=1800", catchupTarget.streamUrl)

            val movieTarget = adapter.resolvePlaybackTarget(movieAfter, updatedPlaylist)
            assertFalse(movieTarget.isLive)
            assertEquals("SetPlayFallback/2.19", movieTarget.httpHeaders["User-Agent"])
        } finally {
            db.close()
        }
    }

    @Test
    fun syncXmltvEpg_supportsPlainAndGzipFeedsWithTvgIdNameFallbackAndWindowFilter() = runBlocking {
        val db = buildInMemoryDb()
        val adapter = M3uSourceAdapter(OkHttpClient())
        try {
            val playlistId = db.playlistDao().insertPlaylist(
                PlaylistEntity(
                    name = "EPG M3U",
                    serverUrl = "https://provider.test/epg.m3u",
                    username = "",
                    password = "",
                    sourceType = "M3U_URL"
                )
            )
            val playlist = db.playlistDao().getPlaylistById(playlistId)!!
            val m3u = """
                #EXTM3U
                #EXTINF:-1 tvg-id="bbc1.uk" group-title="UK",BBC One HD
                https://cdn.test/live/bbc1.m3u8
                #EXTINF:-1 group-title="Sports",UK | Sky Sports News HD
                https://cdn.test/live/ssn.m3u8
            """.trimIndent()
            assertTrue(adapter.syncM3uCatalog(playlist, db, { ByteArrayInputStream(m3u.toByteArray()) }).success)
            val liveStreams = db.streamDao().getStreamsChunkByType(playlistId, "live", 10, 0)
            val bbcStream = liveStreams.first { it.epgChannelId == "bbc1.uk" }
            val skyStream = liveStreams.first { it.epgChannelId.isBlank() }

            val nowSec = XmltvStreamingParser.parseTimestampToEpochSeconds("20261221193000 +0000")!!
            assertEquals(nowSec, XmltvStreamingParser.parseTimestampToEpochSeconds("20261221203000 +0100"))
            assertEquals(nowSec, XmltvStreamingParser.parseTimestampToEpochSeconds("20261221143000 -0500"))

            val xmltv = """
                <?xml version="1.0" encoding="UTF-8"?>
                <tv>
                  <channel id="bbc1.uk"><display-name>BBC One</display-name></channel>
                  <channel id="sky.alias"><display-name>Sky Sports News</display-name></channel>
                  <programme start="20261215120000 +0000" stop="20261215130000 +0000" channel="bbc1.uk">
                    <title>Expired Old Show</title>
                  </programme>
                  <programme start="20261221190000 +0000" stop="20261221200000 +0000" channel="bbc1.uk">
                    <title>Evening News</title>
                    <desc>Live national headlines</desc>
                  </programme>
                  <programme start="20261221190000 +0000" stop="20261221203000 +0000" channel="sky.alias">
                    <title>Transfer Deadline Live</title>
                    <desc>Breaking sports updates</desc>
                  </programme>
                </tv>
            """.trimIndent()

            // 1. Plain XMLTV feed
            val plainResult = adapter.syncXmltvEpg(playlist, db, liveStreams, { ByteArrayInputStream(xmltv.toByteArray()) }, nowEpochSec = nowSec)
            assertEquals(2, plainResult.channelsSeen)
            assertEquals(2, plainResult.programsMatched)
            assertEquals(1, plainResult.programsSkippedOutOfWindow)

            val bbcNow = db.epgDao().getCurrentProgram(playlistId, bbcStream.streamId, nowSec)
            val skyNow = db.epgDao().getCurrentProgram(playlistId, skyStream.streamId, nowSec)
            assertNotNull(bbcNow)
            assertEquals("Evening News", bbcNow!!.title)
            assertNotNull(skyNow)
            assertEquals("Transfer Deadline Live", skyNow!!.title)

            // 2. GZIP-compressed .xml.gz XMLTV feed
            val gzipPayload = gzipBytes(xmltv.replace("Evening News", "Evening News GZIP"))
            val gzipResult = adapter.syncXmltvEpg(playlist, db, liveStreams, { ByteArrayInputStream(gzipPayload) }, nowEpochSec = nowSec)
            assertEquals(2, gzipResult.programsMatched)
            assertEquals(1, gzipResult.programsSkippedOutOfWindow)

            val bbcGzipNow = db.epgDao().getCurrentProgram(playlistId, bbcStream.streamId, nowSec)
            assertEquals("Evening News GZIP", bbcGzipNow!!.title)
        } finally {
            db.close()
        }
    }
}
