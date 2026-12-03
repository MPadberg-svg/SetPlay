package com.example.player.core

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.example.data.model.PlaylistEntity
import com.example.data.model.StreamEntity
import com.example.data.remote.XtreamClient
import com.example.ui.player.BufferProfile
import com.example.util.StreamMetadataParser

/**
 * Single source of truth for constructing Xtream stream/catchup URLs and Media3 [MediaItem]s
 * (including `MediaMetadata` for `MediaSession` notifications and HLS/TS `LiveConfiguration`).
 */
object StreamUrlBuilder {

    data class BuiltMediaRequest(
        val url: String,
        val mediaItem: MediaItem,
        val isLive: Boolean
    )

    fun buildStreamUrl(
        stream: StreamEntity,
        playlist: PlaylistEntity,
        catchupStartEpoch: Long? = null,
        catchupDurationMin: Int? = null
    ): String {
        return if (catchupStartEpoch != null && catchupDurationMin != null) {
            XtreamClient.buildCatchupUrl(
                serverUrl = playlist.serverUrl,
                username = playlist.username,
                password = playlist.password,
                streamId = stream.streamId,
                startEpochSeconds = catchupStartEpoch,
                durationMinutes = catchupDurationMin
            )
        } else {
            XtreamClient.buildStreamUrl(
                serverUrl = playlist.serverUrl,
                username = playlist.username,
                password = playlist.password,
                streamType = stream.streamType,
                streamId = stream.streamId,
                containerExtension = stream.containerExtension
            )
        }
    }

    fun targetLiveOffsetMs(bufferProfile: BufferProfile): Long = when (bufferProfile) {
        BufferProfile.FAST_ZAP -> 1_500L
        BufferProfile.BALANCED -> 5_000L
        BufferProfile.STABLE_4K -> 15_000L
    }

    fun buildMediaItem(
        stream: StreamEntity,
        playlist: PlaylistEntity,
        bufferProfile: BufferProfile = BufferProfile.BALANCED,
        catchupStartEpoch: Long? = null,
        catchupDurationMin: Int? = null
    ): BuiltMediaRequest {
        val streamUrl = buildStreamUrl(
            stream = stream,
            playlist = playlist,
            catchupStartEpoch = catchupStartEpoch,
            catchupDurationMin = catchupDurationMin
        )
        val isLiveStream = stream.streamType.equals("live", ignoreCase = true) && catchupStartEpoch == null
        val displayTitle = StreamMetadataParser.cleanDisplayTitle(stream.name).ifBlank { stream.name }

        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(displayTitle)
            .setDisplayTitle(displayTitle)
        if (stream.streamIcon.isNotBlank()) {
            runCatching { Uri.parse(stream.streamIcon) }
                .getOrNull()
                ?.let { metadataBuilder.setArtworkUri(it) }
        }

        val mediaItemBuilder = MediaItem.Builder()
            .setUri(Uri.parse(streamUrl))
            .setMediaId("${stream.id}_${stream.streamId}")
            .setMediaMetadata(metadataBuilder.build())

        if (isLiveStream) {
            mediaItemBuilder.setLiveConfiguration(
                MediaItem.LiveConfiguration.Builder()
                    .setTargetOffsetMs(targetLiveOffsetMs(bufferProfile))
                    .setMinPlaybackSpeed(0.97f)
                    .setMaxPlaybackSpeed(1.03f)
                    .build()
            )
        }

        return BuiltMediaRequest(
            url = streamUrl,
            mediaItem = mediaItemBuilder.build(),
            isLive = isLiveStream
        )
    }
}
