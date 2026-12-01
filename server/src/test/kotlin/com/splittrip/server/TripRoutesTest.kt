package com.splittrip.server

import com.splittrip.core.Currency
import com.splittrip.core.api.CreateTripRequest
import com.splittrip.core.api.JoinPreviewDto
import com.splittrip.core.api.JoinPreviewRequest
import com.splittrip.core.api.JoinTripRequest
import com.splittrip.core.api.ParticipantDto
import com.splittrip.core.api.ParticipantRequest
import com.splittrip.core.api.TripDetailDto
import com.splittrip.core.api.TripSummaryDto
import com.splittrip.core.api.UpdateTripRequest
import com.splittrip.server.trips.TripService
import io.ktor.client.HttpClient
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Trips, participants, invite codes and join/claim (SPEC 5–6). */
class TripRoutesTest {
    @TempDir
    lateinit var dir: Path

    private suspend fun HttpClient.createTrip(token: String, request: CreateTripRequest): TripDetailDto =
        postJson("/api/v1/trips", request, token).ok(HttpStatusCode.Created)

    private val jeju = CreateTripRequest("Jeju weekend", Currency.KRW, "2026-12-04", "2026-12-06", listOf("Noah", "리쥔이"))

    @Test
    fun `create makes the caller owner and first linked participant, then detail and list show the trip`() = withServer(dir) { _, client ->
        val erwan = client.register("erwan@example.com", name = "Erwan")
        val trip = client.createTrip(erwan.token, jeju)

        assertEquals("Jeju weekend", trip.name)
        assertEquals(Currency.KRW, trip.baseCurrency)
        assertEquals("2026-12-04", trip.startDate)
        assertEquals(erwan.user.id, trip.ownerUserId)
        assertTrue(TripService.isInviteCode(trip.inviteCode), trip.inviteCode)
        assertEquals(listOf("Erwan", "Noah", "리쥔이"), trip.participants.map { it.name })
        assertEquals(listOf(erwan.user.id, null, null), trip.participants.map { it.userId })

        assertEquals(trip, client.getWith("/api/v1/trips/${trip.id}", erwan.token).ok())
        val list: List<TripSummaryDto> = client.getWith("/api/v1/trips", erwan.token).ok()
        assertEquals(
            listOf(TripSummaryDto(trip.id, "Jeju weekend", Currency.KRW, "2026-12-04", "2026-12-06", 3, 0, 0, false)),
            list,
        )
    }

    @Test
    fun `trip list is newest first and only holds the caller's trips`() {
        val clock = MutableClock()
        withServer(dir, clock) { _, client ->
            val a = client.register("a@example.com", name = "A")
            val b = client.register("b@example.com", name = "B")
            val first = client.createTrip(a.token, CreateTripRequest("First", Currency.EUR))
            clock.instant = clock.instant.plusSeconds(60)
            val second = client.createTrip(a.token, CreateTripRequest("Second", Currency.USD))
            client.createTrip(b.token, CreateTripRequest("Other", Currency.JPY))

            val list: List<TripSummaryDto> = client.getWith("/api/v1/trips", a.token).ok()
            assertEquals(listOf(second.id, first.id), list.map { it.id })
            assertEquals(emptyList(), client.getWith("/api/v1/trips", client.register("c@example.com").token).ok<List<TripSummaryDto>>())
        }
    }

    @Test
    fun `create validates every field`() = withServer(dir) { _, client ->
        val auth = client.register("erwan@example.com", name = "Erwan")
        val bad = client.postJson(
            "/api/v1/trips",
            CreateTripRequest(" ", Currency.KRW, "2026-13-01", "2026/12/01", listOf("Noah", "")),
            auth.token,
        ).assertError(HttpStatusCode.BadRequest, "VALIDATION")
        assertEquals(setOf("name", "startDate", "endDate", "participantNames"), bad.error.fields!!.keys)

        client.postJson("/api/v1/trips", CreateTripRequest("T", Currency.KRW, "2026-12-05", "2026-12-04"), auth.token)
            .assertError(HttpStatusCode.BadRequest, "VALIDATION").also { assertEquals(setOf("endDate"), it.error.fields!!.keys) }
        client.postJson("/api/v1/trips", CreateTripRequest("T", Currency.KRW, participantNames = listOf("noah", "Noah ")), auth.token)
            .assertError(HttpStatusCode.BadRequest, "VALIDATION").also { assertEquals(setOf("participantNames"), it.error.fields!!.keys) }
        client.postJson("/api/v1/trips", CreateTripRequest("T", Currency.KRW, participantNames = listOf("erwan")), auth.token)
            .assertError(HttpStatusCode.BadRequest, "VALIDATION")
        client.postJson("/api/v1/trips", CreateTripRequest("T", Currency.KRW, participantNames = (1..50).map { "P$it" }), auth.token)
            .assertError(HttpStatusCode.BadRequest, "VALIDATION")
        client.postJson("/api/v1/trips", mapOf("name" to "T", "baseCurrency" to "XYZ"), auth.token)
            .assertError(HttpStatusCode.BadRequest, "VALIDATION")
        client.postJson("/api/v1/trips", CreateTripRequest("T", Currency.KRW)).assertError(HttpStatusCode.Unauthorized, "UNAUTHORIZED")
    }

    @Test
    fun `owner edits the trip, members get 403, outsiders 404`() = withServer(dir) { _, client ->
        val owner = client.register("owner@example.com", name = "Owner")
        val member = client.register("member@example.com", name = "Member")
        val outsider = client.register("out@example.com", name = "Out")
        val trip = client.createTrip(owner.token, jeju)
        client.postJson("/api/v1/trips/join", JoinTripRequest(trip.inviteCode), member.token).ok<TripDetailDto>()
        val path = "/api/v1/trips/${trip.id}"

        val updated: TripDetailDto = client.sendJson(
            HttpMethod.Patch, path, UpdateTripRequest(name = "Jeju!", baseCurrency = Currency.USD, archived = true), owner.token,
        ).ok()
        assertEquals("Jeju!", updated.name)
        assertEquals(Currency.USD, updated.baseCurrency)
        assertTrue(updated.archived)
        assertEquals("2026-12-04", updated.startDate)

        val cleared: TripDetailDto = client.sendJson(HttpMethod.Patch, path, UpdateTripRequest(clearDates = true), owner.token).ok()
        assertNull(cleared.startDate)
        assertNull(cleared.endDate)
        val dated: TripDetailDto = client.sendJson(HttpMethod.Patch, path, UpdateTripRequest(endDate = "2027-01-02"), owner.token).ok()
        assertEquals("2027-01-02", dated.endDate)
        client.sendJson(HttpMethod.Patch, path, UpdateTripRequest(startDate = "2027-01-03"), owner.token)
            .assertError(HttpStatusCode.BadRequest, "VALIDATION")
        client.sendJson(HttpMethod.Patch, path, UpdateTripRequest(startDate = "2027-01-01", clearDates = true), owner.token)
            .assertError(HttpStatusCode.BadRequest, "VALIDATION")

        client.sendJson(HttpMethod.Patch, path, UpdateTripRequest(name = "Mine"), member.token).assertError(HttpStatusCode.Forbidden, "FORBIDDEN")
        client.sendJson(HttpMethod.Patch, path, UpdateTripRequest(name = "Mine"), outsider.token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")
        client.deleteWith(path, member.token).assertError(HttpStatusCode.Forbidden, "FORBIDDEN")
        client.deleteWith(path, outsider.token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")
        client.getWith(path, outsider.token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")
        client.getWith("/api/v1/trips/not-a-uuid", owner.token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")

        assertEquals(HttpStatusCode.NoContent, client.deleteWith(path, owner.token).status)
        client.getWith(path, owner.token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")
        client.getWith(path, member.token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")
    }

    @Test
    fun `join as a new person, claim an unlinked person, and the conflicts around it`() = withServer(dir) { _, client ->
        val erwan = client.register("erwan@example.com", name = "Erwan")
        val noah = client.register("noah@example.com", name = "Noah S.")
        val rijun = client.register("rijun@example.com", name = "Rijun")
        val mallory = client.register("mallory@example.com", name = "Mallory")
        val trip = client.createTrip(erwan.token, jeju)
        val noahPlaceholder = trip.participants.first { it.name == "Noah" }

        // Claim "Noah" (code typed in lower case with spaces).
        val claimed: TripDetailDto = client.postJson(
            "/api/v1/trips/join", JoinTripRequest(" ${trip.inviteCode.lowercase()} ", noahPlaceholder.id), noah.token,
        ).ok()
        assertEquals(noah.user.id, claimed.participants.first { it.id == noahPlaceholder.id }.userId)
        assertEquals(3, claimed.participants.size)

        // Joining again is idempotent; trying to claim someone else while already in is a conflict.
        assertEquals(claimed, client.postJson("/api/v1/trips/join", JoinTripRequest(trip.inviteCode), noah.token).ok())
        client.postJson("/api/v1/trips/join", JoinTripRequest(trip.inviteCode, trip.participants[2].id), noah.token)
            .assertError(HttpStatusCode.Conflict, "ALREADY_MEMBER")

        // Someone else cannot claim an already linked person; unknown ids are validation errors.
        client.postJson("/api/v1/trips/join", JoinTripRequest(trip.inviteCode, noahPlaceholder.id), rijun.token)
            .assertError(HttpStatusCode.Conflict, "PARTICIPANT_LINKED")
        client.postJson("/api/v1/trips/join", JoinTripRequest(trip.inviteCode, "nope"), rijun.token)
            .assertError(HttpStatusCode.BadRequest, "VALIDATION")
        client.postJson("/api/v1/trips/join", JoinTripRequest(trip.inviteCode, "00000000-0000-0000-0000-000000000000"), rijun.token)
            .assertError(HttpStatusCode.BadRequest, "VALIDATION")

        // Join as a new person: named after the account.
        val joined: TripDetailDto = client.postJson("/api/v1/trips/join", JoinTripRequest(trip.inviteCode), mallory.token).ok()
        assertEquals("Mallory", joined.participants.last().name)
        assertEquals(mallory.user.id, joined.participants.last().userId)

        // Wrong or malformed codes.
        client.postJson("/api/v1/trips/join", JoinTripRequest("ABCDEFGH"), rijun.token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")
        client.postJson("/api/v1/trips/join", JoinTripRequest("short"), rijun.token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")

        val list: List<TripSummaryDto> = client.getWith("/api/v1/trips", noah.token).ok()
        assertEquals(listOf(trip.id), list.map { it.id })
    }

    @Test
    fun `preview shows who can be claimed without joining or revealing account ids`() = withServer(dir) { _, client ->
        val erwan = client.register("erwan@example.com", name = "Erwan")
        val noah = client.register("noah@example.com", name = "Noah S.")
        val trip = client.createTrip(erwan.token, jeju)

        val preview: JoinPreviewDto =
            client.postJson("/api/v1/trips/join/preview", JoinPreviewRequest(" ${trip.inviteCode.lowercase()} "), noah.token).ok()
        assertEquals(trip.id, preview.tripId)
        assertEquals(trip.name, preview.name)
        assertEquals(Currency.KRW, preview.baseCurrency)
        assertEquals(trip.participants.map { it.id to (it.userId != null) }, preview.participants.map { it.id to it.linked })
        assertNull(preview.myParticipantId)
        // Previewing does not join.
        client.getWith("/api/v1/trips/${trip.id}", noah.token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")
        assertFalse(client.postJson("/api/v1/trips/join/preview", JoinPreviewRequest(trip.inviteCode), noah.token)
            .bodyAsText().contains(erwan.user.id))

        val ownerPreview: JoinPreviewDto =
            client.postJson("/api/v1/trips/join/preview", JoinPreviewRequest(trip.inviteCode), erwan.token).ok()
        assertEquals(trip.participants.first { it.userId == erwan.user.id }.id, ownerPreview.myParticipantId)

        client.postJson("/api/v1/trips/join/preview", JoinPreviewRequest("ABCDEFGH"), noah.token)
            .assertError(HttpStatusCode.NotFound, "NOT_FOUND")
    }

    @Test
    fun `previews and joins share one rate limit`() = withServer(dir) { _, client ->
        val guesser = client.register("guess@example.com")
        repeat(10) {
            client.postJson("/api/v1/trips/join/preview", JoinPreviewRequest("ABCDEFGH"), guesser.token)
                .assertError(HttpStatusCode.NotFound, "NOT_FOUND")
            client.postJson("/api/v1/trips/join", JoinTripRequest("ABCDEFGH"), guesser.token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")
        }
        client.postJson("/api/v1/trips/join/preview", JoinPreviewRequest("ABCDEFGH"), guesser.token)
            .assertError(HttpStatusCode.TooManyRequests, "RATE_LIMITED")
    }

    @Test
    fun `join attempts are rate limited per user`() = withServer(dir) { _, client ->
        val guesser = client.register("guess@example.com")
        repeat(20) {
            client.postJson("/api/v1/trips/join", JoinTripRequest("ABCDEFGH"), guesser.token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")
        }
        client.postJson("/api/v1/trips/join", JoinTripRequest("ABCDEFGH"), guesser.token)
            .assertError(HttpStatusCode.TooManyRequests, "RATE_LIMITED")
    }

    @Test
    fun `participants can be added and renamed by members, removed by the owner only`() = withServer(dir) { _, client ->
        val owner = client.register("owner@example.com", name = "Owner")
        val member = client.register("member@example.com", name = "Member")
        val trip = client.createTrip(owner.token, jeju)
        client.postJson("/api/v1/trips/join", JoinTripRequest(trip.inviteCode), member.token).ok<TripDetailDto>()
        val base = "/api/v1/trips/${trip.id}/participants"

        val added: ParticipantDto = client.postJson(base, ParticipantRequest(" Chloe "), member.token).ok(HttpStatusCode.Created)
        assertEquals(ParticipantDto(added.id, "Chloe", null), added)
        client.postJson(base, ParticipantRequest("chloe"), member.token).assertError(HttpStatusCode.Conflict, "NAME_TAKEN")
        client.postJson(base, ParticipantRequest(""), member.token).assertError(HttpStatusCode.BadRequest, "VALIDATION")

        val renamed: ParticipantDto = client.sendJson(HttpMethod.Patch, "$base/${added.id}", ParticipantRequest("Chloé"), member.token).ok()
        assertEquals("Chloé", renamed.name)
        // Renaming to the same name with another case is fine; to someone else's name is not.
        client.sendJson(HttpMethod.Patch, "$base/${added.id}", ParticipantRequest("CHLOÉ"), member.token).ok<ParticipantDto>()
        client.sendJson(HttpMethod.Patch, "$base/${added.id}", ParticipantRequest("noah"), member.token)
            .assertError(HttpStatusCode.Conflict, "NAME_TAKEN")
        client.sendJson(HttpMethod.Patch, "$base/bad-id", ParticipantRequest("X"), member.token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")

        client.deleteWith("$base/${added.id}", member.token).assertError(HttpStatusCode.Forbidden, "FORBIDDEN")
        val ownerParticipant = trip.participants.first()
        client.deleteWith("$base/${ownerParticipant.id}", owner.token).assertError(HttpStatusCode.Conflict, "PARTICIPANT_IS_OWNER")
        assertEquals(HttpStatusCode.NoContent, client.deleteWith("$base/${added.id}", owner.token).status)
        client.deleteWith("$base/${added.id}", owner.token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")

        val after: TripDetailDto = client.getWith("/api/v1/trips/${trip.id}", owner.token).ok()
        assertFalse(after.participants.any { it.id == added.id })
    }

    @Test
    fun `a removed member cannot rejoin with the old code, and the owner can rotate the code`() = withServer(dir) { _, client ->
        val owner = client.register("owner@example.com", name = "Owner")
        val mallory = client.register("mallory@example.com", name = "Mallory")
        val member = client.register("member@example.com", name = "Member")
        val trip = client.createTrip(owner.token, CreateTripRequest("T", Currency.KRW))
        val joined: TripDetailDto = client.postJson("/api/v1/trips/join", JoinTripRequest(trip.inviteCode), mallory.token).ok()
        val malloryPid = joined.participants.first { it.userId == mallory.user.id }.id

        assertEquals(HttpStatusCode.NoContent, client.deleteWith("/api/v1/trips/${trip.id}/participants/$malloryPid", owner.token).status)
        client.getWith("/api/v1/trips/${trip.id}", mallory.token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")
        client.postJson("/api/v1/trips/join", JoinTripRequest(trip.inviteCode), mallory.token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")
        val afterRemoval: TripDetailDto = client.getWith("/api/v1/trips/${trip.id}", owner.token).ok()
        assertTrue(afterRemoval.inviteCode != trip.inviteCode && TripService.isInviteCode(afterRemoval.inviteCode))

        // Explicit rotation: owner only; the previous code stops working.
        client.postJson("/api/v1/trips/join", JoinTripRequest(afterRemoval.inviteCode), member.token).ok<TripDetailDto>()
        client.postJson("/api/v1/trips/${trip.id}/invite-code", "", member.token).assertError(HttpStatusCode.Forbidden, "FORBIDDEN")
        val rotated: TripDetailDto = client.postJson("/api/v1/trips/${trip.id}/invite-code", "", owner.token).ok()
        assertTrue(rotated.inviteCode != afterRemoval.inviteCode)
        val late = client.register("late@example.com", name = "Late")
        client.postJson("/api/v1/trips/join", JoinTripRequest(afterRemoval.inviteCode), late.token).assertError(HttpStatusCode.NotFound, "NOT_FOUND")
        client.postJson("/api/v1/trips/join", JoinTripRequest(rotated.inviteCode), late.token).ok<TripDetailDto>()

        // Removing an unlinked person keeps the code.
        val added: ParticipantDto = client.postJson("/api/v1/trips/${trip.id}/participants", ParticipantRequest("Ghost"), owner.token).ok(HttpStatusCode.Created)
        client.deleteWith("/api/v1/trips/${trip.id}/participants/${added.id}", owner.token)
        assertEquals(rotated.inviteCode, client.getWith("/api/v1/trips/${trip.id}", owner.token).ok<TripDetailDto>().inviteCode)
    }

    @Test
    fun `a trip holds at most 50 people`() = withServer(dir) { _, client ->
        val owner = client.register("owner@example.com", name = "Owner")
        val trip = client.createTrip(owner.token, CreateTripRequest("Big", Currency.KRW, participantNames = (1..49).map { "P$it" }))
        assertEquals(50, trip.participants.size)
        client.postJson("/api/v1/trips/${trip.id}/participants", ParticipantRequest("One more"), owner.token)
            .assertError(HttpStatusCode.Conflict, "TRIP_FULL")
        client.postJson("/api/v1/trips/join", JoinTripRequest(trip.inviteCode), client.register("late@example.com").token)
            .assertError(HttpStatusCode.Conflict, "TRIP_FULL")
    }
}
