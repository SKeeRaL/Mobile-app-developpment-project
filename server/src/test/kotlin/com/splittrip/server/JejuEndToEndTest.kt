package com.splittrip.server

import com.splittrip.core.Category
import com.splittrip.core.Currency
import com.splittrip.core.SettlementStrategy
import com.splittrip.core.api.BalanceDto
import com.splittrip.core.api.BalancesResponse
import com.splittrip.core.api.CategoryTotalDto
import com.splittrip.core.api.SettlementDto
import com.splittrip.core.api.SummaryDto
import com.splittrip.core.api.TransferDto
import com.splittrip.core.api.TripSummaryDto
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The `jeju_deck_example` scenario of the oracle vectors, played through HTTP by three real accounts:
 * nets −40 000 / −10 000 / +50 000, a plan of 2 payments instead of 6, then settled for real.
 */
class JejuEndToEndTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `jeju weekend through the API`() = withServer(dir) { _, client ->
        val jeju = client.sharedTrip(tag = "jeju")
        val (alice, bob, chloe) = jeju.allPids
        val everyone = jeju.allPids
        val id = jeju.trip.id

        client.addExpense(jeju.owner.token, id, equalExpense("Taxi", 30_000, alice, everyone, category = Category.TRANSPORT))
        client.addExpense(jeju.second.token, id, equalExpense("Dinner", 60_000, bob, everyone, category = Category.FOOD))
        client.addExpense(jeju.third.token, id, equalExpense("Hotel", 120_000, chloe, everyone, category = Category.LODGING))

        val balances: BalancesResponse = client.getWith("${jeju.base}/balances", jeju.second.token).ok()
        assertEquals(
            BalancesResponse(
                Currency.KRW,
                listOf(BalanceDto(alice, "Alice", -40_000), BalanceDto(bob, "Bob", -10_000), BalanceDto(chloe, "Chloe", 50_000)),
            ),
            balances,
        )

        val plan: SettlementDto = client.getWith("${jeju.base}/settlement", jeju.third.token).ok()
        assertEquals(SettlementStrategy.OPTIMAL, plan.strategy)
        assertEquals(6, plan.naiveCount)
        assertEquals(4, plan.savedCount)
        assertEquals(
            listOf(TransferDto(alice, chloe, 40_000), TransferDto(bob, chloe, 10_000)).sortedWith(compareBy({ it.fromParticipantId }, { it.toParticipantId })),
            plan.transfers,
        )

        val summary: SummaryDto = client.getWith("${jeju.base}/summary", jeju.owner.token).ok()
        assertEquals(
            SummaryDto(
                Currency.KRW,
                210_000,
                listOf(
                    CategoryTotalDto(Category.LODGING, 120_000),
                    CategoryTotalDto(Category.FOOD, 60_000),
                    CategoryTotalDto(Category.TRANSPORT, 30_000),
                ),
            ),
            summary,
        )

        val aliceTrips: List<TripSummaryDto> = client.getWith("/api/v1/trips", jeju.owner.token).ok()
        assertEquals(listOf(-40_000L to 210_000L), aliceTrips.map { it.myNetMinor to it.totalMinor })
        val chloeTrips: List<TripSummaryDto> = client.getWith("/api/v1/trips", jeju.third.token).ok()
        assertEquals(50_000, chloeTrips.single().myNetMinor)

        // Alice pays Chloe: one transfer left, Bob → Chloe.
        client.addPayment(jeju.owner.token, id, alice, chloe, 40_000)
        val after: SettlementDto = client.getWith("${jeju.base}/settlement", jeju.owner.token).ok()
        assertEquals(listOf(TransferDto(bob, chloe, 10_000)), after.transfers)
        assertEquals(5, after.savedCount)

        // Bob pays part, then the rest: everyone is settled.
        client.addPayment(jeju.second.token, id, bob, chloe, 4_000)
        client.addPayment(jeju.second.token, id, bob, chloe, 6_000)
        val settled: SettlementDto = client.getWith("${jeju.base}/settlement", jeju.owner.token).ok()
        assertEquals(emptyList(), settled.transfers)
        val nets: BalancesResponse = client.getWith("${jeju.base}/balances", jeju.owner.token).ok()
        assertEquals(listOf(0L, 0L, 0L), nets.balances.map { it.netMinor })
    }
}
