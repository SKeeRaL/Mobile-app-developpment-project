package com.splittrip.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.splittrip.core.api.AuthResponse
import com.splittrip.core.api.UserDto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Reversible fake cipher; [broken] simulates a lost Keystore key, [unavailable] a Keystore that cannot encrypt. */
class FakeCipher(var broken: Boolean = false, var unavailable: Boolean = false) : SessionCipher {
    private fun xor(bytes: ByteArray) = bytes.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
    override fun encrypt(plain: ByteArray) = if (unavailable) null else xor(plain)
    override fun decrypt(sealed: ByteArray) = if (broken) null else xor(sealed)
}

class SessionStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scopes = mutableListOf<CoroutineScope>()
    private val user = UserDto("u1", "erwan@demo.splittrip", "Erwan", "system", "2026-12-01T00:00:00.000Z")

    private fun store(file: File, cipher: SessionCipher = FakeCipher()): DataStoreSessionStore {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it }
        return DataStoreSessionStore(PreferenceDataStoreFactory.create(scope = scope) { file }, cipher)
    }

    @After
    fun tearDown() = scopes.forEach { it.cancel() }

    /**
     * Simulates the app process ending: cancels the stores' scopes and waits until they are done, because DataStore
     * only forgets a file once its scope has completed (a second store on the same file before that throws).
     */
    private suspend fun closeStores() = scopes.forEach { it.coroutineContext.job.cancelAndJoin() }

    @Test
    fun `a session survives a restart and is not stored in clear`() = runBlocking<Unit> {
        val file = File(folder.root, "a.preferences_pb")
        val first = store(file)
        first.load()
        assertEquals(SessionState.SignedOut(), first.state.value)
        first.signIn(AuthResponse("tok-1", user))
        assertEquals(SessionState.SignedIn(user), first.state.value)
        assertEquals("tok-1", first.token())
        val onDisk = String(file.readBytes(), Charsets.ISO_8859_1)
        assertFalse(onDisk.contains("tok-1"))
        assertFalse(onDisk.contains("erwan@demo"))
        closeStores()

        val second = store(file)
        second.load()
        assertEquals(SessionState.SignedIn(user), second.state.value)
        assertEquals("tok-1", second.token())
    }

    @Test
    fun `expire only ends the session of the refused token`() = runBlocking<Unit> {
        val store = store(File(folder.root, "b.preferences_pb"))
        store.load()
        store.signIn(AuthResponse("tok-new", user))
        store.expire("tok-old")
        assertEquals(SessionState.SignedIn(user), store.state.value)
        store.expire("tok-new")
        assertEquals(SessionState.SignedOut(expired = true), store.state.value)
        assertNull(store.token())
    }

    @Test
    fun `sign out clears the token`() = runBlocking<Unit> {
        val store = store(File(folder.root, "c.preferences_pb"))
        store.load()
        store.signIn(AuthResponse("tok-1", user))
        store.signOut()
        assertEquals(SessionState.SignedOut(expired = false), store.state.value)
        assertNull(store.token())
    }

    @Test
    fun `without a usable Keystore the session lives in memory only`() = runBlocking<Unit> {
        val file = File(folder.root, "e.preferences_pb")
        val first = store(file, FakeCipher(unavailable = true))
        first.load()
        first.signIn(AuthResponse("tok-1", user))
        assertEquals(SessionState.SignedIn(user), first.state.value)
        assertEquals("tok-1", first.token())
        closeStores()

        val second = store(file)
        second.load()
        assertEquals(SessionState.SignedOut(), second.state.value)
    }

    @Test
    fun `an undecryptable session is a signed-out state`() = runBlocking<Unit> {
        val file = File(folder.root, "d.preferences_pb")
        val first = store(file)
        first.load()
        first.signIn(AuthResponse("tok-1", user))
        closeStores()

        val second = store(file, FakeCipher(broken = true))
        second.load()
        assertEquals(SessionState.SignedOut(), second.state.value)
        assertNull(second.token())
    }
}
