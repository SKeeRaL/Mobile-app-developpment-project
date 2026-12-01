package com.splittrip.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CurrencyTest {
    @Test
    fun `minor digits follow SPEC 4_1`() {
        val digits = Currency.entries.associate { it.name to it.minorDigits }
        assertEquals(mapOf("KRW" to 0, "JPY" to 0, "USD" to 2, "EUR" to 2, "GBP" to 2, "CNY" to 2), digits)
    }

    @Test
    fun `unknown codes are rejected`() {
        assertEquals(Currency.EUR, Currency.fromCode("EUR"))
        assertNull(Currency.fromCode("eur"))
        assertNull(Currency.fromCode("XYZ"))
    }
}
