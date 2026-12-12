package com.splittrip.app.ui.common

import androidx.annotation.StringRes
import com.splittrip.app.R
import com.splittrip.app.data.ApiError

/** The generic message for an error a screen has no specific wording for (DESIGN §4: what happened, what to do). */
@StringRes
fun ApiError.messageRes(): Int = when (this) {
    ApiError.Network -> R.string.error_network
    ApiError.Unauthorized -> R.string.error_session_expired
    ApiError.Forbidden -> R.string.error_forbidden
    ApiError.NotFound -> R.string.error_not_found
    ApiError.RateLimited -> R.string.error_rate_limited
    is ApiError.Validation -> R.string.error_validation
    is ApiError.Conflict -> R.string.error_conflict
    ApiError.Server -> R.string.error_server
}

/**
 * Whether loading again can succeed. A 404 (deleted, or a trip you were removed from: the server does not reveal it)
 * or a 403 will answer the same way, so an error state offers *Go back* instead of *Try again*.
 */
fun ApiError.canRetry(): Boolean = this != ApiError.NotFound && this != ApiError.Forbidden
