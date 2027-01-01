package com.example.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.repository.FootballMatch
import com.example.data.repository.FootballRepository
import com.example.data.repository.LiveScoreSyncState
import com.example.data.repository.MatchDayTab
import com.example.data.repository.SeasonTimeMode
import com.example.data.repository.UserCountryZone
import com.example.ui.theme.KickoffCanopyElevated
import com.example.ui.theme.KickoffEmeraldBorder
import com.example.ui.theme.KickoffFloodlightVolt
import com.example.ui.theme.KickoffFloodlightWhite
import com.example.ui.theme.KickoffGlassWell
import com.example.ui.theme.KickoffLiveCrimson
import com.example.ui.theme.KickoffMistSilver
import com.example.ui.theme.KickoffPitchBlack
import com.example.ui.theme.KickoffPitchEmerald
import com.example.ui.theme.KickoffStadiumForest
import com.example.ui.theme.KickoffTrophyGold
import com.example.ui.theme.KickoffTurfSurface
import com.example.ui.theme.TabularNumeralTextStyle
import com.example.ui.theme.tvFocusableControl
import java.util.Locale

internal data class TvBroadcasterOption(
    val displayLabel: String,
    val lookupChannelName: String,
    val isPrimary: Boolean,
    val providerTag: String
)

internal data class TvResolvedBroadcasters(
    val options: List<TvBroadcasterOption>
) {
    val primary: TvBroadcasterOption? get() = options.firstOrNull()
    val additionalCount: Int get() = (options.size - 1).coerceAtLeast(0)
    val hasPlayableBroadcaster: Boolean get() = options.isNotEmpty()
}

private val TV_NON_CHANNEL_PLACEHOLDERS = setOf(
    "tv tba",
    "tba",
    "tbd",
    "n/a",
    "na",
    "none",
    "unknown",
    "live broadcast",
    "broadcast",
    "live tv",
    "local tv",
    "mena tv",
    "check local listings",
    "no broadcast",
    "not listed"
)

private val TV_GENERIC_PROVIDER_ONLY_NAMES = setOf(
    "bein",
    "bein sports",
    "bein sport",
    "ssc",
    "ssc sports",
    "ad sports",
    "abu dhabi sports",
    "canal+",
    "canal plus",
    "sky sports",
    "tnt sports",
    "dazn",
    "espn",
    "mbc",
    "al kass",
    "alkass",
    "on time sports",
    "ontime sports",
    "shahid",
    "shahid vip"
)

private val TV_WHITESPACE_COLLAPSE = Regex("""\s+""")

internal fun isGenericProviderOrPlaceholderChannel(cleanedLabel: String): Boolean =
    isGenericOrPlaceholderBroadcaster(cleanedLabel)

/**
 * Android TV broadcaster-option resolver delegating directly to the single shared
 * [resolveKickoffBroadcasterOptions] policy used across PHONE, TV, Match Center, and Pinned Rail.
 * Preserves [TvBroadcasterOption] / [TvResolvedBroadcasters] contracts for backwards compatibility.
 */
internal fun resolveTvBroadcasterOptions(match: FootballMatch): TvResolvedBroadcasters {
    val shared = resolveKickoffBroadcasterOptions(match)
    return TvResolvedBroadcasters(
        options = shared.options.map { option ->
            TvBroadcasterOption(
                displayLabel = option.displayLabel,
                lookupChannelName = option.lookupChannelName,
                isPrimary = option.isPrimary,
                providerTag = option.providerTag
            )
        }
    )
}

/**
 * Adaptive TV fixture grid column count based on actual available width and font scale.
 * Prefers two balanced columns when living-room space permits; falls back to one column
 * on narrow viewports or large accessibility font scales to prevent clipping.
 */
internal fun resolveTvKickoffColumnCount(availableWidthDp: Dp, fontScale: Float): Int {
    return when {
        availableWidthDp >= 860.dp && fontScale <= 1.75f -> 2
        availableWidthDp >= 700.dp && fontScale <= 1.35f -> 2
        else -> 1
    }
}

internal sealed class TvFocusRestorationTarget {
    data class Match(val matchId: String) : TvFocusRestorationTarget()
    data class TournamentHeader(val tournamentId: String) : TvFocusRestorationTarget()
    data class SelectedDate(val day: MatchDayTab) : TvFocusRestorationTarget()
}

/**
 * Pure, deterministic TV focus-restoration target resolver:
 * 1. Exact surviving `preferredMatchId`
 * 2. Nearest surviving fixture in the same tournament (or nearest index in `visibleMatches`)
 * 3. Surviving `preferredTournamentId` header (or first visible competition header) — League mode only
 * 4. Currently selected date tab in `TvSevenDayDateStrip`
 *
 * When [sortByKickoffTime] is `true`, fixtures render in a flat chronological grid without
 * tournament headers, so collapsed tournament IDs do not hide fixtures and `TournamentHeader`
 * targets are never returned.
 */
internal fun resolveTvFocusRestorationTarget(
    preferredMatchId: String?,
    preferredTournamentId: String?,
    lastKnownMatchIndex: Int,
    visibleMatches: List<FootballMatch>,
    visibleSectionTournamentIds: List<String>,
    collapsedTournamentIds: Set<String>,
    selectedDay: MatchDayTab,
    sortByKickoffTime: Boolean = false
): TvFocusRestorationTarget {
    val effectiveCollapsed = if (sortByKickoffTime) emptySet() else collapsedTournamentIds
    val focusableMatches = visibleMatches.filterNot { it.tournamentId in effectiveCollapsed }
    if (preferredMatchId != null && focusableMatches.any { it.matchId == preferredMatchId }) {
        return TvFocusRestorationTarget.Match(preferredMatchId)
    }
    if (preferredTournamentId != null) {
        val sameTournamentSurvivor = focusableMatches.firstOrNull { it.tournamentId == preferredTournamentId }
        if (sameTournamentSurvivor != null) {
            return TvFocusRestorationTarget.Match(sameTournamentSurvivor.matchId)
        }
    }
    if (focusableMatches.isNotEmpty()) {
        val safeIdx = lastKnownMatchIndex.coerceIn(0, focusableMatches.lastIndex)
        return TvFocusRestorationTarget.Match(focusableMatches[safeIdx].matchId)
    }
    if (!sortByKickoffTime) {
        if (preferredTournamentId != null && preferredTournamentId in visibleSectionTournamentIds) {
            return TvFocusRestorationTarget.TournamentHeader(preferredTournamentId)
        }
        if (visibleSectionTournamentIds.isNotEmpty()) {
            return TvFocusRestorationTarget.TournamentHeader(visibleSectionTournamentIds.first())
        }
    }
    return TvFocusRestorationTarget.SelectedDate(selectedDay)
}

/**
 * Computes the LazyColumn item index corresponding to a [TvFocusRestorationTarget] so TV focus
 * restoration can bring off-screen fixtures or competition headers into composition before
 * requesting focus. Returns `-1` for non-list targets (such as the date strip) or missing items.
 */
internal fun resolveTvLazyColumnTargetIndex(
    target: TvFocusRestorationTarget,
    sortByKickoffTime: Boolean,
    sortedVisibleMatches: List<FootballMatch>,
    chronologicalSections: List<ChronologicalTournamentSection>,
    collapsedTournamentIds: Set<String>,
    columnCount: Int
): Int {
    val safeCols = columnCount.coerceAtLeast(1)
    return when (target) {
        is TvFocusRestorationTarget.SelectedDate -> -1
        is TvFocusRestorationTarget.Match -> {
            if (sortByKickoffTime) {
                val matchIdx = sortedVisibleMatches.indexOfFirst { it.matchId == target.matchId }
                if (matchIdx >= 0) matchIdx / safeCols else -1
            } else {
                var itemCursor = 0
                for (section in chronologicalSections) {
                    itemCursor += 1 // competition header item
                    if (section.tournamentId !in collapsedTournamentIds) {
                        val matchIdx = section.matches.indexOfFirst { it.matchId == target.matchId }
                        if (matchIdx >= 0) {
                            return itemCursor + (matchIdx / safeCols)
                        }
                        itemCursor += (section.matches.size + safeCols - 1) / safeCols
                    }
                }
                -1
            }
        }
        is TvFocusRestorationTarget.TournamentHeader -> {
            if (sortByKickoffTime) {
                -1
            } else {
                var itemCursor = 0
                for (section in chronologicalSections) {
                    if (section.tournamentId == target.tournamentId) {
                        return itemCursor
                    }
                    itemCursor += 1
                    if (section.tournamentId !in collapsedTournamentIds) {
                        itemCursor += (section.matches.size + safeCols - 1) / safeCols
                    }
                }
                -1
            }
        }
    }
}

/**
 * Restrained cinematic near-black emerald TV utility header for KickOff.
 * Isolated from PHONE `KickOffArenaHeaderCard` while preserving all existing TV testTags,
 * flexible min-height sizing for large font scales, and predictable D-pad traversal.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TvKickoffUtilityHeader(
    selectedCountryZone: UserCountryZone,
    manualTimeOffsetMinutes: Int,
    selectedMatchDay: MatchDayTab,
    selectedTournamentFilter: String,
    activeDayMatches: List<FootballMatch>,
    totalVisibleMatchesCount: Int,
    favoriteTeamsCount: Int,
    liveMatchesCount: Int,
    isLoadingMatches: Boolean,
    liveScoreSyncState: LiveScoreSyncState,
    sortByKickoffTime: Boolean,
    onToggleSortMode: () -> Unit,
    onToggleLiveFilter: () -> Unit,
    onOpenCountryZoneModal: () -> Unit,
    onOpenCompetitionsSelectorModal: () -> Unit,
    onRefreshMatches: () -> Unit
) {
    val isLiveFilterActive = selectedTournamentFilter == "LIVE"
    val headerReferenceEpochMs = remember(activeDayMatches, selectedMatchDay) {
        activeDayMatches.firstOrNull { it.kickoffEpochMs > 0L }?.kickoffEpochMs
            ?: (System.currentTimeMillis() + selectedMatchDay.dayOffset * 86_400_000L)
    }
    val utcBadge = remember(selectedCountryZone, manualTimeOffsetMinutes, headerReferenceEpochMs) {
        selectedCountryZone.getUtcOffsetBadge(
            epochMs = headerReferenceEpochMs,
            manualOffsetMinutes = manualTimeOffsetMinutes
        )
    }
    val activeTournamentCatalogItem = remember(selectedTournamentFilter) {
        FootballRepository.ALL_TOURNAMENTS.firstOrNull { it.tournamentId == selectedTournamentFilter }
    }
    val compAccent = if (activeTournamentCatalogItem != null) {
        resolveCompetitionAccentColor(activeTournamentCatalogItem.tournamentId)
    } else {
        KickoffPitchEmerald
    }
    val fontScale = LocalDensity.current.fontScale

    Surface(
        color = KickoffTurfSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = 0.9.dp,
            color = if (liveMatchesCount > 0 && selectedMatchDay == MatchDayTab.TODAY) {
                KickoffLiveCrimson.copy(alpha = 0.36f)
            } else {
                KickoffEmeraldBorder
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .testTag("match_center_hero_card")
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            KickoffTurfSurface,
                            KickoffCanopyElevated.copy(alpha = 0.86f),
                            KickoffTurfSurface
                        )
                    )
                )
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            val useWrapLayout = maxWidth < 760.dp || fontScale >= 1.45f
            val controlCorner = RoundedCornerShape(11.dp)

            val renderCompetitionTrigger: @Composable (Modifier) -> Unit = { mod ->
                Surface(
                    color = KickoffCanopyElevated,
                    shape = controlCorner,
                    border = BorderStroke(
                        0.9.dp,
                        if (selectedTournamentFilter != "ALL") compAccent else KickoffEmeraldBorder
                    ),
                    modifier = mod
                        .heightIn(min = 48.dp)
                        .clip(controlCorner)
                        .tvFocusableControl(
                            accentColor = KickoffPitchEmerald,
                            shape = controlCorner,
                            onClick = onOpenCompetitionsSelectorModal
                        )
                        .testTag("kickoff_competitions_selector_btn")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            when {
                                activeTournamentCatalogItem != null -> {
                                    TournamentLogoMedallion(
                                        tournamentId = activeTournamentCatalogItem.tournamentId,
                                        tournamentName = activeTournamentCatalogItem.name,
                                        isSelected = true,
                                        accentColor = compAccent,
                                        sizeDp = 22
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${activeTournamentCatalogItem.name} ($totalVisibleMatchesCount)",
                                        color = KickoffFloodlightWhite,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                selectedTournamentFilter == "MY_TEAMS" -> {
                                    Text(
                                        text = "★ My Teams ($favoriteTeamsCount)",
                                        color = KickoffTrophyGold,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                else -> {
                                    KickoffLeagueShieldSelectorIcon(
                                        modifier = Modifier.size(16.dp),
                                        tint = KickoffPitchEmerald
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "All Competitions ($totalVisibleMatchesCount)",
                                        color = KickoffFloodlightWhite,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Default.ExpandMore,
                            contentDescription = "Select Competition",
                            tint = KickoffPitchEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            val renderUtilityControls: @Composable () -> Unit = {
                if (liveMatchesCount > 0 || isLiveFilterActive) {
                    Surface(
                        color = if (isLiveFilterActive) KickoffLiveCrimson else KickoffLiveCrimson.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(0.9.dp, KickoffLiveCrimson),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(50))
                            .tvFocusableControl(
                                accentColor = KickoffPitchEmerald,
                                shape = RoundedCornerShape(50),
                                onClick = onToggleLiveFilter
                            )
                            .testTag("kickoff_live_filter_btn")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            KickoffLiveBroadcastBeaconIcon(
                                modifier = Modifier.size(11.dp),
                                color = if (isLiveFilterActive) KickoffFloodlightWhite else KickoffLiveCrimson
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "$liveMatchesCount LIVE",
                                color = KickoffFloodlightWhite,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                style = TabularNumeralTextStyle,
                                maxLines = 1
                            )
                        }
                    }
                }

                Surface(
                    color = if (sortByKickoffTime) KickoffStadiumForest else KickoffGlassWell.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(
                        0.9.dp,
                        if (sortByKickoffTime) KickoffPitchEmerald else KickoffEmeraldBorder
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(50))
                        .tvFocusableControl(
                            accentColor = KickoffPitchEmerald,
                            shape = RoundedCornerShape(50),
                            onClick = onToggleSortMode
                        )
                        .testTag("kickoff_sort_mode_btn")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = if (sortByKickoffTime) "⏱ Time" else "≡ League",
                            color = if (sortByKickoffTime) KickoffFloodlightVolt else KickoffFloodlightWhite,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }

                Surface(
                    color = KickoffTurfSurface.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(0.8.dp, KickoffEmeraldBorder),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(50))
                        .tvFocusableControl(
                            accentColor = KickoffPitchEmerald,
                            shape = RoundedCornerShape(50),
                            onClick = onOpenCountryZoneModal
                        )
                        .testTag("customize_teams_tournaments_btn")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "${selectedCountryZone.flagEmoji} $utcBadge",
                            color = KickoffMistSilver,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(KickoffGlassWell)
                        .border(0.9.dp, KickoffEmeraldBorder, CircleShape)
                        .tvFocusableControl(
                            accentColor = KickoffPitchEmerald,
                            shape = CircleShape,
                            onClick = onRefreshMatches
                        )
                        .testTag("refresh_matches_btn")
                ) {
                    if (isLoadingMatches || liveScoreSyncState.isSyncingDelta) {
                        CircularProgressIndicator(
                            color = KickoffPitchEmerald,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh Matches",
                            tint = KickoffFloodlightWhite,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (useWrapLayout) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    renderCompetitionTrigger(Modifier.fillMaxWidth())
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        renderUtilityControls()
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    renderCompetitionTrigger(
                        Modifier
                            .weight(1f)
                            .widthIn(min = 180.dp, max = 340.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        renderUtilityControls()
                    }
                }
            }
        }
    }
}
