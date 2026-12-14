package com.splittrip.app

import com.splittrip.app.data.ExpenseSearch
import com.splittrip.app.model.Currency
import com.splittrip.app.model.Expense
import com.splittrip.app.model.Member
import com.splittrip.app.model.SplitMode
import com.splittrip.app.model.Trip
import com.splittrip.core.Category
import org.junit.Assert.assertEquals
import org.junit.Test

class ExpenseSearchTest {
    private val all = mapOf("a" to 1.0, "b" to 1.0)
    private fun e(id: String, title: String, payer: String, category: Category, custom: String? = null) =
        Expense(id, title, 1_000, Currency.KRW, payer, SplitMode.EQUAL, all, 1.0, 0L, category, customCategory = custom)

    private val trip = Trip(
        "t", "Jeju", Currency.KRW, listOf(Member("a", "Erwan"), Member("b", "리쥔이")),
        listOf(
            e("1", "Taxi to the airport", "a", Category.TRANSPORT),
            e("2", "Café Ludo", "b", Category.FOOD),
            e("3", "흑돼지 dinner", "b", Category.OTHER, custom = "Street food"),
        ),
    )

    private fun ids(query: String) = ExpenseSearch.filter(trip, query).map { it.id }

    @Test
    fun blankQueryShowsEverything() = assertEquals(listOf("1", "2", "3"), ids("   "))

    @Test
    fun matchesTitleCategoryAndPayerIgnoringCaseAndAccents() {
        assertEquals(listOf("1"), ids("TAXI"))
        assertEquals(listOf("2"), ids("cafe"))
        assertEquals(listOf("1"), ids("transport"))
        assertEquals(listOf("3"), ids("street"))
        assertEquals(listOf("2", "3"), ids("리쥔"))
        assertEquals(listOf("3"), ids("흑돼지"))
    }

    @Test
    fun everyWordMustMatch() {
        assertEquals(listOf("3"), ids("리쥔이 dinner"))
        assertEquals(emptyList<String>(), ids("taxi dinner"))
    }
}
