package com.example

import com.example.data.model.CategoryWithCount
import com.example.data.model.StreamEntity
import com.example.ui.livetv.LiveTvViewModel
import com.example.ui.livetv.groupBouquetsForDirectory
import com.example.ui.livetv.resolveDirectChannelNumberJump
import com.example.util.BouquetArchetype
import com.example.util.StreamMetadataParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveTvBouquetDirectoryPh18Test {

    private fun bouquet(id: String, name: String, count: Int = 25): CategoryWithCount =
        CategoryWithCount(
            categoryId = id,
            categoryName = name,
            type = "LIVE",
            isLocked = false,
            streamCount = count
        )

    private fun liveStream(streamId: Long, name: String): StreamEntity =
        StreamEntity(
            id = streamId,
            playlistId = 1L,
            streamId = streamId,
            categoryId = "cat-1",
            name = name,
            streamType = "live"
        )

    @Test
    fun groupBouquetsForDirectory_flatWhenAtOrBelowThreshold_clusteredWhenAboveThreshold() {
        val smallList = (1..15).map { idx ->
            bouquet("c-$idx", "AR | Bouquet $idx", count = 10)
        }
        assertTrue(
            "Expected empty clusters (flat directory) for <= 15 bouquets",
            groupBouquetsForDirectory(smallList).isEmpty()
        )

        val largeList = listOf(
            bouquet("m1", "AR | beIN Sports FHD /", 40),
            bouquet("m2", "MA | Morocco National", 25),
            bouquet("m3", "EG | Egypt Drama", 30),
            bouquet("m4", "SA | SSC Sports", 18),
            bouquet("a1", "AF | Ethiopia", 15),
            bouquet("a2", "AF | Canal+ Afrique", 22),
            bouquet("s1", "VIP | Sports 4K", 19),
            bouquet("s2", "DAZN Sports", 12),
            bouquet("k1", "FR | Canal+ Cinema", 35),
            bouquet("k2", "FR | Enfants Kids", 16),
            bouquet("u1", "UK | Sky Sports", 28),
            bouquet("u2", "UK | BBC News", 14),
            bouquet("n1", "US | HBO Movies", 20),
            bouquet("n2", "CA | Sports Net", 11),
            bouquet("e1", "ES | LaLiga TV", 17),
            bouquet("t1", "24/7 | Action Movies", 50)
        )
        val clusters = groupBouquetsForDirectory(largeList)
        assertTrue("Expected clustered directory for 16 bouquets", clusters.isNotEmpty())
        assertEquals(largeList.size, clusters.sumOf { it.bouquets.size })
        assertEquals(largeList.sumOf { it.streamCount }, clusters.sumOf { it.totalChannelCount })
        // MENA priority comes ahead of France / UK / North America
        val groupKeys = clusters.map { it.groupKey }
        assertTrue(groupKeys.indexOf("mena") in 0 until groupKeys.indexOf("france"))
    }

    @Test
    fun virtualCategoryIdsAreDistinctAndWellDefined() {
        assertEquals("__ALL_LIVE_CHANNELS__", LiveTvViewModel.ALL_CHANNELS_CATEGORY_ID)
        assertEquals("__FAVORITES__", LiveTvViewModel.FAVORITES_CATEGORY_ID)
        assertNotEquals(
            LiveTvViewModel.ALL_CHANNELS_CATEGORY_ID,
            LiveTvViewModel.FAVORITES_CATEGORY_ID
        )
    }

    @Test
    fun resolveDirectChannelNumberJump_targetsPlayableChannelsAfterSeparatorSuppression() {
        val rawChannels = listOf(
            liveStream(1L, "ETHIOPIA ✦•✦"),
            liveStream(2L, "AF: EBS HD"),
            liveStream(3L, "AF: Kana TV FHD"),
            liveStream(4L, "AF: Fana TV HD")
        )
        val playable = rawChannels.filter { !StreamMetadataParser.isProviderSeparatorRow(it.name) }

        assertEquals(3, playable.size)
        assertEquals(0, resolveDirectChannelNumberJump("1", playable))
        assertEquals(2, resolveDirectChannelNumberJump("3", playable))
        assertNull(resolveDirectChannelNumberJump("4", playable))
        assertNull(resolveDirectChannelNumberJump("0", playable))
        assertNull(resolveDirectChannelNumberJump("abc", playable))
    }

    @Test
    fun bouquetIdentityCleaning_stripsJunkSlashesAndClassifiesArchetypes() {
        assertEquals("beIN Sports FHD", StreamMetadataParser.cleanBouquetTitle("AR | beIN Sports FHD /"))
        assertEquals("Ethiopia", StreamMetadataParser.cleanBouquetTitle("AF | Ethiopia ✦•✦"))

        val sports = StreamMetadataParser.classifyBouquetIdentity("AR | beIN Sports PREMIUM")
        assertEquals(BouquetArchetype.SPORTS, sports.archetype)
        assertEquals("beIN Sports PREMIUM", sports.cleanedTitle)

        val cinema = StreamMetadataParser.classifyBouquetIdentity("FR | Cinema Movies")
        assertEquals(BouquetArchetype.CINEMA, cinema.archetype)

        val kids = StreamMetadataParser.classifyBouquetIdentity("C+ AFRICA KIDS")
        assertEquals(BouquetArchetype.KIDS, kids.archetype)

        val continuous = StreamMetadataParser.classifyBouquetIdentity("24/7 | Comedy Shows")
        assertEquals(BouquetArchetype.CONTINUOUS_24_7, continuous.archetype)
    }
}
