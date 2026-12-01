package com.splittrip.server.trips

import com.splittrip.core.api.CreateTripRequest
import com.splittrip.core.api.JoinPreviewRequest
import com.splittrip.core.api.JoinTripRequest
import com.splittrip.core.api.ParticipantRequest
import com.splittrip.core.api.UpdateTripRequest
import com.splittrip.server.auth.currentUserId
import com.splittrip.server.http.ApiException
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.route

/** Authenticated routes under `/trips` for trips and participants (SPEC 6). */
fun Route.tripRoutes(trips: TripService) {
    route("/trips") {
        get { call.respond(trips.list(call.currentUserId())) }
        post { call.respond(HttpStatusCode.Created, trips.create(call.currentUserId(), call.receive<CreateTripRequest>())) }
        post("/join") { call.respond(trips.join(call.currentUserId(), call.receive<JoinTripRequest>())) }
        post("/join/preview") { call.respond(trips.previewJoin(call.currentUserId(), call.receive<JoinPreviewRequest>())) }
        route("/{tripId}") {
            get { call.respond(trips.detail(call.currentUserId(), call.tripId())) }
            patch { call.respond(trips.update(call.currentUserId(), call.tripId(), call.receive<UpdateTripRequest>())) }
            delete {
                trips.delete(call.currentUserId(), call.tripId())
                call.respond(HttpStatusCode.NoContent)
            }
            post("/invite-code") { call.respond(trips.rotateInviteCode(call.currentUserId(), call.tripId())) }
            route("/participants") {
                post {
                    val participant = trips.addParticipant(call.currentUserId(), call.tripId(), call.receive<ParticipantRequest>())
                    call.respond(HttpStatusCode.Created, participant)
                }
                patch("/{participantId}") {
                    val request = call.receive<ParticipantRequest>()
                    call.respond(trips.renameParticipant(call.currentUserId(), call.tripId(), call.pathParam("participantId"), request))
                }
                delete("/{participantId}") {
                    trips.removeParticipant(call.currentUserId(), call.tripId(), call.pathParam("participantId"))
                    call.respond(HttpStatusCode.NoContent)
                }
            }
        }
    }
}

fun ApplicationCall.tripId(): String = pathParam("tripId")

fun ApplicationCall.pathParam(name: String): String = parameters[name] ?: throw ApiException.notFound()
