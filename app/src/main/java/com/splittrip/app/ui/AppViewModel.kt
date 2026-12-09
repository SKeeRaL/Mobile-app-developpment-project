package com.splittrip.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.splittrip.app.data.FakeRepository
import com.splittrip.app.data.SplitTripRepository
import com.splittrip.app.model.Currency
import com.splittrip.app.model.Expense
import com.splittrip.app.model.Settlement
import com.splittrip.app.model.Trip
import com.splittrip.app.model.User
import kotlinx.coroutines.launch

/** Every screen in the app. The back stack is a simple list, so the system back button pops it. */
sealed interface Screen {
    data object SignIn : Screen
    data object SignUp : Screen
    data object Trips : Screen
    data class TripDetail(val tripId: String) : Screen
    data class EditExpense(val tripId: String, val expenseId: String?) : Screen
    data object Profile : Screen
}

class AppViewModel(
    // Swap for the real API-backed repository when the backend is ready.
    private val repo: SplitTripRepository = FakeRepository(),
) : ViewModel() {

    var user by mutableStateOf<User?>(null)
        private set
    var trips by mutableStateOf<List<Trip>>(emptyList())
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    var message by mutableStateOf<String?>(null)

    val backStack = mutableStateListOf<Screen>(Screen.SignIn)
    val screen: Screen get() = backStack.last()

    fun go(to: Screen) { error = null; backStack += to }

    /** Returns false when there is nothing to go back to (the activity then closes). */
    fun back(): Boolean {
        if (backStack.size <= 1) return false
        error = null
        backStack.removeAt(backStack.lastIndex)
        return true
    }

    private fun resetTo(to: Screen) { backStack.clear(); backStack += to }

    fun trip(id: String): Trip? = trips.find { it.id == id }

    private fun replaceTrip(t: Trip) {
        trips = if (trips.any { it.id == t.id }) trips.map { if (it.id == t.id) t else it } else trips + t
    }

    /** Runs a repository call, shows a spinner while it runs and puts any failure message in [error]. */
    private fun task(onDone: () -> Unit = {}, block: suspend () -> Unit) {
        viewModelScope.launch {
            busy = true
            error = null
            try {
                block()
                onDone()
            } catch (e: Exception) {
                error = e.message ?: "Something went wrong"
            } finally {
                busy = false
            }
        }
    }

    // ----- Login and user management -----

    fun signIn(email: String, password: String) = task {
        user = repo.signIn(email, password)
        trips = repo.trips()
        resetTo(Screen.Trips)
    }

    fun signUp(name: String, email: String, password: String, currency: Currency) = task {
        user = repo.signUp(name, email, password, currency)
        trips = repo.trips()
        resetTo(Screen.Trips)
    }

    fun signOut() = task {
        repo.signOut()
        user = null
        trips = emptyList()
        resetTo(Screen.SignIn)
    }

    fun updateProfile(name: String, currency: Currency) = task(onDone = { message = "Profile saved" }) {
        user = repo.updateProfile(name, currency)
    }

    // ----- Trips -----

    fun refresh() = task { trips = repo.trips() }

    fun createTrip(name: String, currency: Currency) = task {
        val t = repo.createTrip(name, currency)
        replaceTrip(t)
        go(Screen.TripDetail(t.id))
    }

    fun renameTrip(id: String, name: String) = task { replaceTrip(repo.renameTrip(id, name)) }

    fun deleteTrip(id: String) = task(onDone = { message = "Trip deleted" }) {
        repo.deleteTrip(id)
        trips = trips.filterNot { it.id == id }
        if ((screen as? Screen.TripDetail)?.tripId == id) back()
    }

    // ----- Members -----

    fun invite(tripId: String, name: String, email: String?) =
        task(onDone = { message = "$name added" }) { replaceTrip(repo.inviteMember(tripId, name, email)) }

    fun removeMember(tripId: String, memberId: String) = task { replaceTrip(repo.removeMember(tripId, memberId)) }

    // ----- Expenses -----

    suspend fun rate(from: Currency, to: Currency): Double = repo.exchangeRate(from, to)

    fun saveExpense(tripId: String, expense: Expense) = task(onDone = { back() }) {
        replaceTrip(repo.saveExpense(tripId, expense))
    }

    fun deleteExpense(tripId: String, expenseId: String) = task(onDone = { back() }) {
        replaceTrip(repo.deleteExpense(tripId, expenseId))
    }

    suspend fun settle(tripId: String): Settlement = repo.settle(tripId)
}
