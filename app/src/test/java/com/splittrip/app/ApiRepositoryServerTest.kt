package com.splittrip.app

import com.splittrip.app.data.ApiClient
import com.splittrip.app.data.ApiRepository
import com.splittrip.app.data.HttpSplitTripApi
import com.splittrip.app.data.InMemoryHomeCurrencyStore
import com.splittrip.app.data.SessionExpiredException
import com.splittrip.app.model.Currency
import com.splittrip.app.model.Expense
import com.splittrip.app.model.SplitMode
import com.splittrip.app.testing.FakeSessionStore
import com.splittrip.core.Category
import com.splittrip.core.RateSource
import com.splittrip.server.ServerContext
import com.splittrip.server.config.ServerConfig
import com.splittrip.server.rates.ExchangeRateSource
import com.splittrip.server.rates.RateTable
import com.splittrip.server.seed.DemoSeed
import com.splittrip.server.splitTripModule
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.netty.NettyApplicationEngine
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.math.BigDecimal
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The UI's repository ([ApiRepository], used by every screen through AppViewModel) against the real server:
 * Netty on a free port, SQLite in a temp folder, the demo seed, and a fixed rate table instead of the live provider.
 * This is the demo path of `docs/QA.md` minus the composables.
 */
class ApiRepositoryServerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private var server: EmbeddedServer<NettyApplicationEngine, NettyApplicationEngine.Configuration>? = null
    private lateinit var baseUrl: String
    private val closeables = mutableListOf<AutoCloseable>()

    @Before
    fun setUp() {
        val config = ServerConfig(
            port = 0,
            dataDir = folder.root.toPath(),
            jwtSecret = "api-repository-server-test-secret-0123456789",
            ratesBaseUrl = "http://rates.invalid/",
            bcryptCost = 4,
            seed = true,
        )
        val context = ServerContext.create(config, rateSource = ExchangeRateSource { RATES })
        runBlocking { DemoSeed.seedIfEmpty(context) }
        val started = embeddedServer(Netty, port = 0) { splitTripModule(context) }.start(wait = false)
        server = started
        val port = runBlocking { started.engine.resolvedConnectors().first().port }
        baseUrl = "http://127.0.0.1:$port/"
    }

    @After
    fun tearDown() {
        closeables.forEach { it.close() }
        server?.stop(gracePeriodMillis = 0, timeoutMillis = 1_000)
    }

    /** One phone: its own session store, HTTP client and repository. */
    private fun phone(session: FakeSessionStore = FakeSessionStore()): ApiRepository {
        val engine = OkHttp.create()
        val client = ApiClient(baseUrl, engine, session::token) { refused -> runBlocking { session.expire(refused) } }
        closeables += AutoCloseable { client.close(); engine.close() }
        return ApiRepository(HttpSplitTripApi(client), session, InMemoryHomeCurrencyStore(), ZoneId.of("Asia/Seoul"))
    }

    @Test
    fun jejuDemoPath() = runBlocking<Unit> {
        val repo = phone()
        assertNull(repo.currentUser())
        assertFailsWith<IllegalArgumentException> { repo.signIn(ERWAN, "wrong-password") }

        val me = repo.signIn(ERWAN, PASSWORD)
        assertEquals("Erwan", me.name)
        assertEquals(me, repo.currentUser())

        // Trips list: the three seeded trips, with exact totals in their base currency.
        val trips = repo.trips()
        assertEquals(setOf("Jeju weekend", "Paris in spring", "Busan MT"), trips.map { it.name }.toSet())
        val jeju = trips.single { it.name == "Jeju weekend" }
        assertEquals(Currency.KRW, jeju.baseCurrency)
        assertEquals(210_000L, jeju.totalBaseMinor)
        assertEquals(3, jeju.members.size)
        assertNotNull(jeju.memberOf(me.id))
        assertEquals(8, jeju.inviteCode?.length)
        // The trips list says where I stand: Erwan owes 40,000 in Jeju.
        assertEquals(-40_000L, jeju.myNetMinor)

        // Settle up: −40,000 / −10,000 / +50,000, two payments instead of six.
        val plan = repo.settle(jeju.id)
        assertEquals(mapOf("Erwan" to -40_000L, "Noah" to -10_000L, "리쥔이" to 50_000L), plan.balances.associate { it.member.name to it.netMinor })
        assertEquals(2, plan.payments.size)
        assertEquals(6, plan.naivePaymentCount)
        assertTrue(plan.payments.all { it.to.name == "리쥔이" })

        // Add an expense the way the expense screen builds it: €24 split 50 / 25 / 25 %.
        val (e, n, r) = listOf("Erwan", "Noah", "리쥔이").map { name -> jeju.members.single { it.name == name }.id }
        val afterAdd = repo.saveExpense(
            jeju.id,
            Expense(
                id = "", title = "Museum tickets", amountMinor = 2_400, currency = Currency.EUR, payerId = e,
                splitMode = SplitMode.PERCENT, splitValues = mapOf(e to 50.0, n to 25.0, r to 25.0),
                rateToBase = repo.exchangeRate(Currency.EUR, Currency.KRW), dateMillis = System.currentTimeMillis(),
                category = Category.ACTIVITY,
            ),
        )
        val museum = afterAdd.expenses.single { it.title == "Museum tickets" }
        // 1 EUR = 1,875 KRW with the test rate table: €24 counts as ₩45,000, and the screen gets the stored values back.
        assertEquals(45_000L, museum.baseAmountMinor)
        assertEquals(BigDecimal("1875"), BigDecimal.valueOf(museum.rateToBase).stripTrailingZeros())
        assertEquals(mapOf(e to 50.0, n to 25.0, r to 25.0), museum.splitValues)
        assertEquals(Category.ACTIVITY, museum.category)

        // A category named by the users is kept with the expense (it refines OTHER).
        val coffee = repo.saveExpense(
            jeju.id,
            museum.copy(id = "", title = "Coffee", amountMinor = 900, splitMode = SplitMode.EQUAL, splitValues = mapOf(e to 1.0), category = Category.OTHER, customCategory = "Coffee"),
        ).expenses.single { it.title == "Coffee" }
        assertEquals("Coffee", coffee.categoryName)
        // The day picked on the form is the day the server stores (local noon in Seoul → 2026-11-28).
        val nov28 = java.time.LocalDate.of(2026, 11, 28).atTime(12, 0).atZone(ZoneId.of("Asia/Seoul")).toInstant().toEpochMilli()
        val dated = repo.saveExpense(jeju.id, coffee.copy(dateMillis = nov28)).expenses.single { it.id == coffee.id }
        assertEquals(nov28, dated.dateMillis)
        repo.deleteExpense(jeju.id, coffee.id)
        assertEquals(255_000L, afterAdd.totalBaseMinor)

        // Erwan paid 45,000 and owes half of it: 22,500 less debt.
        val replanned = repo.settle(jeju.id)
        assertEquals(-17_500L, replanned.balances.single { it.member.id == e }.netMinor)

        // Mark Erwan's payment as paid: his balance goes to zero.
        val mine = replanned.payments.single { it.from.id == e }
        repo.recordPayment(jeju.id, mine.from.id, mine.to.id, mine.amountMinor)
        assertEquals(0L, repo.settle(jeju.id).balances.single { it.member.id == e }.netMinor)
        assertEquals(0L, repo.trips().single { it.id == jeju.id }.myNetMinor)

        // Edit (same currency: the saved rate is kept), then delete.
        val edited = repo.saveExpense(jeju.id, museum.copy(title = "Museum + audio guide", splitMode = SplitMode.EQUAL, splitValues = mapOf(e to 1.0, n to 1.0)))
        assertEquals("Museum + audio guide", edited.expenses.single { it.id == museum.id }.title)
        assertEquals(museum.rateToBase, edited.expenses.single { it.id == museum.id }.rateToBase)
        assertEquals(3, repo.deleteExpense(jeju.id, museum.id).expenses.size)
    }

    @Test
    fun detailsHistoryStaleEditsAndExport() = runBlocking<Unit> {
        val repo = phone()
        repo.signIn(ERWAN, PASSWORD)
        val jeju = repo.trips().single { it.name == "Jeju weekend" }
        val (e, n, r) = listOf("Erwan", "Noah", "리쥔이").map { name -> jeju.members.single { it.name == name }.id }

        // Details: a foreign expense comes back with its rate text, source and per-person base shares.
        val museum = repo.saveExpense(
            jeju.id,
            Expense(
                id = "", title = "Museum tickets", amountMinor = 2_400, currency = Currency.EUR, payerId = e,
                splitMode = SplitMode.PERCENT, splitValues = mapOf(e to 50.0, n to 25.0, r to 25.0),
                rateToBase = 0.0, dateMillis = System.currentTimeMillis(), category = Category.ACTIVITY,
            ),
        ).expenses.single { it.title == "Museum tickets" }
        assertEquals("1875", museum.rateText)
        assertEquals(RateSource.LIVE, museum.rateSource)
        assertEquals(mapOf(e to 22_500L, n to 11_250L, r to 11_250L), museum.baseShares)
        assertNotNull(museum.updatedAt)

        // A rate typed by hand is stored as MANUAL.
        val manual = repo.saveExpense(jeju.id, museum.copy(rateOverride = "1500")).expenses.single { it.id == museum.id }
        assertEquals(RateSource.MANUAL, manual.rateSource)
        assertEquals(36_000L, manual.baseAmountMinor)

        // A second phone saved the expense meanwhile: the first phone's stale copy is refused, nothing is lost.
        val other = phone()
        other.signIn(ERWAN, PASSWORD)
        Thread.sleep(5)
        other.saveExpense(jeju.id, manual.copy(title = "Museum + audio guide"))
        assertFailsWith<IllegalStateException> { repo.saveExpense(jeju.id, manual.copy(amountMinor = 3_000)) }
        assertEquals("Museum + audio guide", repo.trip(jeju.id).expenses.single { it.id == museum.id }.title)

        // A save repeated with the same request id (lost answer, second tap) creates one expense, with its note.
        val snacks = Expense(
            id = "", title = "Snacks", amountMinor = 5_000, currency = Currency.KRW, payerId = e,
            splitMode = SplitMode.EQUAL, splitValues = mapOf(e to 1.0, n to 1.0), rateToBase = 1.0,
            dateMillis = System.currentTimeMillis(), category = Category.FOOD, note = "Convenience store",
            requestId = "1c0e7f3a-2b4d-4e6f-8a9b-0c1d2e3f4a5b",
        )
        repo.saveExpense(jeju.id, snacks)
        val saved = repo.saveExpense(jeju.id, snacks).expenses.filter { it.title == "Snacks" }
        assertEquals(1, saved.size)
        assertEquals("Convenience store", saved.single().note)

        // Payment history: recorded once even if sent twice, listed, undone.
        val pay = repo.settle(jeju.id).payments.first()
        val payKey = "7d6c5b4a-3928-4716-a5b4-c3d2e1f0a9b8"
        repo.recordPayment(jeju.id, pay.from.id, pay.to.id, pay.amountMinor, payKey)
        repo.recordPayment(jeju.id, pay.from.id, pay.to.id, pay.amountMinor, payKey)
        val recorded = repo.settle(jeju.id).recorded.single()
        assertEquals(pay.amountMinor, recorded.amountMinor)
        repo.deletePayment(jeju.id, recorded.id)
        assertTrue(repo.settle(jeju.id).recorded.isEmpty())

        // CSV export: header, one row per expense, a total equal to the trip's total.
        val csv = repo.exportCsv(jeju.id).removePrefix("\uFEFF").trimEnd().split("\r\n")
        assertTrue(csv.first().startsWith("date,title,category,paid_by,amount,currency,rate,rate_source,amount_KRW"))
        val trip = repo.trip(jeju.id)
        assertEquals(trip.expenses.size + 2, csv.size)
        assertTrue(csv.last().startsWith(",TOTAL,,,,,,,${trip.totalBaseMinor},"), csv.last())
    }

    @Test
    fun tripsPeopleAndJoiningWithTheInviteCode() = runBlocking<Unit> {
        val owner = phone()
        val me = owner.signUp("Sora", "sora@example.com", "sora-password", Currency.USD)
        assertEquals(Currency.USD, me.homeCurrency)

        val created = owner.createTrip("Tokyo", Currency.JPY)
        assertEquals(listOf("Sora"), created.members.map { it.name })
        val renamed = owner.renameTrip(created.id, "Tokyo week")
        assertEquals("Tokyo week", renamed.name)
        val withMin = owner.inviteMember(created.id, "Min", "min@example.com")
        val min = withMin.members.single { it.name == "Min" }
        assertNull(min.userId)

        // Hana was added by name; when she joins with the code she takes that place instead of appearing twice.
        val hana = owner.inviteMember(created.id, "Hana", null).members.single { it.name == "Hana" }
        val friend = phone()
        val friendUser = friend.signUp("Hana", "hana@example.com", "hana-password", Currency.KRW)
        val joined = friend.joinTrip(created.inviteCode!!.lowercase())
        assertEquals(created.id, joined.id)
        assertEquals(hana.id, joined.memberOf(friendUser.id)?.id)
        assertEquals(3, joined.members.size)
        // Someone nobody added gets a new place.
        val other = phone()
        val otherUser = other.signUp("Jisoo", "jisoo@example.com", "jisoo-password", Currency.KRW)
        assertEquals(4, other.joinTrip(created.inviteCode!!).members.size.also { assertNotNull(other.trips().single().memberOf(otherUser.id)) })
        assertEquals(listOf("Tokyo week"), friend.trips().map { it.name })

        // An expense added on Hana's phone appears on the owner's after a refresh (pull to refresh).
        val hanaPlace = joined.memberOf(friendUser.id)!!.id
        friend.saveExpense(created.id, Expense("", "Ramen", 1_200, Currency.JPY, hanaPlace, SplitMode.EQUAL, mapOf(hanaPlace to 1.0), 1.0, System.currentTimeMillis()))
        assertEquals(listOf("Ramen"), owner.trip(created.id).expenses.map { it.title })
        assertEquals(0L, owner.trip(created.id).myNetMinor)

        // Members are removed by the owner only.
        assertFailsWith<IllegalStateException> { friend.removeMember(created.id, min.id) }
        assertEquals(3, owner.removeMember(created.id, min.id).members.size)

        val updated = owner.updateProfile("Sora K.", Currency.EUR)
        assertEquals("Sora K.", updated.name)
        assertEquals(Currency.EUR, updated.homeCurrency)

        owner.deleteTrip(created.id)
        assertTrue(owner.trips().isEmpty())
        owner.signOut()
        assertNull(owner.currentUser())
    }

    @Test
    fun invalidSplitsAreRefusedBeforeReachingTheServer() = runBlocking<Unit> {
        val repo = phone()
        val me = repo.signIn(ERWAN, PASSWORD)
        val jeju = repo.trips().single { it.name == "Jeju weekend" }
        val mine = jeju.memberOf(me.id)!!.id
        val fractionalShares = Expense("", "Snacks", 9_000, Currency.KRW, mine, SplitMode.SHARES, mapOf(mine to 1.5), 1.0, 0L)
        assertFailsWith<IllegalArgumentException> { repo.saveExpense(jeju.id, fractionalShares) }
    }

    @Test
    fun aRefusedTokenEndsTheSession() = runBlocking<Unit> {
        val session = FakeSessionStore()
        val repo = phone(session)
        repo.signIn(ERWAN, PASSWORD)
        session.signIn(com.splittrip.core.api.AuthResponse("not-a-valid-token", (session.state.value as com.splittrip.app.data.SessionState.SignedIn).user))
        assertFailsWith<SessionExpiredException> { repo.trips() }
        assertNull(repo.currentUser())
    }

    private companion object {
        const val ERWAN = "erwan@demo.splittrip"
        const val PASSWORD = DemoSeed.PASSWORD

        /** 1 USD = 1,500 KRW and 0.8 EUR, so 1 EUR = 1,875 KRW. */
        val RATES = RateTable(
            asOf = "2026-12-01T00:00:00.000Z",
            perUsd = mapOf(
                com.splittrip.core.Currency.USD to BigDecimal("1"),
                com.splittrip.core.Currency.KRW to BigDecimal("1500"),
                com.splittrip.core.Currency.JPY to BigDecimal("150"),
                com.splittrip.core.Currency.EUR to BigDecimal("0.8"),
                com.splittrip.core.Currency.GBP to BigDecimal("0.75"),
                com.splittrip.core.Currency.CNY to BigDecimal("7.5"),
            ),
        )
    }
}
