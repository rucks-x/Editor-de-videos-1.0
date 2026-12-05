package com.vagabundogames.editor.renderer

import android.app.ActivityManager
import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build

enum class DeviceTier { LOW, MID, HIGH }

/** Detecta capacidades do aparelho: codificadores, resoluções máximas e faixa de desempenho. */
object DeviceCapabilities {

    private val encoders: List<MediaCodecInfo> by lazy {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { it.isEncoder }
    }

    fun hasEncoder(mime: String): Boolean =
        encoders.any { info -> info.supportedTypes.any { it.equals(mime, ignoreCase = true) } }

    fun supportsSize(mime: String, width: Int, height: Int): Boolean = encoders.any { info ->
        info.supportedTypes.any { it.equals(mime, ignoreCase = true) } && runCatching {
            val caps = info.getCapabilitiesForType(mime).videoCapabilities
            caps != null && (caps.isSizeSupported(width, height) || caps.isSizeSupported(height, width))
        }.getOrDefault(false)
    }

    fun isHardware(info: MediaCodecInfo): Boolean =
        if (Build.VERSION.SDK_INT >= 29) info.isHardwareAccelerated else !info.name.startsWith("OMX.google.") && !info.name.startsWith("c2.android.")

    fun tier(context: Context): DeviceTier {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        if (am.isLowRamDevice) return DeviceTier.LOW
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val gb = mi.totalMem / (1024.0 * 1024 * 1024)
        return when {
            gb < 3.5 -> DeviceTier.LOW
            gb < 7.0 -> DeviceTier.MID
            else -> DeviceTier.HIGH
        }
    }

    /** Lado menor da prévia em modo automático. */
    fun autoPreviewShortSide(context: Context): Int = when (tier(context)) {
        DeviceTier.LOW -> 360
        DeviceTier.MID -> 540
        DeviceTier.HIGH -> 720
    }

    fun summary(context: Context): String {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val ram = "%.1f GB".format(mi.totalMem / (1024.0 * 1024 * 1024))
        val codecs = VideoCodec.entries.filter { hasEncoder(it.mime) }.joinToString { it.label }
        return "RAM: $ram • Faixa: ${tier(context)} • Codificadores: $codecs • ABI: ${Build.SUPPORTED_ABIS.firstOrNull()}"
    }
}
