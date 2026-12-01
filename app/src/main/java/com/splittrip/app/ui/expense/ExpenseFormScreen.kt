package com.splittrip.app.ui.expense

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.splittrip.app.R
import com.splittrip.app.ui.common.labelRes
import com.splittrip.app.ui.components.DateButton
import com.splittrip.app.ui.components.DatePickerSheet
import com.splittrip.app.ui.components.DialogPanel
import com.splittrip.app.ui.components.EmphasisRule
import com.splittrip.app.ui.components.ErrorState
import com.splittrip.app.ui.components.Hairline
import com.splittrip.app.ui.components.LabeledTextField
import com.splittrip.app.ui.components.MoneyText
import com.splittrip.app.ui.components.PrimaryButton
import com.splittrip.app.ui.components.Rule
import com.splittrip.app.ui.components.SectionLabel
import com.splittrip.app.ui.components.SegmentedControl
import com.splittrip.app.ui.components.SelectChip
import com.splittrip.app.ui.components.SkeletonRows
import com.splittrip.app.ui.components.TextAction
import com.splittrip.app.ui.components.currentLocale
import com.splittrip.app.ui.components.isLargeFont
import com.splittrip.app.ui.format.AmountInput
import com.splittrip.app.ui.format.MoneyFormat
import com.splittrip.app.ui.theme.Shapes
import com.splittrip.app.ui.theme.Size
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme
import com.splittrip.app.ui.theme.TABULAR
import com.splittrip.core.Category
import com.splittrip.core.Currency
import com.splittrip.core.RateConverter
import com.splittrip.core.RateSource
import com.splittrip.core.SplitMode
import com.splittrip.app.ui.format.RateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlin.math.abs

@Composable
fun ExpenseFormRoute(viewModel: ExpenseFormViewModel, zone: ZoneId, onBack: () -> Unit, onSaved: (String) -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.savedId) { state.savedId?.let(onSaved) }
    ExpenseFormScreen(
        state = state,
        zone = zone,
        autoFocusAmount = true,
        actions = ExpenseFormActions(
            onBack = onBack,
            onRetry = viewModel::load,
            onAmountChange = viewModel::onAmountChange,
            onCurrencyChange = viewModel::onCurrencyChange,
            onTitleChange = viewModel::onTitleChange,
            onCategoryChange = viewModel::onCategoryChange,
            onDateChange = viewModel::onDateChange,
            onPayerChange = viewModel::onPayerChange,
            onToggleShared = viewModel::onToggleShared,
            onModeChange = viewModel::onModeChange,
            onInputChange = viewModel::onInputChange,
            onNoteChange = viewModel::onNoteChange,
            onRateOverride = viewModel::onRateOverride,
            onSave = viewModel::save,
        ),
    )
}

class ExpenseFormActions(
    val onBack: () -> Unit,
    val onRetry: () -> Unit,
    val onAmountChange: (String) -> Unit,
    val onCurrencyChange: (Currency) -> Unit,
    val onTitleChange: (String) -> Unit,
    val onCategoryChange: (Category) -> Unit,
    val onDateChange: (LocalDate) -> Unit,
    val onPayerChange: (String) -> Unit,
    val onToggleShared: (String) -> Unit,
    val onModeChange: (SplitMode) -> Unit,
    val onInputChange: (String, String) -> Unit,
    val onNoteChange: (String) -> Unit,
    val onRateOverride: (String?) -> Unit,
    val onSave: () -> Unit,
)

/**
 * DESIGN §3 Add expense: the amount first (huge, keypad-first) with the currency to its right, then title, category,
 * date, payer, people, split mode with per-person inputs and the live shares, the remaining indicator, the rate row,
 * and *Save expense* pinned at the bottom.
 */
@Composable
fun ExpenseFormScreen(state: ExpenseFormUiState, zone: ZoneId, actions: ExpenseFormActions, autoFocusAmount: Boolean = false) {
    val colors = SplitTripTheme.colors
    Column(Modifier.fillMaxSize().background(colors.paper).safeDrawingPadding()) {
        TopBar(stringResource(if (state.isEdit) R.string.expense_edit_label else R.string.expense_new_label), actions.onBack)
        when (val content = state.content) {
            ExpenseFormContent.Loading -> SkeletonRows(Modifier.weight(1f))
            is ExpenseFormContent.Error -> Column(Modifier.weight(1f)) {
                ErrorState(
                    title = stringResource(R.string.expense_error_title),
                    message = stringResource(content.message),
                    retryLabel = stringResource(R.string.action_retry),
                    onRetry = actions.onRetry,
                )
            }
            is ExpenseFormContent.Ready -> {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    ExpenseFormBody(content.context, content.form, state, zone, actions, autoFocusAmount && !state.isEdit)
                }
                EmphasisRule(Modifier.padding(start = Space.gutter, end = Space.gutter, top = Space.s))
                Column(Modifier.padding(horizontal = Space.gutter, vertical = Space.m)) {
                    val message = state.formError ?: R.string.expense_check_fields.takeIf { state.showErrors && !state.errors.isEmpty }
                    if (message != null) {
                        Text(
                            stringResource(message),
                            style = SplitTripTheme.type.body,
                            color = colors.error,
                            modifier = Modifier.padding(bottom = Space.s).semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    PrimaryButton(stringResource(R.string.expense_save), actions.onSave, accent = true, loading = state.submitting)
                }
            }
        }
    }
}

@Composable
private fun TopBar(label: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = Space.xs, end = Space.gutter).heightIn(min = Size.touch + Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(painterResource(R.drawable.ic_back), contentDescription = stringResource(R.string.action_back), tint = SplitTripTheme.colors.ink)
        }
        Spacer(Modifier.width(Space.xs))
        SectionLabel(label, color = SplitTripTheme.colors.ink)
    }
}

// fillMaxRowHeight (equal chip heights in a row, D-042 follow-up) is still marked experimental.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExpenseFormBody(
    context: ExpenseContext,
    form: ExpenseForm,
    state: ExpenseFormUiState,
    zone: ZoneId,
    actions: ExpenseFormActions,
    autoFocusAmount: Boolean,
) {
    val errors = if (state.showErrors) state.errors else FormErrors()
    var pickingCurrency by rememberSaveable { mutableStateOf(false) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var editingRate by rememberSaveable { mutableStateOf(false) }
    val preview = form.preview(context)

    Column(Modifier.padding(horizontal = Space.gutter)) {
        AmountField(form, errors.amount, autoFocusAmount, actions.onAmountChange, onPickCurrency = { pickingCurrency = true })

        Spacer(Modifier.height(Space.xl))
        LabeledTextField(
            value = form.title,
            onValueChange = actions.onTitleChange,
            label = stringResource(R.string.field_expense_title),
            placeholder = stringResource(R.string.field_expense_title_hint),
            error = errors.title?.let { stringResource(it) },
        )

        Section(stringResource(R.string.field_category))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.selectableGroup()) {
            Category.entries.forEach { category ->
                SelectChip(
                    stringResource(category.labelRes()),
                    selected = form.category == category,
                    onClick = { actions.onCategoryChange(category) },
                    modifier = Modifier.fillMaxRowHeight(),
                )
            }
        }

        Spacer(Modifier.height(Space.xl))
        DateButton(stringResource(R.string.field_spent_on), form.spentOn, Modifier.fillMaxWidth()) { pickingDate = true }

        Section(stringResource(R.string.field_paid_by), errors.payer != null)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.selectableGroup()) {
            context.trip.participants.forEach { person ->
                SelectChip(person.name, selected = form.payerId == person.id, onClick = { actions.onPayerChange(person.id) },
                    modifier = Modifier.fillMaxRowHeight())
            }
        }
        errors.payer?.let { ErrorText(stringResource(it)) }

        Section(stringResource(R.string.field_split_between), errors.split == R.string.error_split_none)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            context.trip.participants.forEach { person ->
                SelectChip(person.name, selected = person.id in form.sharedIds, onClick = { actions.onToggleShared(person.id) },
                    multiSelect = true, modifier = Modifier.fillMaxRowHeight())
            }
        }

        Section(stringResource(R.string.field_split_mode))
        SegmentedControl(
            options = SplitMode.entries,
            selected = form.mode,
            onSelect = actions.onModeChange,
            label = { stringResource(it.labelRes()) },
        )
        Spacer(Modifier.height(Space.m))
        SplitRows(context, form, preview, actions.onInputChange)
        RemainingIndicator(form.remaining(context), form.currency, showError = state.showErrors)
        errors.split?.let { ErrorText(stringResource(it)) }

        RateRow(context, form, preview, errors.rate, zone, onChange = { editingRate = true })

        Spacer(Modifier.height(Space.xl))
        LabeledTextField(
            value = form.note,
            onValueChange = actions.onNoteChange,
            label = stringResource(R.string.field_note),
            error = errors.note?.let { stringResource(it) },
            singleLine = false,
            imeAction = ImeAction.Default,
        )
        Spacer(Modifier.height(Space.xl))
    }

    if (pickingCurrency) {
        CurrencyDialog(form.currency, onPick = {
            pickingCurrency = false
            actions.onCurrencyChange(it)
        }, onDismiss = { pickingCurrency = false })
    }
    if (pickingDate) {
        DatePickerSheet(form.spentOn, onDismiss = { pickingDate = false }, onPicked = {
            pickingDate = false
            actions.onDateChange(it)
        })
    }
    if (editingRate) {
        RateDialog(
            context = context,
            form = form,
            onSave = {
                editingRate = false
                actions.onRateOverride(it)
            },
            onDismiss = { editingRate = false },
        )
    }
}

@Composable
private fun Section(title: String, error: Boolean = false) {
    Spacer(Modifier.height(Space.xl))
    SectionLabel(title, color = if (error) SplitTripTheme.colors.error else SplitTripTheme.colors.muted)
    Spacer(Modifier.height(Space.xs))
}

@Composable
private fun ErrorText(text: String) {
    Spacer(Modifier.height(Space.xs))
    Text(text, style = SplitTripTheme.type.body, color = SplitTripTheme.colors.error)
}

/** The hero input: `money` style, decimal keypad, a 2dp rule below (error colour when invalid), currency on the right. */
@Composable
private fun AmountField(form: ExpenseForm, error: Int?, autoFocus: Boolean, onChange: (String) -> Unit, onPickCurrency: () -> Unit) {
    val colors = SplitTripTheme.colors
    val focus = remember { FocusRequester() }
    if (autoFocus) LaunchedEffect(Unit) { focus.requestFocus() }
    val label = stringResource(R.string.field_amount)
    val errorText = error?.let { stringResource(it) }
    Spacer(Modifier.height(Space.s))
    SectionLabel(label, color = if (error != null) colors.error else colors.muted)
    Row(verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            value = form.amount,
            onValueChange = onChange,
            singleLine = true,
            textStyle = SplitTripTheme.type.money.copy(color = colors.ink, fontFeatureSettings = TABULAR),
            cursorBrush = SolidColor(colors.ink),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
            modifier = Modifier
                .weight(1f)
                .focusRequester(focus)
                .semantics {
                    contentDescription = label
                    if (errorText != null) error(errorText)
                },
            decorationBox = { inner ->
                Box(Modifier.padding(vertical = Space.s)) {
                    if (form.amount.isEmpty()) {
                        Text(stringResource(R.string.amount_placeholder), style = SplitTripTheme.type.money.copy(fontFeatureSettings = TABULAR), color = colors.muted)
                    }
                    inner()
                }
            },
        )
        Spacer(Modifier.width(Space.s))
        val spoken = stringResource(R.string.field_currency_spoken, form.currency.name)
        TextAction(form.currency.name, onPickCurrency, Modifier.semantics { contentDescription = spoken })
    }
    Rule(Size.emphasisRule, if (error != null) colors.error else colors.ink)
    errorText?.let { ErrorText(it) }
}

/** One row per person sharing: name · input (not for EQUAL) · live share in the expense currency. */
@Composable
private fun SplitRows(context: ExpenseContext, form: ExpenseForm, preview: Preview?, onInputChange: (String, String) -> Unit) {
    val large = isLargeFont()
    val names = context.trip.participants.associate { it.id to it.name }
    form.shared(context).forEach { id ->
        val name = names[id].orEmpty()
        val share = @Composable {
            val value = preview?.sharesMinor?.get(id)
            if (value != null) {
                MoneyText(value, form.currency, modifier = Modifier.widthIn(min = 88.dp))
            } else {
                Text(stringResource(R.string.share_unknown), style = SplitTripTheme.type.moneyRow, color = SplitTripTheme.colors.muted, textAlign = TextAlign.End,
                    modifier = Modifier.widthIn(min = 88.dp))
            }
        }
        val input = @Composable { modifier: Modifier ->
            if (form.mode != SplitMode.EQUAL) SplitInput(form.mode, name, form.inputText(id), { onInputChange(id, it) }, modifier)
        }
        Column {
            if (large) {
                Text(name, style = SplitTripTheme.type.bodyStrong, color = SplitTripTheme.colors.ink, modifier = Modifier.padding(top = Space.s))
                Row(Modifier.fillMaxWidth().heightIn(min = Size.touch), verticalAlignment = Alignment.CenterVertically) {
                    input(Modifier.weight(1f))
                    Spacer(Modifier.weight(if (form.mode == SplitMode.EQUAL) 1f else 0.1f))
                    share()
                }
            } else {
                Row(Modifier.fillMaxWidth().heightIn(min = Size.touch + Space.s), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, style = SplitTripTheme.type.bodyStrong, color = SplitTripTheme.colors.ink, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    input(Modifier.width(112.dp).padding(horizontal = Space.s))
                    share()
                }
            }
            Hairline()
        }
    }
    if (form.shared(context).isNotEmpty() && preview == null) {
        Spacer(Modifier.height(Space.s))
        Text(stringResource(R.string.split_preview_none), style = SplitTripTheme.type.body, color = SplitTripTheme.colors.muted)
    }
}

@Composable
private fun SplitInput(mode: SplitMode, name: String, value: String, onChange: (String) -> Unit, modifier: Modifier) {
    val colors = SplitTripTheme.colors
    val label = stringResource(
        when (mode) {
            SplitMode.EXACT -> R.string.split_input_exact
            SplitMode.PERCENT -> R.string.split_input_percent
            else -> R.string.split_input_shares
        },
        name,
    )
    val unit = when (mode) {
        SplitMode.PERCENT -> stringResource(R.string.split_unit_percent)
        SplitMode.SHARES -> stringResource(R.string.split_unit_shares)
        else -> null
    }
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = SplitTripTheme.type.body.copy(color = colors.ink, fontFeatureSettings = TABULAR, textAlign = TextAlign.End),
        cursorBrush = SolidColor(colors.ink),
        keyboardOptions = KeyboardOptions(
            keyboardType = if (mode == SplitMode.SHARES) KeyboardType.Number else KeyboardType.Decimal,
            imeAction = ImeAction.Next,
        ),
        modifier = modifier.semantics { contentDescription = label },
        decorationBox = { inner ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = Size.touch)
                    .background(colors.surface, Shapes.control)
                    .border(Size.hairline, colors.rule, Shapes.control)
                    .padding(horizontal = Space.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) { inner() }
                if (unit != null) {
                    Spacer(Modifier.width(Space.xs))
                    Text(unit, style = SplitTripTheme.type.body, color = colors.muted)
                }
            }
        },
    )
}

/** DESIGN §3: `label` REMAINING with the amount left to allocate; `error` only when it is not zero at save time. */
@Composable
private fun RemainingIndicator(remaining: Remaining?, currency: Currency, showError: Boolean) {
    remaining ?: return
    val colors = SplitTripTheme.colors
    val locale = currentLocale()
    val over = remaining.value < 0
    val magnitude = abs(remaining.value)
    val text = when (remaining.mode) {
        SplitMode.PERCENT -> stringResource(R.string.percent_text, AmountInput.displayBasisPoints(magnitude, locale))
        else -> MoneyFormat.format(magnitude, currency, locale = locale)
    }
    val color = if (showError && remaining.value != 0L) colors.error else colors.ink
    Row(
        Modifier.fillMaxWidth().padding(top = Space.m).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionLabel(stringResource(if (over) R.string.split_over else R.string.split_remaining), color = color, modifier = Modifier.weight(1f))
        Text(text, style = SplitTripTheme.type.moneyRow.copy(fontFeatureSettings = TABULAR), color = color)
    }
}

/**
 * SPEC 8 rate row: "1 EUR = 1,475.5 KRW", where the rate comes from and when, the converted total, and *Change* for a
 * manual rate. Hidden for an expense in the base currency.
 */
@Composable
private fun RateRow(context: ExpenseContext, form: ExpenseForm, preview: Preview?, error: Int?, zone: ZoneId, onChange: () -> Unit) {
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
                Text(
                    stringResource(R.string.rate_base_total, MoneyFormat.format(total, context.base, locale = locale), context.base.name),
                    style = SplitTripTheme.type.body.copy(fontFeatureSettings = TABULAR),
                    color = colors.muted,
                )
            }
        }
        RateInfo.Unknown -> Text(stringResource(R.string.rate_unknown), style = SplitTripTheme.type.body, color = colors.muted)
        RateInfo.None -> Unit
    }
    error?.let { ErrorText(stringResource(it)) }
    TextAction(stringResource(R.string.rate_change), onChange, alignToGutter = true)
}

@Composable
private fun CurrencyDialog(selected: Currency, onPick: (Currency) -> Unit, onDismiss: () -> Unit) {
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
                            Box(Modifier.width(Space.l).height(Space.l).border(Size.hairline, SplitTripTheme.colors.ink)
                                .background(if (isSelected) SplitTripTheme.colors.ink else SplitTripTheme.colors.paper))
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

@Composable
private fun RateDialog(context: ExpenseContext, form: ExpenseForm, onSave: (String?) -> Unit, onDismiss: () -> Unit) {
    val current = (form.rateInfo(context) as? RateInfo.Known)?.rate?.toPlainString().orEmpty()
    var text by rememberSaveable { mutableStateOf(form.rateOverride ?: current) }
    val valid = RateConverter.parseRate(text.trim())?.let { RateConverter.isValidRate(it, form.currency, context.base) } == true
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
                if (form.rateOverride != null) {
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
