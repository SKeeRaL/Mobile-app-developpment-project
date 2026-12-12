package com.splittrip.app.ui.expense

import com.splittrip.app.R
import com.splittrip.app.data.ApiError
import com.splittrip.app.data.ApiResult
import com.splittrip.app.data.LastUsedCurrencies
import com.splittrip.app.data.TripRepository
import com.splittrip.app.testing.ERWAN
import com.splittrip.app.testing.FakeApi
import com.splittrip.app.testing.JEJU
import com.splittrip.app.testing.JEJU_TAXI
import com.splittrip.app.testing.MainDispatcherRule
import com.splittrip.app.testing.P_ERWAN
import com.splittrip.app.testing.P_NOAH
import com.splittrip.app.testing.P_RIJUN
import com.splittrip.core.Category
import com.splittrip.core.Currency
import com.splittrip.core.SplitMode
import com.splittrip.core.api.ExpenseRequest
import com.splittrip.core.api.SplitInputDto
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class ExpenseFormViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val api = FakeApi().apply { tripAnswer = ApiResult.Ok(JEJU) }
    private val lastUsed = LastUsedCurrencies()
    private val today = LocalDate.of(2026, 3, 14)

    private fun vm(expenseId: String? = null) = ExpenseFormViewModel(TripRepository(api), "t1", expenseId, ERWAN.id, today, lastUsed)

    private fun ExpenseFormViewModel.form() = (uiState.value.content as ExpenseFormContent.Ready).form

    @Test
    fun `loading then ready with defaults`() {
        val gate = CompletableDeferred<Unit>().also { api.gate = it }
        val vm = vm()
        assertEquals(ExpenseFormContent.Loading, vm.uiState.value.content)
        gate.complete(Unit)
        val form = vm.form()
        assertEquals(Currency.KRW, form.currency)
        assertEquals(P_ERWAN, form.payerId)
        assertFalse(vm.uiState.value.isEdit)
    }

    @Test
    fun `a failed trip load is an error with retry`() {
        api.tripAnswer = ApiResult.Err(ApiError.Network)
        val vm = vm()
        assertEquals(ExpenseFormContent.Error(R.string.error_network), vm.uiState.value.content)
        api.tripAnswer = ApiResult.Ok(JEJU)
        vm.load()
        assertTrue(vm.uiState.value.content is ExpenseFormContent.Ready)
    }

    @Test
    fun `rates that fail to load do not block the form`() {
        api.ratesAnswer = ApiResult.Err(ApiError.Server)
        val vm = vm()
        val ready = vm.uiState.value.content as ExpenseFormContent.Ready
        assertNull(ready.context.rates)
    }

    @Test
    fun `the currency defaults to the last one used in this trip`() {
        lastUsed["t1"] = Currency.EUR
        assertEquals(Currency.EUR, vm().form().currency)
    }

    @Test
    fun `errors stay hidden until the first save, then follow every change`() {
        val vm = vm()
        vm.onAmountChange("abc")
        assertFalse(vm.uiState.value.showErrors)
        vm.save()
        assertTrue(api.calls.isEmpty())
        assertTrue(vm.uiState.value.showErrors)
        assertEquals(R.string.error_amount_invalid, vm.uiState.value.errors.amount)
        assertEquals(R.string.error_expense_title, vm.uiState.value.errors.title)
        vm.onAmountChange("60000")
        assertNull(vm.uiState.value.errors.amount)
    }

    @Test
    fun `saving a valid expense posts it, remembers the currency and reports the id`() {
        val vm = vm()
        vm.onAmountChange("30000")
        vm.onTitleChange("Taxi from the airport")
        vm.onCategoryChange(Category.TRANSPORT)
        vm.save()
        assertEquals(listOf("POST /trips/t1/expenses"), api.calls)
        val request = api.bodies.single() as ExpenseRequest
        assertEquals(30_000L, request.amountMinor)
        assertEquals(Category.TRANSPORT, request.category)
        assertEquals(listOf(P_ERWAN, P_NOAH, P_RIJUN), request.splits.map { it.participantId })
        assertEquals(JEJU_TAXI.id, vm.uiState.value.savedId)
        assertEquals(Currency.KRW, lastUsed["t1"])
    }

    @Test
    fun `switching modes pre-fills even values and keeps what was typed per mode`() {
        val vm = vm()
        vm.onAmountChange("100")
        vm.onModeChange(SplitMode.PERCENT)
        assertEquals(mapOf(P_ERWAN to "33.34", P_NOAH to "33.33", P_RIJUN to "33.33"), vm.form().inputs[SplitMode.PERCENT])
        vm.onInputChange(P_ERWAN, "50")
        vm.onModeChange(SplitMode.SHARES)
        assertEquals(mapOf(P_ERWAN to "1", P_NOAH to "1", P_RIJUN to "1"), vm.form().inputs[SplitMode.SHARES])
        vm.onModeChange(SplitMode.EXACT)
        assertEquals(mapOf(P_ERWAN to "34", P_NOAH to "33", P_RIJUN to "33"), vm.form().inputs[SplitMode.EXACT])
        vm.onModeChange(SplitMode.PERCENT)
        assertEquals("50", vm.form().inputs[SplitMode.PERCENT]!![P_ERWAN])
    }

    @Test
    fun `toggling people changes who shares`() {
        val vm = vm()
        vm.onToggleShared(P_NOAH)
        assertEquals(setOf(P_ERWAN, P_RIJUN), vm.form().sharedIds)
        vm.onToggleShared(P_NOAH)
        assertEquals(setOf(P_ERWAN, P_NOAH, P_RIJUN), vm.form().sharedIds)
    }

    @Test
    fun `a currency change drops a manual rate made for the previous currency`() {
        val vm = vm()
        vm.onCurrencyChange(Currency.EUR)
        vm.onRateOverride("1500")
        assertEquals("1500", vm.form().rateOverride)
        vm.onCurrencyChange(Currency.USD)
        assertNull(vm.form().rateOverride)
        vm.onRateOverride("  ")
        assertNull(vm.form().rateOverride)
    }

    @Test
    fun `editing loads the expense and saves with PUT`() {
        api.expenseAnswer = ApiResult.Ok(JEJU_TAXI)
        val vm = vm(JEJU_TAXI.id)
        assertTrue(vm.uiState.value.isEdit)
        assertEquals("30000", vm.form().amount)
        vm.onTitleChange("Taxi")
        vm.save()
        assertEquals(listOf("PUT /trips/t1/expenses/e1"), api.calls)
        assertEquals("Taxi", (api.bodies.single() as ExpenseRequest).title)
    }

    @Test
    fun `server errors land on their fields or the form`() {
        val vm = vm()
        vm.onAmountChange("100")
        vm.onTitleChange("Coffee")
        api.writeError = ApiError.Validation("bad", mapOf("title" to "too long", "splits" to "bad"))
        vm.save()
        assertEquals(R.string.error_expense_title, vm.uiState.value.errors.title)
        assertEquals(R.string.error_split_input, vm.uiState.value.errors.split)
        assertEquals(R.string.error_validation, vm.uiState.value.formError)
        assertNull(vm.uiState.value.savedId)

        api.writeError = ApiError.Conflict("EXPENSE_CHANGED", "changed")
        vm.save()
        assertEquals(R.string.error_expense_changed, vm.uiState.value.formError)
        api.writeError = ApiError.Forbidden
        vm.save()
        assertEquals(R.string.error_expense_forbidden, vm.uiState.value.formError)
        // No answer to a new expense: it may be saved already, so the message says to check before saving again.
        api.writeError = ApiError.Network
        vm.save()
        assertEquals(R.string.error_expense_unconfirmed, vm.uiState.value.formError)
        api.writeError = ApiError.Server
        vm.save()
        assertEquals(R.string.error_expense_unconfirmed, vm.uiState.value.formError)
        assertFalse(vm.uiState.value.submitting)
    }

    @Test
    fun `a second tap while saving is ignored`() {
        val vm = vm()
        vm.onAmountChange("100")
        vm.onTitleChange("Coffee")
        val gate = CompletableDeferred<Unit>().also { api.gate = it }
        vm.save()
        assertTrue(vm.uiState.value.submitting)
        vm.save()
        gate.complete(Unit)
        assertEquals(1, api.calls.size)
        // After success the screen is leaving: still no second POST.
        vm.save()
        assertEquals(1, api.calls.size)
        assertTrue(vm.uiState.value.submitting)
    }

    @Test
    fun `split values in the request use the mode's unit`() {
        val vm = vm()
        vm.onAmountChange("60000")
        vm.onTitleChange("Dinner")
        vm.onModeChange(SplitMode.SHARES)
        vm.onInputChange(P_ERWAN, "2")
        vm.save()
        val request = api.bodies.single() as ExpenseRequest
        assertEquals(SplitMode.SHARES, request.mode)
        assertEquals(listOf(SplitInputDto(P_ERWAN, 2), SplitInputDto(P_NOAH, 1), SplitInputDto(P_RIJUN, 1)), request.splits)
    }
}
