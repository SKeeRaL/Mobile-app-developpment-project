package com.splittrip.app.ui.expense

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.splittrip.app.R
import com.splittrip.app.data.ApiError
import com.splittrip.app.data.ApiResult
import com.splittrip.app.data.LastUsedCurrencies
import com.splittrip.app.data.TripRepository
import com.splittrip.app.ui.common.canRetry
import com.splittrip.app.ui.common.messageRes
import com.splittrip.core.Category
import com.splittrip.core.Currency
import com.splittrip.core.Money
import com.splittrip.core.SplitMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

sealed interface ExpenseFormContent {
    data object Loading : ExpenseFormContent
    data class Error(@param:StringRes val message: Int, val retryable: Boolean = true) : ExpenseFormContent
    data class Ready(val context: ExpenseContext, val form: ExpenseForm) : ExpenseFormContent
}

/**
 * [errors] are shown only after a first save attempt ([showErrors]), so that the form does not shout while it is being
 * filled; once shown they follow every change. [savedId] is set when the server accepted the expense.
 */
data class ExpenseFormUiState(
    val content: ExpenseFormContent = ExpenseFormContent.Loading,
    val errors: FormErrors = FormErrors(),
    val showErrors: Boolean = false,
    val submitting: Boolean = false,
    @param:StringRes val formError: Int? = null,
    val savedId: String? = null,
) {
    val isEdit: Boolean get() = (content as? ExpenseFormContent.Ready)?.context?.original != null
}

/** SPEC 9 item 6: add ([expenseId] null) or edit an expense, with the live split preview of `:core`. */
class ExpenseFormViewModel(
    private val trips: TripRepository,
    private val tripId: String,
    private val expenseId: String?,
    private val myUserId: String,
    private val today: LocalDate,
    private val lastUsed: LastUsedCurrencies,
) : ViewModel() {
    private val state = MutableStateFlow(ExpenseFormUiState())
    val uiState: StateFlow<ExpenseFormUiState> = state.asStateFlow()
    private var loading: Job? = null

    init {
        load()
    }

    /** Trip, today's rates and (edit) the expense, in parallel. Rates that fail to load only hide the converted preview. */
    fun load() {
        if (loading?.isActive == true || state.value.content is ExpenseFormContent.Ready) return
        state.update { it.copy(content = ExpenseFormContent.Loading) }
        loading = viewModelScope.launch {
            val (trip, expense) = coroutineScope {
                val trip = async { trips.api.trip(tripId) }
                val expense = async { expenseId?.let { trips.api.expense(tripId, it) } }
                trip.await() to expense.await()
            }
            val failure = (trip as? ApiResult.Err) ?: (expense as? ApiResult.Err)
            if (failure != null) {
                state.update { it.copy(content = ExpenseFormContent.Error(failure.error.messageRes(), failure.error.canRetry())) }
                return@launch
            }
            val detail = (trip as ApiResult.Ok).value
            val original = (expense as? ApiResult.Ok)?.value
            val rates = (trips.api.rates(detail.baseCurrency) as? ApiResult.Ok)?.value
            val context = ExpenseContext(detail, rates, original)
            val form = original?.let(ExpenseForm::of) ?: ExpenseForm.new(
                context,
                myParticipantId = detail.participants.firstOrNull { it.userId == myUserId }?.id,
                currency = lastUsed[tripId] ?: detail.baseCurrency,
                today = today,
            )
            state.update { it.copy(content = ExpenseFormContent.Ready(context, form)) }
        }
    }

    private fun edit(change: (ExpenseForm) -> ExpenseForm) = state.update { current ->
        val ready = current.content as? ExpenseFormContent.Ready ?: return@update current
        val form = change(ready.form)
        current.copy(
            content = ready.copy(form = form),
            errors = if (current.showErrors) form.validate(ready.context) else current.errors,
            formError = null,
        )
    }

    fun onAmountChange(value: String) = edit { it.copy(amount = value) }
    fun onCurrencyChange(value: Currency) = edit { it.copy(currency = value, rateOverride = null) }
    fun onTitleChange(value: String) = edit { it.copy(title = value) }
    fun onCategoryChange(value: Category) = edit { it.copy(category = value) }
    fun onDateChange(value: LocalDate) = edit { it.copy(spentOn = value) }
    fun onPayerChange(participantId: String) = edit { it.copy(payerId = participantId) }
    fun onNoteChange(value: String) = edit { it.copy(note = value) }

    /** `null` goes back to the automatic rate. */
    fun onRateOverride(value: String?) = edit { it.copy(rateOverride = value?.trim()?.ifEmpty { null }) }

    fun onToggleShared(participantId: String) = edit {
        it.copy(sharedIds = if (participantId in it.sharedIds) it.sharedIds - participantId else it.sharedIds + participantId)
    }

    /**
     * A mode switch pre-fills the people who have no value yet: 1 share each, or an even split of 100 % / of the amount
     * (largest remainder, so the pre-filled values already add up).
     */
    fun onModeChange(mode: SplitMode) = edit { form ->
        val ready = state.value.content as ExpenseFormContent.Ready
        val shared = form.copy(mode = mode).shared(ready.context)
        val existing = form.inputs[mode].orEmpty()
        val missing = shared.filter { existing[it].isNullOrBlank() }
        val filled = if (missing.isEmpty() || mode == SplitMode.EQUAL) {
            existing
        } else {
            existing + prefill(mode, form, missing, shared.size == missing.size)
        }
        form.copy(mode = mode, inputs = if (mode == SplitMode.EQUAL) form.inputs else form.inputs + (mode to filled))
    }

    private fun prefill(mode: SplitMode, form: ExpenseForm, missing: List<String>, all: Boolean): Map<String, String> {
        val even = { total: Long -> Money.distribute(total, missing.associateWith { 1L }) }
        return when (mode) {
            SplitMode.SHARES -> missing.associateWith { "1" }
            // Only an untouched mode is split evenly; otherwise new people start empty and the remaining shows the gap.
            SplitMode.PERCENT -> if (all) even(Money.FULL_BASIS_POINTS).mapValues { ExpenseForm.formatInput(mode, it.value, form.currency) } else emptyMap()
            SplitMode.EXACT -> {
                val amount = form.amountMinor()?.takeIf { Money.isValidAmount(it) }
                if (all && amount != null) even(amount).mapValues { ExpenseForm.formatInput(mode, it.value, form.currency) } else emptyMap()
            }
            SplitMode.EQUAL -> emptyMap()
        }
    }

    fun onInputChange(participantId: String, value: String) = edit { form ->
        val current = form.inputs[form.mode].orEmpty()
        form.copy(inputs = form.inputs + (form.mode to current + (participantId to value)))
    }

    fun save() {
        val current = state.value
        val ready = current.content as? ExpenseFormContent.Ready ?: return
        // Saved already: the screen is leaving; a tap during the exit transition must not post a second copy.
        if (current.submitting || current.savedId != null) return
        val errors = ready.form.validate(ready.context)
        state.update { it.copy(showErrors = true, errors = errors, formError = null) }
        if (!errors.isEmpty) return
        state.update { it.copy(submitting = true) }
        viewModelScope.launch {
            val request = ready.form.toRequest(ready.context)
            val original = ready.context.original
            val result = if (original == null) {
                trips.api.createExpense(tripId, request)
            } else {
                trips.api.updateExpense(tripId, original.id, request)
            }
            when (result) {
                is ApiResult.Ok -> {
                    lastUsed[tripId] = request.currency
                    // `submitting` stays true: the button keeps its spinner until the screen is gone.
                    state.update { it.copy(savedId = result.value.id) }
                }
                is ApiResult.Err -> state.update { it.copy(submitting = false).withServerError(result.error, creating = original == null) }
            }
        }
    }

    private fun ExpenseFormUiState.withServerError(error: ApiError, creating: Boolean): ExpenseFormUiState = when {
        // No answer: a new expense may have been saved with its answer lost, and saving again would add it twice
        // (a repeated edit is harmless: PUT replaces).
        creating && (error == ApiError.Network || error == ApiError.Server) -> copy(formError = R.string.error_expense_unconfirmed)
        error is ApiError.Validation && error.fields.isNotEmpty() -> copy(
            errors = FormErrors(
                amount = R.string.error_amount_range.takeIf { "amountMinor" in error.fields },
                title = R.string.error_expense_title.takeIf { "title" in error.fields },
                payer = R.string.error_payer_required.takeIf { "paidByParticipantId" in error.fields },
                split = R.string.error_split_input.takeIf { "splits" in error.fields },
                rate = R.string.error_rate_invalid.takeIf { "rateOverride" in error.fields },
                note = R.string.error_note_long.takeIf { "note" in error.fields },
            ),
            formError = R.string.error_validation,
        )
        error is ApiError.Conflict -> copy(
            formError = when (error.code) {
                "EXPENSE_CHANGED" -> R.string.error_expense_changed
                "TRIP_CHANGED" -> R.string.error_trip_changed
                "TOO_MANY_EXPENSES" -> R.string.error_too_many_expenses
                else -> error.messageRes()
            },
        )
        error == ApiError.Forbidden -> copy(formError = R.string.error_expense_forbidden)
        else -> copy(formError = error.messageRes())
    }
}
