package com.splittrip.core

import kotlinx.serialization.Serializable

/** The currencies SplitTrip supports, with their number of minor-unit digits (SPEC 4.1). */
@Serializable
enum class Currency(val minorDigits: Int) {
    KRW(0),
    JPY(0),
    USD(2),
    EUR(2),
    GBP(2),
    CNY(2);

    companion object {
        /** Exact, case-sensitive ISO code lookup; `null` for anything unsupported. */
        fun fromCode(code: String): Currency? = entries.firstOrNull { it.name == code }
    }
}

/** Expense categories (SPEC 5). */
@Serializable
enum class Category { FOOD, TRANSPORT, LODGING, ACTIVITY, SHOPPING, OTHER }

/** The four ways an expense can be shared (SPEC 4.3). */
@Serializable
enum class SplitMode { EQUAL, EXACT, PERCENT, SHARES }

/**
 * Where an expense's exchange rate came from (SPEC 8). [NONE]: the expense is in the trip's base currency, so there was
 * no conversion and the rate is exactly 1 (DECISIONS D-028).
 */
@Serializable
enum class RateSource { LIVE, CACHE, FALLBACK, MANUAL, NONE }
