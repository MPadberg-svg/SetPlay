package com.example.ui.livetv

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sensors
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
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
import com.example.ui.components.TvRightSideDrawer
import com.example.ui.vod.formatSyncStatsSubtitle
import com.example.ui.theme.AmberGold
import com.example.ui.theme.CatchupGreen
import com.example.ui.theme.Champagne
import com.example.ui.theme.DarkGraphite
import com.example.ui.theme.LiveRed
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
import com.example.ui.theme.tvFocusableAction
import com.example.ui.theme.tvFocusablePill
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
import com.example.util.StreamMetadataParser
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun LiveTvScreen(
    viewModel: LiveTvViewModel,
    activePlaylist: PlaylistEntity?,
    onChannelClick: (StreamEntity) -> Unit,
    isParentalUnlocked: Boolean = false,
    onRequestUnlockCategory: ((CategoryWithCount, () -> Unit) -> Unit)? = null,
    modifier: Modifier = Modifier,
    activeEdition: SetPlayEdition = EditionResolver.resolveEdition(LocalContext.current)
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
            modifier = modifier
        )
        return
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
            // STAGE 1: BROADCAST STUDIO CONTROL DECK (#1F313B • #383852 • #784259 • #B94E56 • #BE4039 • #683536)
            // =========================================================================
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                // Sleek 36.dp Single-Line Glass Telemetry Bar (Reclaims 35% of Vertical Screen Space)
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
                            Text(
                                text = "%,d Channels • Instant Zap".format(activePlaylist.channelCount),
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
                                color = Color.White.copy(alpha = 0.08f),
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(0.6.dp, PaleGold.copy(alpha = 0.35f))
                            ) {
                                Text(
                                    text = "${categories.size} BOUQUETS",
                                    color = PaleGold,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.5.dp)
                                )
                            }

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

                // Twilight Indigo & Broadcast Scarlet Category Search Bar
                OutlinedTextField(
                    value = categorySearchQuery,
                    onValueChange = { viewModel.onCategorySearchQueryChanged(it) },
                    placeholder = {
                        Text(
                            text = "Search Live TV categories (e.g. Sports, News, Morocco, MENA, 4K)…",
                            color = Champagne.copy(alpha = 0.65f),
                            fontSize = 13.sp
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = "Search Categories", tint = TvCrimsonRose)
                    },
                    trailingIcon = {
                        if (categorySearchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.onCategorySearchQueryChanged("") }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear", tint = Champagne)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = TvBroadcastScarlet,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
                        focusedContainerColor = TvTwilightIndigo,
                        unfocusedContainerColor = TvTwilightIndigo.copy(alpha = 0.85f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("category_search_input")
                )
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
            } else if (categories.isEmpty() && categorySearchQuery.isNotEmpty()) {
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
                            text = "No categories match \"$categorySearchQuery\"",
                            color = PaleGold,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val columnCount = calculateLiveTvGridColumns(maxWidth.value.toInt())
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columnCount),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("live_categories_directory"),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (categorySearchQuery.isBlank() && activePlaylist.channelCount > 0) {
                            item(
                                key = "__all_channels__",
                                span = { GridItemSpan(columnCount) }
                            ) {
                                val allCat = CategoryWithCount(
                                    categoryId = LiveTvViewModel.ALL_CHANNELS_CATEGORY_ID,
                                    categoryName = "All Live TV Channels",
                                    type = "LIVE",
                                    isLocked = false,
                                    streamCount = activePlaylist.channelCount
                                )
                                LiveCategoryDirectoryCard(
                                    category = allCat,
                                    isAllChannelsCard = true,
                                    onClick = { viewModel.selectCategory(allCat) }
                                )
                            }
                        }

                        items(categories, key = { it.categoryId }) { category ->
                            LiveCategoryDirectoryCard(
                                category = category,
                                isAllChannelsCard = false,
                                onClick = {
                                    if (category.isLocked && !isParentalUnlocked) {
                                        onRequestUnlockCategory?.invoke(category) {
                                            viewModel.selectCategory(category)
                                        }
                                    } else {
                                        viewModel.selectCategory(category)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        } else {
            // =========================================================================
            // STAGE 2: SELECTED BOUQUET CHANNELS & IN-CATEGORY FILTER
            // =========================================================================
            val currentCat = selectedCategory!!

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
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Tier 2 Secondary Surface Back Pill (borderless bg-white/8)
                        Surface(
                            color = Color.White.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .height(32.dp)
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
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back to Categories",
                                    tint = TvCrimsonRose,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "Categories",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currentCat.categoryName,
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (currentCat.streamCount > 0) "%,d live channels in bouquet".format(currentCat.streamCount) else "Browse channels in bouquet",
                                color = TvCrimsonRose,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // In-category channel filter bar
                    OutlinedTextField(
                        value = channelFilterQuery,
                        onValueChange = { viewModel.onChannelFilterQueryChanged(it) },
                        placeholder = {
                            Text(
                                text = "Filter channels inside ${currentCat.categoryName}…",
                                color = Champagne.copy(alpha = 0.65f),
                                fontSize = 13.sp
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

            if (channels.isEmpty()) {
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
                            text = "No channels found in this category.",
                            color = PaleGold,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            } else {
                val gridState = rememberLazyGridState()
                val shouldLoadMore by remember(channels.size, currentLimit) {
                    derivedStateOf {
                        val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                        channels.size >= currentLimit && lastVisible >= (channels.size - 24).coerceAtLeast(0)
                    }
                }
                LaunchedEffect(shouldLoadMore) {
                    if (shouldLoadMore) {
                        viewModel.loadMore()
                    }
                }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val columnCount = calculateLiveTvGridColumns(maxWidth.value.toInt())
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(columnCount),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("live_channels_list"),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(channels, key = { it.id }) { channel ->
                            ChannelCard(
                                channel = channel,
                                onClick = { onChannelClick(channel) },
                                onToggleFavorite = { viewModel.toggleFavorite(channel.id, channel.isFavorite) }
                            )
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

@Composable
fun LiveCategoryDirectoryCard(
    category: CategoryWithCount,
    isAllChannelsCard: Boolean,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isAllChannelsCard) TvDeepMaroon else TvTwilightIndigo
        ),
        border = BorderStroke(
            width = 1.dp,
            brush = if (isAllChannelsCard) {
                Brush.horizontalGradient(
                    listOf(
                        TvBroadcastScarlet.copy(alpha = 0.75f),
                        AmberGold.copy(alpha = 0.45f)
                    )
                )
            } else {
                Brush.horizontalGradient(
                    listOf(
                        TvCrimsonRose.copy(alpha = 0.28f),
                        Color.White.copy(alpha = 0.07f)
                    )
                )
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .luxuryFocusableCard(
                accentColor = if (isAllChannelsCard) AmberGold else TvBroadcastScarlet,
                shape = RoundedCornerShape(16.dp),
                onClick = onClick
            )
            .testTag("category_card_${category.categoryId}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            if (isAllChannelsCard) TvDeepMaroon else TvTwilightIndigo,
                            TvMidnightSlate.copy(alpha = 0.94f)
                        )
                    )
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Broadcast Studio Spine
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(64.dp)
                    .background(
                        Brush.verticalGradient(
                            if (isAllChannelsCard) {
                                listOf(AmberGold, TvBroadcastScarlet)
                            } else {
                                listOf(TvBroadcastScarlet, TvCrimsonRose.copy(alpha = 0.55f))
                            }
                        )
                    )
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 13.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (isAllChannelsCard) {
                                Brush.linearGradient(listOf(TvBroadcastScarlet, TvDeepMaroon))
                            } else {
                                Brush.linearGradient(
                                    listOf(
                                        TvBroadcastScarlet.copy(alpha = 0.18f),
                                        Color.White.copy(alpha = 0.05f)
                                    )
                                )
                            }
                        )
                        .border(
                            0.8.dp,
                            if (isAllChannelsCard) AmberGold.copy(alpha = 0.55f) else TvCrimsonRose.copy(alpha = 0.35f),
                            RoundedCornerShape(12.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isAllChannelsCard) Icons.Default.LiveTv else Icons.Default.Sensors,
                        contentDescription = null,
                        tint = if (isAllChannelsCard) Color.White else TvCrimsonRose,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                val cleanedCatName = remember(category.categoryName, isAllChannelsCard) {
                    if (isAllChannelsCard) category.categoryName
                    else StreamMetadataParser.cleanDisplayTitle(category.categoryName)
                }
                val catRegionBadge = remember(category.categoryName, isAllChannelsCard) {
                    if (isAllChannelsCard) null
                    else StreamMetadataParser.extractRegionOrLangBadge(category.categoryName)
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (catRegionBadge != null) {
                            Surface(
                                color = TvBroadcastScarlet.copy(alpha = 0.22f),
                                shape = RoundedCornerShape(5.dp),
                                border = BorderStroke(0.6.dp, TvCrimsonRose.copy(alpha = 0.55f))
                            ) {
                                Text(
                                    text = catRegionBadge,
                                    color = PaleGold,
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 5.5.dp, vertical = 1.5.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(
                            text = cleanedCatName,
                            color = Color.White,
                            fontSize = 14.5.sp,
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
                        text = if (isAllChannelsCard) {
                            "Full Live Broadcast Lineup • Instant Zap"
                        } else {
                            "Live Broadcast Bouquet • Direct Stream"
                        },
                        color = Champagne.copy(alpha = 0.72f),
                        fontSize = 11.sp
                    )
                }

                if (category.streamCount > 0) {
                    Surface(
                        color = if (isAllChannelsCard) TvBroadcastScarlet else Color(0xFF0A0D18),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(
                            0.7.dp,
                            if (isAllChannelsCard) AmberGold.copy(alpha = 0.6f) else TvCrimsonRose.copy(alpha = 0.40f)
                        )
                    ) {
                        Text(
                            text = "%,d".format(category.streamCount),
                            color = if (isAllChannelsCard) Color.White else PaleGold,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                }

                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = "Open Category",
                    tint = TvCrimsonRose,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun ChannelCard(
    channel: StreamEntity,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cleanTitle = remember(channel.name) {
        StreamMetadataParser.cleanDisplayTitle(channel.name)
    }
    val regionBadge = remember(channel.name) {
        StreamMetadataParser.extractRegionOrLangBadge(channel.name)
    }
    val qualityBadge = remember(channel.name) {
        StreamMetadataParser.extractQualityBadge(channel.name)
    }
    val isUltraHd = qualityBadge == "4K UHD"

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = TvTwilightIndigo),
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.horizontalGradient(
                listOf(
                    if (channel.isFavorite) AmberGold.copy(alpha = 0.55f) else TvBroadcastScarlet.copy(alpha = 0.40f),
                    Color.White.copy(alpha = 0.08f)
                )
            )
        ),
        modifier = modifier
            .fillMaxWidth()
            .luxuryFocusableCard(
                accentColor = if (channel.isFavorite) AmberGold else TvBroadcastScarlet,
                shape = RoundedCornerShape(16.dp),
                onClick = onClick
            )
            .testTag("channel_item_${channel.streamId}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            TvTwilightIndigo,
                            TvMidnightSlate.copy(alpha = 0.95f)
                        )
                    )
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Broadcast Control Room Status Spine
            Box(
                modifier = Modifier
                    .width(3.5.dp)
                    .height(68.dp)
                    .background(
                        Brush.verticalGradient(
                            if (channel.isFavorite) {
                                listOf(AmberGold, TvBroadcastScarlet)
                            } else {
                                listOf(TvBroadcastScarlet, TvCrimsonRose.copy(alpha = 0.45f))
                            }
                        )
                    )
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 11.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Recessed Frosted Logo Well
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    TvBroadcastScarlet.copy(alpha = 0.14f),
                                    Color(0xFF0A0D18)
                                )
                            )
                        )
                        .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (channel.streamIcon.isNotEmpty()) {
                        AsyncImage(
                            model = channel.streamIcon,
                            contentDescription = cleanTitle,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(5.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Tv,
                            contentDescription = null,
                            tint = TvCrimsonRose,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(11.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = cleanTitle,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (qualityBadge != null) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                color = Color.Black.copy(alpha = 0.40f),
                                shape = RoundedCornerShape(4.dp),
                                border = BorderStroke(
                                    0.6.dp,
                                    if (isUltraHd) AmberGold.copy(alpha = 0.75f) else TvCrimsonRose.copy(alpha = 0.45f)
                                )
                            ) {
                                Text(
                                    text = qualityBadge,
                                    color = if (isUltraHd) AmberGold else TvCrimsonRose,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 4.5.dp, vertical = 1.dp)
                                )
                            }
                        }
                        if (channel.isLocked) {
                            Spacer(modifier = Modifier.width(5.dp))
                            Icon(
                                Icons.Default.Lock,
                                contentDescription = "Locked",
                                tint = LiveRed,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    // Authentic Inline Live Status, Region Badge & Catchup Metadata (Zero Fake Progress Bars)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LiveSignalPulseDot(
                            color = TvBroadcastScarlet,
                            size = 5.5.dp
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (regionBadge != null) "$regionBadge • LIVE" else "LIVE STREAM",
                            color = TvCrimsonRose,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.3.sp
                        )

                        if (channel.tvArchive == 1) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                Icons.Default.History,
                                contentDescription = null,
                                tint = CatchupGreen,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = if (channel.tvArchiveDuration > 0) "${channel.tvArchiveDuration}d Catchup" else "Catchup",
                                color = CatchupGreen,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // Favorite Star Icon Button
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("channel_fav_${channel.streamId}")
                ) {
                    Icon(
                        imageVector = if (channel.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = "Favorite",
                        tint = if (channel.isFavorite) AmberGold else Champagne.copy(alpha = 0.65f),
                        modifier = Modifier.size(19.dp)
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                // Illuminated Broadcast Scarlet "(▶) WATCH" Capsule with Dark Play Medallion
                Surface(
                    color = Color.Transparent,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(0.9.dp, Color.White.copy(alpha = 0.32f)),
                    modifier = Modifier
                        .height(31.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    TvBroadcastScarlet,
                                    TvCrimsonRose
                                )
                            )
                        )
                        .clickable(onClick = onClick)
                        .testTag("channel_play_${channel.streamId}")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(start = 5.dp, end = 11.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF0A0D18))
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Play",
                                tint = TvCrimsonRose,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "WATCH",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.5.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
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
        val activeIds = channels.mapTo(HashSet(channels.size)) { it.streamId }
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
    LaunchedEffect(channels, focusedChannelId) {
        if (channels.isNotEmpty() && channels.none { it.streamId == focusedChannelId }) {
            viewModel.updateFocusedChannel(channels.first().streamId)
        }
    }

    val shouldLoadMore by remember(channels.size, currentLimit) {
        derivedStateOf {
            val lastVisible = channelListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            channels.size >= currentLimit && lastVisible >= (channels.size - 24).coerceAtLeast(0)
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            viewModel.loadNextPage()
        }
    }

    val focusedChannel = remember(channels, focusedChannelId) {
        channels.firstOrNull { it.streamId == focusedChannelId } ?: channels.firstOrNull()
    }

    val activeDrawerChannel = remember(contextDrawerChannelId, channels, contextDrawerFallbackChannel) {
        val targetId = contextDrawerChannelId
        if (targetId == null) {
            null
        } else {
            channels.firstOrNull { it.streamId == targetId } ?: contextDrawerFallbackChannel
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
                    StreamMetadataParser.cleanDisplayTitle(cat.categoryName)
                }
            }
        }
    }

    fun jumpFocusToChannelIndex(targetIndex: Int) {
        if (targetIndex !in channels.indices) return
        val targetChannel = channels[targetIndex]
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
                if (activeDrawerChannel != null || keyEvent.type != KeyEventType.KeyDown) {
                    false
                } else {
                    val nativeCode = keyEvent.nativeKeyEvent.keyCode
                    val digitChar = extractTvRemoteDigitChar(nativeCode)
                    when {
                        digitChar != null -> {
                            val nextDigits = (numericJumpDigits + digitChar).take(4)
                            numericJumpDigits = nextDigits
                            val targetIdx = resolveDirectChannelNumberJump(nextDigits, channels)
                            if (targetIdx != null) {
                                jumpFocusToChannelIndex(targetIdx)
                            }
                            true
                        }
                        nativeCode == KeyEvent.KEYCODE_CHANNEL_UP -> {
                            if (channels.isNotEmpty() && channelStepThrottle.shouldAccept(nativeCode)) {
                                val currentIdx = channels.indexOfFirst { it.streamId == focusedChannel?.streamId }
                                    .coerceAtLeast(0)
                                val prevIdx = (currentIdx - 1).coerceAtLeast(0)
                                jumpFocusToChannelIndex(prevIdx)
                            }
                            true
                        }
                        nativeCode == KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                            if (channels.isNotEmpty() && channelStepThrottle.shouldAccept(nativeCode)) {
                                val currentIdx = channels.indexOfFirst { it.streamId == focusedChannel?.streamId }
                                    .coerceAtLeast(0)
                                val nextIdx = (currentIdx + 1).coerceAtMost(channels.lastIndex)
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
        Row(
            modifier = Modifier
                .fillMaxSize()
                .testTag("live_tv_screen")
        ) {
            // =========================================================================
            // PANE 1 (LEFT, 240.dp): PINNED BUCKETS + IPTV CATEGORIES
            // =========================================================================
            Column(
                modifier = Modifier
                    .width(240.dp)
                    .fillMaxHeight()
                    .background(Color(0xE80B1220))
                    .padding(horizontal = 12.dp, vertical = 14.dp)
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

                Spacer(modifier = Modifier.height(10.dp))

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
                        val cleanCatTitle = remember(category.categoryName) {
                            StreamMetadataParser.cleanDisplayTitle(category.categoryName)
                        }
                        TvLiveCategoryRailItem(
                            label = cleanCatTitle,
                            countLabel = if (category.streamCount > 0) "%,d".format(category.streamCount) else null,
                            isActive = isSelectedCat,
                            isLocked = category.isLocked && !isParentalUnlocked,
                            leadingIcon = Icons.Default.Sensors,
                            accentTint = TvBroadcastScarlet,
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
                            text = "%,d channels loaded".format(channels.size),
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

                if (channels.isEmpty()) {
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
                        contentPadding = PaddingValues(bottom = 20.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("live_channels_list")
                    ) {
                        itemsIndexed(
                            items = channels,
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
                                isSelected = focusedChannel?.streamId == channel.streamId,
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
            // PANE 3 (RIGHT, 300.dp): LIVE CHANNEL INFO PREVIEW
            // =========================================================================
            TvLiveChannelInfoPreviewPane(
                channel = focusedChannel,
                channelNumber = focusedChannel?.let { fc ->
                    val idx = channels.indexOfFirst { it.streamId == fc.streamId }
                    if (idx >= 0) idx + 1 else null
                },
                activeCategoryLabel = activeCategoryLabel,
                modifier = Modifier
                    .width(300.dp)
                    .fillMaxHeight()
                    .testTag("tv_live_pane_preview")
            )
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
                .padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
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
    isSelected: Boolean,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongPress: () -> Unit
) {
    val cleanTitle = remember(channel.name) { StreamMetadataParser.cleanDisplayTitle(channel.name) }
    val qualityBadge = remember(channel.name) { StreamMetadataParser.extractQualityBadge(channel.name) }
    val regionBadge = remember(channel.name) { StreamMetadataParser.extractRegionOrLangBadge(channel.name) }

    Surface(
        color = if (isSelected) TvTwilightIndigo else Color(0xCC11192A),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 0.8.dp,
            color = if (isSelected) TvBroadcastScarlet.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.08f)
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
            // 1-Based Channel Number
            Text(
                text = String.format(java.util.Locale.US, "%03d", channelNumber),
                color = if (isSelected) AmberGold else Champagne.copy(alpha = 0.70f),
                fontSize = TV_MIN_BODY_SP.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.width(38.dp)
            )

            // Compact Channel Logo
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF0A0D18))
                    .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
            ) {
                if (channel.streamIcon.isNotBlank()) {
                    AsyncImage(
                        model = channel.streamIcon,
                        contentDescription = cleanTitle,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Tv,
                        contentDescription = null,
                        tint = TvCrimsonRose,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Channel Title & Authentic Metadata Badges (>= 14sp title, >= 12sp badges)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = cleanTitle,
                    color = Color.White,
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
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .background(Color(0xEB0A111D))
            .padding(horizontal = 20.dp, vertical = 18.dp)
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
                    modifier = Modifier.size(48.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Select a Channel",
                    color = PaleGold,
                    fontSize = 17.sp,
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
            val cleanTitle = remember(channel.name) { StreamMetadataParser.cleanDisplayTitle(channel.name) }
            val qualityBadge = remember(channel.name) { StreamMetadataParser.extractQualityBadge(channel.name) }
            val regionBadge = remember(channel.name) { StreamMetadataParser.extractRegionOrLangBadge(channel.name) }
            val codecBadge = remember(channel.name) { extractAuthenticCodecBadge(channel.name) }

            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                // Hero Logo Box
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(124.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    TvBroadcastScarlet.copy(alpha = 0.22f),
                                    Color(0xFF0A0D18)
                                )
                            )
                        )
                        .border(1.dp, AmberGold.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                ) {
                    if (channel.streamIcon.isNotBlank()) {
                        AsyncImage(
                            model = channel.streamIcon,
                            contentDescription = cleanTitle,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(14.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Tv,
                            contentDescription = null,
                            tint = TvCrimsonRose,
                            modifier = Modifier.size(48.dp)
                        )
                    }
                }

                if (channelNumber != null) {
                    Text(
                        text = "CHANNEL #$channelNumber",
                        color = AmberGold,
                        fontSize = TV_MIN_BADGE_SP.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp
                    )
                }

                Text(
                    text = cleanTitle,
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

                // Archive & Favorite Badges
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (channel.tvArchive == 1) {
                        TvPreviewMetaBadge(
                            text = if (channel.tvArchiveDuration > 0) "${channel.tvArchiveDuration}d Archive" else "Archive",
                            tint = CatchupGreen
                        )
                    }
                    if (channel.isFavorite) {
                        TvPreviewMetaBadge(
                            text = "★ Favorite",
                            tint = AmberGold
                        )
                    }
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
                text = "OK: Watch  ·  Hold OK: Options  ·  0-9: Jump",
                color = Champagne.copy(alpha = 0.90f),
                fontSize = TV_MIN_BADGE_SP.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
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
