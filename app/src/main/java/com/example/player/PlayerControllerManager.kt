package com.example.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.example.model.AudioTrack
import com.example.model.PlaybackOrderMode
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackUiState(
    val currentTrack: AudioTrack? = null,
    val queue: List<AudioTrack> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val orderMode: PlaybackOrderMode = PlaybackOrderMode.NORMAL,
    val audioSessionId: Int = 0
)

class PlayerControllerManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var positionTickerJob: Job? = null

    private val _playbackState = MutableStateFlow(PlaybackUiState())
    val playbackState: StateFlow<PlaybackUiState> = _playbackState.asStateFlow()

    private var activeQueueTracks: List<AudioTrack> = emptyList()

    fun connect() {
        if (controllerFuture != null) return
        val sessionToken = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching {
                    val mc = future.get()
                    controller = mc
                    attachListener(mc)
                    syncFullState(mc)
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    private fun attachListener(mc: MediaController) {
        mc.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _playbackState.update { it.copy(isPlaying = isPlaying) }
                if (isPlaying) startTicker() else stopTicker()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                syncFullState(mc)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                syncFullState(mc)
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                syncOrderMode(mc)
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                syncOrderMode(mc)
            }

            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                syncFullState(mc)
            }
        })
        if (mc.isPlaying) startTicker()
    }

    private fun syncFullState(mc: MediaController) {
        val currentIdx = mc.currentMediaItemIndex
        val currentItem = mc.currentMediaItem
        val currentTrack = resolveTrackFromMediaItem(currentItem, currentIdx)
        val duration = mc.duration.takeIf { it > 0 } ?: currentTrack?.durationMs ?: 0L
        val pos = mc.currentPosition.coerceAtLeast(0L)

        _playbackState.update { state ->
            state.copy(
                currentTrack = currentTrack,
                queue = activeQueueTracks,
                currentIndex = currentIdx,
                isPlaying = mc.isPlaying,
                positionMs = pos,
                durationMs = duration,
                orderMode = resolveOrderMode(mc.shuffleModeEnabled, mc.repeatMode)
            )
        }
    }

    private fun syncOrderMode(mc: MediaController) {
        _playbackState.update {
            it.copy(orderMode = resolveOrderMode(mc.shuffleModeEnabled, mc.repeatMode))
        }
    }

    private fun resolveOrderMode(shuffle: Boolean, repeatMode: Int): PlaybackOrderMode {
        return when {
            repeatMode == Player.REPEAT_MODE_ONE -> PlaybackOrderMode.REPEAT_ONE
            shuffle -> PlaybackOrderMode.SHUFFLE
            else -> PlaybackOrderMode.NORMAL
        }
    }

    private fun resolveTrackFromMediaItem(item: MediaItem?, index: Int): AudioTrack? {
        if (item == null) return null
        val fromQueue = activeQueueTracks.getOrNull(index)?.takeIf {
            it.contentUri.toString() == item.mediaId || it.contentUri == item.localConfiguration?.uri
        } ?: activeQueueTracks.firstOrNull {
            it.contentUri.toString() == item.mediaId
        }
        if (fromQueue != null) return fromQueue

        val meta = item.mediaMetadata
        val uri = item.localConfiguration?.uri ?: Uri.parse(item.mediaId)
        val extraId = meta.extras?.getLong("track_id", -1L) ?: -1L
        val extraDuration = meta.extras?.getLong("duration_ms", 0L) ?: 0L
        val extraAlbumId = meta.extras?.getLong("album_id", -1L) ?: -1L
        val extraFileName = meta.extras?.getString("file_name") ?: ""
        return AudioTrack(
            id = extraId,
            title = meta.title?.toString(),
            artist = meta.artist?.toString(),
            album = meta.albumTitle?.toString(),
            durationMs = extraDuration,
            contentUri = uri,
            albumId = extraAlbumId,
            fileName = extraFileName
        )
    }

    fun playQueue(tracks: List<AudioTrack>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
        activeQueueTracks = tracks
        val mc = controller ?: run {
            connect()
            return
        }
        val mediaItems = tracks.map { it.toMediaItem() }
        mc.setMediaItems(mediaItems, safeIndex, 0L)
        mc.prepare()
        mc.play()
        syncFullState(mc)
    }

    fun togglePlayPause() {
        val mc = controller ?: return
        if (mc.isPlaying) {
            mc.pause()
        } else {
            if (mc.playbackState == Player.STATE_IDLE && mc.mediaItemCount > 0) {
                mc.prepare()
            }
            mc.play()
        }
    }

    fun skipToNext() {
        val mc = controller ?: return
        if (mc.hasNextMediaItem()) {
            mc.seekToNextMediaItem()
            mc.play()
        } else if (mc.mediaItemCount > 0) {
            mc.seekTo(0, 0L)
            mc.play()
        }
    }

    fun skipToPrevious() {
        val mc = controller ?: return
        if (mc.currentPosition > 3500L) {
            mc.seekTo(0L)
        } else if (mc.hasPreviousMediaItem()) {
            mc.seekToPreviousMediaItem()
            mc.play()
        } else if (mc.mediaItemCount > 0) {
            mc.seekTo(mc.mediaItemCount - 1, 0L)
            mc.play()
        }
    }

    fun cycleOrderMode() {
        val mc = controller ?: return
        val nextMode = _playbackState.value.orderMode.next()
        when (nextMode) {
            PlaybackOrderMode.NORMAL -> {
                mc.shuffleModeEnabled = false
                mc.repeatMode = Player.REPEAT_MODE_ALL
            }
            PlaybackOrderMode.SHUFFLE -> {
                mc.repeatMode = Player.REPEAT_MODE_ALL
                mc.shuffleModeEnabled = true
            }
            PlaybackOrderMode.REPEAT_ONE -> {
                mc.shuffleModeEnabled = false
                mc.repeatMode = Player.REPEAT_MODE_ONE
            }
        }
        _playbackState.update { it.copy(orderMode = nextMode) }
    }

    fun seekTo(positionMs: Long) {
        val mc = controller ?: return
        mc.seekTo(positionMs.coerceAtLeast(0L))
        _playbackState.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun closePlayer() {
        val mc = controller ?: return
        mc.sendCustomCommand(SessionCommand(PlaybackService.ACTION_CLOSE_PLAYER, Bundle.EMPTY), Bundle.EMPTY)
        activeQueueTracks = emptyList()
        _playbackState.update {
            PlaybackUiState(orderMode = it.orderMode)
        }
    }

    private fun startTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = scope.launch {
            while (isActive) {
                controller?.let { mc ->
                    val dur = mc.duration.takeIf { it > 0 } ?: _playbackState.value.durationMs
                    _playbackState.update {
                        it.copy(
                            positionMs = mc.currentPosition.coerceAtLeast(0L),
                            durationMs = dur
                        )
                    }
                }
                delay(400L)
            }
        }
    }

    private fun stopTicker() {
        positionTickerJob?.cancel()
    }

    private fun AudioTrack.toMediaItem(): MediaItem {
        val extras = Bundle().apply {
            putLong("track_id", id)
            putLong("duration_ms", durationMs)
            putLong("album_id", albumId)
            putString("file_name", fileName)
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(displayTitle)
            .setArtist(displayArtist)
            .setAlbumTitle(album)
            .setDurationMs(durationMs.takeIf { it > 0L })
            .setArtworkUri(contentUri)
            .setExtras(extras)
            .build()

        return MediaItem.Builder()
            .setMediaId(contentUri.toString())
            .setUri(contentUri)
            .setMediaMetadata(metadata)
            .build()
    }
}
