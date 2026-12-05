package com.vagabundogames.editor.core.timeline

import com.vagabundogames.editor.core.model.Keyframe
import com.vagabundogames.editor.core.model.Project
import com.vagabundogames.editor.core.model.Transform
import com.vagabundogames.editor.core.model.TransitionType
import com.vagabundogames.editor.core.model.VideoClip

/** Posição de um instante global dentro de um clipe. */
data class ClipPosition(val index: Int, val clip: VideoClip, val clipStartUs: Long, val localUs: Long)

/** Estado de transição avaliado em um instante: [amount] 0 = sem efeito, 1 = efeito máximo. */
data class TransitionState(
    val type: TransitionType,
    val amount: Float,
    /** true no clipe que sai, false no clipe que entra. */
    val outgoing: Boolean,
)

object TimelineMath {

    fun clipStarts(clips: List<VideoClip>): LongArray {
        val starts = LongArray(clips.size)
        var acc = 0L
        for (i in clips.indices) {
            starts[i] = acc
            acc += clips[i].outputDurationUs
        }
        return starts
    }

    fun positionAt(clips: List<VideoClip>, timeUs: Long): ClipPosition? {
        if (clips.isEmpty()) return null
        var acc = 0L
        for (i in clips.indices) {
            val d = clips[i].outputDurationUs
            if (timeUs < acc + d || i == clips.lastIndex) {
                val local = (timeUs - acc).coerceIn(0L, (d - 1).coerceAtLeast(0L))
                return ClipPosition(i, clips[i], acc, local)
            }
            acc += d
        }
        return null
    }

    /** Duração efetiva da transição após o clipe [index], limitada pelos clipes vizinhos. */
    fun effectiveTransitionUs(clips: List<VideoClip>, index: Int): Long {
        if (index !in 0 until clips.lastIndex) return 0L
        val t = clips[index].transitionOut
        if (t.type == TransitionType.NONE) return 0L
        val maxD = minOf(clips[index].outputDurationUs, clips[index + 1].outputDurationUs)
        return t.durationUs.coerceIn(0L, maxD)
    }

    fun transitionAt(clips: List<VideoClip>, timeUs: Long): TransitionState? {
        val pos = positionAt(clips, timeUs) ?: return null
        val clipEnd = pos.clipStartUs + pos.clip.outputDurationUs
        // Fim do clipe atual (saindo).
        val outD = effectiveTransitionUs(clips, pos.index)
        if (outD > 0) {
            val half = outD / 2
            val from = clipEnd - half
            if (timeUs >= from) {
                val p = ((timeUs - from).toFloat() / half.coerceAtLeast(1)).coerceIn(0f, 1f)
                return TransitionState(clips[pos.index].transitionOut.type, p, outgoing = true)
            }
        }
        // Início do clipe atual (entrando a partir do anterior).
        if (pos.index > 0) {
            val inD = effectiveTransitionUs(clips, pos.index - 1)
            if (inD > 0) {
                val half = inD / 2
                if (pos.localUs < half) {
                    val p = 1f - (pos.localUs.toFloat() / half.coerceAtLeast(1)).coerceIn(0f, 1f)
                    return TransitionState(clips[pos.index - 1].transitionOut.type, p, outgoing = false)
                }
            }
        }
        return null
    }

    fun projectDuration(project: Project): Long = project.durationUs
}

object Keyframes {

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    private fun ease(t: Float): Float = t * t * (3f - 2f * t)

    fun interpolate(a: Transform, b: Transform, t: Float): Transform = Transform(
        scale = lerp(a.scale, b.scale, t),
        offsetX = lerp(a.offsetX, b.offsetX, t),
        offsetY = lerp(a.offsetY, b.offsetY, t),
        rotation = lerp(a.rotation, b.rotation, t),
    )

    /** Transformação do clipe no tempo local [localUs] (tempo de saída). */
    fun evaluate(clip: VideoClip, localUs: Long): Transform {
        val kfs = clip.keyframes
        if (kfs.isEmpty()) return clip.transform
        val sorted = kfs.sortedBy { it.timeUs }
        if (localUs <= sorted.first().timeUs) return sorted.first().transform
        if (localUs >= sorted.last().timeUs) return sorted.last().transform
        for (i in 0 until sorted.lastIndex) {
            val a = sorted[i]
            val b = sorted[i + 1]
            if (localUs >= a.timeUs && localUs <= b.timeUs) {
                val span = (b.timeUs - a.timeUs).coerceAtLeast(1)
                val t = ease((localUs - a.timeUs).toFloat() / span)
                return interpolate(a.transform, b.transform, t)
            }
        }
        return clip.transform
    }

    /** Insere ou substitui um quadro-chave próximo (±50 ms) de [localUs]. */
    fun upsert(clip: VideoClip, localUs: Long, transform: Transform): VideoClip {
        val others = clip.keyframes.filter { kotlin.math.abs(it.timeUs - localUs) > 50_000L }
        return clip.copy(keyframes = (others + Keyframe(localUs, transform)).sortedBy { it.timeUs })
    }

    fun removeNear(clip: VideoClip, localUs: Long): VideoClip =
        clip.copy(keyframes = clip.keyframes.filter { kotlin.math.abs(it.timeUs - localUs) > 50_000L })

    fun hasKeyframeNear(clip: VideoClip, localUs: Long): Boolean =
        clip.keyframes.any { kotlin.math.abs(it.timeUs - localUs) <= 50_000L }
}
