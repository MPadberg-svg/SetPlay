package com.example.ui.home

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.example.data.repository.MatchFullDossier
import com.example.data.repository.MatchShotPoint
import com.example.data.repository.MatchStatComparison
import com.example.data.repository.MatchTeamSide
import com.example.data.repository.ShotOutcome
import com.example.data.repository.StatComparisonKind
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
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MoviesAquamarine
import com.example.ui.theme.ProviderAdSportsBorder
import com.example.ui.theme.TabularNumeralTextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow

// Consistent PHONE team comparison colors across Possession, Grouped Metrics, and Shot Map
internal val PhoneStatsHomeMint: Color = KickoffPitchEmerald
internal val PhoneStatsHomeMintBright: Color = MoviesAquamarine
internal val PhoneStatsAwaySky: Color = ProviderAdSportsBorder

internal val PHONE_STAT_CATEGORY_FILTERS: List<String> = listOf(
    "All",
    "Top Stats",
    "Shots & xG",
    "Passes",
    "Defense & Duels",
    "Goalkeeping"
)

internal enum class PhoneShotMapTeamFilter(val label: String, val testTag: String) {
    ALL("All", "phone_shotmap_filter_all"),
    HOME("Home", "phone_shotmap_filter_home"),
    AWAY("Away", "phone_shotmap_filter_away")
}

internal enum class PhoneStatGroup(val title: String, val testTag: String) {
    SHOOTING("Shooting", "phone_stats_group_shooting"),
    PASSING("Passing", "phone_stats_group_passing"),
    SET_PIECES_DISCIPLINE("Set pieces & discipline", "phone_stats_group_set_pieces_discipline"),
    DEFENSE_DUELS("Defense & duels", "phone_stats_group_defense_duels"),
    GOALKEEPING("Goalkeeping", "phone_stats_group_goalkeeping"),
    OTHER("Match overview", "phone_stats_group_other")
}

internal data class PhoneStatSection(
    val group: PhoneStatGroup,
    val items: List<MatchStatComparison>
)

internal data class PhonePossessionData(
    val homePct: Float,
    val awayPct: Float,
    val homeDisplayText: String,
    val awayDisplayText: String
)

internal data class PhoneStatBarGeometry(
    val homeFraction: Float,
    val awayFraction: Float,
    val isIndependentPercentage: Boolean,
    val homeAdvantage: Boolean,
    val awayAdvantage: Boolean,
    val isTie: Boolean,
    val isNegativeMetric: Boolean
)

internal fun parseStrictStatDouble(raw: String?): Double? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty() ||
        trimmed.equals("null", ignoreCase = true) ||
        trimmed == "-" ||
        trimmed == "—" ||
        trimmed.equals("n/a", ignoreCase = true) ||
        trimmed.equals("nan", ignoreCase = true)
    ) {
        return null
    }
    val cleaned = trimmed.removeSuffix("%").replace(",", "").trim()
    val value = cleaned.toDoubleOrNull() ?: return null
    return value.takeIf { it.isFinite() }
}

/**
 * Extracts trustworthy independent HOME and AWAY possession percentages without ever
 * inferring one side from `100 - other`. Preserves original reported values even when
 * provider rounding totals 99% or 101% (e.g., 64% vs 35%).
 */
internal fun extractTrustworthyPossession(stats: List<MatchStatComparison>): PhonePossessionData? {
    val stat = stats.firstOrNull {
        it.comparisonKind == StatComparisonKind.POSSESSION_PERCENTAGE ||
            it.statLabel.contains("Possession", ignoreCase = true)
    } ?: return null

    val hVal = stat.homeNumericValue ?: parseStrictStatDouble(stat.homeValueText) ?: return null
    val aVal = stat.awayNumericValue ?: parseStrictStatDouble(stat.awayValueText) ?: return null
    if (hVal < 0.0 || hVal > 100.0 || aVal < 0.0 || aVal > 100.0) return null
    if (hVal <= 0.0 && aVal <= 0.0) return null

    val hText = stat.homeValueText.trim().let { if (it.endsWith("%")) it else "$it%" }
    val aText = stat.awayValueText.trim().let { if (it.endsWith("%")) it else "$it%" }
    return PhonePossessionData(
        homePct = hVal.toFloat(),
        awayPct = aVal.toFloat(),
        homeDisplayText = hText,
        awayDisplayText = aText
    )
}

internal fun isNegativeDisciplineStat(label: String): Boolean {
    val lower = label.lowercase(Locale.ROOT)
    return lower.contains("foul") ||
        lower.contains("yellow card") ||
        lower.contains("red card") ||
        lower.contains("offside") ||
        lower.contains("cards")
}

/**
 * Computes honest proportional or independent-percentage bar geometry for any [MatchStatComparison].
 *
 * - Count comparisons (e.g., `4` vs `0`) produce exact `1.0f` vs `0.0f` without artificial clamping.
 * - Genuine `0` vs `0` ties produce `0.0f` vs `0.0f` neutral geometry.
 * - Independent percentage metrics (e.g., Pass Accuracy `88%` vs `82%`) evaluate each team
 *   independently against `100%`.
 * - Negative discipline metrics (fouls, cards, offsides) never highlight the higher side as superior.
 */
internal fun computePhoneStatBarGeometry(stat: MatchStatComparison): PhoneStatBarGeometry {
    val hVal = stat.homeNumericValue ?: parseStrictStatDouble(stat.homeValueText) ?: 0.0
    val aVal = stat.awayNumericValue ?: parseStrictStatDouble(stat.awayValueText) ?: 0.0
    val safeH = hVal.coerceAtLeast(0.0)
    val safeA = aVal.coerceAtLeast(0.0)

    val isPossession = stat.comparisonKind == StatComparisonKind.POSSESSION_PERCENTAGE ||
        stat.statLabel.contains("Possession", ignoreCase = true)
    val isIndependentPct = !isPossession && (
        stat.comparisonKind == StatComparisonKind.INDEPENDENT_PERCENTAGE ||
            stat.homeValueText.trim().endsWith("%") ||
            stat.awayValueText.trim().endsWith("%") ||
            stat.statLabel.contains("Accuracy", ignoreCase = true)
        )

    val isNegative = isNegativeDisciplineStat(stat.statLabel)
    val isTie = abs(safeH - safeA) < 1e-6

    val (homeFrac, awayFrac) = if (isIndependentPct) {
        (safeH / 100.0).toFloat().coerceIn(0f, 1f) to (safeA / 100.0).toFloat().coerceIn(0f, 1f)
    } else {
        val sum = safeH + safeA
        if (sum <= 0.0) {
            0f to 0f
        } else {
            (safeH / sum).toFloat().coerceIn(0f, 1f) to (safeA / sum).toFloat().coerceIn(0f, 1f)
        }
    }

    return PhoneStatBarGeometry(
        homeFraction = homeFrac,
        awayFraction = awayFrac,
        isIndependentPercentage = isIndependentPct,
        homeAdvantage = !isTie && !isNegative && safeH > safeA,
        awayAdvantage = !isTie && !isNegative && safeA > safeH,
        isTie = isTie,
        isNegativeMetric = isNegative
    )
}

internal fun resolvePhoneStatGroup(stat: MatchStatComparison): PhoneStatGroup {
    val lower = stat.statLabel.lowercase(Locale.ROOT)
    return when {
        lower.contains("xg") ||
            lower.contains("expected") ||
            lower.contains("shot") ||
            lower.contains("chance") ||
            lower.contains("box") ||
            lower.contains("woodwork") -> PhoneStatGroup.SHOOTING

        lower.contains("pass") ||
            lower.contains("cross") ||
            lower.contains("accurate") ||
            lower.contains("long ball") -> PhoneStatGroup.PASSING

        lower.contains("corner") ||
            lower.contains("free kick") ||
            lower.contains("foul") ||
            lower.contains("offside") ||
            lower.contains("yellow") ||
            lower.contains("red") ||
            lower.contains("card") -> PhoneStatGroup.SET_PIECES_DISCIPLINE

        lower.contains("save") ||
            lower.contains("goalkeeper") ||
            lower.contains("prevented") -> PhoneStatGroup.GOALKEEPING

        lower.contains("duel") ||
            lower.contains("tackle") ||
            lower.contains("interception") ||
            lower.contains("clearance") ||
            lower.contains("recovery") ||
            lower.contains("aerial") -> PhoneStatGroup.DEFENSE_DUELS

        else -> PhoneStatGroup.OTHER
    }
}

internal fun buildGroupedPhoneStatSections(
    stats: List<MatchStatComparison>,
    selectedCategory: String,
    excludePossessionRow: Boolean
): List<PhoneStatSection> {
    val categoryFiltered = when (selectedCategory) {
        "All" -> stats
        "Top Stats" -> stats.filter { it.category == "Top Stats" || it.isKeyMetric }
        else -> stats.filter { it.category.equals(selectedCategory, ignoreCase = true) }
    }
    val deduped = categoryFiltered.filterNot { stat ->
        excludePossessionRow && (
            stat.comparisonKind == StatComparisonKind.POSSESSION_PERCENTAGE ||
                stat.statLabel.contains("Possession", ignoreCase = true)
            )
    }
    if (deduped.isEmpty()) return emptyList()

    val byGroup = deduped.groupBy { resolvePhoneStatGroup(it) }
    return PhoneStatGroup.entries.mapNotNull { group ->
        val groupItems = byGroup[group]
        if (groupItems.isNullOrEmpty()) null else PhoneStatSection(group = group, items = groupItems)
    }
}

/**
 * PHONE-exclusive premium Match Statistics tab for PH-51 T-126.
 * Features independent Possession rings, grouped metric sections with consistent
 * mint/sky-blue team identity, verified shot maps only, and full responsive/RTL/2x support.
 */
@Composable
internal fun PhoneMatchStatsTabContent(
    dossier: MatchFullDossier,
    hideScoreSpoilers: Boolean = false
) {
    var selectedCategory by rememberSaveable(dossier.match.matchId) { mutableStateOf("All") }
    var shotFilter by rememberSaveable(dossier.match.matchId) { mutableStateOf(PhoneShotMapTeamFilter.ALL) }
    val categoryRowState = rememberLazyListState()

    val visibleStats = remember(dossier.stats, hideScoreSpoilers) {
        if (hideScoreSpoilers) {
            dossier.stats.filterNot { KickoffScoreVisibilityPolicy.isSpoilerDisclosingStatLabel(it.statLabel) }
        } else {
            dossier.stats
        }
    }

    val possessionData = remember(visibleStats) {
        extractTrustworthyPossession(visibleStats)
    }
    val showPossessionCard = possessionData != null &&
        (selectedCategory == "All" || selectedCategory == "Top Stats")

    val groupedSections = remember(visibleStats, selectedCategory, showPossessionCard) {
        buildGroupedPhoneStatSections(
            stats = visibleStats,
            selectedCategory = selectedCategory,
            excludePossessionRow = showPossessionCard
        )
    }

    val shotMapMetrics = remember(dossier.shotMap, visibleStats, hideScoreSpoilers) {
        if (hideScoreSpoilers) null else resolveShotMapDisplayMetrics(dossier)
    }
    val showShotMap = !hideScoreSpoilers && dossier.shotMap.isNotEmpty() && shotMapMetrics != null &&
        (selectedCategory == "All" || selectedCategory == "Shots & xG" || selectedCategory == "Top Stats")
    val showMomentum = dossier.momentumPoints.isNotEmpty() &&
        (selectedCategory == "All" || selectedCategory == "Top Stats")

    // Keep the selected category pill cleanly scrolled into view
    LaunchedEffect(selectedCategory) {
        val idx = PHONE_STAT_CATEGORY_FILTERS.indexOf(selectedCategory)
        if (idx >= 0) {
            runCatching { categoryRowState.animateScrollToItem(idx) }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("phone_match_stats_list"),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Accessible scrollable filter bar (all 6 existing categories & testTags preserved)
        item(key = "stats_category_filters") {
            LazyRow(
                state = categoryRowState,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("match_stats_category_row")
            ) {
                itemsIndexed(PHONE_STAT_CATEGORY_FILTERS, key = { _, cat -> cat }) { _, cat ->
                    val isSelected = selectedCategory == cat
                    val chipTag = "stat_cat_chip_${cat.lowercase(Locale.ROOT).replace(" ", "_").replace("&", "and")}"
                    Surface(
                        onClick = { selectedCategory = cat },
                        color = if (isSelected) PhoneStatsHomeMint else KickoffTurfSurface,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isSelected) PhoneStatsHomeMintBright else KickoffEmeraldBorder
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .semantics {
                                role = Role.Tab
                                selected = isSelected
                            }
                            .testTag(chipTag)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = cat,
                                color = if (isSelected) KickoffPitchBlack else KickoffMistSilver,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // 2. Premium Possession Card (independent rings, never duplicated as a row)
        if (showPossessionCard && possessionData != null) {
            item(key = "phone_possession_card") {
                PhonePossessionHeroCard(
                    homeTeamName = dossier.match.homeTeamName,
                    homeBadgeUrl = dossier.match.homeTeamBadge,
                    awayTeamName = dossier.match.awayTeamName,
                    awayBadgeUrl = dossier.match.awayTeamBadge,
                    possession = possessionData
                )
            }
        }

        // 3. Genuine Attack Momentum Wave (preserved when available)
        if (showMomentum) {
            item(key = "phone_momentum_card") {
                AttackMomentumWaveCard(dossier = dossier)
            }
        }

        // 4. Verified Shot Map (shown ONLY when verified shot coordinates exist)
        if (showShotMap && shotMapMetrics != null) {
            item(key = "phone_shotmap_card") {
                PhoneVerifiedShotMapCard(
                    dossier = dossier,
                    metrics = shotMapMetrics,
                    selectedFilter = shotFilter,
                    onSelectFilter = { shotFilter = it }
                )
            }
        }

        // 5. Consistent team identity header above grouped stat cards
        if (groupedSections.isNotEmpty()) {
            item(key = "phone_stats_team_legend") {
                PhoneStatsTeamLegendStrip(
                    homeTeamName = dossier.match.homeTeamName,
                    homeBadgeUrl = dossier.match.homeTeamBadge,
                    awayTeamName = dossier.match.awayTeamName,
                    awayBadgeUrl = dossier.match.awayTeamBadge
                )
            }
        }

        // 6. Grouped Metric Comparison Cards
        if (groupedSections.isEmpty() && !showPossessionCard && !showShotMap && !showMomentum) {
            item(key = "phone_stats_empty") {
                Surface(
                    color = KickoffTurfSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, KickoffEmeraldBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("phone_stats_empty_state")
                ) {
                    Text(
                        text = if (dossier.stats.isEmpty()) {
                            "Official match statistics will appear here once published by the live feed."
                        } else {
                            "No $selectedCategory statistics recorded for this fixture."
                        },
                        color = KickoffMistSilver,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 22.dp)
                    )
                }
            }
        } else {
            groupedSections.forEach { section ->
                item(key = "group_${section.group.name}") {
                    PhoneStatGroupCard(
                        section = section,
                        homeTeamName = dossier.match.homeTeamName,
                        awayTeamName = dossier.match.awayTeamName
                    )
                }
            }
        }

        item(key = "phone_stats_bottom_spacer") {
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun PhonePossessionHeroCard(
    homeTeamName: String,
    homeBadgeUrl: String,
    awayTeamName: String,
    awayBadgeUrl: String,
    possession: PhonePossessionData
) {
    val reducedMotion = LocalReducedMotion.current
    val homeTarget = (possession.homePct / 100f).coerceIn(0f, 1f)
    val awayTarget = (possession.awayPct / 100f).coerceIn(0f, 1f)

    val animatedHome by animateFloatAsState(
        targetValue = homeTarget,
        animationSpec = if (reducedMotion) tween(0) else tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "homePossessionArc"
    )
    val animatedAway by animateFloatAsState(
        targetValue = awayTarget,
        animationSpec = if (reducedMotion) tween(0) else tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "awayPossessionArc"
    )

    val a11ySummary = "Ball Possession: $homeTeamName ${possession.homeDisplayText}, $awayTeamName ${possession.awayDisplayText}"

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = KickoffTurfSurface,
        border = BorderStroke(1.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = a11ySummary }
            .testTag("phone_possession_hero_card")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            KickoffStadiumForest.copy(alpha = 0.65f),
                            KickoffTurfSurface
                        )
                    )
                )
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "BALL POSSESSION",
                    color = KickoffMistSilver,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.9.sp,
                    maxLines = 1
                )

                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val fontScale = LocalDensity.current.fontScale
                    val ringDiameter = when {
                        maxWidth < 290.dp -> 78.dp
                        fontScale >= 1.6f -> 88.dp
                        else -> 98.dp
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.Top
                    ) {
                        PhonePossessionRingColumn(
                            teamName = homeTeamName,
                            badgeUrl = homeBadgeUrl,
                            displayPct = possession.homeDisplayText,
                            progress = animatedHome,
                            arcColor = PhoneStatsHomeMint,
                            ringSize = ringDiameter,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        PhonePossessionRingColumn(
                            teamName = awayTeamName,
                            badgeUrl = awayBadgeUrl,
                            displayPct = possession.awayDisplayText,
                            progress = animatedAway,
                            arcColor = PhoneStatsAwaySky,
                            ringSize = ringDiameter,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhonePossessionRingColumn(
    teamName: String,
    badgeUrl: String,
    displayPct: String,
    progress: Float,
    arcColor: Color,
    ringSize: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier.size(ringSize),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 8.dp.toPx()
                val inset = strokeWidth / 2f
                val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                val topLeft = Offset(inset, inset)

                // Recessed circular track
                drawArc(
                    color = KickoffGlassWell,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )

                // Proportional possession arc (independent of opposing team)
                val sweep = (progress.coerceIn(0f, 1f) * 360f)
                if (sweep > 0.5f) {
                    drawArc(
                        color = arcColor,
                        startAngle = -90f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }
            }
            Text(
                text = displayPct,
                color = KickoffFloodlightWhite,
                style = TabularNumeralTextStyle.copy(
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold
                ),
                maxLines = 1
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth()
        ) {
            TeamCrestImage(
                badgeUrl = badgeUrl,
                teamName = teamName,
                sizeDp = 18
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = teamName,
                color = KickoffFloodlightWhite,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun PhoneStatsTeamLegendStrip(
    homeTeamName: String,
    homeBadgeUrl: String,
    awayTeamName: String,
    awayBadgeUrl: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(PhoneStatsHomeMint)
            )
            TeamCrestImage(
                badgeUrl = homeBadgeUrl,
                teamName = homeTeamName,
                sizeDp = 16
            )
            Text(
                text = homeTeamName,
                color = KickoffFloodlightWhite,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = awayTeamName,
                color = KickoffFloodlightWhite,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(modifier = Modifier.width(6.dp))
            TeamCrestImage(
                badgeUrl = awayBadgeUrl,
                teamName = awayTeamName,
                sizeDp = 16
            )
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(PhoneStatsAwaySky)
            )
        }
    }
}

internal data class PhonePassingTeamSummary(
    val percentageText: String,
    val fraction: Float,
    val completedAttemptedLabel: String?
)

internal data class PhonePassingAnalysisModel(
    val passAccuracyStat: MatchStatComparison,
    val home: PhonePassingTeamSummary,
    val away: PhonePassingTeamSummary,
    val remainingItems: List<MatchStatComparison>
)

internal fun buildPhonePassingAnalysisModel(
    items: List<MatchStatComparison>
): PhonePassingAnalysisModel? {
    val passAcc = items.firstOrNull {
        it.statLabel.equals("Pass Accuracy", ignoreCase = true)
    } ?: return null

    fun percentageDisplayHalfUlp(rawPctText: String): Double {
        val cleaned = rawPctText.trim().removeSuffix("%").replace(",", "").trim()
        val decimals = if (cleaned.contains('.')) cleaned.substringAfter('.').length else 0
        return 0.5 * 10.0.pow(-decimals)
    }

    fun formatConsistentPct(exactPct: Double): Pair<String, Float> {
        val roundedTenth = kotlin.math.round(exactPct * 10.0) / 10.0
        val asInt = roundedTenth.toInt()
        val text = if (abs(roundedTenth - asInt.toDouble()) < 1e-6) {
            "$asInt%"
        } else {
            String.format(Locale.US, "%.1f%%", roundedTenth)
        }
        return text to (roundedTenth / 100.0).toFloat().coerceIn(0f, 1f)
    }

    val geometry = computePhoneStatBarGeometry(passAcc)
    val accurateStat = items.firstOrNull { it.statLabel.equals("Accurate Passes", ignoreCase = true) }
    val totalStat = items.firstOrNull { it.statLabel.equals("Total Passes", ignoreCase = true) }

    val homePctVal = passAcc.homeNumericValue ?: parseStrictStatDouble(passAcc.homeValueText)
    val awayPctVal = passAcc.awayNumericValue ?: parseStrictStatDouble(passAcc.awayValueText)
    val homeAcc = accurateStat?.let { it.homeNumericValue ?: parseStrictStatDouble(it.homeValueText) }
    val homeTot = totalStat?.let { it.homeNumericValue ?: parseStrictStatDouble(it.homeValueText) }
    val awayAcc = accurateStat?.let { it.awayNumericValue ?: parseStrictStatDouble(it.awayValueText) }
    val awayTot = totalStat?.let { it.awayNumericValue ?: parseStrictStatDouble(it.awayValueText) }

    val hasValidHomeCounts = homeAcc != null && homeTot != null && homeTot > 0.0 && homeAcc >= 0.0 && homeAcc <= homeTot
    val hasValidAwayCounts = awayAcc != null && awayTot != null && awayTot > 0.0 && awayAcc >= 0.0 && awayAcc <= awayTot

    val homeDerivedPct = if (hasValidHomeCounts) (homeAcc!! / homeTot!!) * 100.0 else null
    val awayDerivedPct = if (hasValidAwayCounts) (awayAcc!! / awayTot!!) * 100.0 else null

    val homeCountsConsistent = homeDerivedPct != null && homePctVal != null &&
        abs(homeDerivedPct - homePctVal) <= percentageDisplayHalfUlp(passAcc.homeValueText) + 1e-9
    val awayCountsConsistent = awayDerivedPct != null && awayPctVal != null &&
        abs(awayDerivedPct - awayPctVal) <= percentageDisplayHalfUlp(passAcc.awayValueText) + 1e-9

    val hasPairedCountStats = accurateStat != null && totalStat != null
    val showConsistentCounts = hasPairedCountStats && homeCountsConsistent && awayCountsConsistent

    val (homePctText, homeFraction) = if (showConsistentCounts && homeDerivedPct != null) {
        formatConsistentPct(homeDerivedPct)
    } else {
        passAcc.homeValueText to geometry.homeFraction
    }
    val (awayPctText, awayFraction) = if (showConsistentCounts && awayDerivedPct != null) {
        formatConsistentPct(awayDerivedPct)
    } else {
        passAcc.awayValueText to geometry.awayFraction
    }

    val homeCountLabel = if (showConsistentCounts) {
        "${accurateStat!!.homeValueText}/${totalStat!!.homeValueText} passes"
    } else null
    val awayCountLabel = if (showConsistentCounts) {
        "${accurateStat!!.awayValueText}/${totalStat!!.awayValueText} passes"
    } else null

    // Never display mathematically contradictory or invalid paired pass counts alongside Pass Accuracy
    val remaining = items.filter { item ->
        val isPassAcc = item === passAcc
        val isPairedCountStat = hasPairedCountStats && (item === accurateStat || item === totalStat)
        !isPassAcc && !isPairedCountStat
    }

    return PhonePassingAnalysisModel(
        passAccuracyStat = passAcc,
        home = PhonePassingTeamSummary(
            percentageText = homePctText,
            fraction = homeFraction,
            completedAttemptedLabel = homeCountLabel
        ),
        away = PhonePassingTeamSummary(
            percentageText = awayPctText,
            fraction = awayFraction,
            completedAttemptedLabel = awayCountLabel
        ),
        remainingItems = remaining
    )
}

@Composable
private fun PhoneStatGroupCard(
    section: PhoneStatSection,
    homeTeamName: String,
    awayTeamName: String
) {
    val passingModel = remember(section) {
        if (section.group == PhoneStatGroup.PASSING) {
            buildPhonePassingAnalysisModel(section.items)
        } else null
    }
    if (passingModel != null) {
        PhonePassingAnalysisCard(
            model = passingModel,
            homeTeamName = homeTeamName,
            awayTeamName = awayTeamName,
            groupTestTag = section.group.testTag
        )
        return
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = KickoffTurfSurface,
        border = BorderStroke(1.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(section.group.testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Text(
                text = section.group.title,
                color = KickoffFloodlightWhite,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            section.items.forEachIndexed { index, stat ->
                if (index > 0) {
                    HorizontalDivider(
                        color = KickoffRowDivider,
                        thickness = 0.6.dp,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
                PhoneStatMetricRow(
                    stat = stat,
                    homeTeamName = homeTeamName,
                    awayTeamName = awayTeamName
                )
            }
        }
    }
}

@Composable
private fun PhonePassingAnalysisCard(
    model: PhonePassingAnalysisModel,
    homeTeamName: String,
    awayTeamName: String,
    groupTestTag: String
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = KickoffTurfSurface,
        border = BorderStroke(1.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(groupTestTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Passing",
                    color = KickoffFloodlightWhite,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "PASS ACCURACY",
                    color = KickoffMistSilver,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp,
                    maxLines = 1
                )
            }

            PhonePassingTeamTrackBlock(
                teamName = homeTeamName,
                summary = model.home,
                accentColor = PhoneStatsHomeMint,
                valueColor = PhoneStatsHomeMintBright,
                trackTestTag = "phone_passing_home_track"
            )

            PhonePassingTeamTrackBlock(
                teamName = awayTeamName,
                summary = model.away,
                accentColor = PhoneStatsAwaySky,
                valueColor = PhoneStatsAwaySky,
                trackTestTag = "phone_passing_away_track"
            )

            if (model.remainingItems.isNotEmpty()) {
                HorizontalDivider(color = KickoffRowDivider, thickness = 0.6.dp)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    model.remainingItems.forEachIndexed { idx, stat ->
                        if (idx > 0) {
                            HorizontalDivider(color = KickoffRowDivider, thickness = 0.6.dp)
                        }
                        PhoneStatMetricRow(
                            stat = stat,
                            homeTeamName = homeTeamName,
                            awayTeamName = awayTeamName
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhonePassingTeamTrackBlock(
    teamName: String,
    summary: PhonePassingTeamSummary,
    accentColor: Color,
    valueColor: Color,
    trackTestTag: String
) {
    val layoutDirection = LocalLayoutDirection.current
    val a11yDescription = buildString {
        append("Pass Accuracy, $teamName: ${summary.percentageText}")
        if (!summary.completedAttemptedLabel.isNullOrBlank()) {
            append(", ${summary.completedAttemptedLabel}")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = a11yDescription }
            .testTag(trackTestTag),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = teamName,
                        color = KickoffFloodlightWhite,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!summary.completedAttemptedLabel.isNullOrBlank()) {
                        Text(
                            text = summary.completedAttemptedLabel,
                            color = KickoffMistSilver,
                            style = TabularNumeralTextStyle.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = summary.percentageText,
                color = valueColor,
                style = TabularNumeralTextStyle.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold
                ),
                maxLines = 1
            )
        }

        // Independent 0..100% Canvas bar (never derived from opponent's percentage)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
        ) {
            val w = size.width
            val h = size.height
            val radius = CornerRadius(h / 2f, h / 2f)
            val isRtl = layoutDirection == LayoutDirection.Rtl
            drawRoundRect(
                color = KickoffGlassWell,
                topLeft = Offset.Zero,
                size = Size(w, h),
                cornerRadius = radius
            )
            val fillW = w * summary.fraction.coerceIn(0f, 1f)
            if (fillW > 0.5f) {
                val fillLeft = if (isRtl) w - fillW else 0f
                drawRoundRect(
                    color = accentColor,
                    topLeft = Offset(fillLeft, 0f),
                    size = Size(fillW, h),
                    cornerRadius = radius
                )
            }
        }
    }
}

@Composable
private fun PhoneStatMetricRow(
    stat: MatchStatComparison,
    homeTeamName: String,
    awayTeamName: String
) {
    val geometry = remember(stat) { computePhoneStatBarGeometry(stat) }
    val layoutDirection = LocalLayoutDirection.current
    val homeTextColor = when {
        geometry.homeAdvantage -> PhoneStatsHomeMintBright
        geometry.isTie || geometry.isNegativeMetric -> KickoffFloodlightWhite
        else -> KickoffMistSilver
    }
    val awayTextColor = when {
        geometry.awayAdvantage -> PhoneStatsAwaySky
        geometry.isTie || geometry.isNegativeMetric -> KickoffFloodlightWhite
        else -> KickoffMistSilver
    }
    val a11yText = "${stat.statLabel}: $homeTeamName ${stat.homeValueText}, $awayTeamName ${stat.awayValueText}"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = a11yText },
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stat.homeValueText,
                color = homeTextColor,
                style = TabularNumeralTextStyle.copy(
                    fontSize = 14.sp,
                    fontWeight = if (geometry.homeAdvantage) FontWeight.ExtraBold else FontWeight.SemiBold
                ),
                maxLines = 1
            )
            Text(
                text = stat.statLabel,
                color = KickoffMistSilver,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = stat.awayValueText,
                color = awayTextColor,
                style = TabularNumeralTextStyle.copy(
                    fontSize = 14.sp,
                    fontWeight = if (geometry.awayAdvantage) FontWeight.ExtraBold else FontWeight.SemiBold
                ),
                maxLines = 1,
                textAlign = TextAlign.End
            )
        }

        // Canvas-drawn comparison bars (never uses Compose zero-weight layouts)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
        ) {
            val w = size.width
            val h = size.height
            val radius = CornerRadius(h / 2f, h / 2f)
            val isRtl = layoutDirection == LayoutDirection.Rtl

            if (geometry.isIndependentPercentage) {
                // Two independent 0..100% tracks side-by-side (e.g., Pass Accuracy 88% vs 82%)
                val centerGap = 6.dp.toPx()
                val halfW = ((w - centerGap) / 2f).coerceAtLeast(1f)
                val homeTrackLeft = if (isRtl) halfW + centerGap else 0f
                val awayTrackLeft = if (isRtl) 0f else halfW + centerGap

                // Background tracks
                drawRoundRect(
                    color = KickoffGlassWell,
                    topLeft = Offset(homeTrackLeft, 0f),
                    size = Size(halfW, h),
                    cornerRadius = radius
                )
                drawRoundRect(
                    color = KickoffGlassWell,
                    topLeft = Offset(awayTrackLeft, 0f),
                    size = Size(halfW, h),
                    cornerRadius = radius
                )

                // Home fill (0..100% of home track)
                val homeFillW = halfW * geometry.homeFraction.coerceIn(0f, 1f)
                if (homeFillW > 0.5f) {
                    val fillLeft = if (isRtl) homeTrackLeft else homeTrackLeft + (halfW - homeFillW)
                    drawRoundRect(
                        color = PhoneStatsHomeMint,
                        topLeft = Offset(fillLeft, 0f),
                        size = Size(homeFillW, h),
                        cornerRadius = radius
                    )
                }

                // Away fill (0..100% of away track)
                val awayFillW = halfW * geometry.awayFraction.coerceIn(0f, 1f)
                if (awayFillW > 0.5f) {
                    val fillLeft = if (isRtl) awayTrackLeft + (halfW - awayFillW) else awayTrackLeft
                    drawRoundRect(
                        color = PhoneStatsAwaySky,
                        topLeft = Offset(fillLeft, 0f),
                        size = Size(awayFillW, h),
                        cornerRadius = radius
                    )
                }
            } else {
                // Single genuine proportional comparison track (e.g., 4-0 = 100% vs 0%, 0-0 = neutral empty)
                drawRoundRect(
                    color = KickoffGlassWell,
                    topLeft = Offset.Zero,
                    size = Size(w, h),
                    cornerRadius = radius
                )

                val hFrac = geometry.homeFraction.coerceIn(0f, 1f)
                val aFrac = geometry.awayFraction.coerceIn(0f, 1f)
                val hasBoth = hFrac > 0f && aFrac > 0f
                val gapPx = if (hasBoth) 3.dp.toPx() else 0f
                val usableW = (w - gapPx).coerceAtLeast(0f)
                val homeW = usableW * hFrac
                val awayW = usableW * aFrac

                if (!isRtl) {
                    if (homeW > 0.5f) {
                        drawRoundRect(
                            color = PhoneStatsHomeMint,
                            topLeft = Offset(0f, 0f),
                            size = Size(homeW, h),
                            cornerRadius = radius
                        )
                    }
                    if (awayW > 0.5f) {
                        drawRoundRect(
                            color = PhoneStatsAwaySky,
                            topLeft = Offset(w - awayW, 0f),
                            size = Size(awayW, h),
                            cornerRadius = radius
                        )
                    }
                } else {
                    if (homeW > 0.5f) {
                        drawRoundRect(
                            color = PhoneStatsHomeMint,
                            topLeft = Offset(w - homeW, 0f),
                            size = Size(homeW, h),
                            cornerRadius = radius
                        )
                    }
                    if (awayW > 0.5f) {
                        drawRoundRect(
                            color = PhoneStatsAwaySky,
                            topLeft = Offset(0f, 0f),
                            size = Size(awayW, h),
                            cornerRadius = radius
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneVerifiedShotMapCard(
    dossier: MatchFullDossier,
    metrics: ShotMapDisplayMetrics,
    selectedFilter: PhoneShotMapTeamFilter,
    onSelectFilter: (PhoneShotMapTeamFilter) -> Unit
) {
    val allShots = dossier.shotMap
    if (allShots.isEmpty()) return

    val visibleShots = remember(allShots, selectedFilter) {
        when (selectedFilter) {
            PhoneShotMapTeamFilter.ALL -> allShots
            PhoneShotMapTeamFilter.HOME -> allShots.filter { it.teamSide == MatchTeamSide.HOME }
            PhoneShotMapTeamFilter.AWAY -> allShots.filter { it.teamSide == MatchTeamSide.AWAY }
        }
    }

    val a11yMapSummary = remember(dossier.match, visibleShots, metrics) {
        buildString {
            append("Verified shot map showing ${visibleShots.size} shots. ")
            if (metrics.hasAnyXgOrXgot) {
                metrics.homeXgValue?.let {
                    append("${dossier.match.homeTeamName} xG ${String.format(Locale.US, "%.2f", it)}. ")
                }
                metrics.awayXgValue?.let {
                    append("${dossier.match.awayTeamName} xG ${String.format(Locale.US, "%.2f", it)}. ")
                }
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = KickoffTurfSurface,
        border = BorderStroke(1.dp, KickoffEmeraldBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("match_shotmap_canvas")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header row + honest incomplete-coverage pill when mapped shots < recorded match total
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Shot Map",
                    color = KickoffFloodlightWhite,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                val coverageLabel = when {
                    metrics.isIncompleteCoverage && metrics.expectedTotalShots != null -> {
                        "Showing ${allShots.size} of ${metrics.expectedTotalShots} shots"
                    }
                    else -> "${allShots.size} verified shots"
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = KickoffCanopyElevated,
                    border = BorderStroke(0.8.dp, KickoffEmeraldBorder)
                ) {
                    Text(
                        text = coverageLabel,
                        color = KickoffMistSilver,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            // Independent Home / Away xG & xGOT strip (shown ONLY when genuine xG or xGOT exist)
            if (metrics.hasAnyXgOrXgot) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = dossier.match.homeTeamName,
                            color = PhoneStatsHomeMintBright,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val homeLine = buildXgSummaryLine(metrics.homeXgValue, metrics.homeXgotValue)
                        if (homeLine.isNotBlank()) {
                            Text(
                                text = homeLine,
                                color = KickoffFloodlightWhite,
                                style = TabularNumeralTextStyle.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = dossier.match.awayTeamName,
                            color = PhoneStatsAwaySky,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.End
                        )
                        val awayLine = buildXgSummaryLine(metrics.awayXgValue, metrics.awayXgotValue)
                        if (awayLine.isNotBlank()) {
                            Text(
                                text = awayLine,
                                color = KickoffFloodlightWhite,
                                style = TabularNumeralTextStyle.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                textAlign = TextAlign.End
                            )
                        }
                    }
                }
            }

            // Accessible All / Home / Away team filter pills (>= 48.dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PhoneShotMapTeamFilter.entries.forEach { filter ->
                    val isSelected = selectedFilter == filter
                    val labelText = when (filter) {
                        PhoneShotMapTeamFilter.ALL -> "All (${allShots.size})"
                        PhoneShotMapTeamFilter.HOME -> "${dossier.match.homeTeamName} (${allShots.count { it.teamSide == MatchTeamSide.HOME }})"
                        PhoneShotMapTeamFilter.AWAY -> "${dossier.match.awayTeamName} (${allShots.count { it.teamSide == MatchTeamSide.AWAY }})"
                    }
                    Surface(
                        onClick = { onSelectFilter(filter) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) KickoffCanopyElevated else KickoffPitchBlack.copy(alpha = 0.35f),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isSelected) PhoneStatsHomeMint else KickoffRowDivider
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag(filter.testTag)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = labelText,
                                color = if (isSelected) KickoffFloodlightWhite else KickoffMistSilver,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Half-pitch verified shot plot (distinct shapes & team colors)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(164.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(KickoffStadiumForest)
                    .border(1.dp, KickoffEmeraldBorder, RoundedCornerShape(12.dp))
                    .semantics { contentDescription = a11yMapSummary }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val lineStroke = Stroke(width = 1.4.dp.toPx())
                    val lineColor = KickoffFloodlightWhite.copy(alpha = 0.22f)

                    val goalW = size.width * 0.22f
                    drawRect(
                        color = KickoffFloodlightWhite.copy(alpha = 0.7f),
                        topLeft = Offset((size.width - goalW) / 2f, 0f),
                        size = Size(goalW, 5.dp.toPx()),
                        style = lineStroke
                    )
                    val sixW = size.width * 0.38f
                    val sixH = size.height * 0.22f
                    drawRect(
                        color = lineColor,
                        topLeft = Offset((size.width - sixW) / 2f, 0f),
                        size = Size(sixW, sixH),
                        style = lineStroke
                    )
                    val penW = size.width * 0.68f
                    val penH = size.height * 0.56f
                    drawRect(
                        color = lineColor,
                        topLeft = Offset((size.width - penW) / 2f, 0f),
                        size = Size(penW, penH),
                        style = lineStroke
                    )
                    drawCircle(
                        color = lineColor,
                        radius = 2.5.dp.toPx(),
                        center = Offset(size.width / 2f, size.height * 0.38f)
                    )

                    visibleShots.forEach { shot ->
                        val cx = shot.normalizedX.coerceIn(0.06f, 0.94f) * size.width
                        val cy = shot.normalizedY.coerceIn(0.06f, 0.94f) * size.height
                        val teamColor = if (shot.teamSide == MatchTeamSide.HOME) PhoneStatsHomeMint else PhoneStatsAwaySky
                        val radiusPx = if (shot.hasExplicitXg) {
                            (5.dp.toPx() + (shot.xg.toFloat().coerceIn(0.02f, 0.85f) * 9.dp.toPx()))
                        } else {
                            6.dp.toPx()
                        }

                        when (shot.outcome) {
                            ShotOutcome.GOAL -> {
                                // Goal: luminous gold/volt core + crisp team-colored halo
                                drawCircle(
                                    color = KickoffFloodlightVolt,
                                    radius = radiusPx,
                                    center = Offset(cx, cy)
                                )
                                drawCircle(
                                    color = teamColor,
                                    radius = radiusPx + 2.dp.toPx(),
                                    center = Offset(cx, cy),
                                    style = Stroke(width = 2.dp.toPx())
                                )
                            }
                            ShotOutcome.ON_TARGET_SAVED -> {
                                // Saved: solid team-colored circle with bright rim
                                drawCircle(
                                    color = teamColor.copy(alpha = 0.92f),
                                    radius = radiusPx,
                                    center = Offset(cx, cy)
                                )
                                drawCircle(
                                    color = KickoffFloodlightWhite.copy(alpha = 0.85f),
                                    radius = radiusPx,
                                    center = Offset(cx, cy),
                                    style = Stroke(width = 1.4.dp.toPx())
                                )
                            }
                            ShotOutcome.BLOCKED -> {
                                // Blocked: distinct diamond shape
                                val diamond = Path().apply {
                                    moveTo(cx, cy - radiusPx)
                                    lineTo(cx + radiusPx, cy)
                                    lineTo(cx, cy + radiusPx)
                                    lineTo(cx - radiusPx, cy)
                                    close()
                                }
                                drawPath(path = diamond, color = teamColor.copy(alpha = 0.72f))
                                drawPath(
                                    path = diamond,
                                    color = KickoffFloodlightWhite.copy(alpha = 0.65f),
                                    style = Stroke(width = 1.2.dp.toPx())
                                )
                            }
                            ShotOutcome.OFF_TARGET -> {
                                // Off target: hollow team-colored ring
                                drawCircle(
                                    color = KickoffPitchBlack.copy(alpha = 0.55f),
                                    radius = radiusPx,
                                    center = Offset(cx, cy)
                                )
                                drawCircle(
                                    color = teamColor,
                                    radius = radiusPx,
                                    center = Offset(cx, cy),
                                    style = Stroke(width = 2.dp.toPx())
                                )
                            }
                            ShotOutcome.UNKNOWN -> {
                                // Unspecified outcome: neutral muted dot (never labeled as confirmed miss)
                                drawCircle(
                                    color = KickoffSlateMuted,
                                    radius = radiusPx * 0.85f,
                                    center = Offset(cx, cy)
                                )
                                drawCircle(
                                    color = teamColor,
                                    radius = radiusPx * 0.85f,
                                    center = Offset(cx, cy),
                                    style = Stroke(width = 1.2.dp.toPx())
                                )
                            }
                        }
                    }
                }
            }

            // Accessible legend with explicit outcome counts
            val goalCount = visibleShots.count { it.outcome == ShotOutcome.GOAL }
            val savedCount = visibleShots.count { it.outcome == ShotOutcome.ON_TARGET_SAVED }
            val blockedCount = visibleShots.count { it.outcome == ShotOutcome.BLOCKED }
            val offCount = visibleShots.count { it.outcome == ShotOutcome.OFF_TARGET }
            val unknownCount = visibleShots.count { it.outcome == ShotOutcome.UNKNOWN }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PhoneShotLegendBadge(color = KickoffFloodlightVolt, text = "Goal $goalCount")
                PhoneShotLegendBadge(color = PhoneStatsHomeMint, text = "Saved $savedCount")
                PhoneShotLegendBadge(color = KickoffTrophyGold, text = "Blocked $blockedCount")
                PhoneShotLegendBadge(color = KickoffMistSilver, text = "Off $offCount")
                if (unknownCount > 0) {
                    PhoneShotLegendBadge(color = KickoffSlateMuted, text = "Other $unknownCount")
                }
            }
        }
    }
}

private fun buildXgSummaryLine(xg: Double?, xgot: Double?): String {
    val parts = mutableListOf<String>()
    if (xg != null) parts.add("xG ${String.format(Locale.US, "%.2f", xg)}")
    if (xgot != null) parts.add("xGOT ${String.format(Locale.US, "%.2f", xgot)}")
    return parts.joinToString(" • ")
}

@Composable
private fun PhoneShotLegendBadge(color: Color, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = text,
            color = KickoffMistSilver,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}
