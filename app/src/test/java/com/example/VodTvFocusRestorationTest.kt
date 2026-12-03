package com.example

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.data.model.GroupedVodStream
import com.example.data.model.StreamEntity
import com.example.ui.playlists.TmdbAttributionFooter
import com.example.ui.theme.MoviesAtlanticTeal
import com.example.ui.theme.MoviesCyanTeal
import com.example.ui.theme.MoviesMintSpring
import com.example.ui.theme.MoviesSapphireNavy
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.vod.TvVodCinemaScreen
import com.example.ui.vod.VodDiscoveryShelf
import com.example.ui.vod.VodMobileDiscoveryHome
import com.example.ui.vod.VodShelfFilter
import com.example.ui.vod.VodSyncBannerState
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-land")
class VodTvFocusRestorationTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @After
    fun tearDown() {
        EditionResolver.runtimeEditionOverride = null
    }

    private fun sampleGroupedMovie(id: Long, name: String): GroupedVodStream {
        return GroupedVodStream(
            stream = StreamEntity(
                id = id,
                playlistId = 1L,
                streamId = id,
                name = name,
                streamType = "movie",
                streamIcon = "",
                categoryId = "cat_1",
                rating = "8.4",
                ratingNumeric = 8.4,
                canonicalGroupKey = "mv_$id"
            ),
            versionCount = 1
        )
    }

    @Test
    fun t037_tvVodCinemaScreenKeepsPublishedShelvesVisibleWhileCatalogUpdatingWithFocusRestorer() {
        EditionResolver.runtimeEditionOverride = SetPlayEdition.TV

        val shelfItems = listOf(
            sampleGroupedMovie(101L, "Dune (2021)"),
            sampleGroupedMovie(102L, "Interstellar (2014)")
        )
        val shelves = listOf(
            VodDiscoveryShelf(
                id = "movie_recently_added",
                title = "Recently Added",
                subtitle = "Fresh arrivals",
                items = shelfItems,
                shelfFilter = VodShelfFilter.RecentlyAdded
            )
        )
        var updatingState by mutableStateOf(true)

        composeRule.setContent {
            MyApplicationTheme {
                TvVodCinemaScreen(
                    isMovies = true,
                    activeCategoryLabel = "All Movies",
                    selectedCategoryId = null,
                    searchQuery = "",
                    totalCount = 2,
                    currentLimit = 180,
                    isRefreshing = updatingState,
                    syncBannerState = VodSyncBannerState(isSyncing = updatingState, statusText = "Syncing catalog…"),
                    categories = emptyList(),
                    categoryCounts = emptyMap(),
                    organizedCategories = emptyMap(),
                    discoveryShelves = shelves,
                    groupedItems = shelfItems,
                    fallbackItems = shelfItems.map { it.stream },
                    continueWatchingItems = emptyList(),
                    selectedShelfFilter = null,
                    shelfGridItems = emptyList(),
                    isParentalUnlocked = true,
                    sectionBaseBg = MoviesSapphireNavy,
                    sectionSurface = MoviesAtlanticTeal,
                    sectionPrimaryAccent = MoviesCyanTeal,
                    sectionHighlight = MoviesMintSpring,
                    onSelectCategory = {},
                    onRequestUnlockCategory = null,
                    onSearchQueryChange = {},
                    onSyncCatalog = {},
                    onLoadMore = {},
                    onOpenShelfSeeAll = {},
                    onCloseShelfSeeAll = {},
                    onLoadMoreShelf = {},
                    onLoadMoreShelfGrid = {},
                    onOpenDetails = {},
                    onPlayImmediately = {},
                    onToggleFavorite = {},
                    isCatalogUpdating = updatingState
                )
            }
        }
        composeRule.waitForIdle()

        // Non-blanking stale-while-revalidate: shelves + cards AND Updating catalog chip are simultaneously displayed
        composeRule.onNodeWithTag("tv_vod_cinema_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_discovery_shelves_list").assertIsDisplayed()
        composeRule.onNodeWithTag("vod_shelf_movie_recently_added").assertIsDisplayed()
        composeRule.onNodeWithTag("vod_shelf_card_101").assertIsDisplayed()
        composeRule.onNodeWithTag("vod_updating_catalog_chip").assertIsDisplayed()
        composeRule.onNodeWithText("Updating catalog...").assertIsDisplayed()

        // Transitioning updating back to false keeps published shelves intact
        updatingState = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("vod_shelf_card_101").assertIsDisplayed()
    }

    @Test
    fun t037_mobileVodDiscoveryHomeKeepsPublishedShelvesVisibleWhileCatalogUpdating() {
        EditionResolver.runtimeEditionOverride = SetPlayEdition.PHONE

        val shelfItems = listOf(
            sampleGroupedMovie(201L, "Arrival (2016)"),
            sampleGroupedMovie(202L, "Blade Runner 2049 (2017)")
        )
        val shelves = listOf(
            VodDiscoveryShelf(
                id = "movie_top_rated",
                title = "Top Rated",
                subtitle = "Critically acclaimed",
                items = shelfItems,
                shelfFilter = VodShelfFilter.TopRated
            )
        )

        composeRule.setContent {
            MyApplicationTheme {
                VodMobileDiscoveryHome(
                    isMovies = true,
                    discoveryShelves = shelves,
                    fallbackGroupedItems = shelfItems,
                    continueWatchingItems = emptyList(),
                    sectionBaseBg = MoviesSapphireNavy,
                    sectionSurface = MoviesAtlanticTeal,
                    sectionPrimaryAccent = MoviesCyanTeal,
                    sectionHighlight = MoviesMintSpring,
                    onWatchNow = {},
                    onOpenDetails = {},
                    onContinueWatchingClick = {},
                    onBrowseAllGrid = {},
                    isCatalogUpdating = true
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("vod_discovery_home").assertIsDisplayed()
        composeRule.onNodeWithTag("vod_updating_catalog_chip").assertIsDisplayed()
        composeRule.onNodeWithText("Updating catalog...").assertIsDisplayed()
        composeRule.onNodeWithTag("vod_shelf_movie_top_rated").assertIsDisplayed()
    }

    @Test
    fun t037_tmdbAttributionFooterDisplaysRequiredNoticeOnPhoneAndTv() {
        var isTv by mutableStateOf(false)

        composeRule.setContent {
            MyApplicationTheme {
                TmdbAttributionFooter(isTvEdition = isTv)
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tmdb_attribution_footer").assertIsDisplayed()
        composeRule.onNodeWithText("TMDB").assertIsDisplayed()
        composeRule.onNodeWithText(
            "This product uses the TMDB API but is not endorsed or certified by TMDB."
        ).assertIsDisplayed()

        isTv = true
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("tmdb_attribution_footer").assertIsDisplayed()
        composeRule.onNodeWithText(
            "This product uses the TMDB API but is not endorsed or certified by TMDB."
        ).assertIsDisplayed()
    }
}
