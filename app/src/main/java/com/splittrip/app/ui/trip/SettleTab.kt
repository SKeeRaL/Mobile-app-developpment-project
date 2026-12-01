package com.splittrip.app.ui.trip

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.splittrip.app.R
import com.splittrip.app.ui.components.ConfirmDialog
import com.splittrip.app.ui.components.EmphasisRule
import com.splittrip.app.ui.components.EmptyState
import com.splittrip.app.ui.components.Hairline
import com.splittrip.app.ui.components.ListRow
import com.splittrip.app.ui.components.MoneyText
import com.splittrip.app.ui.components.SectionLabel
import com.splittrip.app.ui.components.TextAction
import com.splittrip.app.ui.components.currentLocale
import com.splittrip.app.ui.format.MoneyFormat
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme
import com.splittrip.core.api.PaymentDto
import com.splittrip.core.api.TransferDto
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
        items(plan.transfers, key = { "${it.fromParticipantId}>${it.toParticipantId}" }) { transfer ->
            TransferBlock(transfer, data, enabled = !locked, onMarkPaid = { confirming = transfer })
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
                ListRow(
                    title = stringResource(
                        R.string.settle_payment,
                        data.nameOf(payment.fromParticipantId),
                        data.nameOf(payment.toParticipantId),
                    ),
                    subtitle = day?.format(DateTimeFormatter.ofPattern(pattern, locale)),
                    onClick = if (data.canChange(payment.createdByUserId) && !locked) ({ deleting = payment }) else null,
                    trailing = { MoneyText(payment.amountMinor, base) },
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
private fun TransferBlock(transfer: TransferDto, data: TripView, enabled: Boolean, onMarkPaid: () -> Unit) {
    val colors = SplitTripTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.gutter)) {
        Hairline()
        Spacer(Modifier.height(Space.l))
        Text(
            stringResource(R.string.settle_transfer, data.nameOf(transfer.fromParticipantId), data.nameOf(transfer.toParticipantId)),
            style = SplitTripTheme.type.title,
            color = colors.ink,
        )
        Spacer(Modifier.height(Space.xs))
        MoneyText(transfer.amountMinor, data.trip.baseCurrency, style = SplitTripTheme.type.money,
            textAlign = TextAlign.Start, fitWidth = true)
        TextAction(stringResource(R.string.settle_mark_paid), onMarkPaid, enabled = enabled, alignToGutter = true)
        Spacer(Modifier.height(Space.s))
    }
}

/** The text shared by *Share plan*: the trip name, then one line per transfer (or "everyone is settled"). */
@Composable
fun sharePlanText(data: TripView): String {
    val locale = currentLocale()
    val base = data.trip.baseCurrency
    val transfers = data.snapshot.settlement.transfers
    if (transfers.isEmpty()) return stringResource(R.string.settle_share_settled, data.trip.name)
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
