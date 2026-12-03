package com.example

import com.example.data.model.StreamEntity
import com.example.player.core.LiveSessionController
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LiveZapDebounceTest {

    private fun makeChannel(index: Int): StreamEntity {
        return StreamEntity(
            id = index.toLong(),
            playlistId = 1L,
            streamId = 1000L + index,
            name = "beIN Sports $index HD",
            streamType = "live",
            categoryId = "sports",
            streamIcon = "",
            epgChannelId = "",
            containerExtension = "ts"
        )
    }

    @Test
    fun twentyRapidZapUpPressesCommitExactlyOnceWithFinalTarget() = runTest {
        val ring = (1..30).map(::makeChannel)
        val controller = LiveSessionController(defaultDebounceMs = 300L)
        controller.setChannelRing(ring, current = ring[0])

        val committed = mutableListOf<StreamEntity>()
        repeat(20) {
            controller.zapByOffset(
                offset = +1,
                scope = this
            ) { target ->
                committed.add(target)
            }
            advanceTimeBy(10L)
            runCurrent()
        }

        // Still inside the 300ms debounce window after the 20th press: 0 commits yet, preview updated immediately
        assertEquals(0, committed.size)
        assertEquals(ring[20].streamId, controller.pendingZapPreview.value?.channel?.streamId)
        assertEquals(21, controller.pendingZapPreview.value?.channelNumber)

        // Advance past the 300ms debounce window
        advanceTimeBy(300L)
        runCurrent()

        assertEquals(1, committed.size)
        assertEquals(ring[20].streamId, committed.single().streamId)
        assertNull(controller.pendingZapPreview.value)
    }

    @Test
    fun channelRingWrapsAroundForwardAndBackward() = runTest {
        val ring = (1..3).map(::makeChannel)
        val controller = LiveSessionController(defaultDebounceMs = 300L)
        controller.setChannelRing(ring, current = ring[0])

        val committed = mutableListOf<StreamEntity>()
        // Step -1 from index 0 wraps to index 2 (last channel)
        controller.zapByOffset(offset = -1, scope = this) { committed.add(it) }
        assertEquals(ring[2].streamId, controller.pendingZapPreview.value?.channel?.streamId)
        advanceTimeBy(300L)
        runCurrent()
        assertEquals(listOf(ring[2].streamId), committed.map { it.streamId })

        controller.onChannelPlaying(ring[2])
        // Step +1 from index 2 wraps to index 0 (first channel)
        controller.zapByOffset(offset = +1, scope = this) { committed.add(it) }
        assertEquals(ring[0].streamId, controller.pendingZapPreview.value?.channel?.streamId)
        advanceTimeBy(300L)
        runCurrent()
        assertEquals(listOf(ring[2].streamId, ring[0].streamId), committed.map { it.streamId })
    }

    @Test
    fun recallPreviousChannelCancelsPendingZapAndReturnsPriorChannel() = runTest {
        val ring = (1..5).map(::makeChannel)
        val controller = LiveSessionController(defaultDebounceMs = 300L)
        controller.setChannelRing(ring, current = ring[0])
        controller.onChannelPlaying(ring[0])
        controller.onChannelPlaying(ring[2])

        val committed = mutableListOf<StreamEntity>()
        controller.zapByOffset(offset = +1, scope = this) { committed.add(it) }
        val recalled = controller.recallPreviousChannel()

        advanceTimeBy(500L)
        runCurrent()

        assertEquals(ring[0].streamId, recalled?.streamId)
        assertEquals(0, committed.size)
        assertNull(controller.pendingZapPreview.value)
    }

    @Test
    fun cancelPendingZapAndResetPreventScheduledCommits() = runTest {
        val ring = (1..5).map(::makeChannel)
        val controller = LiveSessionController(defaultDebounceMs = 300L)
        controller.setChannelRing(ring, current = ring[0])

        val committed = mutableListOf<StreamEntity>()
        controller.zapByOffset(offset = +1, scope = this) { committed.add(it) }
        controller.reset()

        advanceTimeBy(500L)
        runCurrent()

        assertEquals(0, committed.size)
        assertNull(controller.pendingZapPreview.value)
        assertNull(controller.getPreviousChannel())
    }
}
