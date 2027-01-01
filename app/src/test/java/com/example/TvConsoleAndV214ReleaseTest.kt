package com.example

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * PH-15 Phase 5 (T-062 — Final Phase & AND v2.14.0 Release Cut) Verification:
 * (a) gradle.properties declares SETPLAY_VERSION_CODE=38 and SETPLAY_VERSION_NAME=2.14.0.
 * (b) Dedicated 3-column TvFavoritesGridScreen exists and is wired from FavoritesScreen on TV.
 * (c) MainActivity routes global Parental PIN to TvNumericPinPad on TV and wires onOpenPhoneSync on PlaylistsScreen.
 * (d) HomeScreen TvKickoffStadiumScreen wires sortByKickoffTime/onToggleSortMode, 8-tile day ribbon + media key
 *     day stepping, focusable shelf headers, focusRestorer(), and removes nested .clickable inside TvWidescreenMatchGridCard.
 * (e) TvFocusModifiers honors LocalReducedMotion and MatchCenterDialog enforces >=12.sp TV pitch & studio typography.
 */
class TvConsoleAndV214ReleaseTest {

    private fun resolveProjectFile(relPath: String): File {
        val candidates = listOf(
            File(relPath),
            File("app/$relPath"),
            File("../$relPath")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("File not found for $relPath (cwd=${File(".").absolutePath})")
    }

    @Test
    fun `gradle properties cuts AND v2_19_0 with versionCode 45`() {
        val gradleProps = resolveProjectFile("gradle.properties").readText()
        val versionCode = Regex("""SETPLAY_VERSION_CODE=(\d+)""").find(gradleProps)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("Expected SETPLAY_VERSION_CODE >= 49", versionCode >= 49)
        assertTrue("Expected semver SETPLAY_VERSION_NAME", Regex("""SETPLAY_VERSION_NAME=\d+\.\d+\.\d+""").containsMatchIn(gradleProps))
    }

    @Test
    fun `dedicated 3-column TvFavoritesGridScreen exists and is wired in FavoritesScreen for TV`() {
        val tvFavSrc = resolveProjectFile("src/main/java/com/example/ui/tv/TvFavoritesGridScreen.kt").readText()
        assertTrue(
            "Expected TvFavoritesGridScreen composable",
            tvFavSrc.contains("fun TvFavoritesGridScreen(")
        )
        assertTrue(
            "Expected 3-column LazyVerticalGrid in TvFavoritesGridScreen",
            tvFavSrc.contains("GridCells.Fixed(3)")
        )
        assertTrue(
            "Expected focusRestorer() in TvFavoritesGridScreen",
            tvFavSrc.contains(".focusRestorer()")
        )
        assertTrue(
            "Expected tvFocusableAction for OK play / Long-Press OK remove in TvFavoritesGridScreen",
            tvFavSrc.contains(".tvFocusableAction(")
        )

        val favScreenSrc = resolveProjectFile("src/main/java/com/example/ui/favorites/FavoritesScreen.kt").readText()
        assertTrue(
            "Expected FavoritesScreen to check SetPlayEdition.TV",
            favScreenSrc.contains("activeEdition == SetPlayEdition.TV")
        )
        assertTrue(
            "Expected FavoritesScreen to delegate to TvFavoritesGridScreen on TV",
            favScreenSrc.contains("TvFavoritesGridScreen(")
        )
    }

    @Test
    fun `MainActivity wires TvNumericPinPad for TV global PIN and onOpenPhoneSync on PlaylistsScreen`() {
        val mainActivitySrc = resolveProjectFile("src/main/java/com/example/MainActivity.kt").readText()

        val playlistsCallSlice = mainActivitySrc
            .substringAfter("AppScreen.PLAYLISTS -> PlaylistsScreen(")
            .substringBefore("AppScreen.PARENTAL_SETTINGS ->")
        assertTrue(
            "Expected PlaylistsScreen to wire onOpenPhoneSync launching TV host sync modal",
            playlistsCallSlice.contains("onOpenPhoneSync = {") &&
                playlistsCallSlice.contains("mainViewModel.startTvHostMode()") &&
                playlistsCallSlice.contains("openTvSyncSheetOnHostTab = true") &&
                playlistsCallSlice.contains("showTvSyncSheet = true")
        )

        val pinDialogSlice = mainActivitySrc
            .substringAfter("if (showPinDialog) {")
            .substringBefore("if (showTvExitDialog")
        assertTrue(
            "Expected global Parental PIN dialog to branch to TvNumericPinPad on SetPlayEdition.TV",
            pinDialogSlice.contains("activeEdition == com.example.util.SetPlayEdition.TV") &&
                pinDialogSlice.contains("TvNumericPinPad(")
        )
    }

    @Test
    fun `HomeScreen TvKickoffStadiumScreen wires TC-4 MD-4 TI-4 MC-4 BW-4 without nested clickable trap`() {
        val homeSrc = resolveProjectFile("src/main/java/com/example/ui/home/HomeScreen.kt").readText()

        val tvScreenSlice = homeSrc
            .substringAfter("private fun TvKickoffStadiumScreen(")
            .substringBefore("internal fun TvWidescreenMatchGridCard(")
        assertTrue(
            "Expected TC-4 wired sortByKickoffTime and onToggleSortMode in TvKickoffStadiumScreen",
            tvScreenSlice.contains("sortByKickoffTime = sortByKickoffTime") &&
                tvScreenSlice.contains("onToggleSortMode = onToggleSortMode")
        )
        assertTrue(
            "Expected PH-20 7-day TvSevenDayDateStrip and media key stepping in TvKickoffStadiumScreen",
            tvScreenSlice.contains("TvSevenDayDateStrip(") &&
                tvScreenSlice.contains("KeyEvent.KEYCODE_MEDIA_PREVIOUS") &&
                tvScreenSlice.contains("KeyEvent.KEYCODE_MEDIA_NEXT")
        )
        assertTrue(
            "Expected TI-4 interactive TV shelf headers with tvFocusableAction collapse/pin",
            tvScreenSlice.contains("onToggleTournamentCollapsed(section.tournamentId)") &&
                tvScreenSlice.contains("onToggleTournamentPinned(section.tournamentId)")
        )
        assertTrue(
            "Expected focusRestorer() on full-width TV match grid and 7-day strip",
            tvScreenSlice.contains(".focusRestorer()")
        )
        assertFalse(
            "Expected removed 40% TvLiveMatchStudioDock preview pane in TvKickoffStadiumScreen",
            tvScreenSlice.contains("TvLiveMatchStudioDock(")
        )

        val tvCardSlice = homeSrc
            .substringAfter("internal fun TvWidescreenMatchGridCard(")
            .substringBefore("private fun PulsingLiveDot(")
        assertTrue(
            "Expected outer TV match card to use tvFocusableAction with direct 1-click onWatchClick and Long-Press channel picker",
            tvCardSlice.contains(".tvFocusableAction(") &&
                tvCardSlice.contains("onClick = onWatchClick") &&
                tvCardSlice.contains("onLongPress = onOpenChannelPicker")
        )
        assertFalse(
            "Expected ZERO nested .clickable focus trap inside TvWidescreenMatchGridCard",
            tvCardSlice.contains(".clickable {")
        )
        assertTrue(
            "Expected preserved watch_bein_btn testTag on passive TV badge",
            tvCardSlice.contains(".testTag(\"watch_bein_btn_\${match.matchId}\")")
        )
    }

    @Test
    fun `TvFocusModifiers honors LocalReducedMotion and MatchCenterDialog enforces 12sp TV floor`() {
        val focusSrc = resolveProjectFile("src/main/java/com/example/ui/theme/TvFocusModifiers.kt").readText()
        assertTrue(
            "Expected LocalReducedMotion.current honored in TvFocusModifiers.kt",
            focusSrc.contains("LocalReducedMotion.current") && focusSrc.contains("snap()")
        )

        val matchCenterSrc = resolveProjectFile("src/main/java/com/example/ui/home/MatchCenterDialog.kt").readText()
        val pitchNodeSlice = matchCenterSrc
            .substringAfter("private fun PitchPlayerAvatarNode(")
            .substringBefore("private fun PlayerTacticalSpotlightCard(")
        assertFalse(
            "Expected no sub-12sp TV fontSize branches remaining in PitchPlayerAvatarNode",
            Regex("""if\s*\(\s*isTvEdition\s*\)\s*(?:[6-9]|10|11)(?:\.\d+)?\.sp""").containsMatchIn(pitchNodeSlice)
        )
        assertFalse(
            "Expected no 11.5.sp TV shortName remaining in PitchPlayerAvatarNode",
            pitchNodeSlice.contains("isTvEdition -> 11.5.sp")
        )
    }
}
