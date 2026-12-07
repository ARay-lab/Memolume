package com.araylab.memolume.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val lightColors = lightColorScheme(
    primary = Color(0xFF6B4C29),
    onPrimary = Color.White,
    background = Color(0xFFFCF8F0),
    onBackground = Color(0xFF24201B),
    surface = Color(0xFFFCF8F0),
    onSurface = Color(0xFF24201B),
    surfaceVariant = Color(0xFFF1E8D9),
    onSurfaceVariant = Color(0xFF62574A),
    outline = Color(0xFF897C6D),
    outlineVariant = Color(0xFFDED0BE),
)

private val darkColors = darkColorScheme(
    primary = Color(0xFFE9BF91),
    onPrimary = Color(0xFF3F2B13),
    background = Color(0xFF201C18),
    onBackground = Color(0xFFF5ECE0),
    surface = Color(0xFF201C18),
    onSurface = Color(0xFFF5ECE0),
    surfaceVariant = Color(0xFF342C23),
    onSurfaceVariant = Color(0xFFCEC0AF),
    outline = Color(0xFFA29482),
    outlineVariant = Color(0xFF4E4336),
)

@Composable
internal fun MemolumeTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColors else lightColors, content = content)
}
