package com.splittrip.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.splittrip.core.api.ApiJson
import com.splittrip.core.api.AuthResponse
import com.splittrip.core.api.UserDto
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import java.io.IOException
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

    suspend fun signOut()

    /** Ends the session after a 401, unless the refused token is not the current one any more. */
    suspend fun expire(refusedToken: String)
}

/** Encrypts the stored session with a key the app cannot export (Android Keystore in the app, a fake in tests). */
interface SessionCipher {
    /** `null` when encryption is impossible (Keystore unavailable): the session is then kept in memory only. */
    fun encrypt(plain: ByteArray): ByteArray?

    /** `null` when the data cannot be decrypted (key lost after a backup restore, corrupted data). */
    fun decrypt(sealed: ByteArray): ByteArray?
}

/**
 * Session persisted in Preferences DataStore as one encrypted blob (token + user JSON; SPEC 7 "DataStore + Android
 * Keystore"). Nothing sensitive is ever stored in clear; a blob that cannot be decrypted is a signed-out state.
 * Every read-check-write happens under one mutex, so a late 401 for an old token cannot end a newer session (D-036).
 * Storage failures never crash the app: a session that cannot be written stays in memory until the app is closed.
 * [load] must be called once at start; until then the state is [SessionState.Loading].
 */
class DataStoreSessionStore(
    private val dataStore: DataStore<Preferences>,
    private val cipher: SessionCipher,
    private val cryptoDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : SessionStore {
    private val mutable = MutableStateFlow<SessionState>(SessionState.Loading)
    override val state: StateFlow<SessionState> = mutable.asStateFlow()

    private val mutex = Mutex()

    @Volatile
    private var current: StoredSession? = null

    override fun token(): String? = current?.token

    suspend fun load() = mutex.withLock {
        val session = try {
            val blob = dataStore.data.first()[KEY]
            val decoded = blob?.let { withContext(cryptoDispatcher) { decode(it) } }
            if (blob != null && decoded == null) dataStore.edit { it.remove(KEY) }
            decoded
        } catch (_: IOException) {
            null
        }
        current = session
        mutable.value = session?.let { SessionState.SignedIn(it.user) } ?: SessionState.SignedOut()
    }

    override suspend fun signIn(auth: AuthResponse) = mutex.withLock {
        val session = StoredSession(auth.token, auth.user)
        val sealed = withContext(cryptoDispatcher) {
            cipher.encrypt(ApiJson.encodeToString(StoredSession.serializer(), session).toByteArray(Charsets.UTF_8))
        }
        try {
            if (sealed != null) {
                dataStore.edit { it[KEY] = Base64.getEncoder().encodeToString(sealed) }
            } else {
                dataStore.edit { it.remove(KEY) }
            }
        } catch (_: IOException) {
            // Kept in memory only: the user stays logged in until the app is closed.
        }
        current = session
        mutable.value = SessionState.SignedIn(session.user)
    }

    override suspend fun signOut() = mutex.withLock { clearLocked(expired = false) }

    override suspend fun expire(refusedToken: String) = mutex.withLock {
        if (current?.token == refusedToken) clearLocked(expired = true)
    }

    private suspend fun clearLocked(expired: Boolean) {
        current = null
        mutable.value = SessionState.SignedOut(expired)
        try {
            dataStore.edit { it.remove(KEY) }
        } catch (_: IOException) {
            // The in-memory session is gone; the stale blob is replaced at the next sign-in. (DataStore write errors
            // mean a full or broken disk, where nothing better can be done.)
        }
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
