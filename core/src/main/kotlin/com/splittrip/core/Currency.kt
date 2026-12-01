package com.splittrip.core

/** The currencies SplitTrip supports, with their number of minor-unit digits (SPEC 4.1). */
enum class Currency(val minorDigits: Int) {
    KRW(0),
    JPY(0),
    USD(2),
    EUR(2),
    GBP(2),
    CNY(2);

    companion object {
        fun fromCode(code: String): Currency? = entries.firstOrNull { it.name == code }
    }
}
