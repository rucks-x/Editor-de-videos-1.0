package com.vagabundogames.editor.effects

import androidx.media3.common.Effect
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.RgbMatrix
import com.vagabundogames.editor.core.model.VideoClip

/** Converte os ajustes de cor e filtros de um clipe em efeitos de GPU do Media3. */
@UnstableApi
object ClipEffects {

    fun colorEffects(clip: VideoClip): List<Effect> {
        val out = mutableListOf<Effect>()
        val c = clip.color
        if (c.brightness != 0f) out += Brightness(c.brightness.coerceIn(-1f, 1f))
        if (c.contrast != 0f) out += Contrast(c.contrast.coerceIn(-1f, 1f))
        if (c.saturation != 0f || c.hue != 0f || c.lightness != 0f) {
            out += HslAdjustment.Builder()
                .adjustHue(c.hue)
                .adjustSaturation(c.saturation.coerceIn(-100f, 100f))
                .adjustLightness(c.lightness.coerceIn(-100f, 100f))
                .build()
        }
        ColorMatrices.forFilter(clip.filter, clip.filterIntensity)?.let { m ->
            out += StaticRgbMatrix(m)
        }
        return out
    }
}

/** Matriz de cor constante. */
@UnstableApi
class StaticRgbMatrix(private val matrix: FloatArray) : RgbMatrix {
    override fun getMatrix(presentationTimeUs: Long, useHdr: Boolean): FloatArray = matrix
}
