package com.splittrip.app.ui.trips

import com.splittrip.app.R
import com.splittrip.app.data.ApiError
import com.splittrip.app.data.ApiResult
import com.splittrip.app.data.TripRepository
import com.splittrip.app.testing.FakeApi
import com.splittrip.app.testing.MainDispatcherRule
import com.splittrip.app.testing.trip
import com.splittrip.core.Currency
import com.splittrip.core.api.UpdateTripRequest
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class TripsViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val api = FakeApi()
    private val vm = TripsViewModel(TripRepository(api))

    @Test
    fun `first load goes loading then loaded`() {
        val jeju = trip("t1", "Jeju weekend", -40_000)
        api.tripsResults += ApiResult.Ok(listOf(jeju))
        val gate = CompletableDeferred<Unit>().also { api.gate = it }
        assertEquals(TripsContent.Loading, vm.uiState.value.content)
        vm.refresh()
        assertEquals(TripsContent.Loading, vm.uiState.value.content)
        gate.complete(Unit)
        assertEquals(TripsContent.Loaded(listOf(jeju)), vm.uiState.value.content)
    }

    @Test
    fun `no trips is the empty state`() {
        api.tripsResults += ApiResult.Ok(emptyList())
        vm.refresh()
        assertEquals(TripsContent.Empty, vm.uiState.value.content)
    }

    @Test
    fun `a failed first load is an error with retry`() {
        api.tripsResults += ApiResult.Err(ApiError.Network)
        vm.refresh()
        assertEquals(TripsContent.Error(R.string.error_network), vm.uiState.value.content)
        api.tripsResults += ApiResult.Ok(listOf(trip("t1", "Jeju", 0)))
        vm.refresh()
        assertTrue(vm.uiState.value.content is TripsContent.Loaded)
    }

    @Test
    fun `a failed refresh keeps the list and reports the error until it is shown`() {
        val list = listOf(trip("t1", "Jeju", 0))
        api.tripsResults += ApiResult.Ok(list)
        vm.refresh()
        api.tripsResults += ApiResult.Err(ApiError.Server)
        val gate = CompletableDeferred<Unit>().also { api.gate = it }
        vm.refresh()
        assertTrue(vm.uiState.value.refreshing)
        gate.complete(Unit)
        assertEquals(TripsContent.Loaded(list), vm.uiState.value.content)
        assertFalse(vm.uiState.value.refreshing)
        assertEquals(R.string.error_server, vm.uiState.value.refreshError)
        vm.refreshErrorShown()
        assertNull(vm.uiState.value.refreshError)
    }

    @Test
    fun `refresh while loading does not start a second request`() {
        val gate = CompletableDeferred<Unit>().also { api.gate = it }
        vm.refresh()
        vm.refresh()
        gate.complete(Unit)
        assertEquals(1, api.tripsCalls)
    }
}

class NewTripViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val api = FakeApi()
    private val vm = NewTripViewModel(TripRepository(api), ownName = "Erwan")

    @Test
    fun `creates the trip with trimmed values and reports its id`() {
        vm.onNameChange("  Jeju weekend ")
        vm.onCurrencyChange(Currency.EUR)
        vm.onStartDateChange(LocalDate.of(2026, 3, 12))
        vm.onEndDateChange(LocalDate.of(2026, 3, 15))
        vm.onNewPersonChange(" Noah ")
        vm.addPerson()
        vm.onNewPersonChange("Chloe")
        vm.submit() // the name still typed in the field is added too
        val request = api.createdTrips.single()
        assertEquals("Jeju weekend", request.name)
        assertEquals(Currency.EUR, request.baseCurrency)
        assertEquals("2026-03-12", request.startDate)
        assertEquals("2026-03-15", request.endDate)
        assertEquals(listOf("Noah", "Chloe"), request.participantNames)
        assertEquals("t-new", vm.uiState.value.createdTripId)
    }

    @Test
    fun `a single date becomes a one-day trip`() {
        vm.onNameChange("Day trip")
        vm.onEndDateChange(LocalDate.of(2026, 3, 12))
        vm.submit()
        assertEquals("2026-03-12", api.createdTrips.single().startDate)
        assertEquals("2026-03-12", api.createdTrips.single().endDate)
    }

    @Test
    fun `duplicate names, including my own, are refused case-insensitively`() {
        vm.onNewPersonChange("noah")
        vm.addPerson()
        vm.onNewPersonChange("NOAH")
        assertFalse(vm.addPerson())
        assertEquals(R.string.error_person_duplicate, vm.uiState.value.personError)
        vm.onNewPersonChange(" erwan ")
        assertFalse(vm.addPerson())
        assertEquals(listOf("noah"), vm.uiState.value.people)
    }

    @Test
    fun `remove person`() {
        vm.onNewPersonChange("Noah")
        vm.addPerson()
        vm.onNewPersonChange("Chloe")
        vm.addPerson()
        vm.removePerson(0)
        assertEquals(listOf("Chloe"), vm.uiState.value.people)
    }

    @Test
    fun `name and date order are validated locally`() {
        vm.onStartDateChange(LocalDate.of(2026, 3, 15))
        vm.onEndDateChange(LocalDate.of(2026, 3, 12))
        vm.submit()
        assertEquals(R.string.error_trip_name, vm.uiState.value.nameError)
        assertEquals(R.string.error_end_before_start, vm.uiState.value.dateError)
        assertTrue(api.createdTrips.isEmpty())
    }

    @Test
    fun `an invalid pending person blocks the submit`() {
        vm.onNameChange("Trip")
        vm.onNewPersonChange("Erwan")
        vm.submit()
        assertEquals(R.string.error_person_duplicate, vm.uiState.value.personError)
        assertTrue(api.createdTrips.isEmpty())
    }

    @Test
    fun `a second submit after success does not create a second trip`() {
        vm.onNameChange("Jeju weekend")
        vm.submit()
        assertTrue(vm.uiState.value.submitting)
        vm.submit()
        assertEquals(1, api.createdTrips.size)
    }

    private val jejuEdit = TripEdit("t1", "Jeju weekend", Currency.KRW, LocalDate.of(2026, 3, 12), LocalDate.of(2026, 3, 15))

    @Test
    fun `editing starts from the trip and sends only what the server may change`() {
        api.jeju()
        val edit = NewTripViewModel(TripRepository(api), ownName = "Erwan", edit = jejuEdit)
        assertTrue(edit.uiState.value.editing)
        assertEquals("Jeju weekend", edit.uiState.value.name)
        edit.onNameChange(" Jeju long weekend ")
        edit.submit()
        assertEquals(listOf("PATCH /trips/t1"), api.calls)
        assertEquals(
            UpdateTripRequest(name = "Jeju long weekend", baseCurrency = null, startDate = "2026-03-12", endDate = "2026-03-15"),
            api.bodies.single(),
        )
        assertEquals("t1", edit.uiState.value.createdTripId)
        assertTrue(api.createdTrips.isEmpty())
    }

    @Test
    fun `editing sends a changed currency and clears removed dates`() {
        api.jeju()
        val edit = NewTripViewModel(TripRepository(api), ownName = "Erwan", edit = jejuEdit)
        edit.onCurrencyChange(Currency.EUR)
        edit.clearDates()
        edit.submit()
        assertEquals(
            UpdateTripRequest(name = "Jeju weekend", baseCurrency = Currency.EUR, startDate = null, endDate = null, clearDates = true),
            api.bodies.single(),
        )
    }

    @Test
    fun `a locked base currency is explained`() {
        api.jeju()
        api.writeError = ApiError.Conflict("BASE_CURRENCY_LOCKED", "locked")
        val edit = NewTripViewModel(TripRepository(api), ownName = "Erwan", edit = jejuEdit)
        edit.onCurrencyChange(Currency.EUR)
        edit.submit()
        assertEquals(R.string.error_base_currency_locked, edit.uiState.value.formError)
        assertFalse(edit.uiState.value.submitting)
        assertNull(edit.uiState.value.createdTripId)
    }

    @Test
    fun `server errors are shown`() {
        vm.onNameChange("Trip")
        api.createTripResult = { ApiResult.Err(ApiError.Network) }
        vm.submit()
        assertEquals(R.string.error_network, vm.uiState.value.formError)
        assertFalse(vm.uiState.value.submitting)
        assertNull(vm.uiState.value.createdTripId)
        api.createTripResult = { ApiResult.Err(ApiError.Validation("bad", mapOf("name" to "bad"))) }
        vm.submit()
        assertEquals(R.string.error_trip_name, vm.uiState.value.nameError)
    }
}
