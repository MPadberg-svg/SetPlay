package com.example.player.core

import java.util.concurrent.atomic.AtomicLong

/**
 * Deterministic state machine governing Series "Up Next" auto-advance (ADR-013, D3).
 *
 * State graph:
 * `Idle -> Armed -> CountingDown -> Loading -> Idle`
 *
 * Prevents duplicate `playStream()` transitions when progress ticks, `Player.STATE_ENDED`,
 * countdown expiration, and rapid user "Play Now" taps arrive concurrently or back-to-back.
 */
sealed interface EpisodeAdvanceState {
    data object Idle : EpisodeAdvanceState
    data class Armed(
        val currentEpisodeId: Long,
        val nextEpisodeId: Long
    ) : EpisodeAdvanceState

    data class CountingDown(
        val currentEpisodeId: Long,
        val nextEpisodeId: Long,
        val remainingSec: Int
    ) : EpisodeAdvanceState

    data class Loading(
        val fromEpisodeId: Long,
        val nextEpisodeId: Long
    ) : EpisodeAdvanceState
}

/**
 * Monotonic generation guard for asynchronous playback metadata / live-sibling fetches.
 * Any async job whose captured [expectedLoadId] no longer matches [currentLoadId] MUST discard
 * its result so stale channel/VOD metadata can never overwrite a newly selected stream.
 */
class PlaybackLoadGenerationGuard {
    private val activeLoadId = AtomicLong(0L)

    fun currentLoadId(): Long = activeLoadId.get()

    fun beginNextLoad(): Long = activeLoadId.incrementAndGet()

    fun invalidate(): Long = activeLoadId.incrementAndGet()

    fun isCurrent(expectedLoadId: Long): Boolean = activeLoadId.get() == expectedLoadId
}

class EpisodeAdvanceController(
    private val countdownDurationSec: Int = DEFAULT_COUNTDOWN_SEC
) {
    private var _state: EpisodeAdvanceState = EpisodeAdvanceState.Idle
    private var dismissedForEpisodeId: Long? = null
    private var lastLoadedFromEpisodeId: Long? = null
    private var lastLoadedNextEpisodeId: Long? = null

    val state: EpisodeAdvanceState
        @Synchronized get() = _state

    @Synchronized
    fun isDismissedFor(episodeId: Long): Boolean = dismissedForEpisodeId == episodeId

    /**
     * Resets state when a new episode starts playing.
     * Transitions to [EpisodeAdvanceState.Armed] if [nextEpisodeId] is known, else [EpisodeAdvanceState.Idle].
     */
    @Synchronized
    fun onEpisodeStarted(episodeId: Long, nextEpisodeId: Long?): EpisodeAdvanceState {
        if (dismissedForEpisodeId != episodeId) {
            dismissedForEpisodeId = null
        }
        lastLoadedFromEpisodeId = null
        lastLoadedNextEpisodeId = null
        _state = if (nextEpisodeId != null && nextEpisodeId != episodeId) {
            EpisodeAdvanceState.Armed(
                currentEpisodeId = episodeId,
                nextEpisodeId = nextEpisodeId
            )
        } else {
            EpisodeAdvanceState.Idle
        }
        return _state
    }

    /**
     * Arms a resolved next episode without disturbing an active [EpisodeAdvanceState.CountingDown]
     * or [EpisodeAdvanceState.Loading] transition for the same episode.
     */
    @Synchronized
    fun armNextEpisode(currentEpisodeId: Long, nextEpisodeId: Long?): EpisodeAdvanceState {
        if (nextEpisodeId == null || nextEpisodeId == currentEpisodeId) {
            if (_state is EpisodeAdvanceState.Armed) {
                _state = EpisodeAdvanceState.Idle
            }
            return _state
        }
        val s = _state
        if (s is EpisodeAdvanceState.CountingDown && s.currentEpisodeId == currentEpisodeId) {
            return _state
        }
        if (s is EpisodeAdvanceState.Loading && s.fromEpisodeId == currentEpisodeId) {
            return _state
        }
        _state = EpisodeAdvanceState.Armed(
            currentEpisodeId = currentEpisodeId,
            nextEpisodeId = nextEpisodeId
        )
        return _state
    }

    /**
     * Evaluates whether to transition into [EpisodeAdvanceState.CountingDown].
     *
     * Returns `true` ONLY on the exact transition `Idle/Armed -> CountingDown`.
     * Returns `false` if:
     * - dismissed by user for [currentEpisodeId],
     * - an overlay drawer / sheet / zapper is open ([isOverlayOpen]),
     * - already [EpisodeAdvanceState.CountingDown] or [EpisodeAdvanceState.Loading],
     * - [shouldTriggerUpNext] returns `false`.
     */
    @Synchronized
    fun tryStartCountdown(
        currentEpisodeId: Long,
        nextEpisodeId: Long,
        positionMs: Long,
        durationMs: Long,
        playbackEnded: Boolean = false,
        isOverlayOpen: Boolean = false
    ): Boolean {
        if (nextEpisodeId == currentEpisodeId) return false
        if (dismissedForEpisodeId == currentEpisodeId) return false
        if (isOverlayOpen) return false
        if (!shouldTriggerUpNext(positionMs = positionMs, durationMs = durationMs, playbackEnded = playbackEnded)) {
            return false
        }
        val currentState = _state
        if (currentState is EpisodeAdvanceState.CountingDown || currentState is EpisodeAdvanceState.Loading) {
            return false
        }
        if (lastLoadedFromEpisodeId == currentEpisodeId && lastLoadedNextEpisodeId == nextEpisodeId) {
            return false
        }
        _state = EpisodeAdvanceState.CountingDown(
            currentEpisodeId = currentEpisodeId,
            nextEpisodeId = nextEpisodeId,
            remainingSec = countdownDurationSec
        )
        return true
    }

    /**
     * Advances the countdown by 1 second. Returns the new remaining seconds if still in
     * [EpisodeAdvanceState.CountingDown] for [forEpisodeId], or `null` if cancelled/changed.
     */
    @Synchronized
    fun onCountdownTick(forEpisodeId: Long): Int? {
        val current = _state as? EpisodeAdvanceState.CountingDown ?: return null
        if (current.currentEpisodeId != forEpisodeId) return null
        val nextRemaining = (current.remainingSec - 1).coerceAtLeast(0)
        _state = current.copy(remainingSec = nextRemaining)
        return nextRemaining
    }

    /**
     * Single-flight guard for advancing to [nextEpisodeId] from [fromEpisodeId].
     * Transitions into [EpisodeAdvanceState.Loading] and returns `true` at most ONCE for a given
     * `(fromEpisodeId, nextEpisodeId)` pair — blocking duplicate calls from simultaneous
     * `STATE_ENDED`, countdown expiry, and rapid "Play Now" button presses.
     */
    @Synchronized
    fun requestAdvance(fromEpisodeId: Long, nextEpisodeId: Long): Boolean {
        if (nextEpisodeId == fromEpisodeId) return false
        val current = _state
        if (current is EpisodeAdvanceState.Loading && current.fromEpisodeId == fromEpisodeId) {
            return false
        }
        if (lastLoadedFromEpisodeId == fromEpisodeId && lastLoadedNextEpisodeId == nextEpisodeId) {
            return false
        }
        lastLoadedFromEpisodeId = fromEpisodeId
        lastLoadedNextEpisodeId = nextEpisodeId
        dismissedForEpisodeId = null
        _state = EpisodeAdvanceState.Loading(
            fromEpisodeId = fromEpisodeId,
            nextEpisodeId = nextEpisodeId
        )
        return true
    }

    /**
     * Called if a `Loading` transition fails (e.g., active playlist unavailable) so the state
     * machine returns cleanly to [EpisodeAdvanceState.Idle].
     */
    @Synchronized
    fun onAdvanceFailed() {
        lastLoadedFromEpisodeId = null
        lastLoadedNextEpisodeId = null
        _state = EpisodeAdvanceState.Idle
    }

    /**
     * Dismisses the Up Next countdown for [forEpisodeId] so further progress ticks do not re-open it.
     */
    @Synchronized
    fun cancelCountdown(forEpisodeId: Long?) {
        if (forEpisodeId != null) {
            dismissedForEpisodeId = forEpisodeId
        }
        if (_state !is EpisodeAdvanceState.Loading) {
            _state = EpisodeAdvanceState.Idle
        }
    }

    @Synchronized
    fun resetAll() {
        _state = EpisodeAdvanceState.Idle
        dismissedForEpisodeId = null
        lastLoadedFromEpisodeId = null
        lastLoadedNextEpisodeId = null
    }

    companion object {
        const val DEFAULT_COUNTDOWN_SEC = 10
        const val MIN_TRIGGER_WINDOW_MS = 20_000L
        const val MAX_TRIGGER_WINDOW_MS = 45_000L
        const val TRIGGER_DURATION_FRACTION = 0.03

        /**
         * Computes the Up Next trigger window for an episode of [durationMs]:
         * `maxOf(20_000L, minOf(45_000L, (durationMs * 0.03).toLong()))`.
         * Returns `0L` when [durationMs] is unknown/non-positive.
         */
        fun computeTriggerWindowMs(durationMs: Long): Long {
            if (durationMs <= 0L) return 0L
            val threePercentMs = (durationMs * TRIGGER_DURATION_FRACTION).toLong()
            return maxOf(MIN_TRIGGER_WINDOW_MS, minOf(MAX_TRIGGER_WINDOW_MS, threePercentMs))
        }

        /**
         * Returns `true` ONLY when:
         * - [playbackEnded] is `true` (`Player.STATE_ENDED`), OR
         * - [durationMs] > 0 AND `remainingMs` is inside `1..computeTriggerWindowMs(durationMs)`.
         *
         * Never triggers early on unknown/zero duration — waits for `Player.STATE_ENDED`.
         */
        fun shouldTriggerUpNext(
            positionMs: Long,
            durationMs: Long,
            playbackEnded: Boolean = false
        ): Boolean {
            if (playbackEnded) return true
            if (durationMs <= 0L || positionMs < 0L) return false
            val remainingMs = durationMs - positionMs
            val triggerWindowMs = computeTriggerWindowMs(durationMs)
            return remainingMs in 1L..triggerWindowMs
        }
    }
}
