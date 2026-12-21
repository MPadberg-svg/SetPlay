package com.example.data.source

import com.example.data.model.EpgProgramEntity
import com.example.util.StreamMetadataParser
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.PushbackInputStream
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPInputStream
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/**
 * Binding descriptor mapping a persisted Live stream to its XMLTV `epgChannelId` and display title.
 */
data class XmltvChannelBinding(
    val streamId: Long,
    val epgChannelId: String,
    val displayName: String
)

/**
 * Summary counts returned after streaming an XMLTV document.
 */
data class XmltvParseResult(
    val channelsSeen: Int,
    val programsMatched: Int,
    val programsSkippedOutOfWindow: Int
)

/**
 * Pull-based streaming XMLTV EPG parser supporting plain `.xml` and GZIP `.xml.gz` feeds
 * with automatic 2-byte magic detection, time-window filtering, and chunked emission.
 */
object XmltvStreamingParser {

    private const val STREAM_BUFFER_BYTES = 32 * 1024
    private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{N}]+")
    private val UTC_TIME_ZONE: TimeZone = TimeZone.getTimeZone("UTC")

    /**
     * Parses XMLTV timestamps such as `20261221190000 +0000`, `20261221190000 +0100`,
     * `20261221190000 -0500`, or `20261221190000` (default UTC) to Unix epoch seconds.
     */
    fun parseTimestampToEpochSeconds(raw: String): Long? {
        val trimmed = raw.trim()
        if (trimmed.length < 12) return null

        val spaceIdx = trimmed.indexOfFirst { it.isWhitespace() || it == '+' || it == '-' || it == 'Z' || it == 'z' }
        val datePart = if (spaceIdx > 0) trimmed.substring(0, spaceIdx) else trimmed
        val tzPart = if (spaceIdx > 0) trimmed.substring(spaceIdx).trim() else ""

        if (datePart.length < 12 || !datePart.all { it.isDigit() }) return null

        val year = datePart.substring(0, 4).toIntOrNull() ?: return null
        val month = datePart.substring(4, 6).toIntOrNull() ?: return null
        val day = datePart.substring(6, 8).toIntOrNull() ?: return null
        val hour = datePart.substring(8, 10).toIntOrNull() ?: return null
        val minute = datePart.substring(10, 12).toIntOrNull() ?: return null
        val second = if (datePart.length >= 14) {
            datePart.substring(12, 14).toIntOrNull() ?: return null
        } else {
            0
        }

        if (year !in 1970..2200 || month !in 1..12 || day !in 1..31 ||
            hour !in 0..23 || minute !in 0..59 || second !in 0..59
        ) {
            return null
        }

        val offsetSeconds = parseOffsetSeconds(tzPart) ?: return null

        return try {
            val cal = GregorianCalendar(UTC_TIME_ZONE).apply {
                isLenient = false
                clear()
                set(year, month - 1, day, hour, minute, second)
            }
            (cal.timeInMillis / 1000L) - offsetSeconds
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun parseAndBind(
        playlistId: Long,
        inputStream: InputStream,
        liveBindings: List<XmltvChannelBinding>,
        nowEpochSec: Long = System.currentTimeMillis() / 1000L,
        lookbackHours: Int = 24,
        lookaheadHours: Int = 72,
        chunkSize: Int = 500,
        onProgramChunk: suspend (List<EpgProgramEntity>) -> Unit
    ): XmltvParseResult {
        if (liveBindings.isEmpty()) return XmltvParseResult(0, 0, 0)

        val pushback = PushbackInputStream(inputStream, 2)
        val magic = ByteArray(2)
        val bytesRead = pushback.read(magic, 0, 2)
        if (bytesRead <= 0) return XmltvParseResult(0, 0, 0)
        pushback.unread(magic, 0, bytesRead)

        val isGzip = bytesRead == 2 &&
            (magic[0].toInt() and 0xFF) == 0x1F &&
            (magic[1].toInt() and 0xFF) == 0x8B

        val effectiveStream: InputStream = if (isGzip) {
            GZIPInputStream(pushback, STREAM_BUFFER_BYTES)
        } else {
            BufferedInputStream(pushback, STREAM_BUFFER_BYTES)
        }

        val byEpgId = HashMap<String, MutableList<Long>>()
        val byNormalizedName = HashMap<String, MutableList<Long>>()
        for (binding in liveBindings) {
            val idKey = binding.epgChannelId.trim().lowercase(Locale.US)
            if (idKey.isNotEmpty()) {
                byEpgId.getOrPut(idKey) { ArrayList(2) }.add(binding.streamId)
            }
            val cleanedNameKey = normalizeChannelKey(StreamMetadataParser.cleanDisplayTitle(binding.displayName))
            if (cleanedNameKey.isNotEmpty()) {
                byNormalizedName.getOrPut(cleanedNameKey) { ArrayList(2) }.add(binding.streamId)
            }
            val rawNameKey = normalizeChannelKey(binding.displayName)
            if (rawNameKey.isNotEmpty() && rawNameKey != cleanedNameKey) {
                byNormalizedName.getOrPut(rawNameKey) { ArrayList(2) }.add(binding.streamId)
            }
        }

        val xmltvIdToStreamIds = HashMap<String, List<Long>>()
        val safeChunkSize = chunkSize.coerceAtLeast(1)
        val windowStart = nowEpochSec - lookbackHours.toLong() * 3600L
        val windowEnd = nowEpochSec + lookaheadHours.toLong() * 3600L
        val chunkBuffer = ArrayList<EpgProgramEntity>(safeChunkSize)

        var channelsSeen = 0
        var programsMatched = 0
        var programsSkippedOutOfWindow = 0

        var inChannel = false
        var currentChannelIdLower = ""

        var inProgramme = false
        var progMatchedStreamIds: List<Long>? = null
        var progChannelRaw = ""
        var progStartEpoch = 0L
        var progEndEpoch = 0L
        var progTitle = ""
        var progDesc = ""

        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
        }
        val parser = factory.newPullParser()
        runCatching { parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false) }
        parser.setInput(effectiveStream, "UTF-8")

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    when (parser.name.lowercase(Locale.US)) {
                        "channel" -> {
                            channelsSeen++
                            inChannel = true
                            currentChannelIdLower = (parser.getAttributeValue(null, "id") ?: "")
                                .trim()
                                .lowercase(Locale.US)
                        }
                        "display-name" -> {
                            if (inChannel && currentChannelIdLower.isNotEmpty() &&
                                currentChannelIdLower !in byEpgId &&
                                currentChannelIdLower !in xmltvIdToStreamIds
                            ) {
                                val displayText = safeNextText(parser)
                                val cleanedKey = normalizeChannelKey(StreamMetadataParser.cleanDisplayTitle(displayText))
                                val rawKey = normalizeChannelKey(displayText)
                                val matched = byNormalizedName[cleanedKey] ?: byNormalizedName[rawKey]
                                if (!matched.isNullOrEmpty()) {
                                    xmltvIdToStreamIds[currentChannelIdLower] = matched
                                }
                            }
                        }
                        "programme" -> {
                            inProgramme = true
                            progMatchedStreamIds = null
                            progTitle = ""
                            progDesc = ""
                            progChannelRaw = (parser.getAttributeValue(null, "channel") ?: "").trim()
                            val startRaw = parser.getAttributeValue(null, "start") ?: ""
                            val stopRaw = parser.getAttributeValue(null, "stop") ?: ""
                            val startEpoch = parseTimestampToEpochSeconds(startRaw)
                            val endEpoch = parseTimestampToEpochSeconds(stopRaw)

                            if (startEpoch != null && endEpoch != null && endEpoch >= startEpoch) {
                                if (endEpoch < windowStart || startEpoch > windowEnd) {
                                    programsSkippedOutOfWindow++
                                } else {
                                    val channelLower = progChannelRaw.lowercase(Locale.US)
                                    val resolvedIds = byEpgId[channelLower]
                                        ?: xmltvIdToStreamIds[channelLower]
                                        ?: byNormalizedName[normalizeChannelKey(StreamMetadataParser.cleanDisplayTitle(progChannelRaw))]
                                    if (!resolvedIds.isNullOrEmpty()) {
                                        progMatchedStreamIds = resolvedIds
                                        progStartEpoch = startEpoch
                                        progEndEpoch = endEpoch
                                    }
                                }
                            }
                        }
                        "title" -> {
                            if (inProgramme && progMatchedStreamIds != null && progTitle.isEmpty()) {
                                progTitle = safeNextText(parser).trim()
                            }
                        }
                        "desc" -> {
                            if (inProgramme && progMatchedStreamIds != null && progDesc.isEmpty()) {
                                progDesc = safeNextText(parser).trim()
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name.lowercase(Locale.US)) {
                        "channel" -> {
                            inChannel = false
                            currentChannelIdLower = ""
                        }
                        "programme" -> {
                            val ids = progMatchedStreamIds
                            if (inProgramme && !ids.isNullOrEmpty() && progTitle.isNotEmpty()) {
                                for (streamId in ids) {
                                    chunkBuffer.add(
                                        EpgProgramEntity(
                                            playlistId = playlistId,
                                            streamId = streamId,
                                            epgChannelId = progChannelRaw,
                                            title = progTitle,
                                            description = progDesc,
                                            startEpoch = progStartEpoch,
                                            endEpoch = progEndEpoch
                                        )
                                    )
                                    programsMatched++
                                    if (chunkBuffer.size >= safeChunkSize) {
                                        onProgramChunk(ArrayList(chunkBuffer))
                                        chunkBuffer.clear()
                                    }
                                }
                            }
                            inProgramme = false
                            progMatchedStreamIds = null
                            progTitle = ""
                            progDesc = ""
                        }
                    }
                }
            }
            eventType = parser.next()
        }

        if (chunkBuffer.isNotEmpty()) {
            onProgramChunk(ArrayList(chunkBuffer))
            chunkBuffer.clear()
        }

        return XmltvParseResult(
            channelsSeen = channelsSeen,
            programsMatched = programsMatched,
            programsSkippedOutOfWindow = programsSkippedOutOfWindow
        )
    }

    private fun parseOffsetSeconds(tzPart: String): Long? {
        if (tzPart.isEmpty() || tzPart.equals("Z", ignoreCase = true) || tzPart.equals("UTC", ignoreCase = true)) {
            return 0L
        }
        val sign = when (tzPart[0]) {
            '+' -> 1L
            '-' -> -1L
            else -> return null
        }
        val digits = tzPart.substring(1).replace(":", "")
        if (digits.length != 4 || !digits.all { it.isDigit() }) return null
        val hours = digits.substring(0, 2).toIntOrNull() ?: return null
        val mins = digits.substring(2, 4).toIntOrNull() ?: return null
        if (hours > 14 || mins > 59) return null
        return sign * (hours * 3600L + mins * 60L)
    }

    private fun safeNextText(parser: XmlPullParser): String {
        return try {
            parser.nextText() ?: ""
        } catch (_: Throwable) {
            ""
        }
    }

    private fun normalizeChannelKey(raw: String): String {
        return raw.trim()
            .lowercase(Locale.US)
            .replace(NON_ALNUM_REGEX, "")
    }
}
