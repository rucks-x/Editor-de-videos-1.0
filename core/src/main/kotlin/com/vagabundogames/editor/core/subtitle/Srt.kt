package com.vagabundogames.editor.core.subtitle

data class SubtitleCue(val startUs: Long, val endUs: Long, val text: String)

/** Leitura e escrita de legendas SubRip (.srt). */
object Srt {
    private val timeRegex =
        Regex("""(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})""")

    fun parse(content: String): List<SubtitleCue> {
        val cues = mutableListOf<SubtitleCue>()
        val lines = content.replace("﻿", "").replace("\r\n", "\n").replace('\r', '\n').split('\n')
        var i = 0
        while (i < lines.size) {
            val m = timeRegex.find(lines[i])
            if (m == null) { i++; continue }
            val g = m.groupValues
            val start = toUs(g[1], g[2], g[3], g[4])
            val end = toUs(g[5], g[6], g[7], g[8])
            i++
            val text = StringBuilder()
            while (i < lines.size && lines[i].isNotBlank()) {
                if (text.isNotEmpty()) text.append('\n')
                text.append(lines[i].replace(Regex("<[^>]+>"), "").trim())
                i++
            }
            if (end > start && text.isNotBlank()) cues += SubtitleCue(start, end, text.toString())
        }
        return cues
    }

    fun write(cues: List<SubtitleCue>): String = buildString {
        cues.forEachIndexed { idx, c ->
            append(idx + 1).append('\n')
            append(fmt(c.startUs)).append(" --> ").append(fmt(c.endUs)).append('\n')
            append(c.text).append("\n\n")
        }
    }

    private fun toUs(h: String, m: String, s: String, ms: String): Long {
        val millis = ms.padEnd(3, '0').toLong()
        return ((h.toLong() * 3600 + m.toLong() * 60 + s.toLong()) * 1000 + millis) * 1000
    }

    private fun fmt(us: Long): String {
        val totalMs = us / 1000
        val h = totalMs / 3_600_000
        val m = (totalMs / 60_000) % 60
        val s = (totalMs / 1000) % 60
        val ms = totalMs % 1000
        return "%02d:%02d:%02d,%03d".format(h, m, s, ms)
    }
}
