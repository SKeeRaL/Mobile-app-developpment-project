package com.splittrip.core

/** The stored outcome of one expense, as needed for balances (amounts as snapshotted, never recomputed). */
data class ExpenseShares(
    val paidBy: String,
    val baseTotalMinor: Long,
    /** Shares in the expense currency (used for the naive payment count). */
    val sharesMinor: Map<String, Long>,
    /** Shares in the trip base currency; they sum to [baseTotalMinor]. */
    val baseSharesMinor: Map<String, Long>,
)

/** A recorded settlement payment, in the trip base currency. */
data class PaymentEntry(val from: String, val to: String, val amountMinor: Long)

/** Net balances per participant (SPEC 4.5). `net > 0`: is owed money; `net < 0`: owes money. */
object BalanceCalculator {

    /**
     * @return the net of every participant in [participants], keyed and ordered by id. The nets always sum to 0.
     * @throws IllegalArgumentException if an expense or payment references someone outside [participants].
     */
    fun nets(
        participants: Collection<String>,
        expenses: List<ExpenseShares>,
        payments: List<PaymentEntry>,
    ): Map<String, Long> {
        val net = participants.sorted().associateWithTo(LinkedHashMap()) { 0L }

        fun add(id: String, delta: Long) {
            val current = requireNotNull(net[id]) { "unknown participant $id" }
            net[id] = Math.addExact(current, delta)
        }

        for (expense in expenses) {
            add(expense.paidBy, expense.baseTotalMinor)
            expense.baseSharesMinor.forEach { (id, share) -> add(id, -share) }
        }
        for (payment in payments) {
            add(payment.from, payment.amountMinor)
            add(payment.to, -payment.amountMinor)
        }
        check(net.values.fold(0L, Math::addExact) == 0L) { "nets must sum to 0" }
        return net
    }

    /**
     * Payments needed if every expense were settled on its own: for each expense, the participants with a positive
     * share who are not the payer (SPEC 4.6, `naiveCount`).
     */
    fun naiveTransferCount(expenses: List<ExpenseShares>): Int =
        expenses.sumOf { expense -> expense.sharesMinor.count { (id, share) -> share > 0 && id != expense.paidBy } }
}
