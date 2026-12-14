package com.splittrip.app.data

import com.splittrip.app.model.Balance
import com.splittrip.app.model.Currency
import com.splittrip.app.model.Expense
import com.splittrip.app.model.Member
import com.splittrip.app.model.Payment
import com.splittrip.app.model.RecordedPayment
import com.splittrip.app.model.Settlement
import com.splittrip.app.model.SplitMode
import com.splittrip.app.model.Trip
import com.splittrip.app.model.User
import com.splittrip.core.SettlementStrategy
import com.splittrip.core.api.CreateTripRequest
import com.splittrip.core.api.ExpenseDto
import com.splittrip.core.api.ExpenseRequest
import com.splittrip.core.api.JoinPreviewRequest
import com.splittrip.core.api.JoinTripRequest
import com.splittrip.core.api.ParticipantRequest
import com.splittrip.core.api.PaymentRequest
import com.splittrip.core.api.SplitInputDto
import com.splittrip.core.api.TripDetailDto
import com.splittrip.core.api.UpdateTripRequest
import com.splittrip.core.api.UserDto
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Where the app keeps the user's home currency (a device preference: the server has no such field). */
interface HomeCurrencyStore {
    fun get(): Currency
    fun set(currency: Currency)
}

class InMemoryHomeCurrencyStore(private var value: Currency = Currency.KRW) : HomeCurrencyStore {
    override fun get() = value
    override fun set(currency: Currency) {
        value = currency
    }
}

/**
 * [SplitTripRepository] over our Ktor server (SPEC 6). The screens keep working with the UI models of
 * `model/Models.kt`; this class converts them to and from the shared wire format of `:core`.
 *
 * Money stays exact on the way to the server: split values become integers (minor units, basis points, shares) and
 * the server computes and stores every share, base amount and rate. After each change the trip is read back, so the
 * screens always show what the server stored.
 */
class ApiRepository(
    private val api: SplitTripApi,
    private val session: SessionStore,
    private val homeCurrency: HomeCurrencyStore,
    private val zone: ZoneId = ZoneId.systemDefault(),
) : SplitTripRepository {
    private val auth = AuthRepository(api, session)
    private val profile = ProfileRepository(api, session)

    // ----- Login and user management -----

    override suspend fun currentUser(): User? =
        when (val state = session.state.first { it !is SessionState.Loading }) {
            is SessionState.SignedIn -> state.user.toUser()
            else -> null
        }

    override suspend fun signIn(email: String, password: String): User =
        auth.login(email, password).orThrow(signingIn = true).user.toUser()

    override suspend fun signUp(name: String, email: String, password: String, homeCurrency: Currency): User {
        val result = auth.register(email, password, name).orThrow(signingIn = true)
        this.homeCurrency.set(homeCurrency)
        return result.user.toUser()
    }

    override suspend fun signOut() = profile.logout()

    override suspend fun updateProfile(name: String, homeCurrency: Currency): User {
        val user = profile.updateName(name).orThrow()
        this.homeCurrency.set(homeCurrency)
        return user.toUser()
    }

    // ----- Trips -----

    override suspend fun trips(): List<Trip> = coroutineScope {
        api.trips().orThrow().map { async { trip(it.id) } }.awaitAll()
    }

    override suspend fun createTrip(name: String, baseCurrency: Currency): Trip =
        api.createTrip(CreateTripRequest(name.trim(), baseCurrency.core)).orThrow().toTrip(emptyList())

    override suspend fun renameTrip(tripId: String, name: String): Trip {
        api.updateTrip(tripId, UpdateTripRequest(name = name.trim())).orThrow()
        return trip(tripId)
    }

    override suspend fun deleteTrip(tripId: String) = api.deleteTrip(tripId).orThrow()

    /**
     * Joins with the invite code. When the owner already added a person with this account's name who has no account
     * yet, the user takes that place (and its expenses) instead of appearing twice.
     */
    override suspend fun joinTrip(code: String): Trip {
        val normalized = code.trim().uppercase()
        val preview = api.joinPreview(JoinPreviewRequest(normalized)).orThrow()
        val myName = (session.state.value as? SessionState.SignedIn)?.user?.displayName?.trim()
        val claim = if (preview.myParticipantId != null || myName == null) {
            null
        } else {
            preview.participants.singleOrNull { !it.linked && it.name.trim().equals(myName, ignoreCase = true) }?.id
        }
        val joined = api.join(JoinTripRequest(normalized, claim)).orThrow()
        return trip(joined.id)
    }

    // ----- Members -----

    /** The server knows people by name only; [email] is not sent (friends join with the trip's invite code). */
    override suspend fun inviteMember(tripId: String, name: String, email: String?): Trip {
        api.addParticipant(tripId, ParticipantRequest(name.trim())).orThrow()
        return trip(tripId)
    }

    override suspend fun removeMember(tripId: String, memberId: String): Trip {
        api.removeParticipant(tripId, memberId).orThrow()
        return trip(tripId)
    }

    // ----- Expenses -----

    override suspend fun saveExpense(tripId: String, expense: Expense): Trip {
        val request = expense.toRequest()
        if (expense.id.isBlank()) {
            api.createExpense(tripId, request).orThrow()
        } else {
            api.updateExpense(tripId, expense.id, request).orThrow()
        }
        return trip(tripId)
    }

    override suspend fun deleteExpense(tripId: String, expenseId: String): Trip {
        api.deleteExpense(tripId, expenseId).orThrow()
        return trip(tripId)
    }

    /** Today's rate as the server sees it (live, cached or fallback). The server snapshots it again on save. */
    override suspend fun exchangeRate(from: Currency, to: Currency): Double {
        if (from == to) return 1.0
        val rates = api.rates(to.core).orThrow()
        return rates.rates[from.name]?.toDouble() ?: throw IllegalStateException("No rate for ${from.name} right now")
    }

    // ----- Settle up -----

    override suspend fun settle(tripId: String): Settlement = coroutineScope {
        val detail = async { api.trip(tripId).orThrow() }
        val balances = async { api.balances(tripId).orThrow() }
        val plan = async { api.settlement(tripId).orThrow() }
        val recorded = async { api.payments(tripId).orThrow() }
        val members = detail.await().participants.associate { it.id to Member(it.id, it.name, userId = it.userId) }
        fun member(id: String) = members[id] ?: Member(id, "?")
        Settlement(
            balances = balances.await().balances.map { Balance(member(it.participantId), it.netMinor) }
                .sortedByDescending { it.netMinor },
            payments = plan.await().transfers.map { Payment(member(it.fromParticipantId), member(it.toParticipantId), it.amountMinor) },
            naivePaymentCount = plan.await().naiveCount,
            recorded = recorded.await().map {
                RecordedPayment(
                    id = it.id,
                    from = member(it.fromParticipantId),
                    to = member(it.toParticipantId),
                    amountMinor = it.amountMinor,
                    createdAtMillis = runCatching { Instant.parse(it.createdAt).toEpochMilli() }.getOrDefault(0L),
                )
            }.sortedByDescending { it.createdAtMillis },
            optimal = plan.await().strategy == SettlementStrategy.OPTIMAL,
        )
    }

    override suspend fun recordPayment(tripId: String, fromId: String, toId: String, amountMinor: Long, requestId: String?) {
        api.createPayment(tripId, PaymentRequest(fromId, toId, amountMinor, clientRequestId = requestId)).orThrow()
    }

    override suspend fun exportCsv(tripId: String): String = api.exportCsv(tripId).orThrow()

    override suspend fun deletePayment(tripId: String, paymentId: String) {
        api.deletePayment(tripId, paymentId).orThrow()
    }

    // ----- Conversions -----

    /** The trip, its expenses and the signed-in user's balance (for the trips list), read together. */
    override suspend fun trip(tripId: String): Trip = coroutineScope {
        val detail = async { api.trip(tripId).orThrow() }
        val expenses = async { api.expenses(tripId).orThrow() }
        val balances = async { api.balances(tripId).orThrow() }
        val trip = detail.await().toTrip(expenses.await())
        val me = (session.state.value as? SessionState.SignedIn)?.user?.id
        val mine = trip.memberOf(me)?.id
        trip.copy(myNetMinor = balances.await().balances.firstOrNull { it.participantId == mine }?.netMinor)
    }

    private fun UserDto.toUser() = User(id, displayName, email, homeCurrency.get())

    private fun TripDetailDto.toTrip(expenses: List<ExpenseDto>): Trip {
        val base = Currency.valueOf(baseCurrency.name)
        return Trip(
            id = id,
            name = name,
            baseCurrency = base,
            members = participants.map { Member(it.id, it.name, userId = it.userId) },
            expenses = expenses.map { it.toExpense() },
            ownerUserId = ownerUserId,
            inviteCode = inviteCode,
        )
    }

    private fun ExpenseDto.toExpense(): Expense {
        val currency = Currency.valueOf(currency.name)
        val mode = SplitMode.valueOf(mode.name)
        val values = splits.associate { split ->
            split.participantId to when (mode) {
                SplitMode.EQUAL -> 1.0
                SplitMode.EXACT -> BigDecimal.valueOf(split.value ?: 0).movePointLeft(currency.decimals).toDouble()
                SplitMode.PERCENT -> BigDecimal.valueOf(split.value ?: 0).movePointLeft(2).toDouble()
                SplitMode.SHARES -> (split.value ?: 0).toDouble()
            }
        }
        return Expense(
            id = id,
            title = title,
            amountMinor = amountMinor,
            currency = currency,
            payerId = paidByParticipantId,
            splitMode = mode,
            splitValues = values,
            rateToBase = rate.toDouble(),
            // Noon, so that the calendar day survives any time-zone shift when it is formatted.
            dateMillis = LocalDate.parse(spentOn).atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
            category = category,
            baseAmountMinor = baseAmountMinor,
            customCategory = customCategory,
            rateSource = rateSource,
            rateText = rate,
            baseShares = splits.associate { it.participantId to it.baseShareMinor },
            updatedAt = updatedAt,
            note = note,
        )
    }

    private fun Expense.toRequest(): ExpenseRequest {
        val inputs = SplitMath.inputs(splitMode, splitValues, currency.decimals)
            ?: throw IllegalArgumentException("Check the split values")
        return ExpenseRequest(
            title = title.trim(),
            category = category,
            amountMinor = amountMinor,
            currency = currency.core,
            paidByParticipantId = payerId,
            mode = com.splittrip.core.SplitMode.valueOf(splitMode.name),
            splits = inputs.map { (id, value) -> SplitInputDto(id, value) },
            spentOn = Instant.ofEpochMilli(dateMillis).atZone(zone).toLocalDate().toString(),
            rateOverride = rateOverride?.trim()?.takeIf { it.isNotEmpty() },
            customCategory = customCategory,
            expectedUpdatedAt = updatedAt,
            note = note?.trim()?.takeIf { it.isNotEmpty() },
            clientRequestId = requestId.takeIf { id.isBlank() },
        )
    }

    /** The value, or an exception whose message the screens show as is. */
    private fun <T> ApiResult<T>.orThrow(signingIn: Boolean = false): T = when (this) {
        is ApiResult.Ok -> value
        is ApiResult.Err -> throw when (val e = error) {
            ApiError.Unauthorized ->
                if (signingIn) IllegalArgumentException("Wrong email or password")
                else SessionExpiredException("Your session has ended. Please sign in again.")
            ApiError.Network -> IllegalStateException("Can't reach the SplitTrip server. Check your connection.")
            ApiError.Forbidden -> IllegalStateException("Only the trip's owner can do this.")
            ApiError.NotFound -> IllegalStateException("This no longer exists. It may have been deleted.")
            ApiError.RateLimited -> IllegalStateException("Too many attempts. Wait a minute and try again.")
            ApiError.Server -> IllegalStateException("The server had a problem. Try again.")
            is ApiError.Conflict -> IllegalStateException(e.message.ifBlank { "This conflicts with existing data." })
            is ApiError.Validation -> IllegalArgumentException(
                e.fields.values.firstOrNull() ?: e.message.ifBlank { "Check the form." },
            )
        }
    }
}
