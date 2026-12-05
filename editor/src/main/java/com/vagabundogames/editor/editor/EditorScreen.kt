package com.vagabundogames.editor.editor

import android.app.Application
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterVintage
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LastPage
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import com.vagabundogames.editor.core.TimeFormat
import com.vagabundogames.editor.core.model.Project
import com.vagabundogames.editor.timeline.Selection
import com.vagabundogames.editor.timeline.Timeline
import com.vagabundogames.editor.timeline.TimelineCallbacks
import kotlin.math.roundToInt

data class Tool(val label: String, val icon: ImageVector, val enabled: Boolean = true, val onClick: () -> Unit)

@UnstableApi
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    projectId: String,
    onBack: () -> Unit,
    onExport: (Project) -> Unit,
) {
    val app = LocalContext.current.applicationContext as Application
    val vm: EditorViewModel = viewModel(key = projectId) { EditorViewModel(app, projectId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var renaming by remember { mutableStateOf(false) }

    // ---- seletores do sistema (sem permissões de armazenamento) ----
    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { vm.importMedia(it) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm.importMedia(it) }
    val musicPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::importMusic) }
    val srtPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::importSrt) }
    val context = LocalContext.current
    val srtSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-subrip")) { uri ->
        uri?.let { target ->
            runCatching {
                context.contentResolver.openOutputStream(target)?.use { it.write(vm.subtitlesAsSrt().toByteArray()) }
            }
        }
    }
    val pickers = Pickers(
        media = { mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
        files = { filePicker.launch(arrayOf("video/*", "image/*")) },
        music = { musicPicker.launch(arrayOf("audio/*")) },
        srtImport = { srtPicker.launch(arrayOf("application/x-subrip", "text/*", "application/octet-stream")) },
        srtExport = { srtSaver.launch((state.project?.name ?: "legendas") + ".srt") },
    )

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            vm.dismissMessage()
        }
    }

    DisposableEffect(vm) {
        vm.onScreenVisible()
        onDispose { vm.onScreenHidden() }
    }

    // Pausa e salva ao ir para segundo plano.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) {
                vm.pause()
                vm.saveNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    BackHandler {
        when {
            state.panel != Panel.NONE -> vm.closePanel()
            state.selection != Selection.None -> vm.select(Selection.None)
            else -> { vm.closeEditor(); onBack() }
        }
    }

    if (state.loadFailed) {
        AlertDialog(
            onDismissRequest = onBack,
            confirmButton = { TextButton(onClick = onBack) { Text("Voltar") } },
            title = { Text("Projeto não encontrado") },
            text = { Text("Não foi possível abrir este projeto.") },
        )
        return
    }

    val project = state.project
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                navigationIcon = {
                    IconButton(onClick = { vm.closeEditor(); onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar")
                    }
                },
                title = {
                    Text(
                        project?.name ?: "",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.clickable { renaming = true },
                    )
                },
                actions = {
                    IconButton(onClick = vm::undo, enabled = state.canUndo) { Icon(Icons.AutoMirrored.Filled.Undo, "Desfazer") }
                    IconButton(onClick = vm::redo, enabled = state.canRedo) { Icon(Icons.AutoMirrored.Filled.Redo, "Refazer") }
                    Button(
                        onClick = {
                            vm.pause()
                            vm.saveNow()
                            vm.currentProject()?.let(onExport)
                        },
                        enabled = (project?.clips?.isNotEmpty() == true),
                        modifier = Modifier.padding(end = 8.dp),
                    ) { Text("Exportar") }
                },
            )
        },
    ) { padding ->
        if (project == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                LinearProgressIndicator()
            }
            return@Scaffold
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val landscape = maxWidth > maxHeight
            if (landscape) {
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        PreviewArea(vm, state, project, Modifier.weight(1f))
                        TransportBar(vm, state, project)
                    }
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        EditingArea(vm, state, project, pickers, Modifier.weight(1f))
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    PreviewArea(vm, state, project, Modifier.weight(1f))
                    TransportBar(vm, state, project)
                    EditingArea(vm, state, project, pickers, Modifier)
                }
            }
            state.busy?.let { BusyOverlay(it, vm::cancelBusy) }
        }
    }

    if (renaming && project != null) {
        TextInputDialog(
            title = "Renomear projeto",
            initial = project.name,
            onDismiss = { renaming = false },
            onConfirm = { vm.rename(it); renaming = false },
        )
    }
    state.editingTextId?.let { id ->
        val t = project?.texts?.firstOrNull { it.id == id }
        TextInputDialog(
            title = if (t == null) "Novo texto" else "Editar texto",
            initial = t?.text ?: "",
            multiline = true,
            onDismiss = { vm.startEditText(null) },
            onConfirm = {
                if (t == null) vm.addText(it) else vm.setTextContent(id, it)
                vm.startEditText(null)
            },
        )
    }
}

class Pickers(
    val media: () -> Unit,
    val files: () -> Unit,
    val music: () -> Unit,
    val srtImport: () -> Unit,
    val srtExport: () -> Unit,
)

/** Id especial usado para abrir o diálogo de texto novo. */
const val NEW_TEXT_ID = "__new__"

@UnstableApi
@Composable
private fun PreviewArea(vm: EditorViewModel, state: EditorUiState, project: Project, modifier: Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .background(Color(0xFF0B0B0F))
            .padding(8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.aspectRatio(project.aspect.ratio, matchHeightConstraintsFirst = project.aspect.ratio < 1.2f)) {
            AndroidView(
                factory = { ctx -> SurfaceView(ctx).also { vm.preview.attachSurface(it) } },
                onRelease = { vm.preview.detachSurface(it) },
                modifier = Modifier.fillMaxSize().background(Color.Black),
            )
            if (project.clips.isEmpty()) {
                Text(
                    "Toque em  Mídia  para importar vídeos e fotos",
                    color = Color.White.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                )
            }
            // Alça para arrastar o texto selecionado diretamente na prévia.
            val sel = state.selection
            if (sel is Selection.Text) {
                val t = project.texts.firstOrNull { it.id == sel.id }
                if (t != null && state.positionUs in t.startUs until t.endUs) {
                    TextDragHandle(vm, t.id, t.x, t.y)
                }
            }
        }
    }
}

@UnstableApi
@Composable
private fun TextDragHandle(vm: EditorViewModel, id: String, x: Float, y: Float) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        val handle = 44.dp
        val hp = with(density) { handle.toPx() }
        Box(
            Modifier
                .offset { IntOffset((x * wPx - hp / 2).roundToInt(), (y * hPx - hp / 2).roundToInt()) }
                .size(handle)
                .border(2.dp, Color.White, CircleShape)
                .background(Color(0x66000000), CircleShape)
                .pointerInput(id) {
                    detectDragGestures(
                        onDragEnd = { vm.endLive() },
                        onDragCancel = { vm.endLive() },
                        onDrag = { change, amount ->
                            change.consume()
                            vm.updateTextLive(id) {
                                it.copy(
                                    x = (it.x + amount.x / wPx).coerceIn(0f, 1f),
                                    y = (it.y + amount.y / hPx).coerceIn(0f, 1f),
                                )
                            }
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.OpenWith, "Mover texto", tint = Color.White)
        }
    }
}

@UnstableApi
@Composable
private fun TransportBar(vm: EditorViewModel, state: EditorUiState, project: Project) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "${TimeFormat.short(state.positionUs)} / ${TimeFormat.short(project.durationUs)}",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.weight(1f),
        )
        FilledIconButton(onClick = vm::togglePlay, enabled = project.clips.isNotEmpty()) {
            Icon(if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, if (state.isPlaying) "Pausar" else "Reproduzir")
        }
        Text(
            "Prévia ${state.previewShortSide}p",
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.End,
            modifier = Modifier
                .weight(1f)
                .clickable {
                    val next = when (state.previewShortSide) { 360 -> 540; 540 -> 720; else -> 360 }
                    vm.setPreviewQuality(next)
                },
        )
    }
}

@UnstableApi
@Composable
private fun EditingArea(
    vm: EditorViewModel,
    state: EditorUiState,
    project: Project,
    pickers: Pickers,
    modifier: Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Timeline(
            project = project,
            positionUs = state.positionUs,
            pxPerSecond = state.pxPerSecond,
            selection = state.selection,
            callbacks = remember(vm) {
                TimelineCallbacks(
                    onScrub = vm::scrubTo,
                    onScrubEnd = vm::scrubEnd,
                    onZoom = vm::zoom,
                    onSelect = vm::select,
                    onGestureBegin = {},
                    onGestureEnd = vm::endLive,
                    onTrimClip = vm::trimClip,
                    onMoveClip = vm::moveClip,
                    onTrimText = vm::trimText,
                    onMoveText = vm::moveText,
                )
            },
            modifier = Modifier.height(150.dp),
        )
        if (state.panel != Panel.NONE) {
            Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    PanelContent(vm, state, project, pickers)
                }
            }
        }
        ToolBar(tools(vm, state, project, pickers))
    }
}

@UnstableApi
private fun tools(vm: EditorViewModel, state: EditorUiState, project: Project, pickers: Pickers): List<Tool> {
    val hasClips = project.clips.isNotEmpty()
    return when (state.selection) {
        is Selection.Clip -> listOf(
            Tool("Dividir", Icons.Default.ContentCut) { vm.splitAtPlayhead() },
            Tool("Velocidade", Icons.Default.Speed) { vm.openPanel(Panel.SPEED) },
            Tool("Volume", Icons.AutoMirrored.Filled.VolumeUp) { vm.openPanel(Panel.VOLUME) },
            Tool("Filtros", Icons.Default.FilterVintage) { vm.openPanel(Panel.FILTERS) },
            Tool("Ajustes", Icons.Default.Tune) { vm.openPanel(Panel.ADJUST) },
            Tool("Transformar", Icons.Default.OpenWith) { vm.openPanel(Panel.TRANSFORM) },
            Tool("Cortar início", Icons.Default.FirstPage) { vm.trimStartToPlayhead() },
            Tool("Cortar fim", Icons.Default.LastPage) { vm.trimEndToPlayhead() },
            Tool("Duplicar", Icons.Default.ContentCopy) { vm.duplicateSelected() },
            Tool("IA", Icons.Default.AutoAwesome) { vm.openPanel(Panel.AI) },
            Tool("Proxy", Icons.Default.Bolt) { vm.generateProxyForTarget() },
            Tool("Excluir", Icons.Default.Delete) { vm.deleteSelected() },
        )
        is Selection.Text -> listOf(
            Tool("Editar", Icons.Default.Edit) { vm.startEditText((state.selection as Selection.Text).id) },
            Tool("Estilo", Icons.Default.Palette) { vm.openPanel(Panel.TEXT_STYLE) },
            Tool("Duplicar", Icons.Default.ContentCopy) { vm.duplicateSelected() },
            Tool("Excluir", Icons.Default.Delete) { vm.deleteSelected() },
        )
        is Selection.Music -> listOf(
            Tool("Ajustar", Icons.Default.Tune) { vm.openPanel(Panel.MUSIC) },
            Tool("Excluir", Icons.Default.Delete) { vm.deleteSelected() },
        )
        else -> listOf(
            Tool("Mídia", Icons.Default.AddPhotoAlternate) { pickers.media() },
            Tool("Arquivos", Icons.Default.FolderOpen) { pickers.files() },
            Tool("Dividir", Icons.Default.ContentCut, hasClips) { vm.splitAtPlayhead() },
            Tool("Áudio", Icons.Default.MusicNote, hasClips) { vm.openPanel(Panel.AUDIO) },
            Tool("Texto", Icons.Default.TextFields, hasClips) { vm.openPanel(Panel.TEXT) },
            Tool("Efeitos", Icons.Default.FilterVintage, hasClips) { vm.openPanel(Panel.FILTERS) },
            Tool("Ajustes", Icons.Default.Tune, hasClips) { vm.openPanel(Panel.ADJUST) },
            Tool("Transições", Icons.Default.Layers, project.clips.size > 1) { vm.openPanel(Panel.TRANSITION) },
            Tool("Proporção", Icons.Default.AspectRatio) { vm.openPanel(Panel.RATIO) },
            Tool("IA", Icons.Default.AutoAwesome, hasClips) { vm.openPanel(Panel.AI) },
        )
    }
}

@Composable
private fun ToolBar(tools: List<Tool>) {
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        LazyRow(
            Modifier.fillMaxWidth().height(68.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(tools, key = { it.label }) { t ->
                Column(
                    Modifier
                        .widthIn(min = 64.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = t.enabled, onClick = t.onClick)
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val c = if (t.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                    Icon(t.icon, t.label, tint = c)
                    Spacer(Modifier.height(2.dp))
                    Text(t.label, fontSize = 11.sp, color = c, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun BusyOverlay(busy: Busy, onCancel: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color(0x99000000)).pointerInput(Unit) { detectDragGestures { _, _ -> } },
        contentAlignment = Alignment.Center,
    ) {
        Surface(shape = RoundedCornerShape(16.dp), tonalElevation = 6.dp) {
            Column(Modifier.padding(20.dp).width(260.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(busy.message, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(12.dp))
                val p = busy.progress
                if (p != null) LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(Modifier.fillMaxWidth())
                if (busy.cancellable) {
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = onCancel) { Text("Cancelar") }
                }
            }
        }
    }
}

@Composable
fun TextInputDialog(
    title: String,
    initial: String,
    multiline: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = !multiline,
                minLines = if (multiline) 2 else 1,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(value) }, enabled = value.isNotBlank()) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

