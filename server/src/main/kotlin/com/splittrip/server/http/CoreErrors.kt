package com.splittrip.server.http

import com.splittrip.core.Money
import com.splittrip.core.RateConverter
import com.splittrip.core.ValidationError

/** A `VALIDATION` error (SPEC 6) for a core validation failure, attached to the request field it concerns. */
fun ValidationError.toApiException(): ApiException =
    ApiException.validation("Some fields are invalid", mapOf(field to describe()))

/** Human-readable explanation of a core validation failure (English; the app shows its own localized messages). */
fun ValidationError.describe(): String = when (this) {
    is ValidationError.AmountOutOfRange -> "Must be between ${Money.MIN_AMOUNT_MINOR} and ${Money.MAX_AMOUNT_MINOR} minor units"
    ValidationError.NoParticipants -> "Choose at least one person"
    is ValidationError.DuplicateParticipant -> "A person appears twice"
    ValidationError.InputsNotAllowed -> "An equal split takes no per-person values"
    is ValidationError.MissingInput -> "Every person needs a value"
    is ValidationError.InputsMismatch -> "The values must cover exactly the people sharing the expense"
    is ValidationError.NegativeInput -> "Values cannot be negative"
    is ValidationError.NonPositiveShares -> "Every person needs at least 1 share"
    is ValidationError.ExactSumMismatch -> "The amounts must add up to the total (remaining: $remainingMinor)"
    is ValidationError.PercentSumMismatch -> "The percentages must add up to 100 % (remaining: $remainingBasisPoints basis points)"
    is ValidationError.InvalidRate ->
        "Use a positive rate up to ${RateConverter.MAX_RATE.toPlainString()} with at most ${RateConverter.MAX_RATE_SCALE} decimals (exactly 1 for the base currency)"
    ValidationError.BaseAmountOutOfRange -> "The converted amount is too large"
    ValidationError.SamePayerAndPayee -> "Choose two different people"
}
