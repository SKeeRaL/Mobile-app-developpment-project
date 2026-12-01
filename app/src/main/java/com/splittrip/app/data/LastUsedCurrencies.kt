package com.splittrip.app.data

import com.splittrip.core.Currency
import java.util.concurrent.ConcurrentHashMap

/**
 * SPEC 9 item 6 "currency picker (default = last used)": the currency of the last expense saved in each trip, for this
 * app session (DECISIONS D-043). A new session starts from the trip's base currency.
 */
class LastUsedCurrencies {
    private val byTrip = ConcurrentHashMap<String, Currency>()

    operator fun get(tripId: String): Currency? = byTrip[tripId]

    operator fun set(tripId: String, currency: Currency) {
        byTrip[tripId] = currency
    }
}
