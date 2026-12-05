package com.vagabundogames.editor.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import com.vagabundogames.editor.core.TimeFormat
import com.vagabundogames.editor.core.model.AspectRatio
import com.vagabundogames.editor.core.model.ColorAdjust
import com.vagabundogames.editor.core.model.FilterType
import com.vagabundogames.editor.core.model.FitMode
import com.vagabundogames.editor.core.model.MediaType
import com.vagabundogames.editor.core.model.Project
import com.vagabundogames.editor.core.model.Transform
import com.vagabundogames.editor.core.model.Transition
import com.vagabundogames.editor.core.model.TransitionType
import com.vagabundogames.editor.core.timeline.Keyframes
import com.vagabundogames.editor.timeline.Selection
import kotlin.math.roundToInt

@UnstableApi
@Composable
fun PanelContent(vm: EditorViewModel, state: EditorUiState, project: Project, pickers: Pickers) {
    val idx = vm.targetClipIndex()
    val clip = project.clips.getOrNull(idx)
    Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
        val title = when (state.panel) {
                    Panel.SPEED -> "Velocidade"
                    Panel.VOLUME -> "Volume do clipe"
                    Panel.FILTERS -> "Filtros"
                    Panel.ADJUST -> "Ajustes de cor"
                    Panel.TRANSFORM -> "Transformar e quadros-chave"
                    Panel.TRANSITION -> "Transição"
                    Panel.RATIO -> "Proporção"
                    Panel.AI -> "Inteligência (local, offline)"
                    Panel.AUDIO -> "Áudio"
                    Panel.MUSIC -> "Música"
                    Panel.TEXT -> "Textos e legendas"
                    Panel.TEXT_STYLE -> "Estilo do texto"
                    Panel.NONE -> ""
                }
        val suffix = if (clip != null && state.panel in CLIP_PANELS && state.selection !is Selection.Clip) " — clipe ${idx + 1}" else ""
        PanelHeader(title + suffix, onClose = vm::closePanel)
        when (state.panel) {
            Panel.SPEED -> if (clip != null) {
                if (clip.type == MediaType.IMAGE) {
                    Text("Para imagens, ajuste a duração arrastando as alças na linha do tempo.")
                } else {
                    Chips(listOf(0.25f, 0.5f, 1f, 1.5f, 2f, 3f, 4f), { "${it}x" }, clip.speed) { vm.setSpeed(it); vm.endLive() }
                    LabeledSlider("Velocidade", clip.speed, 0.25f..4f, { "%.2fx".format(it) }, { vm.setSpeed(it) }, vm::endLive)
                }
            }
            Panel.VOLUME -> if (clip != null) {
                LabeledSlider("Volume", clip.volume, 0f..2f, { "${(it * 100).roundToInt()}%" },
                    { v -> vm.updateTargetClipLive { it.copy(volume = v) } }, vm::endLive)
                SwitchRow("Sem som", clip.muted) { m -> vm.updateTargetClip { it.copy(muted = m) } }
                if (!clip.hasAudio) Text("Este clipe não possui faixa de áudio.", style = MaterialTheme.typography.bodySmall)
            }
            Panel.FILTERS -> if (clip != null) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(FilterType.entries) { f ->
                        FilterChip(
                            selected = clip.filter == f,
                            onClick = { vm.updateTargetClip { it.copy(filter = f) } },
                            label = { Text(f.label) },
                        )
                    }
                }
                if (clip.filter != FilterType.NONE) {
                    LabeledSlider("Intensidade", clip.filterIntensity, 0f..1f, { "${(it * 100).roundToInt()}%" },
                        { v -> vm.updateTargetClipLive { it.copy(filterIntensity = v) } }, vm::endLive)
                }
                TextButton(onClick = {
                    val f = clip.filter
                    val k = clip.filterIntensity
                    vm.commit { p -> p.copy(clips = p.clips.map { it.copy(filter = f, filterIntensity = k) }) }
                }) { Text("Aplicar a todos os clipes") }
            }
            Panel.ADJUST -> if (clip != null) {
                val c = clip.color
                fun set(f: (ColorAdjust) -> ColorAdjust) = vm.updateTargetClipLive { it.copy(color = f(it.color)) }
                LabeledSlider("Brilho", c.brightness, -0.5f..0.5f, ::pct, { v -> set { it.copy(brightness = v) } }, vm::endLive)
                LabeledSlider("Contraste", c.contrast, -0.6f..0.6f, ::pct, { v -> set { it.copy(contrast = v) } }, vm::endLive)
                LabeledSlider("Saturação", c.saturation, -100f..100f, { "${it.roundToInt()}" }, { v -> set { it.copy(saturation = v) } }, vm::endLive)
                LabeledSlider("Matiz", c.hue, -180f..180f, { "${it.roundToInt()}°" }, { v -> set { it.copy(hue = v) } }, vm::endLive)
                LabeledSlider("Luminosidade", c.lightness, -50f..50f, { "${it.roundToInt()}" }, { v -> set { it.copy(lightness = v) } }, vm::endLive)
                Row {
                    TextButton(onClick = { vm.updateTargetClip { it.copy(color = ColorAdjust()) } }) { Text("Redefinir") }
                    TextButton(onClick = vm::autoColor) { Text("Automático (IA)") }
                }
            }
            Panel.TRANSFORM -> if (clip != null) {
                val local = vm.clipLocalTime(idx)
                val t = Keyframes.evaluate(clip, local)
                fun set(f: (Transform) -> Transform) = vm.setTransformLive(f(t))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Enquadramento:", modifier = Modifier.padding(end = 8.dp))
                    FilterChip(clip.fit == FitMode.FIT, { vm.updateTargetClip { it.copy(fit = FitMode.FIT) } }, { Text("Ajustar") })
                    Spacer(Modifier.width(6.dp))
                    FilterChip(clip.fit == FitMode.FILL, { vm.updateTargetClip { it.copy(fit = FitMode.FILL) } }, { Text("Preencher") })
                }
                LabeledSlider("Escala", t.scale, 0.2f..4f, { "%.2fx".format(it) }, { v -> set { it.copy(scale = v) } }, vm::endLive)
                LabeledSlider("Posição X", t.offsetX, -1f..1f, ::pct, { v -> set { it.copy(offsetX = v) } }, vm::endLive)
                LabeledSlider("Posição Y", t.offsetY, -1f..1f, ::pct, { v -> set { it.copy(offsetY = v) } }, vm::endLive)
                LabeledSlider("Rotação", t.rotation, -180f..180f, { "${it.roundToInt()}°" }, { v -> set { it.copy(rotation = v) } }, vm::endLive)
                val hasHere = Keyframes.hasKeyframeNear(clip, local)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = vm::toggleKeyframe) {
                        Text(if (hasHere) "◆ Remover quadro-chave" else "◇ Adicionar quadro-chave")
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("${clip.keyframes.size} no clipe", style = MaterialTheme.typography.bodySmall)
                }
                Row {
                    TextButton(onClick = vm::clearKeyframes, enabled = clip.keyframes.isNotEmpty()) { Text("Limpar quadros-chave") }
                    TextButton(onClick = { vm.updateTargetClip { it.copy(transform = Transform(), keyframes = emptyList()) } }) { Text("Redefinir") }
                }
                Text(
                    "Com quadros-chave, mova a agulha e altere os controles: um novo quadro-chave é criado e o movimento é animado.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Panel.TRANSITION -> TransitionPanel(vm, state, project)
            Panel.RATIO -> LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(AspectRatio.entries) { a ->
                    FilterChip(project.aspect == a, { vm.setAspect(a) }, { Text(a.label) })
                }
            }
            Panel.AI -> {
                var sensitivity by remember { mutableFloatStateOf(0.5f) }
                Text("Os recursos abaixo rodam no aparelho, sem internet.", style = MaterialTheme.typography.bodySmall)
                LabeledSlider("Sensibilidade de cenas", sensitivity, 0f..1f, ::pct0, { sensitivity = it }, {})
                Row {
                    OutlinedButton(onClick = { vm.detectScenes(sensitivity) }, enabled = clip?.type == MediaType.VIDEO) {
                        Text("Detectar cenas e dividir")
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = vm::autoColor, enabled = clip != null) { Text("Cor automática") }
                }
            }
            Panel.AUDIO -> {
                Row {
                    OutlinedButton(onClick = pickers.music) { Text("Adicionar música") }
                }
                SwitchRow("Repetir música até o fim do vídeo", project.musicLoop, vm::setMusicLoop)
                if (project.music.isEmpty()) Text("Nenhuma música. O som original dos clipes é ajustado em Volume (selecione um clipe).", style = MaterialTheme.typography.bodySmall)
                project.music.forEach { m ->
                    Text("♪ ${m.name} — ${TimeFormat.short(m.durationUs)}", modifier = Modifier.clickable { vm.select(Selection.Music(m.id)) }.padding(vertical = 4.dp))
                }
            }
            Panel.MUSIC -> {
                val sel = state.selection as? Selection.Music
                val m = project.music.firstOrNull { it.id == sel?.id }
                if (m == null) {
                    Text("Selecione uma música na linha do tempo.")
                } else {
                    Text(m.name, style = MaterialTheme.typography.bodyMedium)
                    LabeledSlider("Volume", m.volume, 0f..2f, { "${(it * 100).roundToInt()}%" },
                        { v -> vm.updateMusicLive(m.id) { it.copy(volume = v) } }, vm::endLive)
                    val srcS = m.sourceDurationUs / 1_000_000f
                    LabeledSlider("Início", m.trimStartUs / 1_000_000f, 0f..srcS, { TimeFormat.short((it * 1e6).toLong()) },
                        { v -> vm.updateMusicLive(m.id) { it.copy(trimStartUs = (v * 1e6).toLong().coerceAtMost(it.trimEndUs - 500_000L).coerceAtLeast(0)) } }, vm::endLive)
                    LabeledSlider("Fim", m.trimEndUs / 1_000_000f, 0f..srcS, { TimeFormat.short((it * 1e6).toLong()) },
                        { v -> vm.updateMusicLive(m.id) { it.copy(trimEndUs = (v * 1e6).toLong().coerceAtLeast(it.trimStartUs + 500_000L).coerceAtMost(it.sourceDurationUs)) } }, vm::endLive)
                    SwitchRow("Repetir até o fim do vídeo", project.musicLoop, vm::setMusicLoop)
                }
            }
            Panel.TEXT -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.startEditText(NEW_TEXT_ID) }) { Text("Adicionar texto") }
                    OutlinedButton(onClick = pickers.srtImport) { Text("Importar .srt") }
                }
                Row {
                    TextButton(onClick = pickers.srtExport, enabled = project.texts.any { it.isSubtitle }) { Text("Exportar legendas .srt") }
                }
                Text("Toque em um texto na faixa para editar; segure e arraste para mover no tempo.", style = MaterialTheme.typography.bodySmall)
            }
            Panel.TEXT_STYLE -> {
                val sel = state.selection as? Selection.Text
                val t = project.texts.firstOrNull { it.id == sel?.id }
                if (t == null) {
                    Text("Selecione um texto na linha do tempo.")
                } else {
                    LabeledSlider("Tamanho", t.size, 0.02f..0.2f, { "${(it * 100).roundToInt()}" },
                        { v -> vm.updateTextLive(t.id) { it.copy(size = v) } }, vm::endLive)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                        items(TEXT_COLORS) { c ->
                            Box(
                                Modifier
                                    .size(30.dp)
                                    .background(c, CircleShape)
                                    .border(if (t.color == c.toArgb()) 3.dp else 1.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                    .clickable { vm.updateText(t.id) { it.copy(color = c.toArgb()) } },
                            )
                        }
                    }
                    SwitchRow("Fundo", t.background) { b -> vm.updateText(t.id) { it.copy(background = b) } }
                    SwitchRow("Negrito", t.bold) { b -> vm.updateText(t.id) { it.copy(bold = b) } }
                    SwitchRow("Aparecer/desaparecer suave", t.fade) { b -> vm.updateText(t.id) { it.copy(fade = b) } }
                    SwitchRow("É legenda (exportável em .srt)", t.isSubtitle) { b -> vm.updateText(t.id) { it.copy(isSubtitle = b) } }
                    LabeledSlider("Posição X", t.x, 0f..1f, ::pct0, { v -> vm.updateTextLive(t.id) { it.copy(x = v) } }, vm::endLive)
                    LabeledSlider("Posição Y", t.y, 0f..1f, ::pct0, { v -> vm.updateTextLive(t.id) { it.copy(y = v) } }, vm::endLive)
                }
            }
            Panel.NONE -> {}
        }
        if (clip == null && state.panel in CLIP_PANELS) {
            Text("Posicione a agulha sobre um clipe ou selecione-o.")
        }
    }
}

private val CLIP_PANELS = setOf(Panel.SPEED, Panel.VOLUME, Panel.FILTERS, Panel.ADJUST, Panel.TRANSFORM)

private val TEXT_COLORS = listOf(
    Color.White, Color.Black, Color(0xFFFFEB3B), Color(0xFFFF5252), Color(0xFF69F0AE),
    Color(0xFF40C4FF), Color(0xFFE040FB), Color(0xFFFF9100),
)

private fun pct(v: Float) = "${(v * 100).roundToInt()}%"
private fun pct0(v: Float) = "${(v * 100).roundToInt()}%"

@UnstableApi
@Composable
private fun TransitionPanel(vm: EditorViewModel, state: EditorUiState, project: Project) {
    val sel = state.selection as? Selection.TransitionAt
    val index = sel?.afterIndex ?: vm.targetClipIndex().coerceAtMost(project.clips.size - 2)
    if (index < 0 || index >= project.clips.lastIndex) {
        Text("Toque no botão entre dois clipes na linha do tempo.")
        return
    }
    val current = project.clips[index].transitionOut
    Text("Entre o clipe ${index + 1} e o ${index + 2}", style = MaterialTheme.typography.bodySmall)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(TransitionType.entries) { t ->
            FilterChip(current.type == t, { vm.setTransition(index, current.copy(type = t)) }, { Text(t.label) })
        }
    }
    if (current.type != TransitionType.NONE) {
        var dur by remember(index, current.durationUs) { mutableFloatStateOf(current.durationUs / 1_000_000f) }
        LabeledSlider("Duração", dur, 0.2f..2f, { "%.1fs".format(it) }, { dur = it }) {
            vm.setTransition(index, current.copy(durationUs = (dur * 1_000_000).toLong()))
        }
    }
    TextButton(onClick = { vm.applyTransitionToAll(current) }) { Text("Aplicar a todas") }
}

@Composable
private fun PanelHeader(title: String, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        TextButton(onClick = onClose) { Text("Concluir") }
    }
}

@Composable
fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    format: (Float) -> String,
    onChange: (Float) -> Unit,
    onDone: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(96.dp))
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            onValueChangeFinished = onDone,
            valueRange = range,
            modifier = Modifier.weight(1f),
        )
        Text(format(value), style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(52.dp).padding(start = 6.dp))
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun <T> Chips(values: List<T>, label: (T) -> String, selected: T, onSelect: (T) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(values) { v -> FilterChip(v == selected, { onSelect(v) }, { Text(label(v)) }) }
    }
}

