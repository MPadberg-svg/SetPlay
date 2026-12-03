package com.example

import com.example.data.model.StreamEntity
import com.example.player.core.EpisodeAdvanceController
import com.example.player.core.EpisodeAdvanceState
import com.example.player.core.EpisodeResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM JUnit 4 tests for T-043 (ADR-013 / D3):
 * - Up Next trigger window across 5m, 22m, 45m, 60m, and 120m episodes + unknown duration.
 * - Strictly series-scoped deterministic EpisodeResolver (intra-season, cross-season, Season 0, finale).
 * - EpisodeAdvanceController idempotency against duplicate triggers (STATE_ENDED + "Play now").
 */
class PlayerUpNextAndEpisodeResolverTest {

    private fun seriesEpisode(
        streamId: Long,
        seriesId: Long,
        season: Int,
        episode: Int,
        title: String,
        seriesName: String = "Severance",
        categoryId: String = "cat_scifi"
    ): StreamEntity = StreamEntity(
        id = seriesId,
        playlistId = 1L,
        streamId = streamId,
        name = "$seriesName • S${season.toString().padStart(2, '0')}E${episode.toString().padStart(2, '0')} - $title",
        streamType = "series",
        epgChannelId = "$seriesId:$season:$episode",
        categoryId = categoryId,
        containerExtension = "mp4"
    )

    @Test
    fun upNextTriggerWindow_firesOnlyInsideFinal20To45SecondsAcrossEpisodeDurations() {
        data class Case(val label: String, val durationMs: Long, val expectedWindowMs: Long)
        val cases = listOf(
            Case("5m", 5L * 60_000L, 20_000L),      // 3% = 9s -> clamped up to 20s
            Case("22m", 22L * 60_000L, 39_600L),    // 3% = 39.6s
            Case("45m", 45L * 60_000L, 45_000L),    // 3% = 81s -> clamped down to 45s
            Case("60m", 60L * 60_000L, 45_000L),    // 3% = 108s -> clamped down to 45s
            Case("120m", 120L * 60_000L, 45_000L)   // 3% = 216s -> clamped down to 45s
        )

        for (c in cases) {
            assertEquals(
                "${c.label} trigger window mismatch",
                c.expectedWindowMs,
                EpisodeAdvanceController.computeTriggerWindowMs(c.durationMs)
            )
            // Must NOT fire at 90% (on a 60m episode that is 6 full minutes early!)
            val ninetyPctPos = (c.durationMs * 0.90).toLong()
            assertFalse(
                "${c.label} episode must NOT trigger at 90%",
                EpisodeAdvanceController.shouldTriggerUpNext(ninetyPctPos, c.durationMs)
            )
            // Must NOT fire 1s before window
            assertFalse(
                "${c.label} episode must NOT trigger 1s before window",
                EpisodeAdvanceController.shouldTriggerUpNext(c.durationMs - c.expectedWindowMs - 1_000L, c.durationMs)
            )
            // MUST fire at exact window boundary and 5s before end
            assertTrue(
                "${c.label} episode must trigger at window boundary",
                EpisodeAdvanceController.shouldTriggerUpNext(c.durationMs - c.expectedWindowMs, c.durationMs)
            )
            assertTrue(
                "${c.label} episode must trigger 5s before end",
                EpisodeAdvanceController.shouldTriggerUpNext(c.durationMs - 5_000L, c.durationMs)
            )
        }

        // Unknown / zero duration: NEVER triggers early on progress ticks; waits for STATE_ENDED
        assertFalse(EpisodeAdvanceController.shouldTriggerUpNext(positionMs = 120_000L, durationMs = 0L, playbackEnded = false))
        assertFalse(EpisodeAdvanceController.shouldTriggerUpNext(positionMs = 120_000L, durationMs = -1L, playbackEnded = false))
        assertTrue(EpisodeAdvanceController.shouldTriggerUpNext(positionMs = 120_000L, durationMs = 0L, playbackEnded = true))
    }

    @Test
    fun episodeResolver_advancesWithinSeasonAcrossSeasonsSkipsSpecialsAndStopsAtFinale() {
        val s0e1 = seriesEpisode(100L, seriesId = 77L, season = 0, episode = 1, title = "Behind The Scenes")
        val s0e2 = seriesEpisode(101L, seriesId = 77L, season = 0, episode = 2, title = "Cast Roundtable")
        val s1e1 = seriesEpisode(111L, seriesId = 77L, season = 1, episode = 1, title = "Good News About Hell")
        val s1e2 = seriesEpisode(112L, seriesId = 77L, season = 1, episode = 2, title = "Half Loop")
        val s2e1 = seriesEpisode(121L, seriesId = 77L, season = 2, episode = 1, title = "Hello Ms Cobel")
        val differentSeriesSameCategory = seriesEpisode(
            streamId = 999L,
            seriesId = 88L,
            season = 1,
            episode = 1,
            title = "Secrets",
            seriesName = "Dark",
            categoryId = "cat_scifi"
        )

        // Intentionally shuffled input to prove deterministic (season, episode, title) sorting
        val mixedPool = listOf(differentSeriesSameCategory, s2e1, s0e2, s1e2, s0e1, s1e1)

        // 1. S01E01 -> S01E02 (skips Season 0 specials)
        val afterS1E1 = EpisodeResolver.resolveNextEpisode(s1e1, mixedPool)
        assertNotNull(afterS1E1)
        assertEquals(s1e2.streamId, afterS1E1?.streamId)

        // 2. S01_last -> S02E01 across season boundary
        val afterS1E2 = EpisodeResolver.resolveNextEpisode(s1e2, mixedPool)
        assertNotNull(afterS1E2)
        assertEquals(s2e1.streamId, afterS1E2?.streamId)

        // 3. Series finale returns null (NEVER crosses into Dark streamId=999 even in same category)
        val afterFinale = EpisodeResolver.resolveNextEpisode(s2e1, mixedPool)
        assertNull("Series finale must return null and never cross into another series", afterFinale)

        // 4. Season 0 specials excluded when playing Season 1 even if only specials remain
        assertNull(
            "Season 1 must not jump into Season 0 specials",
            EpisodeResolver.resolveNextEpisode(s1e1, listOf(s1e1, s0e1, s0e2))
        )

        // 5. Started inside Season 0 -> advances within Season 0 (S00E01 -> S00E02)
        val afterSpecial1 = EpisodeResolver.resolveNextEpisode(s0e1, mixedPool)
        assertEquals(s0e2.streamId, afterSpecial1?.streamId)
    }

    @Test
    fun episodeAdvanceController_preventsDuplicateTransitionsAndRespectsOverlays() {
        val controller = EpisodeAdvanceController(countdownDurationSec = 10)
        val currentId = 111L
        val nextId = 112L
        val durationMs = 60L * 60_000L

        assertEquals(
            EpisodeAdvanceState.Armed(currentId, nextId),
            controller.onEpisodeStarted(currentId, nextId)
        )

        // Drawer/sheet/zapper open -> must NOT auto-start countdown
        assertFalse(
            "Must not auto-start countdown while overlay/drawer/zapper is open",
            controller.tryStartCountdown(
                currentEpisodeId = currentId,
                nextEpisodeId = nextId,
                positionMs = durationMs - 20_000L,
                durationMs = durationMs,
                playbackEnded = false,
                isOverlayOpen = true
            )
        )
        assertTrue(controller.state is EpisodeAdvanceState.Armed)

        // Drawer closes -> first trigger enters CountingDown(10s)
        assertTrue(
            controller.tryStartCountdown(
                currentEpisodeId = currentId,
                nextEpisodeId = nextId,
                positionMs = durationMs - 20_000L,
                durationMs = durationMs,
                playbackEnded = false,
                isOverlayOpen = false
            )
        )
        assertEquals(EpisodeAdvanceState.CountingDown(currentId, nextId, 10), controller.state)

        // Subsequent progress tick + STATE_ENDED while already counting down -> NO duplicate trigger
        assertFalse(
            controller.tryStartCountdown(
                currentEpisodeId = currentId,
                nextEpisodeId = nextId,
                positionMs = durationMs - 10_000L,
                durationMs = durationMs,
                playbackEnded = false
            )
        )
        assertFalse(
            controller.tryStartCountdown(
                currentEpisodeId = currentId,
                nextEpisodeId = nextId,
                positionMs = durationMs,
                durationMs = durationMs,
                playbackEnded = true
            )
        )

        // Simultaneous "Play Now" tap + STATE_ENDED/countdown finish -> requestAdvance succeeds EXACTLY ONCE
        var playStreamCalls = 0
        if (controller.requestAdvance(currentId, nextId)) playStreamCalls++
        if (controller.requestAdvance(currentId, nextId)) playStreamCalls++
        if (controller.requestAdvance(currentId, nextId)) playStreamCalls++

        assertEquals("Duplicate advance requests must fire playStream exactly once", 1, playStreamCalls)
        assertEquals(EpisodeAdvanceState.Loading(currentId, nextId), controller.state)

        // Once next episode begins, controller transitions cleanly to Idle/Armed for next episode
        assertEquals(EpisodeAdvanceState.Idle, controller.onEpisodeStarted(nextId, null))
    }
}
