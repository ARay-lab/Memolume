package com.araylab.memolume.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

@Immutable
internal data class MemolumePalette(
    val isDark: Boolean,
    val canvas: Color,
    val card: Color,
    val cardSoft: Color,
    val cardBorder: Color,
    val ink: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val accent: Color,
    val accentSecondary: Color,
    val accentSoft: Color,
    val accentText: Color,
    val auraTop: Color,
    val auraMid: Color,
    val glassSurface: Color,
    val glassBorder: Color,
    val codeSurface: Color,
    val heat1: Color,
    val heat2: Color,
    val heat3: Color,
    val heat4: Color,
    val danger: Color,
)

private val lightPalette = MemolumePalette(
    isDark = false,
    canvas = Color(0xFFF3F5F9),
    card = Color(0xFFFFFFFF),
    cardSoft = Color(0xFFEEF1F7),
    cardBorder = Color(0x0F0F172A),
    ink = Color(0xFF111420),
    inkSecondary = Color(0xFF52596E),
    inkMuted = Color(0xFF8D95AA),
    accent = Color(0xFF3B5BDB),
    accentSecondary = Color(0xFF5C7CFA),
    accentSoft = Color(0x1A3B5BDB),
    accentText = Color(0xFF2F4BC4),
    auraTop = Color(0x214F6EF7),
    auraMid = Color(0x0E7C5CFA),
    glassSurface = Color(0xDEFFFFFF),
    glassBorder = Color(0xEBFFFFFF),
    codeSurface = Color(0xFFF6F8FC),
    heat1 = Color(0x243B5BDB),
    heat2 = Color(0x5C3B5BDB),
    heat3 = Color(0xA63B5BDB),
    heat4 = Color(0xFF3B5BDB),
    danger = Color(0xFFC93B2B),
)

private val darkPalette = MemolumePalette(
    isDark = true,
    canvas = Color(0xFF0B0D13),
    card = Color(0xFF151822),
    cardSoft = Color(0xFF1E2230),
    cardBorder = Color(0x14FFFFFF),
    ink = Color(0xFFEFF2FA),
    inkSecondary = Color(0xFFA2AAC0),
    inkMuted = Color(0xFF68718A),
    accent = Color(0xFF6B8AFF),
    accentSecondary = Color(0xFF849DFF),
    accentSoft = Color(0x296B8AFF),
    accentText = Color(0xFF8CA5FF),
    auraTop = Color(0x2E5C7CFA),
    auraMid = Color(0x128B5CF6),
    glassSurface = Color(0xD9191D29),
    glassBorder = Color(0x1FFFFFFF),
    codeSurface = Color(0xFF10131C),
    heat1 = Color(0x296B8AFF),
    heat2 = Color(0x616B8AFF),
    heat3 = Color(0xAD6B8AFF),
    heat4 = Color(0xFF5C7CFA),
    danger = Color(0xFFF06D5D),
)

internal val LocalMemolumePalette = staticCompositionLocalOf { lightPalette }

private val lightColors = lightColorScheme(
    primary = lightPalette.accent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE5EBFF),
    onPrimaryContainer = lightPalette.accentText,
    background = lightPalette.canvas,
    onBackground = lightPalette.ink,
    surface = lightPalette.card,
    onSurface = lightPalette.ink,
    surfaceVariant = lightPalette.cardSoft,
    onSurfaceVariant = lightPalette.inkSecondary,
    outline = lightPalette.inkMuted,
    outlineVariant = Color(0xFFE3E7F0),
    error = lightPalette.danger,
)

private val darkColors = darkColorScheme(
    primary = darkPalette.accent,
    onPrimary = Color(0xFF0A1538),
    primaryContainer = Color(0xFF212C54),
    onPrimaryContainer = Color(0xFFD0DCFF),
    background = darkPalette.canvas,
    onBackground = darkPalette.ink,
    surface = darkPalette.card,
    onSurface = darkPalette.ink,
    surfaceVariant = darkPalette.cardSoft,
    onSurfaceVariant = darkPalette.inkSecondary,
    outline = darkPalette.inkMuted,
    outlineVariant = Color(0xFF252A3A),
    error = darkPalette.danger,
)

private val memolumeTypography = Typography(
    displaySmall = TextStyle(
        fontSize = 30.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp,
    ),
    headlineLarge = TextStyle(
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp,
    ),
    headlineMedium = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
    ),
    headlineSmall = TextStyle(
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.5.sp,
        lineHeight = 25.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    ),
)

@Composable
internal fun MemolumeTheme(
    preference: ThemePreference = ThemePreference.SYSTEM,
    content: @Composable () -> Unit,
) {
    val isDark = when (preference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }
    val palette = if (isDark) darkPalette else lightPalette
    CompositionLocalProvider(LocalMemolumePalette provides palette) {
        MaterialTheme(
            colorScheme = if (isDark) darkColors else lightColors,
            typography = memolumeTypography,
            content = content,
        )
    }
}
