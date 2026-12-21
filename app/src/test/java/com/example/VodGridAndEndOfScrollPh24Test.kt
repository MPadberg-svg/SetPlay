package com.example

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Static verification for PH-24 (T-085):
 * 1. Bottom "Browse Full Movie Grid" / "Browse Full Series Grid" CTA removed from Mobile & TV Discovery feeds.
 * 2. 3-column Movie & Series grid cards de-cluttered (no Play medallions, no "SERIES"/"CINEMA"/"Explore Seasons ›" boilerplate).
 */
class VodGridAndEndOfScrollPh24Test {

    private fun readVodFile(fileName: String): String {
        val candidates = listOf(
            File("src/main/java/com/example/ui/vod/$fileName"),
            File("app/src/main/java/com/example/ui/vod/$fileName")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Unable to locate $fileName from ${File(".").absolutePath}")
        return file.readText()
    }

    @Test
    fun discoveryFeeds_removeBottomBrowseFullGridButtons() {
        val discoverySrc = readVodFile("VodDiscoveryComponents.kt")
        val vodScreenSrc = readVodFile("VodScreen.kt")

        listOf("VodDiscoveryComponents.kt" to discoverySrc, "VodScreen.kt" to vodScreenSrc).forEach { (name, src) ->
            assertFalse("$name must not contain 'Browse Full Movie Grid'", src.contains("Browse Full Movie Grid"))
            assertFalse("$name must not contain 'Browse Full Series Grid'", src.contains("Browse Full Series Grid"))
        }
    }

    @Test
    fun movieAndSeriesGridCards_removeBoilerplateAndPosterMedallions() {
        val vodScreenSrc = readVodFile("VodScreen.kt")

        val movieCardStart = vodScreenSrc.indexOf("fun MovieCinemaPosterCard(")
        val movieCardEnd = vodScreenSrc.indexOf("fun ImaxMovieDossierModalSheet(")
        assertTrue("Expected MovieCinemaPosterCard before ImaxMovieDossierModalSheet", movieCardStart in 0 until movieCardEnd)
        val movieCardSrc = vodScreenSrc.substring(movieCardStart, movieCardEnd)

        assertFalse("MovieCinemaPosterCard footer must not fall back to ?: \"CINEMA\"", movieCardSrc.contains("?: \"CINEMA\""))
        assertFalse("MovieCinemaPosterCard must not render poster Play medallion", movieCardSrc.contains("Icons.Default.PlayArrow"))
        assertTrue("MovieCinemaPosterCard must use compact 26.dp favorite button", movieCardSrc.contains(".size(26.dp)"))

        val seriesCardStart = vodScreenSrc.indexOf("fun SeriesVaultCard(")
        val seriesCardEnd = vodScreenSrc.indexOf("fun SeriesDetailHierarchyScreen(")
        assertTrue("Expected SeriesVaultCard before SeriesDetailHierarchyScreen", seriesCardStart in 0 until seriesCardEnd)
        val seriesCardSrc = vodScreenSrc.substring(seriesCardStart, seriesCardEnd)

        assertFalse("SeriesVaultCard must not contain 'Explore Seasons ›'", seriesCardSrc.contains("Explore Seasons ›"))
        assertFalse("SeriesVaultCard must not fall back to compactQualityBadge ?: \"SERIES\"", seriesCardSrc.contains("compactQualityBadge ?: \"SERIES\""))
        assertFalse("SeriesVaultCard must not render poster Play medallion", seriesCardSrc.contains("Icons.Default.PlayArrow"))
        assertTrue("SeriesVaultCard must use compact 26.dp favorite button", seriesCardSrc.contains(".size(26.dp)"))
    }
}
