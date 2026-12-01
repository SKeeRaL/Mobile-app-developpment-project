package com.splittrip.app.ui.format

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/**
 * Trip date ranges for list rows: `12–15 Mar`, `28 Feb – 3 Mar`, `30 Dec 2026 – 2 Jan 2027`.
 * The day-month and day-month-year patterns come from string resources so that translations can reorder them.
 */
class DateFormat(dayMonthPattern: String, dayMonthYearPattern: String, locale: Locale) {
    private val dayMonth = DateTimeFormatter.ofPattern(dayMonthPattern, locale)
    private val dayMonthYear = DateTimeFormatter.ofPattern(dayMonthYearPattern, locale)

    /** `null` when there is no valid start date; a missing end date gives the start date alone. */
    fun range(start: String?, end: String?, today: LocalDate): String? {
        val from = parse(start) ?: return null
        val to = parse(end)?.takeIf { !it.isBefore(from) }
        val otherYear = from.year != today.year || (to != null && to.year != from.year)
        val fmt = if (otherYear) dayMonthYear else dayMonth
        return when {
            to == null || to == from -> from.format(fmt)
            to.year == from.year && to.month == from.month && dayFirst ->
                "${from.dayOfMonth}–${to.format(fmt)}"
            else -> "${from.format(fmt)} – ${to.format(fmt)}"
        }
    }

    /** The compact `12–15 Mar` form only makes sense when the pattern starts with the day. */
    private val dayFirst: Boolean = LocalDate.of(2000, 1, 23).format(dayMonth).startsWith("23")

    companion object {
        fun parse(value: String?): LocalDate? = try {
            value?.let(LocalDate::parse)
        } catch (_: DateTimeParseException) {
            null
        }
    }
}
