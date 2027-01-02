package com.example.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import com.example.ui.components.TvRightSideDrawer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import android.view.KeyEvent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.data.model.FavoriteTeamEntity
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.model.TournamentPreferenceEntity
import com.example.data.repository.CompetitionCategory
import com.example.data.repository.DataFreshness
import com.example.data.repository.FootballMatch
import com.example.data.repository.FootballRepository
import com.example.data.repository.FootballTeam
import com.example.data.repository.LiveScoreSyncState
import com.example.data.repository.MatchClockEngine
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchPeriodPhase
import com.example.data.repository.MatchStatus
import com.example.data.repository.SeasonTimeMode
import com.example.data.repository.SyncProgress
import com.example.data.repository.UserCountryZone
import com.example.data.repository.UserZoneRegistry
import com.example.data.repository.formatDynamicKickoffTime
import com.example.ui.theme.AmberGold
import com.example.ui.theme.KickoffCanopyElevated
import com.example.ui.theme.KickoffCrimsonGlow
import com.example.ui.theme.KickoffEmeraldBorder
import com.example.ui.theme.KickoffFloodlightVolt
import com.example.ui.theme.KickoffFloodlightWhite
import com.example.ui.theme.KickoffGlassWell
import com.example.ui.theme.KickoffLiveCrimson
import com.example.ui.theme.KickoffMistSilver
import com.example.ui.theme.KickoffPitchBlack
import com.example.ui.theme.KickoffPitchEmerald
import com.example.ui.theme.KickoffRowDivider
import com.example.ui.theme.KickoffSlateMuted
import com.example.ui.theme.KickoffStadiumForest
import com.example.ui.theme.KickoffStadiumTurfAlt
import com.example.ui.theme.KickoffTrophyGold
import com.example.ui.theme.KickoffTurfSurface
import com.example.ui.theme.KickoffVoltGlow
import com.example.ui.theme.MenaAdSportsBlue
import com.example.ui.theme.MenaAdSportsDark
import com.example.ui.theme.MenaArryadiaDark
import com.example.ui.theme.MenaArryadiaRed
import com.example.ui.theme.MenaBeinDark
import com.example.ui.theme.MenaBeinLavender
import com.example.ui.theme.MenaBeinPurple
import com.example.ui.theme.MenaSscDark
import com.example.ui.theme.MenaSscTeal
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.TV_MIN_BADGE_SP
import com.example.ui.theme.TV_MIN_BODY_SP
import com.example.ui.theme.TabularNumeralTextStyle
import com.example.ui.theme.luxuryFocusableCard
import com.example.ui.theme.tvFocusableAction
import com.example.ui.theme.tvFocusableControl
import com.example.ui.viewmodel.AppScreen
import com.example.ui.viewmodel.BeinChannelMatcherState
import com.example.ui.viewmodel.LiveGoalAlertEvent
import com.example.ui.viewmodel.MainViewModel
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
import com.example.util.StreamMetadataParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

internal fun resolveKickoffTextSp(
    isTv: Boolean,
    phoneSp: Float,
    isBadge: Boolean = false
): Float = if (!isTv) phoneSp else maxOf(phoneSp, if (isBadge) TV_MIN_BADGE_SP else TV_MIN_BODY_SP)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    mainViewModel: MainViewModel,
    onStreamClick: (StreamEntity) -> Unit,
    onNavigateScreen: (AppScreen) -> Unit
) {
    val context = LocalContext.current
    val editionOverride by mainViewModel.editionOverride.collectAsStateWithLifecycle()
    val activeEdition = remember(editionOverride, context) {
        EditionResolver.resolveEdition(context)
    }

    val activePlaylist by mainViewModel.activePlaylist.collectAsStateWithLifecycle()
    val syncProgress by mainViewModel.syncProgress.collectAsStateWithLifecycle()

    val selectedCountryZone by mainViewModel.selectedCountryZone.collectAsStateWithLifecycle()
    val selectedSeasonTimeMode by mainViewModel.selectedSeasonTimeMode.collectAsStateWithLifecycle()
    val manualTimeOffsetMinutes by mainViewModel.manualTimeOffsetMinutes.collectAsStateWithLifecycle()
    val showCountryZoneModal by mainViewModel.showCountryZoneModal.collectAsStateWithLifecycle()
    val favoriteTeams by mainViewModel.favoriteTeams.collectAsStateWithLifecycle()
    val tournamentPreferences by mainViewModel.tournamentPreferences.collectAsStateWithLifecycle()
    val showFirstTimeOnboarding by mainViewModel.showFirstTimeTeamsOnboarding.collectAsStateWithLifecycle()
    val showCustomizeModal by mainViewModel.showCustomizeTeamsModal.collectAsStateWithLifecycle()
    val selectedMatchDay by mainViewModel.selectedMatchDay.collectAsStateWithLifecycle()
    val selectedTournamentFilter by mainViewModel.selectedTournamentFilter.collectAsStateWithLifecycle()
    val selectedCompetitionCategory by mainViewModel.selectedCompetitionCategory.collectAsStateWithLifecycle()
    val collapsedTournamentIds by mainViewModel.collapsedTournamentIds.collectAsStateWithLifecycle()
    val matchesByDay by mainViewModel.matchesByDay.collectAsStateWithLifecycle()
    val todayMatches by mainViewModel.todayMatches.collectAsStateWithLifecycle()
    val isLoadingMatches by mainViewModel.isLoadingMatches.collectAsStateWithLifecycle()

    val teamSearchQuery by mainViewModel.teamSearchQuery.collectAsStateWithLifecycle()
    val teamSearchResults by mainViewModel.teamSearchResults.collectAsStateWithLifecycle()
    val isSearchingTeams by mainViewModel.isSearchingTeams.collectAsStateWithLifecycle()
    val beinMatcherState by mainViewModel.beinChannelMatcherState.collectAsStateWithLifecycle()
    val selectedMatchDossier by mainViewModel.selectedMatchDossier.collectAsStateWithLifecycle()
    val isLoadingMatchDossier by mainViewModel.isLoadingMatchDossier.collectAsStateWithLifecycle()
    val liveScoreSyncState by mainViewModel.liveScoreSyncState.collectAsStateWithLifecycle()
    val pinnedMatchIds by mainViewModel.pinnedMatchIds.collectAsStateWithLifecycle()
    val activeGoalAlert by mainViewModel.activeGoalAlert.collectAsStateWithLifecycle()
    val kickoffSourceHealth by mainViewModel.kickoffSourceHealth.collectAsStateWithLifecycle()
    val kickoffSourceAlert by mainViewModel.kickoffSourceAlert.collectAsStateWithLifecycle()
    val isCheckingSourcesHealth by mainViewModel.isCheckingSourcesHealth.collectAsStateWithLifecycle()
    val kickoffUiPreferences by mainViewModel.kickoffUiPreferences.collectAsStateWithLifecycle()
    val kickoffSettingsInitialDomain by mainViewModel.kickoffSettingsInitialDomain.collectAsStateWithLifecycle()
    var showDateSelectorModal by remember { mutableStateOf(false) }
    var showCompetitionsSelectorModal by remember { mutableStateOf(false) }
    var sortByKickoffTime by rememberSaveable { mutableStateOf(false) }
    var isKickoffInlineSearchActive by rememberSaveable { mutableStateOf(false) }
    var kickoffInlineSearchQuery by rememberSaveable { mutableStateOf("") }
    val unhealthySourcesCount = remember(kickoffSourceHealth) {
        kickoffSourceHealth.count { state ->
            state.status == com.example.data.repository.SourceHealthStatus.KEY_INVALID_OR_EXPIRED ||
                state.status == com.example.data.repository.SourceHealthStatus.QUOTA_WARNING ||
                state.status == com.example.data.repository.SourceHealthStatus.UNREACHABLE
        }
    }

    val activeDayMatches = matchesByDay[selectedMatchDay].orEmpty()
    val liveMatchesCount = todayMatches.count { it.status == MatchStatus.LIVE || it.status == MatchStatus.HALFTIME }
    val pinnedMatches = remember(matchesByDay, activeDayMatches, pinnedMatchIds) {
        if (pinnedMatchIds.isEmpty()) emptyList()
        else {
            val allKnown = (activeDayMatches + matchesByDay.values.flatten()).distinctBy { it.matchId }
            allKnown.filter { it.matchId in pinnedMatchIds }
        }
    }

    val enabledTournamentMap = remember(tournamentPreferences) {
        tournamentPreferences.associateBy { it.tournamentId }
    }
    val tournamentCategoryMap = remember {
        FootballRepository.ALL_TOURNAMENTS.associate { it.tournamentId to it.category }
    }

    val hasActiveLiveMatches = remember(activeDayMatches, pinnedMatches, liveMatchesCount) {
        liveMatchesCount > 0 ||
            activeDayMatches.any { it.status == MatchStatus.LIVE } ||
            pinnedMatches.any { it.status == MatchStatus.LIVE }
    }
    var liveClockTickMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(hasActiveLiveMatches) {
        if (hasActiveLiveMatches) {
            while (true) {
                delay(1000L)
                liveClockTickMs = System.currentTimeMillis()
            }
        }
    }

    val visibleMatches = remember(
        activeDayMatches,
        enabledTournamentMap,
        selectedCompetitionCategory,
        selectedTournamentFilter,
        favoriteTeams,
        kickoffInlineSearchQuery
    ) {
        val baseFiltered = activeDayMatches.filter { match ->
            val pref = enabledTournamentMap[match.tournamentId]
            val isTournamentEnabled = pref?.isEnabled ?: true
            if (!isTournamentEnabled && selectedTournamentFilter == "ALL") {
                return@filter false
            }
            if (selectedCompetitionCategory != null) {
                val matchCat = tournamentCategoryMap[match.tournamentId] ?: CompetitionCategory.EUROPEAN
                if (matchCat != selectedCompetitionCategory) {
                    return@filter false
                }
            }
            when (selectedTournamentFilter) {
                "ALL" -> true
                "CAT_EUROPEAN" -> (tournamentCategoryMap[match.tournamentId] ?: CompetitionCategory.EUROPEAN) == CompetitionCategory.EUROPEAN
                "CAT_AFRICAN_ARAB" -> (tournamentCategoryMap[match.tournamentId] ?: CompetitionCategory.EUROPEAN) == CompetitionCategory.AFRICAN_ARAB
                "CAT_INTERNATIONAL" -> (tournamentCategoryMap[match.tournamentId] ?: CompetitionCategory.EUROPEAN) == CompetitionCategory.INTERNATIONAL
                "MY_TEAMS" -> isMatchForFavoriteTeams(match, favoriteTeams)
                "LIVE" -> match.status == MatchStatus.LIVE || match.status == MatchStatus.HALFTIME
                else -> match.tournamentId == selectedTournamentFilter
            }
        }
        filterKickoffMatchesByQuery(baseFiltered, kickoffInlineSearchQuery)
    }

    val favoriteTeamMatches = remember(activeDayMatches, favoriteTeams) {
        if (favoriteTeams.isEmpty()) emptyList()
        else activeDayMatches.filter { isMatchForFavoriteTeams(it, favoriteTeams) }
    }

    val sortedVisibleMatches = remember(visibleMatches, enabledTournamentMap) {
        visibleMatches.sortedWith(
            compareBy<FootballMatch> { match ->
                getMatchStatusPriority(match.status)
            }.thenBy { match ->
                parseKickoffTimeToMinutes(match.kickoffTimeFormatted)
            }.thenBy { match ->
                getTournamentCanonicalPriority(
                    match.tournamentId,
                    enabledTournamentMap[match.tournamentId]?.sortOrder ?: 99
                )
            }.thenBy { match ->
                match.matchId
            }
        )
    }

    val chronologicalSections = remember(visibleMatches, enabledTournamentMap) {
        buildUnifiedTournamentSections(visibleMatches, enabledTournamentMap)
    }

    if (activeEdition == SetPlayEdition.TV) {
        TvKickoffStadiumScreen(
            syncProgress = syncProgress,
            activeGoalAlert = activeGoalAlert,
            kickoffSourceAlert = kickoffSourceAlert,
            unhealthySourcesCount = unhealthySourcesCount,
            selectedCountryZone = selectedCountryZone,
            selectedSeasonTimeMode = selectedSeasonTimeMode,
            manualTimeOffsetMinutes = manualTimeOffsetMinutes,
            use24HourFormat = kickoffUiPreferences.use24HourFormat,
            hideLiveAndFinalScores = kickoffUiPreferences.hideLiveAndFinalScores,
            selectedMatchDay = selectedMatchDay,
            selectedCompetitionCategory = selectedCompetitionCategory,
            selectedTournamentFilter = selectedTournamentFilter,
            sortByKickoffTime = sortByKickoffTime,
            collapsedTournamentIds = collapsedTournamentIds,
            matchesByDay = matchesByDay,
            activeDayMatches = activeDayMatches,
            sortedVisibleMatches = sortedVisibleMatches,
            chronologicalSections = chronologicalSections,
            favoriteTeams = favoriteTeams,
            tournamentPreferences = tournamentPreferences,
            tournamentCategoryMap = tournamentCategoryMap,
            pinnedMatchIds = pinnedMatchIds,
            liveMatchesCount = liveMatchesCount,
            isLoadingMatches = isLoadingMatches,
            liveScoreSyncState = liveScoreSyncState,
            liveClockTickMs = liveClockTickMs,
            isOverlayOpen = beinMatcherState != null ||
                showDateSelectorModal ||
                showCompetitionsSelectorModal ||
                showCountryZoneModal ||
                showCustomizeModal,
            onSelectMatchDay = { mainViewModel.selectMatchDay(it) },
            onSelectCategory = { mainViewModel.selectCompetitionCategory(it) },
            onSelectFilter = { mainViewModel.selectTournamentFilter(it) },
            onToggleSortMode = { sortByKickoffTime = !sortByKickoffTime },
            onToggleTournamentCollapsed = { mainViewModel.toggleTournamentCollapsed(it) },
            onToggleTournamentPinned = { mainViewModel.toggleTournamentPinned(it) },
            onOpenCountryZoneModal = { mainViewModel.openCountryZoneModal() },
            onOpenCustomizeModal = { tabIdx ->
                mainViewModel.openKickoffSettingsCenter(tabIdx)
            },
            onRefreshMatches = { mainViewModel.refreshKickOffMatches(selectedMatchDay) },
            onOpenDossier = { mainViewModel.openMatchCenterDossier(it) },
            onWatchChannel = { match, ch ->
                mainViewModel.onWatchMatchOnBeinClicked(
                    match = match,
                    clickedChannelName = ch,
                    onAutoPlaySingleStream = onStreamClick
                )
            },
            onTogglePinMatch = { mainViewModel.togglePinMatch(it) },
            onResetFilter = {
                mainViewModel.selectCompetitionCategory(null)
                mainViewModel.selectTournamentFilter("ALL")
                mainViewModel.enableAllTournaments()
            },
            onDismissGoalAlert = { mainViewModel.dismissGoalAlert() },
            onDismissSourceAlert = { mainViewModel.dismissKickoffSourceAlert() },
            onOpenDateSelectorModal = { showDateSelectorModal = true },
            onOpenCompetitionsSelectorModal = { showCompetitionsSelectorModal = true }
        )
    } else {
        // =========================================================================
        // MOBILE EDITORIAL EXPERIENCE (`SetPlayEdition.PHONE`)
        // =========================================================================
        val activeTournamentCatalogItem = remember(selectedTournamentFilter) {
            FootballRepository.ALL_TOURNAMENTS.firstOrNull { it.tournamentId == selectedTournamentFilter }
        }
        val activeCompetitionButtonLabel = remember(
            activeTournamentCatalogItem,
            selectedTournamentFilter,
            sortedVisibleMatches.size,
            favoriteTeams.size
        ) {
            when {
                activeTournamentCatalogItem != null ->
                    "${activeTournamentCatalogItem.name} (${sortedVisibleMatches.size})"
                selectedTournamentFilter == "MY_TEAMS" ->
                    "★ My Teams (${favoriteTeams.size})"
                else ->
                    "All Competitions (${sortedVisibleMatches.size})"
            }
        }
        val matchCountByDay = remember(matchesByDay) {
            matchesByDay.mapValues { (_, list) -> list.size }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            KickoffPitchBlack,
                            KickoffStadiumForest.copy(alpha = 0.22f),
                            KickoffPitchBlack
                        )
                    )
                )
        ) {
            SyncBanner(syncProgress = syncProgress)

            if (!kickoffUiPreferences.hideLiveAndFinalScores) {
                activeGoalAlert?.let { alert ->
                    KickoffLiveGoalAlertBanner(
                        alert = alert,
                        isTv = false,
                        onOpenDossier = {
                            mainViewModel.dismissGoalAlert()
                            mainViewModel.openMatchCenterDossier(alert.match)
                        },
                        onDismiss = { mainViewModel.dismissGoalAlert() }
                    )
                }
            }

            // Clean Single-Row Mobile Match Days Bar (`InstantSevenDayDateStrip`) with zero controls above it
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                KickoffPitchBlack.copy(alpha = 0.98f),
                                KickoffTurfSurface.copy(alpha = 0.95f)
                            )
                        )
                    )
                    .padding(bottom = 2.dp)
            ) {
                InstantSevenDayDateStrip(
                    selectedDay = selectedMatchDay,
                    selectedCountryZone = selectedCountryZone,
                    matchesByDay = matchesByDay,
                    onSelectDay = { mainViewModel.selectMatchDay(it) },
                    activeEdition = SetPlayEdition.PHONE,
                    onOpenDateSelectorModal = { showDateSelectorModal = true }
                )

                val hasStaleSnapshotPhone = activeDayMatches.isNotEmpty() &&
                    activeDayMatches.any { it.dataFreshness == DataFreshness.STALE }
                if (hasStaleSnapshotPhone) {
                    KickoffStaleSnapshotBanner(
                        activeEdition = SetPlayEdition.PHONE,
                        onRefreshMatches = { mainViewModel.refreshKickOffMatches(selectedMatchDay) }
                    )
                }
            }

            PullToRefreshBox(
                isRefreshing = isLoadingMatches,
                onRefresh = { mainViewModel.refreshKickOffMatches(selectedMatchDay) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("match_center_list"),
                    contentPadding = PaddingValues(bottom = com.example.ui.theme.LocalBottomOverlayPadding.current + 16.dp)
                ) {
                    // Pinned Matches ("My Games") Sticky Live Rail
                    if (pinnedMatches.isNotEmpty()) {
                        item(key = "pinned_matches_rail_item", contentType = "pinned") {
                            PinnedMatchesStickyRail(
                                pinnedMatches = pinnedMatches,
                                selectedCountryZone = selectedCountryZone,
                                manualTimeOffsetMinutes = manualTimeOffsetMinutes,
                                uiPreferences = kickoffUiPreferences,
                                liveClockTickMs = liveClockTickMs,
                                onWatchMatch = { match, channelName ->
                                    mainViewModel.onWatchMatchOnBeinClicked(
                                        match = match,
                                        clickedChannelName = channelName,
                                        onAutoPlaySingleStream = onStreamClick
                                    )
                                },
                                onOpenDossier = { match -> mainViewModel.openMatchCenterDossier(match) },
                                onUnpinMatch = { matchId -> mainViewModel.togglePinMatch(matchId) }
                            )
                        }
                    }

                    if (selectedCompetitionCategory == CompetitionCategory.INTERNATIONAL ||
                        selectedTournamentFilter == "CAT_INTERNATIONAL" ||
                        selectedTournamentFilter == "intl_official" ||
                        selectedTournamentFilter == "intl_friendly"
                    ) {
                        item(key = "international_fifa_ranking_banner_item", contentType = "header") {
                            Surface(
                                color = KickoffCanopyElevated,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(0.9.dp, KickoffTrophyGold.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 3.dp)
                                    .testTag("international_fifa_ranking_banner")
                            ) {
                                Text(
                                    text = "FIFA World Ranking Filter Active • Africa Top 5 • Asia Top 3 • Europe Top 7 • South America Top 4",
                                    color = KickoffFloodlightWhite,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    // Main Fixture Feed: Favorite Teams View vs Grouped Competition Containers
                    if (selectedTournamentFilter == "MY_TEAMS") {
                        if (favoriteTeams.isEmpty()) {
                            item(key = "favorite_teams_empty_banner_item", contentType = "pinned") {
                                FavoriteTeamsEmptyBanner(
                                    onSelectFavoriteTeams = {
                                        mainViewModel.openKickoffSettingsCenter(0)
                                    }
                                )
                            }
                        } else {
                            item(key = "pinned_favorite_teams_section_item", contentType = "pinned") {
                                PinnedFavoriteTeamsSection(
                                    favoriteTeams = favoriteTeams,
                                    favoriteMatches = favoriteTeamMatches,
                                    selectedDay = selectedMatchDay,
                                    selectedCountryZone = selectedCountryZone,
                                    selectedSeasonTimeMode = selectedSeasonTimeMode,
                                    manualTimeOffsetMinutes = manualTimeOffsetMinutes,
                                    uiPreferences = kickoffUiPreferences,
                                    onEditFavoriteTeams = {
                                        mainViewModel.openKickoffSettingsCenter(0)
                                    },
                                    onToggleFavoriteTeam = { mainViewModel.toggleFavoriteTeam(it) },
                                    onInspectMatchDossier = { mainViewModel.openMatchCenterDossier(it) },
                                    onWatchMatch = { match, clickedChannel ->
                                        mainViewModel.onWatchMatchOnBeinClicked(
                                            match = match,
                                            clickedChannelName = clickedChannel,
                                            onAutoPlaySingleStream = onStreamClick
                                        )
                                    },
                                    pinnedMatchIds = pinnedMatchIds,
                                    onTogglePinMatch = { matchId -> mainViewModel.togglePinMatch(matchId) },
                                    liveClockTickMs = liveClockTickMs
                                )
                            }
                        }
                    } else {
                        if (sortedVisibleMatches.isEmpty()) {
                            if (isLoadingMatches) {
                                item(key = "kickoff_loading_shimmer_item", contentType = "shimmer") {
                                    KickoffMatchListLoadingShimmer()
                                }
                            } else {
                                item(key = "empty_matches_card_item", contentType = "empty") {
                                    EmptyMatchesCard(
                                        selectedFilter = selectedTournamentFilter,
                                        onResetFilter = {
                                            mainViewModel.selectCompetitionCategory(null)
                                            mainViewModel.selectTournamentFilter("ALL")
                                            mainViewModel.enableAllTournaments()
                                            kickoffInlineSearchQuery = ""
                                            isKickoffInlineSearchActive = false
                                        },
                                        onOpenCustomize = {
                                            mainViewModel.openKickoffSettingsCenter(0)
                                        },
                                        selectedDay = selectedMatchDay,
                                        selectedCountryZone = selectedCountryZone,
                                        matchesByDay = matchesByDay,
                                        onSelectDay = { mainViewModel.selectMatchDay(it) }
                                    )
                                }
                            }
                        } else if (sortByKickoffTime) {
                            itemsIndexed(
                                items = sortedVisibleMatches,
                                key = { _, match -> "time_sorted_match_${match.matchId}" },
                                contentType = { _, _ -> "match_card" }
                            ) { _, match ->
                        val compAccent = resolveCompetitionAccentColor(match.tournamentId)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                color = KickoffCanopyElevated,
                                shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
                                border = BorderStroke(0.75.dp, compAccent.copy(alpha = 0.30f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 14.dp, top = 8.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    TournamentLogoMedallion(
                                        tournamentId = match.tournamentId,
                                        tournamentName = match.tournamentName,
                                        isSelected = false,
                                        accentColor = compAccent,
                                        sizeDp = 16
                                    )
                                    Text(
                                        text = match.tournamentName.uppercase(Locale.ROOT),
                                        color = KickoffMistSilver,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 0.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (match.tournamentRegion.isNotBlank() &&
                                        shouldShowTournamentRegionBadge(match.tournamentName, match.tournamentRegion)
                                    ) {
                                        Text(
                                            text = match.tournamentRegion,
                                            color = KickoffSlateMuted,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            val matchUtcBadge = remember(match.kickoffEpochMs, selectedCountryZone, manualTimeOffsetMinutes) {
                                val refEpoch = if (match.kickoffEpochMs > 0L) match.kickoffEpochMs else System.currentTimeMillis()
                                selectedCountryZone.getUtcOffsetBadge(
                                    epochMs = refEpoch,
                                    manualOffsetMinutes = manualTimeOffsetMinutes
                                )
                            }
                            FlashscoreMatchCard(
                                match = match,
                                selectedCountryZone = selectedCountryZone,
                                selectedSeasonTimeMode = selectedSeasonTimeMode,
                                manualTimeOffsetMinutes = manualTimeOffsetMinutes,
                                utcOffsetBadge = matchUtcBadge,
                                isHomeTeamFavorite = favoriteTeams.any {
                                    it.teamName.equals(match.homeTeamName, ignoreCase = true) ||
                                        it.teamId == match.homeTeamId
                                },
                                isAwayTeamFavorite = favoriteTeams.any {
                                    it.teamName.equals(match.awayTeamName, ignoreCase = true) ||
                                        it.teamId == match.awayTeamId
                                },
                                onToggleHomeFavorite = {
                                    mainViewModel.toggleFavoriteTeam(
                                        FootballTeam(
                                            teamId = match.homeTeamId,
                                            name = match.homeTeamName,
                                            shortName = match.homeTeamName.take(3).uppercase(),
                                            badgeUrl = match.homeTeamBadge,
                                            country = match.tournamentRegion,
                                            primaryLeague = match.tournamentName
                                        )
                                    )
                                },
                                onToggleAwayFavorite = {
                                    mainViewModel.toggleFavoriteTeam(
                                        FootballTeam(
                                            teamId = match.awayTeamId,
                                            name = match.awayTeamName,
                                            shortName = match.awayTeamName.take(3).uppercase(),
                                            badgeUrl = match.awayTeamBadge,
                                            country = match.tournamentRegion,
                                            primaryLeague = match.tournamentName
                                        )
                                    )
                                },
                                onOpenDossier = { mainViewModel.openMatchCenterDossier(match) },
                                onWatchBeinClicked = { clickedChannel ->
                                    mainViewModel.onWatchMatchOnBeinClicked(
                                        match = match,
                                        clickedChannelName = clickedChannel,
                                        onAutoPlaySingleStream = onStreamClick
                                    )
                                },
                                isMatchPinned = match.matchId in pinnedMatchIds,
                                onTogglePinMatch = { mainViewModel.togglePinMatch(match.matchId) },
                                isLastInSection = true,
                                liveClockTickMs = liveClockTickMs,
                                uiPreferences = kickoffUiPreferences
                            )
                        }
                    }
                } else {
                    chronologicalSections.forEachIndexed { sectionIndex, section ->
                        val tournamentId = section.tournamentId
                        val matchesInSection = section.matches
                        val firstMatch = matchesInSection.first()
                        val pref = enabledTournamentMap[tournamentId]
                        val isCollapsed = collapsedTournamentIds.contains(tournamentId)
                        val isPinned = pref?.isPinned == true
                        val liveInSection = matchesInSection.count {
                            it.status == MatchStatus.LIVE || it.status == MatchStatus.HALFTIME
                        }

                        item(key = "header_${section.sectionKey}", contentType = "header") {
                            FlashscoreTournamentHeader(
                                tournamentId = tournamentId,
                                tournamentName = firstMatch.tournamentName,
                                regionName = firstMatch.tournamentRegion,
                                menaProviderName = firstMatch.menaProviderName,
                                matchCount = matchesInSection.size,
                                liveCount = liveInSection,
                                isPinned = isPinned,
                                isCollapsed = isCollapsed,
                                isFirstSection = sectionIndex == 0,
                                onToggleCollapse = { mainViewModel.toggleTournamentCollapsed(tournamentId) },
                                onTogglePin = { mainViewModel.toggleTournamentPinned(tournamentId) }
                            )
                        }

                        if (!isCollapsed) {
                            itemsIndexed(
                                items = matchesInSection,
                                key = { _, match -> "match_${section.sectionKey}_${match.matchId}" },
                                contentType = { _, _ -> "match_card" }
                            ) { index, match ->
                                val matchUtcBadge = remember(match.kickoffEpochMs, selectedCountryZone, manualTimeOffsetMinutes) {
                                    val refEpoch = if (match.kickoffEpochMs > 0L) match.kickoffEpochMs else System.currentTimeMillis()
                                    selectedCountryZone.getUtcOffsetBadge(
                                        epochMs = refEpoch,
                                        manualOffsetMinutes = manualTimeOffsetMinutes
                                    )
                                }
                                FlashscoreMatchCard(
                                    match = match,
                                    selectedCountryZone = selectedCountryZone,
                                    selectedSeasonTimeMode = selectedSeasonTimeMode,
                                    manualTimeOffsetMinutes = manualTimeOffsetMinutes,
                                    utcOffsetBadge = matchUtcBadge,
                                    isHomeTeamFavorite = favoriteTeams.any {
                                        it.teamName.equals(match.homeTeamName, ignoreCase = true) ||
                                            it.teamId == match.homeTeamId
                                    },
                                    isAwayTeamFavorite = favoriteTeams.any {
                                        it.teamName.equals(match.awayTeamName, ignoreCase = true) ||
                                            it.teamId == match.awayTeamId
                                    },
                                    onToggleHomeFavorite = {
                                        mainViewModel.toggleFavoriteTeam(
                                            FootballTeam(
                                                teamId = match.homeTeamId,
                                                name = match.homeTeamName,
                                                shortName = match.homeTeamName.take(3).uppercase(),
                                                badgeUrl = match.homeTeamBadge,
                                                country = match.tournamentRegion,
                                                primaryLeague = match.tournamentName
                                            )
                                        )
                                    },
                                    onToggleAwayFavorite = {
                                        mainViewModel.toggleFavoriteTeam(
                                            FootballTeam(
                                                teamId = match.awayTeamId,
                                                name = match.awayTeamName,
                                                shortName = match.awayTeamName.take(3).uppercase(),
                                                badgeUrl = match.awayTeamBadge,
                                                country = match.tournamentRegion,
                                                primaryLeague = match.tournamentName
                                            )
                                        )
                                    },
                                    onOpenDossier = { mainViewModel.openMatchCenterDossier(match) },
                                    onWatchBeinClicked = { clickedChannel ->
                                        mainViewModel.onWatchMatchOnBeinClicked(
                                            match = match,
                                            clickedChannelName = clickedChannel,
                                            onAutoPlaySingleStream = onStreamClick
                                        )
                                    },
                                    isMatchPinned = match.matchId in pinnedMatchIds,
                                    onTogglePinMatch = { mainViewModel.togglePinMatch(match.matchId) },
                                    isLastInSection = index == matchesInSection.lastIndex,
                                    liveClockTickMs = liveClockTickMs,
                                    uiPreferences = kickoffUiPreferences
                                )
                            }
                        }
                    }
                }
            }

            // Subtle Kickoff Navigation & Settings Version Footer (emitted strictly once at bottom of feed)
            item(key = "kickoff_version_footer", contentType = "footer") {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 18.dp, bottom = 6.dp)
                ) {
                    Text(
                        text = "SetPlay ${BuildConfig.VERSION_NAME} • KickOff Settings",
                        color = KickoffMistSilver.copy(alpha = 0.56f),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.4.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { mainViewModel.openKickoffSettingsCenter(0) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("kickoff_version_footer")
                    )
                }
            }
                }
            }
        }
    }

    // =========================================================================
    // 1. First-Time Country Zone & Favorite Teams Onboarding Modal
    // =========================================================================
    if (showFirstTimeOnboarding) {
        FirstTimeFavoriteTeamsDialog(
            selectedCountryZone = selectedCountryZone,
            selectedSeasonTimeMode = selectedSeasonTimeMode,
            manualTimeOffsetMinutes = manualTimeOffsetMinutes,
            onSetManualTimeOffset = { mainViewModel.setManualTimeOffset(it) },
            onAdjustManualTimeOffset = { mainViewModel.adjustManualTimeOffset(it) },
            use24HourFormat = kickoffUiPreferences.use24HourFormat,
            activeEdition = activeEdition,
            searchQuery = teamSearchQuery,
            searchResults = teamSearchResults,
            isSearching = isSearchingTeams,
            selectedFavorites = favoriteTeams,
            onSelectCountryZone = { mainViewModel.selectCountryZone(it) },
            onSelectSeasonTimeMode = { mainViewModel.selectSeasonTimeMode(it) },
            onAutoDetectCountryZone = { mainViewModel.autoDetectAndSelectCountryZone() },
            onOpenFullCountryZoneSheet = { mainViewModel.openCountryZoneModal() },
            onSearchQueryChange = { mainViewModel.updateTeamSearchQuery(it) },
            onToggleTeam = { mainViewModel.toggleFavoriteTeam(it) },
            onRemoveFavoriteTeam = { mainViewModel.removeFavoriteTeam(it) },
            onCompleteOnboarding = { mainViewModel.completeFirstTimeTeamsOnboarding() }
        )
    }

    // =========================================================================
    // 1B. Anytime "USER's Zone" Country, Timezone & TV Broadcaster Hub
    // =========================================================================
    if (showCountryZoneModal) {
        UserCountryZoneBottomSheet(
            selectedZone = selectedCountryZone,
            onSelectCountryZone = { mainViewModel.selectCountryZone(it) },
            onAutoDetectCountryZone = { mainViewModel.autoDetectAndSelectCountryZone() },
            onDismiss = { mainViewModel.closeCountryZoneModal() },
            seasonTimeMode = selectedSeasonTimeMode,
            onSelectSeasonTimeMode = { mainViewModel.selectSeasonTimeMode(it) },
            manualTimeOffsetMinutes = manualTimeOffsetMinutes,
            onSetManualTimeOffset = { mainViewModel.setManualTimeOffset(it) },
            onAdjustManualTimeOffset = { mainViewModel.adjustManualTimeOffset(it) },
            use24HourFormat = kickoffUiPreferences.use24HourFormat,
            onPrioritizeCountryLeague = { mainViewModel.prioritizeCountrySpotlightLeague() }
        )
    }

    // =========================================================================
    // 2. 4-Tab Kickoff Settings & Source Management Hub
    // =========================================================================
    if (showCustomizeModal) {
        CustomizeTeamsAndTournamentsSheet(
            selectedCountryZone = selectedCountryZone,
            selectedSeasonTimeMode = selectedSeasonTimeMode,
            manualTimeOffsetMinutes = manualTimeOffsetMinutes,
            onSetManualTimeOffset = { mainViewModel.setManualTimeOffset(it) },
            onAdjustManualTimeOffset = { mainViewModel.adjustManualTimeOffset(it) },
            searchQuery = teamSearchQuery,
            searchResults = teamSearchResults,
            isSearching = isSearchingTeams,
            favoriteTeams = favoriteTeams,
            tournamentPreferences = tournamentPreferences,
            sourceHealthStates = kickoffSourceHealth,
            sourceAlertMessage = kickoffSourceAlert,
            isCheckingSourcesHealth = isCheckingSourcesHealth,
            initialTabIndex = kickoffSettingsInitialDomain,
            activeEdition = activeEdition,
            uiPreferences = kickoffUiPreferences,
            onUpdateUiPreferences = { mainViewModel.updateKickoffUiPreferences(it) },
            onSelectCountryZone = { mainViewModel.selectCountryZone(it) },
            onSelectSeasonTimeMode = { mainViewModel.selectSeasonTimeMode(it) },
            onAutoDetectCountryZone = { mainViewModel.autoDetectAndSelectCountryZone() },
            onOpenFullCountryZoneSheet = {
                mainViewModel.closeCustomizeTeamsModal()
                mainViewModel.openCountryZoneModal()
            },
            onSearchQueryChange = { mainViewModel.updateTeamSearchQuery(it) },
            onToggleFavoriteTeam = { mainViewModel.toggleFavoriteTeam(it) },
            onRemoveFavoriteTeam = { mainViewModel.removeFavoriteTeam(it) },
            onSetTournamentEnabled = { id, enabled -> mainViewModel.setTournamentEnabled(id, enabled) },
            onToggleTournamentPinned = { id -> mainViewModel.toggleTournamentPinned(id) },
            onEnableAllTournaments = { mainViewModel.enableAllTournaments() },
            onCheckAllSourcesHealth = { mainViewModel.checkAllKickoffSourcesHealth() },
            onValidateAndUpdateApiKey = { provider, newKey, onResult ->
                mainViewModel.validateAndUpdateKickoffApiKey(provider, newKey, onResult)
            },
            onResetApiKey = { provider -> mainViewModel.resetKickoffApiKey(provider) },
            onDismissSourceAlert = { mainViewModel.dismissKickoffSourceAlert() },
            onDismiss = {
                mainViewModel.closeCustomizeTeamsModal()
            }
        )
    }

    // =========================================================================
    // 3. Full 5-Tab Match Center Dossier Modal (Mobile Only — PH-20 Phase 3)
    // =========================================================================
    if (activeEdition != SetPlayEdition.TV) {
        selectedMatchDossier?.let { dossier ->
            MatchCenterFullDialog(
                dossier = dossier,
                isLoadingDossier = isLoadingMatchDossier,
                hideLiveAndFinalScores = kickoffUiPreferences.hideLiveAndFinalScores,
                manualTimeOffsetMinutes = manualTimeOffsetMinutes,
                use24HourFormat = kickoffUiPreferences.use24HourFormat,
                onDismiss = { mainViewModel.closeMatchCenterDossier() },
                onWatchOnMenaChannel = { clickedChannel ->
                    mainViewModel.closeMatchCenterDossier()
                    mainViewModel.onWatchMatchOnBeinClicked(
                        match = dossier.match,
                        clickedChannelName = clickedChannel,
                        onAutoPlaySingleStream = onStreamClick
                    )
                },
                onRefreshLineups = { mainViewModel.refreshActiveMatchDossier() }
            )
        }
    }

    // =========================================================================
    // 4. Smart Live Hub Channel Lookup / Playlist Catalog Matcher Sheet/Drawer
    // =========================================================================
    beinMatcherState?.let { matcherState ->
        if (activeEdition == SetPlayEdition.TV) {
            TvKickoffStreamPicker(
                state = matcherState,
                activePlaylist = activePlaylist,
                onPlayStreamOnce = { stream ->
                    mainViewModel.playStreamFromMatcherOnce(
                        stream = stream,
                        onPlayStream = onStreamClick
                    )
                },
                onSaveAndPlayCatalogStream = { stream ->
                    mainViewModel.pinToFavoritesAndPlayStream(
                        stream = stream,
                        onPlayStream = onStreamClick
                    )
                },
                onSelectMenaChannelOption = { channelLabel ->
                    mainViewModel.selectMenaChannelOptionInMatcher(
                        channelLabel = channelLabel,
                        onAutoPlaySingleStream = onStreamClick
                    )
                },
                onRetryLookup = {
                    mainViewModel.retryBeinChannelLookup(
                        onAutoPlaySingleStream = onStreamClick
                    )
                },
                onConnectPlaylist = {
                    mainViewModel.dismissBeinChannelMatcher()
                    onNavigateScreen(AppScreen.PLAYLISTS)
                },
                onOpenFavoritesScreen = {
                    mainViewModel.dismissBeinChannelMatcher()
                    onNavigateScreen(AppScreen.FAVORITES)
                },
                onDismiss = { mainViewModel.dismissBeinChannelMatcher() },
                restoreFocusRequester = null
            )
        } else {
            PhoneKickoffStreamPicker(
                state = matcherState,
                activePlaylist = activePlaylist,
                onPlayStreamOnce = { stream ->
                    mainViewModel.playStreamFromMatcherOnce(
                        stream = stream,
                        onPlayStream = onStreamClick
                    )
                },
                onSaveAndPlayCatalogStream = { stream ->
                    mainViewModel.pinToFavoritesAndPlayStream(
                        stream = stream,
                        onPlayStream = onStreamClick
                    )
                },
                onSelectMenaChannelOption = { channelLabel ->
                    mainViewModel.selectMenaChannelOptionInMatcher(
                        channelLabel = channelLabel,
                        onAutoPlaySingleStream = onStreamClick
                    )
                },
                onRetryLookup = {
                    mainViewModel.retryBeinChannelLookup(
                        onAutoPlaySingleStream = onStreamClick
                    )
                },
                onConnectPlaylist = {
                    mainViewModel.dismissBeinChannelMatcher()
                    onNavigateScreen(AppScreen.PLAYLISTS)
                },
                onOpenFavoritesScreen = {
                    mainViewModel.dismissBeinChannelMatcher()
                    onNavigateScreen(AppScreen.FAVORITES)
                },
                onDismiss = { mainViewModel.dismissBeinChannelMatcher() }
            )
        }
    }

    // =========================================================================
    // 5. On-Demand Date Selector Modal (7-Day Forward Matchday Agenda)
    // =========================================================================
    if (showDateSelectorModal) {
        KickoffDateSelectorModal(
            activeEdition = activeEdition,
            selectedDay = selectedMatchDay,
            selectedCountryZone = selectedCountryZone,
            matchesByDay = matchesByDay,
            liveMatchesCount = liveMatchesCount,
            onSelectDay = { chosenDay ->
                mainViewModel.selectMatchDay(chosenDay)
                showDateSelectorModal = false
            },
            onDismiss = { showDateSelectorModal = false }
        )
    }

    // =========================================================================
    // 6. On-Demand Competitions Selector Modal (Active Today vs Other Leagues)
    // =========================================================================
    if (showCompetitionsSelectorModal) {
        KickoffCompetitionsSelectorModal(
            activeEdition = activeEdition,
            selectedMatchDay = selectedMatchDay,
            selectedFilter = selectedTournamentFilter,
            activeDayMatches = activeDayMatches,
            favoriteTeamsCount = favoriteTeams.size,
            liveMatchesCount = activeDayMatches.count { it.status == MatchStatus.LIVE || it.status == MatchStatus.HALFTIME },
            tournamentPreferences = tournamentPreferences,
            onSelectFilter = { filterId ->
                mainViewModel.selectTournamentFilter(filterId)
                showCompetitionsSelectorModal = false
            },
            onOpenManageLeagues = {
                showCompetitionsSelectorModal = false
                mainViewModel.openKickoffSettingsCenter(0)
            },
            onDismiss = { showCompetitionsSelectorModal = false }
        )
    }
}

private fun isMatchForFavoriteTeams(
    match: FootballMatch,
    favorites: List<FavoriteTeamEntity>
): Boolean {
    return favorites.any { fav ->
        fav.teamId.equals(match.homeTeamId, ignoreCase = true) ||
            fav.teamId.equals(match.awayTeamId, ignoreCase = true) ||
            fav.teamName.equals(match.homeTeamName, ignoreCase = true) ||
            fav.teamName.equals(match.awayTeamName, ignoreCase = true) ||
            match.homeTeamName.contains(fav.teamName, ignoreCase = true) ||
            match.awayTeamName.contains(fav.teamName, ignoreCase = true)
    }
}

private fun resolveMenaBroadcasterColors(channelLabel: String): Triple<Color, Color, Color> {
    val style = resolveBroadcastProviderBadgeStyle(channelLabel)
    return Triple(style.surfaceColor, style.borderColor, style.textColor)
}

@Composable
private fun SyncBanner(syncProgress: SyncProgress) {
    AnimatedVisibility(visible = syncProgress.isSyncing) {
        Surface(
            color = KickoffTurfSurface,
            border = BorderStroke(1.dp, KickoffPitchEmerald.copy(alpha = 0.6f)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = syncProgress.phase.ifBlank { "Syncing Xtream catalog..." },
                        color = KickoffFloodlightWhite,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (syncProgress.itemsProcessed > 0) {
                        Text(
                            text = "${syncProgress.itemsProcessed} items",
                            color = KickoffPitchEmerald,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = KickoffPitchEmerald,
                    trackColor = KickoffGlassWell
                )
            }
        }
    }
}

@Composable
internal fun KickoffLiveGoalAlertBanner(
    alert: LiveGoalAlertEvent,
    onOpenDossier: () -> Unit,
    onDismiss: () -> Unit,
    isTv: Boolean = false
) {
    Surface(
        color = KickoffStadiumForest,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.4.dp, KickoffFloodlightVolt),
        shadowElevation = 8.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .testTag("kickoff_live_goal_alert_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val contentModifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(10.dp))
                .let { base ->
                    if (isTv) {
                        base.tvFocusableAction(
                            accentColor = KickoffFloodlightVolt,
                            shape = RoundedCornerShape(10.dp),
                            onClick = onOpenDossier
                        )
                    } else {
                        base.clickable(onClick = onOpenDossier)
                    }
                }
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .testTag("kickoff_live_goal_alert_content")

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = contentModifier
            ) {
                KickoffMatchGoalBallIcon(
                    modifier = Modifier.size(20.dp),
                    tint = KickoffFloodlightVolt,
                    accentColor = KickoffPitchEmerald
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "GOAL! • ${alert.match.tournamentName.uppercase()}",
                        color = KickoffFloodlightVolt,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.6.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${alert.homeTeamName} ${alert.homeScore} - ${alert.awayScore} ${alert.awayTeamName}",
                        color = KickoffFloodlightWhite,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isTv) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(48.dp)
                        .tvFocusableControl(
                            accentColor = KickoffFloodlightVolt,
                            shape = CircleShape,
                            onClick = onDismiss
                        )
                        .testTag("kickoff_live_goal_alert_dismiss_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Dismiss Goal Alert",
                        tint = KickoffMistSilver,
                        modifier = Modifier.size(18.dp)
                    )
                }
            } else {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("kickoff_live_goal_alert_dismiss_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Dismiss Goal Alert",
                        tint = KickoffMistSilver,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

internal val CANONICAL_TOURNAMENT_ORDER = listOf(
    "uefa_cl",
    "uefa_el",
    "premier_league",
    "laliga",
    "serie_a",
    "bundesliga",
    "ligue_1",
    "caf_cl",
    "caf_confed",
    "botola_pro",
    "saudi_pro",
    "intl_official",
    "intl_friendly"
)

internal fun getTournamentCanonicalPriority(tournamentId: String, fallbackSortOrder: Int = 99): Int {
    val idx = CANONICAL_TOURNAMENT_ORDER.indexOf(tournamentId)
    return if (idx >= 0) idx + 1 else fallbackSortOrder + 20
}

internal fun parseKickoffTimeToMinutes(kickoffTimeFormatted: String): Int {
    val cleaned = kickoffTimeFormatted.trim()
    val parts = cleaned.split(":")
    if (parts.size >= 2) {
        val hours = parts[0].filter { it.isDigit() }.toIntOrNull()
        val minutes = parts[1].take(2).filter { it.isDigit() }.toIntOrNull()
        if (hours != null && minutes != null) {
            return hours * 60 + minutes
        }
    }
    return 24 * 60
}

internal fun getMatchStatusPriority(status: MatchStatus): Int {
    return when (status) {
        MatchStatus.LIVE, MatchStatus.HALFTIME -> 0
        MatchStatus.UPCOMING -> 1
        MatchStatus.FINISHED -> 2
        MatchStatus.POSTPONED, MatchStatus.CANCELLED, MatchStatus.SUSPENDED -> 3
    }
}

internal data class ChronologicalTournamentSection(
    val sectionKey: String,
    val tournamentId: String,
    val isLiveBucket: Boolean,
    val matches: List<FootballMatch>
)

internal fun buildChronologicalTournamentSections(
    sortedMatches: List<FootballMatch>
): List<ChronologicalTournamentSection> {
    if (sortedMatches.isEmpty()) return emptyList()
    val sections = mutableListOf<ChronologicalTournamentSection>()
    var currentTournamentId = ""
    var currentIsLive = false
    var currentBucket = mutableListOf<FootballMatch>()
    var blockIndex = 0

    for (match in sortedMatches) {
        val isLive = match.status == MatchStatus.LIVE || match.status == MatchStatus.HALFTIME
        if (currentBucket.isEmpty()) {
            currentTournamentId = match.tournamentId
            currentIsLive = isLive
            currentBucket.add(match)
        } else if (currentTournamentId == match.tournamentId && currentIsLive == isLive) {
            currentBucket.add(match)
        } else {
            sections.add(
                ChronologicalTournamentSection(
                    sectionKey = "${currentTournamentId}_${if (currentIsLive) "live" else "sched"}_$blockIndex",
                    tournamentId = currentTournamentId,
                    isLiveBucket = currentIsLive,
                    matches = currentBucket.toList()
                )
            )
            blockIndex++
            currentTournamentId = match.tournamentId
            currentIsLive = isLive
            currentBucket = mutableListOf(match)
        }
    }
    if (currentBucket.isNotEmpty()) {
        sections.add(
            ChronologicalTournamentSection(
                sectionKey = "${currentTournamentId}_${if (currentIsLive) "live" else "sched"}_$blockIndex",
                tournamentId = currentTournamentId,
                isLiveBucket = currentIsLive,
                matches = currentBucket.toList()
            )
        )
    }
    return sections
}

/**
 * Groups matches by `tournamentId` so each competition appears at most ONCE on screen,
 * eliminating duplicate/fragmented headers on the same matchday while sorting matches
 * chronologically within each competition and sorting competitions by pinned -> live -> canonical order.
 */
internal fun buildUnifiedTournamentSections(
    matches: List<FootballMatch>,
    enabledTournamentMap: Map<String, TournamentPreferenceEntity> = emptyMap()
): List<ChronologicalTournamentSection> {
    if (matches.isEmpty()) return emptyList()

    val grouped = matches.groupBy { it.tournamentId }.map { (tournamentId, compMatches) ->
        val sortedCompMatches = compMatches.sortedWith(
            compareBy<FootballMatch> { getMatchStatusPriority(it.status) }
                .thenBy { parseKickoffTimeToMinutes(it.kickoffTimeFormatted) }
                .thenBy { it.matchId }
        )
        val hasLive = sortedCompMatches.any { it.status == MatchStatus.LIVE || it.status == MatchStatus.HALFTIME }
        ChronologicalTournamentSection(
            sectionKey = "unified_${tournamentId}",
            tournamentId = tournamentId,
            isLiveBucket = hasLive,
            matches = sortedCompMatches
        )
    }

    return grouped.sortedWith(
        compareBy<ChronologicalTournamentSection> { section ->
            !(enabledTournamentMap[section.tournamentId]?.isPinned == true)
        }.thenBy { section ->
            !section.isLiveBucket
        }.thenBy { section ->
            getTournamentCanonicalPriority(
                section.tournamentId,
                enabledTournamentMap[section.tournamentId]?.sortOrder ?: 99
            )
        }
    )
}

/**
 * Integrated Single-Row Matchday Command Bar (`KickOffArenaHeaderCard`):
 * - Uses Floodlight Noir & Pitch Emerald (`KickoffTurfSurface`, `KickoffPitchEmerald`, `KickoffLiveCrimson`).
 * - Left: 1-Tap Country Zone & Clock Mode pill (`🇲🇦 MAR • GMT+1`).
 * - Center: Interactive Live Filter Pill (`● X LIVE`) + compact fixture slate counter.
 * - Right: Quick `"↩ Today"` jump pill (when on another day), Intelligent `"Hub"` Status Beacon, and Refresh button.
 */
@Composable
private fun KickOffArenaHeaderCard(
    activeEdition: SetPlayEdition = SetPlayEdition.PHONE,
    selectedCountryZone: UserCountryZone = UserZoneRegistry.defaultCountryZone,
    selectedSeasonTimeMode: SeasonTimeMode = SeasonTimeMode.AUTO,
    manualTimeOffsetMinutes: Int = 0,
    selectedMatchDay: MatchDayTab = MatchDayTab.TODAY,
    selectedTournamentFilter: String = "ALL",
    activeDayMatches: List<FootballMatch> = emptyList(),
    totalVisibleMatchesCount: Int = 0,
    activeLeaguesInSlate: Int = 0,
    favoriteTeamsCount: Int = 0,
    liveMatchesCount: Int = 0,
    isLoadingMatches: Boolean = false,
    liveScoreSyncState: LiveScoreSyncState = LiveScoreSyncState(),
    sourceAlertMessage: String? = null,
    unhealthySourcesCount: Int = 0,
    onRefreshMatches: () -> Unit,
    onOpenCountryZoneModal: () -> Unit = {},
    onOpenCustomizeModal: () -> Unit = {},
    onOpenSourcesHub: () -> Unit = onOpenCustomizeModal,
    onToggleLiveFilter: () -> Unit = {},
    onSelectMatchDay: (MatchDayTab) -> Unit = {},
    onOpenDateSelectorModal: () -> Unit = {},
    onOpenCompetitionsSelectorModal: () -> Unit = {},
    sortByKickoffTime: Boolean = false,
    onToggleSortMode: () -> Unit = {}
) {
    val isLiveFilterActive = selectedTournamentFilter == "LIVE"
    val isTv = activeEdition == SetPlayEdition.TV
    val headerReferenceEpochMs = remember(activeDayMatches, selectedMatchDay) {
        activeDayMatches.firstOrNull { it.kickoffEpochMs > 0L }?.kickoffEpochMs
            ?: (System.currentTimeMillis() + selectedMatchDay.dayOffset * 86_400_000L)
    }
    val utcBadge = remember(selectedCountryZone, manualTimeOffsetMinutes, headerReferenceEpochMs) {
        selectedCountryZone.getUtcOffsetBadge(
            epochMs = headerReferenceEpochMs,
            manualOffsetMinutes = manualTimeOffsetMinutes
        )
    }

    val activeTournamentCatalogItem = remember(selectedTournamentFilter) {
        FootballRepository.ALL_TOURNAMENTS.firstOrNull { it.tournamentId == selectedTournamentFilter }
    }
    val compAccent = if (activeTournamentCatalogItem != null) {
        resolveCompetitionAccentColor(activeTournamentCatalogItem.tournamentId)
    } else {
        KickoffPitchEmerald
    }

    val commandBarContent: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isTv) {
                        Modifier
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        KickoffTurfSurface,
                                        KickoffCanopyElevated,
                                        KickoffTurfSurface
                                    )
                                )
                            )
                            .padding(horizontal = 8.dp)
                    } else {
                        Modifier
                    }
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left (Weighted 1f): Prominent Competition Blade Trigger (`kickoff_competitions_selector_btn`)
            val controlHeight = 40.dp
            val controlCorner = RoundedCornerShape(11.dp)
            Surface(
                color = KickoffCanopyElevated,
                shape = controlCorner,
                border = BorderStroke(
                    0.9.dp,
                    if (selectedTournamentFilter != "ALL") compAccent else KickoffPitchEmerald.copy(alpha = 0.65f)
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(controlHeight)
                    .widthIn(min = if (isTv) 165.dp else 130.dp, max = if (isTv) 280.dp else 230.dp)
                    .clip(controlCorner)
                    .tvFocusableControl(
                        accentColor = KickoffFloodlightVolt,
                        shape = controlCorner,
                        onClick = onOpenCompetitionsSelectorModal
                    )
                    .testTag("kickoff_competitions_selector_btn")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        when {
                            activeTournamentCatalogItem != null -> {
                                TournamentLogoMedallion(
                                    tournamentId = activeTournamentCatalogItem.tournamentId,
                                    tournamentName = activeTournamentCatalogItem.name,
                                    isSelected = true,
                                    accentColor = compAccent,
                                    sizeDp = 20
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "${activeTournamentCatalogItem.name} ($totalVisibleMatchesCount)",
                                    color = KickoffFloodlightWhite,
                                    fontSize = resolveKickoffTextSp(isTv, 11f).sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            selectedTournamentFilter == "MY_TEAMS" -> {
                                Text(
                                    text = "★ My Teams ($favoriteTeamsCount)",
                                    color = KickoffTrophyGold,
                                    fontSize = resolveKickoffTextSp(isTv, 11f).sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            else -> {
                                KickoffLeagueShieldSelectorIcon(
                                    modifier = Modifier.size(if (isTv) 16.dp else 14.5.dp),
                                    tint = KickoffPitchEmerald
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "All Competitions ($totalVisibleMatchesCount)",
                                    color = KickoffFloodlightWhite,
                                    fontSize = resolveKickoffTextSp(isTv, 11f).sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Icon(
                        imageVector = Icons.Default.ExpandMore,
                        contentDescription = "Select Competition",
                        tint = KickoffFloodlightVolt,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(7.dp))

            // Right Cluster: 1. Context-Aware Live Pill + 2. League/Time Sort Toggle + 3. Subtle Region Chip + 4. TV-Only Refresh Button
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // 1. Context-Aware Live Pulse Filter Pill (`kickoff_live_filter_btn`) — jumps to TODAY + LIVE from any day
                if (liveMatchesCount > 0 || isLiveFilterActive) {
                    Surface(
                        color = if (isLiveFilterActive) KickoffLiveCrimson else KickoffLiveCrimson.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(0.85.dp, KickoffLiveCrimson),
                        modifier = Modifier
                            .height(controlHeight)
                            .clip(RoundedCornerShape(50))
                            .tvFocusableControl(
                                accentColor = KickoffFloodlightVolt,
                                shape = RoundedCornerShape(50),
                                onClick = onToggleLiveFilter
                            )
                            .testTag("kickoff_live_filter_btn")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(horizontal = 9.dp)
                        ) {
                            KickoffLiveBroadcastBeaconIcon(
                                modifier = Modifier.size(10.dp),
                                color = if (isLiveFilterActive) KickoffFloodlightWhite else KickoffLiveCrimson
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "$liveMatchesCount LIVE",
                                color = KickoffFloodlightWhite,
                                fontSize = resolveKickoffTextSp(isTv, 9.5f, isBadge = true).sp,
                                fontWeight = FontWeight.ExtraBold,
                                style = TabularNumeralTextStyle,
                                maxLines = 1
                            )
                        }
                    }
                }

                // 2. League / Time Sort Toggle (`kickoff_sort_mode_btn`)
                Surface(
                    color = if (sortByKickoffTime) KickoffCanopyElevated else KickoffGlassWell.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(
                        0.8.dp,
                        if (sortByKickoffTime) KickoffFloodlightVolt else KickoffEmeraldBorder
                    ),
                    modifier = Modifier
                        .height(controlHeight)
                        .clip(RoundedCornerShape(50))
                        .tvFocusableControl(
                            accentColor = KickoffFloodlightVolt,
                            shape = RoundedCornerShape(50),
                            onClick = onToggleSortMode
                        )
                        .testTag("kickoff_sort_mode_btn")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(horizontal = 8.dp)
                    ) {
                        Text(
                            text = if (sortByKickoffTime) "⏱ Time" else "≡ League",
                            color = if (sortByKickoffTime) KickoffFloodlightVolt else KickoffFloodlightWhite,
                            fontSize = resolveKickoffTextSp(isTv, 9f, isBadge = true).sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }

                // 3. Quiet Region & Offset Chip (`customize_teams_tournaments_btn`)
                Surface(
                    color = KickoffTurfSurface.copy(alpha = 0.75f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(0.7.dp, KickoffEmeraldBorder),
                    modifier = Modifier
                        .height(controlHeight)
                        .clip(RoundedCornerShape(50))
                        .tvFocusableControl(
                            accentColor = KickoffFloodlightVolt,
                            shape = RoundedCornerShape(50),
                            onClick = onOpenCountryZoneModal
                        )
                        .testTag("customize_teams_tournaments_btn")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(horizontal = 8.dp)
                    ) {
                        Text(
                            text = "${selectedCountryZone.flagEmoji} $utcBadge",
                            color = KickoffMistSilver,
                            fontSize = resolveKickoffTextSp(isTv, 9f, isBadge = true).sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }

                // 4. Circular Refresh Button (`refresh_matches_btn`) — TV only (Mobile uses native PullToRefreshBox)
                if (isTv) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(controlHeight)
                            .clip(CircleShape)
                            .background(KickoffGlassWell)
                            .border(0.8.dp, KickoffEmeraldBorder, CircleShape)
                            .tvFocusableControl(
                                accentColor = KickoffFloodlightVolt,
                                shape = CircleShape,
                                onClick = onRefreshMatches
                            )
                            .testTag("refresh_matches_btn")
                    ) {
                        if (isLoadingMatches || liveScoreSyncState.isSyncingDelta) {
                            CircularProgressIndicator(
                                color = KickoffPitchEmerald,
                                strokeWidth = 1.8.dp,
                                modifier = Modifier.size(12.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh Matches",
                                tint = KickoffFloodlightWhite,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (isTv) {
        Surface(
            color = KickoffTurfSurface,
            shape = RoundedCornerShape(11.dp),
            border = BorderStroke(
                width = 0.85.dp,
                color = if (liveMatchesCount > 0 && selectedMatchDay == MatchDayTab.TODAY) {
                    KickoffLiveCrimson.copy(alpha = 0.45f)
                } else {
                    KickoffEmeraldBorder
                }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 3.dp)
                .height(48.dp)
                .testTag("match_center_hero_card")
        ) {
            commandBarContent()
        }
    } else {
        // Harmonized 40.dp vertical rhythm matching InstantSevenDayDateStrip (40.dp inner bar + 3.dp top/bottom)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .padding(horizontal = 14.dp, vertical = 3.dp)
                .testTag("match_center_hero_card")
        ) {
            commandBarContent()
        }
    }
}

/**
 * Clean Single-Row Mobile Match Days Bar (`InstantSevenDayDateStrip`, `.testTag("five_day_timeline_ribbon")`):
 * Non-scrolling Day Navigator supporting Yesterday + 7 forward days (`MatchDayTab.ALL_NAVIGABLE_DAYS`):
 * - Left `<` stepper button (`kickoff_prev_day_btn`, cleanly dimmed when on `YESTERDAY`).
 * - Center interactive calendar pill (`kickoff_date_selector_btn`, `weight(1f)`) showing Calendar icon,
 *   compact date label (`selectedDay.getCompactNavigatorLabel(tzId)`), independent per-day total match count badge,
 *   and independent per-day crimson live badge (`"● N LIVE"`) ONLY when `dayStats.liveCount > 0` for that day.
 * - Right `>` stepper button (`kickoff_next_day_btn`, cleanly dimmed when on `DAY_PLUS_6`).
 * - Zero "Today" direct shortcut button so `<` and `>` sit cleanly at the left and right edges with zero layout shift.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InstantSevenDayDateStrip(
    selectedDay: MatchDayTab,
    selectedCountryZone: UserCountryZone = UserZoneRegistry.defaultCountryZone,
    matchesByDay: Map<MatchDayTab, List<FootballMatch>>,
    liveCountToday: Int = 0,
    onSelectDay: (MatchDayTab) -> Unit,
    activeEdition: SetPlayEdition = SetPlayEdition.PHONE,
    onOpenDateSelectorModal: () -> Unit = {},
    onResetToToday: () -> Unit = { onSelectDay(MatchDayTab.TODAY) }
) {
    val isTv = activeEdition == SetPlayEdition.TV
    val allDays = remember { MatchDayTab.ALL_NAVIGABLE_DAYS }
    val currentIndex = remember(selectedDay) {
        allDays.indexOf(selectedDay).takeIf { it >= 0 } ?: allDays.indexOf(MatchDayTab.TODAY)
    }
    val canStepPrev = currentIndex > 0
    val canStepNext = currentIndex < allDays.lastIndex
    val tzId = selectedCountryZone.timeZoneId
    val dayStats = remember(matchesByDay, selectedDay) {
        computePerDayMatchStats(matchesByDay[selectedDay].orEmpty())
    }
    val hasLiveOnDay = dayStats.liveCount > 0

    val pulseAlpha = if (hasLiveOnDay) {
        val infiniteTransition = rememberInfiniteTransition(label = "day_nav_live_pulse")
        val animated by infiniteTransition.animateFloat(
            initialValue = 1f,
            targetValue = 0.28f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "day_nav_live_pulse_alpha"
        )
        animated
    } else {
        1f
    }

    if (isTv) {
        val barHeight = 44.dp
        val stepperWidth = 44.dp
        val controlShape = RoundedCornerShape(11.dp)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight + 6.dp)
                .padding(horizontal = 14.dp, vertical = 3.dp)
                .testTag("five_day_timeline_ribbon"),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left "<" Stepper Button
            Surface(
                color = if (canStepPrev) KickoffTurfSurface else KickoffGlassWell.copy(alpha = 0.45f),
                shape = controlShape,
                border = BorderStroke(
                    width = 0.85.dp,
                    color = if (canStepPrev) KickoffEmeraldBorder else KickoffRowDivider.copy(alpha = 0.4f)
                ),
                modifier = Modifier
                    .width(stepperWidth)
                    .height(barHeight)
                    .alpha(if (canStepPrev) 1f else 0.35f)
                    .clip(controlShape)
                    .then(
                        if (canStepPrev) {
                            Modifier.tvFocusableControl(
                                accentColor = KickoffFloodlightVolt,
                                shape = controlShape,
                                onClick = { onSelectDay(allDays[currentIndex - 1]) }
                            )
                        } else {
                            Modifier
                        }
                    )
                    .testTag("kickoff_prev_day_btn")
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Previous day",
                        tint = if (canStepPrev) KickoffFloodlightWhite else KickoffSlateMuted,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Center Interactive Calendar Pill (weight 1f)
            Surface(
                color = KickoffCanopyElevated,
                shape = controlShape,
                border = BorderStroke(
                    width = if (hasLiveOnDay) 1.1.dp else 0.9.dp,
                    color = if (hasLiveOnDay) KickoffLiveCrimson.copy(alpha = 0.65f) else KickoffPitchEmerald.copy(alpha = 0.65f)
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(barHeight)
                    .clip(controlShape)
                    .tvFocusableControl(
                        accentColor = KickoffFloodlightVolt,
                        shape = controlShape,
                        onClick = onOpenDateSelectorModal
                    )
                    .testTag("kickoff_date_selector_btn")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    KickoffCalendarSelectorIcon(
                        modifier = Modifier.size(16.dp),
                        tint = KickoffPitchEmerald
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    AnimatedContent(
                        targetState = selectedDay,
                        transitionSpec = {
                            val direction = if (targetState.dayOffset >= initialState.dayOffset) 1 else -1
                            (fadeIn(tween(170)) + slideInHorizontally(tween(190)) { fullWidth -> direction * (fullWidth / 5) })
                                .togetherWith(
                                    fadeOut(tween(130)) + slideOutHorizontally(tween(150)) { fullWidth -> -direction * (fullWidth / 5) }
                                )
                        },
                        modifier = Modifier.weight(1f, fill = false),
                        label = "day_navigator_label_transition"
                    ) { animatedDay ->
                        val animatedLabel = remember(animatedDay, tzId) {
                            animatedDay.getCompactNavigatorLabel(tzId)
                        }
                        Text(
                            text = animatedLabel,
                            color = KickoffFloodlightWhite,
                            fontSize = resolveKickoffTextSp(true, 12.5f).sp,
                            fontWeight = FontWeight.ExtraBold,
                            style = TabularNumeralTextStyle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("kickoff_navigator_date_label")
                        )
                    }
                    if (dayStats.totalCount > 0) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = KickoffPitchEmerald.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(0.6.dp, KickoffPitchEmerald.copy(alpha = 0.45f)),
                            modifier = Modifier.testTag("kickoff_day_total_count_badge")
                        ) {
                            Text(
                                text = "${dayStats.totalCount}",
                                color = KickoffFloodlightVolt,
                                fontSize = resolveKickoffTextSp(true, 9.5f, isBadge = true).sp,
                                fontWeight = FontWeight.ExtraBold,
                                style = TabularNumeralTextStyle,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                            )
                        }
                    }
                    if (hasLiveOnDay) {
                        Spacer(modifier = Modifier.width(5.dp))
                        Surface(
                            color = KickoffLiveCrimson.copy(alpha = 0.20f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(0.75.dp, KickoffLiveCrimson.copy(alpha = pulseAlpha)),
                            modifier = Modifier.testTag("kickoff_day_live_count_badge")
                        ) {
                            Text(
                                text = "● ${dayStats.liveCount} LIVE",
                                color = KickoffFloodlightWhite,
                                fontSize = resolveKickoffTextSp(true, 9.0f, isBadge = true).sp,
                                fontWeight = FontWeight.ExtraBold,
                                style = TabularNumeralTextStyle,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                            )
                        }
                    }
                }
            }

            // Right ">" Stepper Button
            Surface(
                color = if (canStepNext) KickoffTurfSurface else KickoffGlassWell.copy(alpha = 0.45f),
                shape = controlShape,
                border = BorderStroke(
                    width = 0.85.dp,
                    color = if (canStepNext) KickoffEmeraldBorder else KickoffRowDivider.copy(alpha = 0.4f)
                ),
                modifier = Modifier
                    .width(stepperWidth)
                    .height(barHeight)
                    .alpha(if (canStepNext) 1f else 0.35f)
                    .clip(controlShape)
                    .then(
                        if (canStepNext) {
                            Modifier.tvFocusableControl(
                                accentColor = KickoffFloodlightVolt,
                                shape = controlShape,
                                onClick = { onSelectDay(allDays[currentIndex + 1]) }
                            )
                        } else {
                            Modifier
                        }
                    )
                    .testTag("kickoff_next_day_btn")
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Next day",
                        tint = if (canStepNext) KickoffFloodlightWhite else KickoffSlateMuted,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
        return
    }

    // PHONE: Adaptive restrained dark-glass date navigator with >=48dp touch targets & responsive reflow
    val controlShape = RoundedCornerShape(14.dp)
    val fontScale = LocalDensity.current.fontScale

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .testTag("five_day_timeline_ribbon")
    ) {
        val isCompactOrScaled = maxWidth < 360.dp || fontScale >= 1.3f

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Start "<" Stepper Control (>=48dp touch target)
            Surface(
                color = if (canStepPrev) KickoffTurfSurface else KickoffPitchBlack.copy(alpha = 0.55f),
                shape = controlShape,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (canStepPrev) KickoffEmeraldBorder.copy(alpha = 0.78f) else KickoffRowDivider.copy(alpha = 0.32f)
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .widthIn(min = 48.dp)
                    .heightIn(min = 48.dp)
                    .alpha(if (canStepPrev) 1f else 0.38f)
                    .clip(controlShape)
                    .then(
                        if (canStepPrev) {
                            Modifier.clickable { onSelectDay(allDays[currentIndex - 1]) }
                        } else {
                            Modifier
                        }
                    )
                    .testTag("kickoff_prev_day_btn")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Previous day",
                        tint = if (canStepPrev) KickoffFloodlightWhite else KickoffSlateMuted,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Center Interactive Calendar Selector (>=48dp touch target, adaptive height)
            Surface(
                color = KickoffTurfSurface,
                shape = controlShape,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (hasLiveOnDay) KickoffLiveCrimson.copy(alpha = 0.50f) else KickoffEmeraldBorder.copy(alpha = 0.82f)
                ),
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 48.dp)
                    .clip(controlShape)
                    .clickable { onOpenDateSelectorModal() }
                    .testTag("kickoff_date_selector_btn")
            ) {
                val renderTotalBadge: @Composable () -> Unit = {
                    if (dayStats.totalCount > 0) {
                        Surface(
                            color = KickoffGlassWell.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(0.7.dp, KickoffEmeraldBorder.copy(alpha = 0.55f)),
                            modifier = Modifier.testTag("kickoff_day_total_count_badge")
                        ) {
                            Text(
                                text = "${dayStats.totalCount}",
                                color = KickoffMistSilver,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                style = TabularNumeralTextStyle,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                val renderLiveBadge: @Composable () -> Unit = {
                    if (hasLiveOnDay) {
                        Surface(
                            color = KickoffLiveCrimson.copy(alpha = 0.20f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(0.8.dp, KickoffLiveCrimson.copy(alpha = pulseAlpha)),
                            modifier = Modifier.testTag("kickoff_day_live_count_badge")
                        ) {
                            Text(
                                text = "● ${dayStats.liveCount} LIVE",
                                color = KickoffFloodlightWhite,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                style = TabularNumeralTextStyle,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                if (isCompactOrScaled) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            KickoffCalendarSelectorIcon(
                                modifier = Modifier.size(15.dp),
                                tint = KickoffMistSilver
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            AnimatedContent(
                                targetState = selectedDay,
                                transitionSpec = {
                                    val direction = if (targetState.dayOffset >= initialState.dayOffset) 1 else -1
                                    (fadeIn(tween(170)) + slideInHorizontally(tween(190)) { fullWidth -> direction * (fullWidth / 5) })
                                        .togetherWith(
                                            fadeOut(tween(130)) + slideOutHorizontally(tween(150)) { fullWidth -> -direction * (fullWidth / 5) }
                                        )
                                },
                                modifier = Modifier.weight(1f, fill = false),
                                label = "day_navigator_label_transition_compact"
                            ) { animatedDay ->
                                val animatedLabel = remember(animatedDay, tzId) {
                                    animatedDay.getCompactNavigatorLabel(tzId)
                                }
                                Text(
                                    text = animatedLabel,
                                    color = KickoffFloodlightWhite,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    style = TabularNumeralTextStyle,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("kickoff_navigator_date_label")
                                )
                            }
                        }
                        if (dayStats.totalCount > 0 || hasLiveOnDay) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                renderTotalBadge()
                                renderLiveBadge()
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        KickoffCalendarSelectorIcon(
                            modifier = Modifier.size(15.dp),
                            tint = KickoffMistSilver
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        AnimatedContent(
                            targetState = selectedDay,
                            transitionSpec = {
                                val direction = if (targetState.dayOffset >= initialState.dayOffset) 1 else -1
                                (fadeIn(tween(170)) + slideInHorizontally(tween(190)) { fullWidth -> direction * (fullWidth / 5) })
                                    .togetherWith(
                                        fadeOut(tween(130)) + slideOutHorizontally(tween(150)) { fullWidth -> -direction * (fullWidth / 5) }
                                    )
                            },
                            modifier = Modifier.weight(1f, fill = false),
                            label = "day_navigator_label_transition_phone"
                        ) { animatedDay ->
                            val animatedLabel = remember(animatedDay, tzId) {
                                animatedDay.getCompactNavigatorLabel(tzId)
                            }
                            Text(
                                text = animatedLabel,
                                color = KickoffFloodlightWhite,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                style = TabularNumeralTextStyle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("kickoff_navigator_date_label")
                            )
                        }
                        if (dayStats.totalCount > 0) {
                            Spacer(modifier = Modifier.width(7.dp))
                            renderTotalBadge()
                        }
                        if (hasLiveOnDay) {
                            Spacer(modifier = Modifier.width(6.dp))
                            renderLiveBadge()
                        }
                    }
                }
            }

            // End ">" Stepper Control (>=48dp touch target)
            Surface(
                color = if (canStepNext) KickoffTurfSurface else KickoffPitchBlack.copy(alpha = 0.55f),
                shape = controlShape,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (canStepNext) KickoffEmeraldBorder.copy(alpha = 0.78f) else KickoffRowDivider.copy(alpha = 0.32f)
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .widthIn(min = 48.dp)
                    .heightIn(min = 48.dp)
                    .alpha(if (canStepNext) 1f else 0.38f)
                    .clip(controlShape)
                    .then(
                        if (canStepNext) {
                            Modifier.clickable { onSelectDay(allDays[currentIndex + 1]) }
                        } else {
                            Modifier
                        }
                    )
                    .testTag("kickoff_next_day_btn")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Next day",
                        tint = if (canStepNext) KickoffFloodlightWhite else KickoffSlateMuted,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

/**
 * Dedicated On-Demand Date Selector Modal (`kickoff_date_selector_modal`):
 * Lists all 8 navigable matchdays (`MatchDayTab.ALL_NAVIGABLE_DAYS`: Yesterday + Today + 6 forward days).
 * - Mobile (`SetPlayEdition.PHONE`): `ModalBottomSheet` titled "Select Matchday" with "Jump to Today" shortcut.
 * - Android TV (`SetPlayEdition.TV`): 10-foot widescreen `Dialog` (`tv_kickoff_date_selector_dialog`) with D-Pad focusable day cards.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KickoffDateSelectorModal(
    activeEdition: SetPlayEdition,
    selectedDay: MatchDayTab,
    selectedCountryZone: UserCountryZone,
    matchesByDay: Map<MatchDayTab, List<FootballMatch>>,
    liveMatchesCount: Int,
    onSelectDay: (MatchDayTab) -> Unit,
    onDismiss: () -> Unit
) {
    val navigableDays = remember { MatchDayTab.ALL_NAVIGABLE_DAYS }
    val tzId = selectedCountryZone.timeZoneId

    val renderAgendaDayCard: @Composable (MatchDayTab, Boolean, Modifier) -> Unit = { day, isTvCard, cardModifier ->
        val isSelected = day == selectedDay
        val isToday = day == MatchDayTab.TODAY
        val dayMatches = matchesByDay[day].orEmpty()
        val dayStats = remember(dayMatches) {
            computePerDayMatchStats(dayMatches)
        }
        val matchCount = dayStats.totalCount
        val activeLeaguesCount = remember(dayMatches) {
            dayMatches.map { it.tournamentId }.distinct().size
        }
        val topTournamentsOnDay = remember(dayMatches) {
            dayMatches
                .map { it.tournamentId to it.tournamentName }
                .distinctBy { it.first }
                .take(3)
        }
        val meaningfulSubtitle = when {
            day == MatchDayTab.YESTERDAY -> if (matchCount > 0) "Yesterday's Results • $activeLeaguesCount Competitions" else "Yesterday's Results"
            isToday -> "Today's Broadcast Slate"
            day == MatchDayTab.TOMORROW -> "Tomorrow's Fixtures"
            matchCount > 0 -> "$activeLeaguesCount Active Competitions"
            else -> "No Scheduled Tier-1 Fixtures"
        }

        Surface(
            color = if (isSelected) KickoffStadiumForest else KickoffTurfSurface,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(
                width = if (isSelected) 1.5.dp else 0.8.dp,
                color = when {
                    isSelected -> KickoffFloodlightVolt
                    dayStats.liveCount > 0 -> KickoffLiveCrimson.copy(alpha = 0.7f)
                    else -> KickoffEmeraldBorder
                }
            ),
            modifier = cardModifier
                .clip(RoundedCornerShape(12.dp))
                .tvFocusableControl(
                    accentColor = KickoffFloodlightVolt,
                    shape = RoundedCornerShape(12.dp),
                    onClick = { onSelectDay(day) }
                )
                .testTag("day_tab_${day.name.lowercase(Locale.ROOT)}")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = if (isTvCard) 12.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = if (isSelected) KickoffFloodlightVolt else KickoffCanopyElevated,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(
                            0.7.dp,
                            if (isSelected) KickoffFloodlightVolt else KickoffPitchEmerald.copy(alpha = 0.6f)
                        )
                    ) {
                        Text(
                            text = day.getShortDayCode(tzId),
                            color = if (isSelected) KickoffPitchBlack else KickoffFloodlightWhite,
                            fontSize = if (isTvCard) 12.sp else 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    Column {
                        Text(
                            text = "${day.getDynamicDateSubtitle(tzId)} • ${day.getWeekdayFullUpper(tzId)}",
                            color = KickoffFloodlightWhite,
                            fontSize = if (isTvCard) 13.sp else 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = meaningfulSubtitle,
                            color = if (isSelected) KickoffFloodlightVolt else KickoffMistSilver,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (dayStats.liveCount > 0) {
                        Surface(
                            color = KickoffLiveCrimson.copy(alpha = 0.20f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(0.8.dp, KickoffLiveCrimson)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                KickoffLiveBroadcastBeaconIcon(
                                    modifier = Modifier.size(9.dp),
                                    color = KickoffLiveCrimson
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "${dayStats.liveCount} LIVE",
                                    color = KickoffFloodlightWhite,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        topTournamentsOnDay.forEach { (tId, tName) ->
                            TournamentLogoMedallion(
                                tournamentId = tId,
                                tournamentName = tName,
                                accentColor = resolveCompetitionAccentColor(tId),
                                sizeDp = 18
                            )
                        }
                    }

                    Surface(
                        color = if (isSelected) KickoffFloodlightVolt else KickoffGlassWell,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(
                            0.7.dp,
                            if (isSelected) KickoffFloodlightVolt else KickoffEmeraldBorder
                        )
                    ) {
                        Text(
                            text = if (day == MatchDayTab.YESTERDAY && dayMatches.isEmpty()) "View" else "${dayStats.totalCount} Matches",
                            color = if (isSelected) KickoffPitchBlack else KickoffFloodlightWhite,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            style = TabularNumeralTextStyle,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }

    if (activeEdition == SetPlayEdition.TV) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                color = KickoffPitchBlack,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("tv_kickoff_date_selector_dialog")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(28.dp)
                        .testTag("kickoff_date_selector_modal"),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            KickoffCalendarSelectorIcon(
                                modifier = Modifier.size(22.dp),
                                tint = KickoffFloodlightVolt
                            )
                            Column {
                                Text(
                                    text = "Select Matchday (Yesterday + 7-Day Schedule)",
                                    color = KickoffFloodlightWhite,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = "${selectedCountryZone.flagEmoji} ${selectedCountryZone.countryName} Timezone (${selectedCountryZone.timeZoneId})",
                                    color = KickoffMistSilver,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (selectedDay != MatchDayTab.TODAY) {
                                Surface(
                                    color = KickoffPitchEmerald,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .tvFocusableControl(
                                            accentColor = KickoffFloodlightVolt,
                                            shape = RoundedCornerShape(50),
                                            onClick = { onSelectDay(MatchDayTab.TODAY) }
                                        )
                                ) {
                                    Text(
                                        text = "↩ Jump to Today",
                                        color = KickoffPitchBlack,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                    )
                                }
                            }
                            Surface(
                                color = KickoffCanopyElevated,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(0.8.dp, KickoffEmeraldBorder),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .tvFocusableControl(
                                        accentColor = KickoffFloodlightVolt,
                                        shape = RoundedCornerShape(50),
                                        onClick = onDismiss
                                    )
                            ) {
                                Text(
                                    text = "Close",
                                    color = KickoffFloodlightWhite,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(navigableDays, key = { "tv_date_modal_${it.name}" }) { day ->
                            renderAgendaDayCard(
                                day,
                                true,
                                Modifier
                                    .fillMaxWidth()
                                    .height(82.dp)
                            )
                        }
                    }
                }
            }
        }
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            containerColor = KickoffPitchBlack
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 8.dp)
                    .testTag("kickoff_date_selector_modal"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        KickoffCalendarSelectorIcon(
                            modifier = Modifier.size(18.dp),
                            tint = KickoffFloodlightVolt
                        )
                        Column {
                            Text(
                                text = "Select Matchday",
                                color = KickoffFloodlightWhite,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "Yesterday + 7-Day Agenda • ${selectedCountryZone.shortIso3}",
                                color = KickoffMistSilver,
                                fontSize = 11.sp
                            )
                        }
                    }

                    if (selectedDay != MatchDayTab.TODAY) {
                        Surface(
                            color = KickoffPitchEmerald.copy(alpha = 0.20f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(0.8.dp, KickoffPitchEmerald),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { onSelectDay(MatchDayTab.TODAY) }
                        ) {
                            Text(
                                text = "↩ Jump to Today",
                                color = KickoffFloodlightVolt,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 480.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(navigableDays, key = { "phone_date_modal_${it.name}" }) { day ->
                        renderAgendaDayCard(
                            day,
                            false,
                            Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}

/**
 * Dedicated On-Demand Competitions Selector Modal (`kickoff_competitions_selector_modal`):
 * - Section A: Competitions with active fixtures on the selected matchday (`matchCount > 0`).
 * - Section B: Collapsible other followed competitions with `0` fixtures today.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KickoffCompetitionsSelectorModal(
    activeEdition: SetPlayEdition,
    selectedMatchDay: MatchDayTab,
    selectedFilter: String,
    activeDayMatches: List<FootballMatch>,
    favoriteTeamsCount: Int,
    liveMatchesCount: Int,
    tournamentPreferences: List<TournamentPreferenceEntity>,
    onSelectFilter: (String) -> Unit,
    onOpenManageLeagues: () -> Unit,
    onDismiss: () -> Unit
) {
    val isTvLayout = activeEdition == SetPlayEdition.TV
    if (!isTvLayout) {
        KickoffCompetitionsMobileBottomSheet(
            selectedMatchDay = selectedMatchDay,
            selectedFilter = selectedFilter,
            activeDayMatches = activeDayMatches,
            favoriteTeamsCount = favoriteTeamsCount,
            tournamentPreferences = tournamentPreferences,
            onSelectFilter = onSelectFilter,
            onOpenManageLeagues = onOpenManageLeagues,
            onDismiss = onDismiss
        )
        return
    }
    val prefMap = remember(tournamentPreferences) {
        tournamentPreferences.associateBy { it.tournamentId }
    }
    val matchCountByTournament = remember(activeDayMatches) {
        activeDayMatches.groupingBy { it.tournamentId }.eachCount()
    }
    val enabledCatalogTournaments = remember(prefMap) {
        FootballRepository.ALL_TOURNAMENTS.filter { item ->
            prefMap[item.tournamentId]?.isEnabled ?: true
        }.sortedWith(
            compareBy<com.example.data.repository.TournamentCatalogItem> { item ->
                !(prefMap[item.tournamentId]?.isPinned == true)
            }.thenBy { it.defaultSortOrder }
        )
    }
    val activeTodayTournaments = remember(enabledCatalogTournaments, matchCountByTournament) {
        enabledCatalogTournaments.filter { (matchCountByTournament[it.tournamentId] ?: 0) > 0 }
    }
    val zeroTodayTournaments = remember(enabledCatalogTournaments, matchCountByTournament) {
        enabledCatalogTournaments.filter { (matchCountByTournament[it.tournamentId] ?: 0) == 0 }
    }
    var showZeroMatchLeagues by remember(activeTodayTournaments.size) {
        mutableStateOf(activeTodayTournaments.isEmpty())
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(KickoffPitchBlack.copy(alpha = 0.68f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .then(
                    if (isTvLayout) {
                        Modifier.testTag("tv_kickoff_competitions_selector_dialog")
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.CenterStart
        ) {
            AnimatedVisibility(
                visible = true,
                enter = slideInHorizontally(initialOffsetX = { -it }) + fadeIn()
            ) {
                Surface(
                    color = Color.Transparent,
                    shape = RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp),
                    border = BorderStroke(1.2.dp, KickoffPitchEmerald.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .then(
                            if (isTvLayout) {
                                Modifier.width(340.dp)
                            } else {
                                Modifier
                                    .fillMaxWidth(0.52f)
                                    .widthIn(min = 215.dp, max = 260.dp)
                            }
                        )
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    KickoffPitchBlack.copy(alpha = 0.94f),
                                    KickoffTurfSurface.copy(alpha = 0.90f)
                                )
                            )
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .testTag("kickoff_competitions_selector_modal")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(
                                horizontal = if (isTvLayout) 16.dp else 12.dp,
                                vertical = 14.dp
                            ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Top Header: Shield icon + "Competitions" title + "${activeTodayTournaments.size} Active" subtitle + compact close ✕ button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                KickoffLeagueShieldSelectorIcon(
                                    modifier = Modifier.size(if (isTvLayout) 20.dp else 17.dp),
                                    tint = KickoffFloodlightVolt
                                )
                                Column {
                                    Text(
                                        text = "Competitions",
                                        color = KickoffFloodlightWhite,
                                        fontSize = if (isTvLayout) 16.sp else 14.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "${activeTodayTournaments.size} Active",
                                        color = KickoffMistSilver,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }

                            Surface(
                                color = KickoffCanopyElevated,
                                shape = CircleShape,
                                border = BorderStroke(0.8.dp, KickoffEmeraldBorder),
                                modifier = Modifier
                                    .size(if (isTvLayout) 32.dp else 28.dp)
                                    .clip(CircleShape)
                                    .tvFocusableControl(
                                        accentColor = KickoffFloodlightVolt,
                                        shape = CircleShape,
                                        onClick = onDismiss
                                    )
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "✕",
                                        color = KickoffFloodlightWhite,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }

                        // Quick Filter Row: All Matches | ★ My Teams
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val isAllSelected = selectedFilter == "ALL"
                            Surface(
                                color = if (isAllSelected) KickoffPitchEmerald else KickoffTurfSurface,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(
                                    if (isAllSelected) 1.2.dp else 0.8.dp,
                                    if (isAllSelected) KickoffFloodlightVolt else KickoffEmeraldBorder
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .tvFocusableControl(
                                        accentColor = KickoffFloodlightVolt,
                                        shape = RoundedCornerShape(10.dp),
                                        onClick = { onSelectFilter("ALL") }
                                    )
                                    .testTag("filter_chip_all")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 8.dp)
                                ) {
                                    Text(
                                        text = "All Matches (${activeDayMatches.size})",
                                        color = if (isAllSelected) KickoffPitchBlack else KickoffFloodlightWhite,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            val isMyTeamsSelected = selectedFilter == "MY_TEAMS"
                            Surface(
                                color = if (isMyTeamsSelected) KickoffTrophyGold else KickoffTurfSurface,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(
                                    if (isMyTeamsSelected) 1.2.dp else 0.8.dp,
                                    if (isMyTeamsSelected) KickoffFloodlightVolt else KickoffTrophyGold.copy(alpha = 0.65f)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .tvFocusableControl(
                                        accentColor = KickoffFloodlightVolt,
                                        shape = RoundedCornerShape(10.dp),
                                        onClick = { onSelectFilter("MY_TEAMS") }
                                    )
                                    .testTag("filter_chip_my_teams")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 6.dp)
                                ) {
                                    Text(
                                        text = "★ My Teams ($favoriteTeamsCount)",
                                        color = if (isMyTeamsSelected) KickoffPitchBlack else KickoffTrophyGold,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        // Scrollable Vertical Competition List
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (activeTodayTournaments.isNotEmpty()) {
                                item(key = "active_today_section_header") {
                                    val playingDayHeader = when (selectedMatchDay) {
                                        MatchDayTab.TODAY -> "PLAYING TODAY"
                                        MatchDayTab.TOMORROW -> "PLAYING TOMORROW"
                                        else -> {
                                            val dayNum = selectedMatchDay.getDynamicDateSubtitle().takeWhile { it.isDigit() }
                                            "PLAYING ${selectedMatchDay.getShortDayCode().uppercase(Locale.ROOT)} $dayNum".trim()
                                        }
                                    }
                                    Text(
                                        text = playingDayHeader,
                                        color = KickoffFloodlightVolt,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 0.6.sp,
                                        modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                                    )
                                }

                                items(
                                    items = activeTodayTournaments,
                                    key = { "active_blade_comp_${it.tournamentId}" }
                                ) { tournament ->
                                    val count = matchCountByTournament[tournament.tournamentId] ?: 0
                                    val isSelected = selectedFilter == tournament.tournamentId
                                    val compAccent = resolveCompetitionAccentColor(tournament.tournamentId)
                                    val compMatches = activeDayMatches.filter { it.tournamentId == tournament.tournamentId }
                                    val compLiveCount = compMatches.count {
                                        it.status == MatchStatus.LIVE || it.status == MatchStatus.HALFTIME
                                    }
                                    val nextUpcomingTime = compMatches
                                        .filter { it.status == MatchStatus.UPCOMING }
                                        .minByOrNull { parseKickoffTimeToMinutes(it.kickoffTimeFormatted) }
                                        ?.kickoffTimeFormatted
                                    val (subtitleText, subtitleColor) = when {
                                        compLiveCount > 0 ->
                                            "● $compLiveCount LIVE • ${tournament.countryOrRegion}" to KickoffLiveCrimson
                                        nextUpcomingTime != null ->
                                            "${tournament.countryOrRegion} • Next $nextUpcomingTime" to KickoffFloodlightVolt.copy(alpha = 0.9f)
                                        else ->
                                            "${tournament.countryOrRegion} • Completed" to KickoffMistSilver
                                    }

                                    Surface(
                                        color = if (isSelected) KickoffStadiumForest else KickoffTurfSurface,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(
                                            if (isSelected) 1.3.dp else 0.8.dp,
                                            if (isSelected) KickoffFloodlightVolt else KickoffEmeraldBorder
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(54.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .tvFocusableControl(
                                                accentColor = KickoffFloodlightVolt,
                                                shape = RoundedCornerShape(12.dp),
                                                onClick = { onSelectFilter(tournament.tournamentId) }
                                            )
                                            .testTag("filter_chip_${tournament.tournamentId}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .width(3.dp)
                                                    .height(28.dp)
                                                    .clip(RoundedCornerShape(50))
                                                    .background(if (isSelected) KickoffFloodlightVolt else compAccent)
                                            )
                                            TournamentLogoMedallion(
                                                tournamentId = tournament.tournamentId,
                                                tournamentName = tournament.name,
                                                isSelected = isSelected,
                                                accentColor = compAccent,
                                                sizeDp = 30
                                            )
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.Center
                                            ) {
                                                Text(
                                                    text = tournament.name,
                                                    color = KickoffFloodlightWhite,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = subtitleText,
                                                    color = subtitleColor,
                                                    fontSize = 9.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Surface(
                                                color = if (isSelected) KickoffFloodlightVolt else KickoffCanopyElevated,
                                                shape = RoundedCornerShape(50),
                                                border = BorderStroke(
                                                    0.8.dp,
                                                    if (isSelected) KickoffFloodlightVolt else KickoffEmeraldBorder
                                                )
                                            ) {
                                                Text(
                                                    text = "$count",
                                                    color = if (isSelected) KickoffPitchBlack else KickoffFloodlightWhite,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    style = TabularNumeralTextStyle,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (zeroTodayTournaments.isNotEmpty()) {
                                item(key = "zero_today_section_header") {
                                    Surface(
                                        color = KickoffCanopyElevated.copy(alpha = 0.7f),
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(0.7.dp, KickoffEmeraldBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 6.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .tvFocusableControl(
                                                accentColor = KickoffFloodlightVolt,
                                                shape = RoundedCornerShape(8.dp),
                                                onClick = { showZeroMatchLeagues = !showZeroMatchLeagues }
                                            )
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "OTHER LEAGUES (${zeroTodayTournaments.size})",
                                                color = KickoffMistSilver,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                letterSpacing = 0.5.sp
                                            )
                                            Text(
                                                text = if (showZeroMatchLeagues) "▲" else "▼",
                                                color = KickoffFloodlightVolt,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                    }
                                }

                                if (showZeroMatchLeagues) {
                                    items(
                                        items = zeroTodayTournaments,
                                        key = { "zero_blade_comp_${it.tournamentId}" }
                                    ) { tournament ->
                                        val isSelected = selectedFilter == tournament.tournamentId
                                        val compAccent = resolveCompetitionAccentColor(tournament.tournamentId)
                                        Surface(
                                            color = KickoffTurfSurface.copy(alpha = 0.65f),
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(
                                                0.8.dp,
                                                if (isSelected) KickoffFloodlightVolt else KickoffEmeraldBorder
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(36.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .tvFocusableControl(
                                                    accentColor = KickoffFloodlightVolt,
                                                    shape = RoundedCornerShape(10.dp),
                                                    onClick = { onSelectFilter(tournament.tournamentId) }
                                                )
                                                .testTag("filter_chip_${tournament.tournamentId}")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    TournamentLogoMedallion(
                                                        tournamentId = tournament.tournamentId,
                                                        tournamentName = tournament.name,
                                                        isSelected = isSelected,
                                                        accentColor = compAccent,
                                                        sizeDp = 22
                                                    )
                                                    Text(
                                                        text = tournament.name,
                                                        color = KickoffMistSilver,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Text(
                                                    text = "0",
                                                    color = KickoffMistSilver.copy(alpha = 0.65f),
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Bottom Footer Action: Always-visible Divider + "⚙ Manage Followed Leagues"
                        HorizontalDivider(
                            thickness = 0.6.dp,
                            color = KickoffEmeraldBorder
                        )
                        Surface(
                            color = KickoffCanopyElevated,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, KickoffPitchEmerald),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .tvFocusableControl(
                                    accentColor = KickoffFloodlightVolt,
                                    shape = RoundedCornerShape(10.dp),
                                    onClick = onOpenManageLeagues
                                )
                                .testTag("modify_tournaments_chip")
                        ) {
                            Text(
                                text = "⚙ Manage Followed Leagues",
                                color = KickoffFloodlightVolt,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}




internal fun resolveTournamentLogoUrl(tournamentId: String): String {
    return when (tournamentId) {
        "uefa_cl" -> "https://media.api-sports.io/football/leagues/2.png"
        "laliga" -> "https://media.api-sports.io/football/leagues/140.png"
        "premier_league" -> "https://media.api-sports.io/football/leagues/39.png"
        "ligue_1" -> "https://media.api-sports.io/football/leagues/61.png"
        "bundesliga" -> "https://media.api-sports.io/football/leagues/78.png"
        "serie_a" -> "https://media.api-sports.io/football/leagues/135.png"
        "caf_cl" -> "https://media.api-sports.io/football/leagues/12.png"
        "caf_confed" -> "https://media.api-sports.io/football/leagues/20.png"
        "botola_pro" -> "https://media.api-sports.io/football/leagues/200.png"
        "uefa_el" -> "https://media.api-sports.io/football/leagues/3.png"
        "saudi_pro" -> "https://media.api-sports.io/football/leagues/307.png"
        "intl_official" -> "https://media.api-sports.io/football/leagues/1.png"
        "intl_friendly" -> "https://media.api-sports.io/football/leagues/10.png"
        else -> ""
    }
}

internal fun resolveTournamentShortMonogram(tournamentId: String, tournamentName: String): String {
    return when (tournamentId) {
        "uefa_cl" -> "UCL"
        "laliga" -> "LL"
        "premier_league" -> "EPL"
        "ligue_1" -> "L1"
        "bundesliga" -> "BUN"
        "serie_a" -> "SA"
        "caf_cl" -> "CAF"
        "caf_confed" -> "CC"
        "botola_pro" -> "BOT"
        "uefa_el" -> "UEL"
        "saudi_pro" -> "SPL"
        "intl_official" -> "INT"
        "intl_friendly" -> "FRD"
        else -> tournamentName.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }.ifBlank { "CUP" }
    }
}

internal enum class TournamentLogoContrastMode {
    MONOCHROME_WHITE_TINT,
    ENHANCED_RADIAL_BACKLIGHT,
    ROUNDED_OPAQUE_CLIP
}

internal fun resolveTournamentLogoContrastMode(tournamentId: String): TournamentLogoContrastMode {
    return when (tournamentId.lowercase(Locale.ROOT).trim()) {
        "uefa_cl", "ucl", "uefa_champions_league", "champions_league",
        "premier_league", "epl",
        "ligue_1", "ligue1" -> TournamentLogoContrastMode.MONOCHROME_WHITE_TINT
        "serie_a", "seriea",
        "botola_pro", "botola" -> TournamentLogoContrastMode.ROUNDED_OPAQUE_CLIP
        else -> TournamentLogoContrastMode.ENHANCED_RADIAL_BACKLIGHT
    }
}

@Composable
internal fun TournamentLogoMedallion(
    tournamentId: String,
    tournamentName: String,
    isSelected: Boolean = false,
    accentColor: Color = KickoffPitchEmerald,
    sizeDp: Int = 22
) {
    val logoUrl = remember(tournamentId) { resolveTournamentLogoUrl(tournamentId) }
    val monogram = remember(tournamentId, tournamentName) {
        resolveTournamentShortMonogram(tournamentId, tournamentName)
    }
    val useCustomVector = remember(tournamentId) {
        hasCustomCompetitionVectorEmblem(tournamentId)
    }
    val contrastMode = remember(tournamentId) {
        resolveTournamentLogoContrastMode(tournamentId)
    }
    val badgeScale by animateFloatAsState(
        targetValue = if (isSelected) 1.08f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "tournament_logo_scale_$tournamentId"
    )

    val renderMonogramFallback: @Composable () -> Unit = {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(sizeDp.dp)
        ) {
            Text(
                text = monogram,
                color = accentColor,
                fontSize = (sizeDp * 0.34f).sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(sizeDp.dp)
            .graphicsLayer {
                scaleX = badgeScale
                scaleY = badgeScale
            }
    ) {
        if (useCustomVector) {
            KickoffCustomCompetitionEmblem(
                tournamentId = tournamentId,
                modifier = Modifier.size(sizeDp.dp)
            )
        } else {
            val logoColorFilter = if (contrastMode == TournamentLogoContrastMode.MONOCHROME_WHITE_TINT) {
                ColorFilter.tint(Color.White.copy(alpha = 0.94f))
            } else {
                null
            }
            if (logoUrl.isNotBlank()) {
                var showFallback by remember(logoUrl) { mutableStateOf(true) }
                if (showFallback) {
                    renderMonogramFallback()
                }
                AsyncImage(
                    model = logoUrl,
                    contentDescription = tournamentName,
                    contentScale = ContentScale.Fit,
                    colorFilter = logoColorFilter,
                    onSuccess = { showFallback = false },
                    onError = { showFallback = true },
                    modifier = Modifier.size(sizeDp.dp)
                )
            } else {
                renderMonogramFallback()
            }
        }
    }
}

@Composable
private fun LuxuryLeagueCapsule(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = KickoffPitchEmerald,
    isActionCapsule: Boolean = false,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.95f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "league_capsule_scale"
    )

    Surface(
        color = when {
            selected -> accentColor
            isActionCapsule -> KickoffGlassWell
            else -> KickoffTurfSurface
        },
        shape = RoundedCornerShape(50),
        border = BorderStroke(
            width = if (selected) 1.1.dp else 0.8.dp,
            color = when {
                selected -> KickoffFloodlightWhite.copy(alpha = 0.75f)
                isActionCapsule -> KickoffPitchEmerald.copy(alpha = 0.45f)
                else -> accentColor.copy(alpha = 0.38f)
            }
        ),
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .height(28.dp)
            .clip(RoundedCornerShape(50))
            .tvFocusableControl(
                accentColor = KickoffFloodlightVolt,
                shape = RoundedCornerShape(50),
                onClick = onClick
            )
    ) {
        content()
    }
}

@Composable
private fun FavoriteTeamsEmptyBanner(
    onSelectFavoriteTeams: () -> Unit
) {
    Surface(
        color = KickoffTurfSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.StarBorder,
                contentDescription = null,
                tint = KickoffTrophyGold,
                modifier = Modifier.size(32.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Pin Your Favorite Clubs & National Teams",
                color = KickoffFloodlightWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Track live scores, lineups, and TV broadcast channels for your favorite teams in one dedicated hub.",
                color = KickoffMistSilver,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onSelectFavoriteTeams,
                colors = ButtonDefaults.buttonColors(
                    containerColor = KickoffPitchEmerald,
                    contentColor = KickoffPitchBlack
                ),
                modifier = Modifier.testTag("add_favorite_teams_prompt_btn")
            ) {
                Text("Select Favorite Teams", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun PinnedFavoriteTeamsSection(
    favoriteTeams: List<FavoriteTeamEntity>,
    favoriteMatches: List<FootballMatch>,
    selectedDay: MatchDayTab,
    selectedCountryZone: UserCountryZone,
    selectedSeasonTimeMode: SeasonTimeMode,
    manualTimeOffsetMinutes: Int = 0,
    uiPreferences: KickoffUiPreferences = KickoffUiPreferences(),
    onEditFavoriteTeams: () -> Unit,
    onToggleFavoriteTeam: (FootballTeam) -> Unit = {},
    onInspectMatchDossier: (FootballMatch) -> Unit,
    onWatchMatch: (FootballMatch, String) -> Unit,
    pinnedMatchIds: Set<String> = emptySet(),
    onTogglePinMatch: (String) -> Unit = {},
    liveClockTickMs: Long = System.currentTimeMillis()
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("pinned_favorite_teams_section")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "★ MY FAVORITE TEAMS (${favoriteTeams.size})",
                color = KickoffTrophyGold,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.6.sp
            )
            Surface(
                color = KickoffCanopyElevated,
                shape = RoundedCornerShape(50),
                border = BorderStroke(0.8.dp, KickoffEmeraldBorder),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable { onEditFavoriteTeams() }
                    .testTag("edit_favorite_teams_btn")
            ) {
                Text(
                    text = "Manage Teams",
                    color = KickoffPitchEmerald,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(favoriteTeams, key = { it.teamId }) { team ->
                Surface(
                    color = KickoffCanopyElevated,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(0.8.dp, KickoffTrophyGold.copy(alpha = 0.5f))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        TeamCrestImage(badgeUrl = team.badgeUrl, teamName = team.teamName, sizeDp = 20)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = team.teamName,
                            color = KickoffFloodlightWhite,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        if (favoriteMatches.isEmpty()) {
            Surface(
                color = KickoffTurfSurface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.8.dp, KickoffEmeraldBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "No fixtures scheduled for your favorite teams on ${selectedDay.getDynamicTitle()}.",
                    color = KickoffMistSilver,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(16.dp),
                    textAlign = TextAlign.Center
                )
            }
        } else {
            favoriteMatches.forEachIndexed { index, match ->
                val matchUtcBadge = remember(match.kickoffEpochMs, selectedCountryZone, manualTimeOffsetMinutes) {
                    val refEpoch = if (match.kickoffEpochMs > 0L) match.kickoffEpochMs else System.currentTimeMillis()
                    selectedCountryZone.getUtcOffsetBadge(
                        epochMs = refEpoch,
                        manualOffsetMinutes = manualTimeOffsetMinutes
                    )
                }
                val isHomeFav = remember(favoriteTeams, match.homeTeamId, match.homeTeamName) {
                    favoriteTeams.any {
                        it.teamName.equals(match.homeTeamName, ignoreCase = true) ||
                            it.teamId == match.homeTeamId
                    }
                }
                val isAwayFav = remember(favoriteTeams, match.awayTeamId, match.awayTeamName) {
                    favoriteTeams.any {
                        it.teamName.equals(match.awayTeamName, ignoreCase = true) ||
                            it.teamId == match.awayTeamId
                    }
                }
                FlashscoreMatchCard(
                    match = match,
                    selectedCountryZone = selectedCountryZone,
                    selectedSeasonTimeMode = selectedSeasonTimeMode,
                    manualTimeOffsetMinutes = manualTimeOffsetMinutes,
                    utcOffsetBadge = matchUtcBadge,
                    isHomeTeamFavorite = isHomeFav,
                    isAwayTeamFavorite = isAwayFav,
                    onToggleHomeFavorite = {
                        onToggleFavoriteTeam(
                            FootballTeam(
                                teamId = match.homeTeamId,
                                name = match.homeTeamName,
                                shortName = match.homeTeamName.take(3).uppercase(),
                                badgeUrl = match.homeTeamBadge,
                                country = match.tournamentRegion,
                                primaryLeague = match.tournamentName
                            )
                        )
                    },
                    onToggleAwayFavorite = {
                        onToggleFavoriteTeam(
                            FootballTeam(
                                teamId = match.awayTeamId,
                                name = match.awayTeamName,
                                shortName = match.awayTeamName.take(3).uppercase(),
                                badgeUrl = match.awayTeamBadge,
                                country = match.tournamentRegion,
                                primaryLeague = match.tournamentName
                            )
                        )
                    },
                    onOpenDossier = { onInspectMatchDossier(match) },
                    onWatchBeinClicked = { ch -> onWatchMatch(match, ch) },
                    isMatchPinned = match.matchId in pinnedMatchIds,
                    onTogglePinMatch = { onTogglePinMatch(match.matchId) },
                    isLastInSection = index == favoriteMatches.lastIndex,
                    liveClockTickMs = liveClockTickMs,
                    uiPreferences = uiPreferences
                )
            }
        }
    }
}

@Composable
internal fun PinnedMatchesStickyRail(
    pinnedMatches: List<FootballMatch>,
    selectedCountryZone: UserCountryZone = UserZoneRegistry.getZoneByCode(UserZoneRegistry.DEFAULT_COUNTRY_CODE),
    manualTimeOffsetMinutes: Int = 0,
    uiPreferences: KickoffUiPreferences = KickoffUiPreferences(),
    liveClockTickMs: Long = System.currentTimeMillis(),
    onWatchMatch: (FootballMatch, String) -> Unit,
    onOpenDossier: (FootballMatch) -> Unit,
    onUnpinMatch: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .testTag("pinned_matches_rail")
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(pinnedMatches, key = { "pinned_${it.matchId}" }) { match ->
                val isLive = match.status == MatchStatus.LIVE || match.status == MatchStatus.HALFTIME
                val isScoreMasked = KickoffScoreVisibilityPolicy.shouldMaskMatchScore(
                    match = match,
                    hideLiveAndFinalScores = uiPreferences.hideLiveAndFinalScores
                )
                val formattedKickoff = remember(
                    match.kickoffEpochMs,
                    match.kickoffTimeFormatted,
                    selectedCountryZone,
                    manualTimeOffsetMinutes,
                    uiPreferences.use24HourFormat
                ) {
                    formatKickoffDisplayTime(
                        kickoffEpochMs = match.kickoffEpochMs,
                        fallbackFormattedTime = match.kickoffTimeFormatted,
                        zone = selectedCountryZone,
                        manualOffsetMinutes = manualTimeOffsetMinutes,
                        use24Hour = uiPreferences.use24HourFormat
                    )
                }
                val resolvedBroadcasters = remember(
                    match.matchId,
                    match.beinChannel,
                    match.sourceTvChannels,
                    match.fallbackMenaChannels,
                    match.userPlaylistChannels
                ) {
                    resolveKickoffBroadcasterOptions(match)
                }
                val primaryBroadcaster = resolvedBroadcasters.primary
                val watchDecision = remember(
                    match.status,
                    match.kickoffEpochMs,
                    liveClockTickMs,
                    primaryBroadcaster?.displayLabel,
                    resolvedBroadcasters.options.size
                ) {
                    WatchActionResolver.resolve(
                        status = match.status,
                        kickoffEpochMs = match.kickoffEpochMs,
                        nowEpochMs = liveClockTickMs,
                        sanitizedBroadcaster = primaryBroadcaster?.displayLabel.orEmpty(),
                        playableSourceCount = resolvedBroadcasters.options.size
                    )
                }
                val isWatchStreamAction = watchDecision.kind == WatchActionKind.WATCH_LIVE ||
                    watchDecision.kind == WatchActionKind.WATCH_MULTI ||
                    watchDecision.kind == WatchActionKind.PRE_MATCH ||
                    watchDecision.kind == WatchActionKind.FIND_STREAM ||
                    watchDecision.kind == WatchActionKind.STREAM_OFFLINE
                val canShowWatchAction = isWatchStreamAction && primaryBroadcaster != null
                val canShowSecondaryAction = !isWatchStreamAction &&
                    watchDecision.kind != WatchActionKind.NONE &&
                    watchDecision.kind != WatchActionKind.REMIND

                val statusSubtitle = when {
                    isLive -> match.liveMinuteOrBadge.ifBlank { "LIVE" }
                    match.status == MatchStatus.FINISHED -> "FT"
                    match.status == MatchStatus.POSTPONED -> "PPD"
                    match.status == MatchStatus.SUSPENDED -> "SUSP"
                    match.status == MatchStatus.CANCELLED -> "CANC"
                    formattedKickoff.isNotBlank() -> formattedKickoff
                    else -> "TBD"
                }

                val centerDisplay = when {
                    isScoreMasked -> KickoffScoreVisibilityPolicy.MASKED_SCORE_VISUAL
                    match.homeScore != null && match.awayScore != null -> "${match.homeScore}-${match.awayScore}"
                    else -> "vs"
                }
                val accessibleMatchSummary = KickoffScoreVisibilityPolicy.buildAccessibleMatchSummary(
                    match = match,
                    hideLiveAndFinalScores = uiPreferences.hideLiveAndFinalScores,
                    formattedKickoffTime = formattedKickoff
                )

                Surface(
                    color = KickoffCanopyElevated,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        0.9.dp,
                        if (isLive) KickoffLiveCrimson else KickoffTrophyGold.copy(alpha = 0.65f)
                    ),
                    modifier = Modifier.testTag("pinned_match_card_${match.matchId}")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        // 1. Independent >=48.dp Unpin button (sibling, never nested inside card click)
                        IconButton(
                            onClick = { onUnpinMatch(match.matchId) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("pinned_unpin_btn_${match.matchId}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PushPin,
                                contentDescription = "Unpin ${match.homeTeamName} vs ${match.awayTeamName}",
                                tint = KickoffTrophyGold,
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        // 2. Independent >=48.dp Match Dossier summary button with accessible full team names
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onOpenDossier(match) }
                                .semantics(mergeDescendants = true) {
                                    contentDescription = accessibleMatchSummary
                                }
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                                .testTag("pinned_open_btn_${match.matchId}")
                        ) {
                            TeamCrestImage(badgeUrl = match.homeTeamBadge, teamName = match.homeTeamName, sizeDp = 18)
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Text(
                                    text = "${match.homeTeamName.take(3).uppercase()} $centerDisplay ${match.awayTeamName.take(3).uppercase()}",
                                    color = KickoffFloodlightWhite,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    style = TabularNumeralTextStyle,
                                    maxLines = 1
                                )
                                Text(
                                    text = statusSubtitle,
                                    color = if (isLive) KickoffLiveCrimson else KickoffMistSilver,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    style = TabularNumeralTextStyle,
                                    maxLines = 1
                                )
                            }
                            TeamCrestImage(badgeUrl = match.awayTeamBadge, teamName = match.awayTeamName, sizeDp = 18)
                        }

                        // 3. Independent >=48.dp Watch / Action button (never fabricates watch target without valid broadcaster)
                        if (canShowWatchAction || canShowSecondaryAction) {
                            val actionLabel = if (canShowWatchAction) {
                                watchDecision.label.ifBlank { "Watch" }
                            } else {
                                watchDecision.label.ifBlank { "Details" }
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .widthIn(min = 48.dp)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        if (canShowWatchAction && primaryBroadcaster != null) {
                                            onWatchMatch(match, primaryBroadcaster.lookupChannelName)
                                        } else {
                                            onOpenDossier(match)
                                        }
                                    }
                                    .semantics {
                                        contentDescription = "$actionLabel ${match.homeTeamName} vs ${match.awayTeamName}"
                                    }
                                    .padding(horizontal = 4.dp)
                                    .testTag("pinned_watch_btn_${match.matchId}")
                            ) {
                                Surface(
                                    color = if (canShowWatchAction && isLive) {
                                        KickoffLiveCrimson
                                    } else if (canShowWatchAction) {
                                        KickoffPitchEmerald
                                    } else {
                                        KickoffGlassWell.copy(alpha = 0.72f)
                                    },
                                    shape = RoundedCornerShape(50),
                                    border = if (!canShowWatchAction) {
                                        BorderStroke(0.75.dp, KickoffEmeraldBorder)
                                    } else {
                                        null
                                    }
                                ) {
                                    Text(
                                        text = actionLabel,
                                        color = if (canShowWatchAction && isLive) {
                                            KickoffFloodlightWhite
                                        } else if (canShowWatchAction) {
                                            KickoffPitchBlack
                                        } else {
                                            KickoffFloodlightWhite
                                        },
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun shouldShowTournamentRegionBadge(tournamentName: String, regionName: String): Boolean {
    return regionName.isNotBlank() &&
        !tournamentName.contains(regionName.trim(), ignoreCase = true) &&
        !tournamentName.startsWith("International", ignoreCase = true)
}

/**
 * Distinctive 52.dp Two-Line Competition Chapter Header (`FlashscoreTournamentHeader`):
 * - Uses full rounded card shape (`RoundedCornerShape(12.dp)`), generous chapter separation (`20.dp` top, `8.dp` for first group, `6.dp` bottom),
 *   a 3.5.dp left competition accent bar, prominent 36.dp unboxed tournament logo, and 2-line Tournament Name + uppercase Region subtitle hierarchy.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FlashscoreTournamentHeader(
    tournamentId: String,
    tournamentName: String,
    regionName: String,
    menaProviderName: String,
    matchCount: Int,
    liveCount: Int,
    isPinned: Boolean,
    isCollapsed: Boolean,
    isFirstSection: Boolean = false,
    onToggleCollapse: () -> Unit,
    onTogglePin: () -> Unit
) {
    val compAccent = resolveCompetitionAccentColor(tournamentId)
    val chevronRotation by animateFloatAsState(
        targetValue = if (isCollapsed) -90f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "chevron_rotation_$tournamentId"
    )
    // Uniform corner radius avoids a Compose 1.7 clip/Surface hit-test rejection with asymmetric RoundedCornerShape
    val headerShape = RoundedCornerShape(14.dp)
    val regionSubtitle = remember(regionName) {
        regionName.trim().ifBlank { "INTERNATIONAL" }.uppercase(Locale.US)
    }
    val fontScale = LocalDensity.current.fontScale

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = 14.dp,
                end = 14.dp,
                top = if (isFirstSection) 8.dp else 18.dp,
                bottom = if (isCollapsed) 6.dp else 4.dp
            )
    ) {
        Surface(
            color = KickoffTurfSurface,
            shape = headerShape,
            border = BorderStroke(
                width = 0.9.dp,
                color = if (liveCount > 0) KickoffLiveCrimson.copy(alpha = 0.55f) else KickoffEmeraldBorder.copy(alpha = 0.72f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { heading() }
                .clip(headerShape)
                .tvFocusableControl(
                    accentColor = KickoffFloodlightVolt,
                    shape = headerShape,
                    onClick = onToggleCollapse
                )
                .testTag("tournament_header_$tournamentId")
        ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            compAccent.copy(alpha = 0.14f),
                            KickoffTurfSurface,
                            KickoffPitchBlack.copy(alpha = 0.60f)
                        )
                    )
                )
        ) {
            val isTightHeader = maxWidth < 360.dp || fontScale >= 1.3f

            val renderLivePill: @Composable () -> Unit = {
                if (liveCount > 0) {
                    Surface(
                        color = KickoffLiveCrimson,
                        shape = RoundedCornerShape(50)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(KickoffFloodlightWhite)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "$liveCount LIVE",
                                color = KickoffFloodlightWhite,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                style = TabularNumeralTextStyle,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            val renderCountPill: @Composable () -> Unit = {
                Surface(
                    color = KickoffGlassWell.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(0.75.dp, compAccent.copy(alpha = 0.34f))
                ) {
                    Text(
                        text = "$matchCount",
                        color = KickoffMistSilver,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        style = TabularNumeralTextStyle,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.5.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.5.dp)
                                .height(34.dp)
                                .clip(RoundedCornerShape(50))
                                .background(compAccent)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Surface(
                            color = KickoffPitchBlack.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(0.7.dp, compAccent.copy(alpha = 0.28f))
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(4.dp)
                            ) {
                                TournamentLogoMedallion(
                                    tournamentId = tournamentId,
                                    tournamentName = tournamentName,
                                    isSelected = isPinned,
                                    accentColor = compAccent,
                                    sizeDp = 30
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = tournamentName,
                                color = KickoffFloodlightWhite,
                                fontSize = 15.sp,
                                lineHeight = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = regionSubtitle,
                                color = compAccent,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.7.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (!isTightHeader) {
                            renderLivePill()
                            renderCountPill()
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(
                                    role = androidx.compose.ui.semantics.Role.Button,
                                    onClick = onTogglePin
                                )
                                .testTag("pin_tournament_$tournamentId")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PushPin,
                                contentDescription = if (isPinned) "Unpin Tournament" else "Pin Tournament",
                                tint = if (isPinned) KickoffTrophyGold else KickoffSlateMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ExpandMore,
                                contentDescription = if (isCollapsed) "Expand" else "Collapse",
                                tint = KickoffMistSilver,
                                modifier = Modifier
                                    .size(20.dp)
                                    .graphicsLayer { rotationZ = chevronRotation }
                            )
                        }
                    }
                }

                if (isTightHeader) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        renderLivePill()
                        renderCountPill()
                    }
                }
            }
        }
    }
    }
}

internal data class LiveMatchClockTelemetry(
    val periodBadge: String,
    val heroReadout: String,
    val bottomBadge: String,
    val statusExplanation: String,
    val remainingLabel: String,
    val progressFraction: Float,
    val heroReadoutSeconds: String = heroReadout
)

internal fun parseLiveMatchProgressFraction(liveBadge: String, status: MatchStatus): Float {
    val clean = liveBadge.trim()
    if (status == MatchStatus.HALFTIME || clean.equals("HT", ignoreCase = true) || clean.contains("HT", ignoreCase = true)) {
        return 0.50f
    }
    val apostropheMatch = Regex("(\\d{1,3})(?:\\+\\d{1,2})?\\s*'").find(clean)
    if (apostropheMatch != null) {
        val minute = apostropheMatch.groupValues[1].toIntOrNull()
        if (minute != null) {
            return (minute.toFloat() / 90f).coerceIn(0.06f, 1.0f)
        }
    }
    val withoutHalfPrefix = clean.replace(Regex("\\b[12]H\\b", RegexOption.IGNORE_CASE), "")
    val allNumbers = Regex("\\d{1,3}").findAll(withoutHalfPrefix).mapNotNull { it.value.toIntOrNull() }.toList()
    if (allNumbers.isNotEmpty()) {
        val minute = allNumbers.first()
        return (minute.toFloat() / 90f).coerceIn(0.06f, 1.0f)
    }
    return 0.50f
}

internal fun parseLiveMatchClockTelemetry(
    match: FootballMatch,
    utcOffsetBadge: String = "GMT+1",
    elapsedSecondOffset: Int = 0,
    dynamicKickoffTime: String? = null
): LiveMatchClockTelemetry {
    val clean = match.liveMinuteOrBadge.trim()
    val safeOffsetSec = elapsedSecondOffset.coerceAtLeast(0)
    return when (match.status) {
        MatchStatus.HALFTIME -> {
            val htScore = match.halfTimeScore?.takeIf { it.isNotBlank() }
            LiveMatchClockTelemetry(
                periodBadge = "HALF TIME",
                heroReadout = "HT",
                bottomBadge = if (htScore != null) "HT $htScore" else "45' PLAYED",
                statusExplanation = "HALF-TIME INTERVAL • 45' COMPLETED",
                remainingLabel = if (htScore != null) "HT: $htScore" else "2ND HALF SOON",
                progressFraction = 0.50f,
                heroReadoutSeconds = "HT"
            )
        }
        MatchStatus.LIVE -> {
            if (clean.equals("HT", ignoreCase = true)) {
                val htScore = match.halfTimeScore?.takeIf { it.isNotBlank() }
                return LiveMatchClockTelemetry(
                    periodBadge = "HALF TIME",
                    heroReadout = "HT",
                    bottomBadge = if (htScore != null) "HT $htScore" else "45' PLAYED",
                    statusExplanation = "HALF-TIME INTERVAL • 45' COMPLETED",
                    remainingLabel = if (htScore != null) "HT: $htScore" else "2ND HALF SOON",
                    progressFraction = 0.50f,
                    heroReadoutSeconds = "HT"
                )
            }
            val syntheticSyncEpochMs = 1_000_000_000L
            val anchor = MatchClockEngine.deriveAnchorFromMatch(
                match = match,
                nowEpochMs = syntheticSyncEpochMs,
                deterministicSubMinuteSeed = false
            )
            val snapshot = MatchClockEngine.evaluateClockAt(
                anchor = anchor,
                nowEpochMs = syntheticSyncEpochMs + safeOffsetSec * 1_000L
            )
            val isStoppagePhase = snapshot.phase == MatchPeriodPhase.FIRST_HALF_STOPPAGE ||
                snapshot.phase == MatchPeriodPhase.SECOND_HALF_STOPPAGE
            val isSecondHalf = snapshot.phase == MatchPeriodPhase.SECOND_HALF ||
                snapshot.phase == MatchPeriodPhase.SECOND_HALF_STOPPAGE ||
                snapshot.phase == MatchPeriodPhase.EXTRA_TIME ||
                clean.contains("2H", ignoreCase = true) ||
                snapshot.baseMinute > 45

            val heroMin = snapshot.formattedMinuteBadge
            val heroMmSs = snapshot.formattedSecondsClock
            val periodLabel = snapshot.periodHeaderBadge

            val explanation = when {
                isStoppagePhase && isSecondHalf -> "2ND HALF • $heroMin ADDED TIME"
                isStoppagePhase -> "1ST HALF • $heroMin ADDED TIME"
                isSecondHalf -> "2ND HALF • ${snapshot.baseMinute}' PLAYED"
                else -> "1ST HALF • ${snapshot.baseMinute}' PLAYED"
            }
            val remaining = when {
                isStoppagePhase -> "STOPPAGE TIME"
                isSecondHalf -> {
                    val left = (90 - snapshot.baseMinute).coerceAtLeast(1)
                    "${left}' TO 90'"
                }
                else -> {
                    val left = (45 - snapshot.baseMinute).coerceAtLeast(1)
                    "${left}' TO HT"
                }
            }
            val htScore = match.halfTimeScore?.takeIf { it.isNotBlank() }
            LiveMatchClockTelemetry(
                periodBadge = periodLabel,
                heroReadout = heroMin,
                bottomBadge = if (htScore != null && isSecondHalf) "HT $htScore" else "LIVE MIN",
                statusExplanation = explanation,
                remainingLabel = remaining,
                progressFraction = snapshot.progressFraction,
                heroReadoutSeconds = heroMmSs
            )
        }
        MatchStatus.FINISHED -> {
            val htScore = match.halfTimeScore?.takeIf { it.isNotBlank() }
            LiveMatchClockTelemetry(
                periodBadge = "FULL TIME",
                heroReadout = "FT",
                bottomBadge = if (htScore != null) "HT $htScore" else "90' FINAL",
                statusExplanation = "MATCH FINISHED",
                remainingLabel = "FINAL",
                progressFraction = 1.0f,
                heroReadoutSeconds = "FT"
            )
        }
        MatchStatus.POSTPONED -> {
            LiveMatchClockTelemetry(
                periodBadge = "POSTPONED",
                heroReadout = "PST",
                bottomBadge = "RESCHEDULED",
                statusExplanation = "MATCH POSTPONED",
                remainingLabel = "PST",
                progressFraction = 0f,
                heroReadoutSeconds = "PST"
            )
        }
        MatchStatus.CANCELLED -> {
            LiveMatchClockTelemetry(
                periodBadge = "CANCELLED",
                heroReadout = "CANC",
                bottomBadge = "CANCELLED",
                statusExplanation = "MATCH CANCELLED",
                remainingLabel = "CANC",
                progressFraction = 0f,
                heroReadoutSeconds = "CANC"
            )
        }
        MatchStatus.SUSPENDED -> {
            LiveMatchClockTelemetry(
                periodBadge = "SUSPENDED",
                heroReadout = "SUSP",
                bottomBadge = "SUSPENDED",
                statusExplanation = "MATCH SUSPENDED",
                remainingLabel = "SUSP",
                progressFraction = 0f,
                heroReadoutSeconds = "SUSP"
            )
        }
        MatchStatus.UPCOMING -> {
            val resolvedKickoff = dynamicKickoffTime?.takeIf { it.isNotBlank() }
                ?: clean.ifBlank { match.kickoffTimeFormatted }
            LiveMatchClockTelemetry(
                periodBadge = "KICKOFF",
                heroReadout = resolvedKickoff,
                bottomBadge = utcOffsetBadge,
                statusExplanation = "UPCOMING KICKOFF",
                remainingLabel = "SCHEDULED",
                progressFraction = 0f,
                heroReadoutSeconds = resolvedKickoff
            )
        }
    }
}

@Composable
private fun LiveBroadcastEqualizerBars(tint: Color = KickoffFloodlightWhite) {
    val infiniteTransition = rememberInfiniteTransition(label = "liveEqualizerTransition")
    val bar1Fraction by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 420, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eqBar1"
    )
    val bar2Fraction by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 0.30f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 360, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eqBar2"
    )
    val bar3Fraction by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 480, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eqBar3"
    )

    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(1.5.dp),
        modifier = Modifier.height(10.dp)
    ) {
        listOf(bar1Fraction, bar2Fraction, bar3Fraction).forEach { fraction ->
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height((10f * fraction).dp)
                    .clip(RoundedCornerShape(50))
                    .background(tint)
            )
        }
    }
}

internal fun formatCleanBroadcastChannelSuffix(rawChannel: String, providerShortTag: String): String {
    val sanitized = sanitizeBroadcastChannelLabel(rawChannel)
    if (sanitized.isBlank()) return ""
    if (providerShortTag.equals("beIN", ignoreCase = true)) {
        val withoutBein = sanitized.replaceFirst(Regex("^be\\s*in\\s+", RegexOption.IGNORE_CASE), "").trim()
        if (withoutBein.isNotBlank()) return withoutBein
    }
    return sanitized
}

/**
 * Phone-safe broadcast suffix formatter that strips redundant leading provider tokens across all
 * supported networks using safe token-boundary matching, while preserving legitimate channel text
 * (e.g. "beIN Sports 1 HD" -> "Sports 1 HD", "DAZN 1 HD" -> "1 HD", "Sky Sports Main Event" -> "Sports Main Event",
 * "Arryadia HD" under SNRT -> "Arryadia HD", "Skyline Sports" -> "Skyline Sports").
 * Returns empty string when the channel label is solely the provider name itself so the badge does not repeat.
 */
internal fun formatPhoneBroadcastChannelSuffix(rawChannel: String, providerShortTag: String): String {
    val sanitized = sanitizeBroadcastChannelLabel(rawChannel)
    if (sanitized.isBlank()) return ""
    val normalizedTag = providerShortTag.trim().uppercase(Locale.ROOT)
    val leadingTokenPattern = when (normalizedTag) {
        "BEIN" -> Regex("^be\\s*in(?:\\s*[-–:|/]\\s*|\\s+|$)", RegexOption.IGNORE_CASE)
        "SNRT" -> Regex("^snrt(?:\\s*[-–:|/]\\s*|\\s+|$)", RegexOption.IGNORE_CASE)
        "SSC" -> Regex("^ssc(?:\\s*[-–:|/]\\s*|\\s+|$)", RegexOption.IGNORE_CASE)
        "AD" -> Regex("^(?:ad|abu\\s+dhabi)(?:\\s*[-–:|/]\\s*|\\s+|$)", RegexOption.IGNORE_CASE)
        "DAZN" -> Regex("^dazn(?:\\s*[-–:|/]\\s*|\\s+|$)", RegexOption.IGNORE_CASE)
        "CANAL+" -> Regex("^canal\\s*(?:\\+|plus)(?:\\s*[-–:|/]\\s*|\\s+|$)", RegexOption.IGNORE_CASE)
        "TNT" -> Regex("^tnt(?:\\s*[-–:|/]\\s*|\\s+|$)", RegexOption.IGNORE_CASE)
        "SKY" -> Regex("^sky(?:\\s*[-–:|/]\\s*|\\s+|$)", RegexOption.IGNORE_CASE)
        "PARA+" -> Regex("^(?:paramount\\s*(?:\\+|plus)|para\\+)(?:\\s*[-–:|/]\\s*|\\s+|$)", RegexOption.IGNORE_CASE)
        "CBS" -> Regex("^cbs(?:\\s*[-–:|/]\\s*|\\s+|$)", RegexOption.IGNORE_CASE)
        "ESPN" -> Regex("^espn(?:\\s*\\+)?(?:\\s*[-–:|/]\\s*|\\s+|$)", RegexOption.IGNORE_CASE)
        "PEACOCK" -> Regex("^peacock(?:\\s*[-–:|/]\\s*|\\s+|$)", RegexOption.IGNORE_CASE)
        "VIX" -> Regex("^vix(?:\\s*\\+)?(?:\\s*[-–:|/]\\s*|\\s+|$)", RegexOption.IGNORE_CASE)
        "PRIME" -> Regex("^(?:amazon\\s+prime|prime(?:\\s+video)?)(?:\\s*[-–:|/]\\s*|\\s+|$)", RegexOption.IGNORE_CASE)
        else -> null
    } ?: return sanitized

    return if (leadingTokenPattern.containsMatchIn(sanitized)) {
        sanitized.replaceFirst(leadingTokenPattern, "").trim()
    } else {
        sanitized
    }
}

/**
 * Counts distinct sanitized fallback broadcast channels excluding the primary channel (case-insensitive).
 */
internal fun computeDistinctAdditionalBroadcasterCount(
    primaryChannel: String,
    fallbackChannels: List<String>
): Int {
    val primaryKey = sanitizeBroadcastChannelLabel(primaryChannel).lowercase(Locale.ROOT)
    return fallbackChannels
        .map { sanitizeBroadcastChannelLabel(it) }
        .filter { it.isNotBlank() && it.lowercase(Locale.ROOT) != primaryKey }
        .distinctBy { it.lowercase(Locale.ROOT) }
        .size
}

/**
 * Premium Phone Match Card (`FlashscoreMatchCard`):
 * - Independent `RoundedCornerShape(14.dp)` restrained dark-emerald card applied across all phone lists.
 * - Uses hoisted `liveClockTickMs` from HomeScreen (zero per-card `LaunchedEffect` coroutines).
 * - Standard mode: equal-width team columns with crests above centered team names and one central score/time stage.
 * - Compact mode: two aligned team rows with smaller crests and one trailing score/time stage (zero duplicate scores).
 * - Adaptive Tier 2 broadcast footer with >=48dp touch targets, provider-deduplicated suffix, accurate `+N` count,
 *   and state-driven [WatchActionResolver] CTA.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FlashscoreMatchCard(
    match: FootballMatch,
    selectedCountryZone: UserCountryZone = UserZoneRegistry.defaultCountryZone,
    selectedSeasonTimeMode: SeasonTimeMode = SeasonTimeMode.AUTO,
    manualTimeOffsetMinutes: Int = 0,
    utcOffsetBadge: String = "GMT+1",
    isHomeTeamFavorite: Boolean,
    isAwayTeamFavorite: Boolean,
    onToggleHomeFavorite: () -> Unit,
    onToggleAwayFavorite: () -> Unit,
    onOpenDossier: () -> Unit,
    onWatchBeinClicked: (String) -> Unit,
    isMatchPinned: Boolean = false,
    onTogglePinMatch: () -> Unit = {},
    isInsidePinnedSection: Boolean = false,
    isLastInSection: Boolean = false,
    liveClockTickMs: Long = System.currentTimeMillis(),
    uiPreferences: KickoffUiPreferences = KickoffUiPreferences()
) {
    val isLive = match.status == MatchStatus.LIVE || match.status == MatchStatus.HALFTIME
    val isHalftime = match.status == MatchStatus.HALFTIME || match.liveMinuteOrBadge.equals("HT", ignoreCase = true)
    val isFinished = match.status == MatchStatus.FINISHED
    val isCancelled = match.status == MatchStatus.CANCELLED
    val hasFavTeam = isHomeTeamFavorite || isAwayTeamFavorite
    val resolvedBroadcasters = remember(
        match.matchId,
        match.beinChannel,
        match.sourceTvChannels,
        match.fallbackMenaChannels,
        match.userPlaylistChannels
    ) {
        resolveKickoffBroadcasterOptions(match)
    }
    val sanitizedPrimaryBroadcaster = resolvedBroadcasters.primary?.displayLabel.orEmpty()
    val broadcasterIdentity = remember(sanitizedPrimaryBroadcaster) {
        resolveBroadcasterVisualIdentity(sanitizedPrimaryBroadcaster)
    }
    val cleanChannelSuffix = remember(sanitizedPrimaryBroadcaster, broadcasterIdentity.providerShortTag) {
        formatPhoneBroadcastChannelSuffix(sanitizedPrimaryBroadcaster, broadcasterIdentity.providerShortTag)
    }
    val additionalBroadcasterCount = resolvedBroadcasters.additionalCount
    val playableSourceCount = resolvedBroadcasters.options.size
    val resolvedWatchAction = remember(
        match.status,
        match.kickoffEpochMs,
        liveClockTickMs,
        sanitizedPrimaryBroadcaster,
        playableSourceCount
    ) {
        WatchActionResolver.resolve(
            status = match.status,
            kickoffEpochMs = match.kickoffEpochMs,
            nowEpochMs = liveClockTickMs,
            sanitizedBroadcaster = sanitizedPrimaryBroadcaster,
            playableSourceCount = playableSourceCount
        )
    }

    val homeIsWinner = isFinished && !uiPreferences.hideLiveAndFinalScores &&
        match.homeScore != null && match.awayScore != null && match.homeScore > match.awayScore
    val awayIsWinner = isFinished && !uiPreferences.hideLiveAndFinalScores &&
        match.homeScore != null && match.awayScore != null && match.awayScore > match.homeScore
    val isDecidedFinish = isFinished && !uiPreferences.hideLiveAndFinalScores &&
        match.homeScore != null && match.awayScore != null && match.homeScore != match.awayScore

    val dynamicKickoffTime = remember(
        match.kickoffEpochMs,
        match.kickoffTimeFormatted,
        selectedCountryZone,
        manualTimeOffsetMinutes,
        uiPreferences.use24HourFormat
    ) {
        formatKickoffDisplayTime(
            kickoffEpochMs = match.kickoffEpochMs,
            fallbackFormattedTime = match.kickoffTimeFormatted,
            zone = selectedCountryZone,
            manualOffsetMinutes = manualTimeOffsetMinutes,
            use24Hour = uiPreferences.use24HourFormat
        )
    }

    val staticLiveReadout = remember(match.matchId, match.liveMinuteOrBadge, match.status, utcOffsetBadge, dynamicKickoffTime) {
        if (match.status == MatchStatus.LIVE) {
            parseLiveMatchClockTelemetry(
                match = match,
                utcOffsetBadge = utcOffsetBadge,
                elapsedSecondOffset = 0,
                dynamicKickoffTime = dynamicKickoffTime
            ).heroReadout
        } else {
            ""
        }
    }

    val cardShape = RoundedCornerShape(14.dp)
    val compAccent = resolveCompetitionAccentColor(match.tournamentId)
    val showStatusIndicator = isLive || hasFavTeam || isCancelled
    val statusIndicatorColor = when {
        isLive -> KickoffLiveCrimson
        isCancelled -> KickoffLiveCrimson.copy(alpha = 0.72f)
        else -> KickoffTrophyGold
    }
    val cardTopSpacing = if (uiPreferences.compactCardDensity) 6.dp else 8.dp
    val cardSurfaceBrush = if (isLive) {
        Brush.verticalGradient(
            listOf(
                KickoffCanopyElevated.copy(alpha = 0.88f),
                KickoffTurfSurface
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                KickoffTurfSurface,
                KickoffPitchBlack.copy(alpha = 0.92f)
            )
        )
    }

    val parsedLiveMinuteInt = remember(match.liveMinuteOrBadge, match.status) {
        if (isHalftime) 45
        else Regex("""\d+""").find(match.liveMinuteOrBadge)?.value?.toIntOrNull()
    }
    val liveProgressFraction = remember(parsedLiveMinuteInt) {
        computeLiveProgressFraction(parsedLiveMinuteInt)
    }
    val fontScale = LocalDensity.current.fontScale

    Surface(
        color = KickoffTurfSurface,
        shape = cardShape,
        border = BorderStroke(
            width = if (isLive) 1.dp else 0.85.dp,
            color = when {
                isLive -> KickoffLiveCrimson.copy(alpha = 0.40f)
                hasFavTeam -> KickoffTrophyGold.copy(alpha = 0.46f)
                else -> KickoffEmeraldBorder.copy(alpha = 0.62f)
            }
        ),
        shadowElevation = if (isLive) 3.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = if (isInsidePinnedSection) 0.dp else 14.dp,
                end = if (isInsidePinnedSection) 0.dp else 14.dp,
                top = cardTopSpacing
            )
            .clip(cardShape)
            .luxuryFocusableCard(
                accentColor = KickoffFloodlightVolt,
                shape = cardShape,
                onClick = onOpenDossier
            )
            .testTag("match_card_${match.matchId}")
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .background(cardSurfaceBrush)
        ) {
            val cardWidth = maxWidth
            val isNarrowCard = cardWidth < 340.dp
            val isUltraScaled = cardWidth < 305.dp || fontScale >= 1.75f
            val shouldReflowFooter = cardWidth < 350.dp || fontScale >= 1.3f

            Column(modifier = Modifier.fillMaxWidth()) {
                // Thin 2.dp Live Progress Accent Rail
                if (isLive) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .background(KickoffLiveCrimson.copy(alpha = 0.22f))
                            .testTag("match_live_progress_rail_${match.matchId}")
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(liveProgressFraction)
                                .fillMaxHeight()
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(KickoffPitchEmerald.copy(alpha = 0.85f), KickoffLiveCrimson)
                                    )
                                )
                        )
                    }
                }

                // TIER 1: Match Scoreboard Stage (Standard vs Compact)
                if (uiPreferences.compactCardDensity) {
                    val renderCompactTeamRow: @Composable (
                        badgeUrl: String,
                        teamName: String,
                        isFavorite: Boolean,
                        isWinner: Boolean,
                        redCards: Int,
                        redCardTag: String
                    ) -> Unit = { badgeUrl, teamName, isFavorite, isWinner, redCards, redCardTag ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            TeamCrestImage(
                                badgeUrl = badgeUrl,
                                teamName = teamName,
                                sizeDp = 24
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = teamName,
                                color = when {
                                    isDecidedFinish && !isWinner -> KickoffFloodlightWhite.copy(alpha = 0.62f)
                                    isFavorite -> KickoffFloodlightVolt
                                    else -> KickoffFloodlightWhite
                                },
                                fontSize = 13.5.sp,
                                lineHeight = 17.sp,
                                fontWeight = if (isWinner || isLive || isFavorite) FontWeight.ExtraBold else FontWeight.SemiBold,
                                maxLines = if (fontScale >= 1.3f) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (isFavorite) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = null,
                                    tint = KickoffTrophyGold,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                            if (redCards > 0) {
                                Spacer(modifier = Modifier.width(5.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.testTag(redCardTag)
                                ) {
                                    KickoffBookingCardIcon(isRedCard = true, modifier = Modifier.size(9.5.dp))
                                    if (redCards > 1) {
                                        Spacer(modifier = Modifier.width(2.dp))
                                        Text(
                                            text = "$redCards",
                                            color = KickoffLiveCrimson,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            style = TabularNumeralTextStyle
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (isUltraScaled) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("open_match_center_${match.matchId}"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                renderCompactTeamRow(
                                    match.homeTeamBadge,
                                    match.homeTeamName,
                                    isHomeTeamFavorite,
                                    homeIsWinner,
                                    match.homeRedCards,
                                    "home_red_card_badge_${match.matchId}"
                                )
                                renderCompactTeamRow(
                                    match.awayTeamBadge,
                                    match.awayTeamName,
                                    isAwayTeamFavorite,
                                    awayIsWinner,
                                    match.awayRedCards,
                                    "away_red_card_badge_${match.matchId}"
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MatchCardBroadcastScoreStage(
                                    match = match,
                                    dynamicKickoffTime = dynamicKickoffTime,
                                    liveReadout = staticLiveReadout,
                                    compAccent = compAccent,
                                    stageWidthDp = 82,
                                    hideScores = uiPreferences.hideLiveAndFinalScores,
                                    isHalftime = isHalftime,
                                    homeIsWinner = homeIsWinner,
                                    awayIsWinner = awayIsWinner,
                                    isDecidedFinish = isDecidedFinish,
                                    utcOffsetBadge = utcOffsetBadge,
                                    liveClockTickMs = liveClockTickMs,
                                    isTvStage = false
                                )
                            }
                        }
                    } else {
                        // Compact Mode: Two aligned team rows on start + single trailing score/time stage
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 66.dp)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("open_match_center_${match.matchId}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (showStatusIndicator) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(38.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(statusIndicatorColor)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                renderCompactTeamRow(
                                    match.homeTeamBadge,
                                    match.homeTeamName,
                                    isHomeTeamFavorite,
                                    homeIsWinner,
                                    match.homeRedCards,
                                    "home_red_card_badge_${match.matchId}"
                                )
                                renderCompactTeamRow(
                                    match.awayTeamBadge,
                                    match.awayTeamName,
                                    isAwayTeamFavorite,
                                    awayIsWinner,
                                    match.awayRedCards,
                                    "away_red_card_badge_${match.matchId}"
                                )
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            MatchCardBroadcastScoreStage(
                                match = match,
                                dynamicKickoffTime = dynamicKickoffTime,
                                liveReadout = staticLiveReadout,
                                compAccent = compAccent,
                                stageWidthDp = if (isNarrowCard) 74 else 84,
                                hideScores = uiPreferences.hideLiveAndFinalScores,
                                isHalftime = isHalftime,
                                homeIsWinner = homeIsWinner,
                                awayIsWinner = awayIsWinner,
                                isDecidedFinish = isDecidedFinish,
                                utcOffsetBadge = utcOffsetBadge,
                                liveClockTickMs = liveClockTickMs,
                                isTvStage = false
                            )
                        }
                    }
                } else {
                    // Standard Mode: Equal-width team columns with crests above centered team names + single central score/time stage
                    val standardCrestSize = if (isNarrowCard) 38 else 44
                    val renderStandardTeamColumn: @Composable (
                        modifier: Modifier,
                        badgeUrl: String,
                        teamName: String,
                        isFavorite: Boolean,
                        isWinner: Boolean,
                        redCards: Int,
                        redCardTag: String
                    ) -> Unit = { colModifier, badgeUrl, teamName, isFavorite, isWinner, redCards, redCardTag ->
                        Column(
                            modifier = colModifier,
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            TeamCrestImage(
                                badgeUrl = badgeUrl,
                                teamName = teamName,
                                sizeDp = standardCrestSize
                            )
                            Spacer(modifier = Modifier.height(7.dp))
                            Text(
                                text = teamName,
                                color = when {
                                    isDecidedFinish && !isWinner -> KickoffFloodlightWhite.copy(alpha = 0.62f)
                                    isFavorite -> KickoffFloodlightVolt
                                    else -> KickoffFloodlightWhite
                                },
                                fontSize = if (isNarrowCard) 13.sp else 14.sp,
                                lineHeight = 17.5.sp,
                                letterSpacing = (-0.1).sp,
                                fontWeight = if (isWinner || isLive || isFavorite) FontWeight.ExtraBold else FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                            if (isFavorite || redCards > 0) {
                                Spacer(modifier = Modifier.height(3.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
                                ) {
                                    if (isFavorite) {
                                        Icon(
                                            imageVector = Icons.Default.Star,
                                            contentDescription = null,
                                            tint = KickoffTrophyGold,
                                            modifier = Modifier.size(11.dp)
                                        )
                                    }
                                    if (redCards > 0) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.testTag(redCardTag)
                                        ) {
                                            KickoffBookingCardIcon(
                                                isRedCard = true,
                                                modifier = Modifier.size(9.5.dp)
                                            )
                                            if (redCards > 1) {
                                                Spacer(modifier = Modifier.width(2.dp))
                                                Text(
                                                    text = "$redCards",
                                                    color = KickoffLiveCrimson,
                                                    fontSize = 8.5.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    style = TabularNumeralTextStyle
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (isUltraScaled) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                                .testTag("open_match_center_${match.matchId}"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MatchCardBroadcastScoreStage(
                                match = match,
                                dynamicKickoffTime = dynamicKickoffTime,
                                liveReadout = staticLiveReadout,
                                compAccent = compAccent,
                                stageWidthDp = 92,
                                hideScores = uiPreferences.hideLiveAndFinalScores,
                                isHalftime = isHalftime,
                                homeIsWinner = homeIsWinner,
                                awayIsWinner = awayIsWinner,
                                isDecidedFinish = isDecidedFinish,
                                utcOffsetBadge = utcOffsetBadge,
                                liveClockTickMs = liveClockTickMs,
                                isTvStage = false
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                renderStandardTeamColumn(
                                    Modifier.weight(1f),
                                    match.homeTeamBadge,
                                    match.homeTeamName,
                                    isHomeTeamFavorite,
                                    homeIsWinner,
                                    match.homeRedCards,
                                    "home_red_card_badge_${match.matchId}"
                                )
                                renderStandardTeamColumn(
                                    Modifier.weight(1f),
                                    match.awayTeamBadge,
                                    match.awayTeamName,
                                    isAwayTeamFavorite,
                                    awayIsWinner,
                                    match.awayRedCards,
                                    "away_red_card_badge_${match.matchId}"
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 96.dp)
                                .padding(horizontal = 12.dp, vertical = 14.dp)
                                .testTag("open_match_center_${match.matchId}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            renderStandardTeamColumn(
                                Modifier
                                    .weight(1f)
                                    .padding(end = 6.dp),
                                match.homeTeamBadge,
                                match.homeTeamName,
                                isHomeTeamFavorite,
                                homeIsWinner,
                                match.homeRedCards,
                                "home_red_card_badge_${match.matchId}"
                            )

                            MatchCardBroadcastScoreStage(
                                match = match,
                                dynamicKickoffTime = dynamicKickoffTime,
                                liveReadout = staticLiveReadout,
                                compAccent = compAccent,
                                stageWidthDp = if (isNarrowCard) 80 else 92,
                                hideScores = uiPreferences.hideLiveAndFinalScores,
                                isHalftime = isHalftime,
                                homeIsWinner = homeIsWinner,
                                awayIsWinner = awayIsWinner,
                                isDecidedFinish = isDecidedFinish,
                                utcOffsetBadge = utcOffsetBadge,
                                liveClockTickMs = liveClockTickMs,
                                isTvStage = false
                            )

                            renderStandardTeamColumn(
                                Modifier
                                    .weight(1f)
                                    .padding(start = 6.dp),
                                match.awayTeamBadge,
                                match.awayTeamName,
                                isAwayTeamFavorite,
                                awayIsWinner,
                                match.awayRedCards,
                                "away_red_card_badge_${match.matchId}"
                            )
                        }
                    }
                }

                // HAIRLINE DIVIDER BETWEEN TIER 1 SCOREBOARD AND TIER 2 RECESSED FOOTER
                HorizontalDivider(
                    thickness = 0.6.dp,
                    color = KickoffEmeraldBorder.copy(alpha = 0.42f)
                )

                // TIER 2: ADAPTIVE RECESSED BROADCAST & ACTION FOOTER (>=48dp touch targets)
                val renderBroadcasterMetadata: @Composable (Modifier) -> Unit = { metaModifier ->
                    if (sanitizedPrimaryBroadcaster.isNotBlank()) {
                        if (shouldReflowFooter) {
                            FlowRow(
                                modifier = metaModifier,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Surface(
                                    color = broadcasterIdentity.containerColor,
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(0.75.dp, broadcasterIdentity.borderColor)
                                ) {
                                    Text(
                                        text = broadcasterIdentity.providerShortTag,
                                        color = broadcasterIdentity.textColor,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                                    )
                                }
                                if (cleanChannelSuffix.isNotBlank()) {
                                    Text(
                                        text = cleanChannelSuffix,
                                        color = KickoffMistSilver,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.align(Alignment.CenterVertically)
                                    )
                                }
                                if (additionalBroadcasterCount > 0) {
                                    Surface(
                                        color = KickoffCanopyElevated.copy(alpha = 0.78f),
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(0.7.dp, KickoffEmeraldBorder.copy(alpha = 0.55f))
                                    ) {
                                        Text(
                                            text = "+$additionalBroadcasterCount",
                                            color = KickoffMistSilver,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            style = TabularNumeralTextStyle,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                                        )
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = metaModifier,
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    color = broadcasterIdentity.containerColor,
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(0.75.dp, broadcasterIdentity.borderColor)
                                ) {
                                    Text(
                                        text = broadcasterIdentity.providerShortTag,
                                        color = broadcasterIdentity.textColor,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                                    )
                                }
                                if (cleanChannelSuffix.isNotBlank()) {
                                    Text(
                                        text = cleanChannelSuffix,
                                        color = KickoffMistSilver,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                }
                                if (additionalBroadcasterCount > 0) {
                                    Surface(
                                        color = KickoffCanopyElevated.copy(alpha = 0.78f),
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(0.7.dp, KickoffEmeraldBorder.copy(alpha = 0.55f))
                                    ) {
                                        Text(
                                            text = "+$additionalBroadcasterCount",
                                            color = KickoffMistSilver,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            style = TabularNumeralTextStyle,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "TV TBA",
                            color = KickoffSlateMuted,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            modifier = metaModifier
                        )
                    }
                }

                val renderFooterActions: @Composable () -> Unit = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { onTogglePinMatch() }
                                .testTag("pin_match_btn_${match.matchId}")
                        ) {
                            Icon(
                                imageVector = if (isMatchPinned || hasFavTeam) Icons.Default.Star else Icons.Default.StarBorder,
                                contentDescription = if (isMatchPinned) "Unpin Match" else "Pin Match",
                                tint = when {
                                    isMatchPinned -> KickoffTrophyGold
                                    hasFavTeam -> KickoffPitchEmerald
                                    else -> KickoffMistSilver.copy(alpha = 0.62f)
                                },
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        if (resolvedWatchAction.kind != WatchActionKind.NONE) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .widthIn(min = 48.dp)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        when (resolvedWatchAction.kind) {
                                            WatchActionKind.WATCH_LIVE,
                                            WatchActionKind.WATCH_MULTI,
                                            WatchActionKind.PRE_MATCH,
                                            WatchActionKind.FIND_STREAM,
                                            WatchActionKind.STREAM_OFFLINE -> {
                                                val lookupChannel = resolvedBroadcasters.primary?.lookupChannelName.orEmpty()
                                                if (lookupChannel.isNotBlank()) {
                                                    onWatchBeinClicked(lookupChannel)
                                                } else {
                                                    onOpenDossier()
                                                }
                                            }
                                            WatchActionKind.REMIND -> onTogglePinMatch()
                                            WatchActionKind.STATS,
                                            WatchActionKind.DETAILS,
                                            WatchActionKind.STATUS -> onOpenDossier()
                                            WatchActionKind.NONE -> Unit
                                        }
                                    }
                                    .testTag("watch_bein_btn_${match.matchId}")
                            ) {
                                Surface(
                                    color = if (resolvedWatchAction.isPrimaryWatch) {
                                        KickoffPitchEmerald
                                    } else {
                                        KickoffGlassWell.copy(alpha = 0.55f)
                                    },
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(
                                        width = if (resolvedWatchAction.isPrimaryWatch) 1.dp else 0.85.dp,
                                        color = when {
                                            resolvedWatchAction.isPrimaryWatch -> KickoffFloodlightVolt.copy(alpha = 0.72f)
                                            resolvedWatchAction.kind == WatchActionKind.PRE_MATCH -> KickoffPitchEmerald.copy(alpha = 0.65f)
                                            resolvedWatchAction.kind == WatchActionKind.REMIND -> KickoffEmeraldBorder.copy(alpha = 0.72f)
                                            else -> KickoffRowDivider.copy(alpha = 0.68f)
                                        }
                                    ),
                                    modifier = Modifier.heightIn(min = 34.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        if (resolvedWatchAction.isPrimaryWatch || resolvedWatchAction.kind == WatchActionKind.PRE_MATCH) {
                                            Icon(
                                                imageVector = Icons.Default.PlayArrow,
                                                contentDescription = null,
                                                tint = if (resolvedWatchAction.isPrimaryWatch) KickoffPitchBlack else KickoffPitchEmerald,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(modifier = Modifier.width(3.dp))
                                        }
                                        Text(
                                            text = resolvedWatchAction.label,
                                            color = when {
                                                resolvedWatchAction.isPrimaryWatch -> KickoffPitchBlack
                                                resolvedWatchAction.kind == WatchActionKind.PRE_MATCH -> KickoffFloodlightWhite
                                                else -> KickoffMistSilver
                                            },
                                            fontSize = 11.5.sp,
                                            fontWeight = if (resolvedWatchAction.isPrimaryWatch) FontWeight.ExtraBold else FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (shouldReflowFooter) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(KickoffPitchBlack.copy(alpha = 0.38f))
                            .padding(start = 12.dp, end = 10.dp, top = 8.dp, bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        renderBroadcasterMetadata(Modifier.fillMaxWidth())
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            renderFooterActions()
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .background(KickoffPitchBlack.copy(alpha = 0.38f))
                            .padding(start = 12.dp, end = 10.dp, top = 2.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        renderBroadcasterMetadata(Modifier.weight(1f, fill = false))
                        Spacer(modifier = Modifier.width(8.dp))
                        renderFooterActions()
                    }
                }
            }
        }
    }
}

// =========================================================================
// ANDROID TV 10-FOOT WIDESCREEN STADIUM SPLIT-BOARD (`SetPlayEdition.TV`)
// =========================================================================

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TvKickoffStadiumScreen(
    syncProgress: SyncProgress,
    activeGoalAlert: LiveGoalAlertEvent?,
    kickoffSourceAlert: String?,
    unhealthySourcesCount: Int = 0,
    selectedCountryZone: UserCountryZone,
    selectedSeasonTimeMode: SeasonTimeMode,
    manualTimeOffsetMinutes: Int = 0,
    use24HourFormat: Boolean = true,
    hideLiveAndFinalScores: Boolean = false,
    selectedMatchDay: MatchDayTab,
    selectedCompetitionCategory: CompetitionCategory?,
    selectedTournamentFilter: String,
    sortByKickoffTime: Boolean = false,
    collapsedTournamentIds: Set<String> = emptySet(),
    matchesByDay: Map<MatchDayTab, List<FootballMatch>>,
    activeDayMatches: List<FootballMatch>,
    sortedVisibleMatches: List<FootballMatch>,
    chronologicalSections: List<ChronologicalTournamentSection>,
    favoriteTeams: List<FavoriteTeamEntity>,
    tournamentPreferences: List<TournamentPreferenceEntity>,
    tournamentCategoryMap: Map<String, CompetitionCategory>,
    pinnedMatchIds: Set<String>,
    liveMatchesCount: Int,
    isLoadingMatches: Boolean,
    liveScoreSyncState: LiveScoreSyncState = LiveScoreSyncState(),
    liveClockTickMs: Long = System.currentTimeMillis(),
    isOverlayOpen: Boolean = false,
    onSelectMatchDay: (MatchDayTab) -> Unit,
    onSelectCategory: (CompetitionCategory?) -> Unit,
    onSelectFilter: (String) -> Unit,
    onToggleSortMode: () -> Unit = {},
    onToggleTournamentCollapsed: (String) -> Unit = {},
    onToggleTournamentPinned: (String) -> Unit = {},
    onOpenCountryZoneModal: () -> Unit,
    onOpenCustomizeModal: (Int) -> Unit,
    onRefreshMatches: () -> Unit,
    onOpenDossier: (FootballMatch) -> Unit,
    onWatchChannel: (FootballMatch, String) -> Unit,
    onTogglePinMatch: (String) -> Unit,
    onResetFilter: () -> Unit,
    onDismissGoalAlert: () -> Unit,
    onDismissSourceAlert: () -> Unit,
    onOpenDateSelectorModal: () -> Unit = {},
    onOpenCompetitionsSelectorModal: () -> Unit = {}
) {
    var focusedTvMatch by remember(sortedVisibleMatches) {
        mutableStateOf(sortedVisibleMatches.firstOrNull())
    }
    var channelPickerMatch by remember { mutableStateOf<FootballMatch?>(null) }
    val visibleSevenDays = remember { MatchDayTab.FORWARD_SEVEN_DAYS }
    val gridListState = rememberLazyListState()
    val matchFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val headerFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val dayFocusRequesters = remember {
        MatchDayTab.FORWARD_SEVEN_DAYS.associateWith { FocusRequester() }
    }
    var lastFocusedMatchId by remember { mutableStateOf<String?>(null) }
    var lastFocusedTournamentId by remember { mutableStateOf<String?>(null) }
    var lastFocusedMatchIndex by remember { mutableIntStateOf(0) }
    var hadGridFocus by remember { mutableStateOf(false) }
    var activeColumnCount by remember { mutableIntStateOf(2) }
    var wasOverlayOpen by remember { mutableStateOf(false) }
    val anyTvOverlayOpen = isOverlayOpen || channelPickerMatch != null

    val visibleMatchIds = remember(sortedVisibleMatches) {
        sortedVisibleMatches.map { it.matchId }
    }
    val visibleSectionIds = remember(chronologicalSections) {
        chronologicalSections.map { it.tournamentId }
    }

    LaunchedEffect(visibleMatchIds, visibleSectionIds) {
        val activeMatchSet = visibleMatchIds.toSet()
        matchFocusRequesters.keys.retainAll(activeMatchSet)
        val activeSectionSet = visibleSectionIds.toSet()
        headerFocusRequesters.keys.retainAll(activeSectionSet)
    }

    LaunchedEffect(
        anyTvOverlayOpen,
        visibleMatchIds,
        visibleSectionIds,
        collapsedTournamentIds,
        sortByKickoffTime
    ) {
        val effectiveCollapsedIds = if (sortByKickoffTime) emptySet() else collapsedTournamentIds
        val overlayJustClosed = wasOverlayOpen && !anyTvOverlayOpen
        val focusedMatchStillPresent = lastFocusedMatchId != null &&
            lastFocusedMatchId in visibleMatchIds &&
            sortedVisibleMatches.firstOrNull { it.matchId == lastFocusedMatchId }?.tournamentId !in effectiveCollapsedIds
        val focusedMatchVanished = !anyTvOverlayOpen && hadGridFocus && lastFocusedMatchId != null && !focusedMatchStillPresent
        wasOverlayOpen = anyTvOverlayOpen

        if (overlayJustClosed || focusedMatchVanished) {
            val target = resolveTvFocusRestorationTarget(
                preferredMatchId = lastFocusedMatchId ?: focusedTvMatch?.matchId,
                preferredTournamentId = lastFocusedTournamentId ?: focusedTvMatch?.tournamentId,
                lastKnownMatchIndex = lastFocusedMatchIndex,
                visibleMatches = sortedVisibleMatches,
                visibleSectionTournamentIds = visibleSectionIds,
                collapsedTournamentIds = effectiveCollapsedIds,
                selectedDay = selectedMatchDay,
                sortByKickoffTime = sortByKickoffTime
            )
            when (target) {
                is TvFocusRestorationTarget.Match -> {
                    lastFocusedMatchId = target.matchId
                    focusedTvMatch = sortedVisibleMatches.firstOrNull { it.matchId == target.matchId }
                    lastFocusedTournamentId = focusedTvMatch?.tournamentId
                }
                is TvFocusRestorationTarget.TournamentHeader -> {
                    lastFocusedMatchId = null
                    lastFocusedTournamentId = target.tournamentId
                }
                is TvFocusRestorationTarget.SelectedDate -> {
                    lastFocusedMatchId = null
                    hadGridFocus = false
                }
            }

            val scrollIndex = resolveTvLazyColumnTargetIndex(
                target = target,
                sortByKickoffTime = sortByKickoffTime,
                sortedVisibleMatches = sortedVisibleMatches,
                chronologicalSections = chronologicalSections,
                collapsedTournamentIds = effectiveCollapsedIds,
                columnCount = activeColumnCount
            )
            if (scrollIndex >= 0) {
                runCatching { gridListState.scrollToItem(scrollIndex) }
            }
            withFrameNanos { }
            withFrameNanos { }
            if (!anyTvOverlayOpen) {
                when (target) {
                    is TvFocusRestorationTarget.Match -> {
                        matchFocusRequesters[target.matchId]?.let { requester ->
                            runCatching { requester.requestFocus() }
                        }
                    }
                    is TvFocusRestorationTarget.TournamentHeader -> {
                        headerFocusRequesters[target.tournamentId]?.let { requester ->
                            runCatching { requester.requestFocus() }
                        }
                    }
                    is TvFocusRestorationTarget.SelectedDate -> {
                        dayFocusRequesters[target.day]?.let { requester ->
                            runCatching { requester.requestFocus() }
                        }
                    }
                }
            }
        }
    }

    val pinnedTournamentIds = remember(tournamentPreferences) {
        tournamentPreferences.filter { it.isPinned }.map { it.tournamentId }.toSet()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(KickoffPitchBlack)
                .onPreviewKeyEvent { keyEvent ->
                    val native = keyEvent.nativeKeyEvent
                    if (native.action == KeyEvent.ACTION_DOWN) {
                        val idx = visibleSevenDays.indexOf(selectedMatchDay)
                            .takeIf { it >= 0 }
                            ?: 0
                        when (native.keyCode) {
                            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                                if (idx > 0) {
                                    onSelectMatchDay(visibleSevenDays[idx - 1])
                                    return@onPreviewKeyEvent true
                                }
                            }
                            KeyEvent.KEYCODE_MEDIA_NEXT -> {
                                if (idx < visibleSevenDays.lastIndex) {
                                    onSelectMatchDay(visibleSevenDays[idx + 1])
                                    return@onPreviewKeyEvent true
                                }
                            }
                        }
                    }
                    false
                }
        ) {
            SyncBanner(syncProgress = syncProgress)

            if (!hideLiveAndFinalScores) {
                activeGoalAlert?.let { alert ->
                    KickoffLiveGoalAlertBanner(
                        alert = alert,
                        isTv = true,
                        onOpenDossier = {
                            onDismissGoalAlert()
                            val primaryLookup = resolveKickoffBroadcasterOptions(alert.match).primary?.lookupChannelName
                            if (!primaryLookup.isNullOrBlank()) {
                                onWatchChannel(alert.match, primaryLookup)
                            }
                        },
                        onDismiss = onDismissGoalAlert
                    )
                }
            }

            // Single-row TV top utility bar wrapped in focusGroup()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusGroup()
            ) {
                TvKickoffUtilityHeader(
                    selectedCountryZone = selectedCountryZone,
                    manualTimeOffsetMinutes = manualTimeOffsetMinutes,
                    selectedMatchDay = selectedMatchDay,
                    selectedTournamentFilter = selectedTournamentFilter,
                    activeDayMatches = activeDayMatches,
                    totalVisibleMatchesCount = sortedVisibleMatches.size,
                    favoriteTeamsCount = favoriteTeams.size,
                    liveMatchesCount = liveMatchesCount,
                    isLoadingMatches = isLoadingMatches,
                    liveScoreSyncState = liveScoreSyncState,
                    sortByKickoffTime = sortByKickoffTime,
                    onToggleSortMode = onToggleSortMode,
                    onToggleLiveFilter = {
                        if (selectedTournamentFilter == "LIVE") {
                            onSelectFilter("ALL")
                        } else {
                            if (selectedMatchDay != MatchDayTab.TODAY) {
                                onSelectMatchDay(MatchDayTab.TODAY)
                            }
                            onSelectFilter("LIVE")
                        }
                    },
                    onOpenCountryZoneModal = { onOpenCustomizeModal(1) },
                    onOpenCompetitionsSelectorModal = onOpenCompetitionsSelectorModal,
                    onRefreshMatches = onRefreshMatches
                )
            }

            // Clean 7-Day TV Date Strip matching Mobile's 7-day model & per-day stats
            TvSevenDayDateStrip(
                selectedDay = selectedMatchDay,
                selectedCountryZone = selectedCountryZone,
                matchesByDay = matchesByDay,
                dayFocusRequesters = dayFocusRequesters,
                onSelectDay = onSelectMatchDay
            )

            val hasStaleSnapshotTv = activeDayMatches.isNotEmpty() &&
                activeDayMatches.any { it.dataFreshness == DataFreshness.STALE }
            if (hasStaleSnapshotTv) {
                KickoffStaleSnapshotBanner(
                    activeEdition = SetPlayEdition.TV,
                    onRefreshMatches = onRefreshMatches
                )
            }

            // Adaptive 1- or 2-column living-room TV fixture grid
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                val columnCount = resolveTvKickoffColumnCount(
                    availableWidthDp = maxWidth,
                    fontScale = LocalDensity.current.fontScale
                )
                LaunchedEffect(columnCount) {
                    activeColumnCount = columnCount
                }

                LazyColumn(
                    state = gridListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .focusGroup()
                        .focusRestorer()
                        .testTag("match_center_list"),
                    contentPadding = PaddingValues(bottom = 52.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (chronologicalSections.isEmpty()) {
                        item(key = "tv_empty_matches", contentType = "empty") {
                            EmptyMatchesCard(
                                selectedFilter = selectedTournamentFilter,
                                onResetFilter = onResetFilter,
                                onOpenCustomize = { onOpenCustomizeModal(0) },
                                selectedDay = selectedMatchDay,
                                selectedCountryZone = selectedCountryZone,
                                matchesByDay = matchesByDay,
                                onSelectDay = onSelectMatchDay
                            )
                        }
                    } else if (sortByKickoffTime) {
                        val flatTimeRows = sortedVisibleMatches.chunked(columnCount)
                        itemsIndexed(
                            items = flatTimeRows,
                            key = { rowIdx, rowMatches -> "tv_time_row_${columnCount}_${rowIdx}_${rowMatches.first().matchId}" },
                            contentType = { _, _ -> "match_pair" }
                        ) { _, rowMatches ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                rowMatches.forEach { match ->
                                    val itemRequester = remember(match.matchId) {
                                        matchFocusRequesters.getOrPut(match.matchId) { FocusRequester() }
                                    }
                                    val resolvedForMatch = remember(
                                        match.matchId,
                                        match.beinChannel,
                                        match.sourceTvChannels,
                                        match.fallbackMenaChannels,
                                        match.userPlaylistChannels
                                    ) {
                                        resolveTvBroadcasterOptions(match)
                                    }
                                    TvWidescreenMatchGridCard(
                                        match = match,
                                        selectedCountryZone = selectedCountryZone,
                                        selectedSeasonTimeMode = selectedSeasonTimeMode,
                                        manualTimeOffsetMinutes = manualTimeOffsetMinutes,
                                        use24HourFormat = use24HourFormat,
                                        hideScores = hideLiveAndFinalScores,
                                        liveClockTickMs = liveClockTickMs,
                                        isSelectedInStudio = false,
                                        onFocused = {
                                            focusedTvMatch = match
                                            lastFocusedMatchId = match.matchId
                                            lastFocusedTournamentId = match.tournamentId
                                            lastFocusedMatchIndex = sortedVisibleMatches
                                                .indexOfFirst { it.matchId == match.matchId }
                                                .coerceAtLeast(0)
                                            hadGridFocus = true
                                        },
                                        onWatchClick = {
                                            lastFocusedMatchId = match.matchId
                                            lastFocusedTournamentId = match.tournamentId
                                            hadGridFocus = true
                                            val primaryLookup = resolvedForMatch.primary?.lookupChannelName
                                            if (!primaryLookup.isNullOrBlank()) {
                                                onWatchChannel(match, primaryLookup)
                                            }
                                        },
                                        onOpenChannelPicker = {
                                            lastFocusedMatchId = match.matchId
                                            lastFocusedTournamentId = match.tournamentId
                                            hadGridFocus = true
                                            channelPickerMatch = match
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .focusRequester(itemRequester)
                                    )
                                }
                                if (columnCount == 2 && rowMatches.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }

                        item(key = "tv_kickoff_version_footer", contentType = "footer") {
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp, bottom = 8.dp, start = 4.dp)
                            ) {
                                Text(
                                    text = "SetPlay ${BuildConfig.VERSION_NAME} • TV Edition",
                                    color = KickoffMistSilver.copy(alpha = 0.56f),
                                    fontSize = resolveKickoffTextSp(true, 12f, isBadge = true).sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.4.sp,
                                    modifier = Modifier.testTag("tv_kickoff_version_footer")
                                )
                            }
                        }
                    } else {
                        chronologicalSections.forEachIndexed { sectionIndex, section ->
                            val firstMatch = section.matches.first()
                            val compAccent = resolveCompetitionAccentColor(section.tournamentId)
                            val sectionLiveCount = section.matches.count { it.status == MatchStatus.LIVE || it.status == MatchStatus.HALFTIME }
                            val regionSubtitle = firstMatch.tournamentRegion.trim().ifBlank { "INTERNATIONAL" }.uppercase(Locale.US)
                            val isCollapsed = collapsedTournamentIds.contains(section.tournamentId)
                            val isPinnedSection = pinnedTournamentIds.contains(section.tournamentId)

                            // Focusable Interactive TV Shelf Header (OK collapses/expands, Long-Press OK pins)
                            item(
                                key = "tv_header_${section.sectionKey}",
                                contentType = "competition_header"
                            ) {
                                val headerRequester = remember(section.tournamentId) {
                                    headerFocusRequesters.getOrPut(section.tournamentId) { FocusRequester() }
                                }
                                var isHeaderFocused by remember(section.sectionKey) { mutableStateOf(false) }
                                val isReducedMotion = LocalReducedMotion.current
                                Surface(
                                    color = if (isHeaderFocused) KickoffStadiumForest else KickoffCanopyElevated,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(
                                        width = if (isHeaderFocused) 2.dp else 0.9.dp,
                                        color = when {
                                            isHeaderFocused -> KickoffFloodlightVolt
                                            sectionLiveCount > 0 -> KickoffLiveCrimson.copy(alpha = 0.65f)
                                            else -> KickoffEmeraldBorder
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = if (sectionIndex == 0) 6.dp else 18.dp, bottom = 2.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .focusRequester(headerRequester)
                                        .onFocusChanged { state ->
                                            isHeaderFocused = state.isFocused
                                            if (state.isFocused) {
                                                lastFocusedTournamentId = section.tournamentId
                                                hadGridFocus = true
                                            }
                                        }
                                        .tvFocusableAction(
                                            accentColor = KickoffFloodlightVolt,
                                            shape = RoundedCornerShape(12.dp),
                                            focusedScale = if (isReducedMotion) 1f else 1.015f,
                                            onClick = { onToggleTournamentCollapsed(section.tournamentId) },
                                            onLongPress = { onToggleTournamentPinned(section.tournamentId) }
                                        )
                                        .semantics { heading() }
                                        .testTag("tournament_header_${section.tournamentId}")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 56.dp)
                                            .background(
                                                Brush.horizontalGradient(
                                                    listOf(
                                                        compAccent.copy(alpha = if (isHeaderFocused) 0.24f else 0.16f),
                                                        if (isHeaderFocused) KickoffStadiumForest else KickoffCanopyElevated,
                                                        KickoffTurfSurface
                                                    )
                                                )
                                            )
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.5.dp)
                                                .height(32.dp)
                                                .clip(RoundedCornerShape(50))
                                                .background(compAccent)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        TournamentLogoMedallion(
                                            tournamentId = section.tournamentId,
                                            tournamentName = firstMatch.tournamentName,
                                            accentColor = compAccent,
                                            sizeDp = 34
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = firstMatch.tournamentName,
                                                    color = KickoffFloodlightWhite,
                                                    fontSize = 15.5.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                if (isPinnedSection) {
                                                    Icon(
                                                        imageVector = Icons.Default.PushPin,
                                                        contentDescription = "Pinned competition",
                                                        tint = KickoffTrophyGold,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = if (isHeaderFocused) {
                                                    "$regionSubtitle • OK ${if (isCollapsed) "Expand" else "Fold"} • Hold Pin"
                                                } else {
                                                    regionSubtitle
                                                },
                                                color = if (isHeaderFocused) KickoffFloodlightVolt else KickoffMistSilver,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 0.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Surface(
                                            color = if (sectionLiveCount > 0) KickoffLiveCrimson else KickoffGlassWell,
                                            shape = RoundedCornerShape(50),
                                            border = BorderStroke(
                                                0.7.dp,
                                                if (sectionLiveCount > 0) KickoffFloodlightWhite.copy(alpha = 0.5f) else KickoffEmeraldBorder
                                            )
                                        ) {
                                            Text(
                                                text = if (sectionLiveCount > 0) "$sectionLiveCount LIVE / ${section.matches.size}" else "${section.matches.size}",
                                                color = if (sectionLiveCount > 0) KickoffFloodlightWhite else KickoffMistSilver,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                style = TabularNumeralTextStyle,
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Icon(
                                            imageVector = Icons.Default.ExpandMore,
                                            contentDescription = if (isCollapsed) "Expand competition" else "Collapse competition",
                                            tint = if (isHeaderFocused) KickoffFloodlightVolt else KickoffMistSilver,
                                            modifier = Modifier
                                                .size(20.dp)
                                                .graphicsLayer { rotationZ = if (isCollapsed) -90f else 0f }
                                        )
                                    }
                                }
                            }

                            if (!isCollapsed) {
                                val chunkedRows = section.matches.chunked(columnCount)
                                itemsIndexed(
                                    items = chunkedRows,
                                    key = { rowIdx, rowMatches -> "tv_row_${columnCount}_${section.sectionKey}_${rowIdx}_${rowMatches.first().matchId}" },
                                    contentType = { _, _ -> "match_pair" }
                                ) { _, rowMatches ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        rowMatches.forEach { match ->
                                            val itemRequester = remember(match.matchId) {
                                                matchFocusRequesters.getOrPut(match.matchId) { FocusRequester() }
                                            }
                                            val resolvedForMatch = remember(
                                                match.matchId,
                                                match.beinChannel,
                                                match.sourceTvChannels,
                                                match.fallbackMenaChannels,
                                                match.userPlaylistChannels
                                            ) {
                                                resolveTvBroadcasterOptions(match)
                                            }
                                            TvWidescreenMatchGridCard(
                                                match = match,
                                                selectedCountryZone = selectedCountryZone,
                                                selectedSeasonTimeMode = selectedSeasonTimeMode,
                                                manualTimeOffsetMinutes = manualTimeOffsetMinutes,
                                                use24HourFormat = use24HourFormat,
                                                hideScores = hideLiveAndFinalScores,
                                                liveClockTickMs = liveClockTickMs,
                                                isSelectedInStudio = false,
                                                onFocused = {
                                                    focusedTvMatch = match
                                                    lastFocusedMatchId = match.matchId
                                                    lastFocusedTournamentId = match.tournamentId
                                                    lastFocusedMatchIndex = sortedVisibleMatches
                                                        .indexOfFirst { it.matchId == match.matchId }
                                                        .coerceAtLeast(0)
                                                    hadGridFocus = true
                                                },
                                                onWatchClick = {
                                                    lastFocusedMatchId = match.matchId
                                                    lastFocusedTournamentId = match.tournamentId
                                                    hadGridFocus = true
                                                    val primaryLookup = resolvedForMatch.primary?.lookupChannelName
                                                    if (!primaryLookup.isNullOrBlank()) {
                                                        onWatchChannel(match, primaryLookup)
                                                    }
                                                },
                                                onOpenChannelPicker = {
                                                    lastFocusedMatchId = match.matchId
                                                    lastFocusedTournamentId = match.tournamentId
                                                    hadGridFocus = true
                                                    channelPickerMatch = match
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .focusRequester(itemRequester)
                                            )
                                        }
                                        if (columnCount == 2 && rowMatches.size == 1) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }

                        // Subtle Android TV Kickoff Version Footer
                        item(key = "tv_kickoff_version_footer", contentType = "footer") {
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp, bottom = 8.dp, start = 4.dp)
                            ) {
                                Text(
                                    text = "SetPlay ${BuildConfig.VERSION_NAME} • TV Edition",
                                    color = KickoffMistSilver.copy(alpha = 0.56f),
                                    fontSize = resolveKickoffTextSp(true, 12f, isBadge = true).sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.4.sp,
                                    modifier = Modifier.testTag("tv_kickoff_version_footer")
                                )
                            }
                        }
                    }
                }
            }
        }

        // Long-Press OK TV Broadcaster Picker Drawer (single coordinated focus restoration owner in parent)
        channelPickerMatch?.let { pickerMatch ->
            TvMatchBroadcasterPickerDrawer(
                match = pickerMatch,
                restoreFocusRequester = null,
                onSelectChannel = { chosenChannel ->
                    channelPickerMatch = null
                    onWatchChannel(pickerMatch, chosenChannel)
                },
                onDismiss = { channelPickerMatch = null }
            )
        }
    }
}

/**
 * Full-width non-scrolling 7-Day Android TV Date Strip (`TODAY`, `TOM`, `+2..+6`)
 * sharing Mobile's 7-day window and independent per-day stats (`computePerDayMatchStats`)
 * with clear visual and semantic separation between selected date and keyboard focus.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TvSevenDayDateStrip(
    selectedDay: MatchDayTab,
    selectedCountryZone: UserCountryZone,
    matchesByDay: Map<MatchDayTab, List<FootballMatch>>,
    dayFocusRequesters: Map<MatchDayTab, FocusRequester> = emptyMap(),
    onSelectDay: (MatchDayTab) -> Unit
) {
    val sevenDays = remember { MatchDayTab.FORWARD_SEVEN_DAYS }
    val tzId = selectedCountryZone.timeZoneId
    val isReducedMotion = LocalReducedMotion.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .focusGroup()
            .focusRestorer()
            .testTag("five_day_timeline_ribbon"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        sevenDays.forEach { day ->
            val isSelected = day == selectedDay
            var isDayFocused by remember(day) { mutableStateOf(false) }
            val dayMatches = matchesByDay[day].orEmpty()
            val dayStats = remember(dayMatches) {
                computePerDayMatchStats(dayMatches)
            }
            val dayCount = dayStats.totalCount
            val hasLiveOnDay = dayStats.liveCount > 0
            val dayLabel = remember(day, tzId) {
                when (day) {
                    MatchDayTab.TODAY -> "TODAY"
                    MatchDayTab.TOMORROW -> "TOM"
                    else -> day.getShortDayCode(tzId)
                }
            }
            val dayNumber = remember(day, tzId) {
                day.getDayOfMonthNumber(tzId)
            }
            val statsLabel = when {
                hasLiveOnDay -> "$dayCount • ● ${dayStats.liveCount} LIVE"
                dayCount > 0 -> "$dayCount"
                else -> "—"
            }
            val dayRequester = dayFocusRequesters[day]

            Surface(
                color = when {
                    isSelected && isDayFocused -> KickoffStadiumForest
                    isSelected -> KickoffPitchEmerald.copy(alpha = 0.22f)
                    isDayFocused -> KickoffCanopyElevated
                    hasLiveOnDay -> KickoffStadiumForest.copy(alpha = 0.65f)
                    else -> KickoffTurfSurface
                },
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(
                    width = when {
                        isDayFocused -> 2.dp
                        isSelected -> 1.4.dp
                        else -> 0.85.dp
                    },
                    color = when {
                        isDayFocused -> KickoffFloodlightVolt
                        isSelected -> KickoffPitchEmerald
                        hasLiveOnDay -> KickoffLiveCrimson.copy(alpha = 0.68f)
                        else -> KickoffEmeraldBorder
                    }
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 54.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .then(if (dayRequester != null) Modifier.focusRequester(dayRequester) else Modifier)
                    .onFocusChanged { isDayFocused = it.isFocused }
                    .tvFocusableControl(
                        accentColor = KickoffFloodlightVolt,
                        shape = RoundedCornerShape(10.dp),
                        focusedScale = if (isReducedMotion) 1f else 1.03f,
                        onClick = { onSelectDay(day) }
                    )
                    .semantics {
                        selected = isSelected
                        contentDescription = "$dayLabel $dayNumber, $statsLabel${if (isSelected) ", selected" else ""}"
                    }
                    .testTag("day_tab_${day.name}")
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = dayLabel,
                                color = when {
                                    isSelected -> KickoffPitchEmerald
                                    isDayFocused -> KickoffFloodlightVolt
                                    else -> KickoffFloodlightWhite
                                },
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = dayNumber,
                                color = when {
                                    isSelected -> KickoffFloodlightWhite
                                    isDayFocused -> KickoffFloodlightVolt
                                    else -> KickoffMistSilver
                                },
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Black,
                                style = TabularNumeralTextStyle,
                                maxLines = 1
                            )
                        }
                        Text(
                            text = statsLabel,
                            color = when {
                                hasLiveOnDay -> KickoffLiveCrimson
                                isSelected -> KickoffFloodlightWhite.copy(alpha = 0.90f)
                                isDayFocused -> KickoffFloodlightWhite
                                else -> KickoffMistSilver
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            style = TabularNumeralTextStyle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(if (isSelected) 0.64f else 0f)
                            .height(if (isSelected) 3.dp else 0.dp)
                            .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                            .background(KickoffPitchEmerald)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TvMatchBroadcasterPickerDrawer(
    match: FootballMatch,
    restoreFocusRequester: FocusRequester?,
    onSelectChannel: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val resolvedBroadcasters = remember(
        match.matchId,
        match.beinChannel,
        match.sourceTvChannels,
        match.fallbackMenaChannels,
        match.userPlaylistChannels
    ) {
        resolveTvBroadcasterOptions(match)
    }
    val options = resolvedBroadcasters.options
    val firstOptionRequester = remember(match.matchId, options.size) {
        if (options.isNotEmpty()) FocusRequester() else null
    }
    val coroutineScope = rememberCoroutineScope()
    val isReducedMotion = LocalReducedMotion.current

    TvRightSideDrawer(
        visible = true,
        title = "${match.homeTeamName} vs ${match.awayTeamName}",
        subtitle = if (options.isNotEmpty()) {
            "Choose broadcaster • Checks your active playlist"
        } else {
            "Broadcaster listing unavailable"
        },
        widthDp = 460.dp,
        initialFocusRequester = firstOptionRequester,
        restoreFocusRequester = restoreFocusRequester,
        onDismiss = onDismiss
    ) {
        if (options.isEmpty()) {
            Surface(
                color = KickoffTurfSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, KickoffEmeraldBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tv_picker_empty_channels")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "No broadcasters listed",
                        color = KickoffFloodlightWhite,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "No verified TV channel is listed for this fixture yet.",
                        color = KickoffMistSilver,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                options.forEachIndexed { index, option ->
                    val identity = remember(option.displayLabel) {
                        resolveBroadcasterVisualIdentity(option.displayLabel)
                    }
                    val bringIntoViewRequester = remember(option.lookupChannelName) {
                        BringIntoViewRequester()
                    }
                    var isRowFocused by remember(option.lookupChannelName) { mutableStateOf(false) }

                    Surface(
                        color = when {
                            isRowFocused -> KickoffStadiumForest
                            option.isPrimary -> KickoffCanopyElevated
                            else -> KickoffTurfSurface
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            width = if (isRowFocused) 2.dp else if (option.isPrimary) 1.1.dp else 0.9.dp,
                            color = when {
                                isRowFocused -> KickoffFloodlightVolt
                                option.isPrimary -> KickoffPitchEmerald.copy(alpha = 0.65f)
                                else -> KickoffEmeraldBorder
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .bringIntoViewRequester(bringIntoViewRequester)
                            .clip(RoundedCornerShape(12.dp))
                            .then(
                                if (index == 0 && firstOptionRequester != null) {
                                    Modifier.focusRequester(firstOptionRequester)
                                } else {
                                    Modifier
                                }
                            )
                            .onFocusChanged { state ->
                                isRowFocused = state.isFocused
                                if (state.isFocused) {
                                    coroutineScope.launch {
                                        runCatching { bringIntoViewRequester.bringIntoView() }
                                    }
                                }
                            }
                            .tvFocusableAction(
                                accentColor = KickoffFloodlightVolt,
                                shape = RoundedCornerShape(12.dp),
                                focusedScale = if (isReducedMotion) 1f else 1.02f,
                                onClick = { onSelectChannel(option.lookupChannelName) }
                            )
                            .testTag("tv_picker_channel_$index")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    color = identity.containerColor,
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(0.7.dp, identity.borderColor)
                                ) {
                                    Text(
                                        text = option.providerTag,
                                        color = identity.textColor,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = option.displayLabel,
                                            color = KickoffFloodlightWhite,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (option.isPrimary) {
                                            Surface(
                                                color = KickoffPitchEmerald.copy(alpha = 0.16f),
                                                shape = RoundedCornerShape(50),
                                                border = BorderStroke(0.7.dp, KickoffPitchEmerald.copy(alpha = 0.6f))
                                            ) {
                                                Text(
                                                    text = "PRIMARY",
                                                    color = KickoffPitchEmerald,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = when {
                                            isRowFocused -> "OK: Check active playlist"
                                            option.isPrimary -> "Primary broadcaster • Checks playlist"
                                            else -> "Alternate broadcaster • Checks playlist"
                                        },
                                        color = if (isRowFocused) KickoffFloodlightVolt else KickoffMistSilver,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.Default.LiveTv,
                                contentDescription = "Check playlist for ${option.displayLabel}",
                                tint = if (isRowFocused) KickoffFloodlightVolt else KickoffMistSilver,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TvWidescreenMatchGridCard(
    match: FootballMatch,
    selectedCountryZone: UserCountryZone,
    selectedSeasonTimeMode: SeasonTimeMode,
    manualTimeOffsetMinutes: Int = 0,
    use24HourFormat: Boolean = true,
    hideScores: Boolean = false,
    isSelectedInStudio: Boolean = false,
    onFocused: () -> Unit = {},
    onClick: () -> Unit = {},
    onWatchClick: () -> Unit,
    onOpenChannelPicker: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    liveClockTickMs: Long = System.currentTimeMillis()
) {
    var isFocused by remember { mutableStateOf(false) }
    val isReducedMotion = LocalReducedMotion.current
    val isLive = match.status == MatchStatus.LIVE || match.status == MatchStatus.HALFTIME
    val isHalftime = match.status == MatchStatus.HALFTIME || match.liveMinuteOrBadge.equals("HT", ignoreCase = true)
    val isFinished = match.status == MatchStatus.FINISHED
    val compAccent = resolveCompetitionAccentColor(match.tournamentId)
    val resolvedBroadcasters = remember(
        match.matchId,
        match.beinChannel,
        match.sourceTvChannels,
        match.fallbackMenaChannels,
        match.userPlaylistChannels
    ) {
        resolveTvBroadcasterOptions(match)
    }
    val primaryBroadcaster = resolvedBroadcasters.primary
    val sanitizedPrimaryBroadcaster = primaryBroadcaster?.displayLabel.orEmpty()
    val broadcasterIdentity = remember(sanitizedPrimaryBroadcaster) {
        resolveBroadcasterVisualIdentity(sanitizedPrimaryBroadcaster)
    }
    val cleanChannelSuffix = remember(sanitizedPrimaryBroadcaster, broadcasterIdentity.providerShortTag) {
        formatCleanBroadcastChannelSuffix(sanitizedPrimaryBroadcaster, broadcasterIdentity.providerShortTag)
    }
    val tvWatchAction = remember(
        match.status,
        match.kickoffEpochMs,
        sanitizedPrimaryBroadcaster,
        resolvedBroadcasters.options.size,
        liveClockTickMs
    ) {
        WatchActionResolver.resolve(
            status = match.status,
            kickoffEpochMs = match.kickoffEpochMs,
            nowEpochMs = liveClockTickMs,
            sanitizedBroadcaster = sanitizedPrimaryBroadcaster,
            playableSourceCount = resolvedBroadcasters.options.size
        )
    }
    val homeIsWinner = !hideScores && isFinished && match.homeScore != null && match.awayScore != null && match.homeScore > match.awayScore
    val awayIsWinner = !hideScores && isFinished && match.homeScore != null && match.awayScore != null && match.awayScore > match.homeScore
    val isDecidedFinish = !hideScores && isFinished && match.homeScore != null && match.awayScore != null && match.homeScore != match.awayScore
    val kickoffFormatted = remember(
        match.kickoffEpochMs,
        match.kickoffTimeFormatted,
        selectedCountryZone,
        manualTimeOffsetMinutes,
        use24HourFormat
    ) {
        formatKickoffDisplayTime(
            kickoffEpochMs = match.kickoffEpochMs,
            fallbackFormattedTime = match.kickoffTimeFormatted,
            zone = selectedCountryZone,
            manualOffsetMinutes = manualTimeOffsetMinutes,
            use24Hour = use24HourFormat
        )
    }

    val liveReadout = match.liveMinuteOrBadge.ifBlank { "LIVE" }

    val tvCardSurfaceBrush = if (isLive) {
        Brush.horizontalGradient(
            listOf(
                KickoffLiveCrimson.copy(alpha = 0.14f),
                if (isFocused) KickoffStadiumForest else KickoffStadiumForest.copy(alpha = 0.72f),
                KickoffTurfSurface
            )
        )
    } else {
        Brush.horizontalGradient(
            listOf(
                if (isFocused) KickoffStadiumForest.copy(alpha = 0.85f) else KickoffTurfSurface,
                if (isFocused) KickoffCanopyElevated else KickoffTurfSurface,
                KickoffTurfSurface
            )
        )
    }

    Surface(
        color = when {
            isFocused -> KickoffCanopyElevated
            isLive -> KickoffStadiumForest.copy(alpha = 0.65f)
            else -> KickoffTurfSurface
        },
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (isFocused) 2.2.dp else if (isSelectedInStudio) 1.4.dp else 0.9.dp,
            color = when {
                isFocused -> KickoffFloodlightVolt
                isLive -> KickoffLiveCrimson.copy(alpha = 0.48f)
                isSelectedInStudio -> KickoffPitchEmerald
                else -> KickoffEmeraldBorder
            }
        ),
        shadowElevation = if (isFocused) 10.dp else 2.dp,
        modifier = modifier
            .padding(2.dp)
            .clip(RoundedCornerShape(14.dp))
            .onFocusChanged { state ->
                isFocused = state.isFocused
                if (state.isFocused) {
                    onFocused()
                }
            }
            .tvFocusableAction(
                accentColor = KickoffFloodlightVolt,
                shape = RoundedCornerShape(14.dp),
                focusedScale = if (isReducedMotion) 1f else 1.02f,
                onClick = onWatchClick,
                onLongPress = onOpenChannelPicker
            )
            .semantics {
                contentDescription = KickoffScoreVisibilityPolicy.buildAccessibleMatchSummary(
                    match = match,
                    hideLiveAndFinalScores = hideScores,
                    formattedKickoffTime = kickoffFormatted
                )
            }
            .testTag("match_card_${match.matchId}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(tvCardSurfaceBrush)
        ) {
            // Tier 1: Living-room balanced Home Crest/Name | Central Score/Time Stage | Away Crest/Name
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("open_match_center_${match.matchId}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TeamCrestImage(badgeUrl = match.homeTeamBadge, teamName = match.homeTeamName, sizeDp = 44)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = match.homeTeamName,
                            color = if (isDecidedFinish && !homeIsWinner) KickoffFloodlightWhite.copy(alpha = 0.64f) else KickoffFloodlightWhite,
                            fontSize = 14.5.sp,
                            fontWeight = if (homeIsWinner || isLive) FontWeight.ExtraBold else FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (match.homeRedCards > 0) {
                            Spacer(modifier = Modifier.width(5.dp))
                            KickoffBookingCardIcon(isRedCard = true, modifier = Modifier.size(11.dp))
                        }
                    }
                }

                // Prominent Central Broadcast Score / Status Stage
                MatchCardBroadcastScoreStage(
                    match = match,
                    dynamicKickoffTime = kickoffFormatted,
                    liveReadout = liveReadout,
                    compAccent = compAccent,
                    stageWidthDp = 96,
                    hideScores = hideScores,
                    isHalftime = isHalftime,
                    homeIsWinner = homeIsWinner,
                    awayIsWinner = awayIsWinner,
                    isDecidedFinish = isDecidedFinish,
                    isTvStage = true
                )

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TeamCrestImage(badgeUrl = match.awayTeamBadge, teamName = match.awayTeamName, sizeDp = 44)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = match.awayTeamName,
                            color = if (isDecidedFinish && !awayIsWinner) KickoffFloodlightWhite.copy(alpha = 0.64f) else KickoffFloodlightWhite,
                            fontSize = 14.5.sp,
                            fontWeight = if (awayIsWinner || isLive) FontWeight.ExtraBold else FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (match.awayRedCards > 0) {
                            Spacer(modifier = Modifier.width(5.dp))
                            KickoffBookingCardIcon(isRedCard = true, modifier = Modifier.size(11.dp))
                        }
                    }
                }
            }

            // Tier 2: Restrained Regional Broadcast Footer + contextual focus guidance
            HorizontalDivider(thickness = 0.6.dp, color = KickoffEmeraldBorder.copy(alpha = 0.72f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 42.dp)
                    .background(KickoffPitchBlack.copy(alpha = 0.36f))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    if (primaryBroadcaster != null) {
                        Surface(
                            color = broadcasterIdentity.containerColor,
                            shape = RoundedCornerShape(5.dp),
                            border = BorderStroke(0.6.dp, broadcasterIdentity.borderColor)
                        ) {
                            Text(
                                text = primaryBroadcaster.providerTag,
                                color = broadcasterIdentity.textColor,
                                fontSize = resolveKickoffTextSp(true, 10f, isBadge = true).sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = cleanChannelSuffix,
                            color = KickoffMistSilver,
                            fontSize = resolveKickoffTextSp(true, 12f).sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (resolvedBroadcasters.additionalCount > 0) {
                            Surface(
                                color = KickoffCanopyElevated.copy(alpha = 0.75f),
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(0.6.dp, KickoffEmeraldBorder)
                            ) {
                                Text(
                                    text = "+${resolvedBroadcasters.additionalCount}",
                                    color = KickoffMistSilver,
                                    fontSize = resolveKickoffTextSp(true, 10f, isBadge = true).sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    style = TabularNumeralTextStyle,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "TV TBA",
                            color = KickoffSlateMuted,
                            fontSize = resolveKickoffTextSp(true, 11.5f).sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isFocused) {
                        if (resolvedBroadcasters.hasPlayableBroadcaster) {
                            Text(
                                text = if (resolvedBroadcasters.additionalCount > 0 && onOpenChannelPicker != null) {
                                    "OK: Watch • Hold: Channels"
                                } else {
                                    "OK: Watch"
                                },
                                color = KickoffFloodlightVolt,
                                fontSize = resolveKickoffTextSp(true, 11f, isBadge = true).sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Text(
                                text = "No TV listed",
                                color = KickoffSlateMuted,
                                fontSize = resolveKickoffTextSp(true, 11f, isBadge = true).sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                    if (tvWatchAction.isPlayableAction) {
                        Surface(
                            color = if (tvWatchAction.isPrimaryWatch) KickoffPitchEmerald else KickoffStadiumForest,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(
                                width = if (tvWatchAction.isPrimaryWatch) 0.9.dp else 0.7.dp,
                                color = if (tvWatchAction.isPrimaryWatch) KickoffFloodlightVolt else KickoffPitchEmerald
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .semantics(mergeDescendants = true) {}
                                .testTag("watch_bein_btn_${match.matchId}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = tvWatchAction.label,
                                    color = if (tvWatchAction.isPrimaryWatch) KickoffPitchBlack else KickoffFloodlightWhite,
                                    fontSize = resolveKickoffTextSp(true, 10.5f, isBadge = true).sp,
                                    fontWeight = if (tvWatchAction.isPrimaryWatch) FontWeight.ExtraBold else FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Leaf draw-phase pulsing dot for LIVE badges — uses `Modifier.graphicsLayer` so parent cards
 * never recompose during the pulse animation.
 */
@Composable
private fun PulsingLiveDot(
    color: Color,
    isPulsing: Boolean,
    labelKey: String
) {
    val isReducedMotion = LocalReducedMotion.current
    if (isPulsing && !isReducedMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "stage_live_pulse_$labelKey")
        val pulseAlpha by infiniteTransition.animateFloat(
            initialValue = 1f,
            targetValue = 0.28f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "stage_live_pulse_alpha_$labelKey"
        )
        Box(
            modifier = Modifier
                .size(4.5.dp)
                .graphicsLayer { alpha = pulseAlpha }
                .clip(CircleShape)
                .background(color)
        )
    } else {
        Box(
            modifier = Modifier
                .size(4.5.dp)
                .clip(CircleShape)
                .background(color)
        )
    }
}

/**
 * Leaf 1 Hz live minute readout mounted ONLY for LIVE matches:
 * Consumes the hoisted [liveClockTickMs] state without spawning per-card coroutine loops.
 */
@Composable
private fun LiveMinuteBadge(
    match: FootballMatch,
    utcOffsetBadge: String,
    dynamicKickoffTime: String,
    fallbackReadout: String,
    liveClockTickMs: Long
) {
    val matchClockAnchor = remember(match.matchId, match.liveMinuteOrBadge, match.status) {
        MatchClockEngine.registerOrUpdateAnchor(match)
    }
    val anchorSyncOriginMs = remember(matchClockAnchor.verifiedAtEpochMs, match.matchId) {
        val seedSec = (abs(match.matchId.hashCode()) % 52)
        matchClockAnchor.verifiedAtEpochMs - (seedSec * 1000L)
    }

    val readout = remember(match.matchId, match.liveMinuteOrBadge, liveClockTickMs, fallbackReadout) {
        val elapsedSec = ((liveClockTickMs - anchorSyncOriginMs) / 1000L).toInt().coerceAtLeast(0)
        if (elapsedSec == 0 && fallbackReadout.isNotBlank()) {
            fallbackReadout
        } else {
            parseLiveMatchClockTelemetry(
                match = match,
                utcOffsetBadge = utcOffsetBadge,
                elapsedSecondOffset = elapsedSec,
                dynamicKickoffTime = dynamicKickoffTime
            ).heroReadout
        }
    }

    Text(
        text = readout,
        color = KickoffLiveCrimson,
        fontSize = 10.sp,
        fontWeight = FontWeight.ExtraBold,
        style = TabularNumeralTextStyle,
        textAlign = TextAlign.Center,
        maxLines = 1
    )
}

@Composable
internal fun MatchCardBroadcastScoreStage(
    match: FootballMatch,
    dynamicKickoffTime: String,
    liveReadout: String,
    compAccent: Color,
    stageWidthDp: Int = 78,
    hideScores: Boolean = false,
    isHalftime: Boolean = match.status == MatchStatus.HALFTIME || match.liveMinuteOrBadge.equals("HT", ignoreCase = true),
    homeIsWinner: Boolean = false,
    awayIsWinner: Boolean = false,
    isDecidedFinish: Boolean = false,
    utcOffsetBadge: String = "GMT+1",
    liveClockTickMs: Long = System.currentTimeMillis(),
    isTvStage: Boolean = stageWidthDp >= 88
) {
    val hiddenSpoilerDescription = if (hideScores) {
        when (match.status) {
            MatchStatus.LIVE -> if (isHalftime) "Halftime, score hidden" else "Live match, score hidden"
            MatchStatus.HALFTIME -> "Halftime, score hidden"
            MatchStatus.FINISHED -> "Full time, score hidden"
            else -> null
        }
    } else {
        null
    }

    val stageModifier = Modifier
        .widthIn(min = stageWidthDp.dp)
        .heightIn(min = if (isTvStage) 48.dp else 46.dp)
    val hasVerifiedScore = match.homeScore != null && match.awayScore != null
    val safeKickoffLabel = dynamicKickoffTime.ifBlank { "TBA" }

    Box(
        contentAlignment = Alignment.Center,
        modifier = stageModifier
            .then(
                if (hiddenSpoilerDescription != null) {
                    Modifier.semantics { contentDescription = hiddenSpoilerDescription }
                } else {
                    Modifier
                }
            )
            .testTag("match_score_stage_${match.matchId}")
    ) {
        when (match.status) {
            MatchStatus.UPCOMING -> {
                Surface(
                    color = KickoffGlassWell.copy(alpha = 0.62f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.8.dp, if (isTvStage) KickoffEmeraldBorder else KickoffEmeraldBorder.copy(alpha = 0.68f)),
                    modifier = Modifier
                        .widthIn(min = (stageWidthDp - 6).dp)
                        .heightIn(min = if (isTvStage) 36.dp else 34.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = safeKickoffLabel,
                            color = KickoffFloodlightWhite,
                            fontSize = resolveKickoffTextSp(
                                isTv = isTvStage,
                                phoneSp = if (safeKickoffLabel.length > 5) 13.5f else 16.5f
                            ).sp,
                            fontWeight = FontWeight.ExtraBold,
                            style = TabularNumeralTextStyle,
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                    }
                }
            }
            MatchStatus.LIVE -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    KickoffLiveCrimson.copy(alpha = 0.20f),
                                    KickoffLiveCrimson.copy(alpha = 0.05f),
                                    Color.Transparent
                                )
                            )
                        )
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        if (hideScores) {
                            Text(
                                text = "LIVE",
                                color = KickoffLiveCrimson,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Black,
                                style = TabularNumeralTextStyle,
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        } else if (!hasVerifiedScore) {
                            Text(
                                text = "—",
                                color = KickoffMistSilver,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                style = TabularNumeralTextStyle,
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        } else {
                            Text(
                                text = buildAnnotatedString {
                                    withStyle(SpanStyle(color = KickoffFloodlightWhite, fontWeight = FontWeight.Black)) {
                                        append("${match.homeScore}")
                                    }
                                    withStyle(SpanStyle(color = KickoffMistSilver, fontWeight = FontWeight.Bold)) {
                                        append(" - ")
                                    }
                                    withStyle(SpanStyle(color = KickoffFloodlightWhite, fontWeight = FontWeight.Black)) {
                                        append("${match.awayScore}")
                                    }
                                },
                                fontSize = 20.sp,
                                style = TabularNumeralTextStyle,
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Surface(
                            color = if (isHalftime) KickoffTrophyGold.copy(alpha = 0.18f) else KickoffLiveCrimson.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(50)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                PulsingLiveDot(
                                    color = if (isHalftime) KickoffTrophyGold else KickoffLiveCrimson,
                                    isPulsing = !isHalftime,
                                    labelKey = match.matchId
                                )
                                Spacer(modifier = Modifier.width(3.5.dp))
                                if (isHalftime) {
                                    Text(
                                        text = "HT",
                                        color = KickoffTrophyGold,
                                        fontSize = resolveKickoffTextSp(isTvStage, 10f, isBadge = true).sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        style = TabularNumeralTextStyle,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1
                                    )
                                } else {
                                    LiveMinuteBadge(
                                        match = match,
                                        utcOffsetBadge = utcOffsetBadge,
                                        dynamicKickoffTime = dynamicKickoffTime,
                                        fallbackReadout = liveReadout,
                                        liveClockTickMs = liveClockTickMs
                                    )
                                }
                            }
                        }
                    }
                }
            }
            MatchStatus.HALFTIME -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    if (!hideScores) {
                        if (!hasVerifiedScore) {
                            Text(
                                text = "—",
                                color = KickoffMistSilver,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                style = TabularNumeralTextStyle,
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        } else {
                            Text(
                                text = buildAnnotatedString {
                                    withStyle(SpanStyle(color = KickoffFloodlightWhite, fontWeight = FontWeight.ExtraBold)) {
                                        append("${match.homeScore}")
                                    }
                                    withStyle(SpanStyle(color = KickoffMistSilver, fontWeight = FontWeight.Bold)) {
                                        append(" - ")
                                    }
                                    withStyle(SpanStyle(color = KickoffFloodlightWhite, fontWeight = FontWeight.ExtraBold)) {
                                        append("${match.awayScore}")
                                    }
                                },
                                fontSize = 19.sp,
                                style = TabularNumeralTextStyle,
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                    }
                    Surface(
                        color = KickoffTrophyGold.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = "HT",
                            color = KickoffTrophyGold,
                            fontSize = resolveKickoffTextSp(isTvStage, if (hideScores) 13f else 10f, isBadge = !hideScores).sp,
                            fontWeight = FontWeight.ExtraBold,
                            style = TabularNumeralTextStyle,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            MatchStatus.FINISHED -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    if (hideScores) {
                        Surface(
                            color = KickoffGlassWell.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(0.7.dp, KickoffEmeraldBorder.copy(alpha = 0.50f))
                        ) {
                            Text(
                                text = "FT",
                                color = KickoffFloodlightWhite.copy(alpha = 0.94f),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                style = TabularNumeralTextStyle,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            )
                        }
                    } else {
                        if (!hasVerifiedScore) {
                            Text(
                                text = "—",
                                color = KickoffMistSilver,
                                fontSize = 18.5.sp,
                                fontWeight = FontWeight.Bold,
                                style = TabularNumeralTextStyle,
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        } else {
                            Text(
                                text = buildAnnotatedString {
                                    withStyle(
                                        SpanStyle(
                                            color = if (isDecidedFinish && !homeIsWinner) KickoffMistSilver else KickoffFloodlightWhite,
                                            fontWeight = if (homeIsWinner) FontWeight.Black else if (isDecidedFinish) FontWeight.SemiBold else FontWeight.ExtraBold
                                        )
                                    ) {
                                        append("${match.homeScore}")
                                    }
                                    withStyle(
                                        SpanStyle(
                                            color = KickoffMistSilver.copy(alpha = 0.75f),
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    ) {
                                        append(" - ")
                                    }
                                    withStyle(
                                        SpanStyle(
                                            color = if (isDecidedFinish && !awayIsWinner) KickoffMistSilver else KickoffFloodlightWhite,
                                            fontWeight = if (awayIsWinner) FontWeight.Black else if (isDecidedFinish) FontWeight.SemiBold else FontWeight.ExtraBold
                                        )
                                    ) {
                                        append("${match.awayScore}")
                                    }
                                },
                                fontSize = 18.5.sp,
                                style = TabularNumeralTextStyle,
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "FT",
                            color = KickoffMistSilver.copy(alpha = 0.84f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            style = TabularNumeralTextStyle,
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                    }
                }
            }
            MatchStatus.POSTPONED, MatchStatus.CANCELLED, MatchStatus.SUSPENDED -> {
                val isCancelled = match.status == MatchStatus.CANCELLED
                val isSuspended = match.status == MatchStatus.SUSPENDED
                val badgeColor = if (isCancelled) KickoffLiveCrimson else KickoffTrophyGold
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    if (dynamicKickoffTime.isNotBlank()) {
                        Text(
                            text = dynamicKickoffTime,
                            color = KickoffMistSilver.copy(alpha = 0.65f),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            textDecoration = TextDecoration.LineThrough,
                            style = TabularNumeralTextStyle,
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.height(2.5.dp))
                    }
                    Surface(
                        color = badgeColor.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = when {
                                isCancelled -> "CANC"
                                isSuspended -> "SUSP"
                                else -> "PPD"
                            },
                            color = badgeColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TeamCrestImage(
    badgeUrl: String,
    teamName: String,
    sizeDp: Int = 24
) {
    val resolvedUrl = remember(teamName, badgeUrl) {
        FootballRepository.resolveFallbackClubCrestPngUrl(teamName, badgeUrl)
    }

    if (resolvedUrl.isNotBlank()) {
        var showFallback by remember(resolvedUrl) { mutableStateOf(true) }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(sizeDp.dp)
        ) {
            if (showFallback) {
                KickoffCrestShieldPlaceholder(teamName = teamName, size = sizeDp.dp)
            }
            AsyncImage(
                model = resolvedUrl,
                contentDescription = teamName,
                contentScale = ContentScale.Fit,
                onSuccess = { showFallback = false },
                onError = { showFallback = true },
                modifier = Modifier.size(sizeDp.dp)
            )
        }
    } else {
        KickoffCrestShieldPlaceholder(teamName = teamName, size = sizeDp.dp)
    }
}

@Composable
private fun TeamShieldMonogramFallback(
    initials: String,
    sizeDp: Int
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(KickoffCanopyElevated)
            .border(
                width = 0.85.dp,
                color = KickoffPitchEmerald.copy(alpha = 0.38f),
                shape = CircleShape
            )
    ) {
        Text(
            text = initials,
            color = KickoffMistSilver,
            fontSize = (sizeDp * 0.30f).sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1
        )
    }
}

@Composable
private fun EmptyMatchesCard(
    selectedFilter: String,
    onResetFilter: () -> Unit,
    onOpenCustomize: () -> Unit,
    selectedDay: MatchDayTab = MatchDayTab.TODAY,
    selectedCountryZone: UserCountryZone = UserZoneRegistry.defaultCountryZone,
    matchesByDay: Map<MatchDayTab, List<FootballMatch>> = emptyMap(),
    onSelectDay: (MatchDayTab) -> Unit = {}
) {
    val nextActiveDay = remember(selectedDay, matchesByDay) {
        MatchDayTab.forwardTimelineTabs.firstOrNull {
            it != selectedDay && matchesByDay[it].orEmpty().isNotEmpty()
        }
    }
    val isQuietAllDayWithNextSlate = selectedFilter == "ALL" && nextActiveDay != null

    Card(
        colors = CardDefaults.cardColors(containerColor = KickoffTurfSurface),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.SportsSoccer,
                contentDescription = null,
                tint = KickoffPitchEmerald,
                modifier = Modifier.size(36.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = when {
                    isQuietAllDayWithNextSlate ->
                        "Quiet Matchday on ${selectedDay.getDynamicDateSubtitle(selectedCountryZone.timeZoneId)}"
                    selectedFilter == "MY_TEAMS" ->
                        "No Matches Found for Your Favorite Teams"
                    else ->
                        "No Matches Match Current Filter"
                },
                color = KickoffFloodlightWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (isQuietAllDayWithNextSlate) {
                    "No Tier-1 fixtures are scheduled for this date. Jump directly to the next active broadcast slate."
                } else {
                    "You can switch back to All Leagues or customize your favorite teams and active competitions."
                },
                color = KickoffMistSilver,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(14.dp))
            if (selectedFilter == "ALL") {
                if (nextActiveDay != null) {
                    Button(
                        onClick = { onSelectDay(nextActiveDay) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = KickoffFloodlightVolt,
                            contentColor = KickoffPitchBlack
                        ),
                        modifier = Modifier.testTag("jump_next_active_day_btn")
                    ) {
                        Text(
                            text = "Jump to ${nextActiveDay.getShortDayCode(selectedCountryZone.timeZoneId)} ${nextActiveDay.getDynamicDateSubtitle(selectedCountryZone.timeZoneId)} (${matchesByDay[nextActiveDay].orEmpty().size} Matches) →",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
                OutlinedButton(
                    onClick = onOpenCustomize,
                    border = BorderStroke(1.dp, KickoffPitchEmerald)
                ) {
                    Text(
                        text = "Manage Leagues & Teams",
                        color = KickoffFloodlightWhite,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onResetFilter,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = KickoffPitchEmerald,
                            contentColor = KickoffPitchBlack
                        ),
                        modifier = Modifier.testTag("reset_tournament_filter_btn")
                    ) {
                        Text("Show All Tournaments", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onOpenCustomize,
                        border = BorderStroke(1.dp, KickoffPitchEmerald)
                    ) {
                        Text(
                            text = "Manage Leagues & Teams",
                            color = KickoffFloodlightWhite,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

/**
 * Kickoff Favorites-Only Channel Lookup Sheet / Missing-Favorite Notification Dialog
 * styled with the "Floodlight Noir & Pitch Emerald" Brand Kit.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BeinChannelMatcherBottomSheet(
    state: BeinChannelMatcherState,
    activePlaylist: PlaylistEntity?,
    activeEdition: SetPlayEdition = SetPlayEdition.PHONE,
    onPlayMatchedFavoriteStream: (StreamEntity) -> Unit,
    onWatchAndPinCatalogStream: (StreamEntity) -> Unit = {},
    onSelectMenaChannelOption: (String) -> Unit,
    onConnectPlaylist: () -> Unit,
    onOpenFavoritesScreen: () -> Unit,
    onDismiss: () -> Unit
) {
    val isTv = activeEdition == SetPlayEdition.TV
    val sanitizedChannelLabel = remember(state.resolvedChannelLabel) {
        sanitizeBroadcastChannelLabel(state.resolvedChannelLabel).ifBlank { "TV TBA" }
    }
    val (badgeBg, badgeBorder, badgeText) = resolveMenaBroadcasterColors(sanitizedChannelLabel)

    val renderSheetBody: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (isTv) Modifier else Modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp))
                .testTag("bein_channel_matcher_sheet")
        ) {
            if (!isTv) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            color = badgeBg,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, badgeBorder)
                        ) {
                            Text(
                                text = sanitizedChannelLabel,
                                color = badgeText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "${state.match.homeTeamName} vs ${state.match.awayTeamName}",
                                color = KickoffFloodlightWhite,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${state.resolvedProviderName} • ${state.match.tournamentName}",
                                color = KickoffMistSilver,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = KickoffFloodlightWhite)
                    }
                }
            }

            if (state.availableMenaChannelOptions.size > 1) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "MATCH TV CHANNELS (★ = SAVED IN YOUR FAVORITES)",
                    color = KickoffMistSilver,
                    fontSize = if (isTv) 12.sp else 10.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.availableMenaChannelOptions, key = { it }) { optionLabel ->
                        val cleanOption = sanitizeBroadcastChannelLabel(optionLabel).ifBlank { optionLabel }
                        val isSelected = optionLabel.equals(state.resolvedChannelLabel, ignoreCase = true)
                        val isSavedInFavs = state.optionsAvailableInFavorites.any {
                            it.equals(optionLabel, ignoreCase = true)
                        }
                        if (isTv) {
                            Surface(
                                color = if (isSelected) KickoffPitchEmerald else if (isSavedInFavs) KickoffCanopyElevated else KickoffTurfSurface,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(
                                    width = if (isSelected) 1.4.dp else 1.dp,
                                    color = if (isSelected) KickoffFloodlightVolt else if (isSavedInFavs) KickoffPitchEmerald else KickoffEmeraldBorder
                                ),
                                modifier = Modifier
                                    .heightIn(min = 42.dp)
                                    .tvFocusableControl(
                                        accentColor = KickoffFloodlightVolt,
                                        shape = RoundedCornerShape(8.dp),
                                        onClick = { onSelectMenaChannelOption(optionLabel) }
                                    )
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    if (isSavedInFavs) {
                                        Icon(
                                            imageVector = Icons.Default.Star,
                                            contentDescription = "In Favorites",
                                            tint = if (isSelected) KickoffPitchBlack else KickoffTrophyGold,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                    }
                                    Text(
                                        text = cleanOption,
                                        color = if (isSelected) KickoffPitchBlack else KickoffFloodlightWhite,
                                        fontSize = 13.sp,
                                        fontWeight = if (isSelected || isSavedInFavs) FontWeight.ExtraBold else FontWeight.Medium
                                    )
                                }
                            }
                        } else {
                            FilterChip(
                                selected = isSelected,
                                onClick = { onSelectMenaChannelOption(optionLabel) },
                                leadingIcon = if (isSavedInFavs) {
                                    {
                                        Icon(
                                            imageVector = Icons.Default.Star,
                                            contentDescription = "In Favorites",
                                            tint = if (isSelected) KickoffPitchBlack else KickoffTrophyGold,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                } else null,
                                label = {
                                    Text(
                                        text = cleanOption,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSelected || isSavedInFavs) FontWeight.ExtraBold else FontWeight.Medium
                                    )
                                },
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = if (isSavedInFavs) KickoffPitchEmerald else KickoffEmeraldBorder,
                                    selectedBorderColor = KickoffFloodlightVolt,
                                    borderWidth = if (isSavedInFavs) 1.1.dp else 0.8.dp
                                ),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = KickoffPitchEmerald,
                                    selectedLabelColor = KickoffPitchBlack,
                                    containerColor = if (isSavedInFavs) KickoffCanopyElevated else KickoffTurfSurface,
                                    labelColor = if (isSavedInFavs) KickoffFloodlightWhite else KickoffMistSilver
                                )
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            when {
                state.isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = KickoffPitchEmerald)
                    }
                }

                // BW-2 Smart Live Hub: 1-tap playback from Favorites OR Playlist Catalog without Favorites-only gate
                state.favoriteMatchedStreams.isNotEmpty() || state.livePlaylistCandidates.isNotEmpty() -> {
                    val hasFavorites = state.favoriteMatchedStreams.isNotEmpty()
                    val primaryStreams = if (hasFavorites) state.favoriteMatchedStreams else state.livePlaylistCandidates
                    val primaryClick: (StreamEntity) -> Unit = if (hasFavorites) {
                        onPlayMatchedFavoriteStream
                    } else {
                        onWatchAndPinCatalogStream
                    }

                    Surface(
                        color = KickoffCanopyElevated,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, KickoffPitchEmerald),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Verified,
                                    contentDescription = null,
                                    tint = KickoffPitchEmerald,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (hasFavorites) {
                                        "Matched in Favorites (${state.favoriteMatchedStreams.size})"
                                    } else {
                                        "Matched in Playlist Catalog (${state.livePlaylistCandidates.size})"
                                    },
                                    color = KickoffFloodlightWhite,
                                    fontSize = if (isTv) 14.sp else 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isTv) {
                                Surface(
                                    color = KickoffPitchEmerald,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.tvFocusableControl(
                                        accentColor = KickoffFloodlightVolt,
                                        shape = RoundedCornerShape(8.dp),
                                        onClick = { primaryClick(primaryStreams.first()) }
                                    )
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = KickoffPitchBlack, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Play First", color = KickoffPitchBlack, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                }
                            } else {
                                Button(
                                    onClick = { primaryClick(primaryStreams.first()) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = KickoffPitchEmerald,
                                        contentColor = KickoffPitchBlack
                                    ),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Play First", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = if (isTv) 420.dp else 280.dp)
                            .testTag(if (hasFavorites) "favorite_matched_streams_list" else "catalog_candidate_streams_list"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(primaryStreams, key = { it.id }) { stream ->
                            val qualityBadge = remember(stream.name) {
                                buildHonestStreamQualityLabel(stream.name)
                            }
                            val regionTag = remember(stream.name) {
                                StreamMetadataParser.extractRegionOrLangBadge(stream.name)
                            }
                            val streamMetaLabel = remember(qualityBadge, regionTag, hasFavorites, isTv) {
                                buildString {
                                    if (!regionTag.isNullOrBlank()) {
                                        append(regionTag)
                                        append(" • ")
                                    }
                                    append(
                                        when {
                                            hasFavorites -> "★ Favorite"
                                            isTv -> "Press OK to Watch"
                                            else -> "1-Tap Watch & Pin"
                                        }
                                    )
                                }
                            }
                            val rowShape = RoundedCornerShape(12.dp)
                            val rowInteractiveModifier = if (isTv) {
                                Modifier.tvFocusableControl(
                                    accentColor = KickoffFloodlightVolt,
                                    shape = rowShape,
                                    onClick = { primaryClick(stream) }
                                )
                            } else {
                                Modifier
                                    .clip(rowShape)
                                    .clickable { primaryClick(stream) }
                            }
                            Surface(
                                color = KickoffTurfSurface,
                                shape = rowShape,
                                border = BorderStroke(1.2.dp, KickoffPitchEmerald),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .then(rowInteractiveModifier)
                                    .testTag(
                                        if (hasFavorites) "bein_matched_stream_${stream.id}"
                                        else "catalog_candidate_stream_${stream.id}"
                                    )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Surface(
                                            color = badgeBg,
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.LiveTv,
                                                contentDescription = null,
                                                tint = badgeText,
                                                modifier = Modifier
                                                    .padding(7.dp)
                                                    .size(16.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = sanitizeBroadcastChannelLabel(stream.name).ifBlank { stream.name },
                                                    color = KickoffFloodlightWhite,
                                                    fontSize = if (isTv) 14.sp else 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Surface(
                                                    color = KickoffCanopyElevated,
                                                    shape = RoundedCornerShape(4.dp),
                                                    border = BorderStroke(0.6.dp, KickoffPitchEmerald)
                                                ) {
                                                    Text(
                                                        text = qualityBadge,
                                                        color = KickoffFloodlightVolt,
                                                        fontSize = if (isTv) 10.sp else 9.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = streamMetaLabel,
                                                color = KickoffMistSilver,
                                                fontSize = if (isTv) 12.sp else 10.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))

                                    // Visual badge only (no nested clickable so TV D-Pad stays 1 focus stop per row)
                                    Surface(
                                        color = KickoffPitchEmerald,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.testTag("watch_and_pin_btn_${stream.id}")
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.PlayArrow,
                                                contentDescription = "Watch ${stream.name}",
                                                tint = KickoffPitchBlack,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text(
                                                text = "Watch",
                                                color = KickoffPitchBlack,
                                                fontSize = if (isTv) 12.sp else 11.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    Surface(
                        color = KickoffTurfSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.2.dp, KickoffPitchEmerald),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_channel_to_favorites_prompt_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.StarBorder,
                                contentDescription = null,
                                tint = KickoffTrophyGold,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = state.missingFavoriteNotificationMessage,
                                color = KickoffFloodlightWhite,
                                fontSize = if (isTv) 14.sp else 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                textAlign = TextAlign.Center
                            )
                            val firstAvailableFavChannel = state.optionsAvailableInFavorites.firstOrNull {
                                !it.equals(state.resolvedChannelLabel, ignoreCase = true)
                            }
                            if (firstAvailableFavChannel != null) {
                                Spacer(modifier = Modifier.height(8.dp))
                                if (isTv) {
                                    Surface(
                                        color = KickoffCanopyElevated,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, KickoffPitchEmerald),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .tvFocusableControl(
                                                accentColor = KickoffFloodlightVolt,
                                                shape = RoundedCornerShape(10.dp),
                                                onClick = { onSelectMenaChannelOption(firstAvailableFavChannel) }
                                            )
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                        ) {
                                            Icon(Icons.Default.Star, contentDescription = null, tint = KickoffTrophyGold, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Watch on $firstAvailableFavChannel",
                                                color = KickoffFloodlightWhite,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 14.sp
                                            )
                                        }
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = { onSelectMenaChannelOption(firstAvailableFavChannel) },
                                        border = BorderStroke(1.dp, KickoffPitchEmerald),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = KickoffCanopyElevated,
                                            contentColor = KickoffFloodlightWhite
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Star,
                                            contentDescription = null,
                                            tint = KickoffTrophyGold,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Watch on $firstAvailableFavChannel (In Your Favorites)",
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (activePlaylist == null) {
                                    if (isTv) {
                                        Surface(
                                            color = KickoffPitchEmerald,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .tvFocusableControl(
                                                    accentColor = KickoffFloodlightVolt,
                                                    shape = RoundedCornerShape(10.dp),
                                                    onClick = onConnectPlaylist
                                                )
                                                .testTag("bein_sheet_connect_playlist_btn")
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(10.dp)) {
                                                Text("Connect IPTV", color = KickoffPitchBlack, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                            }
                                        }
                                    } else {
                                        Button(
                                            onClick = onConnectPlaylist,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = KickoffPitchEmerald,
                                                contentColor = KickoffPitchBlack
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("bein_sheet_connect_playlist_btn")
                                        ) {
                                            Text("Connect IPTV", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                                        }
                                    }
                                } else {
                                    if (isTv) {
                                        Surface(
                                            color = KickoffCanopyElevated,
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, KickoffEmeraldBorder),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .tvFocusableControl(
                                                    accentColor = KickoffFloodlightVolt,
                                                    shape = RoundedCornerShape(10.dp),
                                                    onClick = onOpenFavoritesScreen
                                                )
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(10.dp)) {
                                                Text("Open Favorites", color = KickoffFloodlightWhite, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                            }
                                        }
                                    } else {
                                        OutlinedButton(
                                            onClick = onOpenFavoritesScreen,
                                            border = BorderStroke(1.dp, KickoffEmeraldBorder),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Open Favorites", color = KickoffFloodlightWhite, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        }
                                    }
                                }
                                if (isTv) {
                                    Surface(
                                        color = KickoffPitchEmerald,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .tvFocusableControl(
                                                accentColor = KickoffFloodlightVolt,
                                                shape = RoundedCornerShape(10.dp),
                                                onClick = onDismiss
                                            )
                                            .testTag("missing_favorite_ok_btn")
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(10.dp)) {
                                            Text("OK", color = KickoffPitchBlack, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                        }
                                    }
                                } else {
                                    Button(
                                        onClick = onDismiss,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = KickoffPitchEmerald,
                                            contentColor = KickoffPitchBlack
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("missing_favorite_ok_btn")
                                    ) {
                                        Text("OK", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (isTv) {
        TvRightSideDrawer(
            visible = true,
            title = "${state.match.homeTeamName} vs ${state.match.awayTeamName}",
            subtitle = "$sanitizedChannelLabel • ${state.resolvedProviderName}",
            widthDp = 460.dp,
            onDismiss = onDismiss
        ) {
            renderSheetBody()
        }
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            containerColor = KickoffPitchBlack
        ) {
            renderSheetBody()
        }
    }
}

internal fun buildHonestStreamQualityLabel(streamName: String): String {
    val parsedQuality = StreamMetadataParser.extractQualityBadge(streamName)
    val hasHevc = Regex("""\b(?:HEVC|H\.?265)\b""", RegexOption.IGNORE_CASE).containsMatchIn(streamName)
    return when {
        parsedQuality == "4K UHD" -> "4K UHD"
        parsedQuality == "1080p FHD" -> "FHD 1080p"
        parsedQuality == "HD" -> "HD"
        hasHevc -> "HEVC"
        else -> "Live Stream"
    }
}

@Composable
private fun KickoffStaleSnapshotBanner(
    activeEdition: SetPlayEdition,
    onRefreshMatches: () -> Unit
) {
    val isTv = activeEdition == SetPlayEdition.TV
    val bannerShape = RoundedCornerShape(10.dp)
    val interactiveModifier = if (isTv) {
        Modifier.tvFocusableControl(
            accentColor = AmberGold,
            shape = bannerShape,
            focusedScale = 1.02f,
            onClick = onRefreshMatches
        )
    } else {
        Modifier
            .clip(bannerShape)
            .clickable(onClick = onRefreshMatches)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = if (isTv) 16.dp else 12.dp,
                vertical = if (isTv) 4.dp else 3.dp
            )
    ) {
        Surface(
            color = AmberGold.copy(alpha = 0.14f),
            shape = bannerShape,
            border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .then(interactiveModifier)
                .testTag("kickoff_stale_snapshot_banner")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = "Offline snapshot notice",
                    tint = AmberGold,
                    modifier = Modifier.size(if (isTv) 16.dp else 15.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Offline snapshot · Tap to refresh",
                    color = AmberGold,
                    fontSize = if (isTv) 13.sp else 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh matches",
                    tint = AmberGold,
                    modifier = Modifier.size(if (isTv) 16.dp else 15.dp)
                )
            }
        }
    }
}

