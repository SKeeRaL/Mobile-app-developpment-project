package com.splittrip.server.payments

import com.splittrip.core.Money
import com.splittrip.core.api.PaymentDto
import com.splittrip.core.api.PaymentRequest
import com.splittrip.server.db.PaymentsTable
import com.splittrip.server.db.Timestamps
import com.splittrip.server.db.isId
import com.splittrip.server.db.newId
import com.splittrip.server.db.tx
import com.splittrip.server.http.ApiException
import com.splittrip.server.http.Limits
import com.splittrip.server.http.describe
import com.splittrip.server.http.validate
import com.splittrip.server.trips.TripRepository
import com.splittrip.server.trips.requireMembership
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.time.Clock

/** Recorded settlement payments, in the trip base currency (SPEC 4.5–4.6). */
class PaymentService(private val db: Database, private val clock: Clock) {

    suspend fun list(userId: String, tripId: String): List<PaymentDto> = db.tx {
        requireMembership(tripId, userId)
        PaymentsTable.selectAll().where { PaymentsTable.tripId eq tripId }
            .orderBy(PaymentsTable.createdAt to SortOrder.DESC, PaymentsTable.id to SortOrder.DESC)
            .map { it.toPayment() }
    }

    suspend fun create(userId: String, tripId: String, request: PaymentRequest): PaymentDto {
        val note = request.note?.trim()?.takeIf { it.isNotEmpty() }
        validate {
            check(isId(request.fromParticipantId), "fromParticipantId", "Unknown person")
            check(isId(request.toParticipantId), "toParticipantId", "Unknown person")
            check(note == null || Limits.isNoteLength(note), "note", "Notes have at most ${Limits.NOTE_MAX} characters")
            check(note == null || Limits.isNoteText(note), "note", "Notes cannot contain control characters")
            Money.validatePayment(request.fromParticipantId, request.toParticipantId, request.amountMinor)
                ?.let { check(false, it.field, it.describe()) }
            val requestId = request.clientRequestId
            check(requestId == null || isId(requestId), "clientRequestId", "Use a lower-case UUID")
        }
        val now = Timestamps.now(clock)
        return db.tx {
            requireMembership(tripId, userId)
            // A repeat of a request that already went through answers with the payment it created (D-074).
            request.clientRequestId?.let { requestId ->
                PaymentsTable.selectAll().where { PaymentsTable.id eq requestId }.firstOrNull()?.toPayment()?.let { found ->
                    if (found.tripId != tripId || found.createdByUserId != userId) {
                        throw ApiException.conflict("REQUEST_ID_TAKEN", "This request id is already used; make a new one")
                    }
                    return@tx found
                }
            }
            val ids = TripRepository.participants(tripId).map { it.id }.toSet()
            validate {
                check(request.fromParticipantId in ids, "fromParticipantId", "Not a person of this trip")
                check(request.toParticipantId in ids, "toParticipantId", "Not a person of this trip")
            }
            val count = PaymentsTable.select(PaymentsTable.id).where { PaymentsTable.tripId eq tripId }.count()
            if (count >= Limits.PAYMENTS_PER_TRIP) {
                throw ApiException.conflict("TOO_MANY_PAYMENTS", "A trip holds at most ${Limits.PAYMENTS_PER_TRIP} payments")
            }
            val payment = PaymentDto(
                id = request.clientRequestId ?: newId(),
                tripId = tripId,
                fromParticipantId = request.fromParticipantId,
                toParticipantId = request.toParticipantId,
                amountMinor = request.amountMinor,
                note = note,
                createdByUserId = userId,
                createdAt = now,
            )
            PaymentsTable.insert {
                it[id] = payment.id
                it[PaymentsTable.tripId] = payment.tripId
                it[fromParticipantId] = payment.fromParticipantId
                it[toParticipantId] = payment.toParticipantId
                it[amountMinor] = payment.amountMinor
                it[PaymentsTable.note] = payment.note
                it[createdByUserId] = payment.createdByUserId
                it[createdAt] = payment.createdAt
            }
            payment
        }
    }

    /** The payment's creator or the trip owner (SPEC 5). */
    suspend fun delete(userId: String, tripId: String, paymentId: String) = db.tx {
        val membership = requireMembership(tripId, userId)
        val payment = (if (isId(paymentId)) find(tripId, paymentId) else null) ?: throw ApiException.notFound("Payment not found")
        membership.requireCreatorOrOwner(payment.createdByUserId)
        PaymentsTable.deleteWhere { PaymentsTable.id eq payment.id }
    }

    private fun find(tripId: String, paymentId: String): PaymentDto? =
        PaymentsTable.selectAll().where { (PaymentsTable.tripId eq tripId) and (PaymentsTable.id eq paymentId) }
            .firstOrNull()?.toPayment()

    private fun ResultRow.toPayment() = PaymentDto(
        id = this[PaymentsTable.id],
        tripId = this[PaymentsTable.tripId],
        fromParticipantId = this[PaymentsTable.fromParticipantId],
        toParticipantId = this[PaymentsTable.toParticipantId],
        amountMinor = this[PaymentsTable.amountMinor],
        note = this[PaymentsTable.note],
        createdByUserId = this[PaymentsTable.createdByUserId],
        createdAt = this[PaymentsTable.createdAt],
    )
}
