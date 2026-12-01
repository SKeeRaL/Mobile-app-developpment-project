package com.splittrip.server.http

/** Input limits (SPEC 7). */
object Limits {
    const val NAME_MAX = 80
    const val TITLE_MAX = 120
    const val NOTE_MAX = 500
    const val EMAIL_MAX = 254
    const val PASSWORD_MIN = 8

    /** BCrypt only uses the first 72 bytes; longer passwords are rejected instead of silently truncated. */
    const val PASSWORD_MAX_BYTES = 72
    const val PARTICIPANTS_PER_TRIP = 50
    const val EXPENSES_PER_TRIP = 5_000
    const val PAYMENTS_PER_TRIP = 5_000
    const val REQUEST_BODY_BYTES = 64L * 1024

    private val EMAIL = Regex("""^[^@\s]+@[^@\s]+\.[^@\s]+$""")
    private val CONTROL = Regex("""\p{Cntrl}""")

    fun isEmail(value: String): Boolean = value.length <= EMAIL_MAX && EMAIL.matches(value)

    /** A trimmed, non-blank, single-line name of at most [max] characters. */
    fun isName(value: String, max: Int = NAME_MAX): Boolean =
        value.isNotBlank() && value.length <= max && !CONTROL.containsMatchIn(value)

    fun isPassword(value: String): Boolean =
        value.length >= PASSWORD_MIN && value.toByteArray(Charsets.UTF_8).size <= PASSWORD_MAX_BYTES
}
