package com.splittrip.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import com.splittrip.app.R
import com.splittrip.app.ui.theme.Size
import com.splittrip.app.ui.theme.Space
import com.splittrip.core.Currency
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
    // The axis runs 4dp above and below the 16dp bar, so it stays visible as the zero line next to a short bar.
    Canvas(modifier.fillMaxWidth().height(BAR_HEIGHT + AXIS_OVERHANG * 2)) {
        val mid = size.width / 2f
        val axis = 1.dp.toPx()
        val stroke = 1.5.dp.toPx()
        val top = AXIS_OVERHANG.toPx()
        val barHeight = BAR_HEIGHT.toPx()
        val length = (mid - axis) * fraction
        val towardsRight = (netMinor > 0) != rtl
        drawRect(colors.ink, topLeft = Offset(mid - axis / 2f, 0f), size = GeoSize(axis, size.height))
        if (length <= 0f) return@Canvas
        val left = if (towardsRight) mid + axis / 2f else mid - axis / 2f - length
        if (netMinor > 0) {
            drawRect(colors.ink, topLeft = Offset(left, top), size = GeoSize(length, barHeight))
        } else {
            drawRect(
                colors.ink,
                topLeft = Offset(left + stroke / 2f, top + stroke / 2f),
                size = GeoSize((length - stroke).coerceAtLeast(0f), barHeight - stroke),
                style = Stroke(width = stroke),
            )
        }
    }
}

/**
 * One person's balance (DESIGN §3 Balances): name, [BalanceBar], signed amount and the words that say the direction
 * ("OWES" / "IS OWED" / "SETTLED", or "YOU OWE" / "OWED TO YOU" for [isMe]). Read by TalkBack as one sentence.
 */
@Composable
fun BalanceRow(name: String, netMinor: Long, maxAbsMinor: Long, currency: Currency, isMe: Boolean, modifier: Modifier = Modifier) {
    val colors = SplitTripTheme.colors
    val words = stringResource(
        when {
            netMinor > 0 -> if (isMe) R.string.trip_owed_to_you else R.string.balance_is_owed
            netMinor < 0 -> if (isMe) R.string.trip_you_owe else R.string.balance_owes
            else -> R.string.trip_settled
        },
    )
    val amount = spokenMoney(netMinor, currency, magnitudeOnly = true)
    val spoken = if (netMinor == 0L) {
        stringResource(R.string.balance_spoken_settled, name, words)
    } else {
        stringResource(R.string.balance_spoken, name, words, amount)
    }
    // Name and amount share the first line; the bar gets the full width below, where its length is readable.
    // A settled row has no bar at all (a lone axis tick would read as a glitch).
    Column(
        modifier.fillMaxWidth().heightIn(min = Size.touch).clearAndSetSemantics { contentDescription = spoken },
    ) {
        val shownName = if (isMe) stringResource(R.string.person_you, name) else name
        val amount = @Composable {
            if (netMinor != 0L) MoneyText(netMinor, currency, signed = true)
            SectionLabel(words, color = if (netMinor == 0L) colors.muted else colors.ink)
        }
        if (isLargeFont()) {
            // At a large font scale a long amount would squeeze the name into fragments: name first, amount below it.
            Text(shownName, style = SplitTripTheme.type.bodyStrong, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) { amount() }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    shownName,
                    style = SplitTripTheme.type.bodyStrong,
                    color = colors.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = Space.l),
                )
                Column(horizontalAlignment = Alignment.End) { amount() }
            }
        }
        if (netMinor != 0L) {
            Spacer(Modifier.height(Space.s))
            BalanceBar(netMinor, maxAbsMinor)
        }
    }
}

private val BAR_HEIGHT = 16.dp
private val AXIS_OVERHANG = 4.dp

/** 0..1, with a visible minimum (4 %) for any non-zero amount so that a small debt is never drawn as nothing. */
fun barFraction(netMinor: Long, maxAbsMinor: Long): Float {
    if (netMinor == 0L || maxAbsMinor <= 0L) return 0f
    val ratio = (Math.abs(netMinor.toDouble()) / maxAbsMinor.toDouble()).toFloat().coerceIn(0f, 1f)
    return ratio.coerceAtLeast(0.04f)
}
