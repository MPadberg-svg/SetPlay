package com.example.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.repository.ChannelConfidence
import com.example.data.repository.FootballMatch
import com.example.data.repository.H2HMeetingItem
import com.example.data.repository.LeagueStandingRow
import com.example.data.repository.LineupAvailability
import com.example.data.repository.MatchCenterEnricher
import com.example.data.repository.MatchCenterTab
import com.example.data.repository.MatchClockEngine
import com.example.data.repository.MatchEventType
import com.example.data.repository.MatchFullDossier
import com.example.data.repository.MatchLineupsData
import com.example.data.repository.MatchStatComparison
import com.example.data.repository.MatchStatus
import com.example.data.repository.MatchTeamSide
import com.example.data.repository.MatchTimelineEvent
import com.example.data.repository.MenaBroadcastChannelInfo
import com.example.data.repository.PitchPlayerNode
import com.example.data.repository.ShotOutcome
import com.example.data.repository.formatDynamicKickoffTime
import com.example.ui.theme.KickoffCanopyElevated
import com.example.ui.theme.KickoffCrimsonGlow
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
import com.example.ui.theme.KickoffStadiumForest
import com.example.ui.theme.KickoffStadiumTurfAlt
import com.example.ui.theme.KickoffTrophyGold
import com.example.ui.theme.KickoffTurfSurface
import com.example.ui.theme.KickoffVoltGlow
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.TabularNumeralTextStyle
import com.example.ui.theme.tvFocusableControl
import com.example.ui.theme.tvFocusablePill
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
import com.example.util.StreamMetadataParser
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlinx.coroutines.delay

/**
 * Full 5-Tab Match Center Dossier ("Floodlight Noir & Pitch Emerald" Brand Kit):
 * Supports both Mobile Portrait (`SetPlayEdition.PHONE`) and 16:9 Widescreen Broadcast Studio (`SetPlayEdition.TV`):
 * 1. Summary (1st Half / HT / 2nd Half / FT Timeline + SetPlay Match Intelligence + Venue)
 * 2. Lineups (Interactive 2D Tactical Pitch with alternating Forest/Turf stripes, Ratings, Coaches, Bench & Missing Players)
 * 3. Stats (Possession, Expected Goals xG, Shots, Big Chances, Corners, Pass Accuracy...)
 * 4. H2H / Table (Last 5 Form Guide, Head-to-Head History, Live Competition Standings)
 * 5. TV Guide (Official Regional Broadcasters with Commentator & Satellite Info + 1-Tap Favorites Watch)
 */
@Composable
fun MatchCenterFullDialog(
    dossier: MatchFullDossier,
    onDismiss: () -> Unit,
    onWatchOnMenaChannel: (String) -> Unit,
    onRefreshLineups: () -> Unit = {},
    isLoadingDossier: Boolean = false
) {
    val context = LocalContext.current
    val activeEdition = remember(context) { EditionResolver.resolveEdition(context) }
    var selectedTab by remember { mutableStateOf(MatchCenterTab.SUMMARY) }
    val match = dossier.match
    val isLive = match.status == MatchStatus.LIVE || match.status == MatchStatus.HALFTIME

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = KickoffPitchBlack,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(
                width = 1.dp,
                color = KickoffEmeraldBorder
            ),
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.92f)
                .testTag("match_center_full_dialog")
        ) {
            if (activeEdition == SetPlayEdition.TV) {
                // Dedicated 16:9 Widescreen Broadcast Studio Layout for Android TV
                TvWidescreenMatchCenterStudioLayout(
                    dossier = dossier,
                    isLive = isLive,
                    selectedTab = selectedTab,
                    onSelectTab = { selectedTab = it },
                    onDismiss = onDismiss,
                    onWatchOnMenaChannel = onWatchOnMenaChannel,
                    onRefreshLineups = onRefreshLineups,
                    isLoadingDossier = isLoadingDossier
                )
            } else {
                // Mobile Portrait Editorial Stack with Scroll-Aware Collapsible Header
                val density = LocalDensity.current
                val collapseThresholdPx = remember(density) { with(density) { 72.dp.toPx() } }
                var headerCollapsePx by remember(match.matchId) { mutableFloatStateOf(0f) }
                val isHeaderCollapsed = headerCollapsePx >= collapseThresholdPx * 0.65f
                val nestedScrollConnection = remember(collapseThresholdPx) {
                    object : NestedScrollConnection {
                        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                            if (available.y != 0f) {
                                headerCollapsePx = (headerCollapsePx - available.y).coerceIn(0f, collapseThresholdPx)
                            }
                            return Offset.Zero
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(nestedScrollConnection)
                ) {
                    // 1. Scroll-Aware Collapsible Stadium Scoreboard Header (~68.dp mini-scoreboard when scrolled down)
                    AnimatedContent(
                        targetState = isHeaderCollapsed,
                        transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                        label = "mobile_match_center_collapsible_header"
                    ) { collapsed ->
                        if (collapsed) {
                            MatchCenterCollapsedMiniScoreboardHeader(
                                dossier = dossier,
                                isLive = isLive,
                                onExpandHeader = { headerCollapsePx = 0f },
                                onDismiss = onDismiss
                            )
                        } else {
                            MatchCenterScoreboardHeader(
                                dossier = dossier,
                                isLive = isLive,
                                onDismiss = onDismiss,
                                onWatchPrimaryChannel = { onWatchOnMenaChannel(match.beinChannel) },
                                onOpenTvGuideTab = { selectedTab = MatchCenterTab.TV_GUIDE }
                            )
                        }
                    }

                    // 2. 5-Tab Capsule Navigation Bar
                    MatchCenterTabBar(
                        selectedTab = selectedTab,
                        onSelectTab = { selectedTab = it }
                    )

                    HorizontalDivider(color = KickoffEmeraldBorder, thickness = 1.dp)

                    // 3. Tab Content Body
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(KickoffPitchBlack)
                    ) {
                        MatchCenterTabBodyDispatcher(
                            selectedTab = selectedTab,
                            dossier = dossier,
                            onWatchOnMenaChannel = onWatchOnMenaChannel,
                            onRefreshLineups = onRefreshLineups,
                            isLoadingDossier = isLoadingDossier
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvWidescreenMatchCenterStudioLayout(
    dossier: MatchFullDossier,
    isLive: Boolean,
    selectedTab: MatchCenterTab,
    onSelectTab: (MatchCenterTab) -> Unit,
    onDismiss: () -> Unit,
    onWatchOnMenaChannel: (String) -> Unit,
    onRefreshLineups: () -> Unit = {},
    isLoadingDossier: Boolean = false
) {
    val match = dossier.match
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(KickoffPitchBlack)
            .testTag("tv_widescreen_match_center_studio")
    ) {
        // Left Studio Column (36% width): Permanent Scoreboard, Telemetry, Broadcast Controls & Match Metadata
        val studioAccent = remember(match.tournamentId) {
            resolveCompetitionAccentColor(match.tournamentId)
        }
        Column(
            modifier = Modifier
                .weight(0.36f)
                .fillMaxHeight()
                .background(KickoffPitchBlack)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(studioAccent.copy(alpha = 0.16f), KickoffPitchBlack)
                    )
                )
                .verticalScroll(rememberScrollState())
        ) {
            MatchCenterScoreboardHeader(
                dossier = dossier,
                isLive = isLive,
                onDismiss = onDismiss,
                onWatchPrimaryChannel = { onWatchOnMenaChannel(match.beinChannel) },
                onOpenTvGuideTab = { onSelectTab(MatchCenterTab.TV_GUIDE) }
            )

            HorizontalDivider(
                color = KickoffEmeraldBorder,
                thickness = 1.dp,
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            // Studio Quick Broadcast & Match Info Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = KickoffTurfSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(0.9.dp, KickoffEmeraldBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            KickoffBroadcastWaveIcon(tint = KickoffPitchEmerald, size = 14.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "STUDIO BROADCAST FEEDS",
                                color = KickoffPitchEmerald,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.7.sp
                            )
                        }
                        dossier.menaBroadcastGuide.take(3).forEach { item ->
                            val identity = resolveBroadcasterVisualIdentity(item.channelName)
                            Surface(
                                color = identity.containerColor,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(
                                    width = if (item.isPrimaryBroadcaster) 1.1.dp else 0.8.dp,
                                    color = if (item.isPrimaryBroadcaster) KickoffFloodlightVolt else identity.borderColor
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tvFocusablePill(
                                        accentColor = KickoffFloodlightVolt,
                                        shape = RoundedCornerShape(8.dp),
                                        onClick = { onWatchOnMenaChannel(item.channelName) }
                                    )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = "[${identity.providerShortTag}]",
                                            color = identity.borderColor,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        val cleanFeedName = sanitizeBroadcastChannelLabel(item.channelName)
                                            .ifBlank { item.channelName }
                                        Text(
                                            text = cleanFeedName,
                                            color = identity.textColor,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    val trailingTag = when {
                                        item.isForeignBackup -> "BACKUP"
                                        item.confidence == ChannelConfidence.USER_PLAYLIST -> "PLAYLIST"
                                        item.confidence == ChannelConfidence.INFERRED -> "TYPICAL"
                                        else -> item.qualityBadge
                                    }
                                    if (trailingTag.isNotBlank()) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = trailingTag,
                                            color = if (item.isForeignBackup || item.confidence == ChannelConfidence.INFERRED) {
                                                KickoffMistSilver
                                            } else {
                                                KickoffFloodlightVolt
                                            },
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        VerticalDivider(color = KickoffEmeraldBorder, thickness = 1.dp)

        // Right Studio Column (64% width): 5-Tab Studio Bar + Expansive Tab Body
        Column(
            modifier = Modifier
                .weight(0.64f)
                .fillMaxHeight()
                .background(KickoffPitchBlack)
        ) {
            MatchCenterTabBar(
                selectedTab = selectedTab,
                onSelectTab = onSelectTab
            )
            HorizontalDivider(color = KickoffEmeraldBorder, thickness = 1.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(KickoffPitchBlack)
            ) {
                MatchCenterTabBodyDispatcher(
                    selectedTab = selectedTab,
                    dossier = dossier,
                    onWatchOnMenaChannel = onWatchOnMenaChannel,
                    onRefreshLineups = onRefreshLineups,
                    isLoadingDossier = isLoadingDossier
                )
            }
        }
    }
}

@Composable
private fun MatchCenterCollapsedMiniScoreboardHeader(
    dossier: MatchFullDossier,
    isLive: Boolean,
    onExpandHeader: () -> Unit,
    onDismiss: () -> Unit
) {
    val match = dossier.match
    val competitionAccent = remember(match.tournamentId) {
        resolveCompetitionAccentColor(match.tournamentId)
    }
    val scoreOrTimeLabel = remember(match.homeScore, match.awayScore, match.kickoffTimeFormatted) {
        if (match.homeScore != null && match.awayScore != null) {
            "${match.homeScore} : ${match.awayScore}"
        } else {
            match.kickoffTimeFormatted
        }
    }
    val statusBadge = remember(match.status, match.liveMinuteOrBadge) {
        when (match.status) {
            MatchStatus.LIVE -> match.liveMinuteOrBadge.ifBlank { "LIVE" }
            MatchStatus.HALFTIME -> "HT"
            MatchStatus.FINISHED -> "FT"
            MatchStatus.POSTPONED -> "PPD"
            MatchStatus.SUSPENDED -> "SUSP"
            MatchStatus.CANCELLED -> "CANC"
            MatchStatus.UPCOMING -> match.kickoffDateFormatted
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(68.dp)
            .background(
                Brush.horizontalGradient(
                    listOf(
                        competitionAccent.copy(alpha = 0.20f),
                        KickoffPitchBlack,
                        competitionAccent.copy(alpha = 0.20f)
                    )
                )
            )
            .clickable { onExpandHeader() }
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .testTag("match_center_collapsed_mini_header"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Home Team (Crest + Name)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = match.homeTeamName,
                color = KickoffFloodlightWhite,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(modifier = Modifier.width(6.dp))
            TeamCrestImage(
                badgeUrl = match.homeTeamBadge,
                teamName = match.homeTeamName,
                sizeDp = 30
            )
        }

        // Center Compact Score + Live/Status Pill
        Surface(
            color = KickoffCanopyElevated,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(
                width = 0.9.dp,
                color = if (isLive) KickoffLiveCrimson else KickoffEmeraldBorder
            ),
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = scoreOrTimeLabel,
                    color = KickoffFloodlightWhite,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Black,
                    style = TabularNumeralTextStyle,
                    maxLines = 1
                )
                Text(
                    text = statusBadge,
                    color = when (match.status) {
                        MatchStatus.LIVE -> KickoffLiveCrimson
                        MatchStatus.HALFTIME -> KickoffTrophyGold
                        else -> KickoffMistSilver
                    },
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    style = TabularNumeralTextStyle,
                    maxLines = 1
                )
            }
        }

        // Away Team (Crest + Name) + Close Button
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.weight(1f)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                TeamCrestImage(
                    badgeUrl = match.awayTeamBadge,
                    teamName = match.awayTeamName,
                    sizeDp = 30
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = match.awayTeamName,
                    color = KickoffFloodlightWhite,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(KickoffCanopyElevated)
                    .testTag("match_center_close_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close Match Center",
                    tint = KickoffFloodlightWhite,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun MatchCenterDossierLoadingSkeleton() {
    val isReducedMotion = LocalReducedMotion.current
    val transition = rememberInfiniteTransition(label = "dossier_skeleton_shimmer")
    val shimmerAlpha by transition.animateFloat(
        initialValue = 0.30f,
        targetValue = if (isReducedMotion) 0.45f else 0.72f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dossier_skeleton_alpha"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .testTag("match_center_dossier_loading_skeleton"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        repeat(3) { idx ->
            Surface(
                color = KickoffTurfSurface.copy(alpha = 0.85f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(0.8.dp, KickoffEmeraldBorder.copy(alpha = 0.48f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Box(
                        modifier = Modifier
                            .width(if (idx == 0) 130.dp else 160.dp)
                            .height(12.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(KickoffCanopyElevated.copy(alpha = shimmerAlpha))
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    repeat(2) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .height(16.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(KickoffGlassWell.copy(alpha = shimmerAlpha))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MatchCenterTabBodyDispatcher(
    selectedTab: MatchCenterTab,
    dossier: MatchFullDossier,
    onWatchOnMenaChannel: (String) -> Unit,
    onRefreshLineups: () -> Unit = {},
    isLoadingDossier: Boolean = false
) {
    val isSkeletonOnly = isLoadingDossier &&
        dossier.timelineEvents.isEmpty() &&
        dossier.lineups.homeStartingXI.isEmpty() &&
        dossier.lineups.awayStartingXI.isEmpty() &&
        dossier.stats.isEmpty() &&
        dossier.standingsTable.isEmpty()

    if (isSkeletonOnly) {
        MatchCenterDossierLoadingSkeleton()
        return
    }

    when (selectedTab) {
        MatchCenterTab.SUMMARY -> MatchSummaryTabContent(
            dossier = dossier,
            onWatchChannel = onWatchOnMenaChannel
        )
        MatchCenterTab.LINEUPS -> MatchLineups2DPitchTabContent(
            dossier = dossier,
            onRefreshLineups = onRefreshLineups
        )
        MatchCenterTab.STATS -> MatchStatsTabContent(
            dossier = dossier
        )
        MatchCenterTab.H2H_TABLE -> MatchH2HAndStandingsTabContent(
            dossier = dossier
        )
        MatchCenterTab.TV_GUIDE -> MatchMenaTvGuideTabContent(
            dossier = dossier,
            onWatchChannel = onWatchOnMenaChannel
        )
    }
}

internal fun buildCleanCompetitionHeaderTitle(match: FootballMatch): String {
    val region = match.tournamentRegion.trim()
    val name = match.tournamentName.trim()
    return if (region.isBlank() ||
        region.equals("International", ignoreCase = true) ||
        name.startsWith(region, ignoreCase = true) ||
        name.contains(region, ignoreCase = true)
    ) {
        name.uppercase(Locale.ROOT)
    } else {
        "${region.uppercase(Locale.ROOT)} • ${name.uppercase(Locale.ROOT)}"
    }
}

internal fun buildDistinctStageLabel(tournamentName: String, stageOrRound: String): String {
    val cleanStage = stageOrRound.trim()
    if (cleanStage.isBlank()) return ""
    val cleanTour = tournamentName.trim()
    if (cleanStage.equals(cleanTour, ignoreCase = true)) return ""
    if (cleanStage.contains(cleanTour, ignoreCase = true)) {
        val stripped = cleanStage
            .replace(cleanTour, "", ignoreCase = true)
            .replace("•", "")
            .replace("SportAPI.ai Live", "", ignoreCase = true)
            .trim { it.isWhitespace() || it == '•' || it == '-' || it == '–' || it == '|' || it == ':' }
        return if (stripped.equals("Regular Season", ignoreCase = true)) "" else stripped
    }
    return cleanStage
}

/**
 * Pure scoreboard guard that returns `true` ONLY when [status] is [MatchStatus.HALFTIME],
 * [MatchStatus.FINISHED], or [MatchStatus.LIVE] in the 2nd half ([liveMinute] >= 46),
 * AND the half-time score never exceeds the current total score (`(htHome + htAway) <= (curHome + curAway)`).
 * Prevents impossible states like `"0 : 0 (HT 1 - 0)"` at `10'`.
 */
internal fun shouldDisplayHalfTimeScore(
    status: MatchStatus,
    liveMinute: Int,
    htHome: Int,
    htAway: Int,
    curHome: Int,
    curAway: Int
): Boolean {
    if (htHome < 0 || htAway < 0 || curHome < 0 || curAway < 0) return false
    val isEligiblePhase = when (status) {
        MatchStatus.HALFTIME, MatchStatus.FINISHED -> true
        MatchStatus.LIVE -> liveMinute >= 46
        else -> false
    }
    if (!isEligiblePhase) return false
    return (htHome + htAway) <= (curHome + curAway) && htHome <= curHome && htAway <= curAway
}

internal fun parseHalfTimePairFromLabel(label: String): Pair<Int, Int>? {
    if (label.isBlank() || label == "HT - : -") return null
    val match = Regex("""(\d+)\s*[-:]\s*(\d+)""").find(label) ?: return null
    val h = match.groupValues[1].toIntOrNull() ?: return null
    val a = match.groupValues[2].toIntOrNull() ?: return null
    return h to a
}

@Composable
private fun MatchCenterScoreboardHeader(
    dossier: MatchFullDossier,
    isLive: Boolean,
    onDismiss: () -> Unit,
    onWatchPrimaryChannel: () -> Unit,
    onOpenTvGuideTab: () -> Unit = {}
) {
    val match = dossier.match
    val competitionAccent = remember(match.tournamentId) {
        resolveCompetitionAccentColor(match.tournamentId)
    }
    val sanitizedChannel = remember(match.beinChannel) {
        sanitizeBroadcastChannelLabel(match.beinChannel)
    }
    val parsedQualityBadge = remember(match.beinChannel, sanitizedChannel) {
        StreamMetadataParser.extractQualityBadge(sanitizedChannel.ifBlank { match.beinChannel })
    }
    val playableSourceCount = remember(dossier.menaBroadcastGuide, sanitizedChannel) {
        val verifiedSources = dossier.menaBroadcastGuide.count {
            it.confidence == ChannelConfidence.USER_PLAYLIST || it.confidence == ChannelConfidence.CONFIRMED
        }
        if (verifiedSources > 0) verifiedSources else if (sanitizedChannel.isNotBlank()) 1 else 0
    }
    val resolvedHeaderAction = remember(
        match.status,
        match.kickoffEpochMs,
        sanitizedChannel,
        playableSourceCount
    ) {
        WatchActionResolver.resolve(
            status = match.status,
            kickoffEpochMs = match.kickoffEpochMs,
            nowEpochMs = System.currentTimeMillis(),
            sanitizedBroadcaster = sanitizedChannel,
            playableSourceCount = playableSourceCount
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(KickoffPitchBlack)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        competitionAccent.copy(alpha = 0.22f),
                        competitionAccent.copy(alpha = 0.06f),
                        KickoffPitchBlack
                    )
                )
            )
    ) {
        // Competition-Cohesive Dual Stadium Floodlight Spotlights behind Home & Away Crests
        Canvas(modifier = Modifier.matchParentSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        competitionAccent.copy(alpha = 0.26f),
                        competitionAccent.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.16f, size.height * 0.44f),
                    radius = size.width * 0.42f
                ),
                radius = size.width * 0.42f,
                center = Offset(size.width * 0.16f, size.height * 0.44f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        competitionAccent.copy(alpha = 0.24f),
                        competitionAccent.copy(alpha = 0.07f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.84f, size.height * 0.44f),
                    radius = size.width * 0.42f
                ),
                radius = size.width * 0.42f,
                center = Offset(size.width * 0.84f, size.height * 0.44f)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            // Top Competition & Stage Bar + Close Button (never repeats "INTERNATIONAL • INTERNATIONAL...")
            val cleanCompTitle = remember(match.tournamentRegion, match.tournamentName) {
                buildCleanCompetitionHeaderTitle(match)
            }
            val distinctStageLabel = remember(match.tournamentName, match.stageOrRound) {
                buildDistinctStageLabel(match.tournamentName, match.stageOrRound)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    TournamentLogoMedallion(
                        tournamentId = match.tournamentId,
                        tournamentName = match.tournamentName,
                        accentColor = competitionAccent,
                        sizeDp = 24
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        text = cleanCompTitle,
                        color = KickoffFloodlightWhite,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (distinctStageLabel.isNotBlank()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = KickoffTurfSurface,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(0.7.dp, KickoffEmeraldBorder)
                        ) {
                            Text(
                                text = distinctStageLabel,
                                color = KickoffMistSilver,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(KickoffTurfSurface)
                        .border(0.8.dp, KickoffEmeraldBorder, CircleShape)
                        .tvFocusableControl(
                            accentColor = KickoffFloodlightVolt,
                            shape = CircleShape,
                            onClick = onDismiss
                        )
                        .testTag("close_match_center_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close Match Center",
                        tint = KickoffFloodlightWhite,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Main Scoreboard Row: Home Crest/Name | Recessed Digital Stadium Scoreboard Well | Away Crest/Name
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Home Team Column
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    // Unboxed 56.dp Hero Crest with soft radial ambient backlight matching Kickoff feed
                    TeamCrestImage(
                        badgeUrl = match.homeTeamBadge,
                        teamName = match.homeTeamName,
                        sizeDp = 56
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = match.homeTeamName,
                            color = KickoffFloodlightWhite,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (match.homeRedCards > 0) {
                            Spacer(modifier = Modifier.width(4.dp))
                            RedCardIndicatorBadge(count = match.homeRedCards)
                        }
                    }
                    if (match.status != MatchStatus.UPCOMING || dossier.lineups.isConfirmed) {
                        Text(
                            text = dossier.lineups.homeFormation,
                            color = KickoffMistSilver,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Center Recessed Digital Scoreboard Well
                val effectiveRefEpochMs = remember(match.kickoffEpochMs) {
                    match.kickoffEpochMs.takeIf { it > 0L } ?: System.currentTimeMillis()
                }
                val dynamicKickoffTime = remember(
                    match.kickoffTimeFormatted,
                    match.kickoffEpochMs,
                    dossier.countryZone,
                    dossier.seasonTimeMode
                ) {
                    if (match.kickoffEpochMs > 0L) {
                        formatDynamicKickoffTime(match.kickoffEpochMs, dossier.countryZone, dossier.seasonTimeMode)
                    } else {
                        match.kickoffTimeFormatted.takeIf { it.isNotBlank() } ?: "20:00"
                    }
                }
                val matchClockAnchor = remember(match.matchId, match.liveMinuteOrBadge, match.status) {
                    MatchClockEngine.registerOrUpdateAnchor(match)
                }
                val liveClockTelemetry = remember(
                    match.liveMinuteOrBadge,
                    match.status,
                    match.halfTimeScore,
                    dynamicKickoffTime,
                    dossier.seasonTimeMode
                ) {
                    parseLiveMatchClockTelemetry(
                        match = match,
                        utcOffsetBadge = dossier.countryZone.getUtcOffsetBadge(effectiveRefEpochMs, dossier.seasonTimeMode),
                        elapsedSecondOffset = 0,
                        dynamicKickoffTime = dynamicKickoffTime
                    )
                }
                Surface(
                    color = KickoffGlassWell,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isLive) KickoffLiveCrimson else KickoffEmeraldBorder
                    ),
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        // Status / Minute Pill (Authoritative minute readout, zero synthetic MM:SS seconds)
                        Surface(
                            color = when {
                                match.status == MatchStatus.LIVE -> KickoffLiveCrimson
                                match.status == MatchStatus.HALFTIME -> KickoffTrophyGold
                                else -> KickoffTurfSurface
                            },
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(
                                width = 0.8.dp,
                                color = if (isLive) KickoffFloodlightWhite.copy(alpha = 0.55f) else KickoffEmeraldBorder
                            )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.5.dp)
                            ) {
                                if (isLive) {
                                    val pulseTransition = rememberInfiniteTransition(label = "live_scoreboard_dot")
                                    val dotAlpha by pulseTransition.animateFloat(
                                        initialValue = 0.35f,
                                        targetValue = 1.0f,
                                        animationSpec = infiniteRepeatable(
                                            animation = tween(durationMillis = 750),
                                            repeatMode = RepeatMode.Reverse
                                        ),
                                        label = "live_scoreboard_dot_alpha"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (match.status == MatchStatus.HALFTIME) {
                                                    KickoffPitchBlack.copy(alpha = dotAlpha)
                                                } else {
                                                    KickoffFloodlightWhite.copy(alpha = dotAlpha)
                                                }
                                            )
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                }
                                Text(
                                    text = when (match.status) {
                                        MatchStatus.LIVE -> "LIVE • ${liveClockTelemetry.heroReadout}"
                                        MatchStatus.HALFTIME -> "HALF TIME"
                                        MatchStatus.FINISHED -> "FULL TIME"
                                        MatchStatus.POSTPONED -> "POSTPONED"
                                        MatchStatus.SUSPENDED -> "SUSPENDED"
                                        MatchStatus.CANCELLED -> "CANCELLED"
                                        MatchStatus.UPCOMING -> match.kickoffDateFormatted
                                    },
                                    color = when {
                                        match.status == MatchStatus.HALFTIME -> KickoffPitchBlack
                                        isLive -> KickoffFloodlightWhite
                                        else -> KickoffMistSilver
                                    },
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    style = TabularNumeralTextStyle
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(5.dp))

                        // Big Score or Kickoff Time
                        Text(
                            text = if (match.homeScore != null && match.awayScore != null) {
                                "${match.homeScore}  :  ${match.awayScore}"
                            } else {
                                dynamicKickoffTime
                            },
                            color = KickoffFloodlightWhite,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            style = TabularNumeralTextStyle,
                            letterSpacing = 0.8.sp
                        )

                        // HT / FT Score Breakdown Pill (guarded by shouldDisplayHalfTimeScore so impossible HT scores never show)
                        val showHtBreakdown = remember(
                            match.status,
                            matchClockAnchor.verifiedMinuteAtSync,
                            dossier.halfTimeScoreLabel,
                            match.homeScore,
                            match.awayScore
                        ) {
                            val parsedHt = parseHalfTimePairFromLabel(dossier.halfTimeScoreLabel)
                            val curH = match.homeScore ?: -1
                            val curA = match.awayScore ?: -1
                            parsedHt != null && shouldDisplayHalfTimeScore(
                                status = match.status,
                                liveMinute = matchClockAnchor.verifiedMinuteAtSync,
                                htHome = parsedHt.first,
                                htAway = parsedHt.second,
                                curHome = curH,
                                curAway = curA
                            )
                        }
                        if (showHtBreakdown) {
                            Spacer(modifier = Modifier.height(4.dp))
                            val breakdownText = buildString {
                                append("(${dossier.halfTimeScoreLabel})")
                                dossier.fullTimeScoreLabel?.let { ft ->
                                    append(" • $ft")
                                }
                            }
                            Surface(
                                color = KickoffTurfSurface,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(0.6.dp, KickoffEmeraldBorder)
                            ) {
                                Text(
                                    text = breakdownText,
                                    color = KickoffMistSilver,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                // Away Team Column
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    // Unboxed 56.dp Hero Crest with soft radial ambient backlight matching Kickoff feed
                    TeamCrestImage(
                        badgeUrl = match.awayTeamBadge,
                        teamName = match.awayTeamName,
                        sizeDp = 56
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = match.awayTeamName,
                            color = KickoffFloodlightWhite,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (match.awayRedCards > 0) {
                            Spacer(modifier = Modifier.width(4.dp))
                            RedCardIndicatorBadge(count = match.awayRedCards)
                        }
                    }
                    if (match.status != MatchStatus.UPCOMING || dossier.lineups.isConfirmed) {
                        Text(
                            text = dossier.lineups.awayFormation,
                            color = KickoffMistSilver,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Dual-Stage Regional TV Broadcast & Verified Venue/Referee Metadata Bar + Watch Capsule
            Surface(
                color = KickoffTurfSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    width = 1.dp,
                    color = KickoffEmeraldBorder
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        KickoffBroadcastWaveIcon(
                            tint = KickoffPitchEmerald,
                            size = 15.dp
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = sanitizedChannel.ifBlank { "TV TBA" },
                                    color = if (sanitizedChannel.isBlank()) KickoffSlateMuted else KickoffFloodlightWhite,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!parsedQualityBadge.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Surface(
                                        color = KickoffPitchBlack,
                                        shape = RoundedCornerShape(4.dp),
                                        border = BorderStroke(0.6.dp, KickoffEmeraldBorder)
                                    ) {
                                        Text(
                                            text = parsedQualityBadge,
                                            color = KickoffFloodlightVolt,
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 4.5.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                            val cleanMetadataSubtitle = buildList {
                                val hasRealStadium = match.stadiumName.isNotBlank() &&
                                    !match.stadiumName.equals("Main Stadium", ignoreCase = true) &&
                                    !match.stadiumName.contains("Main Stadium", ignoreCase = true)
                                val hasRealCity = match.cityName.isNotBlank() &&
                                    !match.cityName.equals("International", ignoreCase = true)
                                if (hasRealStadium) {
                                    add(if (hasRealCity) "${match.stadiumName}, ${match.cityName}" else match.stadiumName)
                                } else if (hasRealCity) {
                                    add(match.cityName)
                                }
                                if (dossier.refereeName.isNotBlank() &&
                                    !dossier.refereeName.startsWith("TBA", ignoreCase = true)
                                ) {
                                    add(dossier.refereeName)
                                }
                                if (dossier.attendanceLabel.isNotBlank() &&
                                    !dossier.attendanceLabel.startsWith("TBA", ignoreCase = true)
                                ) {
                                    add(dossier.attendanceLabel)
                                }
                            }.joinToString(" • ").ifBlank {
                                if (distinctStageLabel.isNotBlank()) {
                                    "${match.tournamentName} • $distinctStageLabel"
                                } else {
                                    match.tournamentName
                                }
                            }
                            Text(
                                text = cleanMetadataSubtitle,
                                color = KickoffMistSilver,
                                fontSize = 9.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // State-Aware Broadcast CTA driven by WatchActionResolver; non-playable / "Channels" switches to TV_GUIDE tab in-place
                    val isStreamLaunchAction = resolvedHeaderAction.kind in setOf(
                        WatchActionKind.WATCH_LIVE,
                        WatchActionKind.WATCH_MULTI,
                        WatchActionKind.PRE_MATCH,
                        WatchActionKind.FIND_STREAM
                    )
                    val isWatchCtaPrimary = resolvedHeaderAction.isPrimaryWatch || resolvedHeaderAction.isPlayableAction
                    val ctaLabel = if (isStreamLaunchAction && resolvedHeaderAction.label.isNotBlank()) {
                        resolvedHeaderAction.label
                    } else {
                        "Channels"
                    }
                    Surface(
                        color = if (isWatchCtaPrimary) KickoffPitchEmerald else Color.Transparent,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(
                            width = if (isWatchCtaPrimary) 0.9.dp else 0.85.dp,
                            color = if (isWatchCtaPrimary) KickoffFloodlightVolt.copy(alpha = 0.55f) else KickoffEmeraldBorder
                        ),
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .clip(RoundedCornerShape(50))
                            .tvFocusablePill(
                                accentColor = KickoffFloodlightVolt,
                                shape = RoundedCornerShape(50),
                                onClick = {
                                    if (isStreamLaunchAction) {
                                        onWatchPrimaryChannel()
                                    } else {
                                        onOpenTvGuideTab()
                                    }
                                }
                            )
                            .testTag("match_center_header_watch_btn")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(
                                start = if (isWatchCtaPrimary) 5.dp else 10.dp,
                                end = 12.dp,
                                top = 6.dp,
                                bottom = 6.dp
                            )
                        ) {
                            if (isWatchCtaPrimary) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(KickoffPitchBlack)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "Watch Match",
                                        tint = KickoffFloodlightVolt,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                            } else {
                                Icon(
                                    imageVector = Icons.Default.LiveTv,
                                    contentDescription = "Broadcast Channels",
                                    tint = KickoffMistSilver,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                            }
                            Text(
                                text = ctaLabel,
                                color = if (isWatchCtaPrimary) KickoffPitchBlack else KickoffMistSilver,
                                fontSize = 10.5.sp,
                                fontWeight = if (isWatchCtaPrimary) FontWeight.ExtraBold else FontWeight.Bold,
                                letterSpacing = if (isWatchCtaPrimary) 0.5.sp else 0.2.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RedCardIndicatorBadge(count: Int) {
    Surface(
        color = KickoffLiveCrimson,
        shape = RoundedCornerShape(3.dp)
    ) {
        Text(
            text = if (count > 1) "$count" else "RC",
            color = KickoffFloodlightWhite,
            fontSize = 8.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
        )
    }
}

@Composable
private fun MatchCenterTabBar(
    selectedTab: MatchCenterTab,
    onSelectTab: (MatchCenterTab) -> Unit
) {
    val visibleTabs = remember {
        listOf(
            MatchCenterTab.SUMMARY to "Overview",
            MatchCenterTab.LINEUPS to "Lineups",
            MatchCenterTab.STATS to "Stats",
            MatchCenterTab.H2H_TABLE to "Table & H2H",
            MatchCenterTab.TV_GUIDE to "TV Guide"
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(KickoffTurfSurface)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        visibleTabs.forEach { (tab, label) ->
            val isSelected = tab == selectedTab
            Surface(
                color = if (isSelected) KickoffPitchEmerald else KickoffCanopyElevated,
                shape = RoundedCornerShape(50),
                border = BorderStroke(
                    width = if (isSelected) 1.dp else 0.8.dp,
                    color = if (isSelected) KickoffFloodlightVolt else KickoffEmeraldBorder
                ),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .tvFocusablePill(
                        accentColor = KickoffFloodlightVolt,
                        shape = RoundedCornerShape(50),
                        onClick = { onSelectTab(tab) }
                    )
                    .testTag("match_center_tab_${tab.name.lowercase(Locale.ROOT)}")
            ) {
                Text(
                    text = label,
                    color = if (isSelected) KickoffPitchBlack else KickoffMistSilver,
                    fontSize = 11.sp,
                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                )
            }
        }
    }
}

// =============================================================================
// TAB 1: OVERVIEW (TIMELINE / FORM PREVIEW + WHERE TO WATCH + VENUE STRIP)
// =============================================================================
@Composable
private fun MatchSummaryTabContent(
    dossier: MatchFullDossier,
    onWatchChannel: (String) -> Unit
) {
    val match = dossier.match
    val firstHalfEvents = remember(dossier.timelineEvents) {
        dossier.timelineEvents.filter { it.halfLabel == "1ST HALF" }
    }
    val secondHalfEvents = remember(dossier.timelineEvents) {
        dossier.timelineEvents.filter { it.halfLabel != "1ST HALF" }
    }
    val homeStandingRow = remember(dossier.standingsTable, match.homeTeamName) {
        dossier.standingsTable.firstOrNull {
            it.isHomeTeam || it.teamName.equals(match.homeTeamName, ignoreCase = true)
        }
    }
    val awayStandingRow = remember(dossier.standingsTable, match.awayTeamName) {
        dossier.standingsTable.firstOrNull {
            it.isAwayTeam || it.teamName.equals(match.awayTeamName, ignoreCase = true)
        }
    }
    val effectiveHomeForm = remember(dossier.homeFormLast5, homeStandingRow) {
        dossier.homeFormLast5.ifEmpty { homeStandingRow?.formLast5.orEmpty() }.take(5)
    }
    val effectiveAwayForm = remember(dossier.awayFormLast5, awayStandingRow) {
        dossier.awayFormLast5.ifEmpty { awayStandingRow?.formLast5.orEmpty() }.take(5)
    }
    val hasRealStadium = match.stadiumName.isNotBlank() &&
        !match.stadiumName.equals("Main Stadium", ignoreCase = true) &&
        !match.stadiumName.contains("Main Stadium", ignoreCase = true)
    val hasRealReferee = dossier.refereeName.isNotBlank() &&
        !dossier.refereeName.startsWith("TBA", ignoreCase = true)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (dossier.momentumPoints.isNotEmpty()) {
            item {
                AttackMomentumWaveCard(dossier = dossier)
            }
        }

        if (dossier.matchBuzzInsights.isNotEmpty()) {
            item {
                MatchBuzzInsightsCard(insights = dossier.matchBuzzInsights)
            }
        }

        if (dossier.timelineEvents.isEmpty()) {
            // Compact Pre-Match Form & Standings Preview (when real form or table data exists)
            val hasFormOrStandings = effectiveHomeForm.isNotEmpty() ||
                effectiveAwayForm.isNotEmpty() ||
                homeStandingRow != null ||
                awayStandingRow != null
            if (hasFormOrStandings) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = KickoffTurfSurface),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(0.9.dp, KickoffEmeraldBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "FORM & STANDINGS SNAPSHOT",
                                color = KickoffMistSilver,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.6.sp
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Home Form & Rank
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.Start,
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = if (homeStandingRow != null) {
                                            "#${homeStandingRow.rank} ${match.homeTeamName} (${homeStandingRow.points} pts)"
                                        } else {
                                            match.homeTeamName
                                        },
                                        color = KickoffFloodlightWhite,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (effectiveHomeForm.isNotEmpty()) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            effectiveHomeForm.forEach { code ->
                                                OverviewFormDot(resultCode = code)
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                // Away Form & Rank
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.End,
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = if (awayStandingRow != null) {
                                            "#${awayStandingRow.rank} ${match.awayTeamName} (${awayStandingRow.points} pts)"
                                        } else {
                                            match.awayTeamName
                                        },
                                        color = KickoffFloodlightWhite,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.End,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (effectiveAwayForm.isNotEmpty()) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            effectiveAwayForm.forEach { code ->
                                                OverviewFormDot(resultCode = code)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // 1st Half Section Header
            item {
                TimelineHalfBanner(
                    title = "1ST HALF",
                    scoreBadge = dossier.halfTimeScoreLabel.takeIf { it != "HT - : -" } ?: ""
                )
            }
            items(firstHalfEvents, key = { it.id }) { ev ->
                FlashscoreTimelineEventRow(event = ev)
            }

            if (secondHalfEvents.isNotEmpty() || match.status == MatchStatus.FINISHED) {
                item {
                    TimelineHalfBanner(
                        title = "2ND HALF",
                        scoreBadge = dossier.fullTimeScoreLabel ?: "LIVE ${match.homeScore ?: 0} - ${match.awayScore ?: 0}"
                    )
                }
                items(secondHalfEvents, key = { it.id }) { ev ->
                    FlashscoreTimelineEventRow(event = ev)
                }
            }
        }

        // Clean Regional "WHERE TO WATCH" Card (with Confidence Separation & Non-Regional Backup Row)
        if (dossier.menaBroadcastGuide.isNotEmpty()) {
            item {
                val regionalChannels = remember(dossier.menaBroadcastGuide) {
                    dossier.menaBroadcastGuide.filter { !it.isForeignBackup }
                }
                val foreignBackupChannels = remember(dossier.menaBroadcastGuide) {
                    dossier.menaBroadcastGuide.filter { it.isForeignBackup }
                }
                val allRegionalInferred = remember(regionalChannels) {
                    regionalChannels.isNotEmpty() &&
                        regionalChannels.all { it.confidence == ChannelConfidence.INFERRED }
                }
                val hasConfirmedRegional = remember(regionalChannels) {
                    regionalChannels.any {
                        it.confidence == ChannelConfidence.CONFIRMED ||
                            it.confidence == ChannelConfidence.USER_PLAYLIST
                    }
                }

                Card(
                    colors = CardDefaults.cardColors(containerColor = KickoffTurfSurface),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, KickoffEmeraldBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        if (regionalChannels.isNotEmpty()) {
                            Text(
                                text = "${dossier.countryZone.flagEmoji} WHERE TO WATCH • ${dossier.countryZone.countryName.uppercase()}",
                                color = KickoffMistSilver,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.5.sp
                            )
                            if (allRegionalInferred) {
                                Text(
                                    text = "Typical competition rights · broadcast not yet confirmed",
                                    color = KickoffSlateMuted,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .testTag("kickoff_unconfirmed_rights_note")
                                )
                            } else if (hasConfirmedRegional) {
                                Text(
                                    text = "Confirmed regional & playlist channels",
                                    color = KickoffPitchEmerald.copy(alpha = 0.85f),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(regionalChannels, key = { "regional_${it.channelName}" }) { item ->
                                    val identity = resolveBroadcasterVisualIdentity(item.channelName)
                                    val cleanSuffix = formatCleanBroadcastChannelSuffix(
                                        item.channelName,
                                        identity.providerShortTag
                                    )
                                    val isInferredMixed = hasConfirmedRegional &&
                                        item.confidence == ChannelConfidence.INFERRED
                                    Surface(
                                        color = if (isInferredMixed) {
                                            identity.containerColor.copy(alpha = 0.65f)
                                        } else {
                                            identity.containerColor
                                        },
                                        shape = RoundedCornerShape(9.dp),
                                        border = BorderStroke(
                                            0.9.dp,
                                            if (isInferredMixed) KickoffEmeraldBorder else identity.borderColor
                                        ),
                                        modifier = Modifier.tvFocusablePill(
                                            accentColor = KickoffFloodlightVolt,
                                            shape = RoundedCornerShape(9.dp),
                                            onClick = { onWatchChannel(item.channelName) }
                                        )
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                        ) {
                                            Surface(
                                                color = KickoffPitchBlack.copy(alpha = 0.48f),
                                                shape = RoundedCornerShape(5.dp),
                                                border = BorderStroke(0.7.dp, identity.borderColor)
                                            ) {
                                                Text(
                                                    text = identity.providerShortTag,
                                                    color = identity.textColor,
                                                    fontSize = 8.5.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = cleanSuffix,
                                                color = identity.textColor,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                            if (isInferredMixed) {
                                                Spacer(modifier = Modifier.width(5.dp))
                                                Text(
                                                    text = "TYPICAL",
                                                    color = KickoffMistSilver.copy(alpha = 0.78f),
                                                    fontSize = 8.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (foreignBackupChannels.isNotEmpty()) {
                            if (regionalChannels.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                HorizontalDivider(color = KickoffEmeraldBorder.copy(alpha = 0.55f))
                                Spacer(modifier = Modifier.height(10.dp))
                            }
                            Text(
                                text = "OTHER PLAYLIST FEEDS (NON-REGIONAL)",
                                color = KickoffSlateMuted,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.5.sp
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.testTag("kickoff_foreign_playlist_row")
                            ) {
                                items(foreignBackupChannels, key = { "foreign_${it.channelName}" }) { item ->
                                    val identity = resolveBroadcasterVisualIdentity(item.channelName)
                                    val cleanSuffix = formatCleanBroadcastChannelSuffix(
                                        item.channelName,
                                        identity.providerShortTag
                                    )
                                    Surface(
                                        color = KickoffPitchBlack.copy(alpha = 0.52f),
                                        shape = RoundedCornerShape(9.dp),
                                        border = BorderStroke(0.85.dp, KickoffEmeraldBorder),
                                        modifier = Modifier.tvFocusablePill(
                                            accentColor = KickoffFloodlightVolt,
                                            shape = RoundedCornerShape(9.dp),
                                            onClick = { onWatchChannel(item.channelName) }
                                        )
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                        ) {
                                            Surface(
                                                color = KickoffTurfSurface,
                                                shape = RoundedCornerShape(5.dp),
                                                border = BorderStroke(0.65.dp, KickoffSlateMuted.copy(alpha = 0.5f))
                                            ) {
                                                Text(
                                                    text = identity.providerShortTag,
                                                    color = KickoffMistSilver,
                                                    fontSize = 8.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = cleanSuffix,
                                                color = KickoffMistSilver,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold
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

        // Compact Single-Line Venue & Officials Strip (Only when real stadium or referee exists)
        if (hasRealStadium || hasRealReferee) {
            item {
                val venueAndOfficialsText = buildList {
                    if (hasRealStadium) {
                        add("🏟 ${match.stadiumName}")
                    }
                    if (hasRealReferee) {
                        add("Ref: ${dossier.refereeName}")
                    }
                }.joinToString(" • ")

                Surface(
                    color = KickoffTurfSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.8.dp, KickoffEmeraldBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = venueAndOfficialsText,
                        color = KickoffMistSilver,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun OverviewFormDot(resultCode: String) {
    val normalized = resultCode.trim().uppercase(Locale.ROOT)
    val dotColor = when (normalized) {
        "W" -> KickoffPitchEmerald
        "D" -> KickoffTrophyGold
        "L" -> KickoffLiveCrimson
        else -> KickoffSlateMuted
    }
    Surface(
        color = dotColor.copy(alpha = 0.2f),
        shape = RoundedCornerShape(5.dp),
        border = BorderStroke(0.8.dp, dotColor),
        modifier = Modifier.size(19.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = normalized.take(1).ifBlank { "-" },
                color = dotColor,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
private fun TimelineHalfBanner(
    title: String,
    scoreBadge: String
) {
    Surface(
        color = KickoffStadiumForest,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(0.8.dp, KickoffEmeraldBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = KickoffFloodlightWhite,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold
            )
            if (scoreBadge.isNotBlank()) {
                Text(
                    text = scoreBadge,
                    color = KickoffFloodlightVolt,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

internal fun formatCleanTimelineEventSubtitle(event: MatchTimelineEvent): String {
    val cleanSecondary = event.secondaryPlayer.trim()
    val rawDetail = event.detailNote.trim()

    // Substitutions: show clean "OUT: <Player>" when available without redundant "· <Player> Substitution"
    if (event.eventType == MatchEventType.SUBSTITUTION) {
        return if (cleanSecondary.isNotBlank()) cleanSecondary else "Substitution"
    }

    fun stripPlayerPrefix(text: String, playerLabel: String): String {
        val bareName = playerLabel
            .removePrefix("IN:")
            .removePrefix("OUT:")
            .removePrefix("Assist:")
            .trim()
        if (bareName.isBlank() || text.isBlank()) return text
        var updated = text.replace(bareName, "", ignoreCase = true)
        // Also strip surname-only prefix if followed directly by event keyword (e.g., "Suárez Goal")
        val lastToken = bareName.split(Regex("\\s+")).lastOrNull()?.takeIf { it.length >= 3 }
        if (lastToken != null && updated.contains(lastToken, ignoreCase = true)) {
            updated = updated.replace(Regex("(?i)\\b${Regex.escape(lastToken)}\\b"), "")
        }
        return updated.trim { it.isWhitespace() || it == '-' || it == '–' || it == '•' || it == '·' || it == ':' || it == ',' }
    }

    var cleanedDetail = rawDetail
    cleanedDetail = stripPlayerPrefix(cleanedDetail, event.primaryPlayer)
    cleanedDetail = stripPlayerPrefix(cleanedDetail, cleanSecondary)
    cleanedDetail = cleanedDetail
        .replace(Regex("\\s+"), " ")
        .trim { it.isWhitespace() || it == '-' || it == '–' || it == '•' || it == '·' || it == ':' || it == ',' }

    // Canonicalize trailing event keywords when upstream shortText still had an abbreviated/accented player prefix
    cleanedDetail = when (event.eventType) {
        MatchEventType.YELLOW_CARD -> when {
            cleanedDetail.contains("second yellow", ignoreCase = true) -> "Second Yellow"
            cleanedDetail.isBlank() || cleanedDetail.endsWith("yellow card", ignoreCase = true) -> "Yellow Card"
            else -> cleanedDetail
        }
        MatchEventType.RED_CARD -> when {
            cleanedDetail.contains("second yellow", ignoreCase = true) -> "Second Yellow · Red Card"
            cleanedDetail.isBlank() || cleanedDetail.endsWith("red card", ignoreCase = true) -> "Red Card"
            else -> cleanedDetail
        }
        MatchEventType.PENALTY_GOAL -> when {
            cleanedDetail.isBlank() || cleanedDetail.contains("penalty", ignoreCase = true) -> "Penalty"
            else -> cleanedDetail
        }
        MatchEventType.OWN_GOAL -> "Own Goal"
        MatchEventType.GOAL -> when {
            cleanedDetail.isBlank() ||
                cleanedDetail.equals("Normal Goal", ignoreCase = true) ||
                cleanedDetail.equals("Official Match Feed", ignoreCase = true) ||
                cleanedDetail.equals("Goal", ignoreCase = true) -> "Goal"
            cleanedDetail.contains("penalty", ignoreCase = true) -> "Penalty"
            cleanedDetail.contains("own goal", ignoreCase = true) -> "Own Goal"
            cleanedDetail.contains("header", ignoreCase = true) -> "Header"
            cleanedDetail.contains("free kick", ignoreCase = true) -> "Free Kick"
            cleanedDetail.endsWith(" goal", ignoreCase = true) -> "Goal"
            else -> cleanedDetail
        }
        MatchEventType.SUBSTITUTION -> "Substitution"
        MatchEventType.VAR_DECISION -> cleanedDetail.ifBlank { "VAR Decision" }
    }

    return listOf(cleanSecondary, cleanedDetail)
        .filter { it.isNotBlank() }
        .distinctBy { it.lowercase(Locale.ROOT) }
        .joinToString(" • ")
}

@Composable
private fun FlashscoreTimelineEventRow(
    event: MatchTimelineEvent
) {
    val isHome = event.teamSide == MatchTeamSide.HOME
    val cleanSubtitle = remember(event.id, event.primaryPlayer, event.secondaryPlayer, event.detailNote, event.eventType) {
        formatCleanTimelineEventSubtitle(event)
    }
    Surface(
        color = KickoffTurfSurface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(0.6.dp, KickoffEmeraldBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Central timeline spine
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(1.dp)
                    .height(36.dp)
                    .background(KickoffRowDivider)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (isHome) Arrangement.Start else Arrangement.End
            ) {
                if (isHome) {
                    TimelineMinutePill(event.minuteLabel)
                    Spacer(modifier = Modifier.width(8.dp))
                    TimelineEventBadge(event.eventType)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = event.primaryPlayer,
                                color = KickoffFloodlightWhite,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            if (event.runningScore.isNotBlank()) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    color = KickoffPitchEmerald,
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = event.runningScore,
                                        color = KickoffPitchBlack,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        if (cleanSubtitle.isNotBlank()) {
                            Text(
                                text = cleanSubtitle,
                                color = KickoffMistSilver,
                                fontSize = 10.sp
                            )
                        }
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (event.runningScore.isNotBlank()) {
                                Surface(
                                    color = KickoffPitchEmerald,
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = event.runningScore,
                                        color = KickoffPitchBlack,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(
                                text = event.primaryPlayer,
                                color = KickoffFloodlightWhite,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        if (cleanSubtitle.isNotBlank()) {
                            Text(
                                text = cleanSubtitle,
                                color = KickoffMistSilver,
                                fontSize = 10.sp,
                                textAlign = TextAlign.End
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    TimelineEventBadge(event.eventType)
                    Spacer(modifier = Modifier.width(8.dp))
                    TimelineMinutePill(event.minuteLabel)
                }
            }
        }
    }
}

@Composable
private fun TimelineMinutePill(minuteLabel: String) {
    Surface(
        color = KickoffGlassWell,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(0.6.dp, KickoffEmeraldBorder)
    ) {
        Text(
            text = minuteLabel,
            color = KickoffFloodlightVolt,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            style = TabularNumeralTextStyle,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun TimelineEventBadge(type: MatchEventType) {
    when (type) {
        MatchEventType.GOAL, MatchEventType.PENALTY_GOAL, MatchEventType.OWN_GOAL -> {
            Surface(
                color = KickoffStadiumForest,
                shape = CircleShape,
                border = BorderStroke(1.dp, KickoffPitchEmerald),
                modifier = Modifier.size(24.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    KickoffMatchGoalBallIcon(
                        modifier = Modifier.size(14.dp),
                        tint = KickoffFloodlightWhite,
                        accentColor = KickoffFloodlightVolt
                    )
                }
            }
        }
        MatchEventType.YELLOW_CARD -> {
            KickoffSoccerCardIcon(
                color = KickoffTrophyGold,
                size = 16.dp
            )
        }
        MatchEventType.RED_CARD -> {
            KickoffSoccerCardIcon(
                color = KickoffLiveCrimson,
                size = 16.dp
            )
        }
        MatchEventType.SUBSTITUTION -> {
            Surface(
                color = KickoffGlassWell,
                shape = CircleShape,
                border = BorderStroke(0.8.dp, KickoffEmeraldBorder),
                modifier = Modifier.size(24.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    KickoffSubDualArrowIcon(
                        inColor = KickoffPitchEmerald,
                        outColor = KickoffLiveCrimson,
                        size = 14.dp
                    )
                }
            }
        }
        MatchEventType.VAR_DECISION -> {
            Surface(
                color = KickoffVoltGlow,
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(0.8.dp, KickoffFloodlightVolt)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    KickoffVarMonitorIcon(
                        modifier = Modifier.size(11.dp),
                        tint = KickoffFloodlightVolt
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "VAR",
                        color = KickoffFloodlightVolt,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

@Composable
private fun MatchInfoKeyValueRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, color = KickoffMistSilver, fontSize = 11.sp)
        Text(
            text = value,
            color = KickoffFloodlightWhite,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End
        )
    }
}

// =============================================================================
// TAB 2: LINEUPS (2D TACTICAL PITCH WITH FOREST/TURF STRIPES & VOLT MVP BADGES)
// =============================================================================
private enum class PitchTeamFilterMode(val label: String) {
    HOME_ONLY("HOME XI"),
    AWAY_ONLY("AWAY XI"),
    BOTH("BOTH (22)")
}

@Composable
private fun MatchLineups2DPitchTabContent(
    dossier: MatchFullDossier,
    onRefreshLineups: () -> Unit = {}
) {
    val context = LocalContext.current
    val isTvEdition = remember(context) { EditionResolver.resolveEdition(context) == SetPlayEdition.TV }
    val lineups = dossier.lineups
    val match = dossier.match
    val isPlayedOrLive = match.status == MatchStatus.LIVE ||
        match.status == MatchStatus.HALFTIME ||
        match.status == MatchStatus.FINISHED
    val hasPitchLineups = lineups.availability != LineupAvailability.UNAVAILABLE &&
        lineups.homeStartingXI.isNotEmpty() &&
        lineups.awayStartingXI.isNotEmpty()

    var pitchFilterMode by remember { mutableStateOf(PitchTeamFilterMode.HOME_ONLY) }
    var showPassingNetwork by remember { mutableStateOf(false) }

    val activeTeamStarters = when (pitchFilterMode) {
        PitchTeamFilterMode.HOME_ONLY -> lineups.homeStartingXI
        PitchTeamFilterMode.AWAY_ONLY -> lineups.awayStartingXI
        PitchTeamFilterMode.BOTH -> lineups.homeStartingXI + lineups.awayStartingXI
    }
    val defaultSpotlightPlayer = remember(lineups, pitchFilterMode) {
        activeTeamStarters.firstOrNull { it.isMvp }
            ?: activeTeamStarters.maxByOrNull { it.rating }
            ?: activeTeamStarters.lastOrNull()
    }
    var inspectedPlayer by remember(lineups, pitchFilterMode) {
        mutableStateOf<PitchPlayerNode?>(defaultSpotlightPlayer)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Dual Team Switcher Header + Honest Lineup Availability Status Pill
        item {
            Surface(
                color = KickoffTurfSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, KickoffEmeraldBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            val badgeColor = when (lineups.availability) {
                                LineupAvailability.OFFICIAL -> KickoffPitchEmerald
                                LineupAvailability.UNCONFIRMED -> KickoffTrophyGold
                                LineupAvailability.UNAVAILABLE -> KickoffMistSilver
                            }
                            val statusText = when (lineups.availability) {
                                LineupAvailability.OFFICIAL -> "✓ OFFICIAL LINEUPS"
                                LineupAvailability.UNCONFIRMED -> "UNCONFIRMED XI"
                                LineupAvailability.UNAVAILABLE -> "LINEUPS PENDING"
                            }
                            Surface(
                                color = if (lineups.availability == LineupAvailability.OFFICIAL) KickoffStadiumForest else KickoffPitchBlack,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(0.8.dp, badgeColor)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.5.dp)
                                ) {
                                    Icon(
                                        imageVector = if (lineups.availability == LineupAvailability.OFFICIAL) Icons.Default.EmojiEvents else Icons.Default.Schedule,
                                        contentDescription = null,
                                        tint = badgeColor,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = statusText,
                                        color = if (lineups.availability == LineupAvailability.OFFICIAL) KickoffFloodlightWhite else KickoffMistSilver,
                                        fontSize = if (isTvEdition) 12.sp else 9.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                            if (lineups.ratingSourceLabel.isNotBlank()) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = lineups.ratingSourceLabel,
                                    color = KickoffMistSilver,
                                    fontSize = if (isTvEdition) 12.sp else 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (hasPitchLineups) {
                            // Tactical Passing Links toggle pill
                            Surface(
                                color = if (showPassingNetwork) KickoffPitchEmerald else KickoffPitchBlack,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(
                                    0.7.dp,
                                    if (showPassingNetwork) KickoffFloodlightVolt else KickoffEmeraldBorder
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .tvFocusablePill(
                                        accentColor = KickoffFloodlightVolt,
                                        shape = RoundedCornerShape(50),
                                        onClick = { showPassingNetwork = !showPassingNetwork }
                                    )
                                    .testTag("toggle_passing_links_btn")
                            ) {
                                Text(
                                    text = if (showPassingNetwork) "LINKS: ON" else "LINKS: OFF",
                                    color = if (showPassingNetwork) KickoffPitchBlack else KickoffMistSilver,
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.5.dp)
                                )
                            }
                        }
                    }

                    if (hasPitchLineups) {
                        // Segmented Team Switcher: [ Home Team | Away Team | 22 View ]
                        Surface(
                            color = KickoffPitchBlack,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.8.dp, KickoffEmeraldBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // HOME TEAM XI TAB
                                val isHomeSelected = pitchFilterMode == PitchTeamFilterMode.HOME_ONLY
                                Surface(
                                    color = if (isHomeSelected) KickoffPitchEmerald else Color.Transparent,
                                    shape = RoundedCornerShape(9.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(9.dp))
                                        .tvFocusableControl(
                                            accentColor = KickoffFloodlightVolt,
                                            shape = RoundedCornerShape(9.dp),
                                            focusedScale = 1.04f,
                                            onClick = { pitchFilterMode = PitchTeamFilterMode.HOME_ONLY }
                                        )
                                        .testTag("pitch_mode_home_only")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp, horizontal = 6.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        TeamCrestImage(
                                            badgeUrl = match.homeTeamBadge,
                                            teamName = match.homeTeamName,
                                            sizeDp = 16
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = "${match.homeTeamName} XI",
                                            color = if (isHomeSelected) KickoffPitchBlack else KickoffMistSilver,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                // AWAY TEAM XI TAB
                                val isAwaySelected = pitchFilterMode == PitchTeamFilterMode.AWAY_ONLY
                                Surface(
                                    color = if (isAwaySelected) KickoffStadiumForest else Color.Transparent,
                                    shape = RoundedCornerShape(9.dp),
                                    border = if (isAwaySelected) BorderStroke(0.9.dp, KickoffFloodlightVolt) else null,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(9.dp))
                                        .tvFocusableControl(
                                            accentColor = KickoffFloodlightVolt,
                                            shape = RoundedCornerShape(9.dp),
                                            focusedScale = 1.04f,
                                            onClick = { pitchFilterMode = PitchTeamFilterMode.AWAY_ONLY }
                                        )
                                        .testTag("pitch_mode_away_only")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp, horizontal = 6.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        TeamCrestImage(
                                            badgeUrl = match.awayTeamBadge,
                                            teamName = match.awayTeamName,
                                            sizeDp = 16
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = "${match.awayTeamName} XI",
                                            color = if (isAwaySelected) KickoffFloodlightWhite else KickoffMistSilver,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                // STACKED 3D DUAL VIEW TAB
                                val isBothSelected = pitchFilterMode == PitchTeamFilterMode.BOTH
                                Surface(
                                    color = if (isBothSelected) KickoffCanopyElevated else Color.Transparent,
                                    shape = RoundedCornerShape(9.dp),
                                    border = if (isBothSelected) BorderStroke(0.9.dp, KickoffPitchEmerald) else null,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(9.dp))
                                        .tvFocusableControl(
                                            accentColor = KickoffFloodlightVolt,
                                            shape = RoundedCornerShape(9.dp),
                                            focusedScale = 1.04f,
                                            onClick = { pitchFilterMode = PitchTeamFilterMode.BOTH }
                                        )
                                        .testTag("pitch_mode_both")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                                    ) {
                                        KickoffTacticalPitchIcon(
                                            modifier = Modifier.size(13.dp),
                                            tint = if (isBothSelected) KickoffFloodlightVolt else KickoffMistSilver
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "Stacked 3D Dual View",
                                            color = if (isBothSelected) KickoffFloodlightWhite else KickoffMistSilver,
                                            fontSize = 9.5.sp,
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
        }

        // Honest, 10-foot-readable Empty State with D-pad-focusable Refresh Lineups action when unavailable
        if (!hasPitchLineups) {
            item {
                val emptyHeadline = lineups.lineupStatusHeadline.ifBlank { "Lineups not published yet" }
                val emptySubtext = lineups.lineupStatusSubtext.ifBlank {
                    "Official starting XIs typically arrive 45-60 minutes before kickoff."
                }
                Surface(
                    color = KickoffTurfSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(
                        width = 1.2.dp,
                        brush = Brush.horizontalGradient(
                            listOf(KickoffStadiumForest, KickoffPitchEmerald)
                        )
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("match_center_lineups_empty")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(if (isTvEdition) 22.dp else 18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                                tint = KickoffPitchEmerald,
                                modifier = Modifier.size(if (isTvEdition) 24.dp else 20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = emptyHeadline,
                                color = KickoffFloodlightWhite,
                                fontSize = if (isTvEdition) 17.sp else 15.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Text(
                            text = emptySubtext,
                            color = KickoffMistSilver,
                            fontSize = if (isTvEdition) 14.sp else 12.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "${match.homeTeamName} vs ${match.awayTeamName}",
                            color = KickoffSlateMuted,
                            fontSize = if (isTvEdition) 13.sp else 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        // D-pad focusable action button preventing TV focus trap on empty lineups
                        Surface(
                            color = KickoffPitchEmerald,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, KickoffFloodlightVolt.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .tvFocusableControl(
                                    accentColor = KickoffFloodlightVolt,
                                    shape = RoundedCornerShape(10.dp),
                                    focusedScale = 1.04f,
                                    onClick = onRefreshLineups
                                )
                                .testTag("match_center_refresh_lineups_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Refresh Lineups",
                                    tint = KickoffPitchBlack,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Refresh Lineups",
                                    color = KickoffPitchBlack,
                                    fontSize = if (isTvEdition) 14.sp else 13.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }

            if (lineups.homeCoach.isNotBlank() || lineups.awayCoach.isNotBlank()) {
                item {
                    SeparatedManagerCard(
                        match = match,
                        lineups = lineups,
                        filterMode = pitchFilterMode
                    )
                }
            }
        } else {
            // 2. 2D/3D Perspective Stadium Pitch with Alternating Forest/Turf Stripes
            item {
                TacticalPitch2DView(
                    match = match,
                    lineups = lineups,
                    filterMode = pitchFilterMode,
                    showPassingNetwork = showPassingNetwork,
                    isPlayedOrLive = isPlayedOrLive,
                    selectedPlayer = inspectedPlayer,
                    onSelectPlayer = { inspectedPlayer = it }
                )
            }

            // 3. Official 1-Hour Pre-Match Lineup Release Notice Banner
            item {
                OfficialLineupTimingBanner(
                    lineups = lineups,
                    isPlayedOrLive = isPlayedOrLive
                )
            }

            // 4. Tapped Player Tactical Dossier Spotlight Card
            inspectedPlayer?.let { player ->
                item {
                    val isHomePlayer = lineups.homeStartingXI.any { it.playerId == player.playerId } ||
                        lineups.homeBench.any { it.playerId == player.playerId }
                    PlayerTacticalSpotlightCard(
                        player = player,
                        teamName = if (isHomePlayer) match.homeTeamName else match.awayTeamName,
                        teamBadge = if (isHomePlayer) match.homeTeamBadge else match.awayTeamBadge,
                        isHomeTeam = isHomePlayer,
                        isPlayedOrLive = isPlayedOrLive
                    )
                }
            }

            // 5. Tactical Recommendations & Team DNA Card
            item {
                TeamTacticalRecommendationsCard(
                    match = match,
                    lineups = lineups,
                    filterMode = pitchFilterMode,
                    isPlayedOrLive = isPlayedOrLive,
                    onSelectPlayer = { inspectedPlayer = it }
                )
            }

            // 6. Separated Manager / Head Coach Card
            item {
                SeparatedManagerCard(
                    match = match,
                    lineups = lineups,
                    filterMode = pitchFilterMode
                )
            }

            // 7. Separated Substitutes Bench
            item {
                SeparatedSubstitutesBenchCard(
                    match = match,
                    lineups = lineups,
                    filterMode = pitchFilterMode,
                    isPlayedOrLive = isPlayedOrLive,
                    inspectedPlayer = inspectedPlayer,
                    onSelectPlayer = { inspectedPlayer = it }
                )
            }
        }

        // 8. Separated Missing / Injured / Suspended Players
        val filteredMissing = when (pitchFilterMode) {
            PitchTeamFilterMode.HOME_ONLY -> lineups.missingPlayers.filter { it.teamSide == MatchTeamSide.HOME }
            PitchTeamFilterMode.AWAY_ONLY -> lineups.missingPlayers.filter { it.teamSide == MatchTeamSide.AWAY }
            PitchTeamFilterMode.BOTH -> lineups.missingPlayers
        }
        if (filteredMissing.isNotEmpty()) {
            item {
                Surface(
                    color = KickoffTurfSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(0.8.dp, KickoffLiveCrimson.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = KickoffLiveCrimson,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "MISSING & INJURED PLAYERS",
                                color = KickoffLiveCrimson,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp
                            )
                        }
                        filteredMissing.forEach { missing ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    PlayerCircularAvatarMedallion(
                                        photoUrl = "",
                                        playerName = missing.playerName,
                                        jerseyNumber = 0,
                                        primaryColor = if (missing.teamSide == MatchTeamSide.HOME) KickoffStadiumForest else KickoffCanopyElevated,
                                        ringColor = KickoffLiveCrimson,
                                        sizeDp = 34
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = "${missing.playerName} (${missing.positionCode})",
                                            color = KickoffFloodlightWhite,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${if (missing.teamSide == MatchTeamSide.HOME) match.homeTeamName else match.awayTeamName} • ${missing.reason}",
                                            color = KickoffMistSilver,
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                                Surface(
                                    color = KickoffCrimsonGlow,
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(0.6.dp, KickoffLiveCrimson)
                                ) {
                                    Text(
                                        text = missing.statusBadge,
                                        color = KickoffFloodlightWhite,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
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

@Composable
private fun OfficialLineupTimingBanner(
    lineups: MatchLineupsData,
    isPlayedOrLive: Boolean
) {
    val accentColor = when {
        isPlayedOrLive -> KickoffPitchEmerald
        lineups.isConfirmed -> KickoffFloodlightVolt
        else -> KickoffMistSilver
    }
    Surface(
        color = KickoffTurfSurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(0.8.dp, KickoffEmeraldBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = KickoffStadiumForest,
                shape = CircleShape,
                border = BorderStroke(0.8.dp, accentColor.copy(alpha = 0.6f)),
                modifier = Modifier.size(32.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (lineups.isConfirmed || isPlayedOrLive) Icons.Default.EmojiEvents else Icons.Default.Schedule,
                        contentDescription = null,
                        tint = KickoffPitchEmerald,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = lineups.lineupStatusHeadline,
                    color = KickoffFloodlightWhite,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = lineups.lineupStatusSubtext,
                    color = KickoffMistSilver,
                    fontSize = 10.sp,
                    lineHeight = 13.5.sp
                )
            }
        }
    }
}

@Composable
private fun TeamTacticalRecommendationsCard(
    match: FootballMatch,
    lineups: MatchLineupsData,
    filterMode: PitchTeamFilterMode,
    isPlayedOrLive: Boolean,
    onSelectPlayer: (PitchPlayerNode) -> Unit
) {
    val isHomeFocus = filterMode != PitchTeamFilterMode.AWAY_ONLY
    val teamName = if (isHomeFocus) match.homeTeamName else match.awayTeamName
    val formation = if (isHomeFocus) lineups.homeFormation else lineups.awayFormation
    val starters = if (isHomeFocus) lineups.homeStartingXI else lineups.awayStartingXI
    val avgRating = if (isHomeFocus) lineups.homeAvgRating else lineups.awayAvgRating
    val keyPlayer = remember(starters) {
        starters.maxByOrNull { it.rating + it.goals * 0.3 }
    }
    val tacticalStyle = remember(formation) {
        when {
            formation.startsWith("4-2-3-1") -> "Double Pivot Build-Up • Half-Space #10 Overload"
            formation.startsWith("4-3-3") -> "High-Pressing Wing Triangles • Inverted Full-Backs"
            formation.startsWith("3-5-2") || formation.startsWith("3-4-") -> "3-Back Wing-Back Width • Central Box Overload"
            else -> "Compact Mid-Block • Rapid Vertical Transitions"
        }
    }

    Surface(
        color = KickoffTurfSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(0.9.dp, KickoffEmeraldBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = KickoffFloodlightVolt,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "TACTICAL INSIGHTS • ${teamName.uppercase()}",
                        color = KickoffMistSilver,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.7.sp
                    )
                }
                Surface(
                    color = KickoffStadiumForest,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(0.7.dp, KickoffEmeraldBorder)
                ) {
                    Text(
                        text = "${if (isPlayedOrLive) "LIVE XI AVG" else "FORM INDEX"} ${String.format(Locale.US, "%.2f", avgRating)}",
                        color = KickoffFloodlightWhite,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }

            Text(
                text = "System: $formation • $tacticalStyle",
                color = KickoffFloodlightWhite,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )

            if (keyPlayer != null) {
                Surface(
                    color = KickoffPitchBlack,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.6.dp, KickoffEmeraldBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectPlayer(keyPlayer) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            PlayerCircularAvatarMedallion(
                                photoUrl = keyPlayer.photoUrl,
                                playerName = keyPlayer.name,
                                jerseyNumber = keyPlayer.jerseyNumber,
                                primaryColor = if (isHomeFocus) KickoffPitchEmerald else KickoffStadiumForest,
                                ringColor = KickoffFloodlightVolt,
                                sizeDp = 32
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Key Focal Point: ${keyPlayer.name} (#${keyPlayer.jerseyNumber})",
                                    color = KickoffFloodlightWhite,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = "Primary creative hub in the ${keyPlayer.positionCode} zone • Tap to inspect",
                                    color = KickoffMistSilver,
                                    fontSize = 9.5.sp
                                )
                            }
                        }
                        if (keyPlayer.rating > 0.0) {
                            Surface(
                                color = KickoffFloodlightVolt,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "★ ${String.format(Locale.US, "%.1f", keyPlayer.rating)}",
                                    color = KickoffPitchBlack,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.5.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeparatedManagerCard(
    match: FootballMatch,
    lineups: MatchLineupsData,
    filterMode: PitchTeamFilterMode
) {
    Surface(
        color = KickoffTurfSurface,
        shape = RoundedCornerShape(13.dp),
        border = BorderStroke(0.8.dp, KickoffEmeraldBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        when (filterMode) {
            PitchTeamFilterMode.HOME_ONLY, PitchTeamFilterMode.AWAY_ONLY -> {
                val isHome = filterMode == PitchTeamFilterMode.HOME_ONLY
                val teamName = if (isHome) match.homeTeamName else match.awayTeamName
                val teamBadge = if (isHome) match.homeTeamBadge else match.awayTeamBadge
                val coachName = if (isHome) lineups.homeCoach else lineups.awayCoach
                val formation = if (isHome) lineups.homeFormation else lineups.awayFormation
                val showFormation = match.status != MatchStatus.UPCOMING || lineups.isConfirmed
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TeamCrestImage(
                            badgeUrl = teamBadge,
                            teamName = teamName,
                            sizeDp = 32
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "MANAGER / HEAD COACH",
                                color = KickoffMistSilver,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.7.sp
                            )
                            Text(
                                text = coachName,
                                color = KickoffFloodlightWhite,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                    if (showFormation) {
                        Surface(
                            color = KickoffStadiumForest,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(0.8.dp, KickoffEmeraldBorder)
                        ) {
                            Text(
                                text = formation.toCharArray().joinToString(" "),
                                color = KickoffFloodlightWhite,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
            PitchTeamFilterMode.BOTH -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${match.homeTeamName.uppercase()} COACH",
                            color = KickoffMistSilver,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = lineups.homeCoach,
                            color = KickoffFloodlightWhite,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.Groups,
                        contentDescription = null,
                        tint = KickoffPitchEmerald,
                        modifier = Modifier
                            .padding(horizontal = 8.dp)
                            .size(20.dp)
                    )
                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "${match.awayTeamName.uppercase()} COACH",
                            color = KickoffMistSilver,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = lineups.awayCoach,
                            color = KickoffFloodlightWhite,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SeparatedSubstitutesBenchCard(
    match: FootballMatch,
    lineups: MatchLineupsData,
    filterMode: PitchTeamFilterMode,
    isPlayedOrLive: Boolean,
    inspectedPlayer: PitchPlayerNode?,
    onSelectPlayer: (PitchPlayerNode) -> Unit
) {
    Surface(
        color = KickoffTurfSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(0.8.dp, KickoffEmeraldBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val headerTitle = when (filterMode) {
                PitchTeamFilterMode.HOME_ONLY -> "${match.homeTeamName.uppercase()} SUBSTITUTES BENCH"
                PitchTeamFilterMode.AWAY_ONLY -> "${match.awayTeamName.uppercase()} SUBSTITUTES BENCH"
                PitchTeamFilterMode.BOTH -> "SUBSTITUTES BENCH (BOTH TEAMS)"
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = headerTitle,
                    color = KickoffFloodlightWhite,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.7.sp
                )
                Text(
                    text = "Tap player for details",
                    color = KickoffMistSilver,
                    fontSize = 9.5.sp
                )
            }
            HorizontalDivider(color = KickoffEmeraldBorder)

            when (filterMode) {
                PitchTeamFilterMode.HOME_ONLY, PitchTeamFilterMode.AWAY_ONLY -> {
                    val isHome = filterMode == PitchTeamFilterMode.HOME_ONLY
                    val benchList = if (isHome) lineups.homeBench else lineups.awayBench
                    val rows = benchList.chunked(2)
                    rows.forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { sub ->
                                Box(modifier = Modifier.weight(1f)) {
                                    BenchPlayerCell(
                                        player = sub,
                                        isHome = isHome,
                                        showLiveRating = isPlayedOrLive,
                                        isSelected = inspectedPlayer?.playerId == sub.playerId,
                                        onClick = { onSelectPlayer(sub) }
                                    )
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
                PitchTeamFilterMode.BOTH -> {
                    val maxBenchRows = maxOf(lineups.homeBench.size, lineups.awayBench.size)
                    for (idx in 0 until maxBenchRows) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val homeSub = lineups.homeBench.getOrNull(idx)
                            val awaySub = lineups.awayBench.getOrNull(idx)

                            Box(modifier = Modifier.weight(1f)) {
                                if (homeSub != null) {
                                    BenchPlayerCell(
                                        player = homeSub,
                                        isHome = true,
                                        showLiveRating = isPlayedOrLive,
                                        isSelected = inspectedPlayer?.playerId == homeSub.playerId,
                                        onClick = { onSelectPlayer(homeSub) }
                                    )
                                }
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                if (awaySub != null) {
                                    BenchPlayerCell(
                                        player = awaySub,
                                        isHome = false,
                                        showLiveRating = isPlayedOrLive,
                                        isSelected = inspectedPlayer?.playerId == awaySub.playerId,
                                        onClick = { onSelectPlayer(awaySub) }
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

private fun ratingBadgeColor(rating: Double): Color = when {
    rating >= 8.0 -> KickoffPitchEmerald
    rating >= 7.0 -> KickoffStadiumForest
    rating >= 6.5 -> KickoffCanopyElevated
    else -> KickoffTurfSurface
}

internal const val PLAYER_IMAGE_STANDARD_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

internal fun shouldAttachSofascoreReferer(url: String): Boolean {
    val trimmed = url.trim()
    if (trimmed.isBlank()) return false
    val host = runCatching { android.net.Uri.parse(trimmed).host?.lowercase(Locale.ROOT).orEmpty() }
        .getOrDefault("")
    return host == "sofascore.com" || host.endsWith(".sofascore.com")
}

internal fun buildPlayerPortraitImageRequest(
    context: android.content.Context,
    photoUrl: String,
    targetPx: Int
): ImageRequest? {
    val trimmed = photoUrl.trim()
    if (trimmed.isBlank()) return null
    val builder = ImageRequest.Builder(context)
        .data(trimmed)
        .size(targetPx, targetPx)
        .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
        .diskCachePolicy(coil.request.CachePolicy.ENABLED)
        .addHeader("User-Agent", PLAYER_IMAGE_STANDARD_USER_AGENT)
        .crossfade(true)
    if (shouldAttachSofascoreReferer(trimmed)) {
        builder.addHeader("Referer", "https://www.sofascore.com/")
    }
    return builder.build()
}

/**
 * Computes calibrated normalized `(xFraction, yFraction)` coordinates for a tactical pitch node
 * across 3-4-3, 4-3-3, 4-2-3-1, 3-5-2, 5-3-2, 4-4-2, and 4-1-4-1 formations so top strikers never
 * clip the top touchline and 4-man / 5-man lines never collide horizontally.
 */
internal fun computePlayerPitchNormalizedCoords(
    player: PitchPlayerNode,
    rowMax: Int
): Pair<Float, Float> {
    val safeRowMax = rowMax.coerceAtLeast(1)
    val clampedRow = player.rowIndex.coerceIn(0, safeRowMax)

    // Calibrated vertical tiers: generous breathing room below top touchline and above bottom apron
    val baseY = when (safeRowMax) {
        4 -> when (clampedRow) {
            0 -> 0.840f
            1 -> 0.665f
            2 -> 0.485f
            3 -> 0.305f
            else -> 0.125f
        }
        3 -> when (clampedRow) {
            0 -> 0.835f
            1 -> 0.625f
            2 -> 0.385f
            else -> 0.145f
        }
        else -> {
            val progress = clampedRow.toFloat() / safeRowMax.toFloat()
            (0.835f - progress * 0.70f).coerceIn(0.125f, 0.840f)
        }
    }

    val colCount = player.colCountInRow.coerceAtLeast(1)
    val clampedCol = player.colIndex.coerceIn(0, colCount - 1)
    val isOuterFlank = colCount >= 4 && (clampedCol == 0 || clampedCol == colCount - 1)

    // Subtle organic wingback/winger stagger without risking vertical overlap between adjacent rows
    val flankOffset = when {
        colCount >= 5 && clampedRow in 1 until safeRowMax -> {
            when (clampedCol) {
                0, colCount - 1 -> -0.020f
                2 -> 0.016f
                else -> 0f
            }
        }
        isOuterFlank && safeRowMax <= 3 && clampedRow in 1 until safeRowMax -> -0.016f
        else -> 0f
    }
    val yFraction = (baseY + flankOffset).coerceIn(0.115f, 0.845f)

    // Calibrated horizontal distribution preventing edge clipping & adjacent nameplate collision
    val xFraction = when (colCount) {
        1 -> 0.50f
        2 -> if (clampedCol == 0) 0.32f else 0.68f
        3 -> when (clampedCol) {
            0 -> 0.20f
            1 -> 0.50f
            else -> 0.80f
        }
        4 -> {
            val left = 0.135f
            val span = 0.730f
            left + (clampedCol.toFloat() / 3f) * span
        }
        5 -> {
            val left = 0.115f
            val span = 0.770f
            left + (clampedCol.toFloat() / 4f) * span
        }
        else -> {
            val left = 0.11f
            val span = 0.78f
            left + (clampedCol.toFloat() / (colCount - 1).toFloat()) * span
        }
    }
    return xFraction to yFraction
}

@Composable
private fun TacticalPitch2DView(
    match: FootballMatch,
    lineups: MatchLineupsData,
    filterMode: PitchTeamFilterMode,
    showPassingNetwork: Boolean,
    isPlayedOrLive: Boolean,
    selectedPlayer: PitchPlayerNode?,
    onSelectPlayer: (PitchPlayerNode) -> Unit
) {
    val context = LocalContext.current
    val activeEdition = remember(context) { EditionResolver.resolveEdition(context) }
    val isTvEdition = activeEdition == SetPlayEdition.TV
    val homeKitPrimary = remember(match.homeTeamName) { resolveTeamPrimaryKitColor(match.homeTeamName, isHome = true) }
    val awayKitPrimary = remember(match.awayTeamName) { resolveTeamPrimaryKitColor(match.awayTeamName, isHome = false) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tactical_2d_pitch")
    ) {
        val showSideBySideOnTv = isTvEdition &&
            filterMode == PitchTeamFilterMode.BOTH &&
            maxWidth >= 820.dp

        if (showSideBySideOnTv) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    SingleTeam3DPitchCard(
                        teamName = match.homeTeamName,
                        teamBadge = match.homeTeamBadge,
                        formation = lineups.homeFormation,
                        coachName = lineups.homeCoach,
                        avgRating = lineups.homeAvgRating,
                        startingXI = lineups.homeStartingXI,
                        kitPrimaryColor = homeKitPrimary,
                        gkColor = KickoffStadiumForest,
                        accentColor = KickoffPitchEmerald,
                        passingNetColor = KickoffFloodlightVolt,
                        isHomeTeam = true,
                        showPassingNetwork = showPassingNetwork,
                        isPlayedOrLive = isPlayedOrLive,
                        selectedPlayer = selectedPlayer,
                        onSelectPlayer = onSelectPlayer
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    SingleTeam3DPitchCard(
                        teamName = match.awayTeamName,
                        teamBadge = match.awayTeamBadge,
                        formation = lineups.awayFormation,
                        coachName = lineups.awayCoach,
                        avgRating = lineups.awayAvgRating,
                        startingXI = lineups.awayStartingXI,
                        kitPrimaryColor = awayKitPrimary,
                        gkColor = KickoffTurfSurface,
                        accentColor = KickoffStadiumForest,
                        passingNetColor = KickoffMistSilver,
                        isHomeTeam = false,
                        showPassingNetwork = showPassingNetwork,
                        isPlayedOrLive = isPlayedOrLive,
                        selectedPlayer = selectedPlayer,
                        onSelectPlayer = onSelectPlayer
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (filterMode != PitchTeamFilterMode.AWAY_ONLY) {
                    SingleTeam3DPitchCard(
                        teamName = match.homeTeamName,
                        teamBadge = match.homeTeamBadge,
                        formation = lineups.homeFormation,
                        coachName = lineups.homeCoach,
                        avgRating = lineups.homeAvgRating,
                        startingXI = lineups.homeStartingXI,
                        kitPrimaryColor = homeKitPrimary,
                        gkColor = KickoffStadiumForest,
                        accentColor = KickoffPitchEmerald,
                        passingNetColor = KickoffFloodlightVolt,
                        isHomeTeam = true,
                        showPassingNetwork = showPassingNetwork,
                        isPlayedOrLive = isPlayedOrLive,
                        selectedPlayer = selectedPlayer,
                        onSelectPlayer = onSelectPlayer
                    )
                }

                if (filterMode != PitchTeamFilterMode.HOME_ONLY) {
                    SingleTeam3DPitchCard(
                        teamName = match.awayTeamName,
                        teamBadge = match.awayTeamBadge,
                        formation = lineups.awayFormation,
                        coachName = lineups.awayCoach,
                        avgRating = lineups.awayAvgRating,
                        startingXI = lineups.awayStartingXI,
                        kitPrimaryColor = awayKitPrimary,
                        gkColor = KickoffTurfSurface,
                        accentColor = KickoffStadiumForest,
                        passingNetColor = KickoffMistSilver,
                        isHomeTeam = false,
                        showPassingNetwork = showPassingNetwork,
                        isPlayedOrLive = isPlayedOrLive,
                        selectedPlayer = selectedPlayer,
                        onSelectPlayer = onSelectPlayer
                    )
                }
            }
        }
    }
}

@Composable
internal fun SingleTeam3DPitchCard(
    teamName: String,
    teamBadge: String,
    formation: String,
    coachName: String,
    avgRating: Double,
    startingXI: List<PitchPlayerNode>,
    kitPrimaryColor: Color,
    gkColor: Color,
    accentColor: Color,
    passingNetColor: Color,
    isHomeTeam: Boolean,
    showPassingNetwork: Boolean,
    isPlayedOrLive: Boolean,
    selectedPlayer: PitchPlayerNode?,
    onSelectPlayer: (PitchPlayerNode) -> Unit
) {
    val context = LocalContext.current
    val activeEdition = remember(context) { EditionResolver.resolveEdition(context) }
    val isTvEdition = activeEdition == SetPlayEdition.TV
    val rowMax = remember(startingXI) { (startingXI.maxOfOrNull { it.rowIndex } ?: 3).coerceAtLeast(1) }
    val pitchHeightDp = when {
        isTvEdition -> if (rowMax >= 4) 590.dp else 540.dp
        rowMax >= 4 -> 555.dp
        else -> 510.dp
    }

    Surface(
        color = KickoffPitchBlack,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.2.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("single_team_pitch_card_${if (isHomeTeam) "home" else "away"}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            TacticalEndZoneTeamBar(
                teamName = teamName,
                teamBadge = teamBadge,
                formation = formation,
                coachName = coachName,
                avgRating = avgRating,
                accentColor = accentColor,
                isTopBar = isHomeTeam
            )

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(pitchHeightDp)
            ) {
                val pitchW = maxWidth
                val pitchH = maxHeight

                // 1. Broadcast-Grade Stadium Tactical Pitch Canvas
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height

                    val turfLeft = w * 0.042f
                    val turfRight = w * 0.958f
                    val turfTop = h * 0.032f
                    val turfBottom = h * 0.915f
                    val turfW = turfRight - turfLeft
                    val turfH = turfBottom - turfTop
                    val turfCenterX = turfLeft + turfW * 0.5f
                    val turfCenterY = turfTop + turfH * 0.5f

                    // Dark stadium perimeter apron
                    drawRect(
                        color = Color(0xFF061510),
                        topLeft = Offset.Zero,
                        size = Size(w, h)
                    )

                    val pitchClipPath = Path().apply {
                        addRoundRect(
                            androidx.compose.ui.geometry.RoundRect(
                                left = turfLeft,
                                top = turfTop,
                                right = turfRight,
                                bottom = turfBottom,
                                cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                            )
                        )
                    }

                    // Lush alternating deep emerald/forest horizontal mowed turf stripes + stadium floodlight depth
                    clipPath(pitchClipPath) {
                        val stripeCount = 12
                        val stripeH = turfH / stripeCount
                        val darkStripe = Color(0xFF0D4431)
                        val lightStripe = Color(0xFF145941)
                        for (i in 0 until stripeCount) {
                            drawRect(
                                color = if (i % 2 == 0) darkStripe else lightStripe,
                                topLeft = Offset(turfLeft, turfTop + i * stripeH),
                                size = Size(turfW, stripeH + 1f)
                            )
                        }

                        // Natural stadium depth gradient (slightly deeper at top & bottom, open across midfield)
                        drawRect(
                            brush = Brush.verticalGradient(
                                0.0f to Color(0xFF04140E).copy(alpha = 0.28f),
                                0.24f to Color.Transparent,
                                0.78f to Color.Transparent,
                                1.0f to Color(0xFF04140E).copy(alpha = 0.26f),
                                startY = turfTop,
                                endY = turfBottom
                            ),
                            topLeft = Offset(turfLeft, turfTop),
                            size = Size(turfW, turfH)
                        )

                        // Soft center-midfield stadium floodlight illumination
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    KickoffPitchEmerald.copy(alpha = 0.16f),
                                    Color.Transparent
                                ),
                                center = Offset(turfCenterX, turfTop + turfH * 0.46f),
                                radius = min(turfW, turfH) * 0.68f
                            ),
                            topLeft = Offset(turfLeft, turfTop),
                            size = Size(turfW, turfH)
                        )

                        // Subtle stadium perimeter vignette framing the turf cleanly
                        drawRect(
                            brush = Brush.radialGradient(
                                0.55f to Color.Transparent,
                                1.0f to Color(0xFF030B08).copy(alpha = 0.34f),
                                center = Offset(turfCenterX, turfCenterY),
                                radius = kotlin.math.hypot(turfW.toDouble(), turfH.toDouble()).toFloat() * 0.56f
                            ),
                            topLeft = Offset(turfLeft, turfTop),
                            size = Size(turfW, turfH)
                        )
                    }

                    // Crisp semi-transparent chalk white stadium pitch markings (1.35.dp)
                    val lineColor = KickoffFloodlightWhite.copy(alpha = 0.28f)
                    val linePx = 1.35.dp.toPx()
                    val stroke = Stroke(width = linePx)

                    // Outer touchlines & goal lines
                    drawRect(
                        color = lineColor,
                        topLeft = Offset(turfLeft, turfTop),
                        size = Size(turfW, turfH),
                        style = stroke
                    )

                    // Halfway line
                    drawLine(
                        color = lineColor,
                        start = Offset(turfLeft, turfCenterY),
                        end = Offset(turfRight, turfCenterY),
                        strokeWidth = linePx
                    )

                    // Center circle & center spot
                    val centerCircleRadius = min(turfW, turfH) * 0.145f
                    drawCircle(
                        color = lineColor,
                        radius = centerCircleRadius,
                        center = Offset(turfCenterX, turfCenterY),
                        style = stroke
                    )
                    drawCircle(
                        color = lineColor.copy(alpha = 0.45f),
                        radius = 2.6.dp.toPx(),
                        center = Offset(turfCenterX, turfCenterY)
                    )

                    // Penalty boxes, 6-yard goal areas, penalty spots, and penalty arcs
                    val penBoxW = turfW * 0.56f
                    val penBoxH = turfH * 0.165f
                    val sixBoxW = turfW * 0.27f
                    val sixBoxH = turfH * 0.062f
                    val penSpotOffset = turfH * 0.115f
                    val penArcRadius = centerCircleRadius * 0.84f

                    // Top (attacking) penalty box & 6-yard area
                    drawRect(
                        color = lineColor,
                        topLeft = Offset(turfCenterX - penBoxW / 2f, turfTop),
                        size = Size(penBoxW, penBoxH),
                        style = stroke
                    )
                    drawRect(
                        color = lineColor,
                        topLeft = Offset(turfCenterX - sixBoxW / 2f, turfTop),
                        size = Size(sixBoxW, sixBoxH),
                        style = stroke
                    )
                    val topPenSpotY = turfTop + penSpotOffset
                    drawCircle(
                        color = lineColor.copy(alpha = 0.45f),
                        radius = 2.2.dp.toPx(),
                        center = Offset(turfCenterX, topPenSpotY)
                    )
                    drawArc(
                        color = lineColor,
                        startAngle = 34f,
                        sweepAngle = 112f,
                        useCenter = false,
                        topLeft = Offset(turfCenterX - penArcRadius, topPenSpotY - penArcRadius),
                        size = Size(penArcRadius * 2f, penArcRadius * 2f),
                        style = stroke
                    )

                    // Bottom (goalkeeper) penalty box & 6-yard area
                    drawRect(
                        color = lineColor,
                        topLeft = Offset(turfCenterX - penBoxW / 2f, turfBottom - penBoxH),
                        size = Size(penBoxW, penBoxH),
                        style = stroke
                    )
                    drawRect(
                        color = lineColor,
                        topLeft = Offset(turfCenterX - sixBoxW / 2f, turfBottom - sixBoxH),
                        size = Size(sixBoxW, sixBoxH),
                        style = stroke
                    )
                    val botPenSpotY = turfBottom - penSpotOffset
                    drawCircle(
                        color = lineColor.copy(alpha = 0.45f),
                        radius = 2.2.dp.toPx(),
                        center = Offset(turfCenterX, botPenSpotY)
                    )
                    drawArc(
                        color = lineColor,
                        startAngle = 214f,
                        sweepAngle = 112f,
                        useCenter = false,
                        topLeft = Offset(turfCenterX - penArcRadius, botPenSpotY - penArcRadius),
                        size = Size(penArcRadius * 2f, penArcRadius * 2f),
                        style = stroke
                    )

                    // Four corner arcs
                    val cornerR = 10.dp.toPx()
                    drawArc(
                        color = lineColor,
                        startAngle = 0f,
                        sweepAngle = 90f,
                        useCenter = false,
                        topLeft = Offset(turfLeft - cornerR, turfTop - cornerR),
                        size = Size(cornerR * 2f, cornerR * 2f),
                        style = stroke
                    )
                    drawArc(
                        color = lineColor,
                        startAngle = 90f,
                        sweepAngle = 90f,
                        useCenter = false,
                        topLeft = Offset(turfRight - cornerR, turfTop - cornerR),
                        size = Size(cornerR * 2f, cornerR * 2f),
                        style = stroke
                    )
                    drawArc(
                        color = lineColor,
                        startAngle = 270f,
                        sweepAngle = 90f,
                        useCenter = false,
                        topLeft = Offset(turfLeft - cornerR, turfBottom - cornerR),
                        size = Size(cornerR * 2f, cornerR * 2f),
                        style = stroke
                    )
                    drawArc(
                        color = lineColor,
                        startAngle = 180f,
                        sweepAngle = 90f,
                        useCenter = false,
                        topLeft = Offset(turfRight - cornerR, turfBottom - cornerR),
                        size = Size(cornerR * 2f, cornerR * 2f),
                        style = stroke
                    )

                    // Optional Tactical Passing Network Lines
                    if (showPassingNetwork) {
                        val byRow = startingXI.groupBy { it.rowIndex }
                        val rows = byRow.keys.sorted()
                        for (rIdx in rows.indices) {
                            val currentRowPlayers = byRow[rows[rIdx]].orEmpty()
                            for (c in 0 until currentRowPlayers.size - 1) {
                                val (x1, y1) = computePlayerPitchNormalizedCoords(currentRowPlayers[c], rowMax)
                                val (x2, y2) = computePlayerPitchNormalizedCoords(currentRowPlayers[c + 1], rowMax)
                                drawLine(
                                    color = passingNetColor.copy(alpha = 0.34f),
                                    start = Offset(w * x1, h * y1),
                                    end = Offset(w * x2, h * y2),
                                    strokeWidth = 1.6.dp.toPx()
                                )
                            }
                            if (rIdx + 1 < rows.size) {
                                val nextRowPlayers = byRow[rows[rIdx + 1]].orEmpty()
                                currentRowPlayers.forEach { p1 ->
                                    val (x1, y1) = computePlayerPitchNormalizedCoords(p1, rowMax)
                                    val closestNext = nextRowPlayers.minByOrNull { p2 ->
                                        val (x2, _) = computePlayerPitchNormalizedCoords(p2, rowMax)
                                        abs(x1 - x2)
                                    }
                                    if (closestNext != null) {
                                        val (x2, y2) = computePlayerPitchNormalizedCoords(closestNext, rowMax)
                                        drawLine(
                                            color = passingNetColor.copy(alpha = 0.28f),
                                            start = Offset(w * x1, h * y1),
                                            end = Offset(w * x2, h * y2),
                                            strokeWidth = 1.5.dp.toPx()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Bottom Turf Apron: Brand Watermark + Floating Formation Pill (`4 - 2 - 3 - 1`)
                val formattedFormation = formation.split("-").joinToString(" - ")
                Text(
                    text = "${teamName.uppercase()} • TACTICAL PITCH",
                    color = KickoffMistSilver.copy(alpha = 0.62f),
                    fontSize = if (isTvEdition) 12.sp else 9.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.1.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 14.dp, bottom = 10.dp)
                )

                Surface(
                    color = KickoffTurfSurface,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(0.8.dp, KickoffEmeraldBorder),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 14.dp, bottom = 7.dp)
                ) {
                    Text(
                        text = formattedFormation,
                        color = KickoffFloodlightVolt,
                        fontSize = if (isTvEdition) 13.sp else 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.5.dp)
                    )
                }

                // 3. Starting XI Frameless Pitch Player Nodes
                startingXI.forEach { player ->
                    val (xFraction, yFraction) = computePlayerPitchNormalizedCoords(player, rowMax)
                    PitchPlayerAvatarNode(
                        player = player,
                        xPos = pitchW * xFraction,
                        yPos = pitchH * yFraction,
                        shirtColor = if (player.positionCode == "GK") gkColor else kitPrimaryColor,
                        ringColor = KickoffMistSilver,
                        isSingleTeamMode = true,
                        isTvEdition = isTvEdition,
                        isPlayedOrLive = isPlayedOrLive,
                        isSelected = selectedPlayer?.playerId == player.playerId,
                        onClick = { onSelectPlayer(player) }
                    )
                }
            }
        }
    }
}

private fun resolveTeamPrimaryKitColor(teamName: String, isHome: Boolean): Color {
    return if (isHome) KickoffPitchEmerald else Color(0xFF2563EB)
}

@Composable
private fun TacticalEndZoneTeamBar(
    teamName: String,
    teamBadge: String,
    formation: String,
    coachName: String,
    avgRating: Double,
    accentColor: Color,
    isTopBar: Boolean
) {
    val cleanCoach = coachName.trim()
    val hasVerifiedCoach = cleanCoach.isNotBlank() &&
        !cleanCoach.equals("TBA", ignoreCase = true) &&
        !cleanCoach.equals("Manager TBA", ignoreCase = true)
    val sideLabel = if (isTopBar) "HOME XI" else "AWAY XI"

    Surface(
        color = KickoffTurfSurface,
        border = BorderStroke(0.6.dp, KickoffEmeraldBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                TeamCrestImage(
                    badgeUrl = teamBadge,
                    teamName = teamName,
                    sizeDp = 22
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = teamName,
                            color = KickoffFloodlightWhite,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (formation.isNotBlank()) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                color = KickoffStadiumForest,
                                shape = RoundedCornerShape(5.dp),
                                border = BorderStroke(0.6.dp, KickoffEmeraldBorder)
                            ) {
                                Text(
                                    text = formation,
                                    color = KickoffFloodlightVolt,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = if (hasVerifiedCoach) "$sideLabel • Coach: $cleanCoach" else sideLabel,
                        color = KickoffMistSilver,
                        fontSize = 8.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (avgRating > 0.0) {
                Surface(
                    color = KickoffGlassWell,
                    shape = RoundedCornerShape(7.dp),
                    border = BorderStroke(0.8.dp, KickoffEmeraldBorder)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "AVG ",
                            color = KickoffMistSilver,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = String.format(Locale.US, "%.1f", avgRating),
                            color = KickoffFloodlightWhite,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}

/**
 * Frameless player portrait / cutout avatar:
 * - Zero circular black disc wrapper and zero circular border ring.
 * - Uses host-scoped Coil headers (`Referer` ONLY for `sofascore.com` hosts).
 * - Renders real portraits with `ContentScale.Crop` + `Alignment.TopCenter` anchored by a soft turf shadow
 *   and subtle bottom edge fade into the nameplate, or a sleek frameless kit jersey silhouette on fallback.
 */
@Composable
private fun PlayerCircularAvatarMedallion(
    photoUrl: String,
    playerName: String,
    jerseyNumber: Int,
    primaryColor: Color,
    ringColor: Color,
    sizeDp: Int,
    isMvp: Boolean = false,
    isFocusedOrSelected: Boolean = false
) {
    val context = LocalContext.current
    val targetPx = with(LocalDensity.current) { (sizeDp * 2).dp.roundToPx().coerceAtLeast(96) }
    val imageRequest = remember(photoUrl, context, targetPx) {
        buildPlayerPortraitImageRequest(
            context = context,
            photoUrl = photoUrl,
            targetPx = targetPx
        )
    }
    val portraitShape = RoundedCornerShape(
        topStart = 12.dp,
        topEnd = 12.dp,
        bottomStart = 14.dp,
        bottomEnd = 14.dp
    )

    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = Modifier.size(sizeDp.dp)
    ) {
        // Grounding turf shadow + optional MVP golden ambient glow / TV focus halo (never a black ring!)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            if (isFocusedOrSelected) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            KickoffPitchEmerald.copy(alpha = 0.50f),
                            KickoffTrophyGold.copy(alpha = 0.24f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.5f, h * 0.50f),
                        radius = w * 0.66f
                    ),
                    radius = w * 0.66f,
                    center = Offset(w * 0.5f, h * 0.50f)
                )
            } else if (isMvp) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            KickoffTrophyGold.copy(alpha = 0.42f),
                            KickoffFloodlightVolt.copy(alpha = 0.14f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.5f, h * 0.52f),
                        radius = w * 0.64f
                    ),
                    radius = w * 0.64f,
                    center = Offset(w * 0.5f, h * 0.52f)
                )
            }

            // Soft radial shadow beneath shoulders anchoring the portrait onto the pitch grass
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.44f),
                        Color.Black.copy(alpha = 0.16f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.5f, h * 0.88f),
                    radius = w * 0.48f
                ),
                topLeft = Offset(w * 0.08f, h * 0.72f),
                size = Size(w * 0.84f, h * 0.28f)
            )
        }

        if (imageRequest != null) {
            var showFallback by remember(photoUrl) { mutableStateOf(true) }
            Box(
                contentAlignment = Alignment.BottomCenter,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(portraitShape)
            ) {
                if (showFallback) {
                    TacticalAthletePortraitAvatar(
                        playerName = playerName,
                        jerseyNumber = jerseyNumber,
                        kitColor = primaryColor
                    )
                }
                AsyncImage(
                    model = imageRequest,
                    contentDescription = playerName,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    onSuccess = { showFallback = false },
                    onError = { showFallback = true },
                    modifier = Modifier.fillMaxSize()
                )
                if (!showFallback) {
                    // Subtle soft bottom edge fade integrating the portrait smoothly into the nameplate
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height((sizeDp * 0.24f).dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        KickoffPitchBlack.copy(alpha = 0.36f)
                                    )
                                )
                            )
                    )
                }
            }
        } else {
            TacticalAthletePortraitAvatar(
                playerName = playerName,
                jerseyNumber = jerseyNumber,
                kitColor = primaryColor
            )
        }
    }
}

/**
 * Sleek frameless team-tinted football kit jersey silhouette drawn directly onto the turf
 * with soft drop shadow, subtle collar/sleeve detail, and crisp jersey number (zero black circle wrapper).
 */
@Composable
private fun TacticalAthletePortraitAvatar(
    playerName: String,
    jerseyNumber: Int = 0,
    kitColor: Color
) {
    val initials = remember(playerName) {
        val parts = playerName.replace(Regex("#\\d+"), "").trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        when {
            parts.size >= 2 -> "${parts.first().first().uppercaseChar()}${parts.last().first().uppercaseChar()}"
            parts.size == 1 && parts.first().length >= 2 -> parts.first().take(2).uppercase(Locale.ROOT)
            parts.size == 1 -> parts.first().uppercase(Locale.ROOT)
            else -> "XI"
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize()
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Soft drop shadow offset behind the jersey silhouette
            val shadowPath = Path().apply {
                moveTo(w * 0.30f, h * 0.22f)
                lineTo(w * 0.08f, h * 0.40f)
                lineTo(w * 0.20f, h * 0.56f)
                lineTo(w * 0.27f, h * 0.48f)
                lineTo(w * 0.27f, h * 0.92f)
                lineTo(w * 0.77f, h * 0.92f)
                lineTo(w * 0.77f, h * 0.48f)
                lineTo(w * 0.84f, h * 0.56f)
                lineTo(w * 0.96f, h * 0.40f)
                lineTo(w * 0.74f, h * 0.22f)
                close()
            }
            drawPath(
                path = shadowPath,
                color = Color.Black.copy(alpha = 0.28f)
            )

            // Main sculpted kit jersey torso & sleeves
            val jerseyPath = Path().apply {
                moveTo(w * 0.33f, h * 0.16f)
                quadraticTo(w * 0.50f, h * 0.28f, w * 0.67f, h * 0.16f)
                lineTo(w * 0.74f, h * 0.19f)
                lineTo(w * 0.93f, h * 0.36f)
                lineTo(w * 0.81f, h * 0.53f)
                lineTo(w * 0.73f, h * 0.45f)
                lineTo(w * 0.73f, h * 0.89f)
                lineTo(w * 0.27f, h * 0.89f)
                lineTo(w * 0.27f, h * 0.45f)
                lineTo(w * 0.19f, h * 0.53f)
                lineTo(w * 0.07f, h * 0.36f)
                lineTo(w * 0.26f, h * 0.19f)
                close()
            }
            drawPath(
                path = jerseyPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        kitColor.copy(alpha = 0.96f),
                        Color(
                            red = (kitColor.red * 0.68f).coerceIn(0f, 1f),
                            green = (kitColor.green * 0.68f).coerceIn(0f, 1f),
                            blue = (kitColor.blue * 0.68f).coerceIn(0f, 1f),
                            alpha = 0.98f
                        )
                    ),
                    startY = h * 0.15f,
                    endY = h * 0.90f
                )
            )
            // Subtle kit trim outline
            drawPath(
                path = jerseyPath,
                color = KickoffFloodlightWhite.copy(alpha = 0.42f),
                style = Stroke(width = 1.2.dp.toPx())
            )
            // Collar V-neck trim detail
            val collarPath = Path().apply {
                moveTo(w * 0.35f, h * 0.18f)
                quadraticTo(w * 0.50f, h * 0.30f, w * 0.65f, h * 0.18f)
            }
            drawPath(
                path = collarPath,
                color = KickoffFloodlightWhite.copy(alpha = 0.70f),
                style = Stroke(width = 1.4.dp.toPx())
            )
            // Subtle sleeve cuff accents
            drawLine(
                color = KickoffFloodlightWhite.copy(alpha = 0.45f),
                start = Offset(w * 0.10f, h * 0.38f),
                end = Offset(w * 0.19f, h * 0.50f),
                strokeWidth = 1.3.dp.toPx()
            )
            drawLine(
                color = KickoffFloodlightWhite.copy(alpha = 0.45f),
                start = Offset(w * 0.90f, h * 0.38f),
                end = Offset(w * 0.81f, h * 0.50f),
                strokeWidth = 1.3.dp.toPx()
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(top = 6.dp)
        ) {
            if (jerseyNumber > 0) {
                Text(
                    text = jerseyNumber.toString(),
                    color = KickoffFloodlightWhite,
                    fontSize = 12.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    style = TabularNumeralTextStyle,
                    maxLines = 1
                )
            } else {
                Text(
                    text = initials,
                    color = KickoffFloodlightWhite.copy(alpha = 0.95f),
                    fontSize = 9.5.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun PitchPlayerAvatarNode(
    player: PitchPlayerNode,
    xPos: Dp,
    yPos: Dp,
    shirtColor: Color,
    ringColor: Color,
    isSingleTeamMode: Boolean,
    isTvEdition: Boolean = false,
    isPlayedOrLive: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val isCompactFiveRow = !isTvEdition && player.colCountInRow >= 5
    val avatarSizeDp = when {
        isTvEdition -> 56
        isCompactFiveRow -> 42
        isSingleTeamMode -> 46
        else -> 38
    }
    val nodeW = when {
        isTvEdition -> 124.dp
        isCompactFiveRow -> 68.dp
        isSingleTeamMode -> 82.dp
        else -> 72.dp
    }
    val nodeH = when {
        isTvEdition -> 100.dp
        else -> 78.dp
    }
    val avatarContainerW = when {
        isTvEdition -> 90.dp
        isCompactFiveRow -> 62.dp
        else -> 70.dp
    }

    var isFocused by remember(player.playerId) { mutableStateOf(false) }
    val focusScale by animateFloatAsState(
        targetValue = if (isTvEdition && isFocused) 1.09f else if (isSelected) 1.04f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "pitch_player_node_scale"
    )
    val isMvpHighlighted = player.isMvp && isPlayedOrLive
    val isHighlighted = isSelected || isFocused
    val ratingColor = ratingBadgeColor(player.rating)

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier
            .width(nodeW)
            .height(nodeH)
            .offset(x = xPos - nodeW / 2, y = yPos - nodeH / 2)
            .graphicsLayer {
                scaleX = focusScale
                scaleY = focusScale
            }
            .onFocusChanged { isFocused = it.isFocused }
            .clickable { onClick() }
            .testTag("pitch_player_${player.playerId}")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                contentAlignment = Alignment.BottomCenter,
                modifier = Modifier
                    .width(avatarContainerW)
                    .height((avatarSizeDp + 4).dp)
            ) {
                PlayerCircularAvatarMedallion(
                    photoUrl = player.photoUrl,
                    playerName = player.name,
                    jerseyNumber = player.jerseyNumber,
                    primaryColor = shirtColor,
                    ringColor = ringColor,
                    sizeDp = avatarSizeDp,
                    isMvp = isMvpHighlighted,
                    isFocusedOrSelected = isHighlighted
                )

                // Top-Left Rating / Pre-Match Captain Pill (cleanly positioned outside face zone)
                if (isPlayedOrLive && player.rating > 0.0) {
                    Surface(
                        color = if (isMvpHighlighted) KickoffTrophyGold else ratingColor,
                        shape = RoundedCornerShape(5.dp),
                        border = BorderStroke(
                            width = 0.6.dp,
                            color = if (isMvpHighlighted) KickoffFloodlightWhite.copy(alpha = 0.7f) else KickoffEmeraldBorder
                        ),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .offset(x = 0.dp, y = 0.dp)
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.1f", player.rating),
                            color = if (isMvpHighlighted) KickoffPitchBlack else KickoffFloodlightWhite,
                            fontSize = if (isTvEdition) 12.sp else 7.sp,
                            fontWeight = FontWeight.ExtraBold,
                            style = TabularNumeralTextStyle,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                } else if (player.isCaptain) {
                    Surface(
                        color = KickoffPitchEmerald,
                        shape = RoundedCornerShape(5.dp),
                        border = BorderStroke(0.6.dp, KickoffPitchBlack.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .offset(x = 1.dp, y = 0.dp)
                    ) {
                        Text(
                            text = "C",
                            color = KickoffPitchBlack,
                            fontSize = if (isTvEdition) 12.sp else 7.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }

                // Outer Right Shoulder Event Marker (Card / Sub-Off Arrow — never covers face or collides laterally)
                if (isPlayedOrLive && (player.hasRedCard || player.hasYellowCard || player.subbedOffMinute != null)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = 0.dp, y = (-2).dp)
                    ) {
                        if (player.hasRedCard) {
                            Box(
                                modifier = Modifier
                                    .size(width = if (isTvEdition) 7.dp else 6.dp, height = if (isTvEdition) 10.dp else 8.dp)
                                    .clip(RoundedCornerShape(1.5.dp))
                                    .background(KickoffLiveCrimson)
                            )
                        } else if (player.hasYellowCard) {
                            Box(
                                modifier = Modifier
                                    .size(width = if (isTvEdition) 7.dp else 6.dp, height = if (isTvEdition) 10.dp else 8.dp)
                                    .clip(RoundedCornerShape(1.5.dp))
                                    .background(KickoffTrophyGold)
                            )
                        }
                        if (player.subbedOffMinute != null) {
                            Surface(
                                color = KickoffPitchBlack.copy(alpha = 0.88f),
                                shape = CircleShape,
                                border = BorderStroke(0.6.dp, KickoffLiveCrimson)
                            ) {
                                Text(
                                    text = "▼",
                                    color = KickoffLiveCrimson,
                                    fontSize = if (isTvEdition) 12.sp else 6.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 2.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            // Sleek Glass Nameplate Pill with integrated jersey number, goal/assist icons & MVP gold accent
            val nameplateBorderColor = when {
                isTvEdition && isFocused -> KickoffTrophyGold
                isSelected -> KickoffFloodlightVolt
                isMvpHighlighted -> KickoffTrophyGold
                else -> KickoffEmeraldBorder.copy(alpha = 0.75f)
            }
            val nameplateBorderWidth = when {
                isTvEdition && isFocused -> 1.6.dp
                isSelected || isMvpHighlighted -> 1.1.dp
                else -> 0.6.dp
            }

            Surface(
                color = KickoffPitchBlack.copy(alpha = 0.88f),
                shape = RoundedCornerShape(7.dp),
                border = BorderStroke(nameplateBorderWidth, nameplateBorderColor)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                    modifier = Modifier.padding(
                        horizontal = if (isCompactFiveRow) 4.dp else 5.5.dp,
                        vertical = if (isTvEdition) 2.5.dp else 1.5.dp
                    )
                ) {
                    if (isMvpHighlighted) {
                        Text(
                            text = "★",
                            color = KickoffTrophyGold,
                            fontSize = if (isTvEdition) 12.sp else 8.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    if (player.jerseyNumber > 0) {
                        Text(
                            text = "${player.jerseyNumber}",
                            color = if (isMvpHighlighted) KickoffTrophyGold else KickoffMistSilver,
                            fontSize = if (isTvEdition) 12.sp else 8.sp,
                            fontWeight = FontWeight.Bold,
                            style = TabularNumeralTextStyle,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = player.shortName,
                        color = KickoffFloodlightWhite,
                        fontSize = when {
                            isTvEdition -> 12.5.sp
                            isCompactFiveRow -> 8.5.sp
                            else -> 9.5.sp
                        },
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isPlayedOrLive && player.goals > 0) {
                        KickoffMatchGoalBallIcon(
                            modifier = Modifier.size(if (isTvEdition) 12.dp else 9.dp),
                            tint = KickoffFloodlightVolt
                        )
                        if (player.goals > 1) {
                            Text(
                                text = "${player.goals}",
                                color = KickoffFloodlightVolt,
                                fontSize = if (isTvEdition) 12.sp else 7.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    } else if (isPlayedOrLive && player.assists > 0) {
                        Text(
                            text = "A",
                            color = KickoffPitchEmerald,
                            fontSize = if (isTvEdition) 12.sp else 7.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            // Crisp Gold-Accented MVP Tag docked cleanly beneath nameplate
            if (isMvpHighlighted) {
                Spacer(modifier = Modifier.height(1.dp))
                Surface(
                    color = KickoffTrophyGold,
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = "MVP",
                        color = KickoffPitchBlack,
                        fontSize = if (isTvEdition) 12.sp else 6.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.5.sp,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 0.5.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerTacticalSpotlightCard(
    player: PitchPlayerNode,
    teamName: String,
    teamBadge: String,
    isHomeTeam: Boolean,
    isPlayedOrLive: Boolean = true
) {
    val displayMinutes = if (player.minutesPlayed > 0) "${player.minutesPlayed}'" else "—"
    val displayGoalsAssists = "${player.goals} / ${player.assists}"
    val displayXg = if (player.expectedGoals > 0.0 || player.expectedGoalsOnTarget > 0.0) {
        "${String.format(Locale.US, "%.2f", player.expectedGoals)} / ${String.format(Locale.US, "%.2f", player.expectedGoalsOnTarget)}"
    } else {
        "—"
    }
    val displayShots = if (player.shotsTotal > 0 || player.shotsOnTarget > 0) {
        "${player.shotsTotal} (${player.shotsOnTarget})"
    } else {
        "—"
    }
    val displayPasses = if (player.passesTotal > 0) {
        "${player.passesAccurate}/${player.passesTotal}"
    } else {
        "—"
    }
    val displayTouchesDuels = if (player.touches > 0 || player.duelsWon > 0) {
        "${player.touches} • ${player.duelsWon} won"
    } else {
        "—"
    }

    val subBadgeText = when {
        player.subbedOnMinute != null -> "▲ In ${player.subbedOnMinute}"
        player.subbedOffMinute != null -> "▼ Out ${player.subbedOffMinute}"
        else -> null
    }

    Surface(
        color = KickoffTurfSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (player.isMvp && isPlayedOrLive) KickoffFloodlightVolt else KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("player_spotlight_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .testTag("player_tactical_spotlight_card"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    PlayerCircularAvatarMedallion(
                        photoUrl = player.photoUrl,
                        playerName = player.name,
                        jerseyNumber = player.jerseyNumber,
                        primaryColor = resolveTeamPrimaryKitColor(teamName, isHomeTeam),
                        ringColor = if (player.isMvp && isPlayedOrLive) KickoffFloodlightVolt else KickoffMistSilver,
                        sizeDp = 46
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (player.isMvp && isPlayedOrLive) {
                                Surface(
                                    color = KickoffFloodlightVolt,
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = "★ POTM • STAR OF THE MATCH",
                                        color = KickoffPitchBlack,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Text(
                                text = "#${player.jerseyNumber} • ${player.positionCode}",
                                color = KickoffMistSilver,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            if (subBadgeText != null && isPlayedOrLive) {
                                Surface(
                                    color = KickoffStadiumForest,
                                    shape = RoundedCornerShape(4.dp),
                                    border = BorderStroke(0.5.dp, KickoffEmeraldBorder)
                                ) {
                                    Text(
                                        text = subBadgeText,
                                        color = KickoffFloodlightWhite,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 4.5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = if (player.isCaptain) "${player.name} (Captain)" else player.name,
                            color = KickoffFloodlightWhite,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val detailParts = buildList {
                            add(teamName)
                            if (isPlayedOrLive) {
                                if (player.goals > 0) add("${player.goals} Goal(s)")
                                if (player.assists > 0) add("${player.assists} Assist(s)")
                                if (player.hasYellowCard) add("Yellow Card")
                                if (player.hasRedCard) add("Red Card")
                                player.subbedOffMinute?.let { add("▼ Subbed off $it") }
                                player.subbedOnMinute?.let { add("▲ Subbed on $it") }
                            } else {
                                add("Expected Starter • Pre-Match Season Form")
                            }
                        }
                        Text(
                            text = detailParts.joinToString(" • "),
                            color = KickoffMistSilver,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (player.rating > 0.0) {
                    Spacer(modifier = Modifier.width(8.dp))

                    Surface(
                        color = if (player.isMvp && isPlayedOrLive) KickoffFloodlightVolt else ratingBadgeColor(player.rating),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, KickoffEmeraldBorder)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = if (isPlayedOrLive) "RATING" else "FORM",
                                color = if (player.isMvp && isPlayedOrLive) KickoffPitchBlack else KickoffMistSilver,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = String.format(Locale.US, "%.1f", player.rating),
                                color = if (player.isMvp && isPlayedOrLive) KickoffPitchBlack else KickoffFloodlightWhite,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }

            // Deep Match Performance 6-Cell Grid (2 rows x 3 columns)
            val perfItems = listOf(
                "Minutes" to displayMinutes,
                "Goals / Assists" to displayGoalsAssists,
                "xG / xGOT" to displayXg,
                "Shots (On Target)" to displayShots,
                "Passes" to displayPasses,
                "Touches & Duels" to displayTouchesDuels
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                perfItems.chunked(3).forEach { rowCells ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowCells.forEach { (label, value) ->
                            Surface(
                                color = KickoffGlassWell,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(0.6.dp, KickoffEmeraldBorder),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp)
                                ) {
                                    Text(
                                        text = label.uppercase(),
                                        color = KickoffMistSilver,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = value,
                                        color = KickoffFloodlightWhite,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        style = TabularNumeralTextStyle,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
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

@Composable
private fun BenchPlayerCell(
    player: PitchPlayerNode,
    isHome: Boolean,
    showLiveRating: Boolean = false,
    isSelected: Boolean = false,
    onClick: () -> Unit = {}
) {
    val accent = if (isHome) KickoffPitchEmerald else KickoffStadiumForest
    Surface(
        color = if (isSelected) KickoffCanopyElevated else KickoffPitchBlack,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            width = if (isSelected) 0.9.dp else 0.5.dp,
            color = if (isSelected) KickoffFloodlightVolt else KickoffEmeraldBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                PlayerCircularAvatarMedallion(
                    photoUrl = player.photoUrl,
                    playerName = player.name,
                    jerseyNumber = player.jerseyNumber,
                    primaryColor = accent,
                    ringColor = KickoffMistSilver,
                    sizeDp = 30
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = player.name,
                        color = KickoffFloodlightWhite,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append("#${player.jerseyNumber} • ${player.positionCode}")
                            if (showLiveRating) {
                                player.subbedOnMinute?.let { append(" • ▲ $it") }
                            }
                        },
                        color = if (showLiveRating && player.subbedOnMinute != null) KickoffPitchEmerald else KickoffMistSilver,
                        fontSize = 8.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (showLiveRating && player.rating > 0.0 && (player.subbedOnMinute != null || player.goals > 0)) {
                Surface(
                    color = ratingBadgeColor(player.rating),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(0.5.dp, KickoffEmeraldBorder)
                ) {
                    Text(
                        text = String.format(Locale.US, "%.1f", player.rating),
                        color = KickoffFloodlightWhite,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }
}

// =============================================================================
// TAB 3: STATS (ATTACK MOMENTUM WAVE, SHOT MAP & CATEGORIZED COMPARISON BARS)
// =============================================================================
private val STAT_CATEGORY_FILTERS = listOf(
    "All",
    "Top Stats",
    "Shots & xG",
    "Passes",
    "Defense & Duels",
    "Goalkeeping"
)

internal fun parseStatNumericMagnitude(raw: String): Double {
    val cleaned = raw.trim()
        .replace("%", "")
        .replace(",", "")
        .trim()
    if (cleaned.isEmpty() || cleaned == "-" || cleaned == "—") return 0.0
    // Handle ratio strings like "0/0" or "0 (0%)"
    val firstNumber = Regex("""-?\d+(?:\.\d+)?""").find(cleaned)?.value?.toDoubleOrNull()
    return firstNumber ?: 0.0
}

internal fun isZeroBothSidesStat(stat: MatchStatComparison): Boolean {
    return abs(parseStatNumericMagnitude(stat.homeValueText)) < 1e-6 &&
        abs(parseStatNumericMagnitude(stat.awayValueText)) < 1e-6
}

internal data class ShotMapDisplayMetrics(
    val homeXg: Double,
    val awayXg: Double,
    val homeXgot: Double,
    val awayXgot: Double
)

internal fun resolveShotMapDisplayMetrics(dossier: MatchFullDossier): ShotMapDisplayMetrics? {
    val shots = dossier.shotMap
    if (shots.isEmpty()) return null
    val homeShots = shots.filter { it.teamSide == MatchTeamSide.HOME }
    val awayShots = shots.filter { it.teamSide == MatchTeamSide.AWAY }
    if (homeShots.isEmpty() && awayShots.isEmpty()) return null

    val xgStat = dossier.stats.firstOrNull {
        val lbl = it.statLabel.lowercase(Locale.ROOT)
        lbl.contains("expected goals") && !lbl.contains("target") && !lbl.contains("xgot")
    }
    val xgotStat = dossier.stats.firstOrNull {
        val lbl = it.statLabel.lowercase(Locale.ROOT)
        lbl.contains("xgot") || lbl.contains("xg on target")
    }

    val homeShotsXg = homeShots.sumOf { it.xg.coerceAtLeast(0.0) }
    val awayShotsXg = awayShots.sumOf { it.xg.coerceAtLeast(0.0) }
    val homeShotsXgot = homeShots.sumOf { it.xgot.coerceAtLeast(0.0) }
    val awayShotsXgot = awayShots.sumOf { it.xgot.coerceAtLeast(0.0) }

    // Always compute Home and Away metrics independently (never mirroring Home onto Away)
    val homeXg = if (homeShotsXg > 0.0) {
        homeShotsXg
    } else {
        xgStat?.let { parseStatNumericMagnitude(it.homeValueText).coerceAtLeast(0.0) } ?: 0.0
    }
    val awayXg = if (awayShotsXg > 0.0) {
        awayShotsXg
    } else {
        xgStat?.let { parseStatNumericMagnitude(it.awayValueText).coerceAtLeast(0.0) } ?: 0.0
    }
    val homeXgot = if (homeShotsXgot > 0.0) {
        homeShotsXgot
    } else {
        xgotStat?.let { parseStatNumericMagnitude(it.homeValueText).coerceAtLeast(0.0) } ?: 0.0
    }
    val awayXgot = if (awayShotsXgot > 0.0) {
        awayShotsXgot
    } else {
        xgotStat?.let { parseStatNumericMagnitude(it.awayValueText).coerceAtLeast(0.0) } ?: 0.0
    }

    if (homeXg <= 0.0 && awayXg <= 0.0 && homeXgot <= 0.0 && awayXgot <= 0.0) {
        return null
    }
    return ShotMapDisplayMetrics(
        homeXg = homeXg,
        awayXg = awayXg,
        homeXgot = homeXgot,
        awayXgot = awayXgot
    )
}

@Composable
private fun MatchStatsTabContent(
    dossier: MatchFullDossier
) {
    var selectedCategory by remember { mutableStateOf("All") }
    val nonZeroStats = remember(dossier.stats) {
        dossier.stats.filterNot { isZeroBothSidesStat(it) }
    }
    val shotMapMetrics = remember(dossier.shotMap, dossier.stats) {
        resolveShotMapDisplayMetrics(dossier)
    }
    val filteredStats = remember(nonZeroStats, selectedCategory) {
        when (selectedCategory) {
            "All" -> nonZeroStats
            "Top Stats" -> nonZeroStats.filter { it.category == "Top Stats" || it.isKeyMetric }
            else -> nonZeroStats.filter { it.category.equals(selectedCategory, ignoreCase = true) }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Categorized Stat Filter Pills Row
        item {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("match_stats_category_row")
            ) {
                items(STAT_CATEGORY_FILTERS, key = { it }) { cat ->
                    val isSelected = selectedCategory == cat
                    Surface(
                        color = if (isSelected) KickoffPitchEmerald else KickoffTurfSurface,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(
                            width = 0.8.dp,
                            color = if (isSelected) KickoffFloodlightVolt else KickoffEmeraldBorder
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { selectedCategory = cat }
                            .testTag("stat_cat_chip_${cat.lowercase(Locale.ROOT).replace(" ", "_").replace("&", "and")}")
                    ) {
                        Text(
                            text = cat,
                            color = if (isSelected) KickoffPitchBlack else KickoffMistSilver,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // 2. Attack Momentum / Pressure Wave Graph
        if (dossier.momentumPoints.isNotEmpty() && (selectedCategory == "All" || selectedCategory == "Top Stats")) {
            item {
                AttackMomentumWaveCard(dossier = dossier)
            }
        }

        // 3. Visual Half-Pitch Shot Map (xG & xGOT — hidden cleanly when no real shot data exists)
        if (shotMapMetrics != null && (selectedCategory == "All" || selectedCategory == "Shots & xG" || selectedCategory == "Top Stats")) {
            item {
                ShotMapVisualCard(dossier = dossier, metrics = shotMapMetrics)
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = dossier.match.homeTeamName.uppercase(),
                    color = KickoffPitchEmerald,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "${selectedCategory.uppercase()} METRICS",
                    color = KickoffFloodlightWhite,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = dossier.match.awayTeamName.uppercase(),
                    color = KickoffMistSilver,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        if (filteredStats.isEmpty()) {
            item {
                Surface(
                    color = KickoffTurfSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.7.dp, KickoffEmeraldBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (dossier.stats.isEmpty()) {
                            "Official team statistics will appear here once published by the live match feed."
                        } else {
                            "No $selectedCategory metrics recorded yet for this fixture."
                        },
                        color = KickoffMistSilver,
                        fontSize = 11.5.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(filteredStats, key = { it.statLabel }) { stat ->
                StatComparisonBarCard(stat = stat)
            }
        }
    }
}

@Composable
internal fun AttackMomentumWaveCard(
    dossier: MatchFullDossier
) {
    val points = dossier.momentumPoints
    val goalEvents = remember(dossier.timelineEvents) {
        dossier.timelineEvents.filter {
            it.eventType == MatchEventType.GOAL || it.eventType == MatchEventType.PENALTY_GOAL
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = KickoffTurfSurface),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(0.9.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("match_momentum_wave_chart")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(KickoffPitchEmerald)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = dossier.match.homeTeamName.uppercase(),
                        color = KickoffPitchEmerald,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "ATTACK MOMENTUM WAVE",
                    color = KickoffFloodlightWhite,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = dossier.match.awayTeamName.uppercase(),
                        color = KickoffMistSilver,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(KickoffMistSilver)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(KickoffPitchBlack)
                    .border(0.7.dp, KickoffEmeraldBorder, RoundedCornerShape(10.dp))
                    .padding(horizontal = 6.dp, vertical = 8.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val centerY = size.height / 2f
                    val maxHalfHeight = (size.height / 2f) * 0.88f
                    val totalMinutes = maxOf(90, points.maxOfOrNull { it.minute } ?: 90)
                    val slotWidth = size.width / totalMinutes.toFloat()
                    val barWidth = (slotWidth * 0.72f).coerceAtLeast(1.8f)

                    // Center horizontal zero-axis
                    drawLine(
                        color = KickoffMistSilver.copy(alpha = 0.22f),
                        start = Offset(0f, centerY),
                        end = Offset(size.width, centerY),
                        strokeWidth = 1.2f
                    )

                    // HT (45') vertical dashed divider
                    val htX = (45f / totalMinutes.toFloat()) * size.width
                    drawLine(
                        color = KickoffFloodlightVolt.copy(alpha = 0.45f),
                        start = Offset(htX, 0f),
                        end = Offset(htX, size.height),
                        strokeWidth = 1.3f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f)
                    )

                    // Pressure wave bars per minute
                    points.forEach { pt ->
                        val fraction = (pt.value / 100f).coerceIn(-1f, 1f)
                        val barH = (abs(fraction) * maxHalfHeight).coerceAtLeast(2f)
                        val x = ((pt.minute - 1).coerceAtLeast(0).toFloat() / totalMinutes.toFloat()) * size.width
                        if (fraction >= 0f) {
                            drawRoundRect(
                                color = KickoffPitchEmerald.copy(alpha = 0.90f),
                                topLeft = Offset(x, centerY - barH),
                                size = Size(barWidth, barH),
                                cornerRadius = CornerRadius(2f, 2f)
                            )
                        } else {
                            drawRoundRect(
                                color = KickoffMistSilver.copy(alpha = 0.85f),
                                topLeft = Offset(x, centerY),
                                size = Size(barWidth, barH),
                                cornerRadius = CornerRadius(2f, 2f)
                            )
                        }
                    }

                    // Plot goal highlight markers on scoring minutes
                    goalEvents.forEach { goal ->
                        val gx = ((goal.minute.coerceIn(1, totalMinutes) - 0.5f) / totalMinutes.toFloat()) * size.width
                        val gy = if (goal.teamSide == MatchTeamSide.HOME) 9f else size.height - 9f
                        drawCircle(
                            color = if (goal.teamSide == MatchTeamSide.HOME) KickoffFloodlightVolt else KickoffMistSilver,
                            radius = 5.5f,
                            center = Offset(gx, gy)
                        )
                        drawCircle(
                            color = KickoffPitchBlack,
                            radius = 2.4f,
                            center = Offset(gx, gy)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("1'", color = KickoffMistSilver, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text("HT (45')", color = KickoffFloodlightWhite, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                if (goalEvents.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        KickoffMatchGoalBallIcon(
                            modifier = Modifier.size(10.dp),
                            tint = KickoffFloodlightVolt
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = goalEvents.joinToString(" • ") { "${it.minute}'" },
                            color = KickoffFloodlightVolt,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text("90'", color = KickoffMistSilver, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun ShotMapVisualCard(
    dossier: MatchFullDossier,
    metrics: ShotMapDisplayMetrics? = null
) {
    val resolvedMetrics = remember(dossier.shotMap, dossier.stats, metrics) {
        metrics ?: resolveShotMapDisplayMetrics(dossier)
    } ?: return
    val shots = dossier.shotMap
    val homeXg = resolvedMetrics.homeXg
    val awayXg = resolvedMetrics.awayXg
    val homeXgot = resolvedMetrics.homeXgot
    val awayXgot = resolvedMetrics.awayXgot

    Card(
        colors = CardDefaults.cardColors(containerColor = KickoffTurfSurface),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(0.9.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("match_shotmap_canvas")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = dossier.match.homeTeamName.uppercase(),
                        color = KickoffPitchEmerald,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "xG ${String.format(Locale.US, "%.2f", homeXg)} • xGOT ${String.format(Locale.US, "%.2f", homeXgot)}",
                        color = KickoffFloodlightWhite,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        style = TabularNumeralTextStyle
                    )
                }

                Text(
                    text = "HALF-PITCH SHOT MAP",
                    color = KickoffFloodlightWhite,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = dossier.match.awayTeamName.uppercase(),
                        color = KickoffMistSilver,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "xG ${String.format(Locale.US, "%.2f", awayXg)} • xGOT ${String.format(Locale.US, "%.2f", awayXgot)}",
                        color = KickoffFloodlightWhite,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        style = TabularNumeralTextStyle
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Half-Pitch Penalty Box Canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(145.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(KickoffStadiumForest)
                    .border(0.9.dp, KickoffEmeraldBorder, RoundedCornerShape(10.dp))
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val lineStroke = Stroke(width = 1.6f)
                    val lineColor = KickoffFloodlightWhite.copy(alpha = 0.22f)

                    // Goal mouth at top center
                    val goalWidth = size.width * 0.22f
                    val goalLeft = (size.width - goalWidth) / 2f
                    drawRect(
                        color = KickoffFloodlightWhite.copy(alpha = 0.65f),
                        topLeft = Offset(goalLeft, 0f),
                        size = Size(goalWidth, 6f),
                        style = lineStroke
                    )

                    // 6-yard box
                    val sixYardW = size.width * 0.38f
                    val sixYardH = size.height * 0.22f
                    drawRect(
                        color = lineColor,
                        topLeft = Offset((size.width - sixYardW) / 2f, 0f),
                        size = Size(sixYardW, sixYardH),
                        style = lineStroke
                    )

                    // 18-yard penalty box
                    val penBoxW = size.width * 0.68f
                    val penBoxH = size.height * 0.56f
                    drawRect(
                        color = lineColor,
                        topLeft = Offset((size.width - penBoxW) / 2f, 0f),
                        size = Size(penBoxW, penBoxH),
                        style = lineStroke
                    )

                    // Penalty spot
                    drawCircle(
                        color = lineColor,
                        radius = 3f,
                        center = Offset(size.width / 2f, size.height * 0.38f)
                    )

                    // Plot each shot sized proportionally to xG
                    shots.forEach { shot ->
                        val cx = (shot.normalizedX.coerceIn(0.08f, 0.92f)) * size.width
                        val cy = (shot.normalizedY.coerceIn(0.08f, 0.90f)) * size.height
                        val baseRadius = (5.5f + (shot.xg.toFloat().coerceIn(0.04f, 0.85f) * 12f))
                        val shotColor = when (shot.outcome) {
                            ShotOutcome.GOAL -> KickoffFloodlightVolt
                            ShotOutcome.ON_TARGET_SAVED -> KickoffPitchEmerald
                            ShotOutcome.BLOCKED -> KickoffMistSilver
                            ShotOutcome.OFF_TARGET -> KickoffCanopyElevated
                        }
                        drawCircle(
                            color = shotColor.copy(alpha = if (shot.outcome == ShotOutcome.GOAL) 0.95f else 0.78f),
                            radius = baseRadius,
                            center = Offset(cx, cy)
                        )
                        drawCircle(
                            color = if (shot.teamSide == MatchTeamSide.HOME) KickoffPitchEmerald else KickoffMistSilver,
                            radius = baseRadius,
                            center = Offset(cx, cy),
                            style = Stroke(width = 1.8f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Shot Map Legend
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ShotLegendItem(color = KickoffFloodlightVolt, label = "Goal (${shots.count { it.outcome == ShotOutcome.GOAL }})")
                    ShotLegendItem(color = KickoffPitchEmerald, label = "On Target (${shots.count { it.outcome == ShotOutcome.ON_TARGET_SAVED }})")
                    ShotLegendItem(color = KickoffMistSilver, label = "Off/Blocked (${shots.count { it.outcome == ShotOutcome.OFF_TARGET || it.outcome == ShotOutcome.BLOCKED }})")
                }
                Text(
                    text = "Size = xG Value",
                    color = KickoffMistSilver,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun ShotLegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            color = KickoffFloodlightWhite,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
internal fun MatchBuzzInsightsCard(
    insights: List<String>
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = KickoffTurfSurface),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(0.9.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("match_buzz_insights_card")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                KickoffPulseBeacon(color = KickoffPitchEmerald, size = 14.dp)
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "SETPLAY MATCH INTELLIGENCE",
                    color = KickoffPitchEmerald,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            insights.forEach { insight ->
                Surface(
                    color = KickoffPitchBlack,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(0.6.dp, KickoffEmeraldBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = insight,
                        color = KickoffFloodlightWhite,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StatComparisonBarCard(
    stat: MatchStatComparison
) {
    val isHomeLeading = stat.homeRatio >= 0.5f
    Surface(
        color = KickoffTurfSurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = 0.7.dp,
            color = if (stat.isKeyMetric) KickoffPitchEmerald.copy(alpha = 0.55f) else KickoffEmeraldBorder
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stat.homeValueText,
                    color = if (isHomeLeading) KickoffFloodlightVolt else KickoffFloodlightWhite,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    style = TabularNumeralTextStyle
                )
                Text(
                    text = stat.statLabel,
                    color = KickoffMistSilver,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stat.awayValueText,
                    color = if (!isHomeLeading) KickoffFloodlightVolt else KickoffFloodlightWhite,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    style = TabularNumeralTextStyle
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Dual Comparison Progress Bar Track in KickoffGlassWell (#1C2C28)
            // Home bar in KickoffPitchEmerald (#10B981) / KickoffFloodlightVolt (#D4FF33), Away bar in KickoffMistSilver (#99AEA7)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(50))
                    .background(KickoffGlassWell)
            ) {
                Box(
                    modifier = Modifier
                        .weight(stat.homeRatio.coerceIn(0.08f, 0.92f))
                        .fillMaxHeight()
                        .background(if (stat.isKeyMetric && isHomeLeading) KickoffFloodlightVolt else KickoffPitchEmerald)
                )
                Spacer(modifier = Modifier.width(2.dp))
                Box(
                    modifier = Modifier
                        .weight((1f - stat.homeRatio).coerceIn(0.08f, 0.92f))
                        .fillMaxHeight()
                        .background(KickoffMistSilver)
                )
            }
        }
    }
}

// =============================================================================
// TAB 4: H2H & STANDINGS TABLE (WITH IN-PLAY LIVE TABLE & VOLT COMPETING HIGHLIGHTS)
// =============================================================================
@Composable
private fun MatchH2HAndStandingsTabContent(
    dossier: MatchFullDossier
) {
    val hasLiveOrPlayedScore = dossier.match.homeScore != null && dossier.match.awayScore != null
    var showLiveTable by remember { mutableStateOf(hasLiveOrPlayedScore) }
    val displayedStandings = remember(dossier.standingsTable, dossier.match, showLiveTable) {
        if (showLiveTable && hasLiveOrPlayedScore) {
            MatchCenterEnricher.computeLiveInPlayStandings(dossier.standingsTable, dossier.match)
        } else {
            dossier.standingsTable
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 0. SetPlay Match Intelligence Card
        if (dossier.matchBuzzInsights.isNotEmpty()) {
            item {
                MatchBuzzInsightsCard(insights = dossier.matchBuzzInsights)
            }
        }

        // 1. Team Form (Last 5 Matches — shown only when at least one club has real recent form)
        if (dossier.homeFormLast5.isNotEmpty() || dossier.awayFormLast5.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = KickoffTurfSurface),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(0.8.dp, KickoffEmeraldBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "RECENT FORM (LAST 5 MATCHES)",
                            color = KickoffPitchEmerald,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        TeamFormRow(teamName = dossier.match.homeTeamName, form = dossier.homeFormLast5)
                        Spacer(modifier = Modifier.height(6.dp))
                        TeamFormRow(teamName = dossier.match.awayTeamName, form = dossier.awayFormLast5)
                    }
                }
            }
        }

        // 2. Head-to-Head Meetings (omitted cleanly when empty so Standings sits right at the top)
        if (dossier.h2hMeetings.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = KickoffTurfSurface),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(0.8.dp, KickoffEmeraldBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "HEAD-TO-HEAD MEETINGS",
                            color = KickoffMistSilver,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        dossier.h2hMeetings.forEachIndexed { idx, h2h ->
                            H2HMeetingRow(item = h2h)
                            if (idx < dossier.h2hMeetings.size - 1) {
                                HorizontalDivider(
                                    color = KickoffEmeraldBorder,
                                    thickness = 0.5.dp,
                                    modifier = Modifier.padding(vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Competition Standings Table (with Official Table | Live Table toggle)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = KickoffTurfSurface),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(0.9.dp, KickoffEmeraldBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${dossier.match.tournamentName.uppercase()} STANDINGS",
                            color = KickoffFloodlightWhite,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.weight(1f)
                        )

                        // [ Official Table | Live Table ] Toggle Pill
                        Surface(
                            color = if (showLiveTable) KickoffPitchEmerald else KickoffPitchBlack,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(
                                0.8.dp,
                                if (showLiveTable) KickoffFloodlightVolt else KickoffEmeraldBorder
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .tvFocusablePill(
                                    accentColor = KickoffFloodlightVolt,
                                    shape = RoundedCornerShape(50),
                                    onClick = { showLiveTable = !showLiveTable }
                                )
                                .testTag("standings_live_table_toggle")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (showLiveTable) "● Live Table" else "Official Table",
                                    color = if (showLiveTable) KickoffPitchBlack else KickoffMistSilver,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))

                    if (displayedStandings.isEmpty()) {
                        Text(
                            text = "Official live competition standings table is not available from the upstream feed right now.",
                            color = KickoffMistSilver,
                            fontSize = 11.5.sp,
                            modifier = Modifier.padding(vertical = 6.dp)
                        )
                    } else {
                        // Table Header
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("#", color = KickoffMistSilver, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(36.dp))
                            Text("TEAM", color = KickoffMistSilver, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text("P", color = KickoffMistSilver, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp), textAlign = TextAlign.Center)
                            Text("W-D-L", color = KickoffMistSilver, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(46.dp), textAlign = TextAlign.Center)
                            Text("GD", color = KickoffMistSilver, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(30.dp), textAlign = TextAlign.Center)
                            Text("PTS", color = KickoffPitchEmerald, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.width(30.dp), textAlign = TextAlign.End)
                        }

                        HorizontalDivider(color = KickoffEmeraldBorder, thickness = 0.6.dp)

                        displayedStandings.forEach { row ->
                            StandingsTableRow(row = row, showLiveDelta = showLiveTable)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TeamFormRow(
    teamName: String,
    form: List<String>
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = teamName,
            color = KickoffFloodlightWhite,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            form.forEach { res ->
                val bg = when (res) {
                    "W" -> KickoffPitchEmerald
                    "D" -> KickoffStadiumForest
                    else -> KickoffPitchBlack
                }
                val txtColor = if (res == "W") KickoffPitchBlack else KickoffFloodlightWhite
                Surface(
                    color = bg,
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(0.6.dp, KickoffEmeraldBorder),
                    modifier = Modifier.size(20.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = res,
                            color = txtColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun H2HMeetingRow(item: H2HMeetingItem) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.width(78.dp)) {
            Text(item.dateLabel, color = KickoffFloodlightWhite, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            Text(item.competitionName, color = KickoffMistSilver, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            text = "${item.homeTeamName}  ${item.homeScore} - ${item.awayScore}  ${item.awayTeamName}",
            color = KickoffFloodlightWhite,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            style = TabularNumeralTextStyle,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun StandingsTableRow(
    row: LeagueStandingRow,
    showLiveDelta: Boolean = false
) {
    val isHighlighted = row.isHomeTeam || row.isAwayTeam
    val rowBg = if (isHighlighted) KickoffStadiumForest else Color.Transparent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg, RoundedCornerShape(6.dp))
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isHighlighted) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(18.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(KickoffFloodlightVolt)
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.width(if (isHighlighted) 32.dp else 39.dp)
        ) {
            Text(
                text = row.rank.toString(),
                color = if (row.rank <= 4) KickoffPitchEmerald else KickoffFloodlightWhite,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                style = TabularNumeralTextStyle
            )
            if ((showLiveDelta || row.liveRankDelta != 0) && row.liveRankDelta != 0) {
                Spacer(modifier = Modifier.width(2.dp))
                val isUp = row.liveRankDelta > 0
                Text(
                    text = if (isUp) "▲${row.liveRankDelta}" else "▼${abs(row.liveRankDelta)}",
                    color = if (isUp) KickoffPitchEmerald else KickoffLiveCrimson,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            TeamCrestImage(
                badgeUrl = row.teamBadge,
                teamName = row.teamName,
                sizeDp = 18
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = row.teamName,
                color = if (isHighlighted) KickoffFloodlightWhite else KickoffMistSilver,
                fontSize = 12.sp,
                fontWeight = if (isHighlighted) FontWeight.ExtraBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        Text(
            text = row.played.toString(),
            color = KickoffMistSilver,
            fontSize = 11.sp,
            style = TabularNumeralTextStyle,
            modifier = Modifier.width(24.dp),
            textAlign = TextAlign.Center
        )
        Text(
            text = "${row.wins}-${row.draws}-${row.losses}",
            color = KickoffMistSilver,
            fontSize = 10.sp,
            style = TabularNumeralTextStyle,
            modifier = Modifier.width(46.dp),
            textAlign = TextAlign.Center
        )
        Text(
            text = row.goalDiffFormatted,
            color = KickoffMistSilver,
            fontSize = 11.sp,
            style = TabularNumeralTextStyle,
            modifier = Modifier.width(30.dp),
            textAlign = TextAlign.Center
        )
        Text(
            text = row.points.toString(),
            color = if (isHighlighted) KickoffFloodlightVolt else KickoffFloodlightWhite,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            style = TabularNumeralTextStyle,
            modifier = Modifier.width(30.dp),
            textAlign = TextAlign.End
        )
    }
}

// =============================================================================
// TAB 5: REGIONAL TV BROADCAST GUIDE (PRIMARY FEED IN PITCH EMERALD #10B981)
// =============================================================================
@Composable
private fun MatchMenaTvGuideTabContent(
    dossier: MatchFullDossier,
    onWatchChannel: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Surface(
                color = KickoffTurfSurface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.9.dp, KickoffEmeraldBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${dossier.countryZone.flagEmoji} ${dossier.countryZone.countryName.uppercase()} • OFFICIAL TV GUIDE",
                            color = KickoffFloodlightWhite,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Surface(
                            color = KickoffPitchBlack,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(0.7.dp, KickoffEmeraldBorder)
                        ) {
                            val refEpochMs = dossier.match.kickoffEpochMs.takeIf { it > 0L } ?: System.currentTimeMillis()
                            Text(
                                text = dossier.countryZone.getUtcOffsetBadge(refEpochMs, dossier.seasonTimeMode),
                                color = KickoffFloodlightVolt,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Tap any channel below to launch it directly from your saved Favorites list. Recommended IPTV bouquet prefixes: ${dossier.countryZone.iptvCategoryPrefixes.joinToString(" • ")}.",
                        color = KickoffMistSilver,
                        fontSize = 11.sp
                    )
                }
            }
        }

        items(dossier.menaBroadcastGuide, key = { it.channelName }) { channelInfo ->
            MenaBroadcastChannelCard(
                info = channelInfo,
                onWatchClicked = { onWatchChannel(channelInfo.channelName) }
            )
        }
    }
}

@Composable
private fun MenaBroadcastChannelCard(
    info: MenaBroadcastChannelInfo,
    onWatchClicked: () -> Unit
) {
    val identity = remember(info.channelName, info.providerGroup) {
        resolveBroadcasterVisualIdentity(info.channelName.ifBlank { info.providerGroup })
    }
    Surface(
        color = identity.containerColor,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (info.isPrimaryBroadcaster) 1.3.dp else 0.9.dp,
            color = if (info.isPrimaryBroadcaster) KickoffFloodlightVolt else identity.borderColor
        ),
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusableControl(
                accentColor = KickoffFloodlightVolt,
                shape = RoundedCornerShape(14.dp),
                onClick = onWatchClicked
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "[${identity.providerShortTag}]",
                        color = identity.borderColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    KickoffBroadcastWaveIcon(
                        tint = identity.textColor,
                        size = 16.dp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = info.channelName,
                        color = identity.textColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    val confidenceBadgeLabel = when (info.confidence) {
                        ChannelConfidence.USER_PLAYLIST -> "In Your Playlist"
                        ChannelConfidence.INFERRED -> "Typical broadcaster"
                        ChannelConfidence.CONFIRMED -> "Confirmed"
                    }
                    val confidenceBadgeContainer = when (info.confidence) {
                        ChannelConfidence.USER_PLAYLIST -> KickoffPitchEmerald
                        ChannelConfidence.CONFIRMED -> KickoffStadiumForest
                        ChannelConfidence.INFERRED -> KickoffPitchBlack.copy(alpha = 0.55f)
                    }
                    val confidenceBadgeTextColor = when (info.confidence) {
                        ChannelConfidence.USER_PLAYLIST -> KickoffPitchBlack
                        ChannelConfidence.CONFIRMED -> KickoffFloodlightWhite
                        ChannelConfidence.INFERRED -> KickoffMistSilver
                    }
                    Surface(
                        color = confidenceBadgeContainer,
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(
                            0.6.dp,
                            if (info.confidence == ChannelConfidence.INFERRED) KickoffEmeraldBorder else identity.borderColor
                        )
                    ) {
                        Text(
                            text = confidenceBadgeLabel,
                            color = confidenceBadgeTextColor,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                        )
                    }
                    if (info.qualityBadge.isNotBlank()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            color = KickoffPitchBlack.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(0.6.dp, identity.borderColor)
                        ) {
                            Text(
                                text = info.qualityBadge,
                                color = KickoffFloodlightVolt,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                val subtitleParts = buildList {
                    if (info.confidence != ChannelConfidence.INFERRED && info.providerGroup.isNotBlank()) {
                        add(info.providerGroup)
                    }
                    if (info.confidence != ChannelConfidence.INFERRED && info.commentaryInfo.isNotBlank()) {
                        add(info.commentaryInfo)
                    }
                }
                if (subtitleParts.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = subtitleParts.joinToString(" • "),
                        color = KickoffMistSilver,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (info.confidence != ChannelConfidence.INFERRED && info.satelliteInfo.isNotBlank()) {
                    Text(
                        text = info.satelliteInfo,
                        color = KickoffMistSilver,
                        fontSize = 10.sp
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Button(
                onClick = onWatchClicked,
                colors = ButtonDefaults.buttonColors(
                    containerColor = KickoffPitchEmerald,
                    contentColor = KickoffPitchBlack
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(3.dp))
                Text("Watch Live Stream", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}
