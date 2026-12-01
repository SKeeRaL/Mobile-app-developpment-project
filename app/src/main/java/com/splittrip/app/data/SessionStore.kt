package com.splittrip.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.splittrip.core.api.ApiJson
import com.splittrip.core.api.AuthResponse
import com.splittrip.core.api.UserDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import java.util.Base64

/** Who is using the app. [SignedOut.expired] tells the login screen to explain that the session ended (401). */
sealed interface SessionState {
    data object Loading : SessionState
    data class SignedOut(val expired: Boolean = false) : SessionState
    data class SignedIn(val user: UserDto) : SessionState
}

/** The token and the user, kept across launches. */
interface SessionStore {
    val state: StateFlow<SessionState>

    /** Current token for the `Authorization` header, readable from any thread. */
    fun token(): String?

    suspend fun signIn(auth: AuthResponse)

    /** Replaces the stored user (profile edits) without touching the token. */
    suspend fun updateUser(user: UserDto)

    suspend fun signOut()

    /** Ends the session after a 401, unless the refused token is not the current one any more. */
    suspend fun expire(refusedToken: String)
}

/** Encrypts the stored session with a key the app cannot export (Android Keystore in the app, a fake in tests). */
interface SessionCipher {
    fun encrypt(plain: ByteArray): ByteArray

    /** `null` when the data cannot be decrypted (key lost after a backup restore, corrupted data). */
    fun decrypt(sealed: ByteArray): ByteArray?
}

/**
 * Session persisted in Preferences DataStore as one encrypted blob (token + user JSON; SPEC 7 "DataStore + Android
 * Keystore"). Nothing sensitive is ever stored in clear; a blob that cannot be decrypted is a signed-out state.
 * [load] must be called once at start; until then the state is [SessionState.Loading].
 */
class DataStoreSessionStore(
    private val dataStore: DataStore<Preferences>,
    private val cipher: SessionCipher,
) : SessionStore {
    private val mutable = MutableStateFlow<SessionState>(SessionState.Loading)
    override val state: StateFlow<SessionState> = mutable.asStateFlow()

    private val mutex = Mutex()

    @Volatile
    private var current: StoredSession? = null

    override fun token(): String? = current?.token

    suspend fun load() = mutex.withLock {
        val blob = dataStore.data.first()[KEY]
        val session = blob?.let(::decode)
        if (blob != null && session == null) dataStore.edit { it.remove(KEY) }
        current = session
        mutable.value = session?.let { SessionState.SignedIn(it.user) } ?: SessionState.SignedOut()
    }

    override suspend fun signIn(auth: AuthResponse) = store(StoredSession(auth.token, auth.user))

    override suspend fun updateUser(user: UserDto) {
        val session = current ?: return
        store(session.copy(user = user))
    }

    override suspend fun signOut() = clear(expired = false)

    override suspend fun expire(refusedToken: String) {
        if (current?.token == refusedToken) clear(expired = true)
    }

    private suspend fun store(session: StoredSession) = mutex.withLock {
        val json = ApiJson.encodeToString(StoredSession.serializer(), session)
        val sealed = Base64.getEncoder().encodeToString(cipher.encrypt(json.toByteArray(Charsets.UTF_8)))
        dataStore.edit { it[KEY] = sealed }
        current = session
        mutable.value = SessionState.SignedIn(session.user)
    }

    private suspend fun clear(expired: Boolean) = mutex.withLock {
        dataStore.edit { it.remove(KEY) }
        current = null
        mutable.value = SessionState.SignedOut(expired)
    }

    private fun decode(blob: String): StoredSession? = try {
        cipher.decrypt(Base64.getDecoder().decode(blob))
            ?.let { ApiJson.decodeFromString(StoredSession.serializer(), it.toString(Charsets.UTF_8)) }
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: SerializationException) {
        null
    }

    private companion object {
        val KEY = stringPreferencesKey("session")
    }
}

@Serializable
internal data class StoredSession(val token: String, val user: UserDto)
