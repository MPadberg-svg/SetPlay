package com.example

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import com.example.data.model.PlaylistEntity
import com.example.data.source.CatchupUrlResolver
import com.example.data.source.IptvSourceType
import com.example.data.source.M3uContentClassifier
import com.example.data.source.M3uEntry
import com.example.data.source.M3uSourceAdapter
import com.example.data.source.M3uStreamingParser
import com.example.player.core.PlaybackEngine
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.Charset
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class M3uCompatAndPlaybackPh31Test {

    @Before fun setUp() = PlaybackEngine.clearStreamHeaders()
    @After fun tearDown() = PlaybackEngine.clearStreamHeaders()

    @Test
    fun m3uStreamingParser_decompressesGzipAndPreservesAllEpgUrls() {
        val rawM3u = """
            #EXTM3U x-tvg-url="https://epg1.example/a.xml, https://epg2.example/b.xml.gz , https://epg1.example/a.xml"
            #EXTINF:-1 tvg-id="ch1" group-title="Sports",Channel One HD
            https://cdn.example.invalid/live/ch1.m3u8
            #EXTINF:-1 tvg-id="ch2" group-title="News",Channel Two HD
            https://cdn.example.invalid/live/ch2.m3u8
        """.trimIndent()

        val gzBytes = ByteArrayOutputStream().use { baos ->
            GZIPOutputStream(baos).use { gzip -> gzip.write(rawM3u.toByteArray(Charsets.UTF_8)) }
            baos.toByteArray()
        }

        val entries = mutableListOf<M3uEntry>()
        val summary = M3uStreamingParser.parse(ByteArrayInputStream(gzBytes)) { entries.add(it) }

        assertTrue(summary.header.isValidM3u)
        assertEquals("https://epg1.example/a.xml", summary.header.epgUrl)
        assertEquals(
            listOf("https://epg1.example/a.xml", "https://epg2.example/b.xml.gz"),
            summary.header.epgUrls
        )
        assertEquals(2, entries.size)
        assertEquals("Channel One HD", entries[0].name)
        assertEquals("Channel Two HD", entries[1].name)
    }

    @Test
    fun m3uStreamingParser_autoDetectsWindows1256ArabicWithoutMojibake() {
        val arabicM3u = """
            #EXTM3U
            #EXTINF:-1 group-title="مسلسلات عربية",قناة الجزيرة الإخبارية
            https://cdn.example.invalid/live/aljazeera.m3u8
        """.trimIndent()
        val win1256Bytes = arabicM3u.toByteArray(Charset.forName("Windows-1256"))

        val entries = mutableListOf<M3uEntry>()
        val summary = M3uStreamingParser.parse(ByteArrayInputStream(win1256Bytes)) { entries.add(it) }

        assertTrue(summary.header.isValidM3u)
        assertEquals(1, entries.size)
        assertEquals("قناة الجزيرة الإخبارية", entries.first().name)
        assertEquals("مسلسلات عربية", entries.first().groupTitle)
    }

    @Test
    fun catchupUrlResolver_expandsAllPlaceholdersAndAppendAndFullModes() {
        val start = 1_700_000_000L
        val now = 1_700_003_600L

        val full = CatchupUrlResolver.resolve(
            baseUrl = "https://cdn.example/live/ch1.m3u8",
            catchupSourceTemplate = "https://cdn.example/archive/ch1.m3u8?start=\${start}&dur=\${duration}&end=\${end}&utc=\${utc}&lutc=\${lutc}&off=\${offset}&uend=\${utcend}",
            catchupStartEpoch = start,
            catchupDurationMin = 30,
            nowEpochSec = now
        )
        assertEquals(
            "https://cdn.example/archive/ch1.m3u8?start=1700000000&dur=1800&end=1700001800&utc=1700000000&lutc=1700003600&off=3600&uend=1700001800",
            full
        )

        val appendedFirst = CatchupUrlResolver.resolve(
            baseUrl = "https://cdn.example/live/ch1.m3u8",
            catchupSourceTemplate = "?utc=\${utc}&lutc=\${lutc}",
            catchupStartEpoch = start,
            catchupDurationMin = 15,
            nowEpochSec = now
        )
        assertEquals("https://cdn.example/live/ch1.m3u8?utc=1700000000&lutc=1700003600", appendedFirst)

        val appendedExistingQuery = CatchupUrlResolver.resolve(
            baseUrl = "https://cdn.example/live/ch1.m3u8?token=xyz",
            catchupSourceTemplate = "&utc=\${utc}&duration=\${duration}",
            catchupStartEpoch = start,
            catchupDurationMin = 20,
            nowEpochSec = now
        )
        assertEquals("https://cdn.example/live/ch1.m3u8?token=xyz&utc=1700000000&duration=1200", appendedExistingQuery)
    }

    @Test
    fun m3uContentClassifier_classifiesExplicitSeriesAndAnimeGroupsWithTvgId() {
        val series247 = M3uContentClassifier.classify(
            M3uEntry(
                name = "Friends Marathon",
                streamUrl = "https://cdn.example/stream/9001",
                tvgId = "friends.247",
                groupTitle = "24/7 Series"
            )
        )
        assertEquals("series", series247.streamType)

        val liveAnime = M3uContentClassifier.classify(
            M3uEntry(
                name = "One Piece Hub",
                streamUrl = "https://cdn.example/stream/9002",
                tvgId = "anime.onepiece",
                groupTitle = "Live Anime"
            )
        )
        assertEquals("series", liveAnime.streamType)

        val explicitTsLive = M3uContentClassifier.classify(
            M3uEntry(
                name = "Series Channel Live",
                streamUrl = "https://cdn.example/stream/9003.ts",
                tvgId = "series.ts",
                groupTitle = "24/7 Series"
            )
        )
        assertEquals("live", explicitTsLive.streamType)
    }

    @Test
    fun playbackEngine_lruOriginScopedRegistryPreservesBeyond16AndBlocksHeaderLeaks() {
        for (i in 1..20) {
            PlaybackEngine.registerStreamHeaders(
                "https://cdn$i.example/ch$i/master.m3u8",
                mapOf("User-Agent" to "Agent/$i", "Referer" to "https://ref$i.example/")
            )
        }

        // Stream 1 and its child .ts segment must NOT be evicted past 16 entries
        val firstManifest = PlaybackEngine.resolveDataSpec(DataSpec(Uri.parse("https://cdn1.example/ch1/master.m3u8")))
        assertEquals("Agent/1", firstManifest.httpRequestHeaders["User-Agent"])
        val firstSegment = PlaybackEngine.resolveDataSpec(DataSpec(Uri.parse("https://cdn1.example/ch1/seg_0001.ts")))
        assertEquals("Agent/1", firstSegment.httpRequestHeaders["User-Agent"])
        assertEquals("https://ref1.example/", firstSegment.httpRequestHeaders["Referer"])

        // Switching to a headerless stream on a different host must NOT leak prior headers
        PlaybackEngine.registerStreamHeaders("https://free.example/live/open.m3u8", emptyMap())
        val freeSpec = PlaybackEngine.resolveDataSpec(DataSpec(Uri.parse("https://free.example/live/seg_01.ts")))
        assertTrue(freeSpec.httpRequestHeaders.isEmpty())

        // Switching to a headerless stream on the same origin clears that origin's stale headers
        PlaybackEngine.registerStreamHeaders("https://cdn1.example/public/free.m3u8", emptyMap())
        val clearedOriginSeg = PlaybackEngine.resolveDataSpec(DataSpec(Uri.parse("https://cdn1.example/public/seg_01.ts")))
        assertTrue(clearedOriginSeg.httpRequestHeaders.isEmpty())
    }

    @Test
    fun m3uSourceAdapter_probeCountsExtInfAndIgnoresLeadingJunkLines() = runBlocking {
        val tempFile = File.createTempFile("setplay_ph31_probe_", ".m3u")
        try {
            val sb = StringBuilder("#EXTM3U\n")
            repeat(60) { sb.append("orphan-junk-line-$it\n\n") }
            for (i in 1..3) {
                sb.append("#EXTINF:-1 group-title=\"News\",Valid Channel $i\n")
                sb.append("https://cdn.example.invalid/live/ch$i.m3u8\n")
            }
            tempFile.writeText(sb.toString())

            val result = M3uSourceAdapter(OkHttpClient()).validateSource(
                PlaylistEntity(
                    name = "Probe Junk M3U",
                    serverUrl = "",
                    username = "",
                    password = "",
                    sourceType = IptvSourceType.M3U_LOCAL.wireValue,
                    localFilePath = tempFile.absolutePath
                )
            )
            assertTrue("Expected probe to succeed despite >50 leading junk lines", result.isValid)
            assertEquals(3, result.sampleEntryCount)
        } finally {
            runCatching { tempFile.delete() }
        }
    }
}
