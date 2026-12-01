package com.splittrip.app.ui.trips

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.splittrip.app.data.ApiResult
import com.splittrip.app.data.TripRepository
import com.splittrip.app.ui.common.messageRes
import com.splittrip.core.api.TripSummaryDto
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The four states every screen has (CLAUDE.md quality bar). */
sealed interface TripsContent {
    data object Loading : TripsContent
    data class Error(@param:StringRes val message: Int) : TripsContent
    data object Empty : TripsContent
    data class Loaded(val trips: List<TripSummaryDto>) : TripsContent
}

/**
 * [refreshing] is a reload over content already shown (pull to refresh, coming back to the list); a failed refresh keeps
 * the list and reports [refreshError] instead of replacing it with an error screen.
 */
data class TripsUiState(
    val content: TripsContent = TripsContent.Loading,
    val refreshing: Boolean = false,
    @param:StringRes val refreshError: Int? = null,
)

class TripsViewModel(private val trips: TripRepository) : ViewModel() {
    private val state = MutableStateFlow(TripsUiState())
    val uiState: StateFlow<TripsUiState> = state.asStateFlow()

    private var loading: Job? = null

    /** Loads or reloads the list. Called when the screen becomes visible and on pull to refresh / retry. */
    fun refresh() {
        if (loading?.isActive == true) return
        val hasContent = state.value.content.let { it is TripsContent.Loaded || it is TripsContent.Empty }
        state.update {
            if (hasContent) it.copy(refreshing = true, refreshError = null) else TripsUiState(TripsContent.Loading)
        }
        loading = viewModelScope.launch {
            val result = trips.trips()
            state.update {
                when (result) {
                    is ApiResult.Ok -> TripsUiState(
                        if (result.value.isEmpty()) TripsContent.Empty else TripsContent.Loaded(result.value),
                    )
                    is ApiResult.Err ->
                        if (hasContent) {
                            it.copy(refreshing = false, refreshError = result.error.messageRes())
                        } else {
                            TripsUiState(TripsContent.Error(result.error.messageRes()))
                        }
                }
            }
        }
    }

    fun refreshErrorShown() = state.update { it.copy(refreshError = null) }
}
