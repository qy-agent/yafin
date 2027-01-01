package dev.yafin.player

import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response

/** Redirects and detected types belong to this source and its original credentials. */
class PlaybackStreamSession(
    baseClient: OkHttpClient,
    private val source: HttpUrl,
    headers: Map<String, String>,
    server: HttpUrl? = null,
    authorization: String? = null,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private val sourceHeaders = headers.toMap()
    private val redirects = PlaybackRedirectInterceptor(source, nowMs)
    private data class Detection(val container: String?, val result: StreamTypeResult, val time: Long)
    private var detection: Detection? = null
    val client: OkHttpClient = baseClient.newBuilder()
        .readTimeout(30, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .addInterceptor(redirects)
        .addInterceptor { chain ->
            // OkHttp bounds same-scheme redirects on each side of a single HTTP to HTTPS upgrade.
            val request = chain.request()
            val response = chain.proceed(request)
            val url = response.request.url
            if (!response.isRedirect || url.isHttps || (request.method != "GET" && request.method != "HEAD")) {
                return@addInterceptor response
            }
            val target = response.header("Location")?.let(url::resolve)
            if (target?.isHttps != true) return@addInterceptor response
            response.close()
            chain.proceed(request.newBuilder().url(target).build())
        }
        .addNetworkInterceptor(PlaybackHeadersInterceptor(server, authorization, source, sourceHeaders))
        .build()

    fun matches(url: HttpUrl, headers: Map<String, String>): Boolean = source == url && sourceHeaders == headers

    suspend fun mimeType(container: String?): String? {
        detection?.takeIf { it.container == container && nowMs() - it.time < REUSE_MS }?.let { return it.result.mimeType }
        val result = StreamTypeDetector.probe(source, container, client)
        if (result.cacheable) detection = Detection(container, result, nowMs())
        return result.mimeType
    }

    fun invalidate() {
        detection = null
        redirects.invalidate()
    }

    companion object {
        const val USER_AGENT = "Yafin/0.1.8"
        internal const val REUSE_MS = 30_000L
    }
}

private class PlaybackRedirectInterceptor(private val source: HttpUrl, private val nowMs: () -> Long) : Interceptor {
    private data class Redirect(val url: HttpUrl, val time: Long)
    @Volatile private var redirect: Redirect? = null

    fun invalidate() { redirect = null }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.method != "GET" || request.url != source) return chain.proceed(request)
        val cached = redirect?.takeIf { nowMs() - it.time < PlaybackStreamSession.REUSE_MS }
        val cachedResponse = cached?.let {
            try {
                chain.proceed(request.newBuilder().url(it.url).build())
            } catch (error: IOException) {
                if (chain.call().isCanceled()) throw error
                null
            }
        }
        val response = if (cachedResponse == null || cachedResponse.code in setOf(401, 403, 404, 410)) {
            cachedResponse?.close()
            if (cached != null) invalidate()
            // Retry only through the original STRM route, keeping its Range.
            chain.proceed(request)
        } else cachedResponse
        redirect = if (response.isSuccessful && response.request.url != source) Redirect(response.request.url, nowMs()) else null
        return response
    }
}
