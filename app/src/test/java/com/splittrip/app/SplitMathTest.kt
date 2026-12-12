package com.splittrip.app

import com.splittrip.app.data.SplitMath
import com.splittrip.app.model.Currency
import com.splittrip.app.model.Expense
import com.splittrip.app.model.Member
import com.splittrip.app.model.SplitMode
import com.splittrip.app.model.Trip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

class SplitMathTest {
    private val a = Member("a", "Alice")
    private val b = Member("b", "Bob")
    private val c = Member("c", "Chloe")
    private val all = mapOf("a" to 1.0, "b" to 1.0, "c" to 1.0)

    private fun krw(id: String, amount: Long, payer: String) =
        Expense(id, id, amount, Currency.KRW, payer, SplitMode.EQUAL, all, 1.0, 0L)

    @Test
    fun jejuExampleFromProposal_sixPaymentsBecomeTwo() {
        val trip = Trip("t", "Jeju", Currency.KRW, listOf(a, b, c),
            listOf(krw("taxi", 30_000, "a"), krw("dinner", 60_000, "b"), krw("hotel", 120_000, "c")))
        val s = SplitMath.settle(trip)

        assertEquals(mapOf("a" to -40_000L, "b" to -10_000L, "c" to 50_000L), s.balances.associate { it.member.id to it.netMinor })
        assertEquals(2, s.payments.size)
        assertEquals(6, s.naivePaymentCount)
        assertEquals(setOf(Triple("a", "c", 40_000L), Triple("b", "c", 10_000L)),
            s.payments.map { Triple(it.from.id, it.to.id, it.amountMinor) }.toSet())
    }

    @Test
    fun equalSplitRemainderStillAddsUp() {
        val shares = SplitMath.shares(SplitMode.EQUAL, 100, all, 0)
        assertEquals(100L, shares.values.sum())
    }

    @Test
    fun percentAndExactValidation() {
        assertNotNull(SplitMath.validate(SplitMode.PERCENT, 1000, mapOf("a" to 50.0, "b" to 40.0), 0))
        assertNull(SplitMath.validate(SplitMode.PERCENT, 1000, mapOf("a" to 60.0, "b" to 40.0), 0))
        assertNull(SplitMath.validate(SplitMode.EXACT, 1250, mapOf("a" to 10.0, "b" to 2.5), 2))
    }

    @Test
    fun euroExpenseIsConvertedWithItsRate() {
        // 30.00 EUR paid by Alice, rate 1500 KRW/EUR, split between Alice and Bob.
        val e = Expense("e", "Museum", 3000, Currency.EUR, "a", SplitMode.EQUAL, mapOf("a" to 1.0, "b" to 1.0), 1500.0, 0L)
        val s = SplitMath.settle(Trip("t", "Paris", Currency.KRW, listOf(a, b), listOf(e)))
        assertEquals(22_500L, s.balances.first { it.member.id == "a" }.netMinor)
        assertEquals(-22_500L, s.balances.first { it.member.id == "b" }.netMinor)
    }

    @Test
    fun parseAndFormatMoney() {
        assertEquals(1250L, Currency.EUR.parseMinor("12.50"))
        assertNull(Currency.KRW.parseMinor("12.5"))
        assertEquals("₩30,000", Currency.KRW.format(30_000))
    }
}
