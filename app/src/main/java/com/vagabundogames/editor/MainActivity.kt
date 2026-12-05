package com.vagabundogames.editor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.vagabundogames.editor.editor.EditorScreen
import com.vagabundogames.editor.export.ExportScreen
import com.vagabundogames.editor.storage.SettingsStore
import com.vagabundogames.editor.ui.EditorTheme
import com.vagabundogames.editor.ui.HomeScreen
import com.vagabundogames.editor.ui.SettingsScreen

@UnstableApi
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settingsStore = SettingsStore.get(this)
        val recoverId = if (savedInstanceState == null) settingsStore.openProjectId else null
        setContent {
            val settings by settingsStore.settings.collectAsStateWithLifecycle()
            EditorTheme(settings.theme) {
                Surface(Modifier.fillMaxSize()) {
                    // Navegação simples por rota (sobrevive a rotação/recriação).
                    var route by rememberSaveable { mutableStateOf("home") }
                    var recover by rememberSaveable { mutableStateOf(recoverId) }
                    when {
                        route.startsWith("editor:") -> EditorScreen(
                            projectId = route.removePrefix("editor:"),
                            onBack = { route = "home" },
                            onExport = { p -> route = "export:${p.id}" },
                        )
                        route.startsWith("export:") -> ExportScreen(
                            projectId = route.removePrefix("export:"),
                            onBack = { route = "editor:" + route.removePrefix("export:") },
                        )
                        route == "settings" -> SettingsScreen(onBack = { route = "home" })
                        else -> HomeScreen(
                            recoverProjectId = recover,
                            onDismissRecover = {
                                recover = null
                                settingsStore.openProjectId = null
                            },
                            onOpenProject = { id -> recover = null; route = "editor:$id" },
                            onOpenSettings = { route = "settings" },
                        )
                    }
                }
            }
        }
    }
}
