package com.splittrip.server.trips

import com.splittrip.core.api.CreateTripRequest
import com.splittrip.core.api.JoinPreviewDto
import com.splittrip.core.api.JoinPreviewParticipantDto
import com.splittrip.core.api.JoinPreviewRequest
import com.splittrip.core.api.JoinTripRequest
import com.splittrip.core.api.ParticipantDto
import com.splittrip.core.api.ParticipantRequest
import com.splittrip.core.api.TripDetailDto
import com.splittrip.core.api.TripSummaryDto
import com.splittrip.core.api.UpdateTripRequest
import com.splittrip.server.auth.RateLimiter
import com.splittrip.server.db.Timestamps
import com.splittrip.server.db.isId
import com.splittrip.server.db.newId
import com.splittrip.server.db.tx
import com.splittrip.server.http.ApiException
import com.splittrip.server.http.Limits
import com.splittrip.server.http.validate
import com.splittrip.server.ledger.LedgerRepository
import com.splittrip.server.users.UserRepository
import org.jetbrains.exposed.v1.jdbc.Database
import java.security.SecureRandom
import java.time.Clock
import java.time.LocalDate

/** Trips, participants, invite codes and joining (SPEC 5–6). */
class TripService(
    private val db: Database,
    private val clock: Clock,
    /** Join attempts per user: invite codes are short, so guessing must stay slow. */
    private val joinLimiter: RateLimiter = RateLimiter(clock, maxAttempts = 20),
    private val random: SecureRandom = SecureRandom(),
) {

    suspend fun list(userId: String): List<TripSummaryDto> = db.tx {
        TripRepository.tripsOfUser(userId).map { trip ->
            val participants = TripRepository.participants(trip.id)
            val me = participants.first { it.userId == userId }
            val ledger = LedgerRepository.load(trip.id, participants.map { it.id })
            TripSummaryDto(
                id = trip.id,
                name = trip.name,
                baseCurrency = trip.baseCurrency,
                startDate = trip.startDate,
                endDate = trip.endDate,
                memberCount = participants.size,
                totalMinor = ledger.totalMinor(),
                myNetMinor = ledger.nets().getValue(me.id),
                archived = trip.archived,
            )
        }
    }

    suspend fun create(userId: String, request: CreateTripRequest): TripDetailDto {
        val name = request.name.trim()
        val otherNames = request.participantNames.map { it.trim() }
        val startDate = request.startDate?.let(Limits::parseDate)
        val endDate = request.endDate?.let(Limits::parseDate)
        validate {
            check(Limits.isName(name), "name", "Enter a name of 1 to ${Limits.NAME_MAX} characters")
            check(request.startDate == null || startDate != null, "startDate", "Use the format yyyy-MM-dd")
            check(request.endDate == null || endDate != null, "endDate", "Use the format yyyy-MM-dd")
            check(datesInOrder(startDate, endDate), "endDate", "The end date must not be before the start date")
            check(otherNames.size < Limits.PARTICIPANTS_PER_TRIP, "participantNames", "A trip has at most ${Limits.PARTICIPANTS_PER_TRIP} people")
            check(otherNames.all { Limits.isName(it) }, "participantNames", "Each name must have 1 to ${Limits.NAME_MAX} characters")
        }
        val now = Timestamps.now(clock)
        return db.tx {
            val user = UserRepository.findById(userId) ?: throw ApiException.unauthorized()
            validate {
                val all = listOf(user.displayName) + otherNames
                check(all.map { nameKey(it) }.toSet().size == all.size, "participantNames", "Every person needs a different name")
            }
            val trip = TripRecord(
                id = newId(),
                name = name,
                baseCurrency = request.baseCurrency,
                startDate = startDate?.toString(),
                endDate = endDate?.toString(),
                ownerUserId = userId,
                inviteCode = newInviteCode(),
                archived = false,
                createdAt = now,
            )
            TripRepository.insertTrip(trip)
            TripRepository.insertParticipant(
                ParticipantRecord(newId(), trip.id, user.displayName, userId, linkedAt = now, createdAt = now),
            )
            otherNames.forEach { TripRepository.insertParticipant(ParticipantRecord(newId(), trip.id, it, null, null, now)) }
            trip.toDetailDto(TripRepository.participants(trip.id))
        }
    }

    suspend fun detail(userId: String, tripId: String): TripDetailDto = db.tx {
        val membership = requireMembership(tripId, userId)
        membership.trip.toDetailDto(TripRepository.participants(tripId))
    }

    suspend fun update(userId: String, tripId: String, request: UpdateTripRequest): TripDetailDto {
        val name = request.name?.trim()
        val startDate = request.startDate?.let(Limits::parseDate)
        val endDate = request.endDate?.let(Limits::parseDate)
        validate {
            if (name != null) check(Limits.isName(name), "name", "Enter a name of 1 to ${Limits.NAME_MAX} characters")
            check(request.startDate == null || startDate != null, "startDate", "Use the format yyyy-MM-dd")
            check(request.endDate == null || endDate != null, "endDate", "Use the format yyyy-MM-dd")
            check(!request.clearDates || (request.startDate == null && request.endDate == null), "clearDates", "Either clear the dates or set them")
        }
        return db.tx {
            val membership = requireMembership(tripId, userId)
            membership.requireOwner()
            val trip = membership.trip
            val newStart = if (request.clearDates) null else request.startDate?.let { startDate.toString() } ?: trip.startDate
            val newEnd = if (request.clearDates) null else request.endDate?.let { endDate.toString() } ?: trip.endDate
            validate {
                check(datesInOrder(newStart?.let(LocalDate::parse), newEnd?.let(LocalDate::parse)), "endDate", "The end date must not be before the start date")
            }
            val newBase = request.baseCurrency ?: trip.baseCurrency
            if (newBase != trip.baseCurrency && TripRepository.hasExpensesOrPayments(tripId)) {
                throw ApiException.conflict("BASE_CURRENCY_LOCKED", "The base currency cannot change once the trip has expenses or payments")
            }
            val updated = trip.copy(
                name = name ?: trip.name,
                baseCurrency = newBase,
                startDate = newStart,
                endDate = newEnd,
                archived = request.archived ?: trip.archived,
            )
            TripRepository.updateTrip(updated)
            updated.toDetailDto(TripRepository.participants(tripId))
        }
    }

    suspend fun delete(userId: String, tripId: String) = db.tx {
        requireMembership(tripId, userId).requireOwner()
        TripRepository.deleteTrip(tripId)
    }

    /**
     * Joins a trip by invite code, either as a new participant (named after the account) or by claiming an existing,
     * unlinked participant (`claimParticipantId`). Joining a trip one is already a member of returns it unchanged.
     */
    /**
     * What an invite code leads to, without joining (DECISIONS D-041). Shares the join limiter, so a preview cannot be used
     * to guess codes faster than joining.
     */
    suspend fun previewJoin(userId: String, request: JoinPreviewRequest): JoinPreviewDto {
        val code = request.code.trim().uppercase()
        if (!joinLimiter.tryAcquire(userId)) throw ApiException.rateLimited()
        if (!isInviteCode(code)) throw codeNotFound()
        return db.tx {
            val trip = TripRepository.findTripByInviteCode(code) ?: throw codeNotFound()
            val participants = TripRepository.participants(trip.id)
            JoinPreviewDto(
                tripId = trip.id,
                name = trip.name,
                baseCurrency = trip.baseCurrency,
                startDate = trip.startDate,
                endDate = trip.endDate,
                participants = participants.map { JoinPreviewParticipantDto(it.id, it.name, linked = it.userId != null) },
                myParticipantId = participants.firstOrNull { it.userId == userId }?.id,
            )
        }
    }

    suspend fun join(userId: String, request: JoinTripRequest): TripDetailDto {
        val code = request.code.trim().uppercase()
        val claimId = request.claimParticipantId
        validate { check(claimId == null || isId(claimId), "claimParticipantId", "Unknown participant") }
        if (!joinLimiter.tryAcquire(userId)) throw ApiException.rateLimited()
        if (!isInviteCode(code)) throw codeNotFound()
        val now = Timestamps.now(clock)
        return db.tx {
            val trip = TripRepository.findTripByInviteCode(code) ?: throw codeNotFound()
            val existing = TripRepository.participantOfUser(trip.id, userId)
            when {
                existing != null -> if (claimId != null && claimId != existing.id) {
                    throw ApiException.conflict("ALREADY_MEMBER", "You are already in this trip as ${existing.name}")
                }
                claimId != null -> {
                    val claimed = TripRepository.findParticipant(trip.id, claimId)
                        ?: throw ApiException.validation("Unknown participant", mapOf("claimParticipantId" to "Not a person of this trip"))
                    if (claimed.userId != null) {
                        throw ApiException.conflict("PARTICIPANT_LINKED", "${claimed.name} is already linked to another account")
                    }
                    TripRepository.linkParticipant(claimed.id, userId, now)
                }
                else -> {
                    requireRoomFor(trip.id)
                    val user = UserRepository.findById(userId) ?: throw ApiException.unauthorized()
                    TripRepository.insertParticipant(ParticipantRecord(newId(), trip.id, user.displayName, userId, now, now))
                }
            }
            trip.toDetailDto(TripRepository.participants(trip.id))
        }
    }

    suspend fun addParticipant(userId: String, tripId: String, request: ParticipantRequest): ParticipantDto {
        val name = validName(request.name)
        return db.tx {
            requireMembership(tripId, userId)
            requireRoomFor(tripId)
            requireUniqueName(tripId, name, exceptParticipantId = null)
            val participant = ParticipantRecord(newId(), tripId, name, null, null, Timestamps.now(clock))
            TripRepository.insertParticipant(participant)
            participant.toDto()
        }
    }

    suspend fun renameParticipant(userId: String, tripId: String, participantId: String, request: ParticipantRequest): ParticipantDto {
        val name = validName(request.name)
        return db.tx {
            requireMembership(tripId, userId)
            val participant = findParticipantOr404(tripId, participantId)
            requireUniqueName(tripId, name, exceptParticipantId = participant.id)
            TripRepository.renameParticipant(participant.id, name)
            participant.copy(name = name).toDto()
        }
    }

    /**
     * Owner only. People referenced by an expense or a payment stay (409); the owner cannot remove themselves.
     * Removing a linked person also replaces the invite code, so that they cannot simply join again with the old one.
     */
    suspend fun removeParticipant(userId: String, tripId: String, participantId: String) = db.tx {
        val membership = requireMembership(tripId, userId)
        membership.requireOwner()
        val participant = findParticipantOr404(tripId, participantId)
        if (participant.id == membership.me.id) {
            throw ApiException.conflict("PARTICIPANT_IS_OWNER", "The owner cannot be removed from their own trip")
        }
        if (TripRepository.participantInUse(participant.id)) {
            throw ApiException.conflict("PARTICIPANT_IN_USE", "${participant.name} appears in expenses or payments")
        }
        TripRepository.deleteParticipant(participant.id)
        if (participant.userId != null) TripRepository.updateInviteCode(tripId, newInviteCode())
    }

    /** Owner only: replaces the invite code (the old one stops working). */
    suspend fun rotateInviteCode(userId: String, tripId: String): TripDetailDto = db.tx {
        val membership = requireMembership(tripId, userId)
        membership.requireOwner()
        val code = newInviteCode()
        TripRepository.updateInviteCode(tripId, code)
        membership.trip.copy(inviteCode = code).toDetailDto(TripRepository.participants(tripId))
    }

    private fun validName(raw: String): String {
        val name = raw.trim()
        validate { check(Limits.isName(name), "name", "Enter a name of 1 to ${Limits.NAME_MAX} characters") }
        return name
    }

    private fun findParticipantOr404(tripId: String, participantId: String): ParticipantRecord =
        (if (isId(participantId)) TripRepository.findParticipant(tripId, participantId) else null)
            ?: throw ApiException.notFound("Person not found")

    private fun requireRoomFor(tripId: String) {
        if (TripRepository.participantCount(tripId) >= Limits.PARTICIPANTS_PER_TRIP) {
            throw ApiException.conflict("TRIP_FULL", "A trip has at most ${Limits.PARTICIPANTS_PER_TRIP} people")
        }
    }

    private fun requireUniqueName(tripId: String, name: String, exceptParticipantId: String?) {
        val key = nameKey(name)
        if (TripRepository.participants(tripId).any { it.id != exceptParticipantId && nameKey(it.name) == key }) {
            throw ApiException.conflict("NAME_TAKEN", "Someone in this trip already has this name")
        }
    }

    private fun newInviteCode(): String {
        repeat(INVITE_CODE_ATTEMPTS) {
            val code = String(CharArray(INVITE_CODE_LENGTH) { INVITE_ALPHABET[random.nextInt(INVITE_ALPHABET.length)] })
            if (!TripRepository.inviteCodeExists(code)) return code
        }
        error("could not generate a unique invite code")
    }

    private fun codeNotFound() = ApiException.notFound("No trip uses this code")

    companion object {
        /** 32 symbols without the ambiguous 0/O, 1/I (SPEC 5). */
        const val INVITE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        const val INVITE_CODE_LENGTH = 8
        private const val INVITE_CODE_ATTEMPTS = 10

        fun isInviteCode(code: String): Boolean = code.length == INVITE_CODE_LENGTH && code.all { it in INVITE_ALPHABET }

        private fun datesInOrder(start: LocalDate?, end: LocalDate?): Boolean = start == null || end == null || !end.isBefore(start)

        /** Names are compared trimmed and case-insensitively. */
        private fun nameKey(name: String): String = name.trim().lowercase()
    }
}
