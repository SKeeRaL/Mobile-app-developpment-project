package com.splittrip.app.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.splittrip.app.R
import com.splittrip.app.data.ThemeMode
import com.splittrip.app.ui.components.DialogPanel
import com.splittrip.app.ui.components.EmphasisRule
import com.splittrip.app.ui.components.Hairline
import com.splittrip.app.ui.components.LabeledTextField
import com.splittrip.app.ui.components.ScreenHeader
import com.splittrip.app.ui.components.SecondaryButton
import com.splittrip.app.ui.components.SectionLabel
import com.splittrip.app.ui.components.SegmentedControl
import com.splittrip.app.ui.components.SelectChip
import com.splittrip.app.ui.components.SplitTripSnackbarHost
import com.splittrip.app.ui.components.TextAction
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme
import com.splittrip.core.api.UserDto

@Composable
fun ProfileRoute(viewModel: ProfileViewModel, user: UserDto, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(state.message) {
        state.message?.let {
            viewModel.messageShown()
            snackbar.showSnackbar(resources.getString(it))
        }
    }
    ProfileScreen(
        state = state,
        user = user,
        theme = theme,
        snackbar = snackbar,
        actions = ProfileActions(
            onBack = onBack,
            onNameChange = viewModel::onNameChange,
            onSaveName = viewModel::saveName,
            onLanguage = viewModel::setLanguage,
            onTheme = viewModel::setTheme,
            onOpenDialog = viewModel::openDialog,
            onCloseDialog = viewModel::closeDialog,
            onCurrentPasswordChange = viewModel::onCurrentPasswordChange,
            onNewPasswordChange = viewModel::onNewPasswordChange,
            onDeleteEmailChange = viewModel::onDeleteEmailChange,
            onChangePassword = viewModel::changePassword,
            onDeleteAccount = viewModel::deleteAccount,
            onLogout = { viewModel.logout() },
        ),
    )
}

class ProfileActions(
    val onBack: () -> Unit,
    val onNameChange: (String) -> Unit,
    val onSaveName: () -> Unit,
    val onLanguage: (String) -> Unit,
    val onTheme: (ThemeMode) -> Unit,
    val onOpenDialog: (ProfileDialog) -> Unit,
    val onCloseDialog: () -> Unit,
    val onCurrentPasswordChange: (String) -> Unit,
    val onNewPasswordChange: (String) -> Unit,
    val onDeleteEmailChange: (String) -> Unit,
    val onChangePassword: () -> Unit,
    val onDeleteAccount: () -> Unit,
    val onLogout: () -> Unit,
)

private val LANGUAGES = listOf(
    "system" to R.string.language_system,
    "en" to R.string.language_en,
    "ko" to R.string.language_ko,
    "fr" to R.string.language_fr,
)

/** SPEC 9 item 9 Profile & settings, in the ListRow + header grammar of DESIGN §3; delete is a red text action. */
@Composable
fun ProfileScreen(
    state: ProfileUiState,
    user: UserDto,
    theme: ThemeMode,
    actions: ProfileActions,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    val colors = SplitTripTheme.colors
    Box(Modifier.fillMaxSize().background(colors.paper).safeDrawingPadding()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            ScreenHeader(
                title = user.displayName,
                label = stringResource(R.string.profile_label),
                onBack = actions.onBack,
                titleStyle = SplitTripTheme.type.headline,
            )
            Column(Modifier.padding(horizontal = Space.gutter)) {
                Section(stringResource(R.string.profile_account), first = true)
                Column(Modifier.semantics(mergeDescendants = true) {}) {
                    SectionLabel(stringResource(R.string.field_email))
                    Spacer(Modifier.height(Space.xs))
                    Text(user.email, style = SplitTripTheme.type.body, color = colors.ink)
                }
                Spacer(Modifier.height(Space.l))
                LabeledTextField(
                    value = state.name,
                    onValueChange = actions.onNameChange,
                    label = stringResource(R.string.field_display_name),
                    error = state.nameError?.let { stringResource(it) },
                    imeAction = ImeAction.Done,
                    onImeAction = actions.onSaveName,
                )
                if (state.name.trim() != user.displayName) {
                    TextAction(stringResource(R.string.profile_save_name), actions.onSaveName, enabled = !state.busy, alignToGutter = true)
                }
                TextAction(
                    stringResource(R.string.profile_password),
                    { actions.onOpenDialog(ProfileDialog.PASSWORD) },
                    alignToGutter = true,
                )

                Section(stringResource(R.string.profile_language))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), modifier = Modifier.selectableGroup()) {
                    LANGUAGES.forEach { (tag, label) ->
                        // Equal heights in the row: 한국어 uses a fallback font with taller metrics (D-044).
                        @OptIn(ExperimentalLayoutApi::class)
                        SelectChip(stringResource(label), selected = state.language == tag, onClick = { actions.onLanguage(tag) },
                            modifier = Modifier.fillMaxRowHeight())
                    }
                }

                Section(stringResource(R.string.profile_theme))
                SegmentedControl(
                    options = ThemeMode.entries,
                    selected = theme,
                    onSelect = actions.onTheme,
                    label = {
                        stringResource(
                            when (it) {
                                ThemeMode.SYSTEM -> R.string.theme_system
                                ThemeMode.LIGHT -> R.string.theme_light
                                ThemeMode.DARK -> R.string.theme_dark
                            },
                        )
                    },
                )

                Spacer(Modifier.height(Space.xxl))
                SecondaryButton(stringResource(R.string.profile_log_out), actions.onLogout)
                Spacer(Modifier.height(Space.s))
                TextAction(
                    stringResource(R.string.profile_delete),
                    { actions.onOpenDialog(ProfileDialog.DELETE) },
                    destructive = true,
                    alignToGutter = true,
                )
                Spacer(Modifier.height(Space.xl))
            }
        }
        SplitTripSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
    when (state.dialog) {
        ProfileDialog.PASSWORD -> PasswordDialog(state, actions)
        ProfileDialog.DELETE -> DeleteDialog(state, actions)
        null -> Unit
    }
}

@Composable
private fun Section(title: String, first: Boolean = false) {
    Spacer(Modifier.height(if (first) Space.s else Space.xxl))
    SectionLabel(title, color = SplitTripTheme.colors.ink)
    Spacer(Modifier.height(Space.s))
    EmphasisRule()
    Spacer(Modifier.height(Space.l))
}

@Composable
private fun PasswordDialog(state: ProfileUiState, actions: ProfileActions) {
    Dialog(onDismissRequest = actions.onCloseDialog) {
        DialogPanel(
            title = stringResource(R.string.profile_password_title),
            message = stringResource(R.string.profile_password_body),
            content = {
                Spacer(Modifier.height(Space.l))
                LabeledTextField(
                    value = state.currentPassword,
                    onValueChange = actions.onCurrentPasswordChange,
                    label = stringResource(R.string.field_current_password),
                    error = state.currentPasswordError?.let { stringResource(it) },
                    password = true,
                )
                Spacer(Modifier.height(Space.m))
                LabeledTextField(
                    value = state.newPassword,
                    onValueChange = actions.onNewPasswordChange,
                    label = stringResource(R.string.field_new_password),
                    error = state.newPasswordError?.let { stringResource(it) },
                    supportingText = stringResource(R.string.field_password_hint),
                    password = true,
                    imeAction = ImeAction.Done,
                    onImeAction = actions.onChangePassword,
                )
            },
        ) {
            TextAction(stringResource(R.string.action_cancel), actions.onCloseDialog, enabled = !state.busy)
            TextAction(stringResource(R.string.action_save), actions.onChangePassword, enabled = !state.busy)
        }
    }
}

@Composable
private fun DeleteDialog(state: ProfileUiState, actions: ProfileActions) {
    Dialog(onDismissRequest = actions.onCloseDialog) {
        DialogPanel(
            title = stringResource(R.string.profile_delete_title),
            message = stringResource(R.string.profile_delete_body),
            modifier = Modifier.fillMaxWidth(),
            content = {
                Spacer(Modifier.height(Space.l))
                LabeledTextField(
                    value = state.deleteEmail,
                    onValueChange = actions.onDeleteEmailChange,
                    label = stringResource(R.string.field_confirm_email),
                    error = state.deleteEmailError?.let { stringResource(it) },
                    keyboardType = KeyboardType.Email,
                )
                Spacer(Modifier.height(Space.m))
                LabeledTextField(
                    value = state.currentPassword,
                    onValueChange = actions.onCurrentPasswordChange,
                    label = stringResource(R.string.field_password),
                    error = state.currentPasswordError?.let { stringResource(it) },
                    password = true,
                    imeAction = ImeAction.Done,
                )
            },
        ) {
            TextAction(stringResource(R.string.action_cancel), actions.onCloseDialog, enabled = !state.busy)
            TextAction(stringResource(R.string.profile_delete_confirm), actions.onDeleteAccount, destructive = true, enabled = !state.busy)
        }
    }
}
