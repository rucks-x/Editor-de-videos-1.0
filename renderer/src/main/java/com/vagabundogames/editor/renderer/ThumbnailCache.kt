package com.vagabundogames.editor.renderer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import com.vagabundogames.editor.core.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Cache inteligente de miniaturas: LRU limitado a 1/16 da memória do app,
 * com poucos decodificadores reaproveitados e acesso serializado (evita picos de RAM e calor).
 */
object ThumbnailCache {
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 1024 / 16).toInt()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
    private val mutex = Mutex()
    private val retrievers = LinkedHashMap<String, MediaMetadataRetriever>()
    private const val MAX_RETRIEVERS = 3

    fun peek(uri: String, timeUs: Long, heightPx: Int): Bitmap? = cache.get(key(uri, timeUs, heightPx))

    private fun key(uri: String, timeUs: Long, heightPx: Int) = "$uri|${timeUs / 500_000}|$heightPx"

    suspend fun get(context: Context, uri: String, type: MediaType, timeUs: Long, heightPx: Int): Bitmap? {
        val k = key(uri, if (type == MediaType.IMAGE) 0 else timeUs, heightPx)
        cache.get(k)?.let { return it }
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                cache.get(k) ?: runCatching {
                    if (type == MediaType.IMAGE) decodeImage(context, Uri.parse(uri), heightPx)
                    else decodeFrame(context, uri, (timeUs / 500_000) * 500_000, heightPx)
                }.getOrNull()?.also { cache.put(k, it) }
            }
        }
    }

    private fun retriever(context: Context, uri: String): MediaMetadataRetriever {
        retrievers.remove(uri)?.let { retrievers[uri] = it; return it }
        val r = MediaMetadataRetriever()
        r.setDataSource(context, Uri.parse(uri))
        retrievers[uri] = r
        while (retrievers.size > MAX_RETRIEVERS) {
            val oldest = retrievers.keys.first()
            retrievers.remove(oldest)?.let { runCatching { it.release() } }
        }
        return r
    }

    private fun decodeFrame(context: Context, uri: String, timeUs: Long, heightPx: Int): Bitmap? {
        val r = retriever(context, uri)
        val raw = if (Build.VERSION.SDK_INT >= 27) {
            r.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, heightPx * 2, heightPx)
        } else {
            r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } ?: return null
        return scaleToHeight(raw, heightPx)
    }

    private fun decodeImage(context: Context, uri: Uri, heightPx: Int): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outHeight / (sample * 2) >= heightPx) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        return scaleToHeight(bmp, heightPx)
    }

    private fun scaleToHeight(src: Bitmap, heightPx: Int): Bitmap {
        if (src.height <= heightPx) return src
        val w = (src.width * heightPx / src.height.toFloat()).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(src, w, heightPx, true)
        if (scaled !== src) src.recycle()
        return scaled
    }

    /** Libera memória (chamado em onTrimMemory). */
    fun trim() {
        cache.evictAll()
        if (mutex.tryLock()) {
            try {
                retrievers.values.forEach { runCatching { it.release() } }
                retrievers.clear()
            } finally {
                mutex.unlock()
            }
        }
    }
}
