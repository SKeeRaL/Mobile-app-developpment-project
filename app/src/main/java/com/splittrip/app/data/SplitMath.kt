package com.splittrip.app.data

import com.splittrip.app.model.Balance
import com.splittrip.app.model.Expense
import com.splittrip.app.model.Payment
import com.splittrip.app.model.Settlement
import com.splittrip.app.model.SplitMode
import com.splittrip.app.model.Trip
import com.splittrip.core.SplitCalculator
import com.splittrip.core.Validated
import com.splittrip.core.ValidationError
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Split math for the expense screen's live preview and the fake repository.
 *
 * [validate] and [shares] call the shared core module (Erwan's part), the same code the server runs, so the preview
 * always shows exactly what the server will store. This file only turns the screen's typed numbers into the core's
 * integer inputs: minor units (EXACT), basis points (PERCENT) and whole shares (SHARES).
 */
object SplitMath {

    /** Returns null when the split is valid, otherwise a message to show under the form. */
    fun validate(mode: SplitMode, amountMinor: Long, values: Map<String, Double>, decimals: Int): String? =
        when (val r = compute(mode, amountMinor, values, decimals)) {
            is Computed.Error -> r.message
            is Computed.Ok -> null
        }

    /** How much each member owes for one expense, in minor units of the expense's own currency. */
    fun shares(mode: SplitMode, amountMinor: Long, values: Map<String, Double>, decimals: Int): Map<String, Long> =
        (compute(mode, amountMinor, values, decimals) as? Computed.Ok)?.shares.orEmpty()

    /**
     * The wire-format inputs for [values]: who takes part and, except in EQUAL mode, each person's integer value.
     * Null when a number cannot be represented (too many decimals, fractional shares).
     */
    fun inputs(mode: SplitMode, values: Map<String, Double>, decimals: Int): Map<String, Long?>? {
        val used = values.filterValues { it > 0.0 }
        return when (mode) {
            SplitMode.EQUAL -> used.mapValues { null }
            SplitMode.EXACT -> used.mapValues { scaled(it.value, decimals) ?: return null }
            SplitMode.PERCENT -> used.mapValues { scaled(it.value, 2) ?: return null }
            SplitMode.SHARES -> used.mapValues { scaled(it.value, 0) ?: return null }
        }
    }

    private sealed interface Computed {
        data class Ok(val shares: Map<String, Long>) : Computed
        data class Error(val message: String) : Computed
    }

    private fun compute(mode: SplitMode, amountMinor: Long, values: Map<String, Double>, decimals: Int): Computed {
        val inputs = inputs(mode, values, decimals) ?: return Computed.Error(
            when (mode) {
                SplitMode.EXACT -> if (decimals == 0) "Use whole amounts" else "Use at most $decimals decimals"
                SplitMode.PERCENT -> "Use at most 2 decimals in percentages"
                else -> "Shares must be whole numbers, e.g. 1, 2 or 3"
            },
        )
        if (inputs.isEmpty()) {
            return Computed.Error(
                when (mode) {
                    SplitMode.EQUAL -> "Select at least one person"
                    SplitMode.SHARES -> "Give at least one person a share"
                    else -> "Enter a value for at least one person"
                },
            )
        }
        val coreMode = com.splittrip.core.SplitMode.valueOf(mode.name)
        val coreInputs = if (mode == SplitMode.EQUAL) null else inputs.mapValues { requireNotNull(it.value) }
        return when (val r = SplitCalculator.split(amountMinor, coreMode, inputs.keys, coreInputs)) {
            is Validated.Valid -> Computed.Ok(r.value)
            is Validated.Invalid -> Computed.Error(message(r.error, decimals))
        }
    }

    private fun message(error: ValidationError, decimals: Int): String = when (error) {
        is ValidationError.ExactSumMismatch ->
            "Amounts add up to ${major(error.allocatedMinor, decimals)}, not ${major(error.totalMinor, decimals)}"
        is ValidationError.PercentSumMismatch ->
            "Percentages add up to ${major(error.allocatedBasisPoints, 2)}%, not 100%"
        is ValidationError.AmountOutOfRange -> "This amount is too large"
        is ValidationError.NonPositiveShares -> "Give at least one share to each person who takes part"
        else -> "Check the split"
    }

    /** `12.5` with 2 decimals -> 1250; null when [v] has more decimals than allowed. */
    private fun scaled(v: Double, decimals: Int): Long? = try {
        BigDecimal.valueOf(v).movePointRight(decimals).setScale(0, RoundingMode.UNNECESSARY).longValueExact()
    } catch (e: ArithmeticException) {
        null
    }

    private fun major(minor: Long, decimals: Int): String =
        BigDecimal.valueOf(minor).movePointLeft(decimals).stripTrailingZeros().toPlainString()

    fun shares(expense: Expense): Map<String, Long> =
        shares(expense.splitMode, expense.amountMinor, expense.splitValues, expense.currency.decimals)

    /** Fake repository only (the real plan comes from the server): net balances, then a greedy plan of at most n − 1 payments. */
    fun settle(trip: Trip): Settlement {
        val net = trip.members.associate { it.id to 0L }.toMutableMap()
        var naive = 0
        for (e in trip.expenses) {
            val toBase = e.rateToBase * trip.baseFactor(e.currency)
            net[e.payerId] = (net[e.payerId] ?: 0L) + (e.amountMinor * toBase).roundToLong()
            for ((memberId, share) in shares(e)) {
                net[memberId] = (net[memberId] ?: 0L) - (share * toBase).roundToLong()
                if (memberId != e.payerId && share > 0) naive++
            }
        }
        // Rounding during conversion can leave a few won/cents; give them to the biggest creditor.
        val drift = net.values.sum()
        if (drift != 0L && net.isNotEmpty()) {
            val top = net.maxBy { it.value }.key
            net[top] = net.getValue(top) - drift
        }

        val balances = trip.members.map { Balance(it, net[it.id] ?: 0L) }
        val creditors = balances.filter { it.netMinor > 0 }.map { it.member to it.netMinor }.toMutableList()
        val debtors = balances.filter { it.netMinor < 0 }.map { it.member to -it.netMinor }.toMutableList()
        val payments = mutableListOf<Payment>()
        while (creditors.isNotEmpty() && debtors.isNotEmpty()) {
            creditors.sortByDescending { it.second }
            debtors.sortByDescending { it.second }
            val (c, owed) = creditors[0]
            val (d, owes) = debtors[0]
            val amount = min(owed, owes)
            payments += Payment(from = d, to = c, amountMinor = amount)
            if (owed == amount) creditors.removeAt(0) else creditors[0] = c to owed - amount
            if (owes == amount) debtors.removeAt(0) else debtors[0] = d to owes - amount
        }
        return Settlement(balances.sortedByDescending { it.netMinor }, payments, naive)
    }

}
