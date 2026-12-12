package com.splittrip.app.ui.expense

import com.splittrip.app.R
import com.splittrip.app.testing.JEJU
import com.splittrip.app.testing.JEJU_DINNER
import com.splittrip.app.testing.P_ERWAN
import com.splittrip.app.testing.P_NOAH
import com.splittrip.app.testing.P_RIJUN
import com.splittrip.core.Category
import com.splittrip.core.Currency
import com.splittrip.core.RateSource
import com.splittrip.core.SplitMode
import com.splittrip.core.api.ExpenseSplitDto
import com.splittrip.core.api.RatesDto
import com.splittrip.core.api.SplitInputDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class ExpenseFormTest {
    private val rates = RatesDto(Currency.KRW, "2026-03-14T00:00:00.000Z", RateSource.LIVE, mapOf("EUR" to "1475.5", "USD" to "1380"))
    private val context = ExpenseContext(JEJU, rates, original = null)
    private val today = LocalDate.of(2026, 3, 14)
    private val blank = ExpenseForm.new(context, P_ERWAN, Currency.KRW, today)

    private fun form(amount: String, mode: SplitMode = SplitMode.EQUAL, inputs: Map<String, String> = emptyMap(), currency: Currency = Currency.KRW) =
        blank.copy(amount = amount, title = "Dinner", currency = currency, mode = mode, inputs = mapOf(mode to inputs))

    @Test
    fun `a new form is paid by me, shared by everyone, equal, today, nothing typed`() {
        assertEquals(P_ERWAN, blank.payerId)
        assertEquals(setOf(P_ERWAN, P_NOAH, P_RIJUN), blank.sharedIds)
        assertEquals(SplitMode.EQUAL, blank.mode)
        assertEquals(today, blank.spentOn)
        assertNull(blank.preview(context))
    }

    @Test
    fun `equal preview matches the server split, remainder by participant id`() {
        val preview = form("100").preview(context)!!
        assertEquals(mapOf(P_ERWAN to 34L, P_NOAH to 33L, P_RIJUN to 33L), preview.sharesMinor)
        assertEquals(100L, preview.baseTotalMinor)
    }

    @Test
    fun `a foreign currency converts with the live rate, half up`() {
        val f = form("24", currency = Currency.EUR)
        val info = f.rateInfo(context) as RateInfo.Known
        assertEquals(BigDecimal("1475.5"), info.rate)
        assertEquals(RateSource.LIVE, info.source)
        val preview = f.preview(context)!!
        assertEquals(35_412L, preview.baseTotalMinor)
        assertEquals(35_412L, preview.baseSharesMinor!!.values.sum())
        assertEquals(2_400L, preview.sharesMinor.values.sum())
    }

    @Test
    fun `without rates the split still previews but the base amount is unknown`() {
        val noRates = context.copy(rates = null)
        val f = form("24", currency = Currency.EUR)
        assertEquals(RateInfo.Unknown, f.rateInfo(noRates))
        val preview = f.preview(noRates)!!
        assertNull(preview.baseTotalMinor)
        assertEquals(800L, preview.sharesMinor[P_ERWAN])
    }

    @Test
    fun `a manual rate wins and is sent as a plain decimal`() {
        val f = form("24", currency = Currency.EUR).copy(rateOverride = " 1480.550 ")
        assertEquals(RateInfo.Known(BigDecimal("1480.550"), RateSource.MANUAL, null, saved = false), f.rateInfo(context))
        assertEquals("1480.550", f.toRequest(context).rateOverride)
        assertEquals(35_533L, f.preview(context)!!.baseTotalMinor)
    }

    @Test
    fun `exact mode shows what remains and accepts only a full allocation`() {
        val partial = form("60000", SplitMode.EXACT, mapOf(P_ERWAN to "30000", P_NOAH to "20000", P_RIJUN to ""))
        assertEquals(Remaining(SplitMode.EXACT, 10_000), partial.remaining(context))
        assertNull(partial.preview(context))
        assertEquals(R.string.error_split_input, partial.validate(context).split)

        val over = form("60000", SplitMode.EXACT, mapOf(P_ERWAN to "30000", P_NOAH to "20000", P_RIJUN to "20000"))
        assertEquals(Remaining(SplitMode.EXACT, -10_000), over.remaining(context))
        assertEquals(R.string.error_split_exact, over.validate(context).split)

        val full = form("60000", SplitMode.EXACT, mapOf(P_ERWAN to "30000", P_NOAH to "20000", P_RIJUN to "10000"))
        assertEquals(Remaining(SplitMode.EXACT, 0), full.remaining(context))
        assertTrue(full.validate(context).isEmpty)
        assertEquals(mapOf(P_ERWAN to 30_000L, P_NOAH to 20_000L, P_RIJUN to 10_000L), full.preview(context)!!.sharesMinor)
    }

    @Test
    fun `percent mode in basis points`() {
        val f = form("100", SplitMode.PERCENT, mapOf(P_ERWAN to "50", P_NOAH to "33.33", P_RIJUN to "16.67"))
        assertEquals(Remaining(SplitMode.PERCENT, 0), f.remaining(context))
        assertEquals(mapOf(P_ERWAN to 50L, P_NOAH to 33L, P_RIJUN to 17L), f.preview(context)!!.sharesMinor)
        val request = f.toRequest(context)
        assertEquals(listOf(SplitInputDto(P_ERWAN, 5000), SplitInputDto(P_NOAH, 3333), SplitInputDto(P_RIJUN, 1667)), request.splits)

        val short = form("100", SplitMode.PERCENT, mapOf(P_ERWAN to "50", P_NOAH to "25", P_RIJUN to "12.5"))
        assertEquals(Remaining(SplitMode.PERCENT, 1250), short.remaining(context))
        assertEquals(R.string.error_split_percent, short.validate(context).split)
    }

    @Test
    fun `shares mode needs at least one share each`() {
        val f = form("90000", SplitMode.SHARES, mapOf(P_ERWAN to "2", P_NOAH to "1", P_RIJUN to "0"))
        assertEquals(R.string.error_split_shares, f.validate(context).split)
        val ok = f.copy(inputs = mapOf(SplitMode.SHARES to mapOf(P_ERWAN to "2", P_NOAH to "1", P_RIJUN to "1")))
        assertEquals(mapOf(P_ERWAN to 45_000L, P_NOAH to 22_500L, P_RIJUN to 22_500L), ok.preview(context)!!.sharesMinor)
    }

    @Test
    fun `only the people sharing are in the request, in trip order`() {
        val f = form("60000").copy(sharedIds = setOf(P_RIJUN, P_ERWAN))
        assertEquals(listOf(SplitInputDto(P_ERWAN, null), SplitInputDto(P_RIJUN, null)), f.toRequest(context).splits)
        assertEquals(R.string.error_split_none, f.copy(sharedIds = emptySet()).validate(context).split)
    }

    @Test
    fun `field checks mirror the server`() {
        val errors = blank.copy(amount = "1.5", title = " ", payerId = null, note = "x".repeat(501)).validate(context)
        assertEquals(R.string.error_amount_invalid, errors.amount)
        assertEquals(R.string.error_expense_title, errors.title)
        assertEquals(R.string.error_payer_required, errors.payer)
        assertEquals(R.string.error_note_long, errors.note)
        assertEquals(R.string.error_amount_range, form("0").validate(context).amount)
        assertEquals(R.string.error_amount_range, form("1000000000001").validate(context).amount)
        assertEquals(R.string.error_expense_title, form("5").copy(title = "x".repeat(121)).validate(context).title)
        assertEquals(R.string.error_rate_invalid, form("5", currency = Currency.EUR).copy(rateOverride = "0").validate(context).rate)
        assertEquals(R.string.error_rate_invalid, form("5", currency = Currency.EUR).copy(rateOverride = "1.123456789").validate(context).rate)
        // A base-currency expense may only carry the rate 1 (core rule).
        assertEquals(R.string.error_rate_invalid, form("5").copy(rateOverride = "2").validate(context).rate)
    }

    @Test
    fun `invisible characters are refused like on the server, with their own message`() {
        assertEquals(R.string.error_text_invisible, form("5").copy(title = "Family‍dinner").validate(context).title)
        assertEquals(R.string.error_text_invisible, form("5").copy(note = "paid​cash").validate(context).note)
        assertNull(form("5").copy(note = "line one\nline two").validate(context).note)
    }

    @Test
    fun `a manual rate may use a comma as decimal mark`() {
        val f = form("24", currency = Currency.EUR).copy(rateOverride = "1480,55")
        assertTrue(f.validate(context).isEmpty)
        assertEquals("1480.55", f.toRequest(context).rateOverride)
        assertEquals(R.string.error_rate_invalid, f.copy(rateOverride = "1,480.55").validate(context).rate)
    }

    @Test
    fun `the automatic rate is offered only when dropping the manual one changes something`() {
        val f = form("24", currency = Currency.EUR)
        assertEquals(false, f.canUseAutomaticRate(context))
        assertEquals(true, f.copy(rateOverride = "1500").canUseAutomaticRate(context))
        val stored = JEJU_DINNER.copy(currency = Currency.EUR, amountMinor = 4_000, rate = "1500", rateSource = RateSource.MANUAL)
        val edit = ExpenseContext(JEJU, rates, stored)
        val editing = ExpenseForm.of(stored)
        assertEquals(false, editing.canUseAutomaticRate(edit))
        assertEquals(true, editing.copy(spentOn = editing.spentOn.plusDays(1)).canUseAutomaticRate(edit))
    }

    @Test
    fun `a converted total above the cap is an amount error, not a crash`() {
        val f = form("10000000000.00", currency = Currency.EUR).copy(rateOverride = "1000000")
        assertEquals(R.string.error_amount_range, f.validate(context).amount)
        assertNull(f.preview(context))
    }

    @Test
    fun `typed values far beyond Long do not overflow the remaining indicator`() {
        val huge = "9".repeat(18)
        val f = form("100", SplitMode.EXACT, mapOf(P_ERWAN to huge, P_NOAH to huge, P_RIJUN to huge))
        assertTrue(f.remaining(context)!!.value < 0)
    }

    @Test
    fun `the request carries trimmed text and the date`() {
        val request = form("60000").copy(title = "  Black pork  ", note = "  ", category = Category.FOOD, payerId = P_NOAH).toRequest(context)
        assertEquals("Black pork", request.title)
        assertNull(request.note)
        assertEquals("2026-03-14", request.spentOn)
        assertEquals(60_000L, request.amountMinor)
        assertEquals(P_NOAH, request.paidByParticipantId)
        assertNull(request.rateOverride)
    }

    @Test
    fun `editing keeps the stored rate until the currency or the date changes`() {
        val stored = JEJU_DINNER.copy(currency = Currency.EUR, amountMinor = 4_000, rate = "1450", rateSource = RateSource.LIVE, baseAmountMinor = 58_000)
        val edit = ExpenseContext(JEJU, rates, stored)
        val f = ExpenseForm.of(stored)
        assertEquals("40.00", f.amount)
        assertEquals(RateInfo.Known(BigDecimal("1450"), RateSource.LIVE, null, saved = true), f.rateInfo(edit))
        assertEquals(58_000L, f.preview(edit)!!.baseTotalMinor)
        assertEquals(BigDecimal("1475.5"), (f.copy(spentOn = f.spentOn.plusDays(1)).rateInfo(edit) as RateInfo.Known).rate)
        assertEquals(RateInfo.None, f.copy(currency = Currency.KRW).rateInfo(edit))
    }

    @Test
    fun `editing a manual exact expense restores its inputs and manual rate`() {
        val stored = JEJU_DINNER.copy(
            currency = Currency.EUR, amountMinor = 4_000, rate = "1500", rateSource = RateSource.MANUAL, mode = SplitMode.EXACT,
            splits = listOf(ExpenseSplitDto(P_ERWAN, 2_500, 2_500, 37_500), ExpenseSplitDto(P_NOAH, 1_500, 1_500, 22_500)),
        )
        val f = ExpenseForm.of(stored)
        assertEquals(mapOf(SplitMode.EXACT to mapOf(P_ERWAN to "25.00", P_NOAH to "15.00")), f.inputs)
        assertEquals(setOf(P_ERWAN, P_NOAH), f.sharedIds)
        assertEquals("1500", f.rateOverride)
    }
}
