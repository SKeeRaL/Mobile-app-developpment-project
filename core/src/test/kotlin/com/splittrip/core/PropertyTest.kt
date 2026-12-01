package com.splittrip.core

import java.math.BigDecimal
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/** Seeded randomised property tests (SPEC 4.7). Each property runs [CASES] cases; failures print the seed and case. */
class PropertyTest {

    @Test
    fun `split shares always sum to the total and do not depend on participant order`() {
        val random = Random(SEED)
        repeat(CASES) { case ->
            val total = randomAmount(random)
            val people = ids(random.nextInt(1, 11))
            val mode = SplitMode.entries.random(random)
            val inputs = validInputs(random, mode, total, people)
            val shares = SplitCalculator.split(total, mode, people, inputs).orFail(case)
            assertEquals(total, shares.values.sum(), "case $case")
            assertTrue(shares.values.all { it >= 0 }, "case $case")
            assertEquals(shares, SplitCalculator.split(total, mode, people.shuffled(random), inputs).orFail(case), "case $case")
        }
    }

    @Test
    fun `distribute gives each part floor or ceil of its exact value`() {
        val random = Random(SEED + 1)
        repeat(CASES) { case ->
            val total = random.nextLong(0, Money.MAX_AMOUNT_MINOR + 1)
            val weights = ids(random.nextInt(1, 9)).associateWith { random.nextLong(0, 1_000_000) }
                .let { if (it.values.sum() == 0L) it.mapValues { 1L } else it }
            val parts = Money.distribute(total, weights)
            val weightSum = weights.values.sum().toBigInteger()
            assertEquals(total, parts.values.sum(), "case $case")
            for ((id, part) in parts) {
                val floor = (total.toBigInteger() * weights.getValue(id).toBigInteger()) / weightSum
                assertTrue(part.toBigInteger() - floor in 0.toBigInteger()..1.toBigInteger(), "case $case id $id")
            }
        }
    }

    @Test
    fun `random trips balance to zero and every plan settles them`() {
        val random = Random(SEED + 2)
        repeat(CASES) { case ->
            val people = ids(random.nextInt(2, 9))
            val base = Currency.entries.random(random)
            val expenses = List(random.nextInt(0, 7)) { randomExpense(random, people, base, case) }
            val payments = List(random.nextInt(0, 3)) {
                val (from, to) = people.shuffled(random).take(2)
                PaymentEntry(from, to, random.nextLong(1, 100_000))
            }
            val net = BalanceCalculator.nets(people, expenses, payments)
            assertEquals(0L, net.values.sum(), "case $case")

            val m = net.values.count { it != 0L }
            val greedy = SettlementPlanner.greedy(net)
            val optimal = SettlementPlanner.optimal(net)
            assertSettles(net, greedy, case)
            assertSettles(net, optimal, case)
            assertTrue(greedy.size <= maxOf(0, m - 1), "case $case greedy ${greedy.size} m $m")
            assertTrue(optimal.size <= greedy.size, "case $case")
            if (m <= 7) assertEquals(bruteForceMinTransfers(net.values.filter { it != 0L }), optimal.size, "case $case")
            assertEquals(optimal.sortedWith(compareBy({ it.from }, { it.to })), optimal, "case $case sorted")
        }
    }

    @Test
    fun `optimal matches brute force on small random nets`() {
        val random = Random(SEED + 3)
        repeat(CASES) { case ->
            val n = random.nextInt(1, 8)
            val values = MutableList(n - 1) { random.nextLong(-9, 10) }
            values += -values.sum()
            val net = ids(n).zip(values).toMap()
            val optimal = SettlementPlanner.optimal(net)
            assertSettles(net, optimal, case)
            assertEquals(bruteForceMinTransfers(values.filter { it != 0L }), optimal.size, "case $case net $net")
        }
    }

    // ------------------------------------------------------------ generators

    private fun ids(n: Int): List<String> = List(n) { "p%02d".format(it) }

    private fun randomAmount(random: Random): Long = when (random.nextInt(3)) {
        0 -> random.nextLong(1, 100)
        1 -> random.nextLong(1, 10_000_000)
        else -> random.nextLong(1, Money.MAX_AMOUNT_MINOR + 1)
    }

    private fun validInputs(random: Random, mode: SplitMode, total: Long, people: List<String>): Map<String, Long>? =
        when (mode) {
            SplitMode.EQUAL -> null
            SplitMode.EXACT -> cut(random, total, people)
            SplitMode.PERCENT -> cut(random, Money.FULL_BASIS_POINTS, people)
            SplitMode.SHARES -> people.associateWith { random.nextLong(1, 6) }
        }

    /** Random non-negative parts of [total], one per person. */
    private fun cut(random: Random, total: Long, people: List<String>): Map<String, Long> {
        val marks = (List(people.size - 1) { random.nextLong(0, total + 1) } + listOf(0L, total)).sorted()
        return people.indices.associate { people[it] to marks[it + 1] - marks[it] }
    }

    private fun randomExpense(random: Random, people: List<String>, base: Currency, case: Int): ExpenseShares {
        val currency = if (random.nextBoolean()) base else Currency.entries.random(random)
        val rate = if (currency == base) BigDecimal.ONE else BigDecimal(random.nextLong(1, 200_000_000)).movePointLeft(random.nextInt(0, 9))
        val sharing = people.shuffled(random).take(random.nextInt(1, people.size + 1))
        val amount = random.nextLong(1, 10_000_000)
        val mode = SplitMode.entries.random(random)
        val computed = ExpenseCalculator.compute(amount, currency, base, rate, mode, sharing, validInputs(random, mode, amount, sharing))
            .orFail(case)
        assertEquals(computed.baseTotalMinor, computed.baseSharesMinor.values.sum(), "case $case")
        return ExpenseShares(people.random(random), computed.baseTotalMinor, computed.sharesMinor, computed.baseSharesMinor)
    }

    // ------------------------------------------------------------ checks

    private fun assertSettles(net: Map<String, Long>, transfers: List<Transfer>, case: Int) {
        val after = net.toMutableMap()
        for (t in transfers) {
            assertTrue(t.amountMinor > 0 && t.from != t.to, "case $case transfer $t")
            after[t.from] = after.getValue(t.from) + t.amountMinor
            after[t.to] = after.getValue(t.to) - t.amountMinor
        }
        assertTrue(after.values.all { it == 0L }, "case $case: $net not settled by $transfers")
    }

    /** Independent oracle (port of the reference's brute force): minimum transfers over all zero-sum partitions. */
    private fun bruteForceMinTransfers(values: List<Long>): Int {
        if (values.isEmpty()) return 0
        val first = values[0]
        val rest = values.drop(1)
        var best = values.size - 1
        for (mask in 1 until (1 shl rest.size)) {
            val picked = rest.indices.filter { mask shr it and 1 == 1 }
            if (first + picked.sumOf { rest[it] } == 0L) {
                val remaining = rest.indices.filter { mask shr it and 1 == 0 }.map { rest[it] }
                best = minOf(best, picked.size + bruteForceMinTransfers(remaining))
            }
        }
        return best
    }

    private fun <T> Validated<T>.orFail(case: Int): T = when (this) {
        is Validated.Valid -> value
        is Validated.Invalid -> fail("case $case (seed $SEED) unexpectedly invalid: $error")
    }

    private companion object {
        const val SEED = 20_261_201
        const val CASES = 10_000
    }
}
