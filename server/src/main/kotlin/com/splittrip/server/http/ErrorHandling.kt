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
import kotlinx.serialization.SerializationException
import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger("com.splittrip.server.errors")

/** Maps every failure to the SPEC 6 error body; never leaks stack traces to clients. */
fun Application.installErrorHandling() {
    install(StatusPages) {
        exception<ApiException> { call, e -> call.respondError(e.status, e.code, e.message, e.fields) }
        exception<PayloadTooLargeException> { call, _ ->
            call.respondError(HttpStatusCode.PayloadTooLarge, "PAYLOAD_TOO_LARGE", "Request body is too large")
        }
        exception<UnsupportedMediaTypeException> { call, _ ->
            call.respondError(HttpStatusCode.UnsupportedMediaType, "VALIDATION", "Send JSON (Content-Type: application/json)")
        }
        exception<BadRequestException> { call, e -> call.respondError(HttpStatusCode.BadRequest, "VALIDATION", malformed(e)) }
        exception<ContentTransformationException> { call, e ->
            call.respondError(HttpStatusCode.BadRequest, "VALIDATION", malformed(e))
        }
        exception<SerializationException> { call, e -> call.respondError(HttpStatusCode.BadRequest, "VALIDATION", malformed(e)) }
        exception<Throwable> { call, e ->
            log.error("unhandled error on {} {}", call.request.local.method.value, call.request.local.uri, e)
            call.respondError(HttpStatusCode.InternalServerError, "INTERNAL", "Something went wrong on the server")
        }
        status(HttpStatusCode.NotFound) { call, _ -> call.respondError(HttpStatusCode.NotFound, "NOT_FOUND", "Not found") }
        status(HttpStatusCode.MethodNotAllowed) { call, _ ->
            call.respondError(HttpStatusCode.MethodNotAllowed, "NOT_FOUND", "Method not allowed")
        }
    }
}

suspend fun ApplicationCall.respondError(status: HttpStatusCode, code: String, message: String, fields: Map<String, String>? = null) {
    respond(status, ErrorBody(ErrorDetail(code, message, fields)))
}

/** A short, safe description of a malformed body (the first line of the decoder message, without input echo). */
private fun malformed(e: Throwable): String {
    val root = generateSequence(e) { it.cause }.last()
    val detail = root.message?.lineSequence()?.firstOrNull()?.take(200)
    return if (detail.isNullOrBlank()) "Malformed request body" else "Malformed request body: $detail"
}
