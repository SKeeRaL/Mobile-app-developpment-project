package com.splittrip.server

import com.splittrip.core.Currency
import com.splittrip.core.SplitMode
import com.splittrip.core.api.AuthResponse
import com.splittrip.core.api.BalancesResponse
import com.splittrip.core.api.ExpenseDto
import com.splittrip.core.api.LoginRequest
import com.splittrip.core.api.PaymentDto
import com.splittrip.core.api.SettlementDto
import com.splittrip.core.api.TripSummaryDto
import com.splittrip.server.seed.DemoSeed
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** SPEC 10: three demo accounts and three trips, seeded once. */
class DemoSeedTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `seed creates the demo accounts and trips once`() = withServer(dir) { ctx, client ->
        assertTrue(DemoSeed.seedIfEmpty(ctx))
        assertFalse(DemoSeed.seedIfEmpty(ctx))

        val tokens = DemoSeed.ACCOUNTS.map { (email, _) ->
            client.postJson("/api/v1/auth/login", LoginRequest(email, DemoSeed.PASSWORD)).ok<AuthResponse>().token
        }
        val trips: List<TripSummaryDto> = client.getWith("/api/v1/trips", tokens[0]).ok()
        assertEquals(setOf("Jeju weekend", "Paris in spring", "Busan MT"), trips.map { it.name }.toSet())
        assertEquals(trips.map { it.id }.toSet(), client.getWith("/api/v1/trips", tokens[2]).ok<List<TripSummaryDto>>().map { it.id }.toSet())

        val jeju = trips.first { it.name == "Jeju weekend" }
        val balances: BalancesResponse = client.getWith("/api/v1/trips/${jeju.id}/balances", tokens[1]).ok()
        assertEquals(listOf("Erwan" to -40_000L, "Noah" to -10_000L, "리쥔이" to 50_000L), balances.balances.map { it.name to it.netMinor })
        val plan: SettlementDto = client.getWith("/api/v1/trips/${jeju.id}/settlement", tokens[0]).ok()
        assertEquals(2 to 6, plan.transfers.size to plan.naiveCount)

        val paris = trips.first { it.name == "Paris in spring" }
        assertEquals(Currency.EUR to 4, paris.baseCurrency to paris.memberCount)
        val parisExpenses: List<ExpenseDto> = client.getWith("/api/v1/trips/${paris.id}/expenses", tokens[0]).ok()
        assertEquals(SplitMode.entries.toSet(), parisExpenses.map { it.mode }.toSet())
        assertEquals(setOf(Currency.EUR, Currency.KRW), parisExpenses.map { it.currency }.toSet())
        assertEquals(1, client.getWith("/api/v1/trips/${paris.id}/payments", tokens[0]).ok<List<PaymentDto>>().size)

        val busan = trips.first { it.name == "Busan MT" }
        assertEquals(5, busan.memberCount)
        val busanExpenses: List<ExpenseDto> = client.getWith("/api/v1/trips/${busan.id}/expenses", tokens[0]).ok()
        assertTrue(busanExpenses.any { it.currency == Currency.USD })
    }
}
