package com.example.player

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.example.MainActivity
import com.example.R
import com.example.SonaApplication
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    companion object {
        const val ACTION_CLOSE_PLAYER = "com.example.action.CLOSE_PLAYER"
        private const val NOTIFICATION_CHANNEL_ID = "sona_playback_channel"
        private const val IDLE_SHUTDOWN_MS = 5 * 60 * 1000L
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var closeCommand: SessionCommand
    private lateinit var closeButton: CommandButton
    private var idleShutdownJob: Job? = null

    override fun onCreate() {
        super.onCreate()

        val app = application as SonaApplication
        val equalizerController = app.equalizerController

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this, extractorsFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                equalizerController.onAudioSessionIdChanged(audioSessionId)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    idleShutdownJob?.cancel()
                } else {
                    scheduleIdleShutdown()
                }
            }
        })

        closeCommand = SessionCommand(ACTION_CLOSE_PLAYER, Bundle.EMPTY)
        closeButton = CommandButton.Builder(CommandButton.ICON_UNDEFINED)
            .setSessionCommand(closeCommand)
            .setCustomIconResId(R.drawable.ic_close_notification)
            .setDisplayName(getString(R.string.close_player))
            .build()

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession.Builder(this, player)
            .setCallback(SonaSessionCallback())
            .setSessionActivity(sessionActivity)
            .setBitmapLoader(LocalArtworkBitmapLoader(this))
            .build()
            .also { session ->
                session.setCustomLayout(listOf(closeButton))
            }

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(NOTIFICATION_CHANNEL_ID)
            .setChannelName(R.string.playback_notification_channel_name)
            .build()
            .apply {
                setSmallIcon(R.drawable.ic_soniq_notification)
            }
        setMediaNotificationProvider(notificationProvider)

        equalizerController.onAudioSessionIdChanged(player.audioSessionId)

        serviceScope.launch {
            app.settingsRepository.settingsFlow.collectLatest { settings ->
                equalizerController.applySettings(settings)
            }
        }
    }

    private fun scheduleIdleShutdown() {
        idleShutdownJob?.cancel()
        idleShutdownJob = serviceScope.launch {
            delay(IDLE_SHUTDOWN_MS)
            if (!player.isPlaying) {
                closePlayerAndService()
            }
        }
    }

    private inner class SonaSessionCallback : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                .buildUpon()
                .add(closeCommand)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == ACTION_CLOSE_PLAYER) {
                closePlayerAndService()
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }
    }

    private fun clearAllNotifications() {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        runCatching {
            val nm = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancelAll()
        }
    }

    private fun closePlayerAndService() {
        idleShutdownJob?.cancel()
        player.playWhenReady = false
        player.stop()
        player.clearMediaItems()
        clearAllNotifications()
        stopSelf()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val currentPlayer = mediaSession?.player
        if (currentPlayer == null || !currentPlayer.isPlaying || currentPlayer.mediaItemCount == 0) {
            closePlayerAndService()
        }
    }

    override fun onDestroy() {
        idleShutdownJob?.cancel()
        serviceScope.cancel()
        clearAllNotifications()
        (application as? SonaApplication)?.equalizerController?.release()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
