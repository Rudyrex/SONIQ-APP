package com.example.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.SonaApplication
import com.example.data.local.CachedTrackDao
import com.example.data.local.CachedTrackEntity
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface LibraryUiState {
    data object CacheWarming : LibraryUiState
    data object PermissionRequired : LibraryUiState
    data object Loading : LibraryUiState
    data class Loaded(
        val tracks: List<AudioTrack>,
        val totalCount: Int,
        val sortField: TrackSortField,
        val sortDirection: SortDirection
    ) : LibraryUiState
}

class SonaViewModel(
    private val scannerRepository: AudioScannerRepository,
    private val cachedTrackDao: CachedTrackDao,
    private val playlistRepository: PlaylistRepository,
    private val settingsRepository: SettingsRepository,
    private val playerController: PlayerControllerManager,
    equalizerController: AudioEqualizerController
) : ViewModel() {

    private val _hasAudioPermission = MutableStateFlow(false)
    private val _isScanning = MutableStateFlow(false)
    private val _hasRunBackgroundScanThisSession = MutableStateFlow(false)
    private val _pickedTracks = MutableStateFlow<List<AudioTrack>>(emptyList())
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val settings: StateFlow<UserSettings> = settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    private val hasCompletedInitialScan: StateFlow<Boolean?> =
        settingsRepository.hasCompletedInitialScanFlow
            .map<Boolean, Boolean?> { it }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val cachedTracksState: StateFlow<List<AudioTrack>?> = cachedTrackDao.observeAll()
        .map<List<CachedTrackEntity>, List<AudioTrack>?> { entities ->
            entities
                .filter { entity ->
                    AudioScannerRepository.isSupportedAudioFormat(entity.fileName, null)
                }
                .map { it.toModel() }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private data class SortedTracksSnapshot(
        val tracks: List<AudioTrack>,
        val sortField: TrackSortField,
        val sortDirection: SortDirection
    )

    private val sortedTracksSnapshot: StateFlow<SortedTracksSnapshot> = combine(
        cachedTracksState,
        _pickedTracks,
        settings
    ) { cached, picked, currentSettings ->
        val minMs = currentSettings.minDurationSec * 1000L
        val combined = ((cached ?: emptyList()) + picked)
            .distinctBy { it.contentUri.toString() }
            .filter { it.durationMs > minMs }
        val sorted = AudioScannerRepository.sortTracks(
            tracks = combined,
            field = currentSettings.sortField,
            direction = currentSettings.sortDirection
        )
        SortedTracksSnapshot(
            tracks = sorted,
            sortField = currentSettings.sortField,
            sortDirection = currentSettings.sortDirection
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        SortedTracksSnapshot(emptyList(), TrackSortField.ALPHABETICAL, SortDirection.ASCENDING)
    )

    val allTracks: StateFlow<List<AudioTrack>> = sortedTracksSnapshot
        .map { it.tracks }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val scanStatusFlow = combine(
        _hasAudioPermission,
        _isScanning,
        hasCompletedInitialScan,
        cachedTracksState
    ) { hasPerm, scanning, initialScanDone, rawCached ->
        ScanStatusSnapshot(
            hasPermission = hasPerm,
            isScanning = scanning,
            initialScanDone = initialScanDone,
            rawCached = rawCached
        )
    }

    private data class ScanStatusSnapshot(
        val hasPermission: Boolean,
        val isScanning: Boolean,
        val initialScanDone: Boolean?,
        val rawCached: List<AudioTrack>?
    )

    val libraryState: StateFlow<LibraryUiState> = combine(
        scanStatusFlow,
        _pickedTracks,
        sortedTracksSnapshot,
        _searchQuery
    ) { status, picked, sortedSnapshot, query ->
        val rawCached = status.rawCached
        val initialScanDone = status.initialScanDone
        when {
            rawCached == null || initialScanDone == null ->
                LibraryUiState.CacheWarming
            !status.hasPermission && rawCached.isEmpty() && picked.isEmpty() ->
                LibraryUiState.PermissionRequired
            !initialScanDone && rawCached.isEmpty() && picked.isEmpty() && status.isScanning ->
                LibraryUiState.Loading
            else -> {
                val allSorted = sortedSnapshot.tracks
                val filtered = if (query.isBlank()) {
                    allSorted
                } else {
                    val q = query.trim().lowercase()
                    allSorted.filter { track ->
                        track.displayTitle.lowercase().contains(q) ||
                            track.displayFileName.lowercase().contains(q) ||
                            (track.displayArtist?.lowercase()?.contains(q) == true) ||
                            (track.album?.lowercase()?.contains(q) == true)
                    }
                }
                LibraryUiState.Loaded(
                    tracks = filtered,
                    totalCount = allSorted.size,
                    sortField = sortedSnapshot.sortField,
                    sortDirection = sortedSnapshot.sortDirection
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LibraryUiState.CacheWarming)

    val playlists: StateFlow<List<PlaylistModel>> = playlistRepository.playlists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playbackState: StateFlow<PlaybackUiState> = playerController.playbackState

    val equalizerHardwareInfo: StateFlow<EqualizerHardwareInfo> = equalizerController.hardwareInfo

    fun observePlaylist(playlistId: Long): StateFlow<PlaylistModel?> {
        return playlistRepository.observePlaylist(playlistId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    }

    fun onPermissionStatusChanged(granted: Boolean) {
        _hasAudioPermission.value = granted
        if (granted && !_hasRunBackgroundScanThisSession.value) {
            _hasRunBackgroundScanThisSession.value = true
            scanInBackground()
        }
    }

    fun scanInBackground() {
        if (!_hasAudioPermission.value || _isScanning.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isScanning.value = true
            try {
                val freshTracks = scannerRepository.scanDeviceAudio()
                val freshEntities = freshTracks.map { CachedTrackEntity.fromModel(it) }
                val currentEntities = cachedTracksState.value?.map { CachedTrackEntity.fromModel(it) }
                if (currentEntities == null || currentEntities.toSet() != freshEntities.toSet()) {
                    cachedTrackDao.replaceAll(freshEntities)
                }
                settingsRepository.markInitialScanCompleted()
            } finally {
                _isScanning.value = false
            }
        }
    }

    fun onPickedAudioFile(uri: Uri, onRejected: () -> Unit) {
        viewModelScope.launch {
            val minMs = settings.value.minDurationSec * 1000L
            val track = scannerRepository.inspectPickedAudioUri(uri, minDurationMs = minMs)
            if (track == null) {
                onRejected()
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

    fun playTrack(track: AudioTrack, queue: List<AudioTrack>) {
        val index = queue.indexOfFirst { it.contentUri == track.contentUri }.coerceAtLeast(0)
        playerController.playQueue(queue, index)
    }

    fun shuffleAndPlay(tracks: List<AudioTrack>) {
        if (tracks.isEmpty()) return
        val shuffled = tracks.shuffled()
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
                cachedTrackDao = app.database.cachedTrackDao(),
                playlistRepository = app.playlistRepository,
                settingsRepository = app.settingsRepository,
                playerController = app.playerControllerManager,
                equalizerController = app.equalizerController
            ) as T
        }
    }
}
