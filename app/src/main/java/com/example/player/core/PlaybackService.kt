package com.example.player.core

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition

/**
 * Media3 [MediaSessionService] wrapping [PlaybackEngine]'s single process-scoped `ExoPlayer`
 * (ADR-014, D2).
 *
 * Supplies lock-screen, notification, Bluetooth/headset media keys, and System PiP media session
 * controls without breaking synchronous `PlayerViewModel.player` access. On Android TV,
 * [stopServiceIfRunning] is called immediately on exit/back to uphold ADR-006 (zero background TV playback).
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        isServiceRunning = true
        val player = PlaybackEngine.getOrCreatePlayer(applicationContext)
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        mediaSession = MediaSession.Builder(this, player)
            .setId(SESSION_ID)
            .setSessionActivity(sessionActivityIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        val isTv = EditionResolver.resolveEdition(applicationContext) == SetPlayEdition.TV
        val shouldStop = isTv ||
            player == null ||
            !player.playWhenReady ||
            player.mediaItemCount == 0 ||
            player.playbackState == Player.STATE_ENDED
        if (shouldStop) {
            player?.stop()
            player?.clearMediaItems()
            stopSelf()
        }
    }

    override fun onDestroy() {
        isServiceRunning = false
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    companion object {
        private const val SESSION_ID = "setplay_media_session"

        @Volatile
        private var isServiceRunning: Boolean = false

        fun isRunning(): Boolean = isServiceRunning

        fun startForPlayback(context: Context) {
            runCatching {
                val appContext = context.applicationContext
                val intent = Intent(appContext, PlaybackService::class.java)
                appContext.startService(intent)
            }
        }

        fun stopServiceIfRunning(context: Context) {
            isServiceRunning = false
            runCatching {
                val appContext = context.applicationContext
                appContext.stopService(Intent(appContext, PlaybackService::class.java))
            }
        }
    }
}
