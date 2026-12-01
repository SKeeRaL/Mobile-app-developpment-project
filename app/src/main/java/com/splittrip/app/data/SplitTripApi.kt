package com.splittrip.app.data

import com.splittrip.core.api.ApiJson
import com.splittrip.core.api.AuthResponse
import com.splittrip.core.api.CreateTripRequest
import com.splittrip.core.api.LoginRequest
import com.splittrip.core.api.RegisterRequest
import com.splittrip.core.api.TripDetailDto
import com.splittrip.core.api.TripSummaryDto
import com.splittrip.core.api.UserDto
import io.ktor.http.HttpMethod
import kotlinx.serialization.builtins.ListSerializer

/** The routes of SPEC 6 the app calls. Implemented over HTTP by [HttpSplitTripApi]; tests use a fake. */
interface SplitTripApi {
    suspend fun register(request: RegisterRequest): ApiResult<AuthResponse>
    suspend fun login(request: LoginRequest): ApiResult<AuthResponse>
    suspend fun me(): ApiResult<UserDto>
    suspend fun trips(): ApiResult<List<TripSummaryDto>>
    suspend fun createTrip(request: CreateTripRequest): ApiResult<TripDetailDto>
}

class HttpSplitTripApi(private val client: ApiClient) : SplitTripApi {
    override suspend fun register(request: RegisterRequest) = client.send(
        HttpMethod.Post, "/auth/register", AuthResponse.serializer(),
        ApiJson.encodeToString(RegisterRequest.serializer(), request), authenticated = false,
    )

    override suspend fun login(request: LoginRequest) = client.send(
        HttpMethod.Post, "/auth/login", AuthResponse.serializer(),
        ApiJson.encodeToString(LoginRequest.serializer(), request), authenticated = false,
    )

    override suspend fun me() = client.send(HttpMethod.Get, "/me", UserDto.serializer())

    override suspend fun trips() = client.send(HttpMethod.Get, "/trips", ListSerializer(TripSummaryDto.serializer()))

    override suspend fun createTrip(request: CreateTripRequest) = client.send(
        HttpMethod.Post, "/trips", TripDetailDto.serializer(),
        ApiJson.encodeToString(CreateTripRequest.serializer(), request),
    )
}
