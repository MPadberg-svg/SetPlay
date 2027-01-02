package com.example.data.repository

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.SimpleTimeZone
import java.util.TimeZone
import kotlin.math.abs

/**
 * Pure, deterministic IANA timezone engine for SetPlay KickOff (minSdk 24 compatible).
 *
 * Guarantees:
 * - Single source of truth for UTC offset resolution, local day UTC ranges, and kickoff formatting.
 * - Enforces Morocco (`Africa/Casablanca`) permanent UTC+0 starting `2026-09-20T00:00:00Z`
 *   (IANA tzdata 2026c) even on devices with stale tzdata (< 2026c).
 * - Enforces Alberta (`America/Edmonton`) permanent UTC-6 starting `2026-11-01T08:00:00Z`
 *   (IANA tzdata 2026c) when the host device reports stale tzdata (< 2026c).
 * - Handles DST spring-forward (23h) and fall-back (25h) days accurately when computing
 *   `[startUtcMs, endUtcMsExclusive)` ranges for multi-bucket UTC schedule queries.
 */
object KickoffTimeEngine {

    const val MIN_REQUIRED_TZDATA: String = "2026c"

    /** 2026-09-20T00:00:00Z — Morocco permanently moved to UTC+0 (IANA tzdata 2026c). */
    const val MOROCCO_UTC0_EFFECTIVE_EPOCH_MS: Long = 1789862400000L

    /** 2026-11-01T08:00:00Z — Alberta (America/Edmonton) permanently moved to UTC-6 (IANA tzdata 2026c). */
    const val ALBERTA_UTC_MINUS_6_EFFECTIVE_EPOCH_MS: Long = 1793520000000L

    private const val MOROCCO_TZ_ID = "Africa/Casablanca"
    private const val ALBERTA_TZ_ID = "America/Edmonton"
    private const val MILLIS_PER_MINUTE = 60_000
    private const val MILLIS_PER_HOUR = 3_600_000
    private const val MILLIS_PER_DAY = 86_400_000L
    private const val MIN_REQUIRED_YEAR = 2026
    private const val MIN_REQUIRED_RELEASE_SUFFIX = "c"

    private val TZDATA_VERSION_REGEX = Regex("""^(\d{4})([a-zA-Z]+)$""")
    private val ISO_DATE_REGEX = Regex("""^(\d{4})-(\d{2})-(\d{2})$""")

    /**
     * Queries the host Android/ICU tzdata version string (e.g. `"2026c"`), or returns `""`
     * if unavailable in the current runtime environment.
     */
    fun resolveDeviceTzDataVersion(): String {
        return runCatching {
            android.icu.util.TimeZone.getTZDataVersion().orEmpty().trim()
        }.getOrDefault("")
    }

    /**
     * Returns `true` when [deviceTzVersion] is blank, unparseable, or older than
     * [MIN_REQUIRED_TZDATA] (`"2026c"`).
     */
    fun isDeviceTzDataStale(deviceTzVersion: String = resolveDeviceTzDataVersion()): Boolean {
        val trimmed = deviceTzVersion.trim()
        val match = TZDATA_VERSION_REGEX.matchEntire(trimmed) ?: return true
        val year = match.groupValues[1].toIntOrNull() ?: return true
        val suffix = match.groupValues[2].lowercase(Locale.ROOT)
        if (year < MIN_REQUIRED_YEAR) return true
        if (year > MIN_REQUIRED_YEAR) return false
        if (suffix.length != MIN_REQUIRED_RELEASE_SUFFIX.length) {
            return suffix.length < MIN_REQUIRED_RELEASE_SUFFIX.length
        }
        return suffix < MIN_REQUIRED_RELEASE_SUFFIX
    }

    /**
     * Returns `true` when [timeZoneId] is `Africa/Casablanca` at or after Morocco's
     * permanent UTC+0 effective instant (`2026-09-20T00:00:00Z`).
     */
    fun isMoroccoPermanentUtc0(timeZoneId: String, epochMs: Long): Boolean {
        return timeZoneId.trim().equals(MOROCCO_TZ_ID, ignoreCase = true) &&
            epochMs >= MOROCCO_UTC0_EFFECTIVE_EPOCH_MS
    }

    /**
     * Resolves the exact UTC offset in milliseconds for [timeZoneId] at [epochMs],
     * applying IANA tzdata 2026c overrides for Morocco and stale-tzdata Alberta,
     * plus optional [manualOffsetMinutes].
     */
    fun resolveOffsetMillis(
        timeZoneId: String,
        epochMs: Long,
        manualOffsetMinutes: Int = 0,
        deviceTzVersion: String = resolveDeviceTzDataVersion()
    ): Int {
        val normalizedId = timeZoneId.trim().ifBlank { "UTC" }
        val baseOffsetMs = when {
            normalizedId.equals(MOROCCO_TZ_ID, ignoreCase = true) &&
                epochMs >= MOROCCO_UTC0_EFFECTIVE_EPOCH_MS -> 0

            normalizedId.equals(ALBERTA_TZ_ID, ignoreCase = true) &&
                epochMs >= ALBERTA_UTC_MINUS_6_EFFECTIVE_EPOCH_MS &&
                isDeviceTzDataStale(deviceTzVersion) -> -6 * MILLIS_PER_HOUR

            else -> TimeZone.getTimeZone(normalizedId).getOffset(epochMs)
        }
        return baseOffsetMs + (manualOffsetMinutes * MILLIS_PER_MINUTE)
    }

    /**
     * Builds a deterministic fixed-offset [TimeZone] for formatting and calendar operations
     * without implicit host DST overrides.
     */
    fun buildFixedOffsetTimeZone(
        offsetMillis: Int,
        id: String = formatOffsetLabel(offsetMillis)
    ): TimeZone = SimpleTimeZone(offsetMillis, id)

    /**
     * Computes the exact half-open UTC epoch range `[startUtcMs, endUtcMsExclusive)` corresponding
     * to the local calendar date [localIsoDate] (`YYYY-MM-DD`) in [timeZoneId] (+ [manualOffsetMinutes]).
     *
     * Handles cross-midnight offsets as well as 23-hour spring-forward and 25-hour fall-back DST days.
     */
    fun computeLocalDayUtcRange(
        localIsoDate: String,
        timeZoneId: String,
        manualOffsetMinutes: Int = 0,
        deviceTzVersion: String = resolveDeviceTzDataVersion()
    ): Pair<Long, Long> {
        val trimmed = localIsoDate.trim()
        val match = ISO_DATE_REGEX.matchEntire(trimmed)
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            if (match != null) {
                val year = match.groupValues[1].toInt()
                val month = match.groupValues[2].toInt() - 1
                val day = match.groupValues[3].toInt()
                set(year, month, day, 0, 0, 0)
                set(Calendar.MILLISECOND, 0)
            } else {
                timeInMillis = System.currentTimeMillis()
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
        }
        val utcMidnightStartMs = utcCal.timeInMillis
        val utcMidnightNextMs = utcMidnightStartMs + MILLIS_PER_DAY

        val startUtcMs = resolveUtcInstantForLocalMidnight(
            utcMidnightMs = utcMidnightStartMs,
            timeZoneId = timeZoneId,
            manualOffsetMinutes = manualOffsetMinutes,
            deviceTzVersion = deviceTzVersion
        )
        val endUtcMsExclusive = resolveUtcInstantForLocalMidnight(
            utcMidnightMs = utcMidnightNextMs,
            timeZoneId = timeZoneId,
            manualOffsetMinutes = manualOffsetMinutes,
            deviceTzVersion = deviceTzVersion
        )
        return startUtcMs to endUtcMsExclusive
    }

    private fun resolveUtcInstantForLocalMidnight(
        utcMidnightMs: Long,
        timeZoneId: String,
        manualOffsetMinutes: Int,
        deviceTzVersion: String
    ): Long {
        var candidate = utcMidnightMs - resolveOffsetMillis(
            timeZoneId = timeZoneId,
            epochMs = utcMidnightMs,
            manualOffsetMinutes = manualOffsetMinutes,
            deviceTzVersion = deviceTzVersion
        )
        // Refine twice so offsets crossing a midnight DST/rule boundary converge cleanly.
        repeat(2) {
            val offsetAtCandidate = resolveOffsetMillis(
                timeZoneId = timeZoneId,
                epochMs = candidate,
                manualOffsetMinutes = manualOffsetMinutes,
                deviceTzVersion = deviceTzVersion
            )
            candidate = utcMidnightMs - offsetAtCandidate
        }
        return candidate
    }

    /**
     * Returns the ordered, distinct list of UTC calendar date keys (`YYYY-MM-DD`) intersecting
     * the half-open UTC range `[startUtcMs, endUtcMsExclusive)`.
     */
    fun utcDateKeysCoveringRange(startUtcMs: Long, endUtcMsExclusive: Long): List<String> {
        val lastInclusiveMs = (endUtcMsExclusive - 1L).coerceAtLeast(startUtcMs)
        val utcTz = TimeZone.getTimeZone("UTC")
        val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = utcTz
        }
        val startKey = formatter.format(Date(startUtcMs))
        val endKey = formatter.format(Date(lastInclusiveMs))
        if (startKey == endKey) {
            return listOf(startKey)
        }
        val keys = ArrayList<String>(3)
        val cursor = Calendar.getInstance(utcTz).apply {
            timeInMillis = startUtcMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        var guard = 0
        while (guard < 4) {
            val key = formatter.format(cursor.time)
            keys.add(key)
            if (key == endKey) {
                break
            }
            cursor.add(Calendar.DAY_OF_YEAR, 1)
            guard++
        }
        return keys
    }

    /**
     * Formats [epochMs] into 24-hour local `"HH:mm"` using [resolveOffsetMillis].
     */
    fun formatLocalKickoffTime(
        epochMs: Long,
        timeZoneId: String,
        manualOffsetMinutes: Int = 0,
        deviceTzVersion: String = resolveDeviceTzDataVersion()
    ): String {
        val offsetMs = resolveOffsetMillis(timeZoneId, epochMs, manualOffsetMinutes, deviceTzVersion)
        return SimpleDateFormat("HH:mm", Locale.US).apply {
            timeZone = buildFixedOffsetTimeZone(offsetMs, timeZoneId)
        }.format(Date(epochMs))
    }

    /**
     * Formats [epochMs] into 12-hour local `"h:mm a"` using [resolveOffsetMillis].
     */
    fun formatLocalKickoffTime12Hour(
        epochMs: Long,
        timeZoneId: String,
        manualOffsetMinutes: Int = 0,
        deviceTzVersion: String = resolveDeviceTzDataVersion()
    ): String {
        val offsetMs = resolveOffsetMillis(timeZoneId, epochMs, manualOffsetMinutes, deviceTzVersion)
        return SimpleDateFormat("h:mm a", Locale.US).apply {
            timeZone = buildFixedOffsetTimeZone(offsetMs, timeZoneId)
        }.format(Date(epochMs))
    }

    /**
     * Formats [epochMs] into local ISO date `"yyyy-MM-dd"` using [resolveOffsetMillis].
     */
    fun formatLocalIsoDate(
        epochMs: Long,
        timeZoneId: String,
        manualOffsetMinutes: Int = 0,
        deviceTzVersion: String = resolveDeviceTzDataVersion()
    ): String {
        val offsetMs = resolveOffsetMillis(timeZoneId, epochMs, manualOffsetMinutes, deviceTzVersion)
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = buildFixedOffsetTimeZone(offsetMs, timeZoneId)
        }.format(Date(epochMs))
    }

    /**
     * Resolves the UTC offset in minutes for [timeZoneId] at [epochMs].
     */
    fun getZoneOffsetMinutes(
        epochMs: Long,
        timeZoneId: String,
        manualOffsetMinutes: Int = 0,
        deviceTzVersion: String = resolveDeviceTzDataVersion()
    ): Int {
        return resolveOffsetMillis(
            timeZoneId = timeZoneId,
            epochMs = epochMs,
            manualOffsetMinutes = manualOffsetMinutes,
            deviceTzVersion = deviceTzVersion
        ) / MILLIS_PER_MINUTE
    }

    /**
     * Returns true iff [kickoffEpochMs] falls within `[localDayStartUtcMs, localDayEndUtcMsExclusive)`
     * for [localIsoDate] in [timeZoneId] (+ [manualOffsetMinutes]).
     */
    fun isEpochInLocalDay(
        kickoffEpochMs: Long,
        localIsoDate: String,
        timeZoneId: String = TimeZone.getDefault().id,
        manualOffsetMinutes: Int = 0,
        deviceTzVersion: String = resolveDeviceTzDataVersion()
    ): Boolean {
        if (kickoffEpochMs <= 0L || localIsoDate.isBlank()) return false
        val (startUtcMs, endUtcMsExclusive) = computeLocalDayUtcRange(
            localIsoDate = localIsoDate,
            timeZoneId = timeZoneId,
            manualOffsetMinutes = manualOffsetMinutes,
            deviceTzVersion = deviceTzVersion
        )
        return kickoffEpochMs in startUtcMs until endUtcMsExclusive
    }

    /**
     * Resolves the [MatchDayTab] corresponding to [kickoffEpochMs] relative to [nowEpochMs]
     * in [timeZoneId] (+ [manualOffsetMinutes]).
     */
    fun resolveDayTabForEpoch(
        kickoffEpochMs: Long,
        nowEpochMs: Long = System.currentTimeMillis(),
        timeZoneId: String = TimeZone.getDefault().id,
        manualOffsetMinutes: Int = 0,
        deviceTzVersion: String = resolveDeviceTzDataVersion()
    ): MatchDayTab {
        if (kickoffEpochMs <= 0L) return MatchDayTab.TODAY
        val todayLocalIso = formatLocalIsoDate(nowEpochMs, timeZoneId, manualOffsetMinutes, deviceTzVersion)
        val matchLocalIso = formatLocalIsoDate(kickoffEpochMs, timeZoneId, manualOffsetMinutes, deviceTzVersion)
        val dayDiff = daysBetweenIsoDates(todayLocalIso, matchLocalIso)
        return when {
            dayDiff <= -1 -> MatchDayTab.YESTERDAY
            dayDiff == 0 -> MatchDayTab.TODAY
            dayDiff == 1 -> MatchDayTab.TOMORROW
            dayDiff == 2 -> MatchDayTab.DAY_PLUS_2
            dayDiff == 3 -> MatchDayTab.DAY_PLUS_3
            dayDiff == 4 -> MatchDayTab.DAY_PLUS_4
            else -> MatchDayTab.DAY_PLUS_5
        }
    }

    /**
     * Computes exact signed day difference (`endIsoDate - startIsoDate`) for `"yyyy-MM-dd"` dates
     * using proleptic Gregorian epoch-day arithmetic (minSdk 24 compatible without java.time).
     */
    private fun daysBetweenIsoDates(startIsoDate: String, endIsoDate: String): Int {
        val startEpochDay = isoDateToEpochDay(startIsoDate) ?: return 0
        val endEpochDay = isoDateToEpochDay(endIsoDate) ?: return 0
        return (endEpochDay - startEpochDay).toInt()
    }

    private fun isoDateToEpochDay(isoDate: String): Long? {
        val match = ISO_DATE_REGEX.matchEntire(isoDate.trim()) ?: return null
        val rawYear = match.groupValues[1].toLongOrNull() ?: return null
        val month = match.groupValues[2].toLongOrNull() ?: return null
        val day = match.groupValues[3].toLongOrNull() ?: return null
        if (month !in 1L..12L || day !in 1L..31L) return null
        val year = rawYear - if (month <= 2L) 1L else 0L
        val era = (if (year >= 0L) year else year - 399L) / 400L
        val yearOfEra = year - era * 400L
        val dayOfYear = (153L * (month + if (month > 2L) -3L else 9L) + 2L) / 5L + day - 1L
        val dayOfEra = yearOfEra * 365L + yearOfEra / 4L - yearOfEra / 100L + dayOfYear
        return era * 146097L + dayOfEra - 719468L
    }

    /**
     * Formats [epochMs] into UTC ISO date `"yyyy-MM-dd"`.
     */
    fun formatUtcIsoDate(epochMs: Long): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date(epochMs))
    }

    /**
     * Formats [offsetMillis] into a canonical GMT offset badge (`"GMT+0"`, `"GMT+3"`, `"GMT-6"`, `"GMT+5:30"`).
     */
    fun formatOffsetLabel(offsetMillis: Int): String {
        val totalMinutes = offsetMillis / MILLIS_PER_MINUTE
        val sign = if (totalMinutes >= 0) "+" else "-"
        val absMins = abs(totalMinutes)
        val hours = absMins / 60
        val mins = absMins % 60
        return if (mins == 0) {
            "GMT$sign$hours"
        } else {
            String.format(Locale.US, "GMT%s%d:%02d", sign, hours, mins)
        }
    }
}
