package com.example.data.sync

import com.example.data.local.SyncDeltaDao
import com.example.data.model.SyncDeltaRecordEntity
import com.example.util.SecurityManager
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs

/**
 * Deterministic Hybrid Logical Clock for causal ordering across Phone and Android TV
 * even under minor wall-clock skew.
 */
data class HybridLogicalClock(
    val hlcTimestampMs: Long,
    val hlcCounter: Int = 0,
    val originDeviceId: String
) : Comparable<HybridLogicalClock> {

    override fun compareTo(other: HybridLogicalClock): Int {
        val tsCmp = hlcTimestampMs.compareTo(other.hlcTimestampMs)
        if (tsCmp != 0) return tsCmp
        val counterCmp = hlcCounter.compareTo(other.hlcCounter)
        if (counterCmp != 0) return counterCmp
        return originDeviceId.compareTo(other.originDeviceId)
    }

    companion object {
        fun fromRecord(record: SyncDeltaRecordEntity): HybridLogicalClock {
            return HybridLogicalClock(
                hlcTimestampMs = record.hlcTimestampMs,
                hlcCounter = record.hlcCounter,
                originDeviceId = record.originDeviceId
            )
        }

        fun tick(
            physicalNowMs: Long,
            lastLocal: HybridLogicalClock?,
            localDeviceId: String
        ): HybridLogicalClock {
            val prevTs = lastLocal?.hlcTimestampMs ?: 0L
            val nextTs = maxOf(physicalNowMs, prevTs)
            val nextCounter = if (lastLocal != null && nextTs == prevTs) {
                lastLocal.hlcCounter + 1
            } else {
                0
            }
            return HybridLogicalClock(
                hlcTimestampMs = nextTs,
                hlcCounter = nextCounter,
                originDeviceId = localDeviceId
            )
        }

        fun receive(
            physicalNowMs: Long,
            lastLocal: HybridLogicalClock?,
            remote: HybridLogicalClock,
            localDeviceId: String
        ): HybridLogicalClock {
            val localTs = lastLocal?.hlcTimestampMs ?: 0L
            val remoteTs = remote.hlcTimestampMs
            val nextTs = maxOf(physicalNowMs, localTs, remoteTs)
            val nextCounter = when {
                nextTs == localTs && nextTs == remoteTs ->
                    maxOf(lastLocal?.hlcCounter ?: 0, remote.hlcCounter) + 1
                nextTs == localTs -> (lastLocal?.hlcCounter ?: 0) + 1
                nextTs == remoteTs -> remote.hlcCounter + 1
                else -> 0
            }
            return HybridLogicalClock(
                hlcTimestampMs = nextTs,
                hlcCounter = nextCounter,
                originDeviceId = localDeviceId
            )
        }
    }
}

/**
 * Incremental delta batch exchanged over the encrypted Sync v2 WebSocket channel.
 */
data class SyncDeltaPacket(
    val fromDeviceId: String,
    val sinceRevision: Long,
    val latestRevision: Long,
    val entries: List<SyncDeltaRecordEntity>,
    val hasMore: Boolean = false
) {
    fun toJson(): JSONObject {
        val arr = JSONArray()
        for (entry in entries) {
            arr.put(
                JSONObject().apply {
                    put("recordKey", entry.recordKey)
                    put("domain", entry.domain)
                    put("payloadJson", entry.payloadJson)
                    put("isDeleted", entry.isDeleted)
                    put("hlcTimestampMs", entry.hlcTimestampMs)
                    put("hlcCounter", entry.hlcCounter)
                    put("originDeviceId", entry.originDeviceId)
                    put("revision", entry.revision)
                }
            )
        }
        return JSONObject().apply {
            put("kind", FRAME_KIND_BATCH)
            put("fromDeviceId", fromDeviceId)
            put("sinceRevision", sinceRevision)
            put("latestRevision", latestRevision)
            put("entries", arr)
            put("hasMore", hasMore)
        }
    }

    companion object {
        const val FRAME_KIND_REQ = "DELTA_SYNC_REQ"
        const val FRAME_KIND_BATCH = "DELTA_SYNC_BATCH"
        const val FRAME_KIND_ACK = "DELTA_SYNC_ACK"

        fun fromJson(obj: JSONObject): SyncDeltaPacket? {
            val fromDeviceId = obj.optString("fromDeviceId", "").trim()
            if (fromDeviceId.isEmpty()) return null
            val sinceRevision = obj.optLong("sinceRevision", 0L).coerceAtLeast(0L)
            val latestRevision = obj.optLong("latestRevision", sinceRevision).coerceAtLeast(sinceRevision)
            val hasMore = obj.optBoolean("hasMore", false)
            val arr = obj.optJSONArray("entries")
            val parsedEntries = mutableListOf<SyncDeltaRecordEntity>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i)
                    if (item != null) {
                        val key = item.optString("recordKey", "").trim()
                        val domain = item.optString("domain", "").trim()
                        val origin = item.optString("originDeviceId", fromDeviceId).trim()
                        if (key.isNotEmpty() && domain.isNotEmpty()) {
                            parsedEntries.add(
                                SyncDeltaRecordEntity(
                                    recordKey = key,
                                    domain = domain,
                                    payloadJson = item.optString("payloadJson", "{}").ifBlank { "{}" },
                                    isDeleted = item.optBoolean("isDeleted", false),
                                    hlcTimestampMs = item.optLong("hlcTimestampMs", 0L),
                                    hlcCounter = item.optInt("hlcCounter", 0),
                                    originDeviceId = origin.ifEmpty { fromDeviceId },
                                    revision = item.optLong("revision", 0L)
                                )
                            )
                        }
                    }
                }
            }
            return SyncDeltaPacket(
                fromDeviceId = fromDeviceId,
                sinceRevision = sinceRevision,
                latestRevision = latestRevision,
                entries = parsedEntries,
                hasMore = hasMore
            )
        }
    }
}

/**
 * Receiver acknowledgment sent only after a [SyncDeltaPacket] batch has been persisted locally.
 */
data class SyncDeltaAck(
    val fromDeviceId: String,
    val ackedRevision: Long,
    val appliedCount: Int = 0,
    val skippedCount: Int = 0
) {
    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("kind", SyncDeltaPacket.FRAME_KIND_ACK)
            put("fromDeviceId", fromDeviceId)
            put("ackedRevision", ackedRevision)
            put("appliedCount", appliedCount)
            put("skippedCount", skippedCount)
        }
    }

    companion object {
        fun fromJson(obj: JSONObject): SyncDeltaAck? {
            val fromDeviceId = obj.optString("fromDeviceId", "").trim()
            if (fromDeviceId.isEmpty()) return null
            val ackedRevision = obj.optLong("ackedRevision", 0L).coerceAtLeast(0L)
            val appliedCount = obj.optInt("appliedCount", 0).coerceAtLeast(0)
            val skippedCount = obj.optInt("skippedCount", 0).coerceAtLeast(0)
            return SyncDeltaAck(
                fromDeviceId = fromDeviceId,
                ackedRevision = ackedRevision,
                appliedCount = appliedCount,
                skippedCount = skippedCount
            )
        }
    }
}

data class SyncDeltaMergeResult(
    val appliedCount: Int,
    val skippedStaleCount: Int,
    val mergedRecords: List<SyncDeltaRecordEntity>
)

/**
 * Incremental Delta Sync Engine with Hybrid Logical Clock (HLC) conflict resolution:
 * - Rejects device-local hardware & active playlist keys (ADR-004).
 * - Preserves tombstones (isDeleted = true) under LWW so un-favoriting never resurrects.
 * - Resolves RESUME conflicts within a 10-minute window by keeping farthest progress unless
 *   a newer HLC explicitly restarts playback from 00:00 (positionMs == 0L).
 * - Ensures PLAYLIST domain credentials remain encrypted via [SecurityManager].
 */
object SyncDeltaEngine {

    const val DOMAIN_FAVORITE = "FAVORITE"
    const val DOMAIN_RESUME = "RESUME"
    const val DOMAIN_TEAM = "TEAM"
    const val DOMAIN_PREFERENCE = "PREFERENCE"
    const val DOMAIN_PLAYLIST = "PLAYLIST"

    const val RESUME_CONFLICT_WINDOW_MS: Long = 600_000L // 10 minutes
    const val DEFAULT_TOMBSTONE_RETENTION_MS: Long = 30L * 24L * 60L * 60L * 1_000L // 30 days
    const val DEFAULT_BATCH_LIMIT: Int = 500

    /**
     * Explicit ADR-004 denylist of device-local keys that must NEVER synchronize across Phone & TV.
     */
    val DEVICE_LOCAL_KEY_DENYLIST: Set<String> = setOf(
        "device_buffer_cap",
        "device_pip_enabled",
        "device_active_screen",
        "device_active_playlist_id"
    )

    fun isDeviceLocalDeniedKey(recordKey: String): Boolean {
        val clean = recordKey.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty()) return true
        if (clean in DEVICE_LOCAL_KEY_DENYLIST) return true
        val leafKey = clean.substringAfterLast(':')
        return leafKey in DEVICE_LOCAL_KEY_DENYLIST
    }

    /**
     * Ensures credentials inside PLAYLIST domain JSON payloads remain encrypted at rest and in transit.
     */
    fun ensurePlaylistPayloadEncrypted(payloadJson: String): String {
        val obj = runCatching { JSONObject(payloadJson) }.getOrNull() ?: return payloadJson
        var mutated = false
        val rawPassword = obj.optString("password", "")
        if (rawPassword.isNotEmpty() &&
            !rawPassword.startsWith(SecurityManager.ENCRYPTED_PREFIX) &&
            !rawPassword.startsWith(SecurityManager.FALLBACK_PREFIX)
        ) {
            obj.put("password", SecurityManager.encryptSecret(rawPassword))
            mutated = true
        }
        val rawUsername = obj.optString("username", "")
        if (rawUsername.isNotEmpty() &&
            !rawUsername.startsWith(SecurityManager.ENCRYPTED_PREFIX) &&
            !rawUsername.startsWith(SecurityManager.FALLBACK_PREFIX)
        ) {
            obj.put("username", SecurityManager.encryptSecret(rawUsername))
            mutated = true
        }
        return if (mutated) obj.toString() else payloadJson
    }

    /**
     * Deterministic conflict resolution between an existing [local] record and an [incoming] peer delta.
     * Returns the winning merged [SyncDeltaRecordEntity] to persist, or `null` if [incoming] is
     * rejected (device-local denylist) or stale relative to [local].
     */
    fun mergeIncomingEntry(
        local: SyncDeltaRecordEntity?,
        incoming: SyncDeltaRecordEntity
    ): SyncDeltaRecordEntity? {
        if (isDeviceLocalDeniedKey(incoming.recordKey)) {
            return null
        }

        val normalizedDomain = incoming.domain.trim().uppercase(Locale.ROOT)
        val safeIncoming = if (normalizedDomain == DOMAIN_PLAYLIST) {
            incoming.copy(
                domain = normalizedDomain,
                payloadJson = ensurePlaylistPayloadEncrypted(incoming.payloadJson)
            )
        } else {
            incoming.copy(domain = normalizedDomain)
        }

        if (local == null) {
            return safeIncoming
        }

        val localHlc = HybridLogicalClock.fromRecord(local)
        val incomingHlc = HybridLogicalClock.fromRecord(safeIncoming)

        if (normalizedDomain == DOMAIN_RESUME && !local.isDeleted && !safeIncoming.isDeleted) {
            val localPos = extractResumePositionMs(local.payloadJson)
            val incomingPos = extractResumePositionMs(safeIncoming.payloadJson)
            val deltaMs = abs(local.hlcTimestampMs - safeIncoming.hlcTimestampMs)

            val incomingIsExplicitRestart = incomingPos == 0L && incomingHlc > localHlc
            val localIsExplicitRestart = localPos == 0L && localHlc > incomingHlc

            if (deltaMs <= RESUME_CONFLICT_WINDOW_MS && !incomingIsExplicitRestart && !localIsExplicitRestart) {
                return when {
                    incomingPos > localPos -> {
                        val winningClock = if (incomingHlc >= localHlc) incomingHlc else localHlc
                        safeIncoming.copy(
                            hlcTimestampMs = winningClock.hlcTimestampMs,
                            hlcCounter = winningClock.hlcCounter,
                            originDeviceId = winningClock.originDeviceId
                        )
                    }
                    localPos > incomingPos -> null
                    else -> if (incomingHlc > localHlc) safeIncoming else null
                }
            }
            return if (incomingHlc > localHlc) safeIncoming else null
        }

        // FAVORITE, TEAM, PREFERENCE, PLAYLIST, and all tombstone comparisons use strict HLC LWW.
        return if (incomingHlc > localHlc) safeIncoming else null
    }

    /**
     * Records a local mutation into Room with the next monotonic local revision.
     * Rejects denylisted device-local keys cleanly by returning `null`.
     */
    suspend fun recordLocalMutation(
        dao: SyncDeltaDao,
        recordKey: String,
        domain: String,
        payloadJson: String,
        isDeleted: Boolean = false,
        hlcTimestampMs: Long,
        hlcCounter: Int = 0,
        originDeviceId: String
    ): SyncDeltaRecordEntity? {
        if (isDeviceLocalDeniedKey(recordKey)) {
            return null
        }
        val normalizedDomain = domain.trim().uppercase(Locale.ROOT)
        val safePayload = if (normalizedDomain == DOMAIN_PLAYLIST) {
            ensurePlaylistPayloadEncrypted(payloadJson)
        } else {
            payloadJson
        }
        val nextRevision = (dao.getMaxRevision() ?: 0L) + 1L
        val entity = SyncDeltaRecordEntity(
            recordKey = recordKey.trim(),
            domain = normalizedDomain,
            payloadJson = safePayload,
            isDeleted = isDeleted,
            hlcTimestampMs = hlcTimestampMs,
            hlcCounter = hlcCounter,
            originDeviceId = originDeviceId.trim(),
            revision = nextRevision
        )
        dao.upsert(entity)
        return entity
    }

    /**
     * Builds an incremental [SyncDeltaPacket] containing ONLY records with `revision > sinceRevision`.
     * Supports echo-loop suppression via [excludeOriginDeviceId] and cursor pagination via `hasMore`.
     */
    suspend fun buildOutgoingPacket(
        dao: SyncDeltaDao,
        localDeviceId: String,
        sinceRevision: Long,
        limit: Int = DEFAULT_BATCH_LIMIT,
        excludeOriginDeviceId: String? = null
    ): SyncDeltaPacket {
        val safeSince = sinceRevision.coerceAtLeast(0L)
        val safeLimit = limit.coerceAtLeast(1)
        val rawRows = dao.getDeltasSince(sinceRevision = safeSince, limit = safeLimit + 1)
        val hasMore = rawRows.size > safeLimit
        val pageRows = rawRows.take(safeLimit)
        val latestRev = pageRows.maxOfOrNull { it.revision } ?: safeSince
        val excludedPeer = excludeOriginDeviceId?.trim().orEmpty()
        val filtered = pageRows.filterNot { row ->
            isDeviceLocalDeniedKey(row.recordKey) ||
                (excludedPeer.isNotEmpty() && row.originDeviceId.equals(excludedPeer, ignoreCase = true))
        }
        return SyncDeltaPacket(
            fromDeviceId = localDeviceId.trim(),
            sinceRevision = safeSince,
            latestRevision = latestRev,
            entries = filtered,
            hasMore = hasMore
        )
    }

    /**
     * Applies an incoming [SyncDeltaPacket] against local Room storage using [mergeIncomingEntry].
     * Assigns local monotonic revisions to winning entries and skips stale/denylisted entries.
     */
    suspend fun applyIncomingPacket(
        dao: SyncDeltaDao,
        packet: SyncDeltaPacket
    ): SyncDeltaMergeResult {
        var nextRevision = dao.getMaxRevision() ?: 0L
        var applied = 0
        var skipped = 0
        val toPersist = mutableListOf<SyncDeltaRecordEntity>()

        for (incoming in packet.entries) {
            if (isDeviceLocalDeniedKey(incoming.recordKey)) {
                skipped += 1
            } else {
                val local = dao.getByKey(incoming.recordKey)
                val merged = mergeIncomingEntry(local = local, incoming = incoming)
                if (merged != null) {
                    nextRevision += 1L
                    val persisted = merged.copy(revision = nextRevision)
                    toPersist.add(persisted)
                    applied += 1
                } else {
                    skipped += 1
                }
            }
        }

        if (toPersist.isNotEmpty()) {
            dao.upsertAll(toPersist)
        }
        return SyncDeltaMergeResult(
            appliedCount = applied,
            skippedStaleCount = skipped,
            mergedRecords = toPersist
        )
    }

    /**
     * Prunes tombstones older than [retentionMs] (default 30 days) to prevent unbounded table growth.
     */
    suspend fun pruneExpiredTombstones(
        dao: SyncDeltaDao,
        nowMs: Long = System.currentTimeMillis(),
        retentionMs: Long = DEFAULT_TOMBSTONE_RETENTION_MS
    ): Int {
        val cutoff = (nowMs - retentionMs).coerceAtLeast(0L)
        return dao.pruneOldTombstones(cutoff)
    }

    private fun extractResumePositionMs(payloadJson: String): Long {
        val obj = runCatching { JSONObject(payloadJson) }.getOrNull() ?: return 0L
        return when {
            obj.has("positionMs") -> obj.optLong("positionMs", 0L).coerceAtLeast(0L)
            obj.has("lastPositionMs") -> obj.optLong("lastPositionMs", 0L).coerceAtLeast(0L)
            else -> 0L
        }
    }
}
