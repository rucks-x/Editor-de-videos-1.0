package com.vagabundogames.editor.core

object TimeFormat {
    /** Formata microssegundos como m:ss.d */
    fun short(us: Long): String {
        val totalTenths = (us.coerceAtLeast(0) / 100_000)
        val tenths = totalTenths % 10
        val totalSec = totalTenths / 10
        val s = totalSec % 60
        val m = totalSec / 60
        return "%d:%02d.%d".format(m, s, tenths)
    }

    fun clock(us: Long): String {
        val totalSec = us.coerceAtLeast(0) / 1_000_000
        val s = totalSec % 60
        val m = (totalSec / 60) % 60
        val h = totalSec / 3600
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }
}
