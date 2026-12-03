package dev.yafin.player

import dev.yafin.data.ApiException
import dev.yafin.data.JellyfinApi
import dev.yafin.data.MediaSource
import dev.yafin.data.MediaStream
import dev.yafin.data.PlaybackInfo
import dev.yafin.data.PlaybackMode
import dev.yafin.data.Session
import dev.yafin.data.serverMediaUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackResolverTest {
    private val api = JellyfinApi(Session("https://jellyfin.example/jellyfin/", "user", "Alice", "token", "device"))
    private fun info(source: MediaSource) = PlaybackInfo(listOf(source), "play-session")

    @Test fun `remote STRM paths play directly even if the server cannot probe the codec`() {
        val result = PlaybackResolver.resolve(api, "movie", info(MediaSource(id = "source", path = "https://cloud.example/movie.mkv|User-Agent=Android", requiredHeaders = mapOf("Referer" to "https://origin.example/"))))
        assertEquals(PlayMethod.DIRECT, result.method)
        assertEquals("https://cloud.example/movie.mkv", result.url.toString())
        assertEquals("Android", result.headers["User-Agent"])
        assertEquals("https://origin.example/", result.headers["Referer"])
        assertTrue(result.isStrm)
    }

    @Test fun `transcoding fallback uses the server HLS address instead of the failing STRM`() {
        val source = MediaSource(id = "source", path = "https://cloud.example/movie.mkv", transcodingUrl = "/Videos/movie/master.m3u8?PlaySessionId=play-session")
        val result = PlaybackResolver.resolve(api, "movie", info(source), mode = PlaybackMode.TRANSCODE)
        assertEquals(PlayMethod.TRANSCODE, result.method)
        assertEquals("/jellyfin/Videos/movie/master.m3u8", result.url.encodedPath)
        assertEquals("play-session", result.url.queryParameter("PlaySessionId"))
    }

    @Test fun `transcoding does not depend on malformed direct link headers`() {
        val source = MediaSource(id = "source", path = "https://cloud.example/movie.mkv", requiredHeaders = mapOf("Bad\nHeader" to "value"), transcodingUrl = "/Videos/movie/master.m3u8")
        assertEquals(PlayMethod.TRANSCODE, PlaybackResolver.resolve(api, "movie", info(source), mode = PlaybackMode.TRANSCODE).method)
    }

    @Test fun `network fallback uses the authenticated server route without forcing reencoding`() {
        val source = MediaSource(id = "source", path = "https://cloud.example/movie.mp4", supportsDirectPlay = true,
            supportsDirectStream = true, directStreamUrl = "/Videos/movie/stream?Static=false")
        val result = PlaybackResolver.resolve(api, "movie", info(source), PlaybackMode.SERVER)
        assertEquals("jellyfin.example", result.url.host)
        assertEquals("false", result.url.queryParameter("Static"))
        assertEquals(PlayMethod.REMUX, result.method)
        assertEquals(PlaybackMode.SERVER, result.mode)
    }

    @Test fun `audio fallback prefers a server direct stream over remote direct play`() {
        val source = MediaSource(id = "source", path = "https://cloud.example/movie.mkv", supportsDirectPlay = true,
            supportsDirectStream = true, directStreamUrl = "/Videos/movie/stream?Static=false", transcodingUrl = "/Videos/movie/master.m3u8")
        val result = PlaybackResolver.resolve(api, "movie", info(source), PlaybackMode.AUDIO_TRANSCODE)
        assertEquals(PlayMethod.REMUX, result.method)
        assertEquals("jellyfin.example", result.url.host)
        assertEquals(PlaybackMode.AUDIO_TRANSCODE, result.mode)
    }

    @Test fun `a server local STRM path uses Jellyfin streaming instead of the Android filesystem`() {
        val result = PlaybackResolver.resolve(api, "movie", info(MediaSource(id = "source", path = "/media/movie.strm", supportsDirectPlay = true)))
        assertEquals("/jellyfin/Videos/movie/stream", result.url.encodedPath)
        assertEquals("true", result.url.queryParameter("Static"))
        assertEquals("source", result.url.queryParameter("MediaSourceId"))
        assertTrue(result.isStrm)
    }

    @Test fun `direct stream addresses preserve reverse proxy paths`() {
        val source = MediaSource(id = "source", supportsDirectStream = true, directStreamUrl = "/Videos/movie/stream?Static=false")
        val result = PlaybackResolver.resolve(api, "movie", info(source))
        assertEquals(PlayMethod.REMUX, result.method)
        assertEquals("https://jellyfin.example/jellyfin/Videos/movie/stream?Static=false", result.url.toString())
    }

    @Test fun `already prefixed server addresses do not duplicate the reverse proxy path`() {
        assertEquals("https://jellyfin.example/jellyfin/Videos/movie", serverMediaUrl(api.session.serverUrl, "/jellyfin/Videos/movie").toString())
        assertEquals("https://cdn.example/movie", serverMediaUrl(api.session.serverUrl, "https://cdn.example/movie").toString())
    }

    @Test fun `text subtitles are served by Jellyfin and bitmap subtitles are kept out of external text tracks`() {
        val source = MediaSource(id = "source", supportsDirectPlay = true, streams = listOf(
            MediaStream(index = 2, type = "Subtitle", codec = "subrip", isText = true),
            MediaStream(index = 3, type = "Subtitle", codec = "pgssub"),
        ))
        val result = PlaybackResolver.resolve(api, "movie", info(source))
        assertEquals(1, result.subtitles.size)
        assertEquals("/jellyfin/Videos/movie/source/Subtitles/2/0/Stream.vtt", result.subtitles.single().url.encodedPath)
        assertEquals("text/vtt", result.subtitles.single().mimeType)
    }

    @Test fun `the subtitle delivery URL determines its MIME type`() {
        val source = MediaSource(id = "source", supportsDirectPlay = true, streams = listOf(MediaStream(index = 2, type = "Subtitle", codec = "subrip", isText = true, deliveryUrl = "/Videos/movie/subtitle.srt")))
        assertEquals("application/x-subrip", PlaybackResolver.resolve(api, "movie", info(source)).subtitles.single().mimeType)
    }

    @Test fun `a selected version is preserved when several media sources exist`() {
        val info = PlaybackInfo(listOf(MediaSource(id = "first", path = "https://cdn.example/first"), MediaSource(id = "second", path = "https://cdn.example/second")))
        assertEquals("/second", PlaybackResolver.resolve(api, "movie", info, sourceId = "second").url.encodedPath)
    }

    @Test fun `missing media or disabled transcoding fails clearly`() {
        assertThrows(ApiException::class.java) { PlaybackResolver.resolve(api, "movie", PlaybackInfo()) }
        assertThrows(ApiException::class.java) { PlaybackResolver.resolve(api, "movie", info(MediaSource(id = "source", path = "https://cloud.example/movie")), PlaybackMode.TRANSCODE) }
        assertThrows(ApiException::class.java) { PlaybackResolver.resolve(api, "movie", PlaybackInfo(errorCode = "NotAllowed")) }
    }
}
