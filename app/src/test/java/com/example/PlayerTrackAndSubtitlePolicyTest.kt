package com.example

import android.content.SharedPreferences
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionParameters
import com.example.player.core.AudioTrackCandidate
import com.example.player.core.PlayerTrackManager
import com.example.player.core.TrackPreferences
import com.example.ui.player.BufferProfile
import com.example.ui.player.TrackItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM JUnit 4 unit tests for [PlayerTrackManager] track preferences,
 * [TrackSelectionParameters] mapping, unsupported audio codec filtering,
 * on-demand Wyzie subtitle search policy, and `background_live_audio_enabled` default.
 */
class PlayerTrackAndSubtitlePolicyTest {

    private class InMemorySharedPreferences : SharedPreferences {
        private val store = mutableMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = store.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = store[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (store[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = store[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = store[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = store[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = store[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = store.containsKey(key)
        override fun edit(): SharedPreferences.Editor = EditorImpl()
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        private inner class EditorImpl : SharedPreferences.Editor {
            private val staged = mutableMapOf<String, Any?>()
            private val removals = mutableSetOf<String>()
            private var clearAll = false

            override fun putString(key: String, value: String?): SharedPreferences.Editor = apply { staged[key] = value }
            override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor = apply { staged[key] = values }
            override fun putInt(key: String, value: Int): SharedPreferences.Editor = apply { staged[key] = value }
            override fun putLong(key: String, value: Long): SharedPreferences.Editor = apply { staged[key] = value }
            override fun putFloat(key: String, value: Float): SharedPreferences.Editor = apply { staged[key] = value }
            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = apply { staged[key] = value }
            override fun remove(key: String): SharedPreferences.Editor = apply { removals.add(key) }
            override fun clear(): SharedPreferences.Editor = apply { clearAll = true }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clearAll) store.clear()
                removals.forEach { store.remove(it) }
                store.putAll(staged)
            }
        }
    }

    @Test
    fun trackPreferences_roundTripAndTrackSelectionParametersMapping() {
        val playerPrefs = InMemorySharedPreferences()
        val legacySubPrefs = InMemorySharedPreferences()

        PlayerTrackManager.savePreferredAudioLanguage(playerPrefs, "FR")
        PlayerTrackManager.savePreferredSubtitlePreference(
            playerPrefs = playerPrefs,
            legacySubtitlePrefs = legacySubPrefs,
            languageCode = "AR",
            enabled = true
        )

        val loaded = PlayerTrackManager.readTrackPreferences(playerPrefs, legacySubPrefs)
        assertEquals("fr", loaded.preferredAudioLanguage)
        assertEquals("ar", loaded.preferredSubtitleLanguage)
        assertTrue(loaded.subtitlesEnabled)
        assertEquals("ar", legacySubPrefs.getString(PlayerTrackManager.KEY_LEGACY_LAST_SUBTITLE_LANG, null))

        val appliedParams = PlayerTrackManager.applyTrackPreferencesToParameters(
            baseParameters = TrackSelectionParameters.DEFAULT_WITHOUT_CONTEXT,
            prefs = loaded
        )
        assertEquals(listOf("fr"), appliedParams.preferredAudioLanguages)
        assertEquals(listOf("ar"), appliedParams.preferredTextLanguages)
        assertFalse(appliedParams.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT))

        // Disabling subtitles sets C.TRACK_TYPE_TEXT disabled in TrackSelectionParameters
        val disabledPrefs = PlayerTrackManager.savePreferredSubtitlePreference(
            playerPrefs = playerPrefs,
            legacySubtitlePrefs = legacySubPrefs,
            languageCode = null,
            enabled = false
        )
        val disabledParams = PlayerTrackManager.applyTrackPreferencesToParameters(
            baseParameters = TrackSelectionParameters.DEFAULT_WITHOUT_CONTEXT,
            prefs = disabledPrefs
        )
        assertTrue(disabledParams.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT))
    }

    @Test
    fun filterSupportedAudioTracks_skipsUnsupportedCodecAndPrefersSupportedTrack() {
        val candidates = listOf(
            AudioTrackCandidate(
                id = "0-0",
                label = "Audio 1 (en • DTS 5.1ch)",
                language = "en",
                sampleMimeType = "audio/vnd.dts",
                channelCount = 6,
                isSupported = false,
                isSelected = true,
                groupIndex = 0,
                trackIndex = 0
            ),
            AudioTrackCandidate(
                id = "1-0",
                label = "Audio 2 (fr • AAC Stereo)",
                language = "fr",
                sampleMimeType = "audio/mp4a-latm",
                channelCount = 2,
                isSupported = true,
                isSelected = false,
                groupIndex = 1,
                trackIndex = 0
            )
        )

        val result = PlayerTrackManager.filterSupportedAudioTracks(candidates, preferredAudioLanguage = "fr")
        assertEquals(1, result.supportedTracks.size)
        assertEquals("1-0", result.supportedTracks.single().id)
        assertEquals("1-0", result.preferredTrack?.id)
        assertNull(result.unsupportedCodecNotice)

        val onlyUnsupported = PlayerTrackManager.filterSupportedAudioTracks(
            candidates = listOf(candidates.first()),
            preferredAudioLanguage = "en"
        )
        assertTrue(onlyUnsupported.supportedTracks.isEmpty())
        assertNotNull(onlyUnsupported.unsupportedCodecNotice)
        assertTrue(onlyUnsupported.unsupportedCodecNotice!!.contains("DTS"))
    }

    @Test
    fun onDemandWyzieSubtitlePolicy_disabledOnVodStartAndEnabledWhenNoEmbeddedMatch() {
        assertFalse(PlayerTrackManager.shouldAutoSearchOnlineSubtitlesOnVodStart())

        // No embedded tracks active -> triggers on-demand search when user opens Subtitles menu
        assertTrue(
            PlayerTrackManager.shouldTriggerOnDemandOnlineSubtitleSearch(
                isLive = false,
                embeddedSubtitleTracks = emptyList(),
                preferredSubtitleLanguage = "ar",
                hasActiveOnlineSubtitle = false,
                existingOnlineLanguageGroupsCount = 0,
                isSearchingOnlineSubtitles = false
            )
        )

        // Matching embedded track already active -> does NOT trigger network search
        val activeArabicEmbedded = listOf(
            TrackItem(id = "sub-ar", name = "Arabic", language = "ar", isSelected = true, groupIndex = 0, trackIndex = 0)
        )
        assertFalse(
            PlayerTrackManager.shouldTriggerOnDemandOnlineSubtitleSearch(
                isLive = false,
                embeddedSubtitleTracks = activeArabicEmbedded,
                preferredSubtitleLanguage = "ar",
                hasActiveOnlineSubtitle = false,
                existingOnlineLanguageGroupsCount = 0,
                isSearchingOnlineSubtitles = false
            )
        )
    }

    @Test
    fun backgroundLiveAudioAndBufferProfile_defaultToFalseAndBalanced() {
        val prefs = InMemorySharedPreferences()
        assertFalse(PlayerTrackManager.isBackgroundLiveAudioEnabled(prefs))
        assertEquals(BufferProfile.BALANCED, PlayerTrackManager.readBufferProfile(prefs))

        PlayerTrackManager.setBackgroundLiveAudioEnabled(prefs, true)
        PlayerTrackManager.saveBufferProfile(prefs, BufferProfile.STABLE_4K)
        assertTrue(PlayerTrackManager.isBackgroundLiveAudioEnabled(prefs))
        assertEquals(BufferProfile.STABLE_4K, PlayerTrackManager.readBufferProfile(prefs))
    }
}
