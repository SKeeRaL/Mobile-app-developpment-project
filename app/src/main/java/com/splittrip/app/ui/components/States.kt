package com.splittrip.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.splittrip.app.ui.theme.Size
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme

/**
 * DESIGN §2 EmptyState: the single geometric mark (a square split diagonally, half accent), one `headline` sentence,
 * one `muted` line, one button. Left-aligned like the rest of the app. Also used for error states with a retry.
 */
@Composable
fun EmptyState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    showMark: Boolean = true,
) {
    val colors = SplitTripTheme.colors
    Column(modifier.fillMaxWidth().padding(horizontal = Space.gutter, vertical = Space.xxl)) {
        if (showMark) {
            SplitMark(Modifier.size(40.dp))
            Spacer(Modifier.height(Space.xl))
        }
        Text(title, style = SplitTripTheme.type.headline, color = colors.ink)
        Spacer(Modifier.height(Space.s))
        Text(message, style = SplitTripTheme.type.body, color = colors.muted)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(Space.xl))
            SecondaryButton(actionLabel, onAction)
        }
    }
}

/** Error state: what happened and what to do, plus a retry button (DESIGN §4 tone). Announced by TalkBack. */
@Composable
fun ErrorState(title: String, message: String, retryLabel: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    EmptyState(
        title = title,
        message = message,
        actionLabel = retryLabel,
        onAction = onRetry,
        showMark = false,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** The app's only illustration: a hairline square split by its diagonal, the lower half in accent. */
@Composable
fun SplitMark(modifier: Modifier = Modifier) {
    val colors = SplitTripTheme.colors
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val half = Path().apply {
            moveTo(0f, h)
            lineTo(w, 0f)
            lineTo(w, h)
            close()
        }
        drawPath(half, colors.accent)
        drawRect(colors.ink, style = Stroke(width = 1.5.dp.toPx()), topLeft = Offset.Zero, size = size)
    }
}

/**
 * Thin 2dp indeterminate line under a header (DESIGN §2 skeleton loading). With the system's animations removed it
 * stands still: a third of the line in ink on the `rule` track, still announced as "in progress" by TalkBack.
 */
@Composable
fun LoadingLine(modifier: Modifier = Modifier) {
    val colors = SplitTripTheme.colors
    if (SplitTripTheme.reducedMotion) {
        Box(
            modifier
                .fillMaxWidth()
                .height(Size.emphasisRule)
                .background(colors.rule)
                .semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate },
        ) {
            Spacer(Modifier.fillMaxWidth(STILL_FRACTION).height(Size.emphasisRule).background(colors.ink))
        }
        return
    }
    LinearProgressIndicator(
        modifier = modifier.fillMaxWidth().height(Size.emphasisRule),
        color = colors.ink,
        trackColor = colors.rule,
        gapSize = 0.dp,
    )
}

private const val STILL_FRACTION = 1f / 3f

/** A `surface` placeholder rectangle (no shimmer); the caller decides its width. */
@Composable
fun SkeletonBlock(height: Dp, modifier: Modifier = Modifier) {
    Spacer(modifier.height(height).background(SplitTripTheme.colors.surface))
}

/** Skeleton for a list of rows while the first load is running. */
@Composable
fun SkeletonRows(modifier: Modifier = Modifier, count: Int = 4) {
    Column(modifier.fillMaxWidth().padding(horizontal = Space.gutter)) {
        repeat(count) {
            Row(Modifier.fillMaxWidth().padding(vertical = Space.l), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    SkeletonBlock(20.dp, Modifier.fillMaxWidth().padding(end = 48.dp))
                    Spacer(Modifier.height(Space.s))
                    SkeletonBlock(16.dp, Modifier.fillMaxWidth().padding(end = 96.dp))
                }
                Spacer(Modifier.width(Space.l))
                // Placeholder for the trailing amount, so the layout does not jump when the data arrives.
                SkeletonBlock(20.dp, Modifier.width(96.dp))
            }
            Hairline()
        }
    }
}
