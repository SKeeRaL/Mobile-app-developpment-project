package com.splittrip.app.ui.trip

import com.splittrip.app.R
import com.splittrip.app.data.ApiError
import com.splittrip.app.data.ApiResult
import com.splittrip.app.data.TripRepository
import com.splittrip.app.testing.FakeApi
import com.splittrip.app.testing.JEJU
import com.splittrip.app.testing.MainDispatcherRule
import com.splittrip.app.testing.ERWAN
import com.splittrip.app.testing.NOAH_USER
import com.splittrip.app.testing.P_ERWAN
import com.splittrip.app.testing.P_NOAH
import com.splittrip.app.testing.P_RIJUN
import com.splittrip.core.Category
import com.splittrip.core.api.CategoryTotalDto
import com.splittrip.core.api.ParticipantRequest
import com.splittrip.core.api.PaymentRequest
import com.splittrip.core.api.TransferDto
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TripViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val api = FakeApi().apply { jeju() }
    private val vm = TripViewModel(TripRepository(api), "t1", ERWAN.id)

    private fun loaded(): TripView = (vm.uiState.value.content as TripContent.Loaded).data

    @Test
    fun `first load goes loading then loaded with my participant and ownership`() {
        val gate = CompletableDeferred<Unit>().also { api.gate = it }
        vm.refresh()
        assertEquals(TripContent.Loading, vm.uiState.value.content)
        gate.complete(Unit)
        val data = loaded()
        assertEquals("Jeju weekend", data.trip.name)
        assertEquals(P_ERWAN, data.myParticipantId)
        assertTrue(data.isOwner)
        assertEquals("리쥔이", data.nameOf(P_RIJUN))
        assertEquals(3, data.snapshot.expenses.size)
    }

    @Test
    fun `a member who is not the owner can change only what they created`() {
        val noahView = TripViewModel(TripRepository(api), "t1", NOAH_USER)
        noahView.refresh()
        val data = (noahView.uiState.value.content as TripContent.Loaded).data
        assertFalse(data.isOwner)
        assertEquals(P_NOAH, data.myParticipantId)
        assertTrue(data.canChange(NOAH_USER))
        assertFalse(data.canChange(ERWAN.id))
    }

    @Test
    fun `any failing read is an error state, and retry loads`() {
        api.settlementAnswer = ApiResult.Err(ApiError.Network)
        vm.refresh()
        assertEquals(TripContent.Error(R.string.error_network), vm.uiState.value.content)
        api.jeju()
        vm.refresh()
        assertTrue(vm.uiState.value.content is TripContent.Loaded)
    }

    @Test
    fun `a failed refresh keeps the content and reports a message`() {
        vm.refresh()
        api.expensesAnswer = ApiResult.Err(ApiError.Server)
        vm.refresh()
        assertTrue(vm.uiState.value.content is TripContent.Loaded)
        assertEquals(R.string.error_server, vm.uiState.value.message)
        assertFalse(vm.uiState.value.refreshing)
        vm.messageShown()
        assertNull(vm.uiState.value.message)
    }

    @Test
    fun `a trip that disappeared replaces the content with not found, without a retry`() {
        vm.refresh()
        api.tripAnswer = ApiResult.Err(ApiError.NotFound)
        vm.refresh()
        assertEquals(TripContent.Error(R.string.error_not_found, retryable = false), vm.uiState.value.content)
    }

    @Test
    fun `tabs and the category filter are plain state`() {
        vm.selectTab(TripTab.SETTLE)
        vm.filterCategory(Category.FOOD)
        assertEquals(TripTab.SETTLE, vm.uiState.value.tab)
        assertEquals(Category.FOOD, vm.uiState.value.categoryFilter)
        vm.filterCategory(null)
        assertNull(vm.uiState.value.categoryFilter)
    }

    @Test
    fun `mark as paid records the transfer, reloads and confirms`() {
        vm.refresh()
        val before = api.snapshotCalls
        vm.markPaid(TransferDto(P_ERWAN, P_RIJUN, 40_000))
        assertEquals(listOf("POST /trips/t1/payments"), api.calls)
        assertEquals(PaymentRequest(P_ERWAN, P_RIJUN, 40_000), api.bodies.single())
        assertEquals(before + 1, api.snapshotCalls)
        assertEquals(R.string.payment_recorded, vm.uiState.value.message)
        assertFalse(vm.uiState.value.busy)
    }

    @Test
    fun `a write in flight blocks a second one and keeps busy until the reload is done`() {
        vm.refresh()
        val gate = CompletableDeferred<Unit>().also { api.gate = it }
        vm.markPaid(TransferDto(P_ERWAN, P_RIJUN, 40_000))
        assertTrue(vm.uiState.value.busy)
        vm.markPaid(TransferDto(P_ERWAN, P_RIJUN, 40_000))
        assertEquals(1, api.calls.size)
        gate.complete(Unit)
        assertFalse(vm.uiState.value.busy)
    }

    @Test
    fun `a payment saved but not reloaded locks every write until a refresh succeeds`() {
        vm.refresh()
        api.expensesAnswer = ApiResult.Err(ApiError.Network)
        vm.markPaid(TransferDto(P_ERWAN, P_RIJUN, 40_000))
        assertTrue(vm.uiState.value.stale)
        assertTrue(vm.uiState.value.locked)
        assertFalse(vm.uiState.value.busy)
        assertEquals(R.string.saved_not_refreshed, vm.uiState.value.message)

        // The stale plan still shows the paid transfer: a second tap must not pay twice.
        vm.markPaid(TransferDto(P_ERWAN, P_RIJUN, 40_000))
        vm.addPerson("Camille")
        assertEquals(1, api.calls.size)

        api.jeju()
        vm.refresh()
        assertFalse(vm.uiState.value.locked)
    }

    @Test
    fun `a write without an answer reloads, so a payment that went through is not offered again`() {
        vm.refresh()
        val before = api.snapshotCalls
        api.writeError = ApiError.Network
        vm.markPaid(TransferDto(P_ERWAN, P_RIJUN, 40_000))
        assertEquals(before + 1, api.snapshotCalls)
        assertEquals(R.string.error_write_unconfirmed, vm.uiState.value.message)
        assertFalse(vm.uiState.value.locked)
    }

    @Test
    fun `a write without an answer whose reload also fails locks writes until a refresh succeeds`() {
        vm.refresh()
        api.writeError = ApiError.Server
        api.expensesAnswer = ApiResult.Err(ApiError.Network)
        vm.markPaid(TransferDto(P_ERWAN, P_RIJUN, 40_000))
        assertTrue(vm.uiState.value.stale)
        vm.markPaid(TransferDto(P_ERWAN, P_RIJUN, 40_000))
        assertEquals(1, api.calls.size)
        api.jeju()
        vm.refresh()
        assertFalse(vm.uiState.value.locked)
    }

    @Test
    fun `deleting the trip calls the route and stays busy until the screen leaves`() {
        vm.refresh()
        vm.deleteTrip()
        assertEquals(listOf("DELETE /trips/t1"), api.calls)
        assertTrue(vm.uiState.value.deleted)
        assertTrue(vm.uiState.value.busy)
        vm.deleteTrip()
        assertEquals(1, api.calls.size)
    }

    @Test
    fun `a refused trip deletion explains why and keeps the trip`() {
        vm.refresh()
        api.writeError = ApiError.Forbidden
        vm.deleteTrip()
        assertFalse(vm.uiState.value.deleted)
        assertFalse(vm.uiState.value.busy)
        assertEquals(R.string.error_forbidden, vm.uiState.value.message)
    }

    @Test
    fun `delete payment and rotate invite code call their routes`() {
        vm.refresh()
        vm.deletePayment("pay1")
        vm.rotateInviteCode()
        assertEquals(listOf("DELETE /trips/t1/payments/pay1", "POST /trips/t1/invite-code"), api.calls)
        assertEquals(R.string.invite_code_rotated, vm.uiState.value.message)
    }

    @Test
    fun `adding a person checks the name like the server before calling it`() {
        vm.refresh()
        vm.addPerson("  noah ")
        assertEquals(R.string.error_person_duplicate, vm.uiState.value.personError)
        vm.addPerson("   ")
        assertEquals(R.string.error_name_invalid, vm.uiState.value.personError)
        vm.addPerson("x".repeat(81))
        assertEquals(R.string.error_name_invalid, vm.uiState.value.personError)
        assertTrue(api.calls.isEmpty())

        vm.addPerson(" Camille ")
        assertEquals(ParticipantRequest("Camille"), api.bodies.single())
        assertNull(vm.uiState.value.personError)
        assertEquals(1, vm.uiState.value.personSaved)
        assertEquals(R.string.person_added, vm.uiState.value.message)
    }

    @Test
    fun `renaming a person to their own name in another case is allowed`() {
        vm.refresh()
        vm.renamePerson(P_NOAH, "NOAH")
        assertEquals(listOf("PATCH /trips/t1/participants/$P_NOAH"), api.calls)
        assertEquals(1, vm.uiState.value.personSaved)
    }

    @Test
    fun `a name taken on the server goes to the person field, not the snackbar`() {
        vm.refresh()
        api.writeError = ApiError.Conflict("NAME_TAKEN", "taken")
        vm.addPerson("Camille")
        assertEquals(R.string.error_person_duplicate, vm.uiState.value.personError)
        assertNull(vm.uiState.value.message)
        assertEquals(0, vm.uiState.value.personSaved)
    }

    @Test
    fun `removing someone in use explains why and reloads`() {
        vm.refresh()
        val before = api.snapshotCalls
        api.writeError = ApiError.Conflict("PARTICIPANT_IN_USE", "in use")
        vm.removePerson(P_NOAH)
        assertEquals(R.string.error_person_in_use, vm.uiState.value.message)
        assertEquals(before + 1, api.snapshotCalls)
        assertEquals(JEJU.participants, loaded().trip.participants)
    }

    @Test
    fun `409 codes map to their own messages`() {
        assertEquals(R.string.error_person_is_owner, ApiError.Conflict("PARTICIPANT_IS_OWNER", "").tripMessage())
        assertEquals(R.string.error_person_too_many, ApiError.Conflict("TRIP_FULL", "").tripMessage())
        assertEquals(R.string.error_too_many_payments, ApiError.Conflict("TOO_MANY_PAYMENTS", "").tripMessage())
        assertEquals(R.string.error_conflict, ApiError.Conflict("SOMETHING_NEW", "").tripMessage())
        assertEquals(R.string.error_forbidden, ApiError.Forbidden.tripMessage())
        assertEquals(R.string.error_name_invalid, ApiError.Validation("bad", mapOf("name" to "too long")).tripMessage())
    }

    @Test
    fun `long names are cut between whole characters`() {
        assertNull(graphemeCut("Erwan", 21))
        assertNull(graphemeCut("a".repeat(22), 21)) // one more character than kept: shown whole
        assertEquals(21, graphemeCut("a".repeat(23), 21))
        // "é" typed as e + combining acute is one character of two chars: never split between the two.
        assertEquals(42, graphemeCut("é".repeat(23), 21))
    }

    @Test
    fun `category percents add up to exactly 100 by largest remainder`() {
        fun percents(vararg totals: Pair<Category, Long>) = categoryPercents(totals.map { CategoryTotalDto(it.first, it.second) })
        // Jeju: 57 / 29 / 14.
        assertEquals(
            mapOf(Category.LODGING to 57, Category.FOOD to 29, Category.TRANSPORT to 14),
            percents(Category.LODGING to 120_000, Category.FOOD to 60_000, Category.TRANSPORT to 30_000),
        )
        // 48.5 / 24.5 / 14 / 13: rounded one by one that is 49 + 25 + 14 + 13 = 101. Largest remainder gives the one
        // missing point to one of the two .5 remainders, the first by name (FOOD).
        assertEquals(
            mapOf(Category.LODGING to 48, Category.FOOD to 25, Category.TRANSPORT to 14, Category.OTHER to 13),
            percents(Category.LODGING to 4_850, Category.FOOD to 2_450, Category.TRANSPORT to 1_400, Category.OTHER to 1_300),
        )
        // Three equal thirds: 34 / 33 / 33, the extra point to the first name in order (ACTIVITY).
        assertEquals(
            mapOf(Category.ACTIVITY to 34, Category.FOOD to 33, Category.SHOPPING to 33),
            percents(Category.SHOPPING to 1, Category.FOOD to 1, Category.ACTIVITY to 1),
        )
        assertEquals(mapOf(Category.FOOD to 100), percents(Category.FOOD to Long.MAX_VALUE / 2))
        assertEquals(mapOf(Category.FOOD to 0), percents(Category.FOOD to 0))
        assertEquals(emptyMap<Category, Int>(), percents())
    }
}
