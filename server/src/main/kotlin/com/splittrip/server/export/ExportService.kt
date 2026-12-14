package com.splittrip.server.export

import com.splittrip.server.db.tx
import com.splittrip.server.expenses.ExpenseRepository
import com.splittrip.server.trips.TripRepository
import com.splittrip.server.trips.requireMembership
import org.jetbrains.exposed.v1.jdbc.Database

/** A downloadable file: its suggested name and its content. */
data class ExportFile(val name: String, val content: String)

/** Exports for the members of a trip (read-only; the same membership rule as every other trip route). */
class ExportService(private val db: Database) {
    suspend fun csv(userId: String, tripId: String): ExportFile = db.tx {
        val trip = requireMembership(tripId, userId).trip
        val content = CsvExport.render(trip.baseCurrency, TripRepository.participants(tripId), ExpenseRepository.list(tripId))
        ExportFile(CsvExport.fileName(trip.name), content)
    }
}
