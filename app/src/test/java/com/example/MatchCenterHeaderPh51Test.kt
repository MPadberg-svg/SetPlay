package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.example.data.repository.ChannelConfidence
import com.example.data.repository.FootballMatch
import com.example.data.repository.LineupAvailability
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchFullDossier
import com.example.data.repository.MatchLineupsData
import com.example.data.repository.MatchStatus
import com.example.data.repository.MenaBroadcastChannelInfo
import com.example.data.repository.SeasonTimeMode
import com.example.data.repository.UserZoneRegistry
import com.example.ui.home.MatchCenterFullDialog
import com.example.ui.home.formatMatchCenterGenuineMetadataSubtitle
import com.example.ui.home.formatMatchCenterPrimaryReadout
import com.example.ui.home.resolveMatchCenterHalfTimeSecondaryLabel
import com.example.ui.home.resolveMatchCenterStatusLabel
import com.example.ui.theme.LocalReducedMotion
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MatchCenterHeaderPh51Test {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun buildMatch(
        matchId: String = "ph51_hdr_1",
        tournamentName: String = "UEFA Champions League",
        stageOrRound: String = "Quarter-Final • Leg 2",
        status: MatchStatus = MatchStatus.FINISHED,
        homeName: String = "Real Madrid",
        awayName: String = "Arsenal",
        homeScore: Int? = 2,
        awayScore: Int? = 1,
        liveMinuteOrBadge: String = "FT",
        kickoffTimeFormatted: String = "20:00",
        kickoffDateFormatted: String = "Today",
        kickoffEpochMs: Long = 1_767_200_000_000L,
        stadiumName: String = "Santiago Bernabeu",
        cityName: String = "Madrid",
        beinChannel: String = "SSC 1 HD",
        userPlaylistChannels: List<String> = emptyList(),
        homeRedCards: Int = 0
    ) = FootballMatch(
        matchId = matchId, tournamentId = "ucl", tournamentName = tournamentName,
        tournamentRegion = "Europe", stageOrRound = stageOrRound, dayTab = MatchDayTab.TODAY,
        kickoffTimeFormatted = kickoffTimeFormatted, kickoffDateFormatted = kickoffDateFormatted,
        status = status, liveMinuteOrBadge = liveMinuteOrBadge,
        homeTeamId = "h1", homeTeamName = homeName, homeTeamBadge = "", homeScore = homeScore,
        awayTeamId = "a1", awayTeamName = awayName, awayTeamBadge = "", awayScore = awayScore,
        stadiumName = stadiumName, cityName = cityName, beinChannel = beinChannel,
        beinChannelNumberHint = "1", fallbackMenaChannels = emptyList(),
        sourceTvChannels = emptyList(), userPlaylistChannels = userPlaylistChannels,
        kickoffEpochMs = kickoffEpochMs, homeRedCards = homeRedCards
    )

    private fun buildDossier(
        match: FootballMatch,
        halfTimeScoreLabel: String = "HT 1 - 0",
        fullTimeScoreLabel: String? = if (match.status == MatchStatus.FINISHED) "FT 2 - 1" else null,
        refereeName: String = "S. Marciniak",
        attendanceLabel: String = "78,000",
        homeFormation: String = "4-3-3",
        awayFormation: String = "",
        guide: List<MenaBroadcastChannelInfo> = listOf(
            MenaBroadcastChannelInfo(
                channelName = "SSC 1 HD",
                providerGroup = "SSC Sports",
                qualityBadge = "HD",
                commentatorInfo = "",
                satelliteInfo = "",
                isPrimaryBroadcaster = true,
                confidence = ChannelConfidence.PLAYLIST_MATCHED
            )
        )
    ) = MatchFullDossier(
        match = match, halfTimeScoreLabel = halfTimeScoreLabel, fullTimeScoreLabel = fullTimeScoreLabel,
        refereeName = refereeName, attendanceLabel = attendanceLabel, pitchConditionLabel = "",
        timelineEvents = emptyList(),
        lineups = MatchLineupsData(
            isConfirmed = homeFormation.isNotBlank() || awayFormation.isNotBlank(),
            homeFormation = homeFormation, awayFormation = awayFormation,
            homeCoach = "", awayCoach = "", homeStartingXI = emptyList(), awayStartingXI = emptyList(),
            homeBench = emptyList(), awayBench = emptyList(), missingPlayers = emptyList(),
            availability = LineupAvailability.UNAVAILABLE
        ),
        stats = emptyList(), homeFormLast5 = emptyList(), awayFormLast5 = emptyList(),
        h2hMeetings = emptyList(), standingsTable = emptyList(), menaBroadcastGuide = guide,
        momentumPoints = emptyList(), countryZone = UserZoneRegistry.getZoneByCode("MA"),
        seasonTimeMode = SeasonTimeMode.AUTO
    )

    @Test
    fun scoreboardFormatters_coverAllStatuses_rejectFabricatedFallbacks_andDeduplicateMetadata() {
        val noTimeUpcoming = buildMatch(
            status = MatchStatus.UPCOMING, homeScore = null, awayScore = null,
            kickoffTimeFormatted = "", kickoffEpochMs = 0L
        )
        assertEquals("TBD", formatMatchCenterPrimaryReadout(noTimeUpcoming, ""))
        assertEquals("2 - 1", formatMatchCenterPrimaryReadout(buildMatch(), "20:00"))

        assertEquals("LIVE • 63'", resolveMatchCenterStatusLabel(buildMatch(status = MatchStatus.LIVE, liveMinuteOrBadge = "63'"), "63'", false))
        assertEquals("63'", resolveMatchCenterStatusLabel(buildMatch(status = MatchStatus.LIVE, liveMinuteOrBadge = "63'"), "63'", true))
        assertEquals("HALF TIME", resolveMatchCenterStatusLabel(buildMatch(status = MatchStatus.HALFTIME), "", false))
        assertEquals("HT", resolveMatchCenterStatusLabel(buildMatch(status = MatchStatus.HALFTIME), "", true))
        assertEquals("FULL TIME", resolveMatchCenterStatusLabel(buildMatch(status = MatchStatus.FINISHED), "", false))
        assertEquals("FT", resolveMatchCenterStatusLabel(buildMatch(status = MatchStatus.FINISHED), "", true))
        assertEquals("POSTPONED", resolveMatchCenterStatusLabel(buildMatch(status = MatchStatus.POSTPONED), "", false))
        assertEquals("PPD", resolveMatchCenterStatusLabel(buildMatch(status = MatchStatus.POSTPONED), "", true))
        assertEquals("SUSPENDED", resolveMatchCenterStatusLabel(buildMatch(status = MatchStatus.SUSPENDED), "", false))
        assertEquals("SUSP", resolveMatchCenterStatusLabel(buildMatch(status = MatchStatus.SUSPENDED), "", true))
        assertEquals("CANCELLED", resolveMatchCenterStatusLabel(buildMatch(status = MatchStatus.CANCELLED), "", false))
        assertEquals("CANC", resolveMatchCenterStatusLabel(buildMatch(status = MatchStatus.CANCELLED), "", true))
        assertEquals("Today", resolveMatchCenterStatusLabel(noTimeUpcoming, "", false))

        val finishedDossier = buildDossier(buildMatch(status = MatchStatus.FINISHED, homeScore = 2, awayScore = 1), halfTimeScoreLabel = "HT 1 - 0")
        assertEquals("HT 1 - 0", resolveMatchCenterHalfTimeSecondaryLabel(finishedDossier, liveMinute = 90))
        val impossibleHt = buildDossier(buildMatch(status = MatchStatus.FINISHED, homeScore = 1, awayScore = 0), halfTimeScoreLabel = "HT 3 - 0")
        assertEquals("", resolveMatchCenterHalfTimeSecondaryLabel(impossibleHt, liveMinute = 90))

        val placeholderDossier = buildDossier(
            buildMatch(stadiumName = "Main Stadium", cityName = "International"),
            refereeName = "TBA", attendanceLabel = "TBA"
        )
        assertEquals("", formatMatchCenterGenuineMetadataSubtitle(placeholderDossier))
        assertEquals(
            "Santiago Bernabeu, Madrid • S. Marciniak • 78,000",
            formatMatchCenterGenuineMetadataSubtitle(finishedDossier)
        )
    }

    @Test
    @Config(sdk = [33], qualifiers = "w412dp-h892dp-port")
    fun phoneExpandedScoreboard_rendersHonestHierarchy_singleChannel_and48dpTargets() {
        EditionResolver.runtimeEditionOverride = SetPlayEdition.PHONE
        try {
            var dismissedCount = 0
            var watchedChannel: String? = null
            val match = buildMatch(status = MatchStatus.FINISHED, homeRedCards = 1, beinChannel = "SSC 1 HD")
            val dossier = buildDossier(match = match, homeFormation = "4-3-3", awayFormation = "")

            composeTestRule.setContent {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    MatchCenterFullDialog(
                        dossier = dossier, isLive = false,
                        onDismiss = { dismissedCount++ }, onWatchOnMenaChannel = { watchedChannel = it }
                    )
                }
            }

            val inHeader = hasAnyAncestor(hasTestTag("phone_match_center_scoreboard_header"))
            composeTestRule.onNodeWithTag("phone_match_center_scoreboard_header").assertIsDisplayed()
            composeTestRule.onNodeWithTag("tv_widescreen_match_center_studio").assertDoesNotExist()
            composeTestRule.onNode(hasText("2 - 1") and inHeader).assertIsDisplayed()
            composeTestRule.onNode(hasText("FULL TIME") and inHeader).assertIsDisplayed()
            composeTestRule.onNode(hasText("HT 1 - 0") and inHeader).assertIsDisplayed()
            composeTestRule.onNode(hasText("FT 2 - 1") and inHeader).assertDoesNotExist()
            composeTestRule.onNode(hasText("4-3-3") and inHeader).assertIsDisplayed()

            // Single clean channel string in header without duplicated standalone HD badge
            assertEquals(1, composeTestRule.onAllNodes(hasText("SSC 1 HD") and inHeader).fetchSemanticsNodes().size)
            assertEquals(0, composeTestRule.onAllNodes(hasText("HD") and inHeader).fetchSemanticsNodes().size)

            val closeBounds = composeTestRule.onNodeWithTag("close_match_center_btn").getUnclippedBoundsInRoot()
            assertTrue("Close target must be >=48dp", closeBounds.width >= 47.5.dp && closeBounds.height >= 47.5.dp)
            val watchBounds = composeTestRule.onNodeWithTag("match_center_header_watch_btn").getUnclippedBoundsInRoot()
            assertTrue("Watch/Channels target must be >=48dp", watchBounds.width >= 47.5.dp && watchBounds.height >= 47.5.dp)

            composeTestRule.onNode(hasText("Channels") and inHeader).assertIsDisplayed()
            composeTestRule.onNodeWithTag("match_center_header_watch_btn").performClick()
            composeTestRule.onNodeWithTag("match_center_tab_tv_guide").assertIsSelected()
            assertEquals(null, watchedChannel)

            composeTestRule.onNodeWithTag("close_match_center_btn").performClick()
            assertEquals(1, dismissedCount)
        } finally {
            EditionResolver.runtimeEditionOverride = null
        }
    }

    @Test
    @Config(sdk = [33], qualifiers = "w412dp-h892dp-port")
    fun phoneLiveMatch_watchActionInvokesStreamCallback_cleanly() {
        EditionResolver.runtimeEditionOverride = SetPlayEdition.PHONE
        try {
            var watchedChannel: String? = null
            val liveMatch = buildMatch(
                status = MatchStatus.LIVE, liveMinuteOrBadge = "63'",
                beinChannel = "beIN Sports 1 HD", userPlaylistChannels = listOf("beIN Sports 1 HD")
            )
            composeTestRule.setContent {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    MatchCenterFullDialog(
                        dossier = buildDossier(match = liveMatch, fullTimeScoreLabel = null),
                        isLive = true, onDismiss = {}, onWatchOnMenaChannel = { watchedChannel = it }
                    )
                }
            }

            composeTestRule.onNodeWithTag("match_center_header_watch_btn").performClick()
            assertEquals("beIN Sports 1 HD", watchedChannel)
        } finally {
            EditionResolver.runtimeEditionOverride = null
        }
    }

    @Test
    @Config(sdk = [33], qualifiers = "w640dp-h360dp-land")
    fun phoneShortWindowAndCollapsibleHeader_defaultsCollapsed_expandsAndClosesIndependently() {
        EditionResolver.runtimeEditionOverride = SetPlayEdition.PHONE
        try {
            var dismissedCount = 0
            var currentDossier by mutableStateOf(buildDossier(buildMatch(matchId = "short_1")))

            composeTestRule.setContent {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    MatchCenterFullDialog(
                        dossier = currentDossier, isLive = false,
                        onDismiss = { dismissedCount++ }, onWatchOnMenaChannel = {}
                    )
                }
            }

            composeTestRule.onNodeWithTag("match_center_collapsed_mini_header").assertIsDisplayed()
            composeTestRule.onNodeWithTag("phone_match_center_tab_bar").assertIsDisplayed()

            val expandBounds = composeTestRule.onNodeWithTag("match_center_expand_header_btn").getUnclippedBoundsInRoot()
            assertTrue("Expand control must be >=48dp tall", expandBounds.height >= 47.5.dp)
            val closeBounds = composeTestRule.onNodeWithTag("match_center_close_btn").getUnclippedBoundsInRoot()
            assertTrue("Collapsed close must be >=48dp", closeBounds.width >= 47.5.dp && closeBounds.height >= 47.5.dp)

            composeTestRule.onNodeWithTag("match_center_expand_header_btn").performClick()
            composeTestRule.onNodeWithTag("phone_match_center_scoreboard_header").assertIsDisplayed()
            assertEquals(0, dismissedCount)

            currentDossier = buildDossier(buildMatch(matchId = "short_2"))
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("match_center_collapsed_mini_header").assertIsDisplayed()

            composeTestRule.onNodeWithTag("match_center_close_btn").performClick()
            assertEquals(1, dismissedCount)
        } finally {
            EditionResolver.runtimeEditionOverride = null
        }
    }

    @Test
    @Config(sdk = [33], qualifiers = "w320dp-h720dp-port")
    fun phoneTabs_narrowScaledRtl_preserveOrderLabelsRoleTabAnd48dpTargets() {
        EditionResolver.runtimeEditionOverride = SetPlayEdition.PHONE
        try {
            val rtlMatch = buildMatch(
                matchId = "rtl_missing",
                tournamentName = "AFC Champions League Elite International Knockout Championship",
                stageOrRound = "Semi-Final", status = MatchStatus.UPCOMING,
                homeName = "الهلال السعودي Al Hilal", awayName = "النصر الرياضي Al Nassr",
                homeScore = null, awayScore = null, kickoffTimeFormatted = "", kickoffEpochMs = 0L,
                stadiumName = "", cityName = "", beinChannel = ""
            )
            composeTestRule.setContent {
                CompositionLocalProvider(
                    LocalReducedMotion provides true,
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalDensity provides Density(density = 1f, fontScale = 2.0f)
                ) {
                    MatchCenterFullDialog(
                        dossier = buildDossier(
                            match = rtlMatch, halfTimeScoreLabel = "", fullTimeScoreLabel = null,
                            refereeName = "", attendanceLabel = "", homeFormation = "", awayFormation = "",
                            guide = emptyList()
                        ),
                        isLive = false, onDismiss = {}, onWatchOnMenaChannel = {}
                    )
                }
            }

            composeTestRule.onNodeWithText("TBD").assertIsDisplayed()
            composeTestRule.onNodeWithText("20:00").assertDoesNotExist()
            composeTestRule.onNodeWithText("TV TBA").assertIsDisplayed()

            val expectedTabs = listOf(
                "match_center_tab_summary" to "Overview",
                "match_center_tab_lineups" to "Lineups",
                "match_center_tab_stats" to "Stats",
                "match_center_tab_h2h_table" to "Table & H2H",
                "match_center_tab_tv_guide" to "TV Guide"
            )
            expectedTabs.forEach { (tag, label) ->
                val node = composeTestRule.onNodeWithTag(tag)
                assertEquals(Role.Tab, node.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Role))
                assertTrue("Tab $tag must be >=48dp tall", node.getUnclippedBoundsInRoot().height >= 47.5.dp)
                composeTestRule.onNodeWithText(label).assertExists()
            }

            composeTestRule.onNodeWithTag("match_center_tab_tv_guide").performClick()
            composeTestRule.onNodeWithTag("match_center_tab_tv_guide").assertIsSelected()
        } finally {
            EditionResolver.runtimeEditionOverride = null
        }
    }

    @Test
    @Config(sdk = [33], qualifiers = "w1280dp-h720dp-land")
    fun tvEdition_preservesWidescreenStudioAndLegacyTabBar_withoutPhoneHeader() {
        EditionResolver.runtimeEditionOverride = SetPlayEdition.TV
        try {
            var dismissedCount = 0
            composeTestRule.setContent {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    MatchCenterFullDialog(
                        dossier = buildDossier(buildMatch(status = MatchStatus.FINISHED)),
                        isLive = false, onDismiss = { dismissedCount++ }, onWatchOnMenaChannel = {}
                    )
                }
            }

            composeTestRule.onNodeWithTag("tv_widescreen_match_center_studio").assertIsDisplayed()
            composeTestRule.onNodeWithTag("phone_match_center_scoreboard_header").assertDoesNotExist()
            composeTestRule.onNodeWithTag("phone_match_center_tab_bar").assertDoesNotExist()
            composeTestRule.onNodeWithTag("match_center_tab_lineups").performSemanticsAction(SemanticsActions.OnClick)
            composeTestRule.onNodeWithTag("close_match_center_btn").performSemanticsAction(SemanticsActions.OnClick)
            assertEquals(1, dismissedCount)
        } finally {
            EditionResolver.runtimeEditionOverride = null
        }
    }
}
