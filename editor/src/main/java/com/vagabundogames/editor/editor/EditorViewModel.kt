package com.vagabundogames.editor.editor

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.vagabundogames.editor.ai.SceneDetector
import com.vagabundogames.editor.core.model.AspectRatio
import com.vagabundogames.editor.core.model.AudioClip
import com.vagabundogames.editor.core.model.Ids
import com.vagabundogames.editor.core.model.MediaType
import com.vagabundogames.editor.core.model.Project
import com.vagabundogames.editor.core.model.TextItem
import com.vagabundogames.editor.core.model.Transform
import com.vagabundogames.editor.core.model.Transition
import com.vagabundogames.editor.core.model.VideoClip
import com.vagabundogames.editor.core.ops.History
import com.vagabundogames.editor.core.ops.ProjectOps
import com.vagabundogames.editor.core.subtitle.Srt
import com.vagabundogames.editor.core.timeline.Keyframes
import com.vagabundogames.editor.core.timeline.TimelineMath
import com.vagabundogames.editor.renderer.CompositionFactory
import com.vagabundogames.editor.renderer.DeviceCapabilities
import com.vagabundogames.editor.renderer.MediaProbe
import com.vagabundogames.editor.renderer.PreviewController
import com.vagabundogames.editor.renderer.ProxyGenerator
import com.vagabundogames.editor.renderer.RenderTarget
import com.vagabundogames.editor.storage.ProjectRepository
import com.vagabundogames.editor.storage.SettingsStore
import com.vagabundogames.editor.timeline.Edge
import com.vagabundogames.editor.timeline.Selection
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

enum class Panel { NONE, AUDIO, TEXT, FILTERS, ADJUST, TRANSITION, RATIO, AI, SPEED, VOLUME, TRANSFORM, MUSIC, TEXT_STYLE }

data class Busy(val message: String, val progress: Float? = null, val cancellable: Boolean = false)

data class EditorUiState(
    val project: Project? = null,
    val positionUs: Long = 0L,
    val isPlaying: Boolean = false,
    val selection: Selection = Selection.None,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val pxPerSecond: Float = 60f,
    val panel: Panel = Panel.NONE,
    val busy: Busy? = null,
    val message: String? = null,
    val previewShortSide: Int = 540,
    val editingTextId: String? = null,
    val loadFailed: Boolean = false,
)

@UnstableApi
class EditorViewModel(app: Application, private val projectId: String) : AndroidViewModel(app) {

    private val repo = ProjectRepository.get(app)
    private val settings = SettingsStore.get(app)
    val preview = PreviewController(app)

    private val _state = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = _state.asStateFlow()

    private var history = History<Project>()
    private var txBase: Project? = null
    private var saveJob: Job? = null
    private var rebuildJob: Job? = null
    private var pollJob: Job? = null
    private var lastSeekAt = 0L
    private var proxyGenerator: ProxyGenerator? = null
    private var aiJob: Job? = null

    init {
        settings.openProjectId = projectId
        viewModelScope.launch {
            val p = repo.load(projectId)
            if (p == null) {
                _state.update { it.copy(loadFailed = true) }
                return@launch
            }
            val quality = settings.settings.value.previewQuality
            _state.update {
                it.copy(
                    project = p,
                    previewShortSide = if (quality > 0) quality else DeviceCapabilities.autoPreviewShortSide(app),
                )
            }
            rebuildPreview(immediate = true)
        }
        viewModelScope.launch {
            preview.isPlaying.collect { playing ->
                _state.update { it.copy(isPlaying = playing) }
                if (playing) startPolling() else {
                    pollJob?.cancel()
                    if (preview.isEnded) _state.update { it.copy(positionUs = it.project?.durationUs ?: 0L) }
                }
            }
        }
        viewModelScope.launch {
            preview.error.collect { e -> if (e != null) toast(e) }
        }
    }

    private val project: Project? get() = _state.value.project

    // ------------------------------------------------------------------ edição

    /** Aplica uma alteração registrando no histórico (desfazer/refazer). */
    fun commit(f: (Project) -> Project) {
        val p = project ?: return
        txBase = null
        val n = f(p)
        if (n == p) return
        history = history.record(p)
        setProject(n)
    }

    /** Alteração contínua (sliders/arrastos): um único passo de histórico por gesto. */
    fun live(f: (base: Project, current: Project) -> Project) {
        val p = project ?: return
        if (txBase == null) {
            txBase = p
            history = history.record(p)
        }
        setProject(f(txBase!!, p))
    }

    fun endLive() {
        txBase = null
    }

    private fun setProject(p: Project) {
        val clamped = ProjectOps.clampTexts(p)
        if (_state.value.isPlaying) preview.pause()
        _state.update {
            it.copy(
                project = clamped,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                positionUs = it.positionUs.coerceIn(0L, clamped.durationUs),
                selection = validSelection(it.selection, clamped),
            )
        }
        scheduleSave()
        rebuildPreview()
    }

    private fun validSelection(sel: Selection, p: Project): Selection = when (sel) {
        is Selection.Clip -> if (p.clips.any { it.id == sel.id }) sel else Selection.None
        is Selection.Text -> if (p.texts.any { it.id == sel.id }) sel else Selection.None
        is Selection.Music -> if (p.music.any { it.id == sel.id }) sel else Selection.None
        is Selection.TransitionAt -> if (sel.afterIndex < p.clips.lastIndex) sel else Selection.None
        Selection.None -> sel
    }

    fun undo() {
        val p = project ?: return
        val (h, prev) = history.undo(p) ?: return
        history = h
        txBase = null
        setProject(prev)
    }

    fun redo() {
        val p = project ?: return
        val (h, next) = history.redo(p) ?: return
        history = h
        txBase = null
        setProject(next)
    }

    // ------------------------------------------------------------------ prévia

    private fun previewSize(p: Project): Pair<Int, Int> = p.aspect.sizeForShortSide(_state.value.previewShortSide)

    private fun rebuildPreview(immediate: Boolean = false) {
        rebuildJob?.cancel()
        rebuildJob = viewModelScope.launch {
            if (!immediate) delay(250)
            val p = project ?: return@launch
            val (w, h) = previewSize(p)
            val composition = CompositionFactory.build(
                p, RenderTarget(w, h, forPreview = true, useProxies = settings.settings.value.useProxies),
            )
            preview.setComposition(composition, _state.value.positionUs, playWhenReady = false)
        }
    }

    fun setPreviewQuality(shortSide: Int) {
        _state.update { it.copy(previewShortSide = shortSide) }
        rebuildPreview(immediate = true)
    }

    fun togglePlay() {
        if (_state.value.isPlaying) preview.pause() else {
            val p = project ?: return
            if (_state.value.positionUs >= p.durationUs - 50_000) seekTo(0)
            preview.play()
        }
    }

    fun pause() = preview.pause()

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            while (isActive) {
                _state.update { it.copy(positionUs = preview.positionUs) }
                delay(33)
            }
        }
    }

    fun scrubTo(us: Long) {
        if (_state.value.isPlaying) preview.pause()
        val d = project?.durationUs ?: 0L
        val pos = us.coerceIn(0L, d)
        _state.update { it.copy(positionUs = pos) }
        val now = SystemClock.uptimeMillis()
        if (now - lastSeekAt > 60) {
            lastSeekAt = now
            preview.seekTo(pos)
        }
    }

    fun scrubEnd() = preview.seekTo(_state.value.positionUs)

    fun seekTo(us: Long) {
        _state.update { it.copy(positionUs = us) }
        preview.seekTo(us)
    }

    fun zoom(factor: Float) = _state.update { it.copy(pxPerSecond = (it.pxPerSecond * factor).coerceIn(8f, 600f)) }

    // ------------------------------------------------------------------ seleção e painéis

    fun select(sel: Selection) {
        _state.update {
            it.copy(
                selection = sel,
                panel = when (sel) {
                    is Selection.TransitionAt -> Panel.TRANSITION
                    is Selection.Music -> Panel.MUSIC
                    is Selection.Text -> if (it.panel == Panel.TEXT_STYLE) Panel.TEXT_STYLE else Panel.NONE
                    else -> Panel.NONE
                },
            )
        }
    }

    fun openPanel(panel: Panel) = _state.update { it.copy(panel = if (it.panel == panel) Panel.NONE else panel) }

    fun closePanel() = _state.update { it.copy(panel = Panel.NONE) }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    private fun toast(msg: String) = _state.update { it.copy(message = msg) }

    val selectedClipIndex: Int
        get() {
            val sel = _state.value.selection as? Selection.Clip ?: return -1
            return project?.clips?.indexOfFirst { it.id == sel.id } ?: -1
        }

    /** Clipe selecionado ou, se nada selecionado, o clipe sob a agulha. */
    fun targetClipIndex(): Int {
        val idx = selectedClipIndex
        if (idx >= 0) return idx
        val p = project ?: return -1
        return TimelineMath.positionAt(p.clips, _state.value.positionUs)?.index ?: -1
    }

    fun updateTargetClipLive(f: (VideoClip) -> VideoClip) {
        val idx = targetClipIndex()
        if (idx < 0) return
        live { _, cur -> ProjectOps.updateClip(cur, idx, f) }
    }

    fun updateTargetClip(f: (VideoClip) -> VideoClip) {
        val idx = targetClipIndex()
        if (idx < 0) return
        commit { ProjectOps.updateClip(it, idx, f) }
    }

    // ------------------------------------------------------------------ operações de clipe

    fun splitAtPlayhead() {
        val p = project ?: return
        val before = p.clips.size
        commit { ProjectOps.splitAt(it, _state.value.positionUs) }
        if (project?.clips?.size == before) toast("Posicione a agulha dentro de um clipe (longe das bordas) para dividir.")
    }

    fun deleteSelected() {
        when (val sel = _state.value.selection) {
            is Selection.Clip -> commit { p -> ProjectOps.deleteClip(p, p.clips.indexOfFirst { it.id == sel.id }) }
            is Selection.Text -> commit { ProjectOps.deleteText(it, sel.id) }
            is Selection.Music -> commit { ProjectOps.deleteMusic(it, sel.id) }
            else -> {}
        }
        _state.update { it.copy(selection = Selection.None, panel = Panel.NONE) }
    }

    fun duplicateSelected() {
        when (val sel = _state.value.selection) {
            is Selection.Clip -> commit { p -> ProjectOps.duplicateClip(p, p.clips.indexOfFirst { it.id == sel.id }) }
            is Selection.Text -> commit { p ->
                val t = p.texts.first { it.id == sel.id }
                ProjectOps.addText(p, t.copy(id = Ids.new(), startUs = t.endUs, endUs = t.endUs + t.durationUs))
            }
            else -> {}
        }
    }

    fun trimStartToPlayhead() = commit { ProjectOps.trimStartToTime(it, _state.value.positionUs) }
    fun trimEndToPlayhead() = commit { ProjectOps.trimEndToTime(it, _state.value.positionUs) }

    fun trimClip(index: Int, edge: Edge, deltaUs: Long) = live { base, cur ->
        val b = base.clips.getOrNull(index) ?: return@live cur
        val srcDelta = (deltaUs * b.speed).toLong()
        val updated = if (edge == Edge.START) ProjectOps.setTrimStart(b, b.trimStartUs + srcDelta)
        else ProjectOps.setTrimEnd(b, b.trimEndUs + srcDelta)
        ProjectOps.updateClip(cur, index) { updated }
    }

    fun moveClip(from: Int, to: Int) = commit { ProjectOps.moveClip(it, from, to) }

    fun setSpeed(speed: Float) {
        val idx = targetClipIndex()
        if (idx < 0) return
        live { _, cur -> ProjectOps.setSpeed(cur, idx, speed) }
    }

    fun setTransition(afterIndex: Int, t: Transition) =
        commit { ProjectOps.updateClip(it, afterIndex) { c -> c.copy(transitionOut = t) } }

    fun applyTransitionToAll(t: Transition) = commit { p ->
        p.copy(clips = p.clips.mapIndexed { i, c -> if (i < p.clips.lastIndex) c.copy(transitionOut = t) else c })
    }

    fun setAspect(aspect: AspectRatio) {
        commit { it.copy(aspect = aspect) }
    }

    fun rename(name: String) = commit { it.copy(name = name.ifBlank { it.name }) }

    // ------------------------------------------------------------------ quadros-chave

    fun clipLocalTime(index: Int): Long {
        val p = project ?: return 0L
        val starts = TimelineMath.clipStarts(p.clips)
        val c = p.clips.getOrNull(index) ?: return 0L
        return (_state.value.positionUs - starts[index]).coerceIn(0L, c.outputDurationUs)
    }

    fun setTransformLive(t: Transform) {
        val idx = targetClipIndex()
        if (idx < 0) return
        val local = clipLocalTime(idx)
        live { _, cur ->
            ProjectOps.updateClip(cur, idx) { c ->
                if (c.keyframes.isEmpty()) c.copy(transform = t) else Keyframes.upsert(c, local, t)
            }
        }
    }

    fun toggleKeyframe() {
        val idx = targetClipIndex()
        if (idx < 0) return
        val local = clipLocalTime(idx)
        commit { p ->
            ProjectOps.updateClip(p, idx) { c ->
                if (Keyframes.hasKeyframeNear(c, local)) Keyframes.removeNear(c, local)
                else Keyframes.upsert(c, local, Keyframes.evaluate(c, local))
            }
        }
    }

    fun clearKeyframes() = updateTargetClip { it.copy(keyframes = emptyList()) }

    // ------------------------------------------------------------------ textos

    fun addText(content: String) {
        val p = project ?: return
        if (p.clips.isEmpty()) { toast("Adicione um clipe antes de inserir textos."); return }
        val start = _state.value.positionUs.coerceAtMost((p.durationUs - ProjectOps.MIN_CLIP_US).coerceAtLeast(0))
        val item = TextItem(Ids.new(), content, start, start + 3_000_000L)
        commit { ProjectOps.addText(it, item) }
        _state.update { it.copy(selection = Selection.Text(item.id), panel = Panel.TEXT_STYLE) }
    }

    fun startEditText(id: String?) = _state.update { it.copy(editingTextId = id) }

    fun setTextContent(id: String, content: String) = commit { ProjectOps.updateText(it, id) { t -> t.copy(text = content) } }

    fun updateTextLive(id: String, f: (TextItem) -> TextItem) = live { _, cur -> ProjectOps.updateText(cur, id, f) }

    fun updateText(id: String, f: (TextItem) -> TextItem) = commit { ProjectOps.updateText(it, id, f) }

    fun moveText(id: String, deltaUs: Long) = live { base, cur ->
        val b = base.texts.firstOrNull { it.id == id } ?: return@live cur
        val moved = ProjectOps.moveText(b, b.startUs + deltaUs, cur.durationUs)
        cur.copy(texts = cur.texts.map { if (it.id == id) moved else it })
    }

    fun trimText(id: String, edge: Edge, deltaUs: Long) = live { base, cur ->
        val b = base.texts.firstOrNull { it.id == id } ?: return@live cur
        val n = if (edge == Edge.START) b.copy(startUs = (b.startUs + deltaUs).coerceIn(0L, b.endUs - ProjectOps.MIN_CLIP_US))
        else b.copy(endUs = (b.endUs + deltaUs).coerceAtLeast(b.startUs + ProjectOps.MIN_CLIP_US))
        ProjectOps.updateText(cur, id) { n }
    }

    fun importSrt(uri: Uri) {
        viewModelScope.launch {
            val text = runCatching {
                getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            }.getOrNull()
            val cues = text?.let { Srt.parse(it) }.orEmpty()
            if (cues.isEmpty()) { toast("Nenhuma legenda encontrada no arquivo."); return@launch }
            commit { p ->
                p.copy(
                    texts = p.texts + cues.map {
                        TextItem(
                            Ids.new(), it.text, it.startUs, it.endUs, y = 0.88f, size = 0.045f,
                            background = true, bold = false, fade = false, isSubtitle = true,
                        )
                    },
                )
            }
            toast("${cues.size} legendas importadas.")
        }
    }

    fun subtitlesAsSrt(): String {
        val p = project ?: return ""
        return Srt.write(
            p.texts.filter { it.isSubtitle }.sortedBy { it.startUs }
                .map { com.vagabundogames.editor.core.subtitle.SubtitleCue(it.startUs, it.endUs, it.text) },
        )
    }

    // ------------------------------------------------------------------ importação

    private fun persist(uri: Uri) {
        runCatching {
            getApplication<Application>().contentResolver
                .takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun importMedia(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(busy = Busy("Importando mídias…")) }
            val ctx = getApplication<Application>()
            val clips = mutableListOf<VideoClip>()
            var failed = 0
            for (u in uris) {
                persist(u)
                val info = MediaProbe.probe(ctx, u)
                if (info == null || (info.type == MediaType.VIDEO && (info.durationUs <= 0 || !info.hasVideo))) {
                    failed++
                    continue
                }
                clips += if (info.type == MediaType.IMAGE) {
                    VideoClip(
                        id = Ids.new(), uri = u.toString(), type = MediaType.IMAGE, name = info.name,
                        sourceDurationUs = ProjectOps.IMAGE_MAX_US, width = info.width, height = info.height,
                        hasAudio = false, trimStartUs = 0L, trimEndUs = ProjectOps.DEFAULT_IMAGE_US,
                    )
                } else {
                    VideoClip(
                        id = Ids.new(), uri = u.toString(), type = MediaType.VIDEO, name = info.name,
                        sourceDurationUs = info.durationUs, width = info.width, height = info.height,
                        hasAudio = info.hasAudio,
                    )
                }
            }
            _state.update { it.copy(busy = null) }
            if (clips.isNotEmpty()) {
                val p = project ?: return@launch
                val pos = TimelineMath.positionAt(p.clips, _state.value.positionUs)
                val at = if (pos == null) 0 else if (pos.localUs > pos.clip.outputDurationUs / 2) pos.index + 1 else pos.index
                commit { ProjectOps.addClips(it, clips, if (p.clips.isEmpty()) 0 else at) }
                if (clips.any { it.type == MediaType.VIDEO && ProxyGenerator.isHeavy(it.width, it.height) }) {
                    toast("Vídeo pesado detectado: use Editar › Proxy para uma prévia mais fluida.")
                }
            }
            if (failed > 0) toast("$failed arquivo(s) não puderam ser lidos.")
        }
    }

    fun importMusic(uri: Uri) {
        viewModelScope.launch {
            persist(uri)
            val info = MediaProbe.probe(getApplication(), uri)
            if (info == null || info.durationUs <= 0 || !info.hasAudio) {
                toast("Não foi possível ler o áudio.")
                return@launch
            }
            val clip = AudioClip(Ids.new(), uri.toString(), info.name, info.durationUs)
            commit { ProjectOps.addMusic(it, clip) }
            _state.update { it.copy(selection = Selection.Music(clip.id), panel = Panel.MUSIC) }
        }
    }

    fun updateMusicLive(id: String, f: (AudioClip) -> AudioClip) = live { _, cur -> ProjectOps.updateMusic(cur, id, f) }

    fun setMusicLoop(loop: Boolean) = commit { it.copy(musicLoop = loop) }

    // ------------------------------------------------------------------ proxy e IA

    fun generateProxyForTarget() {
        val idx = targetClipIndex()
        val clip = project?.clips?.getOrNull(idx) ?: return
        if (clip.type != MediaType.VIDEO) { toast("Proxies só se aplicam a vídeos."); return }
        preview.pause()
        val gen = ProxyGenerator(getApplication()).also { proxyGenerator = it }
        _state.update { it.copy(busy = Busy("Gerando proxy (prévia leve)…", 0f, cancellable = true)) }
        gen.generate(clip.uri, clip.width, clip.height,
            onProgress = { pr -> _state.update { it.copy(busy = it.busy?.copy(progress = pr / 100f)) } },
            onDone = { file, error ->
                proxyGenerator = null
                _state.update { it.copy(busy = null) }
                if (file != null) {
                    // Não entra no histórico: proxy não altera o resultado final.
                    val p = project ?: return@generate
                    _state.update { s ->
                        s.copy(project = p.copy(clips = p.clips.map { if (it.uri == clip.uri) it.copy(proxyPath = file.absolutePath) else it }))
                    }
                    scheduleSave()
                    rebuildPreview(immediate = true)
                    toast("Proxy pronto. A prévia agora usa a versão leve.")
                } else if (error != null) toast(error)
            },
        )
    }

    fun detectScenes(sensitivity: Float) {
        val idx = targetClipIndex()
        val clip = project?.clips?.getOrNull(idx) ?: return
        if (clip.type != MediaType.VIDEO) { toast("Selecione um clipe de vídeo."); return }
        preview.pause()
        aiJob?.cancel()
        aiJob = viewModelScope.launch {
            _state.update { it.copy(busy = Busy("Analisando cenas…", 0f, cancellable = true)) }
            val cuts = runCatching {
                SceneDetector.detect(getApplication(), clip.uri, clip.trimStartUs, clip.trimEndUs, sensitivity) { pr ->
                    _state.update { it.copy(busy = it.busy?.copy(progress = pr)) }
                }
            }.getOrDefault(emptyList())
            _state.update { it.copy(busy = null) }
            if (cuts.isEmpty()) {
                toast("Nenhuma mudança de cena encontrada.")
            } else {
                commit { p ->
                    val i = p.clips.indexOfFirst { it.id == clip.id }
                    ProjectOps.splitAtSourceTimes(p, i, cuts)
                }
                toast("Clipe dividido em ${cuts.size + 1} cenas.")
            }
        }
    }

    fun autoColor() {
        val idx = targetClipIndex()
        val clip = project?.clips?.getOrNull(idx) ?: return
        aiJob?.cancel()
        aiJob = viewModelScope.launch {
            _state.update { it.copy(busy = Busy("Analisando cores…")) }
            val result: Triple<Float, Float, Float>? = runCatching {
                if (clip.type == MediaType.VIDEO) {
                    SceneDetector.autoColor(getApplication(), clip.uri, clip.trimStartUs, clip.trimEndUs)
                } else {
                    val bmp = com.vagabundogames.editor.renderer.ThumbnailCache.get(getApplication(), clip.uri, clip.type, 0, 256)
                    bmp?.let { SceneDetector.autoColorForBitmap(it) }
                }
            }.getOrNull()
            _state.update { it.copy(busy = null) }
            if (result == null) { toast("Não foi possível analisar o clipe."); return@launch }
            val (b, c, s) = result
            commit { p ->
                val i = p.clips.indexOfFirst { it.id == clip.id }
                ProjectOps.updateClip(p, i) { it.copy(color = it.color.copy(brightness = b, contrast = c, saturation = s)) }
            }
            toast("Cor ajustada automaticamente.")
        }
    }

    fun cancelBusy() {
        proxyGenerator?.cancel()
        proxyGenerator = null
        aiJob?.cancel()
        _state.update { it.copy(busy = null) }
    }

    // ------------------------------------------------------------------ salvamento

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(800)
            project?.let { repo.save(it) }
        }
    }

    fun saveNow() {
        saveJob?.cancel()
        val p = project ?: return
        viewModelScope.launch { repo.save(p) }
    }

    /** Chamado ao sair normalmente do editor: limpa a marca de recuperação. */
    fun closeEditor() {
        saveJob?.cancel()
        project?.let { p -> runBlocking { repo.save(p) } }
        settings.openProjectId = null
    }

    fun currentProject(): Project? = project

    /** Tela do editor visível: (re)cria a prévia e marca o projeto como aberto. */
    fun onScreenVisible() {
        settings.openProjectId = projectId
        if (project != null) rebuildPreview(immediate = true)
    }

    /** Tela oculta (exportação, início): libera decodificadores e memória da prévia. */
    fun onScreenHidden() {
        rebuildJob?.cancel()
        pollJob?.cancel()
        preview.setComposition(null, 0L, playWhenReady = false)
    }

    override fun onCleared() {
        preview.release()
        proxyGenerator?.cancel()
        super.onCleared()
    }
}
