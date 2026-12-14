package com.splittrip.app.data

import com.splittrip.app.model.Currency
import com.splittrip.app.model.Expense
import com.splittrip.app.model.Settlement
import com.splittrip.app.model.Trip
import com.splittrip.app.model.User

/**
 * Everything the screens need from the outside world.
 *
 * The UI only talks to this interface. The app uses [ApiRepository] (our Ktor server, JWT in the Authorization
 * header); [FakeRepository] keeps everything in memory for UI tests and screenshots.
 *
 * Every function throws an exception with a user-readable message when something goes wrong;
 * the screens show that message.
 */
interface SplitTripRepository {
    // Login and user management
    /** The account of a session kept from an earlier launch, or null when signed out. */
    suspend fun currentUser(): User?
    suspend fun signIn(email: String, password: String): User
    suspend fun signUp(name: String, email: String, password: String, homeCurrency: Currency): User
    suspend fun signOut()
    suspend fun updateProfile(name: String, homeCurrency: Currency): User

    // Trips (CRUD)
    suspend fun trips(): List<Trip>
    /** One trip, fresh from the server (pull to refresh). */
    suspend fun trip(tripId: String): Trip
    suspend fun createTrip(name: String, baseCurrency: Currency): Trip
    suspend fun renameTrip(tripId: String, name: String): Trip
    suspend fun deleteTrip(tripId: String)
    /** Joins someone else's trip with its invite code. */
    suspend fun joinTrip(code: String): Trip

    // Members
    suspend fun inviteMember(tripId: String, name: String, email: String?): Trip
    suspend fun removeMember(tripId: String, memberId: String): Trip

    // Expenses (CRUD). An expense with a blank id is created, otherwise updated.
    suspend fun saveExpense(tripId: String, expense: Expense): Trip
    suspend fun deleteExpense(tripId: String, expenseId: String): Trip

    // Exchange rate of today, used as the snapshot stored on a new expense.
    suspend fun exchangeRate(from: Currency, to: Currency): Double

    // Settle-up plan (Erwan's core logic on the server side).
    suspend fun settle(tripId: String): Settlement

    /**
     * Records that [fromId] paid [toId] back; balances and the plan then shrink. The same [requestId] sent twice
     * records one payment (D-074).
     */
    suspend fun recordPayment(tripId: String, fromId: String, toId: String, amountMinor: Long, requestId: String? = null)

    /** The trip's expenses as a CSV file made by the server (stored amounts, rates and shares). */
    suspend fun exportCsv(tripId: String): String

    /** Undoes a recorded payment (one marked as paid by mistake). */
    suspend fun deletePayment(tripId: String, paymentId: String)
}

/** The stored session was refused by the server: the app goes back to the sign-in screen. */
class SessionExpiredException(message: String) : Exception(message)
