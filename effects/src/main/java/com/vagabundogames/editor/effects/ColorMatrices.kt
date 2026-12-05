package com.vagabundogames.editor.effects

import com.vagabundogames.editor.core.model.FilterType

/** Matrizes de cor 4x4 em ordem de coluna (formato OpenGL), aplicadas a (r, g, b, 1). */
object ColorMatrices {

    /** Constrói a partir de uma matriz 3x3 em ordem de linha + deslocamentos. */
    fun of(
        r0: Float, r1: Float, r2: Float,
        g0: Float, g1: Float, g2: Float,
        b0: Float, b1: Float, b2: Float,
        or: Float = 0f, og: Float = 0f, ob: Float = 0f,
    ): FloatArray = floatArrayOf(
        r0, g0, b0, 0f,
        r1, g1, b1, 0f,
        r2, g2, b2, 0f,
        or, og, ob, 1f,
    )

    fun identity(): FloatArray = of(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)

    fun scaleOffset(scale: Float, offset: Float): FloatArray =
        of(scale, 0f, 0f, 0f, scale, 0f, 0f, 0f, scale, offset, offset, offset)

    fun mix(a: FloatArray, b: FloatArray, t: Float): FloatArray =
        FloatArray(16) { a[it] * (1f - t) + b[it] * t }

    private const val LR = 0.2126f
    private const val LG = 0.7152f
    private const val LB = 0.0722f

    private val MONO = of(LR, LG, LB, LR, LG, LB, LR, LG, LB)

    fun forFilter(filter: FilterType): FloatArray? = when (filter) {
        FilterType.NONE -> null
        FilterType.MONO -> MONO
        FilterType.SEPIA -> of(
            0.393f, 0.769f, 0.189f,
            0.349f, 0.686f, 0.168f,
            0.272f, 0.534f, 0.131f,
        )
        FilterType.VINTAGE -> of(
            0.62f, 0.32f, 0.10f,
            0.22f, 0.68f, 0.10f,
            0.18f, 0.28f, 0.45f,
            0.05f, 0.03f, 0.0f,
        )
        FilterType.COOL -> of(0.9f, 0f, 0f, 0f, 1.0f, 0f, 0f, 0f, 1.15f)
        FilterType.WARM -> of(1.12f, 0f, 0f, 0f, 1.02f, 0f, 0f, 0f, 0.85f)
        FilterType.DRAMA -> {
            val s = 1.35f
            val o = 0.5f * (1f - s)
            mix(scaleOffset(s, o), MONO.let { m -> FloatArray(16) { m[it] * s + if (it in 12..14) o else 0f }.also { it[15] = 1f } }, 0.25f)
        }
        FilterType.FADED -> mix(scaleOffset(0.8f, 0.12f), MONO, 0.2f).also { it[15] = 1f }
        FilterType.INVERT -> of(-1f, 0f, 0f, 0f, -1f, 0f, 0f, 0f, -1f, 1f, 1f, 1f)
    }

    /** Filtro com intensidade 0..1 (interpolado com a identidade). */
    fun forFilter(filter: FilterType, intensity: Float): FloatArray? {
        val m = forFilter(filter) ?: return null
        val k = intensity.coerceIn(0f, 1f)
        if (k <= 0f) return null
        return mix(identity(), m, k)
    }
}
