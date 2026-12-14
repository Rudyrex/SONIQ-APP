package com.example.player

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    companion object {
        const val ACTION_CLOSE_PLAYER = "com.example.action.CLOSE_PLAYER"
        const val ACTION_MIX_NEXT = "com.example.action.MIX_NEXT"
        const val ACTION_MIX_PREVIOUS = "com.example.action.MIX_PREVIOUS"
        private const val NOTIFICATION_CHANNEL_ID = "sona_playback_channel"
        private const val IDLE_SHUTDOWN_MS = 5 * 60 * 1000L
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSession: MediaSession? = null
    private lateinit var primaryPlayer: ExoPlayer
    private lateinit var outgoingPlayer: ExoPlayer

    private lateinit var closeCommand: SessionCommand
    private lateinit var mixNextCommand: SessionCommand
    private lateinit var mixPrevCommand: SessionCommand
    private lateinit var closeButton: CommandButton

    private var crossfadeEnabled = false
    private var crossfadeDurationMs = 4000L
    private var crossfadeMonitorJob: Job? = null
    private var activeMixJob: Job? = null
    private var idleShutdownJob: Job? = null
    private var isMixing = false

    override fun onCreate() {
        super.onCreate()

        val app = application as SonaApplication
        val equalizerController = app.equalizerController

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        // Enable constant bitrate seeking so VBR/headerless MP3 & AAC files report exact duration & seekbar in notification
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)

        primaryPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this, extractorsFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        outgoingPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this, extractorsFactory))
            .setAudioAttributes(audioAttributes, false)
            .build()

        primaryPlayer.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                equalizerController.onAudioSessionIdChanged(audioSessionId)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    idleShutdownJob?.cancel()
                    if (isMixing && !outgoingPlayer.isPlaying && outgoingPlayer.mediaItemCount > 0) {
                        outgoingPlayer.play()
                    }
                } else {
                    if (isMixing && outgoingPlayer.isPlaying) {
                        outgoingPlayer.pause()
                    }
                    scheduleIdleShutdown()
                }
            }
        })

        outgoingPlayer.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                equalizerController.onSecondaryAudioSessionIdChanged(audioSessionId)
            }
        })

        closeCommand = SessionCommand(ACTION_CLOSE_PLAYER, Bundle.EMPTY)
        mixNextCommand = SessionCommand(ACTION_MIX_NEXT, Bundle.EMPTY)
        mixPrevCommand = SessionCommand(ACTION_MIX_PREVIOUS, Bundle.EMPTY)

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

        mediaSession = MediaSession.Builder(this, primaryPlayer)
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
        setMediaNotificationProvider(notificationProvider)

        equalizerController.onAudioSessionIdChanged(primaryPlayer.audioSessionId)
        equalizerController.onSecondaryAudioSessionIdChanged(outgoingPlayer.audioSessionId)

        serviceScope.launch {
            app.settingsRepository.settingsFlow.collectLatest { settings ->
                equalizerController.applySettings(settings)
                crossfadeEnabled = settings.crossfadeEnabled
                crossfadeDurationMs = settings.crossfadeDurationSec * 1000L
                if (!crossfadeEnabled) {
                    cancelActiveMix()
                    crossfadeMonitorJob?.cancel()
                    primaryPlayer.volume = 1f
                } else {
                    startCrossfadeMonitor()
                }
            }
        }
    }

    private fun scheduleIdleShutdown() {
        idleShutdownJob?.cancel()
        idleShutdownJob = serviceScope.launch {
            delay(IDLE_SHUTDOWN_MS)
            if (!primaryPlayer.isPlaying) {
                closePlayerAndService()
            }
        }
    }

    private fun startCrossfadeMonitor() {
        crossfadeMonitorJob?.cancel()
        crossfadeMonitorJob = serviceScope.launch {
            while (isActive) {
                if (crossfadeEnabled && primaryPlayer.isPlaying && !isMixing) {
                    val duration = primaryPlayer.duration
                    val position = primaryPlayer.currentPosition
                    if (duration != C.TIME_UNSET &&
                        duration > crossfadeDurationMs * 2 &&
                        position >= 0L &&
                        primaryPlayer.hasNextMediaItem()
                    ) {
                        val remaining = duration - position
                        if (remaining in 150L..crossfadeDurationMs) {
                            performMixTransition(
                                targetIndex = primaryPlayer.nextMediaItemIndex,
                                mixDurationMs = remaining.coerceAtLeast(1500L)
                            )
                        }
                    }
                }
                delay(80L)
            }
        }
    }

    private fun performMixTransition(targetIndex: Int, mixDurationMs: Long) {
        if (targetIndex == C.INDEX_UNSET || targetIndex !in 0 until primaryPlayer.mediaItemCount) return
        val currentItem = primaryPlayer.currentMediaItem ?: return
        val currentPos = primaryPlayer.currentPosition.coerceAtLeast(0L)

        cancelActiveMix()
        isMixing = true

        // Hand off the outgoing track to outgoingPlayer so both tracks play & mix simultaneously
        outgoingPlayer.setMediaItem(currentItem, currentPos)
        outgoingPlayer.volume = primaryPlayer.volume
        outgoingPlayer.prepare()
        outgoingPlayer.play()

        // Immediately switch primaryPlayer (and notification/UI/EQ) to incoming track starting at 0 volume
        primaryPlayer.volume = 0f
        primaryPlayer.seekTo(targetIndex, 0L)
        primaryPlayer.play()

        activeMixJob = serviceScope.launch {
            val steps = 40
            val stepDelay = (mixDurationMs / steps).coerceAtLeast(25L)
            for (step in 1..steps) {
                if (!crossfadeEnabled) {
                    primaryPlayer.volume = 1f
                    stopOutgoingPlayer()
                    isMixing = false
                    return@launch
                }
                while (!primaryPlayer.isPlaying && isActive) {
                    delay(100L)
                }
                val t = step.toDouble() / steps.toDouble()
                // Equal-power DJ crossfade curve
                val outgoingVol = cos(t * PI / 2.0).toFloat().coerceIn(0f, 1f)
                val incomingVol = sin(t * PI / 2.0).toFloat().coerceIn(0f, 1f)
                outgoingPlayer.volume = outgoingVol
                primaryPlayer.volume = incomingVol
                delay(stepDelay)
            }
            primaryPlayer.volume = 1f
            stopOutgoingPlayer()
            isMixing = false
        }
    }

    private fun stopOutgoingPlayer() {
        runCatching {
            outgoingPlayer.stop()
            outgoingPlayer.clearMediaItems()
        }
    }

    private fun cancelActiveMix() {
        activeMixJob?.cancel()
        activeMixJob = null
        stopOutgoingPlayer()
        isMixing = false
    }

    private inner class SonaSessionCallback : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                .buildUpon()
                .add(closeCommand)
                .add(mixNextCommand)
                .add(mixPrevCommand)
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
            when (customCommand.customAction) {
                ACTION_CLOSE_PLAYER -> {
                    closePlayerAndService()
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                ACTION_MIX_NEXT -> {
                    val nextIdx = if (primaryPlayer.hasNextMediaItem()) {
                        primaryPlayer.nextMediaItemIndex
                    } else if (primaryPlayer.mediaItemCount > 0) {
                        0
                    } else {
                        C.INDEX_UNSET
                    }
                    if (nextIdx != C.INDEX_UNSET) {
                        if (crossfadeEnabled && primaryPlayer.isPlaying) {
                            performMixTransition(nextIdx, minOf(crossfadeDurationMs, 2200L))
                        } else {
                            cancelActiveMix()
                            primaryPlayer.volume = 1f
                            primaryPlayer.seekTo(nextIdx, 0L)
                            primaryPlayer.play()
                        }
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                ACTION_MIX_PREVIOUS -> {
                    val prevIdx = if (primaryPlayer.hasPreviousMediaItem()) {
                        primaryPlayer.previousMediaItemIndex
                    } else if (primaryPlayer.mediaItemCount > 0) {
                        primaryPlayer.mediaItemCount - 1
                    } else {
                        C.INDEX_UNSET
                    }
                    if (prevIdx != C.INDEX_UNSET) {
                        if (crossfadeEnabled && primaryPlayer.isPlaying) {
                            performMixTransition(prevIdx, minOf(crossfadeDurationMs, 2200L))
                        } else {
                            cancelActiveMix()
                            primaryPlayer.volume = 1f
                            primaryPlayer.seekTo(prevIdx, 0L)
                            primaryPlayer.play()
                        }
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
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
        crossfadeMonitorJob?.cancel()
        cancelActiveMix()
        primaryPlayer.playWhenReady = false
        primaryPlayer.stop()
        primaryPlayer.clearMediaItems()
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
        crossfadeMonitorJob?.cancel()
        cancelActiveMix()
        serviceScope.cancel()
        clearAllNotifications()
        (application as? SonaApplication)?.equalizerController?.release()
        outgoingPlayer.release()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
