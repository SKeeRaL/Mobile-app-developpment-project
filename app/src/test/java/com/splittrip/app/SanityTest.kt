package com.splittrip.app

import com.splittrip.core.Currency
import org.junit.Assert.assertEquals
import org.junit.Test

class SanityTest {
    @Test
    fun coreIsOnTheClasspath() {
        assertEquals(0, Currency.KRW.minorDigits)
    }
}
