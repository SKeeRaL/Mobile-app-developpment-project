package com.splittrip.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.splittrip.app.data.SessionState
import com.splittrip.app.data.ThemeMode
import com.splittrip.app.ui.nav.SplitTripRoot
import com.splittrip.app.ui.theme.SplitTripTheme

/** An AppCompatActivity because the per-app language API needs one below Android 13 (DECISIONS D-045). */
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val container = (application as SplitTripApplication).container
        // The system splash (DESIGN §5) stays until the stored session is read, so Welcome never flashes for a
        // signed-in user. Reading it is local (DataStore + Keystore), a few milliseconds.
        installSplashScreen().setKeepOnScreenCondition { container.sessionStore.state.value == SessionState.Loading }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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
