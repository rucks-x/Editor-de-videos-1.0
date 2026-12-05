package com.vagabundogames.editor.ai

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Detecção automática de cenas, 100% local e offline: amostra quadros reduzidos (64×36)
 * e compara histogramas de luminância/cor entre quadros consecutivos.
 */
object SceneDetector {

    suspend fun detect(
        context: Context,
        uri: String,
        startUs: Long,
        endUs: Long,
        sensitivity: Float = 0.5f,
        onProgress: (Float) -> Unit = {},
    ): List<Long> = withContext(Dispatchers.Default) {
        val duration = (endUs - startUs).coerceAtLeast(0)
        // Até ~240 amostras, no mínimo a cada 0,5 s (limita tempo de análise e aquecimento).
        val step = maxOf(500_000L, duration / 240)
        val times = mutableListOf<Long>()
        val distances = mutableListOf<Float>()
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, Uri.parse(uri))
            var prev: FloatArray? = null
            var t = startUs
            while (t <= endUs) {
                ensureActive()
                val frame = grab(r, t)
                if (frame != null) {
                    val hist = FrameAnalysis.histogram(pixels(frame))
                    frame.recycle()
                    prev?.let { p ->
                        times += t
                        distances += FrameAnalysis.distance(p, hist)
                    }
                    prev = hist
                }
                onProgress(((t - startUs).toFloat() / duration.coerceAtLeast(1)).coerceIn(0f, 1f))
                t += step
            }
        } finally {
            runCatching { r.release() }
        }
        FrameAnalysis.detectCuts(times.toLongArray(), distances.toFloatArray(), sensitivity, minGapUs = 800_000L)
    }

    /** Sugere brilho/contraste/saturação analisando alguns quadros do trecho. */
    suspend fun autoColor(context: Context, uri: String, startUs: Long, endUs: Long): Triple<Float, Float, Float> =
        withContext(Dispatchers.Default) {
            val r = MediaMetadataRetriever()
            val all = mutableListOf<Int>()
            try {
                r.setDataSource(context, Uri.parse(uri))
                for (i in 1..5) {
                    val t = startUs + (endUs - startUs) * i / 6
                    grab(r, t)?.let { all += pixels(it).toList(); it.recycle() }
                }
            } finally {
                runCatching { r.release() }
            }
            FrameAnalysis.autoCorrection(FrameAnalysis.levels(all.toIntArray()))
        }

    /** Mesma análise para imagens estáticas. */
    fun autoColorForBitmap(bitmap: Bitmap): Triple<Float, Float, Float> {
        val small = Bitmap.createScaledBitmap(bitmap, 64, 64, true)
        val res = FrameAnalysis.autoCorrection(FrameAnalysis.levels(pixels(small)))
        if (small !== bitmap) small.recycle()
        return res
    }

    private fun grab(r: MediaMetadataRetriever, t: Long): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= 27) {
            r.getScaledFrameAtTime(t, MediaMetadataRetriever.OPTION_CLOSEST, 64, 36)
        } else {
            r.getFrameAtTime(t, MediaMetadataRetriever.OPTION_CLOSEST)?.let { full ->
                Bitmap.createScaledBitmap(full, 64, 36, true).also { if (it !== full) full.recycle() }
            }
        }
    }.getOrNull()

    private fun pixels(b: Bitmap): IntArray {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return px
    }
}
