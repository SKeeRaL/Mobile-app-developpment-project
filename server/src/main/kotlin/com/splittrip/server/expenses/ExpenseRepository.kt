package com.splittrip.server.expenses

import com.splittrip.core.Category
import com.splittrip.core.Currency
import com.splittrip.core.RateSource
import com.splittrip.core.SplitMode
import com.splittrip.core.api.ExpenseDto
import com.splittrip.core.api.ExpenseSplitDto
import com.splittrip.server.db.ExpenseSplitsTable
import com.splittrip.server.db.ExpensesTable
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

/** Expense persistence; the stored form is the wire DTO. Every function must run inside a transaction. */
object ExpenseRepository {

    fun count(tripId: String): Long = ExpensesTable.select(ExpensesTable.id).where { ExpensesTable.tripId eq tripId }.count()

    fun insert(expense: ExpenseDto) {
        ExpensesTable.insert {
            it[id] = expense.id
            it[tripId] = expense.tripId
            it[createdByUserId] = expense.createdByUserId
            it[createdAt] = expense.createdAt
            writeFields(it, expense)
        }
        insertSplits(expense)
    }

    /** Replaces everything but the id, trip, creator and creation time. */
    fun update(expense: ExpenseDto) {
        ExpensesTable.update({ ExpensesTable.id eq expense.id }) { writeFields(it, expense) }
        ExpenseSplitsTable.deleteWhere { ExpenseSplitsTable.expenseId eq expense.id }
        insertSplits(expense)
    }

    fun delete(expenseId: String) {
        ExpensesTable.deleteWhere { ExpensesTable.id eq expenseId }
    }

    fun find(tripId: String, expenseId: String): ExpenseDto? {
        val row = ExpensesTable.selectAll()
            .where { (ExpensesTable.tripId eq tripId) and (ExpensesTable.id eq expenseId) }
            .firstOrNull() ?: return null
        val splits = ExpenseSplitsTable.selectAll().where { ExpenseSplitsTable.expenseId eq expenseId }.map { it.toSplit() }
        return row.toExpense(splits.sortedBy { it.participantId })
    }

    /** An expense by id in any trip (to recognise a repeated create, D-074). */
    fun findAnywhere(expenseId: String): ExpenseDto? {
        val tripId = ExpensesTable.select(ExpensesTable.tripId).where { ExpensesTable.id eq expenseId }
            .firstOrNull()?.get(ExpensesTable.tripId) ?: return null
        return find(tripId, expenseId)
    }

    /** All expenses of a trip, newest first: by spending date, then creation time, then id (all descending). */
    fun list(tripId: String): List<ExpenseDto> {
        val splitsByExpense = ExpenseSplitsTable.join(ExpensesTable, JoinType.INNER, ExpenseSplitsTable.expenseId, ExpensesTable.id)
            .select(ExpenseSplitsTable.columns)
            .where { ExpensesTable.tripId eq tripId }
            .groupBy({ it[ExpenseSplitsTable.expenseId] }, { it.toSplit() })
        return ExpensesTable.selectAll().where { ExpensesTable.tripId eq tripId }
            .orderBy(ExpensesTable.spentOn to SortOrder.DESC, ExpensesTable.createdAt to SortOrder.DESC, ExpensesTable.id to SortOrder.DESC)
            .map { row -> row.toExpense(splitsByExpense[row[ExpensesTable.id]].orEmpty().sortedBy { it.participantId }) }
    }

    private fun writeFields(row: UpdateBuilder<*>, expense: ExpenseDto) {
        row[ExpensesTable.title] = expense.title
        row[ExpensesTable.category] = expense.category.name
        row[ExpensesTable.amountMinor] = expense.amountMinor
        row[ExpensesTable.currency] = expense.currency.name
        row[ExpensesTable.rate] = expense.rate
        row[ExpensesTable.rateSource] = expense.rateSource.name
        row[ExpensesTable.baseAmountMinor] = expense.baseAmountMinor
        row[ExpensesTable.paidByParticipantId] = expense.paidByParticipantId
        row[ExpensesTable.mode] = expense.mode.name
        row[ExpensesTable.spentOn] = expense.spentOn
        row[ExpensesTable.note] = expense.note
        row[ExpensesTable.customCategory] = expense.customCategory
        row[ExpensesTable.updatedAt] = expense.updatedAt
    }

    private fun insertSplits(expense: ExpenseDto) {
        ExpenseSplitsTable.batchInsert(expense.splits, shouldReturnGeneratedValues = false) { split ->
            this[ExpenseSplitsTable.expenseId] = expense.id
            this[ExpenseSplitsTable.participantId] = split.participantId
            this[ExpenseSplitsTable.inputValue] = split.value
            this[ExpenseSplitsTable.shareMinor] = split.shareMinor
            this[ExpenseSplitsTable.baseShareMinor] = split.baseShareMinor
        }
    }

    private fun ResultRow.toSplit() = ExpenseSplitDto(
        participantId = this[ExpenseSplitsTable.participantId],
        value = this[ExpenseSplitsTable.inputValue],
        shareMinor = this[ExpenseSplitsTable.shareMinor],
        baseShareMinor = this[ExpenseSplitsTable.baseShareMinor],
    )

    private fun ResultRow.toExpense(splits: List<ExpenseSplitDto>) = ExpenseDto(
        id = this[ExpensesTable.id],
        tripId = this[ExpensesTable.tripId],
        title = this[ExpensesTable.title],
        category = Category.valueOf(this[ExpensesTable.category]),
        amountMinor = this[ExpensesTable.amountMinor],
        currency = Currency.valueOf(this[ExpensesTable.currency]),
        rate = this[ExpensesTable.rate],
        rateSource = RateSource.valueOf(this[ExpensesTable.rateSource]),
        baseAmountMinor = this[ExpensesTable.baseAmountMinor],
        paidByParticipantId = this[ExpensesTable.paidByParticipantId],
        mode = SplitMode.valueOf(this[ExpensesTable.mode]),
        splits = splits,
        spentOn = this[ExpensesTable.spentOn],
        note = this[ExpensesTable.note],
        createdByUserId = this[ExpensesTable.createdByUserId],
        createdAt = this[ExpensesTable.createdAt],
        updatedAt = this[ExpensesTable.updatedAt],
        customCategory = this[ExpensesTable.customCategory],
    )
}
