package com.splittrip.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.splittrip.app.ui.theme.Shapes
import com.splittrip.app.ui.theme.Size
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme

/** Font scale from which compact controls switch to a roomier layout (segmented grid, scrolling tabs, stacked fields). */
const val LARGE_FONT_SCALE = 1.3f

@Composable
fun isLargeFont(): Boolean = LocalDensity.current.fontScale >= LARGE_FONT_SCALE

/**
 * DESIGN §2 Chip: square corners, 1dp border, 40dp high inside a 48dp touch area; selected = ink fill. The unselected
 * border is `muted`, not `rule`, so the chip outline keeps ≥ 3:1 contrast (DECISIONS D-042).
 * [multiSelect] chips are toggles (participants), otherwise radio-like (category, payer).
 */
@Composable
fun SelectChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    multiSelect: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = SplitTripTheme.colors
    val interaction = if (multiSelect) {
        Modifier.toggleable(value = selected, enabled = enabled, role = Role.Checkbox, onValueChange = { onClick() })
    } else {
        Modifier.selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    }
    Box(
        modifier.heightIn(min = Size.touch).then(interaction),
        contentAlignment = Alignment.Center,
    ) {
        // The visible chip fills its touch box minus 4dp above and below, so a row that gives every chip the height of
        // the tallest one (`Modifier.fillMaxRowHeight()` in a FlowRow) also draws them equally tall: Hangul falls back to
        // a font with taller metrics than Archivo.
        Box(
            Modifier
                .fillMaxHeight()
                .padding(vertical = (Size.touch - Size.chip) / 2)
                .heightIn(min = Size.chip)
                .widthIn(min = Size.touch)
                .background(if (selected) colors.ink else colors.paper)
                .border(Size.hairline, if (selected) colors.ink else colors.muted)
                .padding(horizontal = Space.m, vertical = Space.s),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = SplitTripTheme.type.bodyStrong,
                color = if (selected) colors.paper else colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The mark of a radio row: a 20dp hairline square, filled with ink when selected (square like the chips, no circle). */
@Composable
fun RadioMark(selected: Boolean, modifier: Modifier = Modifier) {
    val colors = SplitTripTheme.colors
    Box(modifier.size(20.dp).border(Size.hairline, colors.ink).padding(4.dp).background(if (selected) colors.ink else colors.paper))
}

/**
 * DESIGN §2 segmented control (split modes): equal cells, 1dp border, selected cell ink fill. With a large font scale
 * the cells form a 2-column grid so that no label is truncated.
 */
@Composable
fun <T> SegmentedControl(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
) {
    val colors = SplitTripTheme.colors
    val rows = if (isLargeFont()) options.chunked(2) else listOf(options)
    Column(modifier.fillMaxWidth().border(Size.hairline, colors.ink, Shapes.control).selectableGroup()) {
        rows.forEachIndexed { rowIndex, row ->
            if (rowIndex > 0) Box(Modifier.fillMaxWidth().height(Size.hairline).background(colors.ink))
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                row.forEachIndexed { index, option ->
                    val isSelected = option == selected
                    Box(
                        Modifier
                            .weight(1f)
                            .heightIn(min = Size.touch)
                            .background(if (isSelected) colors.ink else colors.paper)
                            .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(option) }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label(option),
                            style = SplitTripTheme.type.bodyStrong,
                            color = if (isSelected) colors.paper else colors.ink,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = Space.xs, vertical = Space.s),
                        )
                    }
                    if (index < row.lastIndex) {
                        Box(Modifier.width(Size.hairline).fillMaxHeight().background(colors.ink))
                    }
                }
            }
        }
    }
}

/**
 * DESIGN §2 tabs: `label`-style text tabs with a 2dp accent underline on the selected one; no pills. The tabs share the
 * width inside the gutters; with a large font scale they scroll and the selected tab is kept in view.
 */
@Composable
fun TextTabs(titles: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val large = isLargeFont()
    val scroll = rememberScrollState()
    val requesters = remember(titles.size) { List(titles.size) { BringIntoViewRequester() } }
    if (large) {
        LaunchedEffect(selectedIndex) { requesters.getOrNull(selectedIndex)?.bringIntoView() }
    }
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (large) Modifier.horizontalScroll(scroll) else Modifier)
                .padding(horizontal = Space.gutter)
                .selectableGroup(),
        ) {
            titles.forEachIndexed { index, title ->
                val tabModifier = if (large) Modifier.width(IntrinsicSize.Max) else Modifier.weight(1f)
                Tab(
                    title = title,
                    selected = index == selectedIndex,
                    onClick = { onSelect(index) },
                    modifier = tabModifier.bringIntoViewRequester(requesters[index]),
                    padded = large,
                )
            }
        }
        Hairline(Modifier.padding(horizontal = Space.gutter))
    }
}

@Composable
private fun Tab(title: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier, padded: Boolean) {
    val colors = SplitTripTheme.colors
    Box(
        modifier
            .heightIn(min = Size.touch)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(end = if (padded) Space.l else 0.dp),
    ) {
        // The underline is as wide as the label, not the whole cell.
        Column(Modifier.width(IntrinsicSize.Max)) {
            Box(Modifier.heightIn(min = Size.touch - Size.emphasisRule), contentAlignment = Alignment.CenterStart) {
                Text(
                    text = title.uppercase(),
                    style = SplitTripTheme.type.label.copy(letterSpacing = 0.05.em),
                    color = if (selected) colors.ink else colors.muted,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Rule(Size.emphasisRule, if (selected) colors.accent else colors.paper)
        }
    }
}
