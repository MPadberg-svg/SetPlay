package com.example.ui.player.tv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.StreamEntity
import com.example.ui.player.TvBrowserSortMode
import com.example.ui.player.TvBrowserState
import com.example.ui.player.common.cleanChannelDisplayName
import com.example.ui.player.common.formatChannelCountLabel
import com.example.ui.theme.AmberGold
import com.example.ui.theme.Champagne
import com.example.ui.theme.PaleGold
import com.example.ui.theme.TV_MIN_BODY_SP
import com.example.ui.theme.tvFocusableAction
import com.example.ui.theme.tvFocusablePill
import com.example.util.StreamMetadataParser
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 10-foot Android TV Dual-Rail Live Channel Browser (D1):
 * - Video keeps playing live behind a 40% dim scrim; tuning happens ONLY on Center/OK click.
 * - Left Category Rail collapses smoothly (`280.dp` when focused -> `120.dp` when browsing channels).
 * - Top Search pill opens Leanback IME strictly on explicit Center/OK click (NEVER on focus/scroll).
 * - Right Channel Rail (`360.dp`) opens focused on the currently playing channel (pinned first with
 *   "Now playing" badge) with Provider Order by default and an A-Z sort toggle.
 * - Preview strip displays Now / Next EPG for the currently focused channel.
 * - Preserves `testTag("player_live_channel_zapper_drawer")` on root for backward compatibility.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvDualRailBrowser(
    visible: Boolean,
    browserState: TvBrowserState,
    currentStream: StreamEntity?,
    onCategoryFocused: (String?) -> Unit,
    onChannelFocused: (StreamEntity) -> Unit,
    onSelectChannel: (StreamEntity) -> Unit,
    onToggleSortMode: () -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!visible) return

    var isCategoryRailFocused by remember { mutableStateOf(false) }
    var isSearchInputOpen by remember { mutableStateOf(false) }

    val channelListState = rememberLazyListState()
    val categoryListState = rememberLazyListState()
    val firstChannelFocusRequester = remember { FocusRequester() }
    val firstCategoryFocusRequester = remember { FocusRequester() }
    val searchFieldFocusRequester = remember { FocusRequester() }

    val leftRailWidth by animateDpAsState(
        targetValue = if (isCategoryRailFocused || isSearchInputOpen) 280.dp else 120.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "tv_dual_rail_category_width"
    )

    BackHandler(enabled = visible) {
        if (isSearchInputOpen) {
            isSearchInputOpen = false
            onSearchQueryChanged("")
        } else {
            onDismiss()
        }
    }

    // Open focused on the currently playing channel in the Right Channel Rail
    LaunchedEffect(visible, browserState.channels.isNotEmpty()) {
        if (visible && browserState.channels.isNotEmpty() && !isCategoryRailFocused && !isSearchInputOpen) {
            runCatching { firstChannelFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(isSearchInputOpen) {
        if (isSearchInputOpen) {
            runCatching { searchFieldFocusRequester.requestFocus() }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.40f))
            .testTag("player_live_channel_zapper_drawer")
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown &&
                    (keyEvent.key == Key.Back || keyEvent.key == Key.Escape)
                ) {
                    if (isSearchInputOpen) {
                        isSearchInputOpen = false
                        onSearchQueryChanged("")
                    } else {
                        onDismiss()
                    }
                    true
                } else {
                    false
                }
            }
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .padding(start = 24.dp, top = 24.dp, bottom = 24.dp)
        ) {
            // Dual-Rail Main Container
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xF2080E18),
                                Color(0xEC0C1524)
                            )
                        )
                    )
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // LEFT RAIL: Categories (280dp focused / 120dp collapsed)
                Surface(
                    color = Color(0xCC0D1726),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(
                        width = if (isCategoryRailFocused) 1.5.dp else 1.dp,
                        color = if (isCategoryRailFocused) AmberGold.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.12f)
                    ),
                    modifier = Modifier
                        .width(leftRailWidth)
                        .fillMaxHeight()
                        .focusGroup()
                        .onFocusChanged { state ->
                            if (state.hasFocus) {
                                isCategoryRailFocused = true
                            }
                        }
                        .focusProperties {
                            left = FocusRequester.Cancel
                        }
                        .testTag("tv_dual_rail_category_panel")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Top focusable Search pill (opens keyboard strictly on explicit Center/OK click)
                        Surface(
                            color = if (isSearchInputOpen) AmberGold else Color(0xFF162438),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusablePill(
                                    accentColor = AmberGold,
                                    shape = RoundedCornerShape(12.dp),
                                    onClick = {
                                        isSearchInputOpen = !isSearchInputOpen
                                        if (!isSearchInputOpen) {
                                            onSearchQueryChanged("")
                                        }
                                    }
                                )
                                .testTag("tv_dual_rail_search_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Search channels",
                                    tint = if (isSearchInputOpen) Color.Black else AmberGold,
                                    modifier = Modifier.size(18.dp)
                                )
                                if (isCategoryRailFocused || isSearchInputOpen) {
                                    Text(
                                        text = if (isSearchInputOpen) "Close Search" else "Search",
                                        color = if (isSearchInputOpen) Color.Black else Champagne,
                                        fontSize = TV_MIN_BODY_SP.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        // Keyboard search field ONLY mounted after explicit Center/OK click on Search pill
                        if (isSearchInputOpen) {
                            OutlinedTextField(
                                value = browserState.searchQuery,
                                onValueChange = onSearchQueryChanged,
                                placeholder = {
                                    Text(
                                        text = "Channel name…",
                                        color = Color.White.copy(alpha = 0.55f),
                                        fontSize = TV_MIN_BODY_SP.sp
                                    )
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        isCategoryRailFocused = false
                                        runCatching { firstChannelFocusRequester.requestFocus() }
                                    }
                                ),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Champagne,
                                    unfocusedTextColor = Champagne,
                                    focusedBorderColor = AmberGold,
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                                    cursorColor = AmberGold
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(searchFieldFocusRequester)
                                    .testTag("tv_dual_rail_search_input")
                            )
                        }

                        // Provider Order / A-Z sort toggle (D1)
                        Surface(
                            color = Color(0xFF132033),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusablePill(
                                    accentColor = AmberGold,
                                    shape = RoundedCornerShape(10.dp),
                                    onClick = onToggleSortMode
                                )
                                .testTag("tv_dual_rail_sort_toggle")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Sort,
                                    contentDescription = "Sort order",
                                    tint = PaleGold,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (browserState.sortMode == TvBrowserSortMode.PROVIDER_ORDER) {
                                        if (isCategoryRailFocused || isSearchInputOpen) "Order: Provider" else "1..9"
                                    } else {
                                        if (isCategoryRailFocused || isSearchInputOpen) "Order: A–Z" else "A–Z"
                                    },
                                    color = PaleGold,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

                        LazyColumn(
                            state = categoryListState,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            contentPadding = PaddingValues(vertical = 4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            itemsIndexed(
                                items = browserState.categories,
                                key = { _, cat -> "${cat.id}_${cat.categoryId}" }
                            ) { idx, category ->
                                val isSelected = category.categoryId == browserState.selectedCategoryId
                                val isNowPlayingCategory = currentStream?.categoryId == category.categoryId
                                Surface(
                                    color = when {
                                        isSelected -> AmberGold.copy(alpha = 0.22f)
                                        else -> Color(0xFF0F1B2C)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected) AmberGold else Color.White.copy(alpha = 0.08f)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(
                                            if (idx == 0) Modifier.focusRequester(firstCategoryFocusRequester)
                                            else Modifier
                                        )
                                        .onFocusChanged { focusState ->
                                            if (focusState.isFocused) {
                                                isCategoryRailFocused = true
                                                onCategoryFocused(category.categoryId)
                                            }
                                        }
                                        .tvFocusableAction(
                                            accentColor = AmberGold,
                                            shape = RoundedCornerShape(12.dp),
                                            onClick = {
                                                onCategoryFocused(category.categoryId)
                                                isCategoryRailFocused = false
                                                runCatching { firstChannelFocusRequester.requestFocus() }
                                            }
                                        )
                                        .testTag("tv_dual_rail_category_${category.categoryId}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = category.categoryName,
                                            color = if (isSelected) AmberGold else Champagne,
                                            fontSize = TV_MIN_BODY_SP.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (isNowPlayingCategory && (isCategoryRailFocused || isSearchInputOpen)) {
                                            Text(
                                                text = "● Now playing",
                                                color = Color(0xFF4ADE80),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // RIGHT RAIL: Live Channels (360dp)
                Surface(
                    color = Color(0xD80A1220),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(
                        width = if (!isCategoryRailFocused) 1.5.dp else 1.dp,
                        color = if (!isCategoryRailFocused) AmberGold.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.12f)
                    ),
                    modifier = Modifier
                        .width(360.dp)
                        .fillMaxHeight()
                        .focusGroup()
                        .onFocusChanged { state ->
                            if (state.hasFocus) {
                                isCategoryRailFocused = false
                            }
                        }
                        .focusProperties {
                            right = FocusRequester.Cancel
                        }
                        .testTag("tv_dual_rail_channel_panel")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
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
                                Icon(
                                    imageVector = Icons.Default.LiveTv,
                                    contentDescription = null,
                                    tint = AmberGold,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (browserState.searchQuery.isNotBlank()) {
                                        "Results (${formatChannelCountLabel(browserState.channels.size)})"
                                    } else {
                                        val activeCatName = browserState.categories
                                            .firstOrNull { it.categoryId == browserState.selectedCategoryId }
                                            ?.categoryName
                                            ?.let { cleanChannelDisplayName(it) }
                                            ?: "Live Channels"
                                        "$activeCatName (${formatChannelCountLabel(browserState.channels.size)})"
                                    },
                                    color = Champagne,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Surface(
                                color = Color(0xFF18263A),
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(34.dp)
                                    .tvFocusablePill(
                                        accentColor = AmberGold,
                                        shape = CircleShape,
                                        onClick = onDismiss
                                    )
                                    .testTag("player_live_channel_zapper_close_btn")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Close channel browser",
                                        tint = Champagne,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

                        if (browserState.isLoadingChannels && browserState.channels.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = AmberGold,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        } else if (browserState.channels.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No channels in this category",
                                    color = Color.White.copy(alpha = 0.65f),
                                    fontSize = TV_MIN_BODY_SP.sp
                                )
                            }
                        } else {
                            LazyColumn(
                                state = channelListState,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(vertical = 4.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                itemsIndexed(
                                    items = browserState.channels,
                                    key = { _, ch -> "${ch.id}_${ch.streamId}" }
                                ) { idx, channel ->
                                    val isCurrent = currentStream?.streamId == channel.streamId
                                    val cleanTitle = cleanChannelDisplayName(channel.name)
                                    val qualityBadge = StreamMetadataParser.extractCompactQualityBadge(channel.name)
                                    val channelNumberLabel = String.format(Locale.US, "%02d", idx + 1)

                                    Surface(
                                        color = if (isCurrent) AmberGold.copy(alpha = 0.20f) else Color(0xFF101C2D),
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(
                                            width = if (isCurrent) 1.5.dp else 1.dp,
                                            color = if (isCurrent) AmberGold else Color.White.copy(alpha = 0.08f)
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(
                                                if (idx == 0) Modifier.focusRequester(firstChannelFocusRequester)
                                                else Modifier
                                            )
                                            .onFocusChanged { focusState ->
                                                if (focusState.isFocused) {
                                                    isCategoryRailFocused = false
                                                    onChannelFocused(channel)
                                                }
                                            }
                                            .tvFocusableAction(
                                                accentColor = AmberGold,
                                                shape = RoundedCornerShape(14.dp),
                                                onClick = { onSelectChannel(channel) }
                                            )
                                            .testTag("zapper_channel_item_${channel.streamId}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Text(
                                                text = channelNumberLabel,
                                                color = if (isCurrent) AmberGold else PaleGold.copy(alpha = 0.7f),
                                                fontSize = TV_MIN_BODY_SP.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.width(30.dp)
                                            )

                                            if (channel.streamIcon.isNotBlank()) {
                                                AsyncImage(
                                                    model = channel.streamIcon,
                                                    contentDescription = cleanTitle,
                                                    contentScale = ContentScale.Fit,
                                                    modifier = Modifier
                                                        .size(34.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(Color.White.copy(alpha = 0.06f))
                                                        .padding(3.dp)
                                                )
                                            }

                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(
                                                    text = cleanTitle,
                                                    color = Champagne,
                                                    fontSize = TV_MIN_BODY_SP.sp,
                                                    fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    if (isCurrent) {
                                                        Text(
                                                            text = "● Now playing",
                                                            color = Color(0xFF4ADE80),
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                    if (!qualityBadge.isNullOrBlank()) {
                                                        Surface(
                                                            color = AmberGold.copy(alpha = 0.16f),
                                                            shape = RoundedCornerShape(6.dp)
                                                        ) {
                                                            Text(
                                                                text = qualityBadge,
                                                                color = AmberGold,
                                                                fontSize = 11.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }

                                            if (isCurrent) {
                                                Icon(
                                                    imageVector = Icons.Default.PlayArrow,
                                                    contentDescription = "Playing",
                                                    tint = AmberGold,
                                                    modifier = Modifier.size(18.dp)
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

            Spacer(modifier = Modifier.height(10.dp))

            // NOW / NEXT EPG PREVIEW STRIP FOR FOCUSED CHANNEL
            val previewChannel = browserState.focusedChannel ?: currentStream
            if (previewChannel != null) {
                val previewTitle = cleanChannelDisplayName(previewChannel.name)
                val nowProg = browserState.focusedChannelNowProgram
                val nextProg = browserState.focusedChannelNextProgram
                Surface(
                    color = Color(0xEA08101C),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .width(leftRailWidth + 360.dp + 36.dp)
                        .testTag("tv_dual_rail_epg_preview_strip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "NOW • $previewTitle",
                                color = AmberGold,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (nowProg != null) {
                                    "${formatEpochClock(nowProg.startEpoch)}–${formatEpochClock(nowProg.endEpoch)}  ${nowProg.title}"
                                } else {
                                    "Live Broadcast • Press OK to tune"
                                },
                                color = Champagne,
                                fontSize = TV_MIN_BODY_SP.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (nextProg != null) {
                            Column(modifier = Modifier.weight(0.9f)) {
                                Text(
                                    text = "NEXT",
                                    color = PaleGold.copy(alpha = 0.8f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${formatEpochClock(nextProg.startEpoch)}  ${nextProg.title}",
                                    color = Color.White.copy(alpha = 0.82f),
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatEpochClock(epochSec: Long): String {
    if (epochSec <= 0L) return ""
    val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
    return formatter.format(Date(epochSec * 1000L))
}
