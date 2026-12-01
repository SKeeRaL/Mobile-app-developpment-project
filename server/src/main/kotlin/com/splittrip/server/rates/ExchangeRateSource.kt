package com.splittrip.server.rates

import com.splittrip.core.Currency
import com.splittrip.server.db.Timestamps
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.math.BigDecimal
import java.time.Instant

/**
 * Exchange rates of every supported currency against one pivot currency, US dollars:
 * `perUsd[c]` = units of `c` worth 1 USD. [asOf] is the source's publication time (ISO-8601 UTC).
 */
data class RateTable(val asOf: String, val perUsd: Map<Currency, BigDecimal>) {
    init {
        require(Currency.entries.all { (perUsd[it]?.signum() ?: 0) > 0 }) { "every supported currency needs a positive rate" }
    }
}

/** A live provider of [RateTable]s (SPEC 8). Tests inject a fake. Throws when the provider cannot answer. */
fun interface ExchangeRateSource {
    suspend fun fetch(): RateTable
}

/**
 * `https://open.er-api.com/v6/latest/USD` (keyless, daily updates; DECISIONS D-029). Numbers are read from the JSON text
 * as [BigDecimal], never through a floating-point type.
 */
class OpenErApiSource(private val baseUrl: String, private val client: HttpClient = defaultClient()) : ExchangeRateSource {

    override suspend fun fetch(): RateTable {
        val response = client.get(baseUrl.trimEnd('/') + "/USD")
        check(response.status.isSuccess()) { "rate provider answered ${response.status.value}" }
        return parse(response.bodyAsText())
    }

    companion object {
        private const val TIMEOUT_MS = 5_000L

        fun defaultClient() = HttpClient(OkHttp) {
            install(HttpTimeout) {
                connectTimeoutMillis = TIMEOUT_MS
                requestTimeoutMillis = TIMEOUT_MS
                socketTimeoutMillis = TIMEOUT_MS
            }
            expectSuccess = false
        }

        /** Parses the provider's answer; throws [IllegalStateException]/[IllegalArgumentException] on anything unexpected. */
        fun parse(body: String): RateTable {
            val root = Json.parseToJsonElement(body).jsonObject
            check(root.text("result") == "success") { "rate provider reported a failure" }
            check(root.text("base_code") == "USD") { "unexpected base currency" }
            val updated = checkNotNull((root["time_last_update_unix"] as? JsonPrimitive)?.longOrNull) { "missing update time" }
            val rates = checkNotNull(root["rates"] as? JsonObject) { "missing rates" }
            val perUsd = Currency.entries.associateWith { currency ->
                val value = checkNotNull(rates[currency.name] as? JsonPrimitive) { "missing rate for $currency" }
                check(!value.isString) { "rate for $currency is not a number" }
                BigDecimal(value.content)
            }
            return RateTable(Timestamps.format(Instant.ofEpochSecond(updated)), perUsd)
        }

        private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
    }
}

/** Approximate rates bundled with the server, used only when neither the live source nor any cache is available. */
object FallbackRates {
    val TABLE = RateTable(
        asOf = "2026-12-01T00:02:31.000Z",
        perUsd = mapOf(
            Currency.USD to BigDecimal("1"),
            Currency.KRW to BigDecimal("1327.602215"),
            Currency.JPY to BigDecimal("159.631828"),
            Currency.EUR to BigDecimal("0.918265"),
            Currency.GBP to BigDecimal("0.766688"),
            Currency.CNY to BigDecimal("6.667649"),
        ),
    )
}
