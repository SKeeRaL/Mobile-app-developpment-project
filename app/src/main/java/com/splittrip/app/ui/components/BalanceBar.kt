package com.splittrip.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeoSize
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.splittrip.app.ui.theme.SplitTripTheme

/**
 * DESIGN §2 BalanceBar: a centred axis; a person who is owed money gets a **solid** ink bar to the right, a person who
 * owes gets an **outlined** bar (1.5dp stroke, no fill) to the left. Length = |net| / [maxAbsMinor] of the half width.
 * Fill versus outline carries the meaning, so colour is never the only signal; the signed amount and words are shown
 * next to it by the caller. Mirrored in right-to-left layouts.
 */
@Composable
fun BalanceBar(netMinor: Long, maxAbsMinor: Long, modifier: Modifier = Modifier) {
    val colors = SplitTripTheme.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val fraction = barFraction(netMinor, maxAbsMinor)
    Canvas(modifier.fillMaxWidth().height(16.dp)) {
        val mid = size.width / 2f
        val axis = 1.dp.toPx()
        val stroke = 1.5.dp.toPx()
        val length = (mid - axis) * fraction
        val towardsRight = (netMinor > 0) != rtl
        drawRect(colors.ink, topLeft = Offset(mid - axis / 2f, 0f), size = GeoSize(axis, size.height))
        if (length <= 0f) return@Canvas
        val left = if (towardsRight) mid + axis / 2f else mid - axis / 2f - length
        if (netMinor > 0) {
            drawRect(colors.ink, topLeft = Offset(left, 0f), size = GeoSize(length, size.height))
        } else {
            drawRect(
                colors.ink,
                topLeft = Offset(left + stroke / 2f, stroke / 2f),
                size = GeoSize((length - stroke).coerceAtLeast(0f), size.height - stroke),
                style = Stroke(width = stroke),
            )
        }
    }
}

/** 0..1, with a visible minimum (4 %) for any non-zero amount so that a small debt is never drawn as nothing. */
fun barFraction(netMinor: Long, maxAbsMinor: Long): Float {
    if (netMinor == 0L || maxAbsMinor <= 0L) return 0f
    val ratio = (Math.abs(netMinor.toDouble()) / maxAbsMinor.toDouble()).toFloat().coerceIn(0f, 1f)
    return ratio.coerceAtLeast(0.04f)
}
