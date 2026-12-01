package com.splittrip.core

import java.math.BigInteger

/** Money helpers. Every amount is a `Long` in minor units of its currency (SPEC 4.1). */
object Money {
    /** Smallest valid expense amount, in minor units. */
    const val MIN_AMOUNT_MINOR: Long = 1L

    /** Largest valid expense amount, in minor units (10^12). */
    const val MAX_AMOUNT_MINOR: Long = 1_000_000_000_000L

    /**
     * Largest converted (base-currency) amount of one expense, 10^15 minor units. With at most 5 000 expenses and
     * 5 000 payments per trip every net stays far inside a `Long` (DECISIONS D-019).
     */
    const val MAX_BASE_AMOUNT_MINOR: Long = 1_000_000_000_000_000L

    /** Basis points that make 100 % in [SplitMode.PERCENT]. */
    const val FULL_BASIS_POINTS: Long = 10_000L

    fun isValidAmount(amountMinor: Long): Boolean = amountMinor in MIN_AMOUNT_MINOR..MAX_AMOUNT_MINOR

    /**
     * Validates a settlement payment (amounts in the trip base currency, same bounds as an expense amount).
     * @return `null` when valid.
     */
    fun validatePayment(fromParticipantId: String, toParticipantId: String, amountMinor: Long): ValidationError? = when {
        !isValidAmount(amountMinor) -> ValidationError.AmountOutOfRange(amountMinor)
        fromParticipantId == toParticipantId -> ValidationError.SamePayerAndPayee
        else -> null
    }

    /**
     * Largest-remainder distribution (SPEC 4.2): splits [total] over [weights] so that the parts sum to [total] exactly.
     * Each part is `floor(total · w / W)`; the leftover units go one by one to the largest remainders, ties broken by
     * participant id ascending. Products are computed with [BigInteger], so no intermediate overflow is possible.
     *
     * @return the parts, keyed and ordered by participant id ascending.
     * @throws IllegalArgumentException if `total < 0`, a weight is negative, or the weights sum to 0.
     */
    fun distribute(total: Long, weights: Map<String, Long>): Map<String, Long> {
        require(total >= 0) { "total must be >= 0" }
        require(weights.values.all { it >= 0 }) { "weights must be >= 0" }
        val weightSum = weights.values.fold(BigInteger.ZERO) { acc, w -> acc + BigInteger.valueOf(w) }
        require(weightSum.signum() > 0) { "weights must sum to > 0" }

        val ids = weights.keys.sorted()
        val bigTotal = BigInteger.valueOf(total)
        val parts = HashMap<String, Long>(ids.size)
        val remainders = HashMap<String, BigInteger>(ids.size)
        for (id in ids) {
            val (quotient, remainder) = (bigTotal * BigInteger.valueOf(weights.getValue(id))).divideAndRemainder(weightSum)
            parts[id] = quotient.longValueExact()
            remainders[id] = remainder
        }
        val left = total - parts.values.sum()
        ids.sortedWith(compareByDescending<String> { remainders.getValue(it) }.thenBy { it })
            .take(left.toInt())
            .forEach { parts[it] = parts.getValue(it) + 1 }
        return ids.associateWith { parts.getValue(it) }
    }
}
