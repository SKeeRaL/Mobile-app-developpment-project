package com.splittrip.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import com.splittrip.app.ui.theme.Size
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme
import kotlin.math.max

/**
 * DESIGN §2 ListRow: min 64dp, title (`title`) + muted subtitle on the left, a trailing slot (usually [MoneyText]) on
 * the right, hairline below; the whole row is clickable with a `surface` pressed state instead of a ripple.
 * Names wrap to two lines then ellipsise; the trailing amount is never truncated: when it would take more than
 * [TRAILING_MAX_FRACTION] of the width (large font scale, huge amounts) it moves to its own right-aligned line.
 */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = SplitTripTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val click = if (onClick != null) {
        Modifier.clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
    } else {
        Modifier
    }
    Column(modifier.fillMaxWidth().then(click).background(if (pressed) colors.surface else colors.paper)) {
        AdaptiveTrailingLayout(
            Modifier.fillMaxWidth().heightIn(min = Size.rowMin).padding(horizontal = Space.gutter, vertical = Space.m),
            main = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (leading != null) {
                        leading()
                        Spacer(Modifier.width(Space.m))
                    }
                    Column {
                        Text(title, style = SplitTripTheme.type.title, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (subtitle != null) {
                            Text(subtitle, style = SplitTripTheme.type.body, color = colors.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            },
            trailing = trailing,
            // At a large font scale every row stacks, so amounts stay one right-aligned column down the list.
            alwaysStack = isLargeFont(),
        )
        Hairline(Modifier.padding(horizontal = Space.gutter))
    }
}

private const val TRAILING_MAX_FRACTION = 0.45f

/** Main block and trailing block side by side when the trailing block is narrow enough, else stacked (trailing at the end). */
@Composable
private fun AdaptiveTrailingLayout(
    modifier: Modifier,
    main: @Composable () -> Unit,
    trailing: (@Composable () -> Unit)?,
    alwaysStack: Boolean,
) {
    Layout(
        modifier = modifier,
        content = {
            main()
            if (trailing != null) trailing()
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val gap = Space.l.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val trailingPlaceable = measurables.getOrNull(1)?.measure(loose)
        val inline = trailingPlaceable == null ||
            (!alwaysStack && trailingPlaceable.width + gap <= width * TRAILING_MAX_FRACTION)
        if (inline) {
            val trailingWidth = trailingPlaceable?.let { it.width + gap } ?: 0
            val mainPlaceable = measurables[0].measure(loose.copy(maxWidth = (width - trailingWidth).coerceAtLeast(0)))
            val height = max(max(mainPlaceable.height, trailingPlaceable?.height ?: 0), constraints.minHeight)
            layout(width, height) {
                mainPlaceable.placeRelative(0, (height - mainPlaceable.height) / 2)
                trailingPlaceable?.placeRelative(width - trailingPlaceable.width, (height - trailingPlaceable.height) / 2)
            }
        } else {
            val mainPlaceable = measurables[0].measure(Constraints(maxWidth = width))
            val spacing = Space.xs.roundToPx()
            val content = mainPlaceable.height + spacing + trailingPlaceable!!.height
            val height = max(content, constraints.minHeight)
            layout(width, height) {
                mainPlaceable.placeRelative(0, 0)
                trailingPlaceable.placeRelative(width - trailingPlaceable.width, mainPlaceable.height + spacing)
            }
        }
    }
}
