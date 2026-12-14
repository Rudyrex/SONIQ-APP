package com.example.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.SonaApplication
import com.example.data.media.AudioScannerRepository
import com.example.data.media.PlaylistModel
import com.example.data.media.PlaylistRepository
import com.example.data.preferences.SettingsRepository
import com.example.model.AccentPalette
import com.example.model.AudioTrack
import com.example.model.EqualizerHardwareInfo
import com.example.model.EqualizerMode
import com.example.model.EqualizerPreset
import com.example.model.SortDirection
import com.example.model.TrackSortField
import com.example.model.UserSettings
import com.example.player.AudioEqualizerController
import com.example.player.PlaybackUiState
import com.example.player.PlayerControllerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface LibraryUiState {
    data object PermissionRequired : LibraryUiState
    data object Loading : LibraryUiState
    data class Loaded(val tracks: List<AudioTrack>) : LibraryUiState
}

class SonaViewModel(
    private val scannerRepository: AudioScannerRepository,
    private val playlistRepository: PlaylistRepository,
    private val settingsRepository: SettingsRepository,
    private val playerController: PlayerControllerManager,
    equalizerController: AudioEqualizerController
) : ViewModel() {

    private val _hasAudioPermission = MutableStateFlow(false)
    private val _isScanning = MutableStateFlow(false)
    private val _scannedTracks = MutableStateFlow<List<AudioTrack>>(emptyList())
    private val _pickedTracks = MutableStateFlow<List<AudioTrack>>(emptyList())
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val settings: StateFlow<UserSettings> = settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    init {
        viewModelScope.launch {
            settings.map { it.minDurationSec }
                .distinctUntilChanged()
                .collect {
                    if (_hasAudioPermission.value) {
                        refreshLibrary()
                    }
                }
        }
    }

    val allTracks: StateFlow<List<AudioTrack>> = combine(
        _scannedTracks,
        _pickedTracks,
        settings
    ) { scanned, picked, currentSettings ->
        val minMs = currentSettings.minDurationSec * 1000L
        val combined = (scanned + picked)
            .distinctBy { it.contentUri.toString() }
            .filter { it.durationMs > minMs }
        AudioScannerRepository.sortTracks(
            tracks = combined,
            field = currentSettings.sortField,
            direction = currentSettings.sortDirection
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val libraryState: StateFlow<LibraryUiState> = combine(
        _hasAudioPermission,
        _isScanning,
        allTracks,
        _searchQuery
    ) { hasPerm, scanning, tracks, query ->
        when {
            !hasPerm && tracks.isEmpty() -> LibraryUiState.PermissionRequired
            scanning && tracks.isEmpty() -> LibraryUiState.Loading
            else -> {
                val filtered = if (query.isBlank()) {
                    tracks
                } else {
                    val q = query.trim().lowercase()
                    tracks.filter { track ->
                        track.displayTitle.lowercase().contains(q) ||
                            track.displayFileName.lowercase().contains(q) ||
                            (track.displayArtist?.lowercase()?.contains(q) == true) ||
                            (track.album?.lowercase()?.contains(q) == true)
                    }
                }
                LibraryUiState.Loaded(filtered)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LibraryUiState.Loading)

    val playlists: StateFlow<List<PlaylistModel>> = playlistRepository.playlists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playbackState: StateFlow<PlaybackUiState> = playerController.playbackState

    val equalizerHardwareInfo: StateFlow<EqualizerHardwareInfo> = equalizerController.hardwareInfo

    fun observePlaylist(playlistId: Long): StateFlow<PlaylistModel?> {
        return playlistRepository.observePlaylist(playlistId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    }

    fun onPermissionStatusChanged(granted: Boolean) {
        val wasGranted = _hasAudioPermission.value
        _hasAudioPermission.value = granted
        if (granted && (!wasGranted || _scannedTracks.value.isEmpty())) {
            refreshLibrary()
        }
    }

    fun refreshLibrary() {
        if (!_hasAudioPermission.value) return
        viewModelScope.launch {
            _isScanning.value = true
            val minMs = settings.value.minDurationSec * 1000L
            _scannedTracks.value = scannerRepository.scanDeviceAudio(minDurationMs = minMs)
            _isScanning.value = false
        }
    }

    fun onPickedAudioFile(uri: Uri, onRejectedTooShort: () -> Unit) {
        viewModelScope.launch {
            val minMs = settings.value.minDurationSec * 1000L
            val track = scannerRepository.inspectPickedAudioUri(uri, minDurationMs = minMs)
            if (track == null) {
                onRejectedTooShort()
            } else {
                _pickedTracks.value = (_pickedTracks.value + track)
                    .distinctBy { it.contentUri.toString() }
                playTrack(track, allTracks.value.ifEmpty { listOf(track) })
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSortOption(field: TrackSortField, direction: SortDirection) {
        viewModelScope.launch {
            settingsRepository.setSortOption(field, direction)
        }
    }

    fun toggleSortDirection() {
        val current = settings.value
        val nextDir = if (current.sortDirection == SortDirection.ASCENDING) {
            SortDirection.DESCENDING
        } else {
            SortDirection.ASCENDING
        }
        setSortOption(current.sortField, nextDir)
    }

    fun playTrack(track: AudioTrack, queue: List<AudioTrack>) {
        val index = queue.indexOfFirst { it.contentUri == track.contentUri }.coerceAtLeast(0)
        playerController.playQueue(queue, index)
    }

    fun shuffleAndPlay(queue: List<AudioTrack>) {
        if (queue.isEmpty()) return
        val shuffled = queue.shuffled()
        playerController.playQueue(shuffled, 0)
    }

    fun togglePlayPause() = playerController.togglePlayPause()

    fun skipToNext() = playerController.skipToNext()

    fun skipToPrevious() = playerController.skipToPrevious()

    fun cycleOrderMode() = playerController.cycleOrderMode()

    fun seekTo(positionMs: Long) = playerController.seekTo(positionMs)

    fun closePlayer() = playerController.closePlayer()

    fun createPlaylist(name: String) {
        viewModelScope.launch {
            playlistRepository.createPlaylist(name)
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        viewModelScope.launch {
            playlistRepository.renamePlaylist(playlistId, newName)
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            playlistRepository.deletePlaylist(playlistId)
        }
    }

    fun addTrackToPlaylist(playlistId: Long, track: AudioTrack, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val added = playlistRepository.addTrackToPlaylist(playlistId, track)
            onResult(added)
        }
    }

    fun removeTrackFromPlaylist(entryId: Long) {
        viewModelScope.launch {
            playlistRepository.removeTrackFromPlaylist(entryId)
        }
    }

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setDarkTheme(enabled)
        }
    }

    fun setAccentPalette(palette: AccentPalette) {
        viewModelScope.launch {
            settingsRepository.setAccentPalette(palette)
        }
    }

    fun setEqualizerMode(mode: EqualizerMode) {
        viewModelScope.launch {
            settingsRepository.setEqualizerMode(mode)
        }
    }

    fun selectEqualizerPreset(preset: EqualizerPreset) {
        viewModelScope.launch {
            settingsRepository.setEqualizerPreset(preset)
        }
    }

    fun updateEqualizerBand(bandIndex: Int, levelMb: Int) {
        val currentSettings = settings.value
        val bandCount = equalizerHardwareInfo.value.bands.size.coerceAtLeast(5)
        val baseLevels = if (currentSettings.selectedPreset == EqualizerPreset.CUSTOM) {
            currentSettings.customBandLevelsMb
        } else {
            currentSettings.selectedPreset.bandOffsetsMb
        }
        val mutable = MutableList(bandCount) { idx -> baseLevels.getOrElse(idx) { 0 } }
        if (bandIndex in mutable.indices) {
            mutable[bandIndex] = levelMb
        }
        viewModelScope.launch {
            settingsRepository.setCustomBandLevels(mutable)
        }
    }

    fun resetEqualizer() {
        viewModelScope.launch {
            settingsRepository.setEqualizerPreset(EqualizerPreset.FLAT)
        }
    }

    fun setCrossfadeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setCrossfadeEnabled(enabled)
        }
    }

    fun setCrossfadeDurationSec(seconds: Int) {
        viewModelScope.launch {
            settingsRepository.setCrossfadeDurationSec(seconds)
        }
    }

    fun setMinDurationSec(seconds: Int) {
        viewModelScope.launch {
            settingsRepository.setMinDurationSec(seconds)
        }
    }

    class Factory(private val app: SonaApplication) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SonaViewModel(
                scannerRepository = app.audioScannerRepository,
                playlistRepository = app.playlistRepository,
                settingsRepository = app.settingsRepository,
                playerController = app.playerControllerManager,
                equalizerController = app.equalizerController
            ) as T
        }
    }
}
