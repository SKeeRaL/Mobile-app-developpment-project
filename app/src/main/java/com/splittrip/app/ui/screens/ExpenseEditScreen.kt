package com.splittrip.app.ui.screens

import java.util.Locale
import java.time.format.DateTimeFormatter
import java.time.ZoneOffset
import java.time.ZoneId
import java.time.LocalDate
import java.time.Instant
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePicker
import com.splittrip.core.TextRules.CATEGORY_MAX
import com.splittrip.app.model.label
import androidx.compose.foundation.layout.size
import com.splittrip.app.R
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.material3.AssistChip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.splittrip.app.data.SplitMath
import com.splittrip.app.model.Currency
import com.splittrip.app.model.Expense
import com.splittrip.app.model.SplitMode
import com.splittrip.app.model.Trip
import com.splittrip.app.ui.AppViewModel
import com.splittrip.app.ui.components.AppBar
import com.splittrip.app.ui.components.Avatar
import com.splittrip.app.ui.components.ChoiceChips
import com.splittrip.app.ui.components.EmptyState
import com.splittrip.app.ui.components.ErrorText
import com.splittrip.app.ui.components.SectionLabel
import com.splittrip.core.Category
import kotlinx.coroutines.launch

@Composable
fun ExpenseEditScreen(vm: AppViewModel, tripId: String, expenseId: String?) {
    val trip = vm.trip(tripId)
    val existing = trip?.expenses?.find { it.id == expenseId }
    if (trip == null || (expenseId != null && existing == null)) {
        Scaffold(topBar = { AppBar("Expense", onBack = { vm.back() }) }) { p ->
            Box(Modifier.padding(p)) { EmptyState("Not found", "This expense no longer exists.") }
        }
        return
    }
    ExpenseForm(vm, trip, existing)
}

@Composable
private fun ExpenseForm(vm: AppViewModel, trip: Trip, existing: Expense?) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var currency by remember { mutableStateOf(existing?.currency ?: trip.baseCurrency) }
    var amountText by remember { mutableStateOf(existing?.let { it.currency.toInput(it.amountMinor) } ?: "") }
    var payerId by remember { mutableStateOf(existing?.payerId ?: trip.memberOf(vm.user?.id)?.id ?: trip.members.first().id) }
    var category by remember { mutableStateOf(CategoryChoice(existing?.category ?: Category.OTHER, existing?.customCategory)) }
    var namingCategory by remember { mutableStateOf(false) }
    // The day it was spent (local noon, so the calendar day survives time zones); today for a new expense.
    var dateMillis by remember { mutableStateOf(existing?.dateMillis ?: System.currentTimeMillis()) }
    var pickingDate by remember { mutableStateOf(false) }
    // Built-in categories, then the ones people of this trip named themselves, then Other.
    val customs = remember(trip) {
        (trip.expenses.mapNotNull { it.customCategory } + listOfNotNull(existing?.customCategory)).distinct().sortedBy { it.lowercase() }
    }
    var addedCustoms by remember { mutableStateOf(emptyList<String>()) }
    val categoryOptions = Category.entries.filter { it != Category.OTHER }.map { CategoryChoice(it, null) } +
        (customs + addedCustoms).distinct().map { CategoryChoice(Category.OTHER, it) } +
        CategoryChoice(Category.OTHER, null)
    var mode by remember { mutableStateOf(existing?.splitMode ?: SplitMode.EQUAL) }
    var confirmDelete by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }

    // One text field per person for exact / percent / shares, one checkbox per person for equal.
    val included = remember {
        mutableStateMapOf<String, Boolean>().apply {
            trip.members.forEach { m ->
                put(m.id, existing == null || existing.splitMode != SplitMode.EQUAL || (existing.splitValues[m.id] ?: 0.0) > 0.0)
            }
        }
    }
    val inputs = remember {
        mutableStateMapOf<String, String>().apply {
            trip.members.forEach { m ->
                val v = existing?.takeIf { it.splitMode != SplitMode.EQUAL }?.splitValues?.get(m.id)
                put(m.id, v?.let { trimNumber(it) } ?: "")
            }
        }
    }

    val amountMinor = currency.parseMinor(amountText)
    val values: Map<String, Double> = when (mode) {
        SplitMode.EQUAL -> trip.members.associate { it.id to if (included[it.id] == true) 1.0 else 0.0 }
        else -> trip.members.associate { it.id to (inputs[it.id]?.replace(",", "")?.toDoubleOrNull() ?: 0.0) }
    }
    val splitError = amountMinor?.let { SplitMath.validate(mode, it, values, currency.decimals) }
    val preview = if (amountMinor != null && splitError == null) SplitMath.shares(mode, amountMinor, values, currency.decimals) else emptyMap()

    fun save() {
        formError = when {
            title.isBlank() -> "Give the expense a name"
            amountMinor == null || amountMinor == 0L ->
                if (currency.decimals == 0) "Enter an amount in whole ${currency.name}" else "Enter an amount, up to ${currency.decimals} decimals"
            splitError != null -> splitError
            else -> null
        }
        if (formError != null) return
        scope.launch {
            // Keep the original day's rate when editing an expense in the same currency (rate snapshot).
            // The server takes its own snapshot when saving, so a rate lookup that fails must not block the save.
            val rate = if (existing != null && existing.currency == currency) existing.rateToBase
            else runCatching { vm.rate(currency, trip.baseCurrency) }.getOrDefault(1.0)
            vm.saveExpense(
                trip.id,
                Expense(
                    id = existing?.id ?: "",
                    title = title.trim(),
                    amountMinor = amountMinor!!,
                    currency = currency,
                    payerId = payerId,
                    splitMode = mode,
                    splitValues = values.filterValues { it > 0.0 },
                    rateToBase = rate,
                    dateMillis = dateMillis,
                    category = category.category,
                    customCategory = category.custom,
                ),
            )
        }
    }

    Scaffold(
        topBar = {
            AppBar(if (existing == null) "Add expense" else "Edit expense", onBack = { vm.back() }) {
                if (existing != null) {
                    TextButton(onClick = { confirmDelete = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("What was it?") },
                placeholder = { Text("e.g. Dinner, Taxi, Hotel") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it },
                label = { Text("Amount") },
                prefix = { Text(currency.symbol) },
                singleLine = true,
                textStyle = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            ChoiceChips(Currency.entries.toList(), currency, { "${it.symbol} ${it.name}" }) { currency = it }
            if (currency != trip.baseCurrency) {
                Text(
                    "Converted to ${trip.baseCurrency.name} with today's rate, saved with this expense.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(20.dp))
            SectionLabel("Date")
            Spacer(Modifier.height(4.dp))
            OutlinedButton(onClick = { pickingDate = true }) { Text(dateLabel(dateMillis)) }

            Spacer(Modifier.height(20.dp))
            SectionLabel("Category")
            Spacer(Modifier.height(8.dp))
            ChoiceChips(
                categoryOptions, category, { it.custom ?: it.category.label },
                trailing = {
                    AssistChip(
                        onClick = { namingCategory = true },
                        label = { Text("New category") },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null, Modifier.size(18.dp)) },
                    )
                },
            ) { category = it }

            Spacer(Modifier.height(20.dp))
            SectionLabel("Paid by")
            Spacer(Modifier.height(8.dp))
            ChoiceChips(trip.members.map { it.id }, payerId, { id -> trip.member(id)?.name ?: "?" }) { payerId = it }

            Spacer(Modifier.height(20.dp))
            SectionLabel("Split")
            Spacer(Modifier.height(8.dp))
            ChoiceChips(SplitMode.entries.toList(), mode, { it.label }) { mode = it }
            Text(
                mode.hint,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            trip.members.forEach { m ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(m.name)
                    Spacer(Modifier.width(12.dp))
                    Text(m.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    when (mode) {
                        SplitMode.EQUAL -> Checkbox(checked = included[m.id] == true, onCheckedChange = { included[m.id] = it })
                        else -> OutlinedTextField(
                            value = inputs[m.id] ?: "",
                            onValueChange = { inputs[m.id] = it },
                            singleLine = true,
                            suffix = {
                                Text(
                                    when (mode) {
                                        SplitMode.PERCENT -> "%"
                                        SplitMode.SHARES -> "×"
                                        else -> currency.name
                                    },
                                )
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.End),
                            modifier = Modifier.width(140.dp),
                        )
                    }
                    Text(
                        preview[m.id]?.let { currency.format(it) } ?: "—",
                        modifier = Modifier.width(96.dp),
                        textAlign = TextAlign.End,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = if (preview[m.id] != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (amountMinor != null && splitError != null) ErrorText(splitError)
            ErrorText(formError ?: vm.error)

            Spacer(Modifier.height(16.dp))
            Button(
                onClick = ::save,
                enabled = !vm.busy,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text(if (existing == null) "Add expense" else "Save changes", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (pickingDate) {
        ExpenseDatePicker(dateMillis, onDismiss = { pickingDate = false }) {
            pickingDate = false
            dateMillis = it
        }
    }

    if (namingCategory) {
        NewCategoryDialog(onDismiss = { namingCategory = false }) { name ->
            namingCategory = false
            // Same name as an existing category (any case): select that one instead of adding a twin.
            val builtIn = Category.entries.firstOrNull { it.label.equals(name, ignoreCase = true) }
            val known = (customs + addedCustoms).firstOrNull { it.equals(name, ignoreCase = true) }
            category = when {
                builtIn != null -> CategoryChoice(builtIn, null)
                known != null -> CategoryChoice(Category.OTHER, known)
                else -> CategoryChoice(Category.OTHER, name).also { addedCustoms = addedCustoms + name }
            }
        }
    }

    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete “${existing.title}”?") },
            text = { Text("Balances and the settle-up plan will be recalculated.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.deleteExpense(trip.id, existing.id) }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

/** "Today", "Yesterday" or "Tue, Dec 1". */
private fun dateLabel(millis: Long): String {
    val zone = ZoneId.systemDefault()
    val day = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    return when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> day.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US))
    }
}

/** Material date picker for the day an expense was spent; future days cannot be picked. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpenseDatePicker(dateMillis: Long, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    val zone = ZoneId.systemDefault()
    // The picker works in UTC midnights; the expense keeps local noon of the same calendar day.
    val initial = Instant.ofEpochMilli(dateMillis).atZone(zone).toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val today = LocalDate.now(zone).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= today
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val picked = state.selectedDateMillis ?: return@TextButton onDismiss()
                val day = Instant.ofEpochMilli(picked).atZone(ZoneOffset.UTC).toLocalDate()
                onPick(day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli())
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) {
        DatePicker(state = state)
    }
}

/** A built-in category, or one the users named ([custom], stored as a refinement of OTHER). */
private data class CategoryChoice(val category: Category, val custom: String?)

@Composable
private fun NewCategoryDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    val trimmed = name.trim()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New category") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= CATEGORY_MAX) name = it },
                label = { Text("Name") },
                placeholder = { Text("e.g. Coffee, Souvenirs") },
                supportingText = { Text("Everyone in the trip can use it.") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onAdd(trimmed) }, enabled = trimmed.isNotEmpty()) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun trimNumber(v: Double): String = if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()
