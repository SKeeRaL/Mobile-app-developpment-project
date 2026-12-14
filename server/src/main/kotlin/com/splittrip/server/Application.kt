package com.splittrip.server

import com.splittrip.core.api.ApiJson
import com.splittrip.core.api.HealthDto
import com.splittrip.server.auth.AUTH_JWT
import com.splittrip.server.auth.installAuthentication
import com.splittrip.server.config.ServerConfig
import com.splittrip.server.db.Timestamps
import com.splittrip.server.http.Limits
import com.splittrip.server.http.installErrorHandling
import com.splittrip.server.expenses.expenseRoutes
import com.splittrip.server.export.exportRoutes
import com.splittrip.server.ledger.ledgerRoutes
import com.splittrip.server.payments.paymentRoutes
import com.splittrip.server.rates.rateRoutes
import com.splittrip.server.trips.tripRoutes
import com.splittrip.server.users.authRoutes
import com.splittrip.server.users.meRoutes
import com.splittrip.server.seed.DemoSeed
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.auth.authenticate
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.bodylimit.RequestBodyLimit
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.calllogging.processingTimeMillis
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import org.slf4j.LoggerFactory
import org.slf4j.event.Level

const val SERVER_VERSION = "1.0.0"

fun main() {
    val config = ServerConfig.fromEnv()
    val context = ServerContext.create(config)
    if (config.seed) runBlocking { DemoSeed.seedIfEmpty(context) }
    LoggerFactory.getLogger("com.splittrip.server").info("starting {} on port {}", config, config.port)
    embeddedServer(Netty, port = config.port) { splitTripModule(context) }.start(wait = true)
}

/** The whole HTTP application; tests install it with their own [ServerContext]. */
fun Application.splitTripModule(context: ServerContext) {
    install(ContentNegotiation) { json(ApiJson) }
    install(RequestBodyLimit) { bodyLimit { Limits.REQUEST_BODY_BYTES } }
    install(CallLogging) {
        level = Level.INFO
        format { call ->
            "method=${call.request.httpMethod.value} path=${call.request.path()} " +
                "status=${call.response.status()?.value} durationMs=${call.processingTimeMillis()}"
        }
    }
    installErrorHandling()
    installAuthentication(context.jwt, context.users)

    routing {
        healthRoute(context)
        route("/api/v1") {
            healthRoute(context)
            authRoutes(context.users)
            authenticate(AUTH_JWT) {
                meRoutes(context.users)
                tripRoutes(context.trips)
                expenseRoutes(context.expenses)
                paymentRoutes(context.payments)
                ledgerRoutes(context.ledger)
                exportRoutes(context.export)
                rateRoutes(context.rates)
            }
        }
    }
}

private fun Route.healthRoute(context: ServerContext) {
    get("/health") { call.respond(HealthDto(status = "ok", version = SERVER_VERSION, time = Timestamps.now(context.clock))) }
}
