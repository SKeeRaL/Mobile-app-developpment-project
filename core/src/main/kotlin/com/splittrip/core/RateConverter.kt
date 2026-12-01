package com.splittrip.core

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Conversion of expense amounts to the trip's base currency (SPEC 4.4).
 * A rate is the number of units of the **base** currency worth **1 unit** of the expense currency.
 */
object RateConverter {
    /** Maximum number of significant decimal places of a rate. */
    const val MAX_RATE_SCALE = 8

    /**
     * A rate is valid when it is > 0, has at most [MAX_RATE_SCALE] significant decimals and is exactly 1 when the
     * expense currency is the base currency. Integer rates such as `1500` are valid (see DECISIONS D-015).
     */
    fun isValidRate(rate: BigDecimal, currency: Currency, base: Currency): Boolean = when {
        rate.signum() <= 0 -> false
        rate.stripTrailingZeros().scale() > MAX_RATE_SCALE -> false
        currency == base -> rate.compareTo(BigDecimal.ONE) == 0
        else -> true
    }

    /** Parses a rate written as a plain decimal string (`"1480.55"`); `null` if it is not a number. */
    fun parseRate(text: String): BigDecimal? =
        if (RATE_PATTERN.matches(text)) BigDecimal(text) else null

    /**
     * `round_half_up(amountMinor / 10^minor(currency) · rate · 10^minor(base))`, computed exactly with [BigDecimal]
     * and rounded once, at the end.
     */
    fun toBaseMinor(amountMinor: Long, currency: Currency, base: Currency, rate: BigDecimal): Validated<Long> {
        if (!isValidRate(rate, currency, base)) return Validated.Invalid(ValidationError.InvalidRate(rate.toPlainString()))
        val converted = BigDecimal.valueOf(amountMinor)
            .movePointLeft(currency.minorDigits)
            .multiply(rate)
            .movePointRight(base.minorDigits)
            .setScale(0, RoundingMode.HALF_UP)
        return if (converted.bitLength() < Long.SIZE_BITS) {
            Validated.Valid(converted.longValueExact())
        } else {
            Validated.Invalid(ValidationError.BaseAmountOutOfRange)
        }
    }

    private fun BigDecimal.bitLength(): Int = unscaledValue().bitLength()

    private val RATE_PATTERN = Regex("""\d{1,12}(\.\d{1,20})?""")
}
