package com.splittrip.app.ui.trips

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.splittrip.app.R
import com.splittrip.app.ui.components.EmphasisRule
import com.splittrip.app.ui.components.EmptyState
import com.splittrip.app.ui.components.ErrorState
import com.splittrip.app.ui.components.InitialsSquare
import com.splittrip.app.ui.components.ListRow
import com.splittrip.app.ui.components.MoneyText
import com.splittrip.app.ui.components.PrimaryButton
import com.splittrip.app.ui.components.ScreenHeader
import com.splittrip.app.ui.components.SectionLabel
import com.splittrip.app.ui.components.SkeletonRows
import com.splittrip.app.ui.components.SplitTripSnackbarHost
import com.splittrip.app.ui.components.TextAction
import com.splittrip.app.ui.components.currentLocale
import com.splittrip.app.ui.components.isLargeFont
import com.splittrip.app.ui.format.DateFormat
import com.splittrip.app.ui.format.MoneyFormat
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme
import com.splittrip.core.api.TripSummaryDto
import java.time.LocalDate

@Composable
fun TripsRoute(
    viewModel: TripsViewModel,
    userName: String,
    today: LocalDate,
    onNewTrip: () -> Unit,
    onJoin: (() -> Unit)?,
    onOpenTrip: ((String) -> Unit)?,
    onProfile: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(state.refreshError) {
        state.refreshError?.let {
            snackbar.showSnackbar(resources.getString(it))
            viewModel.refreshErrorShown()
        }
    }
    TripsScreen(state, userName, today, viewModel::refresh, onNewTrip, onJoin, onOpenTrip, onProfile, snackbar)
}

/** DESIGN §3 Trips: header with the profile square, list of trips with my net, accent *New trip* at the bottom. */
@Composable
fun TripsScreen(
    state: TripsUiState,
    userName: String,
    today: LocalDate,
    onRefresh: () -> Unit,
    onNewTrip: () -> Unit,
    onJoin: (() -> Unit)?,
    onOpenTrip: ((String) -> Unit)?,
    onProfile: () -> Unit,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    val colors = SplitTripTheme.colors
    Column(Modifier.fillMaxSize().background(colors.paper)) {
        ScreenHeader(
            title = stringResource(R.string.trips_title),
            label = stringResource(R.string.trips_label),
            topLevel = true,
            modifier = Modifier.statusBarsPadding(),
            actions = {
                InitialsSquare(userName, onClick = onProfile, contentDescription = stringResource(R.string.trips_profile))
            },
        )
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = onRefresh,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            when (val content = state.content) {
                TripsContent.Loading -> SkeletonRows()
                is TripsContent.Error -> ScrollableBox {
                    ErrorState(
                        title = stringResource(R.string.trips_error_title),
                        message = stringResource(content.message),
                        retryLabel = stringResource(R.string.action_retry),
                        onRetry = onRefresh,
                    )
                }
                TripsContent.Empty -> ScrollableBox {
                    EmptyState(
                        title = stringResource(R.string.trips_empty_title),
                        message = stringResource(R.string.trips_empty_body),
                    )
                }
                is TripsContent.Loaded -> TripList(content.trips, today, onOpenTrip)
            }
            SplitTripSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
        EmphasisRule(Modifier.padding(horizontal = Space.gutter))
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Space.gutter, vertical = Space.m),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PrimaryButton(stringResource(R.string.trips_new), onNewTrip, accent = true)
            if (onJoin != null) TextAction(stringResource(R.string.trips_join), onJoin)
        }
    }
}

/** Pull to refresh needs a scrollable child even for the empty and error states. */
@Composable
private fun ScrollableBox(content: @Composable () -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) { item { content() } }
}

@Composable
private fun TripList(trips: List<TripSummaryDto>, today: LocalDate, onOpenTrip: ((String) -> Unit)?) {
    val locale = currentLocale()
    val dayMonth = stringResource(R.string.pattern_day_month)
    val dayMonthYear = stringResource(R.string.pattern_day_month_year)
    val dates = remember(locale, dayMonth, dayMonthYear) { DateFormat(dayMonth, dayMonthYear, locale) }
    LazyColumn(Modifier.fillMaxSize()) {
        items(trips, key = { it.id }) { trip -> TripRow(trip, dates, today, onOpenTrip) }
        item { Spacer(Modifier.height(Space.xl)) }
    }
}

@Composable
private fun TripRow(trip: TripSummaryDto, dates: DateFormat, today: LocalDate, onOpenTrip: ((String) -> Unit)?) {
    val people = pluralStringResource(R.plurals.trip_people, trip.memberCount, trip.memberCount)
    val range = dates.range(trip.startDate, trip.endDate, today)
    // At a large font scale "dates · people" no longer fits one line: show them as two lines instead of a ragged break.
    val subtitle = when {
        range == null -> people
        isLargeFont() -> stringResource(R.string.trip_subtitle_stacked, range, people)
        else -> stringResource(R.string.trip_subtitle, range, people)
    }
    ListRow(
        title = trip.name,
        subtitle = subtitle,
        onClick = onOpenTrip?.let { open -> { open(trip.id) } },
        trailing = { TripNet(trip) },
    )
}

/** "+₩50,000 / OWED TO YOU", "−₩40,000 / YOU OWE" or "SETTLED", read by TalkBack as one phrase. */
@Composable
private fun TripNet(trip: TripSummaryDto) {
    val words = when {
        trip.myNetMinor > 0 -> stringResource(R.string.trip_owed_to_you)
        trip.myNetMinor < 0 -> stringResource(R.string.trip_you_owe)
        else -> stringResource(R.string.trip_settled)
    }
    val locale = currentLocale()
    // The words carry the direction, so the spoken amount is unsigned (MoneyFormat.number drops the sign).
    val spoken = if (trip.myNetMinor == 0L) {
        words
    } else {
        val amount = MoneyFormat.symbol(trip.baseCurrency) + MoneyFormat.number(trip.myNetMinor, trip.baseCurrency, locale)
        stringResource(R.string.trip_net_spoken, words, amount)
    }
    val colors = SplitTripTheme.colors
    Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.clearAndSetSemantics { contentDescription = spoken },
    ) {
        if (trip.myNetMinor != 0L) {
            MoneyText(trip.myNetMinor, trip.baseCurrency, signed = true, textAlign = TextAlign.End)
        }
        SectionLabel(words, color = if (trip.myNetMinor == 0L) colors.muted else colors.ink)
    }
}
