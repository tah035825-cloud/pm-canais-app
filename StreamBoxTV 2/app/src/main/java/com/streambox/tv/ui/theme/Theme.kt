package com.streambox.tv.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Paleta inspirada no Apple TV (tvOS): preto profundo, vidro fosco e azul Apple sutil
val BgDark = Color(0xFF090A0F)
val SurfaceDark = Color(0xFF13151C)
val CardDark = Color(0xFF1C1F2A)
val GlassBorder = Color(0x28FFFFFF)
val AppleBlue = Color(0xFF0A84FF)
val AccentCyan = Color(0xFF64D2FF)
val TextPrimary = Color(0xFFF5F5F7)
val TextSecondary = Color(0xFF98989D)
val DangerRed = Color(0xFFFF453A)

private val PmCanaisColorScheme = darkColorScheme(
    primary = AppleBlue,
    secondary = AccentCyan,
    background = BgDark,
    surface = SurfaceDark,
    surfaceVariant = CardDark,
    onPrimary = Color.White,
    onBackground = TextPrimary,
    onSurface = TextPrimary,
    onSurfaceVariant = TextSecondary,
    error = DangerRed
)

@Composable
fun StreamBoxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PmCanaisColorScheme,
        content = content
    )
}
