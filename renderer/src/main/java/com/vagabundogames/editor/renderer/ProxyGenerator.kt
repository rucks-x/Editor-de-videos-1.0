package com.vagabundogames.editor.renderer

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.vagabundogames.editor.core.model.AspectRatio
import java.io.File

/**
 * Gera arquivos proxy (540p, H.264, bitrate baixo) para vídeos pesados.
 * O proxy tem a mesma duração do original, então os cortes do projeto continuam válidos;
 * ele é usado somente na prévia — a exportação sempre lê o arquivo original.
 */
@UnstableApi
class ProxyGenerator(context: Context) {
    private val appContext = context.applicationContext
    private val engine = ExportEngine(appContext)

    fun proxyFileFor(uri: String): File =
        File(File(appContext.filesDir, "proxies"), "p_${uri.hashCode().toUInt()}.mp4")

    fun generate(
        uri: String,
        width: Int,
        height: Int,
        onProgress: (Int) -> Unit,
        onDone: (File?, String?) -> Unit,
    ) {
        val out = proxyFileFor(uri)
        if (out.exists() && out.length() > 0) {
            onDone(out, null)
            return
        }
        val short = 540
        val (w, h) = if (width >= height) {
            Pair(AspectRatio.even(short * width / height.coerceAtLeast(1).toFloat()), short)
        } else {
            Pair(short, AspectRatio.even(short * height / width.coerceAtLeast(1).toFloat()))
        }
        val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.parse(uri)))
            .setEffects(Effects(emptyList(), listOf(Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT))))
            .build()
        val composition = Composition.Builder(listOf(EditedMediaItemSequence(listOf(item))))
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
        val settings = ExportSettings(
            width = w, height = h, fps = 30, videoBitrate = 1_500_000,
            codec = VideoCodec.H264, audioBitrate = 96_000,
        )
        val tmp = File(out.parentFile, out.name + ".tmp")
        engine.start(composition, settings, tmp, onProgress) { outcome ->
            when (outcome) {
                is ExportOutcome.Success -> {
                    tmp.renameTo(out)
                    onDone(out, null)
                }
                is ExportOutcome.Failure -> onDone(null, outcome.message)
                ExportOutcome.Cancelled -> onDone(null, null)
            }
        }
    }

    fun cancel() = engine.cancel()

    companion object {
        /** Vídeos acima de 1080p (lado menor) se beneficiam de proxy. */
        fun isHeavy(width: Int, height: Int): Boolean = minOf(width, height) > 1080
    }
}
