package com.example.data.media

import android.net.Uri
import com.example.data.local.PlaylistDao
import com.example.data.local.PlaylistEntity
import com.example.data.local.PlaylistTrackEntity
import com.example.data.local.PlaylistWithTracks
import com.example.model.AudioTrack
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class PlaylistModel(
    val id: Long,
    val name: String,
    val createdAt: Long,
    val tracks: List<PlaylistTrackItem>
)

data class PlaylistTrackItem(
    val entryId: Long,
    val track: AudioTrack
)

class PlaylistRepository(private val dao: PlaylistDao) {

    val playlists: Flow<List<PlaylistModel>> = dao.observePlaylistsWithTracks()
        .map { list -> list.map { it.toModel() } }

    fun observePlaylist(playlistId: Long): Flow<PlaylistModel?> {
        return dao.observePlaylistWithTracks(playlistId).map { it?.toModel() }
    }

    suspend fun createPlaylist(name: String): Long {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return -1L
        return dao.insertPlaylist(PlaylistEntity(name = trimmed))
    }

    suspend fun renamePlaylist(playlistId: Long, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isNotEmpty()) {
            dao.renamePlaylist(playlistId, trimmed)
        }
    }

    suspend fun deletePlaylist(playlistId: Long) {
        dao.deletePlaylist(playlistId)
    }

    suspend fun addTrackToPlaylist(playlistId: Long, track: AudioTrack): Boolean {
        val uriString = track.contentUri.toString()
        val exists = dao.countTrackInPlaylist(playlistId, uriString) > 0
        if (exists) return false
        val nextPos = dao.getNextPosition(playlistId)
        dao.insertPlaylistTrack(
            PlaylistTrackEntity(
                playlistId = playlistId,
                mediaId = track.id,
                title = track.title,
                artist = track.artist,
                album = track.album,
                durationMs = track.durationMs,
                contentUriString = uriString,
                albumId = track.albumId,
                position = nextPos
            )
        )
        return true
    }

    suspend fun removeTrackFromPlaylist(entryId: Long) {
        dao.removePlaylistTrack(entryId)
    }

    private fun PlaylistWithTracks.toModel(): PlaylistModel {
        val sortedTracks = tracks.sortedBy { it.position }.map { entry ->
            PlaylistTrackItem(
                entryId = entry.entryId,
                track = AudioTrack(
                    id = entry.mediaId,
                    title = entry.title,
                    artist = entry.artist,
                    album = entry.album,
                    durationMs = entry.durationMs,
                    contentUri = Uri.parse(entry.contentUriString),
                    albumId = entry.albumId
                )
            )
        }
        return PlaylistModel(
            id = playlist.id,
            name = playlist.name,
            createdAt = playlist.createdAt,
            tracks = sortedTracks
        )
    }
}
