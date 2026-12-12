package com.splittrip.app.ui.expense

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.splittrip.app.R
import com.splittrip.app.ui.common.labelRes
import com.splittrip.app.ui.components.ConfirmDialog
import com.splittrip.app.ui.components.EmphasisRule
import com.splittrip.app.ui.components.ErrorState
import com.splittrip.app.ui.components.Hairline
import com.splittrip.app.ui.components.MoneyText
import com.splittrip.app.ui.components.ScreenHeader
import com.splittrip.app.ui.components.SecondaryButton
import com.splittrip.app.ui.components.SectionLabel
import com.splittrip.app.ui.components.SkeletonRows
import com.splittrip.app.ui.components.SplitTripSnackbarHost
import com.splittrip.app.ui.components.TextAction
import com.splittrip.app.ui.components.currentLocale
import com.splittrip.app.ui.components.spokenMoney
import com.splittrip.app.ui.format.AmountInput
import com.splittrip.app.ui.format.DateFormat
import com.splittrip.app.ui.format.MoneyFormat
import com.splittrip.app.ui.format.RateFormat
import com.splittrip.app.ui.format.fullDate
import com.splittrip.app.ui.theme.Size
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme
import com.splittrip.app.ui.theme.TABULAR
import com.splittrip.core.Currency
import com.splittrip.core.RateConverter
import com.splittrip.core.RateSource
import com.splittrip.core.SplitMode
import com.splittrip.core.api.ExpenseDto
import com.splittrip.core.api.ExpenseSplitDto
import com.splittrip.core.api.TripDetailDto

@Composable
fun ExpenseDetailRoute(viewModel: ExpenseDetailViewModel, onBack: () -> Unit, onEdit: () -> Unit, onDeleted: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    LaunchedEffect(state.deleted) { if (state.deleted) onDeleted() }
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(state.message) {
        state.message?.let {
            viewModel.messageShown()
            snackbar.showSnackbar(resources.getString(it))
        }
    }
    ExpenseDetailScreen(state, onBack, viewModel::refresh, onEdit, viewModel::delete, snackbar)
}

/** SPEC 9 item 7: everything about one expense, its shares and its rate snapshot; *Edit* and *Delete* when allowed. */
@Composable
fun ExpenseDetailScreen(
    state: ExpenseDetailUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    val colors = SplitTripTheme.colors
    val loaded = state.content as? ExpenseDetailContent.Loaded
    var confirming by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(colors.paper).safeDrawingPadding()) {
        ScreenHeader(
            title = loaded?.expense?.title,
            label = loaded?.let { stringResource(R.string.detail_label, stringResource(it.expense.category.labelRes())) },
            onBack = onBack,
            titleStyle = SplitTripTheme.type.headline,
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (val content = state.content) {
                ExpenseDetailContent.Loading -> SkeletonRows()
                is ExpenseDetailContent.Error -> ErrorState(
                    title = stringResource(R.string.detail_error_title),
                    message = stringResource(content.message),
                    retryLabel = stringResource(if (content.retryable) R.string.action_retry else R.string.action_go_back),
                    onRetry = if (content.retryable) onRetry else onBack,
                )
                is ExpenseDetailContent.Loaded -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    DetailBody(content.trip, content.expense)
                    if (content.canChange) {
                        TextAction(
                            stringResource(R.string.detail_delete),
                            { confirming = true },
                            Modifier.padding(horizontal = Space.gutter),
                            destructive = true,
                            enabled = !state.deleting,
                            alignToGutter = true,
                        )
                    } else {
                        Text(
                            stringResource(R.string.detail_read_only),
                            style = SplitTripTheme.type.body,
                            color = colors.muted,
                            modifier = Modifier.padding(horizontal = Space.gutter),
                        )
                    }
                    Spacer(Modifier.height(Space.xl))
                }
            }
            SplitTripSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
        if (loaded?.canChange == true) {
            EmphasisRule(Modifier.padding(horizontal = Space.gutter))
            Column(Modifier.padding(horizontal = Space.gutter, vertical = Space.m)) {
                SecondaryButton(stringResource(R.string.detail_edit), onEdit, enabled = !state.deleting)
            }
        }
    }
    if (confirming && loaded != null) {
        val locale = currentLocale()
        ConfirmDialog(
            title = stringResource(R.string.detail_delete_title),
            message = stringResource(
                R.string.detail_delete_body,
                loaded.expense.title,
                MoneyFormat.format(loaded.expense.amountMinor, loaded.expense.currency, locale = locale),
            ),
            spokenMessage = stringResource(
                R.string.detail_delete_body,
                loaded.expense.title,
                spokenMoney(loaded.expense.amountMinor, loaded.expense.currency),
            ),
            confirmLabel = stringResource(R.string.action_delete),
            dismissLabel = stringResource(R.string.action_cancel),
            destructive = true,
            onConfirm = {
                confirming = false
                onDelete()
            },
            onDismiss = { confirming = false },
        )
    }
}

@Composable
private fun DetailBody(trip: TripDetailDto, expense: ExpenseDto) {
    val colors = SplitTripTheme.colors
    val locale = currentLocale()
    val base = trip.baseCurrency
    val names = trip.participants.associate { it.id to it.name }
    val converted = expense.currency != base
    Column(Modifier.padding(horizontal = Space.gutter)) {
        MoneyText(expense.amountMinor, expense.currency, style = SplitTripTheme.type.money, textAlign = TextAlign.Start, fitWidth = true)
        if (converted) {
            val spoken = stringResource(R.string.detail_base_amount, spokenMoney(expense.baseAmountMinor, base))
            Text(
                stringResource(R.string.detail_base_amount, MoneyFormat.format(expense.baseAmountMinor, base, locale = locale)),
                style = SplitTripTheme.type.body.copy(fontFeatureSettings = TABULAR),
                color = colors.muted,
                modifier = Modifier.semantics { contentDescription = spoken },
            )
        }
        Spacer(Modifier.height(Space.xl))
        Fact(stringResource(R.string.field_paid_by), names[expense.paidByParticipantId].orEmpty())
        val date = DateFormat.parse(expense.spentOn)?.let { fullDate(it) } ?: expense.spentOn
        Fact(stringResource(R.string.field_spent_on), date)
        Fact(stringResource(R.string.detail_split), stringResource(expense.mode.labelRes()))
        if (expense.rateSource != RateSource.NONE) {
            val rate = RateConverter.parseRate(expense.rate)?.let { RateFormat.format(it, locale) } ?: expense.rate
            Fact(
                stringResource(R.string.detail_rate),
                stringResource(R.string.rate_line, expense.currency.name, rate, base.name) + "\n" +
                    stringResource(R.string.detail_rate_kept, stringResource(expense.rateSource.kindRes())),
            )
        }

        Spacer(Modifier.height(Space.xl))
        SectionLabel(stringResource(R.string.detail_shares), color = colors.ink)
        Spacer(Modifier.height(Space.s))
        EmphasisRule()
        expense.splits.sortedBy { split -> trip.participants.indexOfFirst { it.id == split.participantId } }.forEach { split ->
            ShareRow(names[split.participantId].orEmpty(), split, expense, base, converted)
        }

        expense.note?.let { note ->
            Spacer(Modifier.height(Space.xl))
            SectionLabel(stringResource(R.string.detail_note))
            Spacer(Modifier.height(Space.xs))
            Text(note, style = SplitTripTheme.type.body, color = colors.ink)
        }
        Spacer(Modifier.height(Space.xl))
    }
}

/** `label` caption over its value, hairline below (the same grammar as ListRow, without a tap). */
@Composable
private fun Fact(label: String, value: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = Space.s).semantics(mergeDescendants = true) { }) {
        SectionLabel(label)
        Spacer(Modifier.height(Space.xs))
        Text(value, style = SplitTripTheme.type.bodyStrong, color = SplitTripTheme.colors.ink)
    }
    Hairline()
}

@Composable
private fun ShareRow(name: String, split: ExpenseSplitDto, expense: ExpenseDto, base: Currency, converted: Boolean) {
    val colors = SplitTripTheme.colors
    val locale = currentLocale()
    val input = when (expense.mode) {
        SplitMode.PERCENT -> split.value?.let { stringResource(R.string.percent_text, AmountInput.displayBasisPoints(it, locale)) }
        SplitMode.SHARES -> split.value?.let { pluralStringResource(R.plurals.detail_input_shares, it.toInt(), it.toInt()) }
        else -> null
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = Size.touch + Space.s).padding(vertical = Space.s).semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = Space.l)) {
            Text(name, style = SplitTripTheme.type.bodyStrong, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            input?.let { Text(it, style = SplitTripTheme.type.body, color = colors.muted) }
        }
        Column(horizontalAlignment = Alignment.End) {
            MoneyText(split.shareMinor, expense.currency)
            if (converted) MoneyText(split.baseShareMinor, base, style = SplitTripTheme.type.body, color = colors.muted)
        }
    }
    Hairline()
}

fun SplitMode.labelRes(): Int = when (this) {
    SplitMode.EQUAL -> R.string.mode_equal
    SplitMode.EXACT -> R.string.mode_exact
    SplitMode.PERCENT -> R.string.mode_percent
    SplitMode.SHARES -> R.string.mode_shares
}

private fun RateSource.kindRes(): Int = when (this) {
    RateSource.LIVE, RateSource.NONE -> R.string.rate_kind_live
    RateSource.CACHE -> R.string.rate_kind_cache
    RateSource.FALLBACK -> R.string.rate_kind_fallback
    RateSource.MANUAL -> R.string.rate_kind_manual
}
