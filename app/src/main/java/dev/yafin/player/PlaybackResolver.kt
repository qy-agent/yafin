package dev.yafin.player

import dev.yafin.data.ApiException
import dev.yafin.data.JellyfinApi
import dev.yafin.data.MediaSource
import dev.yafin.data.MediaStream
import dev.yafin.data.PlaybackInfo
import dev.yafin.data.PlaybackMode
import dev.yafin.data.sameOrigin
import dev.yafin.data.serverMediaUrl
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.Response

enum class PlayMethod(val wireName: String, val label: String) {
    DIRECT("DirectPlay", "直连播放"), REMUX("DirectStream", "服务器直传"), TRANSCODE("Transcode", "服务器转码"),
}

data class PlaybackPlan(
    val url: HttpUrl,
    val headers: Map<String, String>,
    val method: PlayMethod,
    val source: MediaSource,
    val playSessionId: String,
    val subtitles: List<SubtitleSource> = emptyList(),
    val isStrm: Boolean = false,
    val mode: PlaybackMode = PlaybackMode.DIRECT,
)

data class SubtitleSource(val url: HttpUrl, val stream: MediaStream, val mimeType: String)

object PlaybackResolver {
    fun resolve(api: JellyfinApi, itemId: String, info: PlaybackInfo, mode: PlaybackMode = PlaybackMode.DIRECT, sourceId: String? = null): PlaybackPlan {
        if (!info.errorCode.isNullOrBlank()) throw ApiException("Jellyfin 无法播放该资源，请检查播放权限和媒体源")
        val source = info.sources.firstOrNull { it.id == sourceId } ?: info.sources.firstOrNull()
            ?: throw ApiException("该影片没有可播放的媒体源，请在 Jellyfin 中检查 STRM 地址或视频文件")
        val path = source.path.orEmpty()
        val remotePath = path.startsWith("https://", true) || path.startsWith("http://", true)
        val remote = if (remotePath && mode.allowRemote) StrmParser.parse(path, source.requiredHeaders) else null
        val isStrm = remotePath || path.endsWith(".strm", true)
        val method: PlayMethod
        val url: HttpUrl
        val headers: Map<String, String>
        when {
            remote != null -> {
                method = PlayMethod.DIRECT; url = remote.url; headers = remote.headers
            }
            mode.enableDirectPlay && source.supportsDirectPlay -> {
                method = PlayMethod.DIRECT
                url = api.url("Videos/$itemId/stream", mapOf(
                    "Static" to "true", "MediaSourceId" to source.id,
                    "DeviceId" to api.session.deviceId, "PlaySessionId" to info.playSessionId,
                ))
                headers = emptyMap()
            }
            mode.enableDirectStream && source.supportsDirectStream && !source.directStreamUrl.isNullOrBlank() -> {
                method = PlayMethod.REMUX; url = serverMediaUrl(api.session.serverUrl, source.directStreamUrl); headers = emptyMap()
            }
            !source.transcodingUrl.isNullOrBlank() -> {
                method = PlayMethod.TRANSCODE; url = serverMediaUrl(api.session.serverUrl, source.transcodingUrl); headers = emptyMap()
            }
            else -> throw ApiException("服务器没有提供兼容的播放地址，请检查 Jellyfin 的转码设置和账号权限")
        }
        val subtitles = source.streams.filter { it.type == "Subtitle" && (it.isText || it.codec?.lowercase() in setOf("srt", "subrip", "vtt", "webvtt", "ass", "ssa")) }
            .map { stream ->
                val codec = stream.codec?.lowercase()
                val format = if (codec in setOf("ass", "ssa")) "ass" else "vtt"
                val subtitleUrl = stream.deliveryUrl?.let { serverMediaUrl(api.session.serverUrl, it) }
                    ?: api.url("Videos/$itemId/${source.id}/Subtitles/${stream.index}/0/Stream.$format")
                val extension = subtitleUrl.encodedPath.substringAfterLast('.').lowercase()
                val mime = when (extension) { "ass", "ssa" -> "text/x-ssa"; "srt" -> "application/x-subrip"; else -> "text/vtt" }
                SubtitleSource(subtitleUrl, stream, mime)
            }
        return PlaybackPlan(url, headers, method, source, info.playSessionId, subtitles, isStrm, mode)
    }
}

/** Runs for every redirect hop. Jellyfin credentials only go to the Jellyfin origin. */
class PlaybackHeadersInterceptor(
    private val server: HttpUrl?,
    private val authorization: String?,
    private val source: HttpUrl,
    private val requiredHeaders: Map<String, String>,
) : Interceptor {
    private val sensitiveHeaders = setOf(
        "authorization", "proxy-authorization", "cookie", "x-api-key",
        "x-emby-authorization", "x-emby-token", "x-mediabrowser-token",
    )

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val builder = request.newBuilder()
        sensitiveHeaders.forEach(builder::removeHeader)
        val toServer = server != null && sameOrigin(server, request.url)
        val toSource = sameOrigin(source, request.url)
        requiredHeaders.forEach { (key, value) ->
            val sensitive = key.lowercase() in sensitiveHeaders
            if ((!sensitive || toSource) && !(toServer && key.equals("Authorization", true))) builder.header(key, value)
        }
        if (toServer && !authorization.isNullOrBlank()) builder.header("Authorization", authorization)
        return chain.proceed(builder.build())
    }
}
