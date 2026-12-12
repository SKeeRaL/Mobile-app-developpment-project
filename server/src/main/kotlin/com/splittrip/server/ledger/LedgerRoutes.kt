package com.splittrip.server.ledger

import com.splittrip.server.auth.currentUserId
import com.splittrip.server.trips.tripId
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route

/** Authenticated read-only routes `/trips/{tripId}/balances`, `/settlement` and `/summary` (SPEC 6). */
fun Route.ledgerRoutes(ledger: LedgerService) {
    route("/trips/{tripId}") {
        get("/balances") { call.respond(ledger.balances(call.currentUserId(), call.tripId())) }
        get("/settlement") { call.respond(ledger.settlement(call.currentUserId(), call.tripId())) }
        get("/summary") { call.respond(ledger.summary(call.currentUserId(), call.tripId())) }
    }
}
