package com.example.data.remote

import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.example.data.model.CategoryEntity
import com.example.data.model.EpgProgramEntity
import com.example.data.model.StreamEntity
import com.example.data.model.VodGroupingNormalizer
import com.example.data.sync.CatalogDiffEngine
import com.example.util.SecurityManager
import com.squareup.moshi.JsonReader
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dispatcher
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class StreamCatalogResult(
    val totalProcessed: Int,
    val completedCleanly: Boolean,
    val notModified: Boolean,
    val skippedAdult: Int
)

class XtreamClient(
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .dispatcher(
            Dispatcher().apply {
                maxRequests = 8
                maxRequestsPerHost = 2
            }
        )
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(150, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {
    private val moshi = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()

    private val authAdapter = moshi.adapter(XtreamAuthResponse::class.java)
    private val epgAdapter = moshi.adapter(XtreamShortEpgResponse::class.java)

    private val inFlightSeriesDetails = ConcurrentHashMap<String, CompletableDeferred<SeriesDetails>>()
    private val inFlightVodMovieDetails = ConcurrentHashMap<String, CompletableDeferred<VodMovieDetails>>()

    internal fun maxRequestsPerHost(): Int = okHttpClient.dispatcher.maxRequestsPerHost

    private suspend fun <T> executeSingleFlight(
        inFlightMap: ConcurrentHashMap<String, CompletableDeferred<T>>,
        key: String,
        block: suspend () -> T
    ): T {
        val newDeferred = CompletableDeferred<T>()
        val existing = inFlightMap.putIfAbsent(key, newDeferred)
        if (existing != null) {
            return existing.await()
        }
        return try {
            val result = block()
            newDeferred.complete(result)
            result
        } catch (t: Throwable) {
            newDeferred.completeExceptionally(t)
            throw t
        } finally {
            inFlightMap.remove(key, newDeferred)
        }
    }

    /**
     * Authenticates with Xtream Codes server and fetches account & server metadata.
     * Supports HTTPS-first connection fallback when a bare hostname is entered,
     * strict HttpUrl encoding, and credential log redaction.
     */
    suspend fun authenticate(
        serverUrl: String,
        username: String,
        password: String
    ): Result<XtreamAuthResponse> = withContext(Dispatchers.IO) {
        val plainPassword = SecurityManager.decryptCredential(password)
        val candidates = SecurityManager.buildHttpsFirstCandidateUrls(serverUrl)
        if (candidates.isEmpty()) {
            return@withContext Result.failure(IOException("Invalid server URL. Please enter a valid http:// or https:// address."))
        }

        var lastError: Exception = IOException("Unable to reach IPTV server")
        for (candidateBaseUrl in candidates) {
            val targetUrl = buildPlayerApiUrl(
                serverUrl = candidateBaseUrl,
                username = username,
                password = plainPassword
            ) ?: continue

            try {
                val request = Request.Builder()
                    .url(targetUrl)
                    .header("User-Agent", USER_AGENT)
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        lastError = IOException("Server error HTTP ${response.code}")
                        return@use
                    }
                    val bodyStr = response.body?.string()
                    if (bodyStr.isNullOrBlank()) {
                        lastError = IOException("Empty response from server")
                        return@use
                    }
                    val authRes = authAdapter.fromJson(bodyStr)
                    if (authRes?.userInfo == null || authRes.userInfo.auth == 0) {
                        val msg = authRes?.userInfo?.message ?: "Invalid username or password"
                        return@withContext Result.failure(IOException(msg))
                    }
                    return@withContext Result.success(authRes.copy(resolvedServerUrl = candidateBaseUrl))
                }
            } catch (e: Exception) {
                val safeMsg = SecurityManager.redactSensitiveText(e.message, username, plainPassword)
                Log.w("XtreamClient", "Auth attempt failed for $candidateBaseUrl: $safeMsg")
                lastError = IOException(safeMsg)
            }
        }

        Result.failure(lastError)
    }

    /**
     * Fetches categories using streaming JSON reader to handle any number of categories efficiently.
     */
    suspend fun fetchCategories(
        serverUrl: String,
        username: String,
        password: String,
        action: String, // get_live_categories, get_vod_categories, get_series_categories
        categoryType: String, // "LIVE", "MOVIE", "SERIES"
        playlistId: Long
    ): List<CategoryEntity> = fetchCategoriesWithAdultIds(
        serverUrl = serverUrl,
        username = username,
        password = password,
        action = action,
        categoryType = categoryType,
        playlistId = playlistId
    ).first

    /**
     * Fetches categories while also returning any adult/+18 category IDs discovered in the
     * provider payload so downstream stream ingestion can safely exclude adult categories
     * without dropping valid items assigned to unlisted secondary category IDs.
     */
    suspend fun fetchCategoriesWithAdultIds(
        serverUrl: String,
        username: String,
        password: String,
        action: String, // get_live_categories, get_vod_categories, get_series_categories
        categoryType: String, // "LIVE", "MOVIE", "SERIES"
        playlistId: Long
    ): Pair<List<CategoryEntity>, Set<String>> = withContext(Dispatchers.IO) {
        val plainPassword = SecurityManager.decryptCredential(password)
        val targetUrl = buildPlayerApiUrl(
            serverUrl = serverUrl,
            username = username,
            password = plainPassword,
            queryParams = mapOf("action" to action)
        ) ?: return@withContext Pair(emptyList(), emptySet())

        val categories = mutableListOf<CategoryEntity>()
        val adultCategoryIds = HashSet<String>()
        try {
            val request = Request.Builder()
                .url(targetUrl)
                .header("User-Agent", USER_AGENT)
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful || response.body == null) return@withContext Pair(emptyList(), emptySet())
                val reader = JsonReader.of(response.body!!.source())
                if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
                    reader.beginArray()
                    while (reader.hasNext()) {
                        if (reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                            var catId = ""
                            var catName = ""
                            try {
                                reader.beginObject()
                                while (reader.hasNext()) {
                                    when (reader.nextName()) {
                                        "category_id" -> catId = readSafeString(reader).trim()
                                        "category_name" -> catName = readSafeString(reader).trim()
                                        else -> reader.skipValue()
                                    }
                                }
                                reader.endObject()
                                if (catId.isNotEmpty() && catName.isNotEmpty()) {
                                    if (SecurityManager.isAdultContent(catName)) {
                                        adultCategoryIds.add(catId)
                                    } else {
                                        categories.add(
                                            CategoryEntity(
                                                playlistId = playlistId,
                                                categoryId = catId,
                                                categoryName = catName,
                                                type = categoryType
                                            )
                                        )
                                    }
                                }
                            } catch (_: Exception) {
                                skipRestOfObject(reader)
                            }
                        } else {
                            reader.skipValue()
                        }
                    }
                    reader.endArray()
                }
            }
        } catch (e: Exception) {
            val safeMsg = SecurityManager.redactSensitiveText(e.message, username, plainPassword)
            Log.e("XtreamClient", "Failed to fetch categories ($action): $safeMsg")
        }
        Pair(categories, adultCategoryIds)
    }

    /**
     * Stage 1 streaming ingestion: parses catalog items directly in bounded batches,
     * supports conditional HTTP caching (`If-None-Match` / `If-Modified-Since` / HTTP 304),
     * optional category scoping (`category_id`), Okio byte-progress telemetry, and computes
     * 64-bit FNV-1a `metadataHash`, `releaseYear`, `canonicalGroupKey`, and `versionTag`
     * on the fly so Stage 2 grouping can run 100% read-only on `streams`.
     */
    suspend fun streamCatalogEntries(
        serverUrl: String,
        username: String,
        password: String,
        action: String, // get_live_streams, get_vod_streams, get_series
        streamType: String, // "live", "movie", "series"
        playlistId: Long,
        batchSize: Int = 2000,
        categoryNameMap: Map<String, String> = emptyMap(),
        categoryId: String? = null,
        etag: String? = null,
        lastModified: String? = null,
        onHttpMeta: ((contentLength: Long, etag: String?, lastModified: String?, notModified: Boolean) -> Unit)? = null,
        onBytesRead: ((Long) -> Unit)? = null,
        existingHashes: Map<Long, Long> = emptyMap(),
        onUnchangedBatch: (suspend (seenIds: List<Long>) -> Unit)? = null,
        onBatchReady: suspend (List<StreamEntity>, Int) -> Unit
    ): StreamCatalogResult = withContext(Dispatchers.IO) {
        val plainPassword = SecurityManager.decryptCredential(password)
        val queryParams = LinkedHashMap<String, String>(2)
        queryParams["action"] = action
        if (!categoryId.isNullOrBlank()) {
            queryParams["category_id"] = categoryId.trim()
        }
        val targetUrl = buildPlayerApiUrl(
            serverUrl = serverUrl,
            username = username,
            password = plainPassword,
            queryParams = queryParams
        ) ?: throw IOException("Invalid server URL for $action")

        var totalProcessed = 0
        var skippedAdult = 0
        var completedCleanly = false
        var notModified = false
        val effectiveBatchSize = batchSize.coerceAtLeast(100)
        val currentBatch = ArrayList<StreamEntity>(effectiveBatchSize)
        val unchangedBatch = ArrayList<Long>(2_000)
        val hasExistingHashes = existingHashes.isNotEmpty()
        val defaultExt = if (streamType == "live") "ts" else "mp4"

        try {
            val requestBuilder = Request.Builder()
                .url(targetUrl)
                .header("User-Agent", USER_AGENT)
            if (!etag.isNullOrBlank()) {
                requestBuilder.header("If-None-Match", etag.trim())
            }
            if (!lastModified.isNullOrBlank()) {
                requestBuilder.header("If-Modified-Since", lastModified.trim())
            }
            val request = requestBuilder.build()

            okHttpClient.newCall(request).execute().use { response ->
                if (response.code == 304) {
                    onHttpMeta?.invoke(
                        -1L,
                        response.header("ETag") ?: etag,
                        response.header("Last-Modified") ?: lastModified,
                        true
                    )
                    notModified = true
                    completedCleanly = true
                    return@use
                }
                if (!response.isSuccessful || response.body == null) {
                    throw IOException("Failed to fetch $action (HTTP ${response.code})")
                }

                val responseBody = response.body!!
                val contentLength = responseBody.contentLength()
                onHttpMeta?.invoke(
                    contentLength,
                    response.header("ETag"),
                    response.header("Last-Modified"),
                    false
                )

                val bufferedSource = if (onBytesRead != null) {
                    object : ForwardingSource(responseBody.source()) {
                        private var totalBytes = 0L
                        private var lastReportedBytes = 0L

                        override fun read(sink: Buffer, byteCount: Long): Long {
                            val bytesRead = super.read(sink, byteCount)
                            if (bytesRead > 0L) {
                                totalBytes += bytesRead
                                if (totalBytes - lastReportedBytes >= 65_536L) {
                                    lastReportedBytes = totalBytes
                                    onBytesRead.invoke(totalBytes)
                                }
                            } else if (bytesRead == -1L && totalBytes > lastReportedBytes) {
                                lastReportedBytes = totalBytes
                                onBytesRead.invoke(totalBytes)
                            }
                            return bytesRead
                        }
                    }.buffer()
                } else {
                    responseBody.source()
                }

                val reader = JsonReader.of(bufferedSource)
                if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
                    reader.beginArray()
                    while (reader.hasNext()) {
                        if (reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                            var streamId = 0L
                            var itemCategoryId = ""
                            var name = ""
                            var streamIcon = ""
                            var epgChannelId = ""
                            var rating10Raw = ""
                            var rating5Raw = ""
                            var tvArchive = 0
                            var tvArchiveDuration = 0
                            var containerExt = defaultExt
                            var isAdult = "0"
                            var tmdbId = ""
                            var addedEpoch = 0L
                            var genres = ""
                            var rawYear = ""

                            try {
                                reader.beginObject()
                                while (reader.hasNext()) {
                                    when (reader.nextName()) {
                                        "stream_id", "series_id" -> streamId = readSafeLong(reader)
                                        "category_id" -> {
                                            val parsedCat = readSafeString(reader).trim()
                                            if (parsedCat.isNotEmpty() && !parsedCat.equals("null", ignoreCase = true)) {
                                                itemCategoryId = parsedCat
                                            }
                                        }
                                        "category_ids" -> {
                                            if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
                                                reader.beginArray()
                                                while (reader.hasNext()) {
                                                    val cid = readSafeString(reader).trim()
                                                    if (itemCategoryId.isBlank() && cid.isNotEmpty() && !cid.equals("null", ignoreCase = true)) {
                                                        itemCategoryId = cid
                                                    }
                                                }
                                                reader.endArray()
                                            } else {
                                                val cid = readSafeString(reader).trim()
                                                if (itemCategoryId.isBlank() && cid.isNotEmpty() && !cid.equals("null", ignoreCase = true)) {
                                                    itemCategoryId = cid
                                                }
                                            }
                                        }
                                        "name", "title" -> name = readSafeString(reader).trim()
                                        "stream_icon", "cover" -> streamIcon = readSafeString(reader)
                                        "epg_channel_id" -> epgChannelId = readSafeString(reader)
                                        "rating" -> rating10Raw = readSafeString(reader)
                                        "rating_5based" -> rating5Raw = readSafeString(reader)
                                        "tv_archive" -> tvArchive = readSafeInt(reader)
                                        "tv_archive_duration" -> tvArchiveDuration = readSafeInt(reader)
                                        "is_adult" -> isAdult = readSafeString(reader)
                                        "tmdb", "tmdb_id" -> tmdbId = readSafeString(reader).trim()
                                        "added", "last_modified" -> addedEpoch = readSafeLong(reader)
                                        "genre" -> genres = readSafeString(reader).trim()
                                        "year", "releaseDate", "release_date" -> rawYear = readSafeString(reader).trim()
                                        "container_extension" -> {
                                            val ext = readSafeString(reader)
                                            if (ext.isNotEmpty()) {
                                                containerExt = SecurityManager.sanitizeContainerExtension(ext, defaultExt)
                                            }
                                        }
                                        else -> reader.skipValue()
                                    }
                                }
                                reader.endObject()

                                if (streamId > 0 && name.isNotEmpty()) {
                                    if (SecurityManager.isAdultContent(name, categoryName = null, isAdultFlag = isAdult)) {
                                        skippedAdult++
                                    } else {
                                        val cleanTmdbId = tmdbId
                                            .takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) && it != "0" }
                                            .orEmpty()
                                        val (normalizedRatingStr, ratingNum) = VodGroupingNormalizer.normalizeRatingToTenScale(
                                            rawRating10 = rating10Raw,
                                            rawRating5 = rating5Raw
                                        )
                                        // Zero-regex hash-first short-circuit on raw primitive fields
                                        val metadataHash = CatalogDiffEngine.computeMetadataHash(
                                            name = name,
                                            categoryId = itemCategoryId,
                                            streamIcon = streamIcon,
                                            rating = normalizedRatingStr,
                                            tmdbId = cleanTmdbId,
                                            addedEpoch = addedEpoch,
                                            genres = genres,
                                            containerExtension = containerExt
                                        )

                                        if (hasExistingHashes && existingHashes[streamId] == metadataHash) {
                                            unchangedBatch.add(streamId)
                                            totalProcessed++
                                            if (unchangedBatch.size >= 2_000) {
                                                onUnchangedBatch?.invoke(ArrayList(unchangedBatch))
                                                unchangedBatch.clear()
                                            }
                                        } else {
                                            val isLive = streamType == "live"
                                            val yearInt = if (isLive) {
                                                0
                                            } else {
                                                extractFastReleaseYear(name, rawYear)
                                            }
                                            val computedGroupKey = if (isLive) {
                                                "live_$streamId"
                                            } else {
                                                VodGroupingNormalizer.computeCanonicalGroupKey(
                                                    streamType = streamType,
                                                    rawName = name,
                                                    tmdbId = cleanTmdbId,
                                                    releaseYear = yearInt,
                                                    streamId = streamId,
                                                    posterUrl = streamIcon
                                                )
                                            }
                                            val computedVersionTag = if (isLive) {
                                                ""
                                            } else {
                                                VodGroupingNormalizer.extractVersionTagWithCategory(
                                                    rawName = name,
                                                    categoryName = categoryNameMap[itemCategoryId].orEmpty()
                                                )
                                            }

                                            currentBatch.add(
                                                StreamEntity(
                                                    playlistId = playlistId,
                                                    streamId = streamId,
                                                    categoryId = itemCategoryId,
                                                    name = name,
                                                    streamType = streamType,
                                                    streamIcon = streamIcon,
                                                    epgChannelId = epgChannelId,
                                                    rating = normalizedRatingStr,
                                                    tvArchive = tvArchive,
                                                    tvArchiveDuration = tvArchiveDuration,
                                                    containerExtension = containerExt,
                                                    tmdbId = cleanTmdbId,
                                                    canonicalGroupKey = computedGroupKey,
                                                    versionTag = computedVersionTag,
                                                    addedEpoch = addedEpoch,
                                                    ratingNumeric = ratingNum,
                                                    releaseYear = yearInt,
                                                    genres = genres,
                                                    metadataHash = metadataHash
                                                )
                                            )
                                            totalProcessed++

                                            if (currentBatch.size >= effectiveBatchSize) {
                                                onBatchReady(ArrayList(currentBatch), totalProcessed)
                                                currentBatch.clear()
                                            }
                                        }
                                    }
                                }
                            } catch (_: Exception) {
                                skipRestOfObject(reader)
                            }
                        } else {
                            reader.skipValue()
                        }
                    }
                    reader.endArray()

                    if (unchangedBatch.isNotEmpty()) {
                        onUnchangedBatch?.invoke(ArrayList(unchangedBatch))
                        unchangedBatch.clear()
                    }
                    if (currentBatch.isNotEmpty()) {
                        onBatchReady(ArrayList(currentBatch), totalProcessed)
                        currentBatch.clear()
                    }
                    completedCleanly = true
                }
            }
        } catch (e: Exception) {
            completedCleanly = false
            val safeMsg = SecurityManager.redactSensitiveText(e.message, username, plainPassword)
            Log.e("XtreamClient", "Error streaming catalog ($action): $safeMsg")
            if (unchangedBatch.isNotEmpty()) {
                runCatching { onUnchangedBatch?.invoke(ArrayList(unchangedBatch)) }
                unchangedBatch.clear()
            }
            if (currentBatch.isNotEmpty()) {
                runCatching { onBatchReady(ArrayList(currentBatch), totalProcessed) }
                currentBatch.clear()
            }
            if (totalProcessed == 0) {
                val errMessage = if (safeMsg.contains(action)) safeMsg else "Failed to fetch $action: $safeMsg"
                throw IOException(errMessage, e)
            }
        }
        StreamCatalogResult(
            totalProcessed = totalProcessed,
            completedCleanly = completedCleanly,
            notModified = notModified,
            skippedAdult = skippedAdult
        )
    }

    /**
     * Zero-regex fast primitive release-year extractor for Stage 1 HTTP streaming.
     * Scans explicit [rawYearField] first, then falls back to bracketed/trailing 4-digit years in [rawName].
     */
    private fun extractFastReleaseYear(rawName: String, rawYearField: String): Int {
        fun findFourDigitYear(text: String, scanBackward: Boolean): Int {
            val len = text.length
            if (len < 4) return 0
            val range = if (scanBackward) (len - 4 downTo 0) else (0..len - 4)
            for (i in range) {
                val c0 = text[i]
                if (c0 != '1' && c0 != '2') continue
                val c1 = text[i + 1]
                val c2 = text[i + 2]
                val c3 = text[i + 3]
                if (c1 !in '0'..'9' || c2 !in '0'..'9' || c3 !in '0'..'9') continue
                val prevIsDigit = i > 0 && text[i - 1] in '0'..'9'
                val nextIsDigit = (i + 4) < len && text[i + 4] in '0'..'9'
                if (prevIsDigit || nextIsDigit) continue
                val year = (c0 - '0') * 1000 + (c1 - '0') * 100 + (c2 - '0') * 10 + (c3 - '0')
                if (year in 1920..2030) return year
            }
            return 0
        }

        if (rawYearField.isNotBlank()) {
            val explicit = findFourDigitYear(rawYearField, scanBackward = false)
            if (explicit > 0) return explicit
        }
        if (rawName.isNotBlank()) {
            return findFourDigitYear(rawName, scanBackward = true)
        }
        return 0
    }

    /**
     * Fetches short EPG data for a given stream ID.
     */
    suspend fun fetchShortEpg(
        serverUrl: String,
        username: String,
        password: String,
        streamId: Long,
        playlistId: Long
    ): List<EpgProgramEntity> = withContext(Dispatchers.IO) {
        val plainPassword = SecurityManager.decryptCredential(password)
        val targetUrl = buildPlayerApiUrl(
            serverUrl = serverUrl,
            username = username,
            password = plainPassword,
            queryParams = mapOf(
                "action" to "get_short_epg",
                "stream_id" to streamId.toString(),
                "limit" to "10"
            )
        ) ?: return@withContext emptyList()

        val programs = mutableListOf<EpgProgramEntity>()
        try {
            val request = Request.Builder()
                .url(targetUrl)
                .header("User-Agent", USER_AGENT)
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful || response.body == null) return@withContext emptyList()
                val bodyStr = response.body?.string() ?: return@withContext emptyList()
                val epgData = epgAdapter.fromJson(bodyStr)
                val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

                epgData?.epgListings?.forEach { item ->
                    var decodedTitle = item.title ?: "Program"
                    if (decodedTitle.startsWith("=") || isBase64(decodedTitle)) {
                        try {
                            val decodedBytes = Base64.decode(decodedTitle, Base64.DEFAULT)
                            decodedTitle = String(decodedBytes, Charsets.UTF_8)
                        } catch (_: Exception) {}
                    }

                    var startEpoch = 0L
                    var stopEpoch = 0L

                    if (!item.startTimestamp.isNullOrEmpty()) {
                        startEpoch = item.startTimestamp.toLongOrNull() ?: 0L
                    } else if (!item.start.isNullOrEmpty()) {
                        startEpoch = try { sdf.parse(item.start)?.time?.div(1000) ?: 0L } catch (_: Exception) { 0L }
                    }

                    if (!item.stopTimestamp.isNullOrEmpty()) {
                        stopEpoch = item.stopTimestamp.toLongOrNull() ?: 0L
                    } else if (!item.end.isNullOrEmpty()) {
                        stopEpoch = try { sdf.parse(item.end)?.time?.div(1000) ?: 0L } catch (_: Exception) { 0L }
                    }

                    programs.add(
                        EpgProgramEntity(
                            playlistId = playlistId,
                            streamId = streamId,
                            title = decodedTitle,
                            description = item.description ?: "",
                            startEpoch = startEpoch,
                            endEpoch = stopEpoch
                        )
                    )
                }
            }
        } catch (e: Exception) {
            val safeMsg = SecurityManager.redactSensitiveText(e.message, username, plainPassword)
            Log.e("XtreamClient", "Failed to fetch EPG for stream $streamId: $safeMsg")
        }
        programs
    }

    /**
     * Fetches full Series metadata, seasons, and episodes from get_series_info.
     */
    suspend fun fetchSeriesDetails(
        serverUrl: String,
        username: String,
        password: String,
        seriesId: Long,
        fallbackTitle: String,
        fallbackCover: String,
        fallbackRating: String
    ): SeriesDetails {
        val plainPassword = SecurityManager.decryptCredential(password)
        val targetUrl = buildPlayerApiUrl(
            serverUrl = serverUrl,
            username = username,
            password = plainPassword,
            queryParams = mapOf(
                "action" to "get_series_info",
                "series_id" to seriesId.toString()
            )
        )
        val singleFlightKey = targetUrl?.toString()
            ?: "series:${serverUrl.trim().lowercase(Locale.US)}:${username.trim()}:$seriesId"

        return executeSingleFlight(inFlightSeriesDetails, singleFlightKey) {
            withContext(Dispatchers.IO) {
                fetchSeriesDetailsInternal(
                    targetUrl = targetUrl,
                    username = username,
                    plainPassword = plainPassword,
                    seriesId = seriesId,
                    fallbackTitle = fallbackTitle,
                    fallbackCover = fallbackCover,
                    fallbackRating = fallbackRating
                )
            }
        }
    }

    private fun fetchSeriesDetailsInternal(
        targetUrl: HttpUrl?,
        username: String,
        plainPassword: String,
        seriesId: Long,
        fallbackTitle: String,
        fallbackCover: String,
        fallbackRating: String
    ): SeriesDetails {
        var title = fallbackTitle
        var cover = fallbackCover
        var plot = ""
        var genre = ""
        var cast = ""
        var releaseDate = ""
        var rating = fallbackRating
        var imdbId = ""
        var tmdbId = ""
        val episodesBySeason = linkedMapOf<Int, MutableList<SeriesEpisode>>()

        if (targetUrl != null) {
            try {
                val request = Request.Builder()
                    .url(targetUrl)
                    .header("User-Agent", USER_AGENT)
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful && response.body != null) {
                        val reader = JsonReader.of(response.body!!.source())
                        if (reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                            reader.beginObject()
                            while (reader.hasNext()) {
                                when (reader.nextName()) {
                                    "info" -> {
                                        if (reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                                            reader.beginObject()
                                            while (reader.hasNext()) {
                                                when (reader.nextName()) {
                                                    "name", "title" -> {
                                                        val s = readSafeString(reader)
                                                        if (s.isNotBlank()) title = s
                                                    }
                                                    "cover", "backdrop_path" -> {
                                                        val s = readSafeString(reader)
                                                        if (s.isNotBlank()) cover = s
                                                    }
                                                    "plot" -> plot = readSafeString(reader)
                                                    "genre" -> genre = readSafeString(reader)
                                                    "cast" -> cast = readSafeString(reader)
                                                    "releaseDate", "release_date" -> releaseDate = readSafeString(reader)
                                                    "rating", "rating_5based" -> {
                                                        val r = readSafeString(reader)
                                                        if (r.isNotBlank()) rating = r
                                                    }
                                                    "imdb_id", "imdb" -> {
                                                        val v = readSafeString(reader).trim()
                                                        if (v.startsWith("tt", ignoreCase = true)) {
                                                            imdbId = v
                                                        }
                                                    }
                                                    "tmdb_id", "tmdb" -> {
                                                        val v = readSafeString(reader).trim()
                                                        if (v.isNotEmpty() && v != "0" && v != "null") {
                                                            if (v.startsWith("tt", ignoreCase = true)) {
                                                                imdbId = v
                                                            } else {
                                                                tmdbId = v
                                                            }
                                                        }
                                                    }
                                                    else -> reader.skipValue()
                                                }
                                            }
                                            reader.endObject()
                                        } else {
                                            reader.skipValue()
                                        }
                                    }
                                    "episodes" -> {
                                        when (reader.peek()) {
                                            JsonReader.Token.BEGIN_OBJECT -> {
                                                reader.beginObject()
                                                while (reader.hasNext()) {
                                                    val seasonKey = reader.nextName()
                                                    val seasonNum = seasonKey.toIntOrNull() ?: 1
                                                    val parsed = parseEpisodesArray(reader, seasonNum, cover)
                                                    if (parsed.isNotEmpty()) {
                                                        episodesBySeason.getOrPut(seasonNum) { mutableListOf() }.addAll(parsed)
                                                    }
                                                }
                                                reader.endObject()
                                            }
                                            JsonReader.Token.BEGIN_ARRAY -> {
                                                reader.beginArray()
                                                var idxSeason = 1
                                                while (reader.hasNext()) {
                                                    val parsed = parseEpisodesArray(reader, idxSeason, cover)
                                                    if (parsed.isNotEmpty()) {
                                                        val sNum = parsed.first().seasonNumber.takeIf { it > 0 } ?: idxSeason
                                                        episodesBySeason.getOrPut(sNum) { mutableListOf() }.addAll(parsed)
                                                    }
                                                    idxSeason++
                                                }
                                                reader.endArray()
                                            }
                                            else -> reader.skipValue()
                                        }
                                    }
                                    else -> reader.skipValue()
                                }
                            }
                            reader.endObject()
                        }
                    }
                }
            } catch (e: Exception) {
                val safeMsg = SecurityManager.redactSensitiveText(e.message, username, plainPassword)
                Log.e("XtreamClient", "Failed to fetch series details for $seriesId: $safeMsg")
            }
        }

        val seasons = if (episodesBySeason.isNotEmpty()) {
            episodesBySeason.entries
                .sortedBy { it.key }
                .map { (seasonNum, epList) ->
                    SeriesSeason(
                        seasonNumber = seasonNum,
                        name = "Season $seasonNum",
                        episodes = epList.sortedBy { it.episodeNumber }
                    )
                }
        } else {
            listOf(
                SeriesSeason(
                    seasonNumber = 1,
                    name = "Season 1",
                    episodes = listOf(
                        SeriesEpisode(
                            episodeId = seriesId,
                            seasonNumber = 1,
                            episodeNumber = 1,
                            title = "$title - Episode 1",
                            containerExtension = "mp4",
                            duration = "45m",
                            plot = plot.ifBlank { "Stream episode directly from active Xtream server." },
                            thumbnail = cover,
                            rating = rating
                        )
                    )
                )
            )
        }

        var resolvedTmdbOrImdbId = imdbId.ifBlank { tmdbId }
        if (resolvedTmdbOrImdbId.isBlank()) {
            val subtitleHelper = WyzieSubtitleService(okHttpClient)
            val (cleanSeriesTitle, seriesYear) = subtitleHelper.cleanMediaTitle(title.ifBlank { fallbackTitle })
            val (tmdbImdb, tmdbNum) = subtitleHelper.resolveMediaIdsViaTmdb(
                cleanTitle = cleanSeriesTitle,
                year = seriesYear?.toString(),
                isSeries = true
            )
            resolvedTmdbOrImdbId = tmdbImdb ?: tmdbNum.orEmpty()
        }
        return SeriesDetails(
            seriesId = seriesId,
            title = title,
            coverUrl = cover,
            plot = plot,
            genre = genre,
            cast = cast,
            releaseDate = releaseDate,
            rating = rating,
            seasons = seasons,
            tmdbOrImdbId = resolvedTmdbOrImdbId
        )
    }

    /**
     * Fetches full Movie metadata (plot, cast, director, release year, duration, rating, backdrop)
     * from Xtream `get_vod_info`, with instant fallback to [StreamEntity] metadata.
     */
    suspend fun fetchVodMovieDetails(
        serverUrl: String,
        username: String,
        password: String,
        vodId: Long,
        fallbackTitle: String,
        fallbackCover: String,
        fallbackRating: String,
        fallbackExtension: String = "mp4"
    ): VodMovieDetails {
        val plainPassword = SecurityManager.decryptCredential(password)
        val targetUrl = buildPlayerApiUrl(
            serverUrl = serverUrl,
            username = username,
            password = plainPassword,
            queryParams = mapOf(
                "action" to "get_vod_info",
                "vod_id" to vodId.toString()
            )
        )
        val singleFlightKey = targetUrl?.toString()
            ?: "vod:${serverUrl.trim().lowercase(Locale.US)}:${username.trim()}:$vodId"

        return executeSingleFlight(inFlightVodMovieDetails, singleFlightKey) {
            withContext(Dispatchers.IO) {
                fetchVodMovieDetailsInternal(
                    targetUrl = targetUrl,
                    username = username,
                    plainPassword = plainPassword,
                    vodId = vodId,
                    fallbackTitle = fallbackTitle,
                    fallbackCover = fallbackCover,
                    fallbackRating = fallbackRating,
                    fallbackExtension = fallbackExtension
                )
            }
        }
    }

    private fun fetchVodMovieDetailsInternal(
        targetUrl: HttpUrl?,
        username: String,
        plainPassword: String,
        vodId: Long,
        fallbackTitle: String,
        fallbackCover: String,
        fallbackRating: String,
        fallbackExtension: String
    ): VodMovieDetails {
        var details = VodMovieDetails(
            vodId = vodId,
            title = fallbackTitle,
            coverUrl = fallbackCover,
            backdropUrl = "",
            rating = fallbackRating,
            containerExtension = fallbackExtension.ifBlank { "mp4" }
        )

        if (targetUrl != null) {
            try {
                val request = Request.Builder()
                    .url(targetUrl)
                    .header("User-Agent", USER_AGENT)
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful && response.body != null) {
                        val reader = JsonReader.of(response.body!!.source())
                        details = parseVodMovieDetailsJson(
                            reader = reader,
                            vodId = vodId,
                            fallbackTitle = fallbackTitle,
                            fallbackCover = fallbackCover,
                            fallbackRating = fallbackRating,
                            fallbackExtension = fallbackExtension
                        )
                    }
                }
            } catch (e: Exception) {
                val safeMsg = SecurityManager.redactSensitiveText(e.message, username, plainPassword)
                Log.w("XtreamClient", "Failed to fetch VOD movie details for $vodId: $safeMsg")
            }
        }

        // If Xtream returned blank plot, cast, or backdrop (or for M3U playlists), enrich from TMDb API v3
        if (details.plot.isBlank() || details.cast.isBlank() || details.backdropUrl.isBlank() || details.backdropUrl == fallbackCover) {
            details = enrichVodMovieDetailsWithTmdb(
                baseDetails = details,
                rawTitle = fallbackTitle
            )
        }

        if (details.backdropUrl.isBlank()) {
            details = details.copy(backdropUrl = details.coverUrl.ifBlank { fallbackCover })
        }

        return details
    }

    /**
     * Queries TMDb `/search/movie` + `/movie/{id}?append_to_response=credits` using `BuildConfig.TMDB_API_KEY`
     * when configured, populating 4K `backdrop_path` (`w1280`), `poster_path` (`w780`), `overview` (plot),
     * top 5 cast names, director name, `release_date`, `runtime`, and `vote_average` rating.
     */
    internal fun enrichVodMovieDetailsWithTmdb(
        baseDetails: VodMovieDetails,
        rawTitle: String
    ): VodMovieDetails {
        val tmdbKey = try {
            BuildConfig.TMDB_API_KEY.trim()
        } catch (_: Exception) {
            ""
        }
        if (tmdbKey.isEmpty() || tmdbKey.startsWith("YOUR_", ignoreCase = true) || tmdbKey == "null") {
            return baseDetails
        }

        return try {
            val subtitleHelper = WyzieSubtitleService(okHttpClient)
            val (cleanTitle, extractedYear) = subtitleHelper.cleanMediaTitle(rawTitle.ifBlank { baseDetails.title })
            val existingNumericTmdbId = baseDetails.tmdbOrImdbId.trim()
                .takeIf { it.isNotEmpty() && it.all { ch -> ch.isDigit() } && it != "0" }

            val resolvedTmdbId = existingNumericTmdbId ?: run {
                val encodedQuery = URLEncoder.encode(cleanTitle, "UTF-8")
                val yearQuery = if (extractedYear != null) "&year=$extractedYear" else ""
                val searchUrl = "https://api.themoviedb.org/3/search/movie?api_key=$tmdbKey&query=$encodedQuery$yearQuery"
                val searchBody = okHttpClient.newCall(
                    Request.Builder()
                        .url(searchUrl)
                        .header("User-Agent", USER_AGENT)
                        .header("Accept", "application/json")
                        .build()
                ).execute().use { resp ->
                    if (!resp.isSuccessful || resp.body == null) null else resp.body!!.string()
                }
                if (searchBody.isNullOrBlank()) null else subtitleHelper.parseTmdbSearchTopId(searchBody)
            } ?: return baseDetails

            val detailsUrl = "https://api.themoviedb.org/3/movie/$resolvedTmdbId?api_key=$tmdbKey&append_to_response=credits"
            val detailsBody = okHttpClient.newCall(
                Request.Builder()
                    .url(detailsUrl)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .build()
            ).execute().use { resp ->
                if (!resp.isSuccessful || resp.body == null) return baseDetails
                resp.body!!.string()
            }

            parseTmdbMovieDetailsWithCreditsJson(detailsBody, baseDetails)
        } catch (e: Exception) {
            Log.w("XtreamClient", "TMDb movie details enrichment failed: ${e.message}")
            baseDetails
        }
    }

    internal fun parseTmdbMovieDetailsWithCreditsJson(
        json: String,
        baseDetails: VodMovieDetails
    ): VodMovieDetails {
        return try {
            val root = JSONObject(json.trim())
            val backdropPath = root.optString("backdrop_path", "").trim()
                .takeIf { it.isNotEmpty() && it != "null" }
            val posterPath = root.optString("poster_path", "").trim()
                .takeIf { it.isNotEmpty() && it != "null" }
            val overview = root.optString("overview", "").trim()
            val releaseDate = root.optString("release_date", "").trim()
            val runtimeMins = root.optInt("runtime", 0)
            val voteAvg = root.optDouble("vote_average", 0.0)
            val imdbId = root.optString("imdb_id", "").trim()
                .takeIf { it.startsWith("tt", ignoreCase = true) }
            val tmdbId = root.optLong("id", 0L).takeIf { it > 0L }?.toString().orEmpty()

            val genresArr = root.optJSONArray("genres")
            val genresText = if (genresArr != null && genresArr.length() > 0) {
                buildList {
                    for (i in 0 until genresArr.length()) {
                        val name = genresArr.optJSONObject(i)?.optString("name", "")?.trim().orEmpty()
                        if (name.isNotBlank()) add(name)
                    }
                }.joinToString(", ")
            } else ""

            val creditsObj = root.optJSONObject("credits")
            val castArr = creditsObj?.optJSONArray("cast")
            val top5Cast = if (castArr != null && castArr.length() > 0) {
                buildList {
                    for (i in 0 until castArr.length().coerceAtMost(5)) {
                        val actorName = castArr.optJSONObject(i)?.optString("name", "")?.trim().orEmpty()
                        if (actorName.isNotBlank()) add(actorName)
                    }
                }.joinToString(", ")
            } else ""

            val crewArr = creditsObj?.optJSONArray("crew")
            var directorName = ""
            if (crewArr != null) {
                for (i in 0 until crewArr.length()) {
                    val member = crewArr.optJSONObject(i) ?: continue
                    if (member.optString("job", "").equals("Director", ignoreCase = true)) {
                        directorName = member.optString("name", "").trim()
                        if (directorName.isNotBlank()) break
                    }
                }
            }

            val fullBackdropUrl = if (!backdropPath.isNullOrBlank()) {
                "https://image.tmdb.org/t/p/w1280${if (backdropPath.startsWith("/")) backdropPath else "/$backdropPath"}"
            } else ""
            val fullPosterUrl = if (!posterPath.isNullOrBlank()) {
                "https://image.tmdb.org/t/p/w780${if (posterPath.startsWith("/")) posterPath else "/$posterPath"}"
            } else ""

            baseDetails.copy(
                coverUrl = baseDetails.coverUrl.ifBlank { fullPosterUrl },
                backdropUrl = if (baseDetails.backdropUrl.isBlank() || baseDetails.backdropUrl == baseDetails.coverUrl) {
                    fullBackdropUrl.ifBlank { baseDetails.backdropUrl.ifBlank { fullPosterUrl } }
                } else {
                    baseDetails.backdropUrl
                },
                plot = baseDetails.plot.ifBlank { overview },
                cast = baseDetails.cast.ifBlank { top5Cast },
                director = baseDetails.director.ifBlank { directorName },
                genre = baseDetails.genre.ifBlank { genresText },
                releaseDate = baseDetails.releaseDate.ifBlank { releaseDate },
                duration = baseDetails.duration.ifBlank {
                    if (runtimeMins > 0) "${runtimeMins}m" else ""
                },
                rating = if (baseDetails.rating.isBlank() || baseDetails.rating == "0" || baseDetails.rating == "0.0") {
                    if (voteAvg > 0.0) String.format(Locale.US, "%.1f", voteAvg) else baseDetails.rating
                } else {
                    baseDetails.rating
                },
                tmdbOrImdbId = baseDetails.tmdbOrImdbId.ifBlank { imdbId ?: tmdbId }
            )
        } catch (_: Exception) {
            baseDetails
        }
    }

    internal fun parseVodMovieDetailsJson(
        reader: JsonReader,
        vodId: Long,
        fallbackTitle: String,
        fallbackCover: String,
        fallbackRating: String,
        fallbackExtension: String = "mp4"
    ): VodMovieDetails {
        var title = fallbackTitle
        var cover = fallbackCover
        var backdrop = ""
        var plot = ""
        var cast = ""
        var director = ""
        var genre = ""
        var releaseDate = ""
        var duration = ""
        var rating = fallbackRating
        var ext = fallbackExtension.ifBlank { "mp4" }
        var imdbId = ""
        var tmdbId = ""

        try {
            if (reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "info" -> {
                            if (reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                                reader.beginObject()
                                while (reader.hasNext()) {
                                    when (reader.nextName()) {
                                        "name", "title", "o_name" -> {
                                            val s = readSafeString(reader).trim()
                                            if (s.isNotBlank()) title = s
                                        }
                                        "movie_image", "cover_big" -> {
                                            val s = readSafeString(reader).trim()
                                            if (s.isNotBlank()) cover = s
                                        }
                                        "backdrop_path" -> {
                                            when (reader.peek()) {
                                                JsonReader.Token.BEGIN_ARRAY -> {
                                                    reader.beginArray()
                                                    while (reader.hasNext()) {
                                                        val b = readSafeString(reader).trim()
                                                        if (backdrop.isBlank() && b.isNotBlank()) backdrop = b
                                                    }
                                                    reader.endArray()
                                                }
                                                else -> {
                                                    val b = readSafeString(reader).trim()
                                                    if (b.isNotBlank()) backdrop = b
                                                }
                                            }
                                        }
                                        "plot", "description" -> {
                                            val p = readSafeString(reader).trim()
                                            if (p.isNotBlank()) plot = p
                                        }
                                        "cast", "actors" -> {
                                            val c = readSafeString(reader).trim()
                                            if (c.isNotBlank()) cast = c
                                        }
                                        "director" -> {
                                            val d = readSafeString(reader).trim()
                                            if (d.isNotBlank()) director = d
                                        }
                                        "genre" -> {
                                            val g = readSafeString(reader).trim()
                                            if (g.isNotBlank()) genre = g
                                        }
                                        "releasedate", "release_date", "releaseDate" -> {
                                            val r = readSafeString(reader).trim()
                                            if (r.isNotBlank()) releaseDate = r
                                        }
                                        "duration" -> {
                                            val dur = readSafeString(reader).trim()
                                            if (dur.isNotBlank()) duration = dur
                                        }
                                        "rating", "rating_5based" -> {
                                            val rt = readSafeString(reader).trim()
                                            if (rt.isNotBlank() && rt != "0") rating = rt
                                        }
                                        "imdb_id", "imdb" -> {
                                            val v = readSafeString(reader).trim()
                                            if (v.startsWith("tt", ignoreCase = true)) imdbId = v
                                        }
                                        "tmdb_id", "tmdb" -> {
                                            val v = readSafeString(reader).trim()
                                            if (v.isNotEmpty() && v != "0" && v != "null") {
                                                if (v.startsWith("tt", ignoreCase = true)) imdbId = v else tmdbId = v
                                            }
                                        }
                                        else -> reader.skipValue()
                                    }
                                }
                                reader.endObject()
                            } else {
                                reader.skipValue()
                            }
                        }
                        "movie_data" -> {
                            if (reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                                reader.beginObject()
                                while (reader.hasNext()) {
                                    when (reader.nextName()) {
                                        "name" -> {
                                            val n = readSafeString(reader).trim()
                                            if (title.isBlank() && n.isNotBlank()) title = n
                                        }
                                        "container_extension" -> {
                                            val e = readSafeString(reader).trim()
                                            if (e.isNotEmpty()) ext = SecurityManager.sanitizeContainerExtension(e, ext)
                                        }
                                        else -> reader.skipValue()
                                    }
                                }
                                reader.endObject()
                            } else {
                                reader.skipValue()
                            }
                        }
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
            }
        } catch (_: Exception) {
            // Preserve partial fields on malformed JSON
        }

        return VodMovieDetails(
            vodId = vodId,
            title = title.ifBlank { fallbackTitle },
            coverUrl = cover.ifBlank { fallbackCover },
            backdropUrl = backdrop.ifBlank { cover.ifBlank { fallbackCover } },
            plot = plot,
            cast = cast,
            director = director,
            genre = genre,
            releaseDate = releaseDate,
            duration = duration,
            rating = rating.ifBlank { fallbackRating },
            containerExtension = ext,
            tmdbOrImdbId = imdbId.ifBlank { tmdbId }
        )
    }

    private fun parseEpisodesArray(
        reader: JsonReader,
        defaultSeasonNum: Int,
        fallbackCover: String
    ): List<SeriesEpisode> {
        val list = mutableListOf<SeriesEpisode>()
        if (reader.peek() != JsonReader.Token.BEGIN_ARRAY) {
            reader.skipValue()
            return list
        }
        try {
            reader.beginArray()
            var index = 1
            while (reader.hasNext()) {
                if (reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                    var epId = 0L
                    var epNum = index
                    var seasonNum = defaultSeasonNum
                    var epTitle = ""
                    var ext = "mp4"
                    var duration = ""
                    var plot = ""
                    var thumb = fallbackCover
                    var epRating = ""

                    try {
                        reader.beginObject()
                        while (reader.hasNext()) {
                            when (reader.nextName()) {
                                "id" -> epId = readSafeLong(reader)
                                "episode_num" -> {
                                    val n = readSafeInt(reader)
                                    if (n > 0) epNum = n
                                }
                                "season" -> {
                                    val s = readSafeInt(reader)
                                    if (s > 0) seasonNum = s
                                }
                                "title" -> epTitle = readSafeString(reader).trim()
                                "container_extension" -> {
                                    val e = readSafeString(reader).trim()
                                    if (e.isNotEmpty()) ext = SecurityManager.sanitizeContainerExtension(e, "mp4")
                                }
                                "info" -> {
                                    if (reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                                        reader.beginObject()
                                        while (reader.hasNext()) {
                                            when (reader.nextName()) {
                                                "movie_image", "cover_big" -> {
                                                    val img = readSafeString(reader)
                                                    if (img.isNotBlank()) thumb = img
                                                }
                                                "plot" -> plot = readSafeString(reader)
                                                "duration" -> duration = readSafeString(reader)
                                                "rating" -> epRating = readSafeString(reader)
                                                else -> reader.skipValue()
                                            }
                                        }
                                        reader.endObject()
                                    } else {
                                        reader.skipValue()
                                    }
                                }
                                else -> reader.skipValue()
                            }
                        }
                        reader.endObject()
                        if (epId > 0L) {
                            list.add(
                                SeriesEpisode(
                                    episodeId = epId,
                                    seasonNumber = seasonNum,
                                    episodeNumber = epNum,
                                    title = epTitle.ifBlank { "Episode $epNum" },
                                    containerExtension = ext,
                                    duration = duration,
                                    plot = plot,
                                    thumbnail = thumb,
                                    rating = epRating
                                )
                            )
                        }
                    } catch (_: Exception) {
                        skipRestOfObject(reader)
                    }
                    index++
                } else {
                    reader.skipValue()
                }
            }
            reader.endArray()
        } catch (_: Exception) {
            try { reader.skipValue() } catch (_: Exception) {}
        }
        return list
    }

    private fun readSafeString(reader: JsonReader): String {
        return try {
            when (reader.peek()) {
                JsonReader.Token.STRING -> reader.nextString()
                JsonReader.Token.NUMBER -> {
                    try {
                        reader.nextString()
                    } catch (_: Exception) {
                        try { reader.nextLong().toString() } catch (_: Exception) { "" }
                    }
                }
                JsonReader.Token.BOOLEAN -> reader.nextBoolean().toString()
                JsonReader.Token.NULL -> {
                    reader.nextNull<Unit>()
                    ""
                }
                else -> {
                    reader.skipValue()
                    ""
                }
            }
        } catch (_: Exception) {
            try { reader.skipValue() } catch (_: Exception) {}
            ""
        }
    }

    private fun readSafeLong(reader: JsonReader): Long {
        return try {
            when (reader.peek()) {
                JsonReader.Token.NUMBER -> {
                    try {
                        reader.nextLong()
                    } catch (_: Exception) {
                        try { reader.nextDouble().toLong() } catch (_: Exception) { 0L }
                    }
                }
                JsonReader.Token.STRING -> {
                    val str = reader.nextString()
                    str.toLongOrNull() ?: 0L
                }
                JsonReader.Token.NULL -> {
                    reader.nextNull<Unit>()
                    0L
                }
                else -> {
                    reader.skipValue()
                    0L
                }
            }
        } catch (_: Exception) {
            try { reader.skipValue() } catch (_: Exception) {}
            0L
        }
    }

    private fun readSafeInt(reader: JsonReader): Int {
        return try {
            when (reader.peek()) {
                JsonReader.Token.NUMBER -> {
                    try {
                        reader.nextInt()
                    } catch (_: Exception) {
                        try { reader.nextDouble().toInt() } catch (_: Exception) { 0 }
                    }
                }
                JsonReader.Token.STRING -> {
                    val str = reader.nextString()
                    str.toIntOrNull() ?: 0
                }
                JsonReader.Token.NULL -> {
                    reader.nextNull<Unit>()
                    0
                }
                else -> {
                    reader.skipValue()
                    0
                }
            }
        } catch (_: Exception) {
            try { reader.skipValue() } catch (_: Exception) {}
            0
        }
    }

    private fun skipRestOfObject(reader: JsonReader) {
        try {
            while (reader.hasNext()) {
                reader.skipValue()
            }
            if (reader.peek() == JsonReader.Token.END_OBJECT) {
                reader.endObject()
            }
        } catch (_: Exception) {
            try { reader.skipValue() } catch (_: Exception) {}
        }
    }

    private fun isBase64(s: String): Boolean {
        if (s.length < 4 || s.length % 4 != 0) return false
        return s.all { it.isLetterOrDigit() || it == '+' || it == '/' || it == '=' }
    }

    companion object {
        private const val USER_AGENT = "SetPlay-IPTV/3.0"

        fun cleanBaseUrl(url: String): String {
            return SecurityManager.sanitizeServerUrl(url, defaultScheme = "http")
        }

        /**
         * Safely builds an Xtream `player_api.php` URL using OkHttp [HttpUrl.Builder]
         * so credentials and parameters are strictly URL-encoded against query injection.
         */
        fun buildPlayerApiUrl(
            serverUrl: String,
            username: String,
            password: String,
            queryParams: Map<String, String> = emptyMap()
        ): HttpUrl? {
            val base = cleanBaseUrl(serverUrl)
            if (base.isEmpty()) return null
            val parsedBase = base.toHttpUrlOrNull() ?: return null
            val plainPass = SecurityManager.decryptCredential(password)

            val builder = parsedBase.newBuilder()
                .addPathSegment("player_api.php")
                .addQueryParameter("username", username.trim())
                .addQueryParameter("password", plainPass.trim())

            for ((k, v) in queryParams) {
                builder.addQueryParameter(k, v)
            }
            return builder.build()
        }

        /**
         * Safely builds a playback stream URL with sanitized extensions and encoded path segments.
         */
        fun buildStreamUrl(
            serverUrl: String,
            username: String,
            password: String,
            streamType: String,
            streamId: Long,
            containerExtension: String
        ): String {
            val base = cleanBaseUrl(serverUrl)
            val plainPass = SecurityManager.decryptCredential(password).trim()
            val cleanUser = username.trim()
            val typeLower = streamType.lowercase()
            val defaultExt = if (typeLower == "live") "ts" else "mp4"
            val safeExt = SecurityManager.sanitizeContainerExtension(containerExtension, defaultExt)

            val parsedBase = base.toHttpUrlOrNull()
            if (parsedBase != null) {
                val folder = when (typeLower) {
                    "movie" -> "movie"
                    "series" -> "series"
                    else -> "live"
                }
                val fileSegment = if (typeLower == "live") "$streamId.ts" else "$streamId.$safeExt"
                return parsedBase.newBuilder()
                    .addPathSegment(folder)
                    .addPathSegment(cleanUser)
                    .addPathSegment(plainPass)
                    .addPathSegment(fileSegment)
                    .build()
                    .toString()
            }

            return when (typeLower) {
                "movie" -> "$base/movie/$cleanUser/$plainPass/$streamId.$safeExt"
                "series" -> "$base/series/$cleanUser/$plainPass/$streamId.$safeExt"
                else -> "$base/live/$cleanUser/$plainPass/$streamId.ts"
            }
        }

        fun buildCatchupUrl(
            serverUrl: String,
            username: String,
            password: String,
            streamId: Long,
            startEpochSeconds: Long,
            durationMinutes: Int
        ): String {
            val base = cleanBaseUrl(serverUrl)
            val plainPass = SecurityManager.decryptCredential(password).trim()
            val cleanUser = username.trim()
            val sdf = SimpleDateFormat("yyyy-MM-dd:HH-mm", Locale.US)
            val formattedStart = sdf.format(java.util.Date(startEpochSeconds * 1000))

            val parsedBase = base.toHttpUrlOrNull()
            if (parsedBase != null) {
                return parsedBase.newBuilder()
                    .addPathSegment("streaming")
                    .addPathSegment("timeshift.php")
                    .addQueryParameter("username", cleanUser)
                    .addQueryParameter("password", plainPass)
                    .addQueryParameter("stream", streamId.toString())
                    .addQueryParameter("start", formattedStart)
                    .addQueryParameter("duration", durationMinutes.toString())
                    .build()
                    .toString()
            }

            return "$base/streaming/timeshift.php?username=$cleanUser&password=$plainPass&stream=$streamId&start=$formattedStart&duration=$durationMinutes"
        }
    }
}
