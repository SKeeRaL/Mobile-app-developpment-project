package com.splittrip.app.ui.format

import androidx.compose.ui.text.AnnotatedString
import com.splittrip.core.Currency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class AmountInputTest {
    private fun grouped(text: String, decimal: Char = '.') =
        GroupedAmountTransformation(decimal).filter(AnnotatedString(text))

    @Test
    fun `the amount field shows the whole part grouped by thousands and maps the cursor both ways`() {
        val s = GroupedAmountTransformation.SEPARATOR
        assertEquals("1${s}234${s}567.50", grouped("1234567.50").text.text)
        assertEquals("60${s}000", grouped("60000").text.text)
        // The decimal mark is always shown as the UI language's, whichever of `.` and `,` was typed.
        assertEquals("1${s}234.5", grouped("1234,5").text.text)
        assertEquals("999", grouped("999").text.text)
        assertEquals("", grouped("").text.text)
        // Not a plain number: shown exactly as typed.
        assertEquals("12a345", grouped("12a345").text.text)
        assertEquals("1.234.5", grouped("1.234.5").text.text)

        val mapping = grouped("1234567").offsetMapping // shown "1 234 567"
        assertEquals(0, mapping.originalToTransformed(0))
        assertEquals(2, mapping.originalToTransformed(1)) // after "1" the cursor jumps the separator
        assertEquals(9, mapping.originalToTransformed(7))
        assertEquals(1, mapping.transformedToOriginal(1)) // on the separator → before "2"
        assertEquals(1, mapping.transformedToOriginal(2))
        assertEquals(7, mapping.transformedToOriginal(9))
        for (offset in 0..7) assertEquals(offset, mapping.transformedToOriginal(mapping.originalToTransformed(offset)))
    }

    @Test
    fun `in French the typed text keeps its point but the field shows a comma`() {
        val s = GroupedAmountTransformation.SEPARATOR
        val comma = GroupedAmountTransformation.decimalFor(Locale.FRENCH)
        assertEquals(',', comma)
        assertEquals('.', GroupedAmountTransformation.decimalFor(Locale.KOREAN))
        assertEquals("24,00", grouped("24.00", comma).text.text)
        assertEquals("12,5", grouped("12,5", comma).text.text)
        assertEquals("1${s}475,5", grouped("1475.5", comma).text.text)
        assertEquals("30${s}000", grouped("30000", comma).text.text)
        // Same length when nothing is grouped, so the cursor maps one to one.
        val mapping = grouped("24.0", comma).offsetMapping
        for (offset in 0..4) assertEquals(offset, mapping.originalToTransformed(offset))
    }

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
