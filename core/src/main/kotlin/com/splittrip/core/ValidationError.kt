package com.splittrip.core

/**
 * Typed validation failures of the core logic. Invalid input is always reported, never silently fixed (SPEC 4.3).
 * [field] names the request field the server should attach the error to.
 */
sealed interface ValidationError {
    val field: String

    data class AmountOutOfRange(val amountMinor: Long) : ValidationError {
        override val field = "amountMinor"
    }

    data object NoParticipants : ValidationError {
        override val field = "splits"
    }

    data class DuplicateParticipant(val participantId: String) : ValidationError {
        override val field = "splits"
    }

    /** [SplitMode.EQUAL] takes no per-person values. */
    data object InputsNotAllowed : ValidationError {
        override val field = "splits"
    }

    /** Every mode except [SplitMode.EQUAL] needs a value for each participant. */
    data class MissingInput(val participantId: String) : ValidationError {
        override val field = "splits"
    }

    /** The per-person values must cover exactly the participants who share the expense. */
    data class InputsMismatch(val missing: Set<String>, val unexpected: Set<String>) : ValidationError {
        override val field = "splits"
    }

    data class NegativeInput(val participantId: String) : ValidationError {
        override val field = "splits"
    }

    /** [SplitMode.SHARES] needs a strictly positive number of shares for every participant. */
    data class NonPositiveShares(val participantId: String) : ValidationError {
        override val field = "splits"
    }

    /** [SplitMode.EXACT] amounts must add up to the total. */
    data class ExactSumMismatch(val totalMinor: Long, val allocatedMinor: Long) : ValidationError {
        override val field = "splits"
        val remainingMinor: Long get() = totalMinor - allocatedMinor
    }

    /** [SplitMode.PERCENT] basis points must add up to 10 000. */
    data class PercentSumMismatch(val allocatedBasisPoints: Long) : ValidationError {
        override val field = "splits"
        val remainingBasisPoints: Long get() = Money.FULL_BASIS_POINTS - allocatedBasisPoints
    }

    /**
     * A rate must be in (0, 10^6] with at most 8 decimal places, and 1 when the currency is the base currency
     * (SPEC 4.4, DECISIONS D-015/D-019). Only a manual rate can be invalid, hence the request field `rateOverride`.
     */
    data class InvalidRate(val rate: String) : ValidationError {
        override val field = "rateOverride"
    }

    /** The converted amount exceeds [Money.MAX_BASE_AMOUNT_MINOR]. */
    data object BaseAmountOutOfRange : ValidationError {
        override val field = "amountMinor"
    }

    /** A payment must go from one participant to another one. */
    data object SamePayerAndPayee : ValidationError {
        override val field = "toParticipantId"
    }
}

/** Result of a core computation that can fail validation. */
sealed interface Validated<out T> {
    data class Valid<out T>(val value: T) : Validated<T>
    data class Invalid(val error: ValidationError) : Validated<Nothing>

    fun getOrNull(): T? = (this as? Valid)?.value

    fun errorOrNull(): ValidationError? = (this as? Invalid)?.error
}
