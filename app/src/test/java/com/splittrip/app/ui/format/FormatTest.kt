package com.splittrip.app.ui.format

import com.splittrip.core.Currency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class MoneyFormatTest {
    private val en = Locale.US

    @Test
    fun `KRW has no decimals and locale grouping`() {
        assertEquals("₩40,000", MoneyFormat.format(40_000, Currency.KRW, locale = en))
        assertEquals("¥1,234,567", MoneyFormat.format(1_234_567, Currency.JPY, locale = en))
    }

    @Test
    fun `two-decimal currencies show every minor unit`() {
        assertEquals("€12.50", MoneyFormat.format(1_250, Currency.EUR, locale = en))
        assertEquals("$0.01", MoneyFormat.format(1, Currency.USD, locale = en))
        assertEquals("CN¥10.00", MoneyFormat.format(1_000, Currency.CNY, locale = en))
    }

    @Test
    fun `signs use a true minus and an explicit plus only when signed`() {
        assertEquals("−₩40,000", MoneyFormat.format(-40_000, Currency.KRW, locale = en))
        assertEquals("−₩40,000", MoneyFormat.format(-40_000, Currency.KRW, signed = true, locale = en))
        assertEquals("+₩50,000", MoneyFormat.format(50_000, Currency.KRW, signed = true, locale = en))
        assertEquals("₩50,000", MoneyFormat.format(50_000, Currency.KRW, locale = en))
        assertEquals("₩0", MoneyFormat.format(0, Currency.KRW, signed = true, locale = en))
    }

    @Test
    fun `extreme values are exact`() {
        assertEquals("−€92,233,720,368,547,758.08", MoneyFormat.format(Long.MIN_VALUE, Currency.EUR, locale = en))
        assertEquals("₩9,223,372,036,854,775,807", MoneyFormat.format(Long.MAX_VALUE, Currency.KRW, locale = en))
    }

    @Test
    fun `grouping and decimal mark follow the locale`() {
        assertEquals("€1.234,56", MoneyFormat.format(123_456, Currency.EUR, locale = Locale.GERMANY))
        assertEquals("₩40,000", MoneyFormat.format(40_000, Currency.KRW, locale = Locale.KOREA))
    }

    @Test
    fun `spoken numbers are unsigned and drop a fraction of zeros only`() {
        assertEquals("40,000", MoneyFormat.spokenNumber(-40_000, Currency.KRW, en))
        assertEquals("12", MoneyFormat.spokenNumber(1_200, Currency.USD, en))
        assertEquals("12.50", MoneyFormat.spokenNumber(-1_250, Currency.EUR, en))
        assertEquals("0.05", MoneyFormat.spokenNumber(5, Currency.GBP, en))
        assertEquals("92,233,720,368,547,758.08", MoneyFormat.spokenNumber(Long.MIN_VALUE, Currency.EUR, en))
        assertEquals("1.234,56", MoneyFormat.spokenNumber(123_456, Currency.EUR, Locale.GERMANY))
    }

    @Test
    fun `plural quantity keeps the CLDR category of the spoken amount`() {
        // Whole amounts: the integer itself (en one only for 1; fr one for 0 and 1).
        assertEquals(1, MoneyFormat.pluralQuantity(1, Currency.KRW))
        assertEquals(1, MoneyFormat.pluralQuantity(-100, Currency.USD))
        assertEquals(40_000, MoneyFormat.pluralQuantity(-40_000, Currency.KRW))
        assertEquals(0, MoneyFormat.pluralQuantity(0, Currency.EUR))
        // With a fraction: integer part 0 or 1 -> 0 (en other, fr one); larger -> 2 (other everywhere).
        assertEquals(0, MoneyFormat.pluralQuantity(150, Currency.EUR))
        assertEquals(0, MoneyFormat.pluralQuantity(-5, Currency.USD))
        assertEquals(2, MoneyFormat.pluralQuantity(1_250, Currency.EUR))
        // Too large for an Int: whole millions keep fr "many", the rest is "other".
        assertEquals(1_000_000, MoneyFormat.pluralQuantity(5_000_000_000_000, Currency.KRW))
        assertEquals(2, MoneyFormat.pluralQuantity(5_000_000_001, Currency.KRW))
        assertEquals(2, MoneyFormat.pluralQuantity(Long.MIN_VALUE, Currency.EUR))
    }
}

class DateFormatTest {
    private val dates = DateFormat("d MMM", "d MMM yyyy", Locale.UK)
    private val today = LocalDate.of(2026, 3, 1)

    @Test
    fun `same month is compact`() = assertEquals("12–15 Mar", dates.range("2026-03-12", "2026-03-15", today))

    @Test
    fun `different months show both`() = assertEquals("28 Feb – 3 Mar", dates.range("2026-02-28", "2026-03-03", today))

    @Test
    fun `other years show the year`() =
        assertEquals("30 Dec 2025 – 2 Jan 2026", dates.range("2025-12-30", "2026-01-02", today))

    @Test
    fun `single day and missing end`() {
        assertEquals("12 Mar", dates.range("2026-03-12", "2026-03-12", today))
        assertEquals("12 Mar", dates.range("2026-03-12", null, today))
    }

    @Test
    fun `no or invalid start gives null, end before start is ignored`() {
        assertNull(dates.range(null, "2026-03-12", today))
        assertNull(dates.range("12/03/2026", null, today))
        assertEquals("12 Mar", dates.range("2026-03-12", "2026-03-01", today))
    }
}
