package com.example.ui.player.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.StreamEntity
import com.example.player.core.EpisodeResolver
import com.example.ui.player.common.cleanEpisodeDisplayTitle
import com.example.ui.theme.AmberGold
import com.example.ui.theme.Champagne
import com.example.ui.theme.PaleGold
import com.example.ui.theme.TV_MIN_BODY_SP
import com.example.ui.theme.tvFocusableAction
import com.example.ui.theme.tvFocusablePill
import java.util.Locale

/**
 * 10-foot Android TV 560.dp 2-Column Season + Episode D-Pad Drawer (PH-13 Phase 5 / T-052).
 * - Pure 10-foot D-pad drawer; uses `focusGroup()` and `BackHandler(onBack = onDismiss)`.
 * - Header (`>=20.sp` title `"Episodes (${episodes.size})"`) + D-pad Close pill.
 * - Left column (`width = 164.dp`): Seasons `LazyColumn` showing `"Season $n ($count)"` D-pad focusable pills.
 * - Right column (`weight(1f)`): Episodes `LazyColumn` showing clean `"S01E01"` badge,
 *   [cleanEpisodeDisplayTitle] (`>=16.sp`), `"Now playing"` indicator, and subtle resume progress bar.
 * - Auto-requests focus on the current episode (or first episode) on open.
 */
@Composable
fun TvEpisodeDrawer(
    visible: Boolean,
    episodes: List<StreamEntity>,
    currentStream: StreamEntity?,
    onSelectEpisode: (StreamEntity) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!visible) return

    BackHandler(onBack = onDismiss)

    val parsedEpisodes = remember(episodes) {
        episodes.map { ep -> ep to EpisodeResolver.parseEpisode(ep) }
    }
    val seasonCounts = remember(parsedEpisodes) {
        parsedEpisodes
            .groupBy { it.second.seasonNumber.coerceAtLeast(1) }
            .mapValues { (_, list) -> list.size }
    }
    val seasons = remember(seasonCounts) {
        seasonCounts.keys.sorted()
    }
    val currentSeason = remember(currentStream?.streamId, parsedEpisodes) {
        parsedEpisodes.firstOrNull { it.first.streamId == currentStream?.streamId }
            ?.second?.seasonNumber?.coerceAtLeast(1)
            ?: seasons.firstOrNull()
            ?: 1
    }
    var selectedSeason by remember(currentSeason) { mutableIntStateOf(currentSeason) }

    val filteredEpisodes = remember(parsedEpisodes, selectedSeason) {
        parsedEpisodes.filter { it.second.seasonNumber.coerceAtLeast(1) == selectedSeason }
    }

    val targetEpisodeIndex = remember(filteredEpisodes, currentStream?.streamId) {
        filteredEpisodes.indexOfFirst { it.first.streamId == currentStream?.streamId }.coerceAtLeast(0)
    }

    val episodeListState = rememberLazyListState()
    val targetEpisodeFocusRequester = remember { FocusRequester() }
    val scrimInteraction = remember { MutableInteractionSource() }
    val drawerInteraction = remember { MutableInteractionSource() }

    LaunchedEffect(visible, selectedSeason, targetEpisodeIndex, filteredEpisodes.size) {
        if (visible && filteredEpisodes.isNotEmpty()) {
            episodeListState.scrollToItem(targetEpisodeIndex)
            runCatching { targetEpisodeFocusRequester.requestFocus() }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = scrimInteraction,
                indication = null,
                onClick = onDismiss
            )
            .onPreviewKeyEvent { evt ->
                if (evt.type == KeyEventType.KeyDown &&
                    (evt.key == Key.Back || evt.key == Key.Escape)
                ) {
                    onDismiss()
                    true
                } else {
                    false
                }
            }
            .testTag("tv_episode_drawer")
    ) {
        Surface(
            color = Color(0xF50B1320),
            shape = RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp),
            border = BorderStroke(1.5.dp, AmberGold.copy(alpha = 0.45f)),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(560.dp)
                .fillMaxHeight()
                .focusGroup()
                .clickable(
                    interactionSource = drawerInteraction,
                    indication = null,
                    onClick = {}
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 22.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header (>=20.sp title + D-pad Close pill)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Episodes (${episodes.size})",
                        color = Champagne,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Surface(
                        color = Color(0xFF17263A),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                        modifier = Modifier
                            .tvFocusablePill(
                                accentColor = AmberGold,
                                shape = RoundedCornerShape(12.dp),
                                onClick = onDismiss
                            )
                            .testTag("tv_episode_drawer_close_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = Champagne,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Close",
                                color = Champagne,
                                fontSize = TV_MIN_BODY_SP.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

                // 2-Column Row: Left Seasons (164.dp) + Right Episodes (weight(1f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Left column: Seasons LazyColumn (width = 164.dp)
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                        modifier = Modifier
                            .width(164.dp)
                            .fillMaxHeight()
                            .focusGroup()
                    ) {
                        items(
                            items = seasons,
                            key = { "season_$it" }
                        ) { seasonNum ->
                            val count = seasonCounts[seasonNum] ?: 0
                            val isSelected = seasonNum == selectedSeason
                            Surface(
                                color = if (isSelected) AmberGold.copy(alpha = 0.24f) else Color(0xFF101C2D),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) AmberGold else Color.White.copy(alpha = 0.10f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tvFocusableAction(
                                        accentColor = AmberGold,
                                        shape = RoundedCornerShape(12.dp),
                                        onClick = { selectedSeason = seasonNum }
                                    )
                                    .testTag("tv_episode_season_$seasonNum")
                            ) {
                                Text(
                                    text = "Season $seasonNum ($count)",
                                    color = if (isSelected) AmberGold else Champagne,
                                    fontSize = TV_MIN_BODY_SP.sp,
                                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                                )
                            }
                        }
                    }

                    // Right column: Episodes LazyColumn for selected season
                    LazyColumn(
                        state = episodeListState,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .focusGroup()
                    ) {
                        itemsIndexed(
                            items = filteredEpisodes,
                            key = { _, (ep, _) -> "${ep.id}_${ep.streamId}" }
                        ) { idx, (ep, parsed) ->
                            val isCurrent = ep.streamId == currentStream?.streamId
                            val safeSeason = parsed.seasonNumber.coerceAtLeast(1)
                            val safeEpisode = if (parsed.episodeNumber in 1..9999) parsed.episodeNumber else (idx + 1)
                            val badgeText = String.format(Locale.US, "S%02dE%02d", safeSeason, safeEpisode)
                            val cleanTitle = cleanEpisodeDisplayTitle(
                                rawName = ep.name,
                                seasonNumber = safeSeason,
                                episodeNumber = safeEpisode
                            )
                            val hasResumeProgress = ep.lastPositionMs > 0L
                            val resumeMinutes = (ep.lastPositionMs / 60_000L).coerceAtLeast(1L)
                            val estimatedFraction = (ep.lastPositionMs.toFloat() / (45f * 60_000f)).coerceIn(0.08f, 0.95f)

                            Surface(
                                color = if (isCurrent) AmberGold.copy(alpha = 0.20f) else Color(0xFF101C2D),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    width = if (isCurrent) 1.5.dp else 1.dp,
                                    color = if (isCurrent) AmberGold else Color.White.copy(alpha = 0.10f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (idx == targetEpisodeIndex) {
                                            Modifier.focusRequester(targetEpisodeFocusRequester)
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .tvFocusableAction(
                                        accentColor = AmberGold,
                                        shape = RoundedCornerShape(14.dp),
                                        onClick = { onSelectEpisode(ep) }
                                    )
                                    .testTag("tv_episode_item_${ep.streamId}")
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Surface(
                                            color = if (isCurrent) AmberGold else Color.White.copy(alpha = 0.12f),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(
                                                text = badgeText,
                                                color = if (isCurrent) Color.Black else AmberGold,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                            )
                                        }

                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = cleanTitle,
                                                color = if (isCurrent) AmberGold else Champagne,
                                                fontSize = TV_MIN_BODY_SP.sp,
                                                fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (isCurrent) {
                                                Text(
                                                    text = "● Now playing",
                                                    color = Color(0xFF4ADE80),
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            } else if (hasResumeProgress) {
                                                Text(
                                                    text = "Resume • ${resumeMinutes}m",
                                                    color = PaleGold,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        }

                                        if (isCurrent) {
                                            Icon(
                                                imageVector = Icons.Default.PlayArrow,
                                                contentDescription = "Now playing",
                                                tint = AmberGold,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }

                                    if (hasResumeProgress) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(3.dp)
                                                .background(Color.White.copy(alpha = 0.14f))
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(if (isCurrent) 1f else estimatedFraction)
                                                    .height(3.dp)
                                                    .background(AmberGold)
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
    }
}
