package com.splittrip.app.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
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
 * M6 accessibility on Add expense: the keyboard's Next walks the text fields in reading order (amount → title → each
 * split input → note) and never stops on a chip; amounts in the split rows are read as words.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class ExpenseFormAccessibilityTest {
    @get:Rule
    val compose = createComposeRule()

    private val rates = RatesDto(Currency.KRW, "2026-03-14T00:00:00.000Z", RateSource.LIVE, mapOf("EUR" to "1475.5"))
    private val context = ExpenseContext(JEJU, rates, original = null)
    private val form = ExpenseForm.new(context, P_ERWAN, Currency.KRW, LocalDate.of(2026, 3, 14)).copy(
        amount = "90000",
        title = "Dinner",
        mode = SplitMode.PERCENT,
        inputs = mapOf(SplitMode.PERCENT to mapOf(P_ERWAN to "50", P_NOAH to "25", P_RIJUN to "25")),
    )
    private val actions = ExpenseFormActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {}, {})
    private fun name(id: String) = JEJU.participants.first { it.id == id }.name

    @Before
    fun setUp() {
        compose.setContent {
            SplitTripTheme {
                ExpenseFormScreen(ExpenseFormUiState(content = ExpenseFormContent.Ready(context, form)), ZoneOffset.UTC, actions)
            }
        }
    }

    private fun field(description: String) = compose.onNodeWithContentDescription(description)

    @Test
    fun `next walks the fields in reading order`() {
        val order = listOf("Amount", "What was it?") +
            listOf(P_ERWAN, P_NOAH, P_RIJUN).map { "Percent for ${name(it)}" } +
            "Note (optional)"
        field(order.first()).performScrollTo().performClick()
        field(order.first()).assertIsFocused()
        order.zipWithNext().forEach { (from, to) ->
            field(from).performImeAction()
            field(to).assertIsFocused()
        }
    }

    @Test
    fun `split shares are spoken as words`() {
        field("45,000 won").assertExists()
        compose.onAllNodesWithContentDescription("22,500 won").assertCountEquals(2)
    }
}
