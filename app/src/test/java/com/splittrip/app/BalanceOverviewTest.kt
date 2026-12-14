package com.splittrip.app

import com.splittrip.app.data.BalanceOverview
import com.splittrip.app.data.CurrencyTotals
import com.splittrip.app.model.Currency
import com.splittrip.app.model.Trip
import org.junit.Assert.assertEquals
import org.junit.Test

class BalanceOverviewTest {
    private fun trip(id: String, currency: Currency, net: Long?) = Trip(id, id, currency, emptyList(), emptyList(), myNetMinor = net)

    @Test
    fun oneLinePerCurrencyNeverConverted() {
        val trips = listOf(
            trip("jeju", Currency.KRW, -40_000),
            trip("busan", Currency.KRW, 15_000),
            trip("seoul", Currency.KRW, -5_000),
            trip("paris", Currency.EUR, 1_250),
            trip("tokyo", Currency.JPY, 0),
            trip("unknown", Currency.USD, null),
        )
        assertEquals(
            listOf(CurrencyTotals(Currency.KRW, 45_000, 15_000), CurrencyTotals(Currency.EUR, 0, 1_250)),
            BalanceOverview.of(trips),
        )
    }

    @Test
    fun settledEverywhereShowsNothing() = assertEquals(emptyList<CurrencyTotals>(), BalanceOverview.of(listOf(trip("a", Currency.KRW, 0))))
}
