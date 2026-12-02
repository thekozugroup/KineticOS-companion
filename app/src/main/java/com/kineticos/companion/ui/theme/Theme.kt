package com.kineticos.companion.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Device backlight orange. 8.4:1 against black, so it is safe for text either way round. */
val KineticOrange = Color(0xFFFF8200)
private val KineticOrangeDim = Color(0xFF8A4600)

/** Semantic status colours. Each is at least 4.5:1 on black and on [StatusContainerAlpha] tints of itself. */
object StatusColors {
    val Good = Color(0xFF32D74B)
    val Busy = Color(0xFFFFD60A)
    val Bad = Color(0xFFFF6B60)
    val Idle = Color(0xFFA3A3A3)
}

const val StatusContainerAlpha = 0.12f

private val DarkColors = darkColorScheme(
    primary = KineticOrange,
    onPrimary = Color.Black,
    primaryContainer = KineticOrangeDim,
    onPrimaryContainer = Color(0xFFFFDCC2),
    secondaryContainer = Color(0xFF33200A),
    onSecondaryContainer = Color(0xFFFFC48A),
    // True black canvas; raised groups sit on near-black greys.
    background = Color.Black,
    onBackground = Color(0xFFEDEDED),
    surface = Color.Black,
    onSurface = Color(0xFFEDEDED),
    // A3A3A3 on 141414 is 7.3:1; on black 8.6:1.
    onSurfaceVariant = Color(0xFFA3A3A3),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0B0B0B),
    surfaceContainer = Color(0xFF141414),
    surfaceContainerHigh = Color(0xFF1C1C1C),
    surfaceContainerHighest = Color(0xFF262626),
    outline = Color(0xFF5C5C5C),
    outlineVariant = Color(0xFF262626),
    error = StatusColors.Bad,
    onError = Color.Black,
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
