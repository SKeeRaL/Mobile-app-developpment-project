package com.splittrip.server.ledger

import com.splittrip.core.Category
import com.splittrip.core.SettlementPlanner
import com.splittrip.core.api.BalanceDto
import com.splittrip.core.api.BalancesResponse
import com.splittrip.core.api.CategoryTotalDto
import com.splittrip.core.api.SettlementDto
import com.splittrip.core.api.SummaryDto
import com.splittrip.core.api.TransferDto
import com.splittrip.server.db.tx
import com.splittrip.server.trips.TripRepository
import com.splittrip.server.trips.requireMembership
import org.jetbrains.exposed.v1.jdbc.Database

/** Balances, settle-up plan and category summary of a trip, all computed by `:core` from the stored snapshots. */
class LedgerService(private val db: Database) {

    /** Nets per participant (SPEC 4.5), in the trip's participant order. */
    suspend fun balances(userId: String, tripId: String): BalancesResponse = db.tx {
        val trip = requireMembership(tripId, userId).trip
        val participants = TripRepository.participants(tripId)
        val nets = LedgerRepository.load(tripId, participants.map { it.id }).nets()
        BalancesResponse(trip.baseCurrency, participants.map { BalanceDto(it.id, it.name, nets.getValue(it.id)) })
    }

    /** The settle-up plan (SPEC 4.6) with the "saves N payments" numbers. */
    suspend fun settlement(userId: String, tripId: String): SettlementDto = db.tx {
        val trip = requireMembership(tripId, userId).trip
        val ledger = LedgerRepository.load(tripId, TripRepository.participants(tripId).map { it.id })
        val plan = SettlementPlanner.plan(ledger.nets())
        val naiveCount = ledger.naiveCount()
        SettlementDto(
            baseCurrency = trip.baseCurrency,
            strategy = plan.strategy,
            transfers = plan.transfers.map { TransferDto(it.from, it.to, it.amountMinor) },
            naiveCount = naiveCount,
            savedCount = SettlementPlanner.savedCount(naiveCount, plan),
        )
    }

    /** Spending per category in the base currency: non-empty categories only, largest first (ties: enum order). */
    suspend fun summary(userId: String, tripId: String): SummaryDto = db.tx {
        val trip = requireMembership(tripId, userId).trip
        val ledger = LedgerRepository.load(tripId, TripRepository.participants(tripId).map { it.id })
        val totals = ledger.expenses.groupBy { it.category }
            .mapValues { (_, expenses) -> expenses.fold(0L) { sum, e -> Math.addExact(sum, e.shares.baseTotalMinor) } }
        val categories = Category.entries.filter { it in totals }
            .sortedByDescending { totals.getValue(it) }
            .map { CategoryTotalDto(it, totals.getValue(it)) }
        SummaryDto(trip.baseCurrency, ledger.totalMinor(), categories)
    }
}
