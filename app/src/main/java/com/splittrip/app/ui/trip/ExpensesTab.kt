package com.splittrip.app.ui.trip

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.splittrip.app.R
import com.splittrip.app.ui.common.labelRes
import com.splittrip.app.ui.components.EmptyState
import com.splittrip.app.ui.components.ListRow
import com.splittrip.app.ui.components.MoneyText
import com.splittrip.app.ui.components.SectionLabel
import com.splittrip.app.ui.components.SelectChip
import com.splittrip.app.ui.components.currentLocale
import com.splittrip.app.ui.format.DateFormat
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme
import com.splittrip.core.Category
import com.splittrip.core.api.ExpenseDto
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** DESIGN §3 Trip → Expenses: category filter chips, then expenses under sticky day headers, newest first. */
@Composable
fun ExpensesTab(data: TripView, filter: Category?, today: LocalDate, actions: TripActions) {
    val expenses = data.snapshot.expenses
    val present = remember(expenses) { Category.entries.filter { c -> expenses.any { it.category == c } } }
    // Sorted here as well as on the server, so the day headers are newest first whatever order the list arrives in.
    val shown = remember(expenses, filter) {
        expenses.filter { filter == null || it.category == filter }
            .sortedWith(compareByDescending<ExpenseDto> { it.spentOn }.thenByDescending { it.createdAt }.thenByDescending { it.id })
    }
    val days = remember(shown) { shown.groupBy { it.spentOn } }
    val locale = currentLocale()
    val dayPattern = stringResource(R.string.pattern_day_header)
    val dayYearPattern = stringResource(R.string.pattern_day_header_year)
    val dayFormat = remember(locale, dayPattern) { DateTimeFormatter.ofPattern(dayPattern, locale) }
    val dayYearFormat = remember(locale, dayYearPattern) { DateTimeFormatter.ofPattern(dayYearPattern, locale) }

    LazyColumn(Modifier.fillMaxSize()) {
        if (expenses.isEmpty()) {
            item {
                EmptyState(
                    title = stringResource(R.string.expenses_empty_title),
                    message = stringResource(R.string.expenses_empty_body),
                )
            }
            return@LazyColumn
        }
        // A filter with a single category would only repeat the list; the chips appear from two categories on.
        if (present.size > 1) item(key = "filters") { CategoryFilters(present, filter, actions.onFilter) }
        if (shown.isEmpty()) {
            item {
                EmptyState(
                    title = stringResource(R.string.expenses_filter_empty_title),
                    message = stringResource(R.string.expenses_filter_empty_body),
                    actionLabel = stringResource(R.string.expenses_filter_all),
                    onAction = { actions.onFilter(null) },
                    showMark = false,
                )
            }
        }
        days.forEach { (day, items) ->
            stickyHeader(key = "day-$day") {
                val date = DateFormat.parse(day)
                val text = when {
                    date == null -> day
                    date.year == today.year -> date.format(dayFormat)
                    else -> date.format(dayYearFormat)
                }
                DayHeader(text)
            }
            items(items, key = { it.id }) { expense -> ExpenseRow(expense, data, actions.onOpenExpense) }
        }
        item { Spacer(Modifier.height(Space.xl)) }
    }
}

@Composable
private fun CategoryFilters(present: List<Category>, filter: Category?, onFilter: (Category?) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = Space.gutter, vertical = Space.s)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        SelectChip(stringResource(R.string.expenses_filter_all), selected = filter == null, onClick = { onFilter(null) })
        present.forEach { category ->
            SelectChip(stringResource(category.labelRes()), selected = filter == category, onClick = { onFilter(category) })
        }
    }
}

@Composable
private fun DayHeader(text: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(SplitTripTheme.colors.paper)
            .padding(start = Space.gutter, end = Space.gutter, top = Space.l, bottom = Space.xs)
            .semantics { heading() },
    ) {
        SectionLabel(text)
    }
}

/** Title, "Paid by …", the amount in its own currency and, when converted, the base amount below it in `muted`. */
@Composable
private fun ExpenseRow(expense: ExpenseDto, data: TripView, onOpen: (String) -> Unit) {
    val base = data.trip.baseCurrency
    ListRow(
        title = expense.title,
        subtitle = stringResource(R.string.expense_paid_by, data.nameOf(expense.paidByParticipantId)),
        onClick = { onOpen(expense.id) },
        trailing = {
            Column(horizontalAlignment = Alignment.End) {
                MoneyText(expense.amountMinor, expense.currency)
                if (expense.currency != base) {
                    MoneyText(
                        expense.baseAmountMinor,
                        base,
                        style = SplitTripTheme.type.body,
                        color = SplitTripTheme.colors.muted,
                    )
                }
            }
        },
    )
}
