package com.example.data.repository

import java.util.Locale

/**
 * Upstream football data providers ranked by live telemetry authority and VAR accuracy.
 */
enum class MatchDataProvider(
    val authorityWeight: Int,
    val displayName: String
) {
    API_FOOTBALL_V3(ProviderAuthorityEngine.AUTHORITY_API_FOOTBALL, "API-Football v3"),
    EDGE_WORKER(ProviderAuthorityEngine.AUTHORITY_EDGE_WORKER, "Cloudflare Edge Worker"),
    ESPN_SCOREBOARD(ProviderAuthorityEngine.AUTHORITY_ESPN, "ESPN Scoreboard"),
    SPORT_API_AI(ProviderAuthorityEngine.AUTHORITY_SPORT_API_AI, "SportAPI.ai"),
    FOOTBALL_DATA_ORG(ProviderAuthorityEngine.AUTHORITY_FOOTBALL_DATA_ORG, "Football-Data.org"),
    SCORES_365(ProviderAuthorityEngine.AUTHORITY_SCORES_365, "365Scores"),
    THESPORTSDB_V1(ProviderAuthorityEngine.AUTHORITY_THESPORTSDB, "TheSportsDB v1");

    companion object {
        val THE_SPORTS_DB: MatchDataProvider = THESPORTSDB_V1
    }
}

/**
 * Single provider observation for a match fixture at a point in time.
 */
data class ProviderMatchObservation(
    val provider: MatchDataProvider,
    val match: FootballMatch,
    val observedAtEpochMs: Long = System.currentTimeMillis(),
    val officialAddedMinutes: Int? = null
)

/**
 * Result of deterministic pairwise score and red-card reconciliation between two provider records.
 */
data class ScoreResolutionResult(
    val homeScore: Int?,
    val awayScore: Int?,
    val homeRedCards: Int,
    val awayRedCards: Int,
    val winningProvider: String,
    val reason: String
)

/**
 * Multi-provider conflict resolution engine for Kickoff fixtures.
 *
 * Key Guarantees:
 * 1. **VAR Disallowed-Goal Rollback**: Rather than naively taking `maxOf(homeScore)` across all sources
 *    (which permanently locks a disallowed pre-VAR goal reported by a lower-authority feed like `THESPORTSDB_V1`),
 *    resolves the score pair by weighted provider authority consensus (`API_FOOTBALL_V3` + `ESPN_SCOREBOARD`
 *    outrank stale `THESPORTSDB_V1` pre-VAR scores) and pairwise provider authority + observation recency.
 * 2. **Crest & Metadata Preservation**: Preserves high-resolution `/tiny` team badges from `THESPORTSDB_V1`
 *    and merges broadcast channels, fixture IDs, and venue metadata from all contributing providers.
 */
object ProviderAuthorityEngine {

    const val AUTHORITY_API_FOOTBALL = 100
    const val AUTHORITY_EDGE_WORKER = 95
    const val AUTHORITY_ESPN = 85
    const val AUTHORITY_SPORT_API_AI = 80
    const val AUTHORITY_FOOTBALL_DATA_ORG = 75
    const val AUTHORITY_SCORES_365 = 70
    const val AUTHORITY_SOFASCORE = 65
    const val AUTHORITY_THESPORTSDB = 50
    const val AUTHORITY_STATIC_INDEX = 40
    const val AUTHORITY_FALLBACK = 20

    /**
     * Single unified provider authority rank table used across [ProviderAuthorityEngine] and [MatchClockEngine].
     */
    fun authorityRankForProvider(rawProvider: String): Int {
        val norm = rawProvider.trim().lowercase(Locale.ROOT)
            .replace("-", "_")
            .replace(".", "_")
            .replace(" ", "_")
        return when {
            norm.isBlank() -> AUTHORITY_FALLBACK
            norm.contains("api_football") || norm.contains("apifootball") -> AUTHORITY_API_FOOTBALL
            norm.contains("edge_worker") || norm.contains("kickoff_edge") || norm == "edge" -> AUTHORITY_EDGE_WORKER
            norm.contains("espn") -> AUTHORITY_ESPN
            norm.contains("sportapi") || norm.contains("sport_api") -> AUTHORITY_SPORT_API_AI
            norm.contains("football_data") || norm.contains("footballdata") || norm == "fdo" -> AUTHORITY_FOOTBALL_DATA_ORG
            norm.contains("365") || norm.contains("scores_365") -> AUTHORITY_SCORES_365
            norm.contains("sofascore") -> AUTHORITY_SOFASCORE
            norm.contains("thesportsdb") || norm.contains("sportsdb") || norm == "tsdb" -> AUTHORITY_THESPORTSDB
            norm.contains("static_index") || norm.contains("static") || norm.contains("github_pages") -> AUTHORITY_STATIC_INDEX
            else -> AUTHORITY_FALLBACK
        }
    }

    /**
     * Resolves a canonical provider key from a [FootballMatch], preferring explicit [FootballMatch.sourceProvider]
     * and falling back to fixture ID prefixes for legacy callers that do not set `sourceProvider`.
     */
    fun resolveProviderKey(match: FootballMatch): String {
        val explicit = match.sourceProvider.trim()
        if (explicit.isNotBlank()) return explicit
        val idLower = match.matchId.trim().lowercase(Locale.ROOT)
        return when {
            idLower.startsWith("apif_") -> "api_football"
            idLower.startsWith("fdo_") || idLower.startsWith("fd_") || idLower.startsWith("fdorg_") -> "football_data"
            idLower.startsWith("edge_") -> "edge_worker"
            idLower.startsWith("sportapi_") -> "sportapi_ai"
            idLower.startsWith("espn_") -> "espn_soccer"
            idLower.startsWith("365_") || idLower.startsWith("scores365_") -> "scores_365"
            idLower.startsWith("sofa_") || idLower.startsWith("sofascore_") -> "sofascore"
            idLower.startsWith("tsdb_") -> "thesportsdb"
            idLower.startsWith("static_") -> "static_index"
            match.apiFootballFixtureId.isNotBlank() -> "api_football"
            match.espnEventId.isNotBlank() -> "espn_soccer"
            match.sportsDbEventId.isNotBlank() -> "thesportsdb"
            else -> "unknown"
        }
    }

    fun authorityRankFor(match: FootballMatch): Int {
        val explicitRank = if (match.sourceProvider.isNotBlank()) {
            authorityRankForProvider(match.sourceProvider)
        } else {
            AUTHORITY_FALLBACK
        }
        if (explicitRank > AUTHORITY_FALLBACK) return explicitRank
        return authorityRankForProvider(resolveProviderKey(match))
    }

    /**
     * Evaluates whether [candidate] should win live state authority over [existing] when merging
     * live scores/minutes across providers.
     */
    fun shouldPreferCandidateLiveState(
        existing: FootballMatch,
        candidate: FootballMatch
    ): Boolean = MatchClockEngine.shouldPreferCandidateByAuthority(existing, candidate)

    /**
     * Fast, deterministic pairwise score and red-card reconciler for production fixture merges.
     *
     * Rules:
     * 1. Never blindly takes `maxOf(homeScore/awayScore/redCards)`.
     * 2. If [candidate] has higher authority than [existing] (and non-null scores), [candidate] wins
     *    — even if [candidate]'s score or red-card count is lower (enabling VAR rollbacks).
     * 3. If [candidate] has equal authority to [existing] and `candidate.fetchedAtEpochMs >= existing.fetchedAtEpochMs`
     *    (and non-null scores), [candidate] wins (same-provider VAR correction).
     * 4. If [existing] has higher authority than [candidate], keep [existing]'s scores & red cards.
     * 5. If [existing] has null scores and [candidate] has non-null scores, adopt [candidate]'s scores & red cards.
     */
    fun resolvePairwiseScores(
        existing: FootballMatch,
        candidate: FootballMatch
    ): ScoreResolutionResult {
        val existingProvider = resolveProviderKey(existing)
        val candidateProvider = resolveProviderKey(candidate)
        val existingRank = authorityRankFor(existing)
        val candidateRank = authorityRankFor(candidate)

        val existingHasScores = existing.homeScore != null && existing.awayScore != null
        val candidateHasScores = candidate.homeScore != null && candidate.awayScore != null

        // Rule 5: Adopt candidate if existing has null scores and candidate has non-null scores
        if (!existingHasScores && candidateHasScores) {
            return ScoreResolutionResult(
                homeScore = candidate.homeScore,
                awayScore = candidate.awayScore,
                homeRedCards = candidate.homeRedCards,
                awayRedCards = candidate.awayRedCards,
                winningProvider = candidateProvider,
                reason = "candidate_adopted_missing_existing_score"
            )
        }

        // Preserve existing scores when candidate lacks scores
        if (existingHasScores && !candidateHasScores) {
            return ScoreResolutionResult(
                homeScore = existing.homeScore,
                awayScore = existing.awayScore,
                homeRedCards = existing.homeRedCards,
                awayRedCards = existing.awayRedCards,
                winningProvider = existingProvider,
                reason = "existing_preserved_missing_candidate_score"
            )
        }

        // Neither has complete scores: pick higher authority (or equal-authority newer) for red cards / partial fields
        if (!existingHasScores && !candidateHasScores) {
            val candidateWins = candidateRank > existingRank ||
                (candidateRank == existingRank && candidate.fetchedAtEpochMs >= existing.fetchedAtEpochMs)
            return if (candidateWins) {
                ScoreResolutionResult(
                    homeScore = candidate.homeScore ?: existing.homeScore,
                    awayScore = candidate.awayScore ?: existing.awayScore,
                    homeRedCards = candidate.homeRedCards,
                    awayRedCards = candidate.awayRedCards,
                    winningProvider = candidateProvider,
                    reason = "both_scores_null_candidate_authority"
                )
            } else {
                ScoreResolutionResult(
                    homeScore = existing.homeScore ?: candidate.homeScore,
                    awayScore = existing.awayScore ?: candidate.awayScore,
                    homeRedCards = existing.homeRedCards,
                    awayRedCards = existing.awayRedCards,
                    winningProvider = existingProvider,
                    reason = "both_scores_null_existing_authority"
                )
            }
        }

        // Both have non-null scores:
        // Rule 2: Higher authority candidate wins (including VAR rollbacks to lower score / fewer red cards)
        if (candidateRank > existingRank) {
            return ScoreResolutionResult(
                homeScore = candidate.homeScore,
                awayScore = candidate.awayScore,
                homeRedCards = candidate.homeRedCards,
                awayRedCards = candidate.awayRedCards,
                winningProvider = candidateProvider,
                reason = "candidate_higher_authority"
            )
        }

        // Rule 4: Higher authority existing wins (weaker provider cannot corrupt primary feed)
        if (existingRank > candidateRank) {
            return ScoreResolutionResult(
                homeScore = existing.homeScore,
                awayScore = existing.awayScore,
                homeRedCards = existing.homeRedCards,
                awayRedCards = existing.awayRedCards,
                winningProvider = existingProvider,
                reason = "existing_higher_authority"
            )
        }

        // Rule 3: Equal authority -> newer (or equal timestamp) candidate wins (same-provider VAR correction)
        return if (candidate.fetchedAtEpochMs >= existing.fetchedAtEpochMs) {
            ScoreResolutionResult(
                homeScore = candidate.homeScore,
                awayScore = candidate.awayScore,
                homeRedCards = candidate.homeRedCards,
                awayRedCards = candidate.awayRedCards,
                winningProvider = candidateProvider,
                reason = "candidate_equal_authority_newer"
            )
        } else {
            ScoreResolutionResult(
                homeScore = existing.homeScore,
                awayScore = existing.awayScore,
                homeRedCards = existing.homeRedCards,
                awayRedCards = existing.awayRedCards,
                winningProvider = existingProvider,
                reason = "existing_equal_authority_newer"
            )
        }
    }

    fun resolveMultiProviderFixture(
        observations: List<ProviderMatchObservation>,
        nowEpochMs: Long = System.currentTimeMillis()
    ): FootballMatch {
        require(observations.isNotEmpty()) { "observations must not be empty" }

        val sorted = observations.sortedWith(
            compareByDescending<ProviderMatchObservation> { it.provider.authorityWeight }
                .thenByDescending { it.observedAtEpochMs }
        )

        val primary = sorted.first().match

        // 1. Resolve status by highest-authority non-upcoming observation
        val authoritativeLiveOrFinished = sorted.firstOrNull { it.match.status != MatchStatus.UPCOMING }
            ?: sorted.first()
        val resolvedStatus = authoritativeLiveOrFinished.match.status
        val resolvedBadge = authoritativeLiveOrFinished.match.liveMinuteOrBadge

        // 2. Resolve score with VAR Disallowed-Goal Rollback via weighted provider authority
        val scoredObservations = sorted.filter {
            it.match.homeScore != null && it.match.awayScore != null
        }

        val (resolvedHomeScore, resolvedAwayScore) = if (scoredObservations.isEmpty()) {
            primary.homeScore to primary.awayScore
        } else {
            val groupedByScore = scoredObservations.groupBy {
                (it.match.homeScore ?: 0) to (it.match.awayScore ?: 0)
            }
            val winningEntry = groupedByScore.entries.maxWithOrNull(
                compareBy<Map.Entry<Pair<Int, Int>, List<ProviderMatchObservation>>> { entry ->
                    entry.value.sumOf { it.provider.authorityWeight }
                }.thenBy { entry ->
                    entry.value.maxOf { it.provider.authorityWeight }
                }.thenBy { entry ->
                    entry.value.maxOf { it.observedAtEpochMs }
                }
            )
            val pair = winningEntry?.key ?: (scoredObservations.first().match.homeScore!! to scoredObservations.first().match.awayScore!!)
            pair.first to pair.second
        }

        // 3. Preserve /tiny badges from TheSportsDB when available, falling back to any non-blank badge
        val bestHomeBadge = sorted.map { it.match.homeTeamBadge }
            .firstOrNull { it.contains("/tiny", ignoreCase = true) }
            ?: sorted.map { it.match.homeTeamBadge }.firstOrNull { it.isNotBlank() }
            ?: primary.homeTeamBadge

        val bestAwayBadge = sorted.map { it.match.awayTeamBadge }
            .firstOrNull { it.contains("/tiny", ignoreCase = true) }
            ?: sorted.map { it.match.awayTeamBadge }.firstOrNull { it.isNotBlank() }
            ?: primary.awayTeamBadge

        // 4. Merge cross-provider IDs and broadcast channels
        val apiFootballId = sorted.map { it.match.apiFootballFixtureId }.firstOrNull { it.isNotBlank() }.orEmpty()
        val espnId = sorted.map { it.match.espnEventId }.firstOrNull { it.isNotBlank() }.orEmpty()
        val sportsDbId = sorted.map { it.match.sportsDbEventId }.firstOrNull { it.isNotBlank() }.orEmpty()
        val mergedSourceTv = sorted.flatMap { it.match.sourceTvChannels }.distinct()
        val mergedFallbackTv = sorted.flatMap { it.match.fallbackMenaChannels }.distinct()

        val resolvedMatch = primary.copy(
            status = resolvedStatus,
            liveMinuteOrBadge = resolvedBadge,
            homeScore = resolvedHomeScore,
            awayScore = resolvedAwayScore,
            homeTeamBadge = bestHomeBadge,
            awayTeamBadge = bestAwayBadge,
            apiFootballFixtureId = apiFootballId,
            espnEventId = espnId,
            sportsDbEventId = sportsDbId,
            sourceTvChannels = if (mergedSourceTv.isNotEmpty()) mergedSourceTv else primary.sourceTvChannels,
            fallbackMenaChannels = if (mergedFallbackTv.isNotEmpty()) mergedFallbackTv else primary.fallbackMenaChannels
        )

        // Register/update the clock anchor from the winning observation
        val officialAdded = sorted.mapNotNull { it.officialAddedMinutes }.firstOrNull()
        MatchClockEngine.recordVerifiedObservation(
            matchId = resolvedMatch.matchId,
            liveMinuteOrBadge = resolvedMatch.liveMinuteOrBadge,
            status = resolvedMatch.status,
            observedAtEpochMs = nowEpochMs,
            officialAddedMinutes = officialAdded,
            providerName = authoritativeLiveOrFinished.provider.displayName
        )

        return resolvedMatch
    }
}
