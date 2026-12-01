package com.splittrip.server.trips

import com.splittrip.core.Currency
import com.splittrip.core.api.ParticipantDto
import com.splittrip.core.api.TripDetailDto
import com.splittrip.server.db.ExpenseSplitsTable
import com.splittrip.server.db.ExpensesTable
import com.splittrip.server.db.ParticipantsTable
import com.splittrip.server.db.PaymentsTable
import com.splittrip.server.db.TripsTable
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

data class TripRecord(
    val id: String,
    val name: String,
    val baseCurrency: Currency,
    val startDate: String?,
    val endDate: String?,
    val ownerUserId: String,
    val inviteCode: String,
    val archived: Boolean,
    val createdAt: String,
)

data class ParticipantRecord(
    val id: String,
    val tripId: String,
    val name: String,
    val userId: String?,
    val linkedAt: String?,
    val createdAt: String,
) {
    fun toDto() = ParticipantDto(id = id, name = name, userId = userId)
}

fun TripRecord.toDetailDto(participants: List<ParticipantRecord>) = TripDetailDto(
    id = id,
    name = name,
    baseCurrency = baseCurrency,
    startDate = startDate,
    endDate = endDate,
    ownerUserId = ownerUserId,
    inviteCode = inviteCode,
    archived = archived,
    createdAt = createdAt,
    participants = participants.map { it.toDto() },
)

/** Trip and participant persistence. Every function must run inside a transaction. */
object TripRepository {

    fun insertTrip(trip: TripRecord) {
        TripsTable.insert {
            it[id] = trip.id
            it[name] = trip.name
            it[baseCurrency] = trip.baseCurrency.name
            it[startDate] = trip.startDate
            it[endDate] = trip.endDate
            it[ownerUserId] = trip.ownerUserId
            it[inviteCode] = trip.inviteCode
            it[archived] = trip.archived
            it[createdAt] = trip.createdAt
        }
    }

    fun findTrip(tripId: String): TripRecord? =
        TripsTable.selectAll().where { TripsTable.id eq tripId }.firstOrNull()?.toTrip()

    fun findTripByInviteCode(code: String): TripRecord? =
        TripsTable.selectAll().where { TripsTable.inviteCode eq code }.firstOrNull()?.toTrip()

    fun inviteCodeExists(code: String): Boolean =
        TripsTable.select(TripsTable.id).where { TripsTable.inviteCode eq code }.any()

    /** Trips in which [userId] is a linked participant, newest first. */
    fun tripsOfUser(userId: String): List<TripRecord> =
        TripsTable.join(ParticipantsTable, JoinType.INNER, TripsTable.id, ParticipantsTable.tripId)
            .select(TripsTable.columns)
            .where { ParticipantsTable.userId eq userId }
            .orderBy(TripsTable.createdAt to SortOrder.DESC, TripsTable.id to SortOrder.ASC)
            .map { it.toTrip() }

    fun updateTrip(trip: TripRecord) {
        TripsTable.update({ TripsTable.id eq trip.id }) {
            it[name] = trip.name
            it[baseCurrency] = trip.baseCurrency.name
            it[startDate] = trip.startDate
            it[endDate] = trip.endDate
            it[archived] = trip.archived
        }
    }

    fun updateInviteCode(tripId: String, code: String) {
        TripsTable.update({ TripsTable.id eq tripId }) { it[inviteCode] = code }
    }

    /** Deletes the trip; participants, expenses (with their splits) and payments go with it (ON DELETE CASCADE). */
    fun deleteTrip(tripId: String) {
        TripsTable.deleteWhere { TripsTable.id eq tripId }
    }

    fun hasExpensesOrPayments(tripId: String): Boolean =
        ExpensesTable.select(ExpensesTable.id).where { ExpensesTable.tripId eq tripId }.any() ||
            PaymentsTable.select(PaymentsTable.id).where { PaymentsTable.tripId eq tripId }.any()

    // ------------------------------------------------------------ participants

    fun insertParticipant(participant: ParticipantRecord) {
        ParticipantsTable.insert {
            it[id] = participant.id
            it[tripId] = participant.tripId
            it[name] = participant.name
            it[userId] = participant.userId
            it[linkedAt] = participant.linkedAt
            it[createdAt] = participant.createdAt
        }
    }

    /** Participants of a trip in the order they were added. */
    fun participants(tripId: String): List<ParticipantRecord> =
        ParticipantsTable.selectAll().where { ParticipantsTable.tripId eq tripId }
            .orderBy(ParticipantsTable.seq to SortOrder.ASC)
            .map { it.toParticipant() }

    fun participantCount(tripId: String): Long =
        ParticipantsTable.select(ParticipantsTable.id).where { ParticipantsTable.tripId eq tripId }.count()

    fun findParticipant(tripId: String, participantId: String): ParticipantRecord? =
        ParticipantsTable.selectAll()
            .where { (ParticipantsTable.tripId eq tripId) and (ParticipantsTable.id eq participantId) }
            .firstOrNull()?.toParticipant()

    fun participantOfUser(tripId: String, userId: String): ParticipantRecord? =
        ParticipantsTable.selectAll()
            .where { (ParticipantsTable.tripId eq tripId) and (ParticipantsTable.userId eq userId) }
            .firstOrNull()?.toParticipant()

    fun renameParticipant(participantId: String, newName: String) {
        ParticipantsTable.update({ ParticipantsTable.id eq participantId }) { it[name] = newName }
    }

    fun linkParticipant(participantId: String, userId: String, at: String) {
        ParticipantsTable.update({ ParticipantsTable.id eq participantId }) {
            it[ParticipantsTable.userId] = userId
            it[linkedAt] = at
        }
    }

    fun deleteParticipant(participantId: String) {
        ParticipantsTable.deleteWhere { ParticipantsTable.id eq participantId }
    }

    /** True when an expense (as payer or in its split) or a payment references the participant. */
    fun participantInUse(participantId: String): Boolean =
        ExpensesTable.select(ExpensesTable.id).where { ExpensesTable.paidByParticipantId eq participantId }.any() ||
            ExpenseSplitsTable.select(ExpenseSplitsTable.expenseId)
                .where { ExpenseSplitsTable.participantId eq participantId }.any() ||
            PaymentsTable.select(PaymentsTable.id)
                .where { (PaymentsTable.fromParticipantId eq participantId) or (PaymentsTable.toParticipantId eq participantId) }
                .any()

    private fun ResultRow.toTrip() = TripRecord(
        id = this[TripsTable.id],
        name = this[TripsTable.name],
        baseCurrency = Currency.valueOf(this[TripsTable.baseCurrency]),
        startDate = this[TripsTable.startDate],
        endDate = this[TripsTable.endDate],
        ownerUserId = this[TripsTable.ownerUserId],
        inviteCode = this[TripsTable.inviteCode],
        archived = this[TripsTable.archived],
        createdAt = this[TripsTable.createdAt],
    )

    private fun ResultRow.toParticipant() = ParticipantRecord(
        id = this[ParticipantsTable.id],
        tripId = this[ParticipantsTable.tripId],
        name = this[ParticipantsTable.name],
        userId = this[ParticipantsTable.userId],
        linkedAt = this[ParticipantsTable.linkedAt],
        createdAt = this[ParticipantsTable.createdAt],
    )
}
