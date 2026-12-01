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
            ValidationError.InputsNotAllowed, ValidationError.InputsMismatch(emptySet(), emptySet()), ValidationError.NegativeInput("a"),
            ValidationError.NonPositiveShares("a"), ValidationError.ExactSumMismatch(1, 0), ValidationError.PercentSumMismatch(0),
            ValidationError.InvalidRate("0"), ValidationError.BaseAmountOutOfRange,
        )
        assertEquals(
            listOf("amountMinor", "splits", "splits", "splits", "splits", "splits", "splits", "splits", "splits", "rate", "amountMinor"),
            errors.map { it.field },
        )
    }

    @Test
    fun `rates must be positive with at most 8 decimals and exactly 1 for the base currency`() {
        assertTrue(RateConverter.isValidRate(BigDecimal("1500"), Currency.EUR, Currency.KRW))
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
        listOf("", "abc", "1e3", "-1", "1.", ".5", "1,5", " 1").forEach { assertNull(RateConverter.parseRate(it), it) }
    }

    @Test
    fun `conversion rounds half up once`() {
        assertEquals(1L, RateConverter.toBaseMinor(1, Currency.KRW, Currency.EUR, BigDecimal("0.005")).getOrNull())
        assertEquals(0L, RateConverter.toBaseMinor(1, Currency.KRW, Currency.EUR, BigDecimal("0.00499999")).getOrNull())
    }

    @Test
    fun `conversion that overflows a Long is reported`() {
        val result = RateConverter.toBaseMinor(Money.MAX_AMOUNT_MINOR, Currency.KRW, Currency.USD, BigDecimal("1000000000"))
        assertEquals(ValidationError.BaseAmountOutOfRange, result.errorOrNull())
        assertNull(result.getOrNull())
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
