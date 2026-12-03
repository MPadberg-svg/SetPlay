package com.example.player.core

import com.example.data.model.StreamEntity
import java.util.Locale

/**
 * Deterministic, strictly series-scoped episode resolver (ADR-013).
 *
 * Rules:
 * - Resolves ONLY within the SAME series (never crosses to another show in the same category).
 * - Orders episodes deterministically by `(seasonNumber, episodeNumber, normalizedTitle, streamId)`.
 * - Advances `S01E01 -> S01E02` and across season boundaries `S01_last -> S02E01`.
 * - Excludes Season 0 (Specials) UNLESS playback started in Season 0.
 * - Returns `null` when no next episode exists in the same series (series finale).
 */
object EpisodeResolver {

    private val SEASON_EPISODE_REGEX = Regex(
        """(?i)(?:^|[\s•\-_|(\[])S(\d{1,3})\s*E(\d{1,4})(?:$|[\s•\-_|)\]:])"""
    )
    private val LEADING_PROVIDER_TAG_REGEX = Regex(
        """(?i)^\s*(?:\[[^\]]{1,16}\]\s*|[A-Z]{2,5}\s*[|│┃:\-]\s*)+"""
    )
    private val NON_ALNUM_REGEX = Regex("""[^\p{L}\p{N}]+""")

    internal data class ParsedEpisode(
        val stream: StreamEntity,
        val explicitSeriesId: String,
        val seriesIdentityKey: String,
        val seasonNumber: Int,
        val episodeNumber: Int,
        val normalizedTitle: String
    )

    /**
     * Resolves the next episode strictly within the same series as [current] from [candidates].
     * Returns `null` if [current] is not a series stream or no subsequent episode exists in the
     * same series.
     */
    fun resolveNextEpisode(
        current: StreamEntity,
        candidates: List<StreamEntity>
    ): StreamEntity? {
        if (!current.streamType.equals("series", ignoreCase = true)) return null
        if (candidates.isEmpty()) return null

        val currentParsed = parseEpisode(current)
        if (currentParsed.seriesIdentityKey.isEmpty()) return null
        val allowSpecials = currentParsed.seasonNumber == 0

        val uniqueByStreamId = LinkedHashMap<Long, ParsedEpisode>(candidates.size)
        for (candidate in candidates) {
            if (!candidate.streamType.equals("series", ignoreCase = true)) continue
            val parsed = parseEpisode(candidate)
            if (!isSameSeries(currentParsed, parsed)) continue
            if (!allowSpecials && parsed.seasonNumber == 0) continue
            if (!uniqueByStreamId.containsKey(candidate.streamId)) {
                uniqueByStreamId[candidate.streamId] = parsed
            }
        }

        if (uniqueByStreamId.isEmpty()) return null

        val sorted = uniqueByStreamId.values.sortedWith(
            compareBy<ParsedEpisode>(
                { it.seasonNumber },
                { it.episodeNumber },
                { it.normalizedTitle },
                { it.stream.streamId }
            )
        )

        val currentIdx = sorted.indexOfFirst { candidate ->
            candidate.stream.streamId == current.streamId ||
                (currentParsed.seasonNumber >= 0 &&
                    currentParsed.episodeNumber > 0 &&
                    candidate.seasonNumber == currentParsed.seasonNumber &&
                    candidate.episodeNumber == currentParsed.episodeNumber)
        }

        if (currentIdx >= 0) {
            return if (currentIdx + 1 < sorted.size) {
                sorted[currentIdx + 1].stream
            } else {
                null
            }
        }

        // If `current` itself wasn't included in `candidates`, find the first episode strictly
        // after `current` in deterministic `(seasonNumber, episodeNumber)` order.
        if (currentParsed.episodeNumber < Int.MAX_VALUE) {
            return sorted.firstOrNull { candidate ->
                candidate.stream.streamId != current.streamId &&
                    (candidate.seasonNumber > currentParsed.seasonNumber ||
                        (candidate.seasonNumber == currentParsed.seasonNumber &&
                            candidate.episodeNumber > currentParsed.episodeNumber))
            }?.stream
        }

        return null
    }

    internal fun parseEpisode(stream: StreamEntity): ParsedEpisode {
        val epgParts = stream.epgChannelId.trim().split(":")
        val hasStructuredTriplet = epgParts.size >= 3 &&
            epgParts[0].isNotBlank() &&
            epgParts[1].toIntOrNull() != null &&
            epgParts[2].toIntOrNull() != null

        val explicitSeriesId = if (hasStructuredTriplet) epgParts[0].trim() else ""
        val nameMatch = SEASON_EPISODE_REGEX.find(stream.name)

        val seasonNumber = when {
            hasStructuredTriplet -> epgParts[1].toInt()
            nameMatch != null -> nameMatch.groupValues[1].toIntOrNull() ?: 1
            else -> 1
        }.coerceAtLeast(0)

        val episodeNumber = when {
            hasStructuredTriplet -> epgParts[2].toInt()
            nameMatch != null -> nameMatch.groupValues[2].toIntOrNull() ?: Int.MAX_VALUE
            else -> Int.MAX_VALUE
        }

        val seriesIdentityKey = when {
            explicitSeriesId.isNotEmpty() -> "sid:$explicitSeriesId"
            stream.canonicalGroupKey.isNotBlank() ->
                "grp:${stream.canonicalGroupKey.trim().lowercase(Locale.US)}"
            nameMatch != null -> {
                val prefix = stream.name.substring(0, nameMatch.range.first)
                val normalizedPrefix = normalizeSeriesTitle(prefix)
                if (normalizedPrefix.isNotEmpty()) "title:$normalizedPrefix" else ""
            }
            else -> {
                val normalized = normalizeSeriesTitle(stream.name)
                if (normalized.isNotEmpty()) "title:$normalized" else ""
            }
        }

        val rawEpTitle = extractEpisodeTitleSegment(stream.name, nameMatch)
        val normalizedTitle = rawEpTitle.trim().lowercase(Locale.US)

        return ParsedEpisode(
            stream = stream,
            explicitSeriesId = explicitSeriesId,
            seriesIdentityKey = seriesIdentityKey,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            normalizedTitle = normalizedTitle
        )
    }

    private fun isSameSeries(a: ParsedEpisode, b: ParsedEpisode): Boolean {
        if (a.explicitSeriesId.isNotEmpty() || b.explicitSeriesId.isNotEmpty()) {
            return a.explicitSeriesId.isNotEmpty() && a.explicitSeriesId == b.explicitSeriesId
        }
        return a.seriesIdentityKey.isNotEmpty() && a.seriesIdentityKey == b.seriesIdentityKey
    }

    private fun normalizeSeriesTitle(raw: String): String {
        val stripped = LEADING_PROVIDER_TAG_REGEX.replace(raw, "").trim()
        return NON_ALNUM_REGEX.replace(stripped.lowercase(Locale.US), " ").trim()
    }

    private fun extractEpisodeTitleSegment(rawName: String, match: MatchResult?): String {
        if (match != null && match.range.last + 1 < rawName.length) {
            return rawName.substring(match.range.last + 1)
                .trimStart(' ', '-', ':', '•', '|')
                .trim()
        }
        val dashIdx = rawName.indexOf(" - ")
        return if (dashIdx >= 0) rawName.substring(dashIdx + 3).trim() else rawName.trim()
    }
}
