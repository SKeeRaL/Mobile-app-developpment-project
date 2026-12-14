package com.splittrip.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.splittrip.app.data.TripInsightsCalculator
import com.splittrip.app.model.Trip
import com.splittrip.app.ui.AppViewModel
import com.splittrip.app.ui.components.Avatar
import com.splittrip.app.ui.components.EmptyState
import com.splittrip.app.ui.components.SectionLabel

/** Where the money went: totals, spending by category and what each person paid compared with their share. */
@Composable
internal fun StatsTab(vm: AppViewModel, trip: Trip) {
    val stats = remember(trip) { TripInsightsCalculator.of(trip) }
    val context = LocalContext.current
    val cur = trip.baseCurrency
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (trip.expenses.isEmpty()) {
            item { Box(Modifier.fillParentMaxSize()) { EmptyState("No numbers yet", "Stats appear with the first expense.") } }
            return@LazyColumn
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Tile("Per day", cur.format(stats.perDayMinor), "${stats.days} day${if (stats.days == 1) "" else "s"}", Modifier.weight(1f))
                stats.biggest?.let { Tile("Biggest", cur.format(trip.baseMinorOf(it)), it.title, Modifier.weight(1f)) }
            }
        }
        item {
            Spacer(Modifier.height(8.dp))
            SectionLabel("By category")
        }
        items(stats.categories, key = { "c" + it.name }) { c ->
            val fraction = if (stats.totalMinor == 0L) 0f else c.totalMinor.toFloat() / stats.totalMinor
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(c.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text("${Math.round(fraction * 100)}%  ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(cur.format(c.totalMinor), fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(6.dp))
                Bar(fraction)
            }
        }
        item {
            Spacer(Modifier.height(8.dp))
            SectionLabel("Paid for the group vs. own share")
        }
        val most = stats.people.maxOfOrNull { maxOf(it.paidMinor, it.shareMinor) }?.takeIf { it > 0 } ?: 1L
        items(stats.people, key = { "p" + it.member.id }) { p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(p.member.name)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.member.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "paid ${cur.format(p.paidMinor)} · share ${cur.format(p.shareMinor)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    Bar(p.paidMinor.toFloat() / most)
                    Spacer(Modifier.height(4.dp))
                    Bar(p.shareMinor.toFloat() / most, muted = true)
                }
            }
        }
        item {
            Text(
                "Dark bar: paid for the group. Light bar: own share. The difference is the balance on Settle up.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { vm.exportCsv(trip.id) { csv -> CsvShare.share(context, trip.name, csv) } },
                enabled = !vm.busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Export to a spreadsheet (CSV)") }
        }
    }
}

@Composable
private fun Tile(label: String, value: String, caption: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(16.dp)) {
            SectionLabel(label)
            Text(value, fontSize = 22.sp, fontWeight = FontWeight.Black, maxLines = 1)
            Text(caption, style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
    }
}

@Composable
private fun Bar(fraction: Float, muted: Boolean = false) {
    val shape = RoundedCornerShape(4.dp)
    Box(Modifier.fillMaxWidth().height(8.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(8.dp)
                .clip(shape)
                .background(if (muted) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else MaterialTheme.colorScheme.primary),
        )
    }
}
