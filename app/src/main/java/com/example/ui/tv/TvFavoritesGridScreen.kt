package com.example.ui.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.StreamEntity
import com.example.ui.components.FramelessChannelLogo
import com.example.ui.theme.AmberGold
import com.example.ui.theme.FavoritesBotanicalBorder
import com.example.ui.theme.FavoritesEmeraldCard
import com.example.ui.theme.FavoritesEvergreenSurface
import com.example.ui.theme.FavoritesObsidianBase
import com.example.ui.theme.FavoritesPaleMint
import com.example.ui.theme.FavoritesSagePrimary
import com.example.ui.theme.TabularNumeralTextStyle
import com.example.ui.theme.tvFocusRegion
import com.example.ui.theme.tvFocusableAction
import com.example.ui.theme.tvFocusableControl
import com.example.util.StreamMetadataParser

/**
 * Pure JVM-testable focus recovery index resolver after unfavoriting a tile in [TvFavoritesGridScreen].
 * Returns `-1` when the list becomes empty (caller falls back to the filter bar), otherwise clamps
 * [removedIndex] into `0..(newSize - 1)`.
 */
internal fun resolvePostRemovalFocusIndex(removedIndex: Int, newSize: Int): Int {
    if (newSize <= 0) return -1
    return removedIndex.coerceIn(0, newSize - 1)
}

private data class TvFavoriteFilterTab(
    val key: String?,
    val label: String,
    val count: Int
)

/**
 * Dedicated 10-Foot Android TV 3-Column Favorites Grid Screen (PH-15 Phase 5).
 *
 * Designed specifically for D-pad remote control:
 * - Zero touch search inputs or stretched 1-column mobile rows.
 * - Focusable horizontal filter pills (`All`, `Live TV`, `Movies`, `Series`) with `focusRestorer()`.
 * - 3-column `LazyVerticalGrid` with atomic single-focus cards:
 *   Short OK plays stream; Long-Press OK removes from Favorites.
 * - Strict >=14.sp titles and >=12.sp badges for living-room readability.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvFavoritesGridScreen(
    favorites: List<StreamEntity>,
    onStreamClick: (StreamEntity) -> Unit,
    onToggleFavorite: (StreamEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedFilter by remember { mutableStateOf<String?>(null) }

    val liveFavCount = remember(favorites) {
        favorites.count { it.streamType.equals("live", ignoreCase = true) }
    }
    val movieFavCount = remember(favorites) {
        favorites.count { it.streamType.equals("movie", ignoreCase = true) }
    }
    val seriesFavCount = remember(favorites) {
        favorites.count { it.streamType.equals("series", ignoreCase = true) }
    }

    val filterTabs = remember(favorites.size, liveFavCount, movieFavCount, seriesFavCount) {
        listOf(
            TvFavoriteFilterTab(null, "All", favorites.size),
            TvFavoriteFilterTab("live", "Live TV", liveFavCount),
            TvFavoriteFilterTab("movie", "Movies", movieFavCount),
            TvFavoriteFilterTab("series", "Series", seriesFavCount)
        )
    }

    val filteredList = remember(favorites, selectedFilter) {
        if (selectedFilter == null) {
            favorites
        } else {
            favorites.filter { it.streamType.equals(selectedFilter, ignoreCase = true) }
        }
    }

    val filterRowFocusRequester = remember { FocusRequester() }
    val gridFocusRequester = remember { FocusRequester() }
    val tileFocusRequesters = remember { mutableMapOf<Long, FocusRequester>() }
    var pendingRecoveryIndex by remember { mutableStateOf<Int?>(null) }
    var pendingRemovedStreamId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(filteredList) {
        val activeIds = filteredList.mapTo(HashSet(filteredList.size)) { it.streamId }
        tileFocusRequesters.keys.retainAll(activeIds)
    }

    LaunchedEffect(filteredList.size, pendingRecoveryIndex) {
        val pendingIndex = pendingRecoveryIndex ?: return@LaunchedEffect
        val removedId = pendingRemovedStreamId
        if (removedId != null && filteredList.any { it.streamId == removedId }) {
            return@LaunchedEffect
        }
        withFrameNanos { }
        val target = resolvePostRemovalFocusIndex(pendingIndex, filteredList.size)
        val focusedTile = if (target >= 0) {
            val targetStream = filteredList.getOrNull(target)
            val requester = targetStream?.let { tileFocusRequesters[it.streamId] }
            if (requester != null) {
                runCatching {
                    requester.requestFocus()
                    true
                }.getOrDefault(false)
            } else {
                false
            }
        } else {
            false
        }
        if (!focusedTile) {
            runCatching { filterRowFocusRequester.requestFocus() }
        }
        pendingRecoveryIndex = null
        pendingRemovedStreamId = null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        FavoritesObsidianBase,
                        FavoritesEvergreenSurface,
                        FavoritesObsidianBase
                    )
                )
            )
            .padding(horizontal = 24.dp, vertical = 14.dp)
            .testTag("tv_favorites_grid_screen")
    ) {
        // 10-Foot Header & Filter Deck
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = "Favorites",
                    tint = AmberGold,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "VIP Favorites",
                        color = FavoritesPaleMint,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "OK to Play • Hold OK to Remove",
                        color = FavoritesSagePrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Row(
                modifier = Modifier
                    .tvFocusRegion(filterRowFocusRequester)
                    .focusRestorer(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                filterTabs.forEach { tab ->
                    val isSelected = selectedFilter == tab.key
                    Surface(
                        color = if (isSelected) FavoritesSagePrimary else FavoritesEmeraldCard,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(
                            width = if (isSelected) 1.4.dp else 0.9.dp,
                            color = if (isSelected) AmberGold else FavoritesBotanicalBorder
                        ),
                        modifier = Modifier
                            .height(44.dp)
                            .clip(RoundedCornerShape(50))
                            .tvFocusableControl(
                                accentColor = AmberGold,
                                shape = RoundedCornerShape(50),
                                focusedScale = 1.04f,
                                onClick = { selectedFilter = tab.key }
                            )
                            .testTag("tv_favorites_filter_${tab.key ?: "all"}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(horizontal = 16.dp)
                        ) {
                            Text(
                                text = tab.label,
                                color = if (isSelected) FavoritesObsidianBase else FavoritesPaleMint,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Surface(
                                color = if (isSelected) {
                                    FavoritesObsidianBase.copy(alpha = 0.22f)
                                } else {
                                    FavoritesObsidianBase.copy(alpha = 0.55f)
                                },
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    text = "${tab.count}",
                                    color = if (isSelected) FavoritesObsidianBase else FavoritesSagePrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    style = TabularNumeralTextStyle,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (filteredList.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("tv_favorites_empty_state"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = FavoritesSagePrimary.copy(alpha = 0.65f),
                        modifier = Modifier.size(56.dp)
                    )
                    Text(
                        text = if (favorites.isEmpty()) {
                            "No Favorites Saved Yet"
                        } else {
                            "No Favorites in This Category"
                        },
                        color = FavoritesPaleMint,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = if (favorites.isEmpty()) {
                            "Highlight any channel, movie, or series and hold OK to bookmark it here."
                        } else {
                            "Select another filter tab above to browse your saved streams."
                        },
                        color = FavoritesSagePrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier
                    .fillMaxSize()
                    .tvFocusRegion(gridFocusRequester)
                    .focusRestorer()
                    .testTag("tv_favorites_grid"),
                contentPadding = PaddingValues(top = 4.dp, bottom = 36.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                itemsIndexed(
                    items = filteredList,
                    key = { _, item -> "tv_fav_${item.id}_${item.streamId}" },
                    contentType = { _, item -> item.streamType }
                ) { index, item ->
                    val tileFocusRequester = remember(item.streamId) {
                        tileFocusRequesters.getOrPut(item.streamId) { FocusRequester() }
                    }
                    TvFavoriteGridTile(
                        item = item,
                        onPlay = { onStreamClick(item) },
                        onRemoveFavorite = {
                            pendingRecoveryIndex = index
                            pendingRemovedStreamId = item.streamId
                            onToggleFavorite(item)
                        },
                        modifier = Modifier.focusRequester(tileFocusRequester)
                    )
                }
            }
        }
    }
}

@Composable
private fun TvFavoriteGridTile(
    item: StreamEntity,
    onPlay: () -> Unit,
    onRemoveFavorite: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember(item.id) { mutableStateOf(false) }
    val cleanTitle = remember(item.name) {
        StreamMetadataParser.cleanDisplayTitle(item.name).ifBlank { item.name }
    }
    val typeBadge = remember(item.streamType) {
        when (item.streamType.lowercase()) {
            "live" -> "LIVE TV"
            "movie" -> "MOVIE"
            "series" -> "SERIES"
            else -> item.streamType.uppercase()
        }
    }
    val typeIcon = remember(item.streamType) {
        when (item.streamType.lowercase()) {
            "live" -> Icons.Default.LiveTv
            "movie" -> Icons.Default.Movie
            else -> Icons.Default.Tv
        }
    }
    val typeAccent = remember(item.streamType) {
        when (item.streamType.lowercase()) {
            "live" -> Color(0xFFFF4D5E)
            "movie" -> Color(0xFFD4AF37)
            else -> Color(0xFF4CD4CF)
        }
    }

    Surface(
        color = if (isFocused) FavoritesBotanicalBorder else FavoritesEmeraldCard,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (isFocused) 2.2.dp else 0.9.dp,
            color = if (isFocused) AmberGold else FavoritesSagePrimary.copy(alpha = 0.30f)
        ),
        shadowElevation = if (isFocused) 10.dp else 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .height(132.dp)
            .clip(RoundedCornerShape(14.dp))
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusableAction(
                accentColor = AmberGold,
                shape = RoundedCornerShape(14.dp),
                focusedScale = 1.04f,
                onClick = onPlay,
                onLongPress = onRemoveFavorite
            )
            .testTag("favorite_item_${item.streamId}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Artwork / Channel Logo Well (Frameless for Live TV; vertical poster box for Movies & Series)
            if (item.streamType.equals("live", ignoreCase = true)) {
                Box(
                    modifier = Modifier.size(width = 82.dp, height = 104.dp),
                    contentAlignment = Alignment.Center
                ) {
                    FramelessChannelLogo(
                        logoUrl = item.streamIcon,
                        channelName = cleanTitle,
                        width = 76.dp,
                        height = 46.dp
                    )
                }
            } else {
                Surface(
                    color = FavoritesObsidianBase,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.8.dp, typeAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.size(width = 82.dp, height = 104.dp)
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!item.streamIcon.isNullOrBlank()) {
                            AsyncImage(
                                model = item.streamIcon,
                                contentDescription = cleanTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = typeIcon,
                                contentDescription = cleanTitle,
                                tint = typeAccent,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                }
            }

            // Metadata & 10-Foot Action Hints
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            color = typeAccent.copy(alpha = 0.22f),
                            shape = RoundedCornerShape(5.dp),
                            border = BorderStroke(0.7.dp, typeAccent.copy(alpha = 0.65f))
                        ) {
                            Text(
                                text = typeBadge,
                                color = FavoritesPaleMint,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = "Saved favorite",
                            tint = AmberGold,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    Text(
                        text = cleanTitle,
                        color = FavoritesPaleMint,
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = if (isFocused) AmberGold else FavoritesSagePrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isFocused) "OK Play" else "Watch",
                            color = if (isFocused) AmberGold else FavoritesSagePrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (isFocused) {
                        Text(
                            text = "Hold OK Remove",
                            color = FavoritesPaleMint.copy(alpha = 0.78f),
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
