package com.splittrip.app.ui.format

import com.splittrip.core.Currency
import java.math.BigDecimal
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
