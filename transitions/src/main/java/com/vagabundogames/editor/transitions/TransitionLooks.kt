package com.vagabundogames.editor.transitions

import com.vagabundogames.editor.core.model.Transform
import com.vagabundogames.editor.core.model.TransitionType
import com.vagabundogames.editor.core.timeline.TransitionState

/**
 * Aparência de cada transição: cada uma é definida como uma alteração de cor (matriz 4x4)
 * e/ou geométrica aplicada aos quadros ao redor do ponto de corte.
 */
object TransitionLooks {

    /** Tipos que alteram a cor (exigem o efeito de matriz de cor na composição). */
    fun affectsColor(type: TransitionType) = type == TransitionType.FADE_BLACK || type == TransitionType.FADE_WHITE

    /** Tipos que alteram a geometria (exigem o efeito de transformação na composição). */
    fun affectsGeometry(type: TransitionType) = type == TransitionType.ZOOM || type == TransitionType.SLIDE

    /** Matriz de cor (ordem de coluna) ou null se a transição não altera a cor. */
    fun colorMatrix(state: TransitionState?): FloatArray? {
        if (state == null) return null
        val a = state.amount.coerceIn(0f, 1f)
        return when (state.type) {
            TransitionType.FADE_BLACK -> scale(1f - a, 0f)
            TransitionType.FADE_WHITE -> scale(1f - a, a)
            else -> null
        }
    }

    /** Transformação geométrica adicional (identidade se não houver). */
    fun geometry(state: TransitionState?): Transform {
        if (state == null) return Transform()
        val a = state.amount.coerceIn(0f, 1f)
        return when (state.type) {
            TransitionType.ZOOM -> Transform(scale = 1f + 0.6f * a)
            TransitionType.SLIDE -> Transform(offsetX = if (state.outgoing) -a else a)
            else -> Transform()
        }
    }

    private fun scale(s: Float, o: Float) = floatArrayOf(
        s, 0f, 0f, 0f,
        0f, s, 0f, 0f,
        0f, 0f, s, 0f,
        o, o, o, 1f,
    )
}
