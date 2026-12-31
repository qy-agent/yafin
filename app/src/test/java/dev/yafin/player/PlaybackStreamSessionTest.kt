package dev.yafin.player

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PlaybackStreamSessionTest {
    private val origin = MockWebServer()
    private val cdn = MockWebServer()
    private val baseClient = OkHttpClient()
    @Before fun setup() { origin.start(); cdn.start() }
    @After fun cleanup() { origin.shutdown(); cdn.shutdown() }

    @Test fun `probing and playback share redirects without sending origin credentials to the CDN`() = runBlocking {
        val source = origin.url("/play?sign=a%2Bb")
        val target = cdn.url("/manifest?token=c%2Bd")
        origin.enqueue(MockResponse().setResponseCode(302).addHeader("Location", target))
        repeat(2) { cdn.enqueue(MockResponse().addHeader("Content-Type", "application/vnd.apple.mpegurl").setBody("#EXTM3U\n")) }
        val session = PlaybackStreamSession(baseClient, source, mapOf("Cookie" to "private=yes", "Authorization" to "Bearer cloud", "Referer" to "https://cloud.example/"))
        assertEquals(StreamTypeDetector.HLS, session.mimeType(null))
        assertEquals(StreamTypeDetector.HLS, session.mimeType(null))
        session.client.newCall(Request.Builder().url(source).header("Range", "bytes=4096-").build()).execute().close()
        assertEquals(1, origin.requestCount)
        assertEquals(2, cdn.requestCount)
        val first = origin.takeRequest()
        assertEquals("private=yes", first.getHeader("Cookie"))
        assertEquals("Bearer cloud", first.getHeader("Authorization"))
        assertEquals("sign=a%2Bb", first.requestUrl?.encodedQuery)
        repeat(2) { index ->
            val request = cdn.takeRequest()
            assertNull(request.getHeader("Cookie"))
            assertNull(request.getHeader("Authorization"))
            assertEquals("https://cloud.example/", request.getHeader("Referer"))
            assertEquals("token=c%2Bd", request.requestUrl?.encodedQuery)
            assertEquals(if (index == 0) "bytes=0-1023" else "bytes=4096-", request.getHeader("Range"))
        }
    }

    @Test fun `expired cached signatures refresh the original route and preserve Range`() = runBlocking {
        for (status in listOf(401, 403, 404, 410)) {
            val source = origin.url("/play/$status")
            origin.enqueue(MockResponse().setResponseCode(302).addHeader("Location", cdn.url("/old.mp4")))
            origin.enqueue(MockResponse().setResponseCode(302).addHeader("Location", cdn.url("/new.mp4")))
            cdn.enqueue(MockResponse().setBody("video"))
            cdn.enqueue(MockResponse().setResponseCode(status))
            cdn.enqueue(MockResponse().setBody("new video"))
            val session = PlaybackStreamSession(baseClient, source, emptyMap())
            assertNull(session.mimeType(null))
            session.client.newCall(Request.Builder().url(source).header("Range", "bytes=2048-").build()).execute().use { assertEquals(200, it.code) }
            origin.takeRequest()
            assertEquals("bytes=2048-", origin.takeRequest().getHeader("Range"))
            cdn.takeRequest()
            assertEquals("/old.mp4", cdn.takeRequest().path)
            val refreshed = cdn.takeRequest()
            assertEquals("/new.mp4", refreshed.path)
            assertEquals("bytes=2048-", refreshed.getHeader("Range"))
        }
    }

    @Test fun `failed cached connection retries the original request once with Range`() {
        val source = origin.url("/play")
        origin.enqueue(MockResponse().setResponseCode(302).addHeader("Location", cdn.url("/old")))
        origin.enqueue(MockResponse().setResponseCode(206).setBody("fresh"))
        cdn.enqueue(MockResponse().setBody("video"))
        cdn.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        val client = baseClient.newBuilder().retryOnConnectionFailure(false).build()
        val session = PlaybackStreamSession(client, source, emptyMap())
        session.client.newCall(Request.Builder().url(source).build()).execute().close()
        val request = Request.Builder().url(source).header("Range", "bytes=1024-").build()
        session.client.newCall(request).execute().use { assertEquals(206, it.code) }
        assertEquals(2, origin.requestCount)
        assertEquals(2, cdn.requestCount)
        origin.takeRequest()
        assertEquals("bytes=1024-", origin.takeRequest().getHeader("Range"))
    }

    @Test fun `types and redirects are rechecked after the short session TTL`() = runBlocking {
        var now = 0L
        val source = origin.url("/play")
        val session = PlaybackStreamSession(baseClient, source, emptyMap(), nowMs = { now })
        origin.enqueue(MockResponse().setResponseCode(302).addHeader("Location", cdn.url("/old.m3u8")))
        cdn.enqueue(MockResponse().setBody("#EXTM3U\n"))
        assertEquals(StreamTypeDetector.HLS, session.mimeType(null))
        now = 30_001
        origin.enqueue(MockResponse().setResponseCode(302).addHeader("Location", cdn.url("/new.mpd")))
        cdn.enqueue(MockResponse().setBody("<MPD/>"))
        assertEquals(StreamTypeDetector.DASH, session.mimeType(null))
        assertEquals(2, origin.requestCount)
        assertEquals(2, cdn.requestCount)
    }

    @Test fun `failed probes are retried and changed headers cannot reuse a session`() = runBlocking {
        val source = origin.url("/play")
        val session = PlaybackStreamSession(baseClient, source, mapOf("Cookie" to "first"))
        origin.enqueue(MockResponse().setResponseCode(403))
        origin.enqueue(MockResponse().addHeader("Content-Type", "application/vnd.apple.mpegurl").setBody("#EXTM3U\n"))
        assertNull(session.mimeType(null))
        assertEquals(StreamTypeDetector.HLS, session.mimeType(null))
        assertEquals(2, origin.requestCount)
        assertFalse(session.matches(source, mapOf("Cookie" to "second")))
    }

    @Test fun `canceling a probe cancels the HTTP call before headers arrive`() = runBlocking {
        origin.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val canceled = CompletableDeferred<Boolean>()
        val client = baseClient.newBuilder().eventListener(object : EventListener() {
            override fun callFailed(call: Call, ioe: IOException) { canceled.complete(call.isCanceled()) }
        }).build()
        val session = PlaybackStreamSession(client, origin.url("/play"), emptyMap())
        val job = launch(start = CoroutineStart.UNDISPATCHED) { session.mimeType(null) }
        assertNotNull(origin.takeRequest(2, TimeUnit.SECONDS))
        withTimeout(1_000) { job.cancelAndJoin() }
        assertTrue(withTimeout(2_000) { canceled.await() })
    }

    @Test fun `canceling a probe also interrupts a stalled response body`() = runBlocking {
        origin.enqueue(MockResponse().setBody("x").setHeader("Content-Length", "1024"))
        val headers = CompletableDeferred<Unit>()
        val canceled = CompletableDeferred<Boolean>()
        val client = baseClient.newBuilder().eventListener(object : EventListener() {
            override fun responseHeadersEnd(call: Call, response: Response) { headers.complete(Unit) }
            override fun callFailed(call: Call, ioe: IOException) { canceled.complete(call.isCanceled()) }
        }).build()
        val session = PlaybackStreamSession(client, origin.url("/play"), emptyMap())
        val job = launch(start = CoroutineStart.UNDISPATCHED) { session.mimeType(null) }
        withTimeout(2_000) { headers.await() }
        withTimeout(1_000) { job.cancelAndJoin() }
        assertTrue(withTimeout(2_000) { canceled.await() })
    }

    @Test fun `recognizable manifest prefixes do not wait for the complete probe body`() = runBlocking {
        origin.enqueue(MockResponse().setBody("#EXTM3U\n").setHeader("Content-Length", "1024"))
        assertEquals(StreamTypeDetector.HLS, withTimeout(1_000) { StreamTypeDetector.detect(origin.url("/play"), null, baseClient) })
    }

    @Test fun `known video response types do not wait for probe payload bytes`() = runBlocking {
        origin.enqueue(MockResponse().addHeader("Content-Type", "video/mp4").setBody("x").setHeader("Content-Length", "1024"))
        assertNull(withTimeout(1_000) { StreamTypeDetector.detect(origin.url("/play"), null, baseClient) })
    }
}
