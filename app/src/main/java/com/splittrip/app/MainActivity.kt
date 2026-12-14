package com.splittrip.app

import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.splittrip.app.ui.AppViewModel
import com.splittrip.app.ui.Screen
import com.splittrip.app.ui.screens.AuthScreen
import com.splittrip.app.ui.screens.ExpenseDetailScreen
import com.splittrip.app.ui.screens.ExpenseEditScreen
import com.splittrip.app.ui.screens.ProfileScreen
import com.splittrip.app.ui.screens.TripDetailScreen
import com.splittrip.app.ui.screens.TripsScreen
import com.splittrip.app.ui.theme.SplitTripTheme

class MainActivity : AppCompatActivity() {
    private val vm: AppViewModel by viewModels {
        viewModelFactory {
            initializer { AppViewModel((application as SplitTripApplication).container.splitTripRepository) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The system splash stays until a session kept from an earlier launch has been checked.
        installSplashScreen().setKeepOnScreenCondition { vm.starting }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SplitTripTheme { SplitTripApp(vm) }
        }
    }
}

@Composable
fun SplitTripApp(vm: AppViewModel) {
    BackHandler(enabled = vm.backStack.size > 1) { vm.back() }

    // Short confirmations ("Trip deleted", "Profile saved") as a toast.
    val context = LocalContext.current
    LaunchedEffect(vm.message) {
        vm.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            vm.message = null
        }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        when (val s = vm.screen) {
            Screen.SignIn -> AuthScreen(vm, signUp = false)
            Screen.SignUp -> AuthScreen(vm, signUp = true)
            Screen.Trips -> TripsScreen(vm)
            is Screen.TripDetail -> TripDetailScreen(vm, s.tripId)
            is Screen.ExpenseDetail -> ExpenseDetailScreen(vm, s.tripId, s.expenseId)
            is Screen.EditExpense -> ExpenseEditScreen(vm, s.tripId, s.expenseId, s.copyOf)
            Screen.Profile -> ProfileScreen(vm)
        }
    }
}
