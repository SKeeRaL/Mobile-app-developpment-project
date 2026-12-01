package com.splittrip.app.ui.join

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.splittrip.app.R
import com.splittrip.app.ui.components.EmphasisRule
import com.splittrip.app.ui.components.Hairline
import com.splittrip.app.ui.components.LabeledTextField
import com.splittrip.app.ui.components.PrimaryButton
import com.splittrip.app.ui.components.RADIO_SIZE
import com.splittrip.app.ui.components.RadioMark
import com.splittrip.app.ui.components.ScreenHeader
import com.splittrip.app.ui.components.SectionLabel
import com.splittrip.app.ui.components.currentLocale
import com.splittrip.app.ui.format.DateFormat
import com.splittrip.app.ui.theme.Size
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme
import com.splittrip.core.api.JoinPreviewDto
import java.time.LocalDate

@Composable
fun JoinRoute(viewModel: JoinViewModel, today: LocalDate, onBack: () -> Unit, onJoined: (String) -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.joinedTripId) { state.joinedTripId?.let(onJoined) }
    JoinScreen(state, today, onBack, viewModel::onCodeChange, viewModel::onChoice, viewModel::findTrip, viewModel::join)
}

/** SPEC 9 item 8: code first, then "this is me" among the people not yet joined, or "I'm not on the list". */
@Composable
fun JoinScreen(
    state: JoinUiState,
    today: LocalDate,
    onBack: () -> Unit,
    onCodeChange: (String) -> Unit,
    onChoice: (JoinChoice) -> Unit,
    onFind: () -> Unit,
    onJoin: () -> Unit,
) {
    val colors = SplitTripTheme.colors
    Column(Modifier.fillMaxSize().background(colors.paper).safeDrawingPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            ScreenHeader(
                title = stringResource(R.string.join_title),
                label = stringResource(R.string.join_label),
                onBack = onBack,
                titleStyle = SplitTripTheme.type.headline,
            )
            Column(Modifier.padding(horizontal = Space.gutter)) {
                Spacer(Modifier.height(Space.s))
                LabeledTextField(
                    value = state.code,
                    onValueChange = onCodeChange,
                    label = stringResource(R.string.field_join_code),
                    placeholder = stringResource(R.string.field_join_code_hint),
                    error = state.codeError?.let { stringResource(it) },
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Search,
                    onImeAction = onFind,
                )
                state.preview?.let { Preview(it, state.choice, today, onChoice) }
                state.formError?.let {
                    Spacer(Modifier.height(Space.l))
                    Text(
                        stringResource(it),
                        style = SplitTripTheme.type.body,
                        color = colors.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                Spacer(Modifier.height(Space.xl))
            }
        }
        EmphasisRule(Modifier.padding(start = Space.gutter, end = Space.gutter, top = Space.s))
        Column(Modifier.padding(horizontal = Space.gutter, vertical = Space.m)) {
            val preview = state.preview
            when {
                preview == null -> PrimaryButton(stringResource(R.string.join_find), onFind, accent = true, loading = state.busy)
                preview.myParticipantId != null -> PrimaryButton(stringResource(R.string.join_open), onJoin, accent = true)
                else -> PrimaryButton(stringResource(R.string.join_submit), onJoin, accent = true, loading = state.busy)
            }
        }
    }
}

@Composable
private fun Preview(preview: JoinPreviewDto, choice: JoinChoice?, today: LocalDate, onChoice: (JoinChoice) -> Unit) {
    val colors = SplitTripTheme.colors
    val locale = currentLocale()
    val dayMonth = stringResource(R.string.pattern_day_month)
    val dayMonthYear = stringResource(R.string.pattern_day_month_year)
    val dates = remember(locale, dayMonth, dayMonthYear) { DateFormat(dayMonth, dayMonthYear, locale) }
    val people = pluralStringResource(R.plurals.trip_people, preview.participants.size, preview.participants.size)
    val meta = dates.range(preview.startDate, preview.endDate, today)?.let { stringResource(R.string.join_trip_meta, it, people) } ?: people

    Spacer(Modifier.height(Space.xl))
    EmphasisRule()
    Spacer(Modifier.height(Space.l))
    SectionLabel(preview.baseCurrency.name)
    Spacer(Modifier.height(Space.xs))
    Text(preview.name, style = SplitTripTheme.type.title, color = colors.ink)
    Text(meta, style = SplitTripTheme.type.body, color = colors.muted)

    if (preview.myParticipantId != null) {
        Spacer(Modifier.height(Space.l))
        Text(stringResource(R.string.join_already_in), style = SplitTripTheme.type.bodyStrong, color = colors.ink)
        return
    }
    Spacer(Modifier.height(Space.xl))
    SectionLabel(stringResource(R.string.join_who))
    Spacer(Modifier.height(Space.xs))
    Column(Modifier.selectableGroup()) {
        preview.participants.filter { !it.linked }.forEach { person ->
            // The question above already says "who are you": a name alone is the answer, no repeated "This is me".
            ChoiceRow(
                title = person.name,
                subtitle = null,
                selected = choice == JoinChoice.Claim(person.id),
                onClick = { onChoice(JoinChoice.Claim(person.id)) },
            )
        }
        ChoiceRow(
            title = stringResource(R.string.join_new),
            subtitle = stringResource(R.string.join_new_body),
            selected = choice == JoinChoice.New,
            onClick = { onChoice(JoinChoice.New) },
        )
    }
}

/** A radio row: a square mark ([RadioMark]), title and an optional muted line. */
@Composable
private fun ChoiceRow(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    val colors = SplitTripTheme.colors
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = Size.rowMin)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .padding(vertical = Space.m),
            verticalAlignment = if (subtitle == null) Alignment.CenterVertically else Alignment.Top,
        ) {
            // With a description under the title, the mark stays beside the title's first line, not the block's middle.
            val titleLine = with(LocalDensity.current) { SplitTripTheme.type.title.lineHeight.toDp() }
            RadioMark(selected, if (subtitle == null) Modifier else Modifier.padding(top = (titleLine - RADIO_SIZE) / 2))
            Spacer(Modifier.width(Space.l))
            Column {
                Text(title, style = SplitTripTheme.type.title, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, style = SplitTripTheme.type.body, color = colors.muted)
            }
        }
        Hairline()
    }
}
