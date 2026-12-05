package com.vagabundogames.editor.renderer

import android.net.Uri
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.google.common.collect.ImmutableList
import com.vagabundogames.editor.audio.AudioEffects
import com.vagabundogames.editor.core.model.AudioClip
import com.vagabundogames.editor.core.model.FitMode
import com.vagabundogames.editor.core.model.MediaType
import com.vagabundogames.editor.core.model.Project
import com.vagabundogames.editor.core.model.VideoClip
import com.vagabundogames.editor.core.ops.ProjectOps
import com.vagabundogames.editor.effects.ClipEffects
import com.vagabundogames.editor.transitions.TransitionLooks
import java.io.File

/** Destino da composição: a mesma descrição gera a prévia e o arquivo exportado. */
data class RenderTarget(
    val width: Int,
    val height: Int,
    val fps: Int? = null,
    val forPreview: Boolean,
    val useProxies: Boolean = false,
)

/**
 * Converte o modelo do projeto (não destrutivo) em uma [Composition] do Media3.
 * Prévia e exportação usam exatamente o mesmo pipeline de efeitos; muda apenas a resolução.
 */
@UnstableApi
object CompositionFactory {

    fun build(project: Project, target: RenderTarget): Composition? {
        if (project.clips.isEmpty()) return null
        val items = project.clips.map { editedItem(it, target) }
        val sequences = mutableListOf(EditedMediaItemSequence(items, false))
        val music = ProjectOps.musicFittedToVideo(project)
        if (music.isNotEmpty()) {
            sequences += EditedMediaItemSequence(music.map(::musicItem), project.musicLoop)
        }

        val compositionEffects = mutableListOf<Effect>()
        val clips = project.clips
        val needsGeometry = clips.any { !it.transform.isIdentity || it.keyframes.isNotEmpty() } ||
            clips.any { TransitionLooks.affectsGeometry(it.transitionOut.type) }
        if (needsGeometry) {
            compositionEffects += TimelineGeometryEffect(clips, target.width.toFloat() / target.height)
        }
        if (clips.any { TransitionLooks.affectsColor(it.transitionOut.type) }) {
            compositionEffects += TimelineColorEffect(clips)
        }
        if (project.texts.isNotEmpty()) {
            compositionEffects += OverlayEffect(ImmutableList.of<TextureOverlay>(TextLayerOverlay(project.texts)))
        }
        if (!target.forPreview && target.fps != null && target.fps > 0) {
            compositionEffects += FrameDropEffect.createDefaultFrameDropEffect(target.fps.toFloat())
        }

        return Composition.Builder(sequences)
            .setEffects(Effects(emptyList(), compositionEffects))
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .experimentalSetForceAudioTrack(true)
            .build()
    }

    private fun editedItem(clip: VideoClip, target: RenderTarget): EditedMediaItem {
        val layout = if (clip.fit == FitMode.FILL) Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP else Presentation.LAYOUT_SCALE_TO_FIT
        val video = mutableListOf<Effect>()
        val audio = mutableListOf<AudioProcessor>()

        val gain = if (clip.muted) 0f else clip.volume
        AudioEffects.volume(gain)?.let { audio += it }

        if (clip.type == MediaType.IMAGE) {
            video += Presentation.createForWidthAndHeight(target.width, target.height, layout)
            video += ClipEffects.colorEffects(clip)
            val mediaItem = MediaItem.Builder()
                .setUri(Uri.parse(clip.uri))
                .setImageDurationMs((clip.trimmedDurationUs / 1000).coerceAtLeast(100))
                .build()
            return EditedMediaItem.Builder(mediaItem)
                .setFrameRate(30)
                .setEffects(Effects(audio, video))
                .build()
        }

        if (clip.speed != 1f) {
            if (clip.hasAudio) {
                AudioEffects.speed(clip.speed)?.let { (proc, effect) ->
                    audio += proc
                    video += effect
                }
            } else {
                video += SpeedChangeEffect(clip.speed)
            }
        }
        video += Presentation.createForWidthAndHeight(target.width, target.height, layout)
        video += ClipEffects.colorEffects(clip)

        val proxy = clip.proxyPath?.let { File(it) }
        val uri = if (target.forPreview && target.useProxies && proxy != null && proxy.exists()) {
            Uri.fromFile(proxy)
        } else {
            Uri.parse(clip.uri)
        }
        val mediaItem = MediaItem.Builder()
            .setUri(uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(clip.trimStartUs / 1000)
                    .setEndPositionMs(clip.trimEndUs / 1000)
                    .build(),
            )
            .build()
        return EditedMediaItem.Builder(mediaItem)
            .setDurationUs(clip.sourceDurationUs.coerceAtLeast(1))
            .setEffects(Effects(audio, video))
            .build()
    }

    private fun musicItem(m: AudioClip): EditedMediaItem {
        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(m.uri))
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(m.trimStartUs / 1000)
                    .setEndPositionMs(m.trimEndUs / 1000)
                    .build(),
            )
            .build()
        val audio = listOfNotNull(AudioEffects.volume(m.volume))
        return EditedMediaItem.Builder(mediaItem)
            .setRemoveVideo(true)
            .setDurationUs(m.sourceDurationUs.coerceAtLeast(1))
            .setEffects(Effects(audio, emptyList()))
            .build()
    }
}
