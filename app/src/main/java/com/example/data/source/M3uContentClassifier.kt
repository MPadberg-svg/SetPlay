package com.example.data.source

import com.example.util.StreamMetadataParser
import java.util.Locale

/**
 * Classification result produced by [M3uContentClassifier] for a single [M3uEntry].
 */
data class ClassifiedM3uEntry(
    val streamType: String, // "live", "movie", "series"
    val seriesParentKey: String = "",
    val seriesDisplayTitle: String = "",
    val seasonNumber: Int = 0,
    val episodeNumber: Int = 0,
    val containerExtension: String = "ts",
    val cleanGroupName: String = "Uncategorized"
)

/**
 * Multi-signal content classifier routing M3U entries into `"live"`, `"movie"`, or `"series"`
 * with season/episode extraction and deterministic `seriesParentKey` grouping.
 */
object M3uContentClassifier {

    private val KNOWN_EXTENSIONS = setOf(
        "m3u8", "ts", "mp4", "mkv", "avi", "mov", "m4v", "flv", "mpd", "wmv"
    )

    private val DIRECT_VOD_EXTENSIONS = setOf(
        "mkv", "mp4", "avi", "mov", "m4v", "wmv"
    )

    private val LIVE_ONLY_EXTENSIONS = setOf("ts", "m3u8")

    private val REGEX_SXX_EXX = Regex("(?i)(?:^|[\\s\\-–:|(\\[.])S(\\d{1,2})\\s*[.\\-_ ]?\\s*E(\\d{1,3})(?:$|[\\s\\-–:|)\\].])")
    private val REGEX_NXN = Regex("(?i)(?:^|[\\s\\-–:|(\\[])(\\d{1,2})x(\\d{1,3})(?:$|[\\s\\-–:|)\\]])")
    private val REGEX_SEASON_EPISODE = Regex("(?i)\\bSeason\\s*(\\d{1,2})\\s*[\\-–:|, ]*\\s*Episode\\s*(\\d{1,3})\\b")
    private val REGEX_ARABIC_SEASON_EPISODE = Regex("الموسم\\s*(\\d{1,2}).*?الحلقة\\s*(\\d{1,3})")
    private val REGEX_ARABIC_EPISODE_ONLY = Regex("(?:^|[\\s\\-–:|(\\[])الحلقة\\s*(\\d{1,3})(?:$|[\\s\\-–:|)\\]])")

    private val MOVIE_GROUP_REGEX = Regex("(?i)(?:^|[\\s|:/\\-\\[\\](,])(vod|movies?|films?|cinema)(?:$|[\\s|:/\\-\\[\\]),])")
    private val SERIES_GROUP_REGEX = Regex("(?i)(?:^|[\\s|:/\\-\\[\\](,])(series|tv\\s*shows?|anime)(?:$|[\\s|:/\\-\\[\\]),])")
    private val LIVE_HINT_REGEX = Regex("(?i)(?:^|[\\s|:/\\-\\[\\](,])(live|24/7|sports?|news|tv\\s*channels?)(?:$|[\\s|:/\\-\\[\\]),])")

    private val TRAILING_SEPARATORS_REGEX = Regex("[\\s\\-–—:|.,(\\[/]+$")
    private val SLUG_NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{N}]+")

    private data class EpisodeMatch(
        val season: Int,
        val episode: Int,
        val matchStart: Int
    )

    fun classify(entry: M3uEntry): ClassifiedM3uEntry {
        val cleanGroup = entry.groupTitle.trim().ifBlank { "Uncategorized" }
        val urlPathLower = extractUrlPathLower(entry.streamUrl)
        val detectedExt = extractContainerExtension(urlPathLower)

        // 1. Episode pattern detection or explicit /series/ URL path
        val episodeMatch = detectEpisode(entry.name)
        if (episodeMatch != null || urlPathLower.contains("/series/")) {
            val rawPrefix = if (episodeMatch != null && episodeMatch.matchStart > 0) {
                entry.name.substring(0, episodeMatch.matchStart)
            } else {
                entry.name
            }
            val displayTitle = cleanSeriesDisplayTitle(rawPrefix, entry.name)
            val parentKey = toSeriesParentKey(displayTitle)
            return ClassifiedM3uEntry(
                streamType = "series",
                seriesParentKey = parentKey,
                seriesDisplayTitle = displayTitle,
                seasonNumber = episodeMatch?.season ?: 0,
                episodeNumber = episodeMatch?.episode ?: 0,
                containerExtension = detectedExt ?: "mp4",
                cleanGroupName = cleanGroup
            )
        }

        // 2. Explicit URL path hints
        if (urlPathLower.contains("/movie/") ||
            urlPathLower.contains("/movies/") ||
            urlPathLower.contains("/vod/")
        ) {
            return ClassifiedM3uEntry(
                streamType = "movie",
                containerExtension = detectedExt ?: "mp4",
                cleanGroupName = cleanGroup
            )
        }
        if (urlPathLower.contains("/live/")) {
            return ClassifiedM3uEntry(
                streamType = "live",
                containerExtension = detectedExt ?: "ts",
                cleanGroupName = cleanGroup
            )
        }

        // 3. Direct VOD file extensions
        if (detectedExt != null && detectedExt in DIRECT_VOD_EXTENSIONS) {
            return ClassifiedM3uEntry(
                streamType = "movie",
                containerExtension = detectedExt,
                cleanGroupName = cleanGroup
            )
        }

        // 4. Group-title hints
        val group = entry.groupTitle
        if (group.isNotBlank()) {
            if (isMovieGroup(group)) {
                return ClassifiedM3uEntry(
                    streamType = "movie",
                    containerExtension = detectedExt ?: "mp4",
                    cleanGroupName = cleanGroup
                )
            }
            // F-16: Only block explicit series/anime groups when the URL extension is strictly live-only
            val isExplicitLive = detectedExt in LIVE_ONLY_EXTENSIONS
            if (!isExplicitLive && isSeriesGroup(group)) {
                val displayTitle = cleanSeriesDisplayTitle(entry.name, entry.name)
                return ClassifiedM3uEntry(
                    streamType = "series",
                    seriesParentKey = toSeriesParentKey(displayTitle),
                    seriesDisplayTitle = displayTitle,
                    containerExtension = detectedExt ?: "mp4",
                    cleanGroupName = cleanGroup
                )
            }
        }

        // 5. Default to live
        return ClassifiedM3uEntry(
            streamType = "live",
            containerExtension = detectedExt ?: "ts",
            cleanGroupName = cleanGroup
        )
    }

    private fun detectEpisode(name: String): EpisodeMatch? {
        if (name.isBlank()) return null

        REGEX_SXX_EXX.find(name)?.let { m ->
            val s = m.groupValues[1].toIntOrNull() ?: 1
            val e = m.groupValues[2].toIntOrNull() ?: 1
            return EpisodeMatch(season = s, episode = e, matchStart = m.range.first)
        }
        REGEX_SEASON_EPISODE.find(name)?.let { m ->
            val s = m.groupValues[1].toIntOrNull() ?: 1
            val e = m.groupValues[2].toIntOrNull() ?: 1
            return EpisodeMatch(season = s, episode = e, matchStart = m.range.first)
        }
        REGEX_NXN.find(name)?.let { m ->
            val s = m.groupValues[1].toIntOrNull() ?: return@let
            val e = m.groupValues[2].toIntOrNull() ?: return@let
            if (s in 1..50 && e in 1..999) {
                return EpisodeMatch(season = s, episode = e, matchStart = m.range.first)
            }
        }
        REGEX_ARABIC_SEASON_EPISODE.find(name)?.let { m ->
            val s = m.groupValues[1].toIntOrNull() ?: 1
            val e = m.groupValues[2].toIntOrNull() ?: 1
            return EpisodeMatch(season = s, episode = e, matchStart = m.range.first)
        }
        REGEX_ARABIC_EPISODE_ONLY.find(name)?.let { m ->
            val e = m.groupValues[1].toIntOrNull() ?: 1
            return EpisodeMatch(season = 1, episode = e, matchStart = m.range.first)
        }
        return null
    }

    private fun cleanSeriesDisplayTitle(rawPrefix: String, fallbackName: String): String {
        val stripped = rawPrefix.trim().replace(TRAILING_SEPARATORS_REGEX, "").trim()
        val candidate = if (stripped.isNotBlank()) stripped else fallbackName.trim()
        val cleaned = StreamMetadataParser.cleanDisplayTitle(candidate)
            .replace(TRAILING_SEPARATORS_REGEX, "")
            .trim()
        return cleaned.ifBlank { candidate }
    }

    private fun toSeriesParentKey(displayTitle: String): String {
        return displayTitle
            .lowercase(Locale.US)
            .replace(SLUG_NON_ALNUM_REGEX, "_")
            .trim('_')
    }

    private fun isMovieGroup(group: String): Boolean {
        return MOVIE_GROUP_REGEX.containsMatchIn(group) ||
            group.contains("أفلام") ||
            group.contains("افلام")
    }

    private fun isSeriesGroup(group: String): Boolean {
        return SERIES_GROUP_REGEX.containsMatchIn(group) ||
            group.contains("مسلسلات")
    }

    private fun extractUrlPathLower(url: String): String {
        return url.substringBefore('?').substringBefore('#').lowercase(Locale.US)
    }

    private fun extractContainerExtension(urlPathLower: String): String? {
        val lastSegment = urlPathLower.substringAfterLast('/')
        val dot = lastSegment.lastIndexOf('.')
        if (dot <= 0 || dot + 1 >= lastSegment.length) return null
        val ext = lastSegment.substring(dot + 1)
        return ext.takeIf { it in KNOWN_EXTENSIONS }
    }
}
