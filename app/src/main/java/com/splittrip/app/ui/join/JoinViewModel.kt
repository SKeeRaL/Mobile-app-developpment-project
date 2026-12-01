package com.splittrip.app.ui.join

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.splittrip.app.R
import com.splittrip.app.data.ApiError
import com.splittrip.app.data.ApiResult
import com.splittrip.app.data.TripRepository
import com.splittrip.app.ui.common.messageRes
import com.splittrip.core.api.JoinPreviewDto
import com.splittrip.core.api.JoinPreviewRequest
import com.splittrip.core.api.JoinTripRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Who the user is in the trip they join: an existing unlinked person ("this is me") or a new person. */
sealed interface JoinChoice {
    data class Claim(val participantId: String) : JoinChoice
    data object New : JoinChoice
}

/**
 * Step 1: type the code, *Find trip* shows the trip ([preview]). Step 2: choose who you are, *Join trip*.
 * [joinedTripId] is set when the server accepted (or the user is already in the trip); the screen opens it.
 */
data class JoinUiState(
    val code: String = "",
    @param:StringRes val codeError: Int? = null,
    val preview: JoinPreviewDto? = null,
    val choice: JoinChoice? = null,
    val busy: Boolean = false,
    @param:StringRes val formError: Int? = null,
    val joinedTripId: String? = null,
)

/** SPEC 9 item 8 with the preview route of DECISIONS D-041. */
class JoinViewModel(private val trips: TripRepository) : ViewModel() {
    private val state = MutableStateFlow(JoinUiState())
    val uiState: StateFlow<JoinUiState> = state.asStateFlow()

    /** Editing the code goes back to step 1. */
    fun onCodeChange(value: String) =
        state.update { JoinUiState(code = value.uppercase().filter { !it.isWhitespace() }.take(MAX_CODE)) }

    fun onChoice(choice: JoinChoice) = state.update { it.copy(choice = choice, formError = null) }

    fun findTrip() {
        val current = state.value
        if (current.busy) return
        val code = current.code.trim()
        if (code.length != CODE_LENGTH) return state.update { it.copy(codeError = R.string.error_join_code_format) }
        state.update { it.copy(busy = true, codeError = null, formError = null) }
        viewModelScope.launch {
            when (val result = trips.api.joinPreview(JoinPreviewRequest(code))) {
                is ApiResult.Ok -> state.update {
                    val preview = result.value
                    // Already in: nothing to choose, the button opens the trip.
                    val choice = preview.myParticipantId?.let(JoinChoice::Claim)
                        ?: JoinChoice.New.takeIf { preview.participants.none { p -> !p.linked } }
                    it.copy(busy = false, preview = preview, choice = choice)
                }
                is ApiResult.Err -> state.update {
                    if (result.error == ApiError.NotFound) {
                        it.copy(busy = false, codeError = R.string.error_join_code_unknown)
                    } else {
                        it.copy(busy = false, formError = result.error.joinMessage())
                    }
                }
            }
        }
    }

    fun join() {
        val current = state.value
        val preview = current.preview ?: return findTrip()
        if (current.busy || current.joinedTripId != null) return
        if (preview.myParticipantId != null) return state.update { it.copy(joinedTripId = preview.tripId) }
        val choice = current.choice ?: return state.update { it.copy(formError = R.string.error_join_choose) }
        state.update { it.copy(busy = true, formError = null) }
        viewModelScope.launch {
            val claim = (choice as? JoinChoice.Claim)?.participantId
            when (val result = trips.api.join(JoinTripRequest(current.code.trim(), claim))) {
                is ApiResult.Ok -> state.update { it.copy(busy = false, joinedTripId = result.value.id) }
                is ApiResult.Err -> {
                    state.update { it.copy(busy = false, formError = result.error.joinMessage()) }
                    // Someone took that place meanwhile: show the current list.
                    if (result.error is ApiError.Conflict && result.error.code == "PARTICIPANT_LINKED") refreshPreview()
                }
            }
        }
    }

    private suspend fun refreshPreview() {
        val result = trips.api.joinPreview(JoinPreviewRequest(state.value.code.trim()))
        if (result is ApiResult.Ok) state.update { it.copy(preview = result.value, choice = null) }
    }

    private companion object {
        const val CODE_LENGTH = 8
        const val MAX_CODE = 8
    }
}

@StringRes
fun ApiError.joinMessage(): Int = when {
    this == ApiError.NotFound -> R.string.error_join_code_unknown
    this is ApiError.Conflict -> when (code) {
        "PARTICIPANT_LINKED" -> R.string.error_join_taken
        "ALREADY_MEMBER" -> R.string.error_join_already_member
        "TRIP_FULL" -> R.string.error_person_too_many
        else -> messageRes()
    }
    else -> messageRes()
}
