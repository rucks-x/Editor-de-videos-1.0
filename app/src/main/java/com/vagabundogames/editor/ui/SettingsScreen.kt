package com.vagabundogames.editor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vagabundogames.editor.BuildConfig
import com.vagabundogames.editor.renderer.DeviceCapabilities
import com.vagabundogames.editor.renderer.RESOLUTIONS
import com.vagabundogames.editor.storage.SettingsStore
import com.vagabundogames.editor.storage.ThemeMode
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { SettingsStore.get(context) }
    val s by store.settings.collectAsStateWithLifecycle()
    var cacheInfo by remember { mutableStateOf(proxySize(File(context.filesDir, "proxies"))) }
    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Configurações") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Section("Tema")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(ThemeMode.SYSTEM to "Sistema", ThemeMode.LIGHT to "Claro", ThemeMode.DARK to "Escuro").forEach { (m, l) ->
                    FilterChip(s.theme == m, { store.update { it.copy(theme = m) } }, { Text(l) })
                }
            }
            HorizontalDivider()
            Section("Qualidade da prévia")
            Text(
                "Automático: ${DeviceCapabilities.autoPreviewShortSide(context)}p neste aparelho. Valores menores economizam bateria e memória.",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "Auto", 360 to "360p", 540 to "540p", 720 to "720p").forEach { (v, l) ->
                    FilterChip(s.previewQuality == v, { store.update { it.copy(previewQuality = v) } }, { Text(l) })
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Usar arquivos proxy na prévia")
                    Text("Versões leves de vídeos pesados (gerados em Editar › Proxy).", style = MaterialTheme.typography.bodySmall)
                }
                Switch(s.useProxies, { v -> store.update { it.copy(useProxies = v) } })
            }
            OutlinedButton(onClick = {
                File(context.filesDir, "proxies").deleteRecursively()
                cacheInfo = proxySize(File(context.filesDir, "proxies"))
            }) { Text("Limpar proxies ($cacheInfo)") }
            HorizontalDivider()
            Section("Exportação padrão")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RESOLUTIONS.filter { it.shortSide in listOf(720, 1080, 1440, 2160) }.forEach { r ->
                    FilterChip(s.defaultExportShortSide == r.shortSide, { store.update { it.copy(defaultExportShortSide = r.shortSide) } }, { Text(r.label) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(24, 30, 60).forEach { f ->
                    FilterChip(s.defaultFps == f, { store.update { it.copy(defaultFps = f) } }, { Text("$f fps") })
                }
            }
            HorizontalDivider()
            Section("Aparelho")
            Text(DeviceCapabilities.summary(context), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            Text("Versão ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.labelSmall)
            Text("Sem marca-d'água. Processamento 100% local.", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

private fun proxySize(dir: File): String {
    val bytes = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    return "%.1f MB".format(bytes / 1_048_576.0)
}
