package com.splittrip.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.splittrip.app.data.ThemeMode
import com.splittrip.app.ui.nav.SplitTripRoot
import com.splittrip.app.ui.theme.SplitTripTheme

/** An AppCompatActivity because the per-app language API needs one below Android 13 (DECISIONS D-045). */
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as SplitTripApplication).container
        setContent {
            val theme by container.themeSettings.theme.collectAsStateWithLifecycle()
            val dark = when (theme) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            SplitTripTheme(darkTheme = dark) {
                SplitTripRoot(container)
            }
        }
    }
}
