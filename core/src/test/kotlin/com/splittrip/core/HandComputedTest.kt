package com.splittrip.core

import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Cases computed by hand, not taken from the oracle vectors: the worked examples of `docs/ARCHITECTURE.md` §4.
 * If one of these fails, the document and the code disagree.
 */
class HandComputedTest {
    @Test
    fun `100,000 won over three people gives the leftover won to the smallest id`() {
        assertEquals(
            mapOf("a" to 33_334L, "b" to 33_333L, "c" to 33_333L),
            Money.distribute(100_000, mapOf("c" to 1L, "a" to 1L, "b" to 1L)),
        )
    }

    @Test
    fun `24 euros at 1523_37 split 50-25-25 is 36,561 won with shares 18,281 - 9,140 - 9,140`() {
        val computed = ExpenseCalculator.compute(
            amountMinor = 2_400,
            currency = Currency.EUR,
            baseCurrency = Currency.KRW,
            rate = BigDecimal("1523.37"),
            mode = SplitMode.PERCENT,
            participants = listOf("a", "b", "c"),
            inputs = mapOf("a" to 5_000L, "b" to 2_500L, "c" to 2_500L),
        )
        val expected = ComputedExpense(
            sharesMinor = mapOf("a" to 1_200L, "b" to 600L, "c" to 600L),
            baseTotalMinor = 36_561L,
            baseSharesMinor = mapOf("a" to 18_281L, "b" to 9_140L, "c" to 9_140L),
        )
        assertEquals(Validated.Valid(expected), computed)
    }

    @Test
    fun `optimal needs 3 payments where greedy needs 4`() {
        val nets = mapOf("A" to 6L, "B" to 4L, "C" to -3L, "D" to -3L, "E" to -4L)
        assertEquals(
            listOf(Transfer("C", "B", 3), Transfer("D", "A", 2), Transfer("D", "B", 1), Transfer("E", "A", 4)),
            SettlementPlanner.greedy(nets),
        )
        assertEquals(
            listOf(Transfer("C", "A", 3), Transfer("D", "A", 3), Transfer("E", "B", 4)),
            SettlementPlanner.optimal(nets),
        )
    }

    @Test
    fun `the Jeju trip needs 2 payments instead of 6`() {
        val people = listOf("erwan", "noah", "rijun")
        fun equal(paidBy: String, total: Long): ExpenseShares {
            val shares = Money.distribute(total, people.associateWith { 1L })
            return ExpenseShares(paidBy, total, shares, shares)
        }
        val expenses = listOf(equal("erwan", 30_000), equal("noah", 60_000), equal("rijun", 120_000))

        val nets = BalanceCalculator.nets(people, expenses, emptyList())
        assertEquals(mapOf("erwan" to -40_000L, "noah" to -10_000L, "rijun" to 50_000L), nets)
        val naiveCount = BalanceCalculator.naiveTransferCount(expenses)
        assertEquals(6, naiveCount)
        val plan = SettlementPlanner.plan(nets)
        assertEquals(SettlementStrategy.OPTIMAL, plan.strategy)
        assertEquals(listOf(Transfer("erwan", "rijun", 40_000), Transfer("noah", "rijun", 10_000)), plan.transfers)
        assertEquals(4, SettlementPlanner.savedCount(naiveCount, plan))
    }
}
