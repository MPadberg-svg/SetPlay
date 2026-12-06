package com.example.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.example.data.model.TournamentPreferenceEntity
import com.example.data.repository.CompetitionCategory
import com.example.data.repository.FootballMatch
import com.example.data.repository.FootballRepository
import com.example.data.repository.MatchDayTab
import com.example.data.repository.MatchStatus
import com.example.data.repository.TournamentCatalogItem
import com.example.ui.components.SetPlaySearchBar
import com.example.ui.theme.KickoffCanopyElevated
import com.example.ui.theme.KickoffEmeraldBorder
import com.example.ui.theme.KickoffFloodlightVolt
import com.example.ui.theme.KickoffFloodlightWhite
import com.example.ui.theme.KickoffGlassWell
import com.example.ui.theme.KickoffLiveCrimson
import com.example.ui.theme.KickoffMistSilver
import com.example.ui.theme.KickoffPitchBlack
import com.example.ui.theme.KickoffPitchEmerald
import com.example.ui.theme.KickoffRowDivider
import com.example.ui.theme.KickoffSlateMuted
import com.example.ui.theme.KickoffTrophyGold
import com.example.ui.theme.KickoffTurfSurface
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.TabularNumeralTextStyle
import java.time.ZoneId
import java.util.Locale

/**
 * Directional state for the magnetic Today return pill overlaid on [KickoffAnchoredMatchDaysRail]:
 * - [NONE]: Currently viewing [MatchDayTab.TODAY] (no return pill needed).
 * - [RIGHT]: Viewing [MatchDayTab.YESTERDAY] (Today lies to the right -> `"Today →"`).
 * - [LEFT]: Viewing [MatchDayTab.TOMORROW] or any future day (`DAY_PLUS_2`..`DAY_PLUS_6`) (Today lies to the left -> `"← Today"`).
 */
enum class TodayReturnDirection {
    NONE,
    LEFT,
    RIGHT
}

/**
 * Pure helper resolving which edge of the multi-day rail should display the directional magnetic
 * Today pill with zero layout shift.
 */
fun resolveTodayReturnDirection(selectedDay: MatchDayTab): TodayReturnDirection {
    return when {
        selectedDay == MatchDayTab.TODAY -> TodayReturnDirection.NONE
        selectedDay.dayOffset < 0 -> TodayReturnDirection.RIGHT
        else -> TodayReturnDirection.LEFT
    }
}

/**
 * Pure case-insensitive search filter across home team, away team, competition title, and sanitized
 * broadcast channel label. Returns [matches] unchanged when [query] is blank.
 */
fun filterKickoffMatchesByQuery(
    matches: List<FootballMatch>,
    query: String
): List<FootballMatch> {
    val needle = query.trim()
    if (needle.isEmpty()) return matches
    return matches.filter { match ->
        val sanitizedChannel = sanitizeBroadcastChannelLabel(match.beinChannel)
        match.homeTeamName.contains(needle, ignoreCase = true) ||
            match.awayTeamName.contains(needle, ignoreCase = true) ||
            match.tournamentName.contains(needle, ignoreCase = true) ||
            sanitizedChannel.contains(needle, ignoreCase = true)
    }
}

/**
 * Pure helper mapping an authoritative live match minute (`0..90+`) onto a bounded `[0.05f, 1.0f]`
 * progress fraction for the `2.dp` top Live Progress Rail on **MC-1** live cards.
 */
fun computeLiveProgressFraction(minute: Int?): Float {
    val effectiveMinute = (minute ?: 1).coerceAtLeast(1)
    return (effectiveMinute.toFloat() / 90f).coerceIn(0.05f, 1.0f)
}

/**
 * TC-1 Single-Row Command Bar for Mobile KickOff:
 * Consolidates Competition Selector (`ModalBottomSheet` trigger), contextual Live filter pill,
 * 48dp inline Search toggle, and 48dp Sort toggle into a single clean 48dp row.
 * When [isSearchActive] is true, smoothly swaps into [SetPlaySearchBar] for instant fixture/team/channel filtering.
 */
@Composable
fun KickoffMobileCommandBar(
    activeCompetitionButtonLabel: String,
    activeCompetitionId: String?,
    isCompetitionFiltered: Boolean,
    isLiveFilterSelected: Boolean,
    liveMatchesCount: Int,
    selectedMatchDay: MatchDayTab,
    sortByKickoffTime: Boolean,
    isSearchActive: Boolean,
    searchQuery: String,
    onOpenCompetitionsPicker: () -> Unit,
    onToggleLiveFilter: () -> Unit,
    onToggleSearchActive: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onToggleSortMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isReducedMotion = LocalReducedMotion.current
    val pulseTransition = rememberInfiniteTransition(label = "tc1_live_pulse")
    val livePulseAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isReducedMotion) 1f else 0.32f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "tc1_live_pulse_alpha"
    )

    AnimatedContent(
        targetState = isSearchActive,
        transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
        label = "kickoff_tc1_command_bar_mode",
        modifier = modifier.fillMaxWidth()
    ) { searchMode ->
        if (searchMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SetPlaySearchBar(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    placeholder = "Search team, league, or channel...",
                    accentColor = KickoffPitchEmerald,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("kickoff_inline_search_bar")
                )

                Surface(
                    color = KickoffCanopyElevated.copy(alpha = 0.88f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.9.dp, KickoffRowDivider.copy(alpha = 0.72f)),
                    modifier = Modifier
                        .size(48.dp)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            onSearchQueryChange("")
                            onToggleSearchActive(false)
                        }
                        .testTag("kickoff_search_close_btn")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Search",
                            tint = KickoffFloodlightWhite,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // 1. Competitions Picker Trigger ([All Competitions (N) ⌄], weight 1f)
                Surface(
                    color = if (isCompetitionFiltered) {
                        KickoffPitchEmerald.copy(alpha = 0.16f)
                    } else {
                        KickoffCanopyElevated.copy(alpha = 0.85f)
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        width = if (isCompetitionFiltered) 1.1.dp else 0.85.dp,
                        color = if (isCompetitionFiltered) {
                            KickoffFloodlightVolt.copy(alpha = 0.85f)
                        } else {
                            KickoffRowDivider.copy(alpha = 0.72f)
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenCompetitionsPicker() }
                        .testTag("kickoff_competitions_selector_btn")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            if (activeCompetitionId != null) {
                                TournamentLogoMedallion(
                                    tournamentId = activeCompetitionId,
                                    tournamentName = activeCompetitionButtonLabel,
                                    accentColor = resolveCompetitionAccentColor(activeCompetitionId),
                                    sizeDp = 18
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(
                                text = activeCompetitionButtonLabel,
                                color = if (isCompetitionFiltered) KickoffFloodlightVolt else KickoffFloodlightWhite,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Choose Competition",
                            tint = if (isCompetitionFiltered) KickoffFloodlightVolt else KickoffMistSilver,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // 2. Contextual Live Filter Pill ("N Live" on TODAY or "N Live Today" on other days)
                val liveLabelText = if (selectedMatchDay == MatchDayTab.TODAY) {
                    "$liveMatchesCount Live"
                } else {
                    "$liveMatchesCount Live Today"
                }
                Surface(
                    color = when {
                        isLiveFilterSelected -> KickoffLiveCrimson
                        liveMatchesCount > 0 -> KickoffLiveCrimson.copy(alpha = 0.14f)
                        else -> KickoffCanopyElevated.copy(alpha = 0.72f)
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        width = if (isLiveFilterSelected || liveMatchesCount > 0) 1.dp else 0.8.dp,
                        color = when {
                            isLiveFilterSelected -> KickoffFloodlightWhite.copy(alpha = 0.85f)
                            liveMatchesCount > 0 -> KickoffLiveCrimson.copy(alpha = 0.68f)
                            else -> KickoffRowDivider.copy(alpha = 0.58f)
                        }
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onToggleLiveFilter() }
                        .testTag("kickoff_live_filter_btn")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isLiveFilterSelected -> KickoffFloodlightWhite
                                        liveMatchesCount > 0 -> KickoffLiveCrimson.copy(alpha = livePulseAlpha)
                                        else -> KickoffSlateMuted
                                    }
                                )
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = liveLabelText,
                            color = when {
                                isLiveFilterSelected -> KickoffFloodlightWhite
                                liveMatchesCount > 0 -> KickoffLiveCrimson
                                else -> KickoffMistSilver
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            style = TabularNumeralTextStyle,
                            maxLines = 1
                        )
                    }
                }

                // 3. 48dp Inline Search Toggle Button
                Surface(
                    color = if (searchQuery.isNotBlank()) {
                        KickoffPitchEmerald.copy(alpha = 0.18f)
                    } else {
                        KickoffCanopyElevated.copy(alpha = 0.85f)
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        width = 0.85.dp,
                        color = if (searchQuery.isNotBlank()) {
                            KickoffFloodlightVolt.copy(alpha = 0.78f)
                        } else {
                            KickoffRowDivider.copy(alpha = 0.72f)
                        }
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onToggleSearchActive(true) }
                        .testTag("kickoff_search_toggle_btn")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search Matches",
                            tint = if (searchQuery.isNotBlank()) KickoffFloodlightVolt else KickoffFloodlightWhite,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // 4. 48dp Sort Toggle Button (Priority League vs Kickoff Time)
                Surface(
                    color = if (sortByKickoffTime) {
                        KickoffPitchEmerald.copy(alpha = 0.18f)
                    } else {
                        KickoffCanopyElevated.copy(alpha = 0.85f)
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        width = 0.85.dp,
                        color = if (sortByKickoffTime) {
                            KickoffFloodlightVolt.copy(alpha = 0.78f)
                        } else {
                            KickoffRowDivider.copy(alpha = 0.72f)
                        }
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onToggleSortMode() }
                        .testTag("kickoff_sort_mode_btn")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.SwapVert,
                            contentDescription = if (sortByKickoffTime) "Sorted by Kickoff Time" else "Sorted by League Priority",
                            tint = if (sortByKickoffTime) KickoffFloodlightVolt else KickoffFloodlightWhite,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * MD-1 Anchored Multi-Day Rail with Magnetic Directional Today Pill:
 * - Displays all [MatchDayTab.ALL_NAVIGABLE_DAYS] (`YESTERDAY` through `+6 Days`) in a horizontal [LazyRow]
 *   with 5–7 compact day cells visible simultaneously on phone screens.
 * - Overlays a zero-layout-shift directional magnetic pill (`"← Today"` or `"Today →"`) on the appropriate
 *   rail edge whenever [selectedDay] != [MatchDayTab.TODAY].
 */
@Composable
fun KickoffAnchoredMatchDaysRail(
    selectedDay: MatchDayTab,
    matchCountByDay: Map<MatchDayTab, Int>,
    liveCountToday: Int,
    onSelectDay: (MatchDayTab) -> Unit,
    modifier: Modifier = Modifier,
    timeZoneId: String = ZoneId.systemDefault().id
) {
    val navigableDays = remember { MatchDayTab.ALL_NAVIGABLE_DAYS }
    val listState = rememberLazyListState()
    val returnDirection = remember(selectedDay) { resolveTodayReturnDirection(selectedDay) }

    LaunchedEffect(selectedDay) {
        val targetIdx = navigableDays.indexOf(selectedDay).coerceAtLeast(0)
        val scrollTarget = (targetIdx - 1).coerceAtLeast(0)
        listState.animateScrollToItem(scrollTarget)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag("five_day_timeline_ribbon")
    ) {
        LazyRow(
            state = listState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(
                start = if (returnDirection == TodayReturnDirection.LEFT) 84.dp else 2.dp,
                end = if (returnDirection == TodayReturnDirection.RIGHT) 84.dp else 2.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(
                items = navigableDays,
                key = { it.name },
                contentType = { "day_chip" }
            ) { tab ->
                val isSelected = tab == selectedDay
                val isToday = tab == MatchDayTab.TODAY
                val fixtureCount = matchCountByDay[tab] ?: 0
                val dayTitle = remember(tab, timeZoneId) {
                    tab.getShortDayCode(timeZoneId)
                }
                val dateSubtitle = remember(tab, timeZoneId) {
                    tab.getDynamicDateSubtitle(timeZoneId)
                }

                Surface(
                    color = when {
                        isSelected -> KickoffPitchEmerald
                        isToday -> KickoffPitchEmerald.copy(alpha = 0.14f)
                        else -> KickoffCanopyElevated.copy(alpha = 0.72f)
                    },
                    shape = RoundedCornerShape(11.dp),
                    border = BorderStroke(
                        width = if (isSelected) 1.2.dp else 0.75.dp,
                        color = when {
                            isSelected -> KickoffFloodlightVolt
                            isToday -> KickoffPitchEmerald.copy(alpha = 0.55f)
                            else -> KickoffRowDivider.copy(alpha = 0.55f)
                        }
                    ),
                    modifier = Modifier
                        .widthIn(min = 56.dp)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .clickable { onSelectDay(tab) }
                        .testTag("day_tab_${tab.name.lowercase(Locale.ROOT)}")
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            if (isToday && liveCountToday > 0) {
                                Box(
                                    modifier = Modifier
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isSelected) KickoffPitchBlack else KickoffLiveCrimson
                                        )
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                            }
                            Text(
                                text = dayTitle,
                                color = when {
                                    isSelected -> KickoffPitchBlack
                                    isToday -> KickoffFloodlightVolt
                                    else -> KickoffFloodlightWhite
                                },
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = dateSubtitle,
                                color = if (isSelected) {
                                    KickoffPitchBlack.copy(alpha = 0.82f)
                                } else {
                                    KickoffMistSilver
                                },
                                fontSize = 9.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                style = TabularNumeralTextStyle,
                                maxLines = 1
                            )
                            if (fixtureCount > 0) {
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "·$fixtureCount",
                                    color = if (isSelected) {
                                        KickoffPitchBlack.copy(alpha = 0.78f)
                                    } else {
                                        KickoffSlateMuted
                                    },
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    style = TabularNumeralTextStyle,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // Directional Magnetic Today Return Pill Overlay (zero layout shift)
        if (returnDirection != TodayReturnDirection.NONE) {
            val pillAlignment = if (returnDirection == TodayReturnDirection.LEFT) {
                Alignment.CenterStart
            } else {
                Alignment.CenterEnd
            }
            val pillText = if (returnDirection == TodayReturnDirection.LEFT) {
                "← Today"
            } else {
                "Today →"
            }

            Surface(
                color = KickoffPitchBlack.copy(alpha = 0.94f),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.1.dp, KickoffFloodlightVolt),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(pillAlignment)
                    .heightIn(min = 38.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable { onSelectDay(MatchDayTab.TODAY) }
                    .testTag("kickoff_reset_today_btn")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                ) {
                    if (liveCountToday > 0) {
                        Box(
                            modifier = Modifier
                                .size(5.5.dp)
                                .clip(CircleShape)
                                .background(KickoffLiveCrimson)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = pillText,
                        color = KickoffFloodlightVolt,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Skeleton shimmer placeholder shown while fixtures for a match day are loading,
 * preventing a premature "No Matches Found" empty state flash.
 */
@Composable
fun KickoffMatchListLoadingShimmer(
    modifier: Modifier = Modifier
) {
    val isReducedMotion = LocalReducedMotion.current
    val transition = rememberInfiniteTransition(label = "kickoff_shimmer")
    val shimmerAlpha by transition.animateFloat(
        initialValue = 0.32f,
        targetValue = if (isReducedMotion) 0.45f else 0.75f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "kickoff_shimmer_alpha"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("kickoff_loading_shimmer"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        repeat(3) { sectionIdx ->
            Surface(
                color = KickoffTurfSurface.copy(alpha = 0.85f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(0.8.dp, KickoffEmeraldBorder.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(KickoffCanopyElevated.copy(alpha = shimmerAlpha))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .width(if (sectionIdx % 2 == 0) 140.dp else 115.dp)
                                    .height(12.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(KickoffCanopyElevated.copy(alpha = shimmerAlpha))
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(24.dp)
                                .height(14.dp)
                                .clip(RoundedCornerShape(50))
                                .background(KickoffCanopyElevated.copy(alpha = shimmerAlpha))
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(thickness = 0.5.dp, color = KickoffRowDivider.copy(alpha = 0.4f))
                    Spacer(modifier = Modifier.height(12.dp))

                    repeat(2) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(14.dp)
                                    .padding(end = 12.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(KickoffCanopyElevated.copy(alpha = shimmerAlpha))
                            )
                            Box(
                                modifier = Modifier
                                    .width(56.dp)
                                    .height(24.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(KickoffGlassWell.copy(alpha = shimmerAlpha))
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(14.dp)
                                    .padding(start = 12.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(KickoffCanopyElevated.copy(alpha = shimmerAlpha))
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * TC-1 Mobile Competitions Picker (`ModalBottomSheet` for `SetPlayEdition.PHONE`):
 * Replaces the narrow 215dp side drawer on Mobile with a full-width Material 3 bottom sheet
 * featuring instant competition search, category chips, pinned & active competition rows,
 * and preserved testTags (`"kickoff_competitions_selector_modal"`, `"filter_chip_all"`,
 * `"filter_chip_my_teams"`, `"filter_chip_${tournament.tournamentId}"`, `"modify_tournaments_chip"`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KickoffCompetitionsMobileBottomSheet(
    selectedMatchDay: MatchDayTab,
    selectedFilter: String,
    activeDayMatches: List<FootballMatch>,
    favoriteTeamsCount: Int,
    tournamentPreferences: List<TournamentPreferenceEntity>,
    onSelectFilter: (String) -> Unit,
    onOpenManageLeagues: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var sheetSearchQuery by remember { mutableStateOf("") }
    var selectedCategoryFilter by remember { mutableStateOf<CompetitionCategory?>(null) }

    val prefMap = remember(tournamentPreferences) {
        tournamentPreferences.associateBy { it.tournamentId }
    }
    val matchCountByTournament = remember(activeDayMatches) {
        activeDayMatches.groupingBy { it.tournamentId }.eachCount()
    }
    val enabledCatalogTournaments = remember(prefMap, selectedCategoryFilter) {
        FootballRepository.ALL_TOURNAMENTS.filter { item ->
            val enabled = prefMap[item.tournamentId]?.isEnabled ?: true
            val categoryMatch = selectedCategoryFilter == null || item.category == selectedCategoryFilter
            enabled && categoryMatch
        }.sortedWith(
            compareBy<TournamentCatalogItem> { item ->
                !(prefMap[item.tournamentId]?.isPinned == true)
            }.thenBy { it.defaultSortOrder }
        )
    }

    val activeTodayTournaments = remember(enabledCatalogTournaments, matchCountByTournament, sheetSearchQuery) {
        val q = sheetSearchQuery.trim()
        enabledCatalogTournaments.filter { item ->
            val hasMatches = (matchCountByTournament[item.tournamentId] ?: 0) > 0
            val matchesQuery = q.isEmpty() ||
                item.name.contains(q, ignoreCase = true) ||
                item.countryOrRegion.contains(q, ignoreCase = true)
            hasMatches && matchesQuery
        }
    }
    val zeroTodayTournaments = remember(enabledCatalogTournaments, matchCountByTournament, sheetSearchQuery) {
        val q = sheetSearchQuery.trim()
        enabledCatalogTournaments.filter { item ->
            val hasNoMatches = (matchCountByTournament[item.tournamentId] ?: 0) == 0
            val matchesQuery = q.isEmpty() ||
                item.name.contains(q, ignoreCase = true) ||
                item.countryOrRegion.contains(q, ignoreCase = true)
            hasNoMatches && matchesQuery
        }
    }
    var showZeroMatchLeagues by remember(activeTodayTournaments.size, sheetSearchQuery) {
        mutableStateOf(activeTodayTournaments.isEmpty() || sheetSearchQuery.isNotBlank())
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = KickoffPitchBlack,
        contentColor = KickoffFloodlightWhite,
        scrimColor = Color.Black.copy(alpha = 0.72f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
                .testTag("kickoff_competitions_selector_modal")
        ) {
            // Header + Manage Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Competitions",
                        color = KickoffFloodlightWhite,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "${activeTodayTournaments.size} Active on ${selectedMatchDay.getDynamicTitle()}",
                        color = KickoffMistSilver,
                        fontSize = 11.sp
                    )
                }

                Surface(
                    color = KickoffCanopyElevated,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.9.dp, KickoffEmeraldBorder),
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onOpenManageLeagues() }
                        .testTag("modify_tournaments_chip")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Manage Followed Leagues",
                            tint = KickoffFloodlightVolt,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Manage",
                            color = KickoffFloodlightVolt,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Search Bar inside Bottom Sheet
            SetPlaySearchBar(
                query = sheetSearchQuery,
                onQueryChange = { sheetSearchQuery = it },
                placeholder = "Filter competitions...",
                accentColor = KickoffPitchEmerald,
                modifier = Modifier.testTag("competitions_sheet_search_bar")
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Category Filter Strip
            val categoryOptions: List<Pair<CompetitionCategory?, String>> = remember {
                listOf(
                    null to "All",
                    CompetitionCategory.EUROPEAN to "Europe",
                    CompetitionCategory.AFRICAN_ARAB to "Africa & Arab",
                    CompetitionCategory.INTERNATIONAL to "International"
                )
            }
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(
                    items = categoryOptions,
                    key = { pair -> pair.first?.name ?: "ALL" }
                ) { (cat, label) ->
                    val isCatSelected = selectedCategoryFilter == cat
                    Surface(
                        color = if (isCatSelected) KickoffPitchEmerald else KickoffCanopyElevated,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(
                            width = 0.85.dp,
                            color = if (isCatSelected) KickoffFloodlightVolt else KickoffRowDivider
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { selectedCategoryFilter = cat }
                    ) {
                        Text(
                            text = label,
                            color = if (isCatSelected) KickoffPitchBlack else KickoffFloodlightWhite,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(thickness = 0.6.dp, color = KickoffRowDivider.copy(alpha = 0.6f))
            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // 1. All Competitions Row
                item(key = "sheet_all") {
                    val isAllSelected = selectedFilter == "ALL"
                    CompetitionBottomSheetOptionRow(
                        title = "All Matches (${activeDayMatches.size})",
                        subtitle = "Show all matchday fixtures",
                        badgeCount = activeDayMatches.size,
                        isSelected = isAllSelected,
                        accentColor = KickoffPitchEmerald,
                        leadingIcon = null,
                        onClick = { onSelectFilter("ALL") },
                        modifier = Modifier.testTag("filter_chip_all")
                    )
                }

                // 2. My Favorites Row
                item(key = "sheet_my_teams") {
                    val isFavSelected = selectedFilter == "MY_TEAMS"
                    CompetitionBottomSheetOptionRow(
                        title = "★ My Teams ($favoriteTeamsCount)",
                        subtitle = if (favoriteTeamsCount == 0) "Pin clubs to filter" else "$favoriteTeamsCount followed clubs",
                        badgeCount = favoriteTeamsCount,
                        isSelected = isFavSelected,
                        accentColor = KickoffTrophyGold,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = if (isFavSelected) KickoffPitchBlack else KickoffTrophyGold,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        onClick = { onSelectFilter("MY_TEAMS") },
                        modifier = Modifier.testTag("filter_chip_my_teams")
                    )
                }

                // 3. Active Competition Rows
                items(
                    items = activeTodayTournaments,
                    key = { "active_sheet_comp_${it.tournamentId}" }
                ) { tournament ->
                    val count = matchCountByTournament[tournament.tournamentId] ?: 0
                    val isSelected = selectedFilter == tournament.tournamentId
                    val compAccent = remember(tournament.tournamentId) {
                        resolveCompetitionAccentColor(tournament.tournamentId)
                    }
                    val compMatches = activeDayMatches.filter { it.tournamentId == tournament.tournamentId }
                    val compLiveCount = compMatches.count {
                        it.status == MatchStatus.LIVE || it.status == MatchStatus.HALFTIME
                    }
                    val subtitle = if (compLiveCount > 0) {
                        "● $compLiveCount LIVE • ${tournament.countryOrRegion}"
                    } else {
                        tournament.countryOrRegion
                    }
                    CompetitionBottomSheetOptionRow(
                        title = tournament.name,
                        subtitle = subtitle,
                        badgeCount = count,
                        isSelected = isSelected,
                        accentColor = compAccent,
                        leadingIcon = {
                            TournamentLogoMedallion(
                                tournamentId = tournament.tournamentId,
                                tournamentName = tournament.name,
                                accentColor = compAccent,
                                sizeDp = 24
                            )
                        },
                        onClick = { onSelectFilter(tournament.tournamentId) },
                        modifier = Modifier.testTag("filter_chip_${tournament.tournamentId}")
                    )
                }

                // 4. Other Leagues (0 fixtures on selected day)
                if (zeroTodayTournaments.isNotEmpty()) {
                    item(key = "sheet_zero_today_toggle") {
                        Surface(
                            color = KickoffCanopyElevated.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(0.7.dp, KickoffEmeraldBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showZeroMatchLeagues = !showZeroMatchLeagues }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "OTHER LEAGUES (${zeroTodayTournaments.size})",
                                    color = KickoffMistSilver,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = if (showZeroMatchLeagues) "▲" else "▼",
                                    color = KickoffFloodlightVolt,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }

                    if (showZeroMatchLeagues) {
                        items(
                            items = zeroTodayTournaments,
                            key = { "zero_sheet_comp_${it.tournamentId}" }
                        ) { tournament ->
                            val isSelected = selectedFilter == tournament.tournamentId
                            val compAccent = remember(tournament.tournamentId) {
                                resolveCompetitionAccentColor(tournament.tournamentId)
                            }
                            CompetitionBottomSheetOptionRow(
                                title = tournament.name,
                                subtitle = tournament.countryOrRegion,
                                badgeCount = 0,
                                isSelected = isSelected,
                                accentColor = compAccent,
                                leadingIcon = {
                                    TournamentLogoMedallion(
                                        tournamentId = tournament.tournamentId,
                                        tournamentName = tournament.name,
                                        accentColor = compAccent,
                                        sizeDp = 22
                                    )
                                },
                                onClick = { onSelectFilter(tournament.tournamentId) },
                                modifier = Modifier.testTag("filter_chip_${tournament.tournamentId}")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompetitionBottomSheetOptionRow(
    title: String,
    subtitle: String,
    badgeCount: Int,
    isSelected: Boolean,
    accentColor: Color,
    leadingIcon: (@Composable () -> Unit)?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (isSelected) {
            accentColor.copy(alpha = 0.20f)
        } else {
            KickoffTurfSurface.copy(alpha = 0.85f)
        },
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = if (isSelected) 1.2.dp else 0.75.dp,
            color = if (isSelected) accentColor else KickoffRowDivider.copy(alpha = 0.55f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                if (leadingIcon != null) {
                    leadingIcon()
                    Spacer(modifier = Modifier.width(10.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = if (isSelected) KickoffFloodlightVolt else KickoffFloodlightWhite,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            color = KickoffMistSilver,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = if (isSelected) accentColor else KickoffCanopyElevated,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = "$badgeCount",
                        color = if (isSelected) KickoffPitchBlack else KickoffMistSilver,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        style = TabularNumeralTextStyle,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                if (isSelected) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = KickoffFloodlightVolt,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}
