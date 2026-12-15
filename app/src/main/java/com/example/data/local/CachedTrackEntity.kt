package com.example.data.local

import android.net.Uri
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.AudioTrack

@Entity(tableName = "cached_tracks")
data class CachedTrackEntity(
    @PrimaryKey val contentUriString: String,
    val mediaId: Long,
    val title: String?,
    val artist: String?,
    val album: String?,
    val durationMs: Long,
    val albumId: Long,
    val fileName: String,
    val createdAtMs: Long
) {
    fun toModel(): AudioTrack = AudioTrack(
        id = mediaId,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        contentUri = Uri.parse(contentUriString),
        albumId = albumId,
        fileName = fileName,
        createdAtMs = createdAtMs
    )

    companion object {
        fun fromModel(track: AudioTrack): CachedTrackEntity = CachedTrackEntity(
            contentUriString = track.contentUri.toString(),
            mediaId = track.id,
            title = track.title,
            artist = track.artist,
            album = track.album,
            durationMs = track.durationMs,
            albumId = track.albumId,
            fileName = track.fileName,
            createdAtMs = track.createdAtMs
        )
    }
}
