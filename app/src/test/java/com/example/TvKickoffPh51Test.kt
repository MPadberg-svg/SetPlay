package com.example

import android.view.KeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEvent as ComposeKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.repository.FootballMatch
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchStatus
import com.example.data.repository.SeasonTimeMode
import com.example.data.repository.UserZoneRegistry
import com.example.ui.home.ChronologicalTournamentSection
import com.example.ui.home.TvFocusRestorationTarget
import com.example.ui.home.TvMatchBroadcasterPickerDrawer
import com.example.ui.home.TvSevenDayDateStrip
import com.example.ui.home.TvWidescreenMatchGridCard
import com.example.ui.home.resolveTvBroadcasterOptions
import com.example.ui.home.resolveTvFocusRestorationTarget
import com.example.ui.home.resolveTvKickoffColumnCount
import com.example.ui.home.resolveTvLazyColumnTargetIndex
import com.example.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h720dp-land")
class TvKickoffPh51Test {

    @get:Rule
    val composeRule = createComposeRule()

    private val testZone = UserZoneRegistry.getZoneByCode("MA")

    private fun sampleMatch(
        id: String = "tv_m1",
        tournamentId: String = "premier_league",
        tournamentName: String = "Premier League",
        home: String = "Arsenal",
        away: String = "Liverpool",
        status: MatchStatus = MatchStatus.LIVE,
        homeScore: Int? = 2,
        awayScore: Int? = 1,
        beinChannel: String = "beIN Sports HD 1",
        sourceTvChannels: List<String> = emptyList(),
        fallbackMenaChannels: List<String> = emptyList(),
        userPlaylistChannels: List<String> = emptyList(),
        menaProviderName: String = "beIN Sports",
        kickoffTime: String = "20:00",
        kickoffEpochMs: Long = 1_750_000_000_000L
    ): FootballMatch = FootballMatch(
        matchId = id, tournamentId = tournamentId, tournamentName = tournamentName,
        tournamentRegion = "England", dayTab = MatchDayTab.TODAY,
        kickoffTimeFormatted = kickoffTime, kickoffDateFormatted = "Today",
        status = status, liveMinuteOrBadge = if (status == MatchStatus.LIVE) "64'" else "",
        homeTeamId = "h_$id", homeTeamName = home, homeTeamBadge = "", homeScore = homeScore,
        awayTeamId = "a_$id", awayTeamName = away, awayTeamBadge = "", awayScore = awayScore,
        stadiumName = "Emirates Stadium", cityName = "London",
        beinChannel = beinChannel, beinChannelNumberHint = "1",
        menaProviderName = menaProviderName,
        fallbackMenaChannels = fallbackMenaChannels,
        sourceTvChannels = sourceTvChannels,
        userPlaylistChannels = userPlaylistChannels,
        kickoffEpochMs = kickoffEpochMs
    )

    @Test
    fun shortOkWatchesOnce_heldOkOpensBroadcasterPicker_withoutTriggeringWatchOnKeyUp() {
        var watchCount = 0
        var pickerCount = 0
        val match = sampleMatch(fallbackMenaChannels = listOf("beIN Sports 4K"))

        composeRule.setContent {
            MyApplicationTheme {
                TvWidescreenMatchGridCard(
                    match = match,
                    selectedCountryZone = testZone,
                    selectedSeasonTimeMode = SeasonTimeMode.AUTO,
                    onWatchClick = { watchCount++ },
                    onOpenChannelPicker = { pickerCount++ },
                    modifier = Modifier.width(560.dp)
                )
            }
        }

        val card = composeRule.onNodeWithTag("match_card_tv_m1")
        card.assertIsDisplayed().requestFocus()
        composeRule.waitForIdle()

        // Short OK press & release triggers watch once
        card.performKeyPress(ComposeKeyEvent(KeyEvent(100L, 100L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0)))
        card.performKeyPress(ComposeKeyEvent(KeyEvent(100L, 160L, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0)))
        composeRule.waitForIdle()
        assertEquals(1, watchCount)
        assertEquals(0, pickerCount)

        // Held OK press triggers broadcaster picker once; KeyUp does NOT fire watch
        card.performKeyPress(ComposeKeyEvent(KeyEvent(200L, 200L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0)))
        card.performKeyPress(ComposeKeyEvent(KeyEvent(200L, 760L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 3)))
        card.performKeyPress(ComposeKeyEvent(KeyEvent(200L, 820L, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0)))
        composeRule.waitForIdle()

        assertEquals(1, pickerCount)
        assertEquals(1, watchCount)
    }

    @Test
    fun sevenDayDateStrip_separatesSelectedDateSemanticsFromKeyboardFocus() {
        var selected by mutableStateOf(MatchDayTab.TODAY)
        composeRule.setContent {
            MyApplicationTheme {
                TvSevenDayDateStrip(
                    selectedDay = selected,
                    selectedCountryZone = testZone,
                    matchesByDay = mapOf(
                        MatchDayTab.TODAY to listOf(sampleMatch(id = "today_live", status = MatchStatus.LIVE)),
                        MatchDayTab.TOMORROW to listOf(sampleMatch(id = "tom_1", status = MatchStatus.UPCOMING))
                    ),
                    onSelectDay = { selected = it }
                )
            }
        }

        val todayTab = composeRule.onNodeWithTag("day_tab_TODAY")
        val tomorrowTab = composeRule.onNodeWithTag("day_tab_TOMORROW")
        todayTab.assertIsDisplayed().assertIsSelected()
        tomorrowTab.assertIsDisplayed().assertIsNotSelected()

        tomorrowTab.requestFocus()
        composeRule.waitForIdle()
        tomorrowTab.assertIsFocused().assertIsNotSelected()
        todayTab.assertIsSelected()

        tomorrowTab.performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(MatchDayTab.TOMORROW, selected)
        tomorrowTab.assertIsSelected()
        todayTab.assertIsNotSelected()
    }

    @Test
    fun broadcasterResolver_deduplicatesAndCountsAdditionalChannelsTruthfully() {
        val match = sampleMatch(
            beinChannel = "beIN Sports HD 1",
            sourceTvChannels = listOf("bein sports hd 1", "beIN Sports 4K", "TV TBA", "beIN Sports"),
            fallbackMenaChannels = listOf("beIN Sports max 5", "Live Broadcast"),
            userPlaylistChannels = listOf("beIN Sports 4K", "SSC1 HD")
        )

        val resolved = resolveTvBroadcasterOptions(match)
        assertEquals(4, resolved.options.size)
        assertEquals(3, resolved.additionalCount)
        assertEquals("beIN Sports HD 1", resolved.primary?.lookupChannelName)
        assertTrue(resolved.options.any { it.lookupChannelName == "beIN Sports 4K" })
        assertTrue(resolved.options.any { it.lookupChannelName == "beIN Sports max 5" })
        assertTrue(resolved.options.any { it.lookupChannelName == "SSC1 HD" })
        assertFalse(resolved.options.any { it.displayLabel.equals("beIN Sports", ignoreCase = true) })

        composeRule.setContent {
            MyApplicationTheme {
                TvWidescreenMatchGridCard(
                    match = match,
                    selectedCountryZone = testZone,
                    selectedSeasonTimeMode = SeasonTimeMode.AUTO,
                    onWatchClick = {},
                    onOpenChannelPicker = {},
                    modifier = Modifier.width(560.dp)
                )
            }
        }
        composeRule.onNodeWithText("+3").assertIsDisplayed()
    }

    @Test
    fun emptyBroadcasterData_neverFabricatesBeinSportsInCardOrDrawer() {
        val emptyMatch = sampleMatch(
            id = "empty_tv", status = MatchStatus.UPCOMING, beinChannel = "",
            sourceTvChannels = listOf("TV TBA", "beIN Sports"),
            fallbackMenaChannels = listOf("Live Broadcast"),
            userPlaylistChannels = emptyList(), menaProviderName = "beIN Sports"
        )
        assertFalse(resolveTvBroadcasterOptions(emptyMatch).hasPlayableBroadcaster)

        composeRule.setContent {
            MyApplicationTheme {
                Box(modifier = Modifier.size(1280.dp, 720.dp)) {
                    TvWidescreenMatchGridCard(
                        match = emptyMatch, selectedCountryZone = testZone,
                        selectedSeasonTimeMode = SeasonTimeMode.AUTO,
                        onWatchClick = {}, onOpenChannelPicker = {},
                        modifier = Modifier.width(560.dp)
                    )
                    TvMatchBroadcasterPickerDrawer(
                        match = emptyMatch, restoreFocusRequester = null,
                        onSelectChannel = {}, onDismiss = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("TV TBA").assertExists()
        composeRule.onNodeWithTag("tv_picker_empty_channels").assertIsDisplayed()
        composeRule.onNodeWithText("No broadcasters listed").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("beIN Sports", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun hideScores_suppressesVisualAndSemanticsScoresAndExposesAccessibleLabel() {
        val finished = sampleMatch(id = "fin_priv", status = MatchStatus.FINISHED, homeScore = 3, awayScore = 1)
        val live = sampleMatch(id = "live_priv", status = MatchStatus.LIVE, homeScore = 2, awayScore = 0)

        composeRule.setContent {
            MyApplicationTheme {
                Column(modifier = Modifier.width(560.dp)) {
                    TvWidescreenMatchGridCard(
                        match = finished, selectedCountryZone = testZone,
                        selectedSeasonTimeMode = SeasonTimeMode.AUTO, hideScores = true, onWatchClick = {}
                    )
                    TvWidescreenMatchGridCard(
                        match = live, selectedCountryZone = testZone,
                        selectedSeasonTimeMode = SeasonTimeMode.AUTO, hideScores = true, onWatchClick = {}
                    )
                }
            }
        }

        assertEquals(0, composeRule.onAllNodesWithText("3 - 1").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("2 - 0").fetchSemanticsNodes().size)

        val finDesc = composeRule.onNodeWithTag("match_score_stage_fin_priv", useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString(" ")
        val liveDesc = composeRule.onNodeWithTag("match_score_stage_live_priv", useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString(" ")
        assertTrue(finDesc.contains("Full time, score hidden"))
        assertTrue(liveDesc.contains("Live match, score hidden"))
    }

    @Test
    fun broadcasterDrawer_focusesFirstOption_selectsOriginalLookup_andRestoresFocusOnDismiss() {
        val selectedChannels = mutableListOf<String>()
        val match = sampleMatch(beinChannel = "beIN Sports HD 1", sourceTvChannels = listOf("beIN Sports 4K"))

        composeRule.setContent {
            MyApplicationTheme {
                var drawerOpen by remember { mutableStateOf(true) }
                val cardRequester = remember { FocusRequester() }
                Box(modifier = Modifier.size(1280.dp, 720.dp)) {
                    TvWidescreenMatchGridCard(
                        match = match, selectedCountryZone = testZone,
                        selectedSeasonTimeMode = SeasonTimeMode.AUTO, onWatchClick = {},
                        modifier = Modifier.width(560.dp).focusRequester(cardRequester)
                    )
                    if (drawerOpen) {
                        TvMatchBroadcasterPickerDrawer(
                            match = match, restoreFocusRequester = cardRequester,
                            onSelectChannel = { ch -> selectedChannels.add(ch); drawerOpen = false },
                            onDismiss = { drawerOpen = false }
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv_right_side_drawer").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_picker_channel_0").assertIsDisplayed().assertIsFocused()
        composeRule.onNodeWithTag("tv_picker_channel_1").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals(listOf("beIN Sports 4K"), selectedChannels)
        composeRule.onNodeWithTag("match_card_tv_m1").assertIsFocused()
    }

    @Test
    fun focusRestorationAndAdaptiveColumns_handleRemovalCollapseAndSorting() {
        val m1 = sampleMatch(id = "m1", tournamentId = "epl")
        val m2 = sampleMatch(id = "m2", tournamentId = "epl")
        val m3 = sampleMatch(id = "m3", tournamentId = "ucl")
        val sections = listOf(
            ChronologicalTournamentSection("sec_epl", "epl", true, listOf(m1, m2)),
            ChronologicalTournamentSection("sec_ucl", "ucl", false, listOf(m3))
        )

        assertEquals(
            TvFocusRestorationTarget.Match("m2"),
            resolveTvFocusRestorationTarget("m2", "epl", 1, listOf(m1, m2, m3), listOf("epl", "ucl"), emptySet(), MatchDayTab.TODAY)
        )
        assertEquals(
            TvFocusRestorationTarget.Match("m1"),
            resolveTvFocusRestorationTarget("m2", "epl", 1, listOf(m1, m3), listOf("epl", "ucl"), emptySet(), MatchDayTab.TODAY)
        )
        assertEquals(
            TvFocusRestorationTarget.TournamentHeader("epl"),
            resolveTvFocusRestorationTarget("m1", "epl", 0, listOf(m1), listOf("epl"), setOf("epl"), MatchDayTab.TODAY)
        )
        assertEquals(
            TvFocusRestorationTarget.SelectedDate(MatchDayTab.TOMORROW),
            resolveTvFocusRestorationTarget("m1", "epl", 0, emptyList(), emptyList(), emptySet(), MatchDayTab.TOMORROW)
        )

        assertEquals(1, resolveTvLazyColumnTargetIndex(TvFocusRestorationTarget.Match("m3"), true, listOf(m1, m2, m3), sections, emptySet(), 2))
        assertEquals(2, resolveTvLazyColumnTargetIndex(TvFocusRestorationTarget.Match("m3"), false, listOf(m1, m2, m3), sections, setOf("epl"), 2))
        assertEquals(2, resolveTvKickoffColumnCount(1180.dp, 1.0f))
        assertEquals(1, resolveTvKickoffColumnCount(600.dp, 1.0f))
        assertEquals(1, resolveTvKickoffColumnCount(1180.dp, 1.85f))
    }

    @Test
    fun narrowRtlLargeFontAndAllStatuses_handleMissingScoresHonestlyAndIsolateTvActions() {
        val missingLive = sampleMatch(id = "null_live", status = MatchStatus.LIVE, homeScore = null, awayScore = null, home = "الأهلي Al Ahly", away = "الترجي Esperance")
        val genuineZero = sampleMatch(id = "zero_ft", status = MatchStatus.FINISHED, homeScore = 0, awayScore = 0)
        val postponed = sampleMatch(id = "ppd_1", status = MatchStatus.POSTPONED, homeScore = null, awayScore = null, beinChannel = "")
        val upcoming = sampleMatch(id = "up_1", status = MatchStatus.UPCOMING, homeScore = null, awayScore = null, kickoffEpochMs = 2_000_000_000_000L)

        composeRule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(1f, fontScale = 1.8f),
                LocalLayoutDirection provides LayoutDirection.Rtl
            ) {
                MyApplicationTheme {
                    Column(modifier = Modifier.width(560.dp)) {
                        listOf(missingLive, genuineZero, postponed, upcoming).forEach { m ->
                            TvWidescreenMatchGridCard(
                                match = m, selectedCountryZone = testZone,
                                selectedSeasonTimeMode = SeasonTimeMode.AUTO,
                                onWatchClick = {}, liveClockTickMs = 1_750_000_000_000L
                            )
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithText("—").assertIsDisplayed()
        composeRule.onNodeWithText("0 - 0").assertIsDisplayed()
        composeRule.onNodeWithText("PPD").assertIsDisplayed()
        composeRule.onNodeWithText("Watch Live").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Stats", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Remind", substring = true).fetchSemanticsNodes().size)
    }
}
