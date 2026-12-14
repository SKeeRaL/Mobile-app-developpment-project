@file:OptIn(ExperimentalMaterial3Api::class)

package com.splittrip.app.ui.screens

import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.size
import com.splittrip.app.ui.components.Avatar
import com.splittrip.app.ui.components.AddFab
import com.splittrip.app.R
import androidx.compose.ui.res.painterResource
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.splittrip.app.model.Currency
import com.splittrip.app.model.Trip
import com.splittrip.app.ui.AppViewModel
import com.splittrip.app.ui.Screen
import com.splittrip.app.ui.components.AppBar
import com.splittrip.app.ui.components.ChoiceChips
import com.splittrip.app.ui.components.EmptyState
import com.splittrip.app.ui.components.ErrorText
import com.splittrip.app.ui.components.SectionLabel
import com.splittrip.app.data.BalanceOverview
import com.splittrip.app.data.CurrencyTotals
import com.splittrip.app.ui.theme.Owed
import com.splittrip.app.ui.theme.Owes

@Composable
fun TripsScreen(vm: AppViewModel) {
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Trip?>(null) }
    var deleting by remember { mutableStateOf<Trip?>(null) }
    var joining by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            AppBar("My trips") {
                TextButton(onClick = { joining = true }) { Text("Join") }
                // The profile is the user's own avatar, as in most apps (a name in blue did not read as a button).
                IconButton(onClick = { vm.go(Screen.Profile) }, modifier = Modifier.semantics { contentDescription = "Profile" }) {
                    Avatar(vm.user?.name ?: "?", Modifier.size(36.dp).clearAndSetSemantics { })
                }
            }
        },
        floatingActionButton = {
            AddFab("New trip") { creating = true }
        },
    ) { padding ->
        // Pull down to see what friends added on their phones.
        PullToRefreshBox(
            isRefreshing = vm.refreshing,
            onRefresh = { vm.refreshTrips() },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (vm.trips.isEmpty()) {
                    item {
                        Box(Modifier.fillParentMaxSize()) {
                            EmptyState("No trips yet", "Create a trip, or tap Join and type the code a friend sent you.")
                            ErrorText(vm.error)
                        }
                    }
                    return@LazyColumn
                }
                vm.error?.let { item { ErrorText(it) } }
                val totals = BalanceOverview.of(vm.trips)
                if (totals.isNotEmpty()) item(key = "overview") { Overview(totals) }
                item { SectionLabel("${vm.trips.size} trip${if (vm.trips.size == 1) "" else "s"}") }
                items(vm.trips, key = { it.id }) { trip ->
                    TripCard(
                        trip = trip,
                        onOpen = { vm.go(Screen.TripDetail(trip.id)) },
                        onRename = { renaming = trip },
                        onDelete = { deleting = trip },
                    )
                }
            }
        }
    }

    if (creating) {
        TripDialog(
            title = "New trip",
            initialName = "",
            showCurrency = true,
            defaultCurrency = vm.user?.homeCurrency ?: Currency.KRW,
            onDismiss = { creating = false },
        ) { name, currency ->
            creating = false
            vm.createTrip(name, currency)
        }
    }
    if (joining) {
        JoinDialog(onDismiss = { joining = false }) { code ->
            joining = false
            vm.joinTrip(code)
        }
    }
    renaming?.let { trip ->
        TripDialog("Rename trip", trip.name, showCurrency = false, defaultCurrency = trip.baseCurrency, onDismiss = { renaming = null }) { name, _ ->
            renaming = null
            vm.renameTrip(trip.id, name)
        }
    }
    deleting?.let { trip ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete “${trip.name}”?") },
            text = { Text("All ${trip.expenses.size} expenses in this trip will be deleted for everyone. This can't be undone.") },
            confirmButton = {
                TextButton(onClick = { deleting = null; vm.deleteTrip(trip.id) }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun TripCard(trip: Trip, onOpen: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        // Text in the normal ink colour: the card's default content colour (onSurfaceVariant) made it look disabled.
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Row(Modifier.padding(start = 20.dp, top = 16.dp, bottom = 16.dp, end = 4.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(trip.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "${trip.members.size} people · ${trip.expenses.size} expenses · ${trip.baseCurrency.name}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Text("Total spent", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(trip.baseCurrency.format(trip.totalBaseMinor), fontSize = 24.sp, fontWeight = FontWeight.Black)
                    }
                    trip.myNetMinor?.let { MyBalance(trip.baseCurrency, it) }
                }
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "More options for ${trip.name}")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        onClick = { menu = false; onDelete() },
                    )
                }
            }
        }
    }
}

/** Where the user stands over all trips, one line per currency (amounts are never converted between currencies). */
@Composable
private fun Overview(totals: List<CurrencyTotals>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            SectionLabel("Across your trips")
            totals.forEach { t ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t.currency.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    if (t.oweMinor > 0) Text("You owe ${t.currency.format(t.oweMinor)}", color = Owes, fontWeight = FontWeight.Bold)
                    if (t.oweMinor > 0 && t.getBackMinor > 0) Text("  ·  ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (t.getBackMinor > 0) Text("You get back ${t.currency.format(t.getBackMinor)}", color = Owed, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/** Where the signed-in user stands in a trip, always in words as well as colour. */
@Composable
private fun MyBalance(currency: Currency, netMinor: Long) {
    val (label, amount, color) = when {
        netMinor < 0 -> Triple("You owe", currency.format(-netMinor), Owes)
        netMinor > 0 -> Triple("You get back", currency.format(netMinor), Owed)
        else -> Triple("Your balance", "Settled", MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Column(horizontalAlignment = Alignment.End) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(amount, color = color, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun JoinDialog(onDismiss: () -> Unit, onJoin: (String) -> Unit) {
    var code by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Join a trip") },
        text = {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.filter { c -> c.isLetterOrDigit() }.take(8).uppercase() },
                label = { Text("Invite code") },
                placeholder = { Text("8 letters and digits") },
                supportingText = { Text("Ask a friend in the trip: it is on their People tab.") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onJoin(code) }, enabled = code.length == 8) { Text("Join") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun TripDialog(
    title: String,
    initialName: String,
    showCurrency: Boolean,
    defaultCurrency: Currency,
    onDismiss: () -> Unit,
    onSave: (String, Currency) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var currency by remember { mutableStateOf(defaultCurrency) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Trip name") },
                    placeholder = { Text("e.g. Busan weekend") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (showCurrency) {
                    Spacer(Modifier.height(16.dp))
                    SectionLabel("Settle up in")
                    Spacer(Modifier.height(8.dp))
                    ChoiceChips(Currency.entries.toList(), currency, { "${it.symbol} ${it.name}" }) { currency = it }
                    Spacer(Modifier.width(0.dp))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, currency) }, enabled = name.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
