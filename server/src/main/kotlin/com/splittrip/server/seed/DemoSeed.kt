package com.splittrip.server.seed

import com.splittrip.core.Category
import com.splittrip.core.Currency
import com.splittrip.core.SplitMode
import com.splittrip.core.api.CreateTripRequest
import com.splittrip.core.api.ExpenseRequest
import com.splittrip.core.api.JoinTripRequest
import com.splittrip.core.api.PaymentRequest
import com.splittrip.core.api.RegisterRequest
import com.splittrip.core.api.SplitInputDto
import com.splittrip.core.api.TripDetailDto
import com.splittrip.server.ServerContext
import com.splittrip.server.db.UsersTable
import com.splittrip.server.db.tx
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.slf4j.LoggerFactory
import java.time.LocalDate

/**
 * Demo data of SPEC 10, created through the services (same validation and `:core` computations as the API) when
 * `SEED=true` and the database has no account yet. Dates are relative to today so the data never looks stale.
 * Foreign-currency expenses carry fixed manual rates, so the demo numbers are the same every day and the server
 * start never waits for the rate provider (DECISIONS D-032).
 */
object DemoSeed {
    const val PASSWORD = "demo-1234"
    val ACCOUNTS = listOf(
        "erwan@demo.splittrip" to "Erwan",
        "noah@demo.splittrip" to "Noah",
        "rijun@demo.splittrip" to "리쥔이",
    )

    private val log = LoggerFactory.getLogger(DemoSeed::class.java)

    /** Seeds the demo data if there is no account yet. Returns true when it seeded. */
    suspend fun seedIfEmpty(context: ServerContext): Boolean {
        if (context.db.tx { UsersTable.selectAll().limit(1).any() }) return false
        val (erwan, noah, rijun) = ACCOUNTS.map { (email, name) ->
            context.users.register(RegisterRequest(email, PASSWORD, name), clientAddress = "seed").user.id
        }
        val today = LocalDate.now(context.clock)
        Seeder(context, erwan, noah, rijun, today).run {
            jeju()
            paris()
            busan()
        }
        log.info("demo data seeded: accounts {} (password {})", ACCOUNTS.joinToString { it.first }, PASSWORD)
        return true
    }

    private class Seeder(
        val context: ServerContext,
        val erwan: String,
        val noah: String,
        val rijun: String,
        val today: LocalDate,
    ) {
        /** SPEC 10 #1: the `jeju_deck_example` vector — nets −40 000 / −10 000 / +50 000, 2 payments instead of 6. */
        suspend fun jeju() {
            val start = today.minusDays(9)
            val trip = trip("Jeju weekend", Currency.KRW, start, start.plusDays(2), listOf("Noah", "리쥔이"))
            val (e, n, r) = trip.ids("Erwan", "Noah", "리쥔이")
            val all = listOf(e, n, r)
            expense(erwan, trip, "Taxi from the airport", Category.TRANSPORT, 30_000, Currency.KRW, e, all, start)
            expense(noah, trip, "Black pork dinner", Category.FOOD, 60_000, Currency.KRW, n, all, start)
            expense(rijun, trip, "Hotel by the sea", Category.LODGING, 120_000, Currency.KRW, r, all, start.plusDays(1))
        }

        /** SPEC 10 #2: EUR trip with a KRW expense, all four split modes and one partial payment. */
        suspend fun paris() {
            val start = today.minusDays(5)
            val trip = trip("Paris in spring", Currency.EUR, start, start.plusDays(4), listOf("Noah", "리쥔이", "Camille"))
            val (e, n, r, c) = trip.ids("Erwan", "Noah", "리쥔이", "Camille")
            val all = listOf(e, n, r, c)
            expense(erwan, trip, "Apartment, 4 nights", Category.LODGING, 48_000, Currency.EUR, e, all, start)
            expense(
                noah, trip, "Bistro dinner", Category.FOOD, 12_650, Currency.EUR, c, all, start.plusDays(1),
                SplitMode.EXACT, listOf(3_200, 3_050, 3_400, 3_000),
            )
            expense(
                noah, trip, "Museum passes", Category.ACTIVITY, 9_000, Currency.EUR, n, all, start.plusDays(2),
                SplitMode.SHARES, listOf(2, 1, 1, 1),
            )
            expense(
                rijun, trip, "Duty-free cosmetics", Category.SHOPPING, 85_000, Currency.KRW, r, listOf(e, n, r), start.minusDays(1),
                SplitMode.PERCENT, listOf(2_500, 2_500, 5_000), rateOverride = "0.00069",
            )
            expense(noah, trip, "Taxi to the airport", Category.TRANSPORT, 6_000, Currency.EUR, n, all, start.plusDays(4))
            // Noah owes €48.16; he has paid €30 of it so far.
            context.payments.create(noah, trip.id, PaymentRequest(n, e, 3_000, "Bank transfer"))
        }

        /** SPEC 10 #3: KRW trip with five people and a USD expense. */
        suspend fun busan() {
            val start = today.minusDays(1)
            val trip = trip("Busan MT", Currency.KRW, start, start.plusDays(2), listOf("Noah", "리쥔이", "Minji", "Junho"))
            val (e, n, r, m, j) = trip.ids("Erwan", "Noah", "리쥔이", "Minji", "Junho")
            val all = listOf(e, n, r, m, j)
            expense(erwan, trip, "KTX tickets", Category.TRANSPORT, 299_000, Currency.KRW, e, all, start)
            expense(noah, trip, "Pension by the beach", Category.LODGING, 250_000, Currency.KRW, n, all, start)
            expense(erwan, trip, "BBQ groceries", Category.FOOD, 87_000, Currency.KRW, m, all, start)
            expense(rijun, trip, "Karaoke", Category.ACTIVITY, 40_000, Currency.KRW, r, listOf(n, r, m, j), start.plusDays(1))
            expense(
                rijun, trip, "Souvenirs (online, USD)", Category.SHOPPING, 4_500, Currency.USD, j, listOf(r, j), start.plusDays(1),
                rateOverride = "1450",
            )
        }

        private suspend fun trip(name: String, base: Currency, start: LocalDate, end: LocalDate, others: List<String>): TripDetailDto {
            val created = context.trips.create(erwan, CreateTripRequest(name, base, start.toString(), end.toString(), others))
            for ((userId, participantName) in listOf(noah to "Noah", rijun to "리쥔이")) {
                created.participants.firstOrNull { it.name == participantName }?.let {
                    context.trips.join(userId, JoinTripRequest(created.inviteCode, it.id))
                }
            }
            return context.trips.detail(erwan, created.id)
        }

        private suspend fun expense(
            creator: String,
            trip: TripDetailDto,
            title: String,
            category: Category,
            amountMinor: Long,
            currency: Currency,
            paidBy: String,
            sharedBy: List<String>,
            spentOn: LocalDate,
            mode: SplitMode = SplitMode.EQUAL,
            values: List<Long>? = null,
            rateOverride: String? = null,
        ) {
            val splits = sharedBy.mapIndexed { i, id -> SplitInputDto(id, values?.get(i)) }
            context.expenses.create(
                creator, trip.id,
                ExpenseRequest(title, category, amountMinor, currency, paidBy, mode, splits, spentOn.toString(), rateOverride = rateOverride),
            )
        }

        private fun TripDetailDto.ids(vararg names: String): List<String> =
            names.map { name -> participants.first { it.name == name }.id }
    }
}
