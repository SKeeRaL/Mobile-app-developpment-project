package com.splittrip.app.ui

import com.splittrip.app.testing.JEJU
import com.splittrip.app.testing.JEJU_TAXI
import com.splittrip.app.testing.P_ERWAN
import com.splittrip.app.testing.P_NOAH
import com.splittrip.app.testing.P_RIJUN
import com.splittrip.app.ui.expense.ExpenseContext
import com.splittrip.app.ui.expense.ExpenseDetailContent
import com.splittrip.app.ui.expense.ExpenseDetailScreen
import com.splittrip.app.ui.expense.ExpenseDetailUiState
import com.splittrip.app.ui.expense.ExpenseForm
import com.splittrip.app.ui.expense.ExpenseFormActions
import com.splittrip.app.ui.expense.ExpenseFormContent
import com.splittrip.app.ui.expense.ExpenseFormScreen
import com.splittrip.app.ui.expense.ExpenseFormUiState
import com.splittrip.core.Category
import com.splittrip.core.Currency
import com.splittrip.core.RateSource
import com.splittrip.core.SplitMode
import com.splittrip.core.api.ExpenseSplitDto
import com.splittrip.core.api.RatesDto
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneOffset

/** DESIGN §6 matrix for Add expense (phone and 320×640): a EUR museum ticket split by percent, live rate. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExpenseFormScreenshotTest {
    private val rates = RatesDto(Currency.KRW, "2026-03-14T00:00:00.000Z", RateSource.LIVE, mapOf("EUR" to "1475.5"))
    private val context = ExpenseContext(JEJU, rates, original = null)
    private val form = ExpenseForm.new(context, P_ERWAN, Currency.EUR, LocalDate.of(2026, 3, 14)).copy(
        amount = "24.00",
        title = "Museum tickets",
        category = Category.ACTIVITY,
        mode = SplitMode.PERCENT,
        inputs = mapOf(SplitMode.PERCENT to mapOf(P_ERWAN to "50", P_NOAH to "25", P_RIJUN to "25")),
    )

    /** The same form 12.5 % short, for the error state: REMAINING shows what is left and the shares wait. */
    private val shortForm = form.copy(
        inputs = mapOf(SplitMode.PERCENT to mapOf(P_ERWAN to "50", P_NOAH to "25", P_RIJUN to "12.5")),
    )
    private val actions = ExpenseFormActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {}, {})

    private fun state(form: ExpenseForm, showErrors: Boolean = false) = ExpenseFormUiState(
        content = ExpenseFormContent.Ready(context, form),
        errors = if (showErrors) form.validate(context) else com.splittrip.app.ui.expense.FormErrors(),
        showErrors = showErrors,
    )

    @Test
    fun addExpense() = Screenshots.matrix("add_expense", listOf(Device.PHONE, Device.SMALL)) {
        ExpenseFormScreen(state(form), ZoneOffset.UTC, actions)
    }

    @Test
    fun addExpenseFull() {
        for (scale in listOf(1.0f, 1.5f)) {
            Screenshots.capture("add_expense", dark = false, fontScale = scale, device = Device.TALL) {
                ExpenseFormScreen(state(form), ZoneOffset.UTC, actions)
            }
        }
    }

    @Test
    fun translated() {
        Screenshots.translated("add_expense", listOf(Device.TALL)) { ExpenseFormScreen(state(form), ZoneOffset.UTC, actions) }
        Screenshots.translated("expense_detail", listOf(Device.TALL)) {
            ExpenseDetailScreen(ExpenseDetailUiState(ExpenseDetailContent.Loaded(JEJU, museum, canChange = true)), {}, {}, {}, {})
        }
    }

    private val museum = JEJU_TAXI.copy(
        id = "e4", title = "Museum tickets", category = Category.ACTIVITY, currency = Currency.EUR, amountMinor = 2_400,
        rate = "1475.5", rateSource = RateSource.LIVE, baseAmountMinor = 35_412, mode = SplitMode.PERCENT, spentOn = "2026-03-14",
        note = "Jeju Museum of Art, student price for two of us.",
        splits = listOf(
            ExpenseSplitDto(P_ERWAN, 5_000, 1_200, 17_706),
            ExpenseSplitDto(P_NOAH, 2_500, 600, 8_853),
            ExpenseSplitDto(P_RIJUN, 2_500, 600, 8_853),
        ),
    )

    @Test
    fun expenseDetail() {
        val state = ExpenseDetailUiState(ExpenseDetailContent.Loaded(JEJU, museum, canChange = true))
        Screenshots.matrix("expense_detail") { ExpenseDetailScreen(state, {}, {}, {}, {}) }
        // The whole screen, with the Edit / Delete actions its creator sees, then as another member sees it.
        Screenshots.capture("expense_detail", dark = false, fontScale = 1.0f, device = Device.TALL) {
            ExpenseDetailScreen(state, {}, {}, {}, {})
        }
        Screenshots.capture("expense_detail_readonly", dark = false, fontScale = 1.0f, device = Device.TALL) {
            ExpenseDetailScreen(state.copy(content = ExpenseDetailContent.Loaded(JEJU, museum, canChange = false)), {}, {}, {}, {})
        }
    }

    @Test
    fun addExpenseStates() {
        Screenshots.capture("add_expense_errors", dark = false, fontScale = 1.0f, device = Device.TALL) {
            ExpenseFormScreen(state(shortForm.copy(title = ""), showErrors = true), ZoneOffset.UTC, actions)
        }
        Screenshots.capture("add_expense_equal_krw", dark = true, fontScale = 1.0f, device = Device.TALL) {
            ExpenseFormScreen(
                state(form.copy(amount = "60000", currency = Currency.KRW, title = "Black pork dinner", category = Category.FOOD, mode = SplitMode.EQUAL)),
                ZoneOffset.UTC, actions,
            )
        }
    }
}
