package com.splittrip.app.ui.auth

import androidx.annotation.StringRes
import com.splittrip.app.R

/** Client-side checks mirroring the server rules (DECISIONS D-023), so most mistakes are caught before a round trip. */
object AuthValidation {
    private val EMAIL = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    const val PASSWORD_MIN_CHARS = 8
    const val PASSWORD_MAX_BYTES = 71
    const val NAME_MAX_CODE_POINTS = 80

    @StringRes
    fun email(value: String): Int? = if (EMAIL.matches(value.trim())) null else R.string.error_email_invalid

    @StringRes
    fun newPassword(value: String): Int? = when {
        value.length < PASSWORD_MIN_CHARS -> R.string.error_password_short
        value.toByteArray(Charsets.UTF_8).size > PASSWORD_MAX_BYTES -> R.string.error_password_long
        else -> null
    }

    @StringRes
    fun loginPassword(value: String): Int? = if (value.isEmpty()) R.string.error_required else null

    @StringRes
    fun displayName(value: String): Int? {
        val trimmed = value.trim()
        val length = trimmed.codePointCount(0, trimmed.length)
        val hasControl = trimmed.codePoints().anyMatch { Character.isISOControl(it) || Character.getType(it) == Character.FORMAT.toInt() }
        return if (length in 1..NAME_MAX_CODE_POINTS && !hasControl) null else R.string.error_name_invalid
    }
}
