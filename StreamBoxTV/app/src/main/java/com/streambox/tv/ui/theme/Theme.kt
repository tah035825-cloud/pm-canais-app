package com.streambox.tv.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Paleta Patoense TV: fundo escuro confortável para TV + Verde, Amarelo e Azul
val BgDark = Color(0xFF07111E)
val SurfaceDark = Color(0xFF0D1B2E)
val CardDark = Color(0xFF152740)
val GlassBorder = Color(0x28FFFFFF)
val PatoGreen = Color(0xFF009C3B)
val PatoYellow = Color(0xFFFFDF00)
val PatoBlue = Color(0xFF0077FF)
val TextPrimary = Color(0xFFF5F7FA)
val TextSecondary = Color(0xFFA0AEC0)
val DangerRed = Color(0xFFFF453A)

private val PatoenseColorScheme = darkColorScheme(
    primary = PatoGreen,
    secondary = PatoYellow,
    tertiary = PatoBlue,
    background = BgDark,
    surface = SurfaceDark,
    surfaceVariant = CardDark,
    onPrimary = Color.White,
    onSecondary = Color(0xFF0A1400),
    onBackground = TextPrimary,
    onSurface = TextPrimary,
    onSurfaceVariant = TextSecondary,
    error = DangerRed
)

@Composable
fun StreamBoxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PatoenseColorScheme,
        content = content
    )
}
