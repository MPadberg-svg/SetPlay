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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.remote.WyzieSubtitleOption
import com.example.data.remote.WyzieSubtitleService
import com.example.player.core.PlayerTrackManager
import com.example.player.core.SubtitleAppearancePreset
import com.example.ui.player.PlayerUiState
import com.example.ui.player.TrackItem
import com.example.ui.player.common.PlayerRadioOptionRow
import com.example.ui.player.common.PlayerSectionHeader
import com.example.ui.player.common.formatOnlineSubtitleLabel
import com.example.ui.theme.AmberGold
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val SUBTITLE_SCALE_STEP = 0.15f

private fun formatOnlineSubtitleMeta(option: WyzieSubtitleOption): String? {
    val parts = buildList {
        if (option.season != null && option.episode != null) {
            add(String.format(Locale.US, "S%02dE%02d", option.season, option.episode))
        }
        val provider = option.source.trim()
        if (provider.isNotEmpty()) {
            add(provider)
        }
        val release = option.mediaName.trim()
        if (release.isNotEmpty()) {
            add(release)
        }
        if (option.isHearingImpaired) {
            add("SDH")
        }
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

private fun stepSubtitleScale(current: Float, delta: Float): Float {
    val stepped = ((current + delta) * 100f).roundToInt() / 100f
    return stepped.coerceIn(
        PlayerTrackManager.MIN_SUBTITLE_SCALE,
        PlayerTrackManager.MAX_SUBTITLE_SCALE
    )
}

/**
 * Picker-First Phone Subtitle Panel rendered directly inside [PhonePanelHost] (`PhonePanel.SUBTITLES`).
 * - Level 1 (Picker-First default view — NO search form, NO IMDb ID field, NO country flag emojis):
 *   1) "Off" [PlayerRadioOptionRow]
 *   2) "Embedded" section (when `uiState.subtitleTracks.isNotEmpty()`)
 *   3) "Online subtitles" section (activeWyzieOption + up to 6 unique clean curated matches formatted via [formatOnlineSubtitleLabel], plus "Search online subtitles..." action row)
 *   4) Scrollable Style & Sync footer item (inside LazyColumn so landscape never squeezes L1): fine `- / % / +` text size stepper (`75%`–`175%`) and sync nudge (`-0.5s` / `Reset` / `+0.5s`).
 * - Level 2 (Online Search view when `isSearchMode == true`):
 *   - Fully scrollable LazyColumn with `imePadding()` so portrait/landscape keyboards never clip the search bar.
 *   - Compact Back row, 1-line Auto-search summary, clean pre-filled title input with clear (`×`) button & IME Search action, inline Season/Episode steppers for series, text-only language filter chips, and rich metadata result rows.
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
    onSelectAppearancePreset: (SubtitleAppearancePreset) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var isSearchMode by remember { mutableStateOf(false) }
    val isSeries = uiState.currentStream?.streamType.equals("series", ignoreCase = true)
    val cleanedFallbackTitle = remember(uiState.resolvedMediaQuery?.cleanTitle, uiState.currentStream?.name) {
        uiState.resolvedMediaQuery?.cleanTitle?.takeIf { it.isNotBlank() }
            ?: WyzieSubtitleService.extractMediaHints(uiState.currentStream?.name.orEmpty()).cleanTitle
    }
    var searchInput by remember(cleanedFallbackTitle) {
        mutableStateOf(cleanedFallbackTitle)
    }
    var selectedSeason by remember(uiState.resolvedMediaQuery?.season, uiState.currentStream?.id) {
        mutableStateOf((uiState.resolvedMediaQuery?.season ?: 1).coerceAtLeast(1))
    }
    var selectedEpisode by remember(uiState.resolvedMediaQuery?.episode, uiState.currentStream?.id) {
        mutableStateOf((uiState.resolvedMediaQuery?.episode ?: 1).coerceAtLeast(1))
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

    val triggerManualSearch = {
        onSearchCustom(
            searchInput,
            if (isSeries) selectedSeason else null,
            if (isSeries) selectedEpisode else null
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .testTag("phone_subtitle_panel")
    ) {
        if (!isSearchMode) {
            // =========================================================================
            // LEVEL 1: Picker-First View (Style & Sync lives inside LazyColumn so
            // Online Subtitles is never squeezed to a sliver in landscape)
            // =========================================================================
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
                modifier = Modifier.fillMaxWidth()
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
                            subtitle = formatOnlineSubtitleMeta(option),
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
                                    triggerManualSearch()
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

                // 4) Scrollable Style & Sync footer item (only when a subtitle is active)
                if (hasActiveSubtitle) {
                    item(key = "subtitle_style_sync_footer") {
                        Spacer(modifier = Modifier.height(4.dp))
                        HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                        Spacer(modifier = Modifier.height(6.dp))
                        val scalePercent = (uiState.subtitleScaleFactor * 100f).roundToInt()
                        val isDefaultScale = abs(uiState.subtitleScaleFactor - PlayerTrackManager.DEFAULT_SUBTITLE_SCALE) < 0.02f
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
                                    SubtitleFooterChip(
                                        label = "−",
                                        selected = false,
                                        onClick = {
                                            onSelectScaleFactor(stepSubtitleScale(uiState.subtitleScaleFactor, -SUBTITLE_SCALE_STEP))
                                        },
                                        modifier = Modifier.testTag("subtitle_size_decrease")
                                    )
                                    SubtitleFooterChip(
                                        label = "$scalePercent%",
                                        selected = isDefaultScale,
                                        onClick = { onSelectScaleFactor(PlayerTrackManager.DEFAULT_SUBTITLE_SCALE) },
                                        modifier = Modifier.testTag("subtitle_size_value")
                                    )
                                    SubtitleFooterChip(
                                        label = "+",
                                        selected = false,
                                        onClick = {
                                            onSelectScaleFactor(stepSubtitleScale(uiState.subtitleScaleFactor, SUBTITLE_SCALE_STEP))
                                        },
                                        modifier = Modifier.testTag("subtitle_size_increase")
                                    )
                                }
                            }

                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("subtitle_preset_row")
                            ) {
                                Text(
                                    text = "Style",
                                    color = Color.White.copy(alpha = 0.72f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SubtitleAppearancePreset.entries.forEach { preset ->
                                        SubtitleFooterChip(
                                            label = preset.label,
                                            selected = uiState.subtitleAppearancePreset == preset,
                                            onClick = { onSelectAppearancePreset(preset) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("subtitle_preset_${preset.id}")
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
                }
            }
        } else {
            // =========================================================================
            // LEVEL 2: Scrollable Online Search View (IME-safe in portrait & landscape)
            // =========================================================================
            val selectedGroup = remember(uiState.wyzieLanguageGroups, uiState.selectedWyzieLanguageCode) {
                uiState.wyzieLanguageGroups.find { it.languageCode == uiState.selectedWyzieLanguageCode }
                    ?: uiState.wyzieLanguageGroups.firstOrNull()
            }
            val autoSummary = remember(cleanedFallbackTitle, isSeries, uiState.resolvedMediaQuery) {
                val resolved = uiState.resolvedMediaQuery
                val s = resolved?.season
                val e = resolved?.episode
                if (isSeries && s != null && e != null) {
                    String.format(Locale.US, "Auto: %s · S%02dE%02d", cleanedFallbackTitle, s, e)
                } else {
                    "Auto: $cleanedFallbackTitle"
                }
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                // Compact Back row returning to Picker L1
                item(key = "l2_back_row") {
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
                }

                // Compact 1-line Auto-search summary
                item(key = "l2_auto_summary") {
                    Text(
                        text = autoSummary,
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp)
                    )
                }

                // Clean compact title search input with Clear button + fixed-height Search button
                item(key = "l2_search_bar") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = Color.White.copy(alpha = 0.06f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (searchInput.isEmpty()) {
                                        Text(
                                            text = "Movie or series title...",
                                            color = Color.White.copy(alpha = 0.48f),
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    BasicTextField(
                                        value = searchInput,
                                        onValueChange = { searchInput = it },
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        cursorBrush = SolidColor(AmberGold),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = { triggerManualSearch() }),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("wyzie_search_input")
                                    )
                                }
                                if (searchInput.isNotEmpty()) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { searchInput = "" }
                                            .testTag("wyzie_search_clear_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Clear search",
                                            tint = Color.White.copy(alpha = 0.72f),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = triggerManualSearch,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AmberGold,
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(46.dp)
                                .testTag("wyzie_search_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Search",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                // Inline Season & Episode steppers for Series
                if (isSeries) {
                    item(key = "l2_series_steppers") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SeriesNumberStepper(
                                label = "Season",
                                value = selectedSeason,
                                onDecrement = { selectedSeason = (selectedSeason - 1).coerceAtLeast(1) },
                                onIncrement = { selectedSeason = (selectedSeason + 1).coerceAtMost(99) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("subtitle_season_stepper")
                            )
                            SeriesNumberStepper(
                                label = "Episode",
                                value = selectedEpisode,
                                onDecrement = { selectedEpisode = (selectedEpisode - 1).coerceAtLeast(1) },
                                onIncrement = { selectedEpisode = (selectedEpisode + 1).coerceAtMost(999) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("subtitle_episode_stepper")
                            )
                        }
                    }
                }

                // Text-only language filter chips (zero flag emojis)
                if (uiState.wyzieLanguageGroups.isNotEmpty()) {
                    item(key = "l2_language_chips") {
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
                }

                // Search Results List using PlayerRadioOptionRow with enriched secondary metadata
                if (uiState.isSearchingOnlineSubtitles || uiState.isDownloadingSubtitle) {
                    item(key = "l2_loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = AmberGold, strokeWidth = 2.5.dp)
                        }
                    }
                } else if (selectedGroup != null && selectedGroup.options.isNotEmpty()) {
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
                        PlayerRadioOptionRow(
                            title = cleanTitle,
                            subtitle = formatOnlineSubtitleMeta(option),
                            selected = isSelected,
                            onClick = { onSelectWyzieOption(option) }
                        )
                    }
                } else {
                    item(key = "l2_empty") {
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
    }
}

@Composable
private fun SeriesNumberStepper(
    label: String,
    value: Int,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color.White.copy(alpha = 0.05f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SubtitleFooterChip(label = "−", selected = false, onClick = onDecrement)
                Text(
                    text = value.toString(),
                    color = AmberGold,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                SubtitleFooterChip(label = "+", selected = false, onClick = onIncrement)
            }
        }
    }
}

@Composable
private fun SubtitleFooterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) AmberGold.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) AmberGold else Color.White.copy(alpha = 0.14f)
        ),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 34.dp)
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
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
