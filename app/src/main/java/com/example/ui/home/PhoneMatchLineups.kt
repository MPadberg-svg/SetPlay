package com.example.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.repository.LineupStatus
import com.example.data.repository.MatchFullDossier
import com.example.data.repository.MatchLineupsData
import com.example.data.repository.MatchStatus
import com.example.data.repository.MatchTeamSide
import com.example.data.repository.MissingPlayerItem
import com.example.data.repository.PitchPlayerNode
import com.example.data.repository.PlayerStatKeys
import com.example.ui.theme.KickoffCanopyElevated
import com.example.ui.theme.KickoffEmeraldBorder
import com.example.ui.theme.KickoffFloodlightVolt
import com.example.ui.theme.KickoffFloodlightWhite
import com.example.ui.theme.KickoffGlassWell
import com.example.ui.theme.KickoffLiveCrimson
import com.example.ui.theme.KickoffMistSilver
import com.example.ui.theme.KickoffNavyElevated
import com.example.ui.theme.KickoffPitchBlack
import com.example.ui.theme.KickoffPitchEmerald
import com.example.ui.theme.KickoffRowDivider
import com.example.ui.theme.KickoffSlateMuted
import com.example.ui.theme.KickoffStadiumForest
import com.example.ui.theme.KickoffStadiumTurfAlt
import com.example.ui.theme.KickoffTerracotta
import com.example.ui.theme.KickoffTrophyGold
import com.example.ui.theme.KickoffTurfSurface
import com.example.ui.theme.TabularNumeralTextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Display mode selector for the PHONE tactical lineups view.
 */
internal enum class PhoneLineupTeamMode {
    HOME,
    AWAY,
    BOTH
}

/**
 * Composite identity for live player inspection resolution so refreshed dossiers
 * always resolve the latest node and never show stale or wrong-player data.
 */
internal data class PhonePlayerInspectionKey(
    val matchId: String,
    val teamSide: MatchTeamSide,
    val isStarter: Boolean,
    val playerId: String
)

/**
 * Constraint-driven placement for a single starter on the PHONE tactical pitch.
 */
internal data class PhonePitchPlayerPlacement(
    val player: PitchPlayerNode,
    val rowGroupIndex: Int,
    val centerX: Dp,
    val centerY: Dp,
    val jerseyCenterY: Dp,
    val markerWidth: Dp,
    val markerHeight: Dp,
    val touchBoundsLeft: Dp,
    val touchBoundsTop: Dp,
    val touchBoundsRight: Dp,
    val touchBoundsBottom: Dp,
    val normalizedX: Float,
    val normalizedY: Float
)

/**
 * Full adaptive layout plan computed from actual formation rows, available pitch width,
 * and active system font scale.
 */
internal data class PhonePitchLayoutPlan(
    val placements: List<PhonePitchPlayerPlacement>,
    val pitchHeight: Dp,
    val requiresAccessibleListFallback: Boolean
)

/**
 * Single verified player stat entry for the on-demand player detail sheet.
 */
internal data class PhonePlayerStatItem(
    val label: String,
    val value: String
)

/**
 * Summarizes genuine rated starter coverage so we never claim 0.00 averages.
 */
internal data class TeamRatingSummary(
    val averageRating: Double,
    val ratedCount: Int,
    val totalStarters: Int
) {
    val hasValidRatings: Boolean get() = ratedCount > 0 && averageRating > 0.0
    fun formatLabel(): String {
        val formattedAvg = String.format(Locale.US, "%.1f", averageRating)
        return if (ratedCount < totalStarters && totalStarters > 0) {
            "Avg $formattedAvg ($ratedCount/$totalStarters rated)"
        } else {
            "Avg $formattedAvg"
        }
    }
}

private const val PHONE_PITCH_MIN_TOUCH_DP = 48f
private const val PHONE_PITCH_SAFE_EDGE_X_DP = 10f
private const val PHONE_PITCH_SAFE_EDGE_Y_DP = 16f
private const val PHONE_PITCH_MIN_GAP_X_DP = 2f
private const val PHONE_PITCH_MIN_GAP_Y_DP = 6f
private const val PHONE_JERSEY_HEIGHT_DP = 34f

/**
 * Pure constraint-driven placement algorithm for PHONE tactical pitch markers.
 *
 * Groups players by actual `rowIndex` (supporting 4-2-3-1, 4-3-3, 3-4-3, 5-3-2,
 * uneven formations, and incomplete squads), computes strictly non-overlapping
 * `>= 48.dp x 48.dp` touch bounds inside safe pitch insets, scales pitch height
 * dynamically for large system font scales (up to 2.0x+), and signals
 * [PhonePitchLayoutPlan.requiresAccessibleListFallback] when available width
 * cannot fit the widest tactical row without crowding or overlap.
 */
internal fun computeAdaptivePhonePitchLayout(
    startingXI: List<PitchPlayerNode>,
    pitchWidthDp: Float,
    fontScale: Float = 1f
): PhonePitchLayoutPlan {
    if (startingXI.isEmpty()) {
        return PhonePitchLayoutPlan(
            placements = emptyList(),
            pitchHeight = 220.dp,
            requiresAccessibleListFallback = false
        )
    }

    val safeWidth = pitchWidthDp.coerceAtLeast(160f)
    val clampedScale = fontScale.coerceIn(0.85f, 2.2f)

    // Group by actual rowIndex ascending (0 = GK at bottom -> highest row = FWD at top)
    val groupedRows: List<List<PitchPlayerNode>> = startingXI
        .groupBy { it.rowIndex }
        .toSortedMap()
        .values
        .map { rowPlayers ->
            rowPlayers.sortedWith(
                compareBy<PitchPlayerNode>({ it.colIndex }, { it.jerseyNumber }, { it.playerId })
            )
        }

    val rowCount = groupedRows.size
    val maxCols = groupedRows.maxOfOrNull { it.size } ?: 1
    val usableWidth = safeWidth - 2f * PHONE_PITCH_SAFE_EDGE_X_DP
    val minRequiredWidth = maxCols * PHONE_PITCH_MIN_TOUCH_DP +
        (maxCols - 1).coerceAtLeast(0) * PHONE_PITCH_MIN_GAP_X_DP

    // If the widest row cannot hold independent >=48dp touch targets without overlap,
    // gracefully fall back to an accessible grouped formation list.
    if (usableWidth < minRequiredWidth) {
        return PhonePitchLayoutPlan(
            placements = emptyList(),
            pitchHeight = 0.dp,
            requiresAccessibleListFallback = true
        )
    }

    val labelHeightDp = (15f * clampedScale).coerceAtLeast(15f)
    val metaRowHeightDp = (13f * clampedScale.coerceAtMost(1.5f)).coerceAtLeast(13f)
    val markerHeightDp = (PHONE_JERSEY_HEIGHT_DP + 3f + labelHeightDp + metaRowHeightDp)
        .coerceAtLeast(PHONE_PITCH_MIN_TOUCH_DP)

    val minRequiredHeight = 2f * PHONE_PITCH_SAFE_EDGE_Y_DP +
        rowCount * markerHeightDp +
        (rowCount - 1).coerceAtLeast(0) * PHONE_PITCH_MIN_GAP_Y_DP
    val proportionalBaseHeight = (safeWidth * 1.12f).coerceIn(332f, 440f)
    val pitchHeightDp = max(proportionalBaseHeight, minRequiredHeight)

    val usableHeight = pitchHeightDp - 2f * PHONE_PITCH_SAFE_EDGE_Y_DP
    val stepY = if (rowCount <= 1) 0f else (usableHeight - markerHeightDp) / (rowCount - 1).toFloat()

    val placements = mutableListOf<PhonePitchPlayerPlacement>()
    val maxMarkerWidthCap = (82f * clampedScale.coerceAtMost(1.3f)).coerceAtLeast(PHONE_PITCH_MIN_TOUCH_DP)

    groupedRows.forEachIndexed { rowGroupIdx, rowPlayers ->
        val cols = rowPlayers.size
        val maxPossibleWidthForRow = if (cols <= 1) {
            maxMarkerWidthCap.coerceAtMost(usableWidth)
        } else {
            (usableWidth - (cols - 1) * PHONE_PITCH_MIN_GAP_X_DP) / cols.toFloat()
        }
        val markerWidthDp = maxPossibleWidthForRow.coerceIn(PHONE_PITCH_MIN_TOUCH_DP, maxMarkerWidthCap)

        val centerY = if (rowCount <= 1) {
            pitchHeightDp / 2f
        } else {
            (pitchHeightDp - PHONE_PITCH_SAFE_EDGE_Y_DP - markerHeightDp / 2f) - rowGroupIdx * stepY
        }

        val minSpanForRow = cols * markerWidthDp + (cols - 1).coerceAtLeast(0) * PHONE_PITCH_MIN_GAP_X_DP
        val desiredSpan = when (cols) {
            1 -> markerWidthDp
            2 -> min(usableWidth, safeWidth * 0.62f)
            3 -> min(usableWidth, safeWidth * 0.84f)
            else -> usableWidth
        }
        val effectiveSpan = desiredSpan.coerceIn(minSpanForRow, usableWidth)
        val startCenterX = (safeWidth - effectiveSpan) / 2f + markerWidthDp / 2f
        val stepX = if (cols <= 1) 0f else (effectiveSpan - markerWidthDp) / (cols - 1).toFloat()

        // Exact jersey vertical center inside the marker slot for accurate formation-line anchors
        val topOfSlot = centerY - markerHeightDp / 2f
        val jerseyCenterY = topOfSlot + (PHONE_JERSEY_HEIGHT_DP / 2f) + 2f

        rowPlayers.forEachIndexed { colIdx, player ->
            val centerX = if (cols <= 1) safeWidth / 2f else startCenterX + colIdx * stepX
            val left = centerX - markerWidthDp / 2f
            val right = centerX + markerWidthDp / 2f
            val top = centerY - markerHeightDp / 2f
            val bottom = centerY + markerHeightDp / 2f

            placements.add(
                PhonePitchPlayerPlacement(
                    player = player,
                    rowGroupIndex = rowGroupIdx,
                    centerX = centerX.dp,
                    centerY = centerY.dp,
                    jerseyCenterY = jerseyCenterY.dp,
                    markerWidth = markerWidthDp.dp,
                    markerHeight = markerHeightDp.dp,
                    touchBoundsLeft = left.dp,
                    touchBoundsTop = top.dp,
                    touchBoundsRight = right.dp,
                    touchBoundsBottom = bottom.dp,
                    normalizedX = (centerX / safeWidth).coerceIn(0f, 1f),
                    normalizedY = (centerY / pitchHeightDp).coerceIn(0f, 1f)
                )
            )
        }
    }

    return PhonePitchLayoutPlan(
        placements = placements,
        pitchHeight = pitchHeightDp.dp,
        requiresAccessibleListFallback = false
    )
}

/**
 * Computes tactical formation line segments directly from the final placed player nodes
 * so drawn lines always align with actual rendered jersey coordinates.
 */
internal fun computeFormationLineSegments(
    placements: List<PhonePitchPlayerPlacement>
): List<Pair<PhonePitchPlayerPlacement, PhonePitchPlayerPlacement>> {
    if (placements.size < 2) return emptyList()
    val byRow = placements.groupBy { it.rowGroupIndex }.toSortedMap()
    val rowIndices = byRow.keys.toList()
    val segments = mutableListOf<Pair<PhonePitchPlayerPlacement, PhonePitchPlayerPlacement>>()

    for (rIdx in rowIndices.indices) {
        val rowKey = rowIndices[rIdx]
        val currentRow = byRow[rowKey].orEmpty().sortedBy { it.centerX }

        // Horizontal tactical links across outfield lines (exclude GK row)
        if (rowKey > 0 && currentRow.size >= 2) {
            for (i in 0 until currentRow.lastIndex) {
                segments.add(currentRow[i] to currentRow[i + 1])
            }
        }

        // Vertical/diagonal tactical links between adjacent lines
        if (rIdx < rowIndices.lastIndex) {
            val nextRow = byRow[rowIndices[rIdx + 1]].orEmpty().sortedBy { it.centerX }
            if (nextRow.isNotEmpty()) {
                currentRow.forEach { fromNode ->
                    val nearest = nextRow.minByOrNull { toNode ->
                        abs(toNode.centerX.value - fromNode.centerX.value)
                    }
                    if (nearest != null) {
                        segments.add(fromNode to nearest)
                    }
                }
                nextRow.forEach { toNode ->
                    val alreadyConnected = segments.any { it.second.player.playerId == toNode.player.playerId }
                    if (!alreadyConnected) {
                        val nearestFrom = currentRow.minByOrNull { fromNode ->
                            abs(fromNode.centerX.value - toNode.centerX.value)
                        }
                        if (nearestFrom != null) {
                            segments.add(nearestFrom to toNode)
                        }
                    }
                }
            }
        }
    }

    return segments.distinctBy { (a, b) ->
        val id1 = a.player.playerId
        val id2 = b.player.playerId
        if (id1 <= id2) "$id1->$id2" else "$id2->$id1"
    }
}

/**
 * Computes genuine average starter rating and coverage without ever producing 0.00 placeholders.
 */
internal fun computeTeamRatingSummary(startingXI: List<PitchPlayerNode>): TeamRatingSummary {
    val ratedPlayers = startingXI.filter { it.rating > 0.0 }
    if (ratedPlayers.isEmpty()) {
        return TeamRatingSummary(
            averageRating = 0.0,
            ratedCount = 0,
            totalStarters = startingXI.size
        )
    }
    val avg = ratedPlayers.map { it.rating }.average()
    return TeamRatingSummary(
        averageRating = avg,
        ratedCount = ratedPlayers.size,
        totalStarters = startingXI.size
    )
}

/**
 * Resolves the live [PitchPlayerNode] from the current [MatchLineupsData] by composite identity.
 */
internal fun resolveLiveInspectedPlayer(
    lineups: MatchLineupsData,
    key: PhonePlayerInspectionKey?
): PitchPlayerNode? {
    if (key == null) return null
    val pool = when (key.teamSide) {
        MatchTeamSide.HOME -> if (key.isStarter) lineups.homeStartingXI else lineups.homeBench
        MatchTeamSide.AWAY -> if (key.isStarter) lineups.awayStartingXI else lineups.awayBench
    }
    return pool.firstOrNull { it.playerId == key.playerId }
}

/**
 * Builds the exact list of verified statistics available for [player], distinguishing
 * explicit zero values from unavailable fields and never misrepresenting pass percentages
 * as completed pass counts.
 */
internal fun buildTruthfulPlayerStatItems(player: PitchPlayerNode): List<PhonePlayerStatItem> {
    val items = mutableListOf<PhonePlayerStatItem>()

    if (player.hasStat(PlayerStatKeys.RATING) && player.rating > 0.0) {
        items.add(PhonePlayerStatItem("Match Rating", String.format(Locale.US, "%.1f", player.rating)))
    }
    if (player.hasStat(PlayerStatKeys.MINUTES)) {
        items.add(PhonePlayerStatItem("Minutes", "${player.minutesPlayed}'"))
    }
    if (player.hasStat(PlayerStatKeys.SHOTS_TOTAL)) {
        val shotsValue = if (player.hasStat(PlayerStatKeys.SHOTS_ON_TARGET)) {
            "${player.shotsTotal} (${player.shotsOnTarget} on target)"
        } else {
            "${player.shotsTotal}"
        }
        items.add(PhonePlayerStatItem("Shots", shotsValue))
    } else if (player.hasStat(PlayerStatKeys.SHOTS_ON_TARGET)) {
        items.add(PhonePlayerStatItem("Shots on Target", "${player.shotsOnTarget}"))
    }
    if (player.hasStat(PlayerStatKeys.XG)) {
        items.add(PhonePlayerStatItem("xG", String.format(Locale.US, "%.2f", player.expectedGoals)))
    }
    if (player.hasStat(PlayerStatKeys.XGOT)) {
        items.add(PhonePlayerStatItem("xGOT", String.format(Locale.US, "%.2f", player.expectedGoalsOnTarget)))
    }

    val hasPassesAcc = player.hasStat(PlayerStatKeys.PASSES_ACCURATE) &&
        (player.passesTotal <= 0 || player.passesAccurate <= player.passesTotal)
    val hasPassesTot = player.hasStat(PlayerStatKeys.PASSES_TOTAL)
    val hasPassPct = player.hasStat(PlayerStatKeys.PASS_ACCURACY_PCT) && player.passAccuracyPct != null

    when {
        hasPassesAcc && hasPassesTot -> {
            val pctSuffix = player.passAccuracyPct?.let { " ($it%)" }.orEmpty()
            items.add(PhonePlayerStatItem("Passes", "${player.passesAccurate}/${player.passesTotal}$pctSuffix"))
        }
        hasPassesTot && hasPassPct -> {
            items.add(PhonePlayerStatItem("Passes", "${player.passesTotal} (${player.passAccuracyPct}%)"))
        }
        hasPassPct -> {
            items.add(PhonePlayerStatItem("Pass Accuracy", "${player.passAccuracyPct}%"))
        }
        hasPassesTot -> {
            items.add(PhonePlayerStatItem("Total Passes", "${player.passesTotal}"))
        }
        hasPassesAcc -> {
            items.add(PhonePlayerStatItem("Accurate Passes", "${player.passesAccurate}"))
        }
    }

    if (player.hasStat(PlayerStatKeys.TOUCHES)) {
        items.add(PhonePlayerStatItem("Touches", "${player.touches}"))
    }
    if (player.hasStat(PlayerStatKeys.DUELS_WON)) {
        items.add(PhonePlayerStatItem("Duels Won", "${player.duelsWon}"))
    }
    if (player.hasStat(PlayerStatKeys.SAVES)) {
        items.add(PhonePlayerStatItem("Saves", "${player.saves}"))
    }

    return items
}

/**
 * PHONE-exclusive tactical lineups tab content for PH-51 T-125.
 * Uses a single top-level [LazyColumn], adaptive non-overlapping pitch layout,
 * honest status/rating summaries, and an on-demand Material 3 [ModalBottomSheet]
 * for live player inspection. Never invoked on Android TV.
 */
@Composable
internal fun PhoneMatchLineupsTabContent(
    dossier: MatchFullDossier,
    onRefreshLineups: () -> Unit = {},
    hideScoreSpoilers: Boolean = false
) {
    val lineups = remember(dossier.lineups, hideScoreSpoilers) {
        if (hideScoreSpoilers) {
            KickoffScoreVisibilityPolicy.sanitizeLineupsForSpoilerProtection(dossier.lineups)
        } else {
            dossier.lineups
        }
    }
    val match = dossier.match
    val hasHomeLineup = lineups.homeStartingXI.isNotEmpty()
    val hasAwayLineup = lineups.awayStartingXI.isNotEmpty()
    val hasAnyLineup = hasHomeLineup || hasAwayLineup

    // Default to the genuinely available team if only one side is populated
    val defaultMode = remember(match.matchId, hasHomeLineup, hasAwayLineup) {
        when {
            hasHomeLineup -> PhoneLineupTeamMode.HOME
            hasAwayLineup -> PhoneLineupTeamMode.AWAY
            else -> PhoneLineupTeamMode.HOME
        }
    }
    var teamMode by rememberSaveable(match.matchId) { mutableStateOf(defaultMode) }
    var showFormationLines by rememberSaveable(match.matchId) { mutableStateOf(false) }
    val listState = rememberLazyListState()

    // Composite key for live player inspection (clears automatically if match changes)
    var selectedPlayerKey by remember(match.matchId) {
        mutableStateOf<PhonePlayerInspectionKey?>(null)
    }
    var pendingFocusRestoreKey by remember(match.matchId) {
        mutableStateOf<PhonePlayerInspectionKey?>(null)
    }
    val playerFocusRequesters = remember(match.matchId) {
        mutableMapOf<PhonePlayerInspectionKey, FocusRequester>()
    }
    fun focusRequesterFor(key: PhonePlayerInspectionKey): FocusRequester =
        playerFocusRequesters.getOrPut(key) { FocusRequester() }

    val resolvedInspectedPlayer = resolveLiveInspectedPlayer(lineups, selectedPlayerKey)

    // If a live refresh removes the currently inspected player, dismiss safely
    LaunchedEffect(selectedPlayerKey, resolvedInspectedPlayer) {
        if (selectedPlayerKey != null && resolvedInspectedPlayer == null) {
            selectedPlayerKey = null
        }
    }

    // Restore focus back to the originating player node after the inspection sheet dismisses
    LaunchedEffect(selectedPlayerKey, pendingFocusRestoreKey) {
        val restoreKey = pendingFocusRestoreKey
        if (selectedPlayerKey == null && restoreKey != null) {
            runCatching { playerFocusRequesters[restoreKey]?.requestFocus() }
            pendingFocusRestoreKey = null
        }
    }

    // Auto-select available side if previously on an unavailable side when first loaded
    LaunchedEffect(hasHomeLineup, hasAwayLineup) {
        if (!hasHomeLineup && hasAwayLineup && teamMode == PhoneLineupTeamMode.HOME) {
            teamMode = PhoneLineupTeamMode.AWAY
        } else if (hasHomeLineup && !hasAwayLineup && teamMode == PhoneLineupTeamMode.AWAY) {
            teamMode = PhoneLineupTeamMode.HOME
        }
    }

    if (!hasAnyLineup) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("phone_match_lineups_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "lineups_empty") {
                PhoneLineupsUnavailableCard(
                    headline = lineups.lineupStatusHeadline.ifBlank { "Lineups not published yet" },
                    subtext = lineups.lineupStatusSubtext.ifBlank {
                        "Official starting XIs typically arrive 45–60 minutes before kickoff."
                    },
                    onRefreshLineups = onRefreshLineups
                )
            }
            if (lineups.missingPlayers.isNotEmpty()) {
                item(key = "missing_players_empty_state") {
                    PhoneMissingPlayersCard(
                        missingPlayers = lineups.missingPlayers,
                        homeTeamName = match.homeTeamName,
                        awayTeamName = match.awayTeamName
                    )
                }
            }
        }
        return
    }

    val openPlayerInspection: (MatchTeamSide, Boolean, PitchPlayerNode) -> Unit = { side, isStarter, player ->
        val key = PhonePlayerInspectionKey(
            matchId = match.matchId,
            teamSide = side,
            isStarter = isStarter,
            playerId = player.playerId
        )
        pendingFocusRestoreKey = key
        selectedPlayerKey = key
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("phone_match_lineups_list"),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Compact team selector (Home / Away / Both) + Formation lines toggle
        item(key = "lineup_controls") {
            PhoneLineupControlsBar(
                homeTeamName = match.homeTeamName,
                homeBadgeUrl = match.homeTeamBadge,
                awayTeamName = match.awayTeamName,
                awayBadgeUrl = match.awayTeamBadge,
                selectedMode = teamMode,
                onSelectMode = { teamMode = it },
                showFormationLines = showFormationLines,
                onToggleFormationLines = { showFormationLines = !showFormationLines }
            )
        }

        // 2. Concise confirmation/status banner (never claims Live Telemetry on finished matches)
        item(key = "lineup_status_strip") {
            PhoneLineupStatusStrip(
                matchStatus = match.status,
                lineups = lineups
            )
        }

        // 3. Home team tactical pitch & substitutes (when HOME or BOTH)
        if (teamMode == PhoneLineupTeamMode.HOME || teamMode == PhoneLineupTeamMode.BOTH) {
            item(key = "home_pitch_section") {
                if (hasHomeLineup) {
                    PhoneTeamTacticalSection(
                        teamSide = MatchTeamSide.HOME,
                        teamName = match.homeTeamName,
                        badgeUrl = match.homeTeamBadge,
                        formation = lineups.homeFormation,
                        coachName = lineups.homeCoach,
                        startingXI = lineups.homeStartingXI,
                        isConfirmed = lineups.isConfirmed,
                        lineupStatus = lineups.lineupStatus,
                        showFormationLines = showFormationLines,
                        cardTestTag = "single_team_pitch_card_home",
                        focusRequesterProvider = { playerId ->
                            focusRequesterFor(
                                PhonePlayerInspectionKey(match.matchId, MatchTeamSide.HOME, true, playerId)
                            )
                        },
                        onSelectPlayer = { player ->
                            openPlayerInspection(MatchTeamSide.HOME, true, player)
                        }
                    )
                } else {
                    PhoneSingleSideUnavailableNotice(
                        teamName = match.homeTeamName,
                        onRefreshLineups = onRefreshLineups
                    )
                }
            }

            if (lineups.homeBench.isNotEmpty()) {
                item(key = "home_bench_section") {
                    PhoneSubstitutesCard(
                        teamSide = MatchTeamSide.HOME,
                        teamKey = "home",
                        teamName = match.homeTeamName,
                        bench = lineups.homeBench,
                        focusRequesterProvider = { playerId ->
                            focusRequesterFor(
                                PhonePlayerInspectionKey(match.matchId, MatchTeamSide.HOME, false, playerId)
                            )
                        },
                        onSelectPlayer = { player ->
                            openPlayerInspection(MatchTeamSide.HOME, false, player)
                        }
                    )
                }
            }
        }

        // 4. Away team tactical pitch & substitutes (when AWAY or BOTH)
        if (teamMode == PhoneLineupTeamMode.AWAY || teamMode == PhoneLineupTeamMode.BOTH) {
            item(key = "away_pitch_section") {
                if (hasAwayLineup) {
                    PhoneTeamTacticalSection(
                        teamSide = MatchTeamSide.AWAY,
                        teamName = match.awayTeamName,
                        badgeUrl = match.awayTeamBadge,
                        formation = lineups.awayFormation,
                        coachName = lineups.awayCoach,
                        startingXI = lineups.awayStartingXI,
                        isConfirmed = lineups.isConfirmed,
                        lineupStatus = lineups.lineupStatus,
                        showFormationLines = showFormationLines,
                        cardTestTag = "single_team_pitch_card_away",
                        focusRequesterProvider = { playerId ->
                            focusRequesterFor(
                                PhonePlayerInspectionKey(match.matchId, MatchTeamSide.AWAY, true, playerId)
                            )
                        },
                        onSelectPlayer = { player ->
                            openPlayerInspection(MatchTeamSide.AWAY, true, player)
                        }
                    )
                } else {
                    PhoneSingleSideUnavailableNotice(
                        teamName = match.awayTeamName,
                        onRefreshLineups = onRefreshLineups
                    )
                }
            }

            if (lineups.awayBench.isNotEmpty()) {
                item(key = "away_bench_section") {
                    PhoneSubstitutesCard(
                        teamSide = MatchTeamSide.AWAY,
                        teamKey = "away",
                        teamName = match.awayTeamName,
                        bench = lineups.awayBench,
                        focusRequesterProvider = { playerId ->
                            focusRequesterFor(
                                PhonePlayerInspectionKey(match.matchId, MatchTeamSide.AWAY, false, playerId)
                            )
                        },
                        onSelectPlayer = { player ->
                            openPlayerInspection(MatchTeamSide.AWAY, false, player)
                        }
                    )
                }
            }
        }

        // 5. Missing / injured / suspended players (preserved cleanly when available)
        val filteredMissing = when (teamMode) {
            PhoneLineupTeamMode.HOME -> lineups.missingPlayers.filter { it.teamSide == MatchTeamSide.HOME }
            PhoneLineupTeamMode.AWAY -> lineups.missingPlayers.filter { it.teamSide == MatchTeamSide.AWAY }
            PhoneLineupTeamMode.BOTH -> lineups.missingPlayers
        }
        if (filteredMissing.isNotEmpty()) {
            item(key = "missing_players_section") {
                PhoneMissingPlayersCard(
                    missingPlayers = filteredMissing,
                    homeTeamName = match.homeTeamName,
                    awayTeamName = match.awayTeamName
                )
            }
        }

        item(key = "lineups_bottom_spacer") {
            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    // 6. On-demand Material 3 ModalBottomSheet player inspector (PHONE ONLY)
    val activeKey = selectedPlayerKey
    if (activeKey != null && resolvedInspectedPlayer != null) {
        val clubName = if (activeKey.teamSide == MatchTeamSide.HOME) {
            match.homeTeamName
        } else {
            match.awayTeamName
        }
        val clubBadgeUrl = if (activeKey.teamSide == MatchTeamSide.HOME) {
            match.homeTeamBadge
        } else {
            match.awayTeamBadge
        }
        PhonePlayerInspectionSheet(
            player = resolvedInspectedPlayer,
            teamSide = activeKey.teamSide,
            isStarter = activeKey.isStarter,
            clubName = clubName,
            clubBadgeUrl = clubBadgeUrl,
            onDismiss = { selectedPlayerKey = null }
        )
    }
}

@Composable
private fun PhoneLineupControlsBar(
    homeTeamName: String,
    homeBadgeUrl: String,
    awayTeamName: String,
    awayBadgeUrl: String,
    selectedMode: PhoneLineupTeamMode,
    onSelectMode: (PhoneLineupTeamMode) -> Unit,
    showFormationLines: Boolean,
    onToggleFormationLines: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Segmented team selector (Home / Away / Both), every button >= 48.dp touch target
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = KickoffTurfSurface,
            border = BorderStroke(1.dp, KickoffEmeraldBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PhoneLineupModeChip(
                    label = homeTeamName,
                    badgeUrl = homeBadgeUrl,
                    selected = selectedMode == PhoneLineupTeamMode.HOME,
                    onClick = { onSelectMode(PhoneLineupTeamMode.HOME) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pitch_mode_home_only")
                )
                PhoneLineupModeChip(
                    label = awayTeamName,
                    badgeUrl = awayBadgeUrl,
                    selected = selectedMode == PhoneLineupTeamMode.AWAY,
                    onClick = { onSelectMode(PhoneLineupTeamMode.AWAY) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pitch_mode_away_only")
                )
                PhoneLineupModeChip(
                    label = "Both",
                    badgeUrl = null,
                    selected = selectedMode == PhoneLineupTeamMode.BOTH,
                    onClick = { onSelectMode(PhoneLineupTeamMode.BOTH) },
                    modifier = Modifier
                        .widthIn(min = 68.dp)
                        .testTag("pitch_mode_both")
                )
            }
        }

        // Secondary action row: Formation lines toggle (never labeled "Passing network")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = onToggleFormationLines,
                shape = RoundedCornerShape(12.dp),
                color = if (showFormationLines) KickoffPitchEmerald.copy(alpha = 0.22f) else KickoffTurfSurface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (showFormationLines) KickoffPitchEmerald else KickoffEmeraldBorder
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("toggle_passing_links_btn")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                if (showFormationLines) KickoffFloodlightVolt else KickoffSlateMuted
                            )
                    )
                    Text(
                        text = "Formation lines",
                        color = if (showFormationLines) KickoffFloodlightWhite else KickoffMistSilver,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PhoneLineupModeChip(
    label: String,
    badgeUrl: String?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) KickoffCanopyElevated else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, KickoffPitchEmerald.copy(alpha = 0.7f)) else null,
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (badgeUrl != null) {
                TeamCrestImage(
                    badgeUrl = badgeUrl,
                    teamName = label,
                    sizeDp = 18
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = label,
                color = if (selected) KickoffFloodlightWhite else KickoffMistSilver,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PhoneLineupStatusStrip(
    matchStatus: MatchStatus,
    lineups: MatchLineupsData
) {
    val badgeText = when {
        lineups.isConfirmed -> "Confirmed XI"
        lineups.lineupStatus == LineupStatus.PREDICTED -> "Projected XI"
        else -> "Lineup Info"
    }
    val badgeColor = if (lineups.isConfirmed) KickoffPitchEmerald else KickoffTrophyGold

    // Ensure finished matches never display stale "Live Pitch Telemetry" copy
    val safeHeadline = remember(matchStatus, lineups.lineupStatusHeadline, lineups.isConfirmed) {
        val raw = lineups.lineupStatusHeadline.trim()
        if (matchStatus == MatchStatus.FINISHED && raw.contains("Live Pitch Telemetry", ignoreCase = true)) {
            if (lineups.isConfirmed) "Official Starting XI • Full-Time Lineups" else "Full-Time Lineups"
        } else {
            raw.ifBlank {
                if (lineups.isConfirmed) "Official Starting XI" else "Expected Starting XI"
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(KickoffTurfSurface)
            .border(1.dp, KickoffEmeraldBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = badgeColor.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f))
        ) {
            Text(
                text = badgeText,
                color = badgeColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }
        Text(
            text = safeHeadline,
            color = KickoffMistSilver,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun PhoneTeamTacticalSection(
    teamSide: MatchTeamSide,
    teamName: String,
    badgeUrl: String,
    formation: String,
    coachName: String,
    startingXI: List<PitchPlayerNode>,
    isConfirmed: Boolean,
    lineupStatus: LineupStatus,
    showFormationLines: Boolean,
    cardTestTag: String,
    focusRequesterProvider: (String) -> FocusRequester,
    onSelectPlayer: (PitchPlayerNode) -> Unit
) {
    val ratingSummary = remember(startingXI) { computeTeamRatingSummary(startingXI) }
    val density = LocalDensity.current
    val fontScale = density.fontScale

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = KickoffTurfSurface,
        border = BorderStroke(1.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(cardTestTag)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Concise team header: crest, team name, formation, optional coach, honest avg rating
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(KickoffCanopyElevated)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TeamCrestImage(
                        badgeUrl = badgeUrl,
                        teamName = teamName,
                        sizeDp = 24
                    )
                    Text(
                        text = teamName,
                        color = KickoffFloodlightWhite,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (formation.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = KickoffGlassWell,
                            border = BorderStroke(1.dp, KickoffEmeraldBorder)
                        ) {
                            Text(
                                text = formation,
                                color = KickoffFloodlightWhite,
                                style = TabularNumeralTextStyle.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                val hasMetaRow = coachName.isNotBlank() || ratingSummary.hasValidRatings
                if (hasMetaRow) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (coachName.isNotBlank()) {
                            Text(
                                text = "Coach: $coachName",
                                color = KickoffMistSilver,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        } else {
                            Spacer(modifier = Modifier.width(1.dp))
                        }
                        if (ratingSummary.hasValidRatings) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = KickoffPitchEmerald.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = ratingSummary.formatLabel(),
                                    color = KickoffFloodlightVolt,
                                    style = TabularNumeralTextStyle.copy(
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Adaptive pitch surface (or accessible grouped formation list fallback on ultra-narrow widths)
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val availableWidthDp = maxWidth.value
                val layoutPlan = remember(startingXI, availableWidthDp, fontScale) {
                    computeAdaptivePhonePitchLayout(
                        startingXI = startingXI,
                        pitchWidthDp = availableWidthDp,
                        fontScale = fontScale
                    )
                }

                if (layoutPlan.requiresAccessibleListFallback) {
                    PhoneAccessibleFormationList(
                        teamSide = teamSide,
                        startingXI = startingXI,
                        focusRequesterProvider = focusRequesterProvider,
                        onSelectPlayer = onSelectPlayer
                    )
                } else {
                    val formationSegments = remember(layoutPlan.placements, showFormationLines) {
                        if (showFormationLines) {
                            computeFormationLineSegments(layoutPlan.placements)
                        } else {
                            emptyList()
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(layoutPlan.pitchHeight)
                    ) {
                        // Deep emerald striped stadium turf + crisp field lines + optional formation lines
                        PhoneStadiumPitchCanvas(
                            formationSegments = formationSegments,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Player jersey markers placed at strictly non-overlapping coordinates
                        layoutPlan.placements.forEach { placement ->
                            PhonePitchPlayerMarker(
                                placement = placement,
                                teamSide = teamSide,
                                focusRequester = focusRequesterProvider(placement.player.playerId),
                                onClick = { onSelectPlayer(placement.player) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneStadiumPitchCanvas(
    formationSegments: List<Pair<PhonePitchPlayerPlacement, PhonePitchPlayerPlacement>>,
    modifier: Modifier = Modifier
) {
    val lineColor = KickoffFloodlightWhite.copy(alpha = 0.17f)
    val formationLineColor = KickoffFloodlightVolt.copy(alpha = 0.30f)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stripeCount = 8
        val stripeH = h / stripeCount.toFloat()

        // Alternating deep emerald mowed stripes
        for (i in 0 until stripeCount) {
            drawRect(
                color = if (i % 2 == 0) KickoffStadiumForest else KickoffStadiumTurfAlt,
                topLeft = Offset(0f, i * stripeH),
                size = Size(w, stripeH + 1f)
            )
        }

        // Subtle stadium floodlight vignette
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    KickoffPitchBlack.copy(alpha = 0.16f),
                    Color.Transparent,
                    KickoffPitchBlack.copy(alpha = 0.22f)
                )
            ),
            size = size
        )

        val inset = 8.dp.toPx()
        val strokePx = 1.2.dp.toPx()
        val pitchW = (w - inset * 2f).coerceAtLeast(1f)
        val pitchH = (h - inset * 2f).coerceAtLeast(1f)

        // Outer touchline
        drawRoundRect(
            color = lineColor,
            topLeft = Offset(inset, inset),
            size = Size(pitchW, pitchH),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
            style = Stroke(width = strokePx)
        )

        // Halfway line & center circle
        val midY = h / 2f
        val midX = w / 2f
        drawLine(
            color = lineColor,
            start = Offset(inset, midY),
            end = Offset(w - inset, midY),
            strokeWidth = strokePx
        )
        val centerRadius = (pitchW * 0.14f).coerceIn(22.dp.toPx(), 48.dp.toPx())
        drawCircle(
            color = lineColor,
            radius = centerRadius,
            center = Offset(midX, midY),
            style = Stroke(width = strokePx)
        )
        drawCircle(
            color = lineColor,
            radius = 2.5.dp.toPx(),
            center = Offset(midX, midY)
        )

        // Top & bottom penalty boxes + 6-yard boxes
        val penW = pitchW * 0.56f
        val penH = pitchH * 0.15f
        val sixW = pitchW * 0.28f
        val sixH = pitchH * 0.06f

        // Top penalty area (attacking goal)
        drawRect(
            color = lineColor,
            topLeft = Offset(midX - penW / 2f, inset),
            size = Size(penW, penH),
            style = Stroke(width = strokePx)
        )
        drawRect(
            color = lineColor,
            topLeft = Offset(midX - sixW / 2f, inset),
            size = Size(sixW, sixH),
            style = Stroke(width = strokePx)
        )

        // Bottom penalty area (GK goal)
        drawRect(
            color = lineColor,
            topLeft = Offset(midX - penW / 2f, h - inset - penH),
            size = Size(penW, penH),
            style = Stroke(width = strokePx)
        )
        drawRect(
            color = lineColor,
            topLeft = Offset(midX - sixW / 2f, h - inset - sixH),
            size = Size(sixW, sixH),
            style = Stroke(width = strokePx)
        )

        // Optional tactical formation lines drawn from exact placed player coordinates
        if (formationSegments.isNotEmpty()) {
            val dashEffect = PathEffect.dashPathEffect(
                floatArrayOf(5.dp.toPx(), 4.dp.toPx()),
                0f
            )
            formationSegments.forEach { (from, to) ->
                drawLine(
                    color = formationLineColor,
                    start = Offset(from.centerX.toPx(), from.jerseyCenterY.toPx()),
                    end = Offset(to.centerX.toPx(), to.jerseyCenterY.toPx()),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = dashEffect
                )
            }
        }
    }
}

@Composable
private fun PhonePitchPlayerMarker(
    placement: PhonePitchPlayerPlacement,
    teamSide: MatchTeamSide,
    focusRequester: FocusRequester,
    onClick: () -> Unit
) {
    val player = placement.player
    val isGoalkeeper = player.positionCode.equals("GK", ignoreCase = true) || player.rowIndex == 0
    val displayShortName = remember(player.shortName, player.name) {
        player.shortName.ifBlank { player.name }
    }
    val accessibilityDescription = remember(player) {
        buildString {
            append(player.name)
            if (player.jerseyNumber > 0) append(", number ${player.jerseyNumber}")
            if (player.positionCode.isNotBlank()) append(", ${player.positionCode}")
            if (player.isCaptain) append(", captain")
            if (player.rating > 0.0) {
                append(", rating ${String.format(Locale.US, "%.1f", player.rating)}")
            }
            if (player.isMvp && player.rating > 0.0) append(", match MVP")
            if (player.goals > 0) append(", ${player.goals} goals")
            if (player.assists > 0) append(", ${player.assists} assists")
            if (player.hasRedCard) append(", red card")
            else if (player.hasYellowCard) append(", yellow card")
            if (!player.subbedOffMinute.isNullOrBlank()) append(", substituted off at ${player.subbedOffMinute}")
        }
    }

    Column(
        modifier = Modifier
            .offset(x = placement.touchBoundsLeft, y = placement.touchBoundsTop)
            .size(width = placement.markerWidth, height = placement.markerHeight)
            .clip(RoundedCornerShape(10.dp))
            .focusRequester(focusRequester)
            .focusable()
            .semantics { contentDescription = accessibilityDescription }
            .clickable(
                role = Role.Button,
                onClickLabel = "Inspect ${player.name}",
                onClick = onClick
            )
            .testTag("pitch_player_${player.playerId}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top
    ) {
        // Jersey graphic + compact corner badges (number sits inside shirt; never duplicated below)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(PHONE_JERSEY_HEIGHT_DP.dp + 2.dp),
            contentAlignment = Alignment.Center
        ) {
            PhonePlayerJerseyGraphic(
                jerseyNumber = player.jerseyNumber,
                teamSide = teamSide,
                isGoalkeeper = isGoalkeeper,
                modifier = Modifier.size(width = 36.dp, height = PHONE_JERSEY_HEIGHT_DP.dp)
            )

            // Top-end badge: valid rating (only when > 0.0) + optional MVP star
            if (player.rating > 0.0) {
                val ratingBg = when {
                    player.isMvp -> KickoffFloodlightVolt
                    player.rating >= 7.5 -> KickoffPitchEmerald
                    player.rating >= 6.5 -> KickoffTrophyGold
                    else -> KickoffLiveCrimson
                }
                val ratingFg = if (player.isMvp) KickoffPitchBlack else KickoffFloodlightWhite
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .clip(RoundedCornerShape(5.dp))
                        .background(ratingBg)
                        .padding(horizontal = 3.dp, vertical = 1.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    if (player.isMvp) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            tint = ratingFg,
                            modifier = Modifier.size(8.dp)
                        )
                    }
                    Text(
                        text = String.format(Locale.US, "%.1f", player.rating),
                        color = ratingFg,
                        style = TabularNumeralTextStyle.copy(
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        ),
                        maxLines = 1
                    )
                }
            }

            // Top-start badge: captain armband or card / goal indicator
            if (player.isCaptain) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .clip(CircleShape)
                        .background(KickoffTrophyGold)
                        .padding(horizontal = 3.5.dp, vertical = 0.5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "C",
                        color = KickoffPitchBlack,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        // Crisp 1-line short name pill
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(KickoffPitchBlack.copy(alpha = 0.62f))
                .padding(horizontal = 4.dp, vertical = 1.dp)
        ) {
            Text(
                text = displayShortName,
                color = KickoffFloodlightWhite,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }

        // Compact event indicators row (goals, cards, sub-off)
        val hasCompactEvents = player.goals > 0 || player.hasYellowCard || player.hasRedCard ||
            !player.subbedOffMinute.isNullOrBlank()
        if (hasCompactEvents) {
            Row(
                modifier = Modifier.padding(top = 1.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (player.goals > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        KickoffMatchGoalBallIcon(
                            modifier = Modifier.size(9.dp),
                            tint = KickoffFloodlightWhite,
                            accentColor = KickoffPitchEmerald
                        )
                        if (player.goals > 1) {
                            Text(
                                text = "×${player.goals}",
                                color = KickoffFloodlightVolt,
                                style = TabularNumeralTextStyle.copy(
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                        }
                    }
                }
                if (player.hasRedCard) {
                    KickoffSoccerCardIcon(
                        color = KickoffLiveCrimson,
                        size = 9.dp
                    )
                } else if (player.hasYellowCard) {
                    KickoffSoccerCardIcon(
                        color = KickoffTrophyGold,
                        size = 9.dp
                    )
                }
                if (!player.subbedOffMinute.isNullOrBlank()) {
                    KickoffSubDualArrowIcon(
                        size = 9.dp
                    )
                }
            }
        }
    }
}

/**
 * Vector football jersey graphic with jersey number cleanly rendered inside the shirt.
 */
@Composable
internal fun PhonePlayerJerseyGraphic(
    jerseyNumber: Int,
    teamSide: MatchTeamSide,
    isGoalkeeper: Boolean,
    modifier: Modifier = Modifier
) {
    val fillColor = when {
        isGoalkeeper && teamSide == MatchTeamSide.HOME -> KickoffTrophyGold
        isGoalkeeper && teamSide == MatchTeamSide.AWAY -> KickoffTerracotta
        teamSide == MatchTeamSide.HOME -> KickoffPitchEmerald
        else -> KickoffNavyElevated
    }
    val trimColor = when {
        isGoalkeeper && teamSide == MatchTeamSide.HOME -> KickoffPitchBlack
        else -> KickoffFloodlightWhite
    }
    val numberColor = when {
        isGoalkeeper && teamSide == MatchTeamSide.HOME -> KickoffPitchBlack
        else -> KickoffFloodlightWhite
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val jerseyPath = Path().apply {
                moveTo(w * 0.32f, h * 0.08f)
                lineTo(w * 0.14f, h * 0.18f)
                lineTo(w * 0.04f, h * 0.44f)
                lineTo(w * 0.22f, h * 0.50f)
                lineTo(w * 0.24f, h * 0.38f)
                lineTo(w * 0.22f, h * 0.94f)
                lineTo(w * 0.78f, h * 0.94f)
                lineTo(w * 0.76f, h * 0.38f)
                lineTo(w * 0.78f, h * 0.50f)
                lineTo(w * 0.96f, h * 0.44f)
                lineTo(w * 0.86f, h * 0.18f)
                lineTo(w * 0.68f, h * 0.08f)
                quadraticTo(w * 0.50f, h * 0.20f, w * 0.32f, h * 0.08f)
                close()
            }
            // Soft shadow base
            drawPath(
                path = jerseyPath,
                color = KickoffPitchBlack.copy(alpha = 0.42f),
                style = Stroke(width = 2.6.dp.toPx(), join = StrokeJoin.Round)
            )
            // Shirt body
            drawPath(
                path = jerseyPath,
                color = fillColor
            )
            // Crisp kit outline
            drawPath(
                path = jerseyPath,
                color = trimColor.copy(alpha = 0.85f),
                style = Stroke(width = 1.2.dp.toPx(), join = StrokeJoin.Round)
            )
        }
        if (jerseyNumber > 0) {
            Text(
                text = jerseyNumber.toString(),
                color = numberColor,
                style = TabularNumeralTextStyle.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black
                ),
                maxLines = 1,
                modifier = Modifier.padding(top = 3.dp)
            )
        }
    }
}

/**
 * Accessible grouped formation list fallback used automatically when available width
 * cannot fit the widest tactical row with independent >= 48.dp touch targets.
 */
@Composable
private fun PhoneAccessibleFormationList(
    teamSide: MatchTeamSide,
    startingXI: List<PitchPlayerNode>,
    focusRequesterProvider: (String) -> FocusRequester,
    onSelectPlayer: (PitchPlayerNode) -> Unit
) {
    val grouped = remember(startingXI) {
        startingXI
            .groupBy { it.rowIndex }
            .toSortedMap()
            .entries
            .toList()
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(KickoffStadiumForest.copy(alpha = 0.55f))
            .padding(12.dp)
            .testTag("phone_lineups_accessible_list_fallback"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        grouped.forEach { (rowIdx, players) ->
            val groupLabel = when (rowIdx) {
                0 -> "Goalkeeper"
                1 -> "Defence"
                2 -> "Midfield"
                else -> "Attack"
            }
            Text(
                text = groupLabel,
                color = KickoffMistSilver,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            players.sortedBy { it.colIndex }.forEach { player ->
                PhonePlayerInteractiveRow(
                    player = player,
                    teamSide = teamSide,
                    isStarter = true,
                    rowTestTag = "pitch_player_${player.playerId}",
                    focusRequester = focusRequesterProvider(player.playerId),
                    onClick = { onSelectPlayer(player) }
                )
            }
        }
    }
}

@Composable
private fun PhoneSubstitutesCard(
    teamSide: MatchTeamSide,
    teamKey: String,
    teamName: String,
    bench: List<PitchPlayerNode>,
    focusRequesterProvider: (String) -> FocusRequester,
    onSelectPlayer: (PitchPlayerNode) -> Unit
) {
    val fontScale = LocalDensity.current.fontScale

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = KickoffTurfSurface,
        border = BorderStroke(1.dp, KickoffEmeraldBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Substitutes · $teamName",
                    color = KickoffFloodlightWhite,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "${bench.size}",
                    color = KickoffMistSilver,
                    style = TabularNumeralTextStyle.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                )
            }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val useTwoColumns = maxWidth >= 380.dp && fontScale <= 1.25f
                if (useTwoColumns) {
                    val rows = remember(bench) { bench.chunked(2) }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        rows.forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { player ->
                                    Box(modifier = Modifier.weight(1f)) {
                                        PhonePlayerInteractiveRow(
                                            player = player,
                                            teamSide = teamSide,
                                            isStarter = false,
                                            rowTestTag = "bench_player_${teamKey}_${player.playerId}",
                                            focusRequester = focusRequesterProvider(player.playerId),
                                            onClick = { onSelectPlayer(player) }
                                        )
                                    }
                                }
                                if (pair.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        bench.forEach { player ->
                            PhonePlayerInteractiveRow(
                                player = player,
                                teamSide = teamSide,
                                isStarter = false,
                                rowTestTag = "bench_player_${teamKey}_${player.playerId}",
                                focusRequester = focusRequesterProvider(player.playerId),
                                onClick = { onSelectPlayer(player) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhonePlayerInteractiveRow(
    player: PitchPlayerNode,
    teamSide: MatchTeamSide,
    isStarter: Boolean,
    rowTestTag: String,
    focusRequester: FocusRequester,
    onClick: () -> Unit
) {
    val isGoalkeeper = player.positionCode.equals("GK", ignoreCase = true) || (isStarter && player.rowIndex == 0)

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = KickoffCanopyElevated,
        border = BorderStroke(1.dp, KickoffRowDivider),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .focusRequester(focusRequester)
            .focusable()
            .testTag(rowTestTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PhonePlayerJerseyGraphic(
                jerseyNumber = player.jerseyNumber,
                teamSide = teamSide,
                isGoalkeeper = isGoalkeeper,
                modifier = Modifier.size(width = 30.dp, height = 28.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = player.name,
                    color = KickoffFloodlightWhite,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (player.positionCode.isNotBlank()) {
                        Text(
                            text = player.positionCode,
                            color = KickoffMistSilver,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                    if (!player.subbedOnMinute.isNullOrBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            KickoffSubDualArrowIcon(size = 11.dp)
                            Text(
                                text = player.subbedOnMinute,
                                color = KickoffPitchEmerald,
                                style = TabularNumeralTextStyle.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                maxLines = 1
                            )
                        }
                    }
                    if (player.goals > 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            KickoffMatchGoalBallIcon(modifier = Modifier.size(11.dp))
                            if (player.goals > 1) {
                                Text(
                                    text = "×${player.goals}",
                                    color = KickoffFloodlightVolt,
                                    style = TabularNumeralTextStyle.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }
                        }
                    }
                    if (player.hasRedCard) {
                        KickoffSoccerCardIcon(color = KickoffLiveCrimson, size = 11.dp)
                    } else if (player.hasYellowCard) {
                        KickoffSoccerCardIcon(color = KickoffTrophyGold, size = 11.dp)
                    }
                }
            }
            if (player.rating > 0.0) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = KickoffPitchEmerald.copy(alpha = 0.18f)
                ) {
                    Text(
                        text = String.format(Locale.US, "%.1f", player.rating),
                        color = KickoffFloodlightVolt,
                        style = TabularNumeralTextStyle.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = KickoffSlateMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun PhoneMissingPlayersCard(
    missingPlayers: List<MissingPlayerItem>,
    homeTeamName: String,
    awayTeamName: String
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = KickoffTurfSurface,
        border = BorderStroke(1.dp, KickoffEmeraldBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = KickoffTrophyGold,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Missing Players",
                    color = KickoffFloodlightWhite,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            missingPlayers.forEachIndexed { idx, item ->
                if (idx > 0) {
                    HorizontalDivider(color = KickoffRowDivider, thickness = 0.5.dp)
                }
                val teamLabel = if (item.teamSide == MatchTeamSide.HOME) homeTeamName else awayTeamName
                val badgeColor = if (item.statusBadge.equals("OUT", ignoreCase = true)) {
                    KickoffLiveCrimson
                } else {
                    KickoffTrophyGold
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = item.playerName,
                            color = KickoffFloodlightWhite,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = listOfNotNull(
                                teamLabel.takeIf { it.isNotBlank() },
                                item.positionCode.takeIf { it.isNotBlank() },
                                item.reason.takeIf { it.isNotBlank() }
                            ).joinToString(" • "),
                            color = KickoffMistSilver,
                            fontSize = 11.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeColor.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = item.statusBadge.ifBlank { "OUT" },
                            color = badgeColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneLineupsUnavailableCard(
    headline: String,
    subtext: String,
    onRefreshLineups: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = KickoffTurfSurface,
        border = BorderStroke(1.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("match_center_lineups_empty")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Groups,
                contentDescription = null,
                tint = KickoffMistSilver,
                modifier = Modifier.size(34.dp)
            )
            Text(
                text = headline,
                color = KickoffFloodlightWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtext,
                color = KickoffMistSilver,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onRefreshLineups,
                colors = ButtonDefaults.buttonColors(
                    containerColor = KickoffPitchEmerald,
                    contentColor = KickoffPitchBlack
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("match_center_refresh_lineups_btn")
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Refresh lineups",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun PhoneSingleSideUnavailableNotice(
    teamName: String,
    onRefreshLineups: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = KickoffTurfSurface,
        border = BorderStroke(1.dp, KickoffEmeraldBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "$teamName lineup not published yet",
                color = KickoffFloodlightWhite,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = "The opposing team's lineup is already available via the team selector above.",
                color = KickoffMistSilver,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
            OutlinedButton(
                onClick = onRefreshLineups,
                border = BorderStroke(1.dp, KickoffPitchEmerald),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("match_center_refresh_lineups_btn")
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = null,
                    tint = KickoffPitchEmerald,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Refresh lineups",
                    color = KickoffFloodlightWhite,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

/**
 * On-demand Material 3 [ModalBottomSheet] for PHONE player inspection.
 * Never rendered on Android TV.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhonePlayerInspectionSheet(
    player: PitchPlayerNode,
    teamSide: MatchTeamSide,
    isStarter: Boolean,
    clubName: String,
    clubBadgeUrl: String,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val statItems = remember(player) { buildTruthfulPlayerStatItems(player) }
    val isGoalkeeper = player.positionCode.equals("GK", ignoreCase = true) || (isStarter && player.rowIndex == 0)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = KickoffCanopyElevated,
        contentColor = KickoffFloodlightWhite,
        modifier = Modifier.testTag("player_detail_bottom_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top bar with club badge & >= 48.dp close button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    TeamCrestImage(
                        badgeUrl = clubBadgeUrl,
                        teamName = clubName,
                        sizeDp = 22
                    )
                    Text(
                        text = clubName,
                        color = KickoffMistSilver,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("player_detail_close_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close player details",
                        tint = KickoffFloodlightWhite
                    )
                }
            }

            // Athlete portrait (with reliable jersey fallback) + identity & role badges
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                PhonePlayerPortraitAvatar(
                    photoUrl = player.photoUrl,
                    playerName = player.name,
                    jerseyNumber = player.jerseyNumber,
                    teamSide = teamSide,
                    isGoalkeeper = isGoalkeeper
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = player.name,
                        color = KickoffFloodlightWhite,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (player.jerseyNumber > 0) {
                            PhoneDetailMetaChip(
                                text = "#${player.jerseyNumber}",
                                accent = KickoffFloodlightWhite
                            )
                        }
                        if (player.positionCode.isNotBlank()) {
                            PhoneDetailMetaChip(
                                text = player.positionCode,
                                accent = KickoffPitchEmerald
                            )
                        }
                        PhoneDetailMetaChip(
                            text = if (isStarter) "Starter" else "Substitute",
                            accent = KickoffMistSilver
                        )
                    }
                    if (player.isCaptain || (player.isMvp && player.rating > 0.0)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (player.isCaptain) {
                                PhoneDetailMetaChip(
                                    text = "Captain",
                                    accent = KickoffTrophyGold
                                )
                            }
                            if (player.isMvp && player.rating > 0.0) {
                                PhoneDetailMetaChip(
                                    text = "Match MVP",
                                    accent = KickoffFloodlightVolt
                                )
                            }
                        }
                    }
                }
            }

            // Match events section (rendered only if genuine match events exist)
            val eventChips = remember(player) {
                buildList {
                    if (player.goals > 0) add(if (player.goals == 1) "1 Goal" else "${player.goals} Goals")
                    if (player.assists > 0) add(if (player.assists == 1) "1 Assist" else "${player.assists} Assists")
                    if (player.hasRedCard) add("Red Card")
                    else if (player.hasYellowCard) add("Yellow Card")
                    if (!player.subbedOnMinute.isNullOrBlank()) add("Subbed On ${player.subbedOnMinute}")
                    if (!player.subbedOffMinute.isNullOrBlank()) add("Subbed Off ${player.subbedOffMinute}")
                }
            }
            if (eventChips.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Match Events",
                        color = KickoffMistSilver,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        eventChips.chunked(2).forEach { rowChips ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowChips.forEach { label ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = KickoffGlassWell,
                                        border = BorderStroke(1.dp, KickoffEmeraldBorder),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = label,
                                            color = KickoffFloodlightWhite,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                                if (rowChips.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            // Verified player statistics grid (only genuine provider metrics)
            HorizontalDivider(color = KickoffRowDivider, thickness = 0.8.dp)
            if (statItems.isNotEmpty()) {
                Text(
                    text = "Match Statistics",
                    color = KickoffMistSilver,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    statItems.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { stat ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = KickoffTurfSurface,
                                    border = BorderStroke(1.dp, KickoffRowDivider),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = stat.label,
                                            color = KickoffMistSilver,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = stat.value,
                                            color = KickoffFloodlightWhite,
                                            style = TabularNumeralTextStyle.copy(
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = KickoffTurfSurface,
                    border = BorderStroke(1.dp, KickoffRowDivider),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Detailed match statistics are not available for this player yet.",
                        color = KickoffMistSilver,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            // Explicit >= 48.dp dismissal button
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = KickoffPitchEmerald,
                    contentColor = KickoffPitchBlack
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("player_detail_back_btn")
            ) {
                Text(
                    text = "Back to lineup",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun PhonePlayerPortraitAvatar(
    photoUrl: String,
    playerName: String,
    jerseyNumber: Int,
    teamSide: MatchTeamSide,
    isGoalkeeper: Boolean
) {
    var loadFailed by remember(photoUrl) { mutableStateOf(false) }
    val showPhoto = photoUrl.isNotBlank() && !loadFailed

    Box(
        modifier = Modifier
            .size(64.dp)
            .clip(CircleShape)
            .background(KickoffGlassWell)
            .border(1.5.dp, KickoffEmeraldBorder, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (showPhoto) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(photoUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = playerName,
                contentScale = ContentScale.Crop,
                onError = { loadFailed = true },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            PhonePlayerJerseyGraphic(
                jerseyNumber = jerseyNumber,
                teamSide = teamSide,
                isGoalkeeper = isGoalkeeper,
                modifier = Modifier.size(width = 40.dp, height = 38.dp)
            )
        }
    }
}

@Composable
private fun PhoneDetailMetaChip(
    text: String,
    accent: Color
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f))
    ) {
        Text(
            text = text,
            color = accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}
