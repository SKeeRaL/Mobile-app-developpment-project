package com.splittrip.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import com.splittrip.app.testing.JEJU
import com.splittrip.app.testing.P_ERWAN
import com.splittrip.app.testing.P_NOAH
import com.splittrip.app.testing.P_RIJUN
import com.splittrip.app.ui.expense.ExpenseContext
import com.splittrip.app.ui.expense.ExpenseForm
import com.splittrip.app.ui.expense.ExpenseFormActions
import com.splittrip.app.ui.expense.ExpenseFormContent
import com.splittrip.app.ui.expense.ExpenseFormScreen
import com.splittrip.app.ui.expense.ExpenseFormUiState
import com.splittrip.app.ui.theme.SplitTripTheme
import com.splittrip.core.Currency
import com.splittrip.core.RateSource
import com.splittrip.core.SplitMode
import com.splittrip.core.api.RatesDto
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * M6 accessibility on Add expense: the keyboard's Next (and Previous) walks the text fields in reading order
 * (amount → title → each split input → note) and never stops on a chip, whatever the split mode and whoever shares;
 * amounts in the split rows are read as words.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class ExpenseFormAccessibilityTest {
    @get:Rule
    val compose = createComposeRule()

    private val rates = RatesDto(Currency.KRW, "2026-03-14T00:00:00.000Z", RateSource.LIVE, mapOf("EUR" to "1475.5"))
    private val context = ExpenseContext(JEJU, rates, original = null)
    private val percent = ExpenseForm.new(context, P_ERWAN, Currency.KRW, LocalDate.of(2026, 3, 14)).copy(
        amount = "90000",
        title = "Dinner",
        mode = SplitMode.PERCENT,
        inputs = mapOf(SplitMode.PERCENT to mapOf(P_ERWAN to "50", P_NOAH to "25", P_RIJUN to "25")),
    )
    private var form by mutableStateOf(percent)
    private lateinit var focus: FocusManager
    private val actions = ExpenseFormActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {}, {})
    private fun name(id: String) = JEJU.participants.first { it.id == id }.name
    private fun percentFor(id: String) = "Percent for ${name(id)}"

    @Before
    fun setUp() {
        compose.setContent {
            focus = LocalFocusManager.current
            SplitTripTheme {
                ExpenseFormScreen(ExpenseFormUiState(content = ExpenseFormContent.Ready(context, form)), ZoneOffset.UTC, actions)
            }
        }
    }

    private fun field(description: String) = compose.onNodeWithContentDescription(description)

    /** Focuses the first field, then checks Next lands on each following one, then Previous walks back. */
    private fun assertChain(order: List<String>) {
        field(order.first()).performScrollTo().performClick()
        field(order.first()).assertIsFocused()
        order.zipWithNext().forEach { (from, to) ->
            field(from).performImeAction()
            field(to).assertIsFocused()
        }
        order.reversed().zipWithNext().forEach { (_, to) ->
            compose.runOnIdle { focus.moveFocus(FocusDirection.Previous) }
            field(to).assertIsFocused()
        }
    }

    @Test
    fun `next and previous walk the fields in reading order`() {
        assertChain(listOf("Amount", "What was it?") + listOf(P_ERWAN, P_NOAH, P_RIJUN).map(::percentFor) + "Note (optional)")
    }

    @Test
    fun `equal split has no inputs, so the title leads to the note`() {
        form = percent.copy(mode = SplitMode.EQUAL)
        assertChain(listOf("Amount", "What was it?", "Note (optional)"))
    }

    @Test
    fun `taking someone out of the split rebuilds the chain around them`() {
        assertChain(listOf("Amount", "What was it?", percentFor(P_ERWAN)))
        form = percent.copy(sharedIds = percent.sharedIds - P_NOAH)
        compose.waitForIdle()
        assertChain(listOf("What was it?", percentFor(P_ERWAN), percentFor(P_RIJUN), "Note (optional)"))
    }

    @Test
    fun `split shares are spoken as words`() {
        field("45,000 won").assertExists()
        compose.onAllNodesWithContentDescription("22,500 won").assertCountEquals(2)
    }
}
