package com.splittrip.server

import com.splittrip.core.Currency
import com.splittrip.core.api.ExpenseDto
import com.splittrip.core.api.JoinPreviewRequest
import com.splittrip.core.api.JoinTripRequest
import com.splittrip.core.api.ParticipantRequest
import com.splittrip.core.api.PaymentRequest
import com.splittrip.core.api.UpdateTripRequest
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * SPEC 7: every route re-checks membership. An outsider gets 404 on every route of a trip (existence does not leak),
 * a request without a token gets 401, and ids from another trip never reach across.
 */
class AuthorizationMatrixTest {
    @TempDir
    lateinit var dir: Path

    private data class Call(val method: HttpMethod, val path: String, val body: Any? = null)

    private suspend fun HttpClient.send(call: Call, token: String?): HttpResponse = request(call.path) {
        method = call.method
        token?.let { bearerAuth(it) }
        if (call.body != null) {
            contentType(ContentType.Application.Json)
            setBody(call.body)
        }
    }

    private fun everyTripRoute(t: SharedTrip, expense: ExpenseDto, paymentId: String): List<Call> {
        val base = t.base
        val anExpense = equalExpense("X", 1_000, t.ownerPid, t.allPids)
        return listOf(
            Call(HttpMethod.Get, base),
            Call(HttpMethod.Patch, base, UpdateTripRequest(name = "Hacked")),
            Call(HttpMethod.Delete, base),
            Call(HttpMethod.Post, "$base/invite-code"),
            Call(HttpMethod.Post, "$base/participants", ParticipantRequest("Eve")),
            Call(HttpMethod.Patch, "$base/participants/${t.secondPid}", ParticipantRequest("Eve")),
            Call(HttpMethod.Delete, "$base/participants/${t.thirdPid}"),
            Call(HttpMethod.Get, "$base/expenses"),
            Call(HttpMethod.Post, "$base/expenses", anExpense),
            Call(HttpMethod.Get, "$base/expenses/${expense.id}"),
            Call(HttpMethod.Put, "$base/expenses/${expense.id}", anExpense),
            Call(HttpMethod.Delete, "$base/expenses/${expense.id}"),
            Call(HttpMethod.Get, "$base/balances"),
            Call(HttpMethod.Get, "$base/settlement"),
            Call(HttpMethod.Get, "$base/summary"),
            Call(HttpMethod.Get, "$base/export.csv"),
            Call(HttpMethod.Get, "$base/payments"),
            Call(HttpMethod.Post, "$base/payments", PaymentRequest(t.ownerPid, t.secondPid, 1_000)),
            Call(HttpMethod.Delete, "$base/payments/$paymentId"),
        )
    }

    @Test
    fun `outsiders get 404 and anonymous callers 401 on every trip route`() = withServer(dir) { _, client ->
        val t = client.sharedTrip(tag = "victim")
        val expense = client.addExpense(t.owner.token, t.trip.id, equalExpense("Dinner", 9_000, t.ownerPid, t.allPids))
        val payment = client.addPayment(t.owner.token, t.trip.id, t.secondPid, t.ownerPid, 1_000)
        val outsider = client.register("eve@example.com", name = "Eve")
        val forged = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ4In0.c2lnbmF0dXJl"

        for (call in everyTripRoute(t, expense, payment.id)) {
            client.send(call, outsider.token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")
            client.send(call, null).assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
            client.send(call, forged).assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
        }
        for (path in listOf("/api/v1/trips", "/api/v1/rates?base=KRW")) {
            client.send(Call(HttpMethod.Get, path), null).assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
        }
        val code = t.trip.inviteCode
        for (call in listOf(
            Call(HttpMethod.Post, "/api/v1/trips/join", JoinTripRequest(code)),
            Call(HttpMethod.Post, "/api/v1/trips/join/preview", JoinPreviewRequest(code)),
        )) {
            client.send(call, null).assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
            client.send(call, forged).assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
        }

        // Nothing changed for the members.
        assertEquals(listOf(expense), client.getWith("${t.base}/expenses", t.owner.token).ok<List<ExpenseDto>>())
        assertEquals("Trip victim", client.getWith(t.base, t.owner.token).ok<com.splittrip.core.api.TripDetailDto>().name)
    }

    @Test
    fun `a member of two trips cannot reach one trip's items through the other`() = withServer(dir) { _, client ->
        val mine = client.sharedTrip(tag = "mine")
        val theirs = client.sharedTrip(tag = "theirs", baseCurrency = Currency.EUR)
        val theirExpense = client.addExpense(theirs.owner.token, theirs.trip.id, equalExpense("Hotel", 9_000, theirs.ownerPid, theirs.allPids, Currency.EUR))
        val theirPayment = client.addPayment(theirs.owner.token, theirs.trip.id, theirs.ownerPid, theirs.secondPid, 100)
        val token = mine.owner.token

        // Their item ids under my trip's path: not found.
        client.getWith("${mine.base}/expenses/${theirExpense.id}", token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")
        client.deleteWith("${mine.base}/expenses/${theirExpense.id}", token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")
        client.sendJson(HttpMethod.Put, "${mine.base}/expenses/${theirExpense.id}", equalExpense("X", 1, mine.ownerPid, mine.allPids), token)
            .assertError(HttpStatusCode.NotFound, "NOT_FOUND")
        client.deleteWith("${mine.base}/payments/${theirPayment.id}", token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")
        client.sendJson(HttpMethod.Patch, "${mine.base}/participants/${theirs.secondPid}", ParticipantRequest("Eve"), token)
            .assertError(HttpStatusCode.NotFound, "NOT_FOUND")
        client.deleteWith("${mine.base}/participants/${theirs.thirdPid}", token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")
        // Their people in my expenses and payments: validation errors.
        client.postJson("${mine.base}/payments", PaymentRequest(mine.ownerPid, theirs.ownerPid, 100), token)
            .assertError(HttpStatusCode.BadRequest, "VALIDATION")

        assertEquals(theirExpense, client.getWith("${theirs.base}/expenses/${theirExpense.id}", theirs.owner.token).ok())
    }

    @Test
    fun `owner-only and creator-or-owner rules`() = withServer(dir) { _, client ->
        val t = client.sharedTrip()
        val ownerExpense = client.addExpense(t.owner.token, t.trip.id, equalExpense("Gas", 3_000, t.ownerPid, t.allPids))
        val ownerPayment = client.addPayment(t.owner.token, t.trip.id, t.ownerPid, t.secondPid, 500)
        val member = t.second.token

        // Owner-only routes: 403 for a member.
        client.sendJson(HttpMethod.Patch, t.base, UpdateTripRequest(name = "Mine"), member).assertError(HttpStatusCode.Forbidden, "FORBIDDEN")
        client.deleteWith(t.base, member).assertError(HttpStatusCode.Forbidden, "FORBIDDEN")
        client.send(Call(HttpMethod.Post, "${t.base}/invite-code"), member).assertError(HttpStatusCode.Forbidden, "FORBIDDEN")
        client.deleteWith("${t.base}/participants/${t.thirdPid}", member).assertError(HttpStatusCode.Forbidden, "FORBIDDEN")
        // Items created by the owner: a member cannot change them.
        client.sendJson(HttpMethod.Put, "${t.base}/expenses/${ownerExpense.id}", equalExpense("Mine", 1, t.secondPid, t.allPids), member)
            .assertError(HttpStatusCode.Forbidden, "FORBIDDEN")
        client.deleteWith("${t.base}/expenses/${ownerExpense.id}", member).assertError(HttpStatusCode.Forbidden, "FORBIDDEN")
        client.deleteWith("${t.base}/payments/${ownerPayment.id}", member).assertError(HttpStatusCode.Forbidden, "FORBIDDEN")
        // Everything members may do.
        client.getWith(t.base, member).ok<com.splittrip.core.api.TripDetailDto>()
        client.postJson("${t.base}/participants", ParticipantRequest("Dan"), member).ok<com.splittrip.core.api.ParticipantDto>(HttpStatusCode.Created)
        client.addExpense(member, t.trip.id, equalExpense("Tea", 2_000, t.secondPid, t.allPids))
        client.addPayment(member, t.trip.id, t.secondPid, t.ownerPid, 100)
    }
}
