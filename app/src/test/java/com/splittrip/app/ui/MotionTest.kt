package com.splittrip.app.ui

import android.provider.Settings
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.splittrip.app.ui.components.PrimaryButton
import com.splittrip.app.ui.theme.SplitTripTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper

/** DESIGN §1: the system's "Remove animations" (animator duration scale 0) turns the app's motion off, live. */
@RunWith(RobolectricTestRunner::class)
class MotionTest {
    @get:Rule
    val compose = createComposeRule()

    private val resolver = ApplicationProvider.getApplicationContext<android.content.Context>().contentResolver

    private fun setScale(scale: Float) {
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
        ShadowLooper.idleMainLooper()
    }

    @Test
    fun `animations on by default and off when the system removes them, without restarting`() {
        setScale(1f)
        compose.setContent { SplitTripTheme { Text(if (SplitTripTheme.reducedMotion) "still" else "moving") } }
        compose.onNodeWithText("moving").assertExists()

        setScale(0f)
        compose.onNodeWithText("still").assertExists()

        setScale(0.5f)
        compose.onNodeWithText("moving").assertExists()
    }

    @Test
    fun `a still loading button is still announced as in progress, never as a percentage`() {
        setScale(0f)
        compose.setContent { SplitTripTheme { PrimaryButton("Save expense", onClick = {}, loading = true) } }
        compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate), useUnmergedTree = true).assertExists()
        compose.onAllNodes(hasProgressBarRangeInfo(ProgressBarRangeInfo(STILL, 0f..1f)), useUnmergedTree = true)
            .assertCountEquals(0)
    }

    private companion object {
        const val STILL = 0.75f
    }
}
