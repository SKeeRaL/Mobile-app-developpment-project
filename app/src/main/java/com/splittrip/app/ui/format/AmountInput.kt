package com.splittrip.app.ui.format

import com.splittrip.core.Currency
import com.splittrip.core.Money
import java.math.BigDecimal
import java.math.BigInteger
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Typed amounts → integers, never through floating point (SPEC 4.1). Accepts digits with one decimal separator
 * (`.` or `,`, whatever the locale) and ignores spaces and apostrophes used as grouping; refuses more decimals than the
 * currency has. `null` = not a valid number (empty, letters, two separators, too many decimals).
 */
object AmountInput {
    /** `"24.5"` EUR → 2450; `"30000"` KRW → 30000; `"1.5"` KRW → null. */
    fun parseMinor(text: String, currency: Currency): Long? = parseScaled(text, currency.minorDigits)

    /** Percent with up to 2 decimals → basis points: `"33.33"` → 3333, `"100"` → 10000. */
    fun parseBasisPoints(text: String): Long? = parseScaled(text, 2)

    /** Whole shares: `"2"` → 2. */
    fun parseWhole(text: String): Long? = parseScaled(text, 0)

    /** Minor units back to editable text without grouping: 2450 EUR → `"24.50"`, 30000 KRW → `"30000"`. */
    fun formatMinor(amountMinor: Long, currency: Currency): String =
        BigDecimal.valueOf(amountMinor, currency.minorDigits).toPlainString()

    /** Basis points back to editable text: 3333 → `"33.33"`, 5000 → `"50"`. */
    fun formatBasisPoints(basisPoints: Long): String =
        BigDecimal.valueOf(basisPoints, 2).stripTrailingZeros().toPlainString()

    /** Basis points for display with the locale's separator: 1250 → `"12.5"` (en) / `"12,5"` (fr). */
    fun displayBasisPoints(basisPoints: Long, locale: Locale): String {
        val format = DecimalFormat("0.##", DecimalFormatSymbols.getInstance(locale))
        return format.format(BigDecimal.valueOf(basisPoints, 2))
    }

    private val GROUPING = Regex("[\\s'  ]")

    private fun parseScaled(text: String, digits: Int): Long? {
        val cleaned = text.replace(GROUPING, "")
        if (cleaned.isEmpty() || cleaned.length > MAX_LENGTH) return null
        val separators = cleaned.count { it == '.' || it == ',' }
        if (separators > 1 || cleaned.any { !it.isDigit() && it != '.' && it != ',' }) return null
        if (cleaned.any { it.isDigit() && it !in '0'..'9' }) return null
        val parts = cleaned.split('.', ',')
        val whole = parts[0]
        val fraction = parts.getOrElse(1) { "" }
        if (whole.isEmpty() && fraction.isEmpty()) return null
        if (fraction.length > digits) return null
        val unscaled = BigInteger((whole.ifEmpty { "0" }) + fraction.padEnd(digits, '0'))
        return if (unscaled.bitLength() < 63) unscaled.toLong() else null
    }

    /** Longer than any valid amount (10^12 minor units with separators); keeps BigInteger parsing cheap. */
    private const val MAX_LENGTH = 24

    fun isValidAmount(amountMinor: Long?): Boolean = amountMinor != null && Money.isValidAmount(amountMinor)
}
