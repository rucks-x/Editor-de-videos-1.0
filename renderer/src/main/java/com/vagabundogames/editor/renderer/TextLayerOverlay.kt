package com.vagabundogames.editor.renderer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlaySettings
import com.vagabundogames.editor.core.model.TextItem
import kotlin.math.max
import kotlin.math.min

/**
 * Desenha todos os textos/legendas ativos em um único bitmap transparente do tamanho do quadro.
 * O bitmap só é redesenhado quando o conjunto de textos visíveis (ou a opacidade) muda.
 */
@UnstableApi
class TextLayerOverlay(private val texts: List<TextItem>) : BitmapOverlay() {

    private var frameW = 16
    private var frameH = 16
    private var bitmap: Bitmap? = null
    private var lastKey: String? = null
    private var drawScale = 1f
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 0, 0, 0) }

    override fun configure(videoSize: Size) {
        super.configure(videoSize)
        frameW = max(2, videoSize.width)
        frameH = max(2, videoSize.height)
        // Limita o bitmap a 1920 px no lado maior para economizar memória em 4K/8K.
        drawScale = min(1f, 1920f / max(frameW, frameH))
        bitmap = null
        lastKey = null
    }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        val s = 1f / drawScale
        return OverlaySettings.Builder().setScale(s, s).build()
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val bw = max(2, (frameW * drawScale).toInt())
        val bh = max(2, (frameH * drawScale).toInt())
        val bmp = bitmap ?: Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888).also { bitmap = it }
        val active = texts.filter { presentationTimeUs >= it.startUs && presentationTimeUs < it.endUs }
        val alphas = active.map { alphaAt(it, presentationTimeUs) }
        val key = active.indices.joinToString("|") { "${active[it].id}:${(alphas[it] * 20).toInt()}" }
        if (key == lastKey) return bmp
        lastKey = key
        bmp.eraseColor(Color.TRANSPARENT)
        if (active.isNotEmpty()) {
            val canvas = Canvas(bmp)
            active.forEachIndexed { i, t -> drawText(canvas, t, alphas[i], bw, bh) }
        }
        return bmp
    }

    private fun alphaAt(t: TextItem, timeUs: Long): Float {
        if (!t.fade) return 1f
        val fade = min(300_000L, t.durationUs / 3).coerceAtLeast(1L)
        val fromStart = (timeUs - t.startUs).toFloat() / fade
        val toEnd = (t.endUs - timeUs).toFloat() / fade
        return min(1f, min(fromStart, toEnd)).coerceIn(0f, 1f)
    }

    private fun drawText(canvas: Canvas, t: TextItem, alpha: Float, w: Int, h: Int) {
        TextRenderer.draw(canvas, t, alpha, w, h, paint, bgPaint)
    }
}

/** Desenho de texto compartilhado entre a exportação e a miniatura/prévia. */
object TextRenderer {
    fun draw(canvas: Canvas, t: TextItem, alpha: Float, w: Int, h: Int, paint: TextPaint, bgPaint: Paint) {
        if (t.text.isBlank() || alpha <= 0f) return
        paint.textSize = max(8f, t.size * h)
        paint.typeface = if (t.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        paint.color = t.color
        paint.alpha = (Color.alpha(t.color) * alpha).toInt()
        if (!t.background) paint.setShadowLayer(paint.textSize * 0.12f, 0f, paint.textSize * 0.05f, Color.argb((180 * alpha).toInt(), 0, 0, 0))
        else paint.clearShadowLayer()
        val maxWidth = (w * 0.9f).toInt().coerceAtLeast(1)
        val layout = StaticLayout.Builder.obtain(t.text, 0, t.text.length, paint, maxWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .build()
        var lineMax = 0f
        for (i in 0 until layout.lineCount) lineMax = max(lineMax, layout.getLineWidth(i))
        val cx = t.x * w
        val cy = t.y * h
        val top = (cy - layout.height / 2f).coerceIn(0f, (h - layout.height).toFloat().coerceAtLeast(0f))
        val left = cx - maxWidth / 2f
        if (t.background) {
            val pad = paint.textSize * 0.3f
            bgPaint.alpha = (150 * alpha).toInt()
            canvas.drawRoundRect(
                RectF(cx - lineMax / 2 - pad, top - pad * 0.6f, cx + lineMax / 2 + pad, top + layout.height + pad * 0.6f),
                pad, pad, bgPaint,
            )
        }
        canvas.save()
        canvas.translate(left, top)
        layout.draw(canvas)
        canvas.restore()
    }
}
