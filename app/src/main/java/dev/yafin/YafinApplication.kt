package dev.yafin

import android.app.Application
import android.content.Context
import dev.yafin.data.JellyfinApi
import dev.yafin.data.PreferencesStore
import dev.yafin.data.Session
import dev.yafin.data.SessionStore
import dev.yafin.player.PlaybackCache
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class YafinApplication : Application() {
    lateinit var graph: AppGraph
        private set
    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
    }
}

class AppGraph(context: Context) {
    val sessionStore = SessionStore(context)
    val preferences = PreferencesStore(context)
    private val apiClient = JellyfinApi.httpClient()
    // PlayerActivity uses this client for streams that can outlive an API call.
    val client = apiClient.newBuilder().callTimeout(0, TimeUnit.SECONDS).build()
    val playbackCache = PlaybackCache(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutex = Mutex()
    private var generation = 0L
    private val current = MutableStateFlow<Session?>(null)
    private val ready = MutableStateFlow(false)
    val session = current.asStateFlow()
    val sessionReady = ready.asStateFlow()

    init {
        scope.launch {
            try {
                val restored = withContext(Dispatchers.IO) { sessionStore.load() }
                mutex.withLock {
                    if (generation == 0L) current.value = restored
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                // Keep the encrypted session for a later startup if Keystore is unavailable.
            } finally {
                ready.value = true
            }
        }
    }

    fun api(session: Session = requireNotNull(current.value)): JellyfinApi = JellyfinApi(session, apiClient) {
        scope.launch {
            mutex.withLock {
                if (current.value === session) clearSession()
            }
        }
    }

    suspend fun connect(server: String, username: String, password: String) {
        val attempt = mutex.withLock { ++generation }
        val authenticated = JellyfinApi.authenticate(server, username, password, sessionStore.deviceId, apiClient)
        mutex.withLock {
            if (attempt != generation) return
            val caller = currentCoroutineContext()
            caller.ensureActive()
            try {
                withContext(Dispatchers.IO) { sessionStore.save(authenticated) }
                caller.ensureActive()
                current.value = authenticated
            } catch (error: CancellationException) {
                // A blocking commit can finish after cancellation.
                withContext(NonCancellable + Dispatchers.IO) {
                    current.value?.let(sessionStore::save) ?: sessionStore.clear()
                }
                throw error
            }
        }
    }

    private suspend fun clearSession() {
        current.value = null
        withContext(NonCancellable + Dispatchers.IO) { sessionStore.clear() }
    }

    suspend fun disconnect() {
        val previous = withContext(NonCancellable) {
            mutex.withLock {
                generation++
                val active = current.value
                clearSession()
                active
            }
        }
        if (previous != null) {
            try { JellyfinApi(previous, apiClient).logout() } catch (_: IOException) { /* Local sign out still succeeds. */ }
        }
    }
}
