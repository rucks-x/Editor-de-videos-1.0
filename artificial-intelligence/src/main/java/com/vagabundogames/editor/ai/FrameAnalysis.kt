package com.vagabundogames.editor.ai

import kotlin.math.abs
import kotlin.math.sqrt

/** Funções puras de análise de quadros (testáveis sem Android). */
object FrameAnalysis {
    const val BINS = 32

    /** Histograma normalizado de luminância + cor grossa a partir de pixels ARGB. */
    fun histogram(pixels: IntArray): FloatArray {
        val h = FloatArray(BINS * 2)
        if (pixels.isEmpty()) return h
        for (p in pixels) {
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val y = (0.299f * r + 0.587f * g + 0.114f * b).toInt().coerceIn(0, 255)
            h[y * BINS / 256] += 1f
            // Matiz grosseira: diferença r-b mapeada em BINS caixas.
            val hueish = ((r - b + 255) * BINS / 511).coerceIn(0, BINS - 1)
            h[BINS + hueish] += 1f
        }
        val n = pixels.size.toFloat()
        for (i in h.indices) h[i] /= n
        return h
    }

    /** Distância L1 entre histogramas (0..4). */
    fun distance(a: FloatArray, b: FloatArray): Float {
        var d = 0f
        for (i in a.indices) d += abs(a[i] - b[i])
        return d
    }

    /**
     * Encontra cortes de cena: picos de distância acima de um limiar adaptativo
     * (média + k·desvio), com espaçamento mínimo entre cortes.
     */
    fun detectCuts(times: LongArray, distances: FloatArray, sensitivity: Float, minGapUs: Long): List<Long> {
        if (distances.isEmpty()) return emptyList()
        val mean = distances.average().toFloat()
        val sd = sqrt(distances.map { (it - mean) * (it - mean) }.average().toFloat())
        // sensibilidade 0..1 -> k de 3.0 (pouco sensível) a 1.0 (muito sensível)
        val k = 3f - 2f * sensitivity.coerceIn(0f, 1f)
        val threshold = maxOf(0.35f, mean + k * sd)
        val cuts = mutableListOf<Long>()
        for (i in distances.indices) {
            if (distances[i] >= threshold && (cuts.isEmpty() || times[i] - cuts.last() >= minGapUs)) {
                cuts += times[i]
            }
        }
        return cuts
    }

    data class Levels(val meanLuma: Float, val stdLuma: Float, val meanSat: Float)

    fun levels(pixels: IntArray): Levels {
        if (pixels.isEmpty()) return Levels(0.5f, 0.2f, 0.3f)
        var sum = 0.0
        var sum2 = 0.0
        var sat = 0.0
        for (p in pixels) {
            val r = ((p shr 16) and 0xFF) / 255f
            val g = ((p shr 8) and 0xFF) / 255f
            val b = (p and 0xFF) / 255f
            val y = 0.299f * r + 0.587f * g + 0.114f * b
            sum += y
            sum2 += y * y
            val mx = maxOf(r, g, b)
            val mn = minOf(r, g, b)
            sat += if (mx > 0f) (mx - mn) / mx else 0f
        }
        val n = pixels.size
        val mean = (sum / n).toFloat()
        val std = sqrt((sum2 / n - mean * mean).coerceAtLeast(0.0)).toFloat()
        return Levels(mean, std, (sat / n).toFloat())
    }

    /** Correção automática: leva luminância média a ~0.5, contraste a ~0.22 e saturação a ~0.35. */
    fun autoCorrection(l: Levels): Triple<Float, Float, Float> {
        val brightness = ((0.5f - l.meanLuma) * 0.6f).coerceIn(-0.3f, 0.3f)
        val contrast = ((0.22f - l.stdLuma) * 2f).coerceIn(-0.3f, 0.4f)
        val saturation = ((0.35f - l.meanSat) * 120f).coerceIn(-30f, 40f)
        return Triple(brightness, contrast, saturation)
    }
}
