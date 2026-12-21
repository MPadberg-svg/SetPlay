package com.example

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.source.IptvSourcePolicy
import com.example.data.source.IptvSourceType
import com.example.player.core.PlaybackEngine
import com.example.player.core.StreamUrlBuilder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class M3uPlaybackPh27Test {

    @Before fun setUp() = PlaybackEngine.clearStreamHeaders()
    @After fun tearDown() = PlaybackEngine.clearStreamHeaders()

    private fun m3uPlaylist(customUa: String = "") = PlaylistEntity(
        id = 10L, name = "Test M3U", serverUrl = "https://provider.example/list.m3u8",
        username = "", password = "", sourceType = IptvSourceType.M3U_URL.wireValue,
        customUserAgent = customUa
    )

    private fun xtreamPlaylist() = PlaylistEntity(
        id = 20L, name = "Test Xtream", serverUrl = "https://xtream.example:8080",
        username = "alice", password = "secret", sourceType = IptvSourceType.XTREAM.wireValue
    )

    @Test
    fun m3uLiveStream_buildsDirectUrlResolvesPerStreamHeadersAndRegistersInPlaybackEngine() {
        val headersJson = IptvSourcePolicy.encodeHttpHeadersJson(
            mapOf(
                "User-Agent" to "StreamCustomUA/2.0",
                "Referer" to "https://player.example/watch",
                "Origin" to "https://player.example"
            )
        )
        val playlist = m3uPlaylist(customUa = "PlaylistFallbackUA/1.0")
        val stream = StreamEntity(
            id = 1L, playlistId = playlist.id, streamId = 101L, categoryId = "cat_live",
            name = "Sports HD", streamType = "live",
            directStreamUrl = "https://cdn.example/live/sports/index.m3u8",
            httpHeadersJson = headersJson
        )

        val built = StreamUrlBuilder.buildMediaItem(stream, playlist)
        assertEquals("https://cdn.example/live/sports/index.m3u8", built.url)
        assertTrue(built.isLive)
        assertEquals("StreamCustomUA/2.0", built.httpHeaders["User-Agent"])
        assertEquals("https://player.example/watch", built.httpHeaders["Referer"])
        assertEquals("https://player.example", built.httpHeaders["Origin"])

        val resolvedManifest = PlaybackEngine.resolveDataSpec(DataSpec(Uri.parse(built.url)))
        assertEquals("StreamCustomUA/2.0", resolvedManifest.httpRequestHeaders["User-Agent"])
        assertEquals("https://player.example/watch", resolvedManifest.httpRequestHeaders["Referer"])
        assertEquals("https://player.example", resolvedManifest.httpRequestHeaders["Origin"])
    }

    @Test
    fun m3uMovieAndSeries_useDirectUrlNonLiveAndPlaylistUaFallbackOnlyWhenMissing() {
        val playlist = m3uPlaylist(customUa = "SetPlayCustomM3U/9.0")
        val movie = StreamEntity(
            id = 2L, playlistId = playlist.id, streamId = 202L, categoryId = "cat_movies",
            name = "Inception", streamType = "movie",
            directStreamUrl = "https://cdn.example/vod/inception.mp4",
            httpHeadersJson = IptvSourcePolicy.encodeHttpHeadersJson(mapOf("Referer" to "https://vod.example"))
        )
        val builtMovie = StreamUrlBuilder.buildMediaItem(movie, playlist)
        assertEquals("https://cdn.example/vod/inception.mp4", builtMovie.url)
        assertFalse(builtMovie.isLive)
        assertEquals("SetPlayCustomM3U/9.0", builtMovie.httpHeaders["User-Agent"])
        assertEquals("https://vod.example", builtMovie.httpHeaders["Referer"])

        val seriesEp = StreamEntity(
            id = 3L, playlistId = playlist.id, streamId = 303L, categoryId = "cat_series",
            name = "Dark S01E01", streamType = "series",
            directStreamUrl = "https://cdn.example/series/dark_s01e01.mkv",
            httpHeadersJson = IptvSourcePolicy.encodeHttpHeadersJson(mapOf("user-agent" to "EpisodeUA/1.0"))
        )
        val builtEp = StreamUrlBuilder.buildMediaItem(seriesEp, playlist)
        assertEquals("https://cdn.example/series/dark_s01e01.mkv", builtEp.url)
        assertFalse(builtEp.isLive)
        assertEquals("EpisodeUA/1.0", builtEp.httpHeaders["user-agent"])
        assertFalse(builtEp.httpHeaders.containsKey("User-Agent"))
    }

    @Test
    fun m3uCatchup_expandsStartDurationEndAndMarksNonLive() {
        val playlist = m3uPlaylist()
        val stream = StreamEntity(
            id = 4L, playlistId = playlist.id, streamId = 404L, categoryId = "cat_live",
            name = "News Archive", streamType = "live",
            directStreamUrl = "https://cdn.example/live/news.m3u8",
            catchupSourceTemplate = "https://cdn.example/archive/news.m3u8?start=\${start}&dur=\${duration}&end=\${end}"
        )

        val built = StreamUrlBuilder.buildMediaItem(
            stream = stream, playlist = playlist,
            catchupStartEpoch = 1_700_000_000L, catchupDurationMin = 30
        )
        assertEquals("https://cdn.example/archive/news.m3u8?start=1700000000&dur=1800&end=1700001800", built.url)
        assertFalse(built.isLive)
    }

    @Test
    fun resolveDataSpec_injectsHeadersOnPrimaryManifestAndChildHlsSegment() {
        val manifestUrl = "https://hls.example/ch1/master.m3u8"
        val segmentUrl = "https://hls.example/ch1/seg_00042.ts"
        PlaybackEngine.registerStreamHeaders(
            manifestUrl,
            mapOf("User-Agent" to "HlsAgent/3.1", "Referer" to "https://hls.example/embed")
        )

        val manifestSpec = PlaybackEngine.resolveDataSpec(DataSpec(Uri.parse(manifestUrl)))
        assertEquals("HlsAgent/3.1", manifestSpec.httpRequestHeaders["User-Agent"])
        assertEquals("https://hls.example/embed", manifestSpec.httpRequestHeaders["Referer"])

        val segmentSpec = PlaybackEngine.resolveDataSpec(DataSpec(Uri.parse(segmentUrl)))
        assertEquals("HlsAgent/3.1", segmentSpec.httpRequestHeaders["User-Agent"])
        assertEquals("https://hls.example/embed", segmentSpec.httpRequestHeaders["Referer"])
    }

    @Test
    fun switchingFromM3uToXtream_preservesXtreamUrlAndClearsStaleHeaders() {
        val m3uStream = StreamEntity(
            id = 5L, playlistId = 10L, streamId = 505L, categoryId = "cat_live",
            name = "M3U Channel", streamType = "live",
            directStreamUrl = "https://cdn.example/m3u/ch5.m3u8",
            httpHeadersJson = IptvSourcePolicy.encodeHttpHeadersJson(
                mapOf("User-Agent" to "LeakyUA", "Referer" to "https://leaky.example")
            )
        )
        StreamUrlBuilder.buildMediaItem(m3uStream, m3uPlaylist())

        val xtreamStream = StreamEntity(
            id = 6L, playlistId = 20L, streamId = 777L, categoryId = "cat_xtream",
            name = "Xtream Live", streamType = "live", containerExtension = "ts"
        )
        val builtXtream = StreamUrlBuilder.buildMediaItem(xtreamStream, xtreamPlaylist())
        assertEquals("https://xtream.example:8080/live/alice/secret/777.ts", builtXtream.url)
        assertTrue(builtXtream.isLive)
        assertTrue(builtXtream.httpHeaders.isEmpty())

        val xtreamSpec = PlaybackEngine.resolveDataSpec(DataSpec(Uri.parse(builtXtream.url)))
        assertTrue(xtreamSpec.httpRequestHeaders.isEmpty())

        val xtreamChildSpec = PlaybackEngine.resolveDataSpec(
            DataSpec(Uri.parse("https://xtream.example:8080/live/alice/secret/seg1.ts"))
        )
        assertTrue(xtreamChildSpec.httpRequestHeaders.isEmpty())
    }
}
