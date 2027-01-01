package com.example

import com.example.ui.parental.applyTvPinKeyAction
import com.example.ui.tv.resolvePostRemovalFocusIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pure JVM unit tests for PH-20 Phase 5 (T-075):
 * Unified TV modal hosting, focus trapping/restoration, and remote ergonomics across
 * VOD Cinema, TV Favorites, Playlists, and Parental Controls.
 */
class TvSecondaryScreensFocusPh20Test {

    private fun readProjectFile(relativeFromApp: String, relativeFromRoot: String): String {
        val candidates = listOf(File(relativeFromApp), File(relativeFromRoot))
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Unable to locate $relativeFromRoot from ${File(".").absolutePath}")
        return file.readText()
    }

    @Test
    fun resolvePostRemovalFocusIndex_handlesEmptyMiddleLastAndNegativeCases() {
        assertEquals(-1, resolvePostRemovalFocusIndex(removedIndex = 0, newSize = 0))
        assertEquals(-1, resolvePostRemovalFocusIndex(removedIndex = 2, newSize = -3))
        assertEquals(2, resolvePostRemovalFocusIndex(removedIndex = 2, newSize = 5))
        assertEquals(3, resolvePostRemovalFocusIndex(removedIndex = 4, newSize = 4))
        assertEquals(0, resolvePostRemovalFocusIndex(removedIndex = -1, newSize = 3))
    }

    @Test
    fun applyTvPinKeyAction_handlesDigitsClampBackClearAndInvalidTokens() {
        var pin = ""
        pin = applyTvPinKeyAction(pin, "1")
        pin = applyTvPinKeyAction(pin, "2")
        pin = applyTvPinKeyAction(pin, "3")
        pin = applyTvPinKeyAction(pin, "4")
        assertEquals("1234", pin)

        // Clamps beyond maxLength
        assertEquals("1234", applyTvPinKeyAction(pin, "5", maxLength = 4))

        // BACK deletes last digit and is safe on empty string
        assertEquals("123", applyTvPinKeyAction("1234", "BACK"))
        assertEquals("", applyTvPinKeyAction("", "BACK"))

        // CLEAR resets to empty
        assertEquals("", applyTvPinKeyAction("1234", "CLEAR"))

        // Unrecognized tokens are ignored
        assertEquals("12", applyTvPinKeyAction("12", "ENTER"))
        assertEquals("12", applyTvPinKeyAction("12", "12"))
        assertEquals("12", applyTvPinKeyAction("12", "a"))
    }

    @Test
    fun vodAndFavoritesTvScreens_useUnifiedModalDrawerAndFocusRegionPrimitives() {
        val vodSrc = readProjectFile(
            "src/main/java/com/example/ui/vod/VodTvCinemaComponents.kt",
            "app/src/main/java/com/example/ui/vod/VodTvCinemaComponents.kt"
        )
        assertTrue(
            "Expected TvVodCategoryOverlayDialog to use TvModalHost with tv_vod_categories_dialog",
            vodSrc.contains("TvModalHost(") &&
                vodSrc.contains("modalTestTag = \"tv_vod_categories_dialog\"")
        )
        val versionDrawerSlice = vodSrc
            .substringAfter("internal fun TvVersionSelectorDrawer(")
            .substringBefore("internal fun TvCollectionsShelfRow(")
        assertTrue(
            "Expected TvVersionSelectorDrawer to use TvRightSideDrawer",
            versionDrawerSlice.contains("TvRightSideDrawer(")
        )
        assertTrue(
            "Expected tvFocusRegion on VOD TV shelves",
            vodSrc.contains(".tvFocusRegion(")
        )

        val favSrc = readProjectFile(
            "src/main/java/com/example/ui/tv/TvFavoritesGridScreen.kt",
            "app/src/main/java/com/example/ui/tv/TvFavoritesGridScreen.kt"
        )
        assertTrue(
            "Expected tvFocusRegion, focusRestorer(), and resolvePostRemovalFocusIndex in TvFavoritesGridScreen",
            favSrc.contains(".tvFocusRegion(") &&
                favSrc.contains("focusRestorer()") &&
                favSrc.contains("resolvePostRemovalFocusIndex(")
        )
    }

    @Test
    fun playlistsAndParentalScreens_useTvModalHostPreserveMobileAndVersionPin() {
        val playlistsSrc = readProjectFile(
            "src/main/java/com/example/ui/playlists/PlaylistsScreen.kt",
            "app/src/main/java/com/example/ui/playlists/PlaylistsScreen.kt"
        )
        assertTrue(
            "Expected PlaylistsScreen to host TV account & delete modals in TvModalHost",
            playlistsSrc.contains("modalTestTag = \"tv_account_form_modal\"") &&
                playlistsSrc.contains("modalTestTag = \"tv_delete_playlist_modal\"")
        )
        assertTrue(
            "Expected PlaylistsScreen TvRightSideDrawer instances to wire restoreFocusRequester",
            playlistsSrc.contains("TvRightSideDrawer(") &&
                playlistsSrc.contains("restoreFocusRequester = vodLanguageDrawerTriggerFocusRequester") &&
                playlistsSrc.contains("restoreFocusRequester = playbackBufferDrawerTriggerFocusRequester")
        )
        assertTrue(
            "Expected PlaylistsScreen to preserve Mobile AlertDialog and SetPlayOutlinedTextField",
            playlistsSrc.contains("AlertDialog(") &&
                playlistsSrc.contains("SetPlayOutlinedTextField(")
        )
        assertFalse(
            "Expected zero ModalBottomSheet usage in PlaylistsScreen",
            playlistsSrc.contains("ModalBottomSheet(")
        )

        val parentalSrc = readProjectFile(
            "src/main/java/com/example/ui/parental/ParentalControlsScreen.kt",
            "app/src/main/java/com/example/ui/parental/ParentalControlsScreen.kt"
        )
        assertTrue(
            "Expected ParentalControlsScreen to host TV Verify/Change PIN dialogs in TvModalHost",
            parentalSrc.contains("modalTestTag = \"tv_parental_verify_modal\"") &&
                parentalSrc.contains("modalTestTag = \"tv_parental_change_pin_modal\"")
        )
        val pinPadSlice = parentalSrc.substringAfter("fun TvNumericPinPad(")
        assertTrue(
            "Expected TvNumericPinPad to handle physical remote Key.Zero and Key.NumPad0",
            pinPadSlice.contains("Key.Zero") &&
                pinPadSlice.contains("Key.NumPad0") &&
                pinPadSlice.contains(".tvFocusRegion(")
        )
        assertTrue(
            "Expected ParentalControlsScreen to preserve Mobile AlertDialog and SetPlayPinInput",
            parentalSrc.contains("AlertDialog(") &&
                parentalSrc.contains("SetPlayPinInput(")
        )

        val gradleProps = readProjectFile("../gradle.properties", "gradle.properties")
        val versionCode = Regex("""SETPLAY_VERSION_CODE=(\d+)""").find(gradleProps)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("Expected SETPLAY_VERSION_CODE >= 49", versionCode >= 49)
        assertTrue("Expected semver SETPLAY_VERSION_NAME", Regex("""SETPLAY_VERSION_NAME=\d+\.\d+\.\d+""").containsMatchIn(gradleProps))
    }
}
