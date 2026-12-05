package com.vagabundogames.editor.renderer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportSettingsTest {
    @Test
    fun autoBitrateScalesWithResolutionAndCodec() {
        val hd = ExportSettings(1920, 1080, fps = 30)
        val uhd = ExportSettings(3840, 2160, fps = 30)
        assertTrue(uhd.effectiveVideoBitrate > hd.effectiveVideoBitrate)
        val hevc = hd.copy(codec = VideoCodec.H265)
        assertTrue(hevc.effectiveVideoBitrate < hd.effectiveVideoBitrate)
    }

    @Test
    fun manualBitrateWins() {
        assertEquals(5_000_000, ExportSettings(1280, 720, videoBitrate = 5_000_000).effectiveVideoBitrate)
    }

    @Test
    fun estimatedSize() {
        val s = ExportSettings(1280, 720, videoBitrate = 8_000_000, audioBitrate = 0)
        assertEquals(10_000_000L, s.estimatedBytes(10_000_000L))
    }
}
