package com.splittrip.app.ui.auth

import com.splittrip.app.R
import com.splittrip.app.data.ApiError
import com.splittrip.app.data.ApiResult
import com.splittrip.app.data.AuthRepository
import com.splittrip.app.data.SessionState
import com.splittrip.app.testing.ERWAN
import com.splittrip.app.testing.FakeApi
import com.splittrip.app.testing.FakeSessionStore
import com.splittrip.app.testing.MainDispatcherRule
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LoginViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val api = FakeApi()
    private val session = FakeSessionStore()
    private fun vm(expired: Boolean = false) = LoginViewModel(AuthRepository(api, session), expired)

    @Test
    fun `invalid input is caught before any request`() {
        val vm = vm()
        vm.onEmailChange("not-an-email")
        vm.submit()
        assertEquals(R.string.error_email_invalid, vm.uiState.value.emailError)
        assertEquals(R.string.error_required, vm.uiState.value.passwordError)
        assertTrue(api.logins.isEmpty())
    }

    @Test
    fun `typing clears the field error`() {
        val vm = vm()
        vm.submit()
        vm.onEmailChange("e")
        assertNull(vm.uiState.value.emailError)
    }

    @Test
    fun `success stores the session, trims the email and forgets the password`() {
        val vm = vm()
        vm.onEmailChange("  erwan@demo.splittrip ")
        vm.onPasswordChange("demo-1234")
        val gate = CompletableDeferred<Unit>().also { api.gate = it }
        vm.submit()
        assertTrue(vm.uiState.value.submitting)
        gate.complete(Unit)
        assertFalse(vm.uiState.value.submitting)
        assertEquals("erwan@demo.splittrip", api.logins.single().email)
        assertEquals(SessionState.SignedIn(ERWAN), session.state.value)
        assertEquals("", vm.uiState.value.password)
    }

    @Test
    fun `a second submit while in flight is ignored`() {
        val vm = vm()
        vm.onEmailChange("erwan@demo.splittrip")
        vm.onPasswordChange("demo-1234")
        val gate = CompletableDeferred<Unit>().also { api.gate = it }
        vm.submit()
        vm.submit()
        gate.complete(Unit)
        assertEquals(1, api.logins.size)
    }

    @Test
    fun `wrong credentials and failures become form errors`() {
        val cases = mapOf(
            ApiError.Unauthorized to R.string.error_login_failed,
            ApiError.Network to R.string.error_network,
            ApiError.RateLimited to R.string.error_rate_limited,
            ApiError.Server to R.string.error_server,
        )
        cases.forEach { (error, message) ->
            api.loginResult = ApiResult.Err(error)
            val vm = vm()
            vm.onEmailChange("erwan@demo.splittrip")
            vm.onPasswordChange("wrong-password")
            vm.submit()
            assertEquals(message, vm.uiState.value.formError)
            assertFalse(vm.uiState.value.submitting)
        }
        assertEquals(SessionState.SignedOut(), session.state.value)
    }

    @Test
    fun `an expired session is explained`() {
        assertEquals(R.string.error_session_expired, vm(expired = true).uiState.value.formError)
    }
}

class RegisterViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val api = FakeApi()
    private val session = FakeSessionStore()
    private val vm = RegisterViewModel(AuthRepository(api, session))

    private fun fill(name: String = "Erwan", email: String = "erwan@demo.splittrip", password: String = "demo-1234") {
        vm.onNameChange(name)
        vm.onEmailChange(email)
        vm.onPasswordChange(password)
    }

    @Test
    fun `client rules mirror the server`() {
        fill(name = "  ", email = "x@y", password = "short")
        vm.submit()
        val s = vm.uiState.value
        assertEquals(R.string.error_name_invalid, s.nameError)
        assertEquals(R.string.error_email_invalid, s.emailError)
        assertEquals(R.string.error_password_short, s.passwordError)
        fill(password = "é".repeat(36)) // 72 UTF-8 bytes > 71
        vm.submit()
        assertEquals(R.string.error_password_long, vm.uiState.value.passwordError)
        assertTrue(api.registrations.isEmpty())
    }

    @Test
    fun `success signs in with trimmed fields`() {
        fill(name = " Erwan ", email = " erwan@demo.splittrip ")
        vm.submit()
        assertEquals("Erwan", api.registrations.single().displayName)
        assertEquals("erwan@demo.splittrip", api.registrations.single().email)
        assertEquals(SessionState.SignedIn(ERWAN), session.state.value)
    }

    @Test
    fun `email taken is shown on the email field`() {
        api.registerResult = ApiResult.Err(ApiError.Conflict("EMAIL_TAKEN", "taken"))
        fill()
        vm.submit()
        assertEquals(R.string.error_email_taken, vm.uiState.value.emailError)
        assertNull(vm.uiState.value.formError)
    }

    @Test
    fun `server field errors map to fields, network to the form`() {
        api.registerResult = ApiResult.Err(ApiError.Validation("bad", mapOf("displayName" to "bad")))
        fill()
        vm.submit()
        assertEquals(R.string.error_name_invalid, vm.uiState.value.nameError)
        api.registerResult = ApiResult.Err(ApiError.Network)
        vm.submit()
        assertEquals(R.string.error_network, vm.uiState.value.formError)
    }
}
