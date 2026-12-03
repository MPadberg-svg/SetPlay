package com.example.player.core

import com.example.data.model.StreamEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Manages Live TV channel zap ring navigation, previous-channel recall, and 300ms zap debounce
 * (ADR-014). Rapid CH+/CH- presses update [pendingZapPreview] immediately while cancelling
 * intermediate network loads so only the final target channel triggers `playStream`.
 */
class LiveSessionController(
    private val defaultDebounceMs: Long = DEFAULT_ZAP_DEBOUNCE_MS
) {
    data class ZapPreview(
        val channel: StreamEntity,
        val channelNumber: Int,
        val totalChannels: Int
    )

    private var channels: List<StreamEntity> = emptyList()
    private var currentChannel: StreamEntity? = null
    private var previousChannel: StreamEntity? = null
    private var zapDebounceJob: Job? = null

    private val _pendingZapPreview = MutableStateFlow<ZapPreview?>(null)
    val pendingZapPreview: StateFlow<ZapPreview?> = _pendingZapPreview.asStateFlow()

    fun setChannelRing(ring: List<StreamEntity>, current: StreamEntity? = currentChannel) {
        channels = ring
        if (current != null) {
            currentChannel = current
        }
    }

    fun onChannelPlaying(channel: StreamEntity) {
        val prior = currentChannel
        if (prior != null && prior.streamId != channel.streamId) {
            previousChannel = prior
        }
        currentChannel = channel
        _pendingZapPreview.value = null
    }

    fun getPreviousChannel(): StreamEntity? = previousChannel

    /**
     * Steps through the live channel ring by [offset] (+1 / -1), immediately exposing the target
     * channel preview via [pendingZapPreview], and schedules [onCommit] after [debounceMs]
     * (cancelling any earlier pending zap job).
     */
    fun zapByOffset(
        offset: Int,
        scope: CoroutineScope,
        debounceMs: Long = defaultDebounceMs,
        onCommit: (StreamEntity) -> Unit
    ): StreamEntity? {
        val ring = channels
        if (ring.isEmpty()) return null

        val anchor = _pendingZapPreview.value?.channel ?: currentChannel
        val anchorIdx = if (anchor != null) {
            ring.indexOfFirst { it.streamId == anchor.streamId || (anchor.id > 0L && it.id == anchor.id) }
        } else {
            -1
        }
        val nextIdx = if (anchorIdx < 0) {
            0
        } else {
            ((anchorIdx + offset) % ring.size + ring.size) % ring.size
        }
        val target = ring[nextIdx]

        zapDebounceJob?.cancel()
        if (debounceMs <= 0L) {
            _pendingZapPreview.value = null
            onCommit(target)
        } else {
            _pendingZapPreview.value = ZapPreview(
                channel = target,
                channelNumber = nextIdx + 1,
                totalChannels = ring.size
            )
            zapDebounceJob = scope.launch {
                delay(debounceMs)
                _pendingZapPreview.value = null
                onCommit(target)
            }
        }
        return target
    }

    fun recallPreviousChannel(): StreamEntity? {
        zapDebounceJob?.cancel()
        _pendingZapPreview.value = null
        return previousChannel
    }

    fun cancelPendingZap() {
        zapDebounceJob?.cancel()
        zapDebounceJob = null
        _pendingZapPreview.value = null
    }

    fun reset() {
        cancelPendingZap()
        channels = emptyList()
        currentChannel = null
        previousChannel = null
    }

    companion object {
        const val DEFAULT_ZAP_DEBOUNCE_MS = 300L
    }
}
