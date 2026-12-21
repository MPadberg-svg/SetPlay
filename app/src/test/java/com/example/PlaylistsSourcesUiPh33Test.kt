package com.example

import com.example.data.model.PlaylistEntity
import com.example.data.source.IptvSourceType
import com.example.ui.playlists.formatSavedSourceBadgeLabel
import com.example.ui.playlists.formatValidationActionLabel
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM verification suite for PH-33 (T-097) PlaylistsScreen UI & semantic fixes:
 * - Honest inactive saved source badges (`Saved` for M3U, `Ready` for active-status Xtream, preserves `Expired`).
 * - Context-aware validation CTA labels (`Validate File` for Local M3U vs `Test Connection` for remote sources).
 * - Static source checks confirming unified `IPTV Sources` / `Add Source` copy, non-wrapping action buttons,
 *   M3U URL example helper text, and preservation of all critical testTags.
 */
class PlaylistsSourcesUiPh33Test {

    private fun resolveProjectFile(relativeFromRoot: String): File {
        val fromRoot = File(relativeFromRoot)
        if (fromRoot.exists()) return fromRoot
        val fromApp = File("..", relativeFromRoot)
        if (fromApp.exists()) return fromApp
        error("Could not locate $relativeFromRoot from ${File(".").absolutePath}")
    }

    @Test
    fun formatSavedSourceBadgeLabel_returnsHonestNonActiveStatus() {
        val m3uUrl = PlaylistEntity(
            id = 1L,
            name = "Remote M3U",
            serverUrl = "https://example.com/list.m3u8",
            username = "",
            password = "",
            status = "Active",
            sourceType = IptvSourceType.M3U_URL.wireValue,
            isActive = false
        )
        val m3uLocal = PlaylistEntity(
            id = 2L,
            name = "Local M3U",
            serverUrl = "",
            username = "",
            password = "",
            status = "Active",
            sourceType = IptvSourceType.M3U_LOCAL.wireValue,
            localFilePath = "/data/user/0/app/files/m3u_imports/a.m3u",
            isActive = false
        )
        val xtreamReady = PlaylistEntity(
            id = 3L,
            name = "Backup Xtream",
            serverUrl = "http://xtream.example:8080",
            username = "u",
            password = "p",
            status = "Active",
            sourceType = IptvSourceType.XTREAM.wireValue,
            isActive = false
        )
        val xtreamExpired = xtreamReady.copy(id = 4L, status = "Expired")

        assertEquals("Saved", formatSavedSourceBadgeLabel(m3uUrl))
        assertEquals("Saved", formatSavedSourceBadgeLabel(m3uLocal))
        assertEquals("Ready", formatSavedSourceBadgeLabel(xtreamReady))
        assertEquals("Expired", formatSavedSourceBadgeLabel(xtreamExpired))
    }

    @Test
    fun formatValidationActionLabel_distinguishesLocalFileFromRemoteSources() {
        assertEquals("Validate File", formatValidationActionLabel(IptvSourceType.M3U_LOCAL))
        assertEquals("Test Connection", formatValidationActionLabel(IptvSourceType.XTREAM))
        assertEquals("Test Connection", formatValidationActionLabel(IptvSourceType.M3U_URL))
    }

    @Test
    fun playlistsScreen_containsPh33CopyFormattingAndPreservesAllTestTags() {
        val src = resolveProjectFile("app/src/main/java/com/example/ui/playlists/PlaylistsScreen.kt").readText()

        val requiredTokens = listOf(
            "IPTV Sources",
            "Add Source",
            "softWrap = false",
            "Example: https://example.com/playlist.m3u8",
            "Icons.Default.TaskAlt",
            "sync_active_account",
            "test_active_server_btn",
            "edit_active_account_btn",
            "format_tab_xtream",
            "format_tab_m3u_url",
            "format_tab_m3u_local",
            "dialog_pick_m3u_file_button"
        )
        requiredTokens.forEach { token ->
            assertTrue("Expected PlaylistsScreen.kt to contain '$token'", src.contains(token))
        }
    }
}
