package com.splittrip.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.splittrip.app.ui.theme.OnAccent
import com.splittrip.app.ui.theme.Shapes
import com.splittrip.app.ui.theme.Size
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme

/**
 * Filled button, 52dp, radius 2dp, `bodyStrong`, full width. Ink fill by default; [accent] is reserved for the single
 * hero action of a screen (DESIGN §1: one accent-filled button per screen at most). [loading] keeps the label hidden
 * behind a small spinner and disables the button.
 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val colors = SplitTripTheme.colors
    val container = if (accent) colors.accent else colors.ink
    val content = if (accent) OnAccent else colors.paper
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        // While loading only a spinner is drawn; the label stays available to TalkBack.
        modifier = modifier
            .fillMaxWidth()
            .height(Size.button)
            .then(if (loading) Modifier.semantics { contentDescription = text } else Modifier),
        shape = Shapes.control,
        contentPadding = PaddingValues(horizontal = Space.l),
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = content,
            disabledContainerColor = if (loading) container else colors.surface,
            disabledContentColor = if (loading) content else colors.muted,
        ),
        elevation = null,
    ) {
        if (loading && SplitTripTheme.reducedMotion) {
            // A still three-quarter ring: the same "working" shape without the spin (system animations removed). Its
            // semantics stay "in progress", never the 75 % the drawing uses.
            CircularProgressIndicator(
                progress = { STILL_PROGRESS },
                modifier = Modifier.size(20.dp).clearAndSetSemantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate },
                color = content,
                strokeWidth = 2.dp,
                trackColor = Color.Transparent,
            )
        } else if (loading) {
            CircularProgressIndicator(Modifier.size(20.dp), color = content, strokeWidth = 2.dp)
        } else {
            Text(text, style = SplitTripTheme.type.bodyStrong, textAlign = TextAlign.Center)
        }
    }
}

private const val STILL_PROGRESS = 0.75f

/** 1dp ink outline, same metrics as [PrimaryButton]. */
@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = SplitTripTheme.colors
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().height(Size.button),
        shape = Shapes.control,
        border = BorderStroke(Size.hairline, if (enabled) colors.ink else colors.rule),
        contentPadding = PaddingValues(horizontal = Space.l),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Color.Transparent,
            contentColor = colors.ink,
            disabledContentColor = colors.muted,
        ),
    ) {
        Text(text, style = SplitTripTheme.type.bodyStrong, textAlign = TextAlign.Center)
    }
}

/**
 * Text action in `accentText` ("Mark as paid", "Join with a code"); [destructive] uses `error` (delete, remove).
 * [alignToGutter] shifts the button by its inner padding so that its text starts on the screen gutter like other text.
 */
@Composable
fun TextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    destructive: Boolean = false,
    enabled: Boolean = true,
    alignToGutter: Boolean = false,
) {
    val colors = SplitTripTheme.colors
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .then(if (alignToGutter) Modifier.offset(x = -Space.s) else Modifier)
            .defaultMinSize(minHeight = Size.touch),
        shape = Shapes.control,
        contentPadding = PaddingValues(horizontal = Space.s),
        colors = ButtonDefaults.textButtonColors(
            contentColor = if (destructive) colors.error else colors.accentText,
            disabledContentColor = colors.muted,
        ),
    ) {
        Text(text, style = SplitTripTheme.type.bodyStrong)
    }
}
