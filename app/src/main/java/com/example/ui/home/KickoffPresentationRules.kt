package com.example.ui.home

import com.example.data.repository.FootballMatch
import com.example.data.repository.MatchEventType
import com.example.data.repository.MatchLineupsData
import com.example.data.repository.MatchStatus
import com.example.data.repository.MatchTimelineEvent
import com.example.data.repository.UserCountryZone
import com.example.data.repository.formatDynamicKickoffTime
import java.util.Locale

internal data class KickoffBroadcasterOption(
    val displayLabel: String,
    val lookupChannelName: String,
    val isPrimary: Boolean,
    val providerTag: String
)

internal data class KickoffResolvedBroadcasters(
    val options: List<KickoffBroadcasterOption>
) {
    val primary: KickoffBroadcasterOption? get() = options.firstOrNull()
    val additionalCount: Int get() = (options.size - 1).coerceAtLeast(0)
    val hasPlayableBroadcaster: Boolean get() = options.isNotEmpty()
}

private val KICKOFF_NON_CHANNEL_PLACEHOLDERS = setOf(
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

private val KICKOFF_GENERIC_PROVIDER_ONLY_NAMES = setOf(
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

private val KICKOFF_WHITESPACE_REGEX = Regex("""\s+""")
private val KICKOFF_SCORE_PATTERN_REGEX = Regex("""\b\d+\s*[-:]\s*\d+\b""")

internal fun isGenericOrPlaceholderBroadcaster(cleanedLabel: String): Boolean {
    val normalized = cleanedLabel.lowercase(Locale.ROOT)
        .replace(KICKOFF_WHITESPACE_REGEX, " ")
        .trim()
    if (normalized.isBlank()) return true
    if (normalized in KICKOFF_NON_CHANNEL_PLACEHOLDERS) return true
    if (normalized in KICKOFF_GENERIC_PROVIDER_ONLY_NAMES) return true
    return false
}

/**
 * Single authoritative cross-edition broadcaster-option resolver shared by:
 * - PHONE Standard & Compact match cards (`FlashscoreMatchCard`)
 * - PHONE Pinned Matches rail (`PinnedMatchesStickyRail`)
 * - PHONE Match Center header watch action (`PhoneMatchCenterScoreboardHeader`)
 * - Android TV widescreen cards (`TvWidescreenMatchGridCard`)
 * - Android TV broadcaster picker drawer (`TvMatchBroadcasterPickerDrawer`)
 *
 * Preserves TV priority order: `beinChannel` -> `sourceTvChannels` ->
 * `fallbackMenaChannels` -> `userPlaylistChannels`. Rejects blank, placeholder,
 * and generic provider-only names while deduplicating normalized labels and
 * retaining original `lookupChannelName` and meaningful variants (e.g. HD vs 4K).
 */
internal fun resolveKickoffBroadcasterOptions(match: FootballMatch): KickoffResolvedBroadcasters {
    val rawCandidates = buildList {
        if (match.beinChannel.isNotBlank()) add(match.beinChannel)
        addAll(match.sourceTvChannels)
        addAll(match.fallbackMenaChannels)
        addAll(match.userPlaylistChannels)
    }

    val seenKeys = mutableSetOf<String>()
    val resolved = mutableListOf<KickoffBroadcasterOption>()

    for (raw in rawCandidates) {
        val trimmedRaw = raw.trim()
        if (trimmedRaw.isBlank()) continue
        val sanitized = sanitizeBroadcastChannelLabel(trimmedRaw)
        if (isGenericOrPlaceholderBroadcaster(sanitized)) continue

        val dedupeKey = sanitized.lowercase(Locale.ROOT)
            .replace(KICKOFF_WHITESPACE_REGEX, " ")
            .trim()
        if (!seenKeys.add(dedupeKey)) continue

        val identity = resolveBroadcasterVisualIdentity(sanitized)
        resolved.add(
            KickoffBroadcasterOption(
                displayLabel = sanitized,
                lookupChannelName = trimmedRaw,
                isPrimary = resolved.isEmpty(),
                providerTag = identity.providerShortTag
            )
        )
    }

    return KickoffResolvedBroadcasters(options = resolved)
}

/**
 * Single authoritative kickoff display formatter shared across PHONE dashboard,
 * Pinned Matches rail, Match Center expanded/collapsed headers, and Android TV cards.
 *
 * Delegates epoch-backed fixtures to [formatDynamicKickoffTime] with zone DST rules,
 * [manualOffsetMinutes], and [use24Hour] applied once (never double-applied).
 * Preserves truthful missing-time behavior when no valid epoch or formatted time exists.
 */
internal fun formatKickoffDisplayTime(
    kickoffEpochMs: Long,
    fallbackFormattedTime: String,
    zone: UserCountryZone,
    manualOffsetMinutes: Int = 0,
    use24Hour: Boolean = true
): String {
    if (kickoffEpochMs > 0L) {
        return formatDynamicKickoffTime(
            kickoffEpochMs = kickoffEpochMs,
            zone = zone,
            manualOffsetMinutes = manualOffsetMinutes,
            use24Hour = use24Hour
        )
    }
    val cleanedFallback = fallbackFormattedTime.trim()
    return when {
        cleanedFallback.isBlank() -> ""
        cleanedFallback.equals("TBA", ignoreCase = true) -> ""
        cleanedFallback.equals("TBD", ignoreCase = true) -> ""
        cleanedFallback == "-" || cleanedFallback == "—" -> ""
        else -> cleanedFallback
    }
}

/**
 * Single coherent spoiler-visibility policy shared across Dashboard, Pinned Rail,
 * Goal Alerts, and Match Center.
 */
internal object KickoffScoreVisibilityPolicy {
    const val MASKED_SCORE_VISUAL: String = "• - •"
    const val MASKED_SCORE_SEMANTICS: String = "Score hidden"

    fun isApplicableFixture(match: FootballMatch): Boolean {
        val statusHasScore = match.status == MatchStatus.LIVE ||
            match.status == MatchStatus.HALFTIME ||
            match.status == MatchStatus.FINISHED
        val hasRecordedScore = match.homeScore != null || match.awayScore != null
        return statusHasScore || hasRecordedScore
    }

    fun shouldMaskMatchScore(
        match: FootballMatch,
        hideLiveAndFinalScores: Boolean,
        isRevealedForVisit: Boolean = false
    ): Boolean {
        if (!hideLiveAndFinalScores || isRevealedForVisit) return false
        return isApplicableFixture(match)
    }

    fun isSpoilerDisclosingEvent(event: MatchTimelineEvent): Boolean {
        if (event.eventType == MatchEventType.GOAL ||
            event.eventType == MatchEventType.PENALTY_GOAL ||
            event.eventType == MatchEventType.OWN_GOAL ||
            event.eventType == MatchEventType.VAR_DECISION
        ) {
            return true
        }
        val note = event.detailNote.lowercase(Locale.ROOT)
        if (note.contains("goal") || note.contains("penalty") || KICKOFF_SCORE_PATTERN_REGEX.containsMatchIn(note)) {
            return true
        }
        return false
    }

    fun isSpoilerDisclosingInsight(insight: String): Boolean {
        val lower = insight.lowercase(Locale.ROOT)
        if (KICKOFF_SCORE_PATTERN_REGEX.containsMatchIn(lower)) return true
        val spoilerKeywords = listOf(
            "goal", "score", "scored", "leading", "leads", "trailing", "ahead",
            "winner", "victory", "beat", "defeat", "draw", "tied", "equaliz",
            "clean sheet", "halftime", "full time", "projected", "live table"
        )
        return spoilerKeywords.any { lower.contains(it) }
    }

    fun isSpoilerDisclosingStatLabel(label: String): Boolean {
        val lower = label.trim().lowercase(Locale.ROOT)
        return lower == "goals" ||
            lower == "goals scored" ||
            lower == "goals conceded" ||
            lower == "own goals" ||
            lower == "penalty goals"
    }

    fun sanitizeLineupsForSpoilerProtection(lineups: MatchLineupsData): MatchLineupsData {
        fun sanitizePlayerList(players: List<com.example.data.repository.PitchPlayerNode>) =
            players.map { p ->
                if (p.goals > 0 || p.assists > 0) p.copy(goals = 0, assists = 0) else p
            }
        return lineups.copy(
            homeStartingXI = sanitizePlayerList(lineups.homeStartingXI),
            awayStartingXI = sanitizePlayerList(lineups.awayStartingXI),
            homeBench = sanitizePlayerList(lineups.homeBench),
            awayBench = sanitizePlayerList(lineups.awayBench)
        )
    }

    fun buildAccessibleMatchSummary(
        match: FootballMatch,
        hideLiveAndFinalScores: Boolean,
        isRevealedForVisit: Boolean = false,
        formattedKickoffTime: String = ""
    ): String {
        val masked = shouldMaskMatchScore(match, hideLiveAndFinalScores, isRevealedForVisit)
        val statusText = when (match.status) {
            MatchStatus.LIVE -> match.liveMinuteOrBadge.ifBlank { "Live" }
            MatchStatus.HALFTIME -> "Half time"
            MatchStatus.FINISHED -> "Full time"
            MatchStatus.POSTPONED -> "Postponed"
            MatchStatus.SUSPENDED -> "Suspended"
            MatchStatus.CANCELLED -> "Cancelled"
            MatchStatus.UPCOMING -> formattedKickoffTime.ifBlank { "Upcoming" }
        }
        return when {
            masked -> "${match.homeTeamName} versus ${match.awayTeamName}, $statusText, $MASKED_SCORE_SEMANTICS"
            match.homeScore != null && match.awayScore != null ->
                "${match.homeTeamName} ${match.homeScore} to ${match.awayScore} ${match.awayTeamName}, $statusText"
            else -> "${match.homeTeamName} versus ${match.awayTeamName}, $statusText"
        }
    }
}
