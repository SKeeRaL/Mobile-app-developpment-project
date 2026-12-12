package com.splittrip.app.data

import android.content.Context
import com.splittrip.app.model.Currency

/** The home currency kept on the device (not secret, so plain SharedPreferences). */
class SharedPrefsHomeCurrency(context: Context) : HomeCurrencyStore {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    override fun get(): Currency =
        prefs.getString(KEY, null)?.let { name -> Currency.entries.firstOrNull { it.name == name } } ?: Currency.KRW

    override fun set(currency: Currency) {
        prefs.edit().putString(KEY, currency.name).apply()
    }

    private companion object {
        const val KEY = "home_currency"
    }
}
