package com.kineticos.companion.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val KineticOrange = Color(0xFFFF8200)
private val KineticOrangeDim = Color(0xFF8A4600)

private val DarkColors = darkColorScheme(
    primary = KineticOrange,
    onPrimary = Color.Black,
    primaryContainer = KineticOrangeDim,
    onPrimaryContainer = Color(0xFFFFDCC2),
    background = Color(0xFF0E0E0E),
    onBackground = Color(0xFFEDEDED),
    surface = Color(0xFF141414),
    onSurface = Color(0xFFEDEDED),
    surfaceContainer = Color(0xFF1C1C1C),
)

private val LightColors = lightColorScheme(
    primary = KineticOrangeDim,
    onPrimary = Color.White,
)

/** Dark-first: dark unless a caller explicitly opts into light. */
@Composable
fun KineticTheme(darkTheme: Boolean = true, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
