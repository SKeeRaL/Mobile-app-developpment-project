package com.splittrip.app.data

import com.splittrip.core.Category
import com.splittrip.app.model.Currency
import com.splittrip.app.model.Expense
import com.splittrip.app.model.Member
import com.splittrip.app.model.RecordedPayment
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
class FakeRepository(
    private val latencyMs: Long = 250,
    private val now: Long = System.currentTimeMillis(),
) : SplitTripRepository {

    private data class Account(var user: User, val password: String)

    private val accounts = mutableMapOf<String, Account>()
    private val trips = mutableListOf<Trip>()
    private var current: User? = null

    /** Fixed demo rates: value of 1 unit in KRW. Real rates come from the public exchange-rate API. */
    private val krwPerUnit = mapOf(
        Currency.KRW to 1.0, Currency.EUR to 1500.0, Currency.USD to 1380.0,
        Currency.JPY to 9.2, Currency.GBP to 1750.0, Currency.CNY to 190.0,
    )

    /** Paybacks recorded from the settle-up tab, per trip. */
    private val paybacks = mutableMapOf<String, MutableList<Expense>>()

    init {
        val demo = User("u-demo", "Demo", "demo@splittrip.app", Currency.KRW)
        accounts[demo.email] = Account(demo, "demo1234")
        seedJejuTrip(demo)
    }

    /** The example from slide 5 of the proposal: 6 payments become 2. */
    private fun seedJejuTrip(owner: User) {
        val alice = Member("m-alice", "Alice (you)", owner.email, userId = owner.id)
        val bob = Member("m-bob", "Bob", "bob@example.com")
        val chloe = Member("m-chloe", "Chloe", "chloe@example.com")
        val everyone = listOf(alice, bob, chloe).associate { it.id to 1.0 }
        val day = 24L * 60 * 60 * 1000
        val start = now - 10 * day
        trips += Trip(
            id = "t-jeju",
            name = "Jeju trip",
            baseCurrency = Currency.KRW,
            members = listOf(alice, bob, chloe),
            ownerUserId = owner.id,
            inviteCode = "JEJU7K2P",
            expenses = listOf(
                Expense("e1", "Taxi", 30_000, Currency.KRW, alice.id, SplitMode.EQUAL, everyone, 1.0, start, Category.TRANSPORT),
                Expense("e2", "Dinner", 60_000, Currency.KRW, bob.id, SplitMode.EQUAL, everyone, 1.0, start + day, Category.OTHER, customCategory = "Street food"),
                Expense("e3", "Hotel", 120_000, Currency.KRW, chloe.id, SplitMode.EQUAL, everyone, 1.0, start + day, Category.LODGING),
            ),
        )
    }

    private suspend fun network() = delay(latencyMs)

    private fun me(): User = current ?: throw IllegalStateException("Please sign in again")

    private fun tripIndex(id: String): Int {
        val i = trips.indexOfFirst { it.id == id }
        if (i < 0) throw IllegalArgumentException("Trip not found")
        return i
    }

    private fun update(tripId: String, change: (Trip) -> Trip): Trip {
        val i = tripIndex(tripId)
        trips[i] = change(trips[i])
        return withNet(trips[i])
    }

    /** The trip with the signed-in user's balance, as the server reports it. */
    private fun withNet(trip: Trip): Trip {
        val mine = trip.memberOf(current?.id) ?: return trip
        val plan = SplitMath.settle(trip.copy(expenses = trip.expenses + paybacks[trip.id].orEmpty()))
        return trip.copy(myNetMinor = plan.balances.firstOrNull { it.member.id == mine.id }?.netMinor ?: 0L)
    }

    override suspend fun currentUser(): User? = current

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
        return trips.filter { t -> t.members.any { it.userId == user.id } }.map(::withNet)
    }

    override suspend fun trip(tripId: String): Trip {
        network()
        return withNet(trips[tripIndex(tripId)])
    }

    override suspend fun createTrip(name: String, baseCurrency: Currency): Trip {
        network()
        val user = me()
        val trip = Trip(
            id = "t-" + UUID.randomUUID().toString().take(8),
            name = name.trim(),
            baseCurrency = baseCurrency,
            members = listOf(Member("m-" + UUID.randomUUID().toString().take(8), user.name, user.email, userId = user.id)),
            expenses = emptyList(),
            ownerUserId = user.id,
            inviteCode = UUID.randomUUID().toString().filter { it.isLetterOrDigit() }.take(8).uppercase(),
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

    override suspend fun joinTrip(code: String): Trip {
        network()
        val user = me()
        val i = trips.indexOfFirst { it.inviteCode.equals(code.trim(), ignoreCase = true) }
        if (i < 0) throw IllegalArgumentException("No trip has this code")
        if (trips[i].memberOf(user.id) == null) {
            trips[i] = trips[i].copy(members = trips[i].members + Member("m-" + UUID.randomUUID().toString().take(8), user.name, user.email, user.id))
        }
        return withNet(trips[i])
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
            if (trips[tripIndex(tripId)].member(memberId)?.userId == me().id) throw IllegalArgumentException("You can't remove yourself")
            trip.copy(members = trip.members.filterNot { it.id == memberId })
        }
    }

    override suspend fun saveExpense(tripId: String, expense: Expense): Trip {
        network()
        return update(tripId) { trip ->
            if (expense.id.isBlank() && trip.expenses.any { it.requestId != null && it.requestId == expense.requestId }) {
                trip
            } else if (expense.id.isBlank()) {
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
        val trip = trips[tripIndex(tripId)]
        val withPaybacks = trip.copy(expenses = trip.expenses + paybacks[tripId].orEmpty())
        val plan = SplitMath.settle(withPaybacks)
        val recorded = paybacks[tripId].orEmpty().map { p ->
            val to = p.splitValues.keys.first()
            RecordedPayment(p.id, trip.member(p.payerId) ?: Member(p.payerId, "?"), trip.member(to) ?: Member(to, "?"), p.amountMinor, p.dateMillis)
        }.sortedByDescending { it.createdAtMillis }
        // A payback is not an expense: it must not count in "if everyone paid back expense by expense".
        return plan.copy(naivePaymentCount = SplitMath.settle(trip).naivePaymentCount, recorded = recorded)
    }

    /** A short stand-in for the server's export: one row per expense, in its own currency. */
    override suspend fun exportCsv(tripId: String): String {
        network()
        val trip = trips[tripIndex(tripId)]
        return "date,title,amount,currency\r\n" + trip.expenses.joinToString("") {
            "${it.dateLabel},${it.title.replace(",", " ")},${it.currency.toInput(it.amountMinor)},${it.currency.name}\r\n"
        }
    }

    override suspend fun deletePayment(tripId: String, paymentId: String) {
        network()
        val removed = paybacks[tripId]?.removeAll { it.id == paymentId } ?: false
        if (!removed) throw IllegalStateException("This no longer exists. It may have been deleted.")
    }

    override suspend fun recordPayment(tripId: String, fromId: String, toId: String, amountMinor: Long, requestId: String?) {
        network()
        val trip = trips[tripIndex(tripId)]
        if (requestId != null && paybacks[tripId].orEmpty().any { it.id == requestId }) return
        val major = trip.baseCurrency.toInput(amountMinor).toDouble()
        paybacks.getOrPut(tripId) { mutableListOf() } += Expense(
            requestId ?: ("p-" + UUID.randomUUID().toString().take(8)), "Payback", amountMinor, trip.baseCurrency, fromId,
            SplitMode.EXACT, mapOf(toId to major), 1.0, System.currentTimeMillis(),
        )
    }
}
