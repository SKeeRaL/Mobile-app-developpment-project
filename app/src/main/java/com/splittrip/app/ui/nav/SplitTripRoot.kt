package com.splittrip.app.ui.nav

import android.net.Uri
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.splittrip.app.AppContainer
import com.splittrip.app.data.SessionState
import com.splittrip.app.ui.auth.LoginRoute
import com.splittrip.app.ui.auth.LoginViewModel
import com.splittrip.app.ui.auth.RegisterRoute
import com.splittrip.app.ui.auth.RegisterViewModel
import com.splittrip.app.ui.auth.WelcomeScreen
import com.splittrip.app.ui.expense.ExpenseDetailRoute
import com.splittrip.app.ui.expense.ExpenseDetailViewModel
import com.splittrip.app.ui.expense.ExpenseFormRoute
import com.splittrip.app.ui.expense.ExpenseFormViewModel
import com.splittrip.app.ui.join.JoinRoute
import com.splittrip.app.ui.join.JoinViewModel
import com.splittrip.app.ui.profile.ProfileRoute
import com.splittrip.app.ui.profile.ProfileViewModel
import com.splittrip.app.ui.theme.Motion
import com.splittrip.app.ui.theme.SplitTripTheme
import com.splittrip.app.ui.trip.TripRoute
import com.splittrip.app.ui.trip.TripViewModel
import com.splittrip.app.ui.trips.NewTripRoute
import com.splittrip.app.ui.trips.NewTripViewModel
import com.splittrip.app.ui.trips.TripEdit
import com.splittrip.app.ui.trips.TripsRoute
import com.splittrip.app.ui.trips.TripsViewModel
import com.splittrip.core.Currency
import com.splittrip.core.api.UserDto
import java.time.LocalDate

private object Routes {
    const val WELCOME = "welcome"
    const val LOGIN = "login"
    const val REGISTER = "register"
    const val TRIPS = "trips"
    const val NEW_TRIP = "new-trip"
    const val JOIN = "join"
    const val PROFILE = "profile"
    const val TRIP_ARG = "tripId"
    const val TRIP = "trips/{$TRIP_ARG}"

    fun trip(tripId: String) = "trips/$tripId"

    // The edit form is prefilled from the trip as shown, carried in the arguments (saved with the back stack).
    const val NAME_ARG = "name"
    const val CURRENCY_ARG = "currency"
    const val START_ARG = "start"
    const val END_ARG = "end"
    const val EDIT_TRIP = "trips/{$TRIP_ARG}/edit?$NAME_ARG={$NAME_ARG}&$CURRENCY_ARG={$CURRENCY_ARG}" +
        "&$START_ARG={$START_ARG}&$END_ARG={$END_ARG}"

    fun editTrip(edit: TripEdit) = buildString {
        append("trips/${edit.tripId}/edit?$NAME_ARG=${Uri.encode(edit.name)}&$CURRENCY_ARG=${edit.baseCurrency.name}")
        edit.startDate?.let { append("&$START_ARG=$it") }
        edit.endDate?.let { append("&$END_ARG=$it") }
    }

    const val EXPENSE_ARG = "expenseId"
    // Not "expenses/new": it would also match "expenses/{expenseId}".
    const val NEW_EXPENSE = "trips/{$TRIP_ARG}/new-expense"
    const val EDIT_EXPENSE = "trips/{$TRIP_ARG}/expenses/{$EXPENSE_ARG}/edit"

    const val EXPENSE = "trips/{$TRIP_ARG}/expenses/{$EXPENSE_ARG}"

    fun expense(tripId: String, expenseId: String) = "trips/$tripId/expenses/$expenseId"

    fun newExpense(tripId: String) = "trips/$tripId/new-expense"

    fun editExpense(tripId: String, expenseId: String) = "trips/$tripId/expenses/$expenseId/edit"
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

/**
 * Welcome is always the bottom of the signed-out stack, so Back from Login/Register always has somewhere to go; an
 * expired session pushes Login on top of it. Navigation callbacks are wrapped in `dropUnlessResumed`: a double tap
 * during the 200 ms transition cannot pop twice (blank screen) or push a screen twice.
 */
@Composable
private fun SignedOutGraph(container: AppContainer, expired: Boolean) {
    val nav = rememberNavController()
    val slide = rememberSlide()
    LaunchedEffect(nav) {
        if (expired) nav.navigate(Routes.LOGIN) { launchSingleTop = true }
    }
    NavHost(
        navController = nav,
        startDestination = Routes.WELCOME,
        modifier = Modifier.background(SplitTripTheme.colors.paper),
        enterTransition = slide.enter,
        exitTransition = slide.exit,
        popEnterTransition = slide.popEnter,
        popExitTransition = slide.exit,
    ) {
        composable(Routes.WELCOME) {
            WelcomeScreen(
                onCreateAccount = dropUnlessResumed { nav.navigate(Routes.REGISTER) { launchSingleTop = true } },
                onLogIn = dropUnlessResumed { nav.navigate(Routes.LOGIN) { launchSingleTop = true } },
            )
        }
        composable(Routes.LOGIN) {
            LoginRoute(
                viewModel = viewModel { LoginViewModel(container.authRepository, expired) },
                onBack = dropUnlessResumed { nav.popBackStack(Routes.WELCOME, inclusive = false) },
                onSwitchToRegister = dropUnlessResumed {
                    nav.navigate(Routes.REGISTER) { popUpTo(Routes.WELCOME) { inclusive = false } }
                },
            )
        }
        composable(Routes.REGISTER) {
            RegisterRoute(
                viewModel = viewModel { RegisterViewModel(container.authRepository) },
                onBack = dropUnlessResumed { nav.popBackStack(Routes.WELCOME, inclusive = false) },
                onSwitchToLogin = dropUnlessResumed {
                    nav.navigate(Routes.LOGIN) { popUpTo(Routes.WELCOME) { inclusive = false } }
                },
            )
        }
    }
}

@Composable
private fun SignedInGraph(container: AppContainer, user: UserDto) {
    val nav = rememberNavController()
    val slide = rememberSlide()
    NavHost(
        navController = nav,
        startDestination = Routes.TRIPS,
        modifier = Modifier.background(SplitTripTheme.colors.paper),
        enterTransition = slide.enter,
        exitTransition = slide.exit,
        popEnterTransition = slide.popEnter,
        popExitTransition = slide.exit,
    ) {
        composable(Routes.TRIPS) {
            TripsRoute(
                viewModel = viewModel { TripsViewModel(container.tripRepository) },
                userName = user.displayName,
                today = LocalDate.now(container.clock),
                onNewTrip = dropUnlessResumed { nav.navigate(Routes.NEW_TRIP) { launchSingleTop = true } },
                onJoin = dropUnlessResumed { nav.navigate(Routes.JOIN) { launchSingleTop = true } },
                onOpenTrip = { id -> it.ifResumed { nav.navigate(Routes.trip(id)) { launchSingleTop = true } } },
                onProfile = dropUnlessResumed { nav.navigate(Routes.PROFILE) { launchSingleTop = true } },
            )
        }
        composable(Routes.NEW_TRIP) {
            NewTripRoute(
                viewModel = viewModel { NewTripViewModel(container.tripRepository, user.displayName) },
                ownName = user.displayName,
                onBack = dropUnlessResumed { nav.popBackStack(Routes.TRIPS, inclusive = false) },
                // The new trip replaces the form: Back from it goes to the list.
                onCreated = { id -> nav.navigate(Routes.trip(id)) { popUpTo(Routes.TRIPS) { inclusive = false } } },
            )
        }
        composable(Routes.JOIN) {
            JoinRoute(
                viewModel = viewModel { JoinViewModel(container.tripRepository) },
                today = LocalDate.now(container.clock),
                onBack = dropUnlessResumed { nav.popBackStack(Routes.TRIPS, inclusive = false) },
                // The joined trip replaces the join form: Back from it goes to the list.
                onJoined = { id -> nav.navigate(Routes.trip(id)) { popUpTo(Routes.TRIPS) { inclusive = false } } },
            )
        }
        composable(Routes.TRIP) { entry ->
            val tripId = entry.arguments?.getString(Routes.TRIP_ARG).orEmpty()
            TripRoute(
                viewModel = viewModel { TripViewModel(container.tripRepository, tripId, user.id) },
                today = LocalDate.now(container.clock),
                zone = container.clock.zone,
                onBack = dropUnlessResumed { nav.popBackStack(Routes.TRIPS, inclusive = false) },
                onAddExpense = dropUnlessResumed { nav.navigate(Routes.newExpense(tripId)) { launchSingleTop = true } },
                onOpenExpense = { id -> entry.ifResumed { nav.navigate(Routes.expense(tripId, id)) { launchSingleTop = true } } },
                onEditTrip = { edit -> entry.ifResumed { nav.navigate(Routes.editTrip(edit)) { launchSingleTop = true } } },
                onDeleted = { if (nav.currentBackStackEntry == entry) nav.popBackStack(Routes.TRIPS, inclusive = false) },
            )
        }
        composable(
            Routes.EDIT_TRIP,
            arguments = listOf(
                navArgument(Routes.NAME_ARG) { type = NavType.StringType; defaultValue = "" },
                navArgument(Routes.CURRENCY_ARG) { type = NavType.StringType; defaultValue = Currency.KRW.name },
                navArgument(Routes.START_ARG) { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument(Routes.END_ARG) { type = NavType.StringType; nullable = true; defaultValue = null },
            ),
        ) { entry ->
            val args = entry.arguments
            val edit = TripEdit(
                tripId = args?.getString(Routes.TRIP_ARG).orEmpty(),
                name = args?.getString(Routes.NAME_ARG).orEmpty(),
                baseCurrency = Currency.fromCode(args?.getString(Routes.CURRENCY_ARG).orEmpty()) ?: Currency.KRW,
                startDate = args?.getString(Routes.START_ARG)?.let(LocalDate::parse),
                endDate = args?.getString(Routes.END_ARG)?.let(LocalDate::parse),
            )
            NewTripRoute(
                viewModel = viewModel { NewTripViewModel(container.tripRepository, user.displayName, edit) },
                ownName = user.displayName,
                onBack = dropUnlessResumed { nav.popBackStack() },
                // Saved: back to the trip, which reloads on resume.
                onCreated = { if (nav.currentBackStackEntry == entry) nav.popBackStack() },
            )
        }
        composable(Routes.EXPENSE) { entry ->
            val tripId = entry.arguments?.getString(Routes.TRIP_ARG).orEmpty()
            val expenseId = entry.arguments?.getString(Routes.EXPENSE_ARG).orEmpty()
            ExpenseDetailRoute(
                viewModel = viewModel { ExpenseDetailViewModel(container.tripRepository, tripId, expenseId, user.id) },
                onBack = dropUnlessResumed { nav.popBackStack() },
                onEdit = dropUnlessResumed { nav.navigate(Routes.editExpense(tripId, expenseId)) { launchSingleTop = true } },
                onDeleted = { if (nav.currentBackStackEntry == entry) nav.popBackStack() },
            )
        }
        composable(Routes.NEW_EXPENSE) { entry -> ExpenseForm(container, user, nav, entry, expenseId = null) }
        composable(Routes.EDIT_EXPENSE) { entry ->
            ExpenseForm(container, user, nav, entry, expenseId = entry.arguments?.getString(Routes.EXPENSE_ARG))
        }
        composable(Routes.PROFILE) {
            ProfileRoute(
                viewModel = viewModel {
                    ProfileViewModel(
                        container.profileRepository,
                        user = { (container.sessionStore.state.value as? SessionState.SignedIn)?.user ?: user },
                        themeSettings = container.themeSettings,
                        language = container.appLanguage,
                    )
                },
                user = user,
                onBack = dropUnlessResumed { nav.popBackStack(Routes.TRIPS, inclusive = false) },
            )
        }
    }
}

/** Add ([expenseId] null) or edit an expense; saving or Back returns to the screen below (the trip or the detail). */
@Composable
private fun ExpenseForm(container: AppContainer, user: UserDto, nav: NavHostController, entry: NavBackStackEntry, expenseId: String?) {
    val tripId = entry.arguments?.getString(Routes.TRIP_ARG).orEmpty()
    ExpenseFormRoute(
        viewModel = viewModel {
            ExpenseFormViewModel(
                container.tripRepository, tripId, expenseId, user.id, LocalDate.now(container.clock), container.lastUsedCurrencies,
            )
        },
        zone = container.clock.zone,
        onBack = dropUnlessResumed { nav.popBackStack() },
        onSaved = { if (nav.currentBackStackEntry == entry) nav.popBackStack() },
    )
}

/** `dropUnlessResumed` for callbacks with an argument: ignored while a transition runs (no double push). */
private inline fun NavBackStackEntry.ifResumed(block: () -> Unit) {
    if (lifecycle.currentState == Lifecycle.State.RESUMED) block()
}

/**
 * DESIGN §1 motion: the new screen fades in over 200 ms while sliding 8dp (from the right going forward, from the left
 * going back), ease-out; the old one fades out in 150 ms. Nothing moves when the system removes animations.
 */
private class Slide(
    val enter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition,
    val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition,
    val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition,
)

@Composable
private fun rememberSlide(): Slide {
    if (SplitTripTheme.reducedMotion) return Slide({ EnterTransition.None }, { ExitTransition.None }, { EnterTransition.None })
    val offset = with(LocalDensity.current) { Motion.SLIDE_DP.dp.roundToPx() }
    val fade = tween<Float>(Motion.MEDIUM_MS, easing = Motion.EaseOut)
    val slide = tween<IntOffset>(Motion.MEDIUM_MS, easing = Motion.EaseOut)
    return Slide(
        enter = { fadeIn(fade) + slideInHorizontally(slide) { offset } },
        exit = { fadeOut(tween(Motion.SHORT_MS, easing = Motion.EaseOut)) },
        popEnter = { fadeIn(fade) + slideInHorizontally(slide) { -offset } },
    )
}
