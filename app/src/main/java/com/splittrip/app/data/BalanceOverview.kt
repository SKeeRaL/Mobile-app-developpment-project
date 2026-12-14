package com.splittrip.app.data

import com.splittrip.app.model.Currency
import com.splittrip.app.model.Trip

/** What the signed-in user owes and gets back in one currency, over all their trips in that currency. */
data class CurrencyTotals(val currency: Currency, val oweMinor: Long, val getBackMinor: Long)

/**
 * The "Across your trips" card on My trips. Amounts are never converted between currencies (each trip settles in its
 * own base currency), so there is one line per currency; trips where the user is settled or not a member are left out.
 */
object BalanceOverview {
    fun of(trips: List<Trip>): List<CurrencyTotals> =
        trips.filter { (it.myNetMinor ?: 0L) != 0L }
            .groupBy { it.baseCurrency }
            .map { (currency, list) ->
                val nets = list.mapNotNull { it.myNetMinor }
                CurrencyTotals(currency, nets.filter { it < 0 }.sumOf { -it }, nets.filter { it > 0 }.sum())
            }
            .sortedBy { it.currency.ordinal }
}
