package com.example.ui.livetv

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.model.CategoryWithCount
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.sync.SyncStatus
import com.example.data.sync.SyncTelemetry
import com.example.ui.components.FramelessChannelLogo
import com.example.ui.components.SetPlaySearchBar
import com.example.ui.components.TvModalHost
import com.example.ui.components.TvRightSideDrawer
import com.example.ui.vod.formatSyncStatsSubtitle
import com.example.ui.theme.AmberGold
import com.example.ui.theme.CatchupGreen
import com.example.ui.theme.Champagne
import com.example.ui.theme.DarkGraphite
import com.example.ui.theme.LiveRed
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.PaleGold
import com.example.ui.theme.TV_MIN_BADGE_SP
import com.example.ui.theme.TV_MIN_BODY_SP
import com.example.ui.theme.TvBroadcastScarlet
import com.example.ui.theme.TvCrimsonRose
import com.example.ui.theme.TvDeepMaroon
import com.example.ui.theme.TvDpadThrottle
import com.example.ui.theme.TvMidnightSlate
import com.example.ui.theme.TvPlumMagenta
import com.example.ui.theme.TvTwilightIndigo
import com.example.ui.theme.calculateLiveTvGridColumns
import com.example.ui.theme.luxuryFocusableCard
import com.example.ui.theme.resolveClampedTvPaneWidthDp
import com.example.ui.theme.tvFocusableAction
import com.example.ui.theme.tvFocusablePill
import com.example.util.BouquetArchetype
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
import com.example.util.StreamMetadataParser
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

sealed interface LiveChannelListEntry {
    data class SectionDivider(val key: String, val label: String) : LiveChannelListEntry
    data class ChannelItem(val stream: StreamEntity) : LiveChannelListEntry
}

private val STAGE2_DIVIDER_TRIM_CHARS = charArrayOf(
    ' ', '\t', '\n', '\r', '=', '*', '#', '~', '▬', '♦', '✦', '•', '●', '★', '◆', '▪', '►', '❖', '✪',
    '|', '┃', '¦', ':', '-', '–', '—', '/', '\\'
)

/**
 * Pure Stage 2 channel list hygiene helper (PH-18 Phase 3):
 * - Drops leading provider separator rows (`ETHIOPIA ✦•✦`, `beIN Sports FHD |✦•✦`, etc.) before the
 *   first real playable channel.
 * - Converts mid-bouquet separator rows appearing after at least one playable channel into non-interactive
 *   [LiveChannelListEntry.SectionDivider] entries (skipping blank/symbol-only rows).
 * - Preserves every real playable channel (including duplicate names/streams) without merging.
 */
fun buildCleanedStage2Entries(
    channels: List<StreamEntity>,
    bouquetName: String
): List<LiveChannelListEntry> {
    if (channels.isEmpty()) return emptyList()
    val entries = mutableListOf<LiveChannelListEntry>()
    var seenPlayableChannel = false
    channels.forEachIndexed { index, stream ->
        if (StreamMetadataParser.isProviderSeparatorRow(stream.name)) {
            if (seenPlayableChannel) {
                val cleanedLabel = StreamMetadataParser.cleanBouquetTitle(stream.name)
                    .trim(*STAGE2_DIVIDER_TRIM_CHARS)
                    .trim()
                if (cleanedLabel.isNotBlank() && cleanedLabel.any { it.isLetterOrDigit() }) {
                    entries.add(
                        LiveChannelListEntry.SectionDivider(
                            key = "divider_${stream.id}_$index",
                            label = cleanedLabel.uppercase(Locale.ROOT)
                        )
                    )
                }
            }
        } else {
            seenPlayableChannel = true
            entries.add(LiveChannelListEntry.ChannelItem(stream))
        }
    }
    return entries
}

@Composable
fun LiveTvScreen(
    viewModel: LiveTvViewModel,
    activePlaylist: PlaylistEntity?,
    onChannelClick: (StreamEntity) -> Unit,
    isParentalUnlocked: Boolean = false,
    onRequestUnlockCategory: ((CategoryWithCount, () -> Unit) -> Unit)? = null,
    modifier: Modifier = Modifier,
    activeEdition: SetPlayEdition = EditionResolver.resolveEdition(LocalContext.current),
    currentlyPlayingStreamId: Long? = null
) {
    if (activePlaylist == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(TvMidnightSlate, TvTwilightIndigo, TvDeepMaroon.copy(alpha = 0.65f))
                    )
                )
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Default.LiveTv,
                    contentDescription = null,
                    tint = TvBroadcastScarlet,
                    modifier = Modifier.size(56.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "No Active Xtream Account",
                    color = PaleGold,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Open the navigation menu or tap the server icon to connect your SetPlay IPTV account.",
                    color = Champagne,
                    fontSize = 13.sp
                )
            }
        }
        return
    }

    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val activeQuickBucket by viewModel.activeQuickBucket.collectAsStateWithLifecycle()
    val focusedChannelId by viewModel.focusedChannelId.collectAsStateWithLifecycle()
    val categorySearchQuery by viewModel.categorySearchQuery.collectAsStateWithLifecycle()
    val channelFilterQuery by viewModel.channelFilterQuery.collectAsStateWithLifecycle()
    val channels by viewModel.channels.collectAsStateWithLifecycle()
    val currentLimit by viewModel.currentLimit.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val liveSyncTelemetry by viewModel.liveSyncTelemetry.collectAsStateWithLifecycle()

    if (activeEdition == SetPlayEdition.TV) {
        TvLiveThreePaneLayout(
            viewModel = viewModel,
            activePlaylist = activePlaylist,
            categories = categories,
            selectedCategory = selectedCategory,
            activeQuickBucket = activeQuickBucket,
            focusedChannelId = focusedChannelId,
            channels = channels,
            currentLimit = currentLimit,
            isRefreshing = isRefreshing,
            liveSyncTelemetry = liveSyncTelemetry,
            isParentalUnlocked = isParentalUnlocked,
            onRequestUnlockCategory = onRequestUnlockCategory,
            onChannelClick = onChannelClick,
            currentlyPlayingStreamId = currentlyPlayingStreamId,
            modifier = modifier
        )
        return
    }

    // Stage 1 & Stage 2 Phone State (PH-18 / PH-19)
    val pinnedBouquetIds by viewModel.pinnedBouquetIds.collectAsStateWithLifecycle()
    val recentBouquetIds by viewModel.recentBouquetIds.collectAsStateWithLifecycle()
    val isLogoWallMode by viewModel.isLogoWallMode.collectAsStateWithLifecycle()
    val recentLiveChannels by viewModel.recentLiveChannels.collectAsStateWithLifecycle()

    val openBouquetWithParentalGate: (CategoryWithCount) -> Unit = { category ->
        if (category.isLocked && !isParentalUnlocked) {
            onRequestUnlockCategory?.invoke(category) {
                viewModel.selectCategory(category)
            }
        } else {
            viewModel.selectCategory(category)
        }
    }

    // Intercept system back button when viewing a category's channels to return to the Category Directory (Phone edition)
    BackHandler(enabled = selectedCategory != null) {
        viewModel.selectCategory(null)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        TvMidnightSlate,
                        TvTwilightIndigo.copy(alpha = 0.72f),
                        TvMidnightSlate
                    )
                )
            )
            .testTag("live_tv_screen")
    ) {
        if (selectedCategory == null) {
            // =========================================================================
            // STAGE 1: SCROLL-REACTIVE HEADER & FLAT BOUQUET DIRECTORY (PH-19)
            // =========================================================================
            val directoryGridState = rememberLazyGridState()
            val reducedMotion = LocalReducedMotion.current
            var isHeaderVisible by remember { mutableStateOf(true) }
            val isAtTop by remember(directoryGridState) {
                derivedStateOf {
                    directoryGridState.firstVisibleItemIndex == 0 &&
                        directoryGridState.firstVisibleItemScrollOffset == 0
                }
            }
            LaunchedEffect(isAtTop, categorySearchQuery) {
                if (isAtTop || categorySearchQuery.isNotBlank()) {
                    isHeaderVisible = true
                }
            }
            val showStage1Header = isHeaderVisible || categorySearchQuery.isNotBlank() || isAtTop
            val headerNestedScrollConnection = remember(directoryGridState) {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        val deltaY = available.y
                        val pastTop = directoryGridState.firstVisibleItemIndex > 0 ||
                            directoryGridState.firstVisibleItemScrollOffset > 0
                        if (deltaY < -6f && pastTop) {
                            isHeaderVisible = false
                        } else if (deltaY > 4f) {
                            isHeaderVisible = true
                        }
                        return Offset.Zero
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(headerNestedScrollConnection)
            ) {
                AnimatedVisibility(
                    visible = showStage1Header,
                    enter = if (reducedMotion) fadeIn(tween(1)) else expandVertically() + fadeIn(),
                    exit = if (reducedMotion) fadeOut(tween(1)) else shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        // Compact Top Live Status Telemetry Bar
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = TvTwilightIndigo.copy(alpha = 0.88f),
                            border = BorderStroke(
                                width = 0.8.dp,
                                color = TvBroadcastScarlet.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(36.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(
                                                TvDeepMaroon.copy(alpha = 0.78f),
                                                TvTwilightIndigo,
                                                TvMidnightSlate
                                            )
                                        )
                                    )
                                    .padding(horizontal = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    LiveSignalPulseDot(
                                        color = TvBroadcastScarlet,
                                        size = 7.dp
                                    )
                                    Text(
                                        text = "LIVE TV",
                                        color = TvCrimsonRose,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 0.4.sp
                                    )
                                    Text(
                                        text = "•",
                                        color = Champagne.copy(alpha = 0.45f),
                                        fontSize = 10.sp
                                    )
                                    val channelLabel = if (activePlaylist.channelCount == 1) "Channel" else "Channels"
                                    val bouquetLabel = if (categories.size == 1) "Bouquet" else "Bouquets"
                                    Text(
                                        text = "%,d %s • %,d %s".format(
                                            activePlaylist.channelCount,
                                            channelLabel,
                                            categories.size,
                                            bouquetLabel
                                        ),
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        color = TvBroadcastScarlet.copy(alpha = 0.18f),
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(0.7.dp, TvCrimsonRose.copy(alpha = 0.55f)),
                                        modifier = Modifier
                                            .height(24.dp)
                                            .tvFocusablePill(
                                                accentColor = TvCrimsonRose,
                                                onClick = { viewModel.refreshLiveTv(activePlaylist) }
                                            )
                                            .testTag("section_refresh_button")
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.padding(horizontal = 8.dp)
                                        ) {
                                            if (isRefreshing) {
                                                CircularProgressIndicator(
                                                    color = TvCrimsonRose,
                                                    strokeWidth = 1.5.dp,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Default.Refresh,
                                                    contentDescription = "Refresh Live TV",
                                                    tint = TvCrimsonRose,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                            }
                                            Text(
                                                text = if (isRefreshing) "Syncing…" else "Refresh",
                                                color = Color.White,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        LiveTvSyncStatusBanner(
                            telemetry = liveSyncTelemetry,
                            onRefresh = { viewModel.refreshLiveTv(activePlaylist, force = true) },
                            onDismissPendingUpdate = { viewModel.dismissPendingUpdate(activePlaylist) }
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        // Honest Bouquet-Only Search Bar (Search -> Bouquet Results -> Select a Bouquet -> Open Stage 2)
                        SetPlaySearchBar(
                            query = categorySearchQuery,
                            onQueryChange = { viewModel.onCategorySearchQueryChanged(it) },
                            placeholder = "Search bouquets & lists...",
                            accentColor = TvCrimsonRose,
                            modifier = Modifier.testTag("category_search_input")
                        )
                    }
                }

            if (categories.isEmpty() && activePlaylist.channelCount == 0) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.Category,
                            contentDescription = null,
                            tint = TvCrimsonRose,
                            modifier = Modifier.size(60.dp)
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "No Live TV Categories Synced Yet",
                            color = PaleGold,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Tap 'Sync Catalog' on the KickOff screen or Accounts page to download categories and channels.",
                            color = Champagne,
                            fontSize = 13.sp
                        )
                    }
                }
            } else if (categories.isEmpty() && categorySearchQuery.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = TvCrimsonRose,
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "No matching bouquets found",
                            color = PaleGold,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Try searching by country, sport, or bouquet name.",
                            color = Champagne.copy(alpha = 0.72f),
                            fontSize = 12.sp
                        )
                    }
                }
            } else {
                val categoryById = remember(categories) {
                    categories.associateBy { it.categoryId }
                }
                val pinnedBouquets = remember(categories, pinnedBouquetIds) {
                    categories.filter { it.categoryId in pinnedBouquetIds }
                }
                val recentNonPinnedBouquets = remember(categoryById, recentBouquetIds, pinnedBouquetIds) {
                    recentBouquetIds
                        .asSequence()
                        .filter { it !in pinnedBouquetIds }
                        .mapNotNull { categoryById[it] }
                        .take(4)
                        .toList()
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    val columnCount = calculateLiveTvGridColumns(maxWidth.value.toInt())
                    LazyVerticalGrid(
                        state = directoryGridState,
                        columns = GridCells.Fixed(columnCount),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("live_categories_directory"),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 6.dp,
                            bottom = com.example.ui.theme.LocalBottomOverlayPadding.current + 16.dp
                        ),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (categorySearchQuery.isNotBlank()) {
                            // Flat, immediately tappable bouquet-only search results (ZERO individual channels)
                            items(categories, key = { "search_${it.categoryId}" }) { category ->
                                LiveCategoryDirectoryCard(
                                    category = category,
                                    isAllChannelsCard = false,
                                    isPinned = category.categoryId in pinnedBouquetIds,
                                    onTogglePin = { viewModel.togglePinBouquet(category.categoryId) },
                                    onClick = { openBouquetWithParentalGate(category) }
                                )
                            }
                        } else {
                            // RECENTLY WATCHED Live Strip (1-tap resume, frameless open-canvas logos)
                            if (recentLiveChannels.isNotEmpty()) {
                                item(
                                    key = "__recent_live_channels_strip__",
                                    span = { GridItemSpan(columnCount) }
                                ) {
                                    RecentlyWatchedLiveStrip(
                                        channels = recentLiveChannels,
                                        onChannelClick = onChannelClick,
                                        onRemoveChannel = { viewModel.removeFromRecentlyWatched(it) },
                                        onClearAll = { viewModel.clearRecentlyWatched() }
                                    )
                                }
                            }

                            // PINNED BOUQUETS Section
                            if (pinnedBouquets.isNotEmpty()) {
                                item(
                                    key = "__pinned_bouquets_header__",
                                    span = { GridItemSpan(columnCount) }
                                ) {
                                    LiveDirectorySectionLabel(
                                        title = "PINNED BOUQUETS",
                                        icon = Icons.Default.PushPin,
                                        accentColor = AmberGold
                                    )
                                }
                                items(pinnedBouquets, key = { "pinned_${it.categoryId}" }) { category ->
                                    LiveCategoryDirectoryCard(
                                        category = category,
                                        isAllChannelsCard = false,
                                        isPinned = true,
                                        cardTestTag = "pinned_category_card_${category.categoryId}",
                                        onTogglePin = { viewModel.togglePinBouquet(category.categoryId) },
                                        onClick = { openBouquetWithParentalGate(category) }
                                    )
                                }
                            }

                            // RECENT BOUQUETS Section (up to 4 non-pinned bouquets)
                            if (recentNonPinnedBouquets.isNotEmpty()) {
                                item(
                                    key = "__recent_bouquets_header__",
                                    span = { GridItemSpan(columnCount) }
                                ) {
                                    LiveDirectorySectionLabel(
                                        title = "RECENT BOUQUETS",
                                        icon = Icons.Default.History,
                                        accentColor = Champagne
                                    )
                                }
                                items(recentNonPinnedBouquets, key = { "recent_${it.categoryId}" }) { category ->
                                    LiveCategoryDirectoryCard(
                                        category = category,
                                        isAllChannelsCard = false,
                                        isPinned = false,
                                        cardTestTag = "recent_category_card_${category.categoryId}",
                                        onTogglePin = { viewModel.togglePinBouquet(category.categoryId) },
                                        onClick = { openBouquetWithParentalGate(category) }
                                    )
                                }
                            }

                            // FLAT BOUQUET DIRECTORY (PH-19: zero collapsible cluster folders)
                            if (recentLiveChannels.isNotEmpty() ||
                                pinnedBouquets.isNotEmpty() ||
                                recentNonPinnedBouquets.isNotEmpty()
                            ) {
                                item(
                                    key = "__all_bouquets_header__",
                                    span = { GridItemSpan(columnCount) }
                                ) {
                                    LiveDirectorySectionLabel(
                                        title = "ALL BOUQUETS",
                                        icon = Icons.Default.LiveTv,
                                        accentColor = TvCrimsonRose
                                    )
                                }
                            }
                            items(categories, key = { "flat_${it.categoryId}" }) { category ->
                                LiveCategoryDirectoryCard(
                                    category = category,
                                    isAllChannelsCard = false,
                                    isPinned = category.categoryId in pinnedBouquetIds,
                                    onTogglePin = { viewModel.togglePinBouquet(category.categoryId) },
                                    onClick = { openBouquetWithParentalGate(category) }
                                )
                            }
                        }
                    }
                }
            }
            }
        } else {
            // =========================================================================
            // STAGE 2: OPEN-CANVAS BROADCAST RAIL & FRAMELESS LOGO WALL (PH-18 Phase 3)
            // =========================================================================
            val currentCat = selectedCategory!!
            val isRealBouquet = currentCat.categoryId != LiveTvViewModel.ALL_CHANNELS_CATEGORY_ID &&
                currentCat.categoryId != LiveTvViewModel.FAVORITES_CATEGORY_ID
            val cleanedBouquetTitle = remember(currentCat.categoryName, isRealBouquet) {
                if (isRealBouquet) {
                    StreamMetadataParser.cleanBouquetTitle(currentCat.categoryName)
                } else {
                    currentCat.categoryName
                }
            }
            val stage2Entries = remember(channels, currentCat.categoryName) {
                buildCleanedStage2Entries(channels, currentCat.categoryName)
            }
            val playableChannelCount = remember(stage2Entries, currentCat.streamCount, channelFilterQuery) {
                val realCount = stage2Entries.count { it is LiveChannelListEntry.ChannelItem }
                if (channelFilterQuery.isBlank() && currentCat.streamCount > realCount && channels.size >= currentLimit) {
                    currentCat.streamCount
                } else if (realCount > 0) {
                    realCount
                } else {
                    currentCat.streamCount
                }
            }
            val isCurrentBouquetPinned = currentCat.categoryId in pinnedBouquetIds

            Surface(
                color = TvTwilightIndigo,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                listOf(TvDeepMaroon, TvPlumMagenta.copy(alpha = 0.8f), TvTwilightIndigo)
                            )
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = Color.White.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .height(34.dp)
                                .clip(RoundedCornerShape(50))
                                .tvFocusablePill(
                                    accentColor = TvBroadcastScarlet,
                                    shape = RoundedCornerShape(50),
                                    onClick = { viewModel.selectCategory(null) }
                                )
                                .testTag("back_to_categories_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 11.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back to Categories",
                                    tint = TvCrimsonRose,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Bouquets",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = cleanedBouquetTitle,
                                color = Color.White,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (playableChannelCount > 0) {
                                    "%,d %s".format(
                                        playableChannelCount,
                                        if (playableChannelCount == 1) "live channel" else "live channels"
                                    )
                                } else {
                                    "Browse channels"
                                },
                                color = TvCrimsonRose,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        if (isRealBouquet) {
                            IconButton(
                                onClick = { viewModel.togglePinBouquet(currentCat.categoryId) },
                                modifier = Modifier.testTag("stage2_pin_bouquet_toggle")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PushPin,
                                    contentDescription = if (isCurrentBouquetPinned) "Unpin bouquet" else "Pin bouquet",
                                    tint = if (isCurrentBouquetPinned) AmberGold else Color.White.copy(alpha = 0.62f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = { viewModel.toggleChannelViewMode() },
                            modifier = Modifier.testTag("live_channel_view_mode_toggle")
                        ) {
                            Icon(
                                imageVector = if (isLogoWallMode) {
                                    Icons.AutoMirrored.Filled.FormatListBulleted
                                } else {
                                    Icons.Default.GridView
                                },
                                contentDescription = if (isLogoWallMode) {
                                    "Switch to Broadcast Rail"
                                } else {
                                    "Switch to Frameless Logo Wall"
                                },
                                tint = PaleGold,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // In-bouquet channel filter bar
                    OutlinedTextField(
                        value = channelFilterQuery,
                        onValueChange = { viewModel.onChannelFilterQueryChanged(it) },
                        placeholder = {
                            Text(
                                text = "Filter channels inside $cleanedBouquetTitle...",
                                color = Champagne.copy(alpha = 0.65f),
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.Default.Search, contentDescription = "Filter Channels", tint = TvCrimsonRose)
                        },
                        trailingIcon = {
                            if (channelFilterQuery.isNotEmpty()) {
                                IconButton(onClick = { viewModel.onChannelFilterQueryChanged("") }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear", tint = Champagne)
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(22.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TvBroadcastScarlet,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
                            focusedContainerColor = TvMidnightSlate,
                            unfocusedContainerColor = TvMidnightSlate,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("channel_search_input")
                    )

                    LiveTvSyncStatusBanner(
                        telemetry = liveSyncTelemetry,
                        onRefresh = {
                            viewModel.refreshLiveTv(
                                playlist = activePlaylist,
                                categoryId = currentCat.categoryId,
                                force = false
                            )
                        },
                        onDismissPendingUpdate = { viewModel.dismissPendingUpdate(activePlaylist) }
                    )
                }
            }

            if (stage2Entries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.LiveTv,
                            contentDescription = null,
                            tint = TvCrimsonRose,
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "No channels found in this bouquet.",
                            color = PaleGold,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            } else if (!isLogoWallMode) {
                // MODE A — Open-Canvas Broadcast Rail (Default)
                val listState = rememberLazyListState()
                val shouldLoadMore by remember(channels.size, currentLimit, stage2Entries.size) {
                    derivedStateOf {
                        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                        channels.size >= currentLimit && lastVisible >= (stage2Entries.size - 24).coerceAtLeast(0)
                    }
                }
                LaunchedEffect(shouldLoadMore) {
                    if (shouldLoadMore) {
                        viewModel.loadMore()
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("live_channels_list"),
                    contentPadding = PaddingValues(
                        top = 4.dp,
                        bottom = com.example.ui.theme.LocalBottomOverlayPadding.current + 16.dp
                    )
                ) {
                    itemsIndexed(
                        items = stage2Entries,
                        key = { _, entry ->
                            when (entry) {
                                is LiveChannelListEntry.SectionDivider -> entry.key
                                is LiveChannelListEntry.ChannelItem -> "rail_${entry.stream.id}"
                            }
                        }
                    ) { index, entry ->
                        when (entry) {
                            is LiveChannelListEntry.SectionDivider -> {
                                Stage2SectionDividerRow(label = entry.label)
                            }
                            is LiveChannelListEntry.ChannelItem -> {
                                val stream = entry.stream
                                val isPlaying = currentlyPlayingStreamId != null &&
                                    stream.id == currentlyPlayingStreamId
                                OpenCanvasBroadcastRailRow(
                                    stream = stream,
                                    bouquetName = currentCat.categoryName,
                                    isPlaying = isPlaying,
                                    onClick = { onChannelClick(stream) },
                                    onToggleFavorite = { viewModel.toggleFavorite(stream.id, stream.isFavorite) }
                                )
                                if (index < stage2Entries.lastIndex) {
                                    HorizontalDivider(
                                        thickness = 0.5.dp,
                                        color = Color.White.copy(alpha = 0.06f),
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // MODE B — Frameless Logo Wall
                val gridState = rememberLazyGridState()
                val shouldLoadMore by remember(channels.size, currentLimit, stage2Entries.size) {
                    derivedStateOf {
                        val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                        channels.size >= currentLimit && lastVisible >= (stage2Entries.size - 24).coerceAtLeast(0)
                    }
                }
                LaunchedEffect(shouldLoadMore) {
                    if (shouldLoadMore) {
                        viewModel.loadMore()
                    }
                }

                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 152.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("live_channels_list"),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = 8.dp,
                        bottom = com.example.ui.theme.LocalBottomOverlayPadding.current + 16.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    stage2Entries.forEach { entry ->
                        when (entry) {
                            is LiveChannelListEntry.SectionDivider -> {
                                item(
                                    key = entry.key,
                                    span = { GridItemSpan(maxLineSpan) }
                                ) {
                                    Stage2SectionDividerRow(label = entry.label)
                                }
                            }
                            is LiveChannelListEntry.ChannelItem -> {
                                val stream = entry.stream
                                item(key = "wall_${stream.id}") {
                                    val isPlaying = currentlyPlayingStreamId != null &&
                                        stream.id == currentlyPlayingStreamId
                                    FramelessLogoWallTile(
                                        stream = stream,
                                        bouquetName = currentCat.categoryName,
                                        isPlaying = isPlaying,
                                        onClick = { onChannelClick(stream) },
                                        onLongPressFavorite = {
                                            viewModel.toggleFavorite(stream.id, stream.isFavorite)
                                        }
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

@Composable
internal fun LiveTvSyncStatusBanner(
    telemetry: SyncTelemetry,
    onRefresh: () -> Unit,
    onDismissPendingUpdate: () -> Unit
) {
    val showPendingChip = !telemetry.isActive &&
        telemetry.status != SyncStatus.FAILED &&
        telemetry.status != SyncStatus.INTERRUPTED &&
        telemetry.pendingUpdateAvailable
    val showSyncBanner = telemetry.isActive ||
        telemetry.status == SyncStatus.INTERRUPTED ||
        telemetry.status == SyncStatus.FAILED

    if (!showSyncBanner && !showPendingChip) return

    Spacer(modifier = Modifier.height(6.dp))

    if (showPendingChip) {
        Surface(
            color = TvTwilightIndigo.copy(alpha = 0.94f),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(0.9.dp, TvCrimsonRose.copy(alpha = 0.65f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("live_pending_update_chip")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onRefresh)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = "Updates available",
                        tint = TvCrimsonRose,
                        modifier = Modifier.size(15.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Updates available • Refresh",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (telemetry.pendingUpdateSummary.isNotBlank()) {
                            Text(
                                text = telemetry.pendingUpdateSummary,
                                color = Champagne.copy(alpha = 0.80f),
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onDismissPendingUpdate,
                    modifier = Modifier
                        .size(28.dp)
                        .testTag("live_pending_update_dismiss_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Dismiss update notice",
                        tint = Champagne.copy(alpha = 0.80f),
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
        return
    }

    val isInterrupted = telemetry.status == SyncStatus.INTERRUPTED
    val isFailed = telemetry.status == SyncStatus.FAILED
    val hasDeterminate = telemetry.isActive &&
        !telemetry.isIndeterminate &&
        telemetry.progressPercent in 1..99
    val hasIndeterminate = telemetry.isActive && !hasDeterminate
    val stageTitle = when {
        isFailed -> "Sync failed • ${telemetry.errorMessage.ifBlank { "Check connection" }}"
        isInterrupted -> "Sync interrupted — Resume"
        telemetry.status == SyncStatus.PENDING -> telemetry.pendingUpdateSummary.takeIf { it.isNotBlank() }
            ?: "Queued for Live TV sync…"
        else -> telemetry.stage.label
    }
    val statsSubtitle = remember(telemetry) { formatSyncStatsSubtitle(telemetry) }

    Surface(
        color = when {
            isFailed -> Color(0xFF2B1018).copy(alpha = 0.94f)
            isInterrupted -> Color(0xFF2C220B).copy(alpha = 0.94f)
            else -> TvTwilightIndigo.copy(alpha = 0.94f)
        },
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = 0.9.dp,
            color = when {
                isFailed -> LiveRed.copy(alpha = 0.72f)
                isInterrupted -> AmberGold.copy(alpha = 0.75f)
                else -> TvCrimsonRose.copy(alpha = 0.55f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("live_sync_status_banner")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    when {
                        hasIndeterminate -> {
                            CircularProgressIndicator(
                                color = TvCrimsonRose,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        isInterrupted -> {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Sync Interrupted",
                                tint = AmberGold,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        isFailed -> {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = "Sync Failed",
                                tint = LiveRed,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        else -> Unit
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stageTitle,
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (statsSubtitle.isNotBlank() && !isFailed) {
                            Text(
                                text = statsSubtitle,
                                color = Champagne.copy(alpha = 0.80f),
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (hasDeterminate) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${telemetry.progressPercent}%",
                        color = TvCrimsonRose,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                if (isInterrupted || isFailed) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = (if (isInterrupted) AmberGold else LiveRed).copy(alpha = 0.24f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(
                            0.8.dp,
                            (if (isInterrupted) AmberGold else LiveRed).copy(alpha = 0.82f)
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .tvFocusablePill(
                                accentColor = if (isInterrupted) AmberGold else LiveRed,
                                onClick = onRefresh
                            )
                            .testTag(if (isInterrupted) "live_sync_resume_btn" else "live_sync_retry_btn")
                    ) {
                        Text(
                            text = if (isInterrupted) "Resume" else "Retry",
                            color = if (isInterrupted) PaleGold else Color.White,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (hasDeterminate) {
                LinearProgressIndicator(
                    progress = { telemetry.progressPercent / 100f },
                    color = TvCrimsonRose,
                    trackColor = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(50))
                )
            } else if (hasIndeterminate) {
                LinearProgressIndicator(
                    color = TvCrimsonRose,
                    trackColor = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(50))
                )
            }
        }
    }
}

private fun bouquetArchetypeAccentColor(archetype: BouquetArchetype): Color = when (archetype) {
    BouquetArchetype.SPORTS -> Color(0xFF10B981)
    BouquetArchetype.CINEMA -> Color(0xFFF59E0B)
    BouquetArchetype.KIDS -> Color(0xFF38BDF8)
    BouquetArchetype.NEWS -> Color(0xFF60A5FA)
    BouquetArchetype.CONTINUOUS_24_7 -> Color(0xFFA78BFA)
    BouquetArchetype.REGIONAL -> Color(0xFFF43F5E)
}

private fun bouquetArchetypeIcon(archetype: BouquetArchetype): ImageVector = when (archetype) {
    BouquetArchetype.SPORTS -> Icons.Default.SportsSoccer
    BouquetArchetype.CINEMA -> Icons.Default.Movie
    BouquetArchetype.KIDS -> Icons.Default.ChildCare
    BouquetArchetype.NEWS -> Icons.Default.Newspaper
    BouquetArchetype.CONTINUOUS_24_7 -> Icons.Default.Schedule
    BouquetArchetype.REGIONAL -> Icons.Default.Public
}

private fun bouquetClusterAccentColor(groupKey: String): Color = when (groupKey) {
    "mena" -> Color(0xFFF43F5E)
    "africa" -> Color(0xFF10B981)
    "sports" -> Color(0xFF10B981)
    "24_7" -> Color(0xFFA78BFA)
    "france", "uk", "europe_intl" -> Color(0xFF60A5FA)
    "north_america", "spanish" -> Color(0xFFF59E0B)
    else -> TvCrimsonRose
}

@Composable
private fun LiveDirectoryQuickAccessRow(
    totalChannelCount: Int,
    favoriteLiveCount: Int,
    showClusterModeToggle: Boolean,
    isFlatDirectoryMode: Boolean,
    onOpenAllChannels: () -> Unit,
    onOpenFavorites: () -> Unit,
    onToggleDirectoryMode: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            color = TvDeepMaroon.copy(alpha = 0.88f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(0.9.dp, TvBroadcastScarlet.copy(alpha = 0.55f)),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onOpenAllChannels)
                .testTag("category_card_${LiveTvViewModel.ALL_CHANNELS_CATEGORY_ID}")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.LiveTv,
                    contentDescription = null,
                    tint = TvCrimsonRose,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "All Channels",
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "%,d live".format(totalChannelCount),
                        color = PaleGold.copy(alpha = 0.85f),
                        fontSize = 10.sp,
                        maxLines = 1
                    )
                }
            }
        }

        Surface(
            color = TvTwilightIndigo.copy(alpha = 0.92f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(0.9.dp, AmberGold.copy(alpha = 0.42f)),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onOpenFavorites)
                .testTag("category_card_${LiveTvViewModel.FAVORITES_CATEGORY_ID}")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = AmberGold,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Favorites",
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "%,d saved".format(favoriteLiveCount),
                        color = Champagne.copy(alpha = 0.78f),
                        fontSize = 10.sp,
                        maxLines = 1
                    )
                }
            }
        }

        if (showClusterModeToggle) {
            Surface(
                color = Color.White.copy(alpha = 0.06f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.14f))
            ) {
                IconButton(
                    onClick = onToggleDirectoryMode,
                    modifier = Modifier.testTag("live_directory_mode_toggle")
                ) {
                    Icon(
                        imageVector = if (isFlatDirectoryMode) {
                            Icons.Default.FolderOpen
                        } else {
                            Icons.AutoMirrored.Filled.FormatListBulleted
                        },
                        contentDescription = if (isFlatDirectoryMode) {
                            "Switch to Grouped Bouquets"
                        } else {
                            "Switch to Flat All Bouquets"
                        },
                        tint = PaleGold,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveDirectorySectionLabel(
    title: String,
    icon: ImageVector,
    accentColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = title,
            color = accentColor.copy(alpha = 0.92f),
            fontSize = 10.5.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.9.sp
        )
    }
}

@Composable
private fun RecentlyWatchedLiveStrip(
    channels: List<StreamEntity>,
    onChannelClick: (StreamEntity) -> Unit,
    onRemoveChannel: ((StreamEntity) -> Unit)? = null,
    onClearAll: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            LiveDirectorySectionLabel(
                title = "RECENTLY WATCHED",
                icon = Icons.Default.History,
                accentColor = TvCrimsonRose
            )
            if (onClearAll != null && channels.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onClearAll() }
                        .testTag("live_recent_clear_all")
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Clear",
                        color = Champagne.copy(alpha = 0.82f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(horizontal = 2.dp)
        ) {
            items(channels, key = { "recent_live_${it.id}" }) { stream ->
                val displayName = remember(stream.name) {
                    StreamMetadataParser.cleanDisplayTitle(stream.name)
                }
                Box(
                    modifier = Modifier
                        .width(86.dp)
                        .heightIn(min = 64.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onChannelClick(stream) }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        FramelessChannelLogo(
                            logoUrl = stream.streamIcon,
                            channelName = stream.name,
                            width = 56.dp,
                            height = 32.dp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = displayName,
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }

                    if (onRemoveChannel != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .minimumInteractiveComponentSize()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { onRemoveChannel(stream) }
                                )
                                .testTag("live_recent_remove_${stream.streamId}")
                                .padding(top = 2.dp, end = 2.dp),
                            contentAlignment = Alignment.TopEnd
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xCC0B111C))
                                    .border(0.7.dp, Color.White.copy(alpha = 0.24f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Remove from Recently Watched",
                                    tint = Color.White.copy(alpha = 0.90f),
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BouquetClusterHeaderRow(
    group: BouquetClusterGroup,
    isExpanded: Boolean,
    onToggle: () -> Unit
) {
    val accentColor = remember(group.groupKey) { bouquetClusterAccentColor(group.groupKey) }
    Surface(
        color = TvTwilightIndigo.copy(alpha = if (isExpanded) 0.94f else 0.72f),
        shape = RoundedCornerShape(13.dp),
        border = BorderStroke(
            width = 0.8.dp,
            color = if (isExpanded) accentColor.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.10f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(13.dp))
            .clickable(onClick = onToggle)
            .testTag("bouquet_cluster_${group.groupKey}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(accentColor)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = group.displayName,
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val bouquetUnit = if (group.bouquets.size == 1) "bouquet" else "bouquets"
                Text(
                    text = "${group.bouquets.size} $bouquetUnit • %,d ch".format(group.totalChannelCount),
                    color = Champagne.copy(alpha = 0.72f),
                    fontSize = 10.5.sp,
                    maxLines = 1
                )
            }
            Icon(
                imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (isExpanded) "Collapse ${group.displayName}" else "Expand ${group.displayName}",
                tint = if (isExpanded) accentColor else Champagne.copy(alpha = 0.75f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun LiveCategoryDirectoryCard(
    category: CategoryWithCount,
    isAllChannelsCard: Boolean,
    onClick: () -> Unit,
    isPinned: Boolean = false,
    onTogglePin: (() -> Unit)? = null,
    cardTestTag: String = "category_card_${category.categoryId}"
) {
    val identity = remember(category.categoryName) {
        StreamMetadataParser.classifyBouquetIdentity(category.categoryName)
    }
    val accentColor = remember(identity.archetype, isAllChannelsCard) {
        if (isAllChannelsCard) AmberGold else bouquetArchetypeAccentColor(identity.archetype)
    }
    val badgeText = remember(identity, isAllChannelsCard) {
        when {
            isAllChannelsCard -> null
            identity.archetype == BouquetArchetype.CONTINUOUS_24_7 -> "24/7"
            !identity.regionBadge.isNullOrBlank() -> identity.regionBadge.take(4)
            else -> null
        }
    }
    val archetypeIcon = remember(identity.archetype, isAllChannelsCard) {
        if (isAllChannelsCard) Icons.Default.LiveTv else bouquetArchetypeIcon(identity.archetype)
    }
    val displayTitle = remember(category.categoryName, identity.cleanedTitle, isAllChannelsCard) {
        if (isAllChannelsCard) category.categoryName else identity.cleanedTitle
    }
    val contextualSubtitle = remember(identity.subtitlePrefix, category.streamCount, isAllChannelsCard) {
        val unit = if (category.streamCount == 1) "channel" else "channels"
        if (isAllChannelsCard) {
            "Full Live Broadcast Lineup • %,d %s".format(category.streamCount, unit)
        } else {
            "${identity.subtitlePrefix} • %,d %s".format(category.streamCount, unit)
        }
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isAllChannelsCard) TvDeepMaroon else TvTwilightIndigo
        ),
        border = BorderStroke(
            width = 0.9.dp,
            brush = Brush.horizontalGradient(
                listOf(
                    accentColor.copy(alpha = if (isAllChannelsCard) 0.72f else 0.34f),
                    Color.White.copy(alpha = 0.06f)
                )
            )
        ),
        modifier = Modifier
            .fillMaxWidth()
            .luxuryFocusableCard(
                accentColor = accentColor,
                shape = RoundedCornerShape(14.dp),
                onClick = onClick
            )
            .testTag(cardTestTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            if (isAllChannelsCard) TvDeepMaroon else TvTwilightIndigo.copy(alpha = 0.96f),
                            TvMidnightSlate.copy(alpha = 0.94f)
                        )
                    )
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 3.dp Semantic Left Accent Spine colored by BouquetArchetype
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(60.dp)
                    .background(accentColor)
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Compact Archetype Micro-Glyph or Region Monogram (no heavy red rounded square)
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(34.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (badgeText != null) {
                        Text(
                            text = badgeText,
                            color = accentColor,
                            fontSize = if (badgeText.length >= 4) 10.sp else 12.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.5.sp,
                            maxLines = 1
                        )
                    } else {
                        Icon(
                            imageVector = archetypeIcon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = displayTitle,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (category.isLocked) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "Locked Category",
                                tint = LiveRed,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = contextualSubtitle,
                        color = Champagne.copy(alpha = 0.72f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (!isAllChannelsCard && onTogglePin != null) {
                    IconButton(onClick = onTogglePin) {
                        Icon(
                            imageVector = Icons.Default.PushPin,
                            contentDescription = if (isPinned) "Unpin bouquet" else "Pin bouquet",
                            tint = if (isPinned) accentColor else Color.White.copy(alpha = 0.34f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                if (category.streamCount > 0) {
                    Surface(
                        color = Color(0xFF0A0D18),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(0.7.dp, accentColor.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = "%,d".format(category.streamCount),
                            color = PaleGold,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.5.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                }

                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = "Open Category",
                    tint = accentColor.copy(alpha = 0.78f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun Stage2SectionDividerRow(label: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.45f),
            fontSize = 10.5.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.1.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun OnAirEqualizerBars(
    color: Color = TvBroadcastScarlet,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val h1: Float
    val h2: Float
    val h3: Float
    if (reducedMotion) {
        h1 = 0.65f
        h2 = 1.0f
        h3 = 0.55f
    } else {
        val transition = rememberInfiniteTransition(label = "on_air_eq")
        val a1 by transition.animateFloat(
            initialValue = 0.30f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
            label = "eq_bar_1"
        )
        val a2 by transition.animateFloat(
            initialValue = 1.0f,
            targetValue = 0.28f,
            animationSpec = infiniteRepeatable(tween(540), RepeatMode.Reverse),
            label = "eq_bar_2"
        )
        val a3 by transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(tween(360), RepeatMode.Reverse),
            label = "eq_bar_3"
        )
        h1 = a1
        h2 = a2
        h3 = a3
    }
    Row(
        modifier = modifier.height(11.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Box(
            modifier = Modifier
                .width(2.dp)
                .fillMaxHeight(h1)
                .background(color, RoundedCornerShape(1.dp))
        )
        Box(
            modifier = Modifier
                .width(2.dp)
                .fillMaxHeight(h2)
                .background(color, RoundedCornerShape(1.dp))
        )
        Box(
            modifier = Modifier
                .width(2.dp)
                .fillMaxHeight(h3)
                .background(color, RoundedCornerShape(1.dp))
        )
    }
}

@Composable
private fun OpenCanvasBroadcastRailRow(
    stream: StreamEntity,
    bouquetName: String,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val displayName = remember(stream.name, bouquetName) {
        StreamMetadataParser.stripRedundantBouquetPrefix(stream.name, bouquetName)
    }
    val compactQuality = remember(stream.name) {
        StreamMetadataParser.extractCompactQualityBadge(stream.name)
    }
    val isUltraHd = compactQuality == "4K"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .background(
                if (isPlaying) TvBroadcastScarlet.copy(alpha = 0.10f) else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(start = 0.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
            .testTag("channel_item_${stream.streamId}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 2dp vertical live crimson edge glow when currently playing
        Box(
            modifier = Modifier
                .width(2.dp)
                .height(44.dp)
                .background(if (isPlaying) TvBroadcastScarlet else Color.Transparent)
        )

        Spacer(modifier = Modifier.width(12.dp))

        FramelessChannelLogo(
            logoUrl = stream.streamIcon,
            channelName = displayName,
            width = 68.dp,
            height = 38.dp,
            isPlaying = isPlaying
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = displayName,
                    color = if (isPlaying) Color.White else Color.White.copy(alpha = 0.94f),
                    fontSize = 14.sp,
                    fontWeight = if (isPlaying) FontWeight.ExtraBold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (compactQuality != null) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        color = Color.White.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(
                            0.6.dp,
                            if (isUltraHd) AmberGold.copy(alpha = 0.72f) else TvCrimsonRose.copy(alpha = 0.45f)
                        )
                    ) {
                        Text(
                            text = compactQuality,
                            color = if (isUltraHd) AmberGold else PaleGold,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 4.5.dp, vertical = 1.dp)
                        )
                    }
                }
                if (stream.isLocked) {
                    Spacer(modifier = Modifier.width(5.dp))
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Locked",
                        tint = LiveRed,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }

            if (isPlaying) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    OnAirEqualizerBars(color = TvBroadcastScarlet)
                    Text(
                        text = "ON AIR",
                        color = TvCrimsonRose,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.6.sp
                    )
                }
            }
        }

        IconButton(
            onClick = onToggleFavorite,
            modifier = Modifier.testTag("channel_fav_${stream.streamId}")
        ) {
            Icon(
                imageVector = if (stream.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                contentDescription = if (stream.isFavorite) "Remove favorite" else "Add favorite",
                tint = if (stream.isFavorite) AmberGold else Champagne.copy(alpha = 0.55f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FramelessLogoWallTile(
    stream: StreamEntity,
    bouquetName: String,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onLongPressFavorite: () -> Unit
) {
    val displayName = remember(stream.name, bouquetName) {
        StreamMetadataParser.stripRedundantBouquetPrefix(stream.name, bouquetName)
    }
    val compactQuality = remember(stream.name) {
        StreamMetadataParser.extractCompactQualityBadge(stream.name)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 96.dp)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongPressFavorite
            )
            .padding(horizontal = 6.dp, vertical = 8.dp)
            .testTag("channel_item_${stream.streamId}"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            FramelessChannelLogo(
                logoUrl = stream.streamIcon,
                channelName = displayName,
                width = 92.dp,
                height = 48.dp,
                isPlaying = isPlaying
            )
            if (stream.isFavorite) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = "Favorite",
                    tint = AmberGold,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(14.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = displayName,
            color = if (isPlaying) Color.White else Color.White.copy(alpha = 0.90f),
            fontSize = 12.sp,
            fontWeight = if (isPlaying) FontWeight.ExtraBold else FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )

        if (isPlaying || compactQuality != null) {
            Spacer(modifier = Modifier.height(3.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (isPlaying) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(TvBroadcastScarlet)
                    )
                    Text(
                        text = "ON AIR",
                        color = TvCrimsonRose,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.5.sp
                    )
                }
                if (compactQuality != null) {
                    Text(
                        text = compactQuality,
                        color = if (compactQuality == "4K") AmberGold else Champagne.copy(alpha = 0.72f),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveSignalPulseDot(
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "live_signal_pulse_dot")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "live_signal_dot_alpha"
    )
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer { alpha = pulseAlpha }
            .background(color, CircleShape)
    )
}

/**
 * 10-Foot Android TV 3-Pane Split Live TV Layout (ADR-005 / ADR-006 / ADR-008):
 * - Pane 1 (Left, 240dp): Pinned Favorites & Recently Watched + All Channels + IPTV Categories
 * - Pane 2 (Center, weight 1f): Virtualized Channel EPG List with OK watch & Hold-OK context drawer
 * - Pane 3 (Right, 300dp): Live Channel Info Preview with logo, StreamMetadataParser badges & remote hints
 * - Hardware remote shortcuts: 0-9 numeric direct channel jump (1.6s HUD) & CH+/CH- stepping
 */
@Composable
fun TvLiveThreePaneLayout(
    viewModel: LiveTvViewModel,
    activePlaylist: PlaylistEntity,
    categories: List<CategoryWithCount>,
    selectedCategory: CategoryWithCount?,
    activeQuickBucket: LiveTvQuickBucket,
    focusedChannelId: Long?,
    channels: List<StreamEntity>,
    currentLimit: Int,
    isRefreshing: Boolean,
    liveSyncTelemetry: SyncTelemetry,
    isParentalUnlocked: Boolean,
    onRequestUnlockCategory: ((CategoryWithCount, () -> Unit) -> Unit)?,
    onChannelClick: (StreamEntity) -> Unit,
    currentlyPlayingStreamId: Long? = null,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val channelListState = rememberLazyListState()
    val categoryListState = rememberLazyListState()
    val channelRowFocusRequesters = remember { mutableMapOf<Long, FocusRequester>() }
    val channelStepThrottle = remember { TvDpadThrottle(minIntervalMs = 120L) }

    var numericJumpDigits by remember { mutableStateOf("") }
    var contextDrawerChannelId by remember { mutableStateOf<Long?>(null) }
    var contextDrawerFallbackChannel by remember { mutableStateOf<StreamEntity?>(null) }
    var showBouquetSearchModal by remember { mutableStateOf(false) }
    var bouquetSearchQuery by remember { mutableStateOf("") }
    var pendingFocusPane2AfterBouquetSelect by remember { mutableStateOf(false) }
    val searchButtonFocusRequester = remember { FocusRequester() }
    val pane2ListFocusRequester = remember { FocusRequester() }
    var debouncedPreviewChannelId by remember { mutableStateOf(focusedChannelId) }

    // PH-18 Phase 4: Suppress provider separator rows so numeric remote jump and D-pad focus only land on real playable channels
    val playableChannels = remember(channels) {
        channels.filter { !StreamMetadataParser.isProviderSeparatorRow(it.name) }
    }

    val selectedBouquetRawName = remember(activeQuickBucket, selectedCategory) {
        if (activeQuickBucket == LiveTvQuickBucket.CATEGORY &&
            selectedCategory != null &&
            selectedCategory.categoryId != LiveTvViewModel.ALL_CHANNELS_CATEGORY_ID
        ) {
            selectedCategory.categoryName
        } else {
            ""
        }
    }

    val allChannelsCategory = remember(activePlaylist.channelCount) {
        CategoryWithCount(
            categoryId = LiveTvViewModel.ALL_CHANNELS_CATEGORY_ID,
            categoryName = "All Live Channels",
            type = "LIVE",
            isLocked = false,
            streamCount = activePlaylist.channelCount
        )
    }

    // Prune stale per-channel FocusRequester entries when switching categories or buckets
    LaunchedEffect(selectedCategory?.categoryId, activeQuickBucket) {
        val activeIds = playableChannels.mapTo(HashSet(playableChannels.size)) { it.streamId }
        if (activeIds.isEmpty()) {
            channelRowFocusRequesters.clear()
        } else {
            channelRowFocusRequesters.keys.retainAll(activeIds)
        }
    }

    // Ensure TV users land directly on live channels instead of an empty Pane 2
    LaunchedEffect(activePlaylist.id, categories, selectedCategory, activeQuickBucket) {
        if (activeQuickBucket == LiveTvQuickBucket.CATEGORY && selectedCategory == null) {
            val firstUnlocked = categories.firstOrNull { !it.isLocked || isParentalUnlocked }
            if (firstUnlocked != null) {
                viewModel.selectCategory(firstUnlocked)
            } else {
                viewModel.selectCategory(allChannelsCategory)
            }
        }
    }

    // Auto-clear numeric channel jump HUD pill after 1.6s of inactivity
    LaunchedEffect(numericJumpDigits) {
        if (numericJumpDigits.isNotEmpty()) {
            delay(1_600L)
            numericJumpDigits = ""
        }
    }

    // Keep Pane 3 live preview synchronized whenever channel list changes
    LaunchedEffect(playableChannels, focusedChannelId) {
        if (playableChannels.isNotEmpty() && playableChannels.none { it.streamId == focusedChannelId }) {
            viewModel.updateFocusedChannel(playableChannels.first().streamId)
        }
    }

    // PH-20 Phase 4: Debounce Pane 3 preview channel updates by 120ms to eliminate stutter during rapid D-pad hold-scrolling
    LaunchedEffect(focusedChannelId) {
        if (focusedChannelId == null) {
            debouncedPreviewChannelId = null
        } else if (debouncedPreviewChannelId == null) {
            debouncedPreviewChannelId = focusedChannelId
        } else {
            delay(120L)
            debouncedPreviewChannelId = focusedChannelId
        }
    }

    // Move D-pad focus straight into Pane 2 after selecting a bouquet from Bouquet-Only Search
    LaunchedEffect(pendingFocusPane2AfterBouquetSelect, showBouquetSearchModal, selectedCategory?.categoryId, playableChannels) {
        if (pendingFocusPane2AfterBouquetSelect && !showBouquetSearchModal && playableChannels.isNotEmpty()) {
            val firstChannel = playableChannels.first()
            viewModel.updateFocusedChannel(firstChannel.streamId)
            channelListState.scrollToItem(0)
            delay(48L)
            val focusedRow = runCatching {
                channelRowFocusRequesters[firstChannel.streamId]?.requestFocus()
                true
            }.getOrDefault(false)
            if (!focusedRow) {
                runCatching { pane2ListFocusRequester.requestFocus() }
            }
            pendingFocusPane2AfterBouquetSelect = false
        }
    }

    val shouldLoadMore by remember(channels.size, playableChannels.size, currentLimit) {
        derivedStateOf {
            val lastVisible = channelListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            channels.size >= currentLimit && lastVisible >= (playableChannels.size - 24).coerceAtLeast(0)
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            viewModel.loadNextPage()
        }
    }

    val focusedChannel = remember(playableChannels, focusedChannelId) {
        playableChannels.firstOrNull { it.streamId == focusedChannelId } ?: playableChannels.firstOrNull()
    }
    val debouncedPreviewChannel = remember(playableChannels, debouncedPreviewChannelId, focusedChannel) {
        playableChannels.firstOrNull { it.streamId == debouncedPreviewChannelId } ?: focusedChannel
    }

    val activeDrawerChannel = remember(contextDrawerChannelId, playableChannels, contextDrawerFallbackChannel) {
        val targetId = contextDrawerChannelId
        if (targetId == null) {
            null
        } else {
            playableChannels.firstOrNull { it.streamId == targetId } ?: contextDrawerFallbackChannel
        }
    }

    val activeCategoryLabel = remember(activeQuickBucket, selectedCategory) {
        when (activeQuickBucket) {
            LiveTvQuickBucket.FAVORITES -> "Favorites"
            LiveTvQuickBucket.RECENTLY_WATCHED -> "Recently Watched"
            LiveTvQuickBucket.CATEGORY -> {
                val cat = selectedCategory
                if (cat == null || cat.categoryId == LiveTvViewModel.ALL_CHANNELS_CATEGORY_ID) {
                    "All Live Channels"
                } else {
                    StreamMetadataParser.cleanBouquetTitle(cat.categoryName)
                        .ifBlank { StreamMetadataParser.cleanDisplayTitle(cat.categoryName) }
                }
            }
        }
    }

    fun jumpFocusToChannelIndex(targetIndex: Int) {
        if (targetIndex !in playableChannels.indices) return
        val targetChannel = playableChannels[targetIndex]
        viewModel.updateFocusedChannel(targetChannel.streamId)
        scope.launch {
            channelListState.animateScrollToItem(targetIndex)
            runCatching {
                channelRowFocusRequesters[targetChannel.streamId]?.requestFocus()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        TvMidnightSlate,
                        TvTwilightIndigo.copy(alpha = 0.78f),
                        Color(0xFF0A0F1A)
                    )
                )
            )
            .onPreviewKeyEvent { keyEvent ->
                if (activeDrawerChannel != null || showBouquetSearchModal || keyEvent.type != KeyEventType.KeyDown) {
                    false
                } else {
                    val nativeCode = keyEvent.nativeKeyEvent.keyCode
                    val digitChar = extractTvRemoteDigitChar(nativeCode)
                    when {
                        keyEvent.key == Key.Search || nativeCode == KeyEvent.KEYCODE_SEARCH -> {
                            showBouquetSearchModal = true
                            true
                        }
                        digitChar != null -> {
                            val nextDigits = (numericJumpDigits + digitChar).take(4)
                            numericJumpDigits = nextDigits
                            val targetIdx = resolveDirectChannelNumberJump(nextDigits, playableChannels)
                            if (targetIdx != null) {
                                jumpFocusToChannelIndex(targetIdx)
                            }
                            true
                        }
                        nativeCode == KeyEvent.KEYCODE_CHANNEL_UP -> {
                            if (playableChannels.isNotEmpty() && channelStepThrottle.shouldAccept(nativeCode)) {
                                val currentIdx = playableChannels.indexOfFirst { it.streamId == focusedChannel?.streamId }
                                    .coerceAtLeast(0)
                                val prevIdx = (currentIdx - 1).coerceAtLeast(0)
                                jumpFocusToChannelIndex(prevIdx)
                            }
                            true
                        }
                        nativeCode == KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                            if (playableChannels.isNotEmpty() && channelStepThrottle.shouldAccept(nativeCode)) {
                                val currentIdx = playableChannels.indexOfFirst { it.streamId == focusedChannel?.streamId }
                                    .coerceAtLeast(0)
                                val nextIdx = (currentIdx + 1).coerceAtMost(playableChannels.lastIndex)
                                jumpFocusToChannelIndex(nextIdx)
                            }
                            true
                        }
                        else -> false
                    }
                }
            }
            .testTag("tv_live_three_pane")
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val availableWidthDpInt = maxWidth.value.toInt()
            val pane1Width = resolveClampedTvPaneWidthDp(availableWidthDpInt, 0.25f, 196, 224).dp
            val pane3Width = resolveClampedTvPaneWidthDp(availableWidthDpInt, 0.26f, 200, 232).dp

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("live_tv_screen")
            ) {
                // =========================================================================
                // PANE 1 (LEFT, 196..224.dp): SEARCH BOUQUETS + PINNED BUCKETS + CATEGORIES
                // =========================================================================
                Column(
                    modifier = Modifier
                        .width(pane1Width)
                        .fillMaxHeight()
                        .background(Color(0xE80B1220))
                        .padding(horizontal = 10.dp, vertical = 14.dp)
                        .focusGroup()
                        .testTag("tv_live_pane_categories")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        LiveSignalPulseDot(color = TvBroadcastScarlet, size = 8.dp)
                        Text(
                            text = "LIVE BOUQUETS",
                            color = PaleGold,
                            fontSize = TV_MIN_BODY_SP.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // PH-20 Phase 4: D-pad focusable Bouquet-Only Search pill directly above Favorites
                    Surface(
                        color = TvBroadcastScarlet.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .focusRequester(searchButtonFocusRequester)
                            .tvFocusableAction(
                                accentColor = AmberGold,
                                shape = RoundedCornerShape(12.dp),
                                focusedScale = 1.03f,
                                onClick = { showBouquetSearchModal = true }
                            )
                            .testTag("tv_live_bouquet_search_btn")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search Bouquets",
                                tint = AmberGold,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Search Bouquets",
                                color = Color.White,
                                fontSize = TV_MIN_BODY_SP.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    LazyColumn(
                        state = categoryListState,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("live_categories_directory")
                    ) {
                    // Pinned Quick Buckets
                    item(key = "__tv_bucket_favorites__") {
                        TvLiveCategoryRailItem(
                            label = "Favorites",
                            countLabel = null,
                            isActive = activeQuickBucket == LiveTvQuickBucket.FAVORITES,
                            isLocked = false,
                            leadingIcon = Icons.Default.Star,
                            accentTint = AmberGold,
                            onFocused = {
                                if (activeQuickBucket != LiveTvQuickBucket.FAVORITES) {
                                    viewModel.selectQuickBucket(LiveTvQuickBucket.FAVORITES)
                                }
                            },
                            onClick = {
                                viewModel.selectQuickBucket(LiveTvQuickBucket.FAVORITES)
                            },
                            modifier = Modifier.testTag("tv_live_bucket_favorites")
                        )
                    }

                    item(key = "__tv_bucket_recent__") {
                        TvLiveCategoryRailItem(
                            label = "Recently Watched",
                            countLabel = null,
                            isActive = activeQuickBucket == LiveTvQuickBucket.RECENTLY_WATCHED,
                            isLocked = false,
                            leadingIcon = Icons.Default.History,
                            accentTint = CatchupGreen,
                            onFocused = {
                                if (activeQuickBucket != LiveTvQuickBucket.RECENTLY_WATCHED) {
                                    viewModel.selectQuickBucket(LiveTvQuickBucket.RECENTLY_WATCHED)
                                }
                            },
                            onClick = {
                                viewModel.selectQuickBucket(LiveTvQuickBucket.RECENTLY_WATCHED)
                            },
                            modifier = Modifier.testTag("tv_live_bucket_recent")
                        )
                    }

                    item(key = "__tv_bucket_all__") {
                        val isAllActive = activeQuickBucket == LiveTvQuickBucket.CATEGORY &&
                            selectedCategory?.categoryId == LiveTvViewModel.ALL_CHANNELS_CATEGORY_ID
                        TvLiveCategoryRailItem(
                            label = "All Channels",
                            countLabel = if (activePlaylist.channelCount > 0) "%,d".format(activePlaylist.channelCount) else null,
                            isActive = isAllActive,
                            isLocked = false,
                            leadingIcon = Icons.Default.LiveTv,
                            accentTint = TvCrimsonRose,
                            onFocused = {
                                if (!isAllActive) {
                                    viewModel.selectCategory(allChannelsCategory)
                                }
                            },
                            onClick = {
                                viewModel.selectCategory(allChannelsCategory)
                            },
                            modifier = Modifier.testTag("tv_live_bucket_all")
                        )
                    }

                    item(key = "__tv_bucket_divider__") {
                        HorizontalDivider(
                            color = Color.White.copy(alpha = 0.12f),
                            modifier = Modifier.padding(vertical = 6.dp)
                        )
                    }

                    items(categories, key = { it.categoryId }) { category ->
                        val isSelectedCat = activeQuickBucket == LiveTvQuickBucket.CATEGORY &&
                            selectedCategory?.categoryId == category.categoryId
                        val identity = remember(category.categoryName) {
                            StreamMetadataParser.classifyBouquetIdentity(category.categoryName)
                        }
                        val cleanCatTitle = identity.cleanedTitle.ifBlank {
                            StreamMetadataParser.cleanDisplayTitle(category.categoryName)
                        }
                        TvLiveCategoryRailItem(
                            label = cleanCatTitle,
                            countLabel = if (category.streamCount > 0) "%,d".format(category.streamCount) else null,
                            isActive = isSelectedCat,
                            isLocked = category.isLocked && !isParentalUnlocked,
                            leadingIcon = bouquetArchetypeIcon(identity.archetype),
                            accentTint = bouquetArchetypeAccentColor(identity.archetype),
                            showAccentSpine = true,
                            onFocused = {
                                if (!category.isLocked || isParentalUnlocked) {
                                    if (!isSelectedCat) {
                                        viewModel.selectCategory(category)
                                    }
                                }
                            },
                            onClick = {
                                if (category.isLocked && !isParentalUnlocked) {
                                    onRequestUnlockCategory?.invoke(category) {
                                        viewModel.selectCategory(category)
                                    }
                                } else {
                                    viewModel.selectCategory(category)
                                }
                            },
                            modifier = Modifier.testTag("category_card_${category.categoryId}")
                        )
                    }
                }
            }

            VerticalDivider(color = Color.White.copy(alpha = 0.10f))

            // =========================================================================
            // PANE 2 (CENTER, weight 1f): VIRTUALIZED CHANNEL EPG LIST
            // =========================================================================
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .focusGroup()
                    .testTag("tv_live_pane_channels")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeCategoryLabel,
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "%,d %s loaded".format(
                                playableChannels.size,
                                if (playableChannels.size == 1) "channel" else "channels"
                            ),
                            color = Champagne.copy(alpha = 0.80f),
                            fontSize = TV_MIN_BODY_SP.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Surface(
                        color = TvBroadcastScarlet.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, TvCrimsonRose.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .tvFocusableAction(
                                accentColor = AmberGold,
                                shape = RoundedCornerShape(12.dp),
                                focusedScale = 1.04f,
                                onClick = { viewModel.refreshLiveTv(activePlaylist) }
                            )
                            .testTag("section_refresh_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            if (isRefreshing) {
                                CircularProgressIndicator(
                                    color = AmberGold,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Refresh Live TV",
                                    tint = PaleGold,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Text(
                                text = if (isRefreshing) "Syncing…" else "Refresh",
                                color = Color.White,
                                fontSize = TV_MIN_BODY_SP.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                LiveTvSyncStatusBanner(
                    telemetry = liveSyncTelemetry,
                    onRefresh = { viewModel.refreshLiveTv(activePlaylist, force = true) },
                    onDismissPendingUpdate = { viewModel.dismissPendingUpdate(activePlaylist) }
                )

                Spacer(modifier = Modifier.height(12.dp))

                if (playableChannels.isEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(24.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.LiveTv,
                                contentDescription = null,
                                tint = TvCrimsonRose,
                                modifier = Modifier.size(54.dp)
                            )
                            Text(
                                text = when (activeQuickBucket) {
                                    LiveTvQuickBucket.FAVORITES -> "No Favorite Live Channels Yet"
                                    LiveTvQuickBucket.RECENTLY_WATCHED -> "No Recently Watched Channels Yet"
                                    LiveTvQuickBucket.CATEGORY -> "No Channels Found in $activeCategoryLabel"
                                },
                                color = PaleGold,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Select another bouquet on the left or show all live channels.",
                                color = Champagne.copy(alpha = 0.85f),
                                fontSize = TV_MIN_BODY_SP.sp
                            )
                            Surface(
                                color = TvBroadcastScarlet,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.65f)),
                                modifier = Modifier
                                    .tvFocusableAction(
                                        accentColor = AmberGold,
                                        shape = RoundedCornerShape(14.dp),
                                        focusedScale = 1.05f,
                                        onClick = {
                                            viewModel.selectCategory(allChannelsCategory)
                                            viewModel.refreshLiveTv(activePlaylist)
                                        }
                                    )
                                    .testTag("tv_live_empty_refresh_cta")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Refresh or Show All",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Refresh / Show All",
                                        color = Color.White,
                                        fontSize = TV_MIN_BODY_SP.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = channelListState,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = com.example.ui.theme.LocalBottomOverlayPadding.current + 16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .focusRequester(pane2ListFocusRequester)
                            .testTag("live_channels_list")
                    ) {
                        itemsIndexed(
                            items = playableChannels,
                            key = { _, channel -> channel.streamId }
                        ) { index, channel ->
                            val rowRequester = remember(channel.streamId) { FocusRequester() }
                            DisposableEffect(channel.streamId, rowRequester) {
                                channelRowFocusRequesters[channel.streamId] = rowRequester
                                onDispose {
                                    if (channelRowFocusRequesters[channel.streamId] === rowRequester) {
                                        channelRowFocusRequesters.remove(channel.streamId)
                                    }
                                }
                            }
                            TvLiveChannelListRow(
                                channelNumber = index + 1,
                                channel = channel,
                                bouquetName = selectedBouquetRawName,
                                isSelected = focusedChannel?.streamId == channel.streamId,
                                isPlaying = currentlyPlayingStreamId != null && channel.id == currentlyPlayingStreamId,
                                focusRequester = rowRequester,
                                onFocused = {
                                    viewModel.updateFocusedChannel(channel.streamId)
                                },
                                onClick = {
                                    viewModel.updateFocusedChannel(channel.streamId)
                                    onChannelClick(channel)
                                },
                                onLongPress = {
                                    viewModel.updateFocusedChannel(channel.streamId)
                                    contextDrawerFallbackChannel = channel
                                    contextDrawerChannelId = channel.streamId
                                }
                            )
                        }
                    }
                }
            }

            VerticalDivider(color = Color.White.copy(alpha = 0.10f))

            // =========================================================================
            // PANE 3 (RIGHT, 200..232.dp): DEBOUNCED LIVE CHANNEL INFO PREVIEW
            // =========================================================================
            TvLiveChannelInfoPreviewPane(
                channel = debouncedPreviewChannel,
                channelNumber = debouncedPreviewChannel?.let { fc ->
                    val idx = playableChannels.indexOfFirst { it.streamId == fc.streamId }
                    if (idx >= 0) idx + 1 else null
                },
                activeCategoryLabel = activeCategoryLabel,
                bouquetName = selectedBouquetRawName,
                isPlaying = debouncedPreviewChannel != null &&
                    currentlyPlayingStreamId != null &&
                    debouncedPreviewChannel.id == currentlyPlayingStreamId,
                modifier = Modifier
                    .width(pane3Width)
                    .fillMaxHeight()
                    .testTag("tv_live_pane_preview")
            )
            }
        }

        // Direct 0-9 Numeric Channel Jump Floating HUD Pill (auto-clears after 1.6s)
        AnimatedVisibility(
            visible = numericJumpDigits.isNotEmpty(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 20.dp, end = 24.dp)
        ) {
            Surface(
                color = Color(0xF50B131E),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.8.dp, AmberGold),
                shadowElevation = 18.dp,
                modifier = Modifier.testTag("tv_channel_number_hud")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.LiveTv,
                        contentDescription = null,
                        tint = AmberGold,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "CH $numericJumpDigits",
                        color = PaleGold,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.sp
                    )
                }
            }
        }

        // Long-Press OK Context Drawer (TvRightSideDrawer from T-006)
        TvRightSideDrawer(
            visible = activeDrawerChannel != null,
            title = activeDrawerChannel?.let { StreamMetadataParser.cleanDisplayTitle(it.name) }
                ?: "Channel Options",
            subtitle = activeCategoryLabel,
            onDismiss = {
                val restoreId = contextDrawerChannelId
                contextDrawerChannelId = null
                contextDrawerFallbackChannel = null
                if (restoreId != null) {
                    runCatching { channelRowFocusRequesters[restoreId]?.requestFocus() }
                }
            }
        ) {
            val targetChannel = activeDrawerChannel
            if (targetChannel != null) {
                TvDrawerActionRow(
                    icon = Icons.Default.PlayArrow,
                    label = "Watch Now",
                    accentColor = TvBroadcastScarlet,
                    onClick = {
                        contextDrawerChannelId = null
                        contextDrawerFallbackChannel = null
                        onChannelClick(targetChannel)
                    },
                    modifier = Modifier.testTag("tv_drawer_watch_now")
                )

                TvDrawerActionRow(
                    icon = if (targetChannel.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                    label = if (targetChannel.isFavorite) "Remove Favorite" else "Add to Favorites",
                    accentColor = AmberGold,
                    onClick = {
                        val toggled = targetChannel.copy(isFavorite = !targetChannel.isFavorite)
                        contextDrawerFallbackChannel = toggled
                        viewModel.toggleFavorite(targetChannel.id, targetChannel.isFavorite)
                    },
                    modifier = Modifier.testTag("tv_drawer_toggle_fav")
                )

                if (targetChannel.watchHistoryTimestamp > 0L) {
                    TvDrawerActionRow(
                        icon = Icons.Default.Close,
                        label = "Remove from Recently Watched",
                        accentColor = LiveRed,
                        onClick = {
                            viewModel.removeFromRecentlyWatched(targetChannel)
                            val restoreId = contextDrawerChannelId
                            contextDrawerChannelId = null
                            contextDrawerFallbackChannel = null
                            if (restoreId != null) {
                                runCatching { channelRowFocusRequesters[restoreId]?.requestFocus() }
                            }
                        },
                        modifier = Modifier.testTag("tv_drawer_remove_recent")
                    )
                }

                TvDrawerActionRow(
                    icon = Icons.Default.Refresh,
                    label = "Refresh Live TV",
                    accentColor = CatchupGreen,
                    onClick = {
                        viewModel.refreshLiveTv(activePlaylist)
                        val restoreId = contextDrawerChannelId
                        contextDrawerChannelId = null
                        contextDrawerFallbackChannel = null
                        if (restoreId != null) {
                            runCatching { channelRowFocusRequesters[restoreId]?.requestFocus() }
                        }
                    },
                    modifier = Modifier.testTag("tv_drawer_refresh_live")
                )
            }
        }

        // PH-20 Phase 4: Bouquet-Only Search Modal on Android TV (NEVER shows individual channels)
        if (showBouquetSearchModal) {
            TvBouquetOnlySearchModal(
                categories = categories,
                query = bouquetSearchQuery,
                onQueryChange = { bouquetSearchQuery = it },
                isParentalUnlocked = isParentalUnlocked,
                restoreFocusRequester = if (pendingFocusPane2AfterBouquetSelect) null else searchButtonFocusRequester,
                onSelectBouquet = { bouquet ->
                    showBouquetSearchModal = false
                    if (bouquet.isLocked && !isParentalUnlocked) {
                        onRequestUnlockCategory?.invoke(bouquet) {
                            pendingFocusPane2AfterBouquetSelect = true
                            viewModel.selectCategory(bouquet)
                        }
                    } else {
                        pendingFocusPane2AfterBouquetSelect = true
                        viewModel.selectCategory(bouquet)
                    }
                },
                onDismiss = { showBouquetSearchModal = false }
            )
        }
    }
}

@Composable
private fun TvLiveCategoryRailItem(
    label: String,
    countLabel: String?,
    isActive: Boolean,
    isLocked: Boolean,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector,
    accentTint: Color,
    showAccentSpine: Boolean = false,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (isActive) TvBroadcastScarlet.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.04f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = if (isActive) 1.5.dp else 0.8.dp,
            color = if (isActive) AmberGold.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.08f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focusState ->
                if (focusState.isFocused) {
                    onFocused()
                }
            }
            .tvFocusableAction(
                accentColor = AmberGold,
                shape = RoundedCornerShape(12.dp),
                focusedScale = 1.03f,
                onClick = onClick
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = if (showAccentSpine) 8.dp else 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp)
        ) {
            if (showAccentSpine) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(22.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (isActive) AmberGold else accentTint.copy(alpha = 0.88f))
                )
            }
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (isActive) AmberGold else accentTint,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                color = if (isActive) Color.White else Champagne,
                fontSize = TV_MIN_BODY_SP.sp,
                fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (isLocked) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Locked Category",
                    tint = LiveRed,
                    modifier = Modifier.size(15.dp)
                )
            } else if (!countLabel.isNullOrBlank()) {
                Text(
                    text = countLabel,
                    color = PaleGold.copy(alpha = 0.85f),
                    fontSize = TV_MIN_BADGE_SP.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun TvLiveChannelListRow(
    channelNumber: Int,
    channel: StreamEntity,
    bouquetName: String = "",
    isSelected: Boolean,
    isPlaying: Boolean = false,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongPress: () -> Unit
) {
    val displayName = remember(channel.name, bouquetName) {
        if (bouquetName.isNotBlank()) {
            StreamMetadataParser.stripRedundantBouquetPrefix(channel.name, bouquetName)
                .ifBlank { StreamMetadataParser.cleanDisplayTitle(channel.name) }
        } else {
            StreamMetadataParser.cleanDisplayTitle(channel.name)
        }
    }
    val qualityBadge = remember(channel.name) { StreamMetadataParser.extractQualityBadge(channel.name) }
    val regionBadge = remember(channel.name) { StreamMetadataParser.extractRegionOrLangBadge(channel.name) }

    Surface(
        color = when {
            isPlaying -> TvBroadcastScarlet.copy(alpha = 0.16f)
            isSelected -> TvTwilightIndigo
            else -> Color(0xCC11192A)
        },
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (isSelected || isPlaying) 1.5.dp else 0.8.dp,
            color = when {
                isPlaying -> TvCrimsonRose.copy(alpha = 0.85f)
                isSelected -> TvBroadcastScarlet.copy(alpha = 0.85f)
                else -> Color.White.copy(alpha = 0.08f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .onFocusChanged { focusState ->
                if (focusState.isFocused) {
                    onFocused()
                }
            }
            .tvFocusableAction(
                accentColor = AmberGold,
                shape = RoundedCornerShape(14.dp),
                focusedScale = 1.02f,
                onClick = onClick,
                onLongPress = onLongPress
            )
            .testTag("tv_channel_row_${channel.streamId}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            // 1-Based Channel Number (tightened to 32.dp to maximize channel title width)
            Text(
                text = String.format(java.util.Locale.US, "%03d", channelNumber),
                color = if (isSelected || isPlaying) AmberGold else Champagne.copy(alpha = 0.70f),
                fontSize = TV_MIN_BODY_SP.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.width(32.dp)
            )

            // Strictly Frameless Channel Logo (PH-18 Phase 4)
            FramelessChannelLogo(
                logoUrl = channel.streamIcon,
                channelName = displayName,
                width = 56.dp,
                height = 32.dp,
                isPlaying = isPlaying
            )

            // Channel Title & Authentic Metadata Badges (>= 14sp title, >= 12sp badges)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayName,
                    color = if (isPlaying) PaleGold else Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isPlaying) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            OnAirEqualizerBars(color = TvCrimsonRose)
                            Text(
                                text = "ON AIR",
                                color = TvCrimsonRose,
                                fontSize = TV_MIN_BADGE_SP.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                    if (regionBadge != null) {
                        Text(
                            text = regionBadge,
                            color = TvCrimsonRose,
                            fontSize = TV_MIN_BADGE_SP.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (qualityBadge != null) {
                        Text(
                            text = qualityBadge,
                            color = if (qualityBadge == "4K UHD") AmberGold else PaleGold,
                            fontSize = TV_MIN_BADGE_SP.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    if (channel.tvArchive == 1) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.History,
                                contentDescription = "Archive Catchup Available",
                                tint = CatchupGreen,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (channel.tvArchiveDuration > 0) "${channel.tvArchiveDuration}d Catchup" else "Catchup",
                                color = CatchupGreen,
                                fontSize = TV_MIN_BADGE_SP.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            if (channel.isFavorite) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = "Favorite Channel",
                    tint = AmberGold,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun TvLiveChannelInfoPreviewPane(
    channel: StreamEntity?,
    channelNumber: Int?,
    activeCategoryLabel: String,
    bouquetName: String = "",
    isPlaying: Boolean = false,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .background(Color(0xEB0A111D))
            .padding(horizontal = 14.dp, vertical = 16.dp)
    ) {
        if (channel == null) {
            Column(
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.Tv,
                    contentDescription = null,
                    tint = TvCrimsonRose.copy(alpha = 0.7f),
                    modifier = Modifier.size(44.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Select a Channel",
                    color = PaleGold,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Focus any live channel to preview broadcast quality and catchup metadata.",
                    color = Champagne.copy(alpha = 0.80f),
                    fontSize = TV_MIN_BODY_SP.sp
                )
            }
        } else {
            val displayName = remember(channel.name, bouquetName) {
                if (bouquetName.isNotBlank()) {
                    StreamMetadataParser.stripRedundantBouquetPrefix(channel.name, bouquetName)
                        .ifBlank { StreamMetadataParser.cleanDisplayTitle(channel.name) }
                } else {
                    StreamMetadataParser.cleanDisplayTitle(channel.name)
                }
            }
            val qualityBadge = remember(channel.name) { StreamMetadataParser.extractQualityBadge(channel.name) }
            val regionBadge = remember(channel.name) { StreamMetadataParser.extractRegionOrLangBadge(channel.name) }
            val codecBadge = remember(channel.name) { extractAuthenticCodecBadge(channel.name) }

            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                // Large Open-Canvas Frameless Channel Logo (PH-18 Phase 4)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(92.dp)
                ) {
                    FramelessChannelLogo(
                        logoUrl = channel.streamIcon,
                        channelName = displayName,
                        width = 120.dp,
                        height = 68.dp,
                        isPlaying = isPlaying
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (channelNumber != null) {
                        Text(
                            text = "CHANNEL #$channelNumber",
                            color = AmberGold,
                            fontSize = TV_MIN_BADGE_SP.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.8.sp
                        )
                    }
                    if (isPlaying) {
                        TvPreviewMetaBadge(
                            text = "ON AIR",
                            tint = TvCrimsonRose
                        )
                    }
                }

                Text(
                    text = displayName,
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = activeCategoryLabel,
                    color = Champagne.copy(alpha = 0.85f),
                    fontSize = TV_MIN_BODY_SP.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                // Authentic Metadata Badges Row (>= 12sp)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (qualityBadge != null) {
                        TvPreviewMetaBadge(
                            text = qualityBadge,
                            tint = if (qualityBadge == "4K UHD") AmberGold else PaleGold
                        )
                    }
                    if (codecBadge != null) {
                        TvPreviewMetaBadge(
                            text = codecBadge,
                            tint = Champagne
                        )
                    }
                    if (regionBadge != null) {
                        TvPreviewMetaBadge(
                            text = regionBadge,
                            tint = TvCrimsonRose
                        )
                    }
                }

                // Archive & Favorite Status Indicators
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (channel.tvArchive == 1) {
                        TvPreviewMetaBadge(
                            text = if (channel.tvArchiveDuration > 0) "${channel.tvArchiveDuration}d Archive" else "Archive",
                            tint = CatchupGreen
                        )
                    }
                    TvPreviewMetaBadge(
                        text = if (channel.isFavorite) "★ Favorite" else "☆ Not Favorite",
                        tint = if (channel.isFavorite) AmberGold else Champagne.copy(alpha = 0.78f)
                    )
                }
            }
        }

        // Compact 10-Foot Remote Hint Footer
        Surface(
            color = Color.White.copy(alpha = 0.06f),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.12f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "OK: Watch · Hold OK: Options · 0-9: Jump · Search: Bouquets",
                color = Champagne.copy(alpha = 0.90f),
                fontSize = TV_MIN_BADGE_SP.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
            )
        }
    }
}

@Composable
private fun TvPreviewMetaBadge(
    text: String,
    tint: Color
) {
    Surface(
        color = tint.copy(alpha = 0.16f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(0.8.dp, tint.copy(alpha = 0.55f))
    ) {
        Text(
            text = text,
            color = tint,
            fontSize = TV_MIN_BADGE_SP.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun TvDrawerActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color.White.copy(alpha = 0.06f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.42f)),
        modifier = modifier
            .fillMaxWidth()
            .tvFocusableAction(
                accentColor = AmberGold,
                shape = RoundedCornerShape(14.dp),
                focusedScale = 1.03f,
                onClick = onClick
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accentColor,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = label,
                color = Color.White,
                fontSize = TV_MIN_BODY_SP.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private fun extractTvRemoteDigitChar(keyCode: Int): Char? = when (keyCode) {
    KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> '0'
    KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_NUMPAD_1 -> '1'
    KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_NUMPAD_2 -> '2'
    KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_NUMPAD_3 -> '3'
    KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_NUMPAD_4 -> '4'
    KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_NUMPAD_5 -> '5'
    KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_NUMPAD_6 -> '6'
    KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_NUMPAD_7 -> '7'
    KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_NUMPAD_8 -> '8'
    KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_NUMPAD_9 -> '9'
    else -> null
}

private fun extractAuthenticCodecBadge(rawName: String): String? {
    val upper = rawName.uppercase()
    return when {
        upper.contains("HEVC") || upper.contains("H265") || upper.contains("H.265") -> "HEVC"
        upper.contains("H264") || upper.contains("H.264") -> "H.264"
        upper.contains("60FPS") -> "60fps"
        upper.contains("50FPS") -> "50fps"
        else -> null
    }
}

/**
 * Pure JVM-testable Bouquet-Only filter for Android TV Live TV Search (PH-20 Phase 4).
 * Strictly filters and ranks [CategoryWithCount] bouquets (NEVER individual [StreamEntity] channels).
 */
internal fun filterTvBouquetsOnly(
    categories: List<CategoryWithCount>,
    query: String
): List<CategoryWithCount> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return categories
    return categories
        .mapNotNull { category ->
            val cleaned = StreamMetadataParser.cleanBouquetTitle(category.categoryName)
                .ifBlank { StreamMetadataParser.cleanDisplayTitle(category.categoryName) }
            val matchesRaw = category.categoryName.contains(trimmed, ignoreCase = true)
            val matchesClean = cleaned.contains(trimmed, ignoreCase = true)
            if (!matchesRaw && !matchesClean) {
                null
            } else {
                val startsWith = cleaned.startsWith(trimmed, ignoreCase = true) ||
                    category.categoryName.startsWith(trimmed, ignoreCase = true)
                Triple(category, cleaned, startsWith)
            }
        }
        .sortedWith(
            compareByDescending<Triple<CategoryWithCount, String, Boolean>> { it.third }
                .thenBy { it.second.lowercase(java.util.Locale.ROOT) }
        )
        .map { it.first }
}

private val TV_BOUQUET_QUICK_FILTERS = listOf("Clear", "AR", "AF", "FR", "UK", "US", "24/7", "SPORTS")

/**
 * Strictly Bouquet-Only Search modal for Android TV (`SetPlayEdition.TV`, PH-20 Phase 4).
 * Flow: Search Bouquets -> Matching Bouquets ONLY -> Select Bouquet -> Jump to Pane 2 Channels.
 */
@Composable
private fun TvBouquetOnlySearchModal(
    categories: List<CategoryWithCount>,
    query: String,
    onQueryChange: (String) -> Unit,
    isParentalUnlocked: Boolean,
    restoreFocusRequester: FocusRequester?,
    onSelectBouquet: (CategoryWithCount) -> Unit,
    onDismiss: () -> Unit
) {
    val searchInputFocusRequester = remember { FocusRequester() }
    val filteredBouquets = remember(categories, query) {
        filterTvBouquetsOnly(categories, query)
    }

    TvModalHost(
        visible = true,
        title = "Search Live Bouquets",
        subtitle = "Bouquets only — select a bouquet to browse its channels",
        maxWidthFraction = 0.78f,
        maxWidthDp = 760.dp,
        allowVerticalScroll = false,
        initialFocusRequester = searchInputFocusRequester,
        restoreFocusRequester = restoreFocusRequester,
        modalTestTag = "tv_live_bouquet_search_modal",
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // TV-Friendly Bouquet Search Input
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                placeholder = {
                    Text(
                        text = "Filter bouquets (e.g. beIN, AR, FR, Sports)…",
                        color = Champagne.copy(alpha = 0.65f),
                        fontSize = TV_MIN_BODY_SP.sp
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search bouquets",
                        tint = AmberGold,
                        modifier = Modifier.size(20.dp)
                    )
                },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = "Clear search",
                                tint = Champagne
                            )
                        }
                    }
                } else {
                    null
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AmberGold,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = AmberGold,
                    focusedContainerColor = Color(0xFF0A111D),
                    unfocusedContainerColor = Color(0xFF0A111D)
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(searchInputFocusRequester)
                    .testTag("tv_live_bouquet_search_input")
            )

            // 1-Row Quick Filter Strip for zero-typing remote filtering
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusGroup()
            ) {
                items(TV_BOUQUET_QUICK_FILTERS, key = { it }) { chipLabel ->
                    val isClear = chipLabel == "Clear"
                    val isChipActive = !isClear && query.trim().equals(chipLabel, ignoreCase = true)
                    Surface(
                        color = when {
                            isChipActive -> AmberGold.copy(alpha = 0.24f)
                            isClear -> Color.White.copy(alpha = 0.07f)
                            else -> TvTwilightIndigo.copy(alpha = 0.72f)
                        },
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(
                            width = if (isChipActive) 1.4.dp else 0.9.dp,
                            color = if (isChipActive) AmberGold else Color.White.copy(alpha = 0.20f)
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .tvFocusableAction(
                                accentColor = AmberGold,
                                shape = RoundedCornerShape(50),
                                focusedScale = 1.04f,
                                onClick = {
                                    if (isClear || isChipActive) {
                                        onQueryChange("")
                                    } else {
                                        onQueryChange(chipLabel)
                                    }
                                }
                            )
                            .testTag("tv_bouquet_quick_filter_${chipLabel.lowercase(java.util.Locale.ROOT)}")
                    ) {
                        Text(
                            text = chipLabel,
                            color = if (isChipActive) PaleGold else Color.White,
                            fontSize = TV_MIN_BADGE_SP.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            val matchingBouquetUnit = if (filteredBouquets.size == 1) "bouquet" else "bouquets"
            Text(
                text = "%,d matching %s".format(filteredBouquets.size, matchingBouquetUnit),
                color = Champagne.copy(alpha = 0.80f),
                fontSize = TV_MIN_BADGE_SP.sp,
                fontWeight = FontWeight.SemiBold
            )

            if (filteredBouquets.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                ) {
                    Text(
                        text = "No bouquets match \"$query\". Try another filter or Clear.",
                        color = Champagne,
                        fontSize = TV_MIN_BODY_SP.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 310.dp)
                        .focusGroup()
                        .testTag("tv_live_bouquet_search_results")
                ) {
                    items(filteredBouquets, key = { it.categoryId }) { bouquet ->
                        val identity = remember(bouquet.categoryName) {
                            StreamMetadataParser.classifyBouquetIdentity(bouquet.categoryName)
                        }
                        val cleanTitle = identity.cleanedTitle.ifBlank {
                            StreamMetadataParser.cleanDisplayTitle(bouquet.categoryName)
                        }
                        val accentColor = bouquetArchetypeAccentColor(identity.archetype)
                        val isLocked = bouquet.isLocked && !isParentalUnlocked
                        Surface(
                            color = Color(0xCC11192A),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.9.dp, accentColor.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .tvFocusableAction(
                                    accentColor = AmberGold,
                                    shape = RoundedCornerShape(12.dp),
                                    focusedScale = 1.02f,
                                    onClick = { onSelectBouquet(bouquet) }
                                )
                                .testTag("tv_bouquet_search_result_${bouquet.categoryId}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.5.dp)
                                        .height(24.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(accentColor)
                                )
                                Icon(
                                    imageVector = bouquetArchetypeIcon(identity.archetype),
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = cleanTitle,
                                    color = Color.White,
                                    fontSize = TV_MIN_BODY_SP.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isLocked) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = "Locked Bouquet",
                                        tint = LiveRed,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else if (bouquet.streamCount > 0) {
                                    Text(
                                        text = "%,d ch".format(bouquet.streamCount),
                                        color = PaleGold.copy(alpha = 0.85f),
                                        fontSize = TV_MIN_BADGE_SP.sp,
                                        fontWeight = FontWeight.Bold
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
