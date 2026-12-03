package dev.yafin

import android.app.Application
import android.content.Context
import dev.yafin.data.JellyfinApi
import dev.yafin.data.PreferencesStore
import dev.yafin.data.Session
import dev.yafin.data.SessionStore
import dev.yafin.player.PlaybackCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    val client = JellyfinApi.httpClient()
    val playbackCache = PlaybackCache(context)
    private val current = MutableStateFlow(sessionStore.load())
    val session = current.asStateFlow()

    fun api(session: Session = requireNotNull(current.value)): JellyfinApi = JellyfinApi(session, client)

    suspend fun connect(server: String, username: String, password: String) {
        val session = JellyfinApi.authenticate(server, username, password, sessionStore.deviceId, client)
        withContext(Dispatchers.IO) { sessionStore.save(session) }
        current.value = session
    }

    suspend fun disconnect() {
        val previous = current.value
        current.value = null
        sessionStore.clear()
        if (previous != null) {
            try { api(previous).logout() } catch (error: java.io.IOException) { /* Local sign out still succeeds. */ }
        }
    }
}
