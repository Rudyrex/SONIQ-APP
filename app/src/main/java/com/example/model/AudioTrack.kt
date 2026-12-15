package com.example.model

import android.net.Uri
import java.util.Locale

data class AudioTrack(
    val id: Long,
    val title: String?,
    val artist: String?,
    val album: String?,
    val durationMs: Long,
    val contentUri: Uri,
    val albumId: Long = -1L,
    val fileName: String = "",
    val createdAtMs: Long = 0L
) {
    val displayTitle: String
        get() = title?.trim()?.takeIf { it.isNotEmpty() }
            ?: fileName.substringBeforeLast('.').trim().takeIf { it.isNotEmpty() }
            ?: contentUri.lastPathSegment
            ?: "Pista sin título"

    val displayFileName: String
        get() = fileName.takeIf { it.isNotBlank() } ?: displayTitle

    val hasArtist: Boolean
        get() = !artist.isNullOrBlank() && !artist.equals("<unknown>", ignoreCase = true)

    val displayArtist: String?
        get() = if (hasArtist) artist?.trim() else null

    val formattedDuration: String
        get() = formatDurationMs(durationMs)
}

fun formatDurationMs(durationMs: Long): String {
    val totalSeconds = (durationMs.coerceAtLeast(0L) / 1000L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) {
        String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
    }
}
