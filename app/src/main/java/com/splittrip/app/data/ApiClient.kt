package com.splittrip.app.data

import com.splittrip.core.api.ApiJson
import com.splittrip.core.api.ErrorBody
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import java.io.Closeable
import java.io.IOException
import java.nio.channels.UnresolvedAddressException

/**
 * Thin HTTP layer over Ktor client (OkHttp engine in the app, MockEngine in tests; DECISIONS D-036).
 * Bodies are encoded/decoded with the shared [ApiJson] and the `:core` DTO serializers. Every outcome is an [ApiResult].
 *
 * A 401 on an authenticated request means the session is over: [onUnauthorized] is told which token was refused, so
 * that a late 401 for an old token cannot end a newer session. A 401 on login is just "wrong email or password".
 */
class ApiClient(
    baseUrl: String,
    engine: HttpClientEngine,
    private val tokenProvider: () -> String?,
    private val onUnauthorized: (refusedToken: String) -> Unit,
) : Closeable {
    private val root = baseUrl.trimEnd('/') + "/api/v1"

    /** The app keeps one client for the whole process; tests close theirs. The [engine] belongs to the caller. */
    override fun close() = http.close()

    private val http = HttpClient(engine) {
        expectSuccess = false
        install(HttpTimeout) {
            connectTimeoutMillis = CONNECT_TIMEOUT_MS
            requestTimeoutMillis = REQUEST_TIMEOUT_MS
        }
    }

    /** A request whose 2xx body is decoded with [response]. [body] is JSON already encoded with [ApiJson]. */
    suspend fun <T> send(
        method: HttpMethod,
        path: String,
        response: DeserializationStrategy<T>,
        body: String? = null,
        authenticated: Boolean = true,
    ): ApiResult<T> = exchange(method, path, body, authenticated) { text -> ApiJson.decodeFromString(response, text) }

    /** A GET whose 2xx body is plain text (a CSV export), returned as is. */
    suspend fun getText(path: String): ApiResult<String> =
        exchange(HttpMethod.Get, path, body = null, authenticated = true) { text -> text }

    /** A request whose 2xx answer has no body we need (204, or a body we ignore). */
    suspend fun sendNoContent(method: HttpMethod, path: String, body: String? = null): ApiResult<Unit> =
        exchange(method, path, body, authenticated = true) { }

    private suspend fun <T> exchange(
        method: HttpMethod,
        path: String,
        body: String?,
        authenticated: Boolean,
        decode: (String) -> T,
    ): ApiResult<T> {
        val token = if (authenticated) tokenProvider() ?: return ApiResult.Err(ApiError.Unauthorized) else null
        return try {
            val response = http.request(root + path) {
                this.method = method
                if (token != null) header(HttpHeaders.Authorization, "Bearer $token")
                if (body != null) {
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
            }
            if (response.status.isSuccess()) {
                ApiResult.Ok(decode(response.bodyAsText()))
            } else {
                ApiResult.Err(errorOf(response, token))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            ApiResult.Err(ApiError.Network)
        } catch (_: UnresolvedAddressException) {
            ApiResult.Err(ApiError.Network)
        } catch (_: SerializationException) {
            ApiResult.Err(ApiError.Server)
        } catch (_: IllegalArgumentException) {
            ApiResult.Err(ApiError.Server)
        }
    }

    private suspend fun errorOf(response: HttpResponse, token: String?): ApiError {
        val detail = try {
            ApiJson.decodeFromString(ErrorBody.serializer(), response.bodyAsText()).error
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
        return when (response.status.value) {
            400, 413 -> ApiError.Validation(detail?.message.orEmpty(), detail?.fields.orEmpty())
            401 -> {
                if (token != null) onUnauthorized(token)
                ApiError.Unauthorized
            }
            403 -> ApiError.Forbidden
            404 -> ApiError.NotFound
            409 -> ApiError.Conflict(detail?.code ?: "CONFLICT", detail?.message.orEmpty())
            429 -> ApiError.RateLimited
            else -> ApiError.Server
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 5_000L
        const val REQUEST_TIMEOUT_MS = 15_000L
    }
}
