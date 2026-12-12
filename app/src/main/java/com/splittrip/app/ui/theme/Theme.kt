package com.splittrip.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLocale

/**
 * App theme. Material 3 components are kept but every role of their colour scheme is mapped onto the DESIGN tokens,
 * so no Material default colour (purple, tonal surfaces) can leak into a screen.
 */
@Composable
fun SplitTripTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (darkTheme) DarkColors else LightColors
    val language = LocalLocale.current.platformLocale.language
    val type = remember(language) { typeFor(language) }
    CompositionLocalProvider(
        LocalSplitTripColors provides colors,
        LocalSplitTripType provides type,
        LocalReducedMotion provides rememberSystemReducedMotion(),
    ) {
        MaterialTheme(
            colorScheme = colors.toMaterial(),
            typography = type.toMaterial(),
            content = content,
        )
    }
}

object SplitTripTheme {
    val colors: SplitTripColors
        @Composable @ReadOnlyComposable get() = LocalSplitTripColors.current
    val type: SplitTripType
        @Composable @ReadOnlyComposable get() = LocalSplitTripType.current

    /** The system's "Remove animations" is on: show end states directly (DESIGN §1). See [Motion]. */
    val reducedMotion: Boolean
        @Composable @ReadOnlyComposable get() = LocalReducedMotion.current
}

private fun SplitTripColors.toMaterial(): ColorScheme {
    val scheme = if (isDark) darkColorScheme() else lightColorScheme()
    return scheme.copy(
        primary = ink,
        onPrimary = paper,
        primaryContainer = surface,
        onPrimaryContainer = ink,
        inversePrimary = accentText,
        secondary = ink,
        onSecondary = paper,
        secondaryContainer = surface,
        onSecondaryContainer = ink,
        tertiary = accent,
        onTertiary = OnAccent,
        tertiaryContainer = surface,
        onTertiaryContainer = ink,
        background = paper,
        onBackground = ink,
        surface = paper,
        onSurface = ink,
        surfaceVariant = surface,
        onSurfaceVariant = muted,
        surfaceTint = paper,
        inverseSurface = ink,
        inverseOnSurface = paper,
        error = error,
        onError = paper,
        errorContainer = surface,
        onErrorContainer = error,
        outline = rule,
        outlineVariant = rule,
        scrim = ink,
        surfaceBright = paper,
        surfaceDim = surface,
        surfaceContainer = paper,
        surfaceContainerHigh = paper,
        surfaceContainerHighest = surface,
        surfaceContainerLow = paper,
        surfaceContainerLowest = paper,
    )
}

private fun SplitTripType.toMaterial(): Typography = Typography(
    displayLarge = display,
    displayMedium = display,
    displaySmall = headline,
    headlineLarge = headline,
    headlineMedium = headline,
    headlineSmall = title,
    titleLarge = title,
    titleMedium = bodyStrong,
    titleSmall = bodyStrong,
    bodyLarge = body,
    bodyMedium = body,
    bodySmall = body,
    labelLarge = bodyStrong,
    labelMedium = label,
    labelSmall = label,
)
