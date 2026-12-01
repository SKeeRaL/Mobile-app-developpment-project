package com.splittrip.app.ui.format

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.splittrip.app.R
import com.splittrip.app.ui.components.currentLocale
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

/**
 * A single full date ("14 Mar 2026", "2026년 3월 14일") in the same pattern as the list rows, for the date field and the
 * expense detail: one date format across the app instead of the platform's medium style ("2026. 3. 14.").
 */
@Composable
fun fullDate(date: LocalDate): String {
    val pattern = stringResource(R.string.pattern_day_month_year)
    val locale = currentLocale()
    return remember(date, pattern, locale) { date.format(DateTimeFormatter.ofPattern(pattern, locale)) }
}
