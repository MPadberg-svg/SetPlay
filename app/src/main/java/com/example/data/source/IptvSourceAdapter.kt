package com.example.data.source

import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import java.util.Locale
import org.json.JSONObject

/**
 * Supported IPTV source formats across SetPlay.
 * Persisted in `playlists.sourceType` as [wireValue] with `"XTREAM"` as the backward-compatible default.
 */
enum class IptvSourceType(val wireValue: String) {
    XTREAM("XTREAM"),
    M3U_URL("M3U_URL"),
    M3U_LOCAL("M3U_LOCAL");

    val isM3u: Boolean
        get() = this == M3U_URL || this == M3U_LOCAL

    companion object {
        fun fromWireValue(raw: String?): IptvSourceType {
            val normalized = raw?.trim()?.uppercase(Locale.US).orEmpty()
            return entries.firstOrNull { it.wireValue == normalized } ?: XTREAM
        }
    }
}

/**
 * Explicit capability flags describing what features a given playlist format supports,
 * preventing M3U playlists from invoking Xtream-only API endpoints or showing false account expiry info.
 */
data class IptvCapabilities(
    val supportsServerVodMetadata: Boolean,
    val supportsServerSeriesEpisodes: Boolean,
    val supportsShortEpgApi: Boolean,
    val supportsXmltvEpg: Boolean,
    val supportsCatchup: Boolean,
    val supportsAccountExpiryInfo: Boolean,
    val supportsAutoRefresh: Boolean
) {
    companion object {
        fun forPlaylist(playlist: PlaylistEntity): IptvCapabilities {
            val sourceType = IptvSourceType.fromWireValue(playlist.sourceType)
            return when (sourceType) {
                IptvSourceType.XTREAM -> IptvCapabilities(
                    supportsServerVodMetadata = true,
                    supportsServerSeriesEpisodes = true,
                    supportsShortEpgApi = true,
                    supportsXmltvEpg = true,
                    supportsCatchup = true,
                    supportsAccountExpiryInfo = true,
                    supportsAutoRefresh = true
                )
                IptvSourceType.M3U_URL -> IptvCapabilities(
                    supportsServerVodMetadata = false,
                    supportsServerSeriesEpisodes = false,
                    supportsShortEpgApi = false,
                    supportsXmltvEpg = playlist.epgUrl.isNotBlank(),
                    supportsCatchup = true,
                    supportsAccountExpiryInfo = false,
                    supportsAutoRefresh = true
                )
                IptvSourceType.M3U_LOCAL -> IptvCapabilities(
                    supportsServerVodMetadata = false,
                    supportsServerSeriesEpisodes = false,
                    supportsShortEpgApi = false,
                    supportsXmltvEpg = playlist.epgUrl.isNotBlank(),
                    supportsCatchup = true,
                    supportsAccountExpiryInfo = false,
                    supportsAutoRefresh = false
                )
            }
        }
    }
}

/**
 * Outcome of validating a newly added or edited IPTV source before persisting or syncing it.
 */
data class SourceValidationResult(
    val isValid: Boolean,
    val normalizedEndpoint: String = "",
    val detectedEpgUrl: String = "",
    val sampleEntryCount: Int = 0,
    val statusMessage: String = "",
    val errorCode: String? = null
)

/**
 * Concrete playback target returned by an [IptvSourceAdapter] for ExoPlayer/Media3 consumption.
 */
data class ResolvedPlaybackTarget(
    val streamUrl: String,
    val httpHeaders: Map<String, String> = emptyMap(),
    val isLive: Boolean
)

/**
 * Unified abstraction seam separating playlist format concerns (Xtream Codes vs. M3U URL / Local File)
 * from UI, sync scheduling, and Media3 playback.
 */
interface IptvSourceAdapter {
    val supportedTypes: Set<IptvSourceType>

    fun capabilities(playlist: PlaylistEntity): IptvCapabilities

    suspend fun validateSource(playlist: PlaylistEntity): SourceValidationResult

    fun resolvePlaybackTarget(
        stream: StreamEntity,
        playlist: PlaylistEntity,
        catchupStartEpoch: Long? = null,
        catchupDurationMin: Int? = null
    ): ResolvedPlaybackTarget
}

/**
 * Pure policy and serialization helpers shared across Xtream and M3U adapters.
 */
object IptvSourcePolicy {

    fun isM3uPlaylist(playlist: PlaylistEntity): Boolean =
        IptvSourceType.fromWireValue(playlist.sourceType).isM3u

    fun parseHttpHeadersJson(rawJson: String): Map<String, String> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("{")) return emptyMap()
        return try {
            val json = JSONObject(trimmed)
            val result = LinkedHashMap<String, String>()
            val keys = json.keys()
            while (keys.hasNext()) {
                val key = keys.next()?.trim().orEmpty()
                if (key.isNotEmpty() && !json.isNull(key)) {
                    result[key] = json.optString(key, "")
                }
            }
            result
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    fun encodeHttpHeadersJson(headers: Map<String, String>): String {
        val cleaned = headers.entries
            .mapNotNull { (k, v) ->
                val trimmedKey = k.trim()
                if (trimmedKey.isEmpty()) null else trimmedKey to v
            }
            .sortedBy { it.first }
        if (cleaned.isEmpty()) return ""
        val json = JSONObject()
        cleaned.forEach { (key, value) ->
            json.put(key, value)
        }
        return json.toString()
    }
}
