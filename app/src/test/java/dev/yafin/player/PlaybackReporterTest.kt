package dev.yafin.player

import dev.yafin.data.JellyfinApi
import dev.yafin.data.MediaSource
import dev.yafin.data.Session
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackReporterTest {
    private val server = MockWebServer()
    private val results = LinkedBlockingQueue<Boolean>()

    @Before fun setup() {
        server.start()
        Dispatchers.setMain(Dispatchers.Unconfined)
    }

    @After fun cleanup() {
        Dispatchers.resetMain()
        server.shutdown()
    }

    private fun reporter(method: PlayMethod = PlayMethod.DIRECT): PlaybackReporter {
        val session = Session(server.url("/").toString(), "user", "Alice", "token", "device")
        val plan = PlaybackPlan(server.url("/video"), emptyMap(), method, MediaSource(id = "source"), "session")
        return PlaybackReporter(JellyfinApi(session), "item", plan) { results.offer(it) }
    }

    private fun request() = requireNotNull(server.takeRequest(3, TimeUnit.SECONDS))
    private fun sync(success: Boolean) = assertEquals(success, results.poll(4, TimeUnit.SECONDS))

    @Test fun `only latest progress waits behind start and stop interrupts stalled progress`() {
        val release = CountDownLatch(1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path == "/Sessions/Playing") release.await(3, TimeUnit.SECONDS)
                if (request.path == "/Sessions/Playing/Progress") return MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)
                return MockResponse().setResponseCode(204)
            }
        }
        val reporter = reporter()
        reporter.start(0, false, true)
        assertEquals("/Sessions/Playing", request().path)
        repeat(1000) { reporter.progress(it.toLong(), true, true) }
        release.countDown()
        sync(true)
        val progress = request()
        assertEquals("/Sessions/Playing/Progress", progress.path)
        assertTrue(progress.body.readUtf8().contains("\"PositionTicks\":9990000"))
        reporter.progress(1000, false, true)
        reporter.stop(1001, true)
        reporter.stop(1002, true)
        val stop = request()
        assertEquals("/Sessions/Playing/Stopped", stop.path)
        assertTrue(stop.body.readUtf8().contains("\"PositionTicks\":10010000"))
        sync(true)
        assertEquals(3, server.requestCount)
    }

    @Test fun `start and stop retry in order and progress fails only after one retry`() {
        for (code in listOf(503, 204, 503, 503, 503, 204)) server.enqueue(MockResponse().setResponseCode(code))
        val reporter = reporter()
        reporter.start(0, false, true)
        sync(true)
        reporter.progress(123, true, true)
        sync(false)
        reporter.stop(234, true)
        sync(true)
        for (suffix in listOf("", "/Progress", "/Stopped")) {
            repeat(2) { assertEquals("/Sessions/Playing$suffix", request().path) }
        }
        assertTrue(results.isEmpty())
    }

    @Test fun `transcode cleanup retries even before start`() {
        repeat(2) { server.enqueue(MockResponse().setResponseCode(503)) }
        server.enqueue(MockResponse().setResponseCode(204))
        val reporter = reporter(PlayMethod.TRANSCODE)
        reporter.stop(0, false)
        reporter.start(0, false, false)
        sync(true)
        repeat(3) {
            val cleanup = request()
            assertEquals("DELETE", cleanup.method)
            assertEquals("session", cleanup.requestUrl?.queryParameter("PlaySessionId"))
        }
        assertEquals(3, server.requestCount)
    }
}
