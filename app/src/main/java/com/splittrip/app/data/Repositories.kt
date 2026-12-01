package com.splittrip.app.data

import com.splittrip.core.api.AuthResponse
import com.splittrip.core.api.BalancesResponse
import com.splittrip.core.api.ChangePasswordRequest
import com.splittrip.core.api.CreateTripRequest
import com.splittrip.core.api.DeleteAccountRequest
import com.splittrip.core.api.ExpenseDto
import com.splittrip.core.api.LoginRequest
import com.splittrip.core.api.PaymentDto
import com.splittrip.core.api.RegisterRequest
import com.splittrip.core.api.SettlementDto
import com.splittrip.core.api.SummaryDto
import com.splittrip.core.api.TripDetailDto
import com.splittrip.core.api.TripSummaryDto
import com.splittrip.core.api.UpdateMeRequest
import com.splittrip.core.api.UpdateTripRequest
import com.splittrip.core.api.UserDto
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** Log in / register; a successful answer is stored as the session (log out is in [ProfileRepository]). */
class AuthRepository(private val api: SplitTripApi, private val session: SessionStore) {
    suspend fun login(email: String, password: String): ApiResult<AuthResponse> =
        api.login(LoginRequest(email.trim(), password)).alsoSignIn()

    suspend fun register(email: String, password: String, displayName: String): ApiResult<AuthResponse> =
        api.register(RegisterRequest(email.trim(), password, displayName.trim())).alsoSignIn()

    private suspend fun ApiResult<AuthResponse>.alsoSignIn(): ApiResult<AuthResponse> {
        if (this is ApiResult.Ok) session.signIn(value)
        return this
    }
}

/**
 * Profile routes (SPEC 6 `/me`); every success updates the stored session: a new name or locale, the fresh token that
 * `POST /me/password` returns (every older token stops working, D-026), or signing out after deletion.
 */
class ProfileRepository(private val api: SplitTripApi, private val session: SessionStore) {
    suspend fun updateName(name: String): ApiResult<UserDto> = api.updateMe(UpdateMeRequest(displayName = name.trim())).alsoStore()

    suspend fun updateLocale(locale: String): ApiResult<UserDto> = api.updateMe(UpdateMeRequest(locale = locale)).alsoStore()

    suspend fun changePassword(current: String, new: String): ApiResult<AuthResponse> {
        val result = api.changePassword(ChangePasswordRequest(current, new))
        if (result is ApiResult.Ok) session.signIn(result.value)
        return result
    }

    suspend fun deleteAccount(password: String): ApiResult<Unit> {
        val result = api.deleteAccount(DeleteAccountRequest(password))
        if (result is ApiResult.Ok) session.signOut()
        return result
    }

    suspend fun logout() = session.signOut()

    private suspend fun ApiResult<UserDto>.alsoStore(): ApiResult<UserDto> {
        val token = session.token()
        if (this is ApiResult.Ok && token != null) session.signIn(AuthResponse(token, value))
        return this
    }
}

/** Everything the trip screen shows, loaded together so that its four tabs always agree with each other. */
data class TripSnapshot(
    val trip: TripDetailDto,
    val expenses: List<ExpenseDto>,
    val balances: BalancesResponse,
    val settlement: SettlementDto,
    val payments: List<PaymentDto>,
    val summary: SummaryDto,
)

class TripRepository(val api: SplitTripApi) {
    suspend fun trips(): ApiResult<List<TripSummaryDto>> = api.trips()

    suspend fun createTrip(request: CreateTripRequest): ApiResult<TripDetailDto> = api.createTrip(request)

    suspend fun updateTrip(tripId: String, request: UpdateTripRequest): ApiResult<TripDetailDto> = api.updateTrip(tripId, request)

    /** The six reads of the trip screen, in parallel; the first failure (in a fixed order) is the result. */
    suspend fun snapshot(tripId: String): ApiResult<TripSnapshot> = coroutineScope {
        val trip = async { api.trip(tripId) }
        val expenses = async { api.expenses(tripId) }
        val balances = async { api.balances(tripId) }
        val settlement = async { api.settlement(tripId) }
        val payments = async { api.payments(tripId) }
        val summary = async { api.summary(tripId) }
        val results = listOf(trip, expenses, balances, settlement, payments, summary).map { it.await() }
        results.firstNotNullOfOrNull { it as? ApiResult.Err }?.let { return@coroutineScope it }
        ApiResult.Ok(
            TripSnapshot(
                trip = trip.await().value(),
                expenses = expenses.await().value(),
                balances = balances.await().value(),
                settlement = settlement.await().value(),
                payments = payments.await().value(),
                summary = summary.await().value(),
            ),
        )
    }

    private fun <T> ApiResult<T>.value(): T = (this as ApiResult.Ok).value
}
