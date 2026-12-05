package com.vagabundogames.editor.core.model

/** Proporções de tela suportadas pelo projeto. */
enum class AspectRatio(val w: Int, val h: Int, val label: String) {
    R16_9(16, 9, "16:9"),
    R9_16(9, 16, "9:16"),
    R1_1(1, 1, "1:1"),
    R4_5(4, 5, "4:5"),
    R4_3(4, 3, "4:3"),
    R21_9(21, 9, "21:9");

    val ratio: Float get() = w.toFloat() / h.toFloat()

    /** Dimensões (pares) cujo lado menor é [shortSide]. Ex.: 1080 em 9:16 -> 1080x1920. */
    fun sizeForShortSide(shortSide: Int): Pair<Int, Int> {
        val (width, height) = if (w >= h) {
            Pair(shortSide * w / h.toFloat(), shortSide.toFloat())
        } else {
            Pair(shortSide.toFloat(), shortSide * h / w.toFloat())
        }
        return Pair(even(width), even(height))
    }

    companion object {
        fun even(v: Float): Int {
            val i = Math.round(v)
            return if (i % 2 == 0) i else i + 1
        }
    }
}

enum class MediaType { VIDEO, IMAGE }

enum class FitMode { FIT, FILL }

enum class FilterType(val label: String) {
    NONE("Nenhum"),
    MONO("P&B"),
    SEPIA("Sépia"),
    VINTAGE("Vintage"),
    COOL("Frio"),
    WARM("Quente"),
    DRAMA("Drama"),
    FADED("Desbotado"),
    INVERT("Negativo"),
}

enum class TransitionType(val label: String) {
    NONE("Nenhuma"),
    FADE_BLACK("Fade preto"),
    FADE_WHITE("Fade branco"),
    ZOOM("Zoom"),
    SLIDE("Deslizar"),
}

data class ColorAdjust(
    /** -1..1 */
    val brightness: Float = 0f,
    /** -1..1 */
    val contrast: Float = 0f,
    /** -100..100 */
    val saturation: Float = 0f,
    /** -180..180 graus */
    val hue: Float = 0f,
    /** -100..100 */
    val lightness: Float = 0f,
) {
    val isIdentity: Boolean
        get() = brightness == 0f && contrast == 0f && saturation == 0f && hue == 0f && lightness == 0f
}

/** Transformação geométrica do quadro. offsets em fração da largura/altura do quadro. */
data class Transform(
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val rotation: Float = 0f,
) {
    val isIdentity: Boolean
        get() = scale == 1f && offsetX == 0f && offsetY == 0f && rotation == 0f
}

/** Quadro-chave; [timeUs] é relativo ao início do clipe na saída (já considerando velocidade). */
data class Keyframe(
    val timeUs: Long,
    val transform: Transform,
)

data class Transition(
    val type: TransitionType = TransitionType.NONE,
    val durationUs: Long = 600_000L,
)

data class VideoClip(
    val id: String,
    val uri: String,
    val type: MediaType,
    val name: String = "",
    /** Duração da mídia de origem. Para imagens é um limite alto que permite esticar o clipe. */
    val sourceDurationUs: Long,
    val width: Int = 0,
    val height: Int = 0,
    val hasAudio: Boolean = true,
    val trimStartUs: Long = 0L,
    val trimEndUs: Long = sourceDurationUs,
    val speed: Float = 1f,
    val volume: Float = 1f,
    val muted: Boolean = false,
    val color: ColorAdjust = ColorAdjust(),
    val filter: FilterType = FilterType.NONE,
    val filterIntensity: Float = 1f,
    val fit: FitMode = FitMode.FIT,
    val transform: Transform = Transform(),
    val keyframes: List<Keyframe> = emptyList(),
    /** Transição aplicada na passagem deste clipe para o próximo. */
    val transitionOut: Transition = Transition(),
    /** Arquivo proxy (baixa resolução) usado somente na prévia. */
    val proxyPath: String? = null,
) {
    val trimmedDurationUs: Long get() = trimEndUs - trimStartUs
    val outputDurationUs: Long get() = (trimmedDurationUs / speed.toDouble()).toLong()

    /** Converte tempo local de saída (0..outputDuration) em tempo da mídia de origem. */
    fun sourceTimeAt(localOutputUs: Long): Long =
        trimStartUs + (localOutputUs * speed.toDouble()).toLong()
}

data class AudioClip(
    val id: String,
    val uri: String,
    val name: String,
    val sourceDurationUs: Long,
    val trimStartUs: Long = 0L,
    val trimEndUs: Long = sourceDurationUs,
    val volume: Float = 1f,
) {
    val durationUs: Long get() = trimEndUs - trimStartUs
}

data class TextItem(
    val id: String,
    val text: String,
    val startUs: Long,
    val endUs: Long,
    /** Centro do texto, 0..1 da largura/altura. */
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    /** Altura da fonte como fração da altura do quadro. */
    val size: Float = 0.06f,
    val color: Int = 0xFFFFFFFF.toInt(),
    val background: Boolean = false,
    val bold: Boolean = true,
    val fade: Boolean = true,
    val isSubtitle: Boolean = false,
) {
    val durationUs: Long get() = endUs - startUs
}

data class Project(
    val id: String,
    val name: String,
    val aspect: AspectRatio = AspectRatio.R16_9,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val clips: List<VideoClip> = emptyList(),
    val music: List<AudioClip> = emptyList(),
    val musicLoop: Boolean = false,
    val texts: List<TextItem> = emptyList(),
) {
    val durationUs: Long get() = clips.sumOf { it.outputDurationUs }
}
