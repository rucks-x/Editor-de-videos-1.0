package com.vagabundogames.editor.core

import com.vagabundogames.editor.core.model.AudioClip
import com.vagabundogames.editor.core.model.AspectRatio
import com.vagabundogames.editor.core.model.Keyframe
import com.vagabundogames.editor.core.model.MediaType
import com.vagabundogames.editor.core.model.Project
import com.vagabundogames.editor.core.model.TextItem
import com.vagabundogames.editor.core.model.Transform
import com.vagabundogames.editor.core.model.Transition
import com.vagabundogames.editor.core.model.TransitionType
import com.vagabundogames.editor.core.model.VideoClip
import com.vagabundogames.editor.core.ops.History
import com.vagabundogames.editor.core.ops.ProjectOps
import com.vagabundogames.editor.core.subtitle.Srt
import com.vagabundogames.editor.core.timeline.Keyframes
import com.vagabundogames.editor.core.timeline.TimelineMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectOpsTest {

    private fun clip(id: String, durS: Int) = VideoClip(
        id = id, uri = "content://$id", type = MediaType.VIDEO, sourceDurationUs = durS * 1_000_000L,
    )

    private fun project(vararg clips: VideoClip) = Project(id = "p", name = "teste", clips = clips.toList())

    @Test
    fun splitCreatesTwoClipsWithSameTotalDuration() {
        val p = project(clip("a", 10))
        val r = ProjectOps.splitAt(p, 4_000_000L)
        assertEquals(2, r.clips.size)
        assertEquals(4_000_000L, r.clips[0].outputDurationUs)
        assertEquals(6_000_000L, r.clips[1].outputDurationUs)
        assertEquals(p.durationUs, r.durationUs)
        assertEquals(4_000_000L, r.clips[1].trimStartUs)
    }

    @Test
    fun splitRespectsSpeed() {
        val p = ProjectOps.setSpeed(project(clip("a", 10)), 0, 2f) // 5 s na saída
        assertEquals(5_000_000L, p.durationUs)
        val r = ProjectOps.splitAt(p, 1_000_000L)
        assertEquals(2_000_000L, r.clips[1].trimStartUs)
        assertEquals(5_000_000L, r.durationUs)
    }

    @Test
    fun splitAtEdgeIsIgnored() {
        val p = project(clip("a", 10))
        assertEquals(1, ProjectOps.splitAt(p, 50_000L).clips.size)
    }

    @Test
    fun splitDividesKeyframes() {
        val c = clip("a", 10).copy(
            keyframes = listOf(Keyframe(1_000_000L, Transform(scale = 1f)), Keyframe(8_000_000L, Transform(scale = 2f))),
        )
        val r = ProjectOps.splitAt(project(c), 5_000_000L)
        assertEquals(1, r.clips[0].keyframes.size)
        assertEquals(3_000_000L, r.clips[1].keyframes[0].timeUs)
    }

    @Test
    fun positionAndTrim() {
        val p = project(clip("a", 3), clip("b", 4))
        val pos = TimelineMath.positionAt(p.clips, 3_500_000L)
        assertNotNull(pos)
        assertEquals(1, pos!!.index)
        assertEquals(500_000L, pos.localUs)
        val t = ProjectOps.trimStartToTime(p, 3_500_000L)
        assertEquals(500_000L, t.clips[1].trimStartUs)
        val e = ProjectOps.trimEndToTime(p, 1_000_000L)
        assertEquals(1_000_000L, e.clips[0].trimEndUs)
    }

    @Test
    fun trimIsClamped() {
        val c = clip("a", 5)
        assertEquals(5_000_000L, ProjectOps.setTrimEnd(c, 99_000_000L).trimEndUs)
        assertEquals(0L, ProjectOps.setTrimStart(c, -10L).trimStartUs)
        assertTrue(ProjectOps.setTrimStart(c, 5_000_000L).trimmedDurationUs >= ProjectOps.MIN_CLIP_US)
    }

    @Test
    fun moveDeleteDuplicate() {
        val p = project(clip("a", 1), clip("b", 1), clip("c", 1))
        assertEquals(listOf("b", "c", "a"), ProjectOps.moveClip(p, 0, 2).clips.map { it.id })
        assertEquals(listOf("a", "c"), ProjectOps.deleteClip(p, 1).clips.map { it.id })
        assertEquals(4, ProjectOps.duplicateClip(p, 0).clips.size)
    }

    @Test
    fun transitionsAreEvaluatedAroundBoundary() {
        val a = clip("a", 2).copy(transitionOut = Transition(TransitionType.FADE_BLACK, 1_000_000L))
        val clips = listOf(a, clip("b", 2))
        assertNull(TimelineMath.transitionAt(clips, 1_000_000L))
        val out = TimelineMath.transitionAt(clips, 1_750_000L)!!
        assertTrue(out.outgoing)
        assertEquals(0.5f, out.amount, 0.01f)
        val inc = TimelineMath.transitionAt(clips, 2_250_000L)!!
        assertFalse(inc.outgoing)
        assertEquals(0.5f, inc.amount, 0.01f)
    }

    @Test
    fun keyframeInterpolation() {
        val c = clip("a", 4).copy(
            keyframes = listOf(Keyframe(0, Transform(scale = 1f)), Keyframe(2_000_000L, Transform(scale = 3f))),
        )
        assertEquals(1f, Keyframes.evaluate(c, 0).scale, 0.001f)
        assertEquals(2f, Keyframes.evaluate(c, 1_000_000L).scale, 0.001f)
        assertEquals(3f, Keyframes.evaluate(c, 3_000_000L).scale, 0.001f)
    }

    @Test
    fun historyUndoRedo() {
        var h = History<Int>()
        h = h.record(1)
        h = h.record(2)
        val (h2, prev) = h.undo(3)!!
        assertEquals(2, prev)
        val (h3, next) = h2.redo(prev)!!
        assertEquals(3, next)
        assertTrue(h3.canUndo)
        assertFalse(h3.canRedo)
    }

    @Test
    fun musicIsFittedToVideo() {
        val p = project(clip("a", 10)).copy(
            music = listOf(AudioClip("m", "u", "m", 30_000_000L)),
        )
        val fitted = ProjectOps.musicFittedToVideo(p)
        assertEquals(10_000_000L, fitted.sumOf { it.durationUs })
    }

    @Test
    fun textsAreClamped() {
        val p = project(clip("a", 5))
        val r = ProjectOps.addText(p, TextItem("t", "Olá", 4_000_000L, 9_000_000L))
        assertEquals(5_000_000L, r.texts[0].endUs)
        val del = ProjectOps.deleteClip(r, 0)
        assertEquals(1, del.texts.size) // projeto vazio não descarta textos
    }

    @Test
    fun srtRoundTrip() {
        val srt = "1\n00:00:01,500 --> 00:00:03,000\nOlá <i>mundo</i>\n\n2\n00:01:00,000 --> 00:01:02,250\nLinha 1\nLinha 2\n"
        val cues = Srt.parse(srt)
        assertEquals(2, cues.size)
        assertEquals(1_500_000L, cues[0].startUs)
        assertEquals("Olá mundo", cues[0].text)
        assertEquals("Linha 1\nLinha 2", cues[1].text)
        assertEquals(cues, Srt.parse(Srt.write(cues)))
    }

    @Test
    fun aspectSizes() {
        assertEquals(Pair(1920, 1080), AspectRatio.R16_9.sizeForShortSide(1080))
        assertEquals(Pair(1080, 1920), AspectRatio.R9_16.sizeForShortSide(1080))
        assertEquals(Pair(640, 360), AspectRatio.R16_9.sizeForShortSide(360))
        val (w, h) = AspectRatio.R21_9.sizeForShortSide(1080)
        assertEquals(0, w % 2); assertEquals(0, h % 2)
    }

    @Test
    fun sceneSplit() {
        val p = project(clip("a", 10))
        val r = ProjectOps.splitAtSourceTimes(p, 0, listOf(2_000_000L, 7_000_000L, 9_990_000L))
        assertEquals(3, r.clips.size)
        assertEquals(p.durationUs, r.durationUs)
    }
}
