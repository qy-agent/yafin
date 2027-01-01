package dev.yafin.player

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class PlaybackHeadersInterceptorTest {
    private val origin = MockWebServer()
    private val cdn = MockWebServer()
    @Before fun setup() { origin.start(); cdn.start() }
    @After fun cleanup() { origin.shutdown(); cdn.shutdown() }

    @Test fun `a Jellyfin 302 follows the CDN and removes credentials while retaining byte ranges`() {
        origin.enqueue(MockResponse().setResponseCode(302).addHeader("Location", cdn.url("/movie.mp4")))
        cdn.enqueue(MockResponse().setBody("video"))
        val client = OkHttpClient.Builder().addNetworkInterceptor(PlaybackHeadersInterceptor(origin.url("/"), "MediaBrowser Token=\"secret\"", origin.url("/video"), mapOf("User-Agent" to "Android", "Referer" to "https://cloud.example/"))).build()
        client.newCall(Request.Builder().url(origin.url("/video")).header("Range", "bytes=500-").build()).execute().use { assertEquals(200, it.code) }
        assertEquals("MediaBrowser Token=\"secret\"", origin.takeRequest().getHeader("Authorization"))
        val redirected = cdn.takeRequest()
        assertNull(redirected.getHeader("Authorization"))
        assertNull(redirected.getHeader("X-Emby-Token"))
        assertEquals("bytes=500-", redirected.getHeader("Range"))
        assertEquals("Android", redirected.getHeader("User-Agent"))
        assertEquals("https://cloud.example/", redirected.getHeader("Referer"))
    }

    @Test fun `STRM cookies and external authorization stay on their original origin`() {
        origin.enqueue(MockResponse().setResponseCode(302).addHeader("Location", cdn.url("/movie.mkv")))
        cdn.enqueue(MockResponse().setBody("video"))
        val externalClient = OkHttpClient.Builder().addNetworkInterceptor(
            PlaybackHeadersInterceptor(okhttp3.HttpUrl.Builder().scheme("https").host("jellyfin.example").build(), "jellyfin-secret", origin.url("/movie"), mapOf("Cookie" to "cloud=secret", "Authorization" to "Bearer cloud-token")),
        ).build()
        externalClient.newCall(Request.Builder().url(origin.url("/movie")).header("X-Emby-Token", "must-not-leak").build()).execute().close()
        val first = origin.takeRequest()
        assertEquals("Bearer cloud-token", first.getHeader("Authorization"))
        assertEquals("cloud=secret", first.getHeader("Cookie"))
        assertNull(first.getHeader("X-Emby-Token"))
        val redirected = cdn.takeRequest()
        assertNull(redirected.getHeader("Authorization"))
        assertNull(redirected.getHeader("Cookie"))
        assertNull(redirected.getHeader("X-Emby-Token"))
    }

    @Test fun `mixed case STRM credentials are stripped from redirects and independent segments`() {
        val headers = listOf("Authorization", "Proxy-Authorization", "Cookie", "X-API-Key",
            "X-Emby-Authorization", "X-Emby-Token", "X-MediaBrowser-Token").associateWith { "secret" }
        val source = origin.url("/manifest")
        origin.enqueue(MockResponse().setResponseCode(302).addHeader("Location", cdn.url("/manifest")))
        repeat(2) { cdn.enqueue(MockResponse().setBody("ok")) }
        val client = OkHttpClient.Builder().addNetworkInterceptor(
            PlaybackHeadersInterceptor(null, null, source, headers),
        ).build()
        client.newCall(Request.Builder().url(source).build()).execute().close()
        val segment = Request.Builder().url(cdn.url("/segment"))
        headers.keys.forEach { segment.header(it.uppercase(), "stale") }
        client.newCall(segment.build()).execute().close()
        val first = origin.takeRequest()
        headers.forEach { (name, value) -> assertEquals(value, first.getHeader(name)) }
        repeat(2) {
            val request = cdn.takeRequest()
            headers.keys.forEach { assertNull(request.getHeader(it)) }
        }
    }
}
