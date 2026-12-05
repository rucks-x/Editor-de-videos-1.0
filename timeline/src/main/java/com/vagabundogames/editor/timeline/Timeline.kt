package com.vagabundogames.editor.timeline

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.vagabundogames.editor.core.TimeFormat
import com.vagabundogames.editor.core.model.MediaType
import com.vagabundogames.editor.core.model.Project
import com.vagabundogames.editor.core.model.TransitionType
import com.vagabundogames.editor.core.model.VideoClip
import com.vagabundogames.editor.core.timeline.TimelineMath
import com.vagabundogames.editor.renderer.ThumbnailCache
import kotlin.math.roundToInt

private val VIDEO_H = 58.dp
private val TEXT_H = 30.dp
private val MUSIC_H = 30.dp
private val RULER_H = 22.dp

/**
 * Linha do tempo multifaixas com agulha fixa no centro (estilo editores móveis):
 * arrastar horizontalmente navega, pinça com dois dedos aplica zoom,
 * toque seleciona, toque longo + arrastar reordena/move e as alças laterais cortam.
 */
@Composable
fun Timeline(
    project: Project,
    positionUs: Long,
    pxPerSecond: Float,
    selection: Selection,
    callbacks: TimelineCallbacks,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val currentPosition by rememberUpdatedState(positionUs)
    val currentPx by rememberUpdatedState(pxPerSecond)
    val cb by rememberUpdatedState(callbacks)
    val durationUs = project.durationUs
    val currentDuration by rememberUpdatedState(durationUs)

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { cb.onSelect(Selection.None) })
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var pos = currentPosition
                    var slopPassed = false
                    var accum = 0f
                    var moved = false
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.any { it.isConsumed }) break
                        val zoom = event.calculateZoom()
                        val pan = event.calculatePan()
                        if (!slopPassed) {
                            accum += kotlin.math.abs(pan.x)
                            if (accum > viewConfiguration.touchSlop || zoom != 1f) slopPassed = true
                        }
                        if (slopPassed) {
                            if (zoom != 1f) cb.onZoom(zoom)
                            if (pan.x != 0f) {
                                moved = true
                                pos = (pos - (pan.x / currentPx * 1_000_000f).toLong()).coerceIn(0L, currentDuration)
                                cb.onScrub(pos)
                            }
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                        if (event.changes.none { it.pressed }) break
                    }
                    if (moved) cb.onScrubEnd()
                }
            },
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val center = widthPx / 2f
        fun xOf(us: Long): Float = center + (us - positionUs) / 1_000_000f * pxPerSecond
        fun pxToDp(px: Float) = with(density) { px.toDp() }

        Column(Modifier.fillMaxWidth()) {
            Ruler(positionUs, pxPerSecond, widthPx, durationUs)
            // ---- Faixa de vídeo ----
            Box(Modifier.fillMaxWidth().height(VIDEO_H).padding(vertical = 3.dp)) {
                if (project.clips.isEmpty()) {
                    Text(
                        "Adicione mídias para começar",
                        Modifier.align(Alignment.Center),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                VideoTrack(project, ::xOf, ::pxToDp, widthPx, pxPerSecond, selection, cb)
            }
            // ---- Faixa de textos/legendas ----
            Box(Modifier.fillMaxWidth().height(TEXT_H).padding(vertical = 2.dp)) {
                project.texts.forEach { t ->
                    val x = xOf(t.startUs)
                    val w = t.durationUs / 1_000_000f * pxPerSecond
                    if (x + w < 0 || x > widthPx) return@forEach
                    TimedBlock(
                        id = t.id,
                        label = t.text.replace('\n', ' '),
                        icon = { Icon(Icons.Default.TextFields, null, Modifier.size(14.dp), tint = Color.White) },
                        x = x, widthPx = w, color = if (t.isSubtitle) Color(0xFF00897B) else Color(0xFFFF8F00),
                        selected = selection == Selection.Text(t.id),
                        pxPerSecond = pxPerSecond,
                        pxToDp = ::pxToDp,
                        onTap = { cb.onSelect(Selection.Text(t.id)) },
                        onBegin = cb.onGestureBegin, onEnd = cb.onGestureEnd,
                        onMove = { d -> cb.onMoveText(t.id, d) },
                        onTrim = { e, d -> cb.onTrimText(t.id, e, d) },
                    )
                }
            }
            // ---- Faixa de música ----
            Box(Modifier.fillMaxWidth().height(MUSIC_H).padding(vertical = 2.dp)) {
                var acc = 0L
                project.music.forEach { m ->
                    val start = acc
                    acc += m.durationUs
                    val x = xOf(start)
                    val w = m.durationUs / 1_000_000f * pxPerSecond
                    if (x + w < 0 || x > widthPx) return@forEach
                    TimedBlock(
                        id = m.id,
                        label = m.name,
                        icon = { Icon(Icons.Default.MusicNote, null, Modifier.size(14.dp), tint = Color.White) },
                        x = x, widthPx = w, color = Color(0xFF5E35B1),
                        selected = selection == Selection.Music(m.id),
                        pxPerSecond = pxPerSecond,
                        pxToDp = ::pxToDp,
                        onTap = { cb.onSelect(Selection.Music(m.id)) },
                        onBegin = {}, onEnd = {}, onMove = null, onTrim = null,
                    )
                }
            }
        }
        // Agulha (playhead)
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .width(2.dp)
                .fillMaxHeight()
                .background(Color.White),
        )
    }
}

@Composable
private fun VideoTrack(
    project: Project,
    xOf: (Long) -> Float,
    pxToDp: (Float) -> androidx.compose.ui.unit.Dp,
    viewportPx: Float,
    pxPerSecond: Float,
    selection: Selection,
    cb: TimelineCallbacks,
) {
    val clips = project.clips
    val starts = TimelineMath.clipStarts(clips)
    var dragIndex by remember { mutableIntStateOf(-1) }
    var dragDx by remember { mutableFloatStateOf(0f) }
    val pps by rememberUpdatedState(pxPerSecond)
    val clipsState by rememberUpdatedState(clips)

    clips.forEachIndexed { index, clip ->
        val x = xOf(starts[index])
        val w = clip.outputDurationUs / 1_000_000f * pxPerSecond
        val dragging = dragIndex == index
        if (!dragging && (x + w < 0 || x > viewportPx)) return@forEachIndexed
        val selected = selection == Selection.Clip(clip.id)
        Box(
            Modifier
                .zIndex(if (dragging) 2f else if (selected) 1f else 0f)
                .offset { IntOffset((x + if (dragging) dragDx else 0f).roundToInt(), 0) }
                .width(pxToDp(w))
                .fillMaxHeight()
                .padding(horizontal = 1.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF263238))
                .then(if (selected) Modifier.border(2.dp, Color.White, RoundedCornerShape(6.dp)) else Modifier)
                .pointerInput(clip.id) {
                    detectTapGestures(onTap = { cb.onSelect(Selection.Clip(clip.id)) })
                }
                .pointerInput(clip.id) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { dragIndex = clipsState.indexOfFirst { it.id == clip.id }; dragDx = 0f },
                        onDragEnd = {
                            val from = dragIndex
                            if (from >= 0) {
                                val list = clipsState
                                val st = TimelineMath.clipStarts(list)
                                val centerUs = st[from] + list[from].outputDurationUs / 2 +
                                    (dragDx / pps * 1_000_000f).toLong()
                                var to = list.lastIndex
                                for (i in list.indices) {
                                    if (centerUs < st[i] + list[i].outputDurationUs) { to = i; break }
                                }
                                if (centerUs < 0) to = 0
                                if (to != from) cb.onMoveClip(from, to)
                            }
                            dragIndex = -1; dragDx = 0f
                        },
                        onDragCancel = { dragIndex = -1; dragDx = 0f },
                        onDrag = { change, amount -> change.consume(); dragDx += amount.x },
                    )
                },
        ) {
            ClipThumbs(clip, w, x, viewportPx, pxPerSecond, pxToDp)
            Row(Modifier.align(Alignment.BottomStart).padding(3.dp)) {
                Text(
                    TimeFormat.short(clip.outputDurationUs) + if (clip.speed != 1f) "  ${clip.speed}x" else "",
                    color = Color.White,
                    fontSize = 9.sp,
                    modifier = Modifier.background(Color(0x99000000), RoundedCornerShape(3.dp)).padding(horizontal = 3.dp),
                )
            }
            if (selected) {
                TrimHandle(Modifier.align(Alignment.CenterStart), clip.id, Edge.START, pps, cb.onGestureBegin, cb.onGestureEnd) { e, d ->
                    cb.onTrimClip(clipsState.indexOfFirst { it.id == clip.id }, e, d)
                }
                TrimHandle(Modifier.align(Alignment.CenterEnd), clip.id, Edge.END, pps, cb.onGestureBegin, cb.onGestureEnd) { e, d ->
                    cb.onTrimClip(clipsState.indexOfFirst { it.id == clip.id }, e, d)
                }
            }
        }
    }
    // Botões de transição entre clipes
    for (i in 0 until clips.lastIndex) {
        val bx = xOf(starts[i + 1])
        if (bx < -20 || bx > viewportPx + 20) continue
        val type = clips[i].transitionOut.type
        val sel = selection == Selection.TransitionAt(i)
        Box(
            Modifier
                .zIndex(3f)
                .offset { IntOffset((bx - 11.dp.toPx()).roundToInt(), 16.dp.roundToPx()) }
                .size(22.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(if (type != TransitionType.NONE || sel) MaterialTheme.colorScheme.primary else Color.White)
                .pointerInput(i) { detectTapGestures(onTap = { cb.onSelect(Selection.TransitionAt(i)) }) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (type == TransitionType.NONE) Icons.Default.Add else Icons.Default.SwapHoriz,
                contentDescription = "Transição",
                tint = if (type != TransitionType.NONE || sel) MaterialTheme.colorScheme.onPrimary else Color.Black,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun TrimHandle(
    modifier: Modifier,
    key: String,
    edge: Edge,
    pxPerSecond: Float,
    onBegin: () -> Unit,
    onEnd: () -> Unit,
    onTrim: (Edge, Long) -> Unit,
) {
    val pps by rememberUpdatedState(pxPerSecond)
    val trim by rememberUpdatedState(onTrim)
    Box(
        modifier
            .width(16.dp)
            .fillMaxHeight()
            .background(Color.White)
            .pointerInput(key, edge) {
                var acc = 0f
                detectHorizontalDragGestures(
                    onDragStart = { acc = 0f; onBegin() },
                    onDragEnd = { onEnd() },
                    onDragCancel = { onEnd() },
                    onHorizontalDrag = { change, dx ->
                        change.consume()
                        acc += dx
                        trim(edge, (acc / pps * 1_000_000f).toLong())
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.width(3.dp).height(18.dp).background(Color.DarkGray, RoundedCornerShape(2.dp)))
    }
}

@Composable
private fun ClipThumbs(
    clip: VideoClip,
    widthPx: Float,
    clipX: Float,
    viewportPx: Float,
    pxPerSecond: Float,
    pxToDp: (Float) -> androidx.compose.ui.unit.Dp,
) {
    val density = LocalDensity.current
    val thumbPx = with(density) { 40.dp.toPx() }
    val heightPx = with(density) { 52.dp.roundToPx() }
    val count = (widthPx / thumbPx).toInt() + 1
    Box(Modifier.fillMaxSize()) {
        for (i in 0 until count) {
            val tx = i * thumbPx
            if (clipX + tx + thumbPx < 0 || clipX + tx > viewportPx) continue
            val localUs = (tx / pxPerSecond * 1_000_000f).toLong()
            val sourceUs = if (clip.type == MediaType.IMAGE) 0L else clip.sourceTimeAt(localUs)
            Thumb(
                clip.uri, clip.type, sourceUs, heightPx,
                Modifier.offset { IntOffset(tx.roundToInt(), 0) }.width(pxToDp(thumbPx)).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun Thumb(uri: String, type: MediaType, timeUs: Long, heightPx: Int, modifier: Modifier) {
    val context = LocalContext.current
    val bucket = timeUs / 500_000
    val bmp by produceState<Bitmap?>(ThumbnailCache.peek(uri, timeUs, heightPx), uri, bucket, heightPx) {
        if (value == null) value = ThumbnailCache.get(context, uri, type, timeUs, heightPx)
    }
    val b = bmp
    if (b != null) {
        Image(b.asImageBitmap(), contentDescription = null, modifier = modifier, contentScale = ContentScale.Crop)
    } else {
        Box(modifier.background(Color(0xFF37474F)))
    }
}

@Composable
private fun TimedBlock(
    id: String,
    label: String,
    icon: @Composable () -> Unit,
    x: Float,
    widthPx: Float,
    color: Color,
    selected: Boolean,
    pxPerSecond: Float,
    pxToDp: (Float) -> androidx.compose.ui.unit.Dp,
    onTap: () -> Unit,
    onBegin: () -> Unit,
    onEnd: () -> Unit,
    onMove: ((Long) -> Unit)?,
    onTrim: ((Edge, Long) -> Unit)?,
) {
    val pps by rememberUpdatedState(pxPerSecond)
    val move by rememberUpdatedState(onMove)
    var dragDx by remember { mutableFloatStateOf(0f) }
    Box(
        Modifier
            .zIndex(if (selected) 1f else 0f)
            .offset { IntOffset(x.roundToInt(), 0) }
            .width(pxToDp(widthPx.coerceAtLeast(8f)))
            .fillMaxHeight()
            .clip(RoundedCornerShape(5.dp))
            .background(color)
            .then(if (selected) Modifier.border(2.dp, Color.White, RoundedCornerShape(5.dp)) else Modifier)
            .pointerInput(id) { detectTapGestures(onTap = { onTap() }) }
            .then(
                if (onMove != null) Modifier.pointerInput(id) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { dragDx = 0f; onBegin() },
                        onDragEnd = { onEnd() },
                        onDragCancel = { onEnd() },
                        onDrag = { change, amount ->
                            change.consume()
                            dragDx += amount.x
                            move?.invoke((dragDx / pps * 1_000_000f).toLong())
                        },
                    )
                } else Modifier,
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            icon()
            Text(
                label,
                color = Color.White,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        if (selected && onTrim != null) {
            TrimHandle(Modifier.align(Alignment.CenterStart), id, Edge.START, pps, onBegin, onEnd, onTrim)
            TrimHandle(Modifier.align(Alignment.CenterEnd), id, Edge.END, pps, onBegin, onEnd, onTrim)
        }
    }
}

@Composable
private fun Ruler(positionUs: Long, pxPerSecond: Float, widthPx: Float, durationUs: Long) {
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val density = LocalDensity.current
    Canvas(Modifier.fillMaxWidth().height(RULER_H)) {
        val steps = floatArrayOf(0.1f, 0.25f, 0.5f, 1f, 2f, 5f, 10f, 15f, 30f, 60f, 120f, 300f)
        val minPx = with(density) { 56.dp.toPx() }
        val step = steps.firstOrNull { it * pxPerSecond >= minPx } ?: 600f
        val center = widthPx / 2f
        val startSec = ((positionUs / 1_000_000f) - center / pxPerSecond).coerceAtLeast(0f)
        val endSec = (positionUs / 1_000_000f) + center / pxPerSecond
        var s = (startSec / step).toInt() * step
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor.toArgb()
            textSize = with(density) { 9.sp.toPx() }
        }
        val endLimit = durationUs / 1_000_000f
        while (s <= endSec) {
            val x = center + (s - positionUs / 1_000_000f) * pxPerSecond
            val inRange = s <= endLimit + 0.001f
            drawLine(
                textColor.copy(alpha = if (inRange) 0.8f else 0.3f),
                androidx.compose.ui.geometry.Offset(x, size.height * 0.55f),
                androidx.compose.ui.geometry.Offset(x, size.height),
                strokeWidth = 1.5f,
            )
            if (inRange) {
                drawIntoCanvas { c ->
                    c.nativeCanvas.drawText(TimeFormat.short((s * 1_000_000).toLong()), x + 3f, size.height * 0.5f, paint)
                }
            }
            // marcas intermediárias
            val mid = x + step * pxPerSecond / 2f
            drawLine(
                textColor.copy(alpha = 0.3f),
                androidx.compose.ui.geometry.Offset(mid, size.height * 0.78f),
                androidx.compose.ui.geometry.Offset(mid, size.height),
                strokeWidth = 1f,
            )
            s += step
        }
    }
}
