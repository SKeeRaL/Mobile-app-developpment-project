package com.splittrip.server.rates

import com.splittrip.core.Currency
import com.splittrip.server.http.ApiException
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

/** `GET /rates?base=KRW` (authenticated): what 1 unit of every other supported currency is worth in `base`. */
fun Route.rateRoutes(rates: RateService) {
    get("/rates") {
        val base = call.request.queryParameters["base"]?.let(Currency::fromCode)
            ?: throw ApiException.validation("Unknown base currency", mapOf("base" to "Use one of ${Currency.entries.joinToString()}"))
        call.respond(rates.rates(base))
    }
}
