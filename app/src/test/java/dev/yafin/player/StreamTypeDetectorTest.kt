package dev.yafin.player

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class StreamTypeDetectorTest {
    private val server = MockWebServer()
    private val client = OkHttpClient()
    @Before fun setup() { server.start() }
    @After fun cleanup() { server.shutdown() }

    @Test fun `extensionless signed links detect HLS from response type and retain signatures`() = runBlocking {
        server.enqueue(MockResponse().addHeader("Content-Type", "application/vnd.apple.mpegurl; charset=utf-8").setBody("#EXTM3U\n"))
        assertEquals(StreamTypeDetector.HLS, StreamTypeDetector.detect(server.url("/play?sign=a%2Bb"), null, client))
        val request = server.takeRequest()
        assertEquals("bytes=0-1023", request.getHeader("Range"))
        assertEquals("sign=a%2Bb", request.requestUrl?.encodedQuery)
    }

    @Test fun `a redirect with generic content type detects the actual manifest contents`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", server.url("/manifest")))
        server.enqueue(MockResponse().addHeader("Content-Type", "application/octet-stream").setBody("#EXTM3U\n#EXT-X-VERSION:3\n"))
        assertEquals(StreamTypeDetector.HLS, StreamTypeDetector.detect(server.url("/redirect"), null, client))
    }

    @Test fun `known MP4 links do not make an extra request and HTTP errors defer to normal playback`() = runBlocking {
        assertNull(StreamTypeDetector.detect(server.url("/video.mp4"), null, client))
        assertEquals(0, server.requestCount)
        server.enqueue(MockResponse().setResponseCode(403))
        assertNull(StreamTypeDetector.detect(server.url("/play"), null, client))
    }
}
