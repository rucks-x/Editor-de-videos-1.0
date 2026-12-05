package com.vagabundogames.editor.audio

import androidx.media3.common.Effect
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Effects

/** Processadores de áudio do editor (volume, velocidade). */
@UnstableApi
object AudioEffects {

    /** Ganho de volume (0 = mudo, 1 = original, até 2 = +6 dB) para 1 a 8 canais. */
    fun volume(gain: Float): AudioProcessor? {
        val g = gain.coerceIn(0f, 2f)
        if (g == 1f) return null
        val processor = ChannelMixingAudioProcessor()
        for (channels in 1..8) {
            val coefficients = FloatArray(channels * channels) { i -> if (i / channels == i % channels) g else 0f }
            processor.putChannelMixingMatrix(ChannelMixingMatrix(channels, channels, coefficients))
        }
        return processor
    }

    /** Par (processador de áudio, efeito de vídeo) que altera a velocidade mantendo A/V sincronizados. */
    fun speed(speed: Float): Pair<AudioProcessor, Effect>? {
        if (speed == 1f) return null
        val provider = ConstantSpeedProvider(speed)
        val pair = Effects.createExperimentalSpeedChangingEffect(provider)
        return Pair(pair.first, pair.second)
    }
}

@UnstableApi
class ConstantSpeedProvider(private val speed: Float) : SpeedProvider {
    override fun getSpeed(timeUs: Long): Float = speed
    override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
}
