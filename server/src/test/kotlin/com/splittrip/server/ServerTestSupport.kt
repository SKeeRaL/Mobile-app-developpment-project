package com.splittrip.server

import com.splittrip.core.Currency
import com.splittrip.core.api.ApiJson
import com.splittrip.server.rates.ExchangeRateSource
import com.splittrip.server.rates.RateTable
import java.math.BigDecimal
import com.splittrip.core.api.AuthResponse
import com.splittrip.core.api.ErrorBody
import com.splittrip.core.api.RegisterRequest
import com.splittrip.server.config.ServerConfig
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation as ClientContentNegotiation

const val TEST_SECRET = "test-secret-test-secret-test-secret-0123456789"

fun testConfig(dataDir: Path) = ServerConfig(
    port = 0,
    dataDir = dataDir,
    jwtSecret = TEST_SECRET,
    ratesBaseUrl = "http://rates.invalid/",
    bcryptCost = 4,
    seed = false,
)

/** A clock tests can move. */
class MutableClock(var instant: Instant = Instant.parse("2026-12-01T10:00:00Z")) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId): Clock = this
    override fun instant(): Instant = instant
}

/** Round test rates (units per 1 USD): 1 USD = 1 500 KRW, 1 EUR = 1 875 KRW, 1 JPY = 10 KRW. */
val TEST_RATES = RateTable(
    asOf = "2026-12-01T00:00:00.000Z",
    perUsd = mapOf(
        Currency.USD to BigDecimal("1"),
        Currency.KRW to BigDecimal("1500"),
        Currency.JPY to BigDecimal("150"),
        Currency.EUR to BigDecimal("0.8"),
        Currency.GBP to BigDecimal("0.75"),
        Currency.CNY to BigDecimal("7.5"),
    ),
)

/** A live source tests can switch on and off; counts the calls. */
class FakeRateSource(var table: RateTable? = TEST_RATES) : ExchangeRateSource {
    var calls = 0
        private set

    override suspend fun fetch(): RateTable {
        calls++
        return table ?: throw IllegalStateException("provider down")
    }
}

/** Runs [block] against a fresh server backed by a SQLite file in [dataDir]. */
fun withServer(
    dataDir: Path,
    clock: Clock = Clock.systemUTC(),
    rates: ExchangeRateSource = FakeRateSource(),
    block: suspend ApplicationTestBuilder.(ServerContext, HttpClient) -> Unit,
) = testApplication {
    val context = ServerContext.create(testConfig(dataDir), clock, rates)
    application { splitTripModule(context) }
    val client = createClient { install(ClientContentNegotiation) { json(ApiJson) } }
    block(context, client)
}

suspend inline fun <reified T> HttpClient.postJson(path: String, body: T, token: String? = null): HttpResponse = post(path) {
    contentType(ContentType.Application.Json)
    token?.let { bearerAuth(it) }
    setBody(body)
}

suspend inline fun <reified T> HttpClient.sendJson(
    method: HttpMethod,
    path: String,
    body: T,
    token: String? = null,
): HttpResponse = request(path) {
    this.method = method
    contentType(ContentType.Application.Json)
    token?.let { bearerAuth(it) }
    setBody(body)
}

suspend fun HttpClient.getWith(path: String, token: String): HttpResponse = get(path) { bearerAuth(token) }

suspend fun HttpClient.deleteWith(path: String, token: String): HttpResponse = delete(path) { bearerAuth(token) }

/** Decodes a 2xx body, failing with the response text otherwise. */
suspend inline fun <reified T> HttpResponse.ok(expected: HttpStatusCode = HttpStatusCode.OK): T {
    assertEquals(expected, status, "unexpected status, body: ${bodyAsText()}")
    return body()
}

suspend fun HttpClient.register(email: String, password: String = "password-123", name: String = "Tester"): AuthResponse {
    val response = postJson("/api/v1/auth/register", RegisterRequest(email, password, name))
    assertEquals(HttpStatusCode.Created, response.status)
    return response.body()
}

suspend fun HttpResponse.assertError(status: HttpStatusCode, code: String): ErrorBody {
    assertEquals(status, this.status)
    val body: ErrorBody = body()
    assertEquals(code, body.error.code)
    return body
}
