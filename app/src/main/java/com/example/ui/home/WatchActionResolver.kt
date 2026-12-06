package com.example.ui.home

import com.example.data.repository.MatchStatus

enum class WatchActionKind {
    WATCH_LIVE,
    WATCH_MULTI,
    PRE_MATCH,
    FIND_STREAM,
    STREAM_OFFLINE,
    REMIND,
    STATS,
    DETAILS,
    STATUS,
    NONE
}

data class ResolvedWatchAction(
    val kind: WatchActionKind,
    val label: String,
    val isPrimaryWatch: Boolean,
    val isPlayableAction: Boolean
)

private val LEADING_COUNTRY_PREFIX_REGEX = Regex(
    """^(?:(?:US|FR|DE|MX|UK|AR|ES|IT|PT|GB|CA|BR|NL|BE|TR|SA|AE|QA|EG|MA)\s*\|\s*)+""",
    RegexOption.IGNORE_CASE
)
private val BRACKETED_PAYLOAD_REGEX = Regex("""\[[^\]]*]""")
private val TRAILING_UNCLOSED_BRACKET_REGEX = Regex("""\[.*$""")
private val MULTI_WHITESPACE_REGEX = Regex("""\s+""")

/**
 * Sanitizes raw IPTV / Xtream PPV broadcaster strings by stripping leading country/provider
 * prefixes (US|, FR|, DE|, MX|, UK|, AR|, ES|, IT|, PT|), stripping bracketed fixture or
 * timestamp payloads (e.g. `[Osasuna vs. Elche (2026-12-06 07:55:00)]`), and collapsing
 * whitespace. Returns `""` when blank — never fabricates `"Live Broadcast"`.
 */
fun sanitizeBroadcastChannelLabel(raw: String): String {
    if (raw.isBlank()) return ""
    var cleaned = raw.trim()
    cleaned = LEADING_COUNTRY_PREFIX_REGEX.replace(cleaned, "")
    cleaned = BRACKETED_PAYLOAD_REGEX.replace(cleaned, " ")
    cleaned = TRAILING_UNCLOSED_BRACKET_REGEX.replace(cleaned, " ")
    cleaned = MULTI_WHITESPACE_REGEX.replace(cleaned, " ").trim()
    if (cleaned.equals("Live Broadcast", ignoreCase = true) ||
        cleaned.equals("TV TBA", ignoreCase = true) ||
        cleaned.equals("TBA", ignoreCase = true) ||
        cleaned == "-" ||
        cleaned == "—"
    ) {
        return ""
    }
    return cleaned
}

object WatchActionResolver {
    const val PRE_MATCH_WINDOW_MS: Long = 30L * 60_000L

    /**
     * Resolves the match watch/secondary CTA using strict 5-tier precedence across all 12
     * match lifecycle and broadcast-source scenarios.
     */
    fun resolve(
        status: MatchStatus,
        kickoffEpochMs: Long,
        nowEpochMs: Long,
        sanitizedBroadcaster: String,
        playableSourceCount: Int,
        hasDeadLinkError: Boolean = false
    ): ResolvedWatchAction {
        val cleanBroadcaster = sanitizeBroadcastChannelLabel(sanitizedBroadcaster)
        val safePlayableCount = playableSourceCount.coerceAtLeast(0)

        return when (status) {
            // Tier 1: Non-live terminal / disrupted match states
            MatchStatus.FINISHED -> ResolvedWatchAction(
                kind = WatchActionKind.STATS,
                label = "Stats ›",
                isPrimaryWatch = false,
                isPlayableAction = false
            )
            MatchStatus.POSTPONED -> ResolvedWatchAction(
                kind = WatchActionKind.DETAILS,
                label = "Details ›",
                isPrimaryWatch = false,
                isPlayableAction = false
            )
            MatchStatus.CANCELLED -> ResolvedWatchAction(
                kind = WatchActionKind.NONE,
                label = "",
                isPrimaryWatch = false,
                isPlayableAction = false
            )
            MatchStatus.SUSPENDED -> ResolvedWatchAction(
                kind = WatchActionKind.STATUS,
                label = "Status ›",
                isPrimaryWatch = false,
                isPlayableAction = false
            )

            // Tier 2: Upcoming matches — NEVER show Watch >30m before kickoff
            MatchStatus.UPCOMING -> {
                val msUntilKickoff = kickoffEpochMs - nowEpochMs
                if (msUntilKickoff in 1L..PRE_MATCH_WINDOW_MS &&
                    safePlayableCount > 0 &&
                    cleanBroadcaster.isNotBlank()
                ) {
                    ResolvedWatchAction(
                        kind = WatchActionKind.PRE_MATCH,
                        label = "Pre-Match",
                        isPrimaryWatch = false,
                        isPlayableAction = true
                    )
                } else {
                    ResolvedWatchAction(
                        kind = WatchActionKind.REMIND,
                        label = "Remind",
                        isPrimaryWatch = false,
                        isPlayableAction = false
                    )
                }
            }

            // Tier 3-5: Active LIVE / HALFTIME states
            MatchStatus.LIVE, MatchStatus.HALFTIME -> {
                when {
                    hasDeadLinkError -> ResolvedWatchAction(
                        kind = WatchActionKind.STREAM_OFFLINE,
                        label = if (safePlayableCount > 0) {
                            "Try Backup ($safePlayableCount)"
                        } else {
                            "Stream Offline"
                        },
                        isPrimaryWatch = false,
                        isPlayableAction = safePlayableCount > 0
                    )
                    safePlayableCount == 1 -> ResolvedWatchAction(
                        kind = WatchActionKind.WATCH_LIVE,
                        label = if (status == MatchStatus.HALFTIME) "Live TV" else "Watch Live",
                        isPrimaryWatch = true,
                        isPlayableAction = true
                    )
                    safePlayableCount > 1 -> ResolvedWatchAction(
                        kind = WatchActionKind.WATCH_MULTI,
                        label = "Watch ($safePlayableCount)",
                        isPrimaryWatch = true,
                        isPlayableAction = true
                    )
                    cleanBroadcaster.isNotBlank() -> ResolvedWatchAction(
                        kind = WatchActionKind.FIND_STREAM,
                        label = "Find Stream",
                        isPrimaryWatch = false,
                        isPlayableAction = false
                    )
                    else -> ResolvedWatchAction(
                        kind = WatchActionKind.NONE,
                        label = "",
                        isPrimaryWatch = false,
                        isPlayableAction = false
                    )
                }
            }
        }
    }
}
