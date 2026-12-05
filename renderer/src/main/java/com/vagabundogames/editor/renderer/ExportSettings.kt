package com.vagabundogames.editor.renderer

import android.media.MediaCodecInfo
import androidx.media3.common.MimeTypes

enum class VideoCodec(val mime: String, val label: String, val efficiency: Float) {
    H264(MimeTypes.VIDEO_H264, "H.264 (AVC)", 1f),
    H265(MimeTypes.VIDEO_H265, "H.265 (HEVC)", 0.6f),
    AV1(MimeTypes.VIDEO_AV1, "AV1", 0.5f),
}

enum class Compression(val label: String, val bitrateMode: Int) {
    VBR("Variável (menor arquivo)", MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR),
    CBR("Constante (streaming)", MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR),
}

enum class QualityPreset(val label: String, val factor: Float) {
    LOW("Econômica", 0.5f),
    MEDIUM("Recomendada", 1f),
    HIGH("Alta", 1.6f),
}

enum class OutputFormat(val label: String, val extension: String, val mime: String) {
    MP4("MP4", "mp4", MimeTypes.VIDEO_MP4),
}

enum class Destination { GALLERY, CUSTOM }

data class ResolutionOption(val label: String, val shortSide: Int)

val RESOLUTIONS = listOf(
    ResolutionOption("360p", 360),
    ResolutionOption("480p", 480),
    ResolutionOption("720p", 720),
    ResolutionOption("1080p", 1080),
    ResolutionOption("1440p", 1440),
    ResolutionOption("4K", 2160),
    ResolutionOption("8K", 4320),
)

data class ExportSettings(
    val width: Int,
    val height: Int,
    val fps: Int = 30,
    /** 0 = automático */
    val videoBitrate: Int = 0,
    val codec: VideoCodec = VideoCodec.H264,
    val compression: Compression = Compression.VBR,
    val quality: QualityPreset = QualityPreset.MEDIUM,
    val audioBitrate: Int = 192_000,
    val format: OutputFormat = OutputFormat.MP4,
    val fileName: String = "video",
    val destination: Destination = Destination.GALLERY,
    /** URI escolhido pelo usuário (SAF) quando destination = CUSTOM. */
    val customUri: String? = null,
) {
    /** Bitrate efetivo: manual ou estimado por pixels × fps × eficiência do codec. */
    val effectiveVideoBitrate: Int
        get() = if (videoBitrate > 0) videoBitrate else {
            val bpp = 0.1f * codec.efficiency * quality.factor
            (width.toLong() * height * fps * bpp).toInt().coerceIn(500_000, 200_000_000)
        }

    fun estimatedBytes(durationUs: Long): Long =
        ((effectiveVideoBitrate + audioBitrate).toLong() * durationUs / 1_000_000L) / 8
}
