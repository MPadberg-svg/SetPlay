package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.repository.FootballMatch
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchStatus
import com.example.data.repository.SeasonTimeMode
import com.example.data.repository.UserZoneRegistry
import com.example.ui.home.FlashscoreMatchCard
import com.example.ui.home.FlashscoreTournamentHeader
import com.example.ui.home.InstantSevenDayDateStrip
import com.example.ui.home.KickoffUiPreferences
import com.example.ui.home.TvWidescreenMatchGridCard
import com.example.ui.home.computeDistinctAdditionalBroadcasterCount
import com.example.ui.home.formatCleanBroadcastChannelSuffix
import com.example.ui.home.formatPhoneBroadcastChannelSuffix
import com.example.ui.home.resolveBroadcasterVisualIdentity
import com.example.util.SetPlayEdition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class KickoffDashboardPh51Test {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun fixture(
        id: String = "ph51_m1",
        tournamentId: String = "premier_league",
        tournamentName: String = "Premier League",
        region: String = "England",
        status: MatchStatus = MatchStatus.UPCOMING,
        kickoff: String = "20:00",
        minute: String = "20:00",
        home: String = "Arsenal",
        away: String = "Chelsea",
        homeScore: Int? = null,
        awayScore: Int? = null,
        broadcaster: String = "beIN Sports 1 HD",
        fallbacks: List<String> = emptyList(),
        homeRedCards: Int = 0,
        awayRedCards: Int = 0
    ): FootballMatch = FootballMatch(
        matchId = id, tournamentId = tournamentId, tournamentName = tournamentName,
        tournamentRegion = region, dayTab = MatchDayTab.TODAY, kickoffTimeFormatted = kickoff,
        kickoffDateFormatted = "Today", status = status, liveMinuteOrBadge = minute,
        homeTeamId = "h_$id", homeTeamName = home, homeTeamBadge = "", homeScore = homeScore,
        awayTeamId = "a_$id", awayTeamName = away, awayTeamBadge = "", awayScore = awayScore,
        stadiumName = "Emirates Stadium", cityName = "London", beinChannel = broadcaster,
        beinChannelNumberHint = "1", fallbackMenaChannels = fallbacks,
        homeRedCards = homeRedCards, awayRedCards = awayRedCards, kickoffEpochMs = 0L
    )

    private fun collectAllSemanticsText(nodeInteraction: SemanticsNodeInteraction): String {
        val sb = StringBuilder()
        fun walk(node: SemanticsNode) {
            node.config.getOrElseNullable(SemanticsProperties.Text) { null }?.forEach { sb.append(it.text).append('\n') }
            node.config.getOrElseNullable(SemanticsProperties.ContentDescription) { null }?.forEach { sb.append(it).append('\n') }
            node.children.forEach { walk(it) }
        }
        walk(nodeInteraction.fetchSemanticsNode())
        return sb.toString()
    }

    @Test
    fun broadcastSuffixDeduplicationAndAdditionalSourceCountAreAccurateAcrossProviders() {
        // Shared TV helper preserved verbatim
        assertEquals("Sports 1 HD", formatCleanBroadcastChannelSuffix("beIN Sports 1 HD", "beIN"))

        // Phone helper deduplicates leading provider tokens across all supported networks
        assertEquals("Sports 1 HD", formatPhoneBroadcastChannelSuffix("beIN Sports 1 HD", "beIN"))
        assertEquals("", formatPhoneBroadcastChannelSuffix("beIN", "beIN"))
        assertEquals("1 HD", formatPhoneBroadcastChannelSuffix("DAZN 1 HD", "DAZN"))
        assertEquals("", formatPhoneBroadcastChannelSuffix("DAZN", "DAZN"))
        assertEquals("Sports Main Event", formatPhoneBroadcastChannelSuffix("Sky Sports Main Event", "SKY"))
        assertEquals("Sports 1", formatPhoneBroadcastChannelSuffix("TNT Sports 1", "TNT"))
        assertEquals("1 HD", formatPhoneBroadcastChannelSuffix("SSC 1 HD", "SSC"))
        assertEquals("Foot", formatPhoneBroadcastChannelSuffix("Canal+ Foot", "CANAL+"))
        assertEquals("Golazo", formatPhoneBroadcastChannelSuffix("Paramount+ Golazo", "PARA+"))
        assertEquals("Deportes", formatPhoneBroadcastChannelSuffix("ESPN Deportes", "ESPN"))
        assertEquals("1", formatPhoneBroadcastChannelSuffix("Prime Video 1", "PRIME"))
        assertEquals("Sports 1", formatPhoneBroadcastChannelSuffix("Abu Dhabi Sports 1", "AD"))
        // Safe token boundary: preserves legitimate channel names
        assertEquals("Arryadia HD", formatPhoneBroadcastChannelSuffix("Arryadia HD", "SNRT"))
        assertEquals("Skyline Sports", formatPhoneBroadcastChannelSuffix("Skyline Sports", "SKY"))
        assertEquals("TV5Monde", formatPhoneBroadcastChannelSuffix("TV5Monde", "TV"))

        // Distinct additional-source count excludes primary channel and case-insensitive duplicates
        assertEquals(
            2,
            computeDistinctAdditionalBroadcasterCount(
                primaryChannel = "beIN Sports 1 HD",
                fallbackChannels = listOf("beIN SPORTS 1 HD", "Sky Sports Main Event", "DAZN 1 HD", "sky sports main event", " ")
            )
        )
        assertEquals(0, computeDistinctAdditionalBroadcasterCount("DAZN 1 HD", listOf("DAZN 1 HD")))
        assertEquals("SKY", resolveBroadcasterVisualIdentity("Sky Sports Main Event").providerShortTag)
    }

    @Test
    @Config(sdk = [33], qualifiers = "w320dp-h900dp-port-xhdpi")
    fun dateStripAndTournamentHeaderAdaptAcross320dpAnd13xFontScaleWith48dpTargets() {
        val sample = fixture(id = "ds_1")
        val matchesByDay = mapOf(MatchDayTab.TODAY to listOf(sample, sample.copy(matchId = "ds_2")))
        var collapseClicks = 0
        var pinClicks = 0
        var modalClicks = 0

        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 1.3f)) {
                Box(modifier = Modifier.width(320.dp)) {
                    Column {
                        InstantSevenDayDateStrip(
                            selectedDay = MatchDayTab.TODAY,
                            selectedCountryZone = UserZoneRegistry.getZoneByCode("MA"),
                            matchesByDay = matchesByDay,
                            onSelectDay = {},
                            activeEdition = SetPlayEdition.PHONE,
                            onOpenDateSelectorModal = { modalClicks++ }
                        )
                        FlashscoreTournamentHeader(
                            tournamentId = "unknown_long_cup",
                            tournamentName = "UEFA Europa Conference League Qualification Championship",
                            regionName = "Europe",
                            menaProviderName = "beIN Sports",
                            matchCount = 4,
                            liveCount = 0,
                            isPinned = false,
                            isCollapsed = false,
                            isFirstSection = true,
                            onToggleCollapse = { collapseClicks++ },
                            onTogglePin = { pinClicks++ }
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNode(hasTestTag("kickoff_prev_day_btn")).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        composeTestRule.onNode(hasTestTag("kickoff_next_day_btn")).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        composeTestRule.onNode(hasTestTag("kickoff_date_selector_btn")).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, modalClicks)

        // Independent pin vs collapse callbacks on tournament header
        composeTestRule.onNode(hasTestTag("pin_tournament_unknown_long_cup"))
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, pinClicks)
        assertEquals(0, collapseClicks)

        composeTestRule.onNode(hasTestTag("tournament_header_unknown_long_cup")).performClick()
        assertEquals(1, pinClicks)
        assertEquals(1, collapseClicks)
    }

    @Test
    @Config(sdk = [33], qualifiers = "w420dp-h1200dp-port")
    fun standardAndCompactModesRenderSingleScoreAt320dpAnd420dpAnd2xFontScale() {
        val finished = fixture(
            id = "modes_ft",
            status = MatchStatus.FINISHED,
            minute = "FT",
            home = "Manchester City",
            away = "Liverpool",
            homeScore = 2,
            awayScore = 1,
            broadcaster = "Sky Sports Main Event",
            fallbacks = listOf("Sky Sports Main Event", "DAZN 1 HD", "TNT Sports 1")
        )

        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 2.0f)) {
                Column {
                    Box(modifier = Modifier.width(320.dp)) {
                        FlashscoreMatchCard(
                            match = finished.copy(matchId = "std_320"),
                            isHomeTeamFavorite = false, isAwayTeamFavorite = false,
                            onToggleHomeFavorite = {}, onToggleAwayFavorite = {},
                            onOpenDossier = {}, onWatchBeinClicked = {},
                            uiPreferences = KickoffUiPreferences(compactCardDensity = false)
                        )
                    }
                    Box(modifier = Modifier.width(420.dp)) {
                        FlashscoreMatchCard(
                            match = finished.copy(matchId = "cmp_420"),
                            isHomeTeamFavorite = false, isAwayTeamFavorite = false,
                            onToggleHomeFavorite = {}, onToggleAwayFavorite = {},
                            onOpenDossier = {}, onWatchBeinClicked = {},
                            uiPreferences = KickoffUiPreferences(compactCardDensity = true)
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()

        // No duplicate standalone scores in compact mode: only "2 - 1" appears once per card
        assertEquals(2, composeTestRule.onAllNodesWithText("2 - 1").fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithText("2").fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithText("1").fetchSemanticsNodes().size)
        // Deduplicated provider suffix + accurate "+2" excluding primary channel
        assertEquals(2, composeTestRule.onAllNodesWithText("SKY").fetchSemanticsNodes().size)
        assertEquals(2, composeTestRule.onAllNodesWithText("Sports Main Event").fetchSemanticsNodes().size)
        assertEquals(2, composeTestRule.onAllNodesWithText("+2").fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithText("+3").fetchSemanticsNodes().size)

        composeTestRule.onNode(hasTestTag("pin_match_btn_cmp_420")).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        composeTestRule.onNode(hasTestTag("watch_bein_btn_cmp_420")).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun allMatchStatesSpoilerPrivacyAndIndependentCallbacksWorkCleanly() {
        composeTestRule.mainClock.autoAdvance = false
        val live = fixture(id = "st_live", status = MatchStatus.LIVE, minute = "67'", homeScore = 4, awayScore = 2, homeRedCards = 1)
        val ht = fixture(id = "st_ht", status = MatchStatus.HALFTIME, minute = "HT", homeScore = 1, awayScore = 0)
        val ft = fixture(id = "st_ft", status = MatchStatus.FINISHED, minute = "FT", homeScore = 3, awayScore = 1)
        val ppd = fixture(id = "st_ppd", status = MatchStatus.POSTPONED, minute = "PPD")
        val canc = fixture(id = "st_canc", status = MatchStatus.CANCELLED, minute = "CANC")

        var dossierClicks = 0
        var pinClicks = 0
        var watchChannel = ""

        composeTestRule.setContent {
            Column(modifier = Modifier.width(420.dp)) {
                FlashscoreMatchCard(
                    match = live,
                    isHomeTeamFavorite = false, isAwayTeamFavorite = false,
                    onToggleHomeFavorite = {}, onToggleAwayFavorite = {},
                    onOpenDossier = { dossierClicks++ },
                    onWatchBeinClicked = { watchChannel = it },
                    onTogglePinMatch = { pinClicks++ },
                    liveClockTickMs = 1_700_000_000_000L,
                    uiPreferences = KickoffUiPreferences(hideLiveAndFinalScores = true)
                )
                listOf(ht, ft, ppd, canc).forEach { m ->
                    FlashscoreMatchCard(
                        match = m,
                        isHomeTeamFavorite = false, isAwayTeamFavorite = false,
                        onToggleHomeFavorite = {}, onToggleAwayFavorite = {},
                        onOpenDossier = {}, onWatchBeinClicked = {},
                        liveClockTickMs = 1_700_000_000_000L,
                        uiPreferences = KickoffUiPreferences(hideLiveAndFinalScores = true)
                    )
                }
            }
        }
        composeTestRule.mainClock.advanceTimeByFrame()

        // Spoiler privacy: hidden visually AND in accessibility semantics
        val liveTree = collectAllSemanticsText(composeTestRule.onNode(hasTestTag("match_card_st_live")))
        val ftTree = collectAllSemanticsText(composeTestRule.onNode(hasTestTag("match_card_st_ft")))
        assertFalse("Live score must not leak in semantics: $liveTree", liveTree.contains("4 - 2"))
        assertTrue("Hidden spoiler semantics expected: $liveTree", liveTree.contains("score hidden"))
        assertFalse("Final score must not leak in semantics: $ftTree", ftTree.contains("3 - 1"))
        assertTrue("FT status expected", ftTree.contains("FT"))
        composeTestRule.onNode(hasText("PPD")).assertExists()
        composeTestRule.onNode(hasText("CANC")).assertExists()
        composeTestRule.onNode(hasTestTag("home_red_card_badge_st_live"), useUnmergedTree = true).assertExists()

        // Independent interactions: one interaction triggers one action
        composeTestRule.onNode(hasTestTag("pin_match_btn_st_live")).performClick()
        composeTestRule.mainClock.advanceTimeByFrame()
        assertEquals(1, pinClicks)
        assertEquals(0, dossierClicks)
        assertEquals("", watchChannel)

        composeTestRule.onNode(hasTestTag("watch_bein_btn_st_live")).performClick()
        composeTestRule.mainClock.advanceTimeByFrame()
        assertEquals("beIN Sports 1 HD", watchChannel)
        assertEquals(1, pinClicks)
        assertEquals(0, dossierClicks)

        composeTestRule.onNode(hasTestTag("open_match_center_st_live"), useUnmergedTree = true).performClick()
        composeTestRule.mainClock.advanceTimeByFrame()
        assertEquals(1, dossierClicks)
    }

    @Test
    fun rtlMixedArabicLatinAndSharedTvStageCompatibilityRemainIntact() {
        val rtlFixture = fixture(
            id = "rtl_1",
            tournamentId = "caf_cl",
            tournamentName = "دوري أبطال أفريقيا CAF Champions League",
            region = "Africa",
            status = MatchStatus.UPCOMING,
            home = "الوداد الرياضي Wydad AC",
            away = "Borussia Mönchengladbach Club",
            broadcaster = "DAZN 1 HD"
        )
        val tvFixture = fixture(id = "tv_compat_1", status = MatchStatus.FINISHED, minute = "FT", homeScore = 2, awayScore = 0)

        composeTestRule.setContent {
            Column {
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalDensity provides Density(density = 2f, fontScale = 1.0f)
                ) {
                    Box(modifier = Modifier.width(320.dp)) {
                        FlashscoreMatchCard(
                            match = rtlFixture,
                            isHomeTeamFavorite = false, isAwayTeamFavorite = false,
                            onToggleHomeFavorite = {}, onToggleAwayFavorite = {},
                            onOpenDossier = {}, onWatchBeinClicked = {}
                        )
                    }
                }
                Box(modifier = Modifier.width(560.dp)) {
                    TvWidescreenMatchGridCard(
                        match = tvFixture,
                        selectedCountryZone = UserZoneRegistry.getZoneByCode("MA"),
                        selectedSeasonTimeMode = SeasonTimeMode.AUTO,
                        isSelectedInStudio = false,
                        onFocused = {}, onClick = {}, onWatchClick = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNode(hasTestTag("match_card_rtl_1")).assertExists()
        val stageBounds = composeTestRule.onNode(hasTestTag("match_score_stage_rtl_1"), useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("Score stage must have positive width in RTL", stageBounds.right > stageBounds.left)
        composeTestRule.onNode(hasText("DAZN")).assertExists()
        composeTestRule.onNode(hasText("1 HD")).assertExists()

        // TV card using shared MatchCardBroadcastScoreStage(stageWidthDp = 88) stays intact
        composeTestRule.onNode(hasTestTag("match_card_tv_compat_1")).assertExists()
        composeTestRule.onNode(hasTestTag("match_score_stage_tv_compat_1"), useUnmergedTree = true).assertExists()
        composeTestRule.onNode(hasText("2 - 0")).assertExists()
    }
}
