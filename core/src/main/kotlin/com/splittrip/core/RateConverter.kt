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

    /** Largest accepted rate (real rates between the supported currencies stay below 10^4; DECISIONS D-019). */
    val MAX_RATE: BigDecimal = BigDecimal(1_000_000)

    /**
     * A rate is valid when it is in (0, [MAX_RATE]], has at most [MAX_RATE_SCALE] significant decimals and is exactly 1
     * when the expense currency is the base currency. Integer rates such as `1500` are valid (DECISIONS D-015).
     */
    fun isValidRate(rate: BigDecimal, currency: Currency, base: Currency): Boolean = when {
        rate.signum() <= 0 || rate > MAX_RATE -> false
        rate.stripTrailingZeros().scale() > MAX_RATE_SCALE -> false
        currency == base -> rate.compareTo(BigDecimal.ONE) == 0
        else -> true
    }

    /** Parses a rate written as a plain decimal string (`"1480.55"`); `null` if it is not a number. */
    fun parseRate(text: String): BigDecimal? =
        if (RATE_PATTERN.matches(text)) BigDecimal(text) else null

    /**
     * `round_half_up(amountMinor / 10^minor(currency) · rate · 10^minor(base))`, computed exactly with [BigDecimal]
     * and rounded once, at the end. The amount must be a valid expense amount and the result at most
     * [Money.MAX_BASE_AMOUNT_MINOR].
     */
    fun toBaseMinor(amountMinor: Long, currency: Currency, base: Currency, rate: BigDecimal): Validated<Long> {
        if (!Money.isValidAmount(amountMinor)) return Validated.Invalid(ValidationError.AmountOutOfRange(amountMinor))
        if (!isValidRate(rate, currency, base)) return Validated.Invalid(ValidationError.InvalidRate(rate.toPlainString()))
        val converted = BigDecimal.valueOf(amountMinor)
            .movePointLeft(currency.minorDigits)
            .multiply(rate)
            .movePointRight(base.minorDigits)
            .setScale(0, RoundingMode.HALF_UP)
        return if (converted <= MAX_BASE) {
            Validated.Valid(converted.longValueExact())
        } else {
            Validated.Invalid(ValidationError.BaseAmountOutOfRange)
        }
    }

    private val MAX_BASE = BigDecimal.valueOf(Money.MAX_BASE_AMOUNT_MINOR)
    private val RATE_PATTERN = Regex("""\d{1,7}(\.\d{1,20})?""")
}
