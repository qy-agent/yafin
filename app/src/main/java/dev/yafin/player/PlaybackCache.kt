package dev.yafin.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import dev.yafin.data.Session
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl

/** One bounded cache per application; only progressive media uses it. */
@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackCache(context: Context) {
    private val directory = File(context.cacheDir, "playback")
    private val database = StandaloneDatabaseProvider(context.applicationContext)
    private val initialization = Mutex()
    private var cache: SimpleCache? = null

    suspend fun dataSourceFactory(upstream: DataSource.Factory, scope: String): DataSource.Factory = withContext(Dispatchers.IO) {
        try {
            val activeCache = initialization.withLock {
                cache ?: SimpleCache(directory, LeastRecentlyUsedCacheEvictor(MAX_BYTES), database).also { created ->
                    try {
                        created.checkInitialization()
                        cache = created
                    } catch (error: IOException) {
                        created.release()
                        throw error
                    }
                }
            }
            CacheDataSource.Factory().setCache(activeCache)
                .setCacheKeyFactory { spec -> key(scope, spec.key ?: spec.uri.toString()) }
                .setUpstreamDataSourceFactory { CacheUpstream(upstream.createDataSource()) }
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        } catch (error: IOException) {
            upstream
        }
    }

    // CacheDataSource must not persist a signed redirect beyond the session interceptor's TTL.
    private class CacheUpstream(private val upstream: DataSource) : DataSource by upstream {
        private var requestedUri: Uri? = null
        override fun open(dataSpec: DataSpec): Long {
            requestedUri = dataSpec.uri
            return upstream.open(dataSpec)
        }
        override fun getUri(): Uri? = requestedUri
        override fun close() { try { upstream.close() } finally { requestedUri = null } }
    }

    companion object {
        const val MAX_BYTES = 128L * 1024 * 1024

        fun scope(session: Session?, source: HttpUrl, headers: Map<String, String>, sourceId: String, playbackSessionId: String): String {
            val identity = listOf(playbackSessionId, session?.serverUrl.orEmpty(), session?.userId.orEmpty(), session?.accessToken.orEmpty(), sourceId, source.toString())
            val normalizedHeaders = headers.entries.map { it.key.lowercase() to it.value }.sortedBy { it.first }.flatMap { listOf(it.first, it.second) }
            return hash((identity + normalizedHeaders).joinToString("") { "${it.length}:$it" })
        }

        internal fun key(scope: String, uri: String): String = hash("$scope:$uri")
        private fun hash(value: String): String = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }
}
