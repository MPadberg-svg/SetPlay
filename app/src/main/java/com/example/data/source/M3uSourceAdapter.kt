package com.example.data.source

import androidx.room.withTransaction
import com.example.data.local.StreamPositionSnapshot
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.CategoryEntity
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.util.SecurityManager
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Outcome of an M3U catalog ingestion run into Room v15.
 */
data class M3uSyncResult(
    val success: Boolean,
    val channelCount: Int = 0,
    val vodCount: Int = 0,
    val seriesCount: Int = 0,
    val categoryCount: Int = 0,
    val detectedEpgUrl: String = "",
    val abortedByDeletionGuard: Boolean = false,
    val errorMessage: String? = null
)

/**
 * Unified [IptvSourceAdapter] implementation for remote `M3U_URL` and local `M3U_LOCAL` playlists:
 * - Streaming validation probe (first 50 entries, HTML/HTTP error rejection)
 * - Atomic chunked Room v15 catalog sync with favorite/watch-position preservation & deletion guard
 * - Streaming plain/GZIP XMLTV EPG ingestion with lazy clear on first matched chunk
 * - Direct URL, per-stream HTTP header, playlist User-Agent fallback, and catchup template resolution
 */
class M3uSourceAdapter(
    private val okHttpClient: OkHttpClient
) : IptvSourceAdapter {

    override val supportedTypes: Set<IptvSourceType> = setOf(
        IptvSourceType.M3U_URL,
        IptvSourceType.M3U_LOCAL
    )

    override fun capabilities(playlist: PlaylistEntity): IptvCapabilities =
        IptvCapabilities.forPlaylist(playlist)

    override suspend fun validateSource(playlist: PlaylistEntity): SourceValidationResult =
        withContext(Dispatchers.IO) {
            val sourceType = IptvSourceType.fromWireValue(playlist.sourceType)
            when (sourceType) {
                IptvSourceType.M3U_LOCAL -> validateLocalM3u(playlist)
                IptvSourceType.M3U_URL -> validateRemoteM3u(playlist)
                IptvSourceType.XTREAM -> SourceValidationResult(
                    isValid = false,
                    statusMessage = "Unsupported source type for M3uSourceAdapter",
                    errorCode = "UNSUPPORTED_SOURCE_TYPE"
                )
            }
        }

    suspend fun syncM3uCatalog(
        playlist: PlaylistEntity,
        database: StreamVaultDatabase,
        inputStreamProvider: () -> InputStream,
        chunkSize: Int = 500
    ): M3uSyncResult = withContext(Dispatchers.IO) {
        val streamDao = database.streamDao()
        val streamTypes = listOf("live", "movie", "series")
        val favoriteIdsByType = HashMap<String, Set<Long>>(3)
        val positionsByType = HashMap<String, Map<Long, StreamPositionSnapshot>>(3)

        for (type in streamTypes) {
            favoriteIdsByType[type] = streamDao.getFavoriteProviderIds(playlist.id, type).toSet()
            positionsByType[type] = streamDao.getSavedStreamPositions(playlist.id, type)
                .associateBy { it.streamId }
        }

        val categoriesByKey = LinkedHashMap<String, CategoryEntity>()
        val parsedStreams = ArrayList<StreamEntity>(1024)
        val seenStreamKeys = HashSet<String>(1024)
        val seenUrls = HashSet<String>(1024)
        val baseSeedCounts = HashMap<String, Int>(256)

        var liveCount = 0
        var movieCount = 0
        var seriesCount = 0

        val summary = try {
            inputStreamProvider().use { inputStream ->
                M3uStreamingParser.parse(inputStream) { entry ->
                    // F-02: Single-pass adult-content filter before creating categories or streams
                    if (SecurityManager.isAdultContent(entry.name, entry.groupTitle)) {
                        return@parse
                    }

                    val classified = M3uContentClassifier.classify(entry)

                    // F-13: Deduplicate exact same (streamType, streamUrl) while keeping distinct backup feeds
                    val urlDedupKey = "${classified.streamType}:${entry.streamUrl}"
                    if (!seenUrls.add(urlDedupKey)) {
                        return@parse
                    }

                    val categoryType = when (classified.streamType) {
                        "movie" -> "MOVIE"
                        "series" -> "SERIES"
                        else -> "LIVE"
                    }
                    val categoryId = buildDeterministicCategoryId(categoryType, classified.cleanGroupName)
                    val catKey = "$categoryType:$categoryId"
                    if (catKey !in categoriesByKey) {
                        categoriesByKey[catKey] = CategoryEntity(
                            playlistId = playlist.id,
                            categoryId = categoryId,
                            categoryName = classified.cleanGroupName,
                            type = categoryType
                        )
                    }

                    // F-13: Disambiguate backup feeds sharing the same name/group/tvgId with different URLs
                    val occKey = "${classified.streamType}|${entry.tvgId.trim().lowercase(Locale.US)}|${entry.name.trim().lowercase(Locale.US)}|${classified.cleanGroupName.lowercase(Locale.US)}"
                    val occ = baseSeedCounts[occKey] ?: 0
                    baseSeedCounts[occKey] = occ + 1
                    val streamId = M3uStreamingParser.stableStreamId(entry, occ)
                    val dedupKey = "${classified.streamType}:$streamId"
                    if (seenStreamKeys.add(dedupKey)) {
                        val isFav = favoriteIdsByType[classified.streamType]?.contains(streamId) == true
                        val savedPos = positionsByType[classified.streamType]?.get(streamId)
                        val hasCatchup = entry.catchupSource.isNotBlank() || entry.catchupDays > 0

                        parsedStreams.add(
                            StreamEntity(
                                playlistId = playlist.id,
                                streamId = streamId,
                                categoryId = categoryId,
                                name = entry.name,
                                streamType = classified.streamType,
                                streamIcon = entry.tvgLogo,
                                epgChannelId = entry.tvgId,
                                tvArchive = if (hasCatchup) 1 else 0,
                                tvArchiveDuration = entry.catchupDays,
                                containerExtension = classified.containerExtension,
                                isFavorite = isFav,
                                watchHistoryTimestamp = savedPos?.watchHistoryTimestamp ?: 0L,
                                lastPositionMs = savedPos?.lastPositionMs ?: 0L,
                                canonicalGroupKey = classified.seriesParentKey,
                                directStreamUrl = entry.streamUrl,
                                httpHeadersJson = IptvSourcePolicy.encodeHttpHeadersJson(entry.httpHeaders),
                                seriesParentKey = classified.seriesParentKey,
                                seasonNumber = classified.seasonNumber,
                                episodeNumber = classified.episodeNumber,
                                catchupSourceTemplate = entry.catchupSource
                            )
                        )
                        when (classified.streamType) {
                            "movie" -> movieCount++
                            "series" -> seriesCount++
                            else -> liveCount++
                        }
                    }
                }
            }
        } catch (e: Throwable) {
            return@withContext M3uSyncResult(
                success = false,
                abortedByDeletionGuard = true,
                errorMessage = e.message ?: "M3U_STREAM_READ_ERROR"
            )
        }

        // Deletion Guard: never wipe existing catalog on HTML error page, invalid M3U, or empty feed
        if (!summary.header.isValidM3u || parsedStreams.isEmpty()) {
            return@withContext M3uSyncResult(
                success = false,
                detectedEpgUrl = summary.header.epgUrl,
                abortedByDeletionGuard = true,
                errorMessage = summary.header.rejectionReason ?: "EMPTY_PLAYLIST"
            )
        }

        // F-04: Adaptive batch size for low-RAM TV/mobile devices
        val lowRamCap = if (Runtime.getRuntime().maxMemory() <= 256L * 1024L * 1024L) 250 else chunkSize
        val safeChunk = minOf(chunkSize, lowRamCap).coerceAtLeast(1)
        val categories = categoriesByKey.values.toList()
        val resolvedEpgUrl = playlist.epgUrl.ifBlank { summary.header.epgUrl }

        database.withTransaction {
            val categoryDao = database.categoryDao()
            val vodGroupDao = database.vodGroupDao()
            categoryDao.clearCategoriesForPlaylist(playlist.id)
            streamDao.clearStreamsForPlaylist(playlist.id)

            // F-01: Clear stale VOD catalog groups, members, and collections for this playlist
            vodGroupDao.deleteGroupsByType(playlist.id, "movie")
            vodGroupDao.deleteGroupsByType(playlist.id, "series")
            vodGroupDao.deleteGroupMembersByType(playlist.id, "movie")
            vodGroupDao.deleteGroupMembersByType(playlist.id, "series")
            vodGroupDao.deleteCollectionsForPlaylist(playlist.id)

            for (batch in categories.chunked(safeChunk)) {
                categoryDao.insertCategories(batch)
            }
            for (batch in parsedStreams.chunked(safeChunk)) {
                streamDao.insertStreamsBatch(batch)
            }
            // F-08: Targeted SQL stats update preserves concurrent user edits to playlist metadata
            database.playlistDao().updatePlaylistSyncStats(
                id = playlist.id,
                channelCount = liveCount,
                vodCount = movieCount,
                seriesCount = seriesCount,
                lastSyncTimestamp = System.currentTimeMillis(),
                epgUrl = resolvedEpgUrl
            )
        }

        // F-04: Release buffered entities immediately after transaction commit
        parsedStreams.clear()

        M3uSyncResult(
            success = true,
            channelCount = liveCount,
            vodCount = movieCount,
            seriesCount = seriesCount,
            categoryCount = categories.size,
            detectedEpgUrl = summary.header.epgUrl
        )
    }

    suspend fun syncXmltvEpg(
        playlist: PlaylistEntity,
        database: StreamVaultDatabase,
        liveStreams: List<StreamEntity>,
        inputStreamProvider: () -> InputStream,
        nowEpochSec: Long = System.currentTimeMillis() / 1000L,
        chunkSize: Int = 500
    ): XmltvParseResult = withContext(Dispatchers.IO) {
        if (liveStreams.isEmpty()) return@withContext XmltvParseResult(0, 0, 0)

        val bindings = liveStreams.map { stream ->
            XmltvChannelBinding(
                streamId = stream.streamId,
                epgChannelId = stream.epgChannelId,
                displayName = stream.name
            )
        }
        val epgDao = database.epgDao()
        var clearedOldEpg = false

        inputStreamProvider().use { stream ->
            XmltvStreamingParser.parseAndBind(
                playlistId = playlist.id,
                inputStream = stream,
                liveBindings = bindings,
                nowEpochSec = nowEpochSec,
                chunkSize = chunkSize
            ) { chunk ->
                if (chunk.isNotEmpty()) {
                    if (!clearedOldEpg) {
                        epgDao.clearEpgForPlaylist(playlist.id)
                        clearedOldEpg = true
                    }
                    epgDao.insertEpgPrograms(chunk)
                }
            }
        }
    }

    override fun resolvePlaybackTarget(
        stream: StreamEntity,
        playlist: PlaylistEntity,
        catchupStartEpoch: Long?,
        catchupDurationMin: Int?
    ): ResolvedPlaybackTarget {
        var resolvedUrl = stream.directStreamUrl.ifBlank { playlist.serverUrl }

        if (catchupStartEpoch != null && catchupDurationMin != null && stream.catchupSourceTemplate.isNotBlank()) {
            resolvedUrl = CatchupUrlResolver.resolve(
                baseUrl = resolvedUrl,
                catchupSourceTemplate = stream.catchupSourceTemplate,
                catchupStartEpoch = catchupStartEpoch,
                catchupDurationMin = catchupDurationMin
            )
        }

        val mergedHeaders = LinkedHashMap(IptvSourcePolicy.parseHttpHeadersJson(stream.httpHeadersJson))
        val hasUserAgent = mergedHeaders.keys.any { it.equals("User-Agent", ignoreCase = true) }
        if (!hasUserAgent && playlist.customUserAgent.isNotBlank()) {
            mergedHeaders["User-Agent"] = playlist.customUserAgent.trim()
        }

        return ResolvedPlaybackTarget(
            streamUrl = resolvedUrl,
            httpHeaders = mergedHeaders,
            isLive = stream.streamType.equals("live", ignoreCase = true) && catchupStartEpoch == null
        )
    }

    private fun validateLocalM3u(playlist: PlaylistEntity): SourceValidationResult {
        val path = playlist.localFilePath.trim()
        if (path.isEmpty()) {
            return SourceValidationResult(
                isValid = false,
                statusMessage = "Local M3U file path is empty",
                errorCode = "LOCAL_FILE_MISSING"
            )
        }
        val file = File(path)
        if (!file.exists() || !file.canRead() || file.length() <= 0L) {
            return SourceValidationResult(
                isValid = false,
                normalizedEndpoint = path,
                statusMessage = "Local M3U file cannot be read or is empty",
                errorCode = "LOCAL_FILE_UNREADABLE"
            )
        }
        return try {
            FileInputStream(file).use { raw ->
                probeM3uStream(raw, normalizedEndpoint = file.absolutePath)
            }
        } catch (e: Throwable) {
            SourceValidationResult(
                isValid = false,
                normalizedEndpoint = path,
                statusMessage = e.message ?: "Failed to read local M3U file",
                errorCode = "LOCAL_FILE_PARSE_ERROR"
            )
        }
    }

    private fun validateRemoteM3u(playlist: PlaylistEntity): SourceValidationResult {
        val url = playlist.serverUrl.trim()
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            return SourceValidationResult(
                isValid = false,
                normalizedEndpoint = url,
                statusMessage = "M3U URL must start with http:// or https://",
                errorCode = "INVALID_URL_SCHEME"
            )
        }
        val requestBuilder = Request.Builder().url(url).get()
        if (playlist.customUserAgent.isNotBlank()) {
            requestBuilder.header("User-Agent", playlist.customUserAgent.trim())
        }
        return try {
            okHttpClient.newCall(requestBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    return SourceValidationResult(
                        isValid = false,
                        normalizedEndpoint = url,
                        statusMessage = "Server returned HTTP ${response.code}",
                        errorCode = "HTTP_${response.code}"
                    )
                }
                val contentType = response.header("Content-Type").orEmpty()
                if (contentType.contains("text/html", ignoreCase = true)) {
                    return SourceValidationResult(
                        isValid = false,
                        normalizedEndpoint = url,
                        statusMessage = "Endpoint returned HTML instead of an M3U playlist",
                        errorCode = "HTML_CONTENT_TYPE"
                    )
                }
                val bodyStream = response.body?.byteStream()
                    ?: return SourceValidationResult(
                        isValid = false,
                        normalizedEndpoint = url,
                        statusMessage = "Empty response body",
                        errorCode = "EMPTY_RESPONSE_BODY"
                    )
                bodyStream.use { raw ->
                    probeM3uStream(raw, normalizedEndpoint = url)
                }
            }
        } catch (e: Throwable) {
            SourceValidationResult(
                isValid = false,
                normalizedEndpoint = url,
                statusMessage = e.message ?: "Network error validating M3U URL",
                errorCode = "NETWORK_ERROR"
            )
        }
    }

    private fun probeM3uStream(rawStream: InputStream, normalizedEndpoint: String): SourceValidationResult {
        var sampleCount = 0
        val summary = M3uStreamingParser.parse(LimitedProbeInputStream(rawStream, maxEntries = PROBE_ENTRY_LIMIT)) {
            sampleCount++
        }
        val valid = summary.header.isValidM3u && sampleCount > 0
        return SourceValidationResult(
            isValid = valid,
            normalizedEndpoint = normalizedEndpoint,
            detectedEpgUrl = summary.header.epgUrl,
            sampleEntryCount = sampleCount,
            statusMessage = if (valid) {
                "Valid M3U playlist ($sampleCount+ entries detected)"
            } else {
                summary.header.rejectionReason ?: "No playable M3U entries found"
            },
            errorCode = if (valid) null else (summary.header.rejectionReason ?: "EMPTY_PLAYLIST")
        )
    }

    private fun buildDeterministicCategoryId(categoryType: String, cleanGroupName: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$categoryType|${cleanGroupName.trim().lowercase(Locale.US)}".toByteArray(Charsets.UTF_8))
        val hex = StringBuilder(12)
        for (i in 0 until 6) {
            hex.append(String.format(Locale.US, "%02x", digest[i].toInt() and 0xFF))
        }
        return "m3u_${categoryType.lowercase(Locale.US)}_$hex"
    }

    /**
     * Bounds validation probing to the first [maxEntries] `#EXTINF:` directives so leading blank
     * or malformed lines never truncate the probe prematurely (F-18).
     */
    private class LimitedProbeInputStream(
        private val delegate: InputStream,
        private val maxEntries: Int
    ) : InputStream() {
        private val prefixBuffer = ByteArray(8)
        private var prefixLen = 0
        private var extInfLinesSeen = 0
        private var atLineStart = true
        private var limitReached = false

        override fun read(): Int {
            if (limitReached) return -1
            val b = delegate.read()
            if (b == -1) return -1
            trackByte(b)
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (limitReached) return -1
            val count = delegate.read(b, off, len)
            if (count <= 0) return count
            for (i in 0 until count) {
                trackByte(b[off + i].toInt() and 0xFF)
                if (limitReached) {
                    return i + 1
                }
            }
            return count
        }

        private fun trackByte(byteVal: Int) {
            if (byteVal == '\n'.code) {
                atLineStart = true
                prefixLen = 0
                return
            }
            if (byteVal == '\r'.code) return

            if (atLineStart) {
                if (prefixLen == 0 && (byteVal == ' '.code || byteVal == '\t'.code || byteVal == 0xEF || byteVal == 0xBB || byteVal == 0xBF)) {
                    return
                }
                if (prefixLen < prefixBuffer.size) {
                    prefixBuffer[prefixLen++] = byteVal.toByte()
                    if (prefixLen == prefixBuffer.size) {
                        atLineStart = false
                        if (matchesExtInfPrefix(prefixBuffer)) {
                            extInfLinesSeen++
                            if (extInfLinesSeen > maxEntries) {
                                limitReached = true
                            }
                        }
                    }
                }
            }
        }

        private fun matchesExtInfPrefix(buf: ByteArray): Boolean {
            val expected = EXTINF_PREFIX_UPPER
            for (i in expected.indices) {
                var ch = buf[i].toInt() and 0xFF
                if (ch in 'a'.code..'z'.code) ch -= 32
                if (ch != expected[i]) return false
            }
            return true
        }
    }

    companion object {
        private const val PROBE_ENTRY_LIMIT = 50
        private val EXTINF_PREFIX_UPPER = intArrayOf(
            '#'.code, 'E'.code, 'X'.code, 'T'.code, 'I'.code, 'N'.code, 'F'.code, ':'.code
        )
    }
}
