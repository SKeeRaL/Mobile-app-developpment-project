package com.splittrip.server.http

import java.time.LocalDate
import java.time.format.DateTimeParseException

/** Input limits (SPEC 7). */
object Limits {
    const val NAME_MAX = 80
    const val TITLE_MAX = 120
    const val NOTE_MAX = 500
    const val EMAIL_MAX = 254
    const val PASSWORD_MIN = 8

    /** BCrypt (at.favre, strict mode) accepts at most 71 bytes; longer is rejected instead of silently truncated. */
    const val PASSWORD_MAX_BYTES = 71
    const val PARTICIPANTS_PER_TRIP = 50
    const val EXPENSES_PER_TRIP = 5_000
    const val PAYMENTS_PER_TRIP = 5_000
    const val REQUEST_BODY_BYTES = 64L * 1024

    private val EMAIL = Regex("""^[^@\s]+@[^@\s]+\.[^@\s]+$""")

    /** Control, format (zero-width, bidi overrides) and line/paragraph separator characters. */
    private val INVISIBLE = Regex("""[\p{Cc}\p{Cf}\p{Zl}\p{Zp}]""")

    fun isEmail(value: String): Boolean = value.length <= EMAIL_MAX && EMAIL.matches(value)

    /** A trimmed, non-blank, single-line name of at most [max] characters (code points). */
    fun isName(value: String, max: Int = NAME_MAX): Boolean =
        value.isNotBlank() && value.codePointCount(0, value.length) <= max && !INVISIBLE.containsMatchIn(value)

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
    fun isNoteLength(value: String): Boolean = value.codePointCount(0, value.length) <= NOTE_MAX

    /** No control or format characters other than line breaks (`\n`, `\r`) and tabs. */
    fun isNoteText(value: String): Boolean = !NOTE_FORBIDDEN.containsMatchIn(value)

    private val NOTE_FORBIDDEN = Regex("""[\p{Cc}\p{Cf}&&[^\n\r\t]]""")
}
