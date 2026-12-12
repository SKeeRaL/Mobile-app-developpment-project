package com.splittrip.app

import com.splittrip.app.data.ApiClient
import com.splittrip.app.data.ApiResult
import com.splittrip.app.data.AuthRepository
import com.splittrip.app.data.HttpSplitTripApi
import com.splittrip.app.data.LastUsedCurrencies
import com.splittrip.app.data.SessionState
import com.splittrip.app.data.TripRepository
import com.splittrip.app.testing.FakeSessionStore
import com.splittrip.app.ui.auth.RegisterViewModel
import com.splittrip.app.ui.expense.ExpenseFormContent
import com.splittrip.app.ui.expense.ExpenseFormViewModel
import com.splittrip.app.ui.expense.Remaining
import com.splittrip.app.ui.join.JoinChoice
import com.splittrip.app.ui.join.JoinViewModel
import com.splittrip.app.ui.trip.TripContent
import com.splittrip.app.ui.trip.TripViewModel
import com.splittrip.app.ui.trips.NewTripViewModel
import com.splittrip.app.ui.trips.TripEdit
import com.splittrip.core.Category
import com.splittrip.core.Currency
import com.splittrip.core.RateSource
import com.splittrip.core.SplitMode
import com.splittrip.core.api.TransferDto
import com.splittrip.server.ServerContext
import com.splittrip.server.config.ServerConfig
import com.splittrip.server.rates.ExchangeRateSource
import com.splittrip.server.rates.RateTable
import com.splittrip.server.splitTripModule
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.netty.NettyApplicationEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * The demo path of `docs/QA.md`, steps 2–12, through the app's real ViewModels, repositories and OkHttp client against
 * the real server (Netty on a free port, SQLite in a temp folder, a fixed rate table instead of the live provider).
 * Only the composables are left out: they are covered by the screenshot tests. This is the M5 acceptance check
 * "the Jeju scenario can be created and settled through the UI path".
 */
class JejuDemoPathTest {
    @get:Rule
    val folder = TemporaryFolder()

    private var main: ExecutorCoroutineDispatcher? = null
    private var server: EmbeddedServer<NettyApplicationEngine, NettyApplicationEngine.Configuration>? = null
    private lateinit var baseUrl: String
    private val devices = mutableListOf<Device>()

    @Before
    fun setUp() {
        val config = ServerConfig(
            port = 0,
            dataDir = folder.root.toPath(),
            jwtSecret = "jeju-demo-path-test-secret-0123456789abcdef",
            ratesBaseUrl = "http://rates.invalid/",
            bcryptCost = 4,
            seed = false,
        )
        val context = ServerContext.create(config, rateSource = ExchangeRateSource { RATES })
        val started = embeddedServer(Netty, port = 0) { splitTripModule(context) }.start(wait = false)
        server = started
        val port = runBlocking { started.engine.resolvedConnectors().first().port }
        baseUrl = "http://127.0.0.1:$port/"
        // Last, so that a failed start above leaves the shared Main dispatcher untouched.
        @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
        val thread = newSingleThreadContext("main").also { main = it }
        @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
        Dispatchers.setMain(thread)
    }

    @After
    fun tearDown() {
        try {
            devices.forEach { it.close() }
            server?.stop(gracePeriodMillis = 0, timeoutMillis = 1_000)
        } finally {
            main?.let {
                @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
                Dispatchers.resetMain()
                it.close()
            }
        }
    }

    /** One signed-in app: its own session store and HTTP client, like one phone. */
    private inner class Device : AutoCloseable {
        val session = FakeSessionStore()
        private val engine = OkHttp.create()
        private val client = ApiClient(baseUrl, engine, session::token) { }

        init {
            devices += this
        }

        override fun close() {
            client.close()
            engine.close()
        }
        val auth = AuthRepository(HttpSplitTripApi(client), session)
        val trips = TripRepository(HttpSplitTripApi(client))
        val lastUsed = LastUsedCurrencies()
        val userId: String get() = (session.state.value as SessionState.SignedIn).user.id

        suspend fun register(name: String, email: String) {
            val vm = RegisterViewModel(auth)
            onMain {
                vm.onNameChange(name)
                vm.onEmailChange(email)
                vm.onPasswordChange(PASSWORD)
                vm.submit()
            }
            vm.uiState.await("registration of $email") { !it.submitting }
            assertTrue(session.state.value is SessionState.SignedIn, "registered and signed in: ${vm.uiState.value}")
        }
    }

    @Test
    fun `the Jeju demo path is created, settled and joined through the app`() = runBlocking<Unit> {
        // 2. Create account.
        val erwan = Device()
        erwan.register("Erwan", "erwan+qa@demo.splittrip")

        // 3. New trip: Jeju weekend, KRW, 12 → 15, with Noah and 리쥔이.
        val newTrip = NewTripViewModel(erwan.trips, ownName = "Erwan")
        onMain {
            newTrip.onNameChange("Jeju weekend")
            newTrip.onCurrencyChange(Currency.KRW)
            newTrip.onStartDateChange(LocalDate.of(2026, 12, 12))
            newTrip.onEndDateChange(LocalDate.of(2026, 12, 15))
            newTrip.onNewPersonChange("Noah")
            newTrip.addPerson()
            newTrip.onNewPersonChange("리쥔이")
            newTrip.addPerson()
            newTrip.submit()
        }
        val tripId = newTrip.uiState.await("trip creation") { it.createdTripId != null || (!it.submitting && it.formError != null) }
            .createdTripId ?: fail("trip not created: ${newTrip.uiState.value}")

        val tripVm = TripViewModel(erwan.trips, tripId, erwan.userId)
        onMain { tripVm.refresh() }
        val people = tripVm.loaded().trip.participants.associate { it.name to it.id }
        assertEquals(listOf("Erwan", "Noah", "리쥔이"), tripVm.loaded().trip.participants.map { it.name })
        val (e, n, l) = listOf(people.getValue("Erwan"), people.getValue("Noah"), people.getValue("리쥔이"))
        assertTrue(tripVm.loaded().expenses.isEmpty(), "a new trip has no expenses")

        // 4–6. Three equal expenses, with the live preview checked before each save.
        addExpense(erwan, tripId, "30000", "Taxi from the airport", Category.TRANSPORT, payer = null, eachShare = 10_000)
        addExpense(erwan, tripId, "60000", "Black pork dinner", Category.FOOD, payer = n, eachShare = 20_000)
        addExpense(erwan, tripId, "120000", "Hotel, two nights", Category.LODGING, payer = l, eachShare = 40_000)

        // 7. Balances and the category summary.
        onMain { tripVm.refresh() }
        val afterExpenses = tripVm.uiState.await("three expenses on screen") { it.snapshotOrNull()?.expenses?.size == 3 }
            .snapshotOrNull()!!
        assertEquals(210_000, afterExpenses.summary.totalMinor)
        assertEquals(
            listOf(Category.LODGING to 120_000L, Category.FOOD to 60_000L, Category.TRANSPORT to 30_000L),
            afterExpenses.summary.categories.map { it.category to it.totalMinor },
        )
        assertEquals(mapOf(e to -40_000L, n to -10_000L, l to 50_000L), afterExpenses.balances.balances.associate { it.participantId to it.netMinor })

        // 8. Settle up: 2 payments, saves 4 versus the naive 6.
        val plan = afterExpenses.settlement
        // The order follows the participant ids (SPEC 4 tie-break), which are random here.
        assertEquals(setOf(TransferDto(e, l, 40_000), TransferDto(n, l, 10_000)), plan.transfers.toSet())
        assertEquals(6, plan.naiveCount)
        assertEquals(4, plan.savedCount)

        // 10. Mark as paid, twice: the plan shrinks to 1, then everyone is settled.
        markPaid(tripVm, plan.transfers[0], transfersLeft = 1)
        markPaid(tripVm, plan.transfers[1], transfersLeft = 0)
        val settled = tripVm.loaded()
        assertTrue(settled.balances.balances.all { it.netMinor == 0L }, "everyone settled: ${settled.balances}")
        assertEquals(2, settled.payments.size)
        val tripsList = (erwan.trips.trips() as ApiResult.Ok).value
        assertEquals(0, tripsList.single { it.id == tripId }.myNetMinor, "the Trips row says SETTLED")

        // 11. Edit the taxi: EUR 24.00, Percent 50 / 25 / 25 → 45,000 KRW at 1 EUR = 1,875 KRW (live rate).
        val taxi = settled.expenses.single { it.title == "Taxi from the airport" }
        val edit = ExpenseFormViewModel(erwan.trips, tripId, taxi.id, erwan.userId, LocalDate.of(2026, 12, 12), erwan.lastUsed)
        edit.uiState.await("edit form") { it.content is ExpenseFormContent.Ready }
        onMain {
            edit.onCurrencyChange(Currency.EUR)
            edit.onAmountChange("24.00")
            edit.onModeChange(SplitMode.PERCENT)
            edit.onInputChange(e, "50")
            edit.onInputChange(n, "25")
            edit.onInputChange(l, "25")
        }
        val form = edit.uiState.value.content as ExpenseFormContent.Ready
        assertEquals(Remaining(SplitMode.PERCENT, 0), form.form.remaining(form.context), "REMAINING reaches 0 %")
        val preview = assertNotNull(form.form.preview(form.context))
        assertEquals(45_000, preview.baseTotalMinor, "converted total in the form")
        assertEquals(mapOf(e to 22_500L, n to 11_250L, l to 11_250L), preview.baseSharesMinor)
        onMain { edit.save() }
        edit.uiState.await("edit saved") { it.savedId != null || (!it.submitting && it.formError != null) }
        assertNull(edit.uiState.value.formError)
        val stored = (erwan.trips.api.expense(tripId, taxi.id) as ApiResult.Ok).value
        assertEquals(Currency.EUR, stored.currency)
        assertEquals(2_400, stored.amountMinor)
        assertEquals(45_000, stored.baseAmountMinor)
        assertEquals(RateSource.LIVE, stored.rateSource)
        assertEquals(0, BigDecimal(stored.rate).compareTo(BigDecimal(1875)))
        onMain { tripVm.refresh() }
        val afterEdit = tripVm.uiState.await("balances after the edit") {
            it.snapshotOrNull()?.expenses?.any { x -> x.currency == Currency.EUR } == true
        }.snapshotOrNull()!!
        // Settled before; the taxi now weighs 45,000 instead of 30,000, split 50/25/25 instead of equally.
        assertEquals(mapOf(e to 2_500L, n to -1_250L, l to -1_250L), afterEdit.balances.balances.associate { it.participantId to it.netMinor })

        // 12. Another phone joins with the invite code and says "this is me" for 리쥔이.
        val rijun = Device()
        rijun.register("Rijun", "rijun+qa@demo.splittrip")
        val join = JoinViewModel(rijun.trips)
        onMain {
            join.onCodeChange(afterEdit.trip.inviteCode)
            join.findTrip()
        }
        val preview12 = join.uiState.await("join preview") { it.preview != null || (!it.busy && (it.codeError ?: it.formError) != null) }
            .preview ?: fail("no preview: ${join.uiState.value}")
        assertEquals("Jeju weekend", preview12.name)
        assertEquals(listOf("Noah", "리쥔이"), preview12.participants.filter { !it.linked }.map { it.name })
        onMain {
            join.onChoice(JoinChoice.Claim(l))
            join.join()
        }
        assertEquals(tripId, join.uiState.await("joined") { it.joinedTripId != null || (!it.busy && it.formError != null) }.joinedTripId)
        val rijunTrip = TripViewModel(rijun.trips, tripId, rijun.userId)
        onMain { rijunTrip.refresh() }
        rijunTrip.loaded()
        assertEquals(l, (rijunTrip.uiState.value.content as TripContent.Loaded).data.myParticipantId, "리쥔이 is now (you)")
    }

    @Test
    fun `the owner edits and deletes a trip through the app`() = runBlocking<Unit> {
        val erwan = Device()
        erwan.register("Erwan", "erwan+edit@demo.splittrip")
        val create = NewTripViewModel(erwan.trips, ownName = "Erwan")
        onMain {
            create.onNameChange("Jeju")
            create.onNewPersonChange("Noah")
            create.submit()
        }
        val tripId = create.uiState.await("trip creation") { it.createdTripId != null || (!it.submitting && it.formError != null) }
            .createdTripId ?: fail("trip not created: ${create.uiState.value}")
        addExpense(erwan, tripId, "30000", "Taxi from the airport", Category.TRANSPORT, payer = null, eachShare = 15_000, people = 2)

        // Rename and date it; the base currency is refused once money is recorded.
        val edit = TripEdit(tripId, "Jeju", Currency.KRW, startDate = null, endDate = null)
        val locked = NewTripViewModel(erwan.trips, ownName = "Erwan", edit = edit)
        onMain {
            locked.onCurrencyChange(Currency.EUR)
            locked.submit()
        }
        assertEquals(R.string.error_base_currency_locked, locked.uiState.await("locked currency") { !it.submitting }.formError)
        val rename = NewTripViewModel(erwan.trips, ownName = "Erwan", edit = edit)
        onMain {
            rename.onNameChange("Jeju weekend")
            rename.onStartDateChange(LocalDate.of(2026, 12, 12))
            rename.onEndDateChange(LocalDate.of(2026, 12, 15))
            rename.submit()
        }
        assertEquals(tripId, rename.uiState.await("trip saved") { it.createdTripId != null || (!it.submitting && it.formError != null) }.createdTripId)
        val stored = (erwan.trips.api.trip(tripId) as ApiResult.Ok).value
        assertEquals(listOf("Jeju weekend", "2026-12-12", "2026-12-15"), listOf(stored.name, stored.startDate, stored.endDate))
        assertEquals(Currency.KRW, stored.baseCurrency)

        // Delete: the trip and its expense are gone from the list.
        val tripVm = TripViewModel(erwan.trips, tripId, erwan.userId)
        onMain { tripVm.refresh() }
        tripVm.loaded()
        onMain { tripVm.deleteTrip() }
        tripVm.uiState.await("trip deleted") { it.deleted || (!it.busy && it.message != null) }
        assertTrue(tripVm.uiState.value.deleted, "deleted: ${tripVm.uiState.value}")
        assertTrue((erwan.trips.trips() as ApiResult.Ok).value.none { it.id == tripId })
    }

    private suspend fun addExpense(
        device: Device,
        tripId: String,
        amount: String,
        title: String,
        category: Category,
        payer: String?,
        eachShare: Long,
        people: Int = 3,
    ) {
        val vm = ExpenseFormViewModel(device.trips, tripId, null, device.userId, LocalDate.of(2026, 12, 12), device.lastUsed)
        vm.uiState.await("add-expense form") { it.content is ExpenseFormContent.Ready }
        onMain {
            vm.onAmountChange(amount)
            vm.onTitleChange(title)
            vm.onCategoryChange(category)
            payer?.let(vm::onPayerChange)
        }
        val ready = vm.uiState.value.content as ExpenseFormContent.Ready
        assertEquals(Currency.KRW, ready.form.currency, "defaults to the trip currency")
        val preview = assertNotNull(ready.form.preview(ready.context), "live preview for $title")
        assertEquals(people, preview.sharesMinor.size)
        assertTrue(preview.sharesMinor.values.all { it == eachShare }, "equal shares for $title: ${preview.sharesMinor}")
        onMain { vm.save() }
        vm.uiState.await("save of $title") { it.savedId != null || (!it.submitting && it.formError != null) }
        assertNotNull(vm.uiState.value.savedId, "saved $title: ${vm.uiState.value}")
    }

    private suspend fun markPaid(vm: TripViewModel, transfer: TransferDto, transfersLeft: Int) {
        onMain { vm.markPaid(transfer) }
        val state = vm.uiState.await("payment recorded") { !it.busy && it.message != null }
        assertEquals(R.string.payment_recorded, state.message)
        assertEquals(transfersLeft, vm.loaded().settlement.transfers.size)
        onMain { vm.messageShown() }
    }

    private suspend fun TripViewModel.loaded() =
        uiState.await("trip loaded") { it.content !is TripContent.Loading }.snapshotOrNull()
            ?: fail("trip failed to load: ${uiState.value}")

    private fun com.splittrip.app.ui.trip.TripUiState.snapshotOrNull() = (content as? TripContent.Loaded)?.data?.snapshot

    /** ViewModels are called on their main thread, as the UI would. */
    private suspend fun onMain(block: () -> Unit) = withContext(Dispatchers.Main) { block() }

    private suspend fun <T> StateFlow<T>.await(what: String, predicate: (T) -> Boolean): T =
        withTimeoutOrNull(TIMEOUT_MS) { first(predicate) } ?: fail("timed out waiting for $what; last state: $value")

    private companion object {
        const val PASSWORD = "demo-1234"
        const val TIMEOUT_MS = 15_000L

        /** 1 USD = 1,500 KRW and 0.8 EUR, so 1 EUR = 1,875 KRW. */
        val RATES = RateTable(
            asOf = "2026-12-01T00:00:00.000Z",
            perUsd = mapOf(
                Currency.USD to BigDecimal("1"),
                Currency.KRW to BigDecimal("1500"),
                Currency.JPY to BigDecimal("150"),
                Currency.EUR to BigDecimal("0.8"),
                Currency.GBP to BigDecimal("0.75"),
                Currency.CNY to BigDecimal("7.5"),
            ),
        )
    }
}
