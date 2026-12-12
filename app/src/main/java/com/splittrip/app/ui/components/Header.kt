package com.splittrip.app.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import com.splittrip.app.R
import com.splittrip.app.ui.theme.Size
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme

/**
 * DESIGN §2 ScreenHeader: optional back arrow, `label` line, big left-aligned title, and on top-level screens a 2dp ink
 * rule underneath. [actions] sits on the right of the back-arrow line (e.g. the profile square). A null [title] (content
 * still loading or failed) leaves only the label, so the state's own headline is the one headline of the screen.
 */
@Composable
fun ScreenHeader(
    title: String?,
    modifier: Modifier = Modifier,
    label: String? = null,
    onBack: (() -> Unit)? = null,
    titleStyle: TextStyle = SplitTripTheme.type.display,
    topLevel: Boolean = false,
    titleMaxLines: Int = 3,
    actions: @Composable () -> Unit = {},
) {
    val colors = SplitTripTheme.colors
    Column(modifier.fillMaxWidth()) {
        Row(
            // End inset = gutter − (touch − avatar)/2, so a 32dp square inside its 48dp touch box lines up with the gutter.
            Modifier
                .fillMaxWidth()
                .padding(start = Space.xs, end = Space.gutter - (Size.touch - Size.avatar) / 2)
                .height(Size.touch + Space.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(
                        painter = painterResource(R.drawable.ic_back),
                        contentDescription = stringResource(R.string.action_back),
                        tint = colors.ink,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) { actions() }
        }
        Column(Modifier.padding(horizontal = Space.gutter)) {
            if (label != null) {
                SectionLabel(label)
                // Without a title the state below (skeleton, error headline) brings its own top space.
                if (title != null) Spacer(Modifier.height(Space.s))
            }
            if (title != null) {
                Text(
                    text = title,
                    style = titleStyle,
                    color = colors.ink,
                    maxLines = titleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(Modifier.height(Space.l))
            }
        }
        if (topLevel) EmphasisRule(Modifier.padding(horizontal = Space.gutter))
    }
}

/** Uppercase `label` text (section labels, field captions). */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, color: Color = SplitTripTheme.colors.muted) {
    Text(text = text.uppercase(), style = SplitTripTheme.type.label, color = color, modifier = modifier)
}

/**
 * The initials square of DESIGN §1 (32dp, hairline border). Clickable variants keep a 48dp touch target.
 */
@Composable
fun InitialsSquare(name: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, contentDescription: String? = null) {
    val colors = SplitTripTheme.colors
    val clickModifier = if (onClick != null) {
        Modifier.size(Size.touch).clickable(role = Role.Button, onClick = onClick)
    } else {
        Modifier
    }
    val semanticsModifier = if (contentDescription != null) {
        Modifier.clearAndSetSemantics {
            this.contentDescription = contentDescription
            if (onClick != null) role = Role.Button
        }
    } else {
        Modifier
    }
    Box(modifier.then(clickModifier).then(semanticsModifier), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(Size.avatar).border(Size.hairline, colors.ink),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = initials(name), style = SplitTripTheme.type.label, color = colors.ink)
        }
    }
}

/** Up to two initials from the first two words, by code point (works for Hangul names too). */
fun initials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return words.take(2).joinToString("") { word ->
        String(Character.toChars(word.codePointAt(0))).uppercase()
    }
}
