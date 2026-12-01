package com.splittrip.app.ui.trips

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.splittrip.app.R
import com.splittrip.app.ui.components.EmphasisRule
import com.splittrip.app.ui.components.Hairline
import com.splittrip.app.ui.components.LabeledTextField
import com.splittrip.app.ui.components.PrimaryButton
import com.splittrip.app.ui.components.ScreenHeader
import com.splittrip.app.ui.components.SectionLabel
import com.splittrip.app.ui.components.SelectChip
import com.splittrip.app.ui.components.TextAction
import com.splittrip.app.ui.components.currentLocale
import com.splittrip.app.ui.components.isLargeFont
import com.splittrip.app.ui.theme.Shapes
import com.splittrip.app.ui.theme.Size
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme
import com.splittrip.core.Currency
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun NewTripRoute(viewModel: NewTripViewModel, ownName: String, onBack: () -> Unit, onCreated: (String) -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.createdTripId) { state.createdTripId?.let(onCreated) }
    NewTripScreen(
        state = state,
        ownName = ownName,
        actions = NewTripActions(
            onBack = onBack,
            onNameChange = viewModel::onNameChange,
            onCurrencyChange = viewModel::onCurrencyChange,
            onStartDateChange = viewModel::onStartDateChange,
            onEndDateChange = viewModel::onEndDateChange,
            onClearDates = viewModel::clearDates,
            onNewPersonChange = viewModel::onNewPersonChange,
            onAddPerson = { viewModel.addPerson() },
            onRemovePerson = viewModel::removePerson,
            onSubmit = viewModel::submit,
        ),
    )
}

class NewTripActions(
    val onBack: () -> Unit,
    val onNameChange: (String) -> Unit,
    val onCurrencyChange: (Currency) -> Unit,
    val onStartDateChange: (LocalDate?) -> Unit,
    val onEndDateChange: (LocalDate?) -> Unit,
    val onClearDates: () -> Unit,
    val onNewPersonChange: (String) -> Unit,
    val onAddPerson: () -> Unit,
    val onRemovePerson: (Int) -> Unit,
    val onSubmit: () -> Unit,
)

private enum class DateField { START, END }

/** SPEC 9 item 4. The form scrolls; *Create trip* stays pinned at the bottom under a 2dp rule, like the Trips actions. */
@Composable
fun NewTripScreen(state: NewTripUiState, ownName: String, actions: NewTripActions) {
    val colors = SplitTripTheme.colors
    var picking by rememberSaveable { mutableStateOf<DateField?>(null) }

    Column(Modifier.fillMaxSize().background(colors.paper).safeDrawingPadding().imePadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            ScreenHeader(
                title = stringResource(R.string.new_trip_title),
                label = stringResource(R.string.new_trip_label),
                onBack = actions.onBack,
                titleStyle = SplitTripTheme.type.headline,
            )
            NewTripForm(state, ownName, actions, onPickDate = { picking = it })
        }
        EmphasisRule(Modifier.padding(start = Space.gutter, end = Space.gutter, top = Space.s))
        Column(Modifier.padding(horizontal = Space.gutter, vertical = Space.m)) {
            PrimaryButton(stringResource(R.string.new_trip_submit), actions.onSubmit, accent = true, loading = state.submitting)
        }
    }

    picking?.let { field ->
        val initial = if (field == DateField.START) state.startDate else state.endDate ?: state.startDate
        DatePickerSheet(
            initial = initial,
            onDismiss = { picking = null },
            onPicked = { date ->
                if (field == DateField.START) actions.onStartDateChange(date) else actions.onEndDateChange(date)
                picking = null
            },
        )
    }
}

@Composable
private fun NewTripForm(state: NewTripUiState, ownName: String, actions: NewTripActions, onPickDate: (DateField) -> Unit) {
    val colors = SplitTripTheme.colors
    Column(Modifier.padding(horizontal = Space.gutter)) {
        Spacer(Modifier.height(Space.s))
        LabeledTextField(
            value = state.name,
            onValueChange = actions.onNameChange,
            label = stringResource(R.string.field_trip_name),
            placeholder = stringResource(R.string.field_trip_name_hint),
            error = state.nameError?.let { stringResource(it) },
        )

        Spacer(Modifier.height(Space.xl))
        SectionLabel(stringResource(R.string.field_base_currency))
        Spacer(Modifier.height(Space.xs))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            Currency.entries.forEach { currency ->
                SelectChip(currency.name, selected = currency == state.baseCurrency, onClick = { actions.onCurrencyChange(currency) })
            }
        }

        Spacer(Modifier.height(Space.xl))
        SectionLabel(stringResource(R.string.field_dates), color = if (state.dateError != null) colors.error else colors.muted)
        Spacer(Modifier.height(Space.m))
        val start = @Composable { modifier: Modifier ->
            DateButton(stringResource(R.string.field_start_date), state.startDate, modifier) { onPickDate(DateField.START) }
        }
        val end = @Composable { modifier: Modifier ->
            DateButton(stringResource(R.string.field_end_date), state.endDate, modifier) { onPickDate(DateField.END) }
        }
        if (isLargeFont()) {
            // Side by side, a localized date no longer fits half the width at a large font scale.
            Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
                start(Modifier.fillMaxWidth())
                end(Modifier.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                start(Modifier.weight(1f))
                end(Modifier.weight(1f))
            }
        }
        if (state.dateError != null) {
            Spacer(Modifier.height(Space.xs))
            Text(stringResource(state.dateError), style = SplitTripTheme.type.body, color = colors.error)
        }
        if (state.startDate != null || state.endDate != null) {
            TextAction(stringResource(R.string.action_clear_dates), actions.onClearDates, alignToGutter = true)
        }

        Spacer(Modifier.height(Space.l))
        SectionLabel(stringResource(R.string.field_people))
        Spacer(Modifier.height(Space.xs))
        PersonRow(stringResource(R.string.person_you, ownName), onRemove = null)
        state.people.forEachIndexed { index, name ->
            PersonRow(name, onRemove = { actions.onRemovePerson(index) })
        }
        Spacer(Modifier.height(Space.l))
        // *Add* stays next to the field even when the name is refused; the reason is shown below the row.
        val personError = state.personError?.let { stringResource(it) }
        Row(verticalAlignment = Alignment.Bottom) {
            LabeledTextField(
                value = state.newPerson,
                onValueChange = actions.onNewPersonChange,
                label = stringResource(R.string.field_add_person),
                placeholder = stringResource(R.string.field_add_person_hint),
                error = personError,
                showErrorText = false,
                imeAction = ImeAction.Done,
                onImeAction = actions.onAddPerson,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(Space.s))
            TextAction(stringResource(R.string.action_add_person), actions.onAddPerson, Modifier.heightIn(min = Size.field))
        }
        if (personError != null) {
            Spacer(Modifier.height(Space.xs))
            Text(personError, style = SplitTripTheme.type.body, color = colors.error)
        }
        if (state.formError != null) {
            Spacer(Modifier.height(Space.l))
            Text(
                stringResource(state.formError),
                style = SplitTripTheme.type.body,
                color = colors.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Spacer(Modifier.height(Space.xl))
    }
}

@Composable
private fun PersonRow(name: String, onRemove: (() -> Unit)?) {
    val colors = SplitTripTheme.colors
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = Size.touch + Space.s), verticalAlignment = Alignment.CenterVertically) {
            Text(
                name,
                style = SplitTripTheme.type.bodyStrong,
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (onRemove != null) {
                IconButton(onClick = onRemove) {
                    Icon(
                        painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.remove_person, name),
                        tint = colors.ink,
                    )
                }
            }
        }
        Hairline()
    }
}

/** A field-like button showing the chosen date or "Not set"; opens the date picker. The date wraps, never truncates. */
@Composable
private fun DateButton(caption: String, date: LocalDate?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = SplitTripTheme.colors
    val locale = currentLocale()
    val text = date?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
        ?: stringResource(R.string.date_not_set)
    Column(modifier) {
        SectionLabel(caption)
        Spacer(Modifier.height(Space.s))
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = Size.field)
                .background(colors.surface, Shapes.control)
                .border(Size.hairline, colors.rule, Shapes.control)
                .clickable(role = Role.Button, onClickLabel = caption, onClick = onClick)
                .padding(horizontal = Space.m, vertical = Space.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, style = SplitTripTheme.type.body, color = if (date != null) colors.ink else colors.muted)
        }
    }
}

@Composable
private fun DatePickerSheet(initial: LocalDate?, onDismiss: () -> Unit, onPicked: (LocalDate) -> Unit) {
    val colors = SplitTripTheme.colors
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = initial?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
    )
    val pickerColors = DatePickerDefaults.colors(
        containerColor = colors.paper,
        titleContentColor = colors.muted,
        headlineContentColor = colors.ink,
        weekdayContentColor = colors.muted,
        selectedDayContainerColor = colors.ink,
        selectedDayContentColor = colors.paper,
        todayContentColor = colors.ink,
        todayDateBorderColor = colors.ink,
        dayContentColor = colors.ink,
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        shape = Shapes.control,
        colors = pickerColors,
        confirmButton = {
            TextAction(
                stringResource(R.string.action_ok),
                onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        onPicked(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate())
                    } ?: onDismiss()
                },
            )
        },
        dismissButton = { TextAction(stringResource(R.string.action_cancel), onDismiss) },
    ) {
        DatePicker(state = pickerState, colors = pickerColors, showModeToggle = false)
    }
}
