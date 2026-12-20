package com.example

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pure JVM unit tests for PH-20 Phase 3 (T-073) Android TV KickOff simplification:
 * - Removes Match Center (`MatchCenterFullDialog`) and clipped 40% `TvLiveMatchStudioDock` on TV
 * - Adopts 7-day `TvSevenDayDateStrip` with per-day `computePerDayMatchStats`
 * - Wires direct 1-click OK regional broadcast playback & TV-native `"Press OK to Watch"` copy
 * - Preserves Mobile KickOff (`InstantSevenDayDateStrip` & Phone `MatchCenterFullDialog`) 100%
 */
class TvKickoffSimplifiedPh20Test {

    private fun readHomeScreen(): String {
        val candidates = listOf(
            File("src/main/java/com/example/ui/home/HomeScreen.kt"),
            File("app/src/main/java/com/example/ui/home/HomeScreen.kt")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Unable to locate HomeScreen.kt from ${File(".").absolutePath}")
        return file.readText()
    }

    @Test
    fun tvKickoffStadiumScreen_usesTvSevenDayDateStripRemovesStudioDockAndGuardsMatchCenter() {
        val homeSrc = readHomeScreen()

        // MatchCenterFullDialog must be guarded away from SetPlayEdition.TV
        val dossierGuardSlice = homeSrc
            .substringAfter("3. Full 5-Tab Match Center Dossier Modal")
            .substringBefore("4. Smart Live Hub Channel Lookup")
        assertTrue(
            "Expected activeEdition != SetPlayEdition.TV guard around MatchCenterFullDialog",
            dossierGuardSlice.contains("if (activeEdition != SetPlayEdition.TV)") &&
                dossierGuardSlice.contains("MatchCenterFullDialog(")
        )

        val tvScreenSlice = homeSrc
            .substringAfter("private fun TvKickoffStadiumScreen(")
            .substringBefore("internal fun TvWidescreenMatchGridCard(")

        assertTrue(
            "Expected TvKickoffStadiumScreen to use TvSevenDayDateStrip",
            tvScreenSlice.contains("TvSevenDayDateStrip(")
        )
        assertTrue(
            "Expected TvSevenDayDateStrip to use 7-day FORWARD_SEVEN_DAYS & computePerDayMatchStats",
            tvScreenSlice.contains("MatchDayTab.FORWARD_SEVEN_DAYS") &&
                tvScreenSlice.contains("computePerDayMatchStats(dayMatches)") &&
                tvScreenSlice.contains(".testTag(\"five_day_timeline_ribbon\")") &&
                tvScreenSlice.contains(".testTag(\"day_tab_\${day.name}\")")
        )
        assertFalse(
            "Expected ZERO TvLiveMatchStudioDock or MATCH STUDIO pane remaining in HomeScreen.kt",
            homeSrc.contains("TvLiveMatchStudioDock") || homeSrc.contains("MATCH STUDIO")
        )
        assertFalse(
            "Expected legacy TvEightDayDateRibbon to be replaced by TvSevenDayDateStrip",
            homeSrc.contains("TvEightDayDateRibbon")
        )
    }

    @Test
    fun tvMatchCardAndBroadcasterPicker_wireDirectOneClickWatchAndTvNativeCopy() {
        val homeSrc = readHomeScreen()

        val tvCardSlice = homeSrc
            .substringAfter("internal fun TvWidescreenMatchGridCard(")
            .substringBefore("private fun PulsingLiveDot(")

        assertTrue(
            "Expected direct 1-click OK Watch playback and Long-Press channel picker",
            tvCardSlice.contains("onClick = onWatchClick") &&
                tvCardSlice.contains("onLongPress = onOpenChannelPicker")
        )
        assertTrue(
            "Expected single-line team names (maxLines = 1) and OK: Watch focus hint",
            tvCardSlice.contains("maxLines = 1") &&
                tvCardSlice.contains("\"OK: Watch\"")
        )
        assertFalse(
            "Expected ZERO legacy 'Hold OK Watch' clutter inside TvWidescreenMatchGridCard",
            tvCardSlice.contains("Hold OK Watch")
        )

        val matcherSlice = homeSrc.substringAfter("val streamMetaLabel = remember(")
            .substringBefore("val rowShape = RoundedCornerShape")
        assertTrue(
            "Expected TV-native 'Press OK to Watch' copy when isTv while keeping Mobile copy intact",
            matcherSlice.contains("isTv -> \"Press OK to Watch\"") &&
                matcherSlice.contains("else -> \"1-Tap Watch & Pin\"")
        )
    }

    @Test
    fun mobileKickoffDateStripAndMatchCenterRemainIntact() {
        val homeSrc = readHomeScreen()

        assertTrue(
            "Expected Mobile InstantSevenDayDateStrip composable to remain intact",
            homeSrc.contains("internal fun InstantSevenDayDateStrip(") &&
                homeSrc.contains("InstantSevenDayDateStrip(")
        )
        assertTrue(
            "Expected Mobile MatchCenterFullDialog call to remain intact for Phone edition",
            homeSrc.contains("MatchCenterFullDialog(")
        )
    }
}
