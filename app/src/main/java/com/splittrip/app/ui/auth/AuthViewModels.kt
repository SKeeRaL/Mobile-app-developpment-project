package com.splittrip.app.ui.auth

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.splittrip.app.R
import com.splittrip.app.data.ApiError
import com.splittrip.app.data.ApiResult
import com.splittrip.app.data.AuthRepository
import com.splittrip.app.ui.common.messageRes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LoginUiState(
    val email: String = "",
    val password: String = "",
    @param:StringRes val emailError: Int? = null,
    @param:StringRes val passwordError: Int? = null,
    /** Message above the button: wrong credentials, network, or "your session has ended". */
    @param:StringRes val formError: Int? = null,
    val submitting: Boolean = false,
)

/**
 * Log in. Success is not an event of this screen: the repository stores the session and the root navigation switches to
 * the signed-in graph when the session state changes.
 */
class LoginViewModel(private val auth: AuthRepository, sessionExpired: Boolean) : ViewModel() {
    private val state = MutableStateFlow(LoginUiState(formError = if (sessionExpired) R.string.error_session_expired else null))
    val uiState: StateFlow<LoginUiState> = state.asStateFlow()

    fun onEmailChange(value: String) = state.update { it.copy(email = value, emailError = null, formError = null) }

    fun onPasswordChange(value: String) = state.update { it.copy(password = value, passwordError = null, formError = null) }

    fun submit() {
        val current = state.value
        if (current.submitting) return
        val emailError = AuthValidation.email(current.email)
        val passwordError = AuthValidation.loginPassword(current.password)
        if (emailError != null || passwordError != null) {
            state.update { it.copy(emailError = emailError, passwordError = passwordError, formError = null) }
            return
        }
        state.update { it.copy(submitting = true, formError = null) }
        viewModelScope.launch {
            val result = auth.login(current.email, current.password)
            state.update { s ->
                when (result) {
                    is ApiResult.Ok -> s.copy(submitting = false, password = "")
                    is ApiResult.Err -> when (val error = result.error) {
                        ApiError.Unauthorized -> s.copy(submitting = false, formError = R.string.error_login_failed)
                        is ApiError.Validation -> s.copy(
                            submitting = false,
                            emailError = if ("email" in error.fields) R.string.error_email_invalid else null,
                            formError = if ("email" in error.fields) null else R.string.error_login_failed,
                        )
                        else -> s.copy(submitting = false, formError = error.messageRes())
                    }
                }
            }
        }
    }
}

data class RegisterUiState(
    val displayName: String = "",
    val email: String = "",
    val password: String = "",
    @param:StringRes val nameError: Int? = null,
    @param:StringRes val emailError: Int? = null,
    @param:StringRes val passwordError: Int? = null,
    @param:StringRes val formError: Int? = null,
    val submitting: Boolean = false,
)

class RegisterViewModel(private val auth: AuthRepository) : ViewModel() {
    private val state = MutableStateFlow(RegisterUiState())
    val uiState: StateFlow<RegisterUiState> = state.asStateFlow()

    fun onNameChange(value: String) = state.update { it.copy(displayName = value, nameError = null, formError = null) }

    fun onEmailChange(value: String) = state.update { it.copy(email = value, emailError = null, formError = null) }

    fun onPasswordChange(value: String) = state.update { it.copy(password = value, passwordError = null, formError = null) }

    fun submit() {
        val current = state.value
        if (current.submitting) return
        val nameError = AuthValidation.displayName(current.displayName)
        val emailError = AuthValidation.email(current.email)
        val passwordError = AuthValidation.newPassword(current.password)
        if (nameError != null || emailError != null || passwordError != null) {
            state.update { it.copy(nameError = nameError, emailError = emailError, passwordError = passwordError, formError = null) }
            return
        }
        state.update { it.copy(submitting = true, formError = null) }
        viewModelScope.launch {
            val result = auth.register(current.email, current.password, current.displayName)
            state.update { s ->
                when (result) {
                    is ApiResult.Ok -> s.copy(submitting = false, password = "")
                    is ApiResult.Err -> when (val error = result.error) {
                        is ApiError.Conflict ->
                            if (error.code == "EMAIL_TAKEN") {
                                s.copy(submitting = false, emailError = R.string.error_email_taken)
                            } else {
                                s.copy(submitting = false, formError = error.messageRes())
                            }
                        is ApiError.Validation -> s.copy(
                            submitting = false,
                            nameError = if ("displayName" in error.fields) R.string.error_name_invalid else null,
                            emailError = if ("email" in error.fields) R.string.error_email_invalid else null,
                            passwordError = if ("password" in error.fields) R.string.error_password_long else null,
                            formError = if (error.fields.keys.none { it in REGISTER_FIELDS }) R.string.error_validation else null,
                        )
                        else -> s.copy(submitting = false, formError = error.messageRes())
                    }
                }
            }
        }
    }

    private companion object {
        val REGISTER_FIELDS = setOf("displayName", "email", "password")
    }
}
