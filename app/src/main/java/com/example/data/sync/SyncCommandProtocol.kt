package com.example.data.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Formal 12-state lifecycle machine for SetPlay Phone-to-TV Sync v2.
 */
enum class SyncSessionLifecycleState {
    UNPAIRED,
    PAIRING_REQ,
    SYNCING,
    CONNECTED,
    REMOTE_CONTROL,
    INDEPENDENT_BROWSE,
    TV_PLAYBACK_ACTIVE,
    SWITCHING_MEDIA,
    PLAYBACK_STOPPED,
    DISCONNECTED,
    RECONNECTING,
    UNPAIRED_REVOKED
}

/**
 * Typed remote control and playback commands routed over the encrypted Sync v2 WebSocket channel.
 */
enum class SyncCommandType {
    CMD_PLAY,
    CMD_PAUSE,
    CMD_RESUME,
    CMD_STOP,
    CMD_SEEK,
    CMD_ZAP_NEXT,
    CMD_ZAP_PREV,
    CMD_SUBTITLE,
    CMD_NAVIGATE_EXPLICIT,
    CMD_SWITCH_PROFILE,
    CMD_TAKE_CONTROL,
    CMD_ROLLBACK_PREVIOUS
}

/**
 * Standardized error taxonomy for Sync v2 command validation and TV playback switching.
 */
enum class SyncPlaybackErrorCode {
    NONE,
    PROVIDER_REJECTED,
    STREAM_UNAVAILABLE,
    TIMEOUT,
    TV_BUSY,
    STALE_COMMAND,
    UNAUTHORIZED_LEASE
}

object SyncProtocolFrameKind {
    const val COMMAND = "COMMAND"
    const val ACK = "ACK"
    const val STATE_SNAPSHOT = "STATE_SNAPSHOT"
    const val STATE_REQUEST = "STATE_REQUEST"
}

data class SyncCommandEnvelope(
    val cmdId: String,
    val seq: Long,
    val deviceId: String,
    val issuedAtMs: Long,
    val ttlMs: Long = DEFAULT_COMMAND_TTL_MS,
    val type: SyncCommandType,
    val payloadJson: String = "{}"
) {
    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("kind", SyncProtocolFrameKind.COMMAND)
            put("cmdId", cmdId)
            put("seq", seq)
            put("deviceId", deviceId)
            put("issuedAtMs", issuedAtMs)
            put("ttlMs", ttlMs)
            put("type", type.name)
            put("payloadJson", payloadJson)
        }
    }

    companion object {
        const val DEFAULT_COMMAND_TTL_MS = 8_000L

        fun fromJson(obj: JSONObject): SyncCommandEnvelope? {
            val cmdId = obj.optString("cmdId", "").trim()
            val seq = obj.optLong("seq", -1L)
            val deviceId = obj.optString("deviceId", "").trim()
            val issuedAtMs = obj.optLong("issuedAtMs", 0L)
            val ttlMs = obj.optLong("ttlMs", DEFAULT_COMMAND_TTL_MS)
            val typeName = obj.optString("type", "").trim()
            val type = runCatching { SyncCommandType.valueOf(typeName) }.getOrNull() ?: return null
            if (cmdId.isEmpty() || seq <= 0L || deviceId.isEmpty()) return null
            val payload = obj.optString("payloadJson", "{}").ifBlank { "{}" }
            return SyncCommandEnvelope(
                cmdId = cmdId,
                seq = seq,
                deviceId = deviceId,
                issuedAtMs = issuedAtMs,
                ttlMs = ttlMs.coerceAtLeast(1L),
                type = type,
                payloadJson = payload
            )
        }
    }
}

data class SyncCommandAck(
    val cmdId: String,
    val seq: Long,
    val accepted: Boolean,
    val reason: String = "",
    val errorCode: SyncPlaybackErrorCode = SyncPlaybackErrorCode.NONE,
    val stateVersion: Long = 0L
) {
    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("kind", SyncProtocolFrameKind.ACK)
            put("cmdId", cmdId)
            put("seq", seq)
            put("accepted", accepted)
            put("reason", reason)
            put("errorCode", errorCode.name)
            put("stateVersion", stateVersion)
        }
    }

    companion object {
        fun fromJson(obj: JSONObject): SyncCommandAck? {
            val cmdId = obj.optString("cmdId", "").trim()
            if (cmdId.isEmpty()) return null
            val errorName = obj.optString("errorCode", SyncPlaybackErrorCode.NONE.name).trim()
            val errorCode = runCatching { SyncPlaybackErrorCode.valueOf(errorName) }
                .getOrDefault(SyncPlaybackErrorCode.NONE)
            return SyncCommandAck(
                cmdId = cmdId,
                seq = obj.optLong("seq", 0L),
                accepted = obj.optBoolean("accepted", false),
                reason = obj.optString("reason", ""),
                errorCode = errorCode,
                stateVersion = obj.optLong("stateVersion", 0L)
            )
        }
    }
}

data class TvStateSnapshot(
    val stateVersion: Long,
    val lifecycleState: SyncSessionLifecycleState,
    val activeScreen: String,
    val isPlaying: Boolean,
    val streamId: String,
    val streamName: String,
    val streamType: String,
    val positionMs: Long,
    val durationMs: Long,
    val activeSubtitleLang: String,
    val hasRollbackStream: Boolean,
    val rollbackStreamName: String,
    val lastErrorCode: SyncPlaybackErrorCode = SyncPlaybackErrorCode.NONE,
    val lastErrorMessage: String = "",
    val timestampMs: Long = 0L
) {
    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("kind", SyncProtocolFrameKind.STATE_SNAPSHOT)
            put("stateVersion", stateVersion)
            put("lifecycleState", lifecycleState.name)
            put("activeScreen", activeScreen)
            put("isPlaying", isPlaying)
            put("streamId", streamId)
            put("streamName", streamName)
            put("streamType", streamType)
            put("positionMs", positionMs)
            put("durationMs", durationMs)
            put("activeSubtitleLang", activeSubtitleLang)
            put("hasRollbackStream", hasRollbackStream)
            put("rollbackStreamName", rollbackStreamName)
            put("lastErrorCode", lastErrorCode.name)
            put("lastErrorMessage", lastErrorMessage)
            put("timestampMs", timestampMs)
        }
    }

    companion object {
        fun empty(lifecycleState: SyncSessionLifecycleState = SyncSessionLifecycleState.UNPAIRED): TvStateSnapshot {
            return TvStateSnapshot(
                stateVersion = 0L,
                lifecycleState = lifecycleState,
                activeScreen = "HOME",
                isPlaying = false,
                streamId = "",
                streamName = "",
                streamType = "",
                positionMs = 0L,
                durationMs = 0L,
                activeSubtitleLang = "",
                hasRollbackStream = false,
                rollbackStreamName = "",
                lastErrorCode = SyncPlaybackErrorCode.NONE,
                lastErrorMessage = "",
                timestampMs = 0L
            )
        }

        fun fromJson(obj: JSONObject): TvStateSnapshot? {
            val lifecycleName = obj.optString("lifecycleState", SyncSessionLifecycleState.DISCONNECTED.name).trim()
            val lifecycle = runCatching { SyncSessionLifecycleState.valueOf(lifecycleName) }
                .getOrDefault(SyncSessionLifecycleState.DISCONNECTED)
            val errName = obj.optString("lastErrorCode", SyncPlaybackErrorCode.NONE.name).trim()
            val errCode = runCatching { SyncPlaybackErrorCode.valueOf(errName) }
                .getOrDefault(SyncPlaybackErrorCode.NONE)
            return TvStateSnapshot(
                stateVersion = obj.optLong("stateVersion", 0L),
                lifecycleState = lifecycle,
                activeScreen = obj.optString("activeScreen", "HOME"),
                isPlaying = obj.optBoolean("isPlaying", false),
                streamId = obj.optString("streamId", ""),
                streamName = obj.optString("streamName", ""),
                streamType = obj.optString("streamType", ""),
                positionMs = obj.optLong("positionMs", 0L),
                durationMs = obj.optLong("durationMs", 0L),
                activeSubtitleLang = obj.optString("activeSubtitleLang", ""),
                hasRollbackStream = obj.optBoolean("hasRollbackStream", false),
                rollbackStreamName = obj.optString("rollbackStreamName", ""),
                lastErrorCode = errCode,
                lastErrorMessage = obj.optString("lastErrorMessage", ""),
                timestampMs = obj.optLong("timestampMs", 0L)
            )
        }
    }
}

/**
 * Thread-safe sequenced command admission gate:
 * 1) Rejects expired commands where (nowMs() - issuedAtMs) > ttlMs with [SyncPlaybackErrorCode.STALE_COMMAND].
 * 2) Rejects duplicate cmdId (bounded 128-entry LRU set) and out-of-order seq <= lastAppliedSeqForDevice
 *    with [SyncPlaybackErrorCode.STALE_COMMAND].
 * 3) Enforces Single-Phone Active Control Lease ([activeLeaseDeviceId]); rejects foreign devices with
 *    [SyncPlaybackErrorCode.UNAUTHORIZED_LEASE] unless [SyncCommandType.CMD_TAKE_CONTROL] transfers the lease.
 */
class SyncCommandGate(
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    private val lock = Any()
    private val seenCmdIds = LinkedHashSet<String>(MAX_SEEN_CMD_IDS + 1)
    private val lastAppliedSeqByDevice = mutableMapOf<String, Long>()

    @Volatile
    private var activeLeaseDeviceId: String? = null

    fun getActiveLeaseDeviceId(): String? = synchronized(lock) { activeLeaseDeviceId }

    fun setActiveLeaseDeviceId(deviceId: String?) = synchronized(lock) {
        activeLeaseDeviceId = deviceId?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun getLastAppliedSeq(deviceId: String): Long = synchronized(lock) {
        lastAppliedSeqByDevice[deviceId.trim()] ?: 0L
    }

    fun reset() = synchronized(lock) {
        seenCmdIds.clear()
        lastAppliedSeqByDevice.clear()
        activeLeaseDeviceId = null
    }

    fun validate(envelope: SyncCommandEnvelope, currentStateVersion: Long = 0L): SyncCommandAck = synchronized(lock) {
        val now = nowMs()
        val ageMs = now - envelope.issuedAtMs
        if (ageMs > envelope.ttlMs) {
            return SyncCommandAck(
                cmdId = envelope.cmdId,
                seq = envelope.seq,
                accepted = false,
                reason = "Command expired (age ${ageMs}ms > TTL ${envelope.ttlMs}ms)",
                errorCode = SyncPlaybackErrorCode.STALE_COMMAND,
                stateVersion = currentStateVersion
            )
        }

        val cleanCmdId = envelope.cmdId.trim()
        val cleanDeviceId = envelope.deviceId.trim()
        if (cleanCmdId.isEmpty() || cleanDeviceId.isEmpty()) {
            return SyncCommandAck(
                cmdId = envelope.cmdId,
                seq = envelope.seq,
                accepted = false,
                reason = "Missing command or device identifier",
                errorCode = SyncPlaybackErrorCode.STALE_COMMAND,
                stateVersion = currentStateVersion
            )
        }

        if (seenCmdIds.contains(cleanCmdId)) {
            return SyncCommandAck(
                cmdId = cleanCmdId,
                seq = envelope.seq,
                accepted = false,
                reason = "Duplicate command ID",
                errorCode = SyncPlaybackErrorCode.STALE_COMMAND,
                stateVersion = currentStateVersion
            )
        }

        val lastSeq = lastAppliedSeqByDevice[cleanDeviceId] ?: 0L
        if (envelope.seq <= lastSeq) {
            return SyncCommandAck(
                cmdId = cleanCmdId,
                seq = envelope.seq,
                accepted = false,
                reason = "Out-of-order sequence (${envelope.seq} <= $lastSeq)",
                errorCode = SyncPlaybackErrorCode.STALE_COMMAND,
                stateVersion = currentStateVersion
            )
        }

        val currentOwner = activeLeaseDeviceId
        if (envelope.type == SyncCommandType.CMD_TAKE_CONTROL) {
            activeLeaseDeviceId = cleanDeviceId
            recordAcceptedLocked(cleanCmdId, cleanDeviceId, envelope.seq)
            return SyncCommandAck(
                cmdId = cleanCmdId,
                seq = envelope.seq,
                accepted = true,
                reason = "Control lease granted",
                errorCode = SyncPlaybackErrorCode.NONE,
                stateVersion = currentStateVersion
            )
        }

        if (currentOwner != null && currentOwner != cleanDeviceId) {
            return SyncCommandAck(
                cmdId = cleanCmdId,
                seq = envelope.seq,
                accepted = false,
                reason = "Another phone currently holds the active control lease",
                errorCode = SyncPlaybackErrorCode.UNAUTHORIZED_LEASE,
                stateVersion = currentStateVersion
            )
        }

        if (currentOwner == null) {
            activeLeaseDeviceId = cleanDeviceId
        }
        recordAcceptedLocked(cleanCmdId, cleanDeviceId, envelope.seq)
        return SyncCommandAck(
            cmdId = cleanCmdId,
            seq = envelope.seq,
            accepted = true,
            reason = "Accepted",
            errorCode = SyncPlaybackErrorCode.NONE,
            stateVersion = currentStateVersion
        )
    }

    private fun recordAcceptedLocked(cmdId: String, deviceId: String, seq: Long) {
        if (seenCmdIds.size >= MAX_SEEN_CMD_IDS) {
            val oldest = seenCmdIds.iterator()
            if (oldest.hasNext()) {
                oldest.next()
                oldest.remove()
            }
        }
        seenCmdIds.add(cmdId)
        lastAppliedSeqByDevice[deviceId] = seq
    }

    companion object {
        const val MAX_SEEN_CMD_IDS = 128
    }
}

data class PlaybackSwitchOutcome(
    val success: Boolean,
    val errorCode: SyncPlaybackErrorCode = SyncPlaybackErrorCode.NONE,
    val errorMessage: String = "",
    val activeStream: RemotePlayCommand? = null,
    val rollbackStream: RemotePlayCommand? = null,
    val superseded: Boolean = false
)

/**
 * Single-slot conflated playback switch executor backed by a [Mutex] and cancellable [Job]:
 * - Rapid CMD_PLAY taps cancel any in-flight stream load and execute ONLY the latest request.
 * - Always caches the previously active [RemotePlayCommand] as rollbackStream and invokes
 *   [stopAndReleaseCurrent] before opening the next stream (`max_connections = 1` safe).
 * - Preserves rollbackStream on failure and restores it via [rollbackToPrevious].
 */
class TvPlaybackSwitchCoordinator(
    private val scope: CoroutineScope,
    private val stopAndReleaseCurrent: suspend () -> Unit,
    private val startStream: suspend (RemotePlayCommand) -> SyncPlaybackErrorCode,
    private val onStateTransition: ((isSwitching: Boolean, activeStream: RemotePlayCommand?, rollbackStream: RemotePlayCommand?, errorCode: SyncPlaybackErrorCode) -> Unit)? = null
) {
    private val switchMutex = Mutex()
    private val slotLock = Any()

    private var latestRequestSeq: Long = 0L
    private var inFlightJob: Job? = null
    private var inFlightDeferred: CompletableDeferred<PlaybackSwitchOutcome>? = null

    @Volatile
    private var currentActiveStream: RemotePlayCommand? = null

    @Volatile
    private var cachedRollbackStream: RemotePlayCommand? = null

    fun getActiveStream(): RemotePlayCommand? = currentActiveStream

    fun getRollbackStream(): RemotePlayCommand? = cachedRollbackStream

    /**
     * Seeds the coordinator with an already-playing local TV stream so the first remote
     * switch caches it properly as the rollback candidate.
     */
    fun seedActiveStream(stream: RemotePlayCommand?) {
        currentActiveStream = stream
    }

    /**
     * Enqueues a conflated playback switch to [nextStream], cancelling any in-flight switch.
     */
    suspend fun switchToStream(nextStream: RemotePlayCommand): PlaybackSwitchOutcome {
        val deferred = CompletableDeferred<PlaybackSwitchOutcome>()
        val myRequestSeq: Long

        synchronized(slotLock) {
            latestRequestSeq += 1L
            myRequestSeq = latestRequestSeq

            val prevDeferred = inFlightDeferred
            inFlightJob?.cancel()
            prevDeferred?.complete(
                PlaybackSwitchOutcome(
                    success = false,
                    errorCode = SyncPlaybackErrorCode.NONE,
                    errorMessage = "Superseded by newer playback request",
                    activeStream = currentActiveStream,
                    rollbackStream = cachedRollbackStream,
                    superseded = true
                )
            )

            inFlightDeferred = deferred
            inFlightJob = scope.launch {
                val outcome = executeSerializedSwitch(myRequestSeq, nextStream)
                deferred.complete(outcome)
            }
        }

        return deferred.await()
    }

    private suspend fun executeSerializedSwitch(
        requestSeq: Long,
        nextStream: RemotePlayCommand
    ): PlaybackSwitchOutcome {
        return try {
            switchMutex.withLock {
                if (isSuperseded(requestSeq)) {
                    return PlaybackSwitchOutcome(
                        success = false,
                        errorMessage = "Superseded before execution",
                        activeStream = currentActiveStream,
                        rollbackStream = cachedRollbackStream,
                        superseded = true
                    )
                }

                val previous = currentActiveStream
                if (previous != null && previous.streamId != nextStream.streamId) {
                    cachedRollbackStream = previous
                }

                onStateTransition?.invoke(true, currentActiveStream, cachedRollbackStream, SyncPlaybackErrorCode.NONE)

                // Always release the current ExoPlayer IPTV socket before opening the next stream
                withContext(NonCancellable) {
                    runCatching { stopAndReleaseCurrent() }
                }

                if (isSuperseded(requestSeq)) {
                    return PlaybackSwitchOutcome(
                        success = false,
                        errorMessage = "Superseded after release",
                        activeStream = null,
                        rollbackStream = cachedRollbackStream,
                        superseded = true
                    )
                }

                val errorCode = try {
                    startStream(nextStream)
                } catch (ce: CancellationException) {
                    withContext(NonCancellable) {
                        runCatching { stopAndReleaseCurrent() }
                    }
                    throw ce
                } catch (_: TimeoutCancellationException) {
                    SyncPlaybackErrorCode.TIMEOUT
                } catch (_: Exception) {
                    SyncPlaybackErrorCode.STREAM_UNAVAILABLE
                }

                if (isSuperseded(requestSeq)) {
                    withContext(NonCancellable) {
                        runCatching { stopAndReleaseCurrent() }
                    }
                    return PlaybackSwitchOutcome(
                        success = false,
                        errorMessage = "Superseded after start",
                        activeStream = null,
                        rollbackStream = cachedRollbackStream,
                        superseded = true
                    )
                }

                if (errorCode == SyncPlaybackErrorCode.NONE) {
                    currentActiveStream = nextStream
                    onStateTransition?.invoke(false, currentActiveStream, cachedRollbackStream, SyncPlaybackErrorCode.NONE)
                    PlaybackSwitchOutcome(
                        success = true,
                        errorCode = SyncPlaybackErrorCode.NONE,
                        activeStream = currentActiveStream,
                        rollbackStream = cachedRollbackStream
                    )
                } else {
                    // Preserve cachedRollbackStream so CMD_ROLLBACK_PREVIOUS can restore it cleanly
                    currentActiveStream = null
                    onStateTransition?.invoke(false, null, cachedRollbackStream, errorCode)
                    PlaybackSwitchOutcome(
                        success = false,
                        errorCode = errorCode,
                        errorMessage = "Playback switch failed (${errorCode.name})",
                        activeStream = null,
                        rollbackStream = cachedRollbackStream
                    )
                }
            }
        } catch (_: CancellationException) {
            PlaybackSwitchOutcome(
                success = false,
                errorMessage = "Cancelled by newer playback request",
                activeStream = currentActiveStream,
                rollbackStream = cachedRollbackStream,
                superseded = true
            )
        }
    }

    /**
     * Stops any in-flight switch and cleanly releases the active ExoPlayer instance.
     */
    suspend fun stopPlayback() {
        synchronized(slotLock) {
            latestRequestSeq += 1L
            inFlightJob?.cancel()
            inFlightJob = null
            inFlightDeferred?.complete(
                PlaybackSwitchOutcome(
                    success = false,
                    errorMessage = "Stopped",
                    activeStream = null,
                    rollbackStream = cachedRollbackStream,
                    superseded = true
                )
            )
            inFlightDeferred = null
        }
        switchMutex.withLock {
            val previous = currentActiveStream
            if (previous != null) {
                cachedRollbackStream = previous
            }
            withContext(NonCancellable) {
                runCatching { stopAndReleaseCurrent() }
            }
            currentActiveStream = null
            onStateTransition?.invoke(false, null, cachedRollbackStream, SyncPlaybackErrorCode.NONE)
        }
    }

    /**
     * Restores the cached [rollbackStream] for [SyncCommandType.CMD_ROLLBACK_PREVIOUS].
     */
    suspend fun rollbackToPrevious(): PlaybackSwitchOutcome {
        val target = cachedRollbackStream ?: return PlaybackSwitchOutcome(
            success = false,
            errorCode = SyncPlaybackErrorCode.STREAM_UNAVAILABLE,
            errorMessage = "No previous stream available for rollback",
            activeStream = currentActiveStream,
            rollbackStream = null
        )
        return switchMutex.withLock {
            onStateTransition?.invoke(true, currentActiveStream, cachedRollbackStream, SyncPlaybackErrorCode.NONE)
            withContext(NonCancellable) {
                runCatching { stopAndReleaseCurrent() }
            }
            val errorCode = try {
                startStream(target)
            } catch (_: TimeoutCancellationException) {
                SyncPlaybackErrorCode.TIMEOUT
            } catch (_: Exception) {
                SyncPlaybackErrorCode.STREAM_UNAVAILABLE
            }
            if (errorCode == SyncPlaybackErrorCode.NONE) {
                currentActiveStream = target
                onStateTransition?.invoke(false, currentActiveStream, cachedRollbackStream, SyncPlaybackErrorCode.NONE)
                PlaybackSwitchOutcome(
                    success = true,
                    errorCode = SyncPlaybackErrorCode.NONE,
                    activeStream = target,
                    rollbackStream = cachedRollbackStream
                )
            } else {
                currentActiveStream = null
                onStateTransition?.invoke(false, null, cachedRollbackStream, errorCode)
                PlaybackSwitchOutcome(
                    success = false,
                    errorCode = errorCode,
                    errorMessage = "Rollback playback failed (${errorCode.name})",
                    activeStream = null,
                    rollbackStream = cachedRollbackStream
                )
            }
        }
    }

    private fun isSuperseded(requestSeq: Long): Boolean = synchronized(slotLock) {
        requestSeq != latestRequestSeq
    }
}
