package com.vagabundogames.editor.renderer

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.vagabundogames.editor.core.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class MediaInfo(
    val type: MediaType,
    val name: String,
    val durationUs: Long,
    val width: Int,
    val height: Int,
    val hasAudio: Boolean,
    val hasVideo: Boolean,
)

/** Lê metadados de mídias sem carregá-las na memória. */
object MediaProbe {

    suspend fun probe(context: Context, uri: Uri): MediaInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val mime = resolver.getType(uri) ?: ""
            val name = displayName(context, uri)
            if (mime.startsWith("image/")) {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                MediaInfo(MediaType.IMAGE, name, 0L, opts.outWidth, opts.outHeight, hasAudio = false, hasVideo = true)
            } else {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(context, uri)
                    val durMs = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                    val hasAudio = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
                    val hasVideo = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
                    val rotated = rot == 90 || rot == 270
                    MediaInfo(
                        type = MediaType.VIDEO,
                        name = name,
                        durationUs = durMs * 1000,
                        width = if (rotated) h else w,
                        height = if (rotated) w else h,
                        hasAudio = hasAudio,
                        hasVideo = hasVideo,
                    )
                } finally {
                    runCatching { r.release() }
                }
            }
        }.getOrNull()
    }

    fun displayName(context: Context, uri: Uri): String {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return c.getString(idx) ?: ""
                }
            }
        }
        return uri.lastPathSegment ?: "mídia"
    }
}
