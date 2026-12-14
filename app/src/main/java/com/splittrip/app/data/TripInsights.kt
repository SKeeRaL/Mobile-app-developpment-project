package com.splittrip.app.data

import com.splittrip.app.model.Expense
import com.splittrip.app.model.Member
import com.splittrip.app.model.Trip
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToLong

/** What one category cost, in the trip's base currency. */
data class CategorySpend(val name: String, val totalMinor: Long)

/** What one person paid for the group and what their own share of the expenses was, in the base currency. */
data class PersonSpend(val member: Member, val paidMinor: Long, val shareMinor: Long)

/** The numbers of the Stats tab. All amounts are minor units of the trip's base currency. */
data class TripInsights(
    val totalMinor: Long,
    val categories: List<CategorySpend>,
    val people: List<PersonSpend>,
    val biggest: Expense?,
    /** Distinct calendar days with at least one expense. */
    val days: Int,
    val perDayMinor: Long,
)

/**
 * Builds the Stats tab from the expenses the app already holds, so it needs no extra request.
 *
 * Amounts come from the server's stored values ([Expense.baseAmountMinor], [Expense.baseShares]) when they are known;
 * an expense that has none yet (the in-memory fake) is converted with its rate snapshot instead.
 */
object TripInsightsCalculator {
    fun of(trip: Trip, zone: ZoneId = ZoneId.systemDefault()): TripInsights {
        val total = trip.expenses.sumOf { trip.baseMinorOf(it) }
        val categories = trip.expenses
            .groupBy { it.categoryName }
            .map { (name, list) -> CategorySpend(name, list.sumOf { trip.baseMinorOf(it) }) }
            .sortedWith(compareByDescending<CategorySpend> { it.totalMinor }.thenBy { it.name })
        val paid = mutableMapOf<String, Long>()
        val share = mutableMapOf<String, Long>()
        for (e in trip.expenses) {
            paid[e.payerId] = (paid[e.payerId] ?: 0L) + trip.baseMinorOf(e)
            for ((id, minor) in baseShares(trip, e)) share[id] = (share[id] ?: 0L) + minor
        }
        val people = trip.members
            .map { PersonSpend(it, paid[it.id] ?: 0L, share[it.id] ?: 0L) }
            .sortedWith(compareByDescending<PersonSpend> { it.paidMinor }.thenBy { it.member.id })
        val days = trip.expenses
            .map { Instant.ofEpochMilli(it.dateMillis).atZone(zone).toLocalDate() }
            .distinct().size
        return TripInsights(
            totalMinor = total,
            categories = categories,
            people = people,
            biggest = trip.expenses.maxWithOrNull(compareBy<Expense> { trip.baseMinorOf(it) }.thenByDescending { it.id }),
            days = days,
            perDayMinor = if (days == 0) 0L else total / days,
        )
    }

    /** Each person's share of [e] in the base currency: the server's values, else converted with the rate snapshot. */
    fun baseShares(trip: Trip, e: Expense): Map<String, Long> {
        if (e.baseShares.isNotEmpty()) return e.baseShares
        val toBase = e.rateToBase * trip.baseFactor(e.currency)
        return SplitMath.shares(e).mapValues { (_, minor) -> (minor * toBase).roundToLong() }
    }
}
