package dev.yafin.data

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class JellyfinApiTest {
    private val server = MockWebServer()
    private lateinit var api: JellyfinApi
    @Before fun setup() {
        server.start()
        api = JellyfinApi(Session(server.url("/jellyfin/").toString(), "user", "Alice", "test-token", "device"))
    }
    @After fun cleanup() { server.shutdown() }
    private fun respond(body: String) { server.enqueue(MockResponse().addHeader("Content-Type", "application/json").setBody(body)) }

    @Test fun `implicit protocols distinguish LAN and public hosts`() {
        listOf("localhost", "127.0.0.2", "[::1]", "10.1.2.3", "192.168.1.1", "172.16.0.1",
            "172.31.255.254", "nas.local", "nas").forEach {
            assertEquals("http://$it:8096/base/", normalizeServerUrl("$it:8096/base"))
        }
        assertEquals("http://[::1]/", normalizeServerUrl("::1"))
        listOf("media.example.org", "10.media.example", "172.15.0.1", "172.32.0.1", "[2001:db8::1]").forEach {
            assertEquals("https://$it:80/", normalizeServerUrl("$it:80"))
        }
        assertEquals("http://media.example.org/", normalizeServerUrl("http://media.example.org"))
        assertEquals("https://nas/", normalizeServerUrl("https://nas"))
    }

    @Test fun `session and authentication logs omit tokens`() {
        assertFalse(api.session.toString().contains("test-token"))
        assertFalse(AuthenticationResult(token = "test-token").toString().contains("test-token"))
        assertTrue(WireJson.encodeToString(api.session).contains("test-token"))
    }

    @Test fun `client limits call duration and disallows protocol redirects`() {
        val client = JellyfinApi.httpClient()
        assertFalse(client.followSslRedirects)
        assertEquals(35_000, client.callTimeoutMillis)
    }

    @Test fun `GET retries transient responses at most twice`() {
        for (status in listOf(429, 502, 504)) server.enqueue(MockResponse().setResponseCode(status))
        respond("""{"Id":"unused"}""")
        val error = assertThrows(ApiException::class.java) { runBlocking { api.item("movie") } }
        assertEquals(504, error.status)
        assertEquals(3, server.requestCount)
    }

    @Test fun `GET recovers from temporary unavailability`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503))
        respond("""{"Id":"movie"}""")
        assertEquals("movie", api.item("movie").id)
        assertEquals(2, server.requestCount)
    }

    @Test fun `long Retry-After and writes never replay`() {
        server.enqueue(MockResponse().setResponseCode(429).addHeader("Retry-After", "60"))
        server.enqueue(MockResponse().setResponseCode(503).addHeader("Retry-After", "0"))
        respond("{}")
        assertEquals(429, assertThrows(ApiException::class.java) { runBlocking { api.item("movie") } }.status)
        assertEquals(503, assertThrows(ApiException::class.java) { runBlocking { api.setFavorite("movie", true) } }.status)
        assertEquals(2, server.requestCount)
    }

    @Test fun `only unauthorized responses invalidate an authenticated session`() {
        var invalidations = 0
        val authenticated = JellyfinApi(api.session, onUnauthorized = { invalidations++ })
        for (status in listOf(403, 404, 401)) {
            server.enqueue(MockResponse().setResponseCode(status))
            assertEquals(status, assertThrows(ApiException::class.java) { runBlocking { authenticated.item("movie") } }.status)
        }
        assertEquals(1, invalidations)
        assertEquals(3, server.requestCount)
    }

    @Test fun `cancelling a slow response interrupts the active body read`() = runBlocking {
        val started = CompletableDeferred<Call>()
        val client = JellyfinApi.httpClient().newBuilder().eventListener(object : EventListener() {
            override fun responseBodyStart(call: Call) { started.complete(call) }
        }).build()
        server.enqueue(MockResponse().setBody("""{"Id":"movie"}""").throttleBody(1, 250, TimeUnit.MILLISECONDS))
        val job = launch { JellyfinApi(api.session, client).item("movie") }
        withTimeout(2_000) {
            val call = started.await()
            job.cancelAndJoin()
            assertTrue(call.isCanceled())
        }
    }

    @Test fun `authentication preserves the password exactly and persists only a token`() = runBlocking {
        respond("""{"User":{"Id":"user","Name":"Alice"},"AccessToken":"test-token"}""")
        respond("""{"ServerName":"Private Cinema"}""")
        val session = JellyfinApi.authenticate(server.url("/jellyfin/").toString(), " Alice ", " password with spaces ", "device")
        val request = server.takeRequest()
        assertEquals("/jellyfin/Users/AuthenticateByName", request.path)
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("Alice", body["Username"]?.jsonPrimitive?.content)
        assertEquals(" password with spaces ", body["Pw"]?.jsonPrimitive?.content)
        assertEquals("Private Cinema", session.serverName)
        assertFalse(WireJson.encodeToString(session).contains("password with spaces"))
    }

    @Test fun `authentication errors do not reuse expired session error text`() {
        server.enqueue(MockResponse().setResponseCode(401))
        val error = assertThrows(ApiException::class.java) { runBlocking { JellyfinApi.authenticate(server.url("/").toString(), "user", "wrong", "device") } }
        assertEquals("用户名或密码不正确", error.message)
    }

    @Test fun `optional public server metadata cannot invalidate a successful login`() = runBlocking {
        respond("""{"User":{"Id":"user","Name":"Alice"},"AccessToken":"test-token"}""")
        respond("not valid json")
        val session = JellyfinApi.authenticate(server.url("/").toString(), "Alice", "password", "device")
        assertEquals("test-token", session.accessToken)
        assertEquals("Jellyfin", session.serverName)
    }

    @Test fun `pagination and sorting are passed to Jellyfin`() = runBlocking {
        respond("""{"Items":[{"Id":"movie","Name":"A Movie"}],"TotalRecordCount":120}""")
        val page = api.browse("library", 60, "DateCreated")
        assertEquals(120, page.total)
        val url = server.takeRequest().requestUrl!!
        assertEquals("60", url.queryParameter("StartIndex"))
        assertEquals("60", url.queryParameter("Limit"))
        assertEquals("library", url.queryParameter("ParentId"))
        assertEquals("DateCreated", url.queryParameter("SortBy"))
        assertEquals("Descending", url.queryParameter("SortOrder"))

        respond("""{"Items":[{"Id":"movie","Name":"A Movie"}],"TotalRecordCount":120}""")
        api.browse("library", 0, "DateCreated", ascending = true)
        val ascUrl = server.takeRequest().requestUrl!!
        assertEquals("DateCreated", ascUrl.queryParameter("SortBy"))
        assertEquals("Ascending", ascUrl.queryParameter("SortOrder"))

        respond("""{"Items":[{"Id":"movie","Name":"Z Movie"}],"TotalRecordCount":120}""")
        api.browse("library", 0, "SortName", ascending = false)
        val descNameUrl = server.takeRequest().requestUrl!!
        assertEquals("SortName", descNameUrl.queryParameter("SortBy"))
        assertEquals("Descending", descNameUrl.queryParameter("SortOrder"))
    }

    @Test fun `transcoding negotiation requests compatible HLS and selected server tracks`() = runBlocking {
        respond("""{"MediaSources":[],"PlaySessionId":"play"}""")
        api.playbackInfo("movie", mode = PlaybackMode.TRANSCODE, maxBitrate = 40_000_000, audioIndex = 2, subtitleIndex = 5)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("false", body["EnableDirectPlay"]?.jsonPrimitive?.content)
        assertEquals("false", body["AllowAudioStreamCopy"]?.jsonPrimitive?.content)
        assertEquals("false", body["AllowVideoStreamCopy"]?.jsonPrimitive?.content)
        assertEquals("40000000", body["MaxStreamingBitrate"]?.jsonPrimitive?.content)
        assertEquals("2", body["AudioStreamIndex"]?.jsonPrimitive?.content)
        assertEquals("5", body["SubtitleStreamIndex"]?.jsonPrimitive?.content)
        assertEquals("0", body["StartTimeTicks"]?.jsonPrimitive?.content)
        assertTrue(body["DeviceProfile"].toString().contains("hls"))
    }

    @Test fun `audio fallback allows compatible video copy and retains the selected source`() = runBlocking {
        respond("""{"MediaSources":[],"PlaySessionId":"play"}""")
        api.playbackInfo("movie", PlaybackMode.AUDIO_TRANSCODE, audioIndex = 4, mediaSourceId = "version2")
        val body = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals("false", body["EnableDirectPlay"]?.jsonPrimitive?.content)
        assertEquals("true", body["EnableDirectStream"]?.jsonPrimitive?.content)
        assertEquals("true", body["AllowVideoStreamCopy"]?.jsonPrimitive?.content)
        assertEquals("false", body["AllowAudioStreamCopy"]?.jsonPrimitive?.content)
        assertEquals("version2", body["MediaSourceId"]?.jsonPrimitive?.content)
        assertEquals("4", body["AudioStreamIndex"]?.jsonPrimitive?.content)
        assertEquals("h264,hevc", body["DeviceProfile"]?.jsonObject?.get("TranscodingProfiles")?.jsonArray?.first()?.jsonObject?.get("VideoCodec")?.jsonPrimitive?.content)
    }

    @Test fun `video fallback retains compatible audio and requests H264 output`() = runBlocking {
        respond("""{"MediaSources":[],"PlaySessionId":"play"}""")
        api.playbackInfo("movie", PlaybackMode.VIDEO_TRANSCODE)
        val body = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals("false", body["EnableDirectStream"]?.jsonPrimitive?.content)
        assertEquals("false", body["AllowVideoStreamCopy"]?.jsonPrimitive?.content)
        assertEquals("true", body["AllowAudioStreamCopy"]?.jsonPrimitive?.content)
        assertEquals("h264", body["DeviceProfile"]?.jsonObject?.get("TranscodingProfiles")?.jsonArray?.first()?.jsonObject?.get("VideoCodec")?.jsonPrimitive?.content)
    }

    @Test fun `playback reporting uses Jellyfin ticks instead of milliseconds`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(204))
        api.reportPlayback("Progress", "movie", "source", "play-session", "DirectPlay", 123_456, paused = true, canSeek = true)
        val request = server.takeRequest()
        assertEquals("/jellyfin/Sessions/Playing/Progress", request.path)
        assertTrue(request.getHeader("Authorization")!!.contains("test-token"))
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("1234560000", body["PositionTicks"]?.jsonPrimitive?.content)
        assertEquals("true", body["IsPaused"]?.jsonPrimitive?.content)
    }

    @Test fun `metadata refresh queues a scoped authenticated request and defaults to filling missing data`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(204))
        api.refreshMetadata("movie")
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/jellyfin/Items/movie/Refresh", request.requestUrl!!.encodedPath)
        assertTrue(request.getHeader("Authorization")!!.contains("test-token"))
        val url = request.requestUrl!!
        assertEquals("Default", url.queryParameter("metadataRefreshMode"))
        assertEquals("Default", url.queryParameter("imageRefreshMode"))
        assertEquals("false", url.queryParameter("replaceAllMetadata"))
        assertEquals("false", url.queryParameter("replaceAllImages"))
    }

    @Test fun `replacing metadata leaves existing images unless replacement is selected`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(204))
        api.refreshMetadata("series", replaceMetadata = true)
        val url = server.takeRequest().requestUrl!!
        assertEquals("FullRefresh", url.queryParameter("metadataRefreshMode"))
        assertEquals("true", url.queryParameter("replaceAllMetadata"))
        assertEquals("Default", url.queryParameter("imageRefreshMode"))
        assertEquals("false", url.queryParameter("replaceAllImages"))
    }

    @Test fun `image replacement can be requested independently of metadata replacement`() = runBlocking {
        for (replaceMetadata in listOf(false, true)) {
            server.enqueue(MockResponse().setResponseCode(204))
            api.refreshMetadata("movie", replaceMetadata = replaceMetadata, replaceImages = true)
            val url = server.takeRequest().requestUrl!!
            assertEquals(if (replaceMetadata) "FullRefresh" else "Default", url.queryParameter("metadataRefreshMode"))
            assertEquals(replaceMetadata.toString(), url.queryParameter("replaceAllMetadata"))
            assertEquals("FullRefresh", url.queryParameter("imageRefreshMode"))
            assertEquals("true", url.queryParameter("replaceAllImages"))
        }
    }

    @Test fun `metadata refresh permission errors explain the administrator requirement`() {
        server.enqueue(MockResponse().setResponseCode(403).setBody("signed-url-secret"))
        val error = assertThrows(ApiException::class.java) { runBlocking { api.refreshMetadata("movie") } }
        assertEquals(403, error.status)
        assertEquals("刷新元数据需要 Jellyfin 管理员权限", error.message)
        assertFalse(error.message.orEmpty().contains("signed-url-secret"))
    }

    @Test fun `metadata refresh preserves expired login and missing item errors`() {
        for (status in listOf(401, 404)) {
            server.enqueue(MockResponse().setResponseCode(status))
            val error = assertThrows(ApiException::class.java) { runBlocking { api.refreshMetadata("movie") } }
            assertEquals(status, error.status)
            assertFalse(error.message.orEmpty().contains("管理员"))
        }
    }

    @Test fun `null optional metadata from a server does not crash library decoding`() = runBlocking {
        respond("""{"Id":"movie","Name":"Movie","Overview":null,"ImageTags":null,"MediaSources":null,"UserData":null,"ExtraServerField":123}""")
        val item = api.item("movie")
        assertEquals("Movie", item.name)
        assertTrue(item.mediaSources.isEmpty())
        assertFalse(item.userData.played)
    }

    @Test fun `server error bodies containing signed URLs are not exposed to the UI`() {
        server.enqueue(MockResponse().setResponseCode(403).setBody("https://cdn.example/movie?token=secret"))
        val error = assertThrows(ApiException::class.java) { runBlocking { api.item("movie") } }
        assertEquals(403, error.status)
        assertFalse(error.message.orEmpty().contains("secret"))
    }

    @Test fun `server addresses retain proxy prefixes and reject embedded credentials`() {
        assertEquals("http://192.168.1.20:8096/jellyfin/", normalizeServerUrl("192.168.1.20:8096/jellyfin"))
        listOf("https://user:password@example.com", "https://example.com?api_key=secret", "https://example.com/#fragment", "ftp://example.com").forEach {
            assertThrows(ApiException::class.java) { normalizeServerUrl(it) }
        }
    }

    @Test fun `episode landscape thumbnails use episode primary image before series parent backdrop`() {
        val episodeWithPrimary = LibraryItem(
            id = "ep-1",
            name = "Pilot",
            type = "Episode",
            seriesId = "series-1",
            seriesPrimaryImageTag = "series-poster-tag",
            parentBackdropId = "series-1",
            parentBackdropTags = listOf("series-backdrop-tag"),
            imageTags = mapOf("Primary" to "ep-1-still-tag"),
        )
        val landscapeUrl = api.imageUrl(episodeWithPrimary, backdrop = true, width = 320)!!
        assertTrue(landscapeUrl.contains("/Items/ep-1/Images/Primary"))
        assertTrue(landscapeUrl.contains("tag=ep-1-still-tag"))

        val portraitUrl = api.imageUrl(episodeWithPrimary, backdrop = false)!!
        assertTrue(portraitUrl.contains("/Items/series-1/Images/Primary"))
        assertTrue(portraitUrl.contains("tag=series-poster-tag"))

        val episodeWithoutPrimary = episodeWithPrimary.copy(id = "ep-2", imageTags = emptyMap())
        val fallbackLandscapeUrl = api.imageUrl(episodeWithoutPrimary, backdrop = true, width = 320)!!
        assertTrue(fallbackLandscapeUrl.contains("/Items/series-1/Images/Backdrop/0"))
        assertTrue(fallbackLandscapeUrl.contains("tag=series-backdrop-tag"))
    }

    @Test fun `featured items request latest 3 or random 3 movies and series`() = runBlocking {
        respond("""{"Items":[{"Id":"m1","Name":"Latest 1"},{"Id":"s1","Name":"Latest 2"},{"Id":"m2","Name":"Latest 3"}]}""")
        val latest = api.featuredItems(random = false)
        assertEquals(3, latest.size)
        val latestUrl = server.takeRequest().requestUrl!!
        assertEquals("3", latestUrl.queryParameter("Limit"))
        assertEquals("Movie,Series", latestUrl.queryParameter("IncludeItemTypes"))
        assertEquals("DateCreated", latestUrl.queryParameter("SortBy"))
        assertEquals("Descending", latestUrl.queryParameter("SortOrder"))

        respond("""{"Items":[{"Id":"r1","Name":"Rand 1"},{"Id":"r2","Name":"Rand 2"},{"Id":"r3","Name":"Rand 3"}]}""")
        val random = api.featuredItems(random = true)
        assertEquals(3, random.size)
        val randomUrl = server.takeRequest().requestUrl!!
        assertEquals("3", randomUrl.queryParameter("Limit"))
        assertEquals("Movie,Series", randomUrl.queryParameter("IncludeItemTypes"))
        assertEquals("Random", randomUrl.queryParameter("SortBy"))
        assertEquals(null, randomUrl.queryParameter("SortOrder"))
    }
}
