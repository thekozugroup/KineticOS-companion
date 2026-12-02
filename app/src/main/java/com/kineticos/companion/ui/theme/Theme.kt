package com.kineticos.companion.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Kozu UI dark roles (KozuUI/platforms/android/res/values-night/kozu_colors.xml). The app is
 * dark-first: Ink workspace over a static blue-to-jade field.
 */
object Kozu {
    val Canvas = Color(0xFF141A23)
    val Surface = Color(0xFF202732)
    val Subtle = Color(0xFF303946)
    val Ink = Color(0xFFFCFCFC)
    val Secondary = Color(0xFFC3CAD4)
    val Action = Color(0xFFABC1FF)
    val OnAction = Color(0xFF141A23)
    val Tint = Color(0xFF1D2A57)
    val Focus = Color(0xFFEFBF37)
    val Notice = Color(0xFFFFB08C)
    val Success = Color(0xFFA7D5A4)
    val Info = Color(0xFFABC1FF)

    /**
     * Graphite 200: secondary text placed directly on the bare field. Secondary (#C3CAD4) measures
     * 3.4:1 on the brightest teal crop; this measures 4.8:1. On frost, [Secondary] passes (5.3:1+).
     */
    val OnFieldSecondary = Color(0xFFDFE3E9)

    /** Graphite 500: switch outlines and other non-text marks that need 3:1 on dark frost. */
    val Graphite500 = Color(0xFF7D8899)

    /** Native dark frost tint, applied at the level's fill opacity. */
    val FrostTint = Color(0xFF0D1726)

    /** Second colour for the off-screen two-colour radial backdrop (muted deep blue-slate). */
    val BackdropGlow = Color(0xFF213759)
}

/**
 * The device's LCD backlight. Used only where the UI draws the physical screen (LcdPanel,
 * LcdText), never as an app accent.
 */
val KineticOrange = Color(0xFFFF8200)

/** Telemetry face: firmware versions, md5 digests, protocol numbers. */
val Telemetry = FontFamily.Monospace

/** Tabular figures for values that change or align: battery, storage, RSSI, percentages. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

private val DarkColors = darkColorScheme(
    primary = Kozu.Action,
    onPrimary = Kozu.OnAction,
    primaryContainer = Kozu.Tint,
    onPrimaryContainer = Kozu.Action,
    secondaryContainer = Kozu.Tint,
    onSecondaryContainer = Kozu.Ink,
    background = Kozu.Canvas,
    onBackground = Kozu.Ink,
    surface = Kozu.Surface,
    onSurface = Kozu.Ink,
    onSurfaceVariant = Kozu.Secondary,
    surfaceContainerLowest = Kozu.Canvas,
    surfaceContainerLow = Kozu.Canvas,
    surfaceContainer = Kozu.Surface,
    surfaceContainerHigh = Kozu.Surface,
    surfaceContainerHighest = Kozu.Subtle,
    outline = Kozu.Graphite500,
    outlineVariant = Kozu.Subtle,
    error = Kozu.Notice,
    onError = Kozu.OnAction,
)

// Inter, then system sans (Kozu foundations). Inter ships only as woff2, so Android uses system sans.
private val Sans = FontFamily.SansSerif

private val KozuTypography = Typography(
    headlineMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.2).sp),
    headlineSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp),
    titleLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.1.sp),
    bodyLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.6.sp),
    labelSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp),
)

/** Dark-first Kozu theme. The light scheme is not designed yet, so every caller gets dark. */
@Composable
fun KineticTheme(@Suppress("UNUSED_PARAMETER") darkTheme: Boolean = true, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkColors, typography = KozuTypography, content = content)
}
