package com.splittrip.app.ui.trip

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.splittrip.app.R
import com.splittrip.app.ui.common.labelRes
import com.splittrip.app.ui.components.BalanceRow
import com.splittrip.app.ui.components.EmphasisRule
import com.splittrip.app.ui.components.EmptyState
import com.splittrip.app.ui.components.Hairline
import com.splittrip.app.ui.components.MoneyText
import com.splittrip.app.ui.components.SectionLabel
import com.splittrip.app.ui.components.spokenMoney
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme
import com.splittrip.core.Category
import com.splittrip.core.Currency
import com.splittrip.core.Money
import com.splittrip.core.api.CategoryTotalDto
import kotlin.math.abs

/** DESIGN §3 Trip → Balances: total spent, one BalanceBar row per person, then spending by category. */
@Composable
fun BalancesTab(data: TripView) {
    val snapshot = data.snapshot
    val base = data.trip.baseCurrency
    val balances = snapshot.balances.balances
    val maxAbs = balances.maxOfOrNull { abs(it.netMinor) } ?: 0L

    LazyColumn(Modifier.fillMaxSize()) {
        if (snapshot.expenses.isEmpty() && snapshot.payments.isEmpty()) {
            item {
                EmptyState(
                    title = stringResource(R.string.balances_empty_title),
                    message = stringResource(R.string.balances_empty_body),
                )
            }
            return@LazyColumn
        }
        item(key = "total") {
            Column(Modifier.padding(start = Space.gutter, end = Space.gutter, top = Space.xl, bottom = Space.xl)) {
                SectionLabel(stringResource(R.string.balances_total_label, base.name))
                Spacer(Modifier.height(Space.s))
                MoneyText(snapshot.summary.totalMinor, base, style = SplitTripTheme.type.money,
                    textAlign = TextAlign.Start, fitWidth = true)
            }
        }
        item(key = "balances-label") { SectionHead(stringResource(R.string.balances_label)) }
        items(balances, key = { it.participantId }) { balance ->
            Column(Modifier.padding(horizontal = Space.gutter)) {
                BalanceRow(
                    name = balance.name,
                    netMinor = balance.netMinor,
                    maxAbsMinor = maxAbs,
                    currency = base,
                    isMe = balance.participantId == data.myParticipantId,
                    modifier = Modifier.padding(vertical = Space.m),
                )
                Hairline()
            }
        }
        if (snapshot.summary.categories.isNotEmpty()) {
            item(key = "categories-label") {
                Spacer(Modifier.height(Space.xl))
                SectionHead(stringResource(R.string.balances_by_category))
            }
            val allMinor = snapshot.summary.categories.sumOf { it.totalMinor }
            val percents = categoryPercents(snapshot.summary.categories)
            items(snapshot.summary.categories, key = { it.category.name }) { total ->
                CategoryRow(total, percents[total.category] ?: 0, allMinor, base)
            }
        }
        item { Spacer(Modifier.height(Space.xl)) }
    }
}

@Composable
private fun SectionHead(text: String) {
    Column(Modifier.padding(horizontal = Space.gutter)) {
        SectionLabel(text, color = SplitTripTheme.colors.ink)
        Spacer(Modifier.height(Space.s))
        EmphasisRule()
    }
}

/**
 * Category, amount and share of the total, over an ink bar on a `surface` track (no pie, no colours). The bar is the
 * share of everything spent, so it agrees with the percentage next to it (D-061).
 */
@Composable
private fun CategoryRow(total: CategoryTotalDto, percent: Int, allMinor: Long, base: Currency) {
    val colors = SplitTripTheme.colors
    val name = stringResource(total.category.labelRes())
    val amount = spokenMoney(total.totalMinor, base)
    val spoken = stringResource(R.string.category_share_spoken, name, amount, percent)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.gutter, vertical = Space.m)
            .clearAndSetSemantics { contentDescription = spoken },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = SplitTripTheme.type.bodyStrong, color = colors.ink, modifier = Modifier.weight(1f))
            MoneyText(total.totalMinor, base)
            Spacer(Modifier.padding(start = Space.m))
            Text(
                stringResource(R.string.percent_value, percent),
                style = SplitTripTheme.type.body,
                color = colors.muted,
                textAlign = TextAlign.End,
            )
        }
        Spacer(Modifier.height(Space.s))
        Box(Modifier.fillMaxWidth().height(8.dp).background(colors.surface)) {
            val fraction = if (allMinor > 0) (total.totalMinor.toFloat() / allMinor.toFloat()).coerceIn(0f, 1f) else 0f
            Box(Modifier.fillMaxWidth(fraction).height(8.dp).background(colors.ink))
        }
    }
}

/**
 * Whole percent of each category, allocated by largest remainder (`:core` [Money.distribute], ties by category name)
 * so the column always adds up to exactly 100 — rounding each row on its own can show 99 or 101.
 */
fun categoryPercents(categories: List<CategoryTotalDto>): Map<Category, Int> {
    val weights = categories.filter { it.totalMinor > 0 }.associate { it.category.name to it.totalMinor }
    if (weights.isEmpty()) return categories.associate { it.category to 0 }
    val percents = Money.distribute(100, weights)
    return categories.associate { it.category to (percents[it.category.name] ?: 0L).toInt() }
}
