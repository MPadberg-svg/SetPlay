package com.example

import com.example.data.model.VodGroupingNormalizer
import com.example.ui.vod.VodShelfFilter
import com.example.ui.vod.vodShelfFilterTitle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * Fast, pure-JVM JUnit 4 verification for T-041 (ADR-012 / D3 / MS-12 / MS-14):
 * - Preferred VOD language ranking (audio > subtitle > fallback, 4K > FHD > HD, AUTO locale).
 * - Popularity scoring honesty (no duplicate versionCount inflation, dynamic calendar-year recency).
 * - Honest discovery shelf copy & zero fabricated TRENDING badges across Phone & Android TV UI.
 * - Adult purge gated out of routine syncPlaylistSection().
 */
class VodLanguageAndShelfHonestyTest {

    @Before
    fun setUp() {
        VodGroupingNormalizer.activePreferredVodLanguage = VodGroupingNormalizer.VOD_LANG_AUTO
    }

    @After
    fun tearDown() {
        VodGroupingNormalizer.activePreferredVodLanguage = VodGroupingNormalizer.VOD_LANG_AUTO
    }

    private fun readProjectSource(relativeFromApp: String): String {
        val direct = File(relativeFromApp)
        if (direct.exists()) return direct.readText()
        val fromRoot = File("app", relativeFromApp)
        if (fromRoot.exists()) return fromRoot.readText()
        throw IllegalStateException("Could not locate source file: $relativeFromApp (cwd=${File(".").absolutePath})")
    }

    @Test
    fun scoreVersionPreference_ranksPreferredLanguageAudioOverSubtitleAndQuality() {
        // Preferred = "AR": Arabic Audio > Arabic Sub > English 4K
        val arAudioHd = VodGroupingNormalizer.scoreVersionPreference(
            versionTag = "Arabic • HD",
            hasPoster = true,
            containerExt = "mp4",
            ratingNumeric = 7.5,
            rawName = "AR | Dune (2024)",
            preferredLanguageCode = "AR"
        )
        val arSub4k = VodGroupingNormalizer.scoreVersionPreference(
            versionTag = "Arabic (Sub) • 4K",
            hasPoster = true,
            containerExt = "mp4",
            ratingNumeric = 8.0,
            rawName = "AR SUB | Dune (2024) 4K",
            preferredLanguageCode = "AR"
        )
        val en4kForArUser = VodGroupingNormalizer.scoreVersionPreference(
            versionTag = "English • 4K",
            hasPoster = true,
            containerExt = "mp4",
            ratingNumeric = 8.5,
            rawName = "EN | Dune (2024) 4K",
            preferredLanguageCode = "AR"
        )
        assertTrue("AR audio ($arAudioHd) must outscore AR sub ($arSub4k)", arAudioHd > arSub4k)
        assertTrue("AR sub ($arSub4k) must outscore non-preferred EN 4K ($en4kForArUser)", arSub4k > en4kForArUser)

        // Preferred = "FR": French Audio > French VOSTFR Sub > English 4K, and 4K > FHD > HD
        val frAudio4k = VodGroupingNormalizer.scoreVersionPreference(
            versionTag = "French • 4K",
            hasPoster = true,
            containerExt = "mp4",
            ratingNumeric = 7.5,
            rawName = "FR | Matrix 4K",
            preferredLanguageCode = "FR"
        )
        val frAudioFhd = VodGroupingNormalizer.scoreVersionPreference(
            versionTag = "French • FHD",
            hasPoster = true,
            containerExt = "mp4",
            ratingNumeric = 7.5,
            rawName = "FR | Matrix FHD",
            preferredLanguageCode = "FR"
        )
        val frAudioHd = VodGroupingNormalizer.scoreVersionPreference(
            versionTag = "French • HD",
            hasPoster = true,
            containerExt = "mp4",
            ratingNumeric = 7.5,
            rawName = "FR | Matrix HD",
            preferredLanguageCode = "FR"
        )
        val frVostfrSub = VodGroupingNormalizer.scoreVersionPreference(
            versionTag = "French (Sub) • 4K",
            hasPoster = true,
            containerExt = "mp4",
            ratingNumeric = 8.0,
            rawName = "VOSTFR | Matrix 4K",
            preferredLanguageCode = "FR"
        )
        val en4kForFrUser = VodGroupingNormalizer.scoreVersionPreference(
            versionTag = "English • 4K",
            hasPoster = true,
            containerExt = "mp4",
            ratingNumeric = 8.5,
            rawName = "EN | Matrix 4K",
            preferredLanguageCode = "FR"
        )
        assertTrue("FR 4K ($frAudio4k) must beat FR FHD ($frAudioFhd)", frAudio4k > frAudioFhd)
        assertTrue("FR FHD ($frAudioFhd) must beat FR HD ($frAudioHd)", frAudioFhd > frAudioHd)
        assertTrue("FR HD audio ($frAudioHd) must beat FR VOSTFR sub ($frVostfrSub)", frAudioHd > frVostfrSub)
        assertTrue("FR sub ($frVostfrSub) must beat EN 4K ($en4kForFrUser)", frVostfrSub > en4kForFrUser)

        // Preferred = "EN": English > Arabic > French
        val enScore = VodGroupingNormalizer.scoreVersionPreference(
            versionTag = "English • HD",
            hasPoster = true,
            containerExt = "mp4",
            ratingNumeric = 7.5,
            rawName = "EN | Matrix HD",
            preferredLanguageCode = "EN"
        )
        val arScoreForEnUser = VodGroupingNormalizer.scoreVersionPreference(
            versionTag = "Arabic • 4K",
            hasPoster = true,
            containerExt = "mp4",
            ratingNumeric = 8.0,
            rawName = "AR | Matrix 4K",
            preferredLanguageCode = "EN"
        )
        val frScoreForEnUser = VodGroupingNormalizer.scoreVersionPreference(
            versionTag = "French • 4K",
            hasPoster = true,
            containerExt = "mp4",
            ratingNumeric = 8.0,
            rawName = "FR | Matrix 4K",
            preferredLanguageCode = "EN"
        )
        assertTrue("EN ($enScore) must beat AR ($arScoreForEnUser) when preferred=EN", enScore > arScoreForEnUser)
        assertTrue("AR ($arScoreForEnUser) must beat FR ($frScoreForEnUser) fallback when preferred=EN", arScoreForEnUser > frScoreForEnUser)

        // AUTO resolves device locale and falls back to EN for unsupported locales
        assertEquals("FR", VodGroupingNormalizer.resolveEffectivePreferredLanguage("AUTO", Locale.FRANCE))
        assertEquals("ES", VodGroupingNormalizer.resolveEffectivePreferredLanguage("AUTO", Locale("es", "ES")))
        assertEquals("EN", VodGroupingNormalizer.resolveEffectivePreferredLanguage("AUTO", Locale("ja", "JP")))

        // All 10 ADR-012 language codes supported
        assertEquals(
            setOf("AUTO", "EN", "AR", "FR", "ES", "DE", "IT", "TR", "PT", "HI"),
            VodGroupingNormalizer.SUPPORTED_VOD_LANGUAGE_CODES
        )
    }

    @Test
    fun computePopularityQualityScore_noVersionCountInflationAndDynamicRecency() {
        val scoreSingleVersion = VodGroupingNormalizer.computePopularityQualityScore(
            ratingNumeric = 7.8,
            versionCount = 1,
            releaseYear = 2024,
            hasPoster = true,
            isPreferredLang = true,
            globalTmdbScore = 0.0,
            currentYear = 2026
        )
        val scoreTwelveVersions = VodGroupingNormalizer.computePopularityQualityScore(
            ratingNumeric = 7.8,
            versionCount = 12,
            releaseYear = 2024,
            hasPoster = true,
            isPreferredLang = true,
            globalTmdbScore = 0.0,
            currentYear = 2026
        )
        assertEquals(
            "MS-12: Duplicate provider versionCount must NOT inflate popularity score",
            scoreSingleVersion,
            scoreTwelveVersions,
            0.0001
        )

        // Dynamic calendar-year recency (currentYear - 2 vs currentYear - 5 vs older)
        val recency2026 = VodGroupingNormalizer.computePopularityQualityScore(
            ratingNumeric = 7.5,
            versionCount = 1,
            releaseYear = 2024,
            hasPoster = true,
            isPreferredLang = false,
            currentYear = 2026
        )
        val recency2028 = VodGroupingNormalizer.computePopularityQualityScore(
            ratingNumeric = 7.5,
            versionCount = 1,
            releaseYear = 2024,
            hasPoster = true,
            isPreferredLang = false,
            currentYear = 2028
        )
        val recency2031 = VodGroupingNormalizer.computePopularityQualityScore(
            ratingNumeric = 7.5,
            versionCount = 1,
            releaseYear = 2024,
            hasPoster = true,
            isPreferredLang = false,
            currentYear = 2031
        )
        assertTrue("2024 film in 2026 ($recency2026) must outscore 2028 ($recency2028)", recency2026 > recency2028)
        assertTrue("2024 film in 2028 ($recency2028) must outscore 2031 ($recency2031)", recency2028 > recency2031)
    }

    @Test
    fun honestShelfLabels_inYourLanguageFilter_andNoTrendingBadgesRendered() {
        assertEquals("In Your Language", vodShelfFilterTitle(VodShelfFilter.InYourLanguage, isMovies = true))
        assertEquals("In Your Language", vodShelfFilterTitle(VodShelfFilter.InYourLanguage, isMovies = false))

        val viewModelSrc = readProjectSource("src/main/java/com/example/ui/vod/VodViewModel.kt")
        assertTrue(
            "Top Rated shelf must use honest 'Highest rated in catalog' subtitle",
            viewModelSrc.contains("\"Highest rated in catalog\"")
        )
        assertTrue(
            "Platform shelves must use honest 'From the \$platform category' provenance subtitle",
            viewModelSrc.contains("\"From the \$platform category\"")
        )
        assertFalse(
            "Legacy fabricated 'Most popular & highest rated' subtitle must be removed",
            viewModelSrc.contains("Most popular & highest rated")
        )
        assertFalse(
            "Legacy fabricated 'Popular on \$platform' subtitle must be removed",
            viewModelSrc.contains("Popular on \$platform")
        )
        assertFalse(
            "Legacy fabricated 'Originals & Series' subtitle must be removed",
            viewModelSrc.contains("Originals & Series")
        )

        val mobileDiscoverySrc = readProjectSource("src/main/java/com/example/ui/vod/VodDiscoveryComponents.kt")
        val tvCinemaSrc = readProjectSource("src/main/java/com/example/ui/vod/VodTvCinemaComponents.kt")
        val vodScreenSrc = readProjectSource("src/main/java/com/example/ui/vod/VodScreen.kt")
        for ((name, src) in listOf(
            "VodDiscoveryComponents.kt" to mobileDiscoverySrc,
            "VodTvCinemaComponents.kt" to tvCinemaSrc,
            "VodScreen.kt" to vodScreenSrc
        )) {
            assertFalse(
                "$name must not render fabricated TRENDING badges",
                src.contains("text = \"TRENDING\"")
            )
            assertFalse(
                "$name must not retain showTrendingBadge/showMovieTrending/showSeriesTrending UI branches",
                src.contains("showTrendingBadge") || src.contains("showMovieTrending") || src.contains("showSeriesTrending")
            )
        }

        val playlistsSrc = readProjectSource("src/main/java/com/example/ui/playlists/PlaylistsScreen.kt")
        assertTrue(
            "PlaylistsScreen must include PreferredVodLanguageCard",
            playlistsSrc.contains("fun PreferredVodLanguageCard(")
        )
        assertTrue(
            "PlaylistsScreen must use TvRightSideDrawer on TV",
            playlistsSrc.contains("TvRightSideDrawer(")
        )
        val nonCommentPlaylistsLines = playlistsSrc.lineSequence()
            .map { it.trim() }
            .filter { !it.startsWith("//") && !it.startsWith("*") && !it.startsWith("/*") }
            .joinToString("\n")
        assertFalse(
            "PlaylistsScreen must NEVER use ModalBottomSheet",
            nonCommentPlaylistsLines.contains("ModalBottomSheet")
        )
    }

    @Test
    fun adultPurge_isGatedOutOfRoutineSyncPlaylistSection() {
        val repoSrc = readProjectSource("src/main/java/com/example/data/repository/IptvRepository.kt")

        val syncStart = repoSrc.indexOf("suspend fun syncPlaylistSection(")
        assertTrue("syncPlaylistSection must exist in IptvRepository.kt", syncStart >= 0)
        val syncEnd = repoSrc.indexOf("private fun isTransientNetworkError(", syncStart)
        assertTrue("Expected boundary after syncPlaylistSection", syncEnd > syncStart)
        val syncBody = repoSrc.substring(syncStart, syncEnd)

        val nonCommentSyncLines = syncBody.lineSequence()
            .map { it.trim() }
            .filter { !it.startsWith("//") && !it.startsWith("*") }
            .joinToString("\n")
        assertFalse(
            "MS-14: Routine syncPlaylistSection must NOT invoke purgeAllAdultContent()",
            nonCommentSyncLines.contains("purgeAllAdultContent(")
        )

        val parentalStart = repoSrc.indexOf("suspend fun toggleParentalEnabled(")
        assertTrue("toggleParentalEnabled must exist", parentalStart >= 0)
        val parentalEnd = repoSrc.indexOf("suspend fun setCategoryLocked(", parentalStart)
        val parentalBody = repoSrc.substring(parentalStart, parentalEnd)
        assertTrue(
            "toggleParentalEnabled must retain gated purgeAllAdultContent() call",
            parentalBody.contains("purgeAllAdultContent()")
        )

        val housekeepingStart = repoSrc.indexOf("suspend fun purgeExpiredHousekeepingData(")
        assertTrue("purgeExpiredHousekeepingData must exist", housekeepingStart >= 0)
        val housekeepingEnd = repoSrc.indexOf("suspend fun syncPlaylist(", housekeepingStart)
        val housekeepingBody = repoSrc.substring(housekeepingStart, housekeepingEnd)
        assertTrue(
            "Startup housekeeping must retain purgeAllAdultContent() call",
            housekeepingBody.contains("purgeAllAdultContent()")
        )
    }
}
