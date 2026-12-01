package com.splittrip.app.ui.format

import com.splittrip.core.Currency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class AmountInputTest {
    @Test
    fun `amounts become minor units of their currency without floating point`() {
        assertEquals(2450L, AmountInput.parseMinor("24.5", Currency.EUR))
        assertEquals(2450L, AmountInput.parseMinor("24,50", Currency.EUR))
        assertEquals(2400L, AmountInput.parseMinor("24", Currency.EUR))
        assertEquals(5L, AmountInput.parseMinor(".05", Currency.USD))
        assertEquals(2400L, AmountInput.parseMinor("24.", Currency.EUR))
        assertEquals(30_000L, AmountInput.parseMinor("30000", Currency.KRW))
        assertEquals(30_000L, AmountInput.parseMinor("30 000", Currency.KRW))
        assertEquals(30_000L, AmountInput.parseMinor("30 000", Currency.KRW))
        // 0.1 + 0.2 style values are exact.
        assertEquals(30L, AmountInput.parseMinor("0.30", Currency.GBP))
        assertEquals(1_000_000_000_000L, AmountInput.parseMinor("10000000000.00", Currency.USD))
    }

    @Test
    fun `invalid text is refused, never rounded`() {
        assertNull(AmountInput.parseMinor("", Currency.EUR))
        assertNull(AmountInput.parseMinor(".", Currency.EUR))
        assertNull(AmountInput.parseMinor("1.5", Currency.KRW))
        assertNull(AmountInput.parseMinor("24.505", Currency.EUR))
        assertNull(AmountInput.parseMinor("1.2.3", Currency.EUR))
        assertNull(AmountInput.parseMinor("1,000.50", Currency.EUR))
        assertNull(AmountInput.parseMinor("-5", Currency.EUR))
        assertNull(AmountInput.parseMinor("1e3", Currency.EUR))
        assertNull(AmountInput.parseMinor("٣", Currency.KRW))
        assertNull(AmountInput.parseMinor("9".repeat(20), Currency.KRW))
        assertNull(AmountInput.parseMinor("9".repeat(30), Currency.KRW))
    }

    @Test
    fun `percent and shares inputs`() {
        assertEquals(3333L, AmountInput.parseBasisPoints("33.33"))
        assertEquals(10_000L, AmountInput.parseBasisPoints("100"))
        assertEquals(1250L, AmountInput.parseBasisPoints("12,5"))
        assertNull(AmountInput.parseBasisPoints("33.333"))
        assertEquals(2L, AmountInput.parseWhole("2"))
        assertNull(AmountInput.parseWhole("1.5"))
    }

    @Test
    fun `values are written back as editable text`() {
        assertEquals("24.50", AmountInput.formatMinor(2450, Currency.EUR))
        assertEquals("0.05", AmountInput.formatMinor(5, Currency.USD))
        assertEquals("30000", AmountInput.formatMinor(30_000, Currency.KRW))
        assertEquals("33.33", AmountInput.formatBasisPoints(3333))
        assertEquals("50", AmountInput.formatBasisPoints(5000))
        assertEquals("12.5", AmountInput.displayBasisPoints(1250, Locale.ENGLISH))
        assertEquals("12,5", AmountInput.displayBasisPoints(1250, Locale.FRENCH))
    }
}
