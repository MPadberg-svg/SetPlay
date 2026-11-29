package com.example

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.example.data.model.StreamEntity
import com.example.ui.home.resolveKickoffTextSp
import com.example.ui.parental.TvNumericPinPad
import com.example.ui.theme.MoviesAtlanticTeal
import com.example.ui.theme.MoviesCyanTeal
import com.example.ui.theme.MoviesMintSpring
import com.example.ui.theme.MoviesSapphireNavy
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.TV_MIN_BADGE_SP
import com.example.ui.theme.TV_MIN_BODY_SP
import com.example.ui.vod.ImaxMovieDossierModalSheet
import com.example.ui.vod.VodVersionSelectorStrip
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-land")
class TvTypographyPinAndVodDrawerTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @After
    fun tearDown() {
        EditionResolver.runtimeEditionOverride = null
    }

    @Test
    fun t009_kickoffTvTypographyEnforces14spBodyAnd12spBadgeFloor() {
        // Phone typography remains 100% untouched
        assertEquals(9.5f, resolveKickoffTextSp(isTv = false, phoneSp = 9.5f), 0.001f)
        assertEquals(11.5f, resolveKickoffTextSp(isTv = false, phoneSp = 11.5f), 0.001f)
        assertEquals(8.5f, resolveKickoffTextSp(isTv = false, phoneSp = 8.5f, isBadge = true), 0.001f)

        // TV body text enforces >= 14sp floor while preserving larger headings
        assertEquals(TV_MIN_BODY_SP, resolveKickoffTextSp(isTv = true, phoneSp = 9.5f), 0.001f)
        assertEquals(TV_MIN_BODY_SP, resolveKickoffTextSp(isTv = true, phoneSp = 11.5f), 0.001f)
        assertEquals(16f, resolveKickoffTextSp(isTv = true, phoneSp = 16f), 0.001f)

        // TV badge/chip text enforces >= 12sp floor while preserving larger badges
        assertEquals(TV_MIN_BADGE_SP, resolveKickoffTextSp(isTv = true, phoneSp = 8f, isBadge = true), 0.001f)
        assertEquals(TV_MIN_BADGE_SP, resolveKickoffTextSp(isTv = true, phoneSp = 10f, isBadge = true), 0.001f)
        assertEquals(13.5f, resolveKickoffTextSp(isTv = true, phoneSp = 13.5f, isBadge = true), 0.001f)
    }

    @Test
    fun t009_tvNumericPinPadAcceptsFourDigitsAndSupportsBackspaceAndClear() {
        var currentPin by mutableStateOf("")
        var completedPin: String? = null

        composeRule.setContent {
            MyApplicationTheme {
                TvNumericPinPad(
                    pin = currentPin,
                    onPinChange = { currentPin = it },
                    onPinComplete = { completedPin = it }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tv_numeric_pin_pad").assertIsDisplayed()

        // Enter 4 digits via D-pad keypad taps
        composeRule.onNodeWithTag("tv_pin_key_1").performClick()
        composeRule.onNodeWithTag("tv_pin_key_2").performClick()
        composeRule.onNodeWithTag("tv_pin_key_3").performClick()
        composeRule.onNodeWithTag("tv_pin_key_4").performClick()
        composeRule.waitForIdle()

        assertEquals("1234", currentPin)
        assertEquals("1234", completedPin)

        // 5th digit is ignored once maxLength (4) is reached
        composeRule.onNodeWithTag("tv_pin_key_9").performClick()
        composeRule.waitForIdle()
        assertEquals("1234", currentPin)

        // Backspace removes only the last digit
        composeRule.onNodeWithTag("tv_pin_key_backspace").performClick()
        composeRule.waitForIdle()
        assertEquals("123", currentPin)

        // Zero digit appends cleanly
        composeRule.onNodeWithTag("tv_pin_key_0").performClick()
        composeRule.waitForIdle()
        assertEquals("1230", currentPin)
        assertEquals("1230", completedPin)

        // Clear resets PIN to empty string
        composeRule.onNodeWithTag("tv_pin_key_clear").performClick()
        composeRule.waitForIdle()
        assertEquals("", currentPin)
    }

    @Test
    fun t009_vodVersionPickerUsesTvRightSideDrawerOnTvEdition() {
        EditionResolver.runtimeEditionOverride = SetPlayEdition.TV

        val versions = listOf(
            StreamEntity(id = 1L, playlistId = 1L, streamId = 101L, categoryId = "10", name = "EN | Dune Part Two (2024) 4K", streamType = "movie", containerExtension = "mkv"),
            StreamEntity(id = 2L, playlistId = 1L, streamId = 102L, categoryId = "10", name = "EN | Dune Part Two (2024) FHD", streamType = "movie", containerExtension = "mp4"),
            StreamEntity(id = 3L, playlistId = 1L, streamId = 103L, categoryId = "12", name = "AR | Dune Part Two (2024) HD", streamType = "movie", containerExtension = "mp4"),
            StreamEntity(id = 4L, playlistId = 1L, streamId = 104L, categoryId = "13", name = "ES | Dune Part Two (2024) 4K", streamType = "movie", containerExtension = "mkv"),
            StreamEntity(id = 5L, playlistId = 1L, streamId = 105L, categoryId = "14", name = "DE | Dune Part Two (2024) HD", streamType = "movie", containerExtension = "mp4")
        )

        var selectedStream: StreamEntity? = null
        var showMovieDossier by mutableStateOf(false)
        var dossierDismissed = false

        composeRule.setContent {
            MyApplicationTheme {
                if (showMovieDossier) {
                    ImaxMovieDossierModalSheet(
                        movieStream = versions.first(),
                        movieDetails = null,
                        isLoading = false,
                        onDismiss = {
                            dossierDismissed = true
                            showMovieDossier = false
                        },
                        onWatchMovie = {},
                        onToggleFavorite = {},
                        availableVersions = versions,
                        activeEdition = SetPlayEdition.TV
                    )
                } else {
                    VodVersionSelectorStrip(
                        headerTitle = "AVAILABLE VERSIONS (5)",
                        versions = versions,
                        activeStreamId = 1L,
                        categoryNameById = mapOf(
                            "10" to "English Movies",
                            "11" to "French Movies",
                            "12" to "Arabic Movies",
                            "13" to "Spanish Movies",
                            "14" to "German Movies"
                        ),
                        includeContainer = true,
                        tagPrefix = "vod_version_chip",
                        sectionBaseBg = MoviesSapphireNavy,
                        sectionSurface = MoviesAtlanticTeal,
                        sectionPrimaryAccent = MoviesCyanTeal,
                        sectionHighlight = MoviesMintSpring,
                        onSelectVersion = { selectedStream = it },
                        activeEdition = SetPlayEdition.TV
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Grouped Version Picker opens inside TvRightSideDrawer on TV
        composeRule.onNodeWithTag("vod_version_chip_all_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("vod_version_chip_tv_drawer").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_right_side_drawer").assertIsDisplayed()
        composeRule.onNodeWithText("Select Stream Version").assertIsDisplayed()

        // Selecting a version row updates callback and closes the drawer
        composeRule.onNodeWithTag("vod_version_chip_sheet_row_102").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(102L, selectedStream?.streamId)
        composeRule.onNodeWithTag("tv_right_side_drawer").assertDoesNotExist()

        // 2. IMAX Movie Pre-Play Details sheet also renders inside TvRightSideDrawer on TV
        showMovieDossier = true
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("movie_dossier_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_right_side_drawer").assertIsDisplayed()

        // Pressing Back dismisses the TV Movie Dossier drawer cleanly
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        assertTrue(dossierDismissed)
    }
}
