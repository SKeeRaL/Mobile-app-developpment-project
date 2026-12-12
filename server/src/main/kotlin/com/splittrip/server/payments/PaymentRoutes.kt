package com.splittrip.server.payments

import com.splittrip.core.api.PaymentRequest
import com.splittrip.server.auth.currentUserId
import com.splittrip.server.trips.pathParam
import com.splittrip.server.trips.tripId
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route

/** Authenticated routes under `/trips/{tripId}/payments` (SPEC 6). */
fun Route.paymentRoutes(payments: PaymentService) {
    route("/trips/{tripId}/payments") {
        get { call.respond(payments.list(call.currentUserId(), call.tripId())) }
        post {
            call.respond(HttpStatusCode.Created, payments.create(call.currentUserId(), call.tripId(), call.receive<PaymentRequest>()))
        }
        delete("/{paymentId}") {
            payments.delete(call.currentUserId(), call.tripId(), call.pathParam("paymentId"))
            call.respond(HttpStatusCode.NoContent)
        }
    }
}
