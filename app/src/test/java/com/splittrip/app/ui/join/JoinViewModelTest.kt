package com.splittrip.app.ui.join

import com.splittrip.app.R
import com.splittrip.app.data.ApiError
import com.splittrip.app.data.ApiResult
import com.splittrip.app.data.TripRepository
import com.splittrip.app.testing.FakeApi
import com.splittrip.app.testing.MainDispatcherRule
import com.splittrip.app.testing.P_ERWAN
import com.splittrip.app.testing.P_NOAH
import com.splittrip.app.testing.P_RIJUN
import com.splittrip.core.Currency
import com.splittrip.core.api.JoinPreviewDto
import com.splittrip.core.api.JoinPreviewParticipantDto
import com.splittrip.core.api.JoinPreviewRequest
import com.splittrip.core.api.JoinTripRequest
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class JoinViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val preview = JoinPreviewDto(
        "t1", "Jeju weekend", Currency.KRW, "2026-03-12", "2026-03-15",
        listOf(JoinPreviewParticipantDto(P_ERWAN, "Erwan", true), JoinPreviewParticipantDto(P_NOAH, "Noah", false),
            JoinPreviewParticipantDto(P_RIJUN, "리쥔이", false)),
    )
    private val api = FakeApi().apply { joinPreviewAnswer = ApiResult.Ok(preview) }
    private val vm = JoinViewModel(TripRepository(api))

    @Test
    fun `the code is normalised and must have 8 characters before asking the server`() {
        vm.onCodeChange(" k7qm 2xpa ")
        assertEquals("K7QM2XPA", vm.uiState.value.code)
        vm.onCodeChange("k7q")
        vm.findTrip()
        assertEquals(R.string.error_join_code_format, vm.uiState.value.codeError)
        assertTrue(api.calls.isEmpty())
    }

    @Test
    fun `find shows the trip, then joining claims the chosen person`() {
        vm.onCodeChange("k7qm2xpa")
        val gate = CompletableDeferred<Unit>().also { api.gate = it }
        vm.findTrip()
        assertTrue(vm.uiState.value.busy)
        gate.complete(Unit)
        assertEquals(preview, vm.uiState.value.preview)
        assertEquals(JoinPreviewRequest("K7QM2XPA"), api.bodies.single())
        assertNull(vm.uiState.value.choice)

        vm.join()
        assertEquals(R.string.error_join_choose, vm.uiState.value.formError)
        vm.onChoice(JoinChoice.Claim(P_NOAH))
        vm.join()
        assertEquals(JoinTripRequest("K7QM2XPA", P_NOAH), api.bodies.last())
        assertEquals("t-joined", vm.uiState.value.joinedTripId)
    }

    @Test
    fun `joining as a new person sends no claim`() {
        vm.onCodeChange("K7QM2XPA")
        vm.findTrip()
        vm.onChoice(JoinChoice.New)
        vm.join()
        assertEquals(JoinTripRequest("K7QM2XPA", null), api.bodies.last())
    }

    @Test
    fun `with nobody left to claim, new is preselected`() {
        api.joinPreviewAnswer = ApiResult.Ok(preview.copy(participants = preview.participants.map { it.copy(linked = true) }))
        vm.onCodeChange("K7QM2XPA")
        vm.findTrip()
        assertEquals(JoinChoice.New, vm.uiState.value.choice)
    }

    @Test
    fun `someone already in the trip just opens it`() {
        api.joinPreviewAnswer = ApiResult.Ok(preview.copy(myParticipantId = P_NOAH))
        vm.onCodeChange("K7QM2XPA")
        vm.findTrip()
        vm.join()
        assertEquals("t1", vm.uiState.value.joinedTripId)
        assertEquals(listOf("POST /trips/join/preview"), api.calls)
    }

    @Test
    fun `an unknown code is a field error and editing the code starts over`() {
        api.joinPreviewAnswer = ApiResult.Err(ApiError.NotFound)
        vm.onCodeChange("AAAAAAAA")
        vm.findTrip()
        assertEquals(R.string.error_join_code_unknown, vm.uiState.value.codeError)
        api.joinPreviewAnswer = ApiResult.Ok(preview)
        vm.onCodeChange("K7QM2XPA")
        assertNull(vm.uiState.value.codeError)
        vm.findTrip()
        vm.onCodeChange("K7QM2XPB")
        assertNull(vm.uiState.value.preview)
    }

    @Test
    fun `a place taken meanwhile explains it and reloads the list`() {
        vm.onCodeChange("K7QM2XPA")
        vm.findTrip()
        vm.onChoice(JoinChoice.Claim(P_RIJUN))
        api.writeError = ApiError.Conflict("PARTICIPANT_LINKED", "taken")
        api.joinPreviewAnswer = ApiResult.Ok(preview.copy(participants = preview.participants.map { it.copy(linked = it.id != P_NOAH) }))
        vm.join()
        assertEquals(R.string.error_join_taken, vm.uiState.value.formError)
        assertNull(vm.uiState.value.choice)
        assertEquals(1, vm.uiState.value.preview!!.participants.count { !it.linked })
    }

    @Test
    fun `join error codes map to messages`() {
        assertEquals(R.string.error_join_already_member, ApiError.Conflict("ALREADY_MEMBER", "").joinMessage())
        assertEquals(R.string.error_person_too_many, ApiError.Conflict("TRIP_FULL", "").joinMessage())
        assertEquals(R.string.error_rate_limited, ApiError.RateLimited.joinMessage())
    }
}
