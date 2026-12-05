package com.vagabundogames.editor.core.ops

import com.vagabundogames.editor.core.model.AudioClip
import com.vagabundogames.editor.core.model.Ids
import com.vagabundogames.editor.core.model.MediaType
import com.vagabundogames.editor.core.model.Project
import com.vagabundogames.editor.core.model.TextItem
import com.vagabundogames.editor.core.model.Transition
import com.vagabundogames.editor.core.model.VideoClip
import com.vagabundogames.editor.core.timeline.TimelineMath

/** Operações puras (não destrutivas) sobre o projeto. Cada uma devolve um novo Project. */
object ProjectOps {

    /** Duração mínima de um trecho (100 ms). */
    const val MIN_CLIP_US = 100_000L

    /** Duração padrão de imagens inseridas. */
    const val DEFAULT_IMAGE_US = 3_000_000L

    /** Limite para esticar imagens. */
    const val IMAGE_MAX_US = 3_600_000_000L

    fun addClips(project: Project, newClips: List<VideoClip>, atIndex: Int = project.clips.size): Project {
        val idx = atIndex.coerceIn(0, project.clips.size)
        val list = project.clips.toMutableList()
        list.addAll(idx, newClips)
        return project.copy(clips = list)
    }

    fun updateClip(project: Project, index: Int, f: (VideoClip) -> VideoClip): Project {
        if (index !in project.clips.indices) return project
        val list = project.clips.toMutableList()
        list[index] = f(list[index])
        return project.copy(clips = list)
    }

    fun deleteClip(project: Project, index: Int): Project {
        if (index !in project.clips.indices) return project
        return clampTexts(project.copy(clips = project.clips.filterIndexed { i, _ -> i != index }))
    }

    fun duplicateClip(project: Project, index: Int): Project {
        if (index !in project.clips.indices) return project
        val copy = project.clips[index].copy(id = Ids.new())
        return addClips(project, listOf(copy), index + 1)
    }

    fun moveClip(project: Project, from: Int, to: Int): Project {
        if (from !in project.clips.indices) return project
        val target = to.coerceIn(0, project.clips.lastIndex)
        if (from == target) return project
        val list = project.clips.toMutableList()
        val item = list.removeAt(from)
        list.add(target, item)
        return project.copy(clips = list)
    }

    /** Divide o clipe [index] no tempo local de saída [localUs]. */
    fun splitClip(project: Project, index: Int, localUs: Long): Project {
        if (index !in project.clips.indices) return project
        val clip = project.clips[index]
        if (localUs < MIN_CLIP_US || clip.outputDurationUs - localUs < MIN_CLIP_US) return project
        val cutSource = clip.sourceTimeAt(localUs)
        val first = clip.copy(
            trimEndUs = cutSource,
            keyframes = clip.keyframes.filter { it.timeUs <= localUs },
            transitionOut = Transition(),
        )
        val second = clip.copy(
            id = Ids.new(),
            trimStartUs = cutSource,
            keyframes = clip.keyframes.filter { it.timeUs >= localUs }
                .map { it.copy(timeUs = it.timeUs - localUs) },
        )
        val list = project.clips.toMutableList()
        list[index] = first
        list.add(index + 1, second)
        return project.copy(clips = list)
    }

    /** Divide o clipe que estiver sob o instante global [timeUs]. */
    fun splitAt(project: Project, timeUs: Long): Project {
        val pos = TimelineMath.positionAt(project.clips, timeUs) ?: return project
        return splitClip(project, pos.index, pos.localUs)
    }

    /** Divide o clipe em todos os tempos de origem informados. */
    fun splitAtSourceTimes(project: Project, index: Int, sourceTimesUs: List<Long>): Project {
        if (index !in project.clips.indices) return project
        val clip = project.clips[index]
        val cuts = sourceTimesUs
            .filter { it > clip.trimStartUs + MIN_CLIP_US && it < clip.trimEndUs - MIN_CLIP_US }
            .sorted()
        if (cuts.isEmpty()) return project
        val pieces = mutableListOf<VideoClip>()
        var start = clip.trimStartUs
        for ((i, c) in (cuts + clip.trimEndUs).withIndex()) {
            pieces += clip.copy(
                id = if (i == 0) clip.id else Ids.new(),
                trimStartUs = start,
                trimEndUs = c,
                keyframes = emptyList(),
                transitionOut = if (i == cuts.size) clip.transitionOut else Transition(),
            )
            start = c
        }
        val list = project.clips.toMutableList()
        list.removeAt(index)
        list.addAll(index, pieces)
        return project.copy(clips = list)
    }

    fun setTrimStart(clip: VideoClip, newStartUs: Long): VideoClip {
        val max = clip.trimEndUs - (MIN_CLIP_US * clip.speed).toLong()
        return clip.copy(trimStartUs = newStartUs.coerceIn(0L, max))
    }

    fun setTrimEnd(clip: VideoClip, newEndUs: Long): VideoClip {
        val min = clip.trimStartUs + (MIN_CLIP_US * clip.speed).toLong()
        return clip.copy(trimEndUs = newEndUs.coerceIn(min, clip.sourceDurationUs))
    }

    /** Remove do clipe tudo antes do instante global [timeUs]. */
    fun trimStartToTime(project: Project, timeUs: Long): Project {
        val pos = TimelineMath.positionAt(project.clips, timeUs) ?: return project
        return updateClip(project, pos.index) { setTrimStart(it, it.sourceTimeAt(pos.localUs)) }
    }

    /** Remove do clipe tudo depois do instante global [timeUs]. */
    fun trimEndToTime(project: Project, timeUs: Long): Project {
        val pos = TimelineMath.positionAt(project.clips, timeUs) ?: return project
        return updateClip(project, pos.index) { setTrimEnd(it, it.sourceTimeAt(pos.localUs)) }
    }

    fun setSpeed(project: Project, index: Int, speed: Float): Project =
        updateClip(project, index) { c ->
            if (c.type == MediaType.IMAGE) c else {
                val s = speed.coerceIn(0.25f, 4f)
                // Mantém quadros-chave proporcionais à nova duração.
                val ratio = c.speed / s
                c.copy(speed = s, keyframes = c.keyframes.map { it.copy(timeUs = (it.timeUs * ratio).toLong()) })
            }
        }

    // ---------- Textos ----------

    fun addText(project: Project, item: TextItem): Project = project.copy(texts = project.texts + clampText(item, project.durationUs))

    fun updateText(project: Project, id: String, f: (TextItem) -> TextItem): Project =
        project.copy(texts = project.texts.map { if (it.id == id) clampText(f(it), project.durationUs) else it })

    fun deleteText(project: Project, id: String): Project = project.copy(texts = project.texts.filter { it.id != id })

    fun moveText(item: TextItem, newStartUs: Long, projectDurationUs: Long): TextItem {
        val d = item.durationUs
        val start = newStartUs.coerceIn(0L, (projectDurationUs - d).coerceAtLeast(0L))
        return item.copy(startUs = start, endUs = start + d)
    }

    fun clampText(item: TextItem, projectDurationUs: Long): TextItem {
        if (projectDurationUs <= 0L) return item
        val start = item.startUs.coerceIn(0L, (projectDurationUs - MIN_CLIP_US).coerceAtLeast(0L))
        val end = item.endUs.coerceIn(start + MIN_CLIP_US, projectDurationUs.coerceAtLeast(start + MIN_CLIP_US))
        return item.copy(startUs = start, endUs = end)
    }

    fun clampTexts(project: Project): Project {
        val d = project.durationUs
        if (d <= 0) return project
        return project.copy(texts = project.texts.filter { it.startUs < d }.map { clampText(it, d) })
    }

    // ---------- Música ----------

    fun addMusic(project: Project, clip: AudioClip): Project = project.copy(music = project.music + clip)

    fun updateMusic(project: Project, id: String, f: (AudioClip) -> AudioClip): Project =
        project.copy(music = project.music.map { if (it.id == id) f(it) else it })

    fun deleteMusic(project: Project, id: String): Project = project.copy(music = project.music.filter { it.id != id })

    /**
     * Lista de faixas de música recortadas para não ultrapassar a duração do vídeo
     * (necessário para que a exportação termine junto com o vídeo).
     */
    fun musicFittedToVideo(project: Project): List<AudioClip> {
        val total = project.durationUs
        if (total <= 0) return emptyList()
        if (project.musicLoop) return project.music.filter { it.durationUs > 0 }
        val out = mutableListOf<AudioClip>()
        var acc = 0L
        for (m in project.music) {
            if (acc >= total) break
            val remaining = total - acc
            val fitted = if (m.durationUs > remaining) m.copy(trimEndUs = m.trimStartUs + remaining) else m
            if (fitted.durationUs >= MIN_CLIP_US) out += fitted
            acc += fitted.durationUs
        }
        return out
    }
}
