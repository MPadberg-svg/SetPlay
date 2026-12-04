package com.example.ui.player.phone

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.example.data.remote.WyzieSubtitleOption
import com.example.player.core.PlayerTrackManager
import com.example.ui.player.PlayerUiState
import com.example.ui.player.TrackItem
import com.example.ui.player.common.PlayerRadioOptionRow
import com.example.ui.player.common.PlayerSectionHeader
import com.example.ui.player.common.formatOnlineSubtitleLabel
import com.example.ui.theme.AmberGold
import java.util.Locale
import kotlin.math.abs

/**
 * Picker-First Phone Subtitle Panel rendered directly inside [PhonePanelHost] (`PhonePanel.SUBTITLES`).
 * - Level 1 (Picker-First default view — NO search form, NO IMDb ID field, NO country flag emojis):
 *   1) "Off" [PlayerRadioOptionRow]
 *   2) "Embedded" section (when `uiState.subtitleTracks.isNotEmpty()`)
 *   3) "Online subtitles" section (activeWyzieOption + up to 6 unique clean curated matches formatted via [formatOnlineSubtitleLabel], plus "Search online subtitles..." action row)
 *   4) Compact inline Style & Sync footer (only when a subtitle is active): text size chips (`S` / `M` / `L`) and sync nudge (`-0.5s` / `Reset` / `+0.5s`).
 * - Level 2 (Online Search view when `isSearchMode == true`):
 *   - Compact Back row returning to Picker L1.
 *   - Clean title search input (no IMDb ID box exposed) + text-only language filter chips (zero flag emojis) + results list using [PlayerRadioOptionRow].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneSubtitlePanel(
    uiState: PlayerUiState,
    onSearchCustom: (String, Int?, Int?) -> Unit,
    onSelectLanguage: (String) -> Unit,
    onSelectWyzieOption: (WyzieSubtitleOption) -> Unit,
    onSelectEmbeddedTrack: (TrackItem) -> Unit,
    onTurnSubtitlesOff: () -> Unit,
    onAdjustSyncOffset: (Long) -> Unit,
    onResetSyncOffset: () -> Unit,
    onSelectScaleFactor: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var isSearchMode by remember { mutableStateOf(false) }
    var searchInput by remember(uiState.resolvedMediaQuery?.cleanTitle) {
        mutableStateOf(uiState.resolvedMediaQuery?.cleanTitle ?: uiState.currentStream?.name.orEmpty())
    }

    val activeWyzie = uiState.activeWyzieOption
    val hasSelectedEmbedded = uiState.subtitleTracks.any { it.isSelected }
    val allSubtitlesOff = activeWyzie == null && !hasSelectedEmbedded
    val hasActiveSubtitle = !allSubtitlesOff

    val curatedOnlineOptions = remember(
        uiState.wyzieLanguageGroups,
        uiState.selectedWyzieLanguageCode,
        activeWyzie?.id
    ) {
        val list = mutableListOf<Pair<WyzieSubtitleOption, Boolean>>()
        val seenLabels = LinkedHashSet<String>()

        if (activeWyzie != null) {
            val activeLabel = formatOnlineSubtitleLabel(
                languageName = activeWyzie.languageDisplay,
                format = activeWyzie.format,
                hearingImpaired = activeWyzie.isHearingImpaired,
                isBestMatch = true
            )
            seenLabels += activeLabel.lowercase(Locale.US)
            list += activeWyzie to true
        }

        // Prefer selected language group first, then first best option per language group
        val prioritizedGroups = buildList {
            val preferred = uiState.wyzieLanguageGroups.firstOrNull {
                it.languageCode == uiState.selectedWyzieLanguageCode
            }
            if (preferred != null) add(preferred)
            uiState.wyzieLanguageGroups.forEach { grp ->
                if (grp.languageCode != preferred?.languageCode) add(grp)
            }
        }

        for (group in prioritizedGroups) {
            for ((index, option) in group.options.withIndex()) {
                if (list.size >= 6) break
                if (option.id == activeWyzie?.id) continue
                val isBest = index == 0
                val label = formatOnlineSubtitleLabel(
                    languageName = option.languageDisplay,
                    format = option.format,
                    hearingImpaired = option.isHearingImpaired,
                    isBestMatch = isBest
                )
                val key = label.lowercase(Locale.US)
                if (seenLabels.add(key)) {
                    list += option to isBest
                }
            }
            if (list.size >= 6) break
        }
        list
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .testTag("phone_subtitle_panel"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!isSearchMode) {
            // =========================================================================
            // LEVEL 1: Picker-First View
            // =========================================================================
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
            ) {
                // 1) "Off" Radio Option Row
                item(key = "subtitle_off_row") {
                    PlayerRadioOptionRow(
                        title = "Off",
                        selected = allSubtitlesOff,
                        onClick = onTurnSubtitlesOff,
                        modifier = Modifier.testTag("subtitle_off_button")
                    )
                }

                // 2) "Embedded" section (when embedded tracks exist)
                if (uiState.subtitleTracks.isNotEmpty()) {
                    item(key = "embedded_header") {
                        PlayerSectionHeader(title = "Embedded")
                    }
                    items(
                        items = uiState.subtitleTracks,
                        key = { "embedded_${it.id}" }
                    ) { track ->
                        val cleanTrackLabel = track.name.takeIf {
                            it.isNotBlank() && !it.equals("und", ignoreCase = true)
                        } ?: PlayerTrackManager.formatTrackLanguageDisplay(track.language)
                        PlayerRadioOptionRow(
                            title = cleanTrackLabel,
                            selected = track.isSelected && activeWyzie == null,
                            onClick = { onSelectEmbeddedTrack(track) }
                        )
                    }
                }

                // 3) "Online subtitles" section
                item(key = "online_header") {
                    PlayerSectionHeader(title = "Online subtitles")
                }

                if (uiState.isSearchingOnlineSubtitles || uiState.isDownloadingSubtitle) {
                    item(key = "online_loading") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                color = AmberGold,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = if (uiState.isDownloadingSubtitle) "Loading subtitle..." else "Finding best matches...",
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 13.sp
                            )
                        }
                    }
                } else {
                    items(
                        items = curatedOnlineOptions,
                        key = { (opt, _) -> "curated_${opt.id}" }
                    ) { (option, isBestMatch) ->
                        val isSelected = activeWyzie?.id == option.id
                        val cleanLabel = formatOnlineSubtitleLabel(
                            languageName = option.languageDisplay,
                            format = option.format,
                            hearingImpaired = option.isHearingImpaired,
                            isBestMatch = isBestMatch
                        )
                        PlayerRadioOptionRow(
                            title = cleanLabel,
                            selected = isSelected,
                            onClick = { onSelectWyzieOption(option) }
                        )
                    }
                }

                // "Search online subtitles..." action row switching to Level 2
                item(key = "open_online_search_button") {
                    Surface(
                        color = Color.White.copy(alpha = 0.06f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                isSearchMode = true
                                if (uiState.wyzieLanguageGroups.isEmpty() && !uiState.isSearchingOnlineSubtitles) {
                                    onSearchCustom(
                                        searchInput,
                                        uiState.resolvedMediaQuery?.season,
                                        uiState.resolvedMediaQuery?.episode
                                    )
                                }
                            }
                            .testTag("phone_subtitle_open_search_button")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search online subtitles",
                                tint = AmberGold,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Search online subtitles...",
                                color = Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // 4) Compact inline Style & Sync footer (only when a subtitle is active)
            if (hasActiveSubtitle) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Size",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(0.85f to "S", 1.0f to "M", 1.2f to "L").forEach { (scale, label) ->
                                val selected = abs(uiState.subtitleScaleFactor - scale) < 0.06f
                                SubtitleFooterChip(
                                    label = label,
                                    selected = selected,
                                    onClick = { onSelectScaleFactor(scale) }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Sync ${String.format(Locale.US, "%+.1fs", uiState.subtitleSyncOffsetMs / 1000f)}",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SubtitleFooterChip(
                                label = "-0.5s",
                                selected = false,
                                onClick = { onAdjustSyncOffset(-500L) }
                            )
                            SubtitleFooterChip(
                                label = "Reset",
                                selected = uiState.subtitleSyncOffsetMs == 0L,
                                onClick = onResetSyncOffset
                            )
                            SubtitleFooterChip(
                                label = "+0.5s",
                                selected = false,
                                onClick = { onAdjustSyncOffset(500L) }
                            )
                        }
                    }
                }
            }
        } else {
            // =========================================================================
            // LEVEL 2: Online Search View
            // =========================================================================
            val selectedGroup = remember(uiState.wyzieLanguageGroups, uiState.selectedWyzieLanguageCode) {
                uiState.wyzieLanguageGroups.find { it.languageCode == uiState.selectedWyzieLanguageCode }
                    ?: uiState.wyzieLanguageGroups.firstOrNull()
            }

            // Compact Back row returning to Picker L1
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { isSearchMode = false }
                    .padding(horizontal = 4.dp, vertical = 6.dp)
                    .testTag("phone_subtitle_back_to_picker"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to subtitles",
                    tint = AmberGold,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Back to subtitle picker",
                    color = AmberGold,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Clean title search input (no IMDb ID box exposed)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchInput,
                    onValueChange = { searchInput = it },
                    placeholder = {
                        Text(
                            text = "Search by movie or series title...",
                            color = Color.White.copy(alpha = 0.50f),
                            fontSize = 12.5.sp
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = AmberGold,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                        focusedContainerColor = Color.White.copy(alpha = 0.05f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.05f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("wyzie_search_input")
                )

                Button(
                    onClick = {
                        onSearchCustom(
                            searchInput,
                            uiState.resolvedMediaQuery?.season,
                            uiState.resolvedMediaQuery?.episode
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AmberGold,
                        contentColor = Color.Black
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("wyzie_search_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Search", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            // Text-only language filter chips (zero flag emojis)
            if (uiState.wyzieLanguageGroups.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(
                        items = uiState.wyzieLanguageGroups,
                        key = { it.languageCode }
                    ) { group ->
                        val isSelected = group.languageCode == selectedGroup?.languageCode
                        val cleanLangName = formatOnlineSubtitleLabel(
                            languageName = group.languageDisplay,
                            format = null,
                            hearingImpaired = false,
                            isBestMatch = false
                        )
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSelectLanguage(group.languageCode) },
                            label = {
                                Text(
                                    text = cleanLangName,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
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

            // Search Results List using PlayerRadioOptionRow
            if (uiState.isSearchingOnlineSubtitles || uiState.isDownloadingSubtitle) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = AmberGold, strokeWidth = 2.5.dp)
                }
            } else if (selectedGroup != null && selectedGroup.options.isNotEmpty()) {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                ) {
                    items(
                        items = selectedGroup.options.take(12),
                        key = { "l2_${it.id}" }
                    ) { option ->
                        val isSelected = activeWyzie?.id == option.id
                        val isBest = selectedGroup.options.firstOrNull()?.id == option.id
                        val cleanTitle = formatOnlineSubtitleLabel(
                            languageName = option.languageDisplay,
                            format = option.format,
                            hearingImpaired = option.isHearingImpaired,
                            isBestMatch = isBest
                        )
                        val cleanReleaseSubtitle = option.mediaName
                            .takeIf { it.isNotBlank() }
                        PlayerRadioOptionRow(
                            title = cleanTitle,
                            subtitle = cleanReleaseSubtitle,
                            selected = isSelected,
                            onClick = { onSelectWyzieOption(option) }
                        )
                    }
                }
            } else {
                Text(
                    text = uiState.onlineSubtitleStatusMessage ?: "Search by title to load online subtitles.",
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun SubtitleFooterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) AmberGold.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) AmberGold else Color.White.copy(alpha = 0.14f)
        ),
        modifier = Modifier
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text(
                text = label,
                color = if (selected) AmberGold else Color.White.copy(alpha = 0.88f),
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            )
        }
    }
}
