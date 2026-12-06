package com.adie.builder.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object AdieColors {
    val ObsidianBg = Color(0xFF0A0B0F)
    val SlateSurface = Color(0xFF12131A)
    val SlateElevated = Color(0xFF1C1E2B)
    val HairlineBorder = Color(0xFF282B3C)
    val BuildBtnSurface = Color(0xFF3E3859)
    val BuildBtnBorder = Color(0xFF5D5585)
    val StatusGreenBg = Color(0xFF0A2A1B)
    val StatusGreenText = Color(0xFF22C55E)
    val CyanAccent = Color(0xFF22D3EE)
    val EmeraldOk = Color(0xFF10B981)
    val AmberWarn = Color(0xFFF59E0B)
    val CrimsonErr = Color(0xFFEF4444)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextMuted = Color(0xFF8B92A5)
}

private val DarkScheme = darkColorScheme(
    primary = AdieColors.CyanAccent,
    secondary = AdieColors.EmeraldOk,
    background = AdieColors.ObsidianBg,
    surface = AdieColors.SlateSurface,
    surfaceVariant = AdieColors.SlateElevated,
    onPrimary = Color(0xFF041218),
    onBackground = AdieColors.TextPrimary,
    onSurface = AdieColors.TextPrimary,
    error = AdieColors.CrimsonErr
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF0284C7),
    secondary = Color(0xFF059669),
    background = Color(0xFFF1F5F9),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE2E8F0)
)

@Composable
fun AdieTheme(darkTheme: Boolean = true, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkScheme else LightScheme,
        content = content
    )
}
