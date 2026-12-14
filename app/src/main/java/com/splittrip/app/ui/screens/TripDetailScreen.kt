@file:OptIn(ExperimentalMaterial3Api::class)

package com.splittrip.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import com.splittrip.app.ui.components.AddFab
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import android.content.Intent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.splittrip.app.data.ExpenseSearch
import com.splittrip.app.data.PlanText
import com.splittrip.app.model.Expense
import com.splittrip.app.model.Member
import com.splittrip.app.model.Payment
import com.splittrip.app.model.RecordedPayment
import com.splittrip.app.model.Settlement
import com.splittrip.app.model.Trip
import com.splittrip.app.ui.AppViewModel
import com.splittrip.app.ui.Screen
import com.splittrip.app.ui.components.AppBar
import com.splittrip.app.ui.components.Avatar
import com.splittrip.app.ui.components.EmptyState
import com.splittrip.app.ui.components.ErrorText
import com.splittrip.app.ui.components.SectionLabel
import com.splittrip.app.ui.theme.Owed
import com.splittrip.app.ui.theme.Owes

private val tabs = listOf("Expenses", "People", "Settle up", "Stats")

@Composable
fun TripDetailScreen(vm: AppViewModel, tripId: String) {
    val trip = vm.trip(tripId)
    if (trip == null) {
        Scaffold(topBar = { AppBar("Trip", onBack = { vm.back() }) }) { p ->
            Box(Modifier.padding(p)) { EmptyState("Trip not found", "It may have been deleted.") }
        }
        return
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var inviting by remember { mutableStateOf(false) }

    Scaffold(
        topBar = { AppBar(trip.name, onBack = { vm.back() }) },
        floatingActionButton = {
            when (tab) {
                0 -> AddFab("Add expense") { vm.go(Screen.EditExpense(trip.id, null)) }
                1 -> AddFab("Invite") { inviting = true }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Summary(trip, vm.user?.id)
            // Four tabs: each label keeps its own width (one line) and the row scrolls only when it does not fit.
            ScrollableTabRow(selectedTabIndex = tab, edgePadding = 0.dp) {
                tabs.forEachIndexed { i, label ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(label, maxLines = 1, softWrap = false) })
                }
            }
            ErrorText(vm.error?.let { "  $it" })
            // Pull down on any tab to get what others changed on their phones.
            PullToRefreshBox(
                isRefreshing = vm.refreshing,
                onRefresh = { vm.refreshTrip(trip.id) },
                modifier = Modifier.fillMaxSize(),
            ) {
                when (tab) {
                    0 -> ExpensesTab(trip) { vm.go(Screen.ExpenseDetail(trip.id, it.id)) }
                    1 -> PeopleTab(trip, vm.user?.id) { vm.removeMember(trip.id, it.id) }
                    2 -> SettleTab(vm, trip)
                    else -> StatsTab(vm, trip)
                }
            }
        }
    }

    if (inviting) {
        InviteDialog(onDismiss = { inviting = false }) { name, email ->
            inviting = false
            vm.invite(trip.id, name, email)
        }
    }
}

@Composable
private fun Summary(trip: Trip, myId: String?) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Total spent", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(trip.baseCurrency.format(trip.totalBaseMinor), fontSize = 26.sp, fontWeight = FontWeight.Black)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${trip.members.size} people", style = MaterialTheme.typography.bodyMedium)
            Text("${trip.expenses.size} expenses", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---------------- Expenses ----------------

@Composable
private fun ExpensesTab(trip: Trip, onOpen: (Expense) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        if (trip.expenses.isEmpty()) {
            // Inside the list, so that pull to refresh also works when there is nothing yet.
            item { Box(Modifier.fillParentMaxSize()) { EmptyState("No expenses yet", "Tap “Add expense” for the first taxi, meal or hotel.") } }
            return@LazyColumn
        }
        item(key = "search") {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search by title, category or who paid") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        val shown = ExpenseSearch.filter(trip, query)
        if (shown.isEmpty()) {
            item { EmptyState("No match", "No expense matches “${query.trim()}”.") }
            return@LazyColumn
        }
        if (shown.size < trip.expenses.size) {
            item(key = "matches") {
                Text(
                    "${shown.size} of ${trip.expenses.size} expenses · ${trip.baseCurrency.format(shown.sumOf { trip.baseMinorOf(it) })}",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // Newest day first, one header per day with what was spent that day.
        val days = shown.sortedByDescending { it.dateMillis }.groupBy { it.dayLabel }
        days.forEach { (day, expenses) ->
            item(key = "day-$day") { DayHeader(day, trip.baseCurrency.format(expenses.sumOf { trip.baseMinorOf(it) })) }
            items(expenses, key = { it.id }) { e ->
                ExpenseRow(trip, e) { onOpen(e) }
                HorizontalDivider(Modifier.padding(start = 72.dp))
            }
        }
    }
}

@Composable
private fun DayHeader(day: String, total: String) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionLabel(day, Modifier.weight(1f))
        Text(total, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ExpenseRow(trip: Trip, e: Expense, onClick: () -> Unit) {
    val payer = trip.member(e.payerId)?.name ?: "Someone"
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(payer)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(e.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "$payer paid · ${e.categoryName} · ${e.splitMode.label} split",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(e.currency.format(e.amountMinor), fontWeight = FontWeight.Bold)
            if (e.currency != trip.baseCurrency) {
                val base = trip.baseMinorOf(e)
                Text(
                    "≈ ${trip.baseCurrency.format(base)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ---------------- People ----------------

@Composable
private fun PeopleTab(trip: Trip, myId: String?, onRemove: (Member) -> Unit) {
    var removing by remember { mutableStateOf<Member?>(null) }
    val clipboard = LocalClipboardManager.current
    LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
        trip.inviteCode?.let { code ->
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                ) {
                    Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            SectionLabel("Invite code")
                            Text(code, fontSize = 24.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                            Text(
                                "Friends tap Join on their trips list and type this code.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { clipboard.setText(AnnotatedString(code)) }) { Text("Copy") }
                    }
                }
            }
        }
        items(trip.members, key = { it.id }) { m ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(m.name)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(m.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        m.email ?: if (m.userId != null) "Has joined" else "No account yet",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (m.userId != myId) {
                    TextButton(onClick = { removing = m }) { Text("Remove") }
                }
            }
        }
    }
    removing?.let { m ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${m.name}?") },
            text = { Text("They will no longer see this trip. People who are part of an expense can't be removed.") },
            confirmButton = {
                TextButton(onClick = { removing = null; onRemove(m) }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun InviteDialog(onDismiss: () -> Unit, onInvite: (String, String?) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Invite someone") },
        text = {
            OutlinedTextField(
                name, { name = it },
                label = { Text("Name") },
                supportingText = { Text("You can add their expenses now. To use the app, they join with the invite code.") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onInvite(name, null) }, enabled = name.isNotBlank()) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ---------------- Settle up ----------------

@Composable
private fun SettleTab(vm: AppViewModel, trip: Trip) {
    // Recomputed whenever the trip changes (new expense, edit, delete).
    val result by produceState<Settlement?>(initialValue = null, trip, vm.settleVersion) {
        value = try { vm.settle(trip.id) } catch (e: Exception) { null }
    }
    var paying by remember { mutableStateOf<Payment?>(null) }
    var undoing by remember { mutableStateOf<RecordedPayment?>(null) }
    // One request id per payment of the plan until it is recorded: tapping again after a lost answer records it once.
    val paymentKeys = remember(trip.id, vm.settleVersion) { mutableMapOf<String, String>() }
    val context = LocalContext.current
    val s = result
    if (s == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val cur = trip.baseCurrency
    paying?.let { p ->
        AlertDialog(
            onDismissRequest = { paying = null },
            title = { Text("Mark as paid?") },
            text = { Text("${p.from.name} paid ${p.to.name} ${cur.format(p.amountMinor)}. Balances and the plan will update.") },
            confirmButton = {
                TextButton(onClick = {
                    paying = null
                    val key = paymentKeys.getOrPut("${p.from.id}>${p.to.id}:${p.amountMinor}") { UUID.randomUUID().toString() }
                    vm.recordPayment(trip.id, p.from.id, p.to.id, p.amountMinor, key)
                }) { Text("Mark as paid") }
            },
            dismissButton = { TextButton(onClick = { paying = null }) { Text("Cancel") } },
        )
    }
    undoing?.let { r ->
        AlertDialog(
            onDismissRequest = { undoing = null },
            title = { Text("Undo this payment?") },
            text = { Text("${r.from.name} → ${r.to.name}, ${cur.format(r.amountMinor)}. Balances go back to what they were before it.") },
            confirmButton = {
                TextButton(onClick = { undoing = null; vm.deletePayment(trip.id, r.id) }) {
                    Text("Undo payment", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { undoing = null }) { Text("Cancel") } },
        )
    }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { SectionLabel("Balances in ${cur.name}") }
        items(s.balances, key = { "b" + it.member.id }) { b ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(b.member.name)
                Spacer(Modifier.width(12.dp))
                Text(b.member.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                val (label, color) = when {
                    b.netMinor > 0 -> "gets back ${cur.format(b.netMinor)}" to Owed
                    b.netMinor < 0 -> "owes ${cur.format(-b.netMinor)}" to Owes
                    else -> "settled" to MaterialTheme.colorScheme.onSurfaceVariant
                }
                Text(label, color = color, fontWeight = FontWeight.Bold)
            }
        }
        item {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("Who pays whom", Modifier.weight(1f))
                TextButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, "SplitTrip · ${trip.name}")
                        .putExtra(Intent.EXTRA_TEXT, PlanText.of(trip.name, cur, s))
                    context.startActivity(Intent.createChooser(send, "Share the plan"))
                }) { Text("Share") }
            }
        }
        if (s.payments.isEmpty()) {
            item { Text("Everyone is even. Nothing to pay.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(s.payments, key = { "p" + it.from.id + it.to.id }) { p ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.fillMaxWidth().padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(p.from.name, fontWeight = FontWeight.Bold)
                            Text("  →  ", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Black)
                            Text(p.to.name, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                            Text(cur.format(p.amountMinor), fontWeight = FontWeight.Black)
                        }
                        TextButton(onClick = { paying = p }, modifier = Modifier.align(Alignment.End)) { Text("Mark as paid") }
                    }
                }
            }
            item {
                Text(
                    "${s.payments.size} payment${if (s.payments.size == 1) "" else "s"} instead of ${s.naivePaymentCount} " +
                        "if everyone paid back expense by expense. Never more than ${trip.members.size - 1} (n − 1)." +
                        if (s.optimal) "" else " Quick plan: more than 12 people have a balance.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (s.recorded.isNotEmpty()) {
            item {
                Spacer(Modifier.height(8.dp))
                SectionLabel("Already paid")
            }
            items(s.recorded, key = { "r" + it.id }) { r -> RecordedRow(cur.format(r.amountMinor), r) { undoing = r } }
        }
    }
}

@Composable
private fun RecordedRow(amount: String, r: RecordedPayment, onUndo: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("${r.from.name} → ${r.to.name}", style = MaterialTheme.typography.bodyLarge)
            Text(
                "$amount · ${SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(r.createdAtMillis))}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onUndo) { Text("Undo") }
    }
}
