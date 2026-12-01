package com.splittrip.app.ui.format

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.splittrip.core.Currency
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
}

/**
 * Shows a typed amount with its whole part grouped by thousands ("1234567.5" → "1 234 567.5") and its decimal mark as
 * [decimal] (the locale's: "24.50" shows "24,50" in French), without changing the text the form keeps. The grouping
 * separator is a narrow no-break space, not the locale's `,` or `.`: the field accepts both as the decimal mark, so a
 * grouping comma would make "1,5" ambiguous (DECISIONS D-047). Anything that is not digits with at most one decimal
 * mark is shown as typed.
 */
class GroupedAmountTransformation(private val decimal: Char = '.') : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (raw.isEmpty() || raw.count { it == '.' || it == ',' } > 1 || raw.any { it !in '0'..'9' && it != '.' && it != ',' }) {
            return TransformedText(text, OffsetMapping.Identity)
        }
        val whole = raw.indexOfFirst { it == '.' || it == ',' }.let { if (it < 0) raw.length else it }
        val separators = if (whole > 3) (whole - 1) / 3 else 0
        if (separators == 0) {
            // Same length, only the decimal mark may change: the identity mapping still holds.
            val shown = if (whole < raw.length) raw.replaceRange(whole, whole + 1, decimal.toString()) else raw
            return TransformedText(AnnotatedString(shown), OffsetMapping.Identity)
        }
        val out = StringBuilder(raw.length + separators)
        val toOut = IntArray(raw.length + 1)
        val toRaw = IntArray(raw.length + separators + 1)
        raw.forEachIndexed { i, c ->
            if (i in 1 until whole && (whole - i) % 3 == 0) {
                toRaw[out.length] = i
                out.append(SEPARATOR)
            }
            toOut[i] = out.length
            toRaw[out.length] = i
            out.append(if (i == whole) decimal else c)
        }
        toOut[raw.length] = out.length
        toRaw[out.length] = raw.length
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = toOut[offset.coerceIn(0, raw.length)]
            override fun transformedToOriginal(offset: Int) = toRaw[offset.coerceIn(0, out.length)]
        }
        return TransformedText(AnnotatedString(out.toString()), mapping)
    }

    override fun equals(other: Any?) = other is GroupedAmountTransformation && other.decimal == decimal

    override fun hashCode() = decimal.hashCode()

    companion object {
        /** Narrow no-break space (U+202F). */
        const val SEPARATOR = ' '

        /** The decimal mark [locale] writes ("," in French and German, "." in English and Korean). */
        fun decimalFor(locale: Locale): Char = DecimalFormatSymbols.getInstance(locale).decimalSeparator
    }
}
