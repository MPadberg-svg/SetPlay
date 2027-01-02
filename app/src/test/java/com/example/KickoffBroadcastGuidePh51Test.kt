package com.example

import android.view.KeyEvent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.KeyEvent as ComposeKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.example.data.repository.ChannelConfidence
import com.example.data.repository.FootballMatch
import com.example.data.repository.LineupAvailability
import com.example.data.repository.MatchCenterEnricher
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchFullDossier
import com.example.data.repository.MatchLineupsData
import com.example.data.repository.MatchStatus
import com.example.data.repository.MenaBroadcastChannelInfo
import com.example.data.repository.SeasonTimeMode
import com.example.data.repository.UserCountryZone
import com.example.data.repository.UserZoneRegistry
import com.example.ui.home.MatchCenterFullDialog
import com.example.ui.home.TvWidescreenMatchGridCard
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
import okhttp3.OkHttpClient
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
class KickoffBroadcastGuidePh51Test {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun sampleMatch(
        matchId: String = "ph51_m1",
        status: MatchStatus = MatchStatus.UPCOMING,
        beinChannel: String = "SSC Extra 1",
        fallbackChannels: List<String> = listOf("SSC Extra 2"),
        sourceChannels: List<String> = listOf("SSC Extra 2"),
        userPlaylistChannels: List<String> = listOf("SSC Extra 1", "PEACOCK Sports Premier 4K UHD HD FHD")
    ) = FootballMatch(
        matchId = matchId, tournamentId = "saudi_pro", tournamentName = "Saudi Pro League",
        tournamentRegion = "Saudi Arabia", dayTab = MatchDayTab.TODAY, kickoffTimeFormatted = "20:00",
        kickoffDateFormatted = "Today", status = status,
        liveMinuteOrBadge = when (status) { MatchStatus.LIVE -> "63'"; MatchStatus.FINISHED -> "FT"; else -> "20:00" },
        homeTeamId = "h1", homeTeamName = "Al Hilal", homeTeamBadge = "",
        homeScore = if (status == MatchStatus.UPCOMING) null else 2,
        awayTeamId = "a1", awayTeamName = "Al Nassr", awayTeamBadge = "",
        awayScore = if (status == MatchStatus.UPCOMING) null else 1,
        stadiumName = "Kingdom Arena", cityName = "Riyadh",
        beinChannel = beinChannel, beinChannelNumberHint = "1",
        fallbackMenaChannels = fallbackChannels, sourceTvChannels = sourceChannels,
        userPlaylistChannels = userPlaylistChannels, kickoffEpochMs = 1_767_200_000_000L
    )

    private fun sampleDossier(
        match: FootballMatch = sampleMatch(),
        guide: List<MenaBroadcastChannelInfo>,
        countryZone: UserCountryZone = UserZoneRegistry.getZoneByCode("MA")
    ) = MatchFullDossier(
        match = match,
        halfTimeScoreLabel = if (match.status == MatchStatus.UPCOMING) "KO 20:00" else "HT 1 - 0",
        fullTimeScoreLabel = if (match.status == MatchStatus.FINISHED) "FT 2 - 1" else null,
        refereeName = "", attendanceLabel = "", pitchConditionLabel = "", timelineEvents = emptyList(),
        lineups = MatchLineupsData(
            false, "", "", "", "", emptyList(), emptyList(), emptyList(), emptyList(), emptyList(),
            availability = LineupAvailability.UNAVAILABLE
        ),
        stats = emptyList(), homeFormLast5 = emptyList(), awayFormLast5 = emptyList(),
        h2hMeetings = emptyList(), standingsTable = emptyList(), menaBroadcastGuide = guide,
        momentumPoints = emptyList(), countryZone = countryZone, seasonTimeMode = SeasonTimeMode.AUTO
    )

    private fun assertNoOverlap(a: Rect, b: Rect, label: String) {
        val intersects = a.left < b.right && a.right > b.left && a.top < b.bottom && a.bottom > b.top
        assertFalse("Expected no overlap for $label (a=$a, b=$b)", intersects)
    }

    private fun countClickableDescendants(node: SemanticsNode): Int =
        node.children.sumOf { child ->
            (if (child.config.getOrNull(SemanticsActions.OnClick) != null) 1 else 0) +
                countClickableDescendants(child)
        }

    @Test
    @Config(sdk = [33], qualifiers = "w320dp-h720dp-port")
    fun phoneNarrow320dp_stacksActionAvoidsDuplicateBadgesAndInvokesFullNameOnce() {
        val previous = EditionResolver.runtimeEditionOverride
        EditionResolver.runtimeEditionOverride = SetPlayEdition.PHONE
        try {
            val match = sampleMatch()
            val longZone = UserZoneRegistry.getZoneByCode("MA").copy(
                countryName = "United Kingdom of Great Britain and Northern Ireland",
                iptvCategoryPrefixes = listOf("UK", "EN", "SPORTS")
            )
            val builtGuide = MatchCenterEnricher(OkHttpClient()).buildMenaBroadcastGuide(match, 7, longZone)
            val unbrokenName = "SuperUltraHyperMegaLongUnbrokenBroadcasterChannelName4KUHD"
            val fullGuide = builtGuide + listOf(
                MenaBroadcastChannelInfo("Nordic Stadium Network 1", "", "HD", "", "", false, ChannelConfidence.CONFIRMED),
                MenaBroadcastChannelInfo(unbrokenName, "Global Feed", "4K UHD", "English commentary", "Astra 28.2E", false, ChannelConfidence.CONFIRMED)
            )
            val watched = mutableListOf<String>()

            composeTestRule.setContent {
                MatchCenterFullDialog(
                    dossier = sampleDossier(match = match, guide = fullGuide, countryZone = longZone),
                    onDismiss = {},
                    onWatchOnMenaChannel = { watched.add(it) }
                )
            }
            composeTestRule.onNodeWithTag("match_center_tab_tv_guide").performClick()
            composeTestRule.waitForIdle()

            // Header uses real country name + honest copy without "OFFICIAL" or "Watch Live Stream" and reflows UTC badge cleanly
            composeTestRule.onNodeWithText("${longZone.flagEmoji} ${longZone.countryName} · TV Guide").assertIsDisplayed()
            composeTestRule.onNodeWithText("Select a channel to check your Favorites and available feeds.").assertIsDisplayed()
            assertNoOverlap(
                composeTestRule.onNodeWithTag("phone_tv_guide_heading", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot,
                composeTestRule.onNodeWithTag("phone_tv_guide_utc_badge", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot,
                "header title vs UTC badge"
            )
            assertEquals(0, composeTestRule.onAllNodes(hasTestTag("phone_tv_guide_empty")).fetchSemanticsNodes().size)
            assertEquals(0, composeTestRule.onAllNodes(hasText("Extra", substring = false), useUnmergedTree = true).fetchSemanticsNodes().size)
            assertEquals(0, composeTestRule.onAllNodes(hasText("Watch Live Stream")).fetchSemanticsNodes().size)

            // Card 0 (SSC Extra 1): single click target, >= 48dp height, stacked action below confidence, no overlap
            composeTestRule.onNodeWithTag("phone_tv_guide_list").performScrollToKey("SSC Extra 1")
            composeTestRule.waitForIdle()
            val cardNode = composeTestRule.onNodeWithTag("phone_tv_guide_channel_card_0").fetchSemanticsNode()
            val unmergedCard = composeTestRule.onNodeWithTag("phone_tv_guide_channel_card_0", useUnmergedTree = true).fetchSemanticsNode()
            assertTrue("Card height must be >= 48dp", cardNode.boundsInRoot.height / composeTestRule.density.density >= 48f)
            assertTrue("Card must expose OnClick", cardNode.config.getOrNull(SemanticsActions.OnClick) != null)
            assertEquals("No nested clickable buttons inside card", 0, countClickableDescendants(unmergedCard))
            val mergedTexts = cardNode.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
            assertEquals(1, mergedTexts.count { it == "SSC Extra 1" })
            assertTrue(mergedTexts.any { it.contains("In Your Playlist") })
            assertFalse("Decorative tile tag must not duplicate in semantics", mergedTexts.contains("SSC"))

            val titleB = composeTestRule.onNodeWithTag("phone_tv_guide_channel_title_0", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val confB = composeTestRule.onNodeWithTag("phone_tv_guide_channel_confidence_0", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val actB = composeTestRule.onNodeWithTag("phone_tv_guide_channel_action_0", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertNoOverlap(titleB, confB, "title vs confidence")
            assertNoOverlap(titleB, actB, "title vs stacked action")
            assertNoOverlap(confB, actB, "confidence vs stacked action")
            assertTrue("Action must stack below confidence on 320dp phone", actB.top >= confB.bottom - 1f)

            composeTestRule.onNodeWithTag("phone_tv_guide_channel_card_0").performClick()
            assertEquals(listOf("SSC Extra 1"), watched)

            // Verify SSC Extra 2, non-regional backup, unfamiliar provider with blank metadata, and unbroken long name
            composeTestRule.onNodeWithTag("phone_tv_guide_list").performScrollToKey("SSC Extra 2")
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithText("SSC Extra 2", useUnmergedTree = true).assertIsDisplayed()

            composeTestRule.onNodeWithTag("phone_tv_guide_list").performScrollToKey("PEACOCK Sports Premier 4K UHD HD FHD")
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithText("In Your Playlist · Non-regional backup", useUnmergedTree = true).assertIsDisplayed()

            val unfamiliarIdx = fullGuide.indexOfFirst { it.channelName == "Nordic Stadium Network 1" }
            composeTestRule.onNodeWithTag("phone_tv_guide_list").performScrollToKey("Nordic Stadium Network 1")
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithText("Nordic Stadium Network 1", useUnmergedTree = true).assertIsDisplayed()
            assertEquals(0, composeTestRule.onAllNodes(hasTestTag("phone_tv_guide_channel_metadata_$unfamiliarIdx"), useUnmergedTree = true).fetchSemanticsNodes().size)

            composeTestRule.onNodeWithTag("phone_tv_guide_list").performScrollToKey(unbrokenName)
            composeTestRule.waitForIdle()
            val unbrokenIdx = fullGuide.indexOfFirst { it.channelName == unbrokenName }
            composeTestRule.onNodeWithTag("phone_tv_guide_channel_card_$unbrokenIdx").performClick()
            assertEquals(listOf("SSC Extra 1", unbrokenName), watched)
        } finally {
            EditionResolver.runtimeEditionOverride = previous
        }
    }

    @Test
    @Config(sdk = [33], qualifiers = "w420dp-h915dp-port")
    fun phoneWide420dp_trailingAt1x_stacksAt13xAnd2x_andHandlesRtlMixedScript() {
        val previous = EditionResolver.runtimeEditionOverride
        EditionResolver.runtimeEditionOverride = SetPlayEdition.PHONE
        try {
            var currentFontScale by mutableFloatStateOf(1.0f)
            var currentDirection by mutableStateOf(LayoutDirection.Ltr)
            val rtlName = "بي إن سبورتس 1 HD · beIN Sports 1"
            val guide = listOf(
                MenaBroadcastChannelInfo(rtlName, "beIN Sports MENA", "HD", "Arabic", "Nilesat 7W", true, ChannelConfidence.CONFIRMED)
            )
            val watched = mutableListOf<String>()

            composeTestRule.setContent {
                val base = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(base.density, fontScale = currentFontScale),
                    LocalLayoutDirection provides currentDirection
                ) {
                    MatchCenterFullDialog(
                        dossier = sampleDossier(guide = guide),
                        onDismiss = {},
                        onWatchOnMenaChannel = { watched.add(it) }
                    )
                }
            }
            composeTestRule.onNodeWithTag("match_center_tab_tv_guide").performClick()
            composeTestRule.waitForIdle()

            // 1.0x LTR on 420dp: trailing edge placement with zero overlap
            val titleLtr = composeTestRule.onNodeWithTag("phone_tv_guide_channel_title_0", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val actionLtr = composeTestRule.onNodeWithTag("phone_tv_guide_channel_action_0", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertNoOverlap(titleLtr, actionLtr, "wide LTR title vs trailing action")
            assertTrue("Expected trailing action on 420dp @ 1.0x", actionLtr.left >= titleLtr.right - 1f)

            // 1.0x RTL on 420dp: trailing edge mirrors to visual left & callback delivers exact mixed script name
            currentDirection = LayoutDirection.Rtl
            composeTestRule.waitForIdle()
            val titleRtl = composeTestRule.onNodeWithTag("phone_tv_guide_channel_title_0", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val actionRtl = composeTestRule.onNodeWithTag("phone_tv_guide_channel_action_0", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertNoOverlap(titleRtl, actionRtl, "wide RTL title vs trailing action")
            assertTrue("Expected RTL trailing action on visual left", actionRtl.right <= titleRtl.left + 1f)
            composeTestRule.onNodeWithTag("phone_tv_guide_channel_card_0").performClick()
            assertEquals(listOf(rtlName), watched)

            // 1.3x and 2.0x fontScale: action stacks below metadata with zero overlap
            currentDirection = LayoutDirection.Ltr
            listOf(1.3f, 2.0f).forEach { scale ->
                currentFontScale = scale
                composeTestRule.waitForIdle()
                composeTestRule.onNodeWithTag("phone_tv_guide_list").performScrollToKey(rtlName)
                composeTestRule.waitForIdle()
                val meta = composeTestRule.onNodeWithTag("phone_tv_guide_channel_metadata_0", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                val act = composeTestRule.onNodeWithTag("phone_tv_guide_channel_action_0", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                assertNoOverlap(meta, act, "metadata vs action at ${scale}x")
                assertTrue("Expected stacked action below metadata at ${scale}x", act.top >= meta.bottom - 1f)
            }
        } finally {
            EditionResolver.runtimeEditionOverride = previous
        }
    }

    @Test
    @Config(sdk = [33], qualifiers = "w420dp-h915dp-port")
    fun phoneStates_loadingVsEmpty_fixtureStates_inferredHidesMetadata_andDataRefreshUpdatesCallback() {
        val previous = EditionResolver.runtimeEditionOverride
        EditionResolver.runtimeEditionOverride = SetPlayEdition.PHONE
        try {
            var isLoading by mutableStateOf(true)
            var currentDossier by mutableStateOf(sampleDossier(match = sampleMatch(status = MatchStatus.UPCOMING), guide = emptyList()))
            val watched = mutableListOf<String>()

            composeTestRule.mainClock.autoAdvance = false
            composeTestRule.setContent {
                MatchCenterFullDialog(
                    dossier = currentDossier,
                    onDismiss = {},
                    onWatchOnMenaChannel = { watched.add(it) },
                    isLoadingDossier = isLoading
                )
            }
            composeTestRule.mainClock.advanceTimeByFrame()
            composeTestRule.onNodeWithTag("match_center_tab_tv_guide").performClick()
            composeTestRule.mainClock.advanceTimeByFrame()
            assertEquals(0, composeTestRule.onAllNodes(hasTestTag("phone_tv_guide_empty")).fetchSemanticsNodes().size)

            // Empty after loading completes -> honest empty message and zero invented cards
            isLoading = false
            composeTestRule.mainClock.autoAdvance = true
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithText("No channels listed for this match.").assertIsDisplayed()
            assertEquals(0, composeTestRule.onAllNodes(hasTestTag("phone_tv_guide_channel_card_0")).fetchSemanticsNodes().size)

            // Cycle UPCOMING (USER_PLAYLIST), LIVE (INFERRED hiding metadata), FINISHED (CONFIRMED refreshed)
            currentDossier = sampleDossier(
                match = sampleMatch(status = MatchStatus.UPCOMING),
                guide = listOf(MenaBroadcastChannelInfo("beIN Sports 1 HD", "beIN Sports MENA", "HD", "", "", true, ChannelConfidence.USER_PLAYLIST))
            )
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("phone_tv_guide_channel_card_0").performClick()

            currentDossier = sampleDossier(
                match = sampleMatch(status = MatchStatus.LIVE),
                guide = listOf(MenaBroadcastChannelInfo("beIN Sports 3 HD", "HiddenProvider", "HD", "HiddenComm", "HiddenSat", false, ChannelConfidence.INFERRED))
            )
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithText("Typical broadcaster", useUnmergedTree = true).assertIsDisplayed()
            assertEquals(0, composeTestRule.onAllNodes(hasText("HiddenProvider", substring = true), useUnmergedTree = true).fetchSemanticsNodes().size)
            composeTestRule.onNodeWithTag("phone_tv_guide_channel_card_0").performClick()

            currentDossier = sampleDossier(
                match = sampleMatch(status = MatchStatus.FINISHED),
                guide = listOf(MenaBroadcastChannelInfo("Arryadia TNT", "SNRT / Arryadia", "TNT", "", "", true, ChannelConfidence.CONFIRMED))
            )
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithText("Arryadia TNT", useUnmergedTree = true).assertIsDisplayed()
            composeTestRule.onNodeWithText("Confirmed", useUnmergedTree = true).assertIsDisplayed()
            composeTestRule.onNodeWithTag("phone_tv_guide_channel_card_0").performClick()
            assertEquals(listOf("beIN Sports 1 HD", "beIN Sports 3 HD", "Arryadia TNT"), watched)
        } finally {
            EditionResolver.runtimeEditionOverride = previous
        }
    }

    @Test
    @Config(sdk = [33], qualifiers = "w1280dp-h720dp-land-television")
    fun tvDirectStudio_preservesExistingTvGuidePath() {
        val previous = EditionResolver.runtimeEditionOverride
        EditionResolver.runtimeEditionOverride = SetPlayEdition.TV
        try {
            val watched = mutableListOf<String>()
            val guide = listOf(
                MenaBroadcastChannelInfo("beIN Sports 1 HD", "beIN Sports MENA", "HD", "", "", true, ChannelConfidence.USER_PLAYLIST)
            )
            composeTestRule.setContent {
                MatchCenterFullDialog(
                    dossier = sampleDossier(guide = guide),
                    onDismiss = {},
                    onWatchOnMenaChannel = { watched.add(it) }
                )
            }
            composeTestRule.onNodeWithTag("match_center_tab_tv_guide").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithText("Watch Live Stream").assertIsDisplayed().performClick()
            assertEquals(listOf("beIN Sports 1 HD"), watched)
            assertEquals(0, composeTestRule.onAllNodes(hasTestTag("phone_tv_guide_list")).fetchSemanticsNodes().size)
        } finally {
            EditionResolver.runtimeEditionOverride = previous
        }
    }

    @Test
    @Config(sdk = [33], qualifiers = "w1280dp-h720dp-land")
    fun tvMatchCard_shortOkTriggersWatchAndLongOkOpensPickerWithoutExtraWatchOnRelease() {
        var watchClicks = 0
        var pickerClicks = 0
        val tvMatch = sampleMatch(matchId = "tv_ph51_ok", status = MatchStatus.LIVE)

        composeTestRule.setContent {
            TvWidescreenMatchGridCard(
                match = tvMatch,
                selectedCountryZone = UserZoneRegistry.getZoneByCode("MA"),
                selectedSeasonTimeMode = SeasonTimeMode.AUTO,
                isSelectedInStudio = true,
                onFocused = {},
                onClick = {},
                onWatchClick = { watchClicks++ },
                onOpenChannelPicker = { pickerClicks++ }
            )
        }
        composeTestRule.waitForIdle()

        val card = composeTestRule.onNodeWithTag("match_card_tv_ph51_ok")
        card.requestFocus()
        composeTestRule.waitForIdle()
        card.assertIsFocused()

        // Short OK -> single watch callback
        card.performKeyPress(ComposeKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)))
        card.performKeyPress(ComposeKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)))
        composeTestRule.waitForIdle()
        assertEquals(1, watchClicks)
        assertEquals(0, pickerClicks)

        // Long OK (repeatCount >= 3) + KeyUp -> single channel picker callback, zero extra watch on release
        card.performKeyPress(ComposeKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 3)))
        card.performKeyPress(ComposeKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)))
        composeTestRule.waitForIdle()
        assertEquals(1, pickerClicks)
        assertEquals("Release after long OK must not trigger an extra watch callback", 1, watchClicks)
    }
}
