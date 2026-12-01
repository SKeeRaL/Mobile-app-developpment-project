package com.splittrip.app.ui.nav

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.splittrip.app.AppContainer
import com.splittrip.app.data.SessionState
import com.splittrip.app.ui.auth.LoginRoute
import com.splittrip.app.ui.auth.LoginViewModel
import com.splittrip.app.ui.auth.RegisterRoute
import com.splittrip.app.ui.auth.RegisterViewModel
import com.splittrip.app.ui.auth.WelcomeScreen
import com.splittrip.app.ui.profile.ProfileScreen
import com.splittrip.app.ui.theme.SplitTripTheme
import com.splittrip.app.ui.trips.NewTripRoute
import com.splittrip.app.ui.trips.NewTripViewModel
import com.splittrip.app.ui.trips.TripsRoute
import com.splittrip.app.ui.trips.TripsViewModel
import com.splittrip.core.api.UserDto
import kotlinx.coroutines.launch
import java.time.LocalDate

private object Routes {
    const val WELCOME = "welcome"
    const val LOGIN = "login"
    const val REGISTER = "register"
    const val TRIPS = "trips"
    const val NEW_TRIP = "trips/new"
    const val PROFILE = "profile"
}

/**
 * Two separate graphs, chosen by the session: signing out (or a 401) throws the whole signed-in graph away, so nothing
 * from the previous session stays on screen (SPEC 9 behaviour).
 */
@Composable
fun SplitTripRoot(container: AppContainer) {
    val session by container.sessionStore.state.collectAsStateWithLifecycle()
    when (val state = session) {
        SessionState.Loading -> Box(Modifier.fillMaxSize().background(SplitTripTheme.colors.paper))
        is SessionState.SignedOut -> SignedOutGraph(container, state.expired)
        is SessionState.SignedIn -> SignedInGraph(container, state.user)
    }
}

@Composable
private fun SignedOutGraph(container: AppContainer, expired: Boolean) {
    val nav = rememberNavController()
    val slide = rememberSlide()
    NavHost(
        navController = nav,
        startDestination = if (expired) Routes.LOGIN else Routes.WELCOME,
        modifier = Modifier.background(SplitTripTheme.colors.paper),
        enterTransition = slide.enter,
        exitTransition = slide.exit,
        popEnterTransition = slide.enter,
        popExitTransition = slide.exit,
    ) {
        composable(Routes.WELCOME) {
            WelcomeScreen(
                onCreateAccount = { nav.navigate(Routes.REGISTER) },
                onLogIn = { nav.navigate(Routes.LOGIN) },
            )
        }
        composable(Routes.LOGIN) {
            LoginRoute(
                viewModel = viewModel { LoginViewModel(container.authRepository, expired) },
                onBack = { if (!nav.popBackStack()) nav.navigate(Routes.WELCOME) { popUpTo(Routes.LOGIN) { inclusive = true } } },
                onSwitchToRegister = { nav.navigate(Routes.REGISTER) { popUpTo(Routes.LOGIN) { inclusive = true } } },
            )
        }
        composable(Routes.REGISTER) {
            RegisterRoute(
                viewModel = viewModel { RegisterViewModel(container.authRepository) },
                onBack = { if (!nav.popBackStack()) nav.navigate(Routes.WELCOME) },
                onSwitchToLogin = { nav.navigate(Routes.LOGIN) { popUpTo(Routes.REGISTER) { inclusive = true } } },
            )
        }
    }
}

@Composable
private fun SignedInGraph(container: AppContainer, user: UserDto) {
    val nav = rememberNavController()
    val slide = rememberSlide()
    val scope = rememberCoroutineScope()
    NavHost(
        navController = nav,
        startDestination = Routes.TRIPS,
        modifier = Modifier.background(SplitTripTheme.colors.paper),
        enterTransition = slide.enter,
        exitTransition = slide.exit,
        popEnterTransition = slide.enter,
        popExitTransition = slide.exit,
    ) {
        composable(Routes.TRIPS) {
            TripsRoute(
                viewModel = viewModel { TripsViewModel(container.tripRepository) },
                userName = user.displayName,
                today = LocalDate.now(container.clock),
                onNewTrip = { nav.navigate(Routes.NEW_TRIP) },
                onJoin = null,
                onOpenTrip = null,
                onProfile = { nav.navigate(Routes.PROFILE) },
            )
        }
        composable(Routes.NEW_TRIP) {
            NewTripRoute(
                viewModel = viewModel { NewTripViewModel(container.tripRepository, user.displayName) },
                ownName = user.displayName,
                onBack = { nav.popBackStack() },
                onCreated = { nav.popBackStack(Routes.TRIPS, inclusive = false) },
            )
        }
        composable(Routes.PROFILE) {
            ProfileScreen(
                user = user,
                onBack = { nav.popBackStack() },
                onLogout = { scope.launch { container.authRepository.logout() } },
            )
        }
    }
}

/** DESIGN §1 motion: 200 ms fade with an 8dp horizontal slide. */
private class Slide(
    val enter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition,
    val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition,
)

@Composable
private fun rememberSlide(): Slide {
    val offset = with(LocalDensity.current) { 8.dp.roundToPx() }
    val spec = tween<Float>(durationMillis = 200, easing = FastOutSlowInEasing)
    return Slide(
        enter = { fadeIn(spec) + slideInHorizontally(tween(200, easing = FastOutSlowInEasing)) { offset } },
        exit = { fadeOut(tween(150)) },
    )
}
