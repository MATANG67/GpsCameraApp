package com.me.gpscam.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkPalette = darkColorScheme(
    primary = Color(0xFFE6C068),
    onPrimary = Color(0xFF1A1511),
    secondary = Color(0xFF7FD1AE),
    background = Color(0xFF0E0B09),
    surface = Color(0xFF1A1511),
    onBackground = Color(0xFFF5ECE0),
    onSurface = Color(0xFFF5ECE0)
)

@Composable
fun GpsCamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkPalette,
        content = content
    )
}
