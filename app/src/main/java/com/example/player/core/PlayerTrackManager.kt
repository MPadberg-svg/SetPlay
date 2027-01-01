package com.example.player.core

import android.content.SharedPreferences
import androidx.media3.common.C
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import com.example.ui.player.BufferProfile
import com.example.ui.player.TrackItem
import java.util.Locale
import kotlin.math.round

enum class SubtitleAppearancePreset(
    val id: String,
    val label: String,
    val textColorArgb: Int,
    val backgroundColorArgb: Int,
    val edgeColorArgb: Int
) {
    CLASSIC("classic", "Classic", 0xFFFFFFFF.toInt(), 0x00000000, 0xFF000000.toInt()),
    CINEMA_YELLOW("cinema_yellow", "Cinema Yellow", 0xFFFFE066.toInt(), 0x00000000, 0xFF000000.toInt()),
    HIGH_CONTRAST("high_contrast", "High Contrast", 0xFFFFFFFF.toInt(), 0xCC000000.toInt(), 0xFF000000.toInt());

    companion object {
        fun fromId(id: String?): SubtitleAppearancePreset {
            val normalized = id?.trim()?.lowercase(Locale.ROOT)
            return entries.firstOrNull { it.id == normalized } ?: CLASSIC
        }
    }
}

data class TrackPreferences(
    val preferredAudioLanguage: String? = null,
    val preferredSubtitleLanguage: String? = null,
    val subtitlesEnabled: Boolean = false
)

data class TrackSelectionSpec(
    val preferredAudioLanguage: String?,
    val preferredTextLanguage: String?,
    val isTextTrackDisabled: Boolean
)

data class AudioTrackCandidate(
    val id: String,
    val label: String,
    val language: String,
    val sampleMimeType: String?,
    val channelCount: Int = 2,
    val isSupported: Boolean,
    val isSelected: Boolean,
    val groupIndex: Int = 0,
    val trackIndex: Int = 0,
    val mediaTrackGroup: TrackGroup? = null
)

data class FilteredAudioTracksResult(
    val supportedTracks: List<AudioTrackCandidate>,
    val unsupportedTracks: List<AudioTrackCandidate>,
    val preferredTrack: AudioTrackCandidate?,
    val unsupportedCodecNotice: String?
)

/**
 * Manages audio/subtitle track discovery, unsupported-codec filtering, TrackGroup-identity
 * selection overrides, persisted language preferences, and on-demand online subtitle policy.
 */
object PlayerTrackManager {

    const val PREFS_NAME = "setplay_player_prefs"
    const val LEGACY_SUBTITLE_PREFS_NAME = "setplay_subtitle_prefs"

    const val KEY_PREFERRED_AUDIO_LANG = "preferred_audio_language"
    const val KEY_PREFERRED_SUBTITLE_LANG = "preferred_subtitle_language"
    const val KEY_LEGACY_LAST_SUBTITLE_LANG = "last_selected_subtitle_lang"
    const val KEY_SUBTITLES_ENABLED = "subtitles_enabled"
    const val KEY_LIVE_BUFFER_PROFILE = "live_buffer_profile"
    const val KEY_BACKGROUND_LIVE_AUDIO_ENABLED = "background_live_audio_enabled"
    const val KEY_SUBTITLE_SCALE_FACTOR = "subtitle_scale_factor"
    const val KEY_SUBTITLE_APPEARANCE_PRESET = "subtitle_appearance_preset"
    const val KEY_TV_AUTO_FRAME_RATE_ENABLED = "tv_auto_frame_rate_enabled"

    const val DEFAULT_SUBTITLE_SCALE = 1.0f
    const val MIN_SUBTITLE_SCALE = 0.75f
    const val MAX_SUBTITLE_SCALE = 1.75f

    const val AUDIO_SYNC_OFFSET_MIN_MS = -500
    const val AUDIO_SYNC_OFFSET_MAX_MS = 500
    const val AUDIO_SYNC_OFFSET_STEP_MS = 50

    const val UNKNOWN_LANGUAGE_LABEL = "Unknown language"

    fun normalizeLanguageCode(raw: String?): String? {
        val cleaned = raw?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        if (cleaned == "default" ||
            cleaned == "und" ||
            cleaned == "unknown" ||
            cleaned == "unknown language" ||
            cleaned == "sub"
        ) {
            return null
        }
        return cleaned
    }

    /**
     * Converts raw ISO/BCP-47 track language tags into clean user-facing labels,
     * mapping undetermined/unknown/blank tags ("und", "unknown", "") to "Unknown language".
     */
    fun formatTrackLanguageDisplay(raw: String?): String {
        val normalized = normalizeLanguageCode(raw) ?: return UNKNOWN_LANGUAGE_LABEL
        val display = Locale.forLanguageTag(normalized).getDisplayLanguage(Locale.ENGLISH).trim()
        return if (display.isNotEmpty() &&
            !display.equals("und", ignoreCase = true) &&
            !display.equals("unknown", ignoreCase = true) &&
            !display.equals("unknown language", ignoreCase = true)
        ) {
            display
        } else {
            normalized.uppercase(Locale.ROOT)
        }
    }

    fun readTrackPreferences(
        playerPrefs: SharedPreferences,
        legacySubtitlePrefs: SharedPreferences? = null
    ): TrackPreferences {
        val audioLang = normalizeLanguageCode(playerPrefs.getString(KEY_PREFERRED_AUDIO_LANG, null))
        val subLang = normalizeLanguageCode(
            playerPrefs.getString(KEY_PREFERRED_SUBTITLE_LANG, null)
                ?: legacySubtitlePrefs?.getString(KEY_LEGACY_LAST_SUBTITLE_LANG, null)
        )
        val subsEnabled = if (playerPrefs.contains(KEY_SUBTITLES_ENABLED)) {
            playerPrefs.getBoolean(KEY_SUBTITLES_ENABLED, false)
        } else {
            subLang != null
        }
        return TrackPreferences(
            preferredAudioLanguage = audioLang,
            preferredSubtitleLanguage = subLang,
            subtitlesEnabled = subsEnabled
        )
    }

    fun savePreferredAudioLanguage(
        playerPrefs: SharedPreferences,
        languageCode: String?
    ): TrackPreferences {
        val normalized = normalizeLanguageCode(languageCode)
        playerPrefs.edit().apply {
            if (normalized != null) {
                putString(KEY_PREFERRED_AUDIO_LANG, normalized)
            } else {
                remove(KEY_PREFERRED_AUDIO_LANG)
            }
        }.apply()
        return readTrackPreferences(playerPrefs)
    }

    fun savePreferredSubtitlePreference(
        playerPrefs: SharedPreferences,
        legacySubtitlePrefs: SharedPreferences? = null,
        languageCode: String?,
        enabled: Boolean
    ): TrackPreferences {
        val normalized = normalizeLanguageCode(languageCode)
        playerPrefs.edit().apply {
            putBoolean(KEY_SUBTITLES_ENABLED, enabled)
            if (normalized != null) {
                putString(KEY_PREFERRED_SUBTITLE_LANG, normalized)
            } else if (!enabled) {
                // Preserve last known language code in legacy prefs if present, or clear if null
            }
        }.apply()
        if (normalized != null) {
            legacySubtitlePrefs?.edit()?.putString(KEY_LEGACY_LAST_SUBTITLE_LANG, normalized)?.apply()
        }
        return readTrackPreferences(playerPrefs, legacySubtitlePrefs)
    }

    fun readBufferProfile(playerPrefs: SharedPreferences): BufferProfile {
        val raw = playerPrefs.getString(KEY_LIVE_BUFFER_PROFILE, null)
        return BufferProfile.entries.firstOrNull { it.name == raw } ?: BufferProfile.BALANCED
    }

    fun saveBufferProfile(playerPrefs: SharedPreferences, profile: BufferProfile) {
        playerPrefs.edit().putString(KEY_LIVE_BUFFER_PROFILE, profile.name).apply()
    }

    fun isBackgroundLiveAudioEnabled(playerPrefs: SharedPreferences): Boolean {
        return playerPrefs.getBoolean(KEY_BACKGROUND_LIVE_AUDIO_ENABLED, false)
    }

    fun setBackgroundLiveAudioEnabled(playerPrefs: SharedPreferences, enabled: Boolean) {
        playerPrefs.edit().putBoolean(KEY_BACKGROUND_LIVE_AUDIO_ENABLED, enabled).apply()
    }

    fun readSubtitleScaleFactor(playerPrefs: SharedPreferences): Float {
        return playerPrefs.getFloat(KEY_SUBTITLE_SCALE_FACTOR, DEFAULT_SUBTITLE_SCALE)
            .coerceIn(MIN_SUBTITLE_SCALE, MAX_SUBTITLE_SCALE)
    }

    fun saveSubtitleScaleFactor(playerPrefs: SharedPreferences, scale: Float): Float {
        val clamped = scale.coerceIn(MIN_SUBTITLE_SCALE, MAX_SUBTITLE_SCALE)
        playerPrefs.edit().putFloat(KEY_SUBTITLE_SCALE_FACTOR, clamped).apply()
        return clamped
    }

    fun clampAudioSyncOffsetMs(offsetMs: Int): Int {
        val clamped = offsetMs.coerceIn(AUDIO_SYNC_OFFSET_MIN_MS, AUDIO_SYNC_OFFSET_MAX_MS)
        val steps = round(clamped.toDouble() / AUDIO_SYNC_OFFSET_STEP_MS.toDouble()).toInt()
        return (steps * AUDIO_SYNC_OFFSET_STEP_MS).coerceIn(AUDIO_SYNC_OFFSET_MIN_MS, AUDIO_SYNC_OFFSET_MAX_MS)
    }

    fun formatAudioSyncOffsetLabel(offsetMs: Int): String = when {
        offsetMs > 0 -> "+$offsetMs ms"
        offsetMs < 0 -> "$offsetMs ms"
        else -> "0 ms"
    }

    fun readSubtitleAppearancePreset(prefs: SharedPreferences): SubtitleAppearancePreset {
        return SubtitleAppearancePreset.fromId(prefs.getString(KEY_SUBTITLE_APPEARANCE_PRESET, null))
    }

    fun saveSubtitleAppearancePreset(
        prefs: SharedPreferences,
        preset: SubtitleAppearancePreset
    ): SubtitleAppearancePreset {
        prefs.edit().putString(KEY_SUBTITLE_APPEARANCE_PRESET, preset.id).apply()
        return preset
    }

    fun readTvAutoFrameRateEnabled(prefs: SharedPreferences): Boolean {
        return prefs.getBoolean(KEY_TV_AUTO_FRAME_RATE_ENABLED, false)
    }

    fun saveTvAutoFrameRateEnabled(prefs: SharedPreferences, enabled: Boolean): Boolean {
        prefs.edit().putBoolean(KEY_TV_AUTO_FRAME_RATE_ENABLED, enabled).apply()
        return enabled
    }

    /**
     * Maps persisted [TrackPreferences] to an explicit [TrackSelectionSpec] and applies it
     * to Media3 [TrackSelectionParameters].
     */
    fun resolveTrackSelectionSpec(prefs: TrackPreferences): TrackSelectionSpec {
        val audioLang = normalizeLanguageCode(prefs.preferredAudioLanguage)
        val textLang = if (prefs.subtitlesEnabled) {
            normalizeLanguageCode(prefs.preferredSubtitleLanguage)
        } else {
            null
        }
        return TrackSelectionSpec(
            preferredAudioLanguage = audioLang,
            preferredTextLanguage = textLang,
            isTextTrackDisabled = !prefs.subtitlesEnabled
        )
    }

    fun applyTrackPreferencesToParameters(
        baseParameters: TrackSelectionParameters,
        prefs: TrackPreferences
    ): TrackSelectionParameters {
        val spec = resolveTrackSelectionSpec(prefs)
        val builder = baseParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, spec.isTextTrackDisabled)

        if (spec.preferredAudioLanguage != null) {
            builder.setPreferredAudioLanguage(spec.preferredAudioLanguage)
        } else {
            builder.setPreferredAudioLanguage(null)
        }

        if (spec.preferredTextLanguage != null && !spec.isTextTrackDisabled) {
            builder.setPreferredTextLanguage(spec.preferredTextLanguage)
        } else {
            builder.setPreferredTextLanguage(null)
        }
        return builder.build()
    }

    /**
     * Builds a [TrackSelectionOverride] using [TrackGroup] identity (preferring [TrackItem.mediaTrackGroup])
     * with safe fallback to [Tracks] group lookup only when needed, verifying [Tracks.Group.isTrackSupported].
     */
    fun buildTrackOverride(
        tracks: Tracks,
        track: TrackItem
    ): TrackSelectionOverride? {
        val matchedGroup = tracks.groups.firstOrNull { group ->
            track.mediaTrackGroup != null && group.mediaTrackGroup == track.mediaTrackGroup
        } ?: tracks.groups.getOrNull(track.groupIndex)

        if (matchedGroup != null) {
            if (track.trackIndex !in 0 until matchedGroup.length) return null
            if (!matchedGroup.isTrackSupported(track.trackIndex)) return null
            return TrackSelectionOverride(matchedGroup.mediaTrackGroup, track.trackIndex)
        }

        val directGroup = track.mediaTrackGroup ?: return null
        if (track.trackIndex !in 0 until directGroup.length) return null
        return TrackSelectionOverride(directGroup, track.trackIndex)
    }

    /**
     * Filters out unsupported audio tracks (`isSupported == false`) so unsupported codecs
     * (e.g., AC-3 / DTS without a device decoder) are skipped in favor of supported tracks,
     * and surfaces an explicit notice when only unsupported audio tracks exist.
     */
    fun filterSupportedAudioTracks(
        candidates: List<AudioTrackCandidate>,
        preferredAudioLanguage: String? = null
    ): FilteredAudioTracksResult {
        val supported = candidates.filter { it.isSupported }
        val unsupported = candidates.filterNot { it.isSupported }
        val normalizedPref = normalizeLanguageCode(preferredAudioLanguage)

        val preferred = when {
            supported.isEmpty() -> null
            normalizedPref != null -> {
                supported.firstOrNull { candidate ->
                    normalizeLanguageCode(candidate.language) == normalizedPref ||
                        candidate.language.lowercase(Locale.ROOT).startsWith(normalizedPref)
                } ?: supported.firstOrNull { it.isSelected } ?: supported.first()
            }
            else -> supported.firstOrNull { it.isSelected } ?: supported.first()
        }

        val unsupportedNotice = if (supported.isEmpty() && unsupported.isNotEmpty()) {
            val codecs = unsupported.mapNotNull { formatMimeToCodecBadge(it.sampleMimeType).takeIf { c -> c.isNotEmpty() } }
                .distinct()
                .joinToString("/")
                .ifEmpty { "Unknown codec" }
            "Audio codec unsupported on this device ($codecs)"
        } else {
            null
        }

        return FilteredAudioTracksResult(
            supportedTracks = supported,
            unsupportedTracks = unsupported,
            preferredTrack = preferred,
            unsupportedCodecNotice = unsupportedNotice
        )
    }

    /**
     * Policy gate: online subtitle search must NOT auto-run on every VOD playback start.
     */
    fun shouldAutoSearchOnlineSubtitlesOnVodStart(): Boolean = false

    /**
     * Policy gate: triggers on-demand Wyzie subtitle search when the user opens the Subtitles
     * sheet/drawer and no matching embedded subtitle track is active.
     */
    fun shouldTriggerOnDemandOnlineSubtitleSearch(
        isLive: Boolean,
        embeddedSubtitleTracks: List<TrackItem>,
        preferredSubtitleLanguage: String?,
        hasActiveOnlineSubtitle: Boolean,
        existingOnlineLanguageGroupsCount: Int,
        isSearchingOnlineSubtitles: Boolean
    ): Boolean {
        if (isLive || isSearchingOnlineSubtitles || hasActiveOnlineSubtitle) return false
        if (existingOnlineLanguageGroupsCount > 0) return false

        val normalizedPref = normalizeLanguageCode(preferredSubtitleLanguage)
        val hasMatchingActiveEmbedded = embeddedSubtitleTracks.any { track ->
            track.isSelected && (
                normalizedPref == null ||
                    normalizeLanguageCode(track.language) == normalizedPref ||
                    track.language.lowercase(Locale.ROOT).startsWith(normalizedPref)
                )
        }
        return !hasMatchingActiveEmbedded
    }

    fun formatMimeToCodecBadge(mime: String?): String {
        if (mime == null) return ""
        return when {
            mime.contains("hevc", true) || mime.contains("h265", true) -> "HEVC"
            mime.contains("avc", true) || mime.contains("h264", true) -> "H.264"
            mime.contains("av01", true) -> "AV1"
            mime.contains("vp9", true) -> "VP9"
            mime.contains("eac3", true) -> "EAC3+"
            mime.contains("ac-4", true) || mime.contains("ac4", true) -> "AC4"
            mime.contains("ac3", true) -> "AC3"
            mime.contains("dts", true) -> "DTS"
            mime.contains("aac", true) || mime.contains("mp4a", true) -> "AAC"
            mime.contains("mp3", true) -> "MP3"
            mime.contains("opus", true) -> "OPUS"
            else -> mime.substringAfterLast("/").uppercase(Locale.ROOT)
        }
    }
}
