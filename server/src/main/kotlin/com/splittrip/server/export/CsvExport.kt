package com.splittrip.server.export

import com.splittrip.core.Currency
import com.splittrip.core.api.ExpenseDto
import com.splittrip.server.trips.ParticipantRecord
import java.math.BigDecimal

/**
 * A trip's expenses as CSV (RFC 4180) for a spreadsheet: one row per expense with its original amount, the rate
 * snapshot it was saved with, the amount in the base currency and each person's share in the base currency.
 *
 * Every number is the stored one, never recomputed, so the file agrees with the app to the last won or cent.
 * Text cells that a spreadsheet would run as a formula (`=`, `+`, `-`, `@`, tab, carriage return) get a leading `'`
 * (CSV injection, OWASP). The file starts with a UTF-8 byte-order mark so that Excel shows Korean names correctly.
 */
object CsvExport {
    const val BOM = "﻿"
    private const val EOL = "\r\n"

    fun render(baseCurrency: Currency, participants: List<ParticipantRecord>, expenses: List<ExpenseDto>): String {
        val base = baseCurrency.name
        val header = listOf("date", "title", "category", "paid_by", "amount", "currency", "rate", "rate_source", "amount_$base") +
            participants.map { "share_${it.name}_$base" }
        val names = participants.associate { it.id to it.name }
        val rows = expenses.sortedWith(compareBy<ExpenseDto> { it.spentOn }.thenBy { it.createdAt }.thenBy { it.id }).map { e ->
            val shares = e.splits.associate { it.participantId to it.baseShareMinor }
            listOf(
                e.spentOn,
                text(e.title),
                text(e.customCategory ?: e.category.name.lowercase().replaceFirstChar { it.uppercase() }),
                text(names[e.paidByParticipantId] ?: ""),
                money(e.amountMinor, e.currency),
                e.currency.name,
                e.rate,
                e.rateSource.name,
                money(e.baseAmountMinor, baseCurrency),
            ) + participants.map { money(shares[it.id] ?: 0L, baseCurrency) }
        }
        val total = expenses.fold(0L) { sum, e -> Math.addExact(sum, e.baseAmountMinor) }
        val totals = participants.map { p ->
            money(expenses.fold(0L) { sum, e -> Math.addExact(sum, e.splits.firstOrNull { it.participantId == p.id }?.baseShareMinor ?: 0L) }, baseCurrency)
        }
        val footer = listOf("", "TOTAL", "", "", "", "", "", "", money(total, baseCurrency)) + totals
        return BOM + (listOf(header.map(::text)) + rows + listOf(footer)).joinToString(EOL, postfix = EOL) { it.joinToString(",") { cell -> quote(cell) } }
    }

    /** A file name made of the trip's name: letters and digits only, never empty. */
    fun fileName(tripName: String): String {
        val slug = tripName.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').take(60)
        return "splittrip-${slug.ifEmpty { "trip" }}.csv"
    }

    internal fun money(minor: Long, currency: Currency): String =
        BigDecimal.valueOf(minor).movePointLeft(currency.minorDigits).toPlainString()

    /** Neutralises a text cell a spreadsheet would read as a formula. */
    internal fun text(value: String): String =
        if (value.isNotEmpty() && value[0] in "=+-@\t\r") "'$value" else value

    internal fun quote(cell: String): String =
        if (cell.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + cell.replace("\"", "\"\"") + "\"" else cell
}
