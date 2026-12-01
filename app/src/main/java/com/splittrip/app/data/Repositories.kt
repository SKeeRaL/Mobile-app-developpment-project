package com.splittrip.app.data

import com.splittrip.core.api.AuthResponse
import com.splittrip.core.api.CreateTripRequest
import com.splittrip.core.api.LoginRequest
import com.splittrip.core.api.RegisterRequest
import com.splittrip.core.api.TripDetailDto
import com.splittrip.core.api.TripSummaryDto

/** Log in / register / log out; a successful answer is stored as the session. */
class AuthRepository(private val api: SplitTripApi, private val session: SessionStore) {
    suspend fun login(email: String, password: String): ApiResult<AuthResponse> =
        api.login(LoginRequest(email.trim(), password)).alsoSignIn()

    suspend fun register(email: String, password: String, displayName: String): ApiResult<AuthResponse> =
        api.register(RegisterRequest(email.trim(), password, displayName.trim())).alsoSignIn()

    suspend fun logout() = session.signOut()

    private suspend fun ApiResult<AuthResponse>.alsoSignIn(): ApiResult<AuthResponse> {
        if (this is ApiResult.Ok) session.signIn(value)
        return this
    }
}

class TripRepository(private val api: SplitTripApi) {
    suspend fun trips(): ApiResult<List<TripSummaryDto>> = api.trips()

    suspend fun createTrip(request: CreateTripRequest): ApiResult<TripDetailDto> = api.createTrip(request)
}
