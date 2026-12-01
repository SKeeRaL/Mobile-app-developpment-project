package com.splittrip.server.trips

import com.splittrip.server.db.isId
import com.splittrip.server.http.ApiException

/** The caller's place in a trip: the trip and the participant linked to the caller's account. */
data class Membership(val trip: TripRecord, val me: ParticipantRecord) {
    val isOwner: Boolean get() = trip.ownerUserId == me.userId

    /** Owner-only actions answer 403 to other members (non-members already got a 404). */
    fun requireOwner() {
        if (!isOwner) throw ApiException.forbidden("Only the trip owner can do this")
    }

    /** Items can be changed by whoever created them and by the trip owner (SPEC 5). */
    fun requireCreatorOrOwner(createdByUserId: String) {
        if (!isOwner && createdByUserId != me.userId) {
            throw ApiException.forbidden("Only its creator or the trip owner can change this")
        }
    }
}

/**
 * Loads the trip and checks, against the database, that [userId] is a member. Must run inside a transaction.
 * Unknown trips and trips the caller is not a member of both answer 404, so that existence does not leak (SPEC 6).
 */
fun requireMembership(tripId: String, userId: String): Membership {
    if (!isId(tripId)) throw tripNotFound()
    val trip = TripRepository.findTrip(tripId) ?: throw tripNotFound()
    val me = TripRepository.participantOfUser(tripId, userId) ?: throw tripNotFound()
    return Membership(trip, me)
}

fun tripNotFound() = ApiException.notFound("Trip not found")
