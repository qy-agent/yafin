package dev.yafin.data

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

class ApiException(message: String, val status: Int = 0, internal val retryAfterMs: Long = 0) : IOException(message)

val WireJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
}

fun normalizeServerUrl(input: String): String {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) throw ApiException("请输入 Jellyfin 服务器地址")
    val explicit = "://" in trimmed
    val address = if (trimmed.substringBefore('/') == "::1") "[::1]" + trimmed.removePrefix("::1") else trimmed
    val parsed = (if (explicit) address else "https://$address").toHttpUrlOrNull()
        ?: throw ApiException("服务器地址格式不正确，请使用 http:// 或 https:// 地址")
    val url = if (!explicit && isLocalHost(parsed.host)) "http://$address".toHttpUrl() else parsed
    if (url.username.isNotEmpty() || url.password.isNotEmpty() || url.query != null || url.fragment != null) {
        throw ApiException("请填写服务器地址，用户名和密码在下方输入")
    }
    return url.newBuilder().encodedPath(url.encodedPath.trimEnd('/') + "/").build().toString()
}

private fun isLocalHost(host: String): Boolean {
    val name = host.trimEnd('.')
    if (':' in name) return name == "::1"
    if ('.' !in name || name.endsWith(".local")) return true
    val parts = name.split('.')
    if (parts.size != 4 || parts.any { it.toIntOrNull() !in 0..255 }) return false
    return when (parts[0]) {
        "10", "127" -> true
        "192" -> parts[1] == "168"
        "172" -> parts[1].toInt() in 16..31
        else -> false
    }
}

/** Relative Jellyfin URLs retain a reverse proxy base path, e.g. /jellyfin/. */
fun serverMediaUrl(server: String, path: String): HttpUrl {
    path.toHttpUrlOrNull()?.let { return it }
    val base = server.toHttpUrl()
    val basePath = base.encodedPath.trimEnd('/')
    val relative = if (basePath.isNotEmpty() && path.startsWith("$basePath/")) path else path.trimStart('/')
    return base.resolve(relative) ?: throw ApiException("服务器返回了无效的播放地址")
}

fun sameOrigin(a: HttpUrl, b: HttpUrl): Boolean =
    a.scheme == b.scheme && a.host == b.host && a.port == b.port

fun defaultSortAscending(sort: String): Boolean = sort == "SortName"

class JellyfinApi(
    val session: Session,
    private val client: OkHttpClient = httpClient(),
    private val onUnauthorized: (() -> Unit)? = null,
) {
    private val base = session.serverUrl.toHttpUrl()

    fun url(path: String, query: Map<String, String> = emptyMap()): HttpUrl =
        base.newBuilder().addPathSegments(path.trimStart('/')).apply {
            query.forEach { (key, value) -> addQueryParameter(key, value) }
        }.build()

    fun imageUrl(item: LibraryItem, backdrop: Boolean = false, width: Int = 480): String? {
        val id: String
        val type: String
        val tag: String?
        when {
            backdrop && item.isEpisode && item.imageTags.containsKey("Primary") -> {
                id = item.id; type = "Primary"; tag = item.imageTags["Primary"]
            }
            backdrop && item.isEpisode && item.imageTags.containsKey("Thumb") -> {
                id = item.id; type = "Thumb"; tag = item.imageTags["Thumb"]
            }
            backdrop && item.backdropTags.isNotEmpty() -> {
                id = item.id; type = "Backdrop/0"; tag = item.backdropTags.first()
            }
            backdrop && item.parentBackdropId != null && item.parentBackdropTags.isNotEmpty() -> {
                id = item.parentBackdropId; type = "Backdrop/0"; tag = item.parentBackdropTags.first()
            }
            backdrop && item.imageTags.containsKey("Thumb") -> {
                id = item.id; type = "Thumb"; tag = item.imageTags["Thumb"]
            }
            item.isEpisode && item.seriesId != null && item.seriesPrimaryImageTag != null && !backdrop -> {
                id = item.seriesId; type = "Primary"; tag = item.seriesPrimaryImageTag
            }
            item.imageTags.containsKey("Primary") -> {
                id = item.id; type = "Primary"; tag = item.imageTags["Primary"]
            }
            item.isEpisode && item.seriesId != null && item.seriesPrimaryImageTag != null -> {
                id = item.seriesId; type = "Primary"; tag = item.seriesPrimaryImageTag
            }
            else -> return null
        }
        return url("Items/$id/Images/$type", mapOf("tag" to (tag ?: ""), "maxWidth" to "$width", "quality" to "90")).toString()
    }

    fun personImageUrl(person: Person): String? = person.imageTag?.let {
        url("Items/${person.id}/Images/Primary", mapOf("tag" to it, "maxWidth" to "200")).toString()
    }

    suspend fun libraries(): List<LibraryItem> = get<ItemPage>("Users/${session.userId}/Views").items
        .filter { it.collectionType == null || it.collectionType in setOf("movies", "tvshows", "boxsets", "homevideos", "mixed") }

    suspend fun resumeItems(): List<LibraryItem> = get<ItemPage>("Users/${session.userId}/Items/Resume", mapOf(
        "Limit" to "16", "MediaTypes" to "Video", "Fields" to LIST_FIELDS,
        "IncludeItemTypes" to "Movie,Episode", "EnableImageTypes" to "Primary,Backdrop,Thumb",
    )).items

    suspend fun latest(type: String): List<LibraryItem> = get<ItemPage>("Users/${session.userId}/Items", mapOf(
        "Limit" to "20", "Recursive" to "true", "IncludeItemTypes" to type,
        "SortBy" to "DateCreated", "SortOrder" to "Descending", "Fields" to LIST_FIELDS,
    )).items

    suspend fun featuredItems(random: Boolean, limit: Int = HeroPosterMode.COUNT): List<LibraryItem> {
        val params = mutableMapOf(
            "Limit" to "$limit",
            "Recursive" to "true",
            "IncludeItemTypes" to "Movie,Series",
            "SortBy" to if (random) "Random" else "DateCreated",
            "Fields" to LIST_FIELDS,
            "EnableImageTypes" to "Primary,Backdrop,Thumb",
        )
        if (!random) params["SortOrder"] = "Descending"
        return get<ItemPage>("Users/${session.userId}/Items", params).items
    }

    suspend fun nextUp(): List<LibraryItem> = get<ItemPage>("Shows/NextUp", mapOf(
        "UserId" to session.userId, "Limit" to "16", "Fields" to LIST_FIELDS,
    )).items

    suspend fun browse(
        parentId: String,
        start: Int = 0,
        sort: String = "SortName",
        favorites: Boolean = false,
        ascending: Boolean = defaultSortAscending(sort),
    ): ItemPage {
        val params = mutableMapOf(
            "Recursive" to "true", "IncludeItemTypes" to "Movie,Series", "Fields" to LIST_FIELDS,
            "StartIndex" to "$start", "Limit" to "60", "SortBy" to sort,
            "SortOrder" to if (ascending) "Ascending" else "Descending",
        )
        if (parentId.isNotEmpty()) params["ParentId"] = parentId
        if (favorites) params["Filters"] = "IsFavorite"
        return get("Users/${session.userId}/Items", params)
    }

    suspend fun search(term: String): ItemPage = get("Users/${session.userId}/Items", mapOf(
        "SearchTerm" to term, "Recursive" to "true", "IncludeItemTypes" to "Movie,Series,Episode",
        "Limit" to "80", "Fields" to LIST_FIELDS,
    ))

    suspend fun item(id: String): LibraryItem = get("Users/${session.userId}/Items/$id")

    suspend fun seasons(seriesId: String): List<LibraryItem> = get<ItemPage>("Shows/$seriesId/Seasons", mapOf(
        "UserId" to session.userId,
    )).items

    suspend fun episodes(seriesId: String, seasonId: String): List<LibraryItem> = get<ItemPage>("Shows/$seriesId/Episodes", mapOf(
        "UserId" to session.userId, "SeasonId" to seasonId, "Fields" to LIST_FIELDS,
    )).items

    suspend fun setFavorite(id: String, favorite: Boolean) {
        send("Users/${session.userId}/FavoriteItems/$id", if (favorite) "POST" else "DELETE")
    }

    suspend fun setPlayed(id: String, played: Boolean) {
        send("Users/${session.userId}/PlayedItems/$id", if (played) "POST" else "DELETE")
    }

    /** A successful response means the server queued the refresh, not that it finished. */
    suspend fun refreshMetadata(id: String, replaceMetadata: Boolean = false, replaceImages: Boolean = false) {
        try {
            send("Items/$id/Refresh", "POST", query = mapOf(
                "metadataRefreshMode" to if (replaceMetadata) "FullRefresh" else "Default",
                "imageRefreshMode" to if (replaceImages) "FullRefresh" else "Default",
                "replaceAllMetadata" to replaceMetadata.toString(),
                "replaceAllImages" to replaceImages.toString(),
            ))
        } catch (error: ApiException) {
            if (error.status == 403) throw ApiException("刷新元数据需要 Jellyfin 管理员权限", 403)
            throw error
        }
    }

    suspend fun playbackInfo(
        id: String,
        mode: PlaybackMode = PlaybackMode.DIRECT,
        maxBitrate: Int = 80_000_000,
        audioIndex: Int? = null,
        subtitleIndex: Int? = null,
        mediaSourceId: String? = null,
    ): PlaybackInfo {
        val body = buildJsonObject {
            put("UserId", session.userId)
            put("IsPlayback", true)
            put("AutoOpenLiveStream", true)
            // A zero based VOD timeline lets ExoPlayer seek and report absolute positions.
            put("StartTimeTicks", 0)
            put("MaxStreamingBitrate", maxBitrate)
            put("EnableDirectPlay", mode.enableDirectPlay)
            put("EnableDirectStream", mode.enableDirectStream)
            put("EnableTranscoding", true)
            put("AllowVideoStreamCopy", mode.copyVideo)
            put("AllowAudioStreamCopy", mode.copyAudio)
            audioIndex?.let { put("AudioStreamIndex", it) }
            subtitleIndex?.let { put("SubtitleStreamIndex", it) }
            mediaSourceId?.let { put("MediaSourceId", it) }
            put("DeviceProfile", deviceProfile(mode))
        }
        return request("Items/$id/PlaybackInfo", "POST", body = body)
    }

    suspend fun reportPlayback(
        event: String, itemId: String, sourceId: String, playSessionId: String,
        method: String, positionMs: Long, paused: Boolean, canSeek: Boolean,
    ) {
        send("Sessions/Playing${if (event.isBlank()) "" else "/$event"}", "POST", buildJsonObject {
            put("ItemId", itemId)
            put("MediaSourceId", sourceId)
            put("PlaySessionId", playSessionId)
            put("PlayMethod", method)
            put("PositionTicks", positionMs.coerceAtLeast(0) * 10_000)
            put("IsPaused", paused)
            put("CanSeek", canSeek)
        })
    }

    suspend fun stopTranscoding(playSessionId: String) {
        send("Videos/ActiveEncodings", "DELETE", query = mapOf(
            "DeviceId" to session.deviceId, "PlaySessionId" to playSessionId,
        ))
    }

    suspend fun logout() { send("Sessions/Logout", "POST") }

    private suspend inline fun <reified T> get(path: String, query: Map<String, String> = emptyMap()): T = request(path, "GET", query)

    private suspend inline fun <reified T> request(
        path: String, method: String, query: Map<String, String> = emptyMap(), body: JsonElement? = null,
    ): T = withContext(Dispatchers.IO) {
        val text = execute(buildRequest(path, method, query, body), readBody = true)
        WireJson.decodeFromString<T>(text ?: throw ApiException("服务器返回了空响应"))
    }

    private suspend fun send(
        path: String, method: String, body: JsonElement? = null, query: Map<String, String> = emptyMap(),
    ) {
        execute(buildRequest(path, method, query, body), readBody = false)
    }

    private fun buildRequest(path: String, method: String, query: Map<String, String>, body: JsonElement?): Request =
        Request.Builder().url(url(path, query)).header("Authorization", session.authorization())
            .header("Accept", "application/json")
            .method(method, if (method in setOf("POST", "PUT")) (body?.toString() ?: "{}").toRequestBody(JSON_TYPE) else null)
            .build()

    private suspend fun execute(request: Request, readBody: Boolean): String? {
        var remaining = 4_000L
        var retries = 0
        while (true) {
            try {
                return client.newCall(request).awaitBody(readBody)
            } catch (error: ApiException) {
                if (error.status == 401 && session.accessToken.isNotBlank()) onUnauthorized?.invoke()
                if (request.method != "GET" || error.status !in RETRYABLE || retries >= 2) throw error
                val wait = maxOf(250L shl retries, error.retryAfterMs)
                if (wait > remaining) throw error
                delay(wait)
                remaining -= wait
                retries++
            }
        }
    }

    companion object {
        private val RETRYABLE = setOf(429, 502, 503, 504)
        private const val LIST_FIELDS = "PrimaryImageAspectRatio,Overview"
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

        fun httpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(35, TimeUnit.SECONDS)
            .followRedirects(true).followSslRedirects(false)
            .retryOnConnectionFailure(false)
            // OkHttp otherwise replays even POST on a 503 with Retry-After: 0.
            .addNetworkInterceptor { chain ->
                val response = chain.proceed(chain.request())
                if (response.code == 503 && response.header("Retry-After")?.toLongOrNull() == 0L) {
                    response.newBuilder().removeHeader("Retry-After").build()
                } else response
            }.build()

        suspend fun authenticate(server: String, username: String, password: String, deviceId: String, client: OkHttpClient = httpClient()): Session {
            if (username.isBlank()) throw ApiException("请输入用户名")
            val temporary = Session(normalizeServerUrl(server), "", username.trim(), "", deviceId)
            val api = JellyfinApi(temporary, client)
            val result = try {
                api.request<AuthenticationResult>("Users/AuthenticateByName", "POST", body = buildJsonObject {
                    put("Username", username.trim()); put("Pw", password)
                })
            } catch (error: ApiException) {
                if (error.status == 401) throw ApiException("用户名或密码不正确", 401)
                throw error
            }
            if (result.user.id.isBlank() || result.token.isBlank()) throw ApiException("服务器没有返回有效的登录信息")
            val info = try {
                withTimeoutOrNull(3_000L) { api.get<PublicSystemInfo>("System/Info/Public") }
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                null
            }
            return temporary.copy(userId = result.user.id, userName = result.user.name, accessToken = result.token, serverName = info?.serverName ?: "Jellyfin")
        }

        private fun deviceProfile(mode: PlaybackMode): JsonElement = buildJsonObject {
            put("Name", "Yafin Android")
            put("MaxStreamingBitrate", 120_000_000)
            putJsonArray("DirectPlayProfiles") {
                add(buildJsonObject {
                    put("Container", "mp4,m4v,mkv,mov,webm,ts,mpegts")
                    put("Type", "Video")
                    put("VideoCodec", "h264,hevc,vp8,vp9,av1")
                    put("AudioCodec", "aac,mp3,opus,vorbis,flac")
                })
            }
            putJsonArray("TranscodingProfiles") {
                add(buildJsonObject {
                    put("Container", "ts"); put("Type", "Video"); put("Protocol", "hls")
                    put("Context", "Streaming"); put("VideoCodec", if (mode.copyVideo) "h264,hevc" else "h264"); put("AudioCodec", "aac")
                    put("MaxAudioChannels", "2"); put("MinSegments", 2); put("BreakOnNonKeyFrames", false)
                })
            }
            putJsonArray("SubtitleProfiles") {
                listOf("srt", "subrip", "vtt", "ass", "ssa").forEach { format ->
                    add(buildJsonObject { put("Format", format); put("Method", "External") })
                }
                listOf("pgssub", "dvdsub", "dvbsub").forEach { format ->
                    add(buildJsonObject { put("Format", format); put("Method", "Encode") })
                }
            }
        }
    }
}

private suspend fun Call.awaitBody(readBody: Boolean): String? = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) { continuation.resumeWithException(e) }

        override fun onResponse(call: Call, response: Response) {
            val result = runCatching {
                response.use {
                    if (!it.isSuccessful) throw it.apiError()
                    if (readBody) it.body?.string() else null
                }
            }
            continuation.resumeWith(result)
        }
    })
}

private fun Response.apiError(): ApiException {
    val message = when (code) {
        401 -> "登录已失效，请重新连接 Jellyfin"
        403 -> "当前账号没有访问权限"
        404 -> "没有找到该资源，请检查服务器地址或刷新媒体库"
        429 -> "请求过于频繁，请稍后重试"
        502, 503, 504 -> "Jellyfin 暂时不可用，请稍后重试"
        else -> "服务器请求失败（HTTP $code）"
    }
    val retryAfter = header("Retry-After")?.toLongOrNull()?.let { TimeUnit.SECONDS.toMillis(it) }
        ?: headers.getDate("Retry-After")?.time?.minus(System.currentTimeMillis())
    return ApiException(message, code, retryAfter ?: 0L)
}
