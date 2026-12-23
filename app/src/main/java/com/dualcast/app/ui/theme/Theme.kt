package com.dualcast.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object CinemaColors {
    val Background = Color(0xFF0A0D14)
    val Surface = Color(0xFF121824)
    val SurfaceElevated = Color(0xFF1A2233)
    val Border = Color(0xFF253047)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val Cyan = Color(0xFF22D3EE)
    val CyanSoft = Color(0xFF0E3A4A)
    val Amber = Color(0xFFF59E0B)
    val AmberSoft = Color(0xFF3E2B0C)
    val Green = Color(0xFF34D399)
    val GreenSoft = Color(0xFF0D3326)
    val Red = Color(0xFFF87171)
    val RedSoft = Color(0xFF3C1618)
}

private val DualCastDarkScheme = darkColorScheme(
    primary = CinemaColors.Cyan,
    onPrimary = Color(0xFF042029),
    secondary = CinemaColors.Amber,
    onSecondary = Color(0xFF2B1800),
    background = CinemaColors.Background,
    onBackground = CinemaColors.TextPrimary,
    surface = CinemaColors.Surface,
    onSurface = CinemaColors.TextPrimary,
    surfaceVariant = CinemaColors.SurfaceElevated,
    onSurfaceVariant = CinemaColors.TextSecondary,
    error = CinemaColors.Red,
    outline = CinemaColors.Border
)

@Composable
fun DualCastTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DualCastDarkScheme,
        content = content
    )
}
