package com.splittrip.server.ledger

import com.splittrip.core.BalanceCalculator
import com.splittrip.core.Category
import com.splittrip.core.ExpenseShares
import com.splittrip.core.PaymentEntry
import com.splittrip.server.db.ExpenseSplitsTable
import com.splittrip.server.db.ExpensesTable
import com.splittrip.server.db.PaymentsTable
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.select

/** One stored expense as balances and summaries need it (snapshotted amounts, never recomputed; SPEC 4.4). */
data class LedgerExpense(val category: Category, val shares: ExpenseShares)

/** Everything that moves money inside one trip, in the trip base currency. */
data class Ledger(val participantIds: List<String>, val expenses: List<LedgerExpense>, val payments: List<PaymentEntry>) {
    /** Net per participant (SPEC 4.5), keyed and ordered by participant id; sums to 0. */
    fun nets(): Map<String, Long> = BalanceCalculator.nets(participantIds, expenses.map { it.shares }, payments)

    /** Payments needed if each expense were settled on its own (SPEC 4.6). */
    fun naiveCount(): Int = BalanceCalculator.naiveTransferCount(expenses.map { it.shares })

    /** Total spent in base currency. At most 5 000 expenses of ≤ 10^15 each (DECISIONS D-019), so no overflow. */
    fun totalMinor(): Long = expenses.fold(0L) { sum, e -> Math.addExact(sum, e.shares.baseTotalMinor) }
}

/** Reads a trip's ledger. Must run inside a transaction. */
object LedgerRepository {

    fun load(tripId: String, participantIds: List<String>): Ledger {
        val sharesByExpense = HashMap<String, MutableMap<String, Long>>()
        val baseSharesByExpense = HashMap<String, MutableMap<String, Long>>()
        ExpenseSplitsTable.join(ExpensesTable, JoinType.INNER, ExpenseSplitsTable.expenseId, ExpensesTable.id)
            .select(ExpenseSplitsTable.expenseId, ExpenseSplitsTable.participantId, ExpenseSplitsTable.shareMinor, ExpenseSplitsTable.baseShareMinor)
            .where { ExpensesTable.tripId eq tripId }
            .forEach { row ->
                val expenseId = row[ExpenseSplitsTable.expenseId]
                val participantId = row[ExpenseSplitsTable.participantId]
                sharesByExpense.getOrPut(expenseId) { sortedMapOf() }[participantId] = row[ExpenseSplitsTable.shareMinor]
                baseSharesByExpense.getOrPut(expenseId) { sortedMapOf() }[participantId] = row[ExpenseSplitsTable.baseShareMinor]
            }
        val expenses = ExpensesTable
            .select(ExpensesTable.id, ExpensesTable.category, ExpensesTable.paidByParticipantId, ExpensesTable.baseAmountMinor)
            .where { ExpensesTable.tripId eq tripId }
            .map { row ->
                val id = row[ExpensesTable.id]
                LedgerExpense(
                    category = Category.valueOf(row[ExpensesTable.category]),
                    shares = ExpenseShares(
                        paidBy = row[ExpensesTable.paidByParticipantId],
                        baseTotalMinor = row[ExpensesTable.baseAmountMinor],
                        sharesMinor = sharesByExpense[id].orEmpty(),
                        baseSharesMinor = baseSharesByExpense[id].orEmpty(),
                    ),
                )
            }
        val payments = PaymentsTable
            .select(PaymentsTable.fromParticipantId, PaymentsTable.toParticipantId, PaymentsTable.amountMinor)
            .where { PaymentsTable.tripId eq tripId }
            .map { PaymentEntry(it[PaymentsTable.fromParticipantId], it[PaymentsTable.toParticipantId], it[PaymentsTable.amountMinor]) }
        return Ledger(participantIds, expenses, payments)
    }
}
