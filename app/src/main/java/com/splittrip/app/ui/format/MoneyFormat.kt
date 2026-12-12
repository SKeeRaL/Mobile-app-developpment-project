package com.splittrip.app.ui.format

import com.splittrip.core.Currency
import java.math.BigDecimal
import java.math.BigInteger
import java.text.NumberFormat
import java.util.Locale

/**
 * Display formatting of minor-unit amounts (DESIGN §2 MoneyText): locale grouping, the currency's own number of decimals,
 * symbol before the number, true minus sign U+2212 and an explicit `+` when [signed]. Never rounds: every minor unit is
 * shown.
 */
object MoneyFormat {
    const val MINUS = '−'

    /** CNY uses `CN¥` so that it can never be read as yen (DECISIONS D-034). */
    fun symbol(currency: Currency): String = when (currency) {
        Currency.KRW -> "₩"
        Currency.JPY -> "¥"
        Currency.USD -> "$"
        Currency.EUR -> "€"
        Currency.GBP -> "£"
        Currency.CNY -> "CN¥"
    }

    /** The number only, without sign or symbol: `40,000`, `12.50` (grouping and decimal mark follow [locale]). */
    fun number(amountMinor: Long, currency: Currency, locale: Locale = Locale.getDefault()): String {
        val format = NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = currency.minorDigits
            maximumFractionDigits = currency.minorDigits
            isGroupingUsed = true
        }
        return format.format(BigDecimal.valueOf(amountMinor, currency.minorDigits).abs())
    }

    /**
     * The number as a screen reader should say it: unsigned, grouped, and without a fraction of zeros (`12`, not `12.00`;
     * `12.50` stays as is). Combined with a currency name and a sign word by `spokenMoney()`.
     */
    fun spokenNumber(amountMinor: Long, currency: Currency, locale: Locale = Locale.getDefault()): String {
        if (currency.minorDigits == 0 || amountMinor % pow10(currency.minorDigits) == 0L) {
            val format = NumberFormat.getNumberInstance(locale).apply {
                maximumFractionDigits = 0
                isGroupingUsed = true
            }
            return format.format(BigDecimal.valueOf(amountMinor, currency.minorDigits).abs().setScale(0))
        }
        return number(amountMinor, currency, locale)
    }

    /**
     * The quantity to hand to Android's plural resources so that the currency name agrees with [spokenNumber] in each
     * shipped language (CLDR rules: en one = 1 without fraction; fr one = integer part 0 or 1, many = whole millions;
     * ko has no plural). Android only takes an `Int`, so an amount with a fraction, or one too large for an `Int`, is
     * mapped to an `Int` of the same category: 0 for "integer part 0 or 1 with a fraction" (en other, fr one), 2 for
     * any other "other", 1 000 000 for a whole number of millions.
     */
    fun pluralQuantity(amountMinor: Long, currency: Currency): Int {
        val integer = BigDecimal.valueOf(amountMinor, currency.minorDigits).abs().toBigInteger()
        val hasFraction = amountMinor % pow10(currency.minorDigits) != 0L
        return when {
            hasFraction -> if (integer <= BigInteger.ONE) 0 else 2
            integer <= Int.MAX_VALUE.toBigInteger() -> integer.toInt()
            integer.mod(MILLION) == BigInteger.ZERO -> 1_000_000
            else -> 2
        }
    }

    private val MILLION = BigInteger.valueOf(1_000_000)

    private fun pow10(digits: Int): Long {
        var result = 1L
        repeat(digits) { result *= 10 }
        return result
    }

    /**
     * `₩40,000`, `−€12.50`; with [signed] a positive amount gets `+` (`+₩50,000`). Zero never has a sign.
     * Negative amounts always show the minus, signed or not: a sign is never dropped silently.
     */
    fun format(amountMinor: Long, currency: Currency, signed: Boolean = false, locale: Locale = Locale.getDefault()): String {
        val sign = when {
            amountMinor < 0 -> MINUS.toString()
            amountMinor > 0 && signed -> "+"
            else -> ""
        }
        return sign + symbol(currency) + number(amountMinor, currency, locale)
    }
}
