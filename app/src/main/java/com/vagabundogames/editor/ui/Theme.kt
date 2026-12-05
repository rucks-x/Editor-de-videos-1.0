package com.vagabundogames.editor.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.vagabundogames.editor.storage.ThemeMode

private val Dark = darkColorScheme(
    primary = Color(0xFF9F7AEA),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3B2A63),
    secondary = Color(0xFF22D3EE),
    background = Color(0xFF0F0F14),
    surface = Color(0xFF15151C),
    surfaceContainerLowest = Color(0xFF0B0B0F),
    surfaceContainer = Color(0xFF1C1C25),
)

private val Light = lightColorScheme(
    primary = Color(0xFF6D28D9),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE9DDFF),
    secondary = Color(0xFF0891B2),
    background = Color(0xFFF8F7FB),
    surface = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFEDEBF3),
)

@Composable
fun EditorTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
}
