package com.splittrip.app.ui.trips

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.splittrip.app.R
import com.splittrip.app.data.ApiError
import com.splittrip.app.data.ApiResult
import com.splittrip.app.data.TripRepository
import com.splittrip.app.ui.auth.AuthValidation
import com.splittrip.app.ui.common.messageRes
import com.splittrip.core.Currency
import com.splittrip.core.api.CreateTripRequest
import com.splittrip.core.api.UpdateTripRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

data class NewTripUiState(
    val name: String = "",
    val baseCurrency: Currency = Currency.KRW,
    val startDate: LocalDate? = null,
    val endDate: LocalDate? = null,
    /** The other people; the creator is always the first participant (server rule) and is not in this list. */
    val people: List<String> = emptyList(),
    val newPerson: String = "",
    @param:StringRes val nameError: Int? = null,
    @param:StringRes val dateError: Int? = null,
    @param:StringRes val personError: Int? = null,
    @param:StringRes val formError: Int? = null,
    val submitting: Boolean = false,
    /** Set once the server created (or saved) the trip; the screen navigates away. */
    val createdTripId: String? = null,
    /** Editing an existing trip: no people section (they are managed on the People tab), *Save changes*. */
    val editing: Boolean = false,
)

/** The trip being edited, as the trip screen showed it (passed through the navigation arguments). */
data class TripEdit(
    val tripId: String,
    val name: String,
    val baseCurrency: Currency,
    val startDate: LocalDate?,
    val endDate: LocalDate?,
)

/**
 * SPEC 9 item 4, create and edit (owner only; the server checks it too). Names follow the server rules of DECISIONS
 * D-030. After a successful save the form stays submitting until the screen has left (D-045), so a second tap during
 * the exit transition cannot create a second trip.
 */
class NewTripViewModel(
    private val trips: TripRepository,
    private val ownName: String,
    private val edit: TripEdit? = null,
) : ViewModel() {
    private val state = MutableStateFlow(
        edit?.let { NewTripUiState(name = it.name, baseCurrency = it.baseCurrency, startDate = it.startDate, endDate = it.endDate, editing = true) }
            ?: NewTripUiState(),
    )
    val uiState: StateFlow<NewTripUiState> = state.asStateFlow()

    fun onNameChange(value: String) = state.update { it.copy(name = value, nameError = null, formError = null) }

    fun onCurrencyChange(value: Currency) = state.update { it.copy(baseCurrency = value, formError = null) }

    fun onStartDateChange(value: LocalDate?) = state.update { it.copy(startDate = value, dateError = null, formError = null) }

    fun onEndDateChange(value: LocalDate?) = state.update { it.copy(endDate = value, dateError = null, formError = null) }

    fun clearDates() = state.update { it.copy(startDate = null, endDate = null, dateError = null) }

    fun onNewPersonChange(value: String) = state.update { it.copy(newPerson = value, personError = null, formError = null) }

    /** Adds the typed name; returns false (and sets [NewTripUiState.personError]) when it cannot be added. */
    fun addPerson(): Boolean {
        val current = state.value
        val name = current.newPerson.trim()
        if (name.isEmpty()) return true
        val error = personError(name, current.people)
        state.update {
            if (error != null) it.copy(personError = error) else it.copy(people = it.people + name, newPerson = "", personError = null)
        }
        return error == null
    }

    fun removePerson(index: Int) = state.update {
        if (index in it.people.indices) it.copy(people = it.people.filterIndexed { i, _ -> i != index }) else it
    }

    fun submit() {
        if (state.value.submitting || state.value.createdTripId != null || !addPerson()) return
        val current = state.value
        val nameError = tripNameError(current.name)
        val dateError = if (current.startDate != null && current.endDate != null && current.endDate.isBefore(current.startDate)) {
            R.string.error_end_before_start
        } else {
            null
        }
        if (nameError != null || dateError != null) {
            state.update { it.copy(nameError = nameError, dateError = dateError) }
            return
        }
        // A single date is stored as a one-day trip, so the server always gets either both dates or none.
        val start = current.startDate ?: current.endDate
        val end = current.endDate ?: current.startDate
        state.update { it.copy(submitting = true, formError = null) }
        viewModelScope.launch {
            val result = if (edit == null) {
                trips.createTrip(
                    CreateTripRequest(
                        name = current.name.trim(),
                        baseCurrency = current.baseCurrency,
                        startDate = start?.toString(),
                        endDate = end?.toString(),
                        participantNames = current.people,
                    ),
                )
            } else {
                trips.updateTrip(
                    edit.tripId,
                    UpdateTripRequest(
                        name = current.name.trim(),
                        // Only sent when changed: the server refuses any base currency once money is recorded.
                        baseCurrency = current.baseCurrency.takeIf { it != edit.baseCurrency },
                        startDate = start?.toString(),
                        endDate = end?.toString(),
                        clearDates = start == null && (edit.startDate != null || edit.endDate != null),
                    ),
                )
            }
            state.update { s ->
                when (result) {
                    is ApiResult.Ok -> s.copy(createdTripId = result.value.id)
                    is ApiResult.Err -> when (val error = result.error) {
                        is ApiError.Conflict if error.code == "BASE_CURRENCY_LOCKED" ->
                            s.copy(submitting = false, formError = R.string.error_base_currency_locked)
                        // The client already checks every rule, so these only catch server-side differences; the
                        // messages stay general rather than guessing which rule failed.
                        is ApiError.Validation -> s.copy(
                            submitting = false,
                            nameError = if ("name" in error.fields) R.string.error_trip_name else null,
                            dateError = if (error.fields.keys.any { it == "startDate" || it == "endDate" }) R.string.error_dates_invalid else null,
                            personError = if ("participantNames" in error.fields) R.string.error_people_invalid else null,
                            formError = if (error.fields.keys.none { it in KNOWN_FIELDS }) R.string.error_validation else null,
                        )
                        else -> s.copy(submitting = false, formError = error.messageRes())
                    }
                }
            }
        }
    }

    @StringRes
    private fun personError(name: String, people: List<String>): Int? = when {
        AuthValidation.displayName(name) != null -> R.string.error_name_invalid
        people.size >= MAX_OTHERS -> R.string.error_person_too_many
        (people + ownName.trim()).any { it.equals(name, ignoreCase = true) } -> R.string.error_person_duplicate
        else -> null
    }

    @StringRes
    private fun tripNameError(name: String): Int? = if (codePoints(name.trim()) in 1..NAME_MAX) null else R.string.error_trip_name

    private fun codePoints(value: String) = value.codePointCount(0, value.length)

    private companion object {
        const val NAME_MAX = 80
        const val MAX_OTHERS = 49
        val KNOWN_FIELDS = setOf("name", "startDate", "endDate", "participantNames")
    }
}
