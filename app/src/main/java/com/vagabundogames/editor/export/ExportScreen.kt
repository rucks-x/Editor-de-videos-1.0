package com.vagabundogames.editor.export

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vagabundogames.editor.core.model.AspectRatio
import com.vagabundogames.editor.core.model.Project
import com.vagabundogames.editor.renderer.Compression
import com.vagabundogames.editor.renderer.Destination
import com.vagabundogames.editor.renderer.DeviceCapabilities
import com.vagabundogames.editor.renderer.ExportSettings
import com.vagabundogames.editor.renderer.OutputFormat
import com.vagabundogames.editor.renderer.QualityPreset
import com.vagabundogames.editor.renderer.RESOLUTIONS
import com.vagabundogames.editor.renderer.VideoCodec
import com.vagabundogames.editor.storage.ProjectRepository
import com.vagabundogames.editor.storage.SettingsStore

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportScreen(projectId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { ProjectRepository.get(context) }
    val defaults = remember { SettingsStore.get(context).settings.value }
    val project by produceState<Project?>(null, projectId) { value = repo.load(projectId) }
    val exportState by ExportManager.state.collectAsStateWithLifecycle()

    val back = {
        ExportManager.reset()
        onBack()
    }
    BackHandler { if (exportState !is ExportState.Running) back() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Exportar") },
                navigationIcon = {
                    IconButton(onClick = back, enabled = exportState !is ExportState.Running) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar")
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val p = project
            when (val st = exportState) {
                is ExportState.Running -> ProgressView(st) { ExportManager.cancel(context) }
                is ExportState.Done -> ResultView(
                    title = "Vídeo exportado!",
                    body = "Salvo em ${st.location} (%.1f MB).".format(st.sizeBytes / 1_048_576.0),
                    primary = Pair<String, () -> Unit>("Compartilhar") {
                        st.uri?.let { uri ->
                            val send = Intent(Intent.ACTION_SEND).setType("video/mp4")
                                .putExtra(Intent.EXTRA_STREAM, uri)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            context.startActivity(Intent.createChooser(send, "Compartilhar vídeo"))
                        }
                    },
                    secondary = Pair<String, () -> Unit>("Abrir") {
                        st.uri?.let { uri ->
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/*")
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                )
                            }
                        }
                    },
                    onBack = back,
                )
                is ExportState.Failed -> ResultView(
                    title = "A exportação falhou",
                    body = st.message,
                    primary = Pair<String, () -> Unit>("Tentar novamente") { ExportManager.reset() },
                    secondary = null,
                    onBack = back,
                )
                ExportState.Cancelled -> ResultView(
                    title = "Exportação cancelada",
                    body = "Nenhum arquivo foi salvo.",
                    primary = Pair<String, () -> Unit>("Voltar às opções") { ExportManager.reset() },
                    secondary = null,
                    onBack = back,
                )
                ExportState.Idle -> if (p == null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    ExportOptions(p, defaults.defaultExportShortSide, defaults.defaultFps)
                }
            }
        }
    }
}

@Composable
private fun ExportOptions(project: Project, defaultShort: Int, defaultFps: Int) {
    val context = LocalContext.current
    var aspect by remember { mutableStateOf(project.aspect) }
    var codec by remember { mutableStateOf(VideoCodec.H264) }
    var shortSide by remember { mutableIntStateOf(defaultShort) }
    var custom by remember { mutableStateOf(false) }
    var customW by remember { mutableStateOf("1080") }
    var customH by remember { mutableStateOf("1920") }
    var fps by remember { mutableIntStateOf(defaultFps) }
    var quality by remember { mutableStateOf(QualityPreset.MEDIUM) }
    var manualBitrate by remember { mutableStateOf(false) }
    var bitrateMbps by remember { mutableFloatStateOf(12f) }
    var compression by remember { mutableStateOf(Compression.VBR) }
    var audioKbps by remember { mutableIntStateOf(192) }
    var fileName by remember { mutableStateOf(project.name) }
    var destination by remember { mutableStateOf(Destination.GALLERY) }
    var customUri by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val availableCodecs = remember { VideoCodec.entries.filter { DeviceCapabilities.hasEncoder(it.mime) } }

    val (w, h) = if (custom) {
        Pair(AspectRatio.even((customW.toIntOrNull() ?: 0).toFloat()), AspectRatio.even((customH.toIntOrNull() ?: 0).toFloat()))
    } else aspect.sizeForShortSide(shortSide)

    val settings = ExportSettings(
        width = w, height = h, fps = fps,
        videoBitrate = if (manualBitrate) (bitrateMbps * 1_000_000).toInt() else 0,
        codec = codec, compression = compression, quality = quality,
        audioBitrate = audioKbps * 1000, format = OutputFormat.MP4,
        fileName = fileName, destination = destination, customUri = customUri,
    )
    val supported = w >= 16 && h >= 16 && DeviceCapabilities.supportsSize(codec.mime, w, h)

    val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            customUri = uri.toString()
            destination = Destination.CUSTOM
        }
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val storageDenied = Build.VERSION.SDK_INT < 29 && destination == Destination.GALLERY &&
            granted[Manifest.permission.WRITE_EXTERNAL_STORAGE] == false
        if (storageDenied) error = "Permissão de armazenamento negada: escolha outro local ou permita o acesso."
        else ExportManager.start(context, ExportRequest(project.id, settings))
    }

    LaunchedEffect(w, h, codec) { error = null }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Label("Resolução")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(RESOLUTIONS) { r ->
                val (rw, rh) = aspect.sizeForShortSide(r.shortSide)
                val ok = DeviceCapabilities.supportsSize(codec.mime, rw, rh)
                FilterChip(!custom && shortSide == r.shortSide, { custom = false; shortSide = r.shortSide }, { Text(r.label) }, enabled = ok)
            }
            item { FilterChip(custom, { custom = true }, { Text("Personalizada") }) }
        }
        if (custom) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(customW, { customW = it.filter(Char::isDigit).take(4) }, label = { Text("Largura") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                OutlinedTextField(customH, { customH = it.filter(Char::isDigit).take(4) }, label = { Text("Altura") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
            }
        } else {
            Label("Proporção")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(AspectRatio.entries) { a -> FilterChip(aspect == a, { aspect = a }, { Text(a.label) }) }
            }
        }
        Text(
            "Saída: ${w}×${h}" + if (!supported) " — não suportada pelo codificador deste aparelho" else "",
            style = MaterialTheme.typography.bodySmall,
            color = if (supported) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
        )

        Label("Quadros por segundo")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf(24, 25, 30, 50, 60)) { f -> FilterChip(fps == f, { fps = f }, { Text("$f") }) }
        }
        Text("O FPS de saída não ultrapassa o dos vídeos de origem.", style = MaterialTheme.typography.bodySmall)

        Label("Codec")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(availableCodecs) { c -> FilterChip(codec == c, { codec = c }, { Text(c.label) }) }
        }

        Label("Qualidade / bitrate")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(QualityPreset.entries) { q -> FilterChip(!manualBitrate && quality == q, { manualBitrate = false; quality = q }, { Text(q.label) }) }
            item { FilterChip(manualBitrate, { manualBitrate = true }, { Text("Manual") }) }
        }
        if (manualBitrate) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Slider(bitrateMbps, { bitrateMbps = it }, valueRange = 1f..120f, modifier = Modifier.weight(1f))
                Text("%.0f Mbps".format(bitrateMbps), modifier = Modifier.padding(start = 8.dp))
            }
        } else {
            Text("Bitrate automático: %.1f Mbps".format(settings.effectiveVideoBitrate / 1_000_000.0), style = MaterialTheme.typography.bodySmall)
        }

        Label("Compressão")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(Compression.entries) { c -> FilterChip(compression == c, { compression = c }, { Text(c.label) }) }
        }

        Label("Áudio (AAC)")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf(96, 128, 192, 256, 320)) { k -> FilterChip(audioKbps == k, { audioKbps = k }, { Text("$k kbps") }) }
        }

        Label("Formato")
        Row { FilterChip(true, {}, { Text(OutputFormat.MP4.label) }) }

        Label("Nome do arquivo")
        OutlinedTextField(fileName, { fileName = it.take(80) }, singleLine = true, modifier = Modifier.fillMaxWidth())

        Label("Salvar em")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(destination == Destination.GALLERY, { destination = Destination.GALLERY }, { Text("Galeria") })
            FilterChip(destination == Destination.CUSTOM, { docPicker.launch("$fileName.mp4") }, { Text(if (customUri == null) "Escolher local…" else "Local escolhido") })
        }

        Spacer(Modifier.height(8.dp))
        Text(
            "Tamanho estimado: %.0f MB • duração %.1fs".format(
                settings.estimatedBytes(project.durationUs) / 1_048_576.0, project.durationUs / 1_000_000.0,
            ),
            style = MaterialTheme.typography.bodySmall,
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = {
                val perms = buildList {
                    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                    if (Build.VERSION.SDK_INT < 29 && destination == Destination.GALLERY) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }
                if (perms.isEmpty()) ExportManager.start(context, ExportRequest(project.id, settings))
                else permissions.launch(perms.toTypedArray())
            },
            enabled = supported && project.clips.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text("Exportar vídeo") }
        Text("Sem marca-d'água.", style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun Label(t: String) = Text(t, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))

@Composable
private fun ProgressView(st: ExportState.Running, onCancel: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Exportando… ${st.progress}%", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(16.dp))
        LinearProgressIndicator(progress = { st.progress / 100f }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        Text("Você pode sair do app; o progresso aparece nas notificações.", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = onCancel) { Text("Cancelar exportação") }
    }
}

@Composable
private fun ResultView(
    title: String,
    body: String,
    primary: Pair<String, () -> Unit>,
    secondary: Pair<String, () -> Unit>?,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(20.dp))
        Button(onClick = primary.second, modifier = Modifier.fillMaxWidth()) { Text(primary.first) }
        secondary?.let { OutlinedButton(onClick = it.second, modifier = Modifier.fillMaxWidth()) { Text(it.first) } }
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Voltar ao editor") }
    }
}
