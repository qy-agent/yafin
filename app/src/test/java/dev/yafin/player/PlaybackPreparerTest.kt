package dev.yafin.player

import dev.yafin.data.ApiException
import dev.yafin.data.JellyfinApi
import dev.yafin.data.PlaybackMode
import dev.yafin.data.Session
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PlaybackPreparerTest {
    private val server = MockWebServer()
    @Before fun setup() { server.start() }
    @After fun cleanup() { server.shutdown() }
    private fun session() = Session(server.url("/jellyfin/").toString(), "user", "Alice", "token", "device")

    @Test fun `only the active load receives the restored session`() = runTest {
        val ready = MutableStateFlow(false)
        val current = MutableStateFlow<Session?>(null)
        val received = mutableListOf<Session?>()
        fun load() = launch(start = CoroutineStart.UNDISPATCHED) { received += awaitPlaybackSession(ready, current) }
        load().cancelAndJoin()
        val active = load()
        assertTrue(received.isEmpty())
        current.value = session()
        ready.value = true
        active.join()
        assertEquals(listOf(current.value), received)
    }

    @Test fun `a ready load completes immediately and retries read the current session`() = runTest {
        val ready = MutableStateFlow(true)
        val current = MutableStateFlow<Session?>(null)
        val initial = launch(start = CoroutineStart.UNDISPATCHED) { assertNull(awaitPlaybackSession(ready, current)) }
        assertTrue(initial.isCompleted)
        current.value = session()
        assertSame(current.value, awaitPlaybackSession(ready, current))
    }

    @Test fun `initial requests run concurrently and retries refresh only playback negotiation`() = runBlocking {
        val initialRequests = CountDownLatch(2)
        val itemRequests = AtomicInteger()
        val playbackRequests = AtomicInteger()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                initialRequests.countDown()
                if (!initialRequests.await(2, TimeUnit.SECONDS)) return MockResponse().setResponseCode(503)
                val body = if (request.path?.contains("PlaybackInfo") == true) {
                    val id = playbackRequests.incrementAndGet()
                    """{"MediaSources":[{"Id":"source","Path":"https://cloud.example/video.mp4","SupportsDirectPlay":true,"TranscodingUrl":"/Videos/movie/master.m3u8"}],"PlaySessionId":"play-$id"}"""
                } else {
                    itemRequests.incrementAndGet()
                    """{"Id":"movie","Name":"Movie","UserData":{"PlaybackPositionTicks":60000000}}"""
                }
                return MockResponse().addHeader("Content-Type", "application/json").setBody(body)
            }
        }
        val preparer = PlaybackPreparer(JellyfinApi(session()), "movie")
        val first = preparer.prepare(PlaybackMode.DIRECT, 80_000_000)
        assertEquals(6_000L, first.item.resumeMs)
        assertEquals("play-1", first.plan.playSessionId)
        val second = preparer.prepare(PlaybackMode.AUDIO_TRANSCODE, 40_000_000, 4, -1, "source")
        assertEquals("play-2", second.plan.playSessionId)
        assertEquals(1, itemRequests.get())
        assertEquals(2, playbackRequests.get())
        repeat(2) { server.takeRequest() }
        val body = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals("source", body["MediaSourceId"]?.jsonPrimitive?.content)
        assertEquals("4", body["AudioStreamIndex"]?.jsonPrimitive?.content)
        assertEquals("-1", body["SubtitleStreamIndex"]?.jsonPrimitive?.content)
    }

    @Test fun `failed negotiation cancels the parallel details request`() = runBlocking {
        val detailsStarted = CountDownLatch(1)
        val canceled = CompletableDeferred<Unit>()
        val client = JellyfinApi.httpClient().newBuilder().eventListener(object : EventListener() {
            override fun callFailed(call: Call, ioe: IOException) {
                if (call.isCanceled()) canceled.complete(Unit)
            }
        }).build()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path?.contains("PlaybackInfo") == true) {
                    detailsStarted.await(2, TimeUnit.SECONDS)
                    return MockResponse().setResponseCode(503)
                }
                detailsStarted.countDown()
                return MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)
            }
        }
        val preparer = PlaybackPreparer(JellyfinApi(session(), client), "movie")
        assertThrows(ApiException::class.java) { runBlocking { preparer.prepare(PlaybackMode.DIRECT, 80_000_000) } }
        withTimeout(2_000) { canceled.await() }
    }
}
