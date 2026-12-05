package com.vagabundogames.editor.renderer

import android.graphics.Matrix
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.RgbMatrix
import com.vagabundogames.editor.core.model.Transform
import com.vagabundogames.editor.core.model.VideoClip
import com.vagabundogames.editor.core.timeline.Keyframes
import com.vagabundogames.editor.core.timeline.TimelineMath
import com.vagabundogames.editor.transitions.TransitionLooks

/**
 * Transformação geométrica aplicada a toda a composição, avaliada pelo tempo global:
 * combina posição/escala/rotação do clipe, quadros-chave e transições geométricas.
 */
@UnstableApi
class TimelineGeometryEffect(
    private val clips: List<VideoClip>,
    /** largura / altura da saída */
    private val aspect: Float,
) : MatrixTransformation {
    private val matrix = Matrix()

    override fun getMatrix(presentationTimeUs: Long): Matrix {
        matrix.reset()
        val pos = TimelineMath.positionAt(clips, presentationTimeUs) ?: return matrix
        val base = Keyframes.evaluate(pos.clip, pos.localUs)
        val extra = TransitionLooks.geometry(TimelineMath.transitionAt(clips, presentationTimeUs))
        val t = Transform(
            scale = base.scale * extra.scale,
            offsetX = base.offsetX + extra.offsetX,
            offsetY = base.offsetY + extra.offsetY,
            rotation = base.rotation + extra.rotation,
        )
        apply(matrix, t, aspect)
        return matrix
    }

    companion object {
        /** Monta a matriz em coordenadas normalizadas (-1..1), corrigindo a proporção na rotação. */
        fun apply(m: Matrix, t: Transform, aspect: Float) {
            m.postScale(aspect, 1f)
            if (t.rotation != 0f) m.postRotate(-t.rotation)
            m.postScale(t.scale / aspect, t.scale)
            m.postTranslate(t.offsetX * 2f, -t.offsetY * 2f)
        }
    }
}

/** Matriz de cor global para transições de fade. */
@UnstableApi
class TimelineColorEffect(private val clips: List<VideoClip>) : RgbMatrix {
    private val identity = floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        0f, 0f, 0f, 1f,
    )

    override fun getMatrix(presentationTimeUs: Long, useHdr: Boolean): FloatArray =
        TransitionLooks.colorMatrix(TimelineMath.transitionAt(clips, presentationTimeUs)) ?: identity
}
