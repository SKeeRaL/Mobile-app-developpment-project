package com.splittrip.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** The only colours the app uses (DESIGN §1). Accent fill is the same in both themes; accent as text differs. */
@Immutable
data class SplitTripColors(
    val ink: Color,
    val paper: Color,
    val surface: Color,
    val rule: Color,
    val muted: Color,
    val accent: Color,
    val accentText: Color,
    val error: Color,
    val isDark: Boolean,
)

val LightColors = SplitTripColors(
    ink = Color(0xFF0A0A0A),
    paper = Color(0xFFFFFFFF),
    surface = Color(0xFFF5F5F5),
    rule = Color(0xFFE4E4E4),
    muted = Color(0xFF5F5F5F),
    accent = Color(0xFF3D5AFE),
    accentText = Color(0xFF3D5AFE),
    error = Color(0xFFB3261E),
    isDark = false,
)

val DarkColors = SplitTripColors(
    ink = Color(0xFFFFFFFF),
    paper = Color(0xFF0A0A0A),
    surface = Color(0xFF141414),
    rule = Color(0xFF2A2A2A),
    muted = Color(0xFFA8A8A8),
    accent = Color(0xFF3D5AFE),
    accentText = Color(0xFF8C9EFF),
    error = Color(0xFFF2B8B5),
    isDark = true,
)

/** Text on an accent fill: white in both themes (5.1:1 on #3D5AFE). */
val OnAccent = Color(0xFFFFFFFF)

internal val LocalSplitTripColors = staticCompositionLocalOf { LightColors }
