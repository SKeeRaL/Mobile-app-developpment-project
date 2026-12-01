package com.splittrip.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.splittrip.app.R
import com.splittrip.app.ui.theme.Shapes
import com.splittrip.app.ui.theme.Size
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** A field-like button showing the chosen date or "Not set"; opens the date picker. The date wraps, never truncates. */
@Composable
fun DateButton(caption: String, date: LocalDate?, modifier: Modifier = Modifier, onClick: () -> Unit) {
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

/** Material date picker restyled with the DESIGN tokens (ink selection, square corners). */
@Composable
fun DatePickerSheet(initial: LocalDate?, onDismiss: () -> Unit, onPicked: (LocalDate) -> Unit) {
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
