package com.splittrip.app.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.splittrip.app.data.TripInsightsCalculator
import com.splittrip.app.model.Expense
import com.splittrip.app.model.SplitMode
import com.splittrip.app.model.Trip
import com.splittrip.app.ui.AppViewModel
import com.splittrip.app.ui.Screen
import com.splittrip.app.ui.components.AppBar
import com.splittrip.app.ui.components.Avatar
import com.splittrip.app.ui.components.EmptyState
import com.splittrip.app.ui.components.ErrorText
import com.splittrip.app.ui.components.SectionLabel
import com.splittrip.core.RateSource
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** One expense as the server stored it: the amount, the rate it was saved with, and who owes what. */
@Composable
fun ExpenseDetailScreen(vm: AppViewModel, tripId: String, expenseId: String) {
    val trip = vm.trip(tripId)
    val expense = trip?.expenses?.find { it.id == expenseId }
    if (trip == null || expense == null) {
        Scaffold(topBar = { AppBar("Expense", onBack = { vm.back() }) }) { p ->
            Box(Modifier.padding(p)) { EmptyState("Not found", "This expense no longer exists.") }
        }
        return
    }
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            AppBar(expense.title, onBack = { vm.back() }) {
                TextButton(onClick = { vm.go(Screen.EditExpense(trip.id, expense.id)) }) { Text("Edit") }
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            ErrorText(vm.error)
            Text(expense.currency.format(expense.amountMinor), fontSize = 34.sp, fontWeight = FontWeight.Black)
            if (expense.currency != trip.baseCurrency) {
                Text(
                    "≈ ${trip.baseCurrency.format(trip.baseMinorOf(expense))}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "${expense.categoryName} · ${expense.dayLabel}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            expense.note?.let { note ->
                Spacer(Modifier.height(16.dp))
                Text(note, style = MaterialTheme.typography.bodyLarge)
            }

            Spacer(Modifier.height(24.dp))
            SectionLabel("Paid by")
            Spacer(Modifier.height(8.dp))
            val payer = trip.member(expense.payerId)?.name ?: "Someone"
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(payer)
                Spacer(Modifier.width(12.dp))
                Text(payer, style = MaterialTheme.typography.titleMedium)
            }

            if (expense.currency != trip.baseCurrency) {
                Spacer(Modifier.height(24.dp))
                RateCard(trip, expense)
            }

            Spacer(Modifier.height(24.dp))
            SectionLabel("${expense.splitMode.label} split")
            Spacer(Modifier.height(8.dp))
            SharesList(trip, expense)

            Spacer(Modifier.height(32.dp))
            // Same taxi every morning, same dinner split: start a new expense from this one.
            OutlinedButton(onClick = { vm.go(Screen.EditExpense(trip.id, null, copyOf = expense.id)) }, modifier = Modifier.fillMaxWidth()) {
                Text("Duplicate")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Delete expense", color = MaterialTheme.colorScheme.error)
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete “${expense.title}”?") },
            text = { Text("It is removed for everyone in the trip, and balances update.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.deleteExpense(trip.id, expense.id) }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun RateCard(trip: Trip, expense: Expense) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            SectionLabel("Exchange rate")
            Spacer(Modifier.height(4.dp))
            Text(
                "1 ${expense.currency.name} = ${rateLabel(expense)} ${trip.baseCurrency.name}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(sourceLabel(expense.rateSource), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "Frozen with this expense: it won't move with the market.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SharesList(trip: Trip, expense: Expense) {
    val shares = TripInsightsCalculator.baseShares(trip, expense)
    trip.members.filter { (shares[it.id] ?: 0L) > 0L }.forEach { m ->
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(m.name)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(m.name, style = MaterialTheme.typography.bodyLarge)
                inputLabel(expense, m.id)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(trip.baseCurrency.format(shares[m.id] ?: 0L), fontWeight = FontWeight.Bold)
        }
    }
}

/** What the person typed for their part: "25%", "2 shares", "€12.00"; nothing for an equal split. */
private fun inputLabel(expense: Expense, memberId: String): String? {
    val v = expense.splitValues[memberId] ?: return null
    return when (expense.splitMode) {
        SplitMode.EQUAL -> null
        SplitMode.PERCENT -> "${trimNumber(v)}%"
        SplitMode.SHARES -> "${trimNumber(v)} share${if (v == 1.0) "" else "s"}"
        SplitMode.EXACT -> expense.currency.format(BigDecimal.valueOf(v).movePointRight(expense.currency.decimals).toLong())
    }
}

private fun rateLabel(expense: Expense): String {
    val rate = expense.rateText?.let { runCatching { BigDecimal(it) }.getOrNull() } ?: BigDecimal.valueOf(expense.rateToBase)
    return DecimalFormat("#,##0.######", DecimalFormatSymbols(Locale.US)).format(rate)
}

private fun sourceLabel(source: RateSource?): String = when (source) {
    RateSource.LIVE -> "Live rate when the expense was saved"
    RateSource.CACHE -> "Last known rate (the provider was unreachable)"
    RateSource.FALLBACK -> "Approximate built-in rate (no provider answered)"
    RateSource.MANUAL -> "Rate typed by hand"
    RateSource.NONE, null -> "Rate of the day the expense was saved"
}
