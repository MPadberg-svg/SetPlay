package com.example.util

import java.util.Locale

enum class BouquetArchetype {
    SPORTS,
    CINEMA,
    KIDS,
    NEWS,
    CONTINUOUS_24_7,
    REGIONAL
}

data class BouquetVisualIdentity(
    val cleanedTitle: String,
    val archetype: BouquetArchetype,
    val regionBadge: String?,
    val groupKey: String,
    val groupDisplayName: String,
    val subtitlePrefix: String
)

/**
 * Centralized stream & category metadata parser for IPTV catalogs.
 * Extracts authentic language/region tags and resolution badges while cleaning raw provider prefixes
 * (e.g. "ES| Saw X", "[01] AR | BEIN SPORTS 02 FHD HEVC", "FR┃ Dune: Part Two [4K UHD]")
 * for display in the UI without mutating the underlying SQLite `StreamEntity.name`.
 */
object StreamMetadataParser {

    // Known region / language / bouquet codes that may appear before a colon or pipe
    private val KNOWN_REGION_CODES = setOf(
        "AR", "ARA", "ARAB", "ARABE", "ARABIC",
        "EN", "ENG", "ENGLISH", "UK", "US", "USA", "CA",
        "FR", "FRE", "FRA", "FRENCH",
        "ES", "ESP", "SPA", "SPANISH", "LAT", "LATAM",
        "DE", "GER", "DEU", "GERMAN",
        "IT", "ITA", "ITALIAN",
        "PT", "POR", "BR", "BRA", "PORTUGUESE",
        "TR", "TUR", "TURKISH",
        "NL", "NED", "DUTCH",
        "MA", "MAR", "MOR", "MOROCCO",
        "DZ", "ALG", "TN", "TUN", "EG", "EGY", "KSA", "SA", "UAE", "QA", "KW",
        "AF", "AFR", "ALB", "RU", "RUS", "PL", "POL", "GR", "GRE", "RO", "ROM", "IN", "IND",
        "24/7", "VIP", "RAW", "MULTI", "SPORT", "SPORTS"
    )

    // Matches leading decorative Unicode symbols, index/tag brackets, or pipe-enclosed tags like "✦●✦|", "[01]", "(12)", "[VIP]", "┃FR┃", "|AR|"
    private val LEADING_BRACKET_OR_BAR_TAG_REGEX = Regex(
        """^\s*(?:\[[^\]]{1,12}]|\([^\)]{1,12}\)|[|┃¦][A-Za-z0-9/+\-_ ]{2,8}[|┃¦]|[✦●★◆▪►•❖✪|┃¦]+)\s*"""
    )

    private val LEADING_DECORATIVE_SYMBOLS_REGEX = Regex(
        """^\s*[✦●★◆▪►•❖✪|┃¦]+\s*"""
    )

    // Matches leading prefix before a pipe/heavy-bar/dash separator: e.g. "ES|", "AR |", "FR┃", "24/7 |"
    private val LEADING_PIPE_OR_DASH_PREFIX_REGEX = Regex(
        """^\s*([A-Za-z]{2,7}|24/7|VIP|UHD|4K|MULTI)\s*(?:\||┃|¦| - | – | — )\s*""",
        RegexOption.IGNORE_CASE
    )

    // Matches leading known region/country code before a colon: e.g. "AR: ", "MA: ", "KSA: ", "EN: "
    // (Restricted to short uppercase/known codes so movie titles like "Dune: Part Two" are never stripped!)
    private val LEADING_COLON_PREFIX_REGEX = Regex(
        """^\s*([A-Za-z]{2,4})\s*:\s+"""
    )

    // Matches trailing technical brackets like "[4K UHD]", "[HEVC]", "[MP4A-LATM]", "[H265]", "(Server 1)"
    private val TRAILING_TECH_BRACKET_REGEX = Regex(
        """\s*(?:\[[^\]]*(?:4K|UHD|2160P?|FHD|1080[PI]?|HD|720P?|SD|HEVC|H\.?265|H\.?264|AAC|MP4A|RAW|MAX|VIP|MULTI|FPS|SERVER|BACKUP)[^\]]*]|\([^\)]*(?:Server\s*\d+|Backup|HEVC|FHD|HD|4K|UHD)[^\)]*\))\s*$""",
        RegexOption.IGNORE_CASE
    )

    // Matches trailing standalone technical tokens at the end of a title (e.g. "FHD HEVC", "4K UHD", "4K", "FHD", "HD", "HEVC", "H265")
    private val TRAILING_TECH_TOKENS_REGEX = Regex(
        """(?:\s+(?:4K|UHD|2160P?|FHD|1080[PI]?|HD|720P?|HEVC|H\.?265|H\.?264|RAW|50FPS|60FPS))+\s*$""",
        RegexOption.IGNORE_CASE
    )

    private val QUALITY_4K_REGEX = Regex("""\b(?:4K|UHD|2160P?)\b""", RegexOption.IGNORE_CASE)
    private val QUALITY_FHD_REGEX = Regex("""\b(?:FHD|1080[PI]?)\b""", RegexOption.IGNORE_CASE)
    private val QUALITY_HD_REGEX = Regex("""\b(?:HD|720P?)\b""", RegexOption.IGNORE_CASE)

    private val BEIN_BRAND_REGEX = Regex("""\bbein\s+sports?\b""", RegexOption.IGNORE_CASE)

    /**
     * Strips leading country/provider prefixes (e.g., `ES|`, `AR |`, `[01]`, `FR┃`, `┃FR┃`, `✦●✦|`) and trailing
     * technical codec/resolution tags while preserving the clean human-readable title.
     */
    fun cleanDisplayTitle(rawName: String): String {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) return trimmed

        var working = trimmed

        // 1. Repeatedly strip leading decorative symbols, bracketed/bar tags, and pipe/colon prefixes (up to 4 layers)
        repeat(4) {
            var changed = false

            val bracketOrBarMatch = LEADING_BRACKET_OR_BAR_TAG_REGEX.find(working)
            if (bracketOrBarMatch != null) {
                val remainder = working.substring(bracketOrBarMatch.range.last + 1).trim()
                if (remainder.isNotEmpty()) {
                    working = remainder
                    changed = true
                }
            }

            val pipeMatch = LEADING_PIPE_OR_DASH_PREFIX_REGEX.find(working)
            if (pipeMatch != null) {
                val remainder = working.substring(pipeMatch.range.last + 1).trim()
                if (remainder.isNotEmpty()) {
                    working = remainder
                    changed = true
                }
            }

            val colonMatch = LEADING_COLON_PREFIX_REGEX.find(working)
            if (colonMatch != null) {
                val codeCandidate = colonMatch.groupValues[1].uppercase()
                if (codeCandidate in KNOWN_REGION_CODES) {
                    val remainder = working.substring(colonMatch.range.last + 1).trim()
                    if (remainder.isNotEmpty()) {
                        working = remainder
                        changed = true
                    }
                }
            }

            if (!changed) return@repeat
        }

        // 2. Strip trailing technical brackets like "[MP4A-LATM]", "[4K UHD]", "(Server 1)"
        repeat(2) {
            val next = TRAILING_TECH_BRACKET_REGEX.replaceFirst(working, "").trim()
            if (next.isNotEmpty() && next != working) {
                working = next
            }
        }

        // 3. Strip trailing technical resolution/codec tokens like "FHD HEVC", "4K", "HD"
        val withoutTechTokens = TRAILING_TECH_TOKENS_REGEX.replaceFirst(working, "").trim()
        if (withoutTechTokens.isNotEmpty()) {
            working = withoutTechTokens
        }

        // 4. Normalize "BEIN SPORTS" casing to "beIN Sports" for luxury broadcast polish
        if (BEIN_BRAND_REGEX.containsMatchIn(working)) {
            working = BEIN_BRAND_REGEX.replace(working) { m ->
                val text = m.value.lowercase()
                if (text.endsWith("s")) "beIN Sports" else "beIN Sport"
            }
        }

        return working.ifBlank { trimmed }
    }

    /**
     * Compacts verbose live football broadcaster labels for match cards and capsules:
     * - Strips leading decorative symbols and country/region tags via [cleanDisplayTitle]
     * - Strips trailing bracketed or parenthesized fixture descriptions (e.g. `[LaLiga: Malaga vs. Racing Santander...]`)
     * - Appends ` • $region` when a regional prefix is present (e.g. `"CA| TSN+ 002 [LaLiga: ...]"` -> `"TSN+ 002 • CA"`).
     * - Truncates cleanly at 24 characters with `…` if still overly long.
     */
    fun compactBroadcastChannelLabel(rawLabel: String): String {
        val regionTag = extractRegionOrLangBadge(rawLabel)
        val withoutFixtureSuffix = rawLabel
            .replace(Regex("""\s*\[[^\]]*vs\.?[^\]]*].*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*\[[^\]]*:[^\]]*].*$"""), "")
            .replace(Regex("""\s*\([^\)]*vs\.?[^\)]*\).*$""", RegexOption.IGNORE_CASE), "")
            .trim()
        val base = cleanDisplayTitle(withoutFixtureSuffix.ifBlank { rawLabel })
        val withRegion = if (!regionTag.isNullOrBlank() &&
            !base.endsWith("• $regionTag", ignoreCase = true) &&
            !base.equals(regionTag, ignoreCase = true)
        ) {
            "$base • $regionTag"
        } else {
            base
        }
        return if (withRegion.length > 24) {
            withRegion.take(23).trimEnd() + "…"
        } else {
            withRegion
        }
    }

    /**
     * Formats verbose raw series episode titles (e.g. `"FR| Breaking Bad - S01E01 - Pilot"`)
     * into a clean, canonical episode header (`"S1 • E01 — Pilot"`).
     */
    fun formatCleanEpisodeTitle(
        rawEpisodeTitle: String,
        seasonNumber: Int,
        episodeNumber: Int
    ): String {
        val prefix = "S$seasonNumber • E${String.format(java.util.Locale.US, "%02d", episodeNumber)}"
        val cleaned = cleanDisplayTitle(rawEpisodeTitle)
        if (cleaned.isBlank()) return prefix

        // Strip leading show title + SxxExx / Episode xx markers
        val withoutShowAndSeasonEp = cleaned
            .replace(
                Regex("""^.*?\bS0*\d+\s*[•\-_.]?\s*E0*\d+\b\s*(?:[-–—:|•]+\s*)?""", RegexOption.IGNORE_CASE),
                ""
            )
            .replace(
                Regex("""^.*?\b(?:Season\s+0*\d+\s*)?Episode\s+0*\d+\b\s*(?:[-–—:|•]+\s*)?""", RegexOption.IGNORE_CASE),
                ""
            )
            .replace(
                Regex("""^\s*E0*\d+\b\s*(?:[-–—:|•]+\s*)?""", RegexOption.IGNORE_CASE),
                ""
            )
            .trim()

        val subtitle = withoutShowAndSeasonEp.trim('-', '–', '—', ':', '|', '•', ' ')
        val isRedundantNumberOnly = subtitle.isBlank() ||
            subtitle.equals("Episode $episodeNumber", ignoreCase = true) ||
            subtitle.equals("Ep $episodeNumber", ignoreCase = true) ||
            subtitle.matches(Regex("""^S0*\d+\s*E0*\d+$""", RegexOption.IGNORE_CASE))

        return if (isRedundantNumberOnly) {
            prefix
        } else {
            "$prefix — $subtitle"
        }
    }

    /**
     * Extracts the region, language, or bouquet code prefix from a raw stream or category name
     * (e.g. `"ES"`, `"AR"`, `"FR"`, `"EN"`, `"MA"`, `"ALB"`, `"AF"`, `"24/7"`), or `null` if none is present.
     */
    fun extractRegionOrLangBadge(rawName: String): String? {
        var working = rawName.trim()
        if (working.isEmpty()) return null

        repeat(4) {
            // 0. Strip any leading decorative Unicode symbols like "✦●✦|" before inspecting tags
            val decoMatch = LEADING_DECORATIVE_SYMBOLS_REGEX.find(working)
            if (decoMatch != null) {
                val remainder = working.substring(decoMatch.range.last + 1).trim()
                if (remainder.isNotEmpty() && remainder != working) {
                    working = remainder
                }
            }

            // 1. Check leading bracket "[AF]" or "[01]"
            val bracketMatch = Regex("""^\s*\[([^\]]{1,10})]\s*""").find(working)
            if (bracketMatch != null) {
                val inside = bracketMatch.groupValues[1].trim().uppercase()
                if (inside.any { it.isLetter() } && inside !in setOf("HEVC", "H265", "H264", "FHD", "UHD", "4K", "HD", "VIP")) {
                    return normalizeRegionCode(inside)
                }
                working = working.substring(bracketMatch.range.last + 1).trim()
                return@repeat
            }

            // 2. Check leading bar-enclosed tag "┃FR┃" or "|AR|"
            val barMatch = Regex("""^\s*[|┃¦]([A-Za-z0-9/+\-_ ]{2,8})[|┃¦]\s*""").find(working)
            if (barMatch != null) {
                val inside = barMatch.groupValues[1].trim().uppercase()
                if (inside.any { it.isLetter() } && inside !in setOf("HEVC", "H265", "H264", "FHD", "UHD", "4K", "HD", "VIP")) {
                    return normalizeRegionCode(inside)
                }
                working = working.substring(barMatch.range.last + 1).trim()
                return@repeat
            }

            // 3. Check leading pipe/dash prefix "ES|", "AR |", "FR┃", "24/7 |"
            val pipeMatch = LEADING_PIPE_OR_DASH_PREFIX_REGEX.find(working)
            if (pipeMatch != null) {
                val candidate = pipeMatch.groupValues[1].trim().uppercase()
                if (candidate == "VIP") {
                    working = working.substring(pipeMatch.range.last + 1).trim()
                    return@repeat
                }
                if (candidate.isNotEmpty() && !candidate.all { it.isDigit() } &&
                    candidate !in setOf("HEVC", "H265", "H264", "FHD", "UHD", "4K", "HD")
                ) {
                    return normalizeRegionCode(candidate)
                }
            }

            // 4. Check leading colon prefix "AR: ", "MA: ", "KSA: "
            val colonMatch = LEADING_COLON_PREFIX_REGEX.find(working)
            if (colonMatch != null) {
                val candidate = colonMatch.groupValues[1].trim().uppercase()
                if (candidate in KNOWN_REGION_CODES && candidate != "VIP") {
                    return normalizeRegionCode(candidate)
                }
            }
        }

        return null
    }

    private fun normalizeRegionCode(rawCode: String): String {
        return when (rawCode.uppercase()) {
            "ARABE", "ARABIC", "ARA", "ARAB" -> "AR"
            "ENG", "ENGLISH" -> "EN"
            "FRE", "FRA", "FRENCH" -> "FR"
            "SPA", "ESP", "SPANISH" -> "ES"
            "GER", "GERMAN", "DEU" -> "DE"
            "ITA", "ITALIAN" -> "IT"
            "POR", "PORTUGUESE" -> "PT"
            "TUR", "TURKISH" -> "TR"
            "MOR", "MAR", "MOROCCO" -> "MA"
            else -> rawCode.uppercase()
        }
    }

    /**
     * Extracts an authentic resolution badge from the stream title:
     * - `"4K UHD"` only if the name contains `4K`, `UHD`, or `2160`
     * - `"1080p FHD"` if the name contains `FHD` or `1080`
     * - `"HD"` if the name contains `HD` or `720`
     * - `null` otherwise (never fabricates a resolution badge when none is in the title).
     */
    fun extractQualityBadge(rawName: String): String? {
        if (rawName.isBlank()) return null
        return when {
            QUALITY_4K_REGEX.containsMatchIn(rawName) -> "4K UHD"
            QUALITY_FHD_REGEX.containsMatchIn(rawName) -> "1080p FHD"
            QUALITY_HD_REGEX.containsMatchIn(rawName) -> "HD"
            else -> null
        }
    }

    /**
     * Extracts the language or region prefix tag (`"AR"`, `"FR"`, `"EN"`, `"ES"`, `"MA"`, `"TR"`, etc.)
     * when present in [rawName], or `null` if none is present.
     */
    fun extractLanguageBadge(rawName: String): String? = extractRegionOrLangBadge(rawName)

    /**
     * Short compact version of the quality badge for tight poster corners (`"4K"`, `"FHD"`, `"HD"`).
     */
    fun extractCompactQualityBadge(rawName: String): String? {
        return when (extractQualityBadge(rawName)) {
            "4K UHD" -> "4K"
            "1080p FHD" -> "FHD"
            "HD" -> "HD"
            else -> null
        }
    }

    // -------------------------------------------------------------------------
    // PH-18 Phase 1: Bouquet Identity, Separator Hygiene & Multi-Source Helpers
    // -------------------------------------------------------------------------

    private val BOUQUET_JUNK_EDGE_CHARS = charArrayOf(
        ' ', '\t', '\n', '\r', '/', '\\', '|', '┃', '¦', ':', '-', '–', '—',
        '✦', '•', '●', '★', '◆', '▪', '►', '❖', '✪'
    )

    private val BOUQUET_STRIPPABLE_REGION_CODES = setOf(
        "AR", "ARA", "ARAB", "ARABE", "ARABIC",
        "EN", "ENG", "ENGLISH", "UK", "US", "USA", "CA",
        "FR", "FRE", "FRA", "FRENCH",
        "ES", "ESP", "SPA", "SPANISH", "LAT", "LATAM",
        "DE", "GER", "DEU", "GERMAN",
        "IT", "ITA", "ITALIAN",
        "PT", "POR", "BR", "BRA", "PORTUGUESE",
        "TR", "TUR", "TURKISH",
        "NL", "NED", "DUTCH",
        "MA", "MAR", "MOR", "MOROCCO",
        "DZ", "ALG", "TN", "TUN", "EG", "EGY", "KSA", "SA", "UAE", "QA", "KW",
        "AF", "AFR", "ALB", "RU", "RUS", "PL", "POL", "GR", "GRE", "RO", "ROM", "IN", "IND"
    )

    private val BOUQUET_LEADING_PREFIX_REGEX = Regex(
        """^([A-Za-z]{2,7})(?:(\s*(?:\||┃|¦|:|-|–|—)\s*)|(\s+))(.+)$"""
    )

    private val BOUQUET_SPORTS_REGEX = Regex(
        """\b(sport|sports|bein|ssc|dazn|espn|ppv|football|soccer|ufc|nba|nfl|f1|moto|boxing|match|arena|eleven|eurosport|sky\s*sport|canal\+?\s*sport)\b""",
        RegexOption.IGNORE_CASE
    )
    private val BOUQUET_SPORTS_EXCLUSION_REGEX = Regex(
        """\b(entertainment|movies|series)\b""",
        RegexOption.IGNORE_CASE
    )
    private val BOUQUET_KIDS_REGEX = Regex(
        """\b(kids|kid|disney|cartoon|nick|nickelodeon|jeunesse|enfants|anime|junior|baby|boomerang|teletoon)\b""",
        RegexOption.IGNORE_CASE
    )
    private val BOUQUET_CINEMA_REGEX = Regex(
        """\b(cinema|cinéma|movies|movie|film|films|hbo|box\s*office|osn\s*movies|action|drama|comedy|thriller|horror|cine)\b""",
        RegexOption.IGNORE_CASE
    )
    private val BOUQUET_NEWS_REGEX = Regex(
        """\b(news|info|infos|doc|docs|documentary|discovery|nat\s*geo|national\s*geographic|history|science|aljazeera|bbc\s*news|cnn|france\s*24)\b""",
        RegexOption.IGNORE_CASE
    )

    private val PROVIDER_SEPARATOR_CLUSTER_REGEX = Regex(
        """(?:✦\s*[•●★◆▪►❖✪\-]\s*✦|✦•✦|✦●✦|•••|\*\*\*|===|---|###|♦♦|★★|~~~|▬▬▬)"""
    )
    private val PROVIDER_SEPARATOR_SYMMETRIC_WRAP_REGEX = Regex(
        """^\s*(?:✦.*✦|★.*★|♦.*♦|===.*===|###.*###|\*\*\*.*\*\*\*|---.*---)\s*$"""
    )

    private val REDUNDANT_BOUQUET_PREFIX_REGEX = Regex(
        """^\s*([^|:┃¦\-–—]{2,28}?)\s*(?:(?:\||┃|¦|:)\s*|\s*[-–—]\s+)(.+)$"""
    )

    private val FEED_GROUPING_C_PLUS_REGEX = Regex("""(?<![a-z0-9])c\+""")
    private val FEED_GROUPING_SPORTS_WORD_REGEX = Regex("""\bsports\b""")
    private val FEED_GROUPING_TECH_NOISE_REGEX = Regex(
        """\b(?:4k|uhd|2160p?|fhd|1080[pi]?|hd|720p?|sd|hevc|h\.?265|h\.?264|aac|mp4a|latm|raw|vip|multi|50fps|60fps|server\s*\d+|backup|bk|feed\s*\d+)\b""",
        RegexOption.IGNORE_CASE
    )
    private val FEED_GROUPING_LEADING_ZEROS_REGEX = Regex("""\b0+(\d+)\b""")
    private val FEED_GROUPING_NON_ALNUM_REGEX = Regex("""[^\p{L}\p{N}]+""")
    private val MULTI_SOURCE_GENERIC_SECOND_TOKENS = setOf("sport", "tv", "channel")

    /**
     * Cleans raw Xtream/M3U bouquet names by trimming provider junk edge characters and stripping a single
     * leading region/country code prefix while preserving meaningful tier suffixes (`FHD`, `4K`, `UHD`,
     * `PREMIUM`, `HEVC`, `VIP`, `ENTERTAINMENT`). Never returns blank unless [rawCategoryName] is blank.
     */
    fun cleanBouquetTitle(rawCategoryName: String): String {
        val trimmed = rawCategoryName.trim()
        if (trimmed.isEmpty()) return ""

        var working = trimmed.trim(*BOUQUET_JUNK_EDGE_CHARS).trim()
        if (working.isEmpty()) return trimmed

        val prefixMatch = BOUQUET_LEADING_PREFIX_REGEX.find(working)
        if (prefixMatch != null) {
            val code = prefixMatch.groupValues[1]
            val codeUpper = code.uppercase(Locale.ROOT)
            val hasDelimiter = prefixMatch.groupValues[2].isNotEmpty()
            val remainder = prefixMatch.groupValues[4].trim(*BOUQUET_JUNK_EDGE_CHARS).trim()
            val canStrip = codeUpper in BOUQUET_STRIPPABLE_REGION_CODES &&
                (hasDelimiter || code == codeUpper || codeUpper !in setOf("IN", "IT"))
            if (canStrip && remainder.isNotEmpty()) {
                working = remainder
            }
        }

        return working.trim(*BOUQUET_JUNK_EDGE_CHARS).trim().ifBlank { trimmed }
    }

    private fun extractSpaceSeparatedBouquetRegion(rawCategoryName: String): String? {
        val working = rawCategoryName.trim().trim(*BOUQUET_JUNK_EDGE_CHARS).trim()
        if (working.isEmpty()) return null
        val prefixMatch = BOUQUET_LEADING_PREFIX_REGEX.find(working) ?: return null
        val code = prefixMatch.groupValues[1]
        val codeUpper = code.uppercase(Locale.ROOT)
        val hasDelimiter = prefixMatch.groupValues[2].isNotEmpty()
        if (codeUpper in BOUQUET_STRIPPABLE_REGION_CODES &&
            (hasDelimiter || code == codeUpper || codeUpper !in setOf("IN", "IT"))
        ) {
            return normalizeRegionCode(codeUpper)
        }
        return null
    }

    /**
     * Deterministically classifies a Live TV bouquet into visual identity metadata (cleaned title,
     * thematic archetype, region badge, collapsible group cluster, and subtitle prefix).
     */
    fun classifyBouquetIdentity(rawCategoryName: String): BouquetVisualIdentity {
        val cleanedTitle = cleanBouquetTitle(rawCategoryName)
        val is247 = rawCategoryName.contains("24/7", ignoreCase = true) ||
            rawCategoryName.contains("24-7", ignoreCase = true)

        val extractedRegion = extractRegionOrLangBadge(rawCategoryName)
            ?: extractSpaceSeparatedBouquetRegion(rawCategoryName)
        val regionBadge = if (is247 || extractedRegion == "24/7") null else extractedRegion

        val archetype = when {
            is247 -> BouquetArchetype.CONTINUOUS_24_7
            BOUQUET_SPORTS_REGEX.containsMatchIn(rawCategoryName) &&
                !BOUQUET_SPORTS_EXCLUSION_REGEX.containsMatchIn(rawCategoryName) -> BouquetArchetype.SPORTS
            BOUQUET_KIDS_REGEX.containsMatchIn(rawCategoryName) -> BouquetArchetype.KIDS
            BOUQUET_CINEMA_REGEX.containsMatchIn(rawCategoryName) -> BouquetArchetype.CINEMA
            BOUQUET_NEWS_REGEX.containsMatchIn(rawCategoryName) -> BouquetArchetype.NEWS
            else -> BouquetArchetype.REGIONAL
        }

        val (groupKey, groupDisplayName) = when {
            is247 || extractedRegion == "24/7" -> "24_7" to "24/7 Channels"
            regionBadge in setOf("AR", "MA", "DZ", "TN", "EG", "KSA", "SA", "UAE", "QA", "KW") ->
                "mena" to "Arabic & MENA"
            regionBadge in setOf("AF", "AFR") -> "africa" to "Africa"
            regionBadge == "FR" -> "france" to "France"
            regionBadge == "UK" -> "uk" to "United Kingdom"
            regionBadge in setOf("US", "USA", "CA") -> "north_america" to "North America"
            regionBadge in setOf("ES", "LAT", "LATAM") -> "spanish" to "Spain & Latin America"
            regionBadge in setOf("DE", "IT", "PT", "BR", "NL", "TR", "PL", "RO", "GR", "RU", "ALB") ->
                "europe_intl" to "Europe & International"
            archetype == BouquetArchetype.SPORTS -> "sports" to "Sports"
            else -> "general" to "International & General"
        }

        val subtitlePrefix = when (archetype) {
            BouquetArchetype.SPORTS -> "Sports"
            BouquetArchetype.CINEMA -> "Cinema"
            BouquetArchetype.KIDS -> "Kids & Family"
            BouquetArchetype.NEWS -> "News & Docs"
            BouquetArchetype.CONTINUOUS_24_7 -> "24/7 Stream"
            BouquetArchetype.REGIONAL -> if (groupKey in setOf(
                    "mena", "africa", "france", "uk", "north_america", "spanish", "europe_intl"
                )
            ) {
                groupDisplayName
            } else {
                "Live Bouquet"
            }
        }

        return BouquetVisualIdentity(
            cleanedTitle = cleanedTitle,
            archetype = archetype,
            regionBadge = regionBadge,
            groupKey = groupKey,
            groupDisplayName = groupDisplayName,
            subtitlePrefix = subtitlePrefix
        )
    }

    /**
     * Detects non-playable Xtream provider divider/header rows decorated with repeating separator clusters
     * or symmetrical symbol wrappers (e.g. `"ETHIOPIA ✦•✦"`, `"beIN Sports FHD |✦•✦"`, `"=== SPORTS ==="`).
     */
    fun isProviderSeparatorRow(rawName: String): Boolean {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) return false
        return PROVIDER_SEPARATOR_CLUSTER_REGEX.containsMatchIn(trimmed) ||
            PROVIDER_SEPARATOR_SYMMETRIC_WRAP_REGEX.matches(trimmed)
    }

    /**
     * Explicit semantic helper for leading-row bouquet header separators inside a channel list.
     */
    fun isLeadingBouquetHeaderSeparator(rawName: String, bouquetName: String): Boolean =
        isProviderSeparatorRow(rawName)

    /**
     * Strips a redundant leading `<PREFIX>|`, `<PREFIX>:`, or `<PREFIX> - ` prefix from [channelName]
     * when `<PREFIX>` is already represented inside [bouquetName] (e.g. `"ETHIOPIA| AMHARA"` inside
     * `"AF | ETHIOPIA"` -> `"AMHARA"`). Never returns blank; falls back to `cleanDisplayTitle(channelName)`.
     */
    fun stripRedundantBouquetPrefix(channelName: String, bouquetName: String): String {
        val cleanedChannel = cleanDisplayTitle(channelName)
        if (cleanedChannel.isBlank() || bouquetName.isBlank()) return cleanedChannel

        val match = REDUNDANT_BOUQUET_PREFIX_REGEX.find(cleanedChannel) ?: return cleanedChannel
        val prefix = match.groupValues[1].trim()
        val remainder = match.groupValues[2].trim()
        if (prefix.length < 2 || remainder.isBlank() || !remainder.any { it.isLetter() }) {
            return cleanedChannel
        }

        val cleanedBouquet = cleanBouquetTitle(bouquetName)
        val matchesBouquet = cleanedBouquet.contains(prefix, ignoreCase = true) ||
            bouquetName.contains(prefix, ignoreCase = true)
        return if (matchesBouquet) remainder else cleanedChannel
    }

    /**
     * Normalizes a live channel name into a canonical identity key for cross-bouquet multi-source grouping.
     * Strips quality/codec/server/backup suffixes, normalizes `c+` -> `canal+` and `sports` -> `sport`,
     * removes leading zeros on channel numbers, and preserves distinct numbers & sub-brands.
     */
    fun normalizeChannelIdentityForFeedGrouping(rawName: String): String {
        val cleaned = cleanDisplayTitle(rawName).lowercase(Locale.ROOT)
        if (cleaned.isBlank()) return ""

        var working = cleaned
        working = FEED_GROUPING_C_PLUS_REGEX.replace(working, "canal+")
        working = FEED_GROUPING_SPORTS_WORD_REGEX.replace(working, "sport")
        working = FEED_GROUPING_TECH_NOISE_REGEX.replace(working, " ")
        working = FEED_GROUPING_NON_ALNUM_REGEX.replace(working, " ")
        working = FEED_GROUPING_SPORTS_WORD_REGEX.replace(working, "sport")
        working = FEED_GROUPING_LEADING_ZEROS_REGEX.replace(working) { it.groupValues[1] }
        return working.trim().replace(Regex("""\s+"""), " ")
    }

    /**
     * Extracts `(primaryToken, secondaryToken)` from [rawName] to drive two-token SQLite multi-source lookup.
     */
    fun extractMultiSourceSearchTokens(rawName: String): Pair<String, String?> {
        val normalized = normalizeChannelIdentityForFeedGrouping(rawName)
        if (normalized.isBlank()) return "" to null

        val tokens = normalized.split(' ').filter { it.isNotBlank() }
        if (tokens.isEmpty()) return "" to null

        val primaryToken = tokens.first()
        val remaining = tokens.drop(1)
        val numericToken = remaining.firstOrNull { token -> token.all { it.isDigit() } }
        val secondaryToken = when {
            numericToken != null -> numericToken
            remaining.size >= 2 && remaining[0] in MULTI_SOURCE_GENERIC_SECOND_TOKENS && remaining[1].length >= 3 ->
                remaining[1]
            remaining.isNotEmpty() && remaining[0].length >= 3 -> remaining[0]
            else -> null
        }
        return primaryToken to secondaryToken
    }

    /**
     * Canonical regional broadcast market identity for multi-source channel partitioning (PH-21).
     * Prevents cross-regional broadcast feeds (e.g. Arabic/MENA vs Turkey vs France vs Singapore)
     * from mixing in primary source lists while preserving every distinct IPTV stream.
     */
    enum class ChannelRegionKey(val shortLabel: String) {
        AR_MENA("AR"),
        TR("TR"),
        FR("FR"),
        US("US"),
        UK("UK"),
        CA("CA"),
        ES("ES"),
        DE("DE"),
        IT("IT"),
        PT("PT"),
        BR("BR"),
        NL("NL"),
        AU("AU"),
        SG("SG"),
        PH("PH"),
        MY("MY"),
        TH("TH"),
        ID("ID"),
        AF("AF"),
        LATAM("LATAM"),
        UNKNOWN("")
    }

    private val REGION_KW_TR_REGEX = Regex("""\b(TURK\w*|TURKEY|TURKIYE|TR\s+SPORTS?)\b""", RegexOption.IGNORE_CASE)
    private val REGION_KW_FR_REGEX = Regex("""\b(FRANCE|FRENCH|FRANCAIS|FRANÇAIS)\b""", RegexOption.IGNORE_CASE)
    private val REGION_KW_SG_REGEX = Regex("""\bSINGAPORE\b|(?:^|[\s|┃¦:/\-])SG(?:\s|$|[|┃¦:/\-])""", RegexOption.IGNORE_CASE)
    private val REGION_KW_AU_REGEX = Regex("""\b(AUSTRALIA|AUSSIE)\b""", RegexOption.IGNORE_CASE)
    private val REGION_KW_PH_REGEX = Regex("""\bPHILIPPINES?\b""", RegexOption.IGNORE_CASE)
    private val REGION_KW_MY_REGEX = Regex("""\bMALAYSIA\b""", RegexOption.IGNORE_CASE)
    private val REGION_KW_TH_REGEX = Regex("""\bTHAILAND\b""", RegexOption.IGNORE_CASE)
    private val REGION_KW_ID_REGEX = Regex("""\bINDONESIA\b""", RegexOption.IGNORE_CASE)
    private val REGION_KW_AR_REGEX = Regex(
        """\b(ARAB\w*|ARABE|MENA|TOD|KSA|SAUDI|QATAR|UAE|EGYPT|MAROC|MOROCCO|ALGERIA|TUNISIA)\b""",
        RegexOption.IGNORE_CASE
    )
    private val REGION_KW_AR_BEIN_REGEX = Regex(
        """\bBEIN[\s\-]+SPORTS?\s+(?:PREMIUM|FHD)\b""",
        RegexOption.IGNORE_CASE
    )
    private val REGION_KW_US_REGEX = Regex("""\b(USA|UNITED STATES|AMERICAN)\b""", RegexOption.IGNORE_CASE)
    private val REGION_KW_UK_REGEX = Regex("""\b(UNITED KINGDOM|BRITISH)\b""", RegexOption.IGNORE_CASE)
    private val REGION_KW_CA_REGEX = Regex("""\b(CANADA|CANADIAN)\b""", RegexOption.IGNORE_CASE)
    private val REGION_KW_ES_REGEX = Regex("""\b(SPAIN|ESPANA|ESPAÑA|SPANISH)\b""", RegexOption.IGNORE_CASE)
    private val REGION_KW_DE_REGEX = Regex("""\b(GERMANY|DEUTSCH|GERMAN)\b""", RegexOption.IGNORE_CASE)
    private val REGION_KW_IT_REGEX = Regex("""\b(ITALY|ITALIA|ITALIAN)\b""", RegexOption.IGNORE_CASE)
    private val REGION_KW_PT_REGEX = Regex("""\b(PORTUGAL|PORTUGUESE)\b""", RegexOption.IGNORE_CASE)
    private val REGION_KW_BR_REGEX = Regex("""\b(BRAZIL|BRASIL|BRAZILIAN)\b""", RegexOption.IGNORE_CASE)
    private val REGION_KW_NL_REGEX = Regex("""\b(NETHERLANDS|HOLLAND|DUTCH)\b""", RegexOption.IGNORE_CASE)
    private val REGION_KW_AF_REGEX = Regex("""\b(AFRICA|AFRIQUE|AFRICAN)\b""", RegexOption.IGNORE_CASE)
    private val REGION_KW_LATAM_REGEX = Regex("""\b(LATAM|LATINO|LATIN AMERICA)\b""", RegexOption.IGNORE_CASE)

    private val CHANNEL_MENA_MARKER_REGEX = Regex(
        """\(\s*TOD\s*\)|\bTOD\b|\bMENA\b""",
        RegexOption.IGNORE_CASE
    )

    private val REGION_LEADING_DELIMITED_REGEX = Regex(
        """^\s*(?:[✦●★◆▪►•❖✪]+\s*)*(?:(?:\[|\(|\||┃|¦)\s*([A-Za-z0-9/]{2,6})\s*(?:\]|\)|\||┃|¦)|([A-Za-z0-9/]{2,6})\s*(?:\||┃|¦|:| - | – | — ))"""
    )
    private val REGION_LEADING_SPACE_REGEX = Regex(
        """^\s*(?:[✦●★◆▪►•❖✪]+\s*)*([A-Za-z0-9/]{2,6})\s+"""
    )

    private val GENERIC_CONTINENT_OR_TIER_PREFIXES = setOf("EU", "AS", "ASIA", "INT", "VIP", "24/7")

    private fun mapRegionCodeToKey(code: String): ChannelRegionKey? {
        val upper = code.trim().uppercase(Locale.ROOT)
        if (upper in GENERIC_CONTINENT_OR_TIER_PREFIXES) return null
        return when (upper) {
            "AR", "MA", "DZ", "TN", "EG", "KSA", "SA", "QA", "AE", "KW" -> ChannelRegionKey.AR_MENA
            "TR" -> ChannelRegionKey.TR
            "FR" -> ChannelRegionKey.FR
            "US", "USA" -> ChannelRegionKey.US
            "UK", "GB" -> ChannelRegionKey.UK
            "CA" -> ChannelRegionKey.CA
            "ES" -> ChannelRegionKey.ES
            "DE" -> ChannelRegionKey.DE
            "IT" -> ChannelRegionKey.IT
            "PT" -> ChannelRegionKey.PT
            "BR" -> ChannelRegionKey.BR
            "NL" -> ChannelRegionKey.NL
            "AU" -> ChannelRegionKey.AU
            "SG" -> ChannelRegionKey.SG
            "PH" -> ChannelRegionKey.PH
            "MY" -> ChannelRegionKey.MY
            "TH" -> ChannelRegionKey.TH
            "ID" -> ChannelRegionKey.ID
            "AF", "AFR" -> ChannelRegionKey.AF
            "LAT", "LATAM" -> ChannelRegionKey.LATAM
            else -> null
        }
    }

    private fun extractLeadingRegionKey(raw: String): ChannelRegionKey? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        val delimitedMatch = REGION_LEADING_DELIMITED_REGEX.find(trimmed)
        if (delimitedMatch != null) {
            val token = delimitedMatch.groupValues[1].ifBlank { delimitedMatch.groupValues[2] }
            mapRegionCodeToKey(token)?.let { return it }
        }

        val spaceMatch = REGION_LEADING_SPACE_REGEX.find(trimmed)
        if (spaceMatch != null) {
            val token = spaceMatch.groupValues[1]
            // For space-separated prefixes without an explicit delimiter, require uppercase to avoid
            // false positives on normal words (e.g. "It", "My", "Us").
            if (token == token.uppercase(Locale.ROOT)) {
                mapRegionCodeToKey(token)?.let { return it }
            }
        }
        return null
    }

    private fun containsArabicScript(text: String): Boolean =
        text.any { ch -> ch in '\u0600'..'\u06FF' }

    /**
     * Deterministically resolves the regional broadcast identity for a live channel using:
     * 1) Specific country/language keywords in [rawBouquetName] (handling compound prefixes like `EU | TURK SPOR`, `AS | SINGAPORE`),
     * 2) Leading region prefix in [rawBouquetName], then leading prefix or MENA markers in [rawChannelName],
     * 3) EPG channel ID TLD suffix in [epgChannelId],
     * 4) Otherwise [ChannelRegionKey.UNKNOWN].
     */
    fun resolveChannelRegionKey(
        rawChannelName: String,
        rawBouquetName: String = "",
        epgChannelId: String = ""
    ): ChannelRegionKey {
        // 1. Specific country/language keywords in rawBouquetName FIRST
        val bouquet = rawBouquetName.trim()
        if (bouquet.isNotEmpty()) {
            when {
                REGION_KW_TR_REGEX.containsMatchIn(bouquet) -> return ChannelRegionKey.TR
                REGION_KW_FR_REGEX.containsMatchIn(bouquet) -> return ChannelRegionKey.FR
                REGION_KW_SG_REGEX.containsMatchIn(bouquet) -> return ChannelRegionKey.SG
                REGION_KW_AU_REGEX.containsMatchIn(bouquet) -> return ChannelRegionKey.AU
                REGION_KW_PH_REGEX.containsMatchIn(bouquet) -> return ChannelRegionKey.PH
                REGION_KW_MY_REGEX.containsMatchIn(bouquet) -> return ChannelRegionKey.MY
                REGION_KW_TH_REGEX.containsMatchIn(bouquet) -> return ChannelRegionKey.TH
                REGION_KW_ID_REGEX.containsMatchIn(bouquet) -> return ChannelRegionKey.ID
                REGION_KW_AR_REGEX.containsMatchIn(bouquet) ||
                    containsArabicScript(bouquet) ||
                    (
                        REGION_KW_AR_BEIN_REGEX.containsMatchIn(bouquet) &&
                            extractLeadingRegionKey(bouquet).let { it == null || it == ChannelRegionKey.AR_MENA }
                        ) -> return ChannelRegionKey.AR_MENA
                REGION_KW_US_REGEX.containsMatchIn(bouquet) -> return ChannelRegionKey.US
                REGION_KW_UK_REGEX.containsMatchIn(bouquet) -> return ChannelRegionKey.UK
                REGION_KW_CA_REGEX.containsMatchIn(bouquet) -> return ChannelRegionKey.CA
                REGION_KW_ES_REGEX.containsMatchIn(bouquet) -> return ChannelRegionKey.ES
                REGION_KW_DE_REGEX.containsMatchIn(bouquet) -> return ChannelRegionKey.DE
                REGION_KW_IT_REGEX.containsMatchIn(bouquet) -> return ChannelRegionKey.IT
                REGION_KW_PT_REGEX.containsMatchIn(bouquet) -> return ChannelRegionKey.PT
                REGION_KW_BR_REGEX.containsMatchIn(bouquet) -> return ChannelRegionKey.BR
                REGION_KW_NL_REGEX.containsMatchIn(bouquet) -> return ChannelRegionKey.NL
                REGION_KW_AF_REGEX.containsMatchIn(bouquet) -> return ChannelRegionKey.AF
                REGION_KW_LATAM_REGEX.containsMatchIn(bouquet) -> return ChannelRegionKey.LATAM
            }
        }

        // 2. Leading region prefix in rawBouquetName, then leading prefix or MENA markers in rawChannelName
        extractLeadingRegionKey(bouquet)?.let { return it }

        val channel = rawChannelName.trim()
        if (channel.isNotEmpty()) {
            extractLeadingRegionKey(channel)?.let { return it }
            if (CHANNEL_MENA_MARKER_REGEX.containsMatchIn(channel) || containsArabicScript(channel)) {
                return ChannelRegionKey.AR_MENA
            }
        }

        // 3. EPG Channel ID TLD suffix
        val epg = epgChannelId.trim().lowercase(Locale.ROOT)
        if (epg.contains('.')) {
            when (epg.substringAfterLast('.')) {
                "tr" -> return ChannelRegionKey.TR
                "fr" -> return ChannelRegionKey.FR
                "us" -> return ChannelRegionKey.US
                "uk" -> return ChannelRegionKey.UK
                "au" -> return ChannelRegionKey.AU
                "sg" -> return ChannelRegionKey.SG
                "ph" -> return ChannelRegionKey.PH
                "ae", "qa", "sa", "eg", "ma" -> return ChannelRegionKey.AR_MENA
                "es" -> return ChannelRegionKey.ES
                "de" -> return ChannelRegionKey.DE
                "it" -> return ChannelRegionKey.IT
                "ca" -> return ChannelRegionKey.CA
                "br" -> return ChannelRegionKey.BR
            }
        }

        return ChannelRegionKey.UNKNOWN
    }
}
