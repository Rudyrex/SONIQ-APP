package com.example.data.media

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.example.model.AudioTrack
import com.example.model.SortDirection
import com.example.model.TrackSortField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.Collator
import java.util.Locale

class AudioScannerRepository(private val context: Context) {

    companion object {
        const val DEFAULT_MIN_DURATION_MS = 90_000L

        // Únicamente soporte para formatos MP3, AAC, M4A, FLAC, WAV y OGG
        val ALLOWED_EXTENSIONS = setOf("mp3", "aac", "m4a", "flac", "wav", "ogg")

        private val ALLOWED_MIME_TYPES = setOf(
            "audio/mpeg",
            "audio/mp3",
            "audio/aac",
            "audio/aac-adts",
            "audio/mp4",
            "audio/x-m4a",
            "audio/m4a",
            "audio/flac",
            "audio/x-flac",
            "audio/wav",
            "audio/x-wav",
            "audio/wave",
            "audio/vnd.wave",
            "audio/ogg",
            "application/ogg"
        )

        fun isSupportedAudioFormat(fileName: String?, mimeType: String?): Boolean {
            val ext = fileName?.substringAfterLast('.', "")?.trim()?.lowercase()
            if (!ext.isNullOrEmpty()) {
                return ext in ALLOWED_EXTENSIONS
            }
            val normalizedMime = mimeType?.trim()?.lowercase() ?: return false
            return normalizedMime in ALLOWED_MIME_TYPES
        }

        private fun resolveStoredFileName(
            displayName: String?,
            filePath: String?,
            mimeType: String?
        ): String {
            val pathName = filePath?.let { File(it).name }
            val chosen = when {
                !pathName.isNullOrBlank() && pathName.contains('.') -> pathName
                !displayName.isNullOrBlank() && displayName.contains('.') -> displayName
                !displayName.isNullOrBlank() -> displayName
                !pathName.isNullOrBlank() -> pathName
                else -> ""
            }
            if (chosen.contains('.')) return chosen
            val fallbackExt = when (mimeType?.trim()?.lowercase()) {
                "audio/mpeg", "audio/mp3" -> "mp3"
                "audio/aac", "audio/aac-adts" -> "aac"
                "audio/mp4", "audio/x-m4a", "audio/m4a" -> "m4a"
                "audio/flac", "audio/x-flac" -> "flac"
                "audio/wav", "audio/x-wav", "audio/wave", "audio/vnd.wave" -> "wav"
                "audio/ogg", "application/ogg" -> "ogg"
                else -> null
            }
            return if (fallbackExt != null && chosen.isNotBlank()) "$chosen.$fallbackExt" else chosen
        }

        fun <T> sortItems(
            items: List<T>,
            field: TrackSortField,
            direction: SortDirection,
            titleSelector: (T) -> String,
            createdAtSelector: (T) -> Long,
            durationSelector: (T) -> Long,
            idSelector: (T) -> String
        ): List<T> {
            val collator = Collator.getInstance(Locale("es", "ES")).apply {
                strength = Collator.PRIMARY
            }
            val comparator = Comparator<T> { a, b ->
                val primary = when (field) {
                    TrackSortField.ALPHABETICAL -> collator.compare(
                        titleSelector(a).trim(),
                        titleSelector(b).trim()
                    )
                    TrackSortField.DATE_CREATED -> createdAtSelector(a).compareTo(createdAtSelector(b))
                    TrackSortField.DURATION -> durationSelector(a).compareTo(durationSelector(b))
                }
                val ordered = if (direction == SortDirection.ASCENDING) primary else -primary
                if (ordered != 0) {
                    ordered
                } else {
                    val tieTitle = collator.compare(titleSelector(a).trim(), titleSelector(b).trim())
                    if (tieTitle != 0) tieTitle else idSelector(a).compareTo(idSelector(b))
                }
            }
            return items.sortedWith(comparator)
        }

        fun sortTracks(
            tracks: List<AudioTrack>,
            field: TrackSortField,
            direction: SortDirection
        ): List<AudioTrack> = sortItems(
            items = tracks,
            field = field,
            direction = direction,
            titleSelector = { it.displayTitle },
            createdAtSelector = { it.createdAtMs },
            durationSelector = { it.durationMs },
            idSelector = { it.contentUri.toString() }
        )
    }

    suspend fun scanDeviceAudio(): List<AudioTrack> = withContext(Dispatchers.IO) {
        val discoveredByPath = LinkedHashMap<String, AudioTrack>()
        val discoveredByUri = LinkedHashMap<String, AudioTrack>()

        fun recordTrack(pathKey: String?, track: AudioTrack) {
            if (track.durationMs <= 0L) return
            if (!pathKey.isNullOrBlank()) {
                if (!discoveredByPath.containsKey(pathKey)) {
                    discoveredByPath[pathKey] = track
                }
            } else {
                val uriKey = track.contentUri.toString()
                if (!discoveredByUri.containsKey(uriKey)) {
                    discoveredByUri[uriKey] = track
                }
            }
        }

        queryMediaStoreAudio { path, track -> recordTrack(path, track) }

        queryMediaStoreFiles(existingPaths = discoveredByPath.keys) { path, track ->
            recordTrack(path, track)
        }

        val unindexedPaths = mutableListOf<String>()
        walkVisibleStorageRoots(existingPaths = discoveredByPath.keys) { path, track ->
            recordTrack(path, track)
            unindexedPaths.add(path)
        }

        if (unindexedPaths.isNotEmpty()) {
            runCatching {
                MediaScannerConnection.scanFile(
                    context,
                    unindexedPaths.toTypedArray(),
                    null,
                    null
                )
            }
        }

        val all = ArrayList<AudioTrack>(discoveredByPath.size + discoveredByUri.size)
        all.addAll(discoveredByPath.values)
        all.addAll(discoveredByUri.values)
        all.distinctBy { it.contentUri.toString() }
    }

    private fun resolveCreatedAtMs(
        filePath: String?,
        dateAddedSec: Long,
        dateModifiedSec: Long
    ): Long {
        if (!filePath.isNullOrBlank()) {
            val file = File(filePath)
            if (file.exists() && file.lastModified() > 0L) {
                return file.lastModified()
            }
        }
        return when {
            dateAddedSec > 0L -> dateAddedSec * 1000L
            dateModifiedSec > 0L -> dateModifiedSec * 1000L
            else -> 0L
        }
    }

    private fun queryMediaStoreAudio(onTrack: (String?, AudioTrack) -> Unit) {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.IS_RINGTONE,
            MediaStore.Audio.Media.IS_ALARM,
            MediaStore.Audio.Media.IS_NOTIFICATION
        )

        try {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val durationCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                val displayNameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
                val dateAddedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
                val dateModifiedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                val ringtoneCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_RINGTONE)
                val alarmCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_ALARM)
                val notifCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_NOTIFICATION)

                while (cursor.moveToNext()) {
                    val isRingtone = ringtoneCol >= 0 && cursor.getInt(ringtoneCol) != 0
                    val isAlarm = alarmCol >= 0 && cursor.getInt(alarmCol) != 0
                    val isNotification = notifCol >= 0 && cursor.getInt(notifCol) != 0
                    if (isRingtone || isAlarm || isNotification) continue

                    val path = if (dataCol >= 0) cursor.getString(dataCol) else null
                    val rawDisplayName = if (displayNameCol >= 0) cursor.getString(displayNameCol) else null
                    val mimeType = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                    val fileName = resolveStoredFileName(rawDisplayName, path, mimeType)

                    if (!isSupportedAudioFormat(fileName, mimeType)) continue

                    val id = cursor.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        id
                    )

                    var title = if (titleCol >= 0) cursor.getString(titleCol) else null
                    var artist = if (artistCol >= 0) cursor.getString(artistCol) else null
                    var album = if (albumCol >= 0) cursor.getString(albumCol) else null
                    var durationMs = if (durationCol >= 0) cursor.getLong(durationCol) else 0L
                    val albumId = if (albumIdCol >= 0) cursor.getLong(albumIdCol) else -1L
                    val dateAdded = if (dateAddedCol >= 0) cursor.getLong(dateAddedCol) else 0L
                    val dateModified = if (dateModifiedCol >= 0) cursor.getLong(dateModifiedCol) else 0L

                    if (durationMs <= 0L) {
                        val probed = probeMetadata(contentUri, path)
                        if (probed != null) {
                            durationMs = probed.durationMs
                            if (title.isNullOrBlank()) title = probed.title
                            if (artist.isNullOrBlank()) artist = probed.artist
                            if (album.isNullOrBlank()) album = probed.album
                        }
                    }

                    onTrack(
                        path,
                        AudioTrack(
                            id = id,
                            title = title,
                            artist = artist,
                            album = album,
                            durationMs = durationMs,
                            contentUri = contentUri,
                            albumId = albumId,
                            fileName = fileName,
                            createdAtMs = resolveCreatedAtMs(path, dateAdded, dateModified)
                        )
                    )
                }
            }
        } catch (_: SecurityException) {
            // Permission missing
        } catch (_: Exception) {
            // Ignore provider errors
        }
    }

    private fun queryMediaStoreFiles(
        existingPaths: Set<String>,
        onTrack: (String?, AudioTrack) -> Unit
    ) {
        val collection = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.TITLE,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.DATE_ADDED,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.DATA
        )
        val selection =
            "${MediaStore.Files.FileColumns.MEDIA_TYPE} = ? OR ${MediaStore.Files.FileColumns.MIME_TYPE} LIKE ?"
        val selectionArgs = arrayOf(
            MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO.toString(),
            "audio/%"
        )

        try {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                selectionArgs,
                null
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val titleCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.TITLE)
                val mimeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE)
                val dateAddedCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_ADDED)
                val dateModifiedCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
                val dataCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)

                while (cursor.moveToNext()) {
                    val path = if (dataCol >= 0) cursor.getString(dataCol) else null
                    if (path != null && path in existingPaths) continue

                    val rawDisplayName = if (nameCol >= 0) cursor.getString(nameCol) else null
                    val mimeType = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                    val fileName = resolveStoredFileName(rawDisplayName, path, mimeType)
                    if (!isSupportedAudioFormat(fileName, mimeType)) continue

                    val id = cursor.getLong(idCol)
                    val uri = if (path != null && File(path).canRead()) {
                        Uri.fromFile(File(path))
                    } else {
                        ContentUris.withAppendedId(collection, id)
                    }
                    val probed = probeMetadata(uri, path) ?: continue
                    val title = probed.title ?: (if (titleCol >= 0) cursor.getString(titleCol) else null)
                    val dateAdded = if (dateAddedCol >= 0) cursor.getLong(dateAddedCol) else 0L
                    val dateModified = if (dateModifiedCol >= 0) cursor.getLong(dateModifiedCol) else 0L

                    onTrack(
                        path,
                        AudioTrack(
                            id = id,
                            title = title,
                            artist = probed.artist,
                            album = probed.album,
                            durationMs = probed.durationMs,
                            contentUri = uri,
                            albumId = -1L,
                            fileName = fileName,
                            createdAtMs = resolveCreatedAtMs(path, dateAdded, dateModified)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            // Ignore scoped storage restriction
        }
    }

    private fun walkVisibleStorageRoots(
        existingPaths: Set<String>,
        onTrack: (String, AudioTrack) -> Unit
    ) {
        val roots = collectVisibleStorageRoots()
        for (root in roots) {
            if (!root.exists() || !root.isDirectory || !root.canRead()) continue
            try {
                root.walkTopDown()
                    .onEnter { dir ->
                        val name = dir.name
                        if (name.startsWith(".")) return@onEnter false
                        val abs = dir.absolutePath
                        if (abs.endsWith("/Android/data") || abs.endsWith("/Android/obb")) {
                            return@onEnter false
                        }
                        dir.canRead()
                    }
                    .forEach { file ->
                        if (!file.isFile || !file.canRead()) return@forEach
                        if (file.name.startsWith(".")) return@forEach
                        val ext = file.extension.lowercase()
                        if (ext !in ALLOWED_EXTENSIONS) return@forEach

                        val absPath = file.absolutePath
                        if (absPath in existingPaths) return@forEach

                        val uri = Uri.fromFile(file)
                        val probed = probeMetadata(uri, absPath) ?: return@forEach
                        onTrack(
                            absPath,
                            AudioTrack(
                                id = absPath.hashCode().toLong(),
                                title = probed.title,
                                artist = probed.artist,
                                album = probed.album,
                                durationMs = probed.durationMs,
                                contentUri = uri,
                                albumId = -1L,
                                fileName = file.name,
                                createdAtMs = file.lastModified()
                            )
                        )
                    }
            } catch (_: SecurityException) {
                // Scoped storage directory restriction
            } catch (_: Exception) {
                // Ignore IO errors
            }
        }
    }

    private fun collectVisibleStorageRoots(): List<File> {
        val roots = LinkedHashSet<File>()
        runCatching {
            @Suppress("DEPRECATION")
            Environment.getExternalStorageDirectory()?.let { roots.add(it) }
        }
        runCatching {
            context.getExternalFilesDirs(null).forEach { dir ->
                var current = dir
                while (current != null) {
                    if (current.name == "Android" && current.parentFile != null) {
                        roots.add(current.parentFile!!)
                        break
                    }
                    current = current.parentFile
                }
            }
        }
        return roots.toList()
    }

    private data class ProbedMetadata(
        val title: String?,
        val artist: String?,
        val album: String?,
        val durationMs: Long
    )

    private fun probeMetadata(uri: Uri, filePath: String?): ProbedMetadata? {
        val retriever = MediaMetadataRetriever()
        return try {
            if (!filePath.isNullOrBlank() && File(filePath).canRead()) {
                retriever.setDataSource(filePath)
            } else {
                retriever.setDataSource(context, uri)
            }
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            if (durationMs <= 0L) return null
            ProbedMetadata(
                title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
                artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                durationMs = durationMs
            )
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun inspectPickedAudioUri(
        uri: Uri,
        minDurationMs: Long = DEFAULT_MIN_DURATION_MS
    ): AudioTrack? = withContext(Dispatchers.IO) {
        val mimeType = context.contentResolver.getType(uri)
        val displayName = resolveOpenableFileName(uri)
        if (!isSupportedAudioFormat(displayName, mimeType)) return@withContext null

        val probed = probeMetadata(uri, null) ?: return@withContext null
        if (probed.durationMs <= minDurationMs) return@withContext null
        AudioTrack(
            id = uri.toString().hashCode().toLong(),
            title = probed.title,
            artist = probed.artist,
            album = probed.album,
            durationMs = probed.durationMs,
            contentUri = uri,
            albumId = -1L,
            fileName = displayName,
            createdAtMs = System.currentTimeMillis()
        )
    }

    private fun resolveOpenableFileName(uri: Uri): String {
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: ""
    }
}
