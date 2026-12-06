package com.adie.builder.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object AdieColors {
    val ObsidianBg = Color(0xFF0A0E14)
    val SlateSurface = Color(0xFF121822)
    val SlateElevated = Color(0xFF192231)
    val HairlineBorder = Color(0xFF263347)
    val CyanAccent = Color(0xFF22D3EE)
    val EmeraldOk = Color(0xFF10B981)
    val AmberWarn = Color(0xFFF59E0B)
    val CrimsonErr = Color(0xFFEF4444)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextMuted = Color(0xFF94A3B8)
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
