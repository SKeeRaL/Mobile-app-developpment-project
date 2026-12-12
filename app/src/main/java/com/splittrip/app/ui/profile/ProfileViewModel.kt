package com.splittrip.app.ui.profile

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.splittrip.app.R
import com.splittrip.app.data.ApiError
import com.splittrip.app.data.ApiResult
import com.splittrip.app.data.AppLanguage
import com.splittrip.app.data.ProfileRepository
import com.splittrip.app.data.ThemeMode
import com.splittrip.app.data.ThemeSettings
import com.splittrip.app.ui.auth.AuthValidation
import com.splittrip.app.ui.common.messageRes
import com.splittrip.core.api.UserDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Which dialog of the profile screen is open; its fields live here so that errors from the server can land on them. */
enum class ProfileDialog { PASSWORD, DELETE }

data class ProfileUiState(
    val name: String,
    @param:StringRes val nameError: Int? = null,
    val language: String,
    val dialog: ProfileDialog? = null,
    val currentPassword: String = "",
    val newPassword: String = "",
    @param:StringRes val currentPasswordError: Int? = null,
    @param:StringRes val newPasswordError: Int? = null,
    val deleteEmail: String = "",
    @param:StringRes val deleteEmailError: Int? = null,
    val busy: Boolean = false,
    @param:StringRes val message: Int? = null,
)

/**
 * SPEC 9 item 9: name, language (system/en/ko/fr), theme (system/light/dark), change password, log out, delete account
 * with a typed confirmation (the account email) and the password, as the server requires.
 */
class ProfileViewModel(
    private val profile: ProfileRepository,
    private val user: () -> UserDto,
    private val themeSettings: ThemeSettings,
    private val language: AppLanguage,
) : ViewModel() {
    private val state = MutableStateFlow(ProfileUiState(name = user().displayName, language = language.current()))
    val uiState: StateFlow<ProfileUiState> = state.asStateFlow()
    val theme: StateFlow<ThemeMode> = themeSettings.theme

    fun onNameChange(value: String) = state.update { it.copy(name = value, nameError = null) }

    fun saveName() {
        val name = state.value.name.trim()
        if (state.value.busy || name == user().displayName) return
        AuthValidation.displayName(name)?.let { error -> return state.update { it.copy(nameError = error) } }
        launchBusy {
            when (val result = profile.updateName(name)) {
                is ApiResult.Ok -> state.update { it.copy(name = result.value.displayName, message = R.string.profile_name_saved) }
                is ApiResult.Err -> state.update {
                    if (result.error is ApiError.Validation) it.copy(nameError = R.string.error_name_invalid) else it.copy(message = result.error.messageRes())
                }
            }
        }
    }

    /** Applied on the device at once (the screen is recreated in the new language), then saved to the profile. */
    fun setLanguage(locale: String) {
        if (locale == state.value.language) return
        state.update { it.copy(language = locale) }
        language.apply(locale)
        viewModelScope.launch {
            (profile.updateLocale(locale) as? ApiResult.Err)?.let { error -> state.update { it.copy(message = error.error.messageRes()) } }
        }
    }

    fun setTheme(mode: ThemeMode) {
        viewModelScope.launch { themeSettings.setTheme(mode) }
    }

    fun openDialog(dialog: ProfileDialog) = state.update {
        it.copy(
            dialog = dialog, currentPassword = "", newPassword = "", deleteEmail = "",
            currentPasswordError = null, newPasswordError = null, deleteEmailError = null,
        )
    }

    fun closeDialog() = state.update { if (it.busy) it else it.copy(dialog = null, currentPassword = "", newPassword = "", deleteEmail = "") }

    fun onCurrentPasswordChange(value: String) = state.update { it.copy(currentPassword = value, currentPasswordError = null) }

    fun onNewPasswordChange(value: String) = state.update { it.copy(newPassword = value, newPasswordError = null) }

    fun onDeleteEmailChange(value: String) = state.update { it.copy(deleteEmail = value, deleteEmailError = null) }

    fun changePassword() {
        val current = state.value
        if (current.busy) return
        val currentError = AuthValidation.loginPassword(current.currentPassword)
        val newError = AuthValidation.newPassword(current.newPassword)
        if (currentError != null || newError != null) {
            return state.update { it.copy(currentPasswordError = currentError, newPasswordError = newError) }
        }
        launchBusy {
            when (val result = profile.changePassword(current.currentPassword, current.newPassword)) {
                is ApiResult.Ok -> state.update { it.copy(dialog = null, currentPassword = "", newPassword = "", message = R.string.profile_password_changed) }
                is ApiResult.Err -> state.update { it.withPasswordError(result.error, field = "currentPassword") }
            }
        }
    }

    fun deleteAccount() {
        val current = state.value
        if (current.busy) return
        val emailError = if (current.deleteEmail.trim().equals(user().email, ignoreCase = true)) null else R.string.error_delete_email
        val passwordError = AuthValidation.loginPassword(current.currentPassword)
        if (emailError != null || passwordError != null) {
            return state.update { it.copy(deleteEmailError = emailError, currentPasswordError = passwordError) }
        }
        // On success the session ends and the whole signed-in screen graph goes away (D-038): nothing else to do.
        launchBusy {
            (profile.deleteAccount(current.currentPassword) as? ApiResult.Err)?.let { failure ->
                state.update { it.withPasswordError(failure.error, field = "password") }
            }
        }
    }

    fun logout() = viewModelScope.launch { profile.logout() }

    fun messageShown() = state.update { it.copy(message = null) }

    /** A wrong current password is `400` with the field (never 401, D-022). */
    private fun ProfileUiState.withPasswordError(error: ApiError, field: String): ProfileUiState = when {
        error is ApiError.Validation && field in error.fields -> copy(currentPasswordError = R.string.error_password_wrong)
        error is ApiError.Validation && "newPassword" in error.fields -> copy(newPasswordError = R.string.error_password_short)
        else -> copy(message = error.messageRes())
    }

    private fun launchBusy(block: suspend () -> Unit) {
        state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                block()
            } finally {
                state.update { it.copy(busy = false) }
            }
        }
    }
}
