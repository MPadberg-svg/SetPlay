package com.example.data.model

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey
import java.text.Normalizer
import java.util.Calendar
import java.util.Locale

@Entity(
    tableName = "playlists"
)
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val serverUrl: String,
    val username: String,
    val password: String,
    val isActive: Boolean = true,
    val status: String = "Active",
    val expDate: String = "",
    val maxConnections: String = "1",
    val lastSyncTimestamp: Long = 0L,
    val channelCount: Int = 0,
    val vodCount: Int = 0,
    val seriesCount: Int = 0,
    val sourceType: String = "XTREAM",
    val epgUrl: String = "",
    val customUserAgent: String = "",
    val localFilePath: String = "",
    val autoRefreshHours: Int = 24
)

@Entity(
    tableName = "categories",
    indices = [
        Index(value = ["playlistId", "type", "categoryId"], unique = true),
        Index(value = ["playlistId", "type", "categoryName"])
    ]
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val categoryId: String,
    val categoryName: String,
    val type: String, // "LIVE", "MOVIE", "SERIES"
    val isLocked: Boolean = false
)

data class CategoryWithCount(
    val categoryId: String,
    val categoryName: String,
    val type: String,
    val isLocked: Boolean,
    val streamCount: Int
)

data class CategoryCountTuple(
    val categoryId: String,
    val streamCount: Int
)

@Entity(
    tableName = "streams",
    indices = [
        Index(value = ["playlistId", "streamType", "streamId"], unique = true),
        Index(value = ["playlistId", "streamType", "categoryId"]),
        Index(value = ["playlistId", "isFavorite"]),
        Index(value = ["playlistId", "watchHistoryTimestamp"]),
        Index(value = ["name"]),
        Index(value = ["playlistId", "streamType", "canonicalGroupKey"]),
        Index(value = ["playlistId", "streamType", "addedEpoch"]),
        Index(value = ["playlistId", "streamType", "ratingNumeric"]),
        Index(value = ["playlistId", "streamType", "streamId", "metadataHash"]),
        Index(value = ["playlistId", "streamId"]),
        Index(value = ["playlistId", "seriesParentKey"])
    ]
)
data class StreamEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val streamId: Long,
    val categoryId: String,
    val name: String,
    val streamType: String, // "live", "movie", "series"
    val streamIcon: String = "",
    val epgChannelId: String = "",
    val rating: String = "",
    val tvArchive: Int = 0, // Catchup indicator: 1 = supported
    val tvArchiveDuration: Int = 0, // Catchup duration in days
    val containerExtension: String = "ts",
    val isFavorite: Boolean = false,
    val isLocked: Boolean = false,
    val watchHistoryTimestamp: Long = 0L,
    val lastPositionMs: Long = 0L,
    val tmdbId: String = "",
    val canonicalGroupKey: String = "",
    val versionTag: String = "",
    val addedEpoch: Long = 0L,
    val ratingNumeric: Double = 0.0,
    val releaseYear: Int = 0,
    val genres: String = "",
    val metadataHash: Long = 0L,
    val directStreamUrl: String = "",
    val httpHeadersJson: String = "",
    val seriesParentKey: String = "",
    val seasonNumber: Int = 0,
    val episodeNumber: Int = 0,
    val catchupSourceTemplate: String = ""
)

data class GroupedVodStream(
    @Embedded val stream: StreamEntity,
    val versionCount: Int = 1
)

@Entity(
    tableName = "vod_catalog_groups",
    indices = [
        Index(value = ["playlistId", "streamType", "groupKey"], unique = true),
        Index(value = ["playlistId", "streamType", "popularityScore"]),
        Index(value = ["playlistId", "streamType", "addedEpoch"]),
        Index(value = ["playlistId", "streamType", "primaryCategoryId"]),
        Index(value = ["playlistId", "streamType", "cleanTitle"]),
        Index(value = ["playlistId", "streamType", "collectionId"])
    ]
)
data class VodCatalogGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val streamType: String, // "movie" or "series"
    val groupKey: String,
    val representativeStreamDbId: Long,
    val representativeStreamId: Long,
    val cleanTitle: String,
    val posterUrl: String = "",
    val rating: String = "",
    val ratingNumeric: Double = 0.0,
    val releaseYear: Int = 0,
    val addedEpoch: Long = 0L,
    val genres: String = "",
    val primaryCategoryId: String = "",
    val categoryIdsCsv: String = "",
    val versionCount: Int = 1,
    val defaultVersionTag: String = "",
    val containerExtension: String = "mp4",
    val popularityScore: Double = 0.0,
    val platformTags: String = "",
    val collectionId: String = "",
    val collectionName: String = "",
    val collectionOrder: Int = 0
)

@Fts4(contentEntity = VodCatalogGroupEntity::class)
@Entity(tableName = "vod_catalog_groups_fts")
data class VodCatalogGroupFtsEntity(
    val cleanTitle: String,
    val genres: String
)

@Entity(
    tableName = "vod_group_members",
    primaryKeys = ["playlistId", "streamType", "groupKey", "streamDbId"],
    indices = [
        Index(value = ["playlistId", "streamType", "groupKey"]),
        Index(value = ["streamDbId"])
    ]
)
data class VodGroupMemberEntity(
    val playlistId: Long,
    val streamType: String,
    val groupKey: String,
    val streamDbId: Long,
    val matchLevel: String = "LEGACY",
    val editionTag: String = ""
)

@Entity(
    tableName = "vod_collections",
    primaryKeys = ["playlistId", "collectionId"],
    indices = [
        Index(value = ["playlistId", "popularityScore"])
    ]
)
data class VodCollectionEntity(
    val playlistId: Long,
    val collectionId: String,
    val name: String,
    val posterUrl: String = "",
    val movieCount: Int = 0,
    val popularityScore: Double = 0.0
)

@Entity(
    tableName = "sync_section_state",
    primaryKeys = ["playlistId", "sectionType"],
    indices = [
        Index(value = ["status", "queuePriority", "queueSequence"]),
        Index(value = ["lane", "status", "queuePriority", "queueSequence"])
    ]
)
data class SyncSectionStateEntity(
    val playlistId: Long,
    val sectionType: String, // "LIVE", "MOVIE", "SERIES"
    val status: String = "IDLE", // IDLE, PENDING, RUNNING, COMPLETED, FAILED, INTERRUPTED
    val stage: String = "IDLE",
    val sessionId: String = "",
    val isIndeterminate: Boolean = false,
    val progressPercent: Int = 0,
    val totalDiscovered: Int = 0,
    val itemsDownloaded: Int = 0,
    val itemsProcessed: Int = 0,
    val itemsUnchanged: Int = 0,
    val itemsAdded: Int = 0,
    val itemsUpdated: Int = 0,
    val itemsRemoved: Int = 0,
    val itemsSkipped: Int = 0,
    val itemsGrouped: Int = 0,
    val itemsPersisted: Int = 0,
    val lastSuccessfulSyncMs: Long = 0L,
    val lastAttemptedSyncMs: Long = 0L,
    val pendingUpdateAvailable: Boolean = false,
    val pendingUpdateSummary: String = "",
    val etag: String = "",
    val lastModified: String = "",
    val lastContentLength: Long = -1L,
    val errorMessage: String = "",
    val queuePriority: Int = 99,
    val queueSequence: Long = 0L,
    val requestedCategoryId: String = "",
    val forceFullReconcile: Boolean = false,
    val ownerWorkerId: String = "",
    val heartbeatMs: Long = 0L,
    val lane: String = "CATALOG", // "LIVE" or "CATALOG"
    val checkpointStage: String = "NONE", // "NONE", "DOWNLOADED", "GROUPED", "PUBLISHED"
    val yieldRequested: Boolean = false,
    val consecutiveDropRuns: Int = 0
)

object VodGroupingNormalizer {
    private val COMBINING_MARKS_REGEX = Regex("\\p{Mn}+")
    private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{N}]+")
    private val ANY_YEAR_REGEX = Regex("(?<!\\d)(19[2-9]\\d|20[0-3]\\d)(?!\\d)")
    private val BRACKET_YEAR_REGEX = Regex("[\\(\\[]\\s*(19[2-9]\\d|20[0-3]\\d)\\s*[\\)\\]]")
    private val SEPARATOR_YEAR_REGEX = Regex("[-|:]\\s*(19[2-9]\\d|20[0-3]\\d)(?!\\d)")
    private val TRAILING_YEAR_REGEX = Regex("(?:^|\\s)(19[2-9]\\d|20[0-3]\\d)\\s*$")

    private val LEADING_BRACKET_PREFIX_REGEX = Regex("^\\s*[\\[\\(]([^\\]\\)]{1,18})[\\]\\)]\\s*[-|│┃:]?\\s*")
    private val LEADING_PIPE_PREFIX_REGEX = Regex("^\\s*([A-Za-z0-9]{1,8}(?:\\s*[/&-]?\\s*[A-Za-z0-9]{1,8})?)\\s*[|│┃]\\s*")
    private val LEADING_DASH_COLON_PREFIX_REGEX = Regex(
        "(?i)^\\s*(EN|ENG|AR|ARB|ARA|FR|FRE|VOSTFR|ES|ESP|SPA|PT|POR|DE|GER|IT|ITA|TR|TUR|NL|RU|RUS|PL|GR|IN|IND|HI|IR|FA|BG|ALB|KU|KR|KOR|JP|JPN|LAT|UK|US|CA|AU|BR|MX|MULTI|MULTISUB|4K|UHD|FHD|HD|HEVC|VOD|TOP|NEW)(?:\\s*[/&-]\\s*(4K|UHD|FHD|HD|HEVC|SUB|SUBBED|DUB|DUBBED|MULTI|MULTISUB|VOSTFR))?\\s*[-:]\\s+"
    )
    private val ANY_BRACKET_TOKEN_REGEX = Regex("[\\[\\(]([^\\]\\)]{1,24})[\\]\\)]")
    private val STANDALONE_QUALITY_REGEX = Regex("(?i)(?<![A-Za-z0-9])(4K|2160P|UHD|HEVC|H265|X265|HDR10|HDR|VOSTFR|SUBBED|DUBBED|MULTI|MULTISUB|60FPS|3D)(?![A-Za-z0-9])")
    private val STANDALONE_UPPER_EDITION_REGEX = Regex("(?<![A-Za-z0-9])(SUB|DUB|FHD)(?![A-Za-z0-9])")
    private val TRAILING_TECH_SUFFIX_REGEX = Regex(
        "(?i)(?:\\s*[-|│┃:]\\s*|\\s+)(?:4K|2160P|UHD|FHD|HD|SD|HEVC|H265|X265|HDR10|HDR|1080P|720P|SUB|SUBBED|DUB|DUBBED|MULTI|MULTISUB|VOSTFR|CAM|TS|3D|60FPS)\\s*$"
    )
    private val TRAILING_EMPTY_DELIMITERS_REGEX = Regex("[\\s\\-|│┃:]+$")

    private val LANG_CANONICAL_MAP = mapOf(
        "EN" to "EN", "ENG" to "EN",
        "AR" to "AR", "ARB" to "AR", "ARA" to "AR",
        "FR" to "FR", "FRE" to "FR",
        "ES" to "ES", "ESP" to "ES", "SPA" to "ES",
        "PT" to "PT", "POR" to "PT",
        "DE" to "DE", "GER" to "DE",
        "IT" to "IT", "ITA" to "IT",
        "TR" to "TR", "TUR" to "TR",
        "NL" to "NL",
        "RU" to "RU", "RUS" to "RU",
        "PL" to "PL",
        "GR" to "GR",
        "HI" to "HI",
        "IN" to "IN", "IND" to "IN",
        "IR" to "IR", "FA" to "IR",
        "BG" to "BG",
        "ALB" to "ALB",
        "KU" to "KU",
        "KR" to "KR", "KOR" to "KR",
        "JP" to "JP", "JPN" to "JP",
        "LAT" to "LAT",
        "UK" to "UK",
        "US" to "US",
        "CA" to "CA",
        "AU" to "AU",
        "BR" to "BR",
        "MX" to "MX",
        "MULTI" to "MULTI"
    )

    private val QUALITY_CANONICAL_MAP = mapOf(
        "4K" to "4K", "2160P" to "4K",
        "UHD" to "UHD",
        "FHD" to "FHD",
        "HEVC" to "HEVC", "H265" to "HEVC", "X265" to "HEVC",
        "HDR" to "HDR", "HDR10" to "HDR",
        "SUB" to "SUB", "SUBBED" to "SUB",
        "DUB" to "DUB", "DUBBED" to "DUB",
        "VOSTFR" to "VOSTFR",
        "MULTI" to "MULTI", "MULTISUB" to "MULTISUB",
        "3D" to "3D",
        "60FPS" to "60FPS"
    )

    fun extractVersionTag(rawName: String): String {
        if (rawName.isBlank()) return ""
        val langTags = LinkedHashSet<String>()
        val qualityTags = LinkedHashSet<String>()

        fun collectTokens(chunk: String, allowLanguage: Boolean) {
            val parts = chunk.split(Regex("[\\s/|│┃,&:-]+"))
            for (part in parts) {
                val upper = part.trim().uppercase(Locale.US)
                if (upper.isEmpty()) continue
                if (allowLanguage) {
                    val mapped = LANG_CANONICAL_MAP[upper]
                    if (mapped != null) {
                        if (mapped == "MULTI") qualityTags.add(mapped) else langTags.add(mapped)
                        continue
                    }
                }
                val qualityMapped = QUALITY_CANONICAL_MAP[upper]
                if (qualityMapped != null) {
                    qualityTags.add(qualityMapped)
                }
            }
        }

        // 1. Peel leading IPTV prefix tags ([AR], EN |, FR -, ES |, 4K |, etc.)
        var remainder = rawName.trim()
        var guard = 0
        while (guard++ < 4) {
            val bracketMatch = LEADING_BRACKET_PREFIX_REGEX.find(remainder)
            if (bracketMatch != null) {
                val inner = bracketMatch.groupValues[1].trim()
                if (!inner.matches(Regex("^\\d{4}$"))) {
                    collectTokens(inner, allowLanguage = true)
                    remainder = remainder.substring(bracketMatch.range.last + 1)
                    continue
                }
            }
            val pipeMatch = LEADING_PIPE_PREFIX_REGEX.find(remainder)
            if (pipeMatch != null) {
                collectTokens(pipeMatch.groupValues[1], allowLanguage = true)
                remainder = remainder.substring(pipeMatch.range.last + 1)
                continue
            }
            val dashMatch = LEADING_DASH_COLON_PREFIX_REGEX.find(remainder)
            if (dashMatch != null) {
                collectTokens(dashMatch.groupValues[1], allowLanguage = true)
                if (dashMatch.groupValues.size > 2 && dashMatch.groupValues[2].isNotBlank()) {
                    collectTokens(dashMatch.groupValues[2], allowLanguage = false)
                }
                remainder = remainder.substring(dashMatch.range.last + 1)
                continue
            }
            break
        }

        // 2. Scan bracketed/parenthesized tokens anywhere in rawName (only if all tokens inside are known tags)
        for (match in ANY_BRACKET_TOKEN_REGEX.findAll(rawName)) {
            val inner = match.groupValues[1].trim()
            if (inner.isEmpty() || inner.matches(Regex("^\\d{4}$"))) continue
            val parts = inner.split(Regex("[\\s/|│┃,&:-]+")).filter { it.isNotBlank() }
            if (parts.isNotEmpty() && parts.all { p ->
                    val u = p.uppercase(Locale.US)
                    LANG_CANONICAL_MAP.containsKey(u) || QUALITY_CANONICAL_MAP.containsKey(u)
                }
            ) {
                collectTokens(inner, allowLanguage = true)
            }
        }

        // 3. Scan standalone technical/edition tokens anywhere in the title
        for (match in STANDALONE_QUALITY_REGEX.findAll(rawName)) {
            QUALITY_CANONICAL_MAP[match.groupValues[1].uppercase(Locale.US)]?.let { qualityTags.add(it) }
        }
        for (match in STANDALONE_UPPER_EDITION_REGEX.findAll(rawName)) {
            QUALITY_CANONICAL_MAP[match.groupValues[1]]?.let { qualityTags.add(it) }
        }

        val combined = LinkedHashSet<String>()
        combined.addAll(langTags)
        combined.addAll(qualityTags)
        return combined.take(3).joinToString(" • ")
    }

    fun extractReleaseYear(rawName: String, rawYearField: String): Int {
        // 1. Prefer explicit provider year / release_date field
        if (rawYearField.isNotBlank()) {
            ANY_YEAR_REGEX.find(rawYearField)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { y ->
                if (y in 1920..2030) return y
            }
        }
        if (rawName.isBlank()) return 0

        // 2. Prefer parenthesized/bracketed year e.g. "(2024)" or "[2024]" (take last occurrence)
        BRACKET_YEAR_REGEX.findAll(rawName)
            .mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull() }
            .filter { it in 1920..2030 }
            .lastOrNull()
            ?.let { return it }

        // 3. Fallback to separator-prefixed year e.g. "- 2024" or "| 2024"
        SEPARATOR_YEAR_REGEX.findAll(rawName)
            .mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull() }
            .filter { it in 1920..2030 }
            .lastOrNull()
            ?.let { return it }

        // 4. Fallback to trailing year after stripping technical suffixes
        var stripped = rawName.trim()
        var guard = 0
        while (guard++ < 4) {
            val next = stripped.replace(TRAILING_TECH_SUFFIX_REGEX, "").trim()
            if (next == stripped) break
            stripped = next
        }
        TRAILING_YEAR_REGEX.find(stripped)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { y ->
            if (y in 1920..2030) return y
        }
        return 0
    }

    private const val TMDB_POSTER_MARKER = "image.tmdb.org/t/p/"
    private val ONLY_FOUR_DIGITS_REGEX = Regex("^\\d{4}$")
    private val MULTI_WHITESPACE_REGEX = Regex("\\s+")
    private val TRAILING_SUB_BRACKET_REGEX = Regex(
        "(?i)\\s*[\\[\\(]\\s*(?:VOSTFR|SUB(?:\\s+[A-Za-z]{2,12})?|DUB(?:\\s+[A-Za-z]{2,12})?|MULTI[\\s-]?SUB|MULTI|4K|UHD|FHD|HD|HEVC|HDR10?|1080P|720P|2160P|CAM|TS)\\s*[\\]\\)]\\s*$"
    )
    private val TRAILING_SEP_YEAR_REGEX = Regex("\\s*[-|│┃:]\\s*(?:19[2-9]\\d|20[0-3]\\d)\\s*$")
    private val TRAILING_BRACKET_YEAR_REGEX = Regex("\\s*[\\(\\[]\\s*(?:19[2-9]\\d|20[0-3]\\d)\\s*[\\)\\]]\\s*$")

    private val PREF_ENGLISH_REGEX = Regex("(?<![A-Z])(EN|UK|US)(?![A-Z])")
    private val PREF_ARABIC_REGEX = Regex("(?<![A-Z])AR(?![A-Z])")
    private val PREF_FRENCH_REGEX = Regex("(?<![A-Z])FR(?![A-Z])")
    private val QUALITY_ONLY_TAG_TOKENS = setOf(
        "4K", "UHD", "FHD", "HD", "SD", "HDR", "HDR10", "HEVC", "H265", "X265", "3D", "60FPS", "STANDARD"
    )

    // Full unambiguous language words safe to match anywhere in categoryName (never bare 2-letter codes).
    private val CATEGORY_LANG_RULES: List<Pair<Regex, String>> = listOf(
        Regex("(?i)(?<![A-Za-z])(ENGLISH)(?![A-Za-z])") to "English",
        Regex("(?i)(?<![A-Za-z])(ARABIC|AFLAM)(?![A-Za-z])") to "Arabic",
        Regex("(?i)(?<![A-Za-z])(VOSTFR|FRENCH|FRANCAIS|FRANÇAIS)(?![A-Za-z])") to "French",
        Regex("(?i)(?<![A-Za-z])(SPANISH|ESPANOL|ESPAÑOL|LATINO)(?![A-Za-z])") to "Spanish",
        Regex("(?i)(?<![A-Za-z])(PORTUGUESE|PORTUGUES|BRAZIL|BRASIL)(?![A-Za-z])") to "Portuguese",
        Regex("(?i)(?<![A-Za-z])(GERMAN|DEUTSCH)(?![A-Za-z])") to "German",
        Regex("(?i)(?<![A-Za-z])(ITALIAN|ITALIANO)(?![A-Za-z])") to "Italian",
        Regex("(?i)(?<![A-Za-z])(TURKISH|TURKCE|TÜRKÇE)(?![A-Za-z])") to "Turkish",
        Regex("(?i)(?<![A-Za-z])(IRANIAN|PERSIAN|FARSI)(?![A-Za-z])") to "Persian",
        Regex("(?i)(?<![A-Za-z])(BULGARIAN)(?![A-Za-z])") to "Bulgarian",
        Regex("(?i)(?<![A-Za-z])(ALBANIAN|FILMET)(?![A-Za-z])") to "Albanian",
        Regex("(?i)(?<![A-Za-z])(KURDISH)(?![A-Za-z])") to "Kurdish",
        Regex("(?i)(?<![A-Za-z])(HINDI|BOLLYWOOD)(?![A-Za-z])") to "Hindi",
        Regex("(?i)(?<![A-Za-z])(RUSSIAN)(?![A-Za-z])") to "Russian",
        Regex("(?i)(?<![A-Za-z])(DUTCH|NEDERLANDS)(?![A-Za-z])") to "Dutch",
        Regex("(?i)(?<![A-Za-z])(POLISH|POLSKI)(?![A-Za-z])") to "Polish",
        Regex("(?i)(?<![A-Za-z])(GREEK)(?![A-Za-z])") to "Greek",
        Regex("(?i)(?<![A-Za-z])(KOREAN)(?![A-Za-z])") to "Korean",
        Regex("(?i)(?<![A-Za-z])(JAPANESE)(?![A-Za-z])") to "Japanese",
        Regex("(?i)(?<![A-Za-z])(EX[-\\s]?YU)(?![A-Za-z])") to "Ex-YU",
        Regex("(?i)(?<![A-Za-z])(MULTI[-\\s]?SUB|MULTISUB)(?![A-Za-z])") to "Multi-Sub"
    )

    // Structured-position-only short code -> display language name map (never scanned loosely in free titles/phrases).
    private val STRUCTURED_CODE_TO_LANGUAGE: Map<String, String> = mapOf(
        "EN" to "English", "ENG" to "English", "UK" to "English", "US" to "English",
        "AR" to "Arabic", "ARB" to "Arabic", "ARA" to "Arabic",
        "FR" to "French", "FRE" to "French", "VOSTFR" to "French",
        "ES" to "Spanish", "ESP" to "Spanish", "SPA" to "Spanish", "LAT" to "Spanish",
        "PT" to "Portuguese", "POR" to "Portuguese", "BR" to "Portuguese",
        "DE" to "German", "GER" to "German",
        "IT" to "Italian", "ITA" to "Italian",
        "TR" to "Turkish", "TUR" to "Turkish",
        "IR" to "Persian", "FA" to "Persian",
        "BG" to "Bulgarian",
        "ALB" to "Albanian",
        "KU" to "Kurdish",
        "IN" to "Hindi", "IND" to "Hindi", "HI" to "Hindi",
        "RU" to "Russian", "RUS" to "Russian",
        "NL" to "Dutch",
        "PL" to "Polish",
        "GR" to "Greek",
        "KR" to "Korean", "KOR" to "Korean",
        "JP" to "Japanese", "JPN" to "Japanese",
        "MULTISUB" to "Multi-Sub",
        "MULTI" to "Multi"
    )

    // Short English prepositions/pronouns that must NOT match as bare space-separated category prefixes without a separator/bracket.
    private val AMBIGUOUS_ENGLISH_STOPWORD_CODES = setOf("IN", "IT", "US")

    private val EXPLICIT_SUB_MARKER_REGEX = Regex(
        "(?i)(?<![A-Za-z0-9])(SUB|SUBBED|SUBTITLE|SUBTITLES|SUBTITLED|VOSTFR|MULTISUB|MULTI[-\\s]?SUB|SOUS[-\\s]?TITRE|SOUSTITRE)(?![A-Za-z0-9])|مترجم"
    )
    private val TRAILING_STRUCTURED_SUFFIX_AFTER_ANCHOR_REGEX = Regex(
        "(?:[\\(\\[]\\s*(?:19[2-9]\\d|20[0-3]\\d)\\s*[\\)\\]]|[-|│┃:]|\\b(?:4K|2160P|UHD|FHD|HD|HEVC|HDR10?|1080P|720P)\\b)\\s+([A-Za-z0-9\\s/|│┃,&:-]{1,28})\\s*$"
    )
    private val CATEGORY_LEADING_SEP_PREFIX_REGEX = Regex(
        "^\\s*([A-Za-z0-9]{2,10}(?:\\s*[/&-]\\s*[A-Za-z0-9]{2,10})?)\\s*[|│┃:\\-]\\s*"
    )
    private val CATEGORY_LEADING_WORD_REGEX = Regex("^\\s*([A-Za-z]{2,10})(?:\\s+|$)")

    fun extractTmdbPosterHash(posterUrl: String): String {
        if (posterUrl.isBlank()) return ""
        val markerIdx = posterUrl.indexOf(TMDB_POSTER_MARKER, ignoreCase = true)
        if (markerIdx < 0) return ""
        val afterMarker = markerIdx + TMDB_POSTER_MARKER.length

        var endIdx = posterUrl.length
        val qIdx = posterUrl.indexOf('?', afterMarker)
        if (qIdx in 0 until endIdx) endIdx = qIdx
        val hashIdx = posterUrl.indexOf('#', afterMarker)
        if (hashIdx in 0 until endIdx) endIdx = hashIdx
        while (endIdx > afterMarker && posterUrl[endIdx - 1].isWhitespace()) {
            endIdx--
        }

        val slashIdx = posterUrl.lastIndexOf('/', endIdx - 1)
        if (slashIdx <= afterMarker) return ""
        val fileStart = slashIdx + 1
        if (fileStart >= endIdx) return ""

        val dotIdx = posterUrl.lastIndexOf('.', endIdx - 1)
        val stemEnd = if (dotIdx > fileStart) dotIdx else endIdx
        if (stemEnd - fileStart < 12) return ""
        return posterUrl.substring(fileStart, stemEnd)
    }

    fun extractCleanDisplayTitle(rawName: String): String {
        val originalTrimmed = rawName.trim()
        if (originalTrimmed.isEmpty()) return ""

        var cleaned = originalTrimmed
            .replace("*", "")
            .trim()

        // 1. Peel leading IPTV prefix tags ([AR], EN |, FR -, 4K |, etc.)
        var prefixGuard = 0
        while (prefixGuard++ < 4) {
            val bracketMatch = LEADING_BRACKET_PREFIX_REGEX.find(cleaned)
            if (bracketMatch != null) {
                val inner = bracketMatch.groupValues[1].trim()
                if (!ONLY_FOUR_DIGITS_REGEX.matches(inner)) {
                    cleaned = cleaned.substring(bracketMatch.range.last + 1).trim()
                    continue
                }
            }
            val pipeMatch = LEADING_PIPE_PREFIX_REGEX.find(cleaned)
            if (pipeMatch != null) {
                cleaned = cleaned.substring(pipeMatch.range.last + 1).trim()
                continue
            }
            val dashMatch = LEADING_DASH_COLON_PREFIX_REGEX.find(cleaned)
            if (dashMatch != null) {
                cleaned = cleaned.substring(dashMatch.range.last + 1).trim()
                continue
            }
            break
        }

        // 2. Strip trailing subtitle/quality tags & trailing duplicate year suffixes
        var suffixGuard = 0
        while (suffixGuard++ < 6) {
            var next = cleaned
            next = next.replace(TRAILING_SUB_BRACKET_REGEX, "").trim()
            next = next.replace(TRAILING_TECH_SUFFIX_REGEX, "").trim()
            next = next.replace(TRAILING_BRACKET_YEAR_REGEX, "").trim()
            next = next.replace(TRAILING_SEP_YEAR_REGEX, "").trim()
            next = next.replace(TRAILING_EMPTY_DELIMITERS_REGEX, "").trim()
            if (next == cleaned) break
            cleaned = next
        }

        cleaned = cleaned.replace(MULTI_WHITESPACE_REGEX, " ").trim()

        // Guard: if stripping leaves blank or only a 4-digit year (e.g., "2026"), keep the original name safely
        if (cleaned.isBlank() || ONLY_FOUR_DIGITS_REGEX.matches(cleaned)) {
            val safeFallback = originalTrimmed.replace("*", "").replace(MULTI_WHITESPACE_REGEX, " ").trim()
            return if (safeFallback.isNotBlank()) safeFallback else originalTrimmed
        }
        return cleaned
    }

    fun extractVersionTagWithCategory(rawName: String, categoryName: String = ""): String {
        val detectedLanguages = LinkedHashSet<String>()
        val detectedQualities = LinkedHashSet<String>()
        var hasExplicitSubMarker = false

        fun collectStructuredChunk(chunk: String, allowAllShortCodes: Boolean = true) {
            if (chunk.isBlank()) return
            val parts = chunk.split(Regex("[\\s/|│┃,&:-]+"))
            for (part in parts) {
                val trimmed = part.trim()
                if (trimmed.isEmpty()) continue
                val upper = trimmed.uppercase(Locale.US)
                if (upper == "VOSTFR") {
                    detectedLanguages.add("French")
                    hasExplicitSubMarker = true
                    continue
                }
                if (upper == "MULTISUB" || upper == "MULTI-SUB") {
                    detectedLanguages.add("Multi-Sub")
                    hasExplicitSubMarker = true
                    continue
                }
                if (upper == "SUB" || upper == "SUBBED" || upper == "SUBTITLE" || upper == "SUBTITLES" || upper == "SUBTITLED") {
                    hasExplicitSubMarker = true
                    continue
                }
                if (allowAllShortCodes || upper !in AMBIGUOUS_ENGLISH_STOPWORD_CODES) {
                    val mappedLang = STRUCTURED_CODE_TO_LANGUAGE[upper]
                    if (mappedLang != null) {
                        detectedLanguages.add(mappedLang)
                        continue
                    }
                }
                val mappedQuality = QUALITY_CANONICAL_MAP[upper]
                if (mappedQuality != null && mappedQuality in setOf("4K", "UHD", "HDR", "HEVC")) {
                    detectedQualities.add(mappedQuality)
                }
            }
        }

        fun scanStructuredText(source: String, isCategory: Boolean) {
            if (source.isBlank()) return
            var remainder = source.trim()
            var guard = 0
            while (guard++ < 4) {
                val bracketMatch = LEADING_BRACKET_PREFIX_REGEX.find(remainder)
                if (bracketMatch != null) {
                    val inner = bracketMatch.groupValues[1].trim()
                    if (!ONLY_FOUR_DIGITS_REGEX.matches(inner)) {
                        collectStructuredChunk(inner, allowAllShortCodes = true)
                        remainder = remainder.substring(bracketMatch.range.last + 1).trim()
                        continue
                    }
                }
                val pipeMatch = LEADING_PIPE_PREFIX_REGEX.find(remainder)
                if (pipeMatch != null) {
                    collectStructuredChunk(pipeMatch.groupValues[1], allowAllShortCodes = true)
                    remainder = remainder.substring(pipeMatch.range.last + 1).trim()
                    continue
                }
                val dashMatch = LEADING_DASH_COLON_PREFIX_REGEX.find(remainder)
                if (dashMatch != null) {
                    collectStructuredChunk(dashMatch.groupValues[1], allowAllShortCodes = true)
                    if (dashMatch.groupValues.size > 2 && dashMatch.groupValues[2].isNotBlank()) {
                        collectStructuredChunk(dashMatch.groupValues[2], allowAllShortCodes = true)
                    }
                    remainder = remainder.substring(dashMatch.range.last + 1).trim()
                    continue
                }
                if (isCategory) {
                    val catSepMatch = CATEGORY_LEADING_SEP_PREFIX_REGEX.find(remainder)
                    if (catSepMatch != null) {
                        val prefixChunk = catSepMatch.groupValues[1]
                        val prefixTokens = prefixChunk.split(Regex("[\\s/&-]+")).filter { it.isNotBlank() }
                        val recognized = prefixTokens.any { token ->
                            val u = token.uppercase(Locale.US)
                            STRUCTURED_CODE_TO_LANGUAGE.containsKey(u) || QUALITY_CANONICAL_MAP.containsKey(u)
                        }
                        if (recognized) {
                            collectStructuredChunk(prefixChunk, allowAllShortCodes = true)
                            remainder = remainder.substring(catSepMatch.range.last + 1).trim()
                            continue
                        }
                    }
                }
                break
            }

            // Bracketed/parenthesized tags anywhere (only when every token inside is a known lang/quality/sub tag)
            for (match in ANY_BRACKET_TOKEN_REGEX.findAll(source)) {
                val inner = match.groupValues[1].trim()
                if (inner.isEmpty() || ONLY_FOUR_DIGITS_REGEX.matches(inner)) continue
                val parts = inner.split(Regex("[\\s/|│┃,&:-]+")).filter { it.isNotBlank() }
                val allKnown = parts.isNotEmpty() && parts.all { p ->
                    val u = p.uppercase(Locale.US)
                    STRUCTURED_CODE_TO_LANGUAGE.containsKey(u) ||
                        QUALITY_CANONICAL_MAP.containsKey(u) ||
                        u in setOf("SUB", "SUBBED", "DUB", "DUBBED", "HD", "SD", "1080P", "720P")
                }
                if (allKnown) {
                    collectStructuredChunk(inner, allowAllShortCodes = true)
                }
            }

            if (!isCategory) {
                // Trailing structured suffix tokens ONLY after a year, separator, or quality anchor
                val trailingMatch = TRAILING_STRUCTURED_SUFFIX_AFTER_ANCHOR_REGEX.find(source)
                if (trailingMatch != null) {
                    val tail = trailingMatch.groupValues[1].trim()
                    val tailParts = tail.split(Regex("[\\s/|│┃,&:-]+")).filter { it.isNotBlank() }
                    val allStructuredTags = tailParts.isNotEmpty() && tailParts.all { p ->
                        val u = p.uppercase(Locale.US)
                        val isKnownLang = STRUCTURED_CODE_TO_LANGUAGE.containsKey(u) &&
                            (u !in AMBIGUOUS_ENGLISH_STOPWORD_CODES || p == u)
                        isKnownLang ||
                            QUALITY_CANONICAL_MAP.containsKey(u) ||
                            u in setOf("SUB", "SUBBED", "DUB", "DUBBED", "HD", "SD", "1080P", "720P")
                    }
                    if (allStructuredTags) {
                        collectStructuredChunk(tail, allowAllShortCodes = true)
                    }
                }
                // Unambiguous VOSTFR / MULTISUB / SUBBED tokens anywhere in rawName
                if (Regex("(?i)(?<![A-Za-z0-9])VOSTFR(?![A-Za-z0-9])").containsMatchIn(source)) {
                    detectedLanguages.add("French")
                    hasExplicitSubMarker = true
                }
                if (Regex("(?i)(?<![A-Za-z0-9])(MULTISUB|MULTI[-\\s]?SUB)(?![A-Za-z0-9])").containsMatchIn(source)) {
                    detectedLanguages.add("Multi-Sub")
                    hasExplicitSubMarker = true
                }
                if (Regex("(?i)(?<![A-Za-z0-9])SUBBED(?![A-Za-z0-9])").containsMatchIn(source) ||
                    Regex("(?<![A-Za-z0-9])SUB(?![A-Za-z0-9])").containsMatchIn(source)
                ) {
                    hasExplicitSubMarker = true
                }
            } else {
                // Leading token of categoryName (e.g. "AR Movies", "FR Cinema"; skips ambiguous IN/IT/US without separator)
                val leadWord = CATEGORY_LEADING_WORD_REGEX.find(remainder)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                if (leadWord.isNotEmpty()) {
                    val upperLead = leadWord.uppercase(Locale.US)
                    if (upperLead !in AMBIGUOUS_ENGLISH_STOPWORD_CODES && STRUCTURED_CODE_TO_LANGUAGE.containsKey(upperLead)) {
                        collectStructuredChunk(leadWord, allowAllShortCodes = false)
                    }
                }
                // Full unambiguous language words in categoryName
                for (rule in CATEGORY_LANG_RULES) {
                    if (rule.first.containsMatchIn(source)) {
                        detectedLanguages.add(rule.second)
                        if (rule.second == "Multi-Sub") {
                            hasExplicitSubMarker = true
                        }
                    }
                }
                if (EXPLICIT_SUB_MARKER_REGEX.containsMatchIn(source)) {
                    hasExplicitSubMarker = true
                }
            }
        }

        fun scanQualityText(source: String) {
            if (source.isBlank()) return
            for (match in STANDALONE_QUALITY_REGEX.findAll(source)) {
                val mapped = QUALITY_CANONICAL_MAP[match.groupValues[1].uppercase(Locale.US)]
                if (mapped != null && mapped in setOf("4K", "UHD", "HDR", "HEVC")) {
                    detectedQualities.add(mapped)
                }
            }
        }

        // 1. Scan structured positions in rawName first (never loose 2-letter tokens in free movie titles)
        scanStructuredText(rawName, isCategory = false)
        scanQualityText(rawName)

        // 2. Enrich from categoryName if language wasn't explicitly found in rawName (plus subtitle & quality cues)
        if (categoryName.isNotBlank()) {
            val hadLangFromTitle = detectedLanguages.isNotEmpty()
            if (!hadLangFromTitle) {
                scanStructuredText(categoryName, isCategory = true)
            } else if (EXPLICIT_SUB_MARKER_REGEX.containsMatchIn(categoryName)) {
                hasExplicitSubMarker = true
            }
            scanQualityText(categoryName)
        }

        val combined = LinkedHashSet<String>()
        val rawPrimaryLang = detectedLanguages.firstOrNull()
        if (rawPrimaryLang != null) {
            val formattedLang = if (hasExplicitSubMarker &&
                !rawPrimaryLang.contains("Sub", ignoreCase = true)
            ) {
                if (rawPrimaryLang == "Multi") "Multi-Sub" else "$rawPrimaryLang (Sub)"
            } else {
                rawPrimaryLang
            }
            combined.add(formattedLang)
        }
        for (q in detectedQualities) {
            if (combined.size < 3) {
                combined.add(q)
            }
        }
        return combined.joinToString(" • ")
    }

    const val VOD_LANG_AUTO = "AUTO"

    data class VodLanguageOption(
        val code: String,
        val displayName: String,
        val shortLabel: String
    )

    enum class VodLanguageMatchKind {
        AUDIO,
        SUBTITLE,
        NONE
    }

    val SUPPORTED_VOD_LANGUAGE_OPTIONS: List<VodLanguageOption> = listOf(
        VodLanguageOption(VOD_LANG_AUTO, "Auto (Device)", "AUTO"),
        VodLanguageOption("EN", "English", "EN"),
        VodLanguageOption("AR", "Arabic", "AR"),
        VodLanguageOption("FR", "French", "FR"),
        VodLanguageOption("ES", "Spanish", "ES"),
        VodLanguageOption("DE", "German", "DE"),
        VodLanguageOption("IT", "Italian", "IT"),
        VodLanguageOption("TR", "Turkish", "TR"),
        VodLanguageOption("PT", "Portuguese", "PT"),
        VodLanguageOption("HI", "Hindi", "HI")
    )

    val SUPPORTED_VOD_LANGUAGE_CODES: Set<String> =
        SUPPORTED_VOD_LANGUAGE_OPTIONS.map { it.code }.toSet()

    @Volatile
    var activePreferredVodLanguage: String = VOD_LANG_AUTO

    fun normalizePreferredVodLanguageCode(rawCode: String?): String {
        val clean = rawCode?.trim()?.uppercase(Locale.US).orEmpty()
        if (clean.isEmpty() || clean == VOD_LANG_AUTO) return VOD_LANG_AUTO
        if (clean in SUPPORTED_VOD_LANGUAGE_CODES) return clean
        val mapped = LANG_CANONICAL_MAP[clean]
        if (mapped != null && mapped in SUPPORTED_VOD_LANGUAGE_CODES) return mapped
        return VOD_LANG_AUTO
    }

    fun resolveEffectivePreferredLanguage(
        preferredCode: String = activePreferredVodLanguage,
        deviceLocale: Locale = Locale.getDefault()
    ): String {
        val normalized = normalizePreferredVodLanguageCode(preferredCode)
        if (normalized != VOD_LANG_AUTO) return normalized
        val deviceIso = deviceLocale.language.trim().uppercase(Locale.US)
        if (deviceIso in SUPPORTED_VOD_LANGUAGE_CODES && deviceIso != VOD_LANG_AUTO) {
            return deviceIso
        }
        return "EN"
    }

    fun vodLanguageDisplayName(code: String): String {
        val normalized = normalizePreferredVodLanguageCode(code)
        return SUPPORTED_VOD_LANGUAGE_OPTIONS.firstOrNull { it.code == normalized }?.displayName
            ?: "English"
    }

    fun effectiveVodLanguageDisplayName(
        preferredCode: String = activePreferredVodLanguage,
        deviceLocale: Locale = Locale.getDefault()
    ): String {
        val effective = resolveEffectivePreferredLanguage(preferredCode, deviceLocale)
        return vodLanguageDisplayName(effective)
    }

    private val PREF_SPANISH_REGEX = Regex("(?i)(?<![A-Za-z])(ES|ESP|SPA|SPANISH|LAT|LATINO|CASTELLANO)(?![A-Za-z])")
    private val PREF_GERMAN_REGEX = Regex("(?i)(?<![A-Za-z])(DE|GER|DEU|GERMAN|DEUTSCH)(?![A-Za-z])")
    private val PREF_ITALIAN_REGEX = Regex("(?i)(?<![A-Za-z])(IT|ITA|ITALIAN|ITALIANO)(?![A-Za-z])")
    private val PREF_TURKISH_REGEX = Regex("(?i)(?<![A-Za-z])(TR|TUR|TURKISH|TURKCE)(?![A-Za-z])")
    private val PREF_PORTUGUESE_REGEX = Regex("(?i)(?<![A-Za-z])(PT|POR|BR|PORTUGUESE|PORTUGUES)(?![A-Za-z])")
    private val PREF_HINDI_REGEX = Regex("(?i)(?<![A-Za-z])(HI|HIN|HINDI|IND|BOLLYWOOD)(?![A-Za-z])")
    private val VERSION_SUBTITLE_MARKER_REGEX = Regex("(?i)(?<![A-Za-z])(SUB|SUBBED|VOSTFR|MULTISUB|MULTI[-\\s]?SUB|SUBTITLE|SUBTITLED)(?![A-Za-z])")

    private fun regexForLanguageCode(code: String): Regex? = when (code.uppercase(Locale.US)) {
        "EN" -> PREF_ENGLISH_REGEX
        "AR" -> PREF_ARABIC_REGEX
        "FR" -> PREF_FRENCH_REGEX
        "ES" -> PREF_SPANISH_REGEX
        "DE" -> PREF_GERMAN_REGEX
        "IT" -> PREF_ITALIAN_REGEX
        "TR" -> PREF_TURKISH_REGEX
        "PT" -> PREF_PORTUGUESE_REGEX
        "HI" -> PREF_HINDI_REGEX
        else -> null
    }

    private fun fullNameForLanguageCode(code: String): String = when (code.uppercase(Locale.US)) {
        "EN" -> "ENGLISH"
        "AR" -> "ARABIC"
        "FR" -> "FRENCH"
        "ES" -> "SPANISH"
        "DE" -> "GERMAN"
        "IT" -> "ITALIAN"
        "TR" -> "TURKISH"
        "PT" -> "PORTUGUESE"
        "HI" -> "HINDI"
        else -> ""
    }

    fun classifyVersionLanguageMatch(
        versionTag: String,
        rawName: String = "",
        preferredLanguageCode: String = activePreferredVodLanguage,
        deviceLocale: Locale = Locale.getDefault()
    ): VodLanguageMatchKind {
        val target = resolveEffectivePreferredLanguage(preferredLanguageCode, deviceLocale)
        val effectiveTag = versionTag.ifBlank { extractVersionTag(rawName) }
        val upperTag = effectiveTag.uppercase(Locale.US)
        val upperRaw = rawName.uppercase(Locale.US)
        val fullName = fullNameForLanguageCode(target)
        val langRegex = regexForLanguageCode(target)

        val tagMatchesTarget = (fullName.isNotEmpty() && upperTag.contains(fullName)) ||
            (target == "FR" && upperTag.contains("VOSTFR")) ||
            (langRegex != null && langRegex.containsMatchIn(upperTag))

        val isSubtitleTag = VERSION_SUBTITLE_MARKER_REGEX.containsMatchIn(upperTag) ||
            (target == "FR" && upperRaw.contains("VOSTFR"))

        if (tagMatchesTarget) {
            return if (isSubtitleTag) VodLanguageMatchKind.SUBTITLE else VodLanguageMatchKind.AUDIO
        }

        if (rawName.isNotBlank()) {
            val extractedFromRaw = extractVersionTagWithCategory(rawName, "").uppercase(Locale.US)
            val rawMatchesTarget = (fullName.isNotEmpty() && extractedFromRaw.contains(fullName)) ||
                (target == "FR" && extractedFromRaw.contains("VOSTFR")) ||
                (langRegex != null && langRegex.containsMatchIn(extractedFromRaw))
            if (rawMatchesTarget) {
                val rawSub = VERSION_SUBTITLE_MARKER_REGEX.containsMatchIn(extractedFromRaw) ||
                    (target == "FR" && upperRaw.contains("VOSTFR"))
                return if (rawSub) VodLanguageMatchKind.SUBTITLE else VodLanguageMatchKind.AUDIO
            }
        }
        return VodLanguageMatchKind.NONE
    }

    fun matchesPreferredLanguage(
        versionTag: String,
        rawName: String = "",
        preferredLanguageCode: String = activePreferredVodLanguage,
        deviceLocale: Locale = Locale.getDefault()
    ): Boolean {
        return classifyVersionLanguageMatch(
            versionTag = versionTag,
            rawName = rawName,
            preferredLanguageCode = preferredLanguageCode,
            deviceLocale = deviceLocale
        ) != VodLanguageMatchKind.NONE
    }

    fun isPlaceholderPerfectRating(ratingNumeric: Double, versionCount: Int): Boolean {
        return ratingNumeric >= 9.95 && versionCount <= 3
    }

    fun computePopularityQualityScore(
        ratingNumeric: Double,
        versionCount: Int,
        releaseYear: Int,
        hasPoster: Boolean,
        isPreferredLang: Boolean,
        globalTmdbScore: Double = 0.0,
        currentYear: Int = Calendar.getInstance().get(Calendar.YEAR)
    ): Double {
        val safeVersions = versionCount.coerceAtLeast(1)
        val sanitizedRating = when {
            isPlaceholderPerfectRating(ratingNumeric, safeVersions) -> 5.4
            ratingNumeric >= 9.8 && safeVersions <= 2 -> 5.6
            ratingNumeric in 4.95..5.05 && safeVersions <= 1 -> 4.9
            ratingNumeric <= 0.0 -> 5.2
            else -> ratingNumeric.coerceIn(1.0, 9.6)
        }
        // ADR-012 / MS-12: Do NOT inflate popularity by duplicate provider versionCount.
        val recencyBonus = when {
            releaseYear >= currentYear - 2 -> 0.85
            releaseYear >= currentYear - 5 -> 0.45
            else -> 0.0
        }
        val posterBonus = if (hasPoster) 0.5 else -2.0
        val langBonus = if (isPreferredLang) 0.65 else 0.0
        val localBayesianScore = sanitizedRating + recencyBonus + posterBonus + langBonus

        val clampedGlobal = globalTmdbScore.coerceIn(0.0, 100.0)
        return if (clampedGlobal > 0.0) {
            (clampedGlobal * 0.65) + localBayesianScore
        } else {
            localBayesianScore
        }
    }

    private fun hasNonLatinScript(text: String): Boolean {
        for (i in 0 until text.length) {
            val ch = text[i]
            if (ch.code > 0x024F && Character.isLetter(ch)) {
                return true
            }
        }
        return false
    }

    private fun isUnmarkedOrQualityOnlyTag(upperTag: String): Boolean {
        val trimmed = upperTag.trim()
        if (trimmed.isEmpty() || trimmed == "STANDARD") return true
        var start = 0
        var hasAnyToken = false
        val len = trimmed.length
        while (start < len) {
            val sep = trimmed.indexOf('•', start)
            val end = if (sep >= 0) sep else len
            val token = trimmed.substring(start, end).trim()
            if (token.isNotEmpty()) {
                hasAnyToken = true
                if (token !in QUALITY_ONLY_TAG_TOKENS) {
                    return false
                }
            }
            if (sep < 0) break
            start = sep + 1
        }
        return hasAnyToken
    }

    fun scoreVersionPreference(
        versionTag: String,
        hasPoster: Boolean,
        containerExt: String,
        ratingNumeric: Double,
        rawName: String = "",
        preferredLanguageCode: String = activePreferredVodLanguage
    ): Int {
        val effectivePref = resolveEffectivePreferredLanguage(preferredLanguageCode)
        val upper = versionTag.uppercase(Locale.US)
        val matchKind = classifyVersionLanguageMatch(
            versionTag = versionTag,
            rawName = rawName,
            preferredLanguageCode = effectivePref
        )
        var score = when (matchKind) {
            VodLanguageMatchKind.AUDIO -> 240
            VodLanguageMatchKind.SUBTITLE -> 185
            VodLanguageMatchKind.NONE -> when {
                effectivePref == "EN" && (upper.contains("ARABIC") || PREF_ARABIC_REGEX.containsMatchIn(upper)) -> 125
                effectivePref == "EN" && (upper.contains("FRENCH") || upper.contains("VOSTFR") || PREF_FRENCH_REGEX.containsMatchIn(upper)) -> 105
                effectivePref != "EN" && (upper.contains("ENGLISH") || PREF_ENGLISH_REGEX.containsMatchIn(upper)) -> 120
                upper.contains("MULTI") -> 95
                isUnmarkedOrQualityOnlyTag(upper) && !hasNonLatinScript(rawName) -> 80
                else -> 30
            }
        }
        // Quality tier: 4K > FHD > HD
        score += when {
            upper.contains("4K") || upper.contains("UHD") || upper.contains("2160P") -> 20
            upper.contains("FHD") || upper.contains("1080P") -> 12
            upper.contains("HD") || upper.contains("720P") -> 6
            else -> 0
        }
        if (hasPoster) {
            score += 15
        }
        val extLower = containerExt.trim().lowercase(Locale.US)
        if (extLower == "mp4" || extLower == "mkv") {
            score += 5
        }
        if (ratingNumeric > 0.0) {
            score += ratingNumeric.toInt().coerceIn(0, 10)
        }
        return score
    }

    fun computeCanonicalGroupKey(
        streamType: String,
        rawName: String,
        tmdbId: String,
        releaseYear: Int,
        streamId: Long,
        posterUrl: String = ""
    ): String {
        return com.example.data.sync.TitleIdentityEngine.computeCanonicalTitleKey(
            streamType = streamType,
            rawName = rawName,
            tmdbId = tmdbId,
            releaseYear = releaseYear,
            streamId = streamId,
            posterUrl = posterUrl
        )
    }

    fun normalizeRatingToTenScale(rawRating10: String, rawRating5: String): Pair<String, Double> {
        val parsed10 = rawRating10.trim().replace(',', '.').toDoubleOrNull()
            ?.takeIf { it > 0.0 && it <= 10.0 }
        val resolved = parsed10 ?: rawRating5.trim().replace(',', '.').toDoubleOrNull()
            ?.takeIf { it > 0.0 && it <= 5.0 }
            ?.let { (it * 2.0).coerceIn(0.0, 10.0) }
        return if (resolved != null && resolved > 0.0) {
            val formatted = String.format(Locale.US, "%.1f", resolved)
            Pair(formatted, formatted.toDoubleOrNull() ?: resolved)
        } else {
            Pair("", 0.0)
        }
    }
}

@Entity(
    tableName = "epg_programs",
    indices = [
        Index(value = ["playlistId", "streamId"]),
        Index(value = ["startEpoch", "endEpoch"])
    ]
)
data class EpgProgramEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val streamId: Long,
    val epgChannelId: String = "",
    val title: String,
    val description: String = "",
    val startEpoch: Long,
    val endEpoch: Long
)

@Entity(tableName = "parental_settings")
data class ParentalSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val pin: String = "0000",
    val isEnabled: Boolean = false,
    val lockedCategoriesJson: String = "[]" // JSON array of category IDs
)

@Entity(
    tableName = "favorite_teams",
    indices = [Index(value = ["teamName"])]
)
data class FavoriteTeamEntity(
    @PrimaryKey val teamId: String,
    val teamName: String,
    val shortName: String = "",
    val badgeUrl: String = "",
    val country: String = "",
    val primaryLeague: String = "",
    val addedTimestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "tournament_preferences"
)
data class TournamentPreferenceEntity(
    @PrimaryKey val tournamentId: String,
    val tournamentName: String,
    val countryOrRegion: String = "",
    val isEnabled: Boolean = true,
    val isPinned: Boolean = false,
    val sortOrder: Int = 0
)

@Entity(tableName = "kickoff_day_snapshots")
data class KickoffDaySnapshotEntity(
    @PrimaryKey val dateKey: String,
    val payloadJson: String,
    val sourceSummary: String,
    val fetchedAtEpochMs: Long,
    val matchCount: Int
)

@Entity(
    tableName = "sync_delta_records",
    indices = [
        Index(value = ["revision"]),
        Index(value = ["domain"])
    ]
)
data class SyncDeltaRecordEntity(
    @PrimaryKey val recordKey: String,
    val domain: String,
    val payloadJson: String,
    val isDeleted: Boolean = false,
    val hlcTimestampMs: Long,
    val hlcCounter: Int = 0,
    val originDeviceId: String,
    val revision: Long
)

@Entity(
    tableName = "playback_progress",
    indices = [Index(value = ["playlistId", "updatedAtMs"])]
)
data class PlaybackProgressEntity(
    @PrimaryKey val progressKey: String,
    val playlistId: Long,
    val streamId: Long,
    val streamType: String,
    val positionMs: Long,
    val durationMs: Long = 0L,
    val updatedAtMs: Long
)

@Entity(
    tableName = "title_user_state",
    primaryKeys = ["playlistId", "streamType", "titleKey", "seasonNumber", "episodeNumber"],
    indices = [
        Index(value = ["playlistId", "streamType", "isFavorite"]),
        Index(value = ["playlistId", "streamType", "watchHistoryTimestamp"])
    ]
)
data class TitleUserStateEntity(
    val playlistId: Long,
    val streamType: String,
    val titleKey: String,
    val seasonNumber: Int = 0,
    val episodeNumber: Int = 0,
    val isFavorite: Boolean = false,
    val lastPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val watchHistoryTimestamp: Long = 0L,
    val lastPlayedStreamId: Long = 0L,
    val updatedAtMs: Long = 0L
)

