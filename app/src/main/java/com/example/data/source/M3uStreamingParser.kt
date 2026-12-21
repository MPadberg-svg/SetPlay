package com.example.data.source

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.io.PushbackInputStream
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.GZIPInputStream
import org.json.JSONObject

/**
 * Header metadata extracted from `#EXTM3U` (or rejection diagnostics for invalid payloads).
 */
data class M3uHeaderMeta(
    val isValidM3u: Boolean,
    val epgUrl: String = "",
    val epgUrls: List<String> = emptyList(),
    val refreshHours: Int? = null,
    val catchupDays: Int? = null,
    val rejectionReason: String? = null
)

/**
 * Single parsed IPTV entry streamed out of an M3U/M3U8 file.
 */
data class M3uEntry(
    val name: String,
    val streamUrl: String,
    val tvgId: String = "",
    val tvgName: String = "",
    val tvgLogo: String = "",
    val groupTitle: String = "",
    val tvgLanguage: String = "",
    val tvgCountry: String = "",
    val catchupType: String = "",
    val catchupSource: String = "",
    val catchupDays: Int = 0,
    val httpHeaders: Map<String, String> = emptyMap(),
    val lineNumber: Int = 0
)

/**
 * Aggregate metrics and header metadata returned when [M3uStreamingParser.parse] completes.
 */
data class M3uParseSummary(
    val header: M3uHeaderMeta,
    val parsedCount: Int,
    val skippedCount: Int,
    val malformedCount: Int
)

/**
 * Zero-buffering line-by-line streaming M3U/M3U8 parser engineered for 100k+ entry IPTV playlists
 * on memory-constrained Android phones and Android TV sticks.
 */
object M3uStreamingParser {

    private const val STREAM_BUFFER_BYTES = 32 * 1024

    private val ALLOWED_SCHEMES = arrayOf(
        "http://",
        "https://",
        "rtsp://",
        "rtsps://",
        "rtmp://",
        "rtmps://",
        "udp://",
        "rtp://",
        "mms://",
        "mmsh://"
    )

    private val VOLATILE_QUERY_PARAMS = setOf(
        "token",
        "sig",
        "signature",
        "expires",
        "exp",
        "auth",
        "key",
        "hash",
        "session",
        "sid",
        "t",
        "hdnts"
    )

    private val SHA256_LOCAL = ThreadLocal.withInitial {
        MessageDigest.getInstance("SHA-256")
    }

    private class PendingEntryState {
        var active: Boolean = false
        var lineNumber: Int = 0
        var name: String = ""
        var tvgId: String = ""
        var tvgName: String = ""
        var tvgLogo: String = ""
        var groupTitle: String = ""
        var extGrpFallback: String = ""
        var tvgLanguage: String = ""
        var tvgCountry: String = ""
        var catchupType: String = ""
        var catchupSource: String = ""
        var catchupDays: Int? = null
        val headers: LinkedHashMap<String, String> = LinkedHashMap(4)

        fun reset() {
            active = false
            lineNumber = 0
            name = ""
            tvgId = ""
            tvgName = ""
            tvgLogo = ""
            groupTitle = ""
            extGrpFallback = ""
            tvgLanguage = ""
            tvgCountry = ""
            catchupType = ""
            catchupSource = ""
            catchupDays = null
            headers.clear()
        }
    }

    fun parse(
        inputStream: InputStream,
        charset: Charset = Charsets.UTF_8,
        onEntry: (M3uEntry) -> Unit
    ): M3uParseSummary {
        val (effectiveStream, resolvedCharset) = prepareStreamAndCharset(inputStream, charset)
        val reader = BufferedReader(InputStreamReader(effectiveStream, resolvedCharset), STREAM_BUFFER_BYTES)
        var lineNumber = 0
        var sawFirstNonBlank = false
        var sawExtM3u = false
        var sawHlsManifestDirective = false
        var headerMeta = M3uHeaderMeta(isValidM3u = false)
        var parsedCount = 0
        var skippedCount = 0
        var malformedCount = 0

        val pending = PendingEntryState()

        while (true) {
            var rawLine = reader.readLine() ?: break
            lineNumber++
            if (lineNumber == 1 && rawLine.isNotEmpty() && rawLine[0] == '\uFEFF') {
                rawLine = rawLine.substring(1)
            }
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            if (!sawFirstNonBlank) {
                sawFirstNonBlank = true
                if (isHtmlOrNonM3uPayload(line)) {
                    return M3uParseSummary(
                        header = M3uHeaderMeta(
                            isValidM3u = false,
                            rejectionReason = "HTML_OR_NON_M3U_PAYLOAD"
                        ),
                        parsedCount = 0,
                        skippedCount = 0,
                        malformedCount = 0
                    )
                }
            }

            if (line[0] == '#') {
                when {
                    line.startsWith("#EXTM3U", ignoreCase = true) -> {
                        sawExtM3u = true
                        headerMeta = parseExtM3uHeader(line)
                    }
                    line.startsWith("#EXTINF:", ignoreCase = true) -> {
                        if (pending.active) {
                            // Previous #EXTINF had no stream URL before this one
                            malformedCount++
                            pending.reset()
                        }
                        parseExtInfInto(line, lineNumber, pending)
                    }
                    line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                        val grp = line.substring(8).trim()
                        if (grp.isNotEmpty()) {
                            pending.extGrpFallback = grp
                        }
                    }
                    line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                        parseExtVlcOpt(line.substring(11), pending.headers)
                    }
                    line.startsWith("#EXTHTTP:", ignoreCase = true) -> {
                        parseExtHttpJson(line.substring(9), pending.headers)
                    }
                    line.startsWith("#KODIPROP:", ignoreCase = true) -> {
                        parseKodiProp(line.substring(10), pending.headers)
                    }
                    line.startsWith("#EXT-X-TARGETDURATION", ignoreCase = true) ||
                        line.startsWith("#EXT-X-STREAM-INF", ignoreCase = true) -> {
                        sawHlsManifestDirective = true
                    }
                    else -> {
                        // Unknown comment/directive: safely ignore
                    }
                }
                continue
            }

            // Non-comment line: candidate stream URL
            if (!pending.active) {
                skippedCount++
                pending.reset()
                continue
            }

            val pipeIdx = line.indexOf('|')
            val cleanUrl = (if (pipeIdx >= 0) line.substring(0, pipeIdx) else line).trim()
            if (!isAllowedStreamUrl(cleanUrl)) {
                malformedCount++
                pending.reset()
                continue
            }

            if (pipeIdx >= 0 && pipeIdx + 1 < line.length) {
                parseQueryStyleHeaders(line.substring(pipeIdx + 1), pending.headers)
            }

            val resolvedName = pending.name.ifBlank {
                pending.tvgName.ifBlank { extractFilenameFromUrl(cleanUrl) }
            }
            val resolvedGroup = pending.groupTitle.ifBlank { pending.extGrpFallback }
            val resolvedCatchupDays = pending.catchupDays
                ?: if (pending.catchupType.isNotEmpty() || pending.catchupSource.isNotEmpty()) {
                    headerMeta.catchupDays ?: 0
                } else {
                    0
                }
            val headersCopy = if (pending.headers.isEmpty()) {
                emptyMap()
            } else {
                LinkedHashMap(pending.headers)
            }

            val entry = M3uEntry(
                name = resolvedName,
                streamUrl = cleanUrl,
                tvgId = pending.tvgId,
                tvgName = pending.tvgName,
                tvgLogo = pending.tvgLogo,
                groupTitle = resolvedGroup,
                tvgLanguage = pending.tvgLanguage,
                tvgCountry = pending.tvgCountry,
                catchupType = pending.catchupType,
                catchupSource = pending.catchupSource,
                catchupDays = resolvedCatchupDays,
                httpHeaders = headersCopy,
                lineNumber = pending.lineNumber
            )
            pending.reset()
            parsedCount++
            onEntry(entry)
        }

        if (pending.active) {
            malformedCount++
            pending.reset()
        }

        val finalHeader = when {
            parsedCount == 0 && sawHlsManifestDirective -> headerMeta.copy(
                isValidM3u = false,
                rejectionReason = "HLS_MANIFEST_NOT_IPTV_PLAYLIST"
            )
            !sawExtM3u && parsedCount == 0 -> headerMeta.copy(
                isValidM3u = false,
                rejectionReason = "HTML_OR_NON_M3U_PAYLOAD"
            )
            else -> headerMeta.copy(isValidM3u = true, rejectionReason = null)
        }

        return M3uParseSummary(
            header = finalHeader,
            parsedCount = parsedCount,
            skippedCount = skippedCount,
            malformedCount = malformedCount
        )
    }

    /**
     * Deterministic positive 63-bit stream ID resilient to rotating stream tokens and playlist reorders.
     * When multiple backup feeds share the same identity metadata, pass an incrementing [occurrenceIndex]
     * so each feed receives a distinct deterministic ID.
     */
    fun stableStreamId(entry: M3uEntry, occurrenceIndex: Int = 0): Long {
        val normTvgId = entry.tvgId.trim().lowercase(Locale.US)
        val normName = normalizeWhitespace(entry.name).lowercase(Locale.US)
        val normGroup = normalizeWhitespace(entry.groupTitle).lowercase(Locale.US)

        val baseSeed = when {
            normTvgId.length >= 2 -> "$normTvgId|$normName"
            normName.isNotEmpty() -> "$normName|$normGroup"
            else -> normalizeUrlForStableId(entry.streamUrl)
        }
        val seed = if (occurrenceIndex > 0) "$baseSeed|#$occurrenceIndex" else baseSeed

        val digest = SHA256_LOCAL.get()!!.run {
            reset()
            digest(seed.toByteArray(Charsets.UTF_8))
        }
        var value = 0L
        for (i in 0 until 8) {
            value = (value shl 8) or (digest[i].toLong() and 0xFFL)
        }
        return (value and 0x7FFF_FFFF_FFFF_FFFFL).coerceAtLeast(1L)
    }

    private fun isHtmlOrNonM3uPayload(firstLine: String): Boolean {
        return firstLine.startsWith("<!doctype", ignoreCase = true) ||
            firstLine.startsWith("<html", ignoreCase = true) ||
            firstLine.startsWith("<head", ignoreCase = true) ||
            firstLine.startsWith("<body", ignoreCase = true) ||
            firstLine.startsWith("<?xml", ignoreCase = true) ||
            firstLine.startsWith("{") ||
            firstLine.startsWith("[")
    }

    private fun isAllowedStreamUrl(url: String): Boolean {
        if (url.isEmpty()) return false
        for (scheme in ALLOWED_SCHEMES) {
            if (url.startsWith(scheme, ignoreCase = true) && url.length > scheme.length) {
                return true
            }
        }
        return false
    }

    private fun prepareStreamAndCharset(
        inputStream: InputStream,
        requestedCharset: Charset
    ): Pair<InputStream, Charset> {
        val initialPushback = PushbackInputStream(inputStream, 4096)
        val magic = ByteArray(2)
        val magicRead = initialPushback.read(magic, 0, 2)
        if (magicRead > 0) {
            initialPushback.unread(magic, 0, magicRead)
        }
        val isGzip = magicRead == 2 &&
            (magic[0].toInt() and 0xFF) == 0x1F &&
            (magic[1].toInt() and 0xFF) == 0x8B

        val contentStream: PushbackInputStream = if (isGzip) {
            PushbackInputStream(GZIPInputStream(initialPushback, STREAM_BUFFER_BYTES), 4096)
        } else {
            initialPushback
        }

        if (requestedCharset != Charsets.UTF_8) {
            return contentStream to requestedCharset
        }

        val sample = ByteArray(2048)
        var sampleLen = 0
        while (sampleLen < sample.size) {
            val n = contentStream.read(sample, sampleLen, sample.size - sampleLen)
            if (n <= 0) break
            sampleLen += n
        }
        if (sampleLen > 0) {
            contentStream.unread(sample, 0, sampleLen)
        }
        if (sampleLen == 0) {
            return contentStream to Charsets.UTF_8
        }

        val detected = detectCharsetFromSample(sample, sampleLen, reachedEof = sampleLen < sample.size)
        return contentStream to detected
    }

    private fun detectCharsetFromSample(sample: ByteArray, length: Int, reachedEof: Boolean): Charset {
        // UTF-8 BOM fast path
        if (length >= 3 &&
            (sample[0].toInt() and 0xFF) == 0xEF &&
            (sample[1].toInt() and 0xFF) == 0xBB &&
            (sample[2].toInt() and 0xFF) == 0xBF
        ) {
            return Charsets.UTF_8
        }

        // Pure ASCII fast path (zero decoder overhead for standard UTF-8/ASCII feeds)
        var hasHighByte = false
        for (i in 0 until length) {
            if ((sample[i].toInt() and 0x80) != 0) {
                hasHighByte = true
                break
            }
        }
        if (!hasHighByte) return Charsets.UTF_8

        // Strict UTF-8 validation (endOfInput = reachedEof avoids false errors on split multi-byte chars)
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val result = decoder.decode(
            ByteBuffer.wrap(sample, 0, length),
            CharBuffer.allocate(length + 16),
            reachedEof
        )
        if (!result.isError) {
            return Charsets.UTF_8
        }

        // Non-UTF-8 legacy bytes: detect Arabic Windows-1256 via 0xC1..0xED letter density & pairing
        var highBytes = 0
        var arabicRangeBytes = 0
        var arabicAdjacentPairs = 0
        var prevArabic = false
        for (i in 0 until length) {
            val b = sample[i].toInt() and 0xFF
            if (b >= 0x80) {
                highBytes++
                val isArabicLetter = b in 0xC1..0xED
                if (isArabicLetter) {
                    arabicRangeBytes++
                    if (prevArabic) {
                        arabicAdjacentPairs++
                    }
                }
                prevArabic = isArabicLetter
            } else {
                prevArabic = false
            }
        }

        return if (arabicAdjacentPairs >= 1 && arabicRangeBytes * 2 >= highBytes) {
            runCatching { Charset.forName("Windows-1256") }.getOrDefault(Charsets.ISO_8859_1)
        } else {
            Charsets.ISO_8859_1
        }
    }

    private fun parseExtM3uHeader(line: String): M3uHeaderMeta {
        val epgUrlSet = LinkedHashSet<String>()
        var refreshHours: Int? = null
        var catchupDays: Int? = null

        val start = "#EXTM3U".length
        if (line.length > start) {
            scanAttributes(line, start, line.length) { key, value ->
                when (key) {
                    "x-tvg-url", "url-tvg", "tvg-url" -> {
                        for (part in value.split(',')) {
                            val candidate = part.trim()
                            if (candidate.isNotEmpty()) {
                                epgUrlSet.add(candidate)
                            }
                        }
                    }
                    "refresh" -> {
                        refreshHours = value.toIntOrNull()
                    }
                    "catchup-days" -> {
                        catchupDays = value.toIntOrNull()
                    }
                }
            }
        }
        val epgUrls = epgUrlSet.toList()
        return M3uHeaderMeta(
            isValidM3u = true,
            epgUrl = epgUrls.firstOrNull().orEmpty(),
            epgUrls = epgUrls,
            refreshHours = refreshHours,
            catchupDays = catchupDays
        )
    }

    private fun parseExtInfInto(line: String, lineNumber: Int, out: PendingEntryState) {
        out.active = true
        out.lineNumber = lineNumber

        val attrStart = "#EXTINF:".length
        val commaIndex = findExtInfTitleSeparatorComma(line, attrStart)
        val attrEnd = if (commaIndex >= 0) commaIndex else line.length
        out.name = if (commaIndex >= 0 && commaIndex + 1 < line.length) {
            line.substring(commaIndex + 1).trim()
        } else {
            ""
        }

        scanAttributes(line, attrStart, attrEnd) { key, value ->
            when (key) {
                "tvg-id" -> out.tvgId = value
                "tvg-name" -> out.tvgName = value
                "tvg-logo" -> out.tvgLogo = value
                "group-title" -> out.groupTitle = value
                "tvg-language" -> out.tvgLanguage = value
                "tvg-country" -> out.tvgCountry = value
                "catchup" -> out.catchupType = value
                "catchup-source" -> out.catchupSource = value
                "catchup-days" -> out.catchupDays = value.toIntOrNull()
            }
        }
    }

    /**
     * Locates the comma separating `#EXTINF` duration/attributes from the channel display name:
     * - Ignores commas inside `"..."` or `'...'` quoted attribute values.
     * - Preserves commas inside the display name itself (e.g., `CNN International, HD`), while
     *   also handling broken generators that place a stray comma right after duration before `tvg-*` attributes.
     */
    private fun findExtInfTitleSeparatorComma(line: String, startIndex: Int): Int {
        var quote: Char = '\u0000'
        var i = startIndex
        while (i < line.length) {
            val c = line[i]
            if (quote != '\u0000') {
                if (c == quote) {
                    quote = '\u0000'
                }
            } else {
                when (c) {
                    '"', '\'' -> quote = c
                    ',' -> {
                        if (!looksLikeLeadingExtInfAttributes(line, i + 1)) {
                            return i
                        }
                    }
                }
            }
            i++
        }
        return -1
    }

    private fun looksLikeLeadingExtInfAttributes(line: String, afterCommaIdx: Int): Boolean {
        var i = afterCommaIdx
        while (i < line.length && line[i].isWhitespace()) i++
        if (i >= line.length) return false
        return line.startsWith("tvg-", i, ignoreCase = true) ||
            line.startsWith("group-title=", i, ignoreCase = true) ||
            line.startsWith("catchup=", i, ignoreCase = true) ||
            line.startsWith("catchup-", i, ignoreCase = true)
    }

    private inline fun scanAttributes(
        line: String,
        start: Int,
        end: Int,
        onAttr: (keyLower: String, value: String) -> Unit
    ) {
        var i = start
        while (i < end) {
            while (i < end && (line[i].isWhitespace() || line[i] == ',')) i++
            if (i >= end) break

            val tokenStart = i
            while (i < end && line[i] != '=' && !line[i].isWhitespace()) i++
            if (i >= end || line[i] != '=') {
                // Duration token (e.g., -1) or bare word — skip
                continue
            }

            val key = line.substring(tokenStart, i).trim().lowercase(Locale.US)
            i++ // skip '='
            if (i >= end) break

            val value: String
            val ch = line[i]
            if (ch == '"' || ch == '\'') {
                val quoteChar = ch
                i++
                val valStart = i
                while (i < end && line[i] != quoteChar) i++
                value = line.substring(valStart, i).trim()
                if (i < end && line[i] == quoteChar) i++
            } else {
                val valStart = i
                while (i < end && !line[i].isWhitespace()) i++
                value = line.substring(valStart, i).trim()
            }

            if (key.isNotEmpty() && value.isNotEmpty()) {
                onAttr(key, value)
            }
        }
    }

    private fun parseExtVlcOpt(payload: String, headers: MutableMap<String, String>) {
        val eq = payload.indexOf('=')
        if (eq <= 0 || eq + 1 >= payload.length) return
        val key = payload.substring(0, eq).trim().lowercase(Locale.US)
        val value = payload.substring(eq + 1).trim()
        if (value.isEmpty()) return
        when (key) {
            "http-user-agent" -> headers["User-Agent"] = value
            "http-referrer", "http-referer" -> headers["Referer"] = value
            "http-origin" -> headers["Origin"] = value
        }
    }

    private fun parseExtHttpJson(payload: String, headers: MutableMap<String, String>) {
        val trimmed = payload.trim()
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return
        val parsedWithOrgJson = try {
            val obj = JSONObject(trimmed)
            val keys = obj.keys()
            if (keys == null) {
                false
            } else {
                while (keys.hasNext()) {
                    val rawKey = keys.next()?.trim().orEmpty()
                    if (rawKey.isEmpty() || obj.isNull(rawKey)) continue
                    val value = obj.optString(rawKey, "").trim()
                    if (value.isEmpty()) continue
                    headers[normalizeHeaderName(rawKey)] = value
                }
                true
            }
        } catch (_: Throwable) {
            false
        }
        if (!parsedWithOrgJson) {
            parseSimpleJsonObjectFallback(trimmed, headers)
        }
    }

    private fun parseSimpleJsonObjectFallback(trimmedJson: String, headers: MutableMap<String, String>) {
        val len = trimmedJson.length
        var i = 1 // skip '{'
        while (i < len - 1) {
            while (i < len - 1 && (trimmedJson[i].isWhitespace() || trimmedJson[i] == ',')) i++
            if (i >= len - 1 || trimmedJson[i] != '"') return
            val keyEnd = readJsonString(trimmedJson, i) ?: return
            val rawKey = keyEnd.first.trim()
            i = keyEnd.second
            while (i < len - 1 && trimmedJson[i].isWhitespace()) i++
            if (i >= len - 1 || trimmedJson[i] != ':') return
            i++ // skip ':'
            while (i < len - 1 && trimmedJson[i].isWhitespace()) i++
            if (i >= len - 1 || trimmedJson[i] != '"') return
            val valEnd = readJsonString(trimmedJson, i) ?: return
            val value = valEnd.first.trim()
            i = valEnd.second
            if (rawKey.isNotEmpty() && value.isNotEmpty()) {
                headers[normalizeHeaderName(rawKey)] = value
            }
        }
    }

    private fun readJsonString(src: String, quoteStart: Int): Pair<String, Int>? {
        val sb = StringBuilder()
        var i = quoteStart + 1
        while (i < src.length) {
            val c = src[i]
            when {
                c == '\\' && i + 1 < src.length -> {
                    val next = src[i + 1]
                    sb.append(
                        when (next) {
                            '"', '\\', '/' -> next
                            'n' -> '\n'
                            'r' -> '\r'
                            't' -> '\t'
                            else -> next
                        }
                    )
                    i += 2
                }
                c == '"' -> return sb.toString() to (i + 1)
                else -> {
                    sb.append(c)
                    i++
                }
            }
        }
        return null
    }

    private fun parseKodiProp(payload: String, headers: MutableMap<String, String>) {
        val eq = payload.indexOf('=')
        if (eq <= 0 || eq + 1 >= payload.length) return
        val key = payload.substring(0, eq).trim().lowercase(Locale.US)
        if (key == "inputstream.adaptive.stream_headers") {
            parseQueryStyleHeaders(payload.substring(eq + 1), headers)
        }
    }

    private fun parseQueryStyleHeaders(raw: String, headers: MutableMap<String, String>) {
        var start = 0
        val len = raw.length
        while (start < len) {
            var end = raw.indexOf('&', start)
            if (end < 0) end = len
            val eq = raw.indexOf('=', start)
            if (eq in (start + 1) until end) {
                val rawKey = raw.substring(start, eq).trim()
                val rawVal = raw.substring(eq + 1, end).trim()
                val decodedVal = safeUrlDecode(rawVal)
                if (rawKey.isNotEmpty() && decodedVal.isNotEmpty()) {
                    headers[normalizeHeaderName(rawKey)] = decodedVal
                }
            }
            start = end + 1
        }
    }

    private fun normalizeHeaderName(rawKey: String): String {
        return when (rawKey.trim().lowercase(Locale.US)) {
            "user-agent", "http-user-agent" -> "User-Agent"
            "referer", "referrer", "http-referer", "http-referrer" -> "Referer"
            "origin", "http-origin" -> "Origin"
            else -> rawKey.trim()
        }
    }

    private fun safeUrlDecode(value: String): String {
        if ('%' !in value && '+' !in value) return value
        return try {
            URLDecoder.decode(value, "UTF-8")
        } catch (_: Throwable) {
            value
        }
    }

    private fun extractFilenameFromUrl(url: String): String {
        val noQuery = url.substringBefore('?').substringBefore('#')
        val segment = noQuery.substringAfterLast('/').trim()
        if (segment.isEmpty()) return "Untitled Stream"
        val dot = segment.lastIndexOf('.')
        val base = if (dot > 0) segment.substring(0, dot) else segment
        return safeUrlDecode(base).ifBlank { "Untitled Stream" }
    }

    private fun normalizeWhitespace(value: String): String {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return ""
        val sb = StringBuilder(trimmed.length)
        var prevSpace = false
        for (c in trimmed) {
            if (c.isWhitespace()) {
                if (!prevSpace) {
                    sb.append(' ')
                    prevSpace = true
                }
            } else {
                sb.append(c)
                prevSpace = false
            }
        }
        return sb.toString()
    }

    private fun normalizeUrlForStableId(rawUrl: String): String {
        val trimmed = rawUrl.trim().substringBefore('#')
        val qIdx = trimmed.indexOf('?')
        if (qIdx < 0) return trimmed.lowercase(Locale.US)

        val base = trimmed.substring(0, qIdx).lowercase(Locale.US)
        val query = trimmed.substring(qIdx + 1)
        if (query.isEmpty()) return base

        val kept = ArrayList<String>()
        var start = 0
        while (start < query.length) {
            var end = query.indexOf('&', start)
            if (end < 0) end = query.length
            val pair = query.substring(start, end)
            if (pair.isNotEmpty()) {
                val eq = pair.indexOf('=')
                val paramKey = (if (eq >= 0) pair.substring(0, eq) else pair).trim().lowercase(Locale.US)
                if (paramKey.isNotEmpty() && paramKey !in VOLATILE_QUERY_PARAMS) {
                    kept.add(pair)
                }
            }
            start = end + 1
        }
        if (kept.isEmpty()) return base
        kept.sort()
        return "$base?${kept.joinToString("&")}"
    }
}
