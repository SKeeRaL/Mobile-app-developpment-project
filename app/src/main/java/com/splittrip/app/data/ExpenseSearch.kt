package com.splittrip.app.data

import com.splittrip.app.model.Expense
import com.splittrip.app.model.Trip
import java.text.Normalizer
import java.util.Locale

/** The Expenses tab's search: every word typed must appear in the title, the category, the payer's name or the note. */
object ExpenseSearch {
    fun filter(trip: Trip, query: String): List<Expense> {
        val words = normalize(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return trip.expenses
        return trip.expenses.filter { e ->
            val haystack = normalize(listOf(e.title, e.categoryName, trip.member(e.payerId)?.name.orEmpty(), e.note.orEmpty()).joinToString(" "))
            words.all { it in haystack }
        }
    }

    /** Lower case without accents, so "cafe" finds "Café"; both sides are decomposed alike, so Hangul still matches. */
    private fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ")
            .trim()
}
