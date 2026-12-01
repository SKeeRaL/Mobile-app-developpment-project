package com.splittrip.app

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import com.splittrip.app.data.ApiClient
import com.splittrip.app.data.AuthRepository
import com.splittrip.app.data.DataStoreSessionStore
import com.splittrip.app.data.HttpSplitTripApi
import com.splittrip.app.data.KeystoreSessionCipher
import com.splittrip.app.data.SessionStore
import com.splittrip.app.data.TripRepository
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Clock

private val Context.sessionDataStore by preferencesDataStore(name = "session")

/** Manual dependency injection (SPEC 3): one instance per process, owned by [SplitTripApplication]. */
class AppContainer(context: Context) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val sessionStoreImpl = DataStoreSessionStore(context.applicationContext.sessionDataStore, KeystoreSessionCipher())
    val sessionStore: SessionStore = sessionStoreImpl

    private val client = ApiClient(
        baseUrl = BuildConfig.API_BASE_URL,
        engine = OkHttp.create(),
        tokenProvider = sessionStoreImpl::token,
        onUnauthorized = { refused -> appScope.launch { sessionStoreImpl.expire(refused) } },
    )
    private val api = HttpSplitTripApi(client)

    val authRepository = AuthRepository(api, sessionStore)
    val tripRepository = TripRepository(api)
    val clock: Clock = Clock.systemDefaultZone()

    init {
        appScope.launch { sessionStoreImpl.load() }
    }
}
