package com.splittrip.app

import android.os.Looper
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.captureRoboImage
import com.splittrip.app.data.FakeRepository
import com.splittrip.app.ui.AppViewModel
import com.splittrip.app.ui.Screen
import com.splittrip.app.ui.theme.SplitTripTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Every screen of the app on the in-memory [FakeRepository] (seeded with the Jeju trip), light and dark, written to
 * `docs/screenshots/<screen>_<theme>.png` by `recordRoborazziDebug` and compared by `verifyRoborazziDebug`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-xxhdpi")
class ScreensScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val dir = File(System.getProperty("splittrip.screenshots.dir") ?: "build/screenshots")

    @Test
    fun light() = walk(dark = false)

    @Test
    fun dark() = walk(dark = true)

    private fun walk(dark: Boolean) {
        RuntimeEnvironment.setQualifiers(if (dark) "+night" else "+notnight")
        val theme = if (dark) "dark" else "light"
        val vm = AppViewModel(FakeRepository(latencyMs = 0, now = NOW))
        compose.setContent {
            SplitTripTheme {
                // No touch ripples: a ripple still fading out would make the images differ from run to run.
                @OptIn(ExperimentalMaterial3Api::class)
                CompositionLocalProvider(LocalRippleConfiguration provides null) { SplitTripApp(vm) }
            }
        }
        fun shot(name: String) {
            settle()
            // Let the tab indicator and other animations finish, so every run renders the same pixels.
            compose.mainClock.advanceTimeBy(2_000)
            settle()
            compose.onRoot().captureRoboImage(File(dir, "${name}_$theme.png").path)
        }

        shot("sign_in")
        vm.signIn("demo@splittrip.app", "demo1234")
        compose.waitUntil(TIMEOUT_MS) { vm.screen == Screen.Trips }
        shot("trips")

        vm.go(Screen.TripDetail("t-jeju"))
        shot("trip_expenses")
        compose.onNodeWithText("People").performClick()
        shot("trip_people")
        compose.onNodeWithText("Settle up").performClick()
        compose.waitUntil(TIMEOUT_MS) { compose.onAllNodesWithText("WHO PAYS WHOM").fetchSemanticsNodes().isNotEmpty() }
        shot("trip_settle")
        compose.onNodeWithText("Stats").performClick()
        shot("trip_stats")
        compose.onNodeWithText("Expenses").performClick()
        compose.onNodeWithText("Dinner").performClick()
        shot("expense_detail")
        vm.back()

        vm.go(Screen.EditExpense("t-jeju", null))
        settle()
        compose.onNodeWithText("What was it?").performTextInput("Museum tickets")
        compose.onNodeWithText("Amount").performTextInput("45000")
        // A category named by the users (seeded on the dinner). Dialogs do not settle in Robolectric at this window
        // size, so the "New category" dialog itself is not captured.
        compose.onNodeWithText("Street food").performClick()
        shot("expense_add")

        vm.back()
        vm.back()
        compose.onNodeWithContentDescription("Profile").performClick()
        shot("profile")
    }

    private companion object {
        /** A fixed "today" (2026-12-10 12:00 UTC) so the images do not change from day to day. */
        const val NOW = 1_796_904_000_000L
        const val TIMEOUT_MS = 5_000L
    }

    /** Lets the view model's coroutines (main looper) and the composition finish. */
    private fun settle() {
        repeat(3) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.waitForIdle()
        }
    }
}
