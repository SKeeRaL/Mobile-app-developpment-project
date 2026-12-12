package com.splittrip.app.ui.trip

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.splittrip.app.R
import com.splittrip.app.data.ApiError
import com.splittrip.app.data.ApiResult
import com.splittrip.app.data.TripRepository
import com.splittrip.app.data.TripSnapshot
import com.splittrip.app.ui.common.canRetry
import com.splittrip.app.ui.common.messageRes
import com.splittrip.core.Category
import com.splittrip.core.TextRules
import com.splittrip.core.api.ParticipantRequest
import com.splittrip.core.api.PaymentRequest
import com.splittrip.core.api.TransferDto
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class TripTab { EXPENSES, BALANCES, SETTLE, PEOPLE }

sealed interface TripContent {
    data object Loading : TripContent
    data class Error(@param:StringRes val message: Int, val retryable: Boolean = true) : TripContent
    data class Loaded(val data: TripView) : TripContent
}

/** A [TripSnapshot] seen by one user: which participant is them and whether they own the trip. */
data class TripView(val snapshot: TripSnapshot, val myUserId: String) {
    val trip get() = snapshot.trip
    val isOwner: Boolean get() = snapshot.trip.ownerUserId == myUserId
    val myParticipantId: String? = snapshot.trip.participants.firstOrNull { it.userId == myUserId }?.id
    private val names: Map<String, String> = snapshot.trip.participants.associate { it.id to it.name } +
        snapshot.balances.balances.associate { it.participantId to it.name }

    fun nameOf(participantId: String): String = names[participantId].orEmpty()

    /** SPEC 5: the creator of an item or the trip owner may change it. */
    fun canChange(createdByUserId: String): Boolean = isOwner || createdByUserId == myUserId
}

/**
 * [refreshing] reloads over content already shown; [busy] is a write in flight (buttons disabled, no second tap).
 * [message] is a one-off snackbar text; [personError] belongs to the add/rename person field.
 */
data class TripUiState(
    val content: TripContent = TripContent.Loading,
    val tab: TripTab = TripTab.EXPENSES,
    val categoryFilter: Category? = null,
    val refreshing: Boolean = false,
    val busy: Boolean = false,
    @param:StringRes val message: Int? = null,
    @param:StringRes val personError: Int? = null,
    /** Bumped after each successful add/rename, so the screen can clear and close its person form. */
    val personSaved: Int = 0,
    /**
     * A write succeeded but the reload after it failed: what is shown is out of date (the plan still lists a transfer
     * that was just paid), so writes stay disabled until a reload succeeds.
     */
    val stale: Boolean = false,
    /** The owner deleted the trip; the screen goes back to the list. */
    val deleted: Boolean = false,
) {
    /** Writes are refused while one runs or while the content is out of date. */
    val locked: Boolean get() = busy || stale
}

class TripViewModel(
    private val trips: TripRepository,
    private val tripId: String,
    private val myUserId: String,
) : ViewModel() {
    private val state = MutableStateFlow(TripUiState())
    val uiState: StateFlow<TripUiState> = state.asStateFlow()

    private var loading: Job? = null

    /** Loads or reloads everything; on resume, pull to refresh, retry and after every successful write. */
    fun refresh() {
        if (loading?.isActive == true) return
        loading = viewModelScope.launch { load(showRefreshing = true) }
    }

    /** @return true when fresh content is on screen. */
    private suspend fun load(showRefreshing: Boolean): Boolean {
        val hasContent = state.value.content is TripContent.Loaded
        state.update {
            when {
                !hasContent -> it.copy(content = TripContent.Loading)
                showRefreshing -> it.copy(refreshing = true)
                else -> it
            }
        }
        val result = trips.snapshot(tripId)
        state.update {
            when (result) {
                is ApiResult.Ok ->
                    it.copy(content = TripContent.Loaded(TripView(result.value, myUserId)), refreshing = false, stale = false)
                // Gone (deleted, or this user was removed): no stale copy stays on screen.
                is ApiResult.Err -> if (hasContent && result.error != ApiError.NotFound) {
                    it.copy(refreshing = false, message = result.error.messageRes())
                } else {
                    it.copy(content = TripContent.Error(result.error.messageRes(), result.error.canRetry()), refreshing = false)
                }
            }
        }
        return result is ApiResult.Ok
    }

    fun selectTab(tab: TripTab) = state.update { it.copy(tab = tab) }

    fun filterCategory(category: Category?) = state.update { it.copy(categoryFilter = category) }

    fun messageShown() = state.update { it.copy(message = null) }

    fun clearPersonError() = state.update { it.copy(personError = null) }

    fun markPaid(transfer: TransferDto) = write(R.string.payment_recorded) {
        trips.api.createPayment(tripId, PaymentRequest(transfer.fromParticipantId, transfer.toParticipantId, transfer.amountMinor))
    }

    fun deletePayment(paymentId: String) = write(R.string.payment_deleted) { trips.api.deletePayment(tripId, paymentId) }

    fun addPerson(name: String) {
        val trimmed = name.trim()
        val error = personNameError(trimmed)
        if (error != null) return state.update { it.copy(personError = error) }
        write(R.string.person_added, personForm = true) { trips.api.addParticipant(tripId, ParticipantRequest(trimmed)) }
    }

    fun renamePerson(participantId: String, name: String) {
        val trimmed = name.trim()
        val error = personNameError(trimmed, except = participantId)
        if (error != null) return state.update { it.copy(personError = error) }
        write(R.string.person_renamed, personForm = true) {
            trips.api.renameParticipant(tripId, participantId, ParticipantRequest(trimmed))
        }
    }

    fun removePerson(participantId: String) =
        write(R.string.person_removed) { trips.api.removeParticipant(tripId, participantId) }

    fun rotateInviteCode() = write(R.string.invite_code_rotated) { trips.api.rotateInviteCode(tripId) }

    /** Same rules as the server (DECISIONS D-030): 1–80 characters, unique in the trip ignoring case. */
    @StringRes
    private fun personNameError(name: String, except: String? = null): Int? {
        if (!TextRules.isName(name)) return R.string.error_name_invalid
        val people = (state.value.content as? TripContent.Loaded)?.data?.trip?.participants.orEmpty()
        val taken = people.any { it.id != except && it.name.trim().equals(name, ignoreCase = true) }
        return if (taken) R.string.error_person_duplicate else null
    }

    private fun write(@StringRes success: Int, personForm: Boolean = false, call: suspend () -> ApiResult<*>) {
        if (state.value.locked) return
        state.update { it.copy(busy = true, personError = null) }
        viewModelScope.launch {
            val result = call()
            loading?.join()
            when (result) {
                is ApiResult.Ok -> {
                    state.update {
                        it.copy(message = success, personSaved = if (personForm) it.personSaved + 1 else it.personSaved)
                    }
                    // Stay busy until the new plan is on screen: a second tap on an old transfer would pay twice. If the
                    // reload fails, the old plan stays visible but locked until a refresh succeeds.
                    if (!load(showRefreshing = false)) state.update { it.copy(stale = true, message = R.string.saved_not_refreshed) }
                }
                is ApiResult.Err -> {
                    val error = result.error
                    // Something changed under us (removed person, deleted payment): show the current state. After a
                    // network or server error the write may have gone through with its answer lost: reload before
                    // anything can be tapped again, and keep writes locked if that fails, so a payment is not recorded twice.
                    val unknownOutcome = error == ApiError.Network || error == ApiError.Server
                    val message = if (unknownOutcome) R.string.error_write_unconfirmed else error.tripMessage()
                    state.update {
                        if (personForm && error.isPersonFieldError()) it.copy(personError = message) else it.copy(message = message)
                    }
                    if (error is ApiError.Conflict || error == ApiError.NotFound || unknownOutcome) {
                        if (!load(showRefreshing = false) && unknownOutcome) state.update { it.copy(stale = true) }
                    }
                }
            }
            state.update { it.copy(busy = false) }
        }
    }

    /** Owner only (the server checks it too). On success the screen leaves; it stays busy until then. */
    fun deleteTrip() {
        if (state.value.locked) return
        state.update { it.copy(busy = true) }
        viewModelScope.launch {
            when (val result = trips.api.deleteTrip(tripId)) {
                is ApiResult.Ok -> state.update { it.copy(deleted = true) }
                is ApiResult.Err -> state.update { it.copy(busy = false, message = result.error.messageRes()) }
            }
        }
    }

    private fun ApiError.isPersonFieldError() =
        this is ApiError.Validation || (this is ApiError.Conflict && code == "NAME_TAKEN")

}

/** Messages for the 409 codes of trip-screen writes (docs/API.md); anything else gets the generic wording. */
@StringRes
fun ApiError.tripMessage(): Int = when {
    this is ApiError.Conflict -> when (code) {
        "NAME_TAKEN" -> R.string.error_person_duplicate
        "TRIP_FULL" -> R.string.error_person_too_many
        "PARTICIPANT_IN_USE" -> R.string.error_person_in_use
        "PARTICIPANT_IS_OWNER" -> R.string.error_person_is_owner
        "TOO_MANY_PAYMENTS" -> R.string.error_too_many_payments
        else -> messageRes()
    }
    this is ApiError.Validation -> R.string.error_name_invalid.takeIf { fields.containsKey("name") } ?: messageRes()
    else -> messageRes()
}
