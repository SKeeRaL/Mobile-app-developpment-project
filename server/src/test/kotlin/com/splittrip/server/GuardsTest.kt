package com.splittrip.server

import com.splittrip.core.Currency
import com.splittrip.core.api.ExpenseDto
import com.splittrip.core.api.TripDetailDto
import com.splittrip.core.api.UpdateTripRequest
import com.splittrip.server.db.ExpensesTable
import com.splittrip.server.db.PaymentsTable
import com.splittrip.server.http.Limits
import com.splittrip.server.rates.ExchangeRateSource
import com.splittrip.server.rates.RateTable
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals

/** Per-trip caps (DECISIONS D-019) and the re-checks done after the rate lookup (D-031). */
class GuardsTest {
    @TempDir
    lateinit var dir: Path

    /** A live source whose answer waits until the test releases it, to interleave requests deterministically. */
    private class GatedRateSource : ExchangeRateSource {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()

        override suspend fun fetch(): RateTable {
            started.complete(Unit)
            release.await()
            return TEST_RATES
        }
    }

    @Test
    fun `a trip holds at most 5000 expenses and 5000 payments`() = withServer(dir) { ctx, client ->
        val t = client.sharedTrip()
        transaction(ctx.db) {
            ExpensesTable.batchInsert(1..Limits.EXPENSES_PER_TRIP, shouldReturnGeneratedValues = false) { i ->
                this[ExpensesTable.id] = UUID.randomUUID().toString()
                this[ExpensesTable.tripId] = t.trip.id
                this[ExpensesTable.title] = "E$i"
                this[ExpensesTable.category] = "OTHER"
                this[ExpensesTable.amountMinor] = 1
                this[ExpensesTable.currency] = "KRW"
                this[ExpensesTable.rate] = "1"
                this[ExpensesTable.rateSource] = "NONE"
                this[ExpensesTable.baseAmountMinor] = 0
                this[ExpensesTable.paidByParticipantId] = t.ownerPid
                this[ExpensesTable.mode] = "EQUAL"
                this[ExpensesTable.spentOn] = "2026-12-01"
                this[ExpensesTable.createdByUserId] = t.owner.user.id
                this[ExpensesTable.createdAt] = "2026-12-01T00:00:00.000Z"
                this[ExpensesTable.updatedAt] = "2026-12-01T00:00:00.000Z"
            }
            PaymentsTable.batchInsert(1..Limits.PAYMENTS_PER_TRIP, shouldReturnGeneratedValues = false) {
                this[PaymentsTable.id] = UUID.randomUUID().toString()
                this[PaymentsTable.tripId] = t.trip.id
                this[PaymentsTable.fromParticipantId] = t.secondPid
                this[PaymentsTable.toParticipantId] = t.ownerPid
                this[PaymentsTable.amountMinor] = 0
                this[PaymentsTable.createdByUserId] = t.owner.user.id
                this[PaymentsTable.createdAt] = "2026-12-01T00:00:00.000Z"
            }
        }
        client.postJson("${t.base}/expenses", equalExpense("One more", 1_000, t.ownerPid, t.allPids), t.owner.token)
            .assertError(HttpStatusCode.Conflict, "TOO_MANY_EXPENSES")
        client.postJson("${t.base}/payments", com.splittrip.core.api.PaymentRequest(t.secondPid, t.ownerPid, 1), t.owner.token)
            .assertError(HttpStatusCode.Conflict, "TOO_MANY_PAYMENTS")
    }

    @Test
    fun `a payment alone locks the base currency`() = withServer(dir) { _, client ->
        val t = client.sharedTrip()
        client.addPayment(t.owner.token, t.trip.id, t.secondPid, t.ownerPid, 1_000)
        client.sendJson(HttpMethod.Patch, t.base, UpdateTripRequest(baseCurrency = Currency.EUR), t.owner.token)
            .assertError(HttpStatusCode.Conflict, "BASE_CURRENCY_LOCKED")
    }

    @Test
    fun `a base currency change during the rate lookup is detected`() {
        val rates = GatedRateSource()
        withServer(dir, rates = rates) { _, client ->
            val t = client.sharedTrip(baseCurrency = Currency.EUR)
            coroutineScope {
                val pending = async {
                    client.postJson("${t.base}/expenses", equalExpense("Taxi", 2_000, t.ownerPid, t.allPids, Currency.USD), t.owner.token)
                }
                rates.started.await()
                client.sendJson(HttpMethod.Patch, t.base, UpdateTripRequest(baseCurrency = Currency.KRW), t.owner.token).ok<TripDetailDto>()
                rates.release.complete(Unit)
                pending.await().assertError(HttpStatusCode.Conflict, "TRIP_CHANGED")
            }
            assertEquals(emptyList(), client.getWith("${t.base}/expenses", t.owner.token).ok<List<ExpenseDto>>())
        }
    }

    @Test
    fun `an expense changed during the rate lookup is not overwritten`() {
        val rates = GatedRateSource()
        withServer(dir, rates = rates) { _, client ->
            val t = client.sharedTrip()
            val created = client.addExpense(t.second.token, t.trip.id, equalExpense("Ramen", 9_000, t.secondPid, t.allPids))
            val path = "${t.base}/expenses/${created.id}"
            coroutineScope {
                // Bob switches the currency (needs a rate), Alice (owner) renames it meanwhile (no rate needed).
                val pending = async {
                    client.sendJson(HttpMethod.Put, path, equalExpense("Ramen", 60, t.secondPid, t.allPids, Currency.USD), t.second.token)
                }
                rates.started.await()
                client.sendJson(HttpMethod.Put, path, equalExpense("Ramen (lunch)", 9_000, t.secondPid, t.allPids), t.owner.token).ok<ExpenseDto>()
                rates.release.complete(Unit)
                pending.await().assertError(HttpStatusCode.Conflict, "EXPENSE_CHANGED")
            }
            val stored: ExpenseDto = client.getWith(path, t.owner.token).ok()
            assertEquals("Ramen (lunch)" to Currency.KRW, stored.title to stored.currency)
        }
    }
}
