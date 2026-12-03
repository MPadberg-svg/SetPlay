package com.example.data.sync

import android.util.Log
import com.example.data.local.StreamIndexProjection
import com.example.data.model.VodCatalogGroupEntity
import com.example.data.model.VodCollectionEntity
import com.example.data.model.VodGroupMemberEntity
import com.example.data.model.VodGroupingNormalizer
import com.example.data.remote.CollectionMatch
import com.example.data.remote.GlobalCollectionsIndexManager
import com.example.data.remote.GlobalPopularityIndexManager
import java.util.Locale
import kotlin.math.ln

data class LosslessGroupingResult(
    val groups: List<VodCatalogGroupEntity>,
    val members: List<VodGroupMemberEntity>,
    val collections: List<VodCollectionEntity> = emptyList()
)

/**
 * Lossless VOD catalog grouping facade backed by [TitleIdentityEngine], zero-allocation 64-bit
 * FNV-1a metadata hashing for Smart Diff sync, streaming platform tag normalization, and
 * 3-level official TMDb Movie Collections organization:
 * - Level 1: Duplicate versions of the same film -> 1 [VodCatalogGroupEntity] + `vod_group_members`.
 * - Level 2: Distinct films in an official TMDb Collection (>= 2 movies in user's catalog) ->
 *   independent [VodCatalogGroupEntity] rows linked via `collectionId` + `collectionOrder` to [VodCollectionEntity].
 * - Level 3: Standalone movies (`collectionId == ""`) -> never grouped into 1-movie collections.
 */
object CatalogDiffEngine {
    private const val TAG = "CatalogDiffEngine"
    private const val FNV1A_64_OFFSET_BASIS: Long = -3750763034362895579L // 0xcbf29ce484222325
    private const val FNV1A_64_PRIME: Long = 1099511628211L              // 0x100000001b3
    private const val FIELD_SEPARATOR: Long = 0x1FL

    private val NETFLIX_REGEX = Regex("(?i)(?:NETFLIX|(?<![A-Z0-9])NFLX(?![A-Z0-9]))")
    private val PRIME_REGEX = Regex("(?i)(?:AMAZON|PRIME|(?<![A-Z0-9])AMZ(?![A-Z0-9]))")
    private val APPLE_REGEX = Regex("(?i)(?:APPLE\\s*TV\\+?|APPLE\\+|APPLETV|(?<![A-Z0-9])APPLE(?![A-Z0-9]))")
    private val DISNEY_REGEX = Regex("(?i)(?:DISNEY|PIXAR)")
    private val HBO_REGEX = Regex("(?i)(?:HBO|(?<![A-Z0-9])MAX(?![A-Z0-9]))")

    /**
     * Zero-allocation deterministic 64-bit FNV-1a hash over provider metadata fields, including
     * normalized `categoryName` so category renames (e.g. moving a movie to "4K ARABIC")
     * trigger Smart Diff metadata re-indexing.
     */
    fun computeMetadataHash(
        name: String,
        categoryId: String,
        streamIcon: String,
        rating: String,
        tmdbId: String,
        addedEpoch: Long,
        genres: String,
        containerExtension: String,
        categoryName: String = ""
    ): Long {
        var hash = FNV1A_64_OFFSET_BASIS
        hash = feedString(hash, name)
        hash = feedSeparator(hash)
        hash = feedString(hash, categoryId)
        hash = feedSeparator(hash)
        hash = feedString(hash, streamIcon)
        hash = feedSeparator(hash)
        hash = feedString(hash, rating)
        hash = feedSeparator(hash)
        hash = feedString(hash, tmdbId)
        hash = feedSeparator(hash)
        hash = feedLong(hash, addedEpoch)
        hash = feedSeparator(hash)
        hash = feedString(hash, genres)
        hash = feedSeparator(hash)
        hash = feedString(hash, containerExtension)
        hash = feedSeparator(hash)
        hash = feedString(hash, categoryName.trim().lowercase(Locale.US))
        return hash
    }

    private fun feedSeparator(currentHash: Long): Long {
        return (currentHash xor FIELD_SEPARATOR) * FNV1A_64_PRIME
    }

    private fun feedString(currentHash: Long, value: String): Long {
        var h = currentHash
        val len = value.length
        for (i in 0 until len) {
            val ch = value[i].code.toLong()
            h = (h xor (ch and 0xFFL)) * FNV1A_64_PRIME
            val hi = (ch ushr 8) and 0xFFL
            if (hi != 0L) {
                h = (h xor hi) * FNV1A_64_PRIME
            }
        }
        return h
    }

    private fun feedLong(currentHash: Long, value: Long): Long {
        var h = currentHash
        var shift = 0
        while (shift < 64) {
            h = (h xor ((value ushr shift) and 0xFFL)) * FNV1A_64_PRIME
            shift += 8
        }
        return h
    }

    /**
     * Normalizes provider category naming variants into comma-wrapped canonical tags
     * (e.g. `",NETFLIX,PRIME,"`) for fast indexed `vod_catalog_groups.platformTags` filtering.
     */
    fun extractPlatformTags(categoryNames: Collection<String>): String {
        if (categoryNames.isEmpty()) return ""
        var hasNetflix = false
        var hasPrime = false
        var hasApple = false
        var hasDisney = false
        var hasHbo = false

        for (raw in categoryNames) {
            if (raw.isBlank()) continue
            if (!hasNetflix && NETFLIX_REGEX.containsMatchIn(raw)) hasNetflix = true
            if (!hasPrime && PRIME_REGEX.containsMatchIn(raw)) hasPrime = true
            if (!hasApple && APPLE_REGEX.containsMatchIn(raw)) hasApple = true
            if (!hasDisney && DISNEY_REGEX.containsMatchIn(raw)) hasDisney = true
            if (!hasHbo && HBO_REGEX.containsMatchIn(raw)) hasHbo = true
            if (hasNetflix && hasPrime && hasApple && hasDisney && hasHbo) break
        }

        if (!hasNetflix && !hasPrime && !hasApple && !hasDisney && !hasHbo) {
            return ""
        }

        val sb = StringBuilder(32)
        sb.append(',')
        if (hasNetflix) sb.append("NETFLIX,")
        if (hasPrime) sb.append("PRIME,")
        if (hasApple) sb.append("APPLE,")
        if (hasDisney) sb.append("DISNEY,")
        if (hasHbo) sb.append("HBO,")
        return sb.toString()
    }

    /**
     * Deterministic lossless catalog grouper delegated to [TitleIdentityEngine] (ADR-009).
     * Records `matchLevel` (`"L1"`/`"L2"`/`"L3"`) and `editionTag` on every [VodGroupMemberEntity],
     * supports TitleKey inheritance via [previousMembershipMap], and logs elapsed time + peak
     * heap delta telemetry for MS-10 observability.
     */
    fun buildLosslessGroups(
        playlistId: Long,
        streamType: String,
        streams: List<StreamIndexProjection>,
        categoryNameMap: Map<String, String>,
        onProgress: ((groupedCount: Int, totalCount: Int) -> Unit)? = null,
        previousMembershipMap: Map<Long, String> = emptyMap()
    ): LosslessGroupingResult {
        val count = streams.size
        if (count == 0) {
            return LosslessGroupingResult(
                groups = emptyList(),
                members = emptyList(),
                collections = emptyList()
            )
        }

        val startTimeNs = System.nanoTime()
        val runtime = Runtime.getRuntime()
        val startHeapBytes = runtime.totalMemory() - runtime.freeMemory()
        var peakHeapBytes = startHeapBytes

        val cleanType = streamType.trim().lowercase(Locale.US).ifBlank { "movie" }

        val candidates = ArrayList<TitleIdentityEngine.TitleCandidate>(count)
        for (i in 0 until count) {
            val s = streams[i]
            candidates.add(
                TitleIdentityEngine.TitleCandidate(
                    originalIndex = i,
                    dbId = s.id,
                    providerStreamId = s.streamId,
                    streamType = cleanType,
                    rawName = s.name,
                    tmdbId = s.tmdbId,
                    releaseYear = s.releaseYear,
                    posterUrl = s.streamIcon
                )
            )
        }

        val clusters = TitleIdentityEngine.clusterCandidates(
            streamType = cleanType,
            candidates = candidates,
            previousMembershipMap = previousMembershipMap
        )

        val midHeapBytes = runtime.totalMemory() - runtime.freeMemory()
        if (midHeapBytes > peakHeapBytes) peakHeapBytes = midHeapBytes

        val halfCount = (count / 2).coerceAtLeast(1)
        onProgress?.invoke(halfCount, count)

        val groups = ArrayList<VodCatalogGroupEntity>(clusters.size)
        val members = ArrayList<VodGroupMemberEntity>(count / 3 + 16)
        val provisionalCollections = if (cleanType == "movie") {
            HashMap<String, ArrayList<Pair<Int, CollectionMatch>>>()
        } else {
            null
        }

        var materializedStreamCount = 0
        var lastReportedMaterialized = 0

        for (cluster in clusters) {
            val clusterMembers = cluster.members
            if (clusterMembers.isEmpty()) continue

            var repIndex = clusterMembers[0].originalIndex
            var repPrefScore = Int.MIN_VALUE
            var repVersionTag = ""

            var bestPosterUrl = ""
            var bestRatingNumeric = 0.0
            var bestRating = ""
            var bestYear = cluster.effectiveYear
            var maxAddedEpoch = 0L
            var bestGenres = ""

            val categoryIds = LinkedHashSet<String>(4)
            val categoryNames = LinkedHashSet<String>(4)

            for (j in 0 until clusterMembers.size) {
                val idx = clusterMembers[j].originalIndex
                val s = streams[idx]

                val catName = categoryNameMap[s.categoryId].orEmpty()
                if (s.categoryId.isNotBlank()) {
                    categoryIds.add(s.categoryId)
                    if (catName.isNotBlank()) {
                        categoryNames.add(catName)
                    }
                }

                val versionTag = if (s.versionTag.isNotBlank()) {
                    s.versionTag
                } else {
                    VodGroupingNormalizer.extractVersionTagWithCategory(
                        rawName = s.name,
                        categoryName = catName
                    )
                }

                val hasPoster = s.streamIcon.isNotBlank()
                val prefScore = VodGroupingNormalizer.scoreVersionPreference(
                    versionTag = versionTag,
                    hasPoster = hasPoster,
                    containerExt = s.containerExtension,
                    ratingNumeric = s.ratingNumeric,
                    rawName = s.name
                )

                if (prefScore > repPrefScore ||
                    (prefScore == repPrefScore && s.streamId < streams[repIndex].streamId)
                ) {
                    repPrefScore = prefScore
                    repIndex = idx
                    repVersionTag = versionTag
                }

                if (s.addedEpoch > maxAddedEpoch) {
                    maxAddedEpoch = s.addedEpoch
                }
                if (s.ratingNumeric > bestRatingNumeric) {
                    bestRatingNumeric = s.ratingNumeric
                    if (s.rating.isNotBlank()) bestRating = s.rating
                } else if (bestRating.isBlank() && s.rating.isNotBlank()) {
                    bestRating = s.rating
                }
                if (bestYear == 0) {
                    val y = if (s.releaseYear > 0) s.releaseYear else VodGroupingNormalizer.extractReleaseYear(s.name, "")
                    if (y > 0) bestYear = y
                }
                if (bestGenres.isBlank() && s.genres.isNotBlank()) {
                    bestGenres = s.genres
                }
                if (bestPosterUrl.isBlank() && hasPoster) {
                    bestPosterUrl = s.streamIcon
                }
            }

            val rep = streams[repIndex]
            val repYear = rep.releaseYear.takeIf { it > 0 }
                ?: bestYear.takeIf { it > 0 }
                ?: VodGroupingNormalizer.extractReleaseYear(rep.name, "")
            val resolvedPosterUrl = rep.streamIcon.ifBlank { bestPosterUrl }
            val resolvedGenres = rep.genres.ifBlank { bestGenres }
            val cleanTitle = VodGroupingNormalizer.extractCleanDisplayTitle(rep.name)
            val finalGroupKey = cluster.titleKey

            val upperTag = repVersionTag.uppercase(Locale.US)
            val isPreferredLang = upperTag.contains("ENGLISH") ||
                upperTag.contains("ARABIC") ||
                upperTag.contains("FRENCH") ||
                upperTag.contains("VOSTFR") ||
                upperTag.contains("MULTI")

            val globalScore = GlobalPopularityIndexManager.lookupGlobalScore(
                streamType = cleanType,
                tmdbId = cluster.bestTmdbId,
                cleanTitle = cleanTitle,
                releaseYear = repYear
            )
            val popularityScore = VodGroupingNormalizer.computePopularityQualityScore(
                ratingNumeric = bestRatingNumeric,
                versionCount = clusterMembers.size,
                releaseYear = repYear,
                hasPoster = resolvedPosterUrl.isNotBlank(),
                isPreferredLang = isPreferredLang,
                globalTmdbScore = globalScore
            )

            val categoryIdsCsv = if (categoryIds.isEmpty()) {
                ""
            } else {
                ",${categoryIds.joinToString(",")},"
            }
            val platformTags = extractPlatformTags(categoryNames)

            groups.add(
                VodCatalogGroupEntity(
                    playlistId = playlistId,
                    streamType = cleanType,
                    groupKey = finalGroupKey,
                    representativeStreamDbId = rep.id,
                    representativeStreamId = rep.streamId,
                    cleanTitle = cleanTitle,
                    posterUrl = resolvedPosterUrl,
                    rating = bestRating,
                    ratingNumeric = bestRatingNumeric,
                    releaseYear = repYear,
                    addedEpoch = maxAddedEpoch,
                    genres = resolvedGenres,
                    primaryCategoryId = rep.categoryId.ifBlank { categoryIds.firstOrNull().orEmpty() },
                    categoryIdsCsv = categoryIdsCsv,
                    versionCount = clusterMembers.size,
                    defaultVersionTag = repVersionTag,
                    containerExtension = rep.containerExtension.ifBlank { "mp4" },
                    popularityScore = popularityScore,
                    platformTags = platformTags
                )
            )

            if (provisionalCollections != null) {
                val colMatch = GlobalCollectionsIndexManager.lookupCollection(
                    tmdbId = cluster.bestTmdbId,
                    cleanTitle = cleanTitle,
                    releaseYear = repYear
                )
                if (colMatch != null) {
                    var bucket = provisionalCollections[colMatch.collectionId]
                    if (bucket == null) {
                        bucket = ArrayList(4)
                        provisionalCollections[colMatch.collectionId] = bucket
                    }
                    bucket.add((groups.size - 1) to colMatch)
                }
            }

            // Phase 7A: ONLY emit vod_group_members rows for multi-version groups (> 1 stream).
            // Singleton groups already store representativeStreamDbId on VodCatalogGroupEntity.
            if (clusterMembers.size > 1) {
                for (j in 0 until clusterMembers.size) {
                    val m = clusterMembers[j]
                    members.add(
                        VodGroupMemberEntity(
                            playlistId = playlistId,
                            streamType = cleanType,
                            groupKey = finalGroupKey,
                            streamDbId = m.dbId,
                            matchLevel = m.matchLevel,
                            editionTag = m.editionTag
                        )
                    )
                }
            }

            materializedStreamCount += clusterMembers.size
            if (onProgress != null && (materializedStreamCount - lastReportedMaterialized) >= 10_000) {
                lastReportedMaterialized = materializedStreamCount
                val reported = (halfCount + (materializedStreamCount / 2)).coerceIn(halfCount, count)
                onProgress.invoke(reported, count)
            }
        }

        // Level 2: Materialize official TMDb Movie Collections ONLY when >= 2 distinct movies exist
        val collections = ArrayList<VodCollectionEntity>()
        if (provisionalCollections != null && provisionalCollections.isNotEmpty()) {
            for ((colId, entries) in provisionalCollections) {
                if (entries.size < 2) continue

                var colName = ""
                var officialPoster = ""
                var fallbackPoster = ""
                var bestMemberScore = Double.NEGATIVE_INFINITY
                val memberScores = ArrayList<Double>(entries.size)

                for (entry in entries) {
                    val groupIdx = entry.first
                    val match = entry.second
                    val group = groups[groupIdx]

                    groups[groupIdx] = group.copy(
                        collectionId = match.collectionId,
                        collectionName = match.collectionName,
                        collectionOrder = match.releaseOrder
                    )

                    if (colName.isEmpty() && match.collectionName.isNotBlank()) {
                        colName = match.collectionName
                    }
                    if (officialPoster.isEmpty() && match.posterUrl.isNotBlank()) {
                        officialPoster = match.posterUrl
                    }
                    if (group.popularityScore > bestMemberScore && group.posterUrl.isNotBlank()) {
                        bestMemberScore = group.popularityScore
                        fallbackPoster = group.posterUrl
                    }
                    memberScores.add(group.popularityScore)
                }

                if (colName.isNotEmpty()) {
                    memberScores.sortDescending()
                    val topSliceCount = memberScores.size.coerceAtMost(3)
                    var topSum = 0.0
                    for (k in 0 until topSliceCount) {
                        topSum += memberScores[k]
                    }
                    val avgTopScore = if (topSliceCount > 0) topSum / topSliceCount else 0.0
                    val franchiseDepthBonus = ln(entries.size.toDouble() + 1.0) * 2.5
                    val collectionScore = avgTopScore + franchiseDepthBonus

                    collections.add(
                        VodCollectionEntity(
                            playlistId = playlistId,
                            collectionId = colId,
                            name = colName,
                            posterUrl = officialPoster.ifBlank { fallbackPoster },
                            movieCount = entries.size,
                            popularityScore = collectionScore
                        )
                    )
                }
            }

            collections.sortWith(
                compareByDescending<VodCollectionEntity> { it.popularityScore }
                    .thenByDescending { it.movieCount }
                    .thenBy { it.name }
            )
        }

        val endHeapBytes = runtime.totalMemory() - runtime.freeMemory()
        if (endHeapBytes > peakHeapBytes) peakHeapBytes = endHeapBytes
        val peakHeapDeltaKb = ((peakHeapBytes - startHeapBytes).coerceAtLeast(0L)) / 1024L
        val elapsedMs = (System.nanoTime() - startTimeNs) / 1_000_000L
        runCatching {
            Log.d(
                TAG,
                "buildLosslessGroups[$cleanType] streams=$count groups=${groups.size} members=${members.size} elapsedMs=$elapsedMs peakHeapDeltaKb=$peakHeapDeltaKb"
            )
        }

        onProgress?.invoke(count, count)
        return LosslessGroupingResult(
            groups = groups,
            members = members,
            collections = collections
        )
    }

    internal fun extractEditionMarker(rawName: String): String =
        TitleIdentityEngine.extractEditionMarker(rawName)

    internal fun extractSequelOrPartMarker(cleanDisplayTitle: String): String =
        TitleIdentityEngine.extractSequelOrPartMarker(cleanDisplayTitle)

    internal fun computeNormalizedTitleSimilarity(a: String, b: String): Double =
        TitleIdentityEngine.computeNormalizedTitleSimilarity(a, b)
}
