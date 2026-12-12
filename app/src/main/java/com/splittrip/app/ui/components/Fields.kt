package com.splittrip.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.splittrip.app.R
import com.splittrip.app.ui.theme.Shapes
import com.splittrip.app.ui.theme.Size
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme

/**
 * DESIGN §2 TextField: caption above (no floating label), 52dp field on `surface`, 1dp `rule` border that becomes 2dp
 * `ink` on focus, error text below in `error`. [password] adds a show/hide toggle (SPEC 9 item 2).
 */
@Composable
fun LabeledTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    placeholder: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    /** Null keeps the platform behaviour of [imeAction] (Next moves the focus to the next field). */
    onImeAction: (() -> Unit)? = null,
    password: Boolean = false,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    /** False when the caller shows [error] itself (e.g. below a row that holds the field and an action). */
    showErrorText: Boolean = true,
    /** A rule that must stay visible while typing (unlike [placeholder]); replaced by [error] when there is one. */
    supportingText: String? = null,
) {
    val colors = SplitTripTheme.colors
    val type = SplitTripTheme.type
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    var revealed by rememberSaveable { mutableStateOf(false) }
    val borderColor = when {
        error != null -> colors.error
        focused -> colors.ink
        else -> colors.rule
    }
    val borderWidth = if (focused || error != null) Size.emphasisRule else Size.hairline

    Column(modifier.fillMaxWidth()) {
        SectionLabel(
            label,
            color = if (error != null) colors.error else colors.muted,
            modifier = Modifier.clearAndSetSemantics { },
        )
        Spacer(Modifier.height(Space.s))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            textStyle = type.body.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.ink),
            interactionSource = interaction,
            visualTransformation = if (password && !revealed) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (password) KeyboardType.Password else keyboardType,
                imeAction = imeAction,
                autoCorrectEnabled = !password && keyboardType == KeyboardType.Text,
            ),
            keyboardActions = if (onImeAction != null) KeyboardActions(onAny = { onImeAction() }) else KeyboardActions.Default,
            // The caption above is drawn separately; TalkBack gets it here, on the field itself.
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = label
                    if (error != null) error(error)
                },
            decorationBox = { inner ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = Size.field)
                        .background(colors.surface, Shapes.control)
                        .border(borderWidth, borderColor, Shapes.control)
                        .padding(start = Space.m),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f).padding(vertical = Space.m)) {
                        if (value.isEmpty() && placeholder != null) {
                            Text(placeholder, style = type.body, color = colors.muted)
                        }
                        inner()
                    }
                    if (password) {
                        IconButton(onClick = { revealed = !revealed }) {
                            Icon(
                                painter = painterResource(if (revealed) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
                                contentDescription = stringResource(
                                    if (revealed) R.string.action_hide_password else R.string.action_show_password,
                                ),
                                tint = colors.ink,
                            )
                        }
                    } else {
                        Spacer(Modifier.padding(end = Space.m))
                    }
                }
            },
        )
        if (error != null && showErrorText) {
            Spacer(Modifier.height(Space.xs))
            Text(error, style = type.body, color = colors.error)
        } else if (error == null && supportingText != null) {
            Spacer(Modifier.height(Space.xs))
            Text(supportingText, style = type.body, color = colors.muted)
        }
    }
}
