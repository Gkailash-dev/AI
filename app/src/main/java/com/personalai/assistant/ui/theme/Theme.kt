package com.personalai.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Background = Color(0xFF0E1116)
val Surface = Color(0xFF161B22)
val SurfaceHigh = Color(0xFF1F2630)
val Accent = Color(0xFF8AB4FF)
val AccentContainer = Color(0xFF1E3A6B)
val OnBackground = Color(0xFFE6EAF0)
val OnSurfaceMuted = Color(0xFF9AA4B2)
val StatusGreen = Color(0xFF4ADE80)

private val DarkColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF0B1B36),
    primaryContainer = AccentContainer,
    onPrimaryContainer = Color(0xFFD6E4FF),
    background = Background,
    onBackground = OnBackground,
    surface = Surface,
    onSurface = OnBackground,
    surfaceVariant = SurfaceHigh,
    onSurfaceVariant = OnSurfaceMuted,
    surfaceContainer = Surface,
    surfaceContainerHigh = SurfaceHigh,
)

/** Dark-only by design: the app has a single, modern dark look. */
@Composable
fun PersonalAITheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        typography = androidx.compose.material3.Typography(),
        content = content,
    )
}
