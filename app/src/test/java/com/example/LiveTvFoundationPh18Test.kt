package com.example

import com.example.ui.components.extractChannelMonogram
import com.example.util.BouquetArchetype
import com.example.util.StreamMetadataParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * PH-18 Phase 1 (T-066 — Shared Foundation) Pure JVM Unit Tests:
 * - Bouquet title cleaning & deterministic visual identity classification.
 * - Provider separator row detection & redundant bouquet prefix stripping.
 * - Cross-bouquet multi-source channel identity normalization & search token extraction.
 * - FramelessChannelLogo monogram helper & zero-box / zero-border structural guarantees.
 * - Read-only Room v14 DAO query declarations for multi-source resolution.
 */
class LiveTvFoundationPh18Test {

    private fun resolveProjectFile(relPath: String): File {
        val candidates = listOf(File(relPath), File("app/$relPath"), File("../$relPath"))
        return candidates.firstOrNull { it.exists() }
            ?: error("File not found for $relPath (cwd=${File(".").absolutePath})")
    }

    @Test
    fun cleanBouquetTitle_stripsJunkAndSingleRegionPrefixWhilePreservingTiers() {
        assertEquals("beIN Sports FHD", StreamMetadataParser.cleanBouquetTitle("AR beIN Sports FHD /"))
        assertEquals("AFRICA CANAL+ KIDS", StreamMetadataParser.cleanBouquetTitle("AF | AFRICA CANAL+ KIDS"))
        assertEquals("ETHIOPIA", StreamMetadataParser.cleanBouquetTitle("AF | ETHIOPIA"))
        assertEquals("24/7 ARABE", StreamMetadataParser.cleanBouquetTitle("24/7 ARABE"))
        assertEquals("CINEMA 4K UHD PREMIUM", StreamMetadataParser.cleanBouquetTitle("✦•✦ FR | CINEMA 4K UHD PREMIUM ✦•✦"))
        assertEquals("OSN ENTERTAINMENT VIP", StreamMetadataParser.cleanBouquetTitle("AR: OSN ENTERTAINMENT VIP /"))
        assertEquals("HEVC SPORTS", StreamMetadataParser.cleanBouquetTitle("UK - HEVC SPORTS |"))
        assertEquals("///", StreamMetadataParser.cleanBouquetTitle("  ///  "))
    }

    @Test
    fun classifyBouquetIdentity_resolvesArchetypesRegionsAndCollapsibleGroups() {
        val bein = StreamMetadataParser.classifyBouquetIdentity("AR beIN Sports FHD /")
        assertEquals("beIN Sports FHD", bein.cleanedTitle)
        assertEquals(BouquetArchetype.SPORTS, bein.archetype)
        assertEquals("AR", bein.regionBadge)
        assertEquals("mena", bein.groupKey)
        assertEquals("Arabic & MENA", bein.groupDisplayName)
        assertEquals("Sports", bein.subtitlePrefix)

        val kids = StreamMetadataParser.classifyBouquetIdentity("AF | AFRICA CANAL+ KIDS")
        assertEquals(BouquetArchetype.KIDS, kids.archetype)
        assertEquals("AF", kids.regionBadge)
        assertEquals("africa", kids.groupKey)
        assertEquals("Africa", kids.groupDisplayName)
        assertEquals("Kids & Family", kids.subtitlePrefix)

        val regional = StreamMetadataParser.classifyBouquetIdentity("AF | ETHIOPIA")
        assertEquals(BouquetArchetype.REGIONAL, regional.archetype)
        assertEquals("AF", regional.regionBadge)
        assertEquals("africa", regional.groupKey)
        assertEquals("Africa", regional.subtitlePrefix)

        val continuous = StreamMetadataParser.classifyBouquetIdentity("24/7 ARABE")
        assertEquals(BouquetArchetype.CONTINUOUS_24_7, continuous.archetype)
        assertNull(continuous.regionBadge)
        assertEquals("24_7", continuous.groupKey)
        assertEquals("24/7 Channels", continuous.groupDisplayName)
        assertEquals("24/7 Stream", continuous.subtitlePrefix)

        val cinema = StreamMetadataParser.classifyBouquetIdentity("FR | CINEMA BOX OFFICE")
        assertEquals(BouquetArchetype.CINEMA, cinema.archetype)
        assertEquals("france", cinema.groupKey)
        assertEquals("Cinema", cinema.subtitlePrefix)

        val news = StreamMetadataParser.classifyBouquetIdentity("UK | BBC NEWS & DOCS")
        assertEquals(BouquetArchetype.NEWS, news.archetype)
        assertEquals("uk", news.groupKey)
        assertEquals("News & Docs", news.subtitlePrefix)

        // Explicit entertainment/movies exclusion prevents misclassifying as SPORTS
        val beinEntertainment = StreamMetadataParser.classifyBouquetIdentity("AR | beIN Entertainment")
        assertNotEquals(BouquetArchetype.SPORTS, beinEntertainment.archetype)

        val pureSportsFallback = StreamMetadataParser.classifyBouquetIdentity("VIP PPV FOOTBALL")
        assertEquals(BouquetArchetype.SPORTS, pureSportsFallback.archetype)
        assertEquals("sports", pureSportsFallback.groupKey)
    }

    @Test
    fun providerSeparatorDetection_identifiesDividersWithoutFlaggingPlayableChannels() {
        val dividers = listOf(
            "ETHIOPIA ✦•✦",
            "beIN Sports FHD |✦•✦",
            "C+ AFRICA KIDS✦•✦",
            "MOVIES ✦•✦",
            "=== SPORTS ===",
            "✦ AFRICA CHANNELS ✦",
            "★ VIP CINEMA ★",
            "### NEWS ###",
            "--- BACKUP ---"
        )
        dividers.forEach { row ->
            assertTrue("Expected separator row for '$row'", StreamMetadataParser.isProviderSeparatorRow(row))
            assertTrue(
                "Expected leading bouquet header separator for '$row'",
                StreamMetadataParser.isLeadingBouquetHeaderSeparator(row, "AF | ETHIOPIA")
            )
        }

        val playableChannels = listOf(
            "BEIN-SPORTS 1",
            "CARTOON NETWORK Africa SA",
            "DISNEY CHANNEL",
            "ETHIOPIA| AMHARA",
            "MYTV HD",
            "TELETOON+",
            "CANAL+ FOOT"
        )
        playableChannels.forEach { ch ->
            assertFalse("Must NOT flag playable channel '$ch' as separator", StreamMetadataParser.isProviderSeparatorRow(ch))
        }
    }

    @Test
    fun stripRedundantBouquetPrefix_removesDuplicatePrefixAndPreservesDistinctBrands() {
        assertEquals(
            "AMHARA",
            StreamMetadataParser.stripRedundantBouquetPrefix("ETHIOPIA| AMHARA", "AF | ETHIOPIA")
        )
        assertEquals(
            "MYTV",
            StreamMetadataParser.stripRedundantBouquetPrefix("AFRICA: MYTV", "AF | AFRICA CANAL+ KIDS")
        )
        assertEquals(
            "BEIN-SPORTS 1",
            StreamMetadataParser.stripRedundantBouquetPrefix("BEIN-SPORTS 1", "AR beIN Sports FHD /")
        )
        assertEquals(
            "DISNEY CHANNEL",
            StreamMetadataParser.stripRedundantBouquetPrefix("DISNEY CHANNEL", "AF | AFRICA CANAL+ KIDS")
        )
    }

    @Test
    fun multiSourceNormalizationAndTokens_alignsMirrorsWhileSeparatingNumbersAndSubBrands() {
        val canonicalBein1 = StreamMetadataParser.normalizeChannelIdentityForFeedGrouping("AR | beIN Sports 01 FHD HEVC")
        assertEquals("bein sport 1", canonicalBein1)
        assertEquals(
            canonicalBein1,
            StreamMetadataParser.normalizeChannelIdentityForFeedGrouping("BEIN-SPORTS 1 [4K UHD] (Server 2) Backup")
        )
        assertEquals(
            canonicalBein1,
            StreamMetadataParser.normalizeChannelIdentityForFeedGrouping("beIN Sports 1 H.265 50fps Feed 3 BK")
        )

        val canonicalBein2 = StreamMetadataParser.normalizeChannelIdentityForFeedGrouping("beIN Sports 02 FHD")
        assertEquals("bein sport 2", canonicalBein2)
        assertNotEquals(canonicalBein1, canonicalBein2)

        assertEquals(
            "bein sport news",
            StreamMetadataParser.normalizeChannelIdentityForFeedGrouping("beIN Sports News HD")
        )
        assertEquals(
            "bein sport max 1",
            StreamMetadataParser.normalizeChannelIdentityForFeedGrouping("beIN Sports Max 01 FHD")
        )
        assertEquals(
            "canal sport 1",
            StreamMetadataParser.normalizeChannelIdentityForFeedGrouping("FR | C+ Sports 01 FHD")
        )
        assertEquals(
            "canal sport 1",
            StreamMetadataParser.normalizeChannelIdentityForFeedGrouping("Canal+ Sport 1 4K")
        )

        assertEquals("bein" to "1", StreamMetadataParser.extractMultiSourceSearchTokens("beIN Sports 1 FHD"))
        assertEquals("bein" to "news", StreamMetadataParser.extractMultiSourceSearchTokens("beIN Sports News"))
        assertEquals("disney" to "junior", StreamMetadataParser.extractMultiSourceSearchTokens("Disney Junior HD"))
        assertEquals("ebs" to null, StreamMetadataParser.extractMultiSourceSearchTokens("EBS"))
        assertEquals("" to null, StreamMetadataParser.extractMultiSourceSearchTokens("   "))
    }

    @Test
    fun framelessChannelLogoAndDaoQueries_respectFramelessAndZeroMigrationContracts() {
        assertEquals("BS1", extractChannelMonogram("BEIN-SPORTS 1"))
        assertEquals("MYT", extractChannelMonogram("MYTV"))
        assertEquals("EBS", extractChannelMonogram("EBS"))
        assertEquals("TV", extractChannelMonogram("   "))

        val logoSrc = resolveProjectFile("src/main/java/com/example/ui/components/FramelessChannelLogo.kt").readText()
        assertTrue(logoSrc.contains("fun FramelessChannelLogo("))
        assertTrue(logoSrc.contains("drawBehind"))
        assertTrue(logoSrc.contains("Brush.radialGradient"))
        assertTrue(logoSrc.contains("ContentScale.Fit"))
        assertFalse("FramelessChannelLogo must NOT use Surface", logoSrc.contains("Surface("))
        assertFalse("FramelessChannelLogo must NOT use Card", logoSrc.contains("Card("))
        assertFalse("FramelessChannelLogo must NOT use BorderStroke", logoSrc.contains("BorderStroke"))
        assertFalse("FramelessChannelLogo must NOT clip with RoundedCornerShape", logoSrc.contains("RoundedCornerShape"))

        val daoSrc = resolveProjectFile("src/main/java/com/example/data/local/StreamVaultDao.kt").readText()
        assertTrue(daoSrc.contains("suspend fun getLiveStreamsByEpgChannelId("))
        assertTrue(daoSrc.contains("suspend fun searchLiveStreamsByTwoTokens("))
        assertTrue(daoSrc.contains("LOWER(epgChannelId) = LOWER(:epgChannelId)"))
    }
}
