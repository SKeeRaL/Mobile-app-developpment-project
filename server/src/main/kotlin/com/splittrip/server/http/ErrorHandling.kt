package com.splittrip.server.http

import com.splittrip.core.api.ErrorBody
import com.splittrip.core.api.ErrorDetail
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.plugins.PayloadTooLargeException
import io.ktor.server.plugins.UnsupportedMediaTypeException
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import kotlinx.serialization.MissingFieldException
import kotlinx.serialization.SerializationException
import org.jetbrains.exposed.v1.exceptions.ExposedSQLException
import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger("com.splittrip.server.errors")

/**
 * Maps every failure to the SPEC 6 error body. Never leaks stack traces, class names or SQL to clients, and never logs
 * SQL statements (they may hold bound values such as password hashes).
 */
fun Application.installErrorHandling() {
    install(StatusPages) {
        exception<ApiException> { call, e -> call.respondError(e.status, e.code, e.message, e.fields) }
        exception<PayloadTooLargeException> { call, _ ->
            call.respondError(HttpStatusCode.PayloadTooLarge, "PAYLOAD_TOO_LARGE", "Request body is too large")
        }
        exception<UnsupportedMediaTypeException> { call, _ ->
            call.respondError(HttpStatusCode.BadRequest, "VALIDATION", "Send JSON (Content-Type: application/json)")
        }
        exception<BadRequestException> { call, e -> call.respondMalformed(e) }
        exception<ContentTransformationException> { call, e -> call.respondMalformed(e) }
        exception<SerializationException> { call, e -> call.respondMalformed(e) }
        exception<Throwable> { call, e ->
            val where = "${call.request.local.method.value} ${call.request.local.uri}"
            if (e is ExposedSQLException) {
                log.error("database error on {}: sqlState={} errorCode={}", where, e.sqlState, e.errorCode)
            } else {
                log.error("unhandled error on {}", where, e)
            }
            call.respondError(HttpStatusCode.InternalServerError, "INTERNAL", "Something went wrong on the server")
        }
        status(HttpStatusCode.NotFound, HttpStatusCode.MethodNotAllowed) { call, _ ->
            call.respondError(HttpStatusCode.NotFound, "NOT_FOUND", "Not found")
        }
    }
}

suspend fun ApplicationCall.respondError(status: HttpStatusCode, code: String, message: String, fields: Map<String, String>? = null) {
    respond(status, ErrorBody(ErrorDetail(code, message, fields)))
}

/** Missing fields are reported by name; any other decoding problem gets a generic message. */
private suspend fun ApplicationCall.respondMalformed(e: Throwable) {
    val missing = generateSequence(e) { it.cause }.filterIsInstance<MissingFieldException>().firstOrNull()
    if (missing != null) {
        respondError(HttpStatusCode.BadRequest, "VALIDATION", "Some fields are missing", missing.missingFields.associateWith { "Required" })
    } else {
        respondError(HttpStatusCode.BadRequest, "VALIDATION", "Malformed request body")
    }
}
