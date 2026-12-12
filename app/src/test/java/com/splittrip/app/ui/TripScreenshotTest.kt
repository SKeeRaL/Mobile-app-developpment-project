package com.splittrip.app.ui

import androidx.compose.runtime.Composable
import com.splittrip.app.R
import com.splittrip.app.data.TripSnapshot
import com.splittrip.app.testing.ERWAN
import com.splittrip.app.testing.JEJU
import com.splittrip.app.testing.JEJU_DINNER
import com.splittrip.app.testing.JEJU_HOTEL
import com.splittrip.app.testing.JEJU_TAXI
import com.splittrip.app.testing.NOW
import com.splittrip.app.testing.P_ERWAN
import com.splittrip.app.testing.P_NOAH
import com.splittrip.app.testing.P_RIJUN
import com.splittrip.app.ui.trip.TripActions
import com.splittrip.app.ui.trip.TripContent
import com.splittrip.app.ui.trip.TripScreen
import com.splittrip.app.ui.trip.TripTab
import com.splittrip.app.ui.trip.TripUiState
import com.splittrip.app.ui.trip.TripView
import com.splittrip.core.Category
import com.splittrip.core.Currency
import com.splittrip.core.RateSource
import com.splittrip.core.SettlementStrategy
import com.splittrip.core.api.BalanceDto
import com.splittrip.core.api.BalancesResponse
import com.splittrip.core.api.CategoryTotalDto
import com.splittrip.core.api.ParticipantDto
import com.splittrip.core.api.PaymentDto
import com.splittrip.core.api.SettlementDto
import com.splittrip.core.api.SummaryDto
import com.splittrip.core.api.TransferDto
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneOffset

/** DESIGN §6 matrix for the trip screen: the Jeju scenario on every tab, plus a long-name / large-number stress case. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TripScreenshotTest {
    private val today = LocalDate.of(2026, 3, 14)

    /** Jeju with a EUR museum ticket (converted) and Noah's partial payment, so every row type shows. */
    private val jeju = TripSnapshot(
        trip = JEJU,
        expenses = listOf(
            JEJU_HOTEL,
            JEJU_DINNER,
            JEJU_TAXI.copy(id = "e4", title = "Museum tickets", category = Category.ACTIVITY, currency = Currency.EUR,
                amountMinor = 2_400, rate = "1475.5", rateSource = RateSource.LIVE, baseAmountMinor = 35_412, spentOn = "2026-03-14"),
            JEJU_TAXI,
        ),
        balances = BalancesResponse(
            Currency.KRW,
            listOf(BalanceDto(P_ERWAN, "Erwan", -40_000), BalanceDto(P_NOAH, "Noah", -10_000), BalanceDto(P_RIJUN, "리쥔이", 50_000)),
        ),
        settlement = SettlementDto(
            Currency.KRW, SettlementStrategy.OPTIMAL,
            listOf(TransferDto(P_ERWAN, P_RIJUN, 40_000), TransferDto(P_NOAH, P_RIJUN, 10_000)), naiveCount = 6, savedCount = 4,
        ),
        payments = listOf(PaymentDto("pay1", "t1", P_NOAH, P_RIJUN, 5_000, null, ERWAN.id, NOW)),
        summary = SummaryDto(
            Currency.KRW, 245_412,
            listOf(
                CategoryTotalDto(Category.LODGING, 120_000), CategoryTotalDto(Category.FOOD, 60_000),
                CategoryTotalDto(Category.ACTIVITY, 35_412), CategoryTotalDto(Category.TRANSPORT, 30_000),
            ),
        ),
    )

    private val longName = "Maximilian Alexander von Hohenzollern-Sigmaringen"
    private val stress = jeju.copy(
        trip = JEJU.copy(
            name = "Graduation trip across the whole of Kyushu with the entire department",
            baseCurrency = Currency.JPY,
            participants = JEJU.participants + ParticipantDto("d4", longName),
        ),
        expenses = listOf(
            JEJU_HOTEL.copy(title = "Ryokan with private onsen for the whole group, three nights, breakfast and dinner included",
                currency = Currency.JPY, amountMinor = 987_654_321_000, baseAmountMinor = 987_654_321_000, paidByParticipantId = "d4"),
        ),
        balances = BalancesResponse(
            Currency.JPY,
            listOf(
                BalanceDto(P_ERWAN, "Erwan", -246_913_580_250), BalanceDto(P_NOAH, "Noah", -246_913_580_250),
                BalanceDto(P_RIJUN, "리쥔이", -246_913_580_250), BalanceDto("d4", longName, 740_740_740_750),
            ),
        ),
        settlement = SettlementDto(
            Currency.JPY, SettlementStrategy.OPTIMAL,
            listOf(TransferDto(P_ERWAN, "d4", 246_913_580_250), TransferDto(P_NOAH, "d4", 246_913_580_250)), 3, 1,
        ),
        payments = emptyList(),
        summary = SummaryDto(Currency.JPY, 987_654_321_000, listOf(CategoryTotalDto(Category.LODGING, 987_654_321_000))),
    )

    private val actions = TripActions({}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }, {}, {}, {}, { _, _ -> }, {}, {}, {}, {})

    @Composable
    private fun Trip(snapshot: TripSnapshot, tab: TripTab, userId: String = ERWAN.id) = TripScreen(
        state = TripUiState(TripContent.Loaded(TripView(snapshot, userId)), tab = tab),
        today = today,
        zone = ZoneOffset.UTC,
        actions = actions,
    )

    @Test
    fun expenses() = Screenshots.matrix("trip_expenses", listOf(Device.PHONE, Device.SMALL)) { Trip(jeju, TripTab.EXPENSES) }

    @Test
    fun balances() = Screenshots.matrix("trip_balances", listOf(Device.PHONE, Device.SMALL)) { Trip(jeju, TripTab.BALANCES) }

    @Test
    fun settle() {
        Screenshots.matrix("trip_settle", listOf(Device.PHONE, Device.SMALL)) { Trip(jeju, TripTab.SETTLE) }
        // The whole tab, payment history included, for the demo's fallback images (DEMO_SCRIPT.md).
        Screenshots.capture("trip_settle", dark = false, fontScale = 1.0f, device = Device.TALL) { Trip(jeju, TripTab.SETTLE) }
    }

    @Test
    fun people() {
        Screenshots.matrix("trip_people") { Trip(jeju, TripTab.PEOPLE) }
        // The whole tab, down to the owner's *Edit trip* / *Delete trip*.
        Screenshots.capture("trip_people", dark = false, fontScale = 1.0f, device = Device.TALL) { Trip(jeju, TripTab.PEOPLE) }
    }

    @Test
    fun translated() {
        for (tab in TripTab.entries) {
            Screenshots.translated("trip_${tab.name.lowercase()}") { Trip(jeju, tab) }
        }
    }

    @Test
    fun stress() {
        for (tab in TripTab.entries) {
            Screenshots.capture("trip_stress_${tab.name.lowercase()}", dark = false, fontScale = 1.5f) { Trip(stress, tab) }
        }
    }

    @Test
    fun states() {
        val empty = jeju.copy(
            expenses = emptyList(), payments = emptyList(),
            balances = BalancesResponse(Currency.KRW, jeju.balances.balances.map { it.copy(netMinor = 0) }),
            settlement = SettlementDto(Currency.KRW, SettlementStrategy.OPTIMAL, emptyList(), 0, 0),
            summary = SummaryDto(Currency.KRW, 0, emptyList()),
        )
        Screenshots.capture("trip_expenses_empty", dark = false, fontScale = 1.0f) { Trip(empty, TripTab.EXPENSES) }
        val settled = jeju.copy(
            balances = BalancesResponse(Currency.KRW, jeju.balances.balances.map { it.copy(netMinor = 0) }),
            settlement = SettlementDto(Currency.KRW, SettlementStrategy.OPTIMAL, emptyList(), 6, 0),
        )
        Screenshots.capture("trip_settle_settled", dark = true, fontScale = 1.0f) { Trip(settled, TripTab.SETTLE) }
        Screenshots.capture("trip_error", dark = false, fontScale = 1.0f) {
            TripScreen(TripUiState(TripContent.Error(R.string.error_network)), today, ZoneOffset.UTC, actions)
        }
        Screenshots.capture("trip_not_found", dark = true, fontScale = 1.0f) {
            TripScreen(TripUiState(TripContent.Error(R.string.error_not_found, retryable = false)), today, ZoneOffset.UTC, actions)
        }
    }
}
