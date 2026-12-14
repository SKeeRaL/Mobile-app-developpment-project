package com.splittrip.app.testing

import com.splittrip.app.data.ApiError
import com.splittrip.app.data.ApiResult
import com.splittrip.app.data.SessionState
import com.splittrip.app.data.SessionStore
import com.splittrip.app.data.SplitTripApi
import com.splittrip.core.Category
import com.splittrip.core.Currency
import com.splittrip.core.Money
import com.splittrip.core.RateSource
import com.splittrip.core.SettlementStrategy
import com.splittrip.core.SplitMode
import com.splittrip.core.api.AuthResponse
import com.splittrip.core.api.BalanceDto
import com.splittrip.core.api.BalancesResponse
import com.splittrip.core.api.CategoryTotalDto
import com.splittrip.core.api.ChangePasswordRequest
import com.splittrip.core.api.CreateTripRequest
import com.splittrip.core.api.DeleteAccountRequest
import com.splittrip.core.api.ExpenseDto
import com.splittrip.core.api.ExpenseRequest
import com.splittrip.core.api.ExpenseSplitDto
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
import com.splittrip.core.api.TransferDto
import com.splittrip.core.api.TripDetailDto
import com.splittrip.core.api.TripSummaryDto
import com.splittrip.core.api.UpdateMeRequest
import com.splittrip.core.api.UpdateTripRequest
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

const val NOW = "2026-03-14T10:00:00.000Z"
const val P_ERWAN = "a1"
const val P_NOAH = "b2"
const val P_RIJUN = "c3"
const val NOAH_USER = "u2"

val JEJU = TripDetailDto(
    id = "t1", name = "Jeju weekend", baseCurrency = Currency.KRW, startDate = "2026-03-12", endDate = "2026-03-15",
    ownerUserId = ERWAN.id, inviteCode = "K7QM2XPA", archived = false, createdAt = NOW,
    participants = listOf(ParticipantDto(P_ERWAN, "Erwan", ERWAN.id), ParticipantDto(P_NOAH, "Noah", NOAH_USER), ParticipantDto(P_RIJUN, "리쥔이")),
)

/** An EQUAL expense of the Jeju trip shared by the three people (shares computed like the server). */
fun jejuExpense(id: String, title: String, category: Category, amount: Long, payer: String, day: String): ExpenseDto {
    val shares = Money.distribute(amount, mapOf(P_ERWAN to 1L, P_NOAH to 1L, P_RIJUN to 1L))
    return ExpenseDto(
        id = id, tripId = "t1", title = title, category = category, amountMinor = amount, currency = Currency.KRW, rate = "1",
        rateSource = RateSource.NONE, baseAmountMinor = amount, paidByParticipantId = payer, mode = SplitMode.EQUAL,
        splits = shares.map { (p, s) -> ExpenseSplitDto(p, null, s, s) }, spentOn = day, note = null,
        createdByUserId = ERWAN.id, createdAt = NOW, updatedAt = NOW,
    )
}

val JEJU_TAXI = jejuExpense("e1", "Taxi from the airport", Category.TRANSPORT, 30_000, P_ERWAN, "2026-03-12")
val JEJU_DINNER = jejuExpense("e2", "Black pork dinner", Category.FOOD, 60_000, P_NOAH, "2026-03-13")
val JEJU_HOTEL = jejuExpense("e3", "Hotel, two nights", Category.LODGING, 120_000, P_RIJUN, "2026-03-13")

fun tripDetail(id: String, request: CreateTripRequest) = TripDetailDto(
    id = id, name = request.name, baseCurrency = request.baseCurrency, startDate = request.startDate, endDate = request.endDate,
    ownerUserId = ERWAN.id, inviteCode = "K7QM2XPA", archived = false, createdAt = "2026-12-01T00:00:00.000Z",
    participants = emptyList(),
)

/**
 * Scriptable fake: each route answers with the next queued result (or the default). [gate], when set, suspends the next
 * call until completed, to observe in-flight states. Writes are recorded in [calls] as "METHOD path" plus their bodies.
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

    // Trip screen reads (see `TripRepository.snapshot`) — set by `jeju()`.
    var tripAnswer: ApiResult<TripDetailDto> = ApiResult.Err(ApiError.NotFound)
    var expensesAnswer: ApiResult<List<ExpenseDto>> = ApiResult.Ok(emptyList())
    var balancesAnswer: ApiResult<BalancesResponse> = ApiResult.Ok(BalancesResponse(Currency.KRW, emptyList()))
    var settlementAnswer: ApiResult<SettlementDto> =
        ApiResult.Ok(SettlementDto(Currency.KRW, SettlementStrategy.OPTIMAL, emptyList(), 0, 0))
    var paymentsAnswer: ApiResult<List<PaymentDto>> = ApiResult.Ok(emptyList())
    var summaryAnswer: ApiResult<SummaryDto> = ApiResult.Ok(SummaryDto(Currency.KRW, 0, emptyList()))
    var snapshotCalls = 0

    /** Answer of every write route below; `null` = success with a plausible body. */
    var writeError: ApiError? = null
    val calls = mutableListOf<String>()
    val bodies = mutableListOf<Any>()

    var ratesAnswer: ApiResult<RatesDto> =
        ApiResult.Ok(RatesDto(Currency.KRW, "2026-03-14T00:00:00.000Z", RateSource.LIVE, mapOf("EUR" to "1475.5", "USD" to "1380")))
    var expenseAnswer: ApiResult<ExpenseDto> = ApiResult.Err(ApiError.NotFound)
    var joinPreviewAnswer: ApiResult<JoinPreviewDto> = ApiResult.Err(ApiError.NotFound)

    private suspend fun pass() {
        gate?.let {
            gate = null
            it.await()
        }
    }

    private suspend fun <T> write(call: String, body: Any?, ok: () -> T): ApiResult<T> {
        calls += call
        body?.let { bodies += it }
        pass()
        return writeError?.let { ApiResult.Err(it) } ?: ApiResult.Ok(ok())
    }

    private suspend fun <T> read(answer: ApiResult<T>): ApiResult<T> {
        pass()
        return answer
    }

    override suspend fun updateMe(request: UpdateMeRequest) = write("PATCH /me", request) {
        ERWAN.copy(displayName = request.displayName ?: ERWAN.displayName, locale = request.locale ?: ERWAN.locale)
    }

    override suspend fun changePassword(request: ChangePasswordRequest) =
        write("POST /me/password", request) { AuthResponse("tok-2", ERWAN) }

    override suspend fun deleteAccount(request: DeleteAccountRequest) = write("DELETE /me", request) { }

    override suspend fun trip(tripId: String): ApiResult<TripDetailDto> {
        snapshotCalls++
        return read(tripAnswer)
    }

    override suspend fun updateTrip(tripId: String, request: UpdateTripRequest) =
        write("PATCH /trips/$tripId", request) { (tripAnswer as ApiResult.Ok).value.copy(name = request.name ?: "") }

    override suspend fun deleteTrip(tripId: String) = write("DELETE /trips/$tripId", null) { }

    override suspend fun joinPreview(request: JoinPreviewRequest): ApiResult<JoinPreviewDto> {
        calls += "POST /trips/join/preview"
        bodies += request
        return read(joinPreviewAnswer)
    }

    override suspend fun join(request: JoinTripRequest) =
        write("POST /trips/join", request) { tripDetail("t-joined", CreateTripRequest("Joined", Currency.KRW)) }

    override suspend fun rotateInviteCode(tripId: String) =
        write("POST /trips/$tripId/invite-code", null) { (tripAnswer as ApiResult.Ok).value.copy(inviteCode = "NEWCODE2") }

    override suspend fun addParticipant(tripId: String, request: ParticipantRequest) =
        write("POST /trips/$tripId/participants", request) { ParticipantDto("p-new", request.name) }

    override suspend fun renameParticipant(tripId: String, participantId: String, request: ParticipantRequest) =
        write("PATCH /trips/$tripId/participants/$participantId", request) { ParticipantDto(participantId, request.name) }

    override suspend fun removeParticipant(tripId: String, participantId: String) =
        write("DELETE /trips/$tripId/participants/$participantId", null) { }

    override suspend fun expenses(tripId: String) = read(expensesAnswer)

    override suspend fun expense(tripId: String, expenseId: String) = read(expenseAnswer)

    override suspend fun createExpense(tripId: String, request: ExpenseRequest) =
        write("POST /trips/$tripId/expenses", request) { (expenseAnswer as? ApiResult.Ok)?.value ?: JEJU_TAXI }

    override suspend fun updateExpense(tripId: String, expenseId: String, request: ExpenseRequest) =
        write("PUT /trips/$tripId/expenses/$expenseId", request) { (expenseAnswer as? ApiResult.Ok)?.value ?: JEJU_TAXI }

    override suspend fun deleteExpense(tripId: String, expenseId: String) =
        write("DELETE /trips/$tripId/expenses/$expenseId", null) { }

    override suspend fun balances(tripId: String) = read(balancesAnswer)

    override suspend fun settlement(tripId: String) = read(settlementAnswer)

    override suspend fun summary(tripId: String) = read(summaryAnswer)

    override suspend fun payments(tripId: String) = read(paymentsAnswer)

    override suspend fun createPayment(tripId: String, request: PaymentRequest) = write("POST /trips/$tripId/payments", request) {
        PaymentDto("pay-new", tripId, request.fromParticipantId, request.toParticipantId, request.amountMinor, null, ERWAN.id, NOW)
    }

    override suspend fun deletePayment(tripId: String, paymentId: String) =
        write("DELETE /trips/$tripId/payments/$paymentId", null) { }

    override suspend fun rates(base: Currency) = read(ratesAnswer)

    var exportAnswer: ApiResult<String> = ApiResult.Ok("")
    override suspend fun exportCsv(tripId: String) = read(exportAnswer)

    /** The Jeju trip of the vectors (SPEC 10): taxi 30,000 by Erwan, dinner 60,000 by Noah, hotel 120,000 by 리쥔이. */
    fun jeju() {
        tripAnswer = ApiResult.Ok(JEJU)
        expensesAnswer = ApiResult.Ok(listOf(JEJU_HOTEL, JEJU_DINNER, JEJU_TAXI))
        balancesAnswer = ApiResult.Ok(
            BalancesResponse(
                Currency.KRW,
                listOf(BalanceDto(P_ERWAN, "Erwan", -40_000), BalanceDto(P_NOAH, "Noah", -10_000), BalanceDto(P_RIJUN, "리쥔이", 50_000)),
            ),
        )
        settlementAnswer = ApiResult.Ok(
            SettlementDto(
                Currency.KRW, SettlementStrategy.OPTIMAL,
                listOf(TransferDto(P_ERWAN, P_RIJUN, 40_000), TransferDto(P_NOAH, P_RIJUN, 10_000)), naiveCount = 6, savedCount = 4,
            ),
        )
        paymentsAnswer = ApiResult.Ok(emptyList())
        summaryAnswer = ApiResult.Ok(
            SummaryDto(
                Currency.KRW, 210_000,
                listOf(
                    CategoryTotalDto(Category.LODGING, 120_000), CategoryTotalDto(Category.FOOD, 60_000),
                    CategoryTotalDto(Category.TRANSPORT, 30_000),
                ),
            ),
        )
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
