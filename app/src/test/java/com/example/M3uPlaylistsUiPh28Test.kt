package com.example

import com.example.data.model.PlaylistEntity
import com.example.data.source.IptvSourceType
import com.example.ui.playlists.formatPlaylistCapabilitySummary
import com.example.ui.playlists.formatSourceBadgeLabel
import com.example.ui.playlists.isValidM3uUrlInput
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uPlaylistsUiPh28Test {

    private fun readPlaylistsScreenSource(): String {
        val candidates = listOf(
            File("src/main/java/com/example/ui/playlists/PlaylistsScreen.kt"),
            File("app/src/main/java/com/example/ui/playlists/PlaylistsScreen.kt")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate PlaylistsScreen.kt from ${File(".").absolutePath}")
        return file.readText()
    }

    @Test
    fun formatSourceBadgeLabel_mapsAllSourceTypesAndFallsBackToXtream() {
        assertEquals("XTREAM", formatSourceBadgeLabel(IptvSourceType.XTREAM.wireValue))
        assertEquals("M3U URL", formatSourceBadgeLabel(IptvSourceType.M3U_URL.wireValue))
        assertEquals("LOCAL M3U", formatSourceBadgeLabel(IptvSourceType.M3U_LOCAL.wireValue))
        assertEquals("XTREAM", formatSourceBadgeLabel(""))
        assertEquals("XTREAM", formatSourceBadgeLabel("UNKNOWN_FORMAT"))
    }

    @Test
    fun formatPlaylistCapabilitySummary_reportsHonestCapabilitiesForEachFormat() {
        val xtream = PlaylistEntity(
            name = "Xtream",
            serverUrl = "https://xtream.example",
            username = "u",
            password = "p",
            sourceType = IptvSourceType.XTREAM.wireValue
        )
        assertEquals("Xtream Codes", formatPlaylistCapabilitySummary(xtream))

        val m3uUrlNoEpg = PlaylistEntity(
            name = "Remote M3U",
            serverUrl = "https://cdn.example/list.m3u8",
            username = "",
            password = "",
            sourceType = IptvSourceType.M3U_URL.wireValue,
            epgUrl = "",
            autoRefreshHours = 12
        )
        assertEquals("M3U Playlist • Auto-refresh 12h", formatPlaylistCapabilitySummary(m3uUrlNoEpg))

        val m3uUrlWithEpg = m3uUrlNoEpg.copy(epgUrl = "https://cdn.example/epg.xml.gz", autoRefreshHours = 24)
        assertEquals("M3U Playlist • Auto-refresh 24h • EPG", formatPlaylistCapabilitySummary(m3uUrlWithEpg))

        val m3uLocalNoEpg = PlaylistEntity(
            name = "Local M3U",
            serverUrl = "",
            username = "",
            password = "",
            sourceType = IptvSourceType.M3U_LOCAL.wireValue,
            localFilePath = "/data/user/0/app/files/m3u_imports/import.m3u"
        )
        assertEquals("Local M3U • Manual Refresh", formatPlaylistCapabilitySummary(m3uLocalNoEpg))

        val m3uLocalWithEpg = m3uLocalNoEpg.copy(epgUrl = "https://cdn.example/local_epg.xml")
        assertEquals("Local M3U • Manual Refresh • EPG", formatPlaylistCapabilitySummary(m3uLocalWithEpg))
    }

    @Test
    fun isValidM3uUrlInput_validatesHttpAndHttpsAndRejectsInvalidSchemes() {
        assertTrue(isValidM3uUrlInput("https://example.com/playlist.m3u8"))
        assertTrue(isValidM3uUrlInput("  HTTP://tv.example.org/channels.m3u  "))
        assertFalse(isValidM3uUrlInput(""))
        assertFalse(isValidM3uUrlInput("   "))
        assertFalse(isValidM3uUrlInput("ftp://example.com/playlist.m3u"))
        assertFalse(isValidM3uUrlInput("example.com/playlist.m3u"))
        assertFalse(isValidM3uUrlInput("http://a.b"))
    }

    @Test
    fun playlistsScreenSource_containsMultiFormatTagsAndPreservesXtreamTags() {
        val src = readPlaylistsScreenSource()
        val requiredTokens = listOf(
            "format_tab_xtream",
            "format_tab_m3u_url",
            "format_tab_m3u_local",
            "dialog_m3u_url_input",
            "dialog_m3u_epg_url_input",
            "dialog_m3u_user_agent_input",
            "dialog_pick_m3u_file_button",
            "playlist_source_badge_",
            "supportsAccountExpiryInfo",
            "dialog_account_name_input",
            "dialog_server_url_input",
            "dialog_username_input",
            "dialog_password_input",
            "tv_account_form_modal"
        )
        requiredTokens.forEach { token ->
            assertTrue("Expected PlaylistsScreen.kt to contain '$token'", src.contains(token))
        }
    }
}
