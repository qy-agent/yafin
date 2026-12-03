package dev.yafin.player

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal data class StreamTypeResult(val mimeType: String?, val cacheable: Boolean)

/** Extensionless STRM links can redirect to an HLS/DASH manifest. */
object StreamTypeDetector {
    const val HLS = "application/x-mpegURL"
    const val DASH = "application/dash+xml"

    suspend fun detect(url: HttpUrl, container: String?, client: OkHttpClient): String? = probe(url, container, client).mimeType

    internal suspend fun probe(url: HttpUrl, container: String?, client: OkHttpClient): StreamTypeResult {
        fromPath(url)?.let { return StreamTypeResult(it, true) }
        when (container?.lowercase()?.substringBefore(',')) {
            "hls", "m3u8" -> return StreamTypeResult(HLS, true)
            "dash", "mpd" -> return StreamTypeResult(DASH, true)
            "mp4", "m4v", "mkv", "mov", "webm", "ts", "mpegts", "avi" -> return StreamTypeResult(null, true)
        }
        if (url.encodedPath.substringAfterLast('.').lowercase() in setOf("mp4", "m4v", "mkv", "mov", "webm", "ts", "avi")) return StreamTypeResult(null, true)
        val call = client.newBuilder().callTimeout(5, TimeUnit.SECONDS).build()
            .newCall(Request.Builder().url(url).header("Range", "bytes=0-1023").header("User-Agent", PlaybackStreamSession.USER_AGENT).build())
        return try {
            // Keep cancellation attached until body sniffing finishes, not only until headers arrive.
            suspendCancellableCoroutine { continuation ->
                continuation.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (continuation.isActive) continuation.resumeWithException(e)
                    }
                    override fun onResponse(call: Call, response: Response) {
                        try {
                            val result = response.use(::inspect)
                            if (continuation.isActive) continuation.resume(result)
                        } catch (error: Exception) {
                            if (continuation.isActive) continuation.resumeWithException(error)
                        }
                    }
                })
            }
        } catch (error: IOException) {
            StreamTypeResult(null, false)
        }
    }

    private fun inspect(response: Response): StreamTypeResult {
        if (!response.isSuccessful) return StreamTypeResult(null, false)
        fromPath(response.request.url)?.let { return StreamTypeResult(it, true) }
        when (response.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase()) {
            "application/vnd.apple.mpegurl", "application/x-mpegurl", "audio/mpegurl", "audio/x-mpegurl" -> return StreamTypeResult(HLS, true)
            "application/dash+xml" -> return StreamTypeResult(DASH, true)
            "video/mp4", "video/x-matroska", "video/webm", "video/quicktime", "video/mp2t", "video/x-msvideo" -> return StreamTypeResult(null, true)
        }
        val bytes = ByteArray(1024)
        var count = 0
        response.body?.byteStream()?.let { input ->
            while (count < bytes.size) {
                val read = input.read(bytes, count, bytes.size - count)
                if (read < 0) break
                count += read
                val prefix = String(bytes, 0, count, Charsets.UTF_8).removePrefix("\uFEFF").trimStart()
                // A slow server need not deliver all 1024 bytes once the manifest is recognizable.
                if (prefix.startsWith("#EXTM3U")) return StreamTypeResult(HLS, true)
                if (prefix.contains("<MPD")) return StreamTypeResult(DASH, true)
            }
        }
        return StreamTypeResult(null, true)
    }

    private fun fromPath(url: HttpUrl): String? = when {
        url.encodedPath.endsWith(".m3u8", true) -> HLS
        url.encodedPath.endsWith(".mpd", true) -> DASH
        else -> null
    }
}
