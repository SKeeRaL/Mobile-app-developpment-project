package com.splittrip.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Colors taken from the proposal deck: near-black, white and one strong blue. */
val SplitBlue = Color(0xFF3D5AFE)
val Ink = Color(0xFF0B0B0B)
val Owed = Color(0xFF1B8A4B)
val Owes = Color(0xFFC62828)

private val Light = lightColorScheme(
    primary = SplitBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3E8FF),
    onPrimaryContainer = Color(0xFF0A1A6B),
    // Selected chips use the secondary container: keep them in the same blue family, not Material's default lilac.
    secondaryContainer = Color(0xFFE3E8FF),
    onSecondaryContainer = Color(0xFF0A1A6B),
    background = Color.White,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    surfaceVariant = Color(0xFFF3F4F7),
    onSurfaceVariant = Color(0xFF5B5E66),
    outline = Color(0xFFD5D7DD),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF7C8FFF),
    onPrimary = Color(0xFF0A1A6B),
    primaryContainer = Color(0xFF26317A),
    onPrimaryContainer = Color(0xFFE3E8FF),
    secondaryContainer = Color(0xFF26317A),
    onSecondaryContainer = Color(0xFFE3E8FF),
    background = Ink,
    onBackground = Color(0xFFF1F1F1),
    surface = Ink,
    onSurface = Color(0xFFF1F1F1),
    surfaceVariant = Color(0xFF1C1D21),
    onSurfaceVariant = Color(0xFFA9ACB4),
    outline = Color(0xFF3A3C42),
)

@Composable
fun SplitTripTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, typography = AppTypography, content = content)
}
