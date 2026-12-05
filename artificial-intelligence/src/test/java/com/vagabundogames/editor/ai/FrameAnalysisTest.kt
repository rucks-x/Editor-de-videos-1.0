package com.vagabundogames.editor.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameAnalysisTest {
    private fun solid(color: Int, n: Int = 100) = IntArray(n) { color }

    @Test
    fun detectsHardCut() {
        val dark = FrameAnalysis.histogram(solid(0xFF101010.toInt()))
        val bright = FrameAnalysis.histogram(solid(0xFFF0F0F0.toInt()))
        val hists = listOf(dark, dark, dark, dark, bright, bright, bright)
        val times = LongArray(hists.size - 1) { (it + 1) * 500_000L }
        val d = FloatArray(hists.size - 1) { FrameAnalysis.distance(hists[it], hists[it + 1]) }
        val cuts = FrameAnalysis.detectCuts(times, d, 0.5f, 800_000L)
        assertEquals(listOf(2_000_000L), cuts)
    }

    @Test
    fun autoCorrectionBrightensDarkFrames() {
        val (b, _, _) = FrameAnalysis.autoCorrection(FrameAnalysis.levels(solid(0xFF202020.toInt())))
        assertTrue(b > 0f)
    }
}
