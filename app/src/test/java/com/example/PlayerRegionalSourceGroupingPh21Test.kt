package com.example

import com.example.data.model.StreamEntity
import com.example.ui.player.partitionResolvedChannelSourcesByRegion
import com.example.util.StreamMetadataParser
import com.example.util.StreamMetadataParser.ChannelRegionKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerRegionalSourceGroupingPh21Test {

    private fun liveStream(
        streamId: Long,
        name: String,
        categoryId: String,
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
    fun resolveChannelRegionKeyClassifiesCompoundAndRegionalBouquets() {
        assertEquals(
            ChannelRegionKey.AR_MENA,
            StreamMetadataParser.resolveChannelRegionKey("BEIN-SPORTS 1", "AR | BEIN SPORTS PREMIUM")
        )
        assertEquals(
            ChannelRegionKey.AR_MENA,
            StreamMetadataParser.resolveChannelRegionKey("beIN Sports 01 4K [BK1]", "BEIN SPORTS FHD / 4K")
        )
        assertEquals(
            ChannelRegionKey.AR_MENA,
            StreamMetadataParser.resolveChannelRegionKey("BEIN-SPORTS 01 (Tod)", "")
        )
        assertEquals(
            ChannelRegionKey.TR,
            StreamMetadataParser.resolveChannelRegionKey("beIN Sports 1 4K", "EU | TURK SPOR")
        )
        assertEquals(
            ChannelRegionKey.FR,
            StreamMetadataParser.resolveChannelRegionKey("beIN Sports 1 FHD", "EU | FRANCE SPORTS")
        )
        assertEquals(
            ChannelRegionKey.SG,
            StreamMetadataParser.resolveChannelRegionKey("beIN Sports 1 HD", "AS | SINGAPORE")
        )
        assertEquals(
            ChannelRegionKey.AU,
            StreamMetadataParser.resolveChannelRegionKey("beIN Sports 1 HD", "AS | AUSTRALIA")
        )
        assertEquals(
            ChannelRegionKey.PH,
            StreamMetadataParser.resolveChannelRegionKey("beIN Sports 1 HD", "AS | PHILIPPINE")
        )
        assertEquals(
            ChannelRegionKey.US,
            StreamMetadataParser.resolveChannelRegionKey("beIN Sports 1 HD", "US | SPORTS")
        )
        assertEquals(
            ChannelRegionKey.US,
            StreamMetadataParser.resolveChannelRegionKey("beIN Sports 1 FHD", "US | BEIN SPORTS FHD")
        )
        assertEquals(
            ChannelRegionKey.FR,
            StreamMetadataParser.resolveChannelRegionKey("beIN Sports 1", "VIP | SPORTS", "beinsports1.fr")
        )
        assertEquals(
            ChannelRegionKey.AR_MENA,
            StreamMetadataParser.resolveChannelRegionKey("beIN Sports 1", "EU | SPORTS", "beinsports1.qa")
        )
        assertEquals(
            ChannelRegionKey.UNKNOWN,
            StreamMetadataParser.resolveChannelRegionKey("beIN Sports 1", "VIP | SPORTS", "")
        )
    }

    @Test
    fun arabicBeinStreamExcludesForeignRegionsWithoutDroppingAnyStream() {
        val categoryMap = mapOf(
            "cat-ar-prem" to "AR | BEIN SPORTS PREMIUM",
            "cat-ar-fhd" to "BEIN SPORTS FHD / 4K",
            "cat-unknown" to "VIP | SPORTS",
            "cat-tr" to "EU | TURK SPOR",
            "cat-fr" to "EU | FRANCE SPORTS",
            "cat-sg" to "AS | SINGAPORE",
            "cat-au" to "AS | AUSTRALIA",
            "cat-ph" to "AS | PHILIPPINE"
        )
        val current = liveStream(1L, "BEIN-SPORTS 1", "cat-ar-prem")
        val ar4k = liveStream(2L, "beIN Sports 01 4K [BK1]", "cat-ar-fhd")
        val arFhd = liveStream(3L, "beIN Sports 01 FHD [BK]", "cat-ar-fhd")
        val arTod = liveStream(4L, "BEIN-SPORTS 01 (Tod)", "cat-unknown")
        val tr4k = liveStream(5L, "beIN Sports 1 4K", "cat-tr")
        val frFhd = liveStream(6L, "beIN Sports 1 FHD", "cat-fr")
        val frHd = liveStream(7L, "beIN Sports 1 HD", "cat-fr")
        val sgHd = liveStream(8L, "beIN Sports 1 HD", "cat-sg")
        val auHd = liveStream(9L, "beIN Sports 1 HD", "cat-au")
        val phHd = liveStream(10L, "beIN Sports 1 HD", "cat-ph")

        val allStreams = listOf(current, ar4k, arFhd, arTod, tr4k, frFhd, frHd, sgHd, auHd, phHd)
        val result = partitionResolvedChannelSourcesByRegion(current, allStreams, categoryMap)

        // Primary contains ONLY Arabic/MENA feeds, ranked 4K > FHD > sameBouquet > other
        assertEquals(listOf(2L, 3L, 1L, 4L), result.primarySources.map { it.stream.streamId })
        assertTrue(result.primarySources.all { it.regionKey == ChannelRegionKey.AR_MENA })
        assertTrue(result.primarySources.all { it.regionLabel == "AR" })

        // Foreign feeds preserved intact in otherRegionSources, sorted regionLabel ASC -> quality DESC
        assertEquals(setOf(5L, 6L, 7L, 8L, 9L, 10L), result.otherRegionSources.map { it.stream.streamId }.toSet())
        assertEquals(listOf(9L, 6L, 7L, 10L, 8L, 5L), result.otherRegionSources.map { it.stream.streamId })
        assertEquals(allStreams.size, result.primarySources.size + result.otherRegionSources.size)
    }

    @Test
    fun frenchStreamDoesNotCrossContaminateWithTurkishUnderSharedEuPrefix() {
        val categoryMap = mapOf(
            "cat-fr" to "EU | FRANCE SPORTS",
            "cat-tr" to "EU | TURK SPOR"
        )
        val frHd = liveStream(11L, "beIN Sports 1 HD", "cat-fr")
        val frFhd = liveStream(12L, "beIN Sports 1 FHD", "cat-fr")
        val tr4k = liveStream(13L, "beIN Sports 1 4K", "cat-tr")

        val result = partitionResolvedChannelSourcesByRegion(frHd, listOf(frHd, frFhd, tr4k), categoryMap)

        assertEquals(listOf(12L, 11L), result.primarySources.map { it.stream.streamId })
        assertEquals(listOf(13L), result.otherRegionSources.map { it.stream.streamId })
        assertEquals(ChannelRegionKey.TR, result.otherRegionSources.single().regionKey)
    }

    @Test
    fun singaporeStreamSeparatesFromAustraliaAndPhilippinesUnderSharedAsPrefix() {
        val categoryMap = mapOf(
            "cat-sg" to "AS | SINGAPORE",
            "cat-au" to "AS | AUSTRALIA",
            "cat-ph" to "AS | PHILIPPINE"
        )
        val sg1 = liveStream(21L, "beIN Sports 1 HD", "cat-sg")
        val sg2 = liveStream(22L, "beIN Sports 1 FHD", "cat-sg")
        val au = liveStream(23L, "beIN Sports 1 FHD", "cat-au")
        val ph = liveStream(24L, "beIN Sports 1 HD", "cat-ph")

        val result = partitionResolvedChannelSourcesByRegion(sg1, listOf(sg1, sg2, au, ph), categoryMap)

        assertEquals(listOf(22L, 21L), result.primarySources.map { it.stream.streamId })
        assertEquals(listOf(23L, 24L), result.otherRegionSources.map { it.stream.streamId })
    }

    @Test
    fun turkishStreamSeparatesFromArabicAndUsFeeds() {
        val categoryMap = mapOf(
            "cat-tr" to "EU | TURK SPOR",
            "cat-ar" to "AR | BEIN SPORTS PREMIUM",
            "cat-us" to "US | SPORTS"
        )
        val tr = liveStream(31L, "beIN Sports 1 HD", "cat-tr")
        val tr4k = liveStream(32L, "beIN Sports 1 4K", "cat-tr")
        val ar = liveStream(33L, "BEIN-SPORTS 1 4K", "cat-ar")
        val us = liveStream(34L, "beIN Sports 1 FHD", "cat-us")

        val result = partitionResolvedChannelSourcesByRegion(tr, listOf(tr, tr4k, ar, us), categoryMap)

        assertEquals(listOf(32L, 31L), result.primarySources.map { it.stream.streamId })
        assertEquals(listOf(33L, 34L), result.otherRegionSources.map { it.stream.streamId })
    }

    @Test
    fun unknownRegionStreamKeepsUnknownAndSameBouquetInPrimaryAndSeparatesExplicitRegions() {
        val categoryMap = mapOf(
            "cat-misc" to "VIP | SPORTS",
            "cat-fr" to "EU | FRANCE SPORTS"
        )
        val current = liveStream(41L, "beIN Sports 1 HD", "cat-misc")
        val backupUnknown = liveStream(42L, "beIN Sports 1 FHD", "cat-misc")
        val fr = liveStream(43L, "beIN Sports 1 4K", "cat-fr")

        val result = partitionResolvedChannelSourcesByRegion(current, listOf(current, backupUnknown, fr), categoryMap)

        assertEquals(listOf(42L, 41L), result.primarySources.map { it.stream.streamId })
        assertEquals(listOf(43L), result.otherRegionSources.map { it.stream.streamId })
    }
}
