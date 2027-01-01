package com.example.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.repository.FootballMatch
import com.example.data.repository.FootballRepository
import com.example.data.repository.H2HMeetingItem
import com.example.data.repository.LeagueStandingRow
import com.example.data.repository.MatchCenterEnricher
import com.example.data.repository.MatchFullDossier
import com.example.data.repository.MatchTeamSide
import com.example.data.repository.ResolvedStandingsState
import com.example.data.repository.StandingsDisplayMode
import com.example.ui.theme.KickoffCanopyElevated
import com.example.ui.theme.KickoffEmeraldBorder
import com.example.ui.theme.KickoffFloodlightVolt
import com.example.ui.theme.KickoffFloodlightWhite
import com.example.ui.theme.KickoffGlassWell
import com.example.ui.theme.KickoffMistSilver
import com.example.ui.theme.KickoffPitchBlack
import com.example.ui.theme.KickoffPitchEmerald
import com.example.ui.theme.KickoffRowDivider
import com.example.ui.theme.KickoffSlateMuted
import com.example.ui.theme.KickoffStadiumForest
import com.example.ui.theme.KickoffTrophyGold
import com.example.ui.theme.KickoffTurfSurface
import com.example.ui.theme.TabularNumeralTextStyle
import java.util.Locale

internal enum class PhoneStandingsSegment {
    STANDINGS,
    HEAD_TO_HEAD
}

internal data class PhoneH2HSummary(
    val verifiedMeetings: List<H2HMeetingItem>,
    val homeClubWins: Int,
    val draws: Int,
    val awayClubWins: Int
) {
    val totalMeetings: Int get() = verifiedMeetings.size
    val homeFraction: Float get() = if (totalMeetings > 0) homeClubWins.toFloat() / totalMeetings else 0f
    val drawFraction: Float get() = if (totalMeetings > 0) draws.toFloat() / totalMeetings else 0f
    val awayFraction: Float get() = if (totalMeetings > 0) awayClubWins.toFloat() / totalMeetings else 0f
}

internal fun resolveHistoricalClubSide(
    clubName: String,
    match: FootballMatch
): MatchTeamSide? {
    val clean = clubName.trim()
    if (clean.isBlank()) return null
    val isHome = FootballRepository.areSameClubNames(clean, match.homeTeamName)
    val isAway = FootballRepository.areSameClubNames(clean, match.awayTeamName)
    return when {
        isHome && !isAway -> MatchTeamSide.HOME
        isAway && !isHome -> MatchTeamSide.AWAY
        else -> null
    }
}

/**
 * Pure, club-identity-based Head-to-Head validator and outcome calculator.
 * - Excludes malformed scores (< 0), blank team names, unrelated clubs, and duplicates.
 * - Counts wins strictly by club identity regardless of historical home/away orientation.
 */
internal fun buildPhoneH2HSummary(
    match: FootballMatch,
    meetings: List<H2HMeetingItem>
): PhoneH2HSummary {
    val seen = mutableSetOf<String>()
    val verified = mutableListOf<H2HMeetingItem>()
    var homeWins = 0
    var draws = 0
    var awayWins = 0

    for (item in meetings) {
        if (item.homeScore < 0 || item.awayScore < 0) continue
        if (item.homeTeamName.isBlank() || item.awayTeamName.isBlank()) continue
        val histHomeSide = resolveHistoricalClubSide(item.homeTeamName, match) ?: continue
        val histAwaySide = resolveHistoricalClubSide(item.awayTeamName, match) ?: continue
        if (histHomeSide == histAwaySide) continue

        val dedupeKey = "${item.dateLabel.trim()}|${item.homeTeamName.trim().lowercase(Locale.ROOT)}|${item.awayTeamName.trim().lowercase(Locale.ROOT)}|${item.homeScore}-${item.awayScore}"
        if (!seen.add(dedupeKey)) continue

        verified.add(item)
        when {
            item.homeScore == item.awayScore -> draws++
            item.homeScore > item.awayScore -> {
                if (histHomeSide == MatchTeamSide.HOME) homeWins++ else awayWins++
            }
            else -> {
                if (histAwaySide == MatchTeamSide.HOME) homeWins++ else awayWins++
            }
        }
    }

    return PhoneH2HSummary(
        verifiedMeetings = verified,
        homeClubWins = homeWins,
        draws = draws,
        awayClubWins = awayWins
    )
}

@Composable
internal fun PhoneMatchStandingsTabContent(
    dossier: MatchFullDossier,
    standingsMode: StandingsDisplayMode? = null,
    onToggleStandingsMode: ((StandingsDisplayMode) -> Unit)? = null,
    hideScoreSpoilers: Boolean = false
) {
    val resolvedStandings = remember(dossier, hideScoreSpoilers) {
        val base = MatchCenterEnricher.resolveStandingsState(dossier)
        if (hideScoreSpoilers) base.copy(projectedRows = null) else base
    }
    var localStandingsMode by remember(dossier.match.matchId, resolvedStandings.canProjectLive) {
        mutableStateOf(
            if (resolvedStandings.canProjectLive) StandingsDisplayMode.PROJECTED else StandingsDisplayMode.PUBLISHED
        )
    }
    val effectiveMode = if (!resolvedStandings.canProjectLive) {
        StandingsDisplayMode.PUBLISHED
    } else {
        standingsMode ?: localStandingsMode
    }
    val toggleMode: () -> Unit = {
        if (resolvedStandings.canProjectLive) {
            val next = if (effectiveMode == StandingsDisplayMode.PROJECTED) {
                StandingsDisplayMode.PUBLISHED
            } else {
                StandingsDisplayMode.PROJECTED
            }
            localStandingsMode = next
            onToggleStandingsMode?.invoke(next)
        }
    }

    var selectedSegment by rememberSaveable(dossier.match.matchId) {
        mutableStateOf(PhoneStandingsSegment.STANDINGS)
    }
    var expandedRowKey by rememberSaveable(dossier.match.matchId) {
        mutableStateOf<String?>(null)
    }

    val standingsListState = rememberLazyListState()
    val h2hListState = rememberLazyListState()
    LaunchedEffect(dossier.match.matchId) {
        standingsListState.scrollToItem(0)
        h2hListState.scrollToItem(0)
        expandedRowKey = null
    }

    val h2hSummary = remember(dossier.match, dossier.h2hMeetings) {
        buildPhoneH2HSummary(dossier.match, dossier.h2hMeetings)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("phone_match_standings_root")
    ) {
        PhoneStandingsSegmentBar(
            selectedSegment = selectedSegment,
            onSelect = { selectedSegment = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        )

        when (selectedSegment) {
            PhoneStandingsSegment.STANDINGS -> PhoneStandingsSection(
                dossier = dossier,
                resolvedStandings = resolvedStandings,
                mode = effectiveMode,
                onToggleMode = toggleMode,
                expandedRowKey = expandedRowKey,
                onToggleExpand = { key -> expandedRowKey = if (expandedRowKey == key) null else key },
                listState = standingsListState
            )
            PhoneStandingsSegment.HEAD_TO_HEAD -> PhoneHeadToHeadSection(
                dossier = dossier,
                summary = h2hSummary,
                listState = h2hListState
            )
        }
    }
}

@Composable
private fun PhoneStandingsSegmentBar(
    selectedSegment: PhoneStandingsSegment,
    onSelect: (PhoneStandingsSegment) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = KickoffTurfSurface,
        border = BorderStroke(1.dp, KickoffEmeraldBorder),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            PhoneStandingsSegmentButton(
                label = "Standings",
                selected = selectedSegment == PhoneStandingsSegment.STANDINGS,
                testTag = "phone_standings_segment_standings",
                onClick = { onSelect(PhoneStandingsSegment.STANDINGS) },
                modifier = Modifier.weight(1f)
            )
            PhoneStandingsSegmentButton(
                label = "Head-to-head",
                selected = selectedSegment == PhoneStandingsSegment.HEAD_TO_HEAD,
                testTag = "phone_standings_segment_h2h",
                onClick = { onSelect(PhoneStandingsSegment.HEAD_TO_HEAD) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun PhoneStandingsSegmentButton(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) KickoffPitchEmerald else Color.Transparent,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .semantics {
                this.role = Role.Tab
                this.selected = selected
                this.contentDescription = label
            }
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Text(
                text = label,
                color = if (selected) KickoffPitchBlack else KickoffMistSilver,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhoneStandingsSection(
    dossier: MatchFullDossier,
    resolvedStandings: ResolvedStandingsState,
    mode: StandingsDisplayMode,
    onToggleMode: () -> Unit,
    expandedRowKey: String?,
    onToggleExpand: (String) -> Unit,
    listState: LazyListState
) {
    val displayedRows = remember(resolvedStandings, mode) {
        resolvedStandings.rowsFor(mode)
    }
    val isProjected = mode == StandingsDisplayMode.PROJECTED && resolvedStandings.canProjectLive
    val competitionName = resolvedStandings.competitionTitle.ifBlank { dossier.match.tournamentName }
    val modeSubtitle = if (isProjected) {
        "Projected live standings • includes current live score"
    } else {
        "Published standings"
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("phone_standings_list"),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        item(key = "standings_header") {
            PhoneStandingsHeaderCard(
                competitionName = competitionName,
                groupLabel = resolvedStandings.groupLabel,
                modeSubtitle = modeSubtitle,
                canProjectLive = resolvedStandings.canProjectLive,
                isProjected = isProjected,
                onToggleMode = onToggleMode
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        if (displayedRows.isEmpty()) {
            item(key = "standings_empty") {
                PhoneStandingsEmptyCard(
                    title = "Standings unavailable",
                    body = "League standings are not available for $competitionName right now.",
                    testTag = "phone_standings_empty_state"
                )
            }
            return@LazyColumn
        }

        stickyHeader(key = "standings_column_header") {
            PhoneStandingsTableHeader()
        }

        itemsIndexed(
            items = displayedRows,
            key = { idx, row ->
                "standing_${row.teamId.ifBlank { row.teamName.lowercase(Locale.ROOT) }}_${row.rank}_$idx"
            }
        ) { idx, row ->
            val rowKey = "standing_${row.teamId.ifBlank { row.teamName.lowercase(Locale.ROOT) }}_${row.rank}_$idx"
            val rowForm = remember(row, dossier.homeFormLast5, dossier.awayFormLast5) {
                when {
                    row.formLast5.isNotEmpty() -> row.formLast5.take(5)
                    row.isHomeTeam -> dossier.homeFormLast5.take(5)
                    row.isAwayTeam -> dossier.awayFormLast5.take(5)
                    else -> emptyList()
                }
            }
            PhoneStandingClubRow(
                row = row,
                rowKey = rowKey,
                isExpanded = expandedRowKey == rowKey,
                showLiveDelta = isProjected,
                formLast5 = rowForm,
                isFirstRow = idx == 0,
                isLastRow = idx == displayedRows.lastIndex,
                onToggleExpand = { onToggleExpand(rowKey) }
            )
            if (idx < displayedRows.lastIndex) {
                HorizontalDivider(
                    color = KickoffRowDivider,
                    thickness = 0.6.dp,
                    modifier = Modifier.background(KickoffTurfSurface)
                )
            }
        }
    }
}

@Composable
private fun PhoneStandingsHeaderCard(
    competitionName: String,
    groupLabel: String?,
    modeSubtitle: String,
    canProjectLive: Boolean,
    isProjected: Boolean,
    onToggleMode: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = KickoffTurfSurface,
        border = BorderStroke(1.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("phone_standings_header_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(KickoffCanopyElevated)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.EmojiEvents,
                        contentDescription = null,
                        tint = KickoffTrophyGold,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = competitionName,
                        color = KickoffFloodlightWhite,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val fullSubtitle = if (!groupLabel.isNullOrBlank()) {
                        "$groupLabel • $modeSubtitle"
                    } else {
                        modeSubtitle
                    }
                    Text(
                        text = fullSubtitle,
                        color = if (isProjected) PhoneStatsHomeMintBright else KickoffMistSilver,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (canProjectLive) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (isProjected) KickoffPitchEmerald else KickoffPitchBlack,
                        border = BorderStroke(
                            1.dp,
                            if (isProjected) KickoffFloodlightVolt else KickoffEmeraldBorder
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(50))
                            .semantics {
                                this.role = Role.Switch
                                this.selected = isProjected
                                this.contentDescription = if (isProjected) {
                                    "Projected live standings active. Double tap to view published standings."
                                } else {
                                    "Published standings active. Double tap to view projected live standings."
                                }
                            }
                            .clickable(onClick = onToggleMode)
                            .testTag("standings_live_table_toggle")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = if (isProjected) "● Live Projected" else "Published Table",
                                color = if (isProjected) KickoffPitchBlack else KickoffFloodlightWhite,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneStandingsTableHeader() {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .background(KickoffCanopyElevated)
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        val compactCols = maxWidth < 340.dp || fontScale >= 1.5f
        val rankW = if (compactCols) 26.dp else 30.dp
        val playedW = if (compactCols) 28.dp else 34.dp
        val gdW = if (compactCols) 34.dp else 40.dp
        val ptsW = if (compactCols) 34.dp else 40.dp
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "#",
                color = KickoffSlateMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(rankW)
            )
            Text(
                text = "Club",
                color = KickoffSlateMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp)
            )
            Text(
                text = "P",
                color = KickoffSlateMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(playedW)
            )
            Text(
                text = "GD",
                color = KickoffSlateMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(gdW)
            )
            Text(
                text = "Pts",
                color = PhoneStatsHomeMintBright,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.End,
                modifier = Modifier.width(ptsW)
            )
            Spacer(modifier = Modifier.width(18.dp))
        }
    }
}

@Composable
private fun PhoneStandingClubRow(
    row: LeagueStandingRow,
    rowKey: String,
    isExpanded: Boolean,
    showLiveDelta: Boolean,
    formLast5: List<String>,
    isFirstRow: Boolean,
    isLastRow: Boolean,
    onToggleExpand: () -> Unit
) {
    val fontScale = LocalDensity.current.fontScale
    val highlightAccent = when {
        row.isHomeTeam -> PhoneStatsHomeMint
        row.isAwayTeam -> PhoneStatsAwaySky
        else -> null
    }
    val rowBg = when {
        row.isHomeTeam -> PhoneStatsHomeMint.copy(alpha = 0.14f)
        row.isAwayTeam -> PhoneStatsAwaySky.copy(alpha = 0.14f)
        else -> KickoffTurfSurface
    }
    val nameColor = when {
        row.isHomeTeam -> PhoneStatsHomeMintBright
        row.isAwayTeam -> PhoneStatsAwaySky
        else -> KickoffFloodlightWhite
    }
    val shape = when {
        isFirstRow && isLastRow -> RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp)
        isLastRow -> RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp)
        else -> RoundedCornerShape(0.dp)
    }
    val a11ySummary = buildString {
        append("Rank ${row.rank}, ${row.teamName}, played ${row.played}, goal difference ${row.goalDiffFormatted}, ${row.points} points")
        if (row.isHomeTeam) append(", home club")
        if (row.isAwayTeam) append(", away club")
        if (showLiveDelta && row.liveRankDelta != 0) {
            append(if (row.liveRankDelta > 0) ", up ${row.liveRankDelta}" else ", down ${-row.liveRankDelta}")
        }
        append(if (isExpanded) ". Expanded. Double tap to collapse." else ". Double tap to expand details.")
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(rowBg)
            .testTag("phone_standing_row_${row.rank}_${row.teamName}")
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = a11ySummary
                }
                .clickable(onClick = onToggleExpand)
        ) {
            val compactCols = maxWidth < 340.dp || fontScale >= 1.5f
            val rankW = if (compactCols) 26.dp else 30.dp
            val playedW = if (compactCols) 28.dp else 34.dp
            val gdW = if (compactCols) 34.dp else 40.dp
            val ptsW = if (compactCols) 34.dp else 40.dp

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Rank + optional live delta
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.width(rankW)
                ) {
                    if (highlightAccent != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .width(3.dp)
                                .height(20.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(highlightAccent)
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "${row.rank}",
                            color = highlightAccent ?: KickoffMistSilver,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            style = TabularNumeralTextStyle,
                            maxLines = 1
                        )
                        if (showLiveDelta && row.liveRankDelta != 0) {
                            Text(
                                text = if (row.liveRankDelta > 0) "▲${row.liveRankDelta}" else "▼${-row.liveRankDelta}",
                                color = if (row.liveRankDelta > 0) PhoneStatsHomeMintBright else Color(0xFFFF7A7A),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                style = TabularNumeralTextStyle,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Crest + club name
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp)
                ) {
                    TeamCrestImage(
                        badgeUrl = row.teamBadge,
                        teamName = row.teamName,
                        sizeDp = 22
                    )
                    Text(
                        text = row.teamName,
                        color = nameColor,
                        fontSize = 13.sp,
                        fontWeight = if (highlightAccent != null) FontWeight.ExtraBold else FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = "${row.played}",
                    color = KickoffMistSilver,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    style = TabularNumeralTextStyle,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.width(playedW)
                )

                Text(
                    text = row.goalDiffFormatted,
                    color = KickoffMistSilver,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    style = TabularNumeralTextStyle,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.width(gdW)
                )

                Text(
                    text = "${row.points}",
                    color = if (highlightAccent != null) nameColor else KickoffFloodlightWhite,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    style = TabularNumeralTextStyle,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    modifier = Modifier.width(ptsW)
                )

                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = KickoffSlateMuted,
                    modifier = Modifier
                        .padding(start = 2.dp)
                        .size(16.dp)
                )
            }
        }

        AnimatedVisibility(visible = isExpanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(KickoffGlassWell.copy(alpha = 0.65f))
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag("phone_standing_expanded_$rowKey"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PhoneStandingMiniStat(label = "W", value = "${row.wins}", valueColor = PhoneStatsHomeMintBright)
                    PhoneStandingMiniStat(label = "D", value = "${row.draws}", valueColor = KickoffMistSilver)
                    PhoneStandingMiniStat(label = "L", value = "${row.losses}", valueColor = Color(0xFFFF8A8A))
                    PhoneStandingMiniStat(label = "GD", value = row.goalDiffFormatted, valueColor = KickoffFloodlightWhite)
                    PhoneStandingMiniStat(label = "PTS", value = "${row.points}", valueColor = PhoneStatsHomeMintBright)
                }

                if (formLast5.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Recent form",
                            color = KickoffSlateMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            formLast5.forEach { code ->
                                PhoneFormResultPill(resultCode = code)
                            }
                        }
                    }
                }

                if (!row.zoneLabel.isNullOrBlank()) {
                    Text(
                        text = row.zoneLabel,
                        color = KickoffMistSilver,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PhoneStandingMiniStat(
    label: String,
    value: String,
    valueColor: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            color = KickoffSlateMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = value,
            color = valueColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold,
            style = TabularNumeralTextStyle
        )
    }
}

@Composable
private fun PhoneHeadToHeadSection(
    dossier: MatchFullDossier,
    summary: PhoneH2HSummary,
    listState: LazyListState
) {
    val homeForm = remember(dossier.homeFormLast5, dossier.standingsTable) {
        dossier.homeFormLast5.ifEmpty {
            dossier.standingsTable.firstOrNull { it.isHomeTeam }?.formLast5.orEmpty()
        }.take(5)
    }
    val awayForm = remember(dossier.awayFormLast5, dossier.standingsTable) {
        dossier.awayFormLast5.ifEmpty {
            dossier.standingsTable.firstOrNull { it.isAwayTeam }?.formLast5.orEmpty()
        }.take(5)
    }
    val hasForm = homeForm.isNotEmpty() || awayForm.isNotEmpty()
    val hasMeetings = summary.totalMeetings > 0

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("phone_h2h_list"),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!hasMeetings && !hasForm) {
            item(key = "h2h_empty_all") {
                PhoneStandingsEmptyCard(
                    title = "Head-to-head unavailable",
                    body = "Previous meetings and recent form are not available for ${dossier.match.homeTeamName} vs ${dossier.match.awayTeamName} yet.",
                    testTag = "phone_h2h_empty_state"
                )
            }
            return@LazyColumn
        }

        // A. Historical Summary Card
        if (hasMeetings) {
            item(key = "h2h_summary_card") {
                PhoneH2HSummaryCard(
                    match = dossier.match,
                    summary = summary
                )
            }
        }

        // B. Recent Form Card (with explicit chronological direction)
        if (hasForm) {
            item(key = "h2h_form_card") {
                PhoneRecentFormCard(
                    homeTeamName = dossier.match.homeTeamName,
                    awayTeamName = dossier.match.awayTeamName,
                    homeForm = homeForm,
                    awayForm = awayForm
                )
            }
        }

        // C. Previous Meetings List (or concise note when only recent form exists)
        if (hasMeetings) {
            item(key = "h2h_meetings_header") {
                Text(
                    text = "PREVIOUS MEETINGS (${summary.totalMeetings})",
                    color = KickoffMistSilver,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp,
                    modifier = Modifier
                        .padding(top = 2.dp, start = 2.dp)
                        .testTag("phone_h2h_meetings_section")
                )
            }
            itemsIndexed(
                items = summary.verifiedMeetings,
                key = { idx, item ->
                    "h2h_${idx}_${item.dateLabel}_${item.homeTeamName}_${item.awayTeamName}_${item.homeScore}_${item.awayScore}"
                }
            ) { _, item ->
                PhoneH2HMeetingCard(
                    item = item,
                    match = dossier.match
                )
            }
        } else {
            item(key = "h2h_no_meetings_only") {
                PhoneStandingsEmptyCard(
                    title = "No previous meetings",
                    body = "Verified head-to-head fixtures between ${dossier.match.homeTeamName} and ${dossier.match.awayTeamName} are not available.",
                    testTag = "phone_h2h_empty_state"
                )
            }
        }
    }
}

@Composable
private fun PhoneH2HSummaryCard(
    match: FootballMatch,
    summary: PhoneH2HSummary
) {
    val layoutDirection = LocalLayoutDirection.current
    val meetingLabel = if (summary.totalMeetings == 1) "1 previous meeting" else "Last ${summary.totalMeetings} meetings"
    val a11yDesc = "Head-to-head across ${summary.totalMeetings} meetings: " +
        "${match.homeTeamName} ${summary.homeClubWins} wins, " +
        "${summary.draws} draws, " +
        "${match.awayTeamName} ${summary.awayClubWins} wins"

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = KickoffTurfSurface,
        border = BorderStroke(1.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = a11yDesc }
            .testTag("phone_h2h_summary_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "HEAD-TO-HEAD",
                    color = KickoffMistSilver,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp
                )
                Text(
                    text = meetingLabel,
                    color = KickoffSlateMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                PhoneH2HStatColumn(
                    count = summary.homeClubWins,
                    label = match.homeTeamName,
                    countColor = PhoneStatsHomeMintBright,
                    alignment = Alignment.Start,
                    modifier = Modifier.weight(1f)
                )
                PhoneH2HStatColumn(
                    count = summary.draws,
                    label = "Draws",
                    countColor = KickoffMistSilver,
                    alignment = Alignment.CenterHorizontally,
                    modifier = Modifier.widthIn(min = 64.dp)
                )
                PhoneH2HStatColumn(
                    count = summary.awayClubWins,
                    label = match.awayTeamName,
                    countColor = PhoneStatsAwaySky,
                    alignment = Alignment.End,
                    modifier = Modifier.weight(1f)
                )
            }

            // Proportional three-segment distribution bar (RTL-aware, stable club colors)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .testTag("phone_h2h_distribution_bar")
            ) {
                val w = size.width
                val h = size.height
                val radius = CornerRadius(h / 2f, h / 2f)
                drawRoundRect(
                    color = KickoffGlassWell,
                    topLeft = Offset.Zero,
                    size = Size(w, h),
                    cornerRadius = radius
                )
                val gap = 3.dp.toPx()
                val segments = listOf(
                    summary.homeFraction to PhoneStatsHomeMint,
                    summary.drawFraction to KickoffSlateMuted,
                    summary.awayFraction to PhoneStatsAwaySky
                ).filter { it.first > 0f }
                val totalGap = if (segments.size > 1) gap * (segments.size - 1) else 0f
                val usableW = (w - totalGap).coerceAtLeast(0f)
                val isRtl = layoutDirection == LayoutDirection.Rtl
                var cursor = if (isRtl) w else 0f
                segments.forEach { (frac, color) ->
                    val segW = usableW * frac
                    val left = if (isRtl) cursor - segW else cursor
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(left, 0f),
                        size = Size(segW, h),
                        cornerRadius = radius
                    )
                    cursor = if (isRtl) left - gap else left + segW + gap
                }
            }
        }
    }
}

@Composable
private fun PhoneH2HStatColumn(
    count: Int,
    label: String,
    countColor: Color,
    alignment: Alignment.Horizontal,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = alignment,
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = "$count",
            color = countColor,
            fontSize = 20.sp,
            fontWeight = FontWeight.ExtraBold,
            style = TabularNumeralTextStyle,
            maxLines = 1
        )
        Text(
            text = label,
            color = KickoffMistSilver,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = when (alignment) {
                Alignment.Start -> TextAlign.Start
                Alignment.End -> TextAlign.End
                else -> TextAlign.Center
            }
        )
    }
}

@Composable
private fun PhoneRecentFormCard(
    homeTeamName: String,
    awayTeamName: String,
    homeForm: List<String>,
    awayForm: List<String>
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = KickoffTurfSurface,
        border = BorderStroke(1.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("phone_h2h_form_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "RECENT FORM",
                    color = KickoffMistSilver,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp
                )
                Text(
                    text = "Oldest → Latest",
                    color = KickoffSlateMuted,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }

            if (homeForm.isNotEmpty()) {
                PhoneRecentFormTeamRow(
                    teamName = homeTeamName,
                    dotColor = PhoneStatsHomeMint,
                    form = homeForm
                )
            }
            if (homeForm.isNotEmpty() && awayForm.isNotEmpty()) {
                HorizontalDivider(color = KickoffRowDivider, thickness = 0.6.dp)
            }
            if (awayForm.isNotEmpty()) {
                PhoneRecentFormTeamRow(
                    teamName = awayTeamName,
                    dotColor = PhoneStatsAwaySky,
                    form = awayForm
                )
            }
        }
    }
}

@Composable
private fun PhoneRecentFormTeamRow(
    teamName: String,
    dotColor: Color,
    form: List<String>
) {
    val fontScale = LocalDensity.current.fontScale
    val spokenForm = form.joinToString(", ") { code ->
        when (code) {
            "W" -> "Win"
            "D" -> "Draw"
            else -> "Loss"
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = "$teamName recent form, oldest to latest: $spokenForm"
            }
    ) {
        val stackBadges = maxWidth < 330.dp || fontScale >= 1.4f
        if (stackBadges) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Text(
                        text = teamName,
                        color = KickoffFloodlightWhite,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    form.forEach { PhoneFormResultPill(resultCode = it) }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Text(
                        text = teamName,
                        color = KickoffFloodlightWhite,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    form.forEach { PhoneFormResultPill(resultCode = it) }
                }
            }
        }
    }
}

@Composable
private fun PhoneFormResultPill(resultCode: String) {
    val bg = when (resultCode) {
        "W" -> PhoneStatsHomeMint
        "D" -> KickoffStadiumForest
        else -> Color(0xFF4A2024)
    }
    val fg = when (resultCode) {
        "W" -> KickoffPitchBlack
        "D" -> KickoffMistSilver
        else -> Color(0xFFFFB4B4)
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(0.6.dp, KickoffEmeraldBorder.copy(alpha = 0.6f)),
        modifier = Modifier.widthIn(min = 24.dp).heightIn(min = 24.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
        ) {
            Text(
                text = resultCode,
                color = fg,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PhoneH2HMeetingCard(
    item: H2HMeetingItem,
    match: FootballMatch
) {
    val histHomeSide = resolveHistoricalClubSide(item.homeTeamName, match)
    val histAwaySide = resolveHistoricalClubSide(item.awayTeamName, match)
    val homeColor = when (histHomeSide) {
        MatchTeamSide.HOME -> PhoneStatsHomeMintBright
        MatchTeamSide.AWAY -> PhoneStatsAwaySky
        null -> KickoffFloodlightWhite
    }
    val awayColor = when (histAwaySide) {
        MatchTeamSide.HOME -> PhoneStatsHomeMintBright
        MatchTeamSide.AWAY -> PhoneStatsAwaySky
        null -> KickoffFloodlightWhite
    }
    val homeWon = item.homeScore > item.awayScore
    val awayWon = item.awayScore > item.homeScore
    val metadataText = listOf(item.dateLabel.trim(), item.competitionName.trim())
        .filter { it.isNotBlank() }
        .joinToString(" • ")
    val a11yText = buildString {
        if (metadataText.isNotBlank()) append("$metadataText: ")
        append("${item.homeTeamName} ${item.homeScore} to ${item.awayScore} ${item.awayTeamName}")
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = KickoffTurfSurface,
        border = BorderStroke(0.8.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = a11yText }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (metadataText.isNotBlank()) {
                Text(
                    text = metadataText,
                    color = KickoffSlateMuted,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = item.homeTeamName,
                    color = homeColor,
                    fontSize = 12.5.sp,
                    fontWeight = if (homeWon) FontWeight.ExtraBold else FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = KickoffCanopyElevated,
                    border = BorderStroke(0.8.dp, KickoffEmeraldBorder)
                ) {
                    Text(
                        text = "${item.homeScore} - ${item.awayScore}",
                        color = KickoffFloodlightWhite,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        style = TabularNumeralTextStyle,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = item.awayTeamName,
                    color = awayColor,
                    fontSize = 12.5.sp,
                    fontWeight = if (awayWon) FontWeight.ExtraBold else FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun PhoneStandingsEmptyCard(
    title: String,
    body: String,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = KickoffTurfSurface,
        border = BorderStroke(1.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                color = KickoffFloodlightWhite,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = body,
                color = KickoffMistSilver,
                fontSize = 12.5.sp,
                lineHeight = 18.sp
            )
        }
    }
}
