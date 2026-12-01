package com.splittrip.app.testing

import com.splittrip.app.data.ApiResult
import com.splittrip.app.data.SessionState
import com.splittrip.app.data.SessionStore
import com.splittrip.app.data.SplitTripApi
import com.splittrip.core.Currency
import com.splittrip.core.api.AuthResponse
import com.splittrip.core.api.CreateTripRequest
import com.splittrip.core.api.LoginRequest
import com.splittrip.core.api.RegisterRequest
import com.splittrip.core.api.TripDetailDto
import com.splittrip.core.api.TripSummaryDto
import com.splittrip.core.api.UserDto
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(val dispatcher: TestDispatcher = UnconfinedTestDispatcher()) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)
    override fun finished(description: Description) = Dispatchers.resetMain()
}

val ERWAN = UserDto("u1", "erwan@demo.splittrip", "Erwan", "system", "2026-12-01T00:00:00.000Z")

fun trip(id: String, name: String, net: Long, start: String? = null, end: String? = null, members: Int = 3) =
    TripSummaryDto(id, name, Currency.KRW, start, end, members, 210_000, net, archived = false)

fun tripDetail(id: String, request: CreateTripRequest) = TripDetailDto(
    id = id, name = request.name, baseCurrency = request.baseCurrency, startDate = request.startDate, endDate = request.endDate,
    ownerUserId = ERWAN.id, inviteCode = "K7QM2XPA", archived = false, createdAt = "2026-12-01T00:00:00.000Z",
    participants = emptyList(),
)

/**
 * Scriptable fake: each route answers with the next queued result (or the default). [gate], when set, suspends the next
 * call until completed, to observe in-flight states.
 */
class FakeApi : SplitTripApi {
    var loginResult: ApiResult<AuthResponse> = ApiResult.Ok(AuthResponse("tok", ERWAN))
    var registerResult: ApiResult<AuthResponse> = ApiResult.Ok(AuthResponse("tok", ERWAN))
    val tripsResults = ArrayDeque<ApiResult<List<TripSummaryDto>>>()
    var createTripResult: ((CreateTripRequest) -> ApiResult<TripDetailDto>) = { ApiResult.Ok(tripDetail("t-new", it)) }
    var gate: CompletableDeferred<Unit>? = null

    val logins = mutableListOf<LoginRequest>()
    val registrations = mutableListOf<RegisterRequest>()
    val createdTrips = mutableListOf<CreateTripRequest>()
    var tripsCalls = 0

    private suspend fun pass() {
        gate?.let {
            gate = null
            it.await()
        }
    }

    override suspend fun register(request: RegisterRequest): ApiResult<AuthResponse> {
        registrations += request
        pass()
        return registerResult
    }

    override suspend fun login(request: LoginRequest): ApiResult<AuthResponse> {
        logins += request
        pass()
        return loginResult
    }

    override suspend fun me(): ApiResult<UserDto> = ApiResult.Ok(ERWAN)

    override suspend fun trips(): ApiResult<List<TripSummaryDto>> {
        tripsCalls++
        pass()
        return tripsResults.removeFirstOrNull() ?: ApiResult.Ok(emptyList())
    }

    override suspend fun createTrip(request: CreateTripRequest): ApiResult<TripDetailDto> {
        createdTrips += request
        pass()
        return createTripResult(request)
    }
}

class FakeSessionStore : SessionStore {
    private val mutable = MutableStateFlow<SessionState>(SessionState.SignedOut())
    override val state: StateFlow<SessionState> = mutable
    private var token: String? = null

    override fun token(): String? = token

    override suspend fun signIn(auth: AuthResponse) {
        token = auth.token
        mutable.value = SessionState.SignedIn(auth.user)
    }

    override suspend fun updateUser(user: UserDto) {
        mutable.value = SessionState.SignedIn(user)
    }

    override suspend fun signOut() {
        token = null
        mutable.value = SessionState.SignedOut()
    }

    override suspend fun expire(refusedToken: String) {
        if (refusedToken == token) {
            token = null
            mutable.value = SessionState.SignedOut(expired = true)
        }
    }
}
