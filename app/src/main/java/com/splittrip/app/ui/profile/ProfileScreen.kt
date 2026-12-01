package com.splittrip.app.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.splittrip.app.R
import com.splittrip.app.ui.components.FillingScrollColumn
import com.splittrip.app.ui.components.ListRow
import com.splittrip.app.ui.components.ScreenHeader
import com.splittrip.app.ui.components.SecondaryButton
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme
import com.splittrip.core.api.UserDto

/** SPEC 9 item 9, first part: who is logged in and *Log out*. Name, password, language, theme and deletion come in M5. */
@Composable
fun ProfileScreen(user: UserDto, onBack: () -> Unit, onLogout: () -> Unit) {
    val colors = SplitTripTheme.colors
    FillingScrollColumn(Modifier.fillMaxSize().background(colors.paper).safeDrawingPadding()) {
        ScreenHeader(
            title = user.displayName,
            label = stringResource(R.string.profile_label),
            onBack = onBack,
            titleStyle = SplitTripTheme.type.headline,
        )
        ListRow(title = stringResource(R.string.field_email), subtitle = user.email)
        Spacer(Modifier.weight(1f).height(Space.xl))
        Column(Modifier.padding(horizontal = Space.gutter).padding(top = Space.xl, bottom = Space.l)) {
            SecondaryButton(stringResource(R.string.profile_log_out), onLogout)
        }
    }
}
