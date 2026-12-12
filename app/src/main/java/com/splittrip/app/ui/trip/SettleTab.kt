package com.splittrip.app.ui.trip

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.splittrip.app.R
import com.splittrip.app.ui.components.ConfirmDialog
import com.splittrip.app.ui.components.EmphasisRule
import com.splittrip.app.ui.components.EmptyState
import com.splittrip.app.ui.components.Hairline
import com.splittrip.app.ui.components.MoneyText
import com.splittrip.app.ui.components.SectionLabel
import com.splittrip.app.ui.components.TextAction
import com.splittrip.app.ui.components.currentLocale
import com.splittrip.app.ui.components.spokenMoney
import com.splittrip.app.ui.format.MoneyFormat
import com.splittrip.app.ui.theme.Motion
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme
import com.splittrip.core.Currency
import com.splittrip.core.api.PaymentDto
import com.splittrip.core.api.TransferDto
import java.text.BreakIterator
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/**
 * DESIGN §3 Trip → Settle up: how many payments settle everything and how many that saves, each transfer as a sentence
 * with its amount and *Mark as paid* (confirmed first), then the recorded payments, deletable by their creator or the owner.
 */
@Composable
fun SettleTab(data: TripView, locked: Boolean, today: LocalDate, zone: ZoneId, actions: TripActions) {
    val snapshot = data.snapshot
    val plan = snapshot.settlement
    val base = data.trip.baseCurrency
    var confirming by remember { mutableStateOf<TransferDto?>(null) }
    var deleting by remember { mutableStateOf<PaymentDto?>(null) }
    val locale = currentLocale()
    val dayMonth = stringResource(R.string.pattern_day_month)
    val dayMonthYear = stringResource(R.string.pattern_day_month_year)
    val reveal = rememberStaggeredReveal(plan.transfers.size)

    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "headline") {
            when {
                plan.transfers.isNotEmpty() -> Column(Modifier.padding(start = Space.gutter, end = Space.gutter, top = Space.xl)) {
                    Text(
                        pluralStringResource(R.plurals.settle_headline, plan.transfers.size, plan.transfers.size),
                        style = SplitTripTheme.type.headline,
                        color = SplitTripTheme.colors.ink,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (plan.savedCount > 0) {
                        Spacer(Modifier.height(Space.s))
                        Text(
                            pluralStringResource(R.plurals.settle_saves, plan.savedCount, plan.savedCount),
                            style = SplitTripTheme.type.body,
                            color = SplitTripTheme.colors.muted,
                        )
                    }
                    Spacer(Modifier.height(Space.l))
                }
                snapshot.expenses.isEmpty() && snapshot.payments.isEmpty() -> EmptyState(
                    title = stringResource(R.string.settle_nothing_title),
                    message = stringResource(R.string.settle_nothing_body),
                )
                else -> EmptyState(
                    title = stringResource(R.string.settle_all_settled),
                    message = stringResource(R.string.settle_all_settled_body),
                )
            }
        }
        itemsIndexed(plan.transfers, key = { _, it -> "${it.fromParticipantId}>${it.toParticipantId}" }) { index, transfer ->
            TransferBlock(
                transfer,
                data,
                enabled = !locked,
                onMarkPaid = { confirming = transfer },
                modifier = Modifier.graphicsLayer { alpha = reveal.alpha(index) },
            )
        }
        if (snapshot.payments.isNotEmpty()) {
            item(key = "history") {
                Column(Modifier.padding(start = Space.gutter, end = Space.gutter, top = Space.xxl)) {
                    SectionLabel(stringResource(R.string.settle_history), color = SplitTripTheme.colors.ink)
                    Spacer(Modifier.height(Space.s))
                    EmphasisRule()
                }
            }
            items(snapshot.payments, key = { it.id }) { payment ->
                val day = paymentDay(payment.createdAt, zone)
                val pattern = if (day != null && day.year != today.year) dayMonthYear else dayMonth
                PaymentRow(
                    title = stringResource(
                        R.string.settle_payment,
                        data.nameOf(payment.fromParticipantId),
                        data.nameOf(payment.toParticipantId),
                    ),
                    date = day?.format(DateTimeFormatter.ofPattern(pattern, locale)),
                    amountMinor = payment.amountMinor,
                    base = base,
                    // DESIGN §3: a destructive action is a visible error-coloured text button, confirmed by a dialog.
                    onDelete = if (data.canChange(payment.createdByUserId)) ({ deleting = payment }) else null,
                    enabled = !locked,
                )
            }
        }
        item { Spacer(Modifier.height(Space.xl)) }
    }

    confirming?.let { transfer ->
        ConfirmDialog(
            title = stringResource(R.string.settle_confirm_title),
            message = stringResource(
                R.string.settle_confirm_body,
                data.nameOf(transfer.fromParticipantId),
                data.nameOf(transfer.toParticipantId),
                MoneyFormat.format(transfer.amountMinor, base, locale = locale),
            ),
            spokenMessage = stringResource(
                R.string.settle_confirm_body,
                data.nameOf(transfer.fromParticipantId),
                data.nameOf(transfer.toParticipantId),
                spokenMoney(transfer.amountMinor, base),
            ),
            confirmLabel = stringResource(R.string.settle_mark_paid),
            dismissLabel = stringResource(R.string.action_cancel),
            onConfirm = {
                confirming = null
                actions.onMarkPaid(transfer)
            },
            onDismiss = { confirming = null },
        )
    }
    deleting?.let { payment ->
        ConfirmDialog(
            title = stringResource(R.string.settle_delete_title),
            message = stringResource(
                R.string.settle_delete_body,
                data.nameOf(payment.fromParticipantId),
                data.nameOf(payment.toParticipantId),
                MoneyFormat.format(payment.amountMinor, base, locale = locale),
            ),
            spokenMessage = stringResource(
                R.string.settle_delete_body,
                data.nameOf(payment.fromParticipantId),
                data.nameOf(payment.toParticipantId),
                spokenMoney(payment.amountMinor, base),
            ),
            confirmLabel = stringResource(R.string.action_delete),
            dismissLabel = stringResource(R.string.action_cancel),
            destructive = true,
            onConfirm = {
                deleting = null
                actions.onDeletePayment(payment.id)
            },
            onDismiss = { deleting = null },
        )
    }
}

/** "Alice pays Chloe" in `title`, the amount in `money` size on the next line, then *Mark as paid*. */
@Composable
private fun TransferBlock(transfer: TransferDto, data: TripView, enabled: Boolean, onMarkPaid: () -> Unit, modifier: Modifier) {
    val colors = SplitTripTheme.colors
    Column(modifier.fillMaxWidth().padding(horizontal = Space.gutter)) {
        Hairline()
        Spacer(Modifier.height(Space.l))
        val from = data.nameOf(transfer.fromParticipantId)
        val to = data.nameOf(transfer.toParticipantId)
        // The payment that concerns you says so ("You pay Chloe", "Noah pays you"): it is the one you act on.
        val sentence = @Composable { fromName: String, toName: String ->
            when (data.myParticipantId) {
                transfer.fromParticipantId -> stringResource(R.string.settle_transfer_you_pay, toName)
                transfer.toParticipantId -> stringResource(R.string.settle_transfer_pays_you, fromName)
                else -> stringResource(R.string.settle_transfer, fromName, toName)
            }
        }
        val spoken = sentence(from, to)
        // One TalkBack stop for the sentence and its amount ("Alice pays Chloe, 40,000 won"); the button is the next.
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            // DESIGN §4: at most 2 lines. Each name is shortened on its own first, so a long payer can't push the payee out.
            Text(
                sentence(shortName(from), shortName(to)),
                style = SplitTripTheme.type.title.copy(lineBreak = LineBreak.Paragraph, hyphens = Hyphens.Auto),
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { contentDescription = spoken },
            )
            Spacer(Modifier.height(Space.xs))
            MoneyText(transfer.amountMinor, data.trip.baseCurrency, style = SplitTripTheme.type.money,
                textAlign = TextAlign.Start, fitWidth = true)
        }
        TextAction(stringResource(R.string.settle_mark_paid), onMarkPaid, enabled = enabled, alignToGutter = true)
        Spacer(Modifier.height(Space.s))
    }
}

/**
 * DESIGN §1, the one "delightful" moment: when Settle up opens, transfer `i` fades in over [Motion.MEDIUM_MS] starting
 * `i ×` [Motion.STAGGER_MS] after the first. One clock drives every row, so a row scrolled away and back does not
 * replay, and transfers added later (after a payment) simply appear. Nothing fades when the system removes animations.
 */
@Stable
private class StaggeredReveal(private val elapsedMs: () -> Float, private val done: () -> Boolean) {
    fun alpha(index: Int): Float {
        if (done()) return 1f
        val local = (elapsedMs() - index * Motion.STAGGER_MS) / Motion.MEDIUM_MS
        return Motion.EaseOut.transform(local.coerceIn(0f, 1f))
    }
}

@Composable
private fun rememberStaggeredReveal(count: Int): StaggeredReveal {
    val reduced = SplitTripTheme.reducedMotion
    val clock = remember { Animatable(0f) }
    // Saved: rotating, switching language or coming back from an expense does not replay it; opening the tab does.
    var done by rememberSaveable { mutableStateOf(reduced) }
    val latestCount by rememberUpdatedState(count)
    LaunchedEffect(Unit) {
        // The plan may grow while revealing (a refresh lands): keep going until the last row has had its fade.
        var end = revealEnd(latestCount)
        while (!done && clock.value < end) {
            clock.animateTo(end, tween((end - clock.value).toInt(), easing = LinearEasing))
            end = revealEnd(latestCount)
        }
        done = true
    }
    return remember(clock) { StaggeredReveal({ clock.value }, { done }) }
}

private fun revealEnd(count: Int): Float = (Motion.MEDIUM_MS + Motion.STAGGER_MS * (count - 1).coerceAtLeast(0)).toFloat()

/** A recorded payment: sentence and date, the amount, then *Delete payment* for its creator or the trip owner. */
@Composable
private fun PaymentRow(
    title: String,
    date: String?,
    amountMinor: Long,
    base: Currency,
    onDelete: (() -> Unit)?,
    enabled: Boolean,
) {
    val colors = SplitTripTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.gutter)) {
        // The amount sits on the first line's baseline of the sentence (they have different sizes).
        Row(Modifier.fillMaxWidth().padding(top = Space.m).semantics(mergeDescendants = true) {}) {
            Column(Modifier.weight(1f).alignBy(FirstBaseline)) {
                Text(title, style = SplitTripTheme.type.title, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (date != null) Text(date, style = SplitTripTheme.type.body, color = colors.muted)
            }
            Spacer(Modifier.width(Space.m))
            MoneyText(amountMinor, base, modifier = Modifier.alignBy(FirstBaseline))
        }
        if (onDelete != null) {
            TextAction(stringResource(R.string.settle_delete_payment), onDelete, destructive = true, enabled = enabled, alignToGutter = true)
        } else {
            Spacer(Modifier.height(Space.m))
        }
        Hairline()
    }
}

/**
 * A name for a sentence: long names are cut so two of them and the verb fit in two lines. The cut falls between
 * user-perceived characters (an emoji sequence or a letter with its accent is never split).
 */
@Composable
private fun shortName(name: String): String {
    val cut = remember(name) { graphemeCut(name, SHORT_NAME_MAX - 1) } ?: return name
    return stringResource(R.string.name_shortened, name.substring(0, cut).trimEnd())
}

/**
 * Where to cut [text] to keep its first [keep] characters as the reader sees them (grapheme clusters), or null when it
 * has at most `keep + 1` of them — then the ellipsis would save nothing and the name is shown whole.
 */
internal fun graphemeCut(text: String, keep: Int): Int? {
    val breaks = BreakIterator.getCharacterInstance().apply { setText(text) }
    var count = 0
    var end = 0
    while (true) {
        val next = breaks.next()
        if (next == BreakIterator.DONE) return null
        count++
        if (count == keep) end = next
        if (count > keep + 1) return end
    }
}

private const val SHORT_NAME_MAX = 22

/** The text shared by *Share plan* (offered only while there is something to pay): the trip name, one line per transfer. */
@Composable
fun sharePlanText(data: TripView): String {
    val locale = currentLocale()
    val base = data.trip.baseCurrency
    val transfers = data.snapshot.settlement.transfers
    val lines = transfers.map {
        stringResource(
            R.string.settle_share_line,
            data.nameOf(it.fromParticipantId),
            data.nameOf(it.toParticipantId),
            MoneyFormat.format(it.amountMinor, base, locale = locale),
        )
    }
    return (listOf(stringResource(R.string.settle_share_title, data.trip.name)) + lines).joinToString("\n")
}

private fun paymentDay(createdAt: String, zone: ZoneId): LocalDate? = try {
    Instant.parse(createdAt).atZone(zone).toLocalDate()
} catch (_: DateTimeParseException) {
    null
}
