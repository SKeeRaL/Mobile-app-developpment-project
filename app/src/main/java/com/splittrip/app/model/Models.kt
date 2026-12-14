package com.splittrip.app.model

import com.splittrip.core.Category
import com.splittrip.core.RateSource
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Currencies in the proposal (KRW, EUR, USD) plus the other three the server supports. Amounts are stored in minor
 * units (KRW and JPY have none, the others have cents).
 */
enum class Currency(val symbol: String, val decimals: Int) {
    KRW("₩", 0),
    EUR("€", 2),
    USD("$", 2),
    JPY("¥", 0),
    GBP("£", 2),
    CNY("CN¥", 2);

    /** The same currency in the shared core module (wire format). */
    val core: com.splittrip.core.Currency get() = com.splittrip.core.Currency.valueOf(name)

    /** "12.50" -> 1250 for EUR, "30000" -> 30000 for KRW. Returns null when the text is not a valid positive amount. */
    fun parseMinor(text: String): Long? {
        val cleaned = text.replace(",", "").trim()
        if (cleaned.isEmpty()) return null
        return try {
            val value = BigDecimal(cleaned)
            if (value.signum() < 0 || value.scale() > decimals) null
            else value.movePointRight(decimals).setScale(0, RoundingMode.UNNECESSARY).longValueExact()
        } catch (e: Exception) {
            null
        }
    }

    fun format(minor: Long): String {
        val value = BigDecimal.valueOf(minor).movePointLeft(decimals)
        val pattern = if (decimals == 0) "%,.0f" else "%,.${decimals}f"
        val sign = if (minor < 0) "−" else ""
        return sign + symbol + String.format(Locale.US, pattern, value.abs())
    }

    /** Plain number for an edit field, e.g. 1250 -> "12.50". */
    fun toInput(minor: Long): String = BigDecimal.valueOf(minor).movePointLeft(decimals).toPlainString()
}

/** Display names of the built-in categories. */
val Category.label: String
    get() = when (this) {
        Category.FOOD -> "Food"
        Category.TRANSPORT -> "Transport"
        Category.LODGING -> "Lodging"
        Category.ACTIVITY -> "Activity"
        Category.SHOPPING -> "Shopping"
        Category.OTHER -> "Other"
    }

enum class SplitMode(val label: String, val hint: String) {
    EQUAL("Equal", "Everyone selected pays the same"),
    EXACT("Exact", "Type the exact amount for each person"),
    PERCENT("Percent", "Percentages must add up to 100"),
    SHARES("Shares", "e.g. 2 shares pays twice as much as 1");
}

data class User(
    val id: String,
    val name: String,
    val email: String,
    val homeCurrency: Currency,
)

/** A person in a trip. [userId] is set once they have an account linked to this place in the trip. */
data class Member(
    val id: String,
    val name: String,
    val email: String? = null,
    val userId: String? = null,
)

/**
 * One expense keeps its own currency and the exchange rate of its day (rateToBase),
 * as described on slide 3 of the proposal.
 *
 * splitValues meaning depends on splitMode:
 *  - EQUAL:   memberId -> 1.0 for everyone who takes part
 *  - EXACT:   memberId -> amount in major units of [currency]
 *  - PERCENT: memberId -> percent
 *  - SHARES:  memberId -> number of shares
 */
data class Expense(
    val id: String,
    val title: String,
    val amountMinor: Long,
    val currency: Currency,
    val payerId: String,
    val splitMode: SplitMode,
    val splitValues: Map<String, Double>,
    val rateToBase: Double,
    val dateMillis: Long,
    val category: Category = Category.OTHER,
    /** The amount in the trip's base currency as the server stored it (exact); null until saved. */
    val baseAmountMinor: Long? = null,
    /** A category the users named themselves; it refines [Category.OTHER]. */
    val customCategory: String? = null,
    /** Where the stored rate came from (live API, cache, built-in table, typed by hand); null until saved. */
    val rateSource: RateSource? = null,
    /** The stored rate exactly as the server keeps it, e.g. "1480.55"; null until saved. */
    val rateText: String? = null,
    /** Each person's share in the trip's base currency as the server stored it; empty until saved. */
    val baseShares: Map<String, Long> = emptyMap(),
    /** A rate typed by hand (1 unit of [currency] in the base currency), sent instead of today's rate. */
    val rateOverride: String? = null,
    /** The server's version of this expense when it was read; sent back on edit so a newer save is never overwritten. */
    val updatedAt: String? = null,
    /** Free text kept with the expense (what was in it, who forgot their wallet…). */
    val note: String? = null,
    /** New expenses only: an id made once per form, so a repeated save never creates a second expense (D-074). */
    val requestId: String? = null,
) {
    /** What the screens call the category: the custom name, or the built-in one. */
    val categoryName: String
        get() = customCategory ?: category.label

    /** The calendar day, for grouping the list ("Tue, Dec 1"). */
    val dayLabel: String
        get() = SimpleDateFormat("EEE, MMM d", Locale.US).format(Date(dateMillis))

    val dateLabel: String
        get() = SimpleDateFormat("MMM d", Locale.US).format(Date(dateMillis))
}

data class Trip(
    val id: String,
    val name: String,
    val baseCurrency: Currency,
    val members: List<Member>,
    val expenses: List<Expense>,
    val ownerUserId: String? = null,
    /** 8-character code friends type to join the trip with their own account. */
    val inviteCode: String? = null,
    /** The signed-in user's balance in the base currency: negative = owes, positive = gets back. Null if unknown. */
    val myNetMinor: Long? = null,
) {
    fun member(id: String): Member? = members.find { it.id == id }

    /** The member linked to this account, if any. */
    fun memberOf(userId: String?): Member? = userId?.let { u -> members.find { it.userId == u } }

    /** Total spent, converted to the trip's base currency. */
    val totalBaseMinor: Long
        get() = expenses.sumOf { baseMinorOf(it) }

    /** One expense in the base currency: the server's exact amount when known, else an estimate from its rate. */
    fun baseMinorOf(e: Expense): Long = e.baseAmountMinor ?: Math.round(e.amountMinor * e.rateToBase * baseFactor(e.currency))

    /** Converts minor units between currencies with different decimal counts. */
    fun baseFactor(from: Currency): Double =
        Math.pow(10.0, (baseCurrency.decimals - from.decimals).toDouble())
}

/** Net position of one member in the trip's base currency. Positive = is owed money. */
data class Balance(val member: Member, val netMinor: Long)

data class Payment(val from: Member, val to: Member, val amountMinor: Long)

/** A payment someone recorded from the settle-up plan; it can be undone. */
data class RecordedPayment(
    val id: String,
    val from: Member,
    val to: Member,
    val amountMinor: Long,
    val createdAtMillis: Long,
)

data class Settlement(
    val balances: List<Balance>,
    val payments: List<Payment>,
    /** How many payments it would take to pay back expense by expense. */
    val naivePaymentCount: Int,
    /** Payments already recorded, newest first. */
    val recorded: List<RecordedPayment> = emptyList(),
    /** False when the server fell back to the greedy plan (more than 12 people with a balance). */
    val optimal: Boolean = true,
)
