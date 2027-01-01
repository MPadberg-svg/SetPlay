package com.example.data.sync

import android.content.Context
import com.example.data.local.StreamVaultDatabase
import com.example.data.model.FavoriteTeamEntity
import com.example.data.model.PlaybackProgressEntity
import com.example.data.model.PlaylistEntity
import com.example.data.repository.IptvRepository
import com.example.data.source.IptvSourceType
import com.example.player.core.PlayerTrackManager
import com.example.ui.player.PlayerViewModel
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import kotlinx.coroutines.flow.first
import okio.Buffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class VaultRestoreMode {
    MERGE,
    REPLACE
}

data class VaultBackupSummary(
    val sourcesCount: Int,
    val favoritesCount: Int,
    val watchProgressCount: Int,
    val favoriteTeamsCount: Int,
    val skippedLocalM3uCount: Int = 0
)

sealed class VaultBackupState {
    data object Idle : VaultBackupState()
    data class Busy(val label: String) : VaultBackupState()
    data class Success(val message: String, val summary: VaultBackupSummary) : VaultBackupState()
    data class Error(val message: String) : VaultBackupState()
}

/**
 * Serializes and restores the user's portable SetPlay vault (XTREAM & M3U_URL sources,
 * favorites, VOD watch progress, KickOff followed clubs, country zone, and subtitle preferences)
 * to/from a plaintext JSON document meant to be wrapped by [VaultBackupCrypto].
 */
object VaultBackupManager {
    const val PAYLOAD_SCHEMA_VERSION: Int = 1
    const val MAX_BACKUP_FILE_BYTES: Int = 10 * 1024 * 1024
    private const val FAVORITE_RESTORE_CHUNK_SIZE = 500

    fun defaultBackupFileName(nowMs: Long = System.currentTimeMillis()): String {
        val formatter = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US)
        return "setplay_vault_${formatter.format(Date(nowMs))}.setplay"
    }

    internal fun playlistStableKey(
        serverUrl: String,
        username: String,
        sourceType: String
    ): String {
        val normalizedType = IptvSourceType.fromWireValue(sourceType).wireValue
        return "${serverUrl.trim().lowercase(Locale.ROOT)}|${username.trim().lowercase(Locale.ROOT)}|$normalizedType"
    }

    private data class BackupPlaylistRecord(
        val key: String,
        val name: String,
        val serverUrl: String,
        val username: String,
        val password: String,
        val sourceType: String,
        val epgUrl: String,
        val customUserAgent: String,
        val autoRefreshHours: Int,
        val isActive: Boolean
    )

    private data class BackupFavoritesBucket(
        val playlistKey: String,
        val liveIds: List<Long>,
        val movieIds: List<Long>,
        val seriesIds: List<Long>
    )

    private data class BackupWatchProgressItem(
        val playlistKey: String,
        val streamId: Long,
        val streamType: String,
        val lastPositionMs: Long,
        val durationMs: Long,
        val isCompleted: Boolean,
        val updatedAtMs: Long
    )

    private data class BackupPreferences(
        val countryZoneCode: String,
        val preferredSubtitleLang: String,
        val subtitleScaleFactor: Float
    )

    private data class ParsedBackupPayload(
        val schemaVersion: Int,
        val playlists: List<BackupPlaylistRecord>,
        val favorites: List<BackupFavoritesBucket>,
        val watchProgress: List<BackupWatchProgressItem>,
        val favoriteTeams: List<FavoriteTeamEntity>,
        val preferences: BackupPreferences
    )

    suspend fun buildPlaintextBackupJson(
        context: Context,
        db: StreamVaultDatabase,
        countryZoneCode: String
    ): Pair<String, VaultBackupSummary> {
        val allPlaylists = db.playlistDao().getAllPlaylists().first()
        val portablePlaylists = mutableListOf<PlaylistEntity>()
        var skippedLocalM3uCount = 0

        for (playlist in allPlaylists) {
            if (IptvSourceType.fromWireValue(playlist.sourceType) == IptvSourceType.M3U_LOCAL) {
                skippedLocalM3uCount++
            } else {
                portablePlaylists += playlist
            }
        }

        val playlistRecords = mutableListOf<BackupPlaylistRecord>()
        val favoriteBuckets = mutableListOf<BackupFavoritesBucket>()
        val watchItems = mutableListOf<BackupWatchProgressItem>()
        var totalFavorites = 0

        val streamDao = db.streamDao()
        val progressDao = db.playbackProgressDao()

        for (playlist in portablePlaylists) {
            val normalizedType = IptvSourceType.fromWireValue(playlist.sourceType).wireValue
            val key = playlistStableKey(playlist.serverUrl, playlist.username, normalizedType)
            playlistRecords += BackupPlaylistRecord(
                key = key,
                name = playlist.name,
                serverUrl = playlist.serverUrl,
                username = playlist.username,
                password = playlist.password,
                sourceType = normalizedType,
                epgUrl = playlist.epgUrl,
                customUserAgent = playlist.customUserAgent,
                autoRefreshHours = playlist.autoRefreshHours,
                isActive = playlist.isActive
            )

            val liveFavs = streamDao.getFavoriteProviderIds(playlist.id, "live")
            val movieFavs = streamDao.getFavoriteProviderIds(playlist.id, "movie")
            val seriesFavs = streamDao.getFavoriteProviderIds(playlist.id, "series")
            totalFavorites += liveFavs.size + movieFavs.size + seriesFavs.size
            if (liveFavs.isNotEmpty() || movieFavs.isNotEmpty() || seriesFavs.isNotEmpty()) {
                favoriteBuckets += BackupFavoritesBucket(
                    playlistKey = key,
                    liveIds = liveFavs,
                    movieIds = movieFavs,
                    seriesIds = seriesFavs
                )
            }

            // Merge PlaybackProgressEntity + StreamDao saved positions by (streamType, streamId)
            val mergedProgress = linkedMapOf<String, BackupWatchProgressItem>()
            for (entity in progressDao.getByPlaylist(playlist.id)) {
                if (entity.positionMs <= 0L) continue
                val mapKey = "${entity.streamType}:${entity.streamId}"
                val completed = entity.durationMs > 0L &&
                    entity.positionMs >= (entity.durationMs * 0.90).toLong()
                mergedProgress[mapKey] = BackupWatchProgressItem(
                    playlistKey = key,
                    streamId = entity.streamId,
                    streamType = entity.streamType,
                    lastPositionMs = entity.positionMs,
                    durationMs = entity.durationMs,
                    isCompleted = completed,
                    updatedAtMs = entity.updatedAtMs
                )
            }

            for (streamType in listOf("movie", "series")) {
                val snapshots = streamDao.getSavedStreamPositions(playlist.id, streamType)
                for (snap in snapshots) {
                    if (snap.lastPositionMs <= 0L) continue
                    val mapKey = "$streamType:${snap.streamId}"
                    val existing = mergedProgress[mapKey]
                    if (existing == null || snap.watchHistoryTimestamp > existing.updatedAtMs) {
                        mergedProgress[mapKey] = BackupWatchProgressItem(
                            playlistKey = key,
                            streamId = snap.streamId,
                            streamType = streamType,
                            lastPositionMs = snap.lastPositionMs,
                            durationMs = existing?.durationMs ?: 0L,
                            isCompleted = existing?.isCompleted ?: false,
                            updatedAtMs = snap.watchHistoryTimestamp
                        )
                    }
                }
            }
            watchItems += mergedProgress.values
        }

        val favoriteTeams = db.favoriteTeamDao().getAllFavoriteTeamsOnce()

        val subtitlePrefs = context.getSharedPreferences(
            PlayerViewModel.SUBTITLE_PREFS_NAME,
            Context.MODE_PRIVATE
        )
        val preferredSubtitleLang = subtitlePrefs
            .getString(PlayerViewModel.KEY_LAST_SUBTITLE_LANG, "")
            .orEmpty()

        val playerPrefs = context.getSharedPreferences(
            PlayerViewModel.PLAYER_PREFS_NAME,
            Context.MODE_PRIVATE
        )
        val subtitleScaleFactor = playerPrefs.getFloat(
            PlayerTrackManager.KEY_SUBTITLE_SCALE_FACTOR,
            1.0f
        )

        val buffer = Buffer()
        JsonWriter.of(buffer).use { writer ->
            writer.beginObject()
            writer.name("schemaVersion").value(PAYLOAD_SCHEMA_VERSION.toLong())

            writer.name("playlists").beginArray()
            for (p in playlistRecords) {
                writer.beginObject()
                writer.name("key").value(p.key)
                writer.name("name").value(p.name)
                writer.name("serverUrl").value(p.serverUrl)
                writer.name("username").value(p.username)
                writer.name("password").value(p.password)
                writer.name("sourceType").value(p.sourceType)
                writer.name("epgUrl").value(p.epgUrl)
                writer.name("customUserAgent").value(p.customUserAgent)
                writer.name("autoRefreshHours").value(p.autoRefreshHours.toLong())
                writer.name("isActive").value(p.isActive)
                writer.endObject()
            }
            writer.endArray()

            writer.name("favorites").beginArray()
            for (bucket in favoriteBuckets) {
                writer.beginObject()
                writer.name("playlistKey").value(bucket.playlistKey)
                writeLongArray(writer, "live", bucket.liveIds)
                writeLongArray(writer, "movie", bucket.movieIds)
                writeLongArray(writer, "series", bucket.seriesIds)
                writer.endObject()
            }
            writer.endArray()

            writer.name("watchProgress").beginArray()
            for (item in watchItems) {
                writer.beginObject()
                writer.name("playlistKey").value(item.playlistKey)
                writer.name("streamId").value(item.streamId)
                writer.name("streamType").value(item.streamType)
                writer.name("lastPositionMs").value(item.lastPositionMs)
                writer.name("durationMs").value(item.durationMs)
                writer.name("isCompleted").value(item.isCompleted)
                writer.name("updatedAtMs").value(item.updatedAtMs)
                writer.endObject()
            }
            writer.endArray()

            writer.name("favoriteTeams").beginArray()
            for (team in favoriteTeams) {
                writer.beginObject()
                writer.name("teamId").value(team.teamId)
                writer.name("teamName").value(team.teamName)
                writer.name("shortName").value(team.shortName)
                writer.name("badgeUrl").value(team.badgeUrl)
                writer.name("country").value(team.country)
                writer.name("primaryLeague").value(team.primaryLeague)
                writer.name("addedTimestamp").value(team.addedTimestamp)
                writer.endObject()
            }
            writer.endArray()

            writer.name("preferences").beginObject()
            writer.name("countryZoneCode").value(countryZoneCode)
            writer.name("preferredSubtitleLang").value(preferredSubtitleLang)
            writer.name("subtitleScaleFactor").value(subtitleScaleFactor.toDouble())
            writer.endObject()

            writer.endObject()
        }

        val summary = VaultBackupSummary(
            sourcesCount = playlistRecords.size,
            favoritesCount = totalFavorites,
            watchProgressCount = watchItems.size,
            favoriteTeamsCount = favoriteTeams.size,
            skippedLocalM3uCount = skippedLocalM3uCount
        )
        return buffer.readUtf8() to summary
    }

    suspend fun restoreFromPlaintextBackupJson(
        context: Context,
        db: StreamVaultDatabase,
        repository: IptvRepository,
        plaintextJson: String,
        mode: VaultRestoreMode = VaultRestoreMode.MERGE,
        onCountryZoneRestored: (String) -> Unit
    ): VaultBackupSummary {
        val payload = parsePayload(plaintextJson)

        if (mode == VaultRestoreMode.REPLACE) {
            val existingTeams = db.favoriteTeamDao().getAllFavoriteTeamsOnce()
            for (team in existingTeams) {
                db.favoriteTeamDao().removeFavoriteTeam(team.teamId)
            }
            val existingPlaylists = db.playlistDao().getAllPlaylists().first()
            for (playlist in existingPlaylists) {
                if (IptvSourceType.fromWireValue(playlist.sourceType) != IptvSourceType.M3U_LOCAL) {
                    repository.deletePlaylist(playlist.id)
                }
            }
        }

        val currentPlaylists = db.playlistDao().getAllPlaylists().first()
        val existingByKey = currentPlaylists.associateBy {
            playlistStableKey(it.serverUrl, it.username, it.sourceType)
        }
        val hadActivePlaylist = currentPlaylists.any { it.isActive }

        val restoredPlaylistIdsByKey = mutableMapOf<String, Long>()
        var preferredActivePlaylistId: Long? = null
        var firstRestoredPlaylistId: Long? = null
        var restoredSourcesCount = 0

        for (record in payload.playlists) {
            val sourceType = IptvSourceType.fromWireValue(record.sourceType)
            if (sourceType == IptvSourceType.M3U_LOCAL) continue
            if (record.serverUrl.isBlank()) continue

            val stableKey = record.key.ifBlank {
                playlistStableKey(record.serverUrl, record.username, sourceType.wireValue)
            }
            val existing = existingByKey[stableKey]
            val targetId = if (existing != null) {
                val updated = existing.copy(
                    name = record.name.ifBlank { existing.name },
                    serverUrl = record.serverUrl.trim(),
                    username = record.username.trim(),
                    password = record.password,
                    sourceType = sourceType.wireValue,
                    epgUrl = record.epgUrl.trim().ifBlank { existing.epgUrl },
                    customUserAgent = record.customUserAgent.trim().ifBlank { existing.customUserAgent },
                    autoRefreshHours = record.autoRefreshHours.coerceIn(1, 168)
                )
                repository.addOrUpdatePlaylist(updated)
                existing.id
            } else {
                val inserted = PlaylistEntity(
                    name = record.name.ifBlank { "Restored Source" },
                    serverUrl = record.serverUrl.trim(),
                    username = record.username.trim(),
                    password = record.password,
                    isActive = false,
                    sourceType = sourceType.wireValue,
                    epgUrl = record.epgUrl.trim(),
                    customUserAgent = record.customUserAgent.trim(),
                    autoRefreshHours = record.autoRefreshHours.coerceIn(1, 168)
                )
                repository.addOrUpdatePlaylist(inserted)
            }

            restoredPlaylistIdsByKey[stableKey] = targetId
            if (firstRestoredPlaylistId == null) {
                firstRestoredPlaylistId = targetId
            }
            if (record.isActive && preferredActivePlaylistId == null) {
                preferredActivePlaylistId = targetId
            }
            restoredSourcesCount++
        }

        val activeToSelect = when {
            mode == VaultRestoreMode.REPLACE -> preferredActivePlaylistId ?: firstRestoredPlaylistId
            !hadActivePlaylist -> preferredActivePlaylistId ?: firstRestoredPlaylistId
            else -> null
        }
        if (activeToSelect != null) {
            db.playlistDao().setActivePlaylist(activeToSelect)
        }

        // Restore favorites per playlist
        val streamDao = db.streamDao()
        var restoredFavoritesCount = 0
        for (bucket in payload.favorites) {
            val playlistId = restoredPlaylistIdsByKey[bucket.playlistKey] ?: continue
            restoredFavoritesCount += restoreFavoriteBucket(streamDao, playlistId, "live", bucket.liveIds)
            restoredFavoritesCount += restoreFavoriteBucket(streamDao, playlistId, "movie", bucket.movieIds)
            restoredFavoritesCount += restoreFavoriteBucket(streamDao, playlistId, "series", bucket.seriesIds)
        }

        // Restore VOD watch progress
        val progressDao = db.playbackProgressDao()
        var restoredWatchProgressCount = 0
        val nowMs = System.currentTimeMillis()
        for (item in payload.watchProgress) {
            if (item.lastPositionMs <= 0L) continue
            val playlistId = restoredPlaylistIdsByKey[item.playlistKey] ?: continue
            val timestamp = item.updatedAtMs.takeIf { it > 0L } ?: nowMs
            val streamType = item.streamType.ifBlank { "movie" }
            progressDao.upsert(
                PlaybackProgressEntity(
                    progressKey = "$playlistId:$streamType:${item.streamId}",
                    playlistId = playlistId,
                    streamId = item.streamId,
                    streamType = streamType,
                    positionMs = item.lastPositionMs,
                    durationMs = item.durationMs.coerceAtLeast(0L),
                    updatedAtMs = timestamp
                )
            )
            streamDao.restoreStreamPosition(
                playlistId = playlistId,
                type = streamType,
                streamId = item.streamId,
                lastPositionMs = item.lastPositionMs,
                watchHistoryTimestamp = timestamp
            )
            restoredWatchProgressCount++
        }

        // Restore KickOff favorite teams
        val validTeams = payload.favoriteTeams.filter { it.teamId.isNotBlank() && it.teamName.isNotBlank() }
        if (validTeams.isNotEmpty()) {
            db.favoriteTeamDao().insertFavoriteTeams(validTeams)
        }

        // Restore user preferences
        val prefs = payload.preferences
        if (prefs.countryZoneCode.isNotBlank()) {
            onCountryZoneRestored(prefs.countryZoneCode.trim())
        }
        if (prefs.preferredSubtitleLang.isNotBlank()) {
            context.getSharedPreferences(
                PlayerViewModel.SUBTITLE_PREFS_NAME,
                Context.MODE_PRIVATE
            ).edit()
                .putString(PlayerViewModel.KEY_LAST_SUBTITLE_LANG, prefs.preferredSubtitleLang.trim())
                .apply()
        }
        if (prefs.subtitleScaleFactor in 0.5f..2.5f) {
            context.getSharedPreferences(
                PlayerViewModel.PLAYER_PREFS_NAME,
                Context.MODE_PRIVATE
            ).edit()
                .putFloat(PlayerTrackManager.KEY_SUBTITLE_SCALE_FACTOR, prefs.subtitleScaleFactor)
                .apply()
        }

        return VaultBackupSummary(
            sourcesCount = restoredSourcesCount,
            favoritesCount = restoredFavoritesCount,
            watchProgressCount = restoredWatchProgressCount,
            favoriteTeamsCount = validTeams.size,
            skippedLocalM3uCount = 0
        )
    }

    private suspend fun restoreFavoriteBucket(
        streamDao: com.example.data.local.StreamDao,
        playlistId: Long,
        streamType: String,
        ids: List<Long>
    ): Int {
        if (ids.isEmpty()) return 0
        val distinctIds = ids.distinct()
        for (chunk in distinctIds.chunked(FAVORITE_RESTORE_CHUNK_SIZE)) {
            streamDao.restoreFavorites(playlistId, streamType, chunk)
        }
        return distinctIds.size
    }

    private fun writeLongArray(writer: JsonWriter, name: String, values: List<Long>) {
        writer.name(name).beginArray()
        for (value in values) {
            writer.value(value)
        }
        writer.endArray()
    }

    private fun parsePayload(plaintextJson: String): ParsedBackupPayload {
        var schemaVersion = PAYLOAD_SCHEMA_VERSION
        val playlists = mutableListOf<BackupPlaylistRecord>()
        val favorites = mutableListOf<BackupFavoritesBucket>()
        val watchProgress = mutableListOf<BackupWatchProgressItem>()
        val favoriteTeams = mutableListOf<FavoriteTeamEntity>()
        var preferences = BackupPreferences("", "", 1.0f)

        val buffer = Buffer().writeUtf8(plaintextJson)
        JsonReader.of(buffer).use { reader ->
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "schemaVersion" -> schemaVersion = reader.nextInt()
                    "playlists" -> {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            playlists += readPlaylist(reader)
                        }
                        reader.endArray()
                    }
                    "favorites" -> {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            favorites += readFavoritesBucket(reader)
                        }
                        reader.endArray()
                    }
                    "watchProgress" -> {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            watchProgress += readWatchProgressItem(reader)
                        }
                        reader.endArray()
                    }
                    "favoriteTeams" -> {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            favoriteTeams += readFavoriteTeam(reader)
                        }
                        reader.endArray()
                    }
                    "preferences" -> preferences = readPreferences(reader)
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
        }

        return ParsedBackupPayload(
            schemaVersion = schemaVersion,
            playlists = playlists,
            favorites = favorites,
            watchProgress = watchProgress,
            favoriteTeams = favoriteTeams,
            preferences = preferences
        )
    }

    private fun readPlaylist(reader: JsonReader): BackupPlaylistRecord {
        var key = ""
        var name = ""
        var serverUrl = ""
        var username = ""
        var password = ""
        var sourceType = IptvSourceType.XTREAM.wireValue
        var epgUrl = ""
        var customUserAgent = ""
        var autoRefreshHours = 24
        var isActive = false

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "key" -> key = reader.nextString()
                "name" -> name = reader.nextString()
                "serverUrl" -> serverUrl = reader.nextString()
                "username" -> username = reader.nextString()
                "password" -> password = reader.nextString()
                "sourceType" -> sourceType = reader.nextString()
                "epgUrl" -> epgUrl = reader.nextString()
                "customUserAgent" -> customUserAgent = reader.nextString()
                "autoRefreshHours" -> autoRefreshHours = reader.nextInt()
                "isActive" -> isActive = reader.nextBoolean()
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return BackupPlaylistRecord(
            key = key,
            name = name,
            serverUrl = serverUrl,
            username = username,
            password = password,
            sourceType = sourceType,
            epgUrl = epgUrl,
            customUserAgent = customUserAgent,
            autoRefreshHours = autoRefreshHours,
            isActive = isActive
        )
    }

    private fun readFavoritesBucket(reader: JsonReader): BackupFavoritesBucket {
        var playlistKey = ""
        val liveIds = mutableListOf<Long>()
        val movieIds = mutableListOf<Long>()
        val seriesIds = mutableListOf<Long>()

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "playlistKey" -> playlistKey = reader.nextString()
                "live" -> readLongArrayInto(reader, liveIds)
                "movie" -> readLongArrayInto(reader, movieIds)
                "series" -> readLongArrayInto(reader, seriesIds)
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return BackupFavoritesBucket(playlistKey, liveIds, movieIds, seriesIds)
    }

    private fun readLongArrayInto(reader: JsonReader, target: MutableList<Long>) {
        reader.beginArray()
        while (reader.hasNext()) {
            target += reader.nextLong()
        }
        reader.endArray()
    }

    private fun readWatchProgressItem(reader: JsonReader): BackupWatchProgressItem {
        var playlistKey = ""
        var streamId = 0L
        var streamType = "movie"
        var lastPositionMs = 0L
        var durationMs = 0L
        var isCompleted = false
        var updatedAtMs = 0L

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "playlistKey" -> playlistKey = reader.nextString()
                "streamId" -> streamId = reader.nextLong()
                "streamType" -> streamType = reader.nextString()
                "lastPositionMs" -> lastPositionMs = reader.nextLong()
                "durationMs" -> durationMs = reader.nextLong()
                "isCompleted" -> isCompleted = reader.nextBoolean()
                "updatedAtMs" -> updatedAtMs = reader.nextLong()
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return BackupWatchProgressItem(
            playlistKey = playlistKey,
            streamId = streamId,
            streamType = streamType,
            lastPositionMs = lastPositionMs,
            durationMs = durationMs,
            isCompleted = isCompleted,
            updatedAtMs = updatedAtMs
        )
    }

    private fun readFavoriteTeam(reader: JsonReader): FavoriteTeamEntity {
        var teamId = ""
        var teamName = ""
        var shortName = ""
        var badgeUrl = ""
        var country = ""
        var primaryLeague = ""
        var addedTimestamp = System.currentTimeMillis()

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "teamId" -> teamId = reader.nextString()
                "teamName" -> teamName = reader.nextString()
                "shortName" -> shortName = reader.nextString()
                "badgeUrl" -> badgeUrl = reader.nextString()
                "country" -> country = reader.nextString()
                "primaryLeague" -> primaryLeague = reader.nextString()
                "addedTimestamp" -> addedTimestamp = reader.nextLong()
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return FavoriteTeamEntity(
            teamId = teamId,
            teamName = teamName,
            shortName = shortName,
            badgeUrl = badgeUrl,
            country = country,
            primaryLeague = primaryLeague,
            addedTimestamp = addedTimestamp
        )
    }

    private fun readPreferences(reader: JsonReader): BackupPreferences {
        var countryZoneCode = ""
        var preferredSubtitleLang = ""
        var subtitleScaleFactor = 1.0f

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "countryZoneCode" -> countryZoneCode = reader.nextString()
                "preferredSubtitleLang" -> preferredSubtitleLang = reader.nextString()
                "subtitleScaleFactor" -> subtitleScaleFactor = reader.nextDouble().toFloat()
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return BackupPreferences(
            countryZoneCode = countryZoneCode,
            preferredSubtitleLang = preferredSubtitleLang,
            subtitleScaleFactor = subtitleScaleFactor
        )
    }
}
