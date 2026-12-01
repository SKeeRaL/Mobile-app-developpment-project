package com.splittrip.app.ui.expense

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.window.Dialog
import com.splittrip.app.R
import com.splittrip.app.ui.components.DialogPanel
import com.splittrip.app.ui.components.Hairline
import com.splittrip.app.ui.components.LabeledTextField
import com.splittrip.app.ui.components.RadioMark
import com.splittrip.app.ui.components.TextAction
import com.splittrip.app.ui.components.currentLocale
import com.splittrip.app.ui.components.spokenMoney
import com.splittrip.app.ui.format.MoneyFormat
import com.splittrip.app.ui.format.RateFormat
import com.splittrip.app.ui.theme.Size
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme
import com.splittrip.app.ui.theme.TABULAR
import com.splittrip.core.Currency
import com.splittrip.core.RateConverter
import com.splittrip.core.RateSource
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/**
 * SPEC 8 rate row: "1 EUR = 1,475.5 KRW", where the rate comes from and when, the converted total, and *Change* for a
 * manual rate. Hidden for an expense in the base currency.
 */
@Composable
internal fun RateRow(context: ExpenseContext, form: ExpenseForm, error: Int?, zone: ZoneId, onChange: () -> Unit) {
    val info = form.rateInfo(context)
    if (info == RateInfo.None) return
    val colors = SplitTripTheme.colors
    val locale = currentLocale()
    Spacer(Modifier.height(Space.xl))
    Hairline()
    Spacer(Modifier.height(Space.m))
    when (info) {
        is RateInfo.Known -> {
            Text(
                stringResource(R.string.rate_line, form.currency.name, RateFormat.format(info.rate, locale), context.base.name),
                style = SplitTripTheme.type.bodyStrong.copy(fontFeatureSettings = TABULAR),
                color = colors.ink,
            )
            val pattern = stringResource(R.string.pattern_day_month)
            val day = info.asOf?.let { asOfDay(it, zone, pattern, locale) }.orEmpty()
            val source = when {
                info.source == RateSource.MANUAL -> stringResource(R.string.rate_source_manual)
                info.saved -> stringResource(R.string.rate_source_saved)
                info.source == RateSource.CACHE -> stringResource(R.string.rate_source_cache, day)
                info.source == RateSource.FALLBACK -> stringResource(R.string.rate_source_fallback, day)
                else -> stringResource(R.string.rate_source_live, day)
            }
            Text(source, style = SplitTripTheme.type.body, color = colors.muted)
            form.baseTotal(context)?.let { total ->
                val spoken = stringResource(R.string.rate_base_total, spokenMoney(total, context.base))
                Text(
                    stringResource(R.string.rate_base_total, MoneyFormat.format(total, context.base, locale = locale)),
                    style = SplitTripTheme.type.body.copy(fontFeatureSettings = TABULAR),
                    color = colors.muted,
                    modifier = Modifier.semantics { contentDescription = spoken },
                )
            }
        }
        RateInfo.Unknown -> Text(stringResource(R.string.rate_unknown), style = SplitTripTheme.type.body, color = colors.muted)
        RateInfo.None -> Unit
    }
    error?.let { FormErrorText(stringResource(it)) }
    TextAction(stringResource(R.string.rate_change), onChange, alignToGutter = true)
}

@Composable
internal fun CurrencyDialog(selected: Currency, onPick: (Currency) -> Unit, onDismiss: () -> Unit) {
    val locale = currentLocale()
    Dialog(onDismissRequest = onDismiss) {
        DialogPanel(
            title = stringResource(R.string.currency_picker_title),
            message = null,
            content = {
                Spacer(Modifier.height(Space.s))
                Column(Modifier.selectableGroup()) {
                    Currency.entries.forEach { currency ->
                        val isSelected = currency == selected
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = Size.touch)
                                .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onPick(currency) }),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioMark(isSelected)
                            Spacer(Modifier.width(Space.m))
                            Text(
                                stringResource(R.string.currency_option, currency.name, java.util.Currency.getInstance(currency.name).getDisplayName(locale)),
                                style = SplitTripTheme.type.body,
                                color = SplitTripTheme.colors.ink,
                            )
                        }
                    }
                }
            },
        ) {
            TextAction(stringResource(R.string.action_cancel), onDismiss)
        }
    }
}

/** Manual rate: `.` or `,` as decimal mark; "Use the automatic rate" only when it would change something (D-045). */
@Composable
internal fun RateDialog(context: ExpenseContext, form: ExpenseForm, onSave: (String?) -> Unit, onDismiss: () -> Unit) {
    val current = (form.rateInfo(context) as? RateInfo.Known)?.rate?.toPlainString().orEmpty()
    var text by rememberSaveable { mutableStateOf(form.rateOverride ?: current) }
    val valid = ExpenseForm.parseRateInput(text)?.let { RateConverter.isValidRate(it, form.currency, context.base) } == true
    var tried by rememberSaveable { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss) {
        DialogPanel(
            title = stringResource(R.string.rate_dialog_title),
            message = null,
            content = {
                Spacer(Modifier.height(Space.l))
                LabeledTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = stringResource(R.string.rate_dialog_field, context.base.name, form.currency.name),
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Done,
                    error = if (tried && !valid) stringResource(R.string.error_rate_invalid) else null,
                )
                if (form.canUseAutomaticRate(context)) {
                    TextAction(stringResource(R.string.rate_dialog_use_auto), { onSave(null) }, alignToGutter = true)
                }
            },
        ) {
            TextAction(stringResource(R.string.action_cancel), onDismiss)
            TextAction(stringResource(R.string.action_save), {
                tried = true
                if (valid) onSave(text)
            })
        }
    }
}

private fun asOfDay(asOf: String, zone: ZoneId, pattern: String, locale: Locale): String? = try {
    Instant.parse(asOf).atZone(zone).toLocalDate().format(DateTimeFormatter.ofPattern(pattern, locale))
} catch (_: DateTimeParseException) {
    null
}
