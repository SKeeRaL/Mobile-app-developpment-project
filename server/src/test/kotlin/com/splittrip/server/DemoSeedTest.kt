package com.splittrip.server

import com.splittrip.core.Currency
import com.splittrip.core.RateSource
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
        val dutyFree = parisExpenses.single { it.currency == Currency.KRW }
        assertEquals(Triple("0.00069", RateSource.MANUAL, 5_865L), Triple(dutyFree.rate, dutyFree.rateSource, dutyFree.baseAmountMinor))
        // Hand-computed (€): Erwan paid 480 and received 30; Noah owes 48.16 and paid 30 of it.
        assertEquals(
            listOf("Erwan" to 23_234L, "Noah" to -1_816L, "리쥔이" to -15_768L, "Camille" to -5_650L),
            client.getWith("/api/v1/trips/${paris.id}/balances", tokens[1]).ok<BalancesResponse>().balances.map { it.name to it.netMinor },
        )
        assertEquals(3, client.getWith("/api/v1/trips/${paris.id}/settlement", tokens[0]).ok<SettlementDto>().transfers.size)

        val busan = trips.first { it.name == "Busan MT" }
        assertEquals(5, busan.memberCount)
        val busanExpenses: List<ExpenseDto> = client.getWith("/api/v1/trips/${busan.id}/expenses", tokens[0]).ok()
        val souvenirs = busanExpenses.single { it.currency == Currency.USD }
        assertEquals(Triple("1450", RateSource.MANUAL, 65_250L), Triple(souvenirs.rate, souvenirs.rateSource, souvenirs.baseAmountMinor))
        assertEquals(
            listOf("Erwan" to 171_800L, "Noah" to 112_800L, "리쥔이" to -129_825L, "Minji" to -50_200L, "Junho" to -104_575L),
            client.getWith("/api/v1/trips/${busan.id}/balances", tokens[0]).ok<BalancesResponse>().balances.map { it.name to it.netMinor },
        )
    }
}
