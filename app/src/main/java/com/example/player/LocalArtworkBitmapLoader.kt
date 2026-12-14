package com.example.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.Size
import androidx.annotation.OptIn
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import com.example.R
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.ListeningExecutorService
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Executors

@OptIn(UnstableApi::class)
class LocalArtworkBitmapLoader(private val context: Context) : BitmapLoader {

    private val executor: ListeningExecutorService =
        MoreExecutors.listeningDecorator(Executors.newFixedThreadPool(2))

    override fun supportsMimeType(mimeType: String): Boolean = true

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
        return executor.submit<Bitmap> {
            BitmapFactory.decodeByteArray(data, 0, data.size)
                ?: loadFallbackCover()
        }
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        return executor.submit<Bitmap> {
            extractBitmapForUri(context, uri) ?: loadFallbackCover()
        }
    }

    private fun loadFallbackCover(): Bitmap {
        return BitmapFactory.decodeResource(context.resources, R.drawable.img_default_cover_1797191776801)
    }

    companion object {
        fun extractBitmapForUri(context: Context, uri: Uri): Bitmap? {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    return context.contentResolver.loadThumbnail(uri, Size(512, 512), null)
                } catch (_: Exception) {
                    // Fallback to MediaMetadataRetriever below
                }
            }
            val retriever = MediaMetadataRetriever()
            return try {
                retriever.setDataSource(context, uri)
                val embedded = retriever.embeddedPicture
                if (embedded != null) {
                    BitmapFactory.decodeByteArray(embedded, 0, embedded.size)
                } else {
                    null
                }
            } catch (_: Exception) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }
    }
}
