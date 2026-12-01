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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.splittrip.app.ui.theme.Shapes
import com.splittrip.app.ui.theme.Size
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme
import kotlin.math.roundToInt

/**
 * Font scale from which rows and fields stack (list rows, balance rows, date fields). Tabs and the segmented control
 * do not use it: they measure their labels.
 */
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
    val style = SplitTripTheme.type.bodyStrong
    val lineHeight = chipLineHeight(style)
    Box(
        modifier.heightIn(min = Size.touch).then(interaction),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .padding(vertical = (Size.touch - Size.chip) / 2)
                .heightIn(min = Size.chip)
                .widthIn(min = Size.touch)
                .background(if (selected) colors.ink else colors.paper)
                .border(Size.hairline, if (selected) colors.ink else colors.muted)
                .padding(horizontal = Space.m, vertical = Space.s),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.heightIn(min = lineHeight), contentAlignment = Alignment.Center) {
                Text(
                    text = text,
                    style = style,
                    color = if (selected) colors.paper else colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * The height of one chip line that mixes Latin and Hangul: Hangul falls back to a font with taller metrics than Archivo,
 * so every chip reserves this height and all chips are equally tall whatever their script, on every screen (D-050).
 * Not `Modifier.fillMaxRowHeight()`: inside a FlowRow it makes items shrink to the space left instead of wrapping.
 */
@Composable
private fun chipLineHeight(style: TextStyle): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(measurer, style, density) {
        with(density) { measurer.measure("Ag한", style, maxLines = 1).size.height.toDp() }
    }
}

/** Side of [RadioMark]. */
val RADIO_SIZE = 20.dp

/**
 * The mark of a radio row: a 20dp hairline square (square like the chips, no circle), with an accent square inside when
 * selected (DESIGN §1: accent is the colour of a checked control). The ink border keeps it visible on both themes.
 */
@Composable
fun RadioMark(selected: Boolean, modifier: Modifier = Modifier) {
    val colors = SplitTripTheme.colors
    Box(modifier.size(RADIO_SIZE).border(Size.hairline, colors.ink).padding(4.dp).background(if (selected) colors.accent else colors.paper))
}

/**
 * DESIGN §2 segmented control (split modes): equal cells, 1dp border, selected cell ink fill. When the widest label does
 * not fit an equal cell (measured: large font, small screen, long translation), the cells form a 2-column grid so that
 * no label is truncated.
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
    val texts = options.map { label(it) }
    val measurer = rememberTextMeasurer()
    val style = SplitTripTheme.type.bodyStrong
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val widest = remember(texts, style, density) {
            texts.maxOfOrNull { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width } ?: 0
        }
        val cell = with(density) { (maxWidth - Size.hairline * (options.size + 1)) / options.size.coerceAtLeast(1) - Space.xs * 2 }
        val oneRow = with(density) { widest <= cell.roundToPx() }
        SegmentedRows(if (oneRow) listOf(options) else options.chunked(2), selected, onSelect, label)
    }
}

@Composable
private fun <T> SegmentedRows(rows: List<List<T>>, selected: T, onSelect: (T) -> Unit, label: @Composable (T) -> String) {
    val colors = SplitTripTheme.colors
    Column(Modifier.fillMaxWidth().border(Size.hairline, colors.ink, Shapes.control).selectableGroup()) {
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
 * width inside the gutters when their labels fit with a gap between them (measured, so a small screen, a large font or a
 * longer translation all work); otherwise they scroll, starting at the first tab, and scroll only as far as needed to
 * show the selected label whole inside the gutters (D-061).
 */
@Composable
fun TextTabs(titles: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val style = tabLabelStyle()
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val available = with(density) { (maxWidth - Space.gutter * 2).roundToPx() }
        val widths = remember(titles, style, density) {
            titles.map { measurer.measure(it.uppercase(), style, maxLines = 1, softWrap = false).size.width }
        }
        val gap = with(density) { Space.l.roundToPx() }
        val gaps = gap * (titles.size - 1).coerceAtLeast(0)
        // Equal cells when the widest label fits one with a gap; spread out when only the total fits; else scroll.
        val equalCells = titles.isNotEmpty() && (widths.max() + gap) * titles.size - gap <= available
        val scrolls = widths.sum() + gaps > available
        val scroll = rememberScrollState()
        val starts = remember(titles.size) { mutableStateListOf(*Array<Int?>(titles.size) { null }) }
        val cellWidths = remember(titles.size) { mutableStateListOf(*Array<Int?>(titles.size) { null }) }
        if (scrolls) {
            val start = starts.getOrNull(selectedIndex)
            val cell = cellWidths.getOrNull(selectedIndex)
            val viewport = with(density) { maxWidth.roundToPx() }
            val gutterPx = with(density) { Space.gutter.roundToPx() }
            // Positions are measured inside the row's gutter padding: at scroll `s` a tab starting at `start` is drawn
            // at `start - s + gutter`, and its label (the cell minus its end gutter) ends at `start + cell - s`.
            // Keyed on the measured position too: before the first layout there is nothing to scroll to.
            LaunchedEffect(selectedIndex, start, cell, scroll.maxValue) {
                if (start != null && cell != null) {
                    val leastScroll = start + cell + gutterPx - viewport
                    val target = if (leastScroll > start) start else scroll.value.coerceIn(leastScroll, start)
                    scroll.animateScrollTo(target.coerceIn(0, scroll.maxValue))
                }
            }
        }
        Column(Modifier.fillMaxWidth()) {
            // A scrolling row runs to the screen edges with the gutter as content padding, like the category filter
            // chips: the next tab always peeks by at least the gutter instead of a sliver cut at the gutter (D-051).
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(if (scrolls) Modifier.horizontalScroll(scroll) else Modifier)
                    .padding(horizontal = Space.gutter)
                    .selectableGroup(),
                horizontalArrangement = if (!scrolls && !equalCells) Arrangement.SpaceBetween else Arrangement.Start,
            ) {
                titles.forEachIndexed { index, title ->
                    val tabModifier = if (equalCells) Modifier.weight(1f) else Modifier.width(IntrinsicSize.Max)
                    Tab(
                        title = title,
                        selected = index == selectedIndex,
                        onClick = { onSelect(index) },
                        modifier = tabModifier.onGloballyPositioned {
                            starts[index] = it.positionInParent().x.roundToInt()
                            cellWidths[index] = it.size.width
                        },
                        padded = scrolls,
                    )
                }
            }
            Hairline(Modifier.padding(horizontal = Space.gutter))
        }
    }
}

@Composable
private fun tabLabelStyle(): TextStyle = SplitTripTheme.type.label.let { it.copy(letterSpacing = it.letterSpacing * 0.5f) }

@Composable
private fun Tab(title: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier, padded: Boolean) {
    val colors = SplitTripTheme.colors
    Box(
        modifier
            .heightIn(min = Size.touch)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            // Scrolling tabs are a gutter apart, so the label after the last fully visible one starts in the margin.
            .padding(end = if (padded) Space.gutter else 0.dp),
    ) {
        // The underline is as wide as the label, not the whole cell.
        Column(Modifier.width(IntrinsicSize.Max)) {
            Box(Modifier.heightIn(min = Size.touch - Size.emphasisRule), contentAlignment = Alignment.CenterStart) {
                Text(
                    text = title.uppercase(),
                    style = tabLabelStyle(),
                    color = if (selected) colors.ink else colors.muted,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Rule(Size.emphasisRule, if (selected) colors.accent else colors.paper)
        }
    }
}
