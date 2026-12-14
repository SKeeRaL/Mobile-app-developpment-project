package com.splittrip.server.expenses

import com.splittrip.core.Category
import com.splittrip.core.Currency
import com.splittrip.core.ExpenseCalculator
import com.splittrip.core.RateConverter
import com.splittrip.core.RateSource
import com.splittrip.core.SplitCalculator
import com.splittrip.core.SplitSpec
import com.splittrip.core.Validated
import com.splittrip.core.api.ExpenseDto
import com.splittrip.core.api.ExpenseRequest
import com.splittrip.core.api.ExpenseSplitDto
import com.splittrip.server.db.Timestamps
import com.splittrip.server.db.isId
import com.splittrip.server.db.newId
import com.splittrip.server.db.tx
import com.splittrip.server.http.ApiException
import com.splittrip.server.http.Limits
import com.splittrip.server.http.describe
import com.splittrip.server.http.toApiException
import com.splittrip.server.http.validate
import com.splittrip.server.rates.Quote
import com.splittrip.server.rates.RateService
import com.splittrip.server.rates.normalizedRate
import com.splittrip.server.trips.Membership
import com.splittrip.server.trips.TripRepository
import com.splittrip.server.trips.requireMembership
import org.jetbrains.exposed.v1.jdbc.Database
import java.math.BigDecimal
import java.time.Clock

/**
 * Expenses (SPEC 4.3–4.4, 5, 6). The shares, the conversion and the rounding are computed by `:core`
 * ([ExpenseCalculator]); the rate is snapshotted with the expense and never recomputed afterwards.
 */
class ExpenseService(private val db: Database, private val rates: RateService, private val clock: Clock) {

    suspend fun list(userId: String, tripId: String): List<ExpenseDto> = db.tx {
        requireMembership(tripId, userId)
        ExpenseRepository.list(tripId)
    }

    suspend fun get(userId: String, tripId: String, expenseId: String): ExpenseDto = db.tx {
        requireMembership(tripId, userId)
        findOr404(tripId, expenseId)
    }

    suspend fun create(userId: String, tripId: String, request: ExpenseRequest): ExpenseDto {
        val input = checkRequest(request)
        val requestId = request.clientRequestId
        validate { check(requestId == null || isId(requestId), "clientRequestId", "Use a lower-case UUID") }
        // A repeat of a request that already went through answers with what it created, before any rate lookup.
        val (base, replay) = db.tx {
            val trip = requireMembership(tripId, userId).trip
            trip.baseCurrency to requestId?.let { replayOf(tripId, userId, it) }
        }
        if (replay != null) return replay
        val quote = input.rateOverride?.let { Quote(it, RateSource.MANUAL) } ?: rates.quote(request.currency, base)
        val now = Timestamps.now(clock)
        return db.tx {
            val membership = requireMembership(tripId, userId)
            requireSameBase(membership, base)
            if (ExpenseRepository.count(tripId) >= Limits.EXPENSES_PER_TRIP) {
                throw ApiException.conflict("TOO_MANY_EXPENSES", "A trip holds at most ${Limits.EXPENSES_PER_TRIP} expenses")
            }
            requireTripParticipants(tripId, request.paidByParticipantId, input.spec.participants)
            requestId?.let { id -> replayOf(tripId, userId, id)?.let { return@tx it } }
            val expense = build(
                id = requestId ?: newId(), tripId = tripId, request = request, input = input, base = base, quote = quote,
                createdByUserId = userId, createdAt = now, updatedAt = now,
            )
            ExpenseRepository.insert(expense)
            expense
        }
    }

    /**
     * Replaces an expense (creator or owner). The rate is re-snapshotted only when the currency or the date changes, or
     * when a manual rate is given; otherwise the stored rate and source are kept (SPEC 6).
     */
    suspend fun update(userId: String, tripId: String, expenseId: String, request: ExpenseRequest): ExpenseDto {
        val input = checkRequest(request)
        val (base, existing) = db.tx {
            val membership = requireMembership(tripId, userId)
            val existing = findOr404(tripId, expenseId)
            membership.requireCreatorOrOwner(existing.createdByUserId)
            membership.trip.baseCurrency to existing
        }
        val quote = when {
            input.rateOverride != null -> Quote(input.rateOverride, RateSource.MANUAL)
            request.currency != existing.currency || request.spentOn != existing.spentOn -> rates.quote(request.currency, base)
            else -> Quote(BigDecimal(existing.rate), existing.rateSource)
        }
        val now = Timestamps.now(clock)
        return db.tx {
            val membership = requireMembership(tripId, userId)
            requireSameBase(membership, base)
            val current = findOr404(tripId, expenseId)
            membership.requireCreatorOrOwner(current.createdByUserId)
            // Optimistic locking: the client says which version it edited; a save by someone else since then wins.
            if (request.expectedUpdatedAt != null && request.expectedUpdatedAt != current.updatedAt) {
                throw ApiException.conflict(
                    "EXPENSE_STALE",
                    "Someone changed this expense after you opened it. Reload it to see their change, then edit again.",
                )
            }
            // Whole-content comparison: timestamps alone have only millisecond precision.
            if (current != existing) {
                throw ApiException.conflict("EXPENSE_CHANGED", "Someone changed this expense meanwhile; reload it and try again")
            }
            requireTripParticipants(tripId, request.paidByParticipantId, input.spec.participants)
            val expense = build(
                id = current.id, tripId = tripId, request = request, input = input, base = base, quote = quote,
                createdByUserId = current.createdByUserId, createdAt = current.createdAt, updatedAt = now,
            )
            ExpenseRepository.update(expense)
            expense
        }
    }

    /**
     * The expense a repeated create already made: same id, same trip, same author. An id used by anything else is refused
     * (`409 REQUEST_ID_TAKEN`) rather than revealing or touching it.
     */
    private fun replayOf(tripId: String, userId: String, requestId: String): ExpenseDto? {
        val found = ExpenseRepository.findAnywhere(requestId) ?: return null
        if (found.tripId != tripId || found.createdByUserId != userId) {
            throw ApiException.conflict("REQUEST_ID_TAKEN", "This request id is already used; make a new one")
        }
        return found
    }

    suspend fun delete(userId: String, tripId: String, expenseId: String) = db.tx {
        val membership = requireMembership(tripId, userId)
        val expense = findOr404(tripId, expenseId)
        membership.requireCreatorOrOwner(expense.createdByUserId)
        ExpenseRepository.delete(expense.id)
    }

    /** A request that passed every check that needs no database. */
    private class CheckedRequest(
        val title: String,
        val note: String?,
        val spec: SplitSpec,
        val rateOverride: BigDecimal?,
        val customCategory: String?,
    )

    private fun checkRequest(request: ExpenseRequest): CheckedRequest {
        val title = request.title.trim()
        val note = request.note?.trim()?.takeIf { it.isNotEmpty() }
        val customCategory = request.customCategory?.trim()
        val rateOverride = request.rateOverride?.trim()?.let(RateConverter::parseRate)
        val spec = SplitCalculator.specOf(request.mode, request.splits.map { it.participantId to it.value })
        validate {
            check(Limits.isName(title, Limits.TITLE_MAX), "title", "Enter a title of 1 to ${Limits.TITLE_MAX} characters")
            check(
                customCategory == null || Limits.isName(customCategory, Limits.CATEGORY_MAX),
                "customCategory", "Name the category in 1 to ${Limits.CATEGORY_MAX} characters",
            )
            check(customCategory == null || request.category == Category.OTHER, "customCategory", "A custom category goes with the category OTHER")
            check(note == null || Limits.isNoteLength(note), "note", "Notes have at most ${Limits.NOTE_MAX} characters")
            check(note == null || Limits.isNoteText(note), "note", "Notes cannot contain control characters")
            check(Limits.parseDate(request.spentOn) != null, "spentOn", "Use the format yyyy-MM-dd")
            check(request.rateOverride == null || rateOverride != null, "rateOverride", "Write the rate as a decimal number, e.g. 1480.55")
            check(isId(request.paidByParticipantId), "paidByParticipantId", "Unknown person")
            check(request.splits.size <= Limits.PARTICIPANTS_PER_TRIP, "splits", "Too many people")
            check(request.splits.all { isId(it.participantId) }, "splits", "Unknown person")
            spec.errorOrNull()?.let { check(false, it.field, it.describe()) }
        }
        return CheckedRequest(title, note, (spec as Validated.Valid).value, rateOverride?.normalizedRate(), customCategory)
    }

    private fun build(
        id: String,
        tripId: String,
        request: ExpenseRequest,
        input: CheckedRequest,
        base: Currency,
        quote: Quote,
        createdByUserId: String,
        createdAt: String,
        updatedAt: String,
    ): ExpenseDto {
        val computed = when (
            val result = ExpenseCalculator.compute(
                request.amountMinor, request.currency, base, quote.rate, request.mode, input.spec.participants, input.spec.inputs,
            )
        ) {
            is Validated.Invalid -> throw result.error.toApiException()
            is Validated.Valid -> result.value
        }
        return ExpenseDto(
            id = id,
            tripId = tripId,
            title = input.title,
            category = request.category,
            amountMinor = request.amountMinor,
            currency = request.currency,
            rate = quote.rate.toPlainString(),
            rateSource = quote.source,
            baseAmountMinor = computed.baseTotalMinor,
            paidByParticipantId = request.paidByParticipantId,
            mode = request.mode,
            splits = computed.sharesMinor.map { (participantId, share) ->
                ExpenseSplitDto(participantId, input.spec.inputs?.get(participantId), share, computed.baseSharesMinor.getValue(participantId))
            },
            spentOn = request.spentOn,
            note = input.note,
            createdByUserId = createdByUserId,
            createdAt = createdAt,
            updatedAt = updatedAt,
            customCategory = input.customCategory,
        )
    }

    private fun requireTripParticipants(tripId: String, paidBy: String, sharedBy: List<String>) {
        val ids = TripRepository.participants(tripId).map { it.id }.toSet()
        validate {
            check(paidBy in ids, "paidByParticipantId", "Not a person of this trip")
            check(ids.containsAll(sharedBy), "splits", "Not a person of this trip")
        }
    }

    /** The base currency was read before the rate lookup; it can only have changed if the trip had no expense yet. */
    private fun requireSameBase(membership: Membership, base: Currency) {
        if (membership.trip.baseCurrency != base) {
            throw ApiException.conflict("TRIP_CHANGED", "The trip's base currency just changed; try again")
        }
    }

    private fun findOr404(tripId: String, expenseId: String): ExpenseDto =
        (if (isId(expenseId)) ExpenseRepository.find(tripId, expenseId) else null) ?: throw ApiException.notFound("Expense not found")
}
