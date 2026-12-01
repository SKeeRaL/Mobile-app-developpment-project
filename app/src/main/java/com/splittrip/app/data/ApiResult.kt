package com.splittrip.app.data

/** Outcome of a call to our server. Screens never see exceptions: every failure is an [ApiError]. */
sealed interface ApiResult<out T> {
    data class Ok<out T>(val value: T) : ApiResult<T>
    data class Err(val error: ApiError) : ApiResult<Nothing>
}

/** The SPEC 6 error codes, as the app needs to tell them apart. */
sealed interface ApiError {
    /** No answer: offline, timeout, DNS, refused connection. */
    data object Network : ApiError

    /** 401 on an authenticated route: the session is over (the app returns to login). */
    data object Unauthorized : ApiError

    /** 400: [fields] maps request field names to the server's message. */
    data class Validation(val message: String, val fields: Map<String, String>) : ApiError

    data object NotFound : ApiError

    /** 409 with its specific code (`EMAIL_TAKEN`, `NAME_TAKEN`…). */
    data class Conflict(val code: String, val message: String) : ApiError

    data object RateLimited : ApiError

    /** 5xx, an unexpected status or an unreadable body. */
    data object Server : ApiError
}

inline fun <T, R> ApiResult<T>.map(transform: (T) -> R): ApiResult<R> = when (this) {
    is ApiResult.Ok -> ApiResult.Ok(transform(value))
    is ApiResult.Err -> this
}
