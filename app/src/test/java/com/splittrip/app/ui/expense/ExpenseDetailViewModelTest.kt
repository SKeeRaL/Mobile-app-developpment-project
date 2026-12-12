package com.splittrip.app.ui.expense

import com.splittrip.app.R
import com.splittrip.app.data.ApiError
import com.splittrip.app.data.ApiResult
import com.splittrip.app.data.TripRepository
import com.splittrip.app.testing.ERWAN
import com.splittrip.app.testing.FakeApi
import com.splittrip.app.testing.JEJU
import com.splittrip.app.testing.JEJU_TAXI
import com.splittrip.app.testing.MainDispatcherRule
import com.splittrip.app.testing.NOAH_USER
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ExpenseDetailViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val api = FakeApi().apply {
        tripAnswer = ApiResult.Ok(JEJU)
        expenseAnswer = ApiResult.Ok(JEJU_TAXI)
    }

    private fun vm(user: String = ERWAN.id) = ExpenseDetailViewModel(TripRepository(api), "t1", "e1", user)

    @Test
    fun `loading then loaded, and the owner can change it`() {
        val gate = CompletableDeferred<Unit>().also { api.gate = it }
        val vm = vm()
        vm.refresh()
        assertEquals(ExpenseDetailContent.Loading, vm.uiState.value.content)
        gate.complete(Unit)
        val loaded = vm.uiState.value.content as ExpenseDetailContent.Loaded
        assertEquals(JEJU_TAXI, loaded.expense)
        assertTrue(loaded.canChange)
    }

    @Test
    fun `another member who did not create it cannot change it`() {
        val vm = vm(NOAH_USER)
        vm.refresh()
        assertFalse((vm.uiState.value.content as ExpenseDetailContent.Loaded).canChange)
        api.expenseAnswer = ApiResult.Ok(JEJU_TAXI.copy(createdByUserId = NOAH_USER))
        val own = vm(NOAH_USER)
        own.refresh()
        assertTrue((own.uiState.value.content as ExpenseDetailContent.Loaded).canChange)
    }

    @Test
    fun `a failed reload keeps what is shown but an expense that is gone is an error`() {
        val vm = vm()
        vm.refresh()
        api.expenseAnswer = ApiResult.Err(ApiError.Network)
        vm.refresh()
        assertTrue(vm.uiState.value.content is ExpenseDetailContent.Loaded)
        assertEquals(R.string.error_network, vm.uiState.value.message)
        api.expenseAnswer = ApiResult.Err(ApiError.NotFound)
        vm.refresh()
        assertEquals(ExpenseDetailContent.Error(R.string.error_not_found, retryable = false), vm.uiState.value.content)
    }

    @Test
    fun `delete calls the route and reports deleted`() {
        val vm = vm()
        vm.refresh()
        vm.delete()
        assertEquals(listOf("DELETE /trips/t1/expenses/e1"), api.calls)
        assertTrue(vm.uiState.value.deleted)
    }

    @Test
    fun `forbidden explains why and deleting something already gone counts as deleted`() {
        val vm = vm()
        vm.refresh()
        api.writeError = ApiError.Forbidden
        vm.delete()
        assertFalse(vm.uiState.value.deleted)
        assertEquals(R.string.error_expense_forbidden, vm.uiState.value.message)
        vm.messageShown()
        assertNull(vm.uiState.value.message)
        api.writeError = ApiError.NotFound
        vm.delete()
        assertTrue(vm.uiState.value.deleted)
    }
}
