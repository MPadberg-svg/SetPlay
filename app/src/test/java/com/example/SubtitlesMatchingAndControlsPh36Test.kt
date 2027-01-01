package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.remote.WyzieSubtitleOption
import com.example.data.remote.WyzieSubtitleService
import com.example.player.core.PlayerTrackManager
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * PH-36 verification for subtitle title/hint extraction, wrong-episode filtering & multi-signal
 * ranking, persisted subtitle scale factor, Media3 SubtitleView scaling, and Phone/TV UI controls.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SubtitlesMatchingAndControlsPh36Test {

    private fun resolveProjectFile(relativeFromRoot: String): File {
        val fromRoot = File(relativeFromRoot)
        if (fromRoot.exists()) return fromRoot
        val fromApp = File("..", relativeFromRoot)
        if (fromApp.exists()) return fromApp
        error("Could not locate $relativeFromRoot from ${File(".").absolutePath}")
    }

    @Test
    fun extractMediaHints_stripsIptvPrefixesAndCapturesReleaseTokensWhilePreservingColons() {
        val service = WyzieSubtitleService()

        val prison = service.extractMediaHints("ES| Prison Break • S1E2 - S01E02")
        assertEquals("Prison Break", prison.cleanTitle)
        assertEquals("es", prison.detectedLanguageTag)
        assertEquals("Prison Break" to null, service.cleanMediaTitle("ES| Prison Break • S1E2 - S01E02"))

        val beekeeper = service.extractMediaHints("IT | Beekeeper (2024) [1080p WEB-DL]")
        assertEquals("Beekeeper", beekeeper.cleanTitle)
        assertEquals(2024, beekeeper.year)
        assertEquals("it", beekeeper.detectedLanguageTag)
        assertTrue(beekeeper.releaseTokens.contains("1080p"))
        assertTrue(beekeeper.releaseTokens.contains("web-dl"))

        val breakingBad = service.extractMediaHints("VOSTFR - Breaking Bad S02E05")
        assertEquals("Breaking Bad", breakingBad.cleanTitle)
        assertEquals("fr", breakingBad.detectedLanguageTag)

        val saw = service.extractMediaHints("AR| Saw X: Jigsaw (2023) [4K]")
        assertEquals("Saw X: Jigsaw", saw.cleanTitle)
        assertEquals(2023, saw.year)
        assertEquals("ar", saw.detectedLanguageTag)
        assertTrue(saw.releaseTokens.contains("4k"))

        val mission = service.cleanMediaTitle("Mission: Impossible - Dead Reckoning (2023)")
        assertEquals("Mission: Impossible - Dead Reckoning", mission.first)
        assertEquals(2023, mission.second)
    }

    @Test
    fun mergeAndRankSubtitleOptions_filtersWrongEpisodeAndRanksExactReleaseMatchFirst() {
        val service = WyzieSubtitleService()
        val wrongEp = WyzieSubtitleOption(
            id = "wrong", url = "https://subs.example/s01e05.srt", languageCode = "en",
            languageDisplay = "English", flagEmoji = "", mediaName = "Prison.Break.S01E05.WEB-DL",
            format = "srt", source = "Wyzie", encoding = "UTF-8", isHearingImpaired = false,
            season = 1, episode = 5
        )
        val generic = WyzieSubtitleOption(
            id = "generic", url = "https://subs.example/generic.srt", languageCode = "en",
            languageDisplay = "English", flagEmoji = "", mediaName = "Prison.Break.HDTV",
            format = "srt", source = "Wyzie", encoding = "UTF-8", isHearingImpaired = false,
            season = null, episode = null
        )
        val exactWebDl = WyzieSubtitleOption(
            id = "exact", url = "https://subs.example/s01e02_webdl.srt", languageCode = "en",
            languageDisplay = "English", flagEmoji = "", mediaName = "Prison.Break.S01E02.1080p.WEB-DL",
            format = "srt", source = "SubDL", encoding = "UTF-8", isHearingImpaired = false,
            season = 1, episode = 2
        )

        val groups = service.mergeAndRankSubtitleOptions(
            wyzieOptions = listOf(wrongEp, generic),
            subdlOptions = listOf(exactWebDl),
            openSubsOptions = emptyList(),
            targetSeason = 1,
            targetEpisode = 2,
            targetTitle = "Prison Break",
            releaseHints = setOf("web-dl", "1080p")
        )
        val enOptions = groups.single { it.languageCode == "en" }.options
        assertFalse("Wrong-episode subtitle must be filtered out", enOptions.any { it.id == "wrong" })
        assertEquals("Exact S01E02 + WEB-DL match must rank first", "exact", enOptions.first().id)
    }

    @Test
    fun playerTrackManager_persistsAndClampsSubtitleScaleFactor() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("ph36_subtitle_scale_test_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        assertEquals(1.0f, PlayerTrackManager.readSubtitleScaleFactor(prefs), 0.001f)
        assertEquals(0.75f, PlayerTrackManager.saveSubtitleScaleFactor(prefs, 0.25f), 0.001f)
        assertEquals(0.75f, PlayerTrackManager.readSubtitleScaleFactor(prefs), 0.001f)
        assertEquals(1.75f, PlayerTrackManager.saveSubtitleScaleFactor(prefs, 2.50f), 0.001f)
        assertEquals(1.75f, PlayerTrackManager.readSubtitleScaleFactor(prefs), 0.001f)
        assertEquals(1.30f, PlayerTrackManager.saveSubtitleScaleFactor(prefs, 1.30f), 0.001f)
        assertEquals(1.30f, PlayerTrackManager.readSubtitleScaleFactor(prefs), 0.001f)
    }

    @Test
    fun ph36Contracts_media3ScalingNoWrongEpisodeFallbackAndUiTagsPresent() {
        val wyzieSrc = resolveProjectFile("app/src/main/java/com/example/data/remote/WyzieSubtitleService.kt").readText()
        assertFalse(
            "Wrong-episode season=null/episode=null fallback must be removed",
            wyzieSrc.contains("season = null,\n                                episode = null")
        )

        val playerSrc = resolveProjectFile("app/src/main/java/com/example/ui/player/PlayerScreen.kt").readText()
        assertTrue(playerSrc.contains("setFractionalTextSize"))

        val tvPlayerSrc = resolveProjectFile("app/src/main/java/com/example/ui/player/tv/TvPlayerScreen.kt").readText()
        assertTrue(tvPlayerSrc.contains("setFractionalTextSize"))

        val phoneSubSrc = resolveProjectFile("app/src/main/java/com/example/ui/player/phone/PhoneSubtitlePanel.kt").readText()
        assertTrue(phoneSubSrc.contains("subtitle_size_decrease"))
        assertTrue(phoneSubSrc.contains("subtitle_size_increase"))
        assertTrue(phoneSubSrc.contains("subtitle_season_stepper"))
        assertTrue(phoneSubSrc.contains("formatOnlineSubtitleLabel("))

        val tvSubSrc = resolveProjectFile("app/src/main/java/com/example/ui/player/tv/TvSubtitleDrawer.kt").readText()
        assertTrue(tvSubSrc.contains("formatOnlineSubtitleLabel("))
        assertTrue(tvSubSrc.contains("TvRightSideDrawer"))

        val gradleProps = resolveProjectFile("gradle.properties").readText()
        val versionCode = Regex("""SETPLAY_VERSION_CODE=(\d+)""").find(gradleProps)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        assertTrue("Expected SETPLAY_VERSION_CODE >= 49", versionCode >= 49)
        assertTrue("Expected semver SETPLAY_VERSION_NAME", Regex("""SETPLAY_VERSION_NAME=\d+\.\d+\.\d+""").containsMatchIn(gradleProps))
    }
}
