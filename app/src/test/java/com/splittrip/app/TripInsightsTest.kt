package com.splittrip.app

import com.splittrip.app.data.PlanText
import com.splittrip.app.data.SplitMath
import com.splittrip.app.data.TripInsightsCalculator
import com.splittrip.app.model.Currency
import com.splittrip.app.model.Expense
import com.splittrip.app.model.Member
import com.splittrip.app.model.SplitMode
import com.splittrip.app.model.Trip
import com.splittrip.core.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class TripInsightsTest {
    private val a = Member("a", "Alice")
    private val b = Member("b", "Bob")
    private val c = Member("c", "Chloe")
    private val all = mapOf("a" to 1.0, "b" to 1.0, "c" to 1.0)
    private val day = 24L * 60 * 60 * 1000
    private val noon = 12L * 60 * 60 * 1000

    private fun krw(id: String, amount: Long, payer: String, dayIndex: Long, category: Category, custom: String? = null) =
        Expense(id, id, amount, Currency.KRW, payer, SplitMode.EQUAL, all, 1.0, dayIndex * day + noon, category, customCategory = custom)

    private val jeju = Trip(
        "t", "Jeju", Currency.KRW, listOf(a, b, c),
        listOf(
            krw("taxi", 30_000, "a", 0, Category.TRANSPORT),
            krw("dinner", 60_000, "b", 1, Category.OTHER, custom = "Street food"),
            krw("hotel", 120_000, "c", 1, Category.LODGING),
        ),
    )

    @Test
    fun totalsCategoriesAndDays() {
        val s = TripInsightsCalculator.of(jeju, ZoneOffset.UTC)
        assertEquals(210_000L, s.totalMinor)
        assertEquals(listOf("Lodging" to 120_000L, "Street food" to 60_000L, "Transport" to 30_000L), s.categories.map { it.name to it.totalMinor })
        assertEquals(2, s.days)
        assertEquals(105_000L, s.perDayMinor)
        assertEquals("hotel", s.biggest?.id)
    }

    @Test
    fun paidMinusShareIsTheBalance() {
        val s = TripInsightsCalculator.of(jeju, ZoneOffset.UTC)
        val balances = SplitMath.settle(jeju).balances.associate { it.member.id to it.netMinor }
        s.people.forEach { assertEquals(balances[it.member.id], it.paidMinor - it.shareMinor) }
        assertEquals(s.totalMinor, s.people.sumOf { it.shareMinor })
    }

    @Test
    fun serverSharesWinOverTheEstimate() {
        val euro = Expense("museum", "Museum", 2_400, Currency.EUR, "a", SplitMode.EQUAL, all, 1480.0, noon,
            baseAmountMinor = 35_520, baseShares = mapOf("a" to 11_840L, "b" to 11_840L, "c" to 11_840L))
        val s = TripInsightsCalculator.of(jeju.copy(expenses = listOf(euro)), ZoneOffset.UTC)
        assertEquals(35_520L, s.totalMinor)
        assertEquals(setOf(11_840L), s.people.map { it.shareMinor }.toSet())
        assertEquals(35_520L, s.people.first { it.member.id == "a" }.paidMinor)
    }

    @Test
    fun emptyTripHasNoNumbers() {
        val s = TripInsightsCalculator.of(jeju.copy(expenses = emptyList()), ZoneOffset.UTC)
        assertEquals(0L, s.totalMinor)
        assertEquals(0, s.days)
        assertEquals(0L, s.perDayMinor)
        assertTrue(s.categories.isEmpty())
    }

    @Test
    fun planTextListsEveryPayment() {
        val text = PlanText.of("Jeju", Currency.KRW, SplitMath.settle(jeju))
        assertTrue(text.startsWith("SplitTrip · Jeju\n"))
        assertTrue(text.contains("• Alice → Chloe: ₩40,000"))
        assertTrue(text.contains("• Bob → Chloe: ₩10,000"))
        assertTrue(text.endsWith("2 payments instead of 6."))
        assertEquals("SplitTrip · Jeju\nEveryone is even. Nothing to pay.", PlanText.of("Jeju", Currency.KRW, SplitMath.settle(jeju.copy(expenses = emptyList()))))
    }
}
