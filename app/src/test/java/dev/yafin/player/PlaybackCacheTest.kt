package dev.yafin.player

import dev.yafin.data.Session
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PlaybackCacheTest {
    private val session = Session("https://jellyfin.example/", "user", "Alice", "token", "device")
    private val url = "https://cloud.example/play?sign=a%2Bb".toHttpUrl()

    @Test fun `cached media is separated by account credentials and signed URLs`() {
        val key = PlaybackCache.scope(session, url, emptyMap(), "source", "play")
        assertNotEquals(key, PlaybackCache.scope(session.copy(userId = "other"), url, emptyMap(), "source", "play"))
        assertNotEquals(key, PlaybackCache.scope(session.copy(accessToken = "new"), url, emptyMap(), "source", "play"))
        assertNotEquals(key, PlaybackCache.scope(session, "https://cloud.example/play?sign=a+b".toHttpUrl(), emptyMap(), "source", "play"))
        assertNotEquals(key, PlaybackCache.scope(session, url, mapOf("Cookie" to "private=yes"), "source", "play"))
    }

    @Test fun `header ordering and capitalization do not create separate caches`() {
        val first = mapOf("User-Agent" to "Android", "Cookie" to "a=b")
        val second = mapOf("cookie" to "a=b", "user-agent" to "Android")
        assertEquals(PlaybackCache.scope(session, url, first, "source", "play"), PlaybackCache.scope(session, url, second, "source", "play"))
    }

    @Test fun `different media and subtitle resources never share a cache entry`() {
        val scope = PlaybackCache.scope(session, url, emptyMap(), "source", "play")
        assertNotEquals(PlaybackCache.key(scope, url.toString()), PlaybackCache.key(scope, "https://jellyfin.example/subtitles/1.vtt"))
    }

    @Test fun `a new playback cannot reuse stale bytes behind the same STRM URL`() {
        assertNotEquals(PlaybackCache.scope(session, url, emptyMap(), "source", "first"),
            PlaybackCache.scope(session, url, emptyMap(), "source", "second"))
    }
}
