package com.example.ui.player.phone

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.StreamEntity
import com.example.ui.components.FramelessChannelLogo
import com.example.ui.player.TvBrowserState
import com.example.ui.player.common.buildChannelPanelItems
import com.example.ui.player.common.cleanChannelDisplayName
import com.example.ui.theme.AmberGold
import com.example.ui.theme.Champagne
import com.example.ui.theme.PaleGold
import com.example.util.StreamMetadataParser
import kotlinx.coroutines.delay

/**
 * Dense Phone Live Channel Switcher Panel rendered directly inside [PhonePanelHost] (`PhonePanel.CHANNELS`):
 * - Applies `imePadding()` so search results stay visible above the soft keyboard in landscape.
 * - Slim 40.dp translucent search capsule ("Search channels...") with clear button.
 * - Full-width horizontal bouquet filter chips ("All" + real LIVE categories) with zero right-edge badge collision
 *   (channel count lives in the `Live Channels · N` header of [PhonePanelHost]).
 * - Dense 48.dp frameless channel rows separated by subtle 0.5.dp hairlines, with soft AmberGold highlight on active row.
 * - Keeps panel open on channel tap for fast zapping with a 2-second auto-dismiss timer that resets on scroll or another tap.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneChannelPanel(
    browserState: TvBrowserState,
    siblingFallbackChannels: List<StreamEntity>,
    currentStream: StreamEntity?,
    onSelectCategory: (String?) -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onSelectChannel: (StreamEntity) -> Unit,
    onAutoDismiss: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val channelsToShow = remember(
        browserState.channels,
        siblingFallbackChannels,
        currentStream?.streamId,
        browserState.searchQuery
    ) {
        buildChannelPanelItems(
            channels = browserState.channels,
            fallbackChannels = siblingFallbackChannels,
            currentStream = currentStream,
            searchQuery = browserState.searchQuery
        ).filter { !StreamMetadataParser.isProviderSeparatorRow(it.name) }
    }

    val listState = rememberLazyListState()
    var zapDismissTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(
        zapDismissTick,
        listState.isScrollInProgress,
        browserState.searchQuery,
        browserState.selectedCategoryId
    ) {
        if (zapDismissTick > 0 && !listState.isScrollInProgress) {
            delay(2000L)
            if (!listState.isScrollInProgress) {
                onAutoDismiss()
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .testTag("in_player_channel_zapper"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // 1. Slim 40.dp Translucent Search Capsule
        val searchShape = RoundedCornerShape(12.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(searchShape)
                .background(Color.White.copy(alpha = 0.07f))
                .border(
                    width = 0.75.dp,
                    color = Color.White.copy(alpha = 0.14f),
                    shape = searchShape
                )
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = "Search channels",
                tint = Color.White.copy(alpha = 0.65f),
                modifier = Modifier.size(17.dp)
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (browserState.searchQuery.isEmpty()) {
                    Text(
                        text = "Search channels...",
                        color = Color.White.copy(alpha = 0.48f),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = browserState.searchQuery,
                    onValueChange = { query ->
                        zapDismissTick = 0
                        onSearchQueryChanged(query)
                    },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Normal
                    ),
                    cursorBrush = SolidColor(AmberGold),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("phone_channel_search_input")
                )
            }
            if (browserState.searchQuery.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable {
                            zapDismissTick = 0
                            onSearchQueryChanged("")
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = "Clear search",
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // 2. Full-Width Horizontal Bouquet Filter Chips ("All" + real LIVE categories)
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(vertical = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            item(key = "all_live_categories") {
                val isAllSelected = browserState.selectedCategoryId == null && browserState.searchQuery.isBlank()
                FilterChip(
                    selected = isAllSelected,
                    onClick = {
                        zapDismissTick = 0
                        onSearchQueryChanged("")
                        onSelectCategory(null)
                    },
                    label = {
                        Text(
                            text = "All",
                            fontSize = 12.sp,
                            fontWeight = if (isAllSelected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AmberGold.copy(alpha = 0.22f),
                        selectedLabelColor = AmberGold,
                        containerColor = Color.White.copy(alpha = 0.06f),
                        labelColor = Color.White.copy(alpha = 0.85f)
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isAllSelected,
                        borderColor = Color.White.copy(alpha = 0.12f),
                        selectedBorderColor = AmberGold
                    )
                )
            }

            items(
                items = browserState.categories,
                key = { "${it.id}_${it.categoryId}" }
            ) { cat ->
                val selected = cat.categoryId == browserState.selectedCategoryId && browserState.searchQuery.isBlank()
                val cleanCategoryName = StreamMetadataParser.cleanDisplayTitle(cat.categoryName)
                    .ifBlank { cat.categoryName }
                FilterChip(
                    selected = selected,
                    onClick = {
                        zapDismissTick = 0
                        onSearchQueryChanged("")
                        onSelectCategory(cat.categoryId)
                    },
                    label = {
                        Text(
                            text = cleanCategoryName,
                            fontSize = 12.sp,
                            maxLines = 1,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AmberGold.copy(alpha = 0.22f),
                        selectedLabelColor = AmberGold,
                        containerColor = Color.White.copy(alpha = 0.06f),
                        labelColor = Color.White.copy(alpha = 0.85f)
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = Color.White.copy(alpha = 0.12f),
                        selectedBorderColor = AmberGold
                    )
                )
            }
        }

        // 3. Dense 48.dp Frameless Channel List separated by 0.5.dp Hairlines
        if (browserState.isLoadingChannels && channelsToShow.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .height(160.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = AmberGold, strokeWidth = 2.5.dp)
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
            ) {
                itemsIndexed(
                    items = channelsToShow,
                    key = { _, ch -> "${ch.id}_${ch.streamId}" }
                ) { index, ch ->
                    val isCurrent = ch.streamId == currentStream?.streamId
                    val cleanName = cleanChannelDisplayName(ch.name)
                    val qualityBadge = StreamMetadataParser.extractCompactQualityBadge(ch.name)
                    val rowShape = RoundedCornerShape(12.dp)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(rowShape)
                            .background(if (isCurrent) AmberGold.copy(alpha = 0.14f) else Color.Transparent)
                            .then(
                                if (isCurrent) {
                                    Modifier.border(
                                        width = 0.75.dp,
                                        color = AmberGold.copy(alpha = 0.55f),
                                        shape = rowShape
                                    )
                                } else {
                                    Modifier
                                }
                            )
                            .clickable {
                                zapDismissTick += 1
                                onSelectChannel(ch)
                            }
                            .padding(horizontal = 8.dp, vertical = 7.dp)
                            .testTag("zapper_channel_item_${ch.streamId}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FramelessChannelLogo(
                            logoUrl = ch.streamIcon,
                            channelName = ch.name,
                            width = 40.dp,
                            height = 24.dp,
                            isPlaying = isCurrent
                        )

                        Text(
                            text = cleanName,
                            color = if (isCurrent) AmberGold else Champagne,
                            fontSize = 13.5.sp,
                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        if (!qualityBadge.isNullOrBlank()) {
                            Surface(
                                color = Color.White.copy(alpha = 0.08f),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.16f))
                            ) {
                                Text(
                                    text = qualityBadge,
                                    color = PaleGold,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        if (isCurrent) {
                            Text(
                                text = "● Live",
                                color = Color(0xFF4ADE80),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    if (index < channelsToShow.lastIndex) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = Color.White.copy(alpha = 0.07f)
                        )
                    }
                }
            }
        }
    }
}
