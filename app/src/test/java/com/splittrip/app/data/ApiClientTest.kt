package com.splittrip.app.data

import com.splittrip.core.api.LoginRequest
import com.splittrip.core.api.TripSummaryDto
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ApiClientTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private var token: String? = "tok-1"
    private val refused = mutableListOf<String>()
    private val requests = mutableListOf<HttpRequestData>()

    private fun api(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData): SplitTripApi {
        val engine = MockEngine { request ->
            requests += request
            handler(request)
        }
        return HttpSplitTripApi(ApiClient("http://server:8080/", engine, { token }, { refused += it }))
    }

    @Test
    fun `authenticated call sends the bearer token and decodes the body`() = runBlocking<Unit> {
        val api = api {
            respond(
                """[{"id":"t1","name":"Jeju","baseCurrency":"KRW","memberCount":3,"totalMinor":210000,"myNetMinor":-40000,"archived":false,"extra":1}]""",
                HttpStatusCode.OK, json,
            )
        }
        val result = api.trips()
        assertEquals("http://server:8080/api/v1/trips", requests.single().url.toString())
        assertEquals("Bearer tok-1", requests.single().headers[HttpHeaders.Authorization])
        val trips = (result as ApiResult.Ok<List<TripSummaryDto>>).value
        assertEquals(-40_000L, trips.single().myNetMinor)
    }

    @Test
    fun `login is not authenticated and its 401 does not end the session`() = runBlocking<Unit> {
        val api = api {
            respond("""{"error":{"code":"UNAUTHORIZED","message":"Wrong email or password"}}""", HttpStatusCode.Unauthorized, json)
        }
        val result = api.login(LoginRequest("a@b.co", "secret-123"))
        assertNull(requests.single().headers[HttpHeaders.Authorization])
        assertEquals("""{"email":"a@b.co","password":"secret-123"}""", String(requests.single().body.toByteArray()))
        assertEquals(ApiResult.Err(ApiError.Unauthorized), result)
        assertTrue(refused.isEmpty())
    }

    @Test
    fun `401 on an authenticated route reports the refused token`() = runBlocking<Unit> {
        val api = api { respond("", HttpStatusCode.Unauthorized) }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), api.trips())
        assertEquals(listOf("tok-1"), refused)
    }

    @Test
    fun `no token means unauthorized without a request`() = runBlocking<Unit> {
        token = null
        val api = api { respond("", HttpStatusCode.OK) }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), api.trips())
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `error bodies map to typed errors`() = runBlocking<Unit> {
        val cases = listOf(
            HttpStatusCode.BadRequest to """{"error":{"code":"VALIDATION","message":"bad","fields":{"email":"Invalid"}}}""",
            HttpStatusCode.Conflict to """{"error":{"code":"EMAIL_TAKEN","message":"taken"}}""",
            HttpStatusCode.Forbidden to """{"error":{"code":"FORBIDDEN","message":"owner only"}}""",
            HttpStatusCode.NotFound to """{"error":{"code":"NOT_FOUND","message":"no"}}""",
            HttpStatusCode.TooManyRequests to """{"error":{"code":"RATE_LIMITED","message":"slow"}}""",
            HttpStatusCode.InternalServerError to "<html>oops</html>",
        )
        val expected = listOf(
            ApiError.Validation("bad", mapOf("email" to "Invalid")),
            ApiError.Conflict("EMAIL_TAKEN", "taken"),
            ApiError.Forbidden,
            ApiError.NotFound,
            ApiError.RateLimited,
            ApiError.Server,
        )
        cases.zip(expected).forEach { (case, error) ->
            val api = api { respond(case.second, case.first, json) }
            assertEquals(ApiResult.Err(error), api.trips())
        }
    }

    @Test
    fun `connection failures are network errors, garbage bodies are server errors`() = runBlocking<Unit> {
        assertEquals(ApiResult.Err(ApiError.Network), api { throw IOException("refused") }.trips())
        assertEquals(ApiResult.Err(ApiError.Server), api { respond("{not json", HttpStatusCode.OK, json) }.trips())
    }
}
