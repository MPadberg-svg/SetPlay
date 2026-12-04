package com.example

import com.example.data.model.StreamEntity
import com.example.ui.player.common.buildChannelPanelItems
import com.example.ui.player.common.cleanChannelDisplayName
import com.example.ui.player.common.cleanEpisodeDisplayTitle
import com.example.ui.player.common.formatChannelCountLabel
import com.example.ui.player.common.formatOnlineSubtitleLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneContentPanelsTest {

    private fun testStream(
        streamId: Long,
        name: String,
        streamType: String = "live"
    ): StreamEntity = StreamEntity(
        id = streamId,
        playlistId = 1L,
        streamId = streamId,
        categoryId = "cat_1",
        name = name,
        streamType = streamType
    )

    @Test
    fun `cleanChannelDisplayName strips AR pipe, bracketed index, FHD, and trailing decorative symbols`() {
        val cleaned = cleanChannelDisplayName("AR| [01] BEIN SPORTS 1 FHD |♦♦♦")
        assertFalse("Expected AR| prefix stripped, got: $cleaned", cleaned.contains("AR|"))
        assertFalse("Expected [01] tag stripped, got: $cleaned", cleaned.contains("[01]"))
        assertFalse("Expected FHD token stripped, got: $cleaned", cleaned.contains("FHD"))
        assertFalse("Expected trailing |♦♦♦ stripped, got: $cleaned", cleaned.contains("♦"))
        assertEquals("beIN Sports 1", cleaned)

        val cleanedWithStar = cleanChannelDisplayName("FR┃ Canal+ Sport HD ┃✦★●")
        assertEquals("Canal+ Sport", cleanedWithStar)
    }

    @Test
    fun `formatChannelCountLabel returns 200+ results for 200 and 201 and exact count below limit`() {
        assertEquals("200+ results", formatChannelCountLabel(200))
        assertEquals("200+ results", formatChannelCountLabel(201))
        assertEquals("42", formatChannelCountLabel(42))
        assertEquals("0", formatChannelCountLabel(0))
    }

    @Test
    fun `buildChannelPanelItems does NOT pin currentStream when searchQuery is non-blank and DOES pin when blank`() {
        val ch1 = testStream(101L, "Channel 101")
        val ch2 = testStream(102L, "Channel 102")
        val ch3 = testStream(103L, "Channel 103")
        val current = ch3

        // When searchQuery is blank, currentStream is pinned to index 0 without duplication
        val pinnedList = buildChannelPanelItems(
            channels = listOf(ch1, ch2, ch3),
            fallbackChannels = emptyList(),
            currentStream = current,
            searchQuery = ""
        )
        assertEquals(listOf(ch3, ch1, ch2), pinnedList)

        // When searchQuery is non-blank, list order is preserved without pinning currentStream
        val searchResults = buildChannelPanelItems(
            channels = listOf(ch1, ch2),
            fallbackChannels = emptyList(),
            currentStream = current,
            searchQuery = "10"
        )
        assertEquals(listOf(ch1, ch2), searchResults)
        assertFalse(searchResults.any { it.streamId == current.streamId })
    }

    @Test
    fun `cleanEpisodeDisplayTitle strips provider prefix and duplicate S1E1 and S01E01 tokens`() {
        val cleaned = cleanEpisodeDisplayTitle(
            rawName = "AR| S1E1 - S01E01 - Pilot",
            seasonNumber = 1,
            episodeNumber = 1
        )
        assertEquals("Pilot", cleaned)
        assertFalse(cleaned.contains("S1E1", ignoreCase = true))
        assertFalse(cleaned.contains("S01E01", ignoreCase = true))

        val cleanedSpaced = cleanEpisodeDisplayTitle(
            rawName = "FR| [01] S01 E02 - S1E2 - The Second Chapter",
            seasonNumber = 1,
            episodeNumber = 2
        )
        assertEquals("The Second Chapter", cleanedSpaced)

        val fallbackOnlyTokens = cleanEpisodeDisplayTitle(
            rawName = "EN| S1E4 - S01E04",
            seasonNumber = 1,
            episodeNumber = 4
        )
        assertEquals("Episode 4", fallbackOnlyTokens)
    }

    @Test
    fun `formatOnlineSubtitleLabel produces clean text with no emoji flags and no hash numbering`() {
        val arabicStandard = formatOnlineSubtitleLabel(
            languageName = "\uD83C\uDDF8\uD83C\uDDE6 Arabic #1",
            format = "srt",
            hearingImpaired = false,
            isBestMatch = false
        )
        assertEquals("Arabic • SRT", arabicStandard)
        assertFalse(arabicStandard.contains("#1"))
        assertFalse(arabicStandard.contains("\uD83C\uDDF8"))

        val arabicHi = formatOnlineSubtitleLabel(
            languageName = "Arabic #27",
            format = "srt",
            hearingImpaired = true,
            isBestMatch = false
        )
        assertEquals("Arabic • HI • SRT", arabicHi)
        assertFalse(arabicHi.contains("#27"))

        val englishBest = formatOnlineSubtitleLabel(
            languageName = "\uD83C\uDDFA\uD83C\uDDF8 English #1",
            format = "srt",
            hearingImpaired = false,
            isBestMatch = true
        )
        assertEquals("English • Best match • SRT", englishBest)
        assertFalse(englishBest.contains("#1"))
    }
}
