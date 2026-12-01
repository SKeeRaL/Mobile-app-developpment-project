package com.splittrip.app.ui

import androidx.compose.runtime.Composable
import com.splittrip.app.R
import com.splittrip.app.ui.auth.LoginScreen
import com.splittrip.app.ui.auth.LoginUiState
import com.splittrip.app.ui.auth.RegisterScreen
import com.splittrip.app.ui.auth.RegisterUiState
import com.splittrip.app.ui.auth.WelcomeScreen
import com.splittrip.app.data.ThemeMode
import com.splittrip.app.ui.join.JoinChoice
import com.splittrip.app.ui.join.JoinScreen
import com.splittrip.app.ui.join.JoinUiState
import com.splittrip.app.ui.profile.ProfileActions
import com.splittrip.app.ui.profile.ProfileScreen
import com.splittrip.app.ui.profile.ProfileUiState
import com.splittrip.core.api.JoinPreviewDto
import com.splittrip.core.api.JoinPreviewParticipantDto
import com.splittrip.app.ui.trips.NewTripActions
import com.splittrip.app.ui.trips.NewTripScreen
import com.splittrip.app.ui.trips.NewTripUiState
import com.splittrip.app.ui.trips.TripsContent
import com.splittrip.app.ui.trips.TripsScreen
import com.splittrip.app.ui.trips.TripsUiState
import com.splittrip.app.testing.ERWAN
import com.splittrip.core.Currency
import com.splittrip.core.api.TripSummaryDto
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** DESIGN §6 matrix for the M4 screens: realistic Jeju data plus a long-name / large-number stress case. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreensScreenshotTest {
    private val today = LocalDate.of(2026, 3, 1)

    private val trips = listOf(
        TripSummaryDto("t1", "Jeju weekend", Currency.KRW, "2026-03-12", "2026-03-15", 3, 210_000, -40_000, false),
        TripSummaryDto("t2", "Paris in spring", Currency.EUR, "2026-04-28", "2026-05-03", 4, 184_320, 4_816, false),
        TripSummaryDto("t3", "Busan MT", Currency.KRW, "2025-11-07", "2025-11-09", 5, 1_250_000, 0, false),
        TripSummaryDto(
            "t4", "Graduation trip across the whole of Kyushu with the entire department", Currency.JPY,
            null, null, 50, 987_654_321_000, 123_456_789_012, false,
        ),
    )

    private val noop = {}

    @Composable
    private fun Trips(state: TripsUiState) = TripsScreen(
        state = state, userName = ERWAN.displayName, today = today, onRefresh = noop, onNewTrip = noop,
        onJoin = noop, onOpenTrip = {}, onProfile = noop,
    )

    @Test
    fun welcome() = Screenshots.matrix("welcome", listOf(Device.PHONE, Device.SMALL)) { WelcomeScreen(noop, noop) }

    @Test
    fun login() = Screenshots.matrix("login") {
        LoginScreen(
            LoginUiState(email = "erwan@demo.splittrip", password = "demo-12", formError = R.string.error_login_failed),
            {}, {}, noop, noop, noop,
        )
    }

    @Test
    fun register() = Screenshots.matrix("register") {
        RegisterScreen(
            RegisterUiState(displayName = "Erwan", email = "erwan@demo", emailError = R.string.error_email_invalid),
            {}, {}, {}, noop, noop, noop,
        )
    }

    @Test
    fun tripsList() = Screenshots.matrix("trips", listOf(Device.PHONE, Device.SMALL)) { Trips(TripsUiState(TripsContent.Loaded(trips))) }

    @Test
    fun tripsEmpty() = Screenshots.matrix("trips_empty") { Trips(TripsUiState(TripsContent.Empty)) }

    @Test
    fun tripsError() = Screenshots.matrix("trips_error") { Trips(TripsUiState(TripsContent.Error(R.string.error_network))) }

    @Test
    fun tripsLoading() = Screenshots.matrix("trips_loading") { Trips(TripsUiState()) }

    private val newTripState = NewTripUiState(
        name = "Jeju weekend",
        startDate = LocalDate.of(2026, 3, 12),
        endDate = LocalDate.of(2026, 3, 15),
        people = listOf("Noah", "리쥔이"),
    )
    private val newTripActions = NewTripActions(noop, {}, {}, {}, {}, noop, {}, noop, {}, noop)

    @Test
    fun newTrip() = Screenshots.matrix("new_trip") {
        NewTripScreen(newTripState, ownName = ERWAN.displayName, actions = newTripActions)
    }

    @Test
    fun newTripErrors() = Screenshots.capture("new_trip_errors", dark = false, fontScale = 1.0f) {
        NewTripScreen(newTripState.copy(name = "", nameError = R.string.error_trip_name), ownName = ERWAN.displayName, actions = newTripActions)
    }

    @Test
    fun editTrip() {
        val editing = newTripState.copy(people = emptyList(), editing = true)
        Screenshots.capture("edit_trip", dark = false, fontScale = 1.0f) {
            NewTripScreen(editing, ownName = ERWAN.displayName, actions = newTripActions)
        }
        Screenshots.capture("edit_trip_locked_currency", dark = true, fontScale = 1.0f) {
            NewTripScreen(
                editing.copy(baseCurrency = Currency.EUR, formError = R.string.error_base_currency_locked),
                ownName = ERWAN.displayName,
                actions = newTripActions,
            )
        }
    }

    private val profileActions = ProfileActions(noop, {}, noop, {}, {}, {}, noop, {}, {}, {}, noop, noop, noop)

    @Test
    fun profile() = Screenshots.matrix("profile") {
        ProfileScreen(ProfileUiState(name = ERWAN.displayName, language = "system"), ERWAN, ThemeMode.SYSTEM, profileActions)
    }

    /** Dialogs are separate windows that Robolectric captures do not include; this shows other selections and a field error. */
    @Test
    fun profileSettings() {
        Screenshots.capture("profile_settings", dark = true, fontScale = 1.0f) {
            ProfileScreen(
                ProfileUiState(name = "", nameError = R.string.error_name_invalid, language = "ko"),
                ERWAN, ThemeMode.DARK, profileActions,
            )
        }
    }

    private val joinPreview = JoinPreviewDto(
        "t1", "Jeju weekend", Currency.KRW, "2026-03-12", "2026-03-15",
        listOf(JoinPreviewParticipantDto("a1", "Erwan", true), JoinPreviewParticipantDto("b2", "Noah", false),
            JoinPreviewParticipantDto("c3", "리쥔이", false)),
    )

    @Composable
    private fun JoinPreview() =
        JoinScreen(JoinUiState(code = "K7QM2XPA", preview = joinPreview, choice = JoinChoice.Claim("c3")), today, noop, {}, {}, noop, noop)

    @Test
    fun translated() {
        Screenshots.translated("welcome") { WelcomeScreen(noop, noop) }
        Screenshots.translated("trips") { Trips(TripsUiState(TripsContent.Loaded(trips))) }
        Screenshots.translated("profile") {
            ProfileScreen(ProfileUiState(name = ERWAN.displayName, language = "system"), ERWAN, ThemeMode.SYSTEM, profileActions)
        }
        Screenshots.translated("join") { JoinPreview() }
    }

    @Test
    fun join() {
        Screenshots.matrix("join") { JoinPreview() }
        Screenshots.capture("join_empty", dark = false, fontScale = 1.0f) {
            JoinScreen(JoinUiState(code = "K7Q", codeError = R.string.error_join_code_format), today, noop, {}, {}, noop, noop)
        }
    }
}
