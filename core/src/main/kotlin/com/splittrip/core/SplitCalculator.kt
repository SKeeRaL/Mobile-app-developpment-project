package com.splittrip.core

import java.math.BigInteger

/** Splits an expense total between participants in the expense currency (SPEC 4.3). */
object SplitCalculator {

    /**
     * @param totalMinor the expense amount, in minor units of the expense currency (1..10^12).
     * @param participants ids of the people sharing the expense (non-empty, no duplicates; order does not matter).
     * @param inputs per-participant values: `null` for [SplitMode.EQUAL]; minor units for [SplitMode.EXACT];
     *   basis points for [SplitMode.PERCENT]; share units for [SplitMode.SHARES]. Keys must equal [participants].
     * @return the shares keyed and ordered by participant id, summing to [totalMinor] exactly.
     */
    fun split(
        totalMinor: Long,
        mode: SplitMode,
        participants: Collection<String>,
        inputs: Map<String, Long>?,
    ): Validated<Map<String, Long>> {
        if (!Money.isValidAmount(totalMinor)) return Validated.Invalid(ValidationError.AmountOutOfRange(totalMinor))
        if (participants.isEmpty()) return Validated.Invalid(ValidationError.NoParticipants)
        val ids = participants.sorted()
        ids.zipWithNext().firstOrNull { (a, b) -> a == b }
            ?.let { return Validated.Invalid(ValidationError.DuplicateParticipant(it.first)) }

        return when (mode) {
            SplitMode.EQUAL ->
                if (inputs != null) {
                    Validated.Invalid(ValidationError.InputsNotAllowed)
                } else {
                    Validated.Valid(Money.distribute(totalMinor, ids.associateWith { 1L }))
                }

            SplitMode.EXACT -> withInputs(ids, inputs) { values ->
                val allocated = sumOf(values)
                when {
                    values.any { it.value < 0 } -> negative(values)
                    allocated != BigInteger.valueOf(totalMinor) ->
                        Validated.Invalid(ValidationError.ExactSumMismatch(totalMinor, allocated.clampToLong()))
                    else -> Validated.Valid(values)
                }
            }

            SplitMode.PERCENT -> withInputs(ids, inputs) { values ->
                val allocated = sumOf(values)
                when {
                    values.any { it.value < 0 } -> negative(values)
                    allocated != BigInteger.valueOf(Money.FULL_BASIS_POINTS) ->
                        Validated.Invalid(ValidationError.PercentSumMismatch(allocated.clampToLong()))
                    else -> Validated.Valid(Money.distribute(totalMinor, values))
                }
            }

            SplitMode.SHARES -> withInputs(ids, inputs) { values ->
                val nonPositive = values.entries.firstOrNull { it.value <= 0 }
                if (nonPositive != null) {
                    Validated.Invalid(ValidationError.NonPositiveShares(nonPositive.key))
                } else {
                    Validated.Valid(Money.distribute(totalMinor, values))
                }
            }
        }
    }

    /** Checks that [inputs] covers exactly [ids], then hands the values (ordered by id) to [block]. */
    private inline fun withInputs(
        ids: List<String>,
        inputs: Map<String, Long>?,
        block: (Map<String, Long>) -> Validated<Map<String, Long>>,
    ): Validated<Map<String, Long>> {
        val idSet = ids.toSet()
        val keys = inputs?.keys.orEmpty()
        if (inputs == null || keys != idSet) {
            return Validated.Invalid(ValidationError.InputsMismatch(missing = idSet - keys, unexpected = keys - idSet))
        }
        return block(ids.associateWith { inputs.getValue(it) })
    }

    private fun negative(values: Map<String, Long>): Validated<Nothing> =
        Validated.Invalid(ValidationError.NegativeInput(values.entries.first { it.value < 0 }.key))

    private fun sumOf(values: Map<String, Long>): BigInteger =
        values.values.fold(BigInteger.ZERO) { acc, v -> acc + BigInteger.valueOf(v) }

    private fun BigInteger.clampToLong(): Long =
        max(BigInteger.valueOf(Long.MIN_VALUE)).min(BigInteger.valueOf(Long.MAX_VALUE)).toLong()
}
