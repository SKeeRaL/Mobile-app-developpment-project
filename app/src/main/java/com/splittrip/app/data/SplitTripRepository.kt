package com.splittrip.app.data

import com.splittrip.app.model.Currency
import com.splittrip.app.model.Expense
import com.splittrip.app.model.Settlement
import com.splittrip.app.model.Trip
import com.splittrip.app.model.User

/**
 * Everything the screens need from the outside world.
 *
 * The UI only talks to this interface. Today it is backed by [FakeRepository] so the app runs on its own.
 * When the team's Ktor server is ready, add an ApiRepository that implements the same functions with
 * HTTP calls (JWT in the Authorization header) and swap it in MainActivity — no screen has to change.
 *
 * Every function throws an exception with a user-readable message when something goes wrong;
 * the screens show that message.
 */
interface SplitTripRepository {
    // Login and user management
    suspend fun signIn(email: String, password: String): User
    suspend fun signUp(name: String, email: String, password: String, homeCurrency: Currency): User
    suspend fun signOut()
    suspend fun updateProfile(name: String, homeCurrency: Currency): User

    // Trips (CRUD)
    suspend fun trips(): List<Trip>
    suspend fun createTrip(name: String, baseCurrency: Currency): Trip
    suspend fun renameTrip(tripId: String, name: String): Trip
    suspend fun deleteTrip(tripId: String)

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
}
