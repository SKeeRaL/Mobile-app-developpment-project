package com.splittrip.app.ui.theme

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

/**
 * DESIGN §1 motion: 150–220 ms, ease-out, no bounce; the settle-up transfers appear with a stagger of at most 40 ms.
 * Every animation in the app takes its durations from here and is skipped when [SplitTripTheme.reducedMotion] is true.
 */
object Motion {
    /** Exits and small state changes (tab content, fades out). */
    const val SHORT_MS = 150

    /** Navigation and reveals. */
    const val MEDIUM_MS = 200

    /** Delay between two settle-up transfers appearing (DESIGN §1: ≤ 40 ms). */
    const val STAGGER_MS = 40

    /** Navigation slide distance, in dp. */
    const val SLIDE_DP = 8

    /** Decelerate only (CSS `ease-out`): starts fast, settles softly, never overshoots. */
    val EaseOut: Easing = CubicBezierEasing(0f, 0f, 0.2f, 1f)
}

internal val LocalReducedMotion = staticCompositionLocalOf { false }

/**
 * True when the system asks for no animations: Settings › Accessibility › Remove animations (or the developer
 * "Animator duration scale" off) sets `ANIMATOR_DURATION_SCALE` to 0. Observed, so switching it takes effect at once.
 */
@Composable
internal fun rememberSystemReducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    var reduced by remember(resolver) { mutableStateOf(animationsOff(resolver)) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduced = animationsOff(resolver)
            }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return reduced
}

private fun animationsOff(resolver: ContentResolver): Boolean =
    Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
