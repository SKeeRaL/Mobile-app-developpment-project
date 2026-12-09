package com.splittrip.app.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Currencies in the proposal: KRW, EUR, USD. Amounts are stored in minor units (KRW has none, EUR/USD have cents). */
enum class Currency(val symbol: String, val decimals: Int) {
    KRW("₩", 0),
    EUR("€", 2),
    USD("$", 2);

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

data class Member(
    val id: String,
    val name: String,
    val email: String? = null,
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
) {
    val dateLabel: String
        get() = SimpleDateFormat("MMM d", Locale.US).format(Date(dateMillis))
}

data class Trip(
    val id: String,
    val name: String,
    val baseCurrency: Currency,
    val members: List<Member>,
    val expenses: List<Expense>,
) {
    fun member(id: String): Member? = members.find { it.id == id }

    /** Total spent, converted to the trip's base currency. */
    val totalBaseMinor: Long
        get() = expenses.sumOf { Math.round(it.amountMinor * it.rateToBase * baseFactor(it.currency)) }

    /** Converts minor units between currencies with different decimal counts. */
    fun baseFactor(from: Currency): Double =
        Math.pow(10.0, (baseCurrency.decimals - from.decimals).toDouble())
}

/** Net position of one member in the trip's base currency. Positive = is owed money. */
data class Balance(val member: Member, val netMinor: Long)

data class Payment(val from: Member, val to: Member, val amountMinor: Long)

data class Settlement(
    val balances: List<Balance>,
    val payments: List<Payment>,
    /** How many payments it would take to pay back expense by expense. */
    val naivePaymentCount: Int,
)
