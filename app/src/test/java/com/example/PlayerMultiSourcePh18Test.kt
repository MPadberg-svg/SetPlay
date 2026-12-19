package com.example

import com.example.data.model.StreamEntity
import com.example.ui.livetv.LiveChannelListEntry
import com.example.ui.livetv.buildCleanedStage2Entries
import com.example.ui.player.buildResolvedChannelSources
import com.example.ui.player.extractChannelCodecBadge
import com.example.ui.player.phone.PhoneBackAction
import com.example.ui.player.phone.PhoneBottomChip
import com.example.ui.player.phone.PhonePanel
import com.example.ui.player.phone.resolvePhoneBackAction
import com.example.ui.player.phone.resolvePhoneBottomChips
import com.example.ui.player.resolveAlternateQualityFeedsPure
import com.example.util.BouquetArchetype
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerMultiSourcePh18Test {

    private fun liveStream(
        streamId: Long,
        name: String,
        categoryId: String = "cat-1",
        epgId: String = "",
        isFavorite: Boolean = false
    ): StreamEntity = StreamEntity(
        id = streamId,
        playlistId = 1L,
        streamId = streamId,
        categoryId = categoryId,
        name = name,
        streamType = "live",
        epgChannelId = epgId,
        isFavorite = isFavorite
    )

    @Test
    fun stage2HygieneDropsLeadingSeparatorsAndConvertsMidSeparators() {
        val rawChannels = listOf(
            liveStream(1L, "ETHIOPIA ✦•✦"),
            liveStream(2L, "beIN Sports FHD |✦•✦"),
            liveStream(3L, "C+ AFRICA KIDS✦•✦"),
            liveStream(10L, "AF: EBS HD"),
            liveStream(11L, "AF: EBS HD"), // Duplicate name with distinct streamId must NOT be merged
            liveStream(12L, "MOVIES ✦•✦"),
            liveStream(13L, "AF: Kana TV FHD")
        )

        val entries = buildCleanedStage2Entries(rawChannels, bouquetName = "AF | ETHIOPIA")

        assertEquals(4, entries.size)
        assertTrue(entries[0] is LiveChannelListEntry.ChannelItem)
        assertEquals(10L, (entries[0] as LiveChannelListEntry.ChannelItem).stream.streamId)
        assertTrue(entries[1] is LiveChannelListEntry.ChannelItem)
        assertEquals(11L, (entries[1] as LiveChannelListEntry.ChannelItem).stream.streamId)
        assertTrue(entries[2] is LiveChannelListEntry.SectionDivider)
        assertEquals("MOVIES", (entries[2] as LiveChannelListEntry.SectionDivider).label)
        assertTrue(entries[3] is LiveChannelListEntry.ChannelItem)
        assertEquals(13L, (entries[3] as LiveChannelListEntry.ChannelItem).stream.streamId)
    }

    @Test
    fun threeTierEngineMatchesExactEpgAcrossBouquetsAndRanksQualities() {
        val current = liveStream(
            streamId = 101L,
            name = "AR: beIN Sports 1 HD",
            categoryId = "b-ar-hd",
            epgId = "beinsports1.qa"
        )
        val candidates = listOf(
            liveStream(102L, "beIN Sports 1 FHD |✦•✦", categoryId = "b-ar-fhd", epgId = "beinsports1.qa"),
            liveStream(103L, "VIP: beIN 1 Sports 4K UHD", categoryId = "b-vip", epgId = "beinsports1.qa"),
            liveStream(104L, "AR: beIN Sports 1 FHD HEVC 50fps", categoryId = "b-ar-fhd", epgId = ""),
            liveStream(105L, "AR: beIN Sports 1 SD", categoryId = "b-ar-sd", epgId = ""),
            liveStream(106L, "AR: beIN Sports 2 FHD", categoryId = "b-ar-fhd", epgId = "beinsports2.qa")
        )

        val ranked = resolveAlternateQualityFeedsPure(current = current, candidates = candidates)

        // Separator row 102 and different channel 106 are excluded; 4 real sources preserved and ranked 4K > FHD > HD > SD
        assertEquals(listOf(103L, 104L, 101L, 105L), ranked.map { it.streamId })
    }

    @Test
    fun buildResolvedChannelSourcesPreservesDistinctStreamsAndResolvesBouquetMetadata() {
        val current = liveStream(201L, "AR: beIN Sports 1 FHD HEVC 50fps", categoryId = "b-fhd")
        val backup = liveStream(202L, "AR: beIN Sports 1 4K UHD", categoryId = "b-premium")
        val backupSameName = liveStream(203L, "AR: beIN Sports 1 HD", categoryId = "b-base")
        val feeds = resolveAlternateQualityFeedsPure(
            current = current,
            candidates = listOf(backup, backupSameName)
        )

        val categoryMap = mapOf(
            "b-base" to "AR | beIN Sports",
            "b-fhd" to "AR | beIN Sports FHD /",
            "b-premium" to "AR | beIN Sports PREMIUM"
        )

        val sources = buildResolvedChannelSources(
            current = current,
            feeds = feeds,
            categoryMap = categoryMap
        )

        assertEquals(3, sources.size)
        assertEquals(setOf(201L, 202L, 203L), sources.map { it.stream.streamId }.toSet())

        val top4k = sources.first()
        assertEquals(202L, top4k.stream.streamId)
        assertEquals("4K UHD", top4k.qualityBadge)
        assertEquals(BouquetArchetype.SPORTS, top4k.archetype)
        assertTrue(top4k.bouquetName.contains("beIN Sports", ignoreCase = true))
        assertFalse(top4k.isCurrent)
        assertFalse(top4k.isSameBouquet)

        val activeFhd = sources.first { it.stream.streamId == 201L }
        assertTrue(activeFhd.isCurrent)
        assertTrue(activeFhd.isSameBouquet)
        assertEquals("HEVC • 50fps", activeFhd.codecBadge)
        assertEquals("HEVC • 50fps", extractChannelCodecBadge("AR: beIN Sports 1 FHD HEVC 50fps"))
    }

    @Test
    fun phoneBottomChipsAndBackActionPreserveSourcesAndThreeStepPriority() {
        val chipsMulti = resolvePhoneBottomChips(
            isLive = true,
            isSeries = false,
            hasEpisodes = false,
            audioTrackCount = 2,
            alternateFeedCount = 3,
            hasCatchupArchive = false
        )
        assertTrue(chipsMulti.contains(PhoneBottomChip.QUALITY))

        val chipsSingle = resolvePhoneBottomChips(
            isLive = true,
            isSeries = false,
            hasEpisodes = false,
            audioTrackCount = 1,
            alternateFeedCount = 1,
            hasCatchupArchive = false
        )
        assertFalse(chipsSingle.contains(PhoneBottomChip.QUALITY))

        assertEquals(
            PhoneBackAction.CLOSE_PANEL,
            resolvePhoneBackAction(activePanel = PhonePanel.QUALITY, isControlsVisible = true)
        )
        assertEquals(
            PhoneBackAction.HIDE_CONTROLS,
            resolvePhoneBackAction(activePanel = PhonePanel.NONE, isControlsVisible = true)
        )
        assertEquals(
            PhoneBackAction.EXIT_PLAYER,
            resolvePhoneBackAction(activePanel = PhonePanel.NONE, isControlsVisible = false)
        )
    }
}
