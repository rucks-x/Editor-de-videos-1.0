package com.vagabundogames.editor.storage

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    /** Lado menor da prévia em pixels; 0 = automático conforme o aparelho. */
    val previewQuality: Int = 0,
    val useProxies: Boolean = true,
    val defaultExportShortSide: Int = 1080,
    val defaultFps: Int = 30,
)

/** Preferências gerais + marcação de projeto aberto (recuperação após encerramento inesperado). */
class SettingsStore private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun read() = AppSettings(
        theme = ThemeMode.entries.firstOrNull { it.name == prefs.getString("theme", null) } ?: ThemeMode.SYSTEM,
        previewQuality = prefs.getInt("previewQuality", 0),
        useProxies = prefs.getBoolean("useProxies", true),
        defaultExportShortSide = prefs.getInt("exportShortSide", 1080),
        defaultFps = prefs.getInt("fps", 30),
    )

    fun update(f: (AppSettings) -> AppSettings) {
        val s = f(_settings.value)
        prefs.edit()
            .putString("theme", s.theme.name)
            .putInt("previewQuality", s.previewQuality)
            .putBoolean("useProxies", s.useProxies)
            .putInt("exportShortSide", s.defaultExportShortSide)
            .putInt("fps", s.defaultFps)
            .apply()
        _settings.value = s
    }

    /** Projeto que estava aberto quando o app foi encerrado sem fechar o editor. */
    var openProjectId: String?
        get() = prefs.getString("openProject", null)
        set(value) {
            prefs.edit().putString("openProject", value).commit()
        }

    companion object {
        @Volatile private var instance: SettingsStore? = null
        fun get(context: Context): SettingsStore =
            instance ?: synchronized(this) { instance ?: SettingsStore(context).also { instance = it } }
    }
}
