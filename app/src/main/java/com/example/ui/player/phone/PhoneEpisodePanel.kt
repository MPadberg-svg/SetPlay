package com.example.ui.player.phone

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import java.util.Locale

/**
 * Dense Phone Series Episode Picker Panel rendered directly inside [PhonePanelHost] (`PhonePanel.EPISODES`).
 * - Groups episodes via [EpisodeResolver.parseEpisode].
 * - Renders Season [FilterChip]s with per-season episode counts (e.g. `"Season 1 (12)"`).
 * - Renders dense `>=56.dp` episode rows with clean `"S01E01"` badge + [cleanEpisodeDisplayTitle]
 *   (zero duplicate `S1E1 - S01E01`), `"Now playing"` accent, and resume progress bar when `lastPositionMs > 0L`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneEpisodePanel(
    episodes: List<StreamEntity>,
    currentStream: StreamEntity?,
    onSelectEpisode: (StreamEntity) -> Unit,
    modifier: Modifier = Modifier
) {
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

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("phone_series_episodes_sheet"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (seasons.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(seasons, key = { it }) { seasonNum ->
                    val count = seasonCounts[seasonNum] ?: 0
                    val isSelected = seasonNum == selectedSeason
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedSeason = seasonNum },
                        label = {
                            Text(
                                text = "Season $seasonNum ($count)",
                                fontSize = 12.5.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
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
                            selected = isSelected,
                            borderColor = Color.White.copy(alpha = 0.12f),
                            selectedBorderColor = AmberGold
                        ),
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }
        }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(bottom = 12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
        ) {
            items(
                items = filteredEpisodes,
                key = { "${it.first.id}_${it.first.streamId}" }
            ) { (ep, parsed) ->
                val isCurrent = ep.streamId == currentStream?.streamId
                val safeSeason = parsed.seasonNumber.coerceAtLeast(1)
                val safeEpisode = if (parsed.episodeNumber in 1..9999) parsed.episodeNumber else 1
                val badgeText = String.format(Locale.US, "S%02dE%02d", safeSeason, safeEpisode)
                val cleanTitle = cleanEpisodeDisplayTitle(
                    rawName = ep.name,
                    seasonNumber = safeSeason,
                    episodeNumber = safeEpisode
                )
                val hasResumeProgress = ep.lastPositionMs > 0L
                val resumeMinutes = (ep.lastPositionMs / 60_000L).coerceAtLeast(1L)
                // Estimate normalized progress against a standard 45-minute episode window
                val estimatedFraction = (ep.lastPositionMs.toFloat() / (45f * 60_000f)).coerceIn(0.08f, 0.95f)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (isCurrent) AmberGold.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f)
                        )
                        .border(
                            width = 1.dp,
                            color = if (isCurrent) AmberGold.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.09f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable { onSelectEpisode(ep) }
                        .testTag("phone_episode_item_${ep.streamId}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            color = if (isCurrent) AmberGold else Color.White.copy(alpha = 0.10f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = badgeText,
                                color = if (isCurrent) Color.Black else AmberGold,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = cleanTitle,
                                color = if (isCurrent) AmberGold else Champagne,
                                fontSize = 13.5.sp,
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isCurrent) {
                                    Text(
                                        text = "● Now playing",
                                        color = Color(0xFF4ADE80),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                } else if (hasResumeProgress) {
                                    Text(
                                        text = "Resume • ${resumeMinutes}m",
                                        color = AmberGold.copy(alpha = 0.85f),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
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
                                .height(2.dp)
                                .background(Color.White.copy(alpha = 0.12f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(if (isCurrent) 1f else estimatedFraction)
                                    .height(2.dp)
                                    .background(AmberGold)
                            )
                        }
                    }
                }
            }
        }
    }
}
