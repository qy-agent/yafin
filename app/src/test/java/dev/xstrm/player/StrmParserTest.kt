package dev.xstrm.player

import dev.xstrm.data.ApiException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class StrmParserTest {
    @Test fun `BOM comments and CRLF do not become part of the video URL`() {
        val source = StrmParser.parse("\uFEFF# movie\r\n\r\n https://cdn.example/movie.mkv \r\n")
        assertEquals("https://cdn.example/movie.mkv", source.url.toString())
        assertTrue(source.headers.isEmpty())
    }

    @Test fun `Kodi request headers are URL decoded without altering signed query parameters`() {
        val source = StrmParser.parse("https://cdn.example/movie.mkv?sign=a%2Bb%26c%3D|User-Agent=Mozilla%2F5.0+Android&Referer=https%3A%2F%2Fcloud.example%2F")
        assertEquals("sign=a%2Bb%26c%3D", source.url.encodedQuery)
        assertEquals("Mozilla/5.0 Android", source.headers["User-Agent"])
        assertEquals("https://cloud.example/", source.headers["Referer"])
    }

    @Test fun `Jellyfin required headers override file headers case insensitively`() {
        val source = StrmParser.parse("https://cdn.example/movie|User-Agent=old", mapOf("user-agent" to "new", "Referer" to "https://origin.example/"))
        assertEquals(2, source.headers.size)
        assertEquals("new", source.headers["user-agent"])
    }

    @Test fun `VLC user agent and referrer options are supported`() {
        val source = StrmParser.parse("#EXTVLCOPT:http-user-agent=XStream\n#EXTVLCOPT:http-referrer=https://origin.example/\nhttps://cdn.example/video.mp4")
        assertEquals("XStream", source.headers["User-Agent"])
        assertEquals("https://origin.example/", source.headers["Referer"])
    }

    @Test fun `encoded pipes in a video path remain part of the URL`() {
        assertEquals("/movie%7Cpart.mp4", StrmParser.parse("https://cdn.example/movie%7Cpart.mp4").url.encodedPath)
    }

    @Test fun `unsupported schemes and server local paths fail with an actionable message`() {
        listOf("", "# comment", "/mnt/media/movie.mkv", "file:///media/movie.mkv", "javascript:alert(1)", "ftp://cdn.example/movie").forEach { content ->
            assertThrows(ApiException::class.java) { StrmParser.parse(content) }
        }
    }

    @Test fun `header injection and malformed header encodings are rejected`() {
        listOf("https://cdn.example/movie|Referer=test%0D%0AAuthorization%3Asecret", "https://cdn.example/movie|User-Agent=%ZZ", "https://cdn.example/movie|invalid").forEach {
            assertThrows(ApiException::class.java) { StrmParser.parse(it) }
        }
    }

    @Test fun `range and hop headers cannot override player byte range requests`() {
        val source = StrmParser.parse("https://cdn.example/movie|Range=bytes%3D0-&Host=evil.example&Connection=close")
        assertTrue(source.headers.isEmpty())
    }

    @Test fun `oversized files are rejected`() {
        assertThrows(ApiException::class.java) { StrmParser.parse("https://cdn.example/" + "a".repeat(StrmParser.MAX_BYTES)) }
    }
}
