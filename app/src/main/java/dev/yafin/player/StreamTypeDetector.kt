package dev.yafin.player

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** Extensionless STRM links can redirect to an HLS/DASH manifest. */
object StreamTypeDetector {
    const val HLS = "application/x-mpegURL"
    const val DASH = "application/dash+xml"

    suspend fun detect(url: HttpUrl, container: String?, client: OkHttpClient): String? {
        fromPath(url)?.let { return it }
        when (container?.lowercase()?.substringBefore(',')) {
            "hls", "m3u8" -> return HLS
            "dash", "mpd" -> return DASH
            "mp4", "m4v", "mkv", "mov", "webm", "ts", "mpegts", "avi" -> return null
        }
        if (url.encodedPath.substringAfterLast('.').lowercase() in setOf("mp4", "m4v", "mkv", "mov", "webm", "ts", "avi")) return null
        return withContext(Dispatchers.IO) {
            try {
                client.newBuilder().callTimeout(5, TimeUnit.SECONDS).build()
                    .newCall(Request.Builder().url(url).header("Range", "bytes=0-1023").build()).execute().use { response ->
                        if (!response.isSuccessful) return@use null
                        fromPath(response.request.url)?.let { return@use it }
                        when (response.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase()) {
                            "application/vnd.apple.mpegurl", "application/x-mpegurl", "audio/mpegurl", "audio/x-mpegurl" -> return@use HLS
                            "application/dash+xml" -> return@use DASH
                        }
                        val bytes = ByteArray(1024)
                        var count = 0
                        response.body?.byteStream()?.use { input ->
                            while (count < bytes.size) {
                                val read = input.read(bytes, count, bytes.size - count)
                                if (read < 0) break
                                count += read
                            }
                        }
                        val prefix = String(bytes, 0, count, Charsets.UTF_8).removePrefix("\uFEFF").trimStart()
                        when { prefix.startsWith("#EXTM3U") -> HLS; prefix.contains("<MPD") -> DASH; else -> null }
                    }
            } catch (error: IOException) { null }
        }
    }

    private fun fromPath(url: HttpUrl): String? = when {
        url.encodedPath.endsWith(".m3u8", true) -> HLS
        url.encodedPath.endsWith(".mpd", true) -> DASH
        else -> null
    }
}
