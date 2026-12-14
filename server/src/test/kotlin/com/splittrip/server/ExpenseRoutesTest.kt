package com.splittrip.server

import com.splittrip.core.Category
import com.splittrip.core.Currency
import com.splittrip.core.RateSource
import com.splittrip.core.SplitMode
import com.splittrip.core.api.ExpenseDto
import com.splittrip.core.api.ExpenseSplitDto
import com.splittrip.core.api.SplitInputDto
import com.splittrip.core.api.UpdateTripRequest
import com.splittrip.server.db.ExpenseSplitsTable
import com.splittrip.server.db.ExpensesTable
import com.splittrip.server.db.ParticipantsTable
import com.splittrip.server.db.PaymentsTable
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.junit.jupiter.api.io.TempDir
import java.math.BigDecimal
import java.nio.file.Path
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals

/** Expenses: the four split modes, conversion and rate snapshot, validation, and who may change what. */
class ExpenseRoutesTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `equal split in the base currency has rate 1 and no conversion`() = withServer(dir) { _, client ->
        val t = client.sharedTrip()
        val expense = client.addExpense(t.owner.token, t.trip.id, equalExpense(" Taxi ", 10_000, t.ownerPid, t.allPids).copy(note = "  "))
        assertEquals("Taxi", expense.title)
        assertEquals(null, expense.note)
        assertEquals("1", expense.rate)
        assertEquals(RateSource.NONE, expense.rateSource)
        assertEquals(10_000, expense.baseAmountMinor)
        assertEquals(t.owner.user.id, expense.createdByUserId)
        // 10 000 / 3: one extra won to the smallest participant id (SPEC 4.2).
        val shares = t.allPids.sorted().zip(listOf(3_334L, 3_333L, 3_333L)).map { (id, s) -> ExpenseSplitDto(id, null, s, s) }
        assertEquals(shares, expense.splits)
        assertEquals(expense, client.getWith("${t.base}/expenses/${expense.id}", t.third.token).ok())
    }

    @Test
    fun `foreign currency is converted with the snapshotted live rate, a manual rate wins`() = withServer(dir) { _, client ->
        val t = client.sharedTrip()
        val usd = client.addExpense(t.owner.token, t.trip.id, equalExpense("Museum", 1_234, t.ownerPid, t.allPids, Currency.USD))
        assertEquals("1500", usd.rate)
        assertEquals(RateSource.LIVE, usd.rateSource)
        assertEquals(18_510, usd.baseAmountMinor) // 12.34 USD × 1500
        assertEquals(listOf(412L, 411L, 411L), usd.splits.map { it.shareMinor })
        assertEquals(18_510, usd.splits.sumOf { it.baseShareMinor })

        val manual = client.addExpense(
            t.owner.token, t.trip.id,
            equalExpense("Museum", 1_234, t.ownerPid, t.allPids, Currency.USD).copy(rateOverride = "1480.50"),
        )
        assertEquals("1480.5", manual.rate)
        assertEquals(RateSource.MANUAL, manual.rateSource)
        assertEquals(18_269, manual.baseAmountMinor) // 12.34 × 1480.5 = 18 269.37 → HALF_UP
    }

    @Test
    fun `exact, percent and shares modes keep the per-person values`() = withServer(dir) { _, client ->
        val t = client.sharedTrip(baseCurrency = Currency.EUR)
        val (a, b, c) = t.allPids
        fun request(mode: SplitMode, values: List<Long>) = equalExpense("Dinner", 10_001, a, t.allPids, Currency.EUR)
            .copy(mode = mode, splits = t.allPids.zip(values).map { (id, v) -> SplitInputDto(id, v) })

        val exact = client.addExpense(t.owner.token, t.trip.id, request(SplitMode.EXACT, listOf(5_000, 3_001, 2_000)))
        assertEquals(mapOf(a to 5_000L, b to 3_001L, c to 2_000L), exact.splits.associate { it.participantId to it.shareMinor })
        assertEquals(mapOf(a to 5_000L, b to 3_001L, c to 2_000L), exact.splits.associate { it.participantId to it.value })

        // 10 001 × ½ leaves the largest remainder: the leftover cent goes to the 50 % person.
        val percent = client.addExpense(t.owner.token, t.trip.id, request(SplitMode.PERCENT, listOf(5_000, 2_500, 2_500)))
        assertEquals(mapOf(a to 5_001L, b to 2_500L, c to 2_500L), percent.splits.associate { it.participantId to it.shareMinor })
        assertEquals(mapOf(a to 5_000L, b to 2_500L, c to 2_500L), percent.splits.associate { it.participantId to it.value })

        val shares = client.addExpense(t.owner.token, t.trip.id, request(SplitMode.SHARES, listOf(2, 1, 1)))
        assertEquals(mapOf(a to 5_001L, b to 2_500L, c to 2_500L), shares.splits.associate { it.participantId to it.shareMinor })
        assertEquals(SplitMode.SHARES, shares.mode)
    }

    @Test
    fun `invalid expenses are rejected with the field at fault`() = withServer(dir) { _, client ->
        val t = client.sharedTrip()
        val outsider = client.sharedTrip(tag = "other")
        val ok = equalExpense("Lunch", 9_000, t.ownerPid, t.allPids)
        suspend fun rejects(request: com.splittrip.core.api.ExpenseRequest, vararg fields: String) {
            val error = client.postJson("${t.base}/expenses", request, t.owner.token).assertError(HttpStatusCode.BadRequest, "VALIDATION")
            assertEquals(fields.toSet(), error.error.fields!!.keys, "for $request")
        }

        rejects(ok.copy(title = " "), "title")
        rejects(ok.copy(title = "x".repeat(121)), "title")
        rejects(ok.copy(note = "x".repeat(501)), "note")
        rejects(ok.copy(spentOn = "2026-02-30"), "spentOn")
        rejects(ok.copy(amountMinor = 0), "amountMinor")
        rejects(ok.copy(amountMinor = 1_000_000_000_001), "amountMinor")
        rejects(ok.copy(splits = emptyList()), "splits")
        rejects(ok.copy(splits = ok.splits + ok.splits.first()), "splits")
        rejects(ok.copy(splits = ok.splits.map { it.copy(value = 1) }), "splits")
        rejects(ok.copy(mode = SplitMode.EXACT, splits = ok.splits.map { it.copy(value = 2_000) }), "splits")
        rejects(ok.copy(mode = SplitMode.PERCENT, splits = ok.splits.map { it.copy(value = 3_000) }), "splits")
        rejects(ok.copy(mode = SplitMode.SHARES, splits = ok.splits.map { it.copy(value = 0) }), "splits")
        rejects(ok.copy(mode = SplitMode.SHARES), "splits")
        rejects(ok.copy(rateOverride = "abc"), "rateOverride")
        rejects(ok.copy(rateOverride = "2"), "rateOverride") // base currency: the rate must be 1
        rejects(ok.copy(currency = Currency.USD, rateOverride = "1.123456789"), "rateOverride")
        rejects(ok.copy(currency = Currency.USD, rateOverride = "0"), "rateOverride")
        rejects(ok.copy(paidByParticipantId = "x"), "paidByParticipantId")
        // Valid ids that belong to another trip.
        rejects(ok.copy(paidByParticipantId = outsider.ownerPid), "paidByParticipantId")
        rejects(ok.copy(splits = listOf(SplitInputDto(outsider.secondPid))), "splits")
        client.postJson("${t.base}/expenses", mapOf("title" to "x"), t.owner.token).assertError(HttpStatusCode.BadRequest, "VALIDATION")
    }

    @Test
    fun `PUT replaces the expense and keeps the rate unless currency, date or override change`() {
        val clock = MutableClock()
        val rates = FakeRateSource()
        withServer(dir, clock, rates) { _, client ->
            val t = client.sharedTrip()
            val created = client.addExpense(t.second.token, t.trip.id, equalExpense("Ramen", 2_000, t.secondPid, t.allPids, Currency.USD))
            assertEquals("1500", created.rate)

            // Rates move; the stored expense does not (SPEC 4.4: never recomputed).
            rates.table = TEST_RATES.copy(perUsd = TEST_RATES.perUsd + (Currency.KRW to BigDecimal("1600")))
            clock.instant = clock.instant.plus(Duration.ofHours(7))
            assertEquals(created, client.getWith("${t.base}/expenses/${created.id}", t.second.token).ok())

            val path = "${t.base}/expenses/${created.id}"
            val sameDate = equalExpense("Ramen and gyoza", 3_000, t.secondPid, listOf(t.secondPid, t.thirdPid), Currency.USD)
            val edited: ExpenseDto = client.sendJson(HttpMethod.Put, path, sameDate, t.second.token).ok()
            assertEquals("1500", edited.rate)
            assertEquals(45_000, edited.baseAmountMinor)
            assertEquals(listOf(t.secondPid, t.thirdPid).sorted(), edited.splits.map { it.participantId })
            assertEquals(created.createdAt, edited.createdAt)

            val newDate: ExpenseDto = client.sendJson(HttpMethod.Put, path, sameDate.copy(spentOn = "2026-12-05"), t.second.token).ok()
            assertEquals("1600", newDate.rate)
            assertEquals(48_000, newDate.baseAmountMinor)

            val manual: ExpenseDto = client.sendJson(HttpMethod.Put, path, sameDate.copy(spentOn = "2026-12-05", rateOverride = "1555"), t.second.token).ok()
            assertEquals("1555" to RateSource.MANUAL, manual.rate to manual.rateSource)
            val kept: ExpenseDto = client.sendJson(HttpMethod.Put, path, sameDate.copy(spentOn = "2026-12-05", title = "Gyoza"), t.second.token).ok()
            assertEquals("1555" to RateSource.MANUAL, kept.rate to kept.rateSource)

            val toBase: ExpenseDto = client.sendJson(HttpMethod.Put, path, sameDate.copy(currency = Currency.KRW, spentOn = "2026-12-05"), t.second.token).ok()
            assertEquals("1" to RateSource.NONE, toBase.rate to toBase.rateSource)
        }
    }

    @Test
    fun `a repeated create returns the first expense instead of a duplicate`() = withServer(dir) { _, client ->
        val t = client.sharedTrip()
        val other = client.sharedTrip(tag = "other")
        val requestId = "0b6a3c1e-1d2f-4a5b-8c9d-0e1f2a3b4c5d"
        val request = equalExpense("Taxi", 30_000, t.ownerPid, t.allPids).copy(clientRequestId = requestId)

        val first = client.addExpense(t.owner.token, t.trip.id, request)
        assertEquals(requestId, first.id)
        // The answer was lost and the phone sends the same request again: same expense, nothing added.
        val again = client.addExpense(t.owner.token, t.trip.id, request.copy(title = "Taxi (retry)"))
        assertEquals(first, again)
        assertEquals(listOf(first), client.getWith("${t.base}/expenses", t.owner.token).ok<List<ExpenseDto>>())

        // The id belongs to someone else's request: refused, never revealed.
        client.postJson("${t.base}/expenses", request, t.second.token).assertError(HttpStatusCode.Conflict, "REQUEST_ID_TAKEN")
        client.postJson("${other.base}/expenses", equalExpense("X", 1_000, other.ownerPid, other.allPids).copy(clientRequestId = requestId), other.owner.token)
            .assertError(HttpStatusCode.Conflict, "REQUEST_ID_TAKEN")
        client.postJson("${t.base}/expenses", request.copy(clientRequestId = "not-a-uuid"), t.owner.token)
            .assertError(HttpStatusCode.BadRequest, "VALIDATION")
    }

    @Test
    fun `an edit from a stale copy is refused instead of overwriting a newer save`() {
        val clock = MutableClock()
        withServer(dir, clock) { _, client ->
            val t = client.sharedTrip()
            val created = client.addExpense(t.owner.token, t.trip.id, equalExpense("Taxi", 30_000, t.ownerPid, t.allPids))
            val path = "${t.base}/expenses/${created.id}"
            val base = equalExpense("Taxi", 30_000, t.ownerPid, t.allPids)

            // Both people opened version 1. The first save goes through.
            clock.instant = clock.instant.plusSeconds(5)
            val first: ExpenseDto = client.sendJson(HttpMethod.Put, path, base.copy(title = "Taxi to the airport", expectedUpdatedAt = created.updatedAt), t.owner.token).ok()

            // The second save still says version 1: refused, and the first change is kept.
            clock.instant = clock.instant.plusSeconds(5)
            client.sendJson(HttpMethod.Put, path, base.copy(amountMinor = 33_000, expectedUpdatedAt = created.updatedAt), t.owner.token)
                .assertError(HttpStatusCode.Conflict, "EXPENSE_STALE")
            assertEquals(first, client.getWith(path, t.owner.token).ok())

            // With the fresh version it works; without the field (older clients) the last write still wins.
            val second: ExpenseDto = client.sendJson(HttpMethod.Put, path, base.copy(amountMinor = 33_000, expectedUpdatedAt = first.updatedAt), t.owner.token).ok()
            assertEquals(33_000, second.amountMinor)
            clock.instant = clock.instant.plusSeconds(5)
            val legacy: ExpenseDto = client.sendJson(HttpMethod.Put, path, base, t.owner.token).ok()
            assertEquals(30_000, legacy.amountMinor)
        }
    }

    @Test
    fun `creator or owner may edit and delete, other members may not`() = withServer(dir) { _, client ->
        val t = client.sharedTrip()
        val byBob = client.addExpense(t.second.token, t.trip.id, equalExpense("Coffee", 6_000, t.secondPid, t.allPids))
        val path = "${t.base}/expenses/${byBob.id}"
        val change = equalExpense("Coffee x2", 12_000, t.secondPid, t.allPids)

        client.sendJson(HttpMethod.Put, path, change, t.third.token).assertError(HttpStatusCode.Forbidden, "FORBIDDEN")
        client.deleteWith(path, t.third.token).assertError(HttpStatusCode.Forbidden, "FORBIDDEN")
        client.sendJson(HttpMethod.Put, path, change, t.owner.token).ok<ExpenseDto>()
        client.sendJson(HttpMethod.Put, path, change.copy(title = "Back"), t.second.token).ok<ExpenseDto>()
        assertEquals(HttpStatusCode.NoContent, client.deleteWith(path, t.second.token).status)
        client.getWith(path, t.second.token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")
        client.sendJson(HttpMethod.Put, path, change, t.owner.token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")

        val byAlice = client.addExpense(t.owner.token, t.trip.id, equalExpense("Snacks", 3_000, t.ownerPid, t.allPids))
        assertEquals(HttpStatusCode.NoContent, client.deleteWith("${t.base}/expenses/${byAlice.id}", t.owner.token).status)
    }

    @Test
    fun `list is newest first, expenses lock the base currency and the people they use`() = withServer(dir) { _, client ->
        val t = client.sharedTrip()
        val older = client.addExpense(t.owner.token, t.trip.id, equalExpense("Day 1", 1_000, t.ownerPid, listOf(t.ownerPid, t.secondPid), spentOn = "2026-12-04"))
        val newer = client.addExpense(t.owner.token, t.trip.id, equalExpense("Day 2", 1_000, t.ownerPid, listOf(t.ownerPid, t.secondPid), spentOn = "2026-12-05"))
        val list: List<ExpenseDto> = client.getWith("${t.base}/expenses", t.third.token).ok()
        assertEquals(listOf(newer.id, older.id), list.map { it.id })
        assertEquals(listOf(newer, older), list)

        client.sendJson(HttpMethod.Patch, t.base, UpdateTripRequest(baseCurrency = Currency.EUR), t.owner.token)
            .assertError(HttpStatusCode.Conflict, "BASE_CURRENCY_LOCKED")
        client.deleteWith("${t.base}/participants/${t.secondPid}", t.owner.token).assertError(HttpStatusCode.Conflict, "PARTICIPANT_IN_USE")
        // Chloe takes part in nothing: the owner can remove her (she then loses access to the trip).
        assertEquals(HttpStatusCode.NoContent, client.deleteWith("${t.base}/participants/${t.thirdPid}", t.owner.token).status)
        client.getWith(t.base, t.third.token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")
    }

    @Test
    fun `categories are validated as enum values`() = withServer(dir) { _, client ->
        val t = client.sharedTrip()
        val ok = client.addExpense(t.owner.token, t.trip.id, equalExpense("Bus", 1_500, t.ownerPid, t.allPids, category = Category.TRANSPORT))
        assertEquals(Category.TRANSPORT, ok.category)
        fun body(category: String) = buildJsonObject {
            put("title", "Bus")
            put("category", category)
            put("amountMinor", 1_500)
            put("currency", "KRW")
            put("paidByParticipantId", t.ownerPid)
            put("mode", "EQUAL")
            putJsonArray("splits") { t.allPids.forEach { pid -> addJsonObject { put("participantId", pid) } } }
            put("spentOn", "2026-12-04")
        }
        // The same complete body is accepted with a known category, so only the category can cause the 400.
        client.postJson("${t.base}/expenses", body("FOOD"), t.owner.token).ok<ExpenseDto>(HttpStatusCode.Created)
        val error = client.postJson("${t.base}/expenses", body("PLANE"), t.owner.token).assertError(HttpStatusCode.BadRequest, "VALIDATION")
        assertEquals(null, error.error.fields)
    }

    @Test
    fun `a custom category refines OTHER and is kept, edited and validated`() = withServer(dir) { _, client ->
        val t = client.sharedTrip()
        val coffee = equalExpense("Latte", 5_500, t.ownerPid, t.allPids, category = Category.OTHER).copy(customCategory = "  Coffee ")
        val created = client.addExpense(t.owner.token, t.trip.id, coffee)
        assertEquals(Category.OTHER, created.category)
        assertEquals("Coffee", created.customCategory)
        assertEquals("Coffee", client.getWith("${t.base}/expenses/${created.id}", t.third.token).ok<ExpenseDto>().customCategory)
        // Without one, the field stays absent (older apps keep working).
        assertEquals(null, client.addExpense(t.owner.token, t.trip.id, equalExpense("Bus", 1_500, t.ownerPid, t.allPids)).customCategory)

        val renamed = client.sendJson(HttpMethod.Put, "${t.base}/expenses/${created.id}", coffee.copy(customCategory = "Cafés"), t.owner.token).ok<ExpenseDto>()
        assertEquals("Cafés", renamed.customCategory)
        val cleared = client.sendJson(HttpMethod.Put, "${t.base}/expenses/${created.id}", coffee.copy(category = Category.FOOD, customCategory = null), t.owner.token)
            .ok<ExpenseDto>()
        assertEquals(Category.FOOD, cleared.category)
        assertEquals(null, cleared.customCategory)

        suspend fun rejects(request: com.splittrip.core.api.ExpenseRequest) {
            val error = client.postJson("${t.base}/expenses", request, t.owner.token).assertError(HttpStatusCode.BadRequest, "VALIDATION")
            assertEquals(setOf("customCategory"), error.error.fields!!.keys, "for $request")
        }
        rejects(coffee.copy(customCategory = " "))
        rejects(coffee.copy(customCategory = "x".repeat(31)))
        rejects(coffee.copy(customCategory = "Tab\tname"))
        rejects(coffee.copy(category = Category.FOOD))
    }

    @Test
    fun `converted shares distribute the leftover base units by largest remainder`() = withServer(dir) { _, client ->
        val t = client.sharedTrip(baseCurrency = Currency.EUR)
        // 1 000 JPY at 0.00533333 EUR = 5.33 EUR. JPY shares 334/333/333 (extra yen to the smallest id); base 533 cents:
        // 178.022 / 177.489 / 177.489 → floors 178/177/177, one cent left → the larger remainder, tie → smaller id.
        val expense = client.addExpense(t.owner.token, t.trip.id, equalExpense("Onigiri", 1_000, t.ownerPid, t.allPids, Currency.JPY))
        assertEquals("0.00533333" to 533L, expense.rate to expense.baseAmountMinor)
        val ids = t.allPids.sorted()
        assertEquals(
            listOf(ExpenseSplitDto(ids[0], null, 334, 178), ExpenseSplitDto(ids[1], null, 333, 178), ExpenseSplitDto(ids[2], null, 333, 177)),
            expense.splits,
        )
    }

    @Test
    fun `notes keep line breaks, including CRLF, but no other control characters`() = withServer(dir) { _, client ->
        val t = client.sharedTrip()
        val ok = equalExpense("Lunch", 9_000, t.ownerPid, t.allPids)
        assertEquals("a\r\nb\tc", client.addExpense(t.owner.token, t.trip.id, ok.copy(note = "a\r\nb\tc")).note)
        val error = client.postJson("${t.base}/expenses", ok.copy(note = "a\u0000b"), t.owner.token).assertError(HttpStatusCode.BadRequest, "VALIDATION")
        assertEquals("Notes cannot contain control characters", error.error.fields!!["note"])
    }

    @Test
    fun `deleting a trip removes its expenses, splits and payments`() = withServer(dir) { ctx, client ->
        val t = client.sharedTrip()
        client.addExpense(t.owner.token, t.trip.id, equalExpense("Dinner", 9_000, t.ownerPid, t.allPids))
        client.addPayment(t.owner.token, t.trip.id, t.secondPid, t.ownerPid, 3_000)
        assertEquals(HttpStatusCode.NoContent, client.deleteWith(t.base, t.owner.token).status)
        transaction(ctx.db) {
            assertEquals(0, ExpensesTable.selectAll().count())
            assertEquals(0, ExpenseSplitsTable.selectAll().count())
            assertEquals(0, PaymentsTable.selectAll().count())
            assertEquals(0, ParticipantsTable.selectAll().count())
        }
    }
}
