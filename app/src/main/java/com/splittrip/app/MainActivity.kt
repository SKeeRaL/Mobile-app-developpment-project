package com.splittrip.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.splittrip.app.ui.nav.SplitTripRoot
import com.splittrip.app.ui.theme.SplitTripTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as SplitTripApplication).container
        setContent {
            SplitTripTheme {
                SplitTripRoot(container)
            }
        }
    }
}
