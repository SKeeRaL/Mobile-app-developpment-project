package com.splittrip.app.ui.profile

import com.splittrip.app.R
import com.splittrip.app.data.ApiError
import com.splittrip.app.data.AppLanguage
import com.splittrip.app.data.ProfileRepository
import com.splittrip.app.data.SessionState
import com.splittrip.app.data.ThemeMode
import com.splittrip.app.data.ThemeSettings
import com.splittrip.app.testing.ERWAN
import com.splittrip.app.testing.FakeApi
import com.splittrip.app.testing.FakeSessionStore
import com.splittrip.app.testing.MainDispatcherRule
import com.splittrip.core.api.AuthResponse
import com.splittrip.core.api.ChangePasswordRequest
import com.splittrip.core.api.DeleteAccountRequest
import com.splittrip.core.api.UpdateMeRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class ProfileViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val api = FakeApi()
    private val session = FakeSessionStore()
    private val theme = object : ThemeSettings {
        override val theme = MutableStateFlow(ThemeMode.SYSTEM)
        override suspend fun setTheme(mode: ThemeMode) {
            theme.value = mode
        }
    }
    private val language = object : AppLanguage {
        var applied = "system"
        override fun current() = applied
        override fun apply(locale: String) {
            applied = locale
        }
    }
    private lateinit var vm: ProfileViewModel

    @Before
    fun setUp() {
        runBlocking<Unit> { session.signIn(AuthResponse("tok", ERWAN)) }
        vm = ProfileViewModel(
            ProfileRepository(api, session),
            user = { (session.state.value as SessionState.SignedIn).user },
            themeSettings = theme,
            language = language,
        )
    }

    @Test
    fun `saving a new name updates the stored user`() {
        vm.onNameChange("  Erwan I. ")
        vm.saveName()
        assertEquals(UpdateMeRequest(displayName = "Erwan I."), api.bodies.single())
        assertEquals("Erwan I.", (session.state.value as SessionState.SignedIn).user.displayName)
        assertEquals(R.string.profile_name_saved, vm.uiState.value.message)
        assertEquals("tok", session.token())
    }

    @Test
    fun `an unchanged or invalid name is not sent`() {
        vm.saveName()
        vm.onNameChange("   ")
        vm.saveName()
        assertEquals(R.string.error_name_invalid, vm.uiState.value.nameError)
        assertTrue(api.calls.isEmpty())
    }

    @Test
    fun `language applies on the device and is saved to the profile`() {
        vm.setLanguage("ko")
        assertEquals("ko", language.applied)
        assertEquals("ko", vm.uiState.value.language)
        assertEquals(UpdateMeRequest(locale = "ko"), api.bodies.single())
        vm.setLanguage("ko")
        assertEquals(1, api.calls.size)
    }

    @Test
    fun `theme is a device setting`() {
        vm.setTheme(ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, vm.theme.value)
        assertTrue(api.calls.isEmpty())
    }

    @Test
    fun `changing the password keeps this phone logged in with the new token`() {
        vm.openDialog(ProfileDialog.PASSWORD)
        vm.onCurrentPasswordChange("demo-1234")
        vm.onNewPasswordChange("short")
        vm.changePassword()
        assertEquals(R.string.error_password_short, vm.uiState.value.newPasswordError)
        assertTrue(api.calls.isEmpty())

        vm.onNewPasswordChange("a-longer-one")
        vm.changePassword()
        assertEquals(ChangePasswordRequest("demo-1234", "a-longer-one"), api.bodies.single())
        assertEquals("tok-2", session.token())
        assertNull(vm.uiState.value.dialog)
        assertEquals(R.string.profile_password_changed, vm.uiState.value.message)
    }

    @Test
    fun `a wrong current password lands on its field`() {
        vm.openDialog(ProfileDialog.PASSWORD)
        vm.onCurrentPasswordChange("nope-nope")
        vm.onNewPasswordChange("a-longer-one")
        api.writeError = ApiError.Validation("wrong", mapOf("currentPassword" to "wrong"))
        vm.changePassword()
        assertEquals(R.string.error_password_wrong, vm.uiState.value.currentPasswordError)
        assertEquals(ProfileDialog.PASSWORD, vm.uiState.value.dialog)
        assertEquals("tok", session.token())
    }

    @Test
    fun `deleting the account needs the typed email and the password, then signs out`() {
        vm.openDialog(ProfileDialog.DELETE)
        vm.onDeleteEmailChange("someone@else")
        vm.onCurrentPasswordChange("demo-1234")
        vm.deleteAccount()
        assertEquals(R.string.error_delete_email, vm.uiState.value.deleteEmailError)
        assertTrue(api.calls.isEmpty())

        vm.onDeleteEmailChange(" ERWAN@demo.splittrip ")
        vm.deleteAccount()
        assertEquals(DeleteAccountRequest("demo-1234"), api.bodies.single())
        assertEquals(SessionState.SignedOut(), session.state.value)
    }

    @Test
    fun `a wrong password on delete keeps the session`() {
        vm.openDialog(ProfileDialog.DELETE)
        vm.onDeleteEmailChange("erwan@demo.splittrip")
        vm.onCurrentPasswordChange("wrong-one")
        api.writeError = ApiError.Validation("wrong", mapOf("password" to "wrong"))
        vm.deleteAccount()
        assertEquals(R.string.error_password_wrong, vm.uiState.value.currentPasswordError)
        assertTrue(session.state.value is SessionState.SignedIn)
    }

    @Test
    fun `log out ends the session`() {
        vm.logout()
        assertEquals(SessionState.SignedOut(), session.state.value)
    }
}
