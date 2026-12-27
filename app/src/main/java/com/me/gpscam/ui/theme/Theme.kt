package com.me.gpscam.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkPalette = darkColorScheme(
    primary = Color(0xFFFFD60A),
    onPrimary = Color.Black,
    secondary = Color(0xFF64D2FF),
    background = Color.Black,
    surface = Color(0xFF14171D),
    onBackground = Color.White,
    onSurface = Color.White
)

@Composable
fun GpsCamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkPalette,
        content = content
    )
}
