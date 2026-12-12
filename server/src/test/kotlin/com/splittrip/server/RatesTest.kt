package com.splittrip.server

import com.splittrip.core.Currency
import com.splittrip.core.RateSource
import com.splittrip.core.api.RatesDto
import com.splittrip.server.db.DatabaseFactory
import com.splittrip.server.db.Migrations
import com.splittrip.server.rates.FallbackRates
import com.splittrip.server.rates.OpenErApiSource
import com.splittrip.server.rates.Quote
import com.splittrip.server.rates.RateService
import com.splittrip.server.rates.RateTable
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.jdbc.Database
import org.junit.jupiter.api.io.TempDir
import java.math.BigDecimal
import java.nio.file.Path
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** SPEC 8: live source, 6-hour cache in memory and in `rate_cache`, CACHE on failure, bundled FALLBACK. */
class RatesTest {
    @TempDir
    lateinit var dir: Path

    private fun database(): Database = DatabaseFactory.connect(dir.resolve("rates.db")).also { Migrations.migrate(it) }

    @Test
    fun `fresh table is LIVE and reused for six hours`() = runBlocking {
        val clock = MutableClock()
        val source = FakeRateSource()
        val service = RateService(database(), source, clock)

        assertEquals(TEST_RATES to RateSource.LIVE, service.table())
        clock.instant = clock.instant.plus(Duration.ofHours(6).minusSeconds(1))
        assertEquals(TEST_RATES to RateSource.LIVE, service.table())
        assertEquals(1, source.calls)

        clock.instant = clock.instant.plusSeconds(1)
        service.table()
        assertEquals(2, source.calls)
    }

    @Test
    fun `stale table with the provider down is served as CACHE, and the provider is retried after five minutes`() = runBlocking {
        val clock = MutableClock()
        val source = FakeRateSource()
        val service = RateService(database(), source, clock)
        service.table()

        source.table = null
        clock.instant = clock.instant.plus(Duration.ofHours(7))
        assertEquals(TEST_RATES to RateSource.CACHE, service.table())
        assertEquals(2, source.calls)
        clock.instant = clock.instant.plus(Duration.ofMinutes(4))
        assertEquals(TEST_RATES to RateSource.CACHE, service.table())
        assertEquals(2, source.calls)

        val newer = TEST_RATES.copy(asOf = "2026-12-02T00:00:00.000Z")
        source.table = newer
        clock.instant = clock.instant.plus(Duration.ofMinutes(1))
        assertEquals(newer to RateSource.LIVE, service.table())
        assertEquals(3, source.calls)
    }

    @Test
    fun `without any cache a dead provider gives the bundled FALLBACK table`() = runBlocking {
        val service = RateService(database(), FakeRateSource(table = null), MutableClock())
        assertEquals(FallbackRates.TABLE to RateSource.FALLBACK, service.table())
    }

    @Test
    fun `the cache survives a restart through the rate_cache table`() = runBlocking {
        val clock = MutableClock()
        val db = database()
        RateService(db, FakeRateSource(), clock).table()

        val down = FakeRateSource(table = null)
        val restarted = RateService(db, down, clock)
        assertEquals(TEST_RATES to RateSource.LIVE, restarted.table())
        assertEquals(0, down.calls)

        clock.instant = clock.instant.plus(Duration.ofHours(6))
        assertEquals(TEST_RATES to RateSource.CACHE, restarted.table())
        assertEquals(1, down.calls)
    }

    @Test
    fun `absurd provider data is refused like an outage`() = runBlocking {
        // Values outside 1e-6..1e9 or with huge exponents cannot even form a table.
        for (bad in listOf("1E-12", "1E-999999999", "2E+9", "0.000000000000000000001")) {
            assertFailsWith<IllegalArgumentException>(bad) { RateTable(TEST_RATES.asOf, TEST_RATES.perUsd + (Currency.KRW to BigDecimal(bad))) }
        }
        // In range one by one, but 1 KRW would be worth 10^15 JPY: refused like an outage.
        val absurd = RateTable(
            TEST_RATES.asOf,
            TEST_RATES.perUsd + (Currency.KRW to BigDecimal("0.000001")) + (Currency.JPY to BigDecimal("1000000000")),
        )
        val service = RateService(database(), FakeRateSource(absurd), MutableClock())
        assertEquals(FallbackRates.TABLE to RateSource.FALLBACK, service.table())
    }

    @Test
    fun `a corrupt rate cache is ignored instead of failing every request`() = runBlocking {
        val clock = MutableClock()
        val db = database()
        RateService(db, FakeRateSource(), clock).table()
        org.jetbrains.exposed.v1.jdbc.transactions.transaction(db) {
            exec("UPDATE rate_cache SET rate = 'not-a-number' WHERE quote = 'KRW'")
        }
        val restarted = RateService(db, FakeRateSource(table = null), clock)
        assertEquals(FallbackRates.TABLE to RateSource.FALLBACK, restarted.table())
    }

    @Test
    fun `quotes are units of base per unit of the expense currency, at most 8 decimals`() = runBlocking {
        val service = RateService(database(), FakeRateSource(), MutableClock())
        assertEquals(Quote(BigDecimal("1500"), RateSource.LIVE), service.quote(Currency.USD, Currency.KRW))
        assertEquals(Quote(BigDecimal("1875"), RateSource.LIVE), service.quote(Currency.EUR, Currency.KRW))
        assertEquals(Quote(BigDecimal("10"), RateSource.LIVE), service.quote(Currency.JPY, Currency.KRW))
        assertEquals(Quote(BigDecimal("0.00053333"), RateSource.LIVE), service.quote(Currency.KRW, Currency.EUR))
        assertEquals(Quote(BigDecimal.ONE, RateSource.NONE), service.quote(Currency.KRW, Currency.KRW))
        // Every pair of the real fallback table is a valid core rate.
        Currency.entries.forEach { c -> Currency.entries.forEach { b -> RateService.crossRate(FallbackRates.TABLE, c, b) } }
    }

    @Test
    fun `GET rates lists every other currency in the base`() = withServer(dir) { _, client ->
        val token = client.register("rates@example.com").token
        val rates: RatesDto = client.getWith("/api/v1/rates?base=KRW", token).ok()
        assertEquals(
            RatesDto(
                base = Currency.KRW,
                asOf = TEST_RATES.asOf,
                source = RateSource.LIVE,
                rates = mapOf("JPY" to "10", "USD" to "1500", "EUR" to "1875", "GBP" to "2000", "CNY" to "200"),
            ),
            rates,
        )
        client.getWith("/api/v1/rates", token).assertError(HttpStatusCode.BadRequest, "VALIDATION")
        client.getWith("/api/v1/rates?base=krw", token).assertError(HttpStatusCode.BadRequest, "VALIDATION")
        client.get("/api/v1/rates?base=KRW").assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
    }

    @Test
    fun `open er-api answers are parsed exactly, failures throw`() = runBlocking<Unit> {
        val body = """
            {"result":"success","time_last_update_unix":1796083351,"base_code":"USD",
             "rates":{"USD":1,"KRW":1327.602215,"JPY":159.631828,"EUR":0.918265,"GBP":0.766688,"CNY":6.667649,"CHF":0.84}}
        """.trimIndent()
        val table = OpenErApiSource.parse(body)
        assertEquals("2026-12-01T00:02:31.000Z", table.asOf)
        assertEquals(BigDecimal("1327.602215"), table.perUsd[Currency.KRW])
        assertEquals(BigDecimal("0.918265"), table.perUsd[Currency.EUR])

        assertFailsWith<IllegalStateException> { OpenErApiSource.parse(body.replace("success", "error")) }
        assertFailsWith<IllegalStateException> { OpenErApiSource.parse(body.replace("\"GBP\":0.766688,", "")) }
        assertFailsWith<IllegalStateException> { OpenErApiSource.parse(body.replace("0.766688", "\"0.766688\"")) }
        assertFailsWith<IllegalArgumentException> { OpenErApiSource.parse(body.replace("0.766688", "0")) }

        val engine = MockEngine { request ->
            assertEquals("https://rates.example/v6/latest/USD", request.url.toString())
            respond(body, HttpStatusCode.OK)
        }
        assertEquals(table, OpenErApiSource("https://rates.example/v6/latest/", HttpClient(engine)).fetch())
        val failing = MockEngine { respond("oops", HttpStatusCode.InternalServerError) }
        assertFailsWith<IllegalStateException> { OpenErApiSource("https://rates.example/v6/latest", HttpClient(failing)).fetch() }
    }
}
