package com.splittrip.app.data

import com.splittrip.core.Currency
import com.splittrip.core.api.ApiJson
import com.splittrip.core.api.AuthResponse
import com.splittrip.core.api.BalancesResponse
import com.splittrip.core.api.ChangePasswordRequest
import com.splittrip.core.api.CreateTripRequest
import com.splittrip.core.api.DeleteAccountRequest
import com.splittrip.core.api.ExpenseDto
import com.splittrip.core.api.ExpenseRequest
import com.splittrip.core.api.JoinPreviewDto
import com.splittrip.core.api.JoinPreviewRequest
import com.splittrip.core.api.JoinTripRequest
import com.splittrip.core.api.LoginRequest
import com.splittrip.core.api.ParticipantDto
import com.splittrip.core.api.ParticipantRequest
import com.splittrip.core.api.PaymentDto
import com.splittrip.core.api.PaymentRequest
import com.splittrip.core.api.RatesDto
import com.splittrip.core.api.RegisterRequest
import com.splittrip.core.api.SettlementDto
import com.splittrip.core.api.SummaryDto
import com.splittrip.core.api.TripDetailDto
import com.splittrip.core.api.TripSummaryDto
import com.splittrip.core.api.UpdateMeRequest
import com.splittrip.core.api.UpdateTripRequest
import com.splittrip.core.api.UserDto
import io.ktor.http.HttpMethod
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer

/** The routes of SPEC 6 the app calls. Implemented over HTTP by [HttpSplitTripApi]; tests use a fake. */
interface SplitTripApi {
    suspend fun register(request: RegisterRequest): ApiResult<AuthResponse>
    suspend fun login(request: LoginRequest): ApiResult<AuthResponse>
    suspend fun updateMe(request: UpdateMeRequest): ApiResult<UserDto>
    suspend fun changePassword(request: ChangePasswordRequest): ApiResult<AuthResponse>
    suspend fun deleteAccount(request: DeleteAccountRequest): ApiResult<Unit>

    suspend fun trips(): ApiResult<List<TripSummaryDto>>
    suspend fun createTrip(request: CreateTripRequest): ApiResult<TripDetailDto>
    suspend fun trip(tripId: String): ApiResult<TripDetailDto>
    suspend fun updateTrip(tripId: String, request: UpdateTripRequest): ApiResult<TripDetailDto>
    suspend fun deleteTrip(tripId: String): ApiResult<Unit>
    suspend fun joinPreview(request: JoinPreviewRequest): ApiResult<JoinPreviewDto>
    suspend fun join(request: JoinTripRequest): ApiResult<TripDetailDto>
    suspend fun rotateInviteCode(tripId: String): ApiResult<TripDetailDto>

    suspend fun addParticipant(tripId: String, request: ParticipantRequest): ApiResult<ParticipantDto>
    suspend fun renameParticipant(tripId: String, participantId: String, request: ParticipantRequest): ApiResult<ParticipantDto>
    suspend fun removeParticipant(tripId: String, participantId: String): ApiResult<Unit>

    suspend fun expenses(tripId: String): ApiResult<List<ExpenseDto>>
    suspend fun expense(tripId: String, expenseId: String): ApiResult<ExpenseDto>
    suspend fun createExpense(tripId: String, request: ExpenseRequest): ApiResult<ExpenseDto>
    suspend fun updateExpense(tripId: String, expenseId: String, request: ExpenseRequest): ApiResult<ExpenseDto>
    suspend fun deleteExpense(tripId: String, expenseId: String): ApiResult<Unit>

    suspend fun balances(tripId: String): ApiResult<BalancesResponse>
    suspend fun settlement(tripId: String): ApiResult<SettlementDto>
    suspend fun summary(tripId: String): ApiResult<SummaryDto>

    suspend fun payments(tripId: String): ApiResult<List<PaymentDto>>
    suspend fun createPayment(tripId: String, request: PaymentRequest): ApiResult<PaymentDto>
    suspend fun deletePayment(tripId: String, paymentId: String): ApiResult<Unit>

    suspend fun rates(base: Currency): ApiResult<RatesDto>
    suspend fun exportCsv(tripId: String): ApiResult<String>
}

/** Path segments are server-issued UUIDs and enum names: nothing to escape. */
class HttpSplitTripApi(private val client: ApiClient) : SplitTripApi {
    private fun <T> json(serializer: KSerializer<T>, value: T): String = ApiJson.encodeToString(serializer, value)

    override suspend fun register(request: RegisterRequest) = client.send(
        HttpMethod.Post, "/auth/register", AuthResponse.serializer(),
        json(RegisterRequest.serializer(), request), authenticated = false,
    )

    override suspend fun login(request: LoginRequest) = client.send(
        HttpMethod.Post, "/auth/login", AuthResponse.serializer(),
        json(LoginRequest.serializer(), request), authenticated = false,
    )

    override suspend fun updateMe(request: UpdateMeRequest) =
        client.send(HttpMethod.Patch, "/me", UserDto.serializer(), json(UpdateMeRequest.serializer(), request))

    override suspend fun changePassword(request: ChangePasswordRequest) = client.send(
        HttpMethod.Post, "/me/password", AuthResponse.serializer(), json(ChangePasswordRequest.serializer(), request),
    )

    override suspend fun deleteAccount(request: DeleteAccountRequest) =
        client.sendNoContent(HttpMethod.Delete, "/me", json(DeleteAccountRequest.serializer(), request))

    override suspend fun trips() = client.send(HttpMethod.Get, "/trips", ListSerializer(TripSummaryDto.serializer()))

    override suspend fun createTrip(request: CreateTripRequest) =
        client.send(HttpMethod.Post, "/trips", TripDetailDto.serializer(), json(CreateTripRequest.serializer(), request))

    override suspend fun trip(tripId: String) = client.send(HttpMethod.Get, "/trips/$tripId", TripDetailDto.serializer())

    override suspend fun updateTrip(tripId: String, request: UpdateTripRequest) = client.send(
        HttpMethod.Patch, "/trips/$tripId", TripDetailDto.serializer(), json(UpdateTripRequest.serializer(), request),
    )

    override suspend fun deleteTrip(tripId: String) = client.sendNoContent(HttpMethod.Delete, "/trips/$tripId")

    override suspend fun joinPreview(request: JoinPreviewRequest) = client.send(
        HttpMethod.Post, "/trips/join/preview", JoinPreviewDto.serializer(), json(JoinPreviewRequest.serializer(), request),
    )

    override suspend fun join(request: JoinTripRequest) =
        client.send(HttpMethod.Post, "/trips/join", TripDetailDto.serializer(), json(JoinTripRequest.serializer(), request))

    override suspend fun rotateInviteCode(tripId: String) =
        client.send(HttpMethod.Post, "/trips/$tripId/invite-code", TripDetailDto.serializer())

    override suspend fun addParticipant(tripId: String, request: ParticipantRequest) = client.send(
        HttpMethod.Post, "/trips/$tripId/participants", ParticipantDto.serializer(), json(ParticipantRequest.serializer(), request),
    )

    override suspend fun renameParticipant(tripId: String, participantId: String, request: ParticipantRequest) = client.send(
        HttpMethod.Patch, "/trips/$tripId/participants/$participantId", ParticipantDto.serializer(),
        json(ParticipantRequest.serializer(), request),
    )

    override suspend fun removeParticipant(tripId: String, participantId: String) =
        client.sendNoContent(HttpMethod.Delete, "/trips/$tripId/participants/$participantId")

    override suspend fun expenses(tripId: String) =
        client.send(HttpMethod.Get, "/trips/$tripId/expenses", ListSerializer(ExpenseDto.serializer()))

    override suspend fun expense(tripId: String, expenseId: String) =
        client.send(HttpMethod.Get, "/trips/$tripId/expenses/$expenseId", ExpenseDto.serializer())

    override suspend fun createExpense(tripId: String, request: ExpenseRequest) = client.send(
        HttpMethod.Post, "/trips/$tripId/expenses", ExpenseDto.serializer(), json(ExpenseRequest.serializer(), request),
    )

    override suspend fun updateExpense(tripId: String, expenseId: String, request: ExpenseRequest) = client.send(
        HttpMethod.Put, "/trips/$tripId/expenses/$expenseId", ExpenseDto.serializer(), json(ExpenseRequest.serializer(), request),
    )

    override suspend fun deleteExpense(tripId: String, expenseId: String) =
        client.sendNoContent(HttpMethod.Delete, "/trips/$tripId/expenses/$expenseId")

    override suspend fun balances(tripId: String) =
        client.send(HttpMethod.Get, "/trips/$tripId/balances", BalancesResponse.serializer())

    override suspend fun settlement(tripId: String) =
        client.send(HttpMethod.Get, "/trips/$tripId/settlement", SettlementDto.serializer())

    override suspend fun summary(tripId: String) = client.send(HttpMethod.Get, "/trips/$tripId/summary", SummaryDto.serializer())

    override suspend fun payments(tripId: String) =
        client.send(HttpMethod.Get, "/trips/$tripId/payments", ListSerializer(PaymentDto.serializer()))

    override suspend fun createPayment(tripId: String, request: PaymentRequest) = client.send(
        HttpMethod.Post, "/trips/$tripId/payments", PaymentDto.serializer(), json(PaymentRequest.serializer(), request),
    )

    override suspend fun deletePayment(tripId: String, paymentId: String) =
        client.sendNoContent(HttpMethod.Delete, "/trips/$tripId/payments/$paymentId")

    override suspend fun rates(base: Currency) = client.send(HttpMethod.Get, "/rates?base=${base.name}", RatesDto.serializer())

    override suspend fun exportCsv(tripId: String) = client.getText("/trips/$tripId/export.csv")
}
