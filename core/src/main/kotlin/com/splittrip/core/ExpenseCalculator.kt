package com.splittrip.core

import java.math.BigDecimal

/** Everything the server stores about how one expense is shared (SPEC 4.3 + 4.4). */
data class ComputedExpense(
    /** Shares in the expense currency, keyed and ordered by participant id; they sum to the amount. */
    val sharesMinor: Map<String, Long>,
    /** The amount converted to the trip's base currency. */
    val baseTotalMinor: Long,
    /** Shares in the base currency, keyed and ordered by participant id; they sum to [baseTotalMinor]. */
    val baseSharesMinor: Map<String, Long>,
)

/** Split + conversion of one expense. Used by the server as the authority and by the app for the live preview. */
object ExpenseCalculator {

    fun compute(
        amountMinor: Long,
        currency: Currency,
        baseCurrency: Currency,
        rate: BigDecimal,
        mode: SplitMode,
        participants: Collection<String>,
        inputs: Map<String, Long>?,
    ): Validated<ComputedExpense> {
        val shares = when (val split = SplitCalculator.split(amountMinor, mode, participants, inputs)) {
            is Validated.Invalid -> return split
            is Validated.Valid -> split.value
        }
        val baseTotal = when (val converted = RateConverter.toBaseMinor(amountMinor, currency, baseCurrency, rate)) {
            is Validated.Invalid -> return converted
            is Validated.Valid -> converted.value
        }
        // A valid split of an amount >= 1 always has a positive share, so the weights sum to > 0.
        return Validated.Valid(ComputedExpense(shares, baseTotal, Money.distribute(baseTotal, shares)))
    }
}
