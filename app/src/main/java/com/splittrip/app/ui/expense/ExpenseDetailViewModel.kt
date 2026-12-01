package com.splittrip.app.ui.expense

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.splittrip.app.R
import com.splittrip.app.data.ApiError
import com.splittrip.app.data.ApiResult
import com.splittrip.app.data.TripRepository
import com.splittrip.app.ui.common.canRetry
import com.splittrip.app.ui.common.messageRes
import com.splittrip.core.api.ExpenseDto
import com.splittrip.core.api.TripDetailDto
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ExpenseDetailContent {
    data object Loading : ExpenseDetailContent
    data class Error(@param:StringRes val message: Int, val retryable: Boolean = true) : ExpenseDetailContent

    /** [canChange]: SPEC 5, the creator of the expense or the trip owner may edit or delete it. */
    data class Loaded(val trip: TripDetailDto, val expense: ExpenseDto, val canChange: Boolean) : ExpenseDetailContent
}

data class ExpenseDetailUiState(
    val content: ExpenseDetailContent = ExpenseDetailContent.Loading,
    val deleting: Boolean = false,
    @param:StringRes val message: Int? = null,
    val deleted: Boolean = false,
)

/** SPEC 9 item 7: one expense with its shares and rate snapshot; delete after confirmation. */
class ExpenseDetailViewModel(
    private val trips: TripRepository,
    private val tripId: String,
    private val expenseId: String,
    private val myUserId: String,
) : ViewModel() {
    private val state = MutableStateFlow(ExpenseDetailUiState())
    val uiState: StateFlow<ExpenseDetailUiState> = state.asStateFlow()
    private var loading: Job? = null

    /** On resume (coming back from Edit) and on retry; a reload keeps the shown expense until the answer arrives. */
    fun refresh() {
        if (loading?.isActive == true || state.value.deleted) return
        if (state.value.content !is ExpenseDetailContent.Loaded) state.update { it.copy(content = ExpenseDetailContent.Loading) }
        loading = viewModelScope.launch {
            val (trip, expense) = coroutineScope {
                val trip = async { trips.api.trip(tripId) }
                val expense = async { trips.api.expense(tripId, expenseId) }
                trip.await() to expense.await()
            }
            state.update {
                when {
                    trip is ApiResult.Ok && expense is ApiResult.Ok -> {
                        val canChange = trip.value.ownerUserId == myUserId || expense.value.createdByUserId == myUserId
                        it.copy(content = ExpenseDetailContent.Loaded(trip.value, expense.value, canChange))
                    }
                    else -> {
                        val error = (trip as? ApiResult.Err ?: expense as ApiResult.Err).error
                        // A failed reload keeps what is shown unless the expense is gone.
                        if (it.content is ExpenseDetailContent.Loaded && error != ApiError.NotFound) {
                            it.copy(message = error.messageRes())
                        } else {
                            it.copy(content = ExpenseDetailContent.Error(error.messageRes(), error.canRetry()))
                        }
                    }
                }
            }
        }
    }

    fun delete() {
        if (state.value.deleting || state.value.deleted) return
        state.update { it.copy(deleting = true) }
        viewModelScope.launch {
            when (val result = trips.api.deleteExpense(tripId, expenseId)) {
                is ApiResult.Ok -> state.update { it.copy(deleting = false, deleted = true) }
                is ApiResult.Err -> state.update {
                    // Already deleted by someone else: the goal is reached.
                    if (result.error == ApiError.NotFound) {
                        it.copy(deleting = false, deleted = true)
                    } else {
                        it.copy(
                            deleting = false,
                            message = if (result.error == ApiError.Forbidden) R.string.error_expense_forbidden else result.error.messageRes(),
                        )
                    }
                }
            }
        }
    }

    fun messageShown() = state.update { it.copy(message = null) }
}
