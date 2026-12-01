package com.splittrip.app.ui.format

import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

object RateFormat {
    /** A rate with the locale's grouping and decimal mark and all its decimals (at most 8), never through Double. */
    fun format(rate: BigDecimal, locale: Locale): String =
        DecimalFormat("#,##0.########", DecimalFormatSymbols.getInstance(locale)).format(rate)
}
