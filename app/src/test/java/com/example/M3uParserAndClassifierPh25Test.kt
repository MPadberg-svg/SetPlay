package com.example

import com.example.data.source.M3uContentClassifier
import com.example.data.source.M3uEntry
import com.example.data.source.M3uStreamingParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit & streaming throughput verification for PH-25 (T-087):
 * M3uStreamingParser + M3uContentClassifier edge cases and 100,000-entry streaming benchmark.
 */
class M3uParserAndClassifierPh25Test {

    @Test
    fun parse_handlesBomCrlfAttributesCommasExtGrpAndArabicTitles() {
        val raw = "\uFEFF#EXTM3U x-tvg-url=\"https://epg.test/guide.xml,https://backup.test/epg.xml\" refresh=12 catchup-days=7\r\n" +
            "#EXTINF:-1 tvg-id=\"cnn.us\" tvg-name=\"CNN, US\" tvg-logo=https://cdn.test/cnn.png group-title=\"News, Live\" catchup=\"default\",CNN International, HD\r\n" +
            "https://live.test/cnn.m3u8\r\n" +
            "#EXTINF:-1 tvg-id=\"mbc1.ar\",قناة MBC 1 دراما\r\n" +
            "#EXTGRP:Arabic General\r\n" +
            "https://live.test/mbc1.ts\r\n"

        val entries = mutableListOf<M3uEntry>()
        val summary = M3uStreamingParser.parse(ByteArrayInputStream(raw.toByteArray(Charsets.UTF_8))) {
            entries.add(it)
        }

        assertTrue(summary.header.isValidM3u)
        assertEquals("https://epg.test/guide.xml", summary.header.epgUrl)
        assertEquals(12, summary.header.refreshHours)
        assertEquals(7, summary.header.catchupDays)
        assertEquals(2, summary.parsedCount)
        assertEquals(0, summary.malformedCount)

        assertEquals("CNN International, HD", entries[0].name)
        assertEquals("News, Live", entries[0].groupTitle)
        assertEquals("https://cdn.test/cnn.png", entries[0].tvgLogo)
        assertEquals(7, entries[0].catchupDays)

        assertEquals("قناة MBC 1 دراما", entries[1].name)
        assertEquals("Arabic General", entries[1].groupTitle)
    }

    @Test
    fun parse_extractsHttpHeadersFromVlcOptExtHttpAndKodiPipeSuffix() {
        val raw = """
            #EXTM3U
            #EXTINF:-1 group-title="Sports",beIN Sports 1
            #EXTVLCOPT:http-user-agent=VLC/3.0
            #EXTVLCOPT:http-referrer=https://vlc.ref/
            #EXTHTTP:{"origin":"https://origin.test"}
            https://cdn.test/bein1.m3u8|User-Agent=CustomPlayer%2F1.0&Referer=https%3A%2F%2Fsite.test%2F
        """.trimIndent()

        val entries = mutableListOf<M3uEntry>()
        val summary = M3uStreamingParser.parse(ByteArrayInputStream(raw.toByteArray())) { entries.add(it) }

        assertEquals(1, summary.parsedCount)
        val entry = entries.single()
        assertEquals("https://cdn.test/bein1.m3u8", entry.streamUrl)
        assertEquals("CustomPlayer/1.0", entry.httpHeaders["User-Agent"])
        assertEquals("https://site.test/", entry.httpHeaders["Referer"])
        assertEquals("https://origin.test", entry.httpHeaders["Origin"])
    }

    @Test
    fun parse_rejectsHtmlErrorPagesAndSurvivesOrphanMalformedEntries() {
        val html = "<!DOCTYPE html><html><body>502 Bad Gateway</body></html>"
        val htmlSummary = M3uStreamingParser.parse(ByteArrayInputStream(html.toByteArray())) {}
        assertFalse(htmlSummary.header.isValidM3u)
        assertEquals("HTML_OR_NON_M3U_PAYLOAD", htmlSummary.header.rejectionReason)

        val broken = """
            #EXTM3U
            #EXTINF:-1,Orphan Without Url
            #EXTINF:-1,Bad Protocol
            ftp://invalid.test/video.ts
            #EXTINF:-1,Good Channel
            https://valid.test/live.m3u8
        """.trimIndent()
        val entries = mutableListOf<M3uEntry>()
        val brokenSummary = M3uStreamingParser.parse(ByteArrayInputStream(broken.toByteArray())) { entries.add(it) }
        assertTrue(brokenSummary.header.isValidM3u)
        assertEquals(1, brokenSummary.parsedCount)
        assertEquals(2, brokenSummary.malformedCount)
        assertEquals("Good Channel", entries.single().name)
    }

    @Test
    fun stableStreamId_isInvariantWhenVolatileTokenParamsRotate() {
        val urlOnlyA = M3uEntry(
            name = "",
            streamUrl = "https://cdn.test/live/42.m3u8?token=aaa&expires=1700000&ch=42&sig=111"
        )
        val urlOnlyB = M3uEntry(
            name = "",
            streamUrl = "https://cdn.test/live/42.m3u8?ch=42&token=zzz&expires=1999999&sig=999"
        )
        val idA = M3uStreamingParser.stableStreamId(urlOnlyA)
        val idB = M3uStreamingParser.stableStreamId(urlOnlyB)
        assertTrue(idA > 0L)
        assertEquals(idA, idB)

        val namedA = M3uEntry(name = "BBC One", groupTitle = "UK", streamUrl = "https://a.test/1?token=1")
        val namedB = M3uEntry(name = "BBC One", groupTitle = "UK", streamUrl = "https://b.test/2?token=2")
        assertEquals(M3uStreamingParser.stableStreamId(namedA), M3uStreamingParser.stableStreamId(namedB))
    }

    @Test
    fun classifier_routesLiveMoviesAndSeriesWithSeasonEpisodeExtraction() {
        val live = M3uContentClassifier.classify(
            M3uEntry(name = "Sky Sports Main Event", streamUrl = "https://tv.test/live/101.m3u8", groupTitle = "UK Sports")
        )
        assertEquals("live", live.streamType)
        assertEquals("m3u8", live.containerExtension)

        val movieByExt = M3uContentClassifier.classify(
            M3uEntry(name = "Inception (2010)", streamUrl = "https://cdn.test/files/inception.mkv", groupTitle = "Sci-Fi")
        )
        assertEquals("movie", movieByExt.streamType)
        assertEquals("mkv", movieByExt.containerExtension)

        val movieByPath = M3uContentClassifier.classify(
            M3uEntry(name = "Dune", streamUrl = "https://cdn.test/movie/u/p/555", groupTitle = "General")
        )
        assertEquals("movie", movieByPath.streamType)

        val movieByGroup = M3uContentClassifier.classify(
            M3uEntry(name = "Interstellar", streamUrl = "https://cdn.test/play/777", groupTitle = "VOD | English")
        )
        assertEquals("movie", movieByGroup.streamType)

        val seriesSxxExx = M3uContentClassifier.classify(
            M3uEntry(name = "EN | Breaking Bad S02E07", streamUrl = "https://cdn.test/s/1.mp4", groupTitle = "Series")
        )
        assertEquals("series", seriesSxxExx.streamType)
        assertEquals(2, seriesSxxExx.seasonNumber)
        assertEquals(7, seriesSxxExx.episodeNumber)
        assertEquals("breaking_bad", seriesSxxExx.seriesParentKey)

        val seriesNxN = M3uContentClassifier.classify(
            M3uEntry(name = "The Wire 1x04", streamUrl = "https://cdn.test/s/2.mkv", groupTitle = "Drama")
        )
        assertEquals("series", seriesNxN.streamType)
        assertEquals(1, seriesNxN.seasonNumber)
        assertEquals(4, seriesNxN.episodeNumber)
        assertEquals("the_wire", seriesNxN.seriesParentKey)

        val seriesArabic = M3uContentClassifier.classify(
            M3uEntry(name = "الهيبة الحلقة 12", streamUrl = "https://cdn.test/s/3.mp4", groupTitle = "مسلسلات عربية")
        )
        assertEquals("series", seriesArabic.streamType)
        assertEquals(1, seriesArabic.seasonNumber)
        assertEquals(12, seriesArabic.episodeNumber)
        assertTrue(seriesArabic.seriesParentKey.isNotBlank())
    }

    @Test
    fun parse_streams100kEntriesUnder4SecondsWithoutFullPlaylistBuffering() {
        val totalEntries = 100_000
        val stream = object : InputStream() {
            private var emittedHeader = false
            private var index = 0
            private var chunk = ByteArray(0)
            private var pos = 0

            private fun refill(): Boolean {
                if (!emittedHeader) {
                    emittedHeader = true
                    chunk = "#EXTM3U x-tvg-url=\"https://epg.test/all.xml\"\n".toByteArray(Charsets.UTF_8)
                    pos = 0
                    return true
                }
                if (index >= totalEntries) return false
                val sb = StringBuilder(4096)
                val end = minOf(index + 64, totalEntries)
                while (index < end) {
                    sb.append("#EXTINF:-1 tvg-id=\"ch")
                        .append(index)
                        .append("\" group-title=\"Group ")
                        .append(index % 20)
                        .append("\",Channel ")
                        .append(index)
                        .append('\n')
                        .append("https://cdn.test/live/")
                        .append(index)
                        .append(".m3u8\n")
                    index++
                }
                chunk = sb.toString().toByteArray(Charsets.UTF_8)
                pos = 0
                return true
            }

            override fun read(): Int {
                if (pos >= chunk.size && !refill()) return -1
                return chunk[pos++].toInt() and 0xFF
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (pos >= chunk.size && !refill()) return -1
                val count = minOf(len, chunk.size - pos)
                System.arraycopy(chunk, pos, b, off, count)
                pos += count
                return count
            }
        }

        val startMs = System.currentTimeMillis()
        var callbackCount = 0
        val summary = M3uStreamingParser.parse(stream) { callbackCount++ }
        val elapsedMs = System.currentTimeMillis() - startMs

        assertTrue(summary.header.isValidM3u)
        assertEquals(totalEntries, summary.parsedCount)
        assertEquals(totalEntries, callbackCount)
        assertEquals(0, summary.malformedCount)
        assertTrue("Expected 100k streaming parse < 4000ms, took ${elapsedMs}ms", elapsedMs < 4_000L)
    }
}
