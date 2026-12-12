package com.splittrip.app.ui.trip

import android.content.ClipData
import android.content.Intent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.splittrip.app.R
import com.splittrip.app.ui.components.EmphasisRule
import com.splittrip.app.ui.components.ErrorState
import com.splittrip.app.ui.components.PrimaryButton
import com.splittrip.app.ui.components.ScreenHeader
import com.splittrip.app.ui.components.SecondaryButton
import com.splittrip.app.ui.components.SkeletonRows
import com.splittrip.app.ui.components.SplitTripSnackbarHost
import com.splittrip.app.ui.components.TextTabs
import com.splittrip.app.ui.theme.Motion
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme
import com.splittrip.app.ui.trips.TripEdit
import com.splittrip.core.Category
import com.splittrip.core.api.TransferDto
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun TripRoute(
    viewModel: TripViewModel,
    today: LocalDate,
    zone: ZoneId,
    onBack: () -> Unit,
    onAddExpense: () -> Unit,
    onOpenExpense: (String) -> Unit,
    onEditTrip: (TripEdit) -> Unit,
    onDeleted: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.deleted) { if (state.deleted) onDeleted() }
    // Coming back from Add expense or Expense detail shows the new numbers.
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(state.message) {
        state.message?.let {
            viewModel.messageShown()
            snackbar.showSnackbar(resources.getString(it))
        }
    }
    val share = { text: String, chooserTitle: String ->
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(send, chooserTitle))
    }
    TripScreen(
        state = state,
        today = today,
        zone = zone,
        snackbar = snackbar,
        actions = TripActions(
            onBack = onBack,
            onRefresh = viewModel::refresh,
            onSelectTab = viewModel::selectTab,
            onFilter = viewModel::filterCategory,
            onAddExpense = onAddExpense,
            onOpenExpense = onOpenExpense,
            onMarkPaid = viewModel::markPaid,
            onDeletePayment = viewModel::deletePayment,
            onShare = share,
            onCopyCode = { code ->
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(resources.getString(R.string.people_invite_label), code)))
                    snackbar.showSnackbar(resources.getString(R.string.people_invite_copied))
                }
            },
            onRotateCode = viewModel::rotateInviteCode,
            onAddPerson = viewModel::addPerson,
            onRenamePerson = viewModel::renamePerson,
            onRemovePerson = viewModel::removePerson,
            onClearPersonError = viewModel::clearPersonError,
            onEditTrip = onEditTrip,
            onDeleteTrip = viewModel::deleteTrip,
        ),
    )
}

class TripActions(
    val onBack: () -> Unit,
    val onRefresh: () -> Unit,
    val onSelectTab: (TripTab) -> Unit,
    val onFilter: (Category?) -> Unit,
    val onAddExpense: () -> Unit,
    val onOpenExpense: (String) -> Unit,
    val onMarkPaid: (TransferDto) -> Unit,
    val onDeletePayment: (String) -> Unit,
    /** (text, chooser title): the system share sheet. */
    val onShare: (String, String) -> Unit,
    val onCopyCode: (String) -> Unit,
    val onRotateCode: () -> Unit,
    val onAddPerson: (String) -> Unit,
    val onRenamePerson: (String, String) -> Unit,
    val onRemovePerson: (String) -> Unit,
    val onClearPersonError: () -> Unit,
    /** Owner only: the trip as shown, to prefill the edit form. */
    val onEditTrip: (TripEdit) -> Unit,
    val onDeleteTrip: () -> Unit,
)

/** Content on its way out of a cross-fade: hidden from accessibility, and every pointer event is eaten before it. */
private fun Modifier.outgoing(): Modifier = clearAndSetSemantics { }.pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
    }
}

/**
 * SPEC 9 item 5: the trip with its four tabs. Each tab is a list under the same header; Expenses pins the accent
 * *Add expense* at the bottom, Settle up pins *Share plan* (DESIGN §3).
 */
@Composable
fun TripScreen(
    state: TripUiState,
    today: LocalDate,
    zone: ZoneId,
    actions: TripActions,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    val colors = SplitTripTheme.colors
    val loaded = (state.content as? TripContent.Loaded)?.data
    Column(Modifier.fillMaxSize().background(colors.paper).safeDrawingPadding()) {
        // DESIGN §4: a long trip name takes at most 2 lines, so the tabs and the content keep the screen.
        // Loading or error: the label "TRIP" only; the skeleton or the error headline takes the title's place.
        ScreenHeader(
            title = loaded?.trip?.name,
            label = loaded?.let { stringResource(R.string.trip_label, it.trip.baseCurrency.name) }
                ?: stringResource(R.string.trip_title_unloaded),
            onBack = actions.onBack,
            titleStyle = SplitTripTheme.type.headline,
            titleMaxLines = 2,
        )
        // No tabs before there is something to switch between: loading and error states sit right under the header.
        if (loaded != null) {
            val tabs = TripTab.entries
            TextTabs(
                titles = tabs.map { stringResource(it.titleRes()) },
                selectedIndex = tabs.indexOf(state.tab),
                onSelect = { actions.onSelectTab(tabs[it]) },
            )
        }
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = actions.onRefresh,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            when (val content = state.content) {
                TripContent.Loading -> SkeletonRows()
                is TripContent.Error -> LazyColumn(Modifier.fillMaxSize()) {
                    item {
                        // Retrying cannot help after 404/403: the trip is gone or the user was removed, so say that.
                        ErrorState(
                            title = stringResource(if (content.retryable) R.string.trip_error_title else R.string.trip_gone_title),
                            message = stringResource(if (content.retryable) content.message else R.string.trip_gone_message),
                            retryLabel = stringResource(if (content.retryable) R.string.action_retry else R.string.action_go_back),
                            onRetry = if (content.retryable) actions.onRefresh else actions.onBack,
                        )
                    }
                }
                // DESIGN §1: switching tabs is a 150 ms cross-fade (instant when the system removes animations).
                is TripContent.Loaded -> Crossfade(
                    targetState = state.tab,
                    animationSpec = if (SplitTripTheme.reducedMotion) snap() else tween(Motion.SHORT_MS, easing = Motion.EaseOut),
                    label = "trip-tab",
                ) { tab ->
                    // The tab being left is only a picture while it fades: no taps, nothing for TalkBack to focus.
                    Box(if (tab == state.tab) Modifier else Modifier.outgoing()) {
                        when (tab) {
                            TripTab.EXPENSES -> ExpensesTab(content.data, state.categoryFilter, today, actions)
                            TripTab.BALANCES -> BalancesTab(content.data)
                            TripTab.SETTLE -> SettleTab(content.data, state.locked, today, zone, actions)
                            TripTab.PEOPLE -> PeopleTab(content.data, state, actions)
                        }
                    }
                }
            }
            SplitTripSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
        if (loaded != null) BottomAction(state.tab, loaded, actions)
    }
}

@Composable
private fun BottomAction(tab: TripTab, data: TripView, actions: TripActions) {
    when (tab) {
        TripTab.EXPENSES -> BottomBar {
            PrimaryButton(stringResource(R.string.expenses_add), actions.onAddExpense, accent = true)
        }
        TripTab.SETTLE -> if (data.snapshot.settlement.transfers.isNotEmpty()) {
            val text = sharePlanText(data)
            val chooser = stringResource(R.string.settle_share_chooser)
            BottomBar { SecondaryButton(stringResource(R.string.settle_share), { actions.onShare(text, chooser) }) }
        }
        TripTab.BALANCES, TripTab.PEOPLE -> Unit
    }
}

/** The pinned action area of DESIGN §3: an inset 2dp ink rule, then the action (D-042). */
@Composable
private fun BottomBar(content: @Composable () -> Unit) {
    EmphasisRule(Modifier.padding(horizontal = Space.gutter))
    Column(Modifier.padding(horizontal = Space.gutter, vertical = Space.m)) { content() }
}

private fun TripTab.titleRes(): Int = when (this) {
    TripTab.EXPENSES -> R.string.tab_expenses
    TripTab.BALANCES -> R.string.tab_balances
    TripTab.SETTLE -> R.string.tab_settle
    TripTab.PEOPLE -> R.string.tab_people
}
