package com.splittrip.app.data

import com.splittrip.app.model.Currency
import com.splittrip.app.model.Expense
import com.splittrip.app.model.Member
import com.splittrip.app.model.Settlement
import com.splittrip.app.model.SplitMode
import com.splittrip.app.model.Trip
import com.splittrip.app.model.User
import kotlinx.coroutines.delay
import java.util.UUID

/**
 * In-memory stand-in for the team's Ktor server so every screen can be built and demoed now.
 * Data is lost when the app closes. Replace with an ApiRepository once the backend is reachable.
 *
 * Seed account for trying the app: demo@splittrip.app / demo1234
 * (the real server stores hashed passwords; this fake does not, it is only for local UI testing).
 */
class FakeRepository : SplitTripRepository {

    private data class Account(var user: User, val password: String)

    private val accounts = mutableMapOf<String, Account>()
    private val trips = mutableListOf<Trip>()
    private var current: User? = null

    /** Fixed demo rates: value of 1 unit in KRW. Real rates come from the public exchange-rate API. */
    private val krwPerUnit = mapOf(Currency.KRW to 1.0, Currency.EUR to 1500.0, Currency.USD to 1380.0)

    init {
        val demo = User("u-demo", "Demo", "demo@splittrip.app", Currency.KRW)
        accounts[demo.email] = Account(demo, "demo1234")
        seedJejuTrip(demo)
    }

    /** The example from slide 5 of the proposal: 6 payments become 2. */
    private fun seedJejuTrip(owner: User) {
        val alice = Member(owner.id, "Alice (you)", owner.email)
        val bob = Member("m-bob", "Bob", "bob@example.com")
        val chloe = Member("m-chloe", "Chloe", "chloe@example.com")
        val everyone = listOf(alice, bob, chloe).associate { it.id to 1.0 }
        val day = 24L * 60 * 60 * 1000
        val start = System.currentTimeMillis() - 10 * day
        trips += Trip(
            id = "t-jeju",
            name = "Jeju trip",
            baseCurrency = Currency.KRW,
            members = listOf(alice, bob, chloe),
            expenses = listOf(
                Expense("e1", "Taxi", 30_000, Currency.KRW, alice.id, SplitMode.EQUAL, everyone, 1.0, start),
                Expense("e2", "Dinner", 60_000, Currency.KRW, bob.id, SplitMode.EQUAL, everyone, 1.0, start + day),
                Expense("e3", "Hotel", 120_000, Currency.KRW, chloe.id, SplitMode.EQUAL, everyone, 1.0, start + day),
            ),
        )
    }

    private suspend fun network() = delay(250)

    private fun me(): User = current ?: throw IllegalStateException("Please sign in again")

    private fun tripIndex(id: String): Int {
        val i = trips.indexOfFirst { it.id == id }
        if (i < 0) throw IllegalArgumentException("Trip not found")
        return i
    }

    private fun update(tripId: String, change: (Trip) -> Trip): Trip {
        val i = tripIndex(tripId)
        trips[i] = change(trips[i])
        return trips[i]
    }

    override suspend fun signIn(email: String, password: String): User {
        network()
        val account = accounts[email.trim().lowercase()]
        if (account == null || account.password != password) throw IllegalArgumentException("Wrong email or password")
        current = account.user
        return account.user
    }

    override suspend fun signUp(name: String, email: String, password: String, homeCurrency: Currency): User {
        network()
        val key = email.trim().lowercase()
        if (accounts.containsKey(key)) throw IllegalArgumentException("An account with this email already exists")
        val user = User("u-" + UUID.randomUUID().toString().take(8), name.trim(), key, homeCurrency)
        accounts[key] = Account(user, password)
        current = user
        return user
    }

    override suspend fun signOut() {
        current = null
    }

    override suspend fun updateProfile(name: String, homeCurrency: Currency): User {
        network()
        val updated = me().copy(name = name.trim(), homeCurrency = homeCurrency)
        accounts[updated.email]?.user = updated
        current = updated
        return updated
    }

    override suspend fun trips(): List<Trip> {
        network()
        val user = me()
        return trips.filter { t -> t.members.any { it.id == user.id } }
    }

    override suspend fun createTrip(name: String, baseCurrency: Currency): Trip {
        network()
        val user = me()
        val trip = Trip(
            id = "t-" + UUID.randomUUID().toString().take(8),
            name = name.trim(),
            baseCurrency = baseCurrency,
            members = listOf(Member(user.id, user.name + " (you)", user.email)),
            expenses = emptyList(),
        )
        trips += trip
        return trip
    }

    override suspend fun renameTrip(tripId: String, name: String): Trip {
        network()
        return update(tripId) { it.copy(name = name.trim()) }
    }

    override suspend fun deleteTrip(tripId: String) {
        network()
        trips.removeAt(tripIndex(tripId))
    }

    override suspend fun inviteMember(tripId: String, name: String, email: String?): Trip {
        network()
        return update(tripId) { trip ->
            val mail = email?.trim()?.lowercase()?.ifEmpty { null }
            if (mail != null && trip.members.any { it.email == mail }) throw IllegalArgumentException("$mail is already in this trip")
            trip.copy(members = trip.members + Member("m-" + UUID.randomUUID().toString().take(8), name.trim(), mail))
        }
    }

    override suspend fun removeMember(tripId: String, memberId: String): Trip {
        network()
        return update(tripId) { trip ->
            val used = trip.expenses.any { e -> e.payerId == memberId || (e.splitValues[memberId] ?: 0.0) > 0.0 }
            if (used) throw IllegalArgumentException("This person is part of an expense. Edit or delete those expenses first.")
            if (memberId == me().id) throw IllegalArgumentException("You can't remove yourself")
            trip.copy(members = trip.members.filterNot { it.id == memberId })
        }
    }

    override suspend fun saveExpense(tripId: String, expense: Expense): Trip {
        network()
        return update(tripId) { trip ->
            if (expense.id.isBlank()) {
                val created = expense.copy(id = "e-" + UUID.randomUUID().toString().take(8))
                trip.copy(expenses = trip.expenses + created)
            } else {
                trip.copy(expenses = trip.expenses.map { if (it.id == expense.id) expense else it })
            }
        }
    }

    override suspend fun deleteExpense(tripId: String, expenseId: String): Trip {
        network()
        return update(tripId) { trip -> trip.copy(expenses = trip.expenses.filterNot { it.id == expenseId }) }
    }

    override suspend fun exchangeRate(from: Currency, to: Currency): Double =
        krwPerUnit.getValue(from) / krwPerUnit.getValue(to)

    override suspend fun settle(tripId: String): Settlement {
        network()
        return SplitMath.settle(trips[tripIndex(tripId)])
    }
}
