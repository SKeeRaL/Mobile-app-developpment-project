package com.splittrip.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import com.splittrip.app.ui.theme.Shapes
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme

/**
 * DESIGN §2 dialog: paper background, square corners, 2dp ink rule on top, plain text buttons.
 * [destructive] shows the confirm action in `error` (delete, remove). [spokenMessage] is what TalkBack reads instead of
 * [message] when they differ (amounts as words, see `spokenMoney`).
 */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    dismissLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    spokenMessage: String? = null,
) {
    Dialog(onDismissRequest = onDismiss) {
        DialogPanel(title, message, spokenMessage = spokenMessage) {
            TextAction(dismissLabel, onDismiss)
            TextAction(confirmLabel, onConfirm, destructive = destructive)
        }
    }
}

/**
 * The dialog body without the window, so that it can be rendered in screenshot tests and previews. [content] goes under
 * the message (a text field in a form dialog).
 */
@Composable
fun DialogPanel(
    title: String,
    message: String?,
    modifier: Modifier = Modifier,
    spokenMessage: String? = null,
    content: @Composable ColumnScope.() -> Unit = {},
    buttons: @Composable () -> Unit,
) {
    val colors = SplitTripTheme.colors
    Column(modifier.fillMaxWidth().background(colors.paper).semantics { paneTitle = title }) {
        EmphasisRule()
        Column(Modifier.padding(start = Space.xl, end = Space.xl, top = Space.xl)) {
            Text(title, style = SplitTripTheme.type.title, color = colors.ink)
            if (message != null) {
                Spacer(Modifier.height(Space.m))
                Text(
                    message,
                    style = SplitTripTheme.type.body,
                    color = colors.ink,
                    modifier = if (spokenMessage != null) Modifier.semantics { contentDescription = spokenMessage } else Modifier,
                )
            }
            content()
        }
        // FlowRow: at a large font scale two long labels go on two lines instead of being squeezed.
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = Space.m, vertical = Space.s),
            horizontalArrangement = Arrangement.End,
        ) { buttons() }
    }
}

/** DESIGN §2 snackbar: ink background, paper text, 2dp radius, for transient confirmations. */
@Composable
fun SplitTripSnackbarHost(state: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(state, modifier) { data -> SplitTripSnackbar(data.visuals.message) }
}

@Composable
fun SplitTripSnackbar(message: String, modifier: Modifier = Modifier) {
    val colors = SplitTripTheme.colors
    Snackbar(
        shape = Shapes.control,
        containerColor = colors.ink,
        contentColor = colors.paper,
        modifier = modifier.padding(horizontal = Space.gutter),
    ) {
        Text(message, style = SplitTripTheme.type.body)
    }
}
