package com.example.data.sync

import com.example.data.model.VodGroupingNormalizer
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Single deterministic source of truth for VOD title identity, conflict-aware clustering
 * (L1/L2/L3 + L4 suggestions), order-independent `titleKey` derivation, and TitleKey
 * inheritance across catalog re-grouping (ADR-009, MS-02, MS-08).
 */
object TitleIdentityEngine {

    const val MATCH_LEVEL_L1 = "L1"
    const val MATCH_LEVEL_L2 = "L2"
    const val MATCH_LEVEL_L3 = "L3"
    const val MATCH_LEVEL_L4 = "L4"

    private const val L2_POSTER_MIN_TITLE_SIMILARITY = 0.85

    private val COMBINING_MARKS_REGEX = Regex("\\p{Mn}+")
    private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{N}]+")
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val IMDB_ID_REGEX = Regex("(?i)(?:^|[^a-z0-9])(tt\\d{6,10})(?:$|[^a-z0-9])")

    private val EDITION_PATTERNS: List<Pair<Regex, String>> = listOf(
        Regex("(?i)(?<![A-Za-z0-9])DIRECTOR['’`]?S?\\s+CUT(?![A-Za-z0-9])") to "DIRECTORS_CUT",
        Regex("(?i)(?<![A-Za-z0-9])FINAL\\s+CUT(?![A-Za-z0-9])") to "FINAL_CUT",
        Regex("(?i)(?<![A-Za-z0-9])EXTENDED(?:\\s+(?:CUT|EDITION|VERSION))?(?![A-Za-z0-9])") to "EXTENDED",
        Regex("(?i)(?<![A-Za-z0-9])UNRATED(?:\\s+(?:CUT|EDITION|VERSION))?(?![A-Za-z0-9])") to "UNRATED",
        Regex("(?i)(?<![A-Za-z0-9])SPECIAL\\s+EDITION(?![A-Za-z0-9])") to "SPECIAL_EDITION",
        Regex("(?i)(?<![A-Za-z0-9])ULTIMATE\\s+(?:CUT|EDITION)(?![A-Za-z0-9])") to "ULTIMATE_EDITION",
        Regex("(?i)(?<![A-Za-z0-9])REMASTERED(?![A-Za-z0-9])") to "REMASTERED",
        Regex("(?i)(?<![A-Za-z0-9])IMAX(?:\\s+(?:EDITION|ENHANCED))?(?![A-Za-z0-9])") to "IMAX",
        Regex("(?i)(?<![A-Za-z0-9])3D(?![A-Za-z0-9])") to "3D",
        Regex("(?i)(?<![A-Za-z0-9])THEATRICAL(?:\\s+(?:CUT|EDITION|VERSION))?(?![A-Za-z0-9])") to ""
    )

    private val SEQUEL_EXPLICIT_PART_REGEX = Regex(
        "(?i)(?:^|[\\s:\\-])(?:PART|PT\\.?|CHAPTER|CH\\.?|VOL\\.?|VOLUME|EPISODE|BOOK)\\s*(II|III|IV|V|VI|VII|VIII|IX|X|[2-9]|1[0-5]|TWO|THREE|FOUR|FIVE|SIX|SEVEN|EIGHT|NINE|TEN)(?=$|[\\s:\\-\\(\\[])"
    )
    private val SEQUEL_TRAILING_NUM_OR_ROMAN_REGEX = Regex(
        "(?:^|[\\s:\\-])(II|III|IV|VI|VII|VIII|IX|[2-9]|1[0-5])\\s*$"
    )

    // Matches regional remake markers inside clean display titles (after leading IPTV prefixes are stripped),
    // e.g. "The Office (UK)", "The Office (US)", "The Office [UK]", "The Office UK", "Shameless (U.S.)".
    private val REGION_BRACKET_REGEX = Regex(
        "(?i)[\\(\\[]\\s*(U\\.?K\\.?|U\\.?S\\.?A?|AUS?|CA|NZ|JP|KR)\\s*[\\)\\]]"
    )
    private val REGION_TRAILING_TOKEN_REGEX = Regex(
        "(?i)(?:^|[\\s:\\-])(UK|US|USA|AU|AUS)\\s*$"
    )
    private val EDITION_STRIP_REGEX = Regex(
        "(?i)(?:[\\(\\[]\\s*)?(?:DIRECTOR['’`]?S?\\s+CUT|FINAL\\s+CUT|EXTENDED(?:\\s+(?:CUT|EDITION|VERSION))?|UNRATED(?:\\s+(?:CUT|EDITION|VERSION))?|SPECIAL\\s+EDITION|ULTIMATE\\s+(?:CUT|EDITION)|REMASTERED|IMAX(?:\\s+(?:EDITION|ENHANCED))?|THEATRICAL(?:\\s+(?:CUT|EDITION|VERSION))?|3D)(?:\\s*[\\)\\]])?"
    )

    data class TitleCandidate(
        val originalIndex: Int,
        val dbId: Long,
        val providerStreamId: Long,
        val streamType: String,
        val rawName: String,
        val tmdbId: String = "",
        val imdbId: String = "",
        val releaseYear: Int = 0,
        val posterUrl: String = ""
    )

    data class TitleClusterMember(
        val originalIndex: Int,
        val dbId: Long,
        val providerStreamId: Long,
        val matchLevel: String,
        val editionTag: String,
        val regionVariant: String
    )

    data class TitleCluster(
        val titleKey: String,
        val streamType: String,
        val members: List<TitleClusterMember>,
        val bestTmdbId: String,
        val bestImdbId: String,
        val bestPosterHash: String,
        val effectiveYear: Int,
        val normalizedTitle: String,
        val editionTag: String,
        val regionVariant: String
    )

    data class PossibleOtherVersion(
        val candidate: TitleCandidate,
        val reason: String = "L4_MISSING_YEAR"
    )

    private class PreparedCandidate(
        val candidate: TitleCandidate,
        val cleanType: String,
        val cleanTmdb: String,
        val cleanImdb: String,
        val posterHash: String,
        val cleanDisplayTitle: String,
        val effectiveYear: Int,
        val editionTag: String,
        val sequelMarker: String,
        val regionVariant: String,
        val normTitle: String
    )

    fun normalizeNumericTmdbId(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "0") return ""
        for (i in 0 until trimmed.length) {
            if (!trimmed[i].isDigit()) return ""
        }
        return if ((trimmed.toLongOrNull() ?: 0L) > 0L) trimmed else ""
    }

    fun normalizeImdbId(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val match = IMDB_ID_REGEX.find(trimmed) ?: return ""
        return match.groupValues[1].lowercase(Locale.US)
    }

    fun extractEditionMarker(rawName: String): String {
        if (rawName.isBlank()) return ""
        for ((pattern, tag) in EDITION_PATTERNS) {
            if (pattern.containsMatchIn(rawName)) {
                return tag
            }
        }
        return ""
    }

    fun extractSequelOrPartMarker(cleanDisplayTitle: String): String {
        if (cleanDisplayTitle.isBlank()) return ""
        val withoutRegion = REGION_BRACKET_REGEX.replace(cleanDisplayTitle, " ")
            .replace(REGION_TRAILING_TOKEN_REGEX, " ")
            .trim()
        val explicitMatch = SEQUEL_EXPLICIT_PART_REGEX.find(withoutRegion)
        if (explicitMatch != null) {
            return canonicalizeSequelToken(explicitMatch.groupValues[1])
        }
        val trailingMatch = SEQUEL_TRAILING_NUM_OR_ROMAN_REGEX.find(withoutRegion)
        if (trailingMatch != null) {
            return canonicalizeSequelToken(trailingMatch.groupValues[1])
        }
        return ""
    }

    /**
     * Extracts regional remake disambiguation markers (e.g. "UK" vs "US" for "The Office (UK)"
     * vs "The Office (US)") from a clean display title (after leading IPTV provider prefixes
     * such as `[UK]` or `US |` have already been stripped).
     */
    fun extractRegionVariantMarker(cleanDisplayTitle: String): String {
        if (cleanDisplayTitle.isBlank()) return ""
        val bracketMatch = REGION_BRACKET_REGEX.find(cleanDisplayTitle)
        if (bracketMatch != null) {
            return canonicalizeRegionToken(bracketMatch.groupValues[1])
        }
        val trailingMatch = REGION_TRAILING_TOKEN_REGEX.find(cleanDisplayTitle)
        if (trailingMatch != null) {
            // Avoid mistaking standalone short titles like "US" (2019 movie) for a region suffix
            val prefix = cleanDisplayTitle.substring(0, trailingMatch.range.first).trim()
            if (prefix.length >= 2) {
                return canonicalizeRegionToken(trailingMatch.groupValues[1])
            }
        }
        return ""
    }

    private fun canonicalizeRegionToken(rawToken: String): String {
        val compact = rawToken.replace(".", "").trim().uppercase(Locale.US)
        return when (compact) {
            "UK" -> "UK"
            "US", "USA" -> "US"
            "AU", "AUS" -> "AU"
            "CA" -> "CA"
            "NZ" -> "NZ"
            "JP" -> "JP"
            "KR" -> "KR"
            else -> compact
        }
    }

    private fun canonicalizeSequelToken(rawToken: String): String {
        return when (rawToken.trim().uppercase(Locale.US)) {
            "II", "TWO", "2" -> "2"
            "III", "THREE", "3" -> "3"
            "IV", "FOUR", "4" -> "4"
            "V", "FIVE", "5" -> "5"
            "VI", "SIX", "6" -> "6"
            "VII", "SEVEN", "7" -> "7"
            "VIII", "EIGHT", "8" -> "8"
            "IX", "NINE", "9" -> "9"
            "X", "TEN", "10" -> "10"
            else -> rawToken.trim().uppercase(Locale.US)
        }
    }

    fun normalizeAccentFoldedTitle(cleanDisplayTitle: String): String {
        if (cleanDisplayTitle.isBlank()) return ""
        val ligatureFolded = cleanDisplayTitle
            .replace("æ", "ae").replace("Æ", "Ae")
            .replace("œ", "oe").replace("Œ", "Oe")
            .replace("ß", "ss")
            .replace("ø", "o").replace("Ø", "O")
            .replace("ł", "l").replace("Ł", "L")
            .replace("đ", "d").replace("Đ", "D")
        val withoutEdition = EDITION_STRIP_REGEX.replace(ligatureFolded, " ")
        var withoutRegion = REGION_BRACKET_REGEX.replace(withoutEdition, " ").trim()
        val trailingRegion = REGION_TRAILING_TOKEN_REGEX.find(withoutRegion)
        if (trailingRegion != null) {
            val prefix = withoutRegion.substring(0, trailingRegion.range.first).trim()
            if (prefix.length >= 2) {
                withoutRegion = prefix
            }
        }
        val normalized = Normalizer.normalize(withoutRegion, Normalizer.Form.NFD)
            .replace(COMBINING_MARKS_REGEX, "")
            .replace(NON_ALNUM_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
            .lowercase(Locale.US)
        if (normalized.isNotEmpty()) return normalized
        // Fallback if stripping edition/region left nothing (e.g. a film literally titled "3D" or "US")
        return Normalizer.normalize(ligatureFolded, Normalizer.Form.NFD)
            .replace(COMBINING_MARKS_REGEX, "")
            .replace(NON_ALNUM_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
            .lowercase(Locale.US)
    }

    fun computeNormalizedTitleSimilarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 1.0
        val minLen = min(a.length, b.length)
        if (minLen.toDouble() / maxLen.toDouble() < L2_POSTER_MIN_TITLE_SIMILARITY) {
            return minLen.toDouble() / maxLen.toDouble()
        }
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            val ca = a[i - 1]
            for (j in 1..b.length) {
                val cost = if (ca == b[j - 1]) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost
                )
            }
            for (j in 0..b.length) {
                prev[j] = curr[j]
            }
        }
        return 1.0 - (prev[b.length].toDouble() / maxLen.toDouble())
    }

    fun sha256Prefix16(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(16)
        for (i in 0 until 8) {
            val byteVal = digest[i].toInt() and 0xFF
            sb.append(HEX_CHARS[byteVal ushr 4])
            sb.append(HEX_CHARS[byteVal and 0x0F])
        }
        return sb.toString()
    }

    private const val HEX_CHARS = "0123456789abcdef"

    /**
     * Computes a deterministic, order-independent `titleKey` for a single stream.
     * Used by ingest (`VodGroupingNormalizer.computeCanonicalGroupKey`) and guaranteed
     * to match the exact key format emitted by [clusterCandidates].
     */
    fun computeCanonicalTitleKey(
        streamType: String,
        rawName: String,
        tmdbId: String = "",
        releaseYear: Int = 0,
        streamId: Long = 0L,
        posterUrl: String = "",
        imdbId: String = ""
    ): String {
        val cleanType = streamType.trim().lowercase(Locale.US).ifBlank { "vod" }
        val cleanTmdb = normalizeNumericTmdbId(tmdbId)
        val cleanImdb = normalizeImdbId(imdbId).ifEmpty { normalizeImdbId(tmdbId) }
        val cleanDisplayTitle = VodGroupingNormalizer.extractCleanDisplayTitle(rawName)
        val effectiveYear = if (releaseYear in 1920..2035) {
            releaseYear
        } else {
            VodGroupingNormalizer.extractReleaseYear(rawName, "")
        }
        val editionTag = if (cleanType == "movie") extractEditionMarker(rawName) else ""
        val regionVariant = extractRegionVariantMarker(cleanDisplayTitle)
        val normTitle = normalizeAccentFoldedTitle(cleanDisplayTitle)

        return buildDeterministicTitleKey(
            cleanType = cleanType,
            cleanTmdb = cleanTmdb,
            cleanImdb = cleanImdb,
            normTitle = normTitle,
            effectiveYear = effectiveYear,
            editionTag = editionTag,
            regionVariant = regionVariant,
            fallbackStreamId = streamId
        )
    }

    internal fun buildDeterministicTitleKey(
        cleanType: String,
        cleanTmdb: String,
        cleanImdb: String,
        normTitle: String,
        effectiveYear: Int,
        editionTag: String,
        regionVariant: String,
        fallbackStreamId: Long
    ): String {
        val editionSuffix = if (editionTag.isNotEmpty()) {
            "_ed_${editionTag.lowercase(Locale.US)}"
        } else {
            ""
        }
        val regionSuffix = if (regionVariant.isNotEmpty()) {
            "_reg_${regionVariant.lowercase(Locale.US)}"
        } else {
            ""
        }

        if (cleanTmdb.isNotEmpty()) {
            return "tmdb_${cleanType}_${cleanTmdb}${editionSuffix}${regionSuffix}"
        }
        if (cleanImdb.isNotEmpty()) {
            return "imdb_${cleanType}_${cleanImdb}${editionSuffix}${regionSuffix}"
        }
        if (normTitle.isNotEmpty()) {
            val payload = if (regionVariant.isEmpty()) {
                "$normTitle|$effectiveYear|$editionTag"
            } else {
                "$normTitle|$effectiveYear|$editionTag|$regionVariant"
            }
            return "title_${cleanType}_${sha256Prefix16(payload)}"
        }
        return "raw_${cleanType}_$fallbackStreamId"
    }

    /**
     * Deterministically clusters [candidates] using L1 (TMDB/IMDb ID), L2 (TMDB poster hash +
     * compatible year + >=0.85 accent-folded title similarity), and L3 (identical accent-folded
     * normalized title + identical non-zero releaseYear), enforcing hard conflict guards across
     * all bridges. L4 (missing-year matches) are never auto-merged.
     *
     * Output is strictly independent of input ordering.
     *
     * @param previousMembershipMap optional map of `providerStreamId -> previousTitleKey` used
     *   to inherit stable keys across re-grouping when a cluster has no TMDB/IMDb ID.
     */
    fun clusterCandidates(
        streamType: String,
        candidates: List<TitleCandidate>,
        previousMembershipMap: Map<Long, String> = emptyMap()
    ): List<TitleCluster> {
        val count = candidates.size
        if (count == 0) return emptyList()

        val defaultCleanType = streamType.trim().lowercase(Locale.US).ifBlank { "vod" }

        // Prepare and canonically sort all candidates so clustering is 100% order-independent
        val prepared = ArrayList<PreparedCandidate>(count)
        for (i in 0 until count) {
            val c = candidates[i]
            val cType = c.streamType.trim().lowercase(Locale.US).ifBlank { defaultCleanType }
            val cleanTmdb = normalizeNumericTmdbId(c.tmdbId)
            val cleanImdb = normalizeImdbId(c.imdbId).ifEmpty { normalizeImdbId(c.tmdbId) }
            val posterHash = VodGroupingNormalizer.extractTmdbPosterHash(c.posterUrl)
            val cleanDisplay = VodGroupingNormalizer.extractCleanDisplayTitle(c.rawName)
            val year = if (c.releaseYear in 1920..2035) {
                c.releaseYear
            } else {
                VodGroupingNormalizer.extractReleaseYear(c.rawName, "")
            }
            val edition = if (cType == "movie") extractEditionMarker(c.rawName) else ""
            val region = extractRegionVariantMarker(cleanDisplay)
            val sequel = extractSequelOrPartMarker(cleanDisplay)
            val normTitle = normalizeAccentFoldedTitle(cleanDisplay)
            prepared.add(
                PreparedCandidate(
                    candidate = c,
                    cleanType = cType,
                    cleanTmdb = cleanTmdb,
                    cleanImdb = cleanImdb,
                    posterHash = posterHash,
                    cleanDisplayTitle = cleanDisplay,
                    effectiveYear = year,
                    editionTag = edition,
                    sequelMarker = sequel,
                    regionVariant = region,
                    normTitle = normTitle
                )
            )
        }

        prepared.sortWith(
            compareBy<PreparedCandidate>(
                { it.cleanType },
                { it.cleanTmdb },
                { it.cleanImdb },
                { it.normTitle },
                { it.effectiveYear },
                { it.editionTag },
                { it.regionVariant },
                { it.sequelMarker },
                { it.candidate.providerStreamId },
                { it.candidate.dbId }
            )
        )

        // Union-Find with per-root conflict tracking
        val parent = IntArray(count) { it }
        val rank = ByteArray(count)
        val rootType = Array(count) { prepared[it].cleanType }
        val rootTmdb = Array(count) { prepared[it].cleanTmdb }
        val rootImdb = Array(count) { prepared[it].cleanImdb }
        val rootMinYear = IntArray(count) { prepared[it].effectiveYear }
        val rootMaxYear = IntArray(count) { prepared[it].effectiveYear }
        val rootEdition = Array(count) { prepared[it].editionTag }
        val rootSequel = Array(count) { prepared[it].sequelMarker }
        val rootRegion = Array(count) { prepared[it].regionVariant }
        val rootNormTitle = Array(count) { prepared[it].normTitle }

        // Track highest-confidence merge tier per candidate (0=none, 1=L1, 2=L2, 3=L3)
        val memberTier = IntArray(count) { 0 }

        fun find(x: Int): Int {
            var cur = x
            while (parent[cur] != cur) {
                parent[cur] = parent[parent[cur]]
                cur = parent[cur]
            }
            return cur
        }

        fun hasHardConflict(ra: Int, rb: Int): Boolean {
            if (rootType[ra] != rootType[rb]) return true
            val tmdbA = rootTmdb[ra]
            val tmdbB = rootTmdb[rb]
            if (tmdbA.isNotEmpty() && tmdbB.isNotEmpty() && tmdbA != tmdbB) return true
            val imdbA = rootImdb[ra]
            val imdbB = rootImdb[rb]
            if (imdbA.isNotEmpty() && imdbB.isNotEmpty() && imdbA != imdbB) return true
            val minA = rootMinYear[ra]
            val maxA = rootMaxYear[ra]
            val minB = rootMinYear[rb]
            val maxB = rootMaxYear[rb]
            if (minA > 0 && minB > 0) {
                val combinedMin = min(minA, minB)
                val combinedMax = max(maxA, maxB)
                if (abs(combinedMax - combinedMin) > 1) return true
            }
            val sameCanonicalExternalId =
                (tmdbA.isNotEmpty() && tmdbA == tmdbB) ||
                (imdbA.isNotEmpty() && imdbA == imdbB)
            if (rootEdition[ra] != rootEdition[rb]) return true
            if (!sameCanonicalExternalId && rootSequel[ra] != rootSequel[rb]) return true
            if (rootRegion[ra] != rootRegion[rb]) return true
            return false
        }

        fun union(a: Int, b: Int, tier: Int): Boolean {
            val ra = find(a)
            val rb = find(b)
            if (ra == rb) {
                if (memberTier[a] == 0 || tier < memberTier[a]) memberTier[a] = tier
                if (memberTier[b] == 0 || tier < memberTier[b]) memberTier[b] = tier
                return true
            }
            if (hasHardConflict(ra, rb)) return false

            val newRoot: Int
            val oldRoot: Int
            if (rank[ra] < rank[rb]) {
                parent[ra] = rb
                newRoot = rb
                oldRoot = ra
            } else if (rank[ra] > rank[rb]) {
                parent[rb] = ra
                newRoot = ra
                oldRoot = rb
            } else {
                parent[rb] = ra
                rank[ra] = (rank[ra] + 1).toByte()
                newRoot = ra
                oldRoot = rb
            }

            if (rootTmdb[newRoot].isEmpty() && rootTmdb[oldRoot].isNotEmpty()) {
                rootTmdb[newRoot] = rootTmdb[oldRoot]
            }
            if (rootImdb[newRoot].isEmpty() && rootImdb[oldRoot].isNotEmpty()) {
                rootImdb[newRoot] = rootImdb[oldRoot]
            }
            val minOld = rootMinYear[oldRoot]
            val maxOld = rootMaxYear[oldRoot]
            if (minOld > 0) {
                if (rootMinYear[newRoot] == 0) {
                    rootMinYear[newRoot] = minOld
                    rootMaxYear[newRoot] = maxOld
                } else {
                    rootMinYear[newRoot] = min(rootMinYear[newRoot], minOld)
                    rootMaxYear[newRoot] = max(rootMaxYear[newRoot], maxOld)
                }
            }
            if (rootNormTitle[newRoot].isEmpty() && rootNormTitle[oldRoot].isNotEmpty()) {
                rootNormTitle[newRoot] = rootNormTitle[oldRoot]
            }
            if (rootSequel[newRoot].isEmpty() && rootSequel[oldRoot].isNotEmpty()) {
                rootSequel[newRoot] = rootSequel[oldRoot]
            }

            if (memberTier[a] == 0 || tier < memberTier[a]) memberTier[a] = tier
            if (memberTier[b] == 0 || tier < memberTier[b]) memberTier[b] = tier
            return true
        }

        // L1 Pass: Exact numeric TMDB ID or IMDb ID (same streamType, no hard conflict)
        val tmdbBuckets = HashMap<String, MutableList<Int>>(count / 2 + 16)
        val imdbBuckets = HashMap<String, MutableList<Int>>(count / 4 + 16)
        for (i in 0 until count) {
            val p = prepared[i]
            if (p.cleanTmdb.isNotEmpty()) {
                val key = "${p.cleanType}|${p.cleanTmdb}"
                tmdbBuckets.getOrPut(key) { ArrayList(2) }.add(i)
            }
            if (p.cleanImdb.isNotEmpty()) {
                val key = "${p.cleanType}|${p.cleanImdb}"
                imdbBuckets.getOrPut(key) { ArrayList(2) }.add(i)
            }
        }
        for (bucket in tmdbBuckets.values) {
            if (bucket.size < 2) continue
            for (k in 0 until bucket.size) {
                val anchor = bucket[k]
                for (m in (k + 1) until bucket.size) {
                    union(anchor, bucket[m], 1)
                }
            }
        }
        for (bucket in imdbBuckets.values) {
            if (bucket.size < 2) continue
            for (k in 0 until bucket.size) {
                val anchor = bucket[k]
                for (m in (k + 1) until bucket.size) {
                    union(anchor, bucket[m], 1)
                }
            }
        }

        // L2 Pass: Identical TMDB poster hash + compatible years (equal or one missing)
        // + accent-folded normalized title similarity >= 0.85 + no hard conflict
        val posterBuckets = HashMap<String, MutableList<Int>>(count / 2 + 16)
        for (i in 0 until count) {
            val p = prepared[i]
            if (p.posterHash.isNotEmpty()) {
                val key = "${p.cleanType}|${p.posterHash}"
                posterBuckets.getOrPut(key) { ArrayList(2) }.add(i)
            }
        }
        for (bucket in posterBuckets.values) {
            if (bucket.size < 2) continue
            // Group representatives already formed in this poster bucket to avoid O(K^2) on huge buckets
            val reps = ArrayList<Int>(bucket.size)
            for (idx in bucket) {
                val pi = prepared[idx]
                var merged = false
                for (repIdx in reps) {
                    val pr = prepared[repIdx]
                    val ra = find(repIdx)
                    val rb = find(idx)
                    if (ra == rb) {
                        merged = true
                        break
                    }
                    // Compatible years: equal or one missing
                    val yearA = pr.effectiveYear
                    val yearB = pi.effectiveYear
                    val yearCompatible = yearA == 0 || yearB == 0 || yearA == yearB
                    if (!yearCompatible) continue
                    val rootMinA = rootMinYear[ra]
                    val rootMaxA = rootMaxYear[ra]
                    val rootMinB = rootMinYear[rb]
                    val rootMaxB = rootMaxYear[rb]
                    val rootYearsCompatible = rootMinA == 0 || rootMinB == 0 ||
                        (rootMinA == rootMinB && rootMaxA == rootMaxB)
                    if (!rootYearsCompatible) continue

                    val titleA = pr.normTitle.ifEmpty { rootNormTitle[ra] }
                    val titleB = pi.normTitle.ifEmpty { rootNormTitle[rb] }
                    if (titleA.isEmpty() || titleB.isEmpty()) continue
                    if (computeNormalizedTitleSimilarity(titleA, titleB) < L2_POSTER_MIN_TITLE_SIMILARITY) {
                        continue
                    }
                    if (union(repIdx, idx, 2)) {
                        merged = true
                        break
                    }
                }
                if (!merged) {
                    reps.add(idx)
                }
            }
        }

        // L3 Pass: Identical accent-folded normalized title + identical non-zero releaseYear
        // (L4 missing-year candidates are intentionally NOT merged here)
        val titleYearBuckets = HashMap<String, MutableList<Int>>(count / 2 + 16)
        for (i in 0 until count) {
            val p = prepared[i]
            if (p.normTitle.isNotEmpty() && p.effectiveYear > 0) {
                val key = "${p.cleanType}|${p.normTitle}|${p.effectiveYear}"
                titleYearBuckets.getOrPut(key) { ArrayList(2) }.add(i)
            }
        }
        for (bucket in titleYearBuckets.values) {
            if (bucket.size < 2) continue
            val reps = ArrayList<Int>(bucket.size)
            for (idx in bucket) {
                var merged = false
                for (repIdx in reps) {
                    if (union(repIdx, idx, 3)) {
                        merged = true
                        break
                    }
                }
                if (!merged) {
                    reps.add(idx)
                }
            }
        }

        // Collect components deterministically
        val components = LinkedHashMap<Int, ArrayList<Int>>(count)
        for (i in 0 until count) {
            val r = find(i)
            components.getOrPut(r) { ArrayList(2) }.add(i)
        }

        // Build provisional cluster metadata for deterministic sorting & inheritance
        class ProvisionalCluster(
            val cleanType: String,
            val indices: List<Int>,
            val bestTmdbId: String,
            val bestImdbId: String,
            val bestPosterHash: String,
            val effectiveYear: Int,
            val normTitle: String,
            val editionTag: String,
            val regionVariant: String,
            val minProviderStreamId: Long,
            val prevKeyCounts: Map<String, Int>
        )

        val provisional = ArrayList<ProvisionalCluster>(components.size)
        for (indices in components.values) {
            val first = prepared[indices[0]]
            val cType = first.cleanType

            var bestTmdb = ""
            var bestImdb = ""
            var bestPoster = ""
            var bestYear = 0
            var bestNormTitle = ""
            var minProviderId = Long.MAX_VALUE

            val tmdbCounts = HashMap<String, Int>(2)
            val imdbCounts = HashMap<String, Int>(2)
            val posterCounts = HashMap<String, Int>(2)
            val yearCounts = HashMap<Int, Int>(2)
            val titleCounts = HashMap<String, Int>(2)
            val prevCounts = HashMap<String, Int>(2)

            for (idx in indices) {
                val p = prepared[idx]
                if (p.candidate.providerStreamId < minProviderId) {
                    minProviderId = p.candidate.providerStreamId
                }
                if (p.cleanTmdb.isNotEmpty()) {
                    tmdbCounts[p.cleanTmdb] = (tmdbCounts[p.cleanTmdb] ?: 0) + 1
                }
                if (p.cleanImdb.isNotEmpty()) {
                    imdbCounts[p.cleanImdb] = (imdbCounts[p.cleanImdb] ?: 0) + 1
                }
                if (p.posterHash.isNotEmpty()) {
                    posterCounts[p.posterHash] = (posterCounts[p.posterHash] ?: 0) + 1
                }
                if (p.effectiveYear > 0) {
                    yearCounts[p.effectiveYear] = (yearCounts[p.effectiveYear] ?: 0) + 1
                }
                if (p.normTitle.isNotEmpty()) {
                    titleCounts[p.normTitle] = (titleCounts[p.normTitle] ?: 0) + 1
                }
                if (previousMembershipMap.isNotEmpty()) {
                    val prevKey = previousMembershipMap[p.candidate.providerStreamId]?.trim().orEmpty()
                    if (prevKey.isNotEmpty()) {
                        prevCounts[prevKey] = (prevCounts[prevKey] ?: 0) + 1
                    }
                }
            }

            bestTmdb = pickDeterministicModeString(tmdbCounts)
            bestImdb = pickDeterministicModeString(imdbCounts)
            bestPoster = pickDeterministicModeString(posterCounts)
            bestYear = pickDeterministicModeInt(yearCounts)
            bestNormTitle = pickDeterministicModeString(titleCounts)

            provisional.add(
                ProvisionalCluster(
                    cleanType = cType,
                    indices = indices,
                    bestTmdbId = bestTmdb,
                    bestImdbId = bestImdb,
                    bestPosterHash = bestPoster,
                    effectiveYear = bestYear,
                    normTitle = bestNormTitle,
                    editionTag = first.editionTag,
                    regionVariant = first.regionVariant,
                    minProviderStreamId = minProviderId,
                    prevKeyCounts = prevCounts
                )
            )
        }

        // Canonical cluster order guarantees order-independent key allocation & inheritance
        provisional.sortWith(
            compareBy<ProvisionalCluster>(
                { it.cleanType },
                { it.bestTmdbId },
                { it.bestImdbId },
                { it.normTitle },
                { it.effectiveYear },
                { it.editionTag },
                { it.regionVariant },
                { it.minProviderStreamId }
            )
        )

        // Pre-resolve TitleKey inheritance by max surviving member overlap across all clusters
        // (for clusters without TMDB/IMDb IDs; highest overlap wins, tie-break by canonical cluster order)
        val inheritedKeyForCluster = arrayOfNulls<String>(provisional.size)
        if (previousMembershipMap.isNotEmpty()) {
            // Collect all (clusterIdx, prevKey, overlapCount) candidates
            data class InheritanceClaim(val clusterIdx: Int, val prevKey: String, val overlap: Int)
            val claims = ArrayList<InheritanceClaim>()
            for (cIdx in provisional.indices) {
                val cluster = provisional[cIdx]
                if (cluster.bestTmdbId.isNotEmpty() || cluster.bestImdbId.isNotEmpty()) continue
                for ((prevKey, overlap) in cluster.prevKeyCounts) {
                    if (overlap > 0) {
                        claims.add(InheritanceClaim(cIdx, prevKey, overlap))
                    }
                }
            }
            claims.sortWith(
                compareByDescending<InheritanceClaim> { it.overlap }
                    .thenBy { it.prevKey }
                    .thenBy { it.clusterIdx }
            )
            val claimedPrevKeys = HashSet<String>()
            for (claim in claims) {
                if (inheritedKeyForCluster[claim.clusterIdx] == null && claimedPrevKeys.add(claim.prevKey)) {
                    inheritedKeyForCluster[claim.clusterIdx] = claim.prevKey
                }
            }
        }

        val usedKeys = HashSet<String>(provisional.size * 2)
        val result = ArrayList<TitleCluster>(provisional.size)

        for (cIdx in provisional.indices) {
            val cluster = provisional[cIdx]
            val inherited = inheritedKeyForCluster[cIdx]
            val baseKey = if (!inherited.isNullOrBlank()) {
                inherited
            } else {
                buildDeterministicTitleKey(
                    cleanType = cluster.cleanType,
                    cleanTmdb = cluster.bestTmdbId,
                    cleanImdb = cluster.bestImdbId,
                    normTitle = cluster.normTitle,
                    effectiveYear = cluster.effectiveYear,
                    editionTag = cluster.editionTag,
                    regionVariant = cluster.regionVariant,
                    fallbackStreamId = cluster.minProviderStreamId
                )
            }

            val finalKey = if (usedKeys.add(baseKey)) {
                baseKey
            } else {
                var collisionIdx = 1
                var candidateKey = "${baseKey}_c${collisionIdx}"
                while (!usedKeys.add(candidateKey)) {
                    collisionIdx++
                    candidateKey = "${baseKey}_c${collisionIdx}"
                }
                candidateKey
            }

            val members = ArrayList<TitleClusterMember>(cluster.indices.size)
            for (idx in cluster.indices) {
                val p = prepared[idx]
                val resolvedMatchLevel = when {
                    p.cleanTmdb.isNotEmpty() && p.cleanTmdb == cluster.bestTmdbId -> MATCH_LEVEL_L1
                    p.cleanImdb.isNotEmpty() && p.cleanImdb == cluster.bestImdbId -> MATCH_LEVEL_L1
                    memberTier[idx] == 1 -> MATCH_LEVEL_L1
                    memberTier[idx] == 2 -> MATCH_LEVEL_L2
                    memberTier[idx] == 3 -> MATCH_LEVEL_L3
                    cluster.indices.size == 1 -> when {
                        p.cleanTmdb.isNotEmpty() || p.cleanImdb.isNotEmpty() -> MATCH_LEVEL_L1
                        p.normTitle.isNotEmpty() && p.effectiveYear > 0 -> MATCH_LEVEL_L3
                        else -> MATCH_LEVEL_L4
                    }
                    else -> MATCH_LEVEL_L3
                }
                members.add(
                    TitleClusterMember(
                        originalIndex = p.candidate.originalIndex,
                        dbId = p.candidate.dbId,
                        providerStreamId = p.candidate.providerStreamId,
                        matchLevel = resolvedMatchLevel,
                        editionTag = p.editionTag,
                        regionVariant = p.regionVariant
                    )
                )
            }

            result.add(
                TitleCluster(
                    titleKey = finalKey,
                    streamType = cluster.cleanType,
                    members = members,
                    bestTmdbId = cluster.bestTmdbId,
                    bestImdbId = cluster.bestImdbId,
                    bestPosterHash = cluster.bestPosterHash,
                    effectiveYear = cluster.effectiveYear,
                    normalizedTitle = cluster.normTitle,
                    editionTag = cluster.editionTag,
                    regionVariant = cluster.regionVariant
                )
            )
        }

        return result
    }

    /**
     * L4 Discovery Helper (MS-02 / ADR-009):
     * Finds non-merged "Other possible versions" sharing the exact same accent-folded normalized
     * title and streamType where at least one entry is missing a release year (and no hard conflict
     * exists on TMDB/IMDb/edition/sequel/region). Never auto-merged into the primary group.
     */
    fun findPossibleOtherVersions(
        target: TitleCandidate,
        allCandidates: List<TitleCandidate>
    ): List<PossibleOtherVersion> {
        val targetType = target.streamType.trim().lowercase(Locale.US).ifBlank { "vod" }
        val targetClean = VodGroupingNormalizer.extractCleanDisplayTitle(target.rawName)
        val targetNorm = normalizeAccentFoldedTitle(targetClean)
        if (targetNorm.isEmpty()) return emptyList()

        val targetTmdb = normalizeNumericTmdbId(target.tmdbId)
        val targetImdb = normalizeImdbId(target.imdbId).ifEmpty { normalizeImdbId(target.tmdbId) }
        val targetYear = if (target.releaseYear in 1920..2035) {
            target.releaseYear
        } else {
            VodGroupingNormalizer.extractReleaseYear(target.rawName, "")
        }
        val targetEdition = if (targetType == "movie") extractEditionMarker(target.rawName) else ""
        val targetSequel = extractSequelOrPartMarker(targetClean)
        val targetRegion = extractRegionVariantMarker(targetClean)

        val suggestions = ArrayList<PossibleOtherVersion>()
        for (candidate in allCandidates) {
            if (candidate.providerStreamId == target.providerStreamId && candidate.dbId == target.dbId) {
                continue
            }
            val cType = candidate.streamType.trim().lowercase(Locale.US).ifBlank { targetType }
            if (cType != targetType) continue

            val cClean = VodGroupingNormalizer.extractCleanDisplayTitle(candidate.rawName)
            val cNorm = normalizeAccentFoldedTitle(cClean)
            if (cNorm != targetNorm) continue

            val cYear = if (candidate.releaseYear in 1920..2035) {
                candidate.releaseYear
            } else {
                VodGroupingNormalizer.extractReleaseYear(candidate.rawName, "")
            }
            // L4 strictly covers missing-year ambiguity (at least one side lacks a valid release year)
            if (targetYear > 0 && cYear > 0) continue

            val cTmdb = normalizeNumericTmdbId(candidate.tmdbId)
            val cImdb = normalizeImdbId(candidate.imdbId).ifEmpty { normalizeImdbId(candidate.tmdbId) }
            if (targetTmdb.isNotEmpty() && cTmdb.isNotEmpty()) {
                // Already L1-matched if identical, or hard-conflicted if different
                continue
            }
            if (targetImdb.isNotEmpty() && cImdb.isNotEmpty()) {
                continue
            }

            val cEdition = if (cType == "movie") extractEditionMarker(candidate.rawName) else ""
            if (targetEdition != cEdition) continue
            val cSequel = extractSequelOrPartMarker(cClean)
            if (targetSequel != cSequel) continue
            val cRegion = extractRegionVariantMarker(cClean)
            if (targetRegion != cRegion) continue

            suggestions.add(PossibleOtherVersion(candidate = candidate, reason = MATCH_LEVEL_L4))
        }

        return suggestions.sortedWith(
            compareBy<PossibleOtherVersion>({ it.candidate.rawName.lowercase(Locale.US) }, { it.candidate.providerStreamId })
        )
    }

    private fun pickDeterministicModeString(counts: Map<String, Int>): String {
        if (counts.isEmpty()) return ""
        var bestKey = ""
        var bestCount = -1
        for ((k, v) in counts) {
            if (v > bestCount || (v == bestCount && (bestKey.isEmpty() || k < bestKey))) {
                bestCount = v
                bestKey = k
            }
        }
        return bestKey
    }

    private fun pickDeterministicModeInt(counts: Map<Int, Int>): Int {
        if (counts.isEmpty()) return 0
        var bestVal = 0
        var bestCount = -1
        for ((k, v) in counts) {
            if (v > bestCount || (v == bestCount && (bestVal == 0 || k < bestVal))) {
                bestCount = v
                bestVal = k
            }
        }
        return bestVal
    }
}
