package com.example

import com.example.data.model.PlaylistEntity
import com.example.ui.components.validateNewParentalPin
import com.example.ui.playlists.filterOtherSavedPlaylists
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PH-14 Phase 3 (T-055) Shared Form/Search Components, Xtream Accounts, Parental Controls & Live TV Search Tests:
 * (a) `validateNewParentalPin` rejects empty, <4 digits, non-digits, and mismatched confirmPin,
 *     and accepts matching 4-digit PINs,
 * (b) `filterOtherSavedPlaylists` excludes the active playlist ID and returns empty when only 1 active playlist exists,
 * (c) static checks confirming `"Balanced • Balanced"` is absent from `PlaylistsScreen.kt`,
 *     `SetPlayOutlinedTextField` is used in `PlaylistsScreen.kt`, and `SetPlaySearchBar` + `SetPlayPinInput`
 *     are used in `ParentalControlsScreen.kt`.
 */
class UtilityFormsAndParentalTest {

    private fun resolveMainFile(relPath: String): File {
        val candidates = listOf(
            File("app/src/main/java/com/example/$relPath"),
            File("src/main/java/com/example/$relPath"),
            File("../app/src/main/java/com/example/$relPath")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate main source file: $relPath")
    }

    @Test
    fun validateNewParentalPin_enforcesFourDigitsAndConfirmationMatch() {
        assertEquals("Enter a 4-digit PIN", validateNewParentalPin("", ""))
        assertEquals("Enter a 4-digit PIN", validateNewParentalPin("123", "123"))
        assertEquals("Enter a 4-digit PIN", validateNewParentalPin("12345", "12345"))
        assertEquals("Enter a 4-digit PIN", validateNewParentalPin("12a4", "12a4"))
        assertEquals("PINs do not match", validateNewParentalPin("1234", "4321"))
        assertEquals("PINs do not match", validateNewParentalPin("1234", ""))

        assertNull(validateNewParentalPin("0000", "0000"))
        assertNull(validateNewParentalPin("2580", "2580"))
    }

    @Test
    fun filterOtherSavedPlaylists_excludesActiveAccountAndPreventsDuplicateCard() {
        val p1 = PlaylistEntity(
            id = 10L,
            name = "Primary Server",
            serverUrl = "http://primary.example:8080",
            username = "u1",
            password = "p1",
            isActive = true
        )
        val p2 = PlaylistEntity(
            id = 20L,
            name = "Backup Server",
            serverUrl = "http://backup.example:8080",
            username = "u2",
            password = "p2",
            isActive = false
        )

        val singleAccountOthers = filterOtherSavedPlaylists(listOf(p1), activePlaylistId = 10L)
        assertTrue("Expected empty list when only the active playlist is saved", singleAccountOthers.isEmpty())

        val multiAccountOthers = filterOtherSavedPlaylists(listOf(p1, p2), activePlaylistId = 10L)
        assertEquals(listOf(20L), multiAccountOthers.map { it.id })
    }

    @Test
    fun staticSourceChecks_formComponentsAndCleanBufferLabelsWired() {
        val playlistsText = resolveMainFile("ui/playlists/PlaylistsScreen.kt").readText()
        val parentalText = resolveMainFile("ui/parental/ParentalControlsScreen.kt").readText()
        val liveTvText = resolveMainFile("ui/livetv/LiveTvScreen.kt").readText()

        assertFalse(
            "Expected duplicate 'Balanced • Balanced' text to be removed from PlaylistsScreen.kt",
            playlistsText.contains("Balanced • Balanced")
        )
        assertTrue(
            "Expected PlaylistsScreen.kt to use SetPlayOutlinedTextField",
            playlistsText.contains("SetPlayOutlinedTextField(")
        )
        assertTrue(
            "Expected ParentalControlsScreen.kt to use SetPlaySearchBar",
            parentalText.contains("SetPlaySearchBar(")
        )
        assertTrue(
            "Expected ParentalControlsScreen.kt to use SetPlayPinInput",
            parentalText.contains("SetPlayPinInput(")
        )
        assertTrue(
            "Expected LiveTvScreen.kt to use SetPlaySearchBar",
            liveTvText.contains("SetPlaySearchBar(")
        )
    }
}
