package com.splittrip.app.ui.expense

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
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
import androidx.compose.ui.text.input.VisualTransformation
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
import com.splittrip.app.ui.components.RadioMark
import com.splittrip.app.ui.components.Rule
import com.splittrip.app.ui.components.SectionLabel
import com.splittrip.app.ui.components.SegmentedControl
import com.splittrip.app.ui.components.SelectChip
import com.splittrip.app.ui.components.SkeletonRows
import com.splittrip.app.ui.components.TextAction
import com.splittrip.app.ui.components.currentLocale
import com.splittrip.app.ui.components.isLargeFont
import com.splittrip.app.ui.components.spokenMoney
import com.splittrip.app.ui.format.AmountInput
import com.splittrip.app.ui.format.GroupedAmountTransformation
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
                    retryLabel = stringResource(if (content.retryable) R.string.action_retry else R.string.action_go_back),
                    onRetry = if (content.retryable) actions.onRetry else actions.onBack,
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
    // Recomputed only when the form or its context changes (ExpenseForm is an immutable data class), not on every
    // recomposition caused by focus, dialogs or scrolling.
    val preview = remember(form, context) { form.preview(context) }
    val remaining = remember(form, context) { form.remaining(context) }
    val shared = remember(form, context) { form.shared(context) }
    // The keyboard's Next goes from text field to text field in reading order (amount → title → split inputs → note);
    // left to the default search it stops on the currency button and the chips in between whenever buttons are focusable
    // (keyboard navigation, switch access, the Robolectric test).
    val fields = rememberFieldChain(if (form.mode == SplitMode.EQUAL) emptyList() else shared)

    Column(Modifier.padding(horizontal = Space.gutter)) {
        AmountField(form, errors.amount, autoFocusAmount, actions.onAmountChange, onPickCurrency = { pickingCurrency = true },
            focus = fields.amount, modifier = Modifier.focusProperties { next = fields.title })

        Spacer(Modifier.height(Space.xl))
        LabeledTextField(
            value = form.title,
            onValueChange = actions.onTitleChange,
            label = stringResource(R.string.field_expense_title),
            placeholder = stringResource(R.string.field_expense_title_hint),
            error = errors.title?.let { stringResource(it) },
            modifier = Modifier.focusRequester(fields.title).focusProperties {
                previous = fields.amount
                next = fields.afterTitle
            },
        )

        Section(stringResource(R.string.field_category))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.selectableGroup()) {
            Category.entries.forEach { category ->
                SelectChip(
                    stringResource(category.labelRes()),
                    selected = form.category == category,
                    onClick = { actions.onCategoryChange(category) },
                )
            }
        }

        Spacer(Modifier.height(Space.xl))
        DateButton(stringResource(R.string.field_spent_on), form.spentOn, Modifier.fillMaxWidth()) { pickingDate = true }

        Section(stringResource(R.string.field_paid_by), errors.payer != null)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.selectableGroup()) {
            context.trip.participants.forEach { person ->
                SelectChip(person.name, selected = form.payerId == person.id, onClick = { actions.onPayerChange(person.id) })
            }
        }
        errors.payer?.let { FormErrorText(stringResource(it)) }

        Section(stringResource(R.string.field_split_between), errors.split == R.string.error_split_none)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            context.trip.participants.forEach { person ->
                SelectChip(person.name, selected = person.id in form.sharedIds, onClick = { actions.onToggleShared(person.id) },
                    multiSelect = true)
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
        SplitRows(context, form, shared, preview, fields, actions.onInputChange)
        RemainingIndicator(remaining, form.currency, showError = state.showErrors)
        errors.split?.let { FormErrorText(stringResource(it)) }

        RateRow(context, form, errors.rate, zone, onChange = { editingRate = true })

        Spacer(Modifier.height(Space.xl))
        LabeledTextField(
            value = form.note,
            onValueChange = actions.onNoteChange,
            label = stringResource(R.string.field_note),
            error = errors.note?.let { stringResource(it) },
            singleLine = false,
            imeAction = ImeAction.Default,
            modifier = Modifier.focusRequester(fields.note).focusProperties { previous = fields.beforeNote },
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

/**
 * Focus targets of the form's text fields in reading order: amount, title, one per split input ([inputs], row order),
 * note. Next and Previous (Tab / Shift+Tab) both walk this chain.
 */
private class FieldChain(
    val amount: FocusRequester,
    val title: FocusRequester,
    val inputs: List<Pair<String, FocusRequester>>,
    val note: FocusRequester,
) {
    val afterTitle: FocusRequester get() = inputs.firstOrNull()?.second ?: note
    val beforeNote: FocusRequester get() = inputs.lastOrNull()?.second ?: title

    fun input(id: String): FocusRequester? = inputs.firstOrNull { it.first == id }?.second

    fun after(id: String): FocusRequester = inputs.getOrNull(inputs.indexOfFirst { it.first == id } + 1)?.second ?: note

    fun before(id: String): FocusRequester = inputs.getOrNull(inputs.indexOfFirst { it.first == id } - 1)?.second ?: title
}

@Composable
private fun rememberFieldChain(inputIds: List<String>): FieldChain {
    val amount = remember { FocusRequester() }
    val title = remember { FocusRequester() }
    val note = remember { FocusRequester() }
    val inputs = remember(inputIds) { inputIds.map { it to FocusRequester() } }
    return remember(inputs) { FieldChain(amount, title, inputs, note) }
}

@Composable
private fun Section(title: String, error: Boolean = false) {
    Spacer(Modifier.height(Space.xl))
    SectionLabel(title, color = if (error) SplitTripTheme.colors.error else SplitTripTheme.colors.muted)
    Spacer(Modifier.height(Space.xs))
}

@Composable
internal fun FormErrorText(text: String) {
    Spacer(Modifier.height(Space.xs))
    Text(text, style = SplitTripTheme.type.body, color = SplitTripTheme.colors.error)
}

/** The hero input: `money` style, decimal keypad, a 2dp rule below (error colour when invalid), currency on the right. */
@Composable
private fun AmountField(
    form: ExpenseForm,
    error: Int?,
    autoFocus: Boolean,
    onChange: (String) -> Unit,
    onPickCurrency: () -> Unit,
    focus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val colors = SplitTripTheme.colors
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
            visualTransformation = rememberAmountTransformation(),
            modifier = modifier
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
    errorText?.let { FormErrorText(it) }
}

/** Typed numbers shown grouped and with the UI language's decimal mark ("24,50" in French); the form keeps what was typed. */
@Composable
private fun rememberAmountTransformation(): GroupedAmountTransformation {
    val locale = currentLocale()
    return remember(locale) { GroupedAmountTransformation(GroupedAmountTransformation.decimalFor(locale)) }
}

/** One row per person sharing: name · input (not for EQUAL) · live share in the expense currency. */
@Composable
private fun SplitRows(
    context: ExpenseContext,
    form: ExpenseForm,
    shared: List<String>,
    preview: Preview?,
    fields: FieldChain,
    onInputChange: (String, String) -> Unit,
) {
    val large = isLargeFont()
    val names = remember(context) { context.trip.participants.associate { it.id to it.name } }
    // Keyed by person: ticking someone in or out never moves one row's field state or focus to its neighbour.
    shared.forEach { id -> key(id) {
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
            val requester = fields.input(id)
            if (form.mode != SplitMode.EQUAL && requester != null) {
                val chained = modifier.focusRequester(requester).focusProperties {
                    previous = fields.before(id)
                    next = fields.after(id)
                }
                SplitInput(form.mode, name, form.inputText(id), { onInputChange(id, it) }, chained)
            }
        }
        // Name and live share are one TalkBack stop; the input (focusable on its own) stays a separate stop.
        Column(Modifier.semantics(mergeDescendants = true) {}) {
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
    } }
    if (shared.isNotEmpty() && preview == null) {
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
        visualTransformation = if (mode == SplitMode.SHARES) VisualTransformation.None else rememberAmountTransformation(),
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
    val spoken = if (remaining.mode == SplitMode.PERCENT) text else spokenMoney(magnitude, currency)
    val color = if (showError && remaining.value != 0L) colors.error else colors.ink
    Row(
        Modifier.fillMaxWidth().padding(top = Space.m).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionLabel(stringResource(if (over) R.string.split_over else R.string.split_remaining), color = color, modifier = Modifier.weight(1f))
        Text(text, style = SplitTripTheme.type.moneyRow.copy(fontFeatureSettings = TABULAR), color = color,
            modifier = Modifier.semantics { contentDescription = spoken })
    }
}

