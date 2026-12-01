package com.splittrip.app.ui.auth

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.splittrip.app.R
import com.splittrip.app.ui.components.FillingScrollColumn
import com.splittrip.app.ui.components.LabeledTextField
import com.splittrip.app.ui.components.PrimaryButton
import com.splittrip.app.ui.components.ScreenHeader
import com.splittrip.app.ui.components.TextAction
import com.splittrip.app.ui.theme.Space
import com.splittrip.app.ui.theme.SplitTripTheme

@Composable
fun LoginRoute(viewModel: LoginViewModel, onBack: () -> Unit, onSwitchToRegister: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LoginScreen(
        state = state,
        onEmailChange = viewModel::onEmailChange,
        onPasswordChange = viewModel::onPasswordChange,
        onSubmit = viewModel::submit,
        onBack = onBack,
        onSwitchToRegister = onSwitchToRegister,
    )
}

@Composable
fun LoginScreen(
    state: LoginUiState,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
    onSwitchToRegister: () -> Unit,
) {
    AuthForm(
        title = stringResource(R.string.login_title),
        onBack = onBack,
        formError = state.formError,
        submitLabel = stringResource(R.string.login_submit),
        submitting = state.submitting,
        onSubmit = onSubmit,
        switchPrompt = stringResource(R.string.login_switch_prompt),
        switchLabel = stringResource(R.string.login_switch_action),
        onSwitch = onSwitchToRegister,
    ) {
        LabeledTextField(
            value = state.email,
            onValueChange = onEmailChange,
            label = stringResource(R.string.field_email),
            error = state.emailError?.let { stringResource(it) },
            keyboardType = KeyboardType.Email,
        )
        Spacer(Modifier.height(Space.l))
        LabeledTextField(
            value = state.password,
            onValueChange = onPasswordChange,
            label = stringResource(R.string.field_password),
            error = state.passwordError?.let { stringResource(it) },
            password = true,
            imeAction = ImeAction.Done,
            onImeAction = onSubmit,
        )
    }
}

@Composable
fun RegisterRoute(viewModel: RegisterViewModel, onBack: () -> Unit, onSwitchToLogin: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    RegisterScreen(
        state = state,
        onNameChange = viewModel::onNameChange,
        onEmailChange = viewModel::onEmailChange,
        onPasswordChange = viewModel::onPasswordChange,
        onSubmit = viewModel::submit,
        onBack = onBack,
        onSwitchToLogin = onSwitchToLogin,
    )
}

@Composable
fun RegisterScreen(
    state: RegisterUiState,
    onNameChange: (String) -> Unit,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
    onSwitchToLogin: () -> Unit,
) {
    AuthForm(
        title = stringResource(R.string.register_title),
        onBack = onBack,
        formError = state.formError,
        submitLabel = stringResource(R.string.register_submit),
        submitting = state.submitting,
        onSubmit = onSubmit,
        switchPrompt = stringResource(R.string.register_switch_prompt),
        switchLabel = stringResource(R.string.register_switch_action),
        onSwitch = onSwitchToLogin,
    ) {
        LabeledTextField(
            value = state.displayName,
            onValueChange = onNameChange,
            label = stringResource(R.string.field_display_name),
            error = state.nameError?.let { stringResource(it) },
        )
        Spacer(Modifier.height(Space.l))
        LabeledTextField(
            value = state.email,
            onValueChange = onEmailChange,
            label = stringResource(R.string.field_email),
            error = state.emailError?.let { stringResource(it) },
            keyboardType = KeyboardType.Email,
        )
        Spacer(Modifier.height(Space.l))
        LabeledTextField(
            value = state.password,
            onValueChange = onPasswordChange,
            label = stringResource(R.string.field_password),
            error = state.passwordError?.let { stringResource(it) },
            supportingText = stringResource(R.string.field_password_hint),
            password = true,
            imeAction = ImeAction.Done,
            onImeAction = onSubmit,
        )
    }
}

/** Shared layout of the two account forms: header with back arrow, fields, form error, submit, switch link. */
@Composable
private fun AuthForm(
    title: String,
    onBack: () -> Unit,
    @StringRes formError: Int?,
    submitLabel: String,
    submitting: Boolean,
    onSubmit: () -> Unit,
    switchPrompt: String,
    switchLabel: String,
    onSwitch: () -> Unit,
    fields: @Composable () -> Unit,
) {
    val colors = SplitTripTheme.colors
    FillingScrollColumn(Modifier.fillMaxSize().background(colors.paper).safeDrawingPadding().imePadding()) {
        ScreenHeader(
            title = title,
            label = stringResource(R.string.auth_label),
            onBack = onBack,
            titleStyle = SplitTripTheme.type.headline,
        )
        Column(Modifier.padding(horizontal = Space.gutter)) {
            Spacer(Modifier.height(Space.s))
            fields()
            if (formError != null) {
                Spacer(Modifier.height(Space.l))
                Text(
                    stringResource(formError),
                    style = SplitTripTheme.type.body,
                    color = colors.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        Spacer(Modifier.weight(1f).height(Space.xl))
        Column(Modifier.padding(horizontal = Space.gutter).padding(top = Space.xl, bottom = Space.l)) {
            PrimaryButton(submitLabel, onSubmit, loading = submitting)
            Spacer(Modifier.height(Space.m))
            // The link's text lines up with the gutter when it wraps and keeps an 8dp gap when it stays inline.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Space.s),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(switchPrompt, style = SplitTripTheme.type.body, color = colors.muted)
                TextAction(switchLabel, onSwitch, alignToGutter = true)
            }
        }
    }
}
