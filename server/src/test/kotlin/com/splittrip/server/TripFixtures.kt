package com.splittrip.server

import com.splittrip.core.Category
import com.splittrip.core.Currency
import com.splittrip.core.SplitMode
import com.splittrip.core.api.AuthResponse
import com.splittrip.core.api.CreateTripRequest
import com.splittrip.core.api.ExpenseDto
import com.splittrip.core.api.ExpenseRequest
import com.splittrip.core.api.JoinTripRequest
import com.splittrip.core.api.PaymentDto
import com.splittrip.core.api.PaymentRequest
import com.splittrip.core.api.SplitInputDto
import com.splittrip.core.api.TripDetailDto
import io.ktor.client.HttpClient
import io.ktor.http.HttpStatusCode

/** A trip with three accounts: the owner (first participant) and two members who claimed their participant. */
class SharedTrip(val trip: TripDetailDto, val owner: AuthResponse, val second: AuthResponse, val third: AuthResponse) {
    val ownerPid get() = trip.participants[0].id
    val secondPid get() = trip.participants[1].id
    val thirdPid get() = trip.participants[2].id
    val allPids get() = listOf(ownerPid, secondPid, thirdPid)
    val base get() = "/api/v1/trips/${trip.id}"
}

suspend fun HttpClient.sharedTrip(
    names: Triple<String, String, String> = Triple("Alice", "Bob", "Chloe"),
    baseCurrency: Currency = Currency.KRW,
    tag: String = "t",
): SharedTrip {
    val owner = register("${names.first.lowercase()}-$tag@example.com", name = names.first)
    val second = register("${names.second.lowercase()}-$tag@example.com", name = names.second)
    val third = register("${names.third.lowercase()}-$tag@example.com", name = names.third)
    val created: TripDetailDto = postJson(
        "/api/v1/trips",
        CreateTripRequest("Trip $tag", baseCurrency, participantNames = listOf(names.second, names.third)),
        owner.token,
    ).ok(HttpStatusCode.Created)
    postJson("/api/v1/trips/join", JoinTripRequest(created.inviteCode, created.participants[1].id), second.token).ok<TripDetailDto>()
    val trip: TripDetailDto = postJson("/api/v1/trips/join", JoinTripRequest(created.inviteCode, created.participants[2].id), third.token).ok()
    return SharedTrip(trip, owner, second, third)
}

fun equalExpense(
    title: String,
    amountMinor: Long,
    paidBy: String,
    sharedBy: List<String>,
    currency: Currency = Currency.KRW,
    spentOn: String = "2026-12-04",
    category: Category = Category.FOOD,
) = ExpenseRequest(
    title = title,
    category = category,
    amountMinor = amountMinor,
    currency = currency,
    paidByParticipantId = paidBy,
    mode = SplitMode.EQUAL,
    splits = sharedBy.map { SplitInputDto(it) },
    spentOn = spentOn,
)

suspend fun HttpClient.addExpense(token: String, tripId: String, request: ExpenseRequest): ExpenseDto =
    postJson("/api/v1/trips/$tripId/expenses", request, token).ok(HttpStatusCode.Created)

suspend fun HttpClient.addPayment(token: String, tripId: String, from: String, to: String, amountMinor: Long): PaymentDto =
    postJson("/api/v1/trips/$tripId/payments", PaymentRequest(from, to, amountMinor), token).ok(HttpStatusCode.Created)
