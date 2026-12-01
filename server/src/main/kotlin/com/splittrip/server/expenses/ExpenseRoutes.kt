package com.splittrip.server.expenses

import com.splittrip.core.api.ExpenseRequest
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
import io.ktor.server.routing.put
import io.ktor.server.routing.route

/** Authenticated routes under `/trips/{tripId}/expenses` (SPEC 6). */
fun Route.expenseRoutes(expenses: ExpenseService) {
    route("/trips/{tripId}/expenses") {
        get { call.respond(expenses.list(call.currentUserId(), call.tripId())) }
        post {
            call.respond(HttpStatusCode.Created, expenses.create(call.currentUserId(), call.tripId(), call.receive<ExpenseRequest>()))
        }
        route("/{expenseId}") {
            get { call.respond(expenses.get(call.currentUserId(), call.tripId(), call.pathParam("expenseId"))) }
            put {
                val request = call.receive<ExpenseRequest>()
                call.respond(expenses.update(call.currentUserId(), call.tripId(), call.pathParam("expenseId"), request))
            }
            delete {
                expenses.delete(call.currentUserId(), call.tripId(), call.pathParam("expenseId"))
                call.respond(HttpStatusCode.NoContent)
            }
        }
    }
}
