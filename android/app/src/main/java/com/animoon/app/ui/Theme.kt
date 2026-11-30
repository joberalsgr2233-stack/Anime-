package com.animoon.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Violet = Color(0xFF8B5CF6)
val Pink = Color(0xFFFF4D8D)
val Ink = Color(0xFF0B0B12)

private val Scheme = darkColorScheme(
    primary = Violet,
    onPrimary = Color.White,
    secondary = Pink,
    background = Ink,
    onBackground = Color(0xFFEDEDF5),
    surface = Color(0xFF15151F),
    onSurface = Color(0xFFEDEDF5),
    surfaceVariant = Color(0xFF1E1E2C),
    onSurfaceVariant = Color(0xFFA8A8BD),
    surfaceContainer = Color(0xFF15151F),
    surfaceContainerHigh = Color(0xFF1A1A27),
    primaryContainer = Color(0xFF2A1F52),
    onPrimaryContainer = Color(0xFFE5DBFF),
)

@Composable
fun AnimoonTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = Typography(), content = content)
}
