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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.StreamEntity
import com.example.ui.player.TvBrowserState
import com.example.ui.player.common.buildChannelPanelItems
import com.example.ui.player.common.cleanChannelDisplayName
import com.example.ui.player.common.formatChannelCountLabel
import com.example.ui.theme.AmberGold
import com.example.ui.theme.Champagne
import com.example.ui.theme.PaleGold
import com.example.util.StreamMetadataParser
import kotlinx.coroutines.delay

/**
 * Dense Phone Live Channel Switcher Panel rendered directly inside [PhonePanelHost] (`PhonePanel.CHANNELS`).
 * - Applies `imePadding()` so search results stay visible above the soft keyboard in landscape.
 * - Top compact search bar ("Search channels...") with clear button.
 * - Horizontal scrollable category chips ("All" + real LIVE categories) and result count badge (`formatChannelCountLabel`).
 * - Compact 52-56.dp channel rows with 32.dp logo box, `cleanChannelDisplayName`, subtle quality pill, and green `"● Live"` indicator.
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
        )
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
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Compact Search Bar at Top
        OutlinedTextField(
            value = browserState.searchQuery,
            onValueChange = { query ->
                zapDismissTick = 0
                onSearchQueryChanged(query)
            },
            placeholder = {
                Text(
                    text = "Search channels...",
                    color = Color.White.copy(alpha = 0.50f),
                    fontSize = 13.sp
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search channels",
                    tint = Color.White.copy(alpha = 0.68f),
                    modifier = Modifier.size(18.dp)
                )
            },
            trailingIcon = {
                if (browserState.searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            zapDismissTick = 0
                            onSearchQueryChanged("")
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Clear search",
                            tint = Color.White.copy(alpha = 0.75f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AmberGold,
                unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                cursorColor = AmberGold,
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedContainerColor = Color.White.copy(alpha = 0.05f),
                unfocusedContainerColor = Color.White.copy(alpha = 0.05f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("phone_channel_search_input")
        )

        // 2. Category Chips ("All" + real LIVE categories) + Result Count Badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
                modifier = Modifier.weight(1f)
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
                        ),
                        modifier = Modifier.heightIn(min = 48.dp)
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
                        ),
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }

            Surface(
                color = Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
            ) {
                Text(
                    text = formatChannelCountLabel(channelsToShow.size),
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        // 3. Dense Channel List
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
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
            ) {
                items(
                    items = channelsToShow,
                    key = { "${it.id}_${it.streamId}" }
                ) { ch ->
                    val isCurrent = ch.streamId == currentStream?.streamId
                    val cleanName = cleanChannelDisplayName(ch.name)
                    val qualityBadge = StreamMetadataParser.extractCompactQualityBadge(ch.name)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp, max = 56.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isCurrent) AmberGold.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f)
                            )
                            .border(
                                width = 1.dp,
                                color = if (isCurrent) AmberGold.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.09f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                zapDismissTick += 1
                                onSelectChannel(ch)
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("zapper_channel_item_${ch.streamId}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.Black.copy(alpha = 0.38f)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (ch.streamIcon.isNotBlank()) {
                                AsyncImage(
                                    model = ch.streamIcon,
                                    contentDescription = cleanName,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(2.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Tv,
                                    contentDescription = null,
                                    tint = PaleGold,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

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
                }
            }
        }
    }
}
