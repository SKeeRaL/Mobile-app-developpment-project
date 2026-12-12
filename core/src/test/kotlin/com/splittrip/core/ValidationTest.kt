package com.splittrip.core

import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Invalid inputs are reported as typed errors, never silently fixed (SPEC 4.3, 4.4). */
class ValidationTest {
    private val people = listOf("b", "a")

    private fun splitError(total: Long, mode: SplitMode, participants: List<String>, inputs: Map<String, Long>?) =
        assertIs<Validated.Invalid>(SplitCalculator.split(total, mode, participants, inputs)).error

    @Test
    fun `amount must be between 1 and 10^12`() {
        assertEquals(ValidationError.AmountOutOfRange(0), splitError(0, SplitMode.EQUAL, people, null))
        assertEquals(ValidationError.AmountOutOfRange(-5), splitError(-5, SplitMode.EQUAL, people, null))
        val tooMuch = Money.MAX_AMOUNT_MINOR + 1
        assertEquals(ValidationError.AmountOutOfRange(tooMuch), splitError(tooMuch, SplitMode.EQUAL, people, null))
        assertTrue(Money.isValidAmount(Money.MAX_AMOUNT_MINOR))
        assertIs<Validated.Valid<*>>(SplitCalculator.split(Money.MAX_AMOUNT_MINOR, SplitMode.EQUAL, people, null))
    }

    @Test
    fun `participants must be non-empty and unique`() {
        assertEquals(ValidationError.NoParticipants, splitError(100, SplitMode.EQUAL, emptyList(), null))
        assertEquals(ValidationError.DuplicateParticipant("a"), splitError(100, SplitMode.EQUAL, listOf("a", "b", "a"), null))
    }

    @Test
    fun `equal mode takes no inputs`() {
        assertEquals(ValidationError.InputsNotAllowed, splitError(100, SplitMode.EQUAL, people, mapOf("a" to 1L, "b" to 1L)))
    }

    @Test
    fun `inputs must cover exactly the participants`() {
        assertEquals(
            ValidationError.InputsMismatch(missing = setOf("a", "b"), unexpected = emptySet()),
            splitError(100, SplitMode.SHARES, people, null),
        )
        assertEquals(
            ValidationError.InputsMismatch(missing = setOf("b"), unexpected = setOf("c")),
            splitError(100, SplitMode.EXACT, people, mapOf("a" to 50L, "c" to 50L)),
        )
    }

    @Test
    fun `exact amounts must be non-negative and sum to the total`() {
        assertEquals(ValidationError.NegativeInput("a"), splitError(100, SplitMode.EXACT, people, mapOf("a" to -1L, "b" to 101L)))
        val mismatch = assertIs<ValidationError.ExactSumMismatch>(splitError(100, SplitMode.EXACT, people, mapOf("a" to 30L, "b" to 20L)))
        assertEquals(50L, mismatch.remainingMinor)
        val overflow = splitError(100, SplitMode.EXACT, people, mapOf("a" to Long.MAX_VALUE, "b" to Long.MAX_VALUE))
        assertEquals(Long.MAX_VALUE, assertIs<ValidationError.ExactSumMismatch>(overflow).allocatedMinor)
    }

    @Test
    fun `percent must be non-negative basis points summing to 10000`() {
        assertEquals(ValidationError.NegativeInput("b"), splitError(100, SplitMode.PERCENT, people, mapOf("a" to 10_001L, "b" to -1L)))
        val mismatch = assertIs<ValidationError.PercentSumMismatch>(splitError(100, SplitMode.PERCENT, people, mapOf("a" to 5000L, "b" to 4000L)))
        assertEquals(1000L, mismatch.remainingBasisPoints)
        val underflow = splitError(100, SplitMode.PERCENT, people, mapOf("a" to 0L, "b" to 0L))
        assertEquals(10_000L, assertIs<ValidationError.PercentSumMismatch>(underflow).remainingBasisPoints)
    }

    @Test
    fun `shares must be positive`() {
        assertEquals(ValidationError.NonPositiveShares("a"), splitError(100, SplitMode.SHARES, people, mapOf("a" to 0L, "b" to 1L)))
        assertEquals(ValidationError.NonPositiveShares("b"), splitError(100, SplitMode.SHARES, people, mapOf("a" to 1L, "b" to -2L)))
    }

    @Test
    fun `every error names the request field it belongs to`() {
        val errors = listOf(
            ValidationError.AmountOutOfRange(0), ValidationError.NoParticipants, ValidationError.DuplicateParticipant("a"),
            ValidationError.InputsNotAllowed, ValidationError.MissingInput("a"), ValidationError.InputsMismatch(emptySet(), emptySet()),
            ValidationError.NegativeInput("a"), ValidationError.NonPositiveShares("a"), ValidationError.ExactSumMismatch(1, 0),
            ValidationError.PercentSumMismatch(0), ValidationError.InvalidRate("0"), ValidationError.BaseAmountOutOfRange,
            ValidationError.SamePayerAndPayee,
        )
        assertEquals(
            listOf("amountMinor") + List(9) { "splits" } + listOf("rateOverride", "amountMinor", "toParticipantId"),
            errors.map { it.field },
        )
    }

    @Test
    fun `wire split entries become a split spec`() {
        assertEquals(
            Validated.Valid(SplitSpec(listOf("b", "a"), null)),
            SplitCalculator.specOf(SplitMode.EQUAL, listOf("b" to null, "a" to null)),
        )
        assertEquals(
            Validated.Valid(SplitSpec(listOf("a", "b"), mapOf("a" to 1L, "b" to 2L))),
            SplitCalculator.specOf(SplitMode.SHARES, listOf("a" to 1L, "b" to 2L)),
        )
        assertEquals(ValidationError.NoParticipants, SplitCalculator.specOf(SplitMode.EQUAL, emptyList()).errorOrNull())
        assertEquals(
            ValidationError.DuplicateParticipant("a"),
            SplitCalculator.specOf(SplitMode.EXACT, listOf("a" to 1L, "b" to 1L, "a" to 2L)).errorOrNull(),
        )
        assertEquals(ValidationError.InputsNotAllowed, SplitCalculator.specOf(SplitMode.EQUAL, listOf("a" to null, "b" to 3L)).errorOrNull())
        assertEquals(ValidationError.MissingInput("b"), SplitCalculator.specOf(SplitMode.PERCENT, listOf("a" to 10_000L, "b" to null)).errorOrNull())
    }

    @Test
    fun `payments need a valid amount and two different people`() {
        assertNull(Money.validatePayment("a", "b", 1))
        assertNull(Money.validatePayment("a", "b", Money.MAX_AMOUNT_MINOR))
        assertEquals(ValidationError.AmountOutOfRange(0), Money.validatePayment("a", "b", 0))
        assertEquals(ValidationError.AmountOutOfRange(-3), Money.validatePayment("a", "b", -3))
        assertEquals(ValidationError.AmountOutOfRange(Long.MAX_VALUE), Money.validatePayment("a", "b", Long.MAX_VALUE))
        assertEquals(ValidationError.SamePayerAndPayee, Money.validatePayment("a", "a", 10))
    }

    @Test
    fun `saved count is never negative`() {
        val twoTransfers = SettlementPlan(SettlementStrategy.OPTIMAL, listOf(Transfer("a", "c", 1), Transfer("b", "c", 1)))
        assertEquals(4, SettlementPlanner.savedCount(6, twoTransfers))
        assertEquals(0, SettlementPlanner.savedCount(1, twoTransfers))
    }

    @Test
    fun `maximum expenses still give valid nets`() {
        val rate = RateConverter.MAX_RATE
        val biggest = ExpenseCalculator.compute(Money.MAX_AMOUNT_MINOR, Currency.JPY, Currency.KRW, BigDecimal("1000"), SplitMode.EQUAL, people, null)
        val shares = assertIs<Validated.Valid<ComputedExpense>>(biggest).value
        assertEquals(Money.MAX_BASE_AMOUNT_MINOR, shares.baseTotalMinor)
        val expenses = List(5_000) { ExpenseShares("a", shares.baseTotalMinor, shares.sharesMinor, shares.baseSharesMinor) }
        val net = BalanceCalculator.nets(people, expenses, emptyList())
        assertEquals(5_000 * Money.MAX_BASE_AMOUNT_MINOR / 2, net.getValue("a"))
        assertEquals(
            ValidationError.BaseAmountOutOfRange,
            RateConverter.toBaseMinor(Money.MAX_AMOUNT_MINOR, Currency.KRW, Currency.USD, rate).errorOrNull(),
        )
    }

    @Test
    fun `naive count ignores the payer even when the payer does not share the expense`() {
        val expense = ExpenseShares("c", 100, mapOf("a" to 50L, "b" to 50L), mapOf("a" to 50L, "b" to 50L))
        val zeroShare = ExpenseShares("a", 10, mapOf("a" to 10L, "b" to 0L), mapOf("a" to 10L, "b" to 0L))
        assertEquals(2, BalanceCalculator.naiveTransferCount(listOf(expense, zeroShare)))
    }

    @Test
    fun `a single participant paying for themself owes nothing`() {
        val net = BalanceCalculator.nets(listOf("solo"), listOf(ExpenseShares("solo", 4242, mapOf("solo" to 4242L), mapOf("solo" to 4242L))), emptyList())
        assertEquals(mapOf("solo" to 0L), net)
        assertEquals(emptyList(), SettlementPlanner.plan(net).transfers)
    }

    @Test
    fun `rates must be positive with at most 8 decimals and exactly 1 for the base currency`() {
        assertTrue(RateConverter.isValidRate(BigDecimal("1500"), Currency.EUR, Currency.KRW))
        assertTrue(RateConverter.isValidRate(BigDecimal("1000000"), Currency.EUR, Currency.KRW))
        assertFalse(RateConverter.isValidRate(BigDecimal("1000000.00000001"), Currency.EUR, Currency.KRW))
        assertTrue(RateConverter.isValidRate(BigDecimal("0.00000001"), Currency.KRW, Currency.EUR))
        assertTrue(RateConverter.isValidRate(BigDecimal("1.500000000000"), Currency.EUR, Currency.KRW))
        assertFalse(RateConverter.isValidRate(BigDecimal("0.000000001"), Currency.KRW, Currency.EUR))
        assertFalse(RateConverter.isValidRate(BigDecimal.ZERO, Currency.KRW, Currency.EUR))
        assertFalse(RateConverter.isValidRate(BigDecimal("-2"), Currency.KRW, Currency.EUR))
        assertTrue(RateConverter.isValidRate(BigDecimal("1.000"), Currency.KRW, Currency.KRW))
        assertFalse(RateConverter.isValidRate(BigDecimal("1.01"), Currency.KRW, Currency.KRW))
        assertEquals(
            ValidationError.InvalidRate("1.01"),
            assertIs<Validated.Invalid>(RateConverter.toBaseMinor(100, Currency.KRW, Currency.KRW, BigDecimal("1.01"))).error,
        )
    }

    @Test
    fun `rates are parsed only from plain decimal strings`() {
        assertEquals(BigDecimal("1480.55"), RateConverter.parseRate("1480.55"))
        assertEquals(BigDecimal("1"), RateConverter.parseRate("1"))
        listOf("", "abc", "1e3", "-1", "1.", ".5", "1,5", " 1", "12345678").forEach { assertNull(RateConverter.parseRate(it), it) }
    }

    @Test
    fun `conversion rounds half up once`() {
        assertEquals(1L, RateConverter.toBaseMinor(1, Currency.KRW, Currency.EUR, BigDecimal("0.005")).getOrNull())
        assertEquals(0L, RateConverter.toBaseMinor(1, Currency.KRW, Currency.EUR, BigDecimal("0.00499999")).getOrNull())
    }

    @Test
    fun `conversion above the base bound is reported`() {
        val result = RateConverter.toBaseMinor(Money.MAX_AMOUNT_MINOR, Currency.KRW, Currency.USD, BigDecimal("2000"))
        assertEquals(ValidationError.BaseAmountOutOfRange, result.errorOrNull())
        assertNull(result.getOrNull())
    }

    @Test
    fun `conversion checks the amount`() {
        assertEquals(ValidationError.AmountOutOfRange(0), RateConverter.toBaseMinor(0, Currency.EUR, Currency.KRW, BigDecimal("1500")).errorOrNull())
        assertEquals(ValidationError.AmountOutOfRange(-1), RateConverter.toBaseMinor(-1, Currency.EUR, Currency.KRW, BigDecimal("1500")).errorOrNull())
    }

    @Test
    fun `expense computation reports split and rate errors`() {
        val splitFailure = ExpenseCalculator.compute(0, Currency.EUR, Currency.KRW, BigDecimal("1500"), SplitMode.EQUAL, people, null)
        assertEquals(ValidationError.AmountOutOfRange(0), splitFailure.errorOrNull())
        val rateFailure = ExpenseCalculator.compute(100, Currency.EUR, Currency.KRW, BigDecimal.ZERO, SplitMode.EQUAL, people, null)
        assertEquals(ValidationError.InvalidRate("0"), rateFailure.errorOrNull())
        val ok = ExpenseCalculator.compute(1000, Currency.EUR, Currency.KRW, BigDecimal("1500"), SplitMode.EQUAL, people, null)
        assertNull(ok.errorOrNull())
        assertEquals(ComputedExpense(mapOf("a" to 500L, "b" to 500L), 15_000L, mapOf("a" to 7_500L, "b" to 7_500L)), ok.getOrNull())
    }

    @Test
    fun `distribute rejects impossible inputs`() {
        assertFailsWith<IllegalArgumentException> { Money.distribute(-1, mapOf("a" to 1L)) }
        assertFailsWith<IllegalArgumentException> { Money.distribute(10, mapOf("a" to -1L, "b" to 2L)) }
        assertFailsWith<IllegalArgumentException> { Money.distribute(10, mapOf("a" to 0L)) }
        assertFailsWith<IllegalArgumentException> { Money.distribute(10, emptyMap()) }
    }

    @Test
    fun `distribute does not overflow on large products`() {
        val parts = Money.distribute(Money.MAX_AMOUNT_MINOR, mapOf("a" to Long.MAX_VALUE / 2, "b" to Long.MAX_VALUE / 2))
        assertEquals(mapOf("a" to 500_000_000_000L, "b" to 500_000_000_000L), parts)
    }

    @Test
    fun `balances reject unknown participants`() {
        assertFailsWith<IllegalArgumentException> {
            BalanceCalculator.nets(listOf("a"), listOf(ExpenseShares("x", 10, mapOf("a" to 10L), mapOf("a" to 10L))), emptyList())
        }
        assertFailsWith<IllegalArgumentException> {
            BalanceCalculator.nets(listOf("a", "b"), emptyList(), listOf(PaymentEntry("a", "z", 5)))
        }
    }

    @Test
    fun `balances are keyed by participant id ascending, including people without activity`() {
        val net = BalanceCalculator.nets(listOf("c", "a", "b"), emptyList(), listOf(PaymentEntry("c", "a", 5)))
        assertEquals(listOf("a", "b", "c"), net.keys.toList())
        assertEquals(listOf(-5L, 0L, 5L), net.values.toList())
    }

    @Test
    fun `settlement requires nets that sum to zero`() {
        assertFailsWith<IllegalArgumentException> { SettlementPlanner.greedy(mapOf("a" to 5L, "b" to -4L)) }
        assertFailsWith<IllegalArgumentException> { SettlementPlanner.optimal(mapOf("a" to 5L, "b" to -4L)) }
        assertFailsWith<IllegalArgumentException> { SettlementPlanner.greedy(mapOf("a" to Long.MAX_VALUE, "b" to Long.MAX_VALUE, "c" to 2L)) }
        assertFailsWith<IllegalArgumentException> {
            SettlementPlanner.greedy(mapOf("a" to Long.MIN_VALUE, "b" to Long.MAX_VALUE, "c" to 1L))
        }
    }

    @Test
    fun `plan uses greedy above twelve non-zero participants`() {
        val small = (1..12).associate { "p%02d".format(it) to if (it <= 6) 10L else -10L }
        assertEquals(SettlementStrategy.OPTIMAL, SettlementPlanner.plan(small).strategy)
        val large = (1..14).associate { "p%02d".format(it) to if (it <= 7) 10L else -10L }
        val plan = SettlementPlanner.plan(large)
        assertEquals(SettlementStrategy.GREEDY, plan.strategy)
        assertEquals(SettlementPlanner.greedy(large), plan.transfers)
        assertEquals(SettlementPlanner.greedy(large), SettlementPlanner.optimal(large))
        assertEquals(7, plan.transfers.size)
    }

    @Test
    fun `settled trip needs no transfers`() {
        val plan = SettlementPlanner.plan(mapOf("a" to 0L, "b" to 0L))
        assertEquals(SettlementPlan(SettlementStrategy.OPTIMAL, emptyList()), plan)
    }
}
