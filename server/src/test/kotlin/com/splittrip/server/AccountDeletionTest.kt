package com.splittrip.server

import com.splittrip.core.api.DeleteAccountRequest
import com.splittrip.server.db.ExpenseSplitsTable
import com.splittrip.server.db.ExpensesTable
import com.splittrip.server.db.ParticipantsTable
import com.splittrip.server.db.PaymentsTable
import com.splittrip.server.db.TripsTable
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** SPEC 5: deleting an account transfers or deletes owned trips and unlinks the user's participants. */
class AccountDeletionTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `owned trips go to the earliest-linked member or are deleted, participants are unlinked`() = withServer(dir) { ctx, client ->
        val aliceAuth = client.register("alice@example.com", password = "alice-password")
        val alice = aliceAuth.user
        val bob = client.register("bob@example.com").user
        val chloe = client.register("chloe@example.com").user

        transaction(ctx.db) {
            // Shared trip owned by Alice. Chloe linked before Bob, although Bob's participant row is older.
            trip("shared", owner = alice.id, code = "AAAA2222")
            participant("p-alice", "shared", "Alice", alice.id, linkedAt = "2026-01-01T00:00:00.000Z", createdAt = "2026-01-01T00:00:00.000Z")
            participant("p-bob", "shared", "Bob", bob.id, linkedAt = "2026-01-03T00:00:00.000Z", createdAt = "2026-01-01T00:00:01.000Z")
            participant("p-chloe", "shared", "Chloe", chloe.id, linkedAt = "2026-01-02T00:00:00.000Z", createdAt = "2026-01-02T00:00:00.000Z")
            // Solo trip owned by Alice with an unlinked friend, an expense and a payment: deleted with everything under it.
            trip("solo", owner = alice.id, code = "BBBB3333")
            participant("p-alice-solo", "solo", "Alice", alice.id, linkedAt = "2026-01-01T00:00:00.000Z", createdAt = "2026-01-01T00:00:00.000Z")
            participant("p-friend", "solo", "Friend", null, linkedAt = null, createdAt = "2026-01-01T00:00:00.000Z")
            expense("e-solo", "solo", paidBy = "p-alice-solo", createdBy = alice.id, sharedBy = listOf("p-alice-solo", "p-friend"))
            payment("pay-solo", "solo", from = "p-friend", to = "p-alice-solo", createdBy = alice.id)
            // Tie on linked_at: the participant id breaks it (p-tie-a belongs to Chloe).
            trip("tie", owner = alice.id, code = "DDDD5555")
            participant("p-tie-alice", "tie", "Alice", alice.id, linkedAt = "2026-01-01T00:00:00.000Z", createdAt = "2026-01-01T00:00:00.000Z")
            participant("p-tie-b", "tie", "Bob", bob.id, linkedAt = "2026-01-04T00:00:00.000Z", createdAt = "2026-01-01T00:00:00.000Z")
            participant("p-tie-a", "tie", "Chloe", chloe.id, linkedAt = "2026-01-04T00:00:00.000Z", createdAt = "2026-01-04T00:00:00.000Z")
            // Trip owned by Bob where Alice is a member: stays, Alice's participant is unlinked but keeps its name.
            trip("bobs", owner = bob.id, code = "CCCC4444")
            participant("p-bob-own", "bobs", "Bob", bob.id, linkedAt = "2026-01-01T00:00:00.000Z", createdAt = "2026-01-01T00:00:00.000Z")
            participant("p-alice-guest", "bobs", "Alice", alice.id, linkedAt = "2026-01-05T00:00:00.000Z", createdAt = "2026-01-05T00:00:00.000Z")
            expense("e-bobs", "bobs", paidBy = "p-alice-guest", createdBy = alice.id, sharedBy = listOf("p-bob-own", "p-alice-guest"))
        }

        val response = client.sendJson(HttpMethod.Delete, "/api/v1/me", DeleteAccountRequest("alice-password"), aliceAuth.token)
        assertEquals(HttpStatusCode.NoContent, response.status)

        transaction(ctx.db) {
            assertEquals(chloe.id, TripsTable.selectAll().where { TripsTable.id eq "shared" }.single()[TripsTable.ownerUserId])
            assertEquals(chloe.id, TripsTable.selectAll().where { TripsTable.id eq "tie" }.single()[TripsTable.ownerUserId])
            assertEquals(0, TripsTable.selectAll().where { TripsTable.id eq "solo" }.count().toInt())
            assertEquals(0, ParticipantsTable.selectAll().where { ParticipantsTable.tripId eq "solo" }.count().toInt())
            assertEquals(0, ExpensesTable.selectAll().where { ExpensesTable.tripId eq "solo" }.count().toInt())
            assertEquals(0, ExpenseSplitsTable.selectAll().where { ExpenseSplitsTable.expenseId eq "e-solo" }.count().toInt())
            assertEquals(0, PaymentsTable.selectAll().where { PaymentsTable.tripId eq "solo" }.count().toInt())

            val guest = ParticipantsTable.selectAll().where { ParticipantsTable.id eq "p-alice-guest" }.single()
            assertNull(guest[ParticipantsTable.userId])
            assertNull(guest[ParticipantsTable.linkedAt])
            assertEquals("Alice", guest[ParticipantsTable.name])
            assertNull(ParticipantsTable.selectAll().where { ParticipantsTable.id eq "p-alice" }.single()[ParticipantsTable.userId])
            assertEquals(1, ExpensesTable.selectAll().where { ExpensesTable.id eq "e-bobs" }.count().toInt())
            assertEquals(bob.id, TripsTable.selectAll().where { TripsTable.id eq "bobs" }.single()[TripsTable.ownerUserId])
        }
    }

    private fun trip(id: String, owner: String, code: String) {
        TripsTable.insert {
            it[TripsTable.id] = id
            it[name] = id
            it[baseCurrency] = "KRW"
            it[ownerUserId] = owner
            it[inviteCode] = code
            it[archived] = false
            it[createdAt] = "2026-01-01T00:00:00.000Z"
        }
    }

    private fun participant(id: String, trip: String, name: String, userId: String?, linkedAt: String?, createdAt: String) {
        ParticipantsTable.insert {
            it[ParticipantsTable.id] = id
            it[tripId] = trip
            it[ParticipantsTable.name] = name
            it[ParticipantsTable.userId] = userId
            it[ParticipantsTable.linkedAt] = linkedAt
            it[ParticipantsTable.createdAt] = createdAt
        }
    }

    private fun expense(id: String, trip: String, paidBy: String, createdBy: String, sharedBy: List<String>) {
        ExpensesTable.insert {
            it[ExpensesTable.id] = id
            it[tripId] = trip
            it[title] = "Dinner"
            it[category] = "FOOD"
            it[amountMinor] = 1000L * sharedBy.size
            it[currency] = "KRW"
            it[rate] = "1"
            it[rateSource] = "LIVE"
            it[baseAmountMinor] = 1000L * sharedBy.size
            it[paidByParticipantId] = paidBy
            it[mode] = "EQUAL"
            it[spentOn] = "2026-01-02"
            it[createdByUserId] = createdBy
            it[createdAt] = "2026-01-02T00:00:00.000Z"
            it[updatedAt] = "2026-01-02T00:00:00.000Z"
        }
        for (p in sharedBy) {
            ExpenseSplitsTable.insert {
                it[expenseId] = id
                it[participantId] = p
                it[shareMinor] = 1000L
                it[baseShareMinor] = 1000L
            }
        }
    }

    private fun payment(id: String, trip: String, from: String, to: String, createdBy: String) {
        PaymentsTable.insert {
            it[PaymentsTable.id] = id
            it[tripId] = trip
            it[fromParticipantId] = from
            it[toParticipantId] = to
            it[amountMinor] = 500L
            it[createdByUserId] = createdBy
            it[createdAt] = "2026-01-03T00:00:00.000Z"
        }
    }
}
