package com.splittrip.core

import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * SPEC 4.2–4.6 checked on cases worked out by hand during the final audit, none of them present in the oracle vectors.
 * Each test name states the arithmetic; the comment gives the intermediate values.
 */
class SpecHandCasesTest {
    @Test
    fun `largest remainder goes to the two smallest ids among equal remainders`() {
        // W = 6. a, b, c: 100·1 = 16·6 + 4; d: 100·3 = 50·6 + 0. Bases sum to 98, 2 units left, remainders 4,4,4,0 → a, b.
        assertEquals(
            mapOf("a" to 17L, "b" to 17L, "c" to 16L, "d" to 50L),
            Money.distribute(100, mapOf("d" to 3L, "c" to 1L, "b" to 1L, "a" to 1L)),
        )
    }

    @Test
    fun `percent 33_33 - 33_33 - 33_34 of 100 won gives the extra won to the largest remainder, not the smallest id`() {
        // a, b: 100·3333 = 33·10000 + 3300; c: 100·3334 = 33·10000 + 3400. 1 unit left → c.
        assertEquals(
            Validated.Valid(mapOf("a" to 33L, "b" to 33L, "c" to 34L)),
            SplitCalculator.split(100, SplitMode.PERCENT, listOf("c", "b", "a"), mapOf("a" to 3_333L, "b" to 3_333L, "c" to 3_334L)),
        )
    }

    @Test
    fun `conversion rounds half up exactly once`() {
        // ¥1 at 9.5 KRW = 9.5 → 10.
        assertEquals(Validated.Valid(10L), RateConverter.toBaseMinor(1, Currency.JPY, Currency.KRW, BigDecimal("9.5")))
        // $0.01 at 1500.5 KRW = 15.005 → 15.
        assertEquals(Validated.Valid(15L), RateConverter.toBaseMinor(1, Currency.USD, Currency.KRW, BigDecimal("1500.5")))
        // ₩1,000 at 0.000625 EUR = €0.625 = 62.5 cents → 63 cents.
        assertEquals(Validated.Valid(63L), RateConverter.toBaseMinor(1_000, Currency.KRW, Currency.EUR, BigDecimal("0.000625")))
    }

    @Test
    fun `10 dollars split equally at 1333_33 gives 13,333 won and the leftover won to the larger base remainders`() {
        // Shares in cents: 334, 333, 333. Base total: 10 · 1333.33 = 13,333.3 → 13,333.
        // Base shares, W = 1000: a 13333·334 = 4453·1000 + 222; b, c 13333·333 = 4439·1000 + 889.
        // 4453 + 4439 + 4439 = 13,331, 2 won left → b and c (889 > 222), although a has the largest share.
        val computed = ExpenseCalculator.compute(
            amountMinor = 1_000,
            currency = Currency.USD,
            baseCurrency = Currency.KRW,
            rate = BigDecimal("1333.33"),
            mode = SplitMode.EQUAL,
            participants = listOf("a", "b", "c"),
            inputs = null,
        )
        val expected = ComputedExpense(
            sharesMinor = mapOf("a" to 334L, "b" to 333L, "c" to 333L),
            baseTotalMinor = 13_333L,
            baseSharesMinor = mapOf("a" to 4_453L, "b" to 4_440L, "c" to 4_440L),
        )
        assertEquals(Validated.Valid(expected), computed)
    }

    @Test
    fun `a recorded payment shrinks the Jeju plan to one transfer`() {
        // Nets before: erwan −40,000, noah −10,000, rijun +50,000. Erwan pays rijun 40,000 (payer's net goes up).
        val people = listOf("erwan", "noah", "rijun")
        fun equal(paidBy: String, total: Long): ExpenseShares {
            val shares = Money.distribute(total, people.associateWith { 1L })
            return ExpenseShares(paidBy, total, shares, shares)
        }
        val expenses = listOf(equal("erwan", 30_000), equal("noah", 60_000), equal("rijun", 120_000))
        val nets = BalanceCalculator.nets(people, expenses, listOf(PaymentEntry("erwan", "rijun", 40_000)))
        assertEquals(mapOf("erwan" to 0L, "noah" to -10_000L, "rijun" to 10_000L), nets)
        val plan = SettlementPlanner.plan(nets)
        assertEquals(listOf(Transfer("noah", "rijun", 10_000)), plan.transfers)
        assertEquals(5, SettlementPlanner.savedCount(BalanceCalculator.naiveTransferCount(expenses), plan))
    }

    @Test
    fun `two independent zero-sum pairs are settled pair by pair`() {
        // Greedy would match the largest debtor b (−7) with the largest creditor c (+7), then a with d: also 2 here,
        // but optimal must find the 2 groups {a, d} and {b, c} itself: m − groups = 4 − 2 = 2 transfers.
        val nets = mapOf("a" to -3L, "b" to -7L, "c" to 7L, "d" to 3L)
        assertEquals(listOf(Transfer("a", "d", 3), Transfer("b", "c", 7)), SettlementPlanner.optimal(nets))
    }
}
