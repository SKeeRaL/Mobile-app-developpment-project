package com.splittrip.server.http

import com.splittrip.core.TextRules
import java.time.LocalDate
import java.time.format.DateTimeParseException

/** Input limits (SPEC 7). Name, title and note rules live in `:core` [TextRules] so that the app checks the same. */
object Limits {
    const val NAME_MAX = TextRules.NAME_MAX
    const val TITLE_MAX = TextRules.TITLE_MAX
    const val CATEGORY_MAX = TextRules.CATEGORY_MAX
    const val NOTE_MAX = TextRules.NOTE_MAX
    const val EMAIL_MAX = 254
    const val PASSWORD_MIN = 8

    /** BCrypt (at.favre, strict mode) accepts at most 71 bytes; longer is rejected instead of silently truncated. */
    const val PASSWORD_MAX_BYTES = 71
    const val PARTICIPANTS_PER_TRIP = 50
    const val EXPENSES_PER_TRIP = 5_000
    const val PAYMENTS_PER_TRIP = 5_000
    const val REQUEST_BODY_BYTES = 64L * 1024

    private val EMAIL = Regex("""^[^@\s]+@[^@\s]+\.[^@\s]+$""")

    fun isEmail(value: String): Boolean = value.length <= EMAIL_MAX && EMAIL.matches(value)

    /** A trimmed, non-blank, single-line name of at most [max] characters (code points). */
    fun isName(value: String, max: Int = NAME_MAX): Boolean = TextRules.isName(value, max)

    fun isPassword(value: String): Boolean = value.length >= PASSWORD_MIN && fitsBcrypt(value)

    fun fitsBcrypt(value: String): Boolean = value.toByteArray(Charsets.UTF_8).size <= PASSWORD_MAX_BYTES

    private val DATE = Regex("""^\d{4}-\d{2}-\d{2}$""")

    /** A calendar date written exactly `yyyy-MM-dd` (years 1900–2999), or `null`. */
    fun parseDate(value: String): LocalDate? {
        if (!DATE.matches(value)) return null
        val date = try {
            LocalDate.parse(value)
        } catch (_: DateTimeParseException) {
            return null
        }
        return date.takeIf { it.year in 1900..2999 }
    }

    /** A free-text note of at most [NOTE_MAX] code points. */
    fun isNoteLength(value: String): Boolean = TextRules.isNoteLength(value)

    /** No control or format characters other than line breaks (`\n`, `\r`) and tabs. */
    fun isNoteText(value: String): Boolean = TextRules.isNoteText(value)
}
