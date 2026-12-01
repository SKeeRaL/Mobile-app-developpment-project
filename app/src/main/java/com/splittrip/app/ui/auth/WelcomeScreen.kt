package com.splittrip.app.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.splittrip.app.R
import com.splittrip.app.ui.components.FillingScrollColumn
import com.splittrip.app.ui.components.PrimaryButton
import com.splittrip.app.ui.components.Rule
import com.splittrip.app.ui.components.SecondaryButton
import com.splittrip.app.ui.components.SectionLabel
import com.splittrip.app.ui.theme.Size
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme

/**
 * DESIGN §3 Welcome: left-aligned label, display title, one sentence, two stacked buttons at the bottom; a thick 4dp
 * accent rule is the only decoration.
 */
@Composable
fun WelcomeScreen(onCreateAccount: () -> Unit, onLogIn: () -> Unit) {
    val colors = SplitTripTheme.colors
    FillingScrollColumn(Modifier.fillMaxSize().background(colors.paper).safeDrawingPadding()) {
        Column(Modifier.padding(horizontal = Space.gutter)) {
            Spacer(Modifier.height(Space.xxxl))
            Rule(Size.heroRule, colors.accent, Modifier.width(56.dp))
            Spacer(Modifier.height(Space.xl))
            SectionLabel(stringResource(R.string.welcome_label), color = colors.ink)
            Spacer(Modifier.height(Space.m))
            Text(
                stringResource(R.string.welcome_title),
                style = SplitTripTheme.type.display,
                color = colors.ink,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(Space.l))
            Text(stringResource(R.string.welcome_body), style = SplitTripTheme.type.body, color = colors.muted)
        }
        Spacer(Modifier.weight(1f).height(Space.xxl))
        Column(Modifier.padding(horizontal = Space.gutter).padding(top = Space.xxl, bottom = Space.xl)) {
            PrimaryButton(stringResource(R.string.welcome_create_account), onCreateAccount)
            Spacer(Modifier.height(Space.m))
            SecondaryButton(stringResource(R.string.welcome_log_in), onLogIn)
        }
    }
}
