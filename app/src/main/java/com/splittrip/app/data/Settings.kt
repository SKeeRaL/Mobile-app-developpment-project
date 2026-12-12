package com.splittrip.app.data

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.io.IOException

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** The theme choice of Profile & settings (SPEC 9 item 9), kept on the device. */
interface ThemeSettings {
    val theme: StateFlow<ThemeMode>

    suspend fun setTheme(mode: ThemeMode)
}

class DataStoreThemeSettings(private val dataStore: DataStore<Preferences>, scope: CoroutineScope) : ThemeSettings {
    override val theme: StateFlow<ThemeMode> = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> ThemeMode.entries.firstOrNull { it.name == prefs[KEY] } ?: ThemeMode.SYSTEM }
        .stateIn(scope, SharingStarted.Eagerly, ThemeMode.SYSTEM)

    override suspend fun setTheme(mode: ThemeMode) {
        try {
            dataStore.edit { it[KEY] = mode.name }
        } catch (_: IOException) {
            // A full or broken disk: the choice is not saved and the theme stays as it was.
        }
    }

    private companion object {
        val KEY = stringPreferencesKey("theme")
    }
}

/**
 * The app language (`system`, `en`, `ko`, `fr`, the profile values of SPEC 6). Applied with the per-app locale API, which
 * also remembers it across launches (DECISIONS D-045).
 */
interface AppLanguage {
    fun current(): String

    fun apply(locale: String)
}

class AppCompatLanguage : AppLanguage {
    override fun current(): String = AppCompatDelegate.getApplicationLocales().toLanguageTags().ifEmpty { SYSTEM }

    override fun apply(locale: String) {
        val list = if (locale == SYSTEM) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(locale)
        AppCompatDelegate.setApplicationLocales(list)
    }

    private companion object {
        const val SYSTEM = "system"
    }
}
