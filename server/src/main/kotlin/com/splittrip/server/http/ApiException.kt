package com.splittrip.server.http

import io.ktor.http.HttpStatusCode

/** An error answered with the SPEC 6 error body. Thrown by services and routes, rendered by [installErrorHandling]. */
class ApiException(
    val status: HttpStatusCode,
    val code: String,
    override val message: String,
    val fields: Map<String, String>? = null,
) : RuntimeException(message) {

    companion object {
        fun validation(message: String, fields: Map<String, String>? = null) =
            ApiException(HttpStatusCode.BadRequest, "VALIDATION", message, fields)

        fun unauthorized(message: String = "Authentication required") =
            ApiException(HttpStatusCode.Unauthorized, "UNAUTHORIZED", message)

        fun forbidden(message: String = "You are not allowed to do this") =
            ApiException(HttpStatusCode.Forbidden, "FORBIDDEN", message)

        fun notFound(message: String = "Not found") = ApiException(HttpStatusCode.NotFound, "NOT_FOUND", message)

        /** 409 with a specific code such as `EMAIL_TAKEN` or `PARTICIPANT_IN_USE` (DECISIONS D-022). */
        fun conflict(code: String, message: String) = ApiException(HttpStatusCode.Conflict, code, message)

        fun rateLimited(message: String = "Too many attempts, try again later") =
            ApiException(HttpStatusCode.TooManyRequests, "RATE_LIMITED", message)
    }
}

/** Collects field errors and throws one `VALIDATION` error listing all of them. */
class Validator {
    private val errors = LinkedHashMap<String, String>()

    fun check(condition: Boolean, field: String, message: String) {
        if (!condition && field !in errors) errors[field] = message
    }

    fun fail(field: String, message: String) = check(false, field, message)

    fun throwIfInvalid() {
        if (errors.isNotEmpty()) throw ApiException.validation("Some fields are invalid", errors.toMap())
    }
}

inline fun validate(block: Validator.() -> Unit) = Validator().apply(block).throwIfInvalid()
