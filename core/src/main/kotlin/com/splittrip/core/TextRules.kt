package com.splittrip.core

/**
 * Text rules shared by the server (authority) and the app (checks before sending), so that a form the app accepts is one
 * the server accepts (SPEC 7 lengths, DECISIONS D-027/D-031 character rules). Lengths are in code points.
 */
object TextRules {
    const val NAME_MAX = 80
    const val TITLE_MAX = 120
    const val NOTE_MAX = 500

    /** A category the users name themselves (D-067). */
    const val CATEGORY_MAX = 30

    /** Control, format (zero-width, bidi overrides) and line/paragraph separator characters. */
    private val INVISIBLE = Regex("""[\p{Cc}\p{Cf}\p{Zl}\p{Zp}]""")

    /** Control and format characters other than line breaks (`\n`, `\r`) and tabs. */
    private val NOTE_FORBIDDEN = Regex("""[\p{Cc}\p{Cf}&&[^\n\r\t]]""")

    /** A non-blank, single-line name or title of at most [max] code points, without invisible characters. */
    fun isName(value: String, max: Int = NAME_MAX): Boolean =
        value.isNotBlank() && value.codePointCount(0, value.length) <= max && !hasInvisible(value)

    fun hasInvisible(value: String): Boolean = INVISIBLE.containsMatchIn(value)

    fun isNoteLength(value: String): Boolean = value.codePointCount(0, value.length) <= NOTE_MAX

    fun isNoteText(value: String): Boolean = !NOTE_FORBIDDEN.containsMatchIn(value)
}
