package com.splittrip.app.data

import com.splittrip.app.model.Currency
import com.splittrip.app.model.Settlement

/** The settle-up plan as plain text, for the Android share sheet (a group chat, a note, an email). */
object PlanText {
    fun of(tripName: String, currency: Currency, settlement: Settlement): String = buildString {
        appendLine("SplitTrip · $tripName")
        if (settlement.payments.isEmpty()) {
            append("Everyone is even. Nothing to pay.")
            return@buildString
        }
        appendLine("Who pays whom (${currency.name}):")
        settlement.payments.forEach { p ->
            appendLine("• ${p.from.name} → ${p.to.name}: ${currency.format(p.amountMinor)}")
        }
        val count = settlement.payments.size
        append("$count payment${if (count == 1) "" else "s"} instead of ${settlement.naivePaymentCount}.")
    }
}
