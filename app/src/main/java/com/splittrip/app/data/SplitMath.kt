package com.splittrip.app.data

import com.splittrip.app.model.Balance
import com.splittrip.app.model.Expense
import com.splittrip.app.model.Payment
import com.splittrip.app.model.Settlement
import com.splittrip.app.model.SplitMode
import com.splittrip.app.model.Trip
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Client-side split math so the expense screen can show a live preview and the fake repository can settle up.
 *
 * NOTE: the real split modes and settle-up algorithm are Erwan's part (core logic).
 * When his module lands, call it from here instead, or delete this file and use his directly.
 */
object SplitMath {

    /** Returns null when the split is valid, otherwise a message to show under the form. */
    fun validate(mode: SplitMode, amountMinor: Long, values: Map<String, Double>, decimals: Int): String? {
        val used = values.filterValues { it > 0.0 }
        return when (mode) {
            SplitMode.EQUAL -> if (used.isEmpty()) "Select at least one person" else null
            SplitMode.EXACT -> {
                val factor = Math.pow(10.0, decimals.toDouble())
                val sum = used.values.sumOf { (it * factor).roundToLong() }
                if (sum != amountMinor) "Amounts add up to ${sum.toDouble() / factor}, not ${amountMinor.toDouble() / factor}" else null
            }
            SplitMode.PERCENT -> {
                val sum = used.values.sum()
                if (abs(sum - 100.0) > 0.001) "Percentages add up to ${trim(sum)}%, not 100%" else null
            }
            SplitMode.SHARES -> if (used.isEmpty()) "Give at least one person a share" else null
        }
    }

    /** How much each member owes for one expense, in minor units of the expense's own currency. */
    fun shares(mode: SplitMode, amountMinor: Long, values: Map<String, Double>, decimals: Int): Map<String, Long> {
        val used = values.filterValues { it > 0.0 }
        if (used.isEmpty() || amountMinor <= 0) return emptyMap()
        val weights: Map<String, Double> = when (mode) {
            SplitMode.EQUAL -> used.mapValues { 1.0 }
            SplitMode.EXACT -> {
                val factor = Math.pow(10.0, decimals.toDouble())
                return used.mapValues { (it.value * factor).roundToLong() }
            }
            SplitMode.PERCENT, SplitMode.SHARES -> used
        }
        return distribute(amountMinor, weights)
    }

    fun shares(expense: Expense): Map<String, Long> =
        shares(expense.splitMode, expense.amountMinor, expense.splitValues, expense.currency.decimals)

    /** Splits [total] by weight so the parts always add up exactly to [total] (leftover units go to the first people). */
    private fun distribute(total: Long, weights: Map<String, Double>): Map<String, Long> {
        val weightSum = weights.values.sum()
        val raw = weights.mapValues { (total * it.value / weightSum) }
        val floored = raw.mapValues { kotlin.math.floor(it.value).toLong() }.toMutableMap()
        var left = total - floored.values.sum()
        val order = raw.entries.sortedByDescending { it.value - kotlin.math.floor(it.value) }.map { it.key }
        var i = 0
        while (left > 0 && order.isNotEmpty()) {
            val key = order[i % order.size]
            floored[key] = floored.getValue(key) + 1
            left--
            i++
        }
        return floored
    }

    /** Net balances in the trip's base currency, then a greedy plan that needs at most n − 1 payments. */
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

    private fun trim(v: Double): String = if (v == v.toLong().toDouble()) v.toLong().toString() else "%.2f".format(v)
}
