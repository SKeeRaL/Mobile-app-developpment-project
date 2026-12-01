package com.splittrip.core

import kotlinx.serialization.Serializable
import java.math.BigInteger

/** One payment of the settle-up plan, in the trip base currency. */
data class Transfer(val from: String, val to: String, val amountMinor: Long)

@Serializable
enum class SettlementStrategy { OPTIMAL, GREEDY }

data class SettlementPlan(val strategy: SettlementStrategy, val transfers: List<Transfer>)

/** Settle-up planning (SPEC 4.6). Every result is sorted by (from, to) and fully deterministic. */
object SettlementPlanner {
    /** Above this number of non-zero participants the optimal search is skipped (O(3^m)). */
    const val OPTIMAL_MAX_PARTICIPANTS = 12

    /** Optimal plan when it is affordable, greedy otherwise, with the strategy actually used. */
    fun plan(net: Map<String, Long>): SettlementPlan {
        val nonZero = net.values.count { it != 0L }
        return if (nonZero <= OPTIMAL_MAX_PARTICIPANTS) {
            SettlementPlan(SettlementStrategy.OPTIMAL, optimal(net))
        } else {
            SettlementPlan(SettlementStrategy.GREEDY, greedy(net))
        }
    }

    /**
     * Repeatedly matches the largest debtor with the largest creditor (ties: id ascending) for `min(debt, credit)`.
     * Yields at most (non-zero participants − 1) transfers.
     */
    fun greedy(net: Map<String, Long>): List<Transfer> {
        requireZeroSum(net)
        val debtors = net.filterValues { it < 0 }.map { Holder(it.key, -it.value) }.toMutableList()
        val creditors = net.filterValues { it > 0 }.map { Holder(it.key, it.value) }.toMutableList()
        val out = ArrayList<Transfer>()
        while (debtors.isNotEmpty() && creditors.isNotEmpty()) {
            debtors.sortWith(LARGEST_FIRST)
            creditors.sortWith(LARGEST_FIRST)
            val debtor = debtors[0]
            val creditor = creditors[0]
            val amount = minOf(debtor.amount, creditor.amount)
            out += Transfer(debtor.id, creditor.id, amount)
            debtor.amount -= amount
            creditor.amount -= amount
            debtors.removeAll { it.amount == 0L }
            creditors.removeAll { it.amount == 0L }
        }
        return out.sortedWith(BY_FROM_TO)
    }

    /**
     * Minimum number of transfers: partitions the m non-zero participants into the maximum number of zero-sum groups
     * (bitmask DP over subsets), then settles each group greedily, so the plan has m − groups transfers.
     * Falls back to [greedy] when m > [OPTIMAL_MAX_PARTICIPANTS].
     */
    fun optimal(net: Map<String, Long>): List<Transfer> {
        requireZeroSum(net)
        val ids = net.filterValues { it != 0L }.keys.sorted()
        val n = ids.size
        if (n == 0) return emptyList()
        if (n > OPTIMAL_MAX_PARTICIPANTS) return greedy(net)

        val values = LongArray(n) { net.getValue(ids[it]) }
        val full = (1 shl n) - 1
        val total = LongArray(full + 1)
        for (mask in 1..full) {
            val low = Integer.numberOfTrailingZeros(mask)
            total[mask] = Math.addExact(total[mask and (mask - 1)], values[low])
        }
        val groups = IntArray(full + 1)
        val splitOf = IntArray(full + 1)
        for (mask in 1..full) {
            if (total[mask] != 0L) continue
            var best = 1
            var bestSub = 0
            val lowBit = mask and -mask
            var sub = (mask - 1) and mask
            while (sub != 0) {
                val rest = mask xor sub
                if (sub and lowBit != 0 && total[sub] == 0L && rest != 0 && total[rest] == 0L) {
                    val candidate = groups[sub] + groups[rest]
                    if (candidate > best) {
                        best = candidate
                        bestSub = sub
                    }
                }
                sub = (sub - 1) and mask
            }
            groups[mask] = best
            splitOf[mask] = bestSub
        }

        val out = ArrayList<Transfer>()
        for (group in collectGroups(full, splitOf)) {
            val members = (0 until n).filter { group shr it and 1 == 1 }.associate { ids[it] to values[it] }
            out += greedy(members)
        }
        return out.sortedWith(BY_FROM_TO)
    }

    private fun collectGroups(mask: Int, splitOf: IntArray): List<Int> {
        val sub = splitOf[mask]
        return if (sub == 0) listOf(mask) else collectGroups(sub, splitOf) + collectGroups(mask xor sub, splitOf)
    }

    /**
     * Payments saved by the plan compared with settling expense by expense, never negative (a trip whose only
     * activity is payments has `naiveCount` 0 but may still need a transfer; DECISIONS D-020).
     */
    fun savedCount(naiveCount: Int, plan: SettlementPlan): Int = maxOf(0, naiveCount - plan.transfers.size)

    private fun requireZeroSum(net: Map<String, Long>) {
        val sum = net.values.fold(BigInteger.ZERO) { acc, v -> acc + BigInteger.valueOf(v) }
        require(sum.signum() == 0 && net.values.none { it == Long.MIN_VALUE }) { "nets must sum to 0" }
    }

    private class Holder(val id: String, var amount: Long)

    private val LARGEST_FIRST = compareByDescending<Holder> { it.amount }.thenBy { it.id }
    private val BY_FROM_TO = compareBy<Transfer>({ it.from }, { it.to })
}
