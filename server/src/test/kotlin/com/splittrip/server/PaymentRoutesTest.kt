package com.splittrip.server

import com.splittrip.core.Currency
import com.splittrip.core.SettlementStrategy
import com.splittrip.core.api.PaymentDto
import com.splittrip.core.api.PaymentRequest
import com.splittrip.core.api.SettlementDto
import com.splittrip.core.api.SummaryDto
import io.ktor.http.HttpStatusCode
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

/** Payments (validation, creator-or-owner delete) and the empty-trip ledger. */
class PaymentRoutesTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `a repeated payment request records one payment`() = withServer(dir) { _, client ->
        val t = client.sharedTrip()
        val (a, b, _) = t.allPids
        val request = PaymentRequest(b, a, 5_000, clientRequestId = "5f1e2d3c-4b5a-4968-8776-655443322110")
        val first = client.postJson("${t.base}/payments", request, t.second.token).ok<PaymentDto>(HttpStatusCode.Created)
        val again = client.postJson("${t.base}/payments", request, t.second.token).ok<PaymentDto>(HttpStatusCode.Created)
        assertEquals(first, again)
        assertEquals(listOf(first), client.getWith("${t.base}/payments", t.owner.token).ok<List<PaymentDto>>())
        client.postJson("${t.base}/payments", request, t.owner.token).assertError(HttpStatusCode.Conflict, "REQUEST_ID_TAKEN")
    }

    @Test
    fun `payments are validated, listed newest first and deleted by creator or owner`() {
        val clock = MutableClock()
        withServer(dir, clock) { _, client ->
            val t = client.sharedTrip()
            val (a, b, c) = t.allPids
            val first = client.addPayment(t.second.token, t.trip.id, b, a, 5_000)
            clock.instant = clock.instant.plusSeconds(1)
            val second = client.postJson("${t.base}/payments", PaymentRequest(c, a, 7_000, " cash "), t.third.token)
                .ok<PaymentDto>(HttpStatusCode.Created)
            assertEquals("cash", second.note)
            assertEquals(listOf(second, first), client.getWith("${t.base}/payments", t.owner.token).ok<List<PaymentDto>>())

            suspend fun rejects(request: PaymentRequest, field: String) {
                val error = client.postJson("${t.base}/payments", request, t.owner.token).assertError(HttpStatusCode.BadRequest, "VALIDATION")
                assertEquals(setOf(field), error.error.fields!!.keys)
            }
            rejects(PaymentRequest(a, a, 1_000), "toParticipantId")
            rejects(PaymentRequest(a, b, 0), "amountMinor")
            rejects(PaymentRequest(a, b, 1_000_000_000_001), "amountMinor")
            rejects(PaymentRequest("x", b, 1_000), "fromParticipantId")
            rejects(PaymentRequest(a, "00000000-0000-0000-0000-000000000000", 1_000), "toParticipantId")
            rejects(PaymentRequest(a, b, 1_000, "x".repeat(501)), "note")

            client.deleteWith("${t.base}/payments/${first.id}", t.third.token).assertError(HttpStatusCode.Forbidden, "FORBIDDEN")
            assertEquals(HttpStatusCode.NoContent, client.deleteWith("${t.base}/payments/${first.id}", t.second.token).status)
            assertEquals(HttpStatusCode.NoContent, client.deleteWith("${t.base}/payments/${second.id}", t.owner.token).status)
            client.deleteWith("${t.base}/payments/${second.id}", t.owner.token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")
            client.deleteWith("${t.base}/payments/nope", t.owner.token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")
            assertEquals(emptyList(), client.getWith("${t.base}/payments", t.owner.token).ok<List<PaymentDto>>())
        }
    }

    @Test
    fun `an empty trip has an empty plan and summary, a payments-only trip never says saves -1`() = withServer(dir) { _, client ->
        val t = client.sharedTrip(baseCurrency = Currency.EUR)
        assertEquals(
            SettlementDto(Currency.EUR, SettlementStrategy.OPTIMAL, emptyList(), 0, 0),
            client.getWith("${t.base}/settlement", t.owner.token).ok(),
        )
        assertEquals(SummaryDto(Currency.EUR, 0, emptyList()), client.getWith("${t.base}/summary", t.owner.token).ok())

        client.addPayment(t.owner.token, t.trip.id, t.ownerPid, t.secondPid, 2_000)
        val plan: SettlementDto = client.getWith("${t.base}/settlement", t.owner.token).ok()
        assertEquals(1, plan.transfers.size)
        assertEquals(0, plan.naiveCount)
        assertEquals(0, plan.savedCount)
    }
}
