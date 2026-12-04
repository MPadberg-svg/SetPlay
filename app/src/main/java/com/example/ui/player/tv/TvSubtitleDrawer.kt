package com.example.ui.player.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.remote.WyzieSubtitleOption
import com.example.player.core.PlayerTrackManager
import com.example.ui.components.TvRightSideDrawer
import com.example.ui.player.PlayerUiState
import com.example.ui.player.TrackItem
import com.example.ui.player.common.formatOnlineSubtitleLabel
import com.example.ui.theme.AmberGold
import com.example.ui.theme.Champagne
import com.example.ui.theme.PaleGold
import com.example.ui.theme.TV_MIN_BODY_SP
import com.example.ui.theme.tvFocusableAction
import com.example.ui.theme.tvFocusablePill
import java.util.Locale
import kotlin.math.abs

private data class TvQuickLanguageFilter(
    val code: String,
    val label: String
)

private val DEFAULT_TV_SUBTITLE_LANGUAGES = listOf(
    TvQuickLanguageFilter("ar", "Arabic"),
    TvQuickLanguageFilter("en", "English"),
    TvQuickLanguageFilter("fr", "French"),
    TvQuickLanguageFilter("es", "Spanish")
)

/**
 * 10-foot Android TV Picker-First Subtitle Drawer rendered inside [TvRightSideDrawer] (PH-13 Phase 5 / T-052).
 * - Pure 10-foot D-pad drawer, ZERO raw L1 text input or IMDb ID box, ZERO country flag emojis.
 * - D-pad focusable rows with clear [AmberGold] focus border and `>=16.sp` text:
 *   1) "Off" focusable radio row
 *   2) "Embedded" section (when embedded tracks exist)
 *   3) "Online Subtitles" section (activeWyzieOption + up to 6 clean curated matches via [formatOnlineSubtitleLabel],
 *      text-only D-pad language filter chips, and a "Search online" focusable action pill)
 *   4) Inline D-pad Style & Sync rows (Size S/M/L, Sync -0.5s / Reset / +0.5s) when a subtitle is active.
 */
@Composable
fun TvSubtitleDrawer(
    visible: Boolean,
    uiState: PlayerUiState,
    onDismiss: () -> Unit,
    onTurnSubtitlesOff: () -> Unit,
    onSelectEmbeddedTrack: (TrackItem) -> Unit,
    onSelectWyzieOption: (WyzieSubtitleOption) -> Unit,
    onSelectLanguage: (String) -> Unit,
    onSearchOnline: () -> Unit,
    onAdjustSyncOffset: (Long) -> Unit,
    onResetSyncOffset: () -> Unit,
    onSelectScaleFactor: (Float) -> Unit
) {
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

        val prioritizedGroups = buildList {
            val preferred = uiState.wyzieLanguageGroups.firstOrNull {
                it.languageCode.equals(uiState.selectedWyzieLanguageCode, ignoreCase = true)
            }
            if (preferred != null) add(preferred)
            uiState.wyzieLanguageGroups.forEach { grp ->
                if (!grp.languageCode.equals(preferred?.languageCode, ignoreCase = true)) {
                    add(grp)
                }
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

    val languagePills = remember(uiState.wyzieLanguageGroups) {
        if (uiState.wyzieLanguageGroups.isNotEmpty()) {
            uiState.wyzieLanguageGroups.map { grp ->
                TvQuickLanguageFilter(
                    code = grp.languageCode,
                    label = formatOnlineSubtitleLabel(
                        languageName = grp.languageDisplay,
                        format = null,
                        hearingImpaired = false,
                        isBestMatch = false
                    )
                )
            }
        } else {
            DEFAULT_TV_SUBTITLE_LANGUAGES
        }
    }

    TvRightSideDrawer(
        visible = visible,
        title = "Subtitles",
        subtitle = uiState.resolvedMediaQuery?.cleanTitle ?: uiState.currentStream?.name.orEmpty(),
        onDismiss = onDismiss
    ) {
        // 1) "Off" focusable radio row
        TvSubtitleRadioRow(
            label = "Off",
            selected = allSubtitlesOff,
            onClick = onTurnSubtitlesOff,
            modifier = Modifier.testTag("tv_subtitle_off_row")
        )

        // 2) "Embedded" section
        if (uiState.subtitleTracks.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Embedded",
                color = PaleGold,
                fontSize = TV_MIN_BODY_SP.sp,
                fontWeight = FontWeight.Bold
            )
            uiState.subtitleTracks.forEach { track ->
                val cleanTrackLabel = track.name.takeIf {
                    it.isNotBlank() && !it.equals("und", ignoreCase = true)
                } ?: PlayerTrackManager.formatTrackLanguageDisplay(track.language)
                TvSubtitleRadioRow(
                    label = cleanTrackLabel,
                    selected = track.isSelected && activeWyzie == null,
                    onClick = { onSelectEmbeddedTrack(track) }
                )
            }
        }

        // 3) "Online Subtitles" section
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Online Subtitles",
                color = PaleGold,
                fontSize = TV_MIN_BODY_SP.sp,
                fontWeight = FontWeight.Bold
            )

            Surface(
                color = Color(0xFF17273C),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.55f)),
                modifier = Modifier
                    .tvFocusablePill(
                        accentColor = AmberGold,
                        shape = RoundedCornerShape(10.dp),
                        onClick = onSearchOnline
                    )
                    .testTag("tv_subtitle_search_online_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search online",
                        tint = AmberGold,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Search online",
                        color = Champagne,
                        fontSize = TV_MIN_BODY_SP.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Text-only D-pad language filter chips (zero flag emojis)
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(
                items = languagePills,
                key = { it.code }
            ) { lang ->
                val isSelected = lang.code.equals(uiState.selectedWyzieLanguageCode, ignoreCase = true)
                Surface(
                    color = if (isSelected) AmberGold.copy(alpha = 0.24f) else Color(0xFF121F31),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) AmberGold else Color.White.copy(alpha = 0.14f)
                    ),
                    modifier = Modifier.tvFocusablePill(
                        accentColor = AmberGold,
                        shape = RoundedCornerShape(10.dp),
                        onClick = { onSelectLanguage(lang.code) }
                    )
                ) {
                    Text(
                        text = lang.label,
                        color = if (isSelected) AmberGold else Champagne,
                        fontSize = TV_MIN_BODY_SP.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }

        if (uiState.isSearchingOnlineSubtitles || uiState.isDownloadingSubtitle) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator(
                    color = AmberGold,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = if (uiState.isDownloadingSubtitle) "Loading subtitle..." else "Finding best matches...",
                    color = Champagne,
                    fontSize = TV_MIN_BODY_SP.sp
                )
            }
        } else if (curatedOnlineOptions.isNotEmpty()) {
            curatedOnlineOptions.forEach { (option, isBestMatch) ->
                val isSelected = activeWyzie?.id == option.id
                val cleanLabel = formatOnlineSubtitleLabel(
                    languageName = option.languageDisplay,
                    format = option.format,
                    hearingImpaired = option.isHearingImpaired,
                    isBestMatch = isBestMatch
                )
                TvSubtitleRadioRow(
                    label = cleanLabel,
                    selected = isSelected,
                    onClick = { onSelectWyzieOption(option) }
                )
            }
        } else {
            Text(
                text = uiState.onlineSubtitleStatusMessage ?: "Press 'Search online' to fetch matching subtitles.",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = TV_MIN_BODY_SP.sp
            )
        }

        // 4) Inline D-pad Style & Sync rows when a subtitle is active
        if (hasActiveSubtitle) {
            HorizontalDivider(
                color = Color.White.copy(alpha = 0.12f),
                modifier = Modifier.padding(vertical = 4.dp)
            )
            Text(
                text = "Subtitle Size",
                color = PaleGold,
                fontSize = TV_MIN_BODY_SP.sp,
                fontWeight = FontWeight.Bold
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf(0.85f to "S", 1.0f to "M", 1.2f to "L").forEach { (scale, label) ->
                    val selected = abs(uiState.subtitleScaleFactor - scale) < 0.06f
                    TvSubtitleCompactActionPill(
                        label = label,
                        selected = selected,
                        onClick = { onSelectScaleFactor(scale) }
                    )
                }
            }

            Text(
                text = "Sync (${String.format(Locale.US, "%+.1fs", uiState.subtitleSyncOffsetMs / 1000f)})",
                color = PaleGold,
                fontSize = TV_MIN_BODY_SP.sp,
                fontWeight = FontWeight.Bold
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                TvSubtitleCompactActionPill(
                    label = "-0.5s",
                    selected = false,
                    onClick = { onAdjustSyncOffset(-500L) }
                )
                TvSubtitleCompactActionPill(
                    label = "Reset",
                    selected = uiState.subtitleSyncOffsetMs == 0L,
                    onClick = onResetSyncOffset
                )
                TvSubtitleCompactActionPill(
                    label = "+0.5s",
                    selected = false,
                    onClick = { onAdjustSyncOffset(500L) }
                )
            }
        }
    }
}

@Composable
private fun TvSubtitleRadioRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) AmberGold.copy(alpha = 0.22f) else Color(0xFF101C2D),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) AmberGold else Color.White.copy(alpha = 0.12f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .tvFocusableAction(
                accentColor = AmberGold,
                shape = RoundedCornerShape(12.dp),
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (selected) Icons.Default.RadioButtonChecked else Icons.Default.RadioButtonUnchecked,
                contentDescription = if (selected) "Selected" else "Not selected",
                tint = if (selected) AmberGold else Color.White.copy(alpha = 0.60f),
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                color = if (selected) AmberGold else Champagne,
                fontSize = TV_MIN_BODY_SP.sp,
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun TvSubtitleCompactActionPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) AmberGold.copy(alpha = 0.24f) else Color(0xFF132236),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) AmberGold else Color.White.copy(alpha = 0.14f)
        ),
        modifier = Modifier.tvFocusablePill(
            accentColor = AmberGold,
            shape = RoundedCornerShape(10.dp),
            onClick = onClick
        )
    ) {
        Text(
            text = label,
            color = if (selected) AmberGold else Champagne,
            fontSize = TV_MIN_BODY_SP.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}
