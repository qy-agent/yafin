package dev.yafin.player

import android.app.PictureInPictureParams
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.ui.PlayerView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.yafin.YafinApplication
import dev.yafin.data.ApiException
import dev.yafin.data.JellyfinApi
import dev.yafin.data.LibraryItem
import dev.yafin.data.MediaSource
import dev.yafin.data.PlaybackMode
import dev.yafin.data.Session
import dev.yafin.ui.ThemeColor
import dev.yafin.ui.ThemeMode
import dev.yafin.ui.YafinTheme
import dev.yafin.ui.userMessage
import java.util.concurrent.TimeUnit
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrl

@androidx.annotation.OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {
    private val graph get() = (application as YafinApplication).graph
    private var itemId = ""
    private var strmContent: String? = null
    private var item: LibraryItem? = null
    private var plan: PlaybackPlan? = null
    private var mediaSession: MediaSession? = null
    private var reporter: PlaybackReporter? = null
    private var playWhenReadyIntent = true
    private var pausingForStop = false
    private var positionKnown = false
    private var loadGeneration = 0L
    private var preparation: Job? = null
    private var preparer: PlaybackPreparer? = null
    private var streamSession: PlaybackStreamSession? = null
    private var ticker: Job? = null
    private val attemptedModes = mutableSetOf<PlaybackMode>()
    private var currentMode = PlaybackMode.DIRECT
    private var cacheSessionId = UUID.randomUUID().toString()
    private var audioIndex: Int? = null
    private var subtitleIndex: Int? = null
    @Volatile private var displayCapabilities = DisplayColorCapabilities()
    private var colorState = VideoColorState()
    private var playerView: PlayerView? = null
    private var player by mutableStateOf<ExoPlayer?>(null)
    private var state by mutableStateOf(PlayerUiState())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        itemId = intent.getStringExtra("item_id").orEmpty()
        strmContent = intent.getStringExtra("strm")
        savedInstanceState?.getString("cache_session_id")?.let { cacheSessionId = it }
        playWhenReadyIntent = savedInstanceState?.getBoolean("play_when_ready", true) ?: true
        displayCapabilities = DisplayColorCapabilities.detect(this)
        state = state.copy(
            title = intent.getStringExtra("title") ?: "视频播放",
            hdrMode = HdrMode.fromId(graph.preferences.state.value.hdrMode),
            displaySummary = displayCapabilities.summaryLabel(),
        )
        setContent {
            val preferences by graph.preferences.state.collectAsStateWithLifecycle()
            YafinTheme(
                themeMode = ThemeMode.fromId(preferences.themeMode),
                themeColor = ThemeColor.fromId(preferences.themeColor),
                updateSystemBars = false,
            ) {
                PlayerScreen(player, state, plan,
                    onBack = { finish() }, onSeek = ::seek,
                    onRetry = {
                        streamSession?.invalidate()
                        attemptedModes.clear()
                        load(mode = currentMode, position = currentPosition())
                    },
                    onTranscode = { load(mode = PlaybackMode.TRANSCODE, position = currentPosition()) },
                    onPip = ::enterPip,
                    onSpeed = { speed -> player?.setPlaybackSpeed(speed); graph.preferences.update { it.copy(speed = speed) }; state = state.copy(speed = speed) },
                    onHdrMode = { mode ->
                        if (HdrMode.fromId(graph.preferences.state.value.hdrMode) != mode) {
                            graph.preferences.update { it.copy(hdrMode = mode.id) }
                            state = state.copy(hdrMode = mode)
                            load(mode = currentMode, position = currentPosition())
                        }
                    },
                    onPlayerView = { view ->
                        playerView = view
                        applySurfaceHdrHeadroom(colorState)
                    },
                    onServerTrack = { type, index ->
                        if (type == C.TRACK_TYPE_AUDIO) audioIndex = index else subtitleIndex = index
                        val selected = plan?.source?.streams?.firstOrNull { it.index == index && it.type == "Subtitle" }
                        val bitmap = selected != null && !selected.isText && selected.codec?.lowercase() !in setOf("srt", "subrip", "vtt", "webvtt", "ass", "ssa")
                        val mode = when {
                            graph.preferences.state.value.forceTranscode -> PlaybackMode.TRANSCODE
                            type == C.TRACK_TYPE_AUDIO -> currentMode.transcodeAudio()
                            bitmap -> currentMode.transcodeVideo()
                            else -> currentMode
                        }
                        attemptedModes.clear()
                        load(mode = mode, position = currentPosition())
                    },
                )
            }
        }
        load(position = savedInstanceState?.takeIf { it.containsKey("position") }?.getLong("position"))
    }

    private fun currentPosition(): Long? =
        if (positionKnown) player?.currentPosition?.coerceAtLeast(0) ?: state.position else null

    private suspend fun checkLoad(generation: Long) {
        currentCoroutineContext().ensureActive()
        if (generation != loadGeneration) throw CancellationException("播放请求已过期")
    }

    private fun load(mode: PlaybackMode = if (graph.preferences.state.value.forceTranscode) PlaybackMode.TRANSCODE else PlaybackMode.DIRECT, position: Long? = null) {
        val generation = ++loadGeneration
        preparation?.cancel()
        disposePlayer()
        val preferences = graph.preferences.state.value
        positionKnown = position != null
        currentMode = if (strmContent != null) PlaybackMode.DIRECT else mode
        attemptedModes.add(currentMode)
        state = state.copy(loading = true, buffering = false, playing = false, playWhenReady = false, ended = false,
            position = position ?: 0L, error = null,
            message = when (currentMode) {
                PlaybackMode.DIRECT -> "正在解析播放地址"
                PlaybackMode.SERVER -> "正在准备服务器播放"
                else -> "正在准备服务器转码"
            }, speed = preferences.speed,
            canTranscode = false)
        preparation = lifecycleScope.launch {
            try {
                val local = strmContent
                val target: Long
                val resolved: PlaybackPlan
                if (local != null) {
                    val source = StrmParser.parse(local)
                    resolved = PlaybackPlan(source.url, source.headers, PlayMethod.DIRECT,
                        MediaSource(id = "local", path = source.url.toString(), supportsDirectPlay = true), "", isStrm = true)
                    target = position ?: 0L
                } else {
                    val session = awaitPlaybackSession(graph.sessionReady, graph.session)
                    checkLoad(generation)
                    if (preparer?.session !== session) {
                        preparer = null
                        streamSession = null
                        item = null
                        plan = null
                    }
                    if (session == null) throw ApiException("请先连接 Jellyfin 再播放媒体库影片")
                    if (itemId.isBlank()) throw ApiException("没有收到影片信息，请返回媒体库重新打开")
                    val requestedSubtitle = subtitleIndex ?: if (preferences.subtitleLanguage == "off") -1 else null
                    val loader = preparer ?: PlaybackPreparer(graph.api(session), itemId).also { preparer = it }
                    state = state.copy(canTranscode = mode != PlaybackMode.TRANSCODE)
                    val prepared = loader.prepare(mode, preferences.maxBitrate, audioIndex, requestedSubtitle, plan?.source?.id)
                    checkLoad(generation)
                    val details = prepared.item
                    item = details
                    target = position ?: if (intent.getBooleanExtra("resume", true)) details.resumeMs else 0L
                    state = state.copy(title = if (details.isEpisode) "${details.seriesName ?: details.name} · ${details.episodeLabel}" else details.name, duration = details.durationMs)
                    resolved = prepared.plan
                }
                checkLoad(generation)
                plan = resolved
                positionKnown = true
                state = state.copy(position = target)
                startPlayer(resolved, target, generation)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                checkLoad(generation)
                disposePlayer()
                state = state.copy(loading = false, buffering = false, playing = false, playWhenReady = false, error = userMessage(error))
            }
        }
    }

    private suspend fun startPlayer(resolved: PlaybackPlan, position: Long, generation: Long) {
        val session = preparer?.session
        val network = streamSession?.takeIf { it.matches(resolved.url, resolved.headers) }
            ?: PlaybackStreamSession(graph.client, resolved.url, resolved.headers, session?.serverUrl?.toHttpUrl(), session?.authorization()).also { streamSession = it }
        val mimeType = network.mimeType(resolved.source.container)
        checkLoad(generation)
        val http = OkHttpDataSource.Factory(network.client).setUserAgent(PlaybackStreamSession.USER_AGENT)
        val upstream = DefaultDataSource.Factory(this, http)
        val dataSources = if (mimeType == null && resolved.method == PlayMethod.DIRECT) {
            graph.playbackCache.dataSourceFactory(upstream, PlaybackCache.scope(session, resolved.url, resolved.headers, resolved.source.id, cacheSessionId))
        } else upstream
        checkLoad(generation)
        displayCapabilities = DisplayColorCapabilities.detect(this)
        state = state.copy(
            hdrMode = HdrMode.fromId(graph.preferences.state.value.hdrMode),
            displaySummary = displayCapabilities.summaryLabel(),
        )
        applyWindowColorState(VideoColorState())
        var activeExo: ExoPlayer? = null
        val renderers = HdrRenderersFactory(
            context = this,
            displayCapabilitiesProvider = { displayCapabilities },
            hdrModeProvider = { HdrMode.fromId(graph.preferences.state.value.hdrMode) },
            onColorStateChanged = { next ->
                if (activeExo != null && this@PlayerActivity.player === activeExo && !isDestroyed) applyWindowColorState(next)
            },
        ).setEnableDecoderFallback(true)
        val exo = ExoPlayer.Builder(this, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSources))
            .setLoadControl(DefaultLoadControl.Builder().setBackBuffer(
                PlaybackBufferPolicy.backBufferMs(resolved.source.bitrate, getSystemService(ActivityManager::class.java)?.memoryClass ?: 128), false,
            ).build())
            .setSeekBackIncrementMs(10_000).setSeekForwardIncrementMs(10_000)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setHandleAudioBecomingNoisy(true).build()
        activeExo = exo
        player = exo
        mediaSession = MediaSession.Builder(this, exo).build()
        val preferences = graph.preferences.state.value
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().apply {
            when (preferences.subtitleLanguage) {
                "zh" -> setPreferredTextLanguages("zh", "zho", "chi")
                "en" -> setPreferredTextLanguages("en", "eng")
                "off" -> setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            }
            val chosenSubtitle = resolved.source.streams.firstOrNull { it.index == subtitleIndex && it.type == "Subtitle" }
            if (subtitleIndex == -1 || chosenSubtitle != null && !chosenSubtitle.isText && chosenSubtitle.codec?.lowercase() !in setOf("srt", "subrip", "vtt", "webvtt", "ass", "ssa")) {
                setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            }
        }.build()
        exo.setPlaybackSpeed(preferences.speed)
        val media = MediaItem.Builder().setUri(resolved.url.toString()).setMediaId(itemId.ifBlank { "strm" })
        mimeType?.let(media::setMimeType)
        media.setSubtitleConfigurations(resolved.subtitles.map { subtitle ->
            val stream = subtitle.stream
            MediaItem.SubtitleConfiguration.Builder(android.net.Uri.parse(subtitle.url.toString()))
                .setId("jellyfin-subtitle-${stream.index}")
                .setMimeType(subtitle.mimeType)
                .setLanguage(when (stream.language) { "chi", "zho" -> "zh"; "eng" -> "en"; else -> stream.language })
                .setLabel(stream.displayTitle ?: stream.title ?: stream.language ?: "字幕 ${stream.index}")
                .setSelectionFlags((if (stream.isDefault) C.SELECTION_FLAG_DEFAULT else 0) or (if (stream.isForced) C.SELECTION_FLAG_FORCED else 0)).build()
        })
        var selectedTextApplied = false
        exo.addListener(object : Player.Listener {
            private var ended = false

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (this@PlayerActivity.player !== exo) return
                val nowEnded = playbackState == Player.STATE_ENDED
                if (ended == nowEnded) return
                ended = nowEnded
                if (ended) stopReporting(exo) else startReporting(exo, resolved, session)
            }
            override fun onEvents(player: Player, events: Player.Events) {
                if (this@PlayerActivity.player !== exo) return
                updateState(exo)
                setKeepScreenOn(exo.playWhenReady && exo.playbackState in setOf(Player.STATE_READY, Player.STATE_BUFFERING))
                if (exo.playbackState == Player.STATE_READY) reporter?.start(exo.currentPosition, !exo.playWhenReady, exo.isCurrentMediaItemSeekable)
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (this@PlayerActivity.player !== exo) return
                updatePipParams()
            }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (this@PlayerActivity.player !== exo) return
                if (!pausingForStop) playWhenReadyIntent = playWhenReady
                state = state.copy(playWhenReady = exo.playWhenReady)
                reporter?.progress(exo.currentPosition, !exo.playWhenReady, exo.isCurrentMediaItemSeekable)
            }
            override fun onTracksChanged(tracks: Tracks) {
                if (this@PlayerActivity.player !== exo) return
                if (!selectedTextApplied && subtitleIndex != null && requireNotNull(subtitleIndex) >= 0) {
                    tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }.forEach { group ->
                        (0 until group.length).firstOrNull { group.getTrackFormat(it).id == "jellyfin-subtitle-$subtitleIndex" && group.isTrackSupported(it) }?.let { index ->
                            selectedTextApplied = true
                            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, index)).build()
                        }
                    }
                }
                state = state.copy(revision = state.revision + 1)
            }
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (this@PlayerActivity.player !== exo) return
                reporter?.progress(exo.currentPosition, !exo.playWhenReady, exo.isCurrentMediaItemSeekable)
            }
            override fun onPlayerError(error: PlaybackException) {
                if (this@PlayerActivity.player !== exo) return
                val target = currentPosition()
                val fallback = PlaybackFallbackPolicy.next(resolved.mode, error)
                if (session != null && fallback != null && fallback !in attemptedModes) {
                    lifecycleScope.launch { if (this@PlayerActivity.player === exo) load(mode = fallback, position = target) }
                } else {
                    disposePlayer()
                    state = state.copy(loading = false, buffering = false, playing = false, playWhenReady = false,
                        position = target ?: state.position, error = playbackError(error))
                }
            }
        })
        state = state.copy(loading = false, buffering = true, position = position, method = (if (resolved.isStrm) "STRM · " else "") + resolved.method.label,
            canTranscode = session != null && resolved.mode != PlaybackMode.TRANSCODE, pipSupported = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE), error = null)
        startReporting(exo, resolved, session)
        exo.setMediaItem(media.build(), position.coerceAtLeast(0))
        exo.playWhenReady = playWhenReadyIntent && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        exo.prepare()
    }

    private fun startReporting(exo: ExoPlayer, resolved: PlaybackPlan, session: Session?) {
        if (session != null) {
            val reportingApi = JellyfinApi(session, graph.client.newBuilder().callTimeout(8, TimeUnit.SECONDS).build())
            reporter = PlaybackReporter(reportingApi, itemId, resolved) { success ->
                if (!isDestroyed && player === exo) state = state.copy(syncWarning = !success)
            }
        }
        ticker = lifecycleScope.launch {
            var ticks = 0
            while (true) {
                delay(500)
                if (player !== exo) break
                updateState(exo)
                if (++ticks % 20 == 0) reporter?.progress(exo.currentPosition, !exo.playWhenReady, exo.isCurrentMediaItemSeekable)
            }
        }
    }

    private fun updateState(exo: ExoPlayer) {
        state = state.copy(playing = exo.isPlaying, playWhenReady = exo.playWhenReady, buffering = exo.playbackState == Player.STATE_BUFFERING,
            position = exo.currentPosition.coerceAtLeast(0), duration = exo.duration.takeIf { it > 0 } ?: item?.durationMs ?: 0,
            seekable = exo.isCurrentMediaItemSeekable, ended = exo.playbackState == Player.STATE_ENDED)
    }

    private fun seek(position: Long) {
        val exo = player ?: return
        if (!exo.isCurrentMediaItemSeekable) return
        val target = if (state.duration > 0) position.coerceIn(0, state.duration) else position.coerceAtLeast(0)
        exo.seekTo(target)
        state = state.copy(position = target)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        displayCapabilities = DisplayColorCapabilities.detect(this)
        val mode = HdrMode.fromId(graph.preferences.state.value.hdrMode)
        state = state.copy(displaySummary = displayCapabilities.summaryLabel())
        val updated = HdrPlaybackPolicy.resolveState(
            source = colorState.source,
            output = colorState.output,
            toneMappingRequested = colorState.toneMappingRequested,
            toneMappingFallback = colorState.toneMappingFallback,
            display = displayCapabilities,
            mode = mode,
        )
        applyWindowColorState(updated)
    }

    private fun applyWindowColorState(next: VideoColorState) {
        colorState = next
        if (window.colorMode != next.windowColorMode) {
            window.colorMode = next.windowColorMode
        }
        applySurfaceHdrHeadroom(next)
        state = state.copy(colorBadge = next.badge, colorDetail = next.detail)
    }

    private fun applySurfaceHdrHeadroom(target: VideoColorState) {
        if (Build.VERSION.SDK_INT >= 35) {
            val mode = HdrMode.fromId(graph.preferences.state.value.hdrMode)
            window.desiredHdrHeadroom = 0f
            (playerView?.videoSurfaceView as? SurfaceView)?.setDesiredHdrHeadroom(
                HdrPlaybackPolicy.desiredSurfaceHdrHeadroom(target, mode),
            )
        }
    }

    private fun resetWindowColorMode() {
        colorState = VideoColorState()
        if (window.colorMode != ActivityInfo.COLOR_MODE_DEFAULT) {
            window.colorMode = ActivityInfo.COLOR_MODE_DEFAULT
        }
        if (Build.VERSION.SDK_INT >= 35) {
            window.desiredHdrHeadroom = 0f
            (playerView?.videoSurfaceView as? SurfaceView)?.setDesiredHdrHeadroom(0f)
        }
        state = state.copy(colorBadge = null, colorDetail = colorState.detail)
    }

    private fun setKeepScreenOn(enabled: Boolean) {
        if (enabled) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun updatePipParams() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        val bounds = android.graphics.Rect().also { window.decorView.getGlobalVisibleRect(it) }
        setPictureInPictureParams(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).setSourceRectHint(bounds).apply {
            if (Build.VERSION.SDK_INT >= 31) {
                setAutoEnterEnabled(graph.preferences.state.value.autoPip && player?.isPlaying == true)
                setSeamlessResizeEnabled(true)
            }
        }.build())
    }

    private fun enterPip() {
        if (player == null || !packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        val bounds = android.graphics.Rect().also { window.decorView.getGlobalVisibleRect(it) }
        enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).setSourceRectHint(bounds).build())
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < 31 && graph.preferences.state.value.autoPip && player?.isPlaying == true) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        state = state.copy(inPip = isInPictureInPictureMode)
    }

    override fun onStart() {
        super.onStart()
        pausingForStop = false
        if (playWhenReadyIntent && !isInPictureInPictureMode) player?.play()
    }

    override fun onStop() {
        super.onStop()
        if (!isInPictureInPictureMode) {
            pausingForStop = true
            player?.pause()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        currentPosition()?.let { outState.putLong("position", it) }
        outState.putBoolean("play_when_ready", playWhenReadyIntent)
        outState.putString("cache_session_id", cacheSessionId)
        super.onSaveInstanceState(outState)
    }

    private fun stopReporting(old: ExoPlayer?) {
        ticker?.cancel()
        ticker = null
        reporter?.stop(old?.currentPosition ?: state.position, old?.isCurrentMediaItemSeekable ?: false)
        reporter = null
    }

    private fun disposePlayer() {
        val old = player
        player = null
        stopReporting(old)
        mediaSession?.release(); mediaSession = null
        old?.release()
        setKeepScreenOn(false)
        resetWindowColorMode()
    }

    override fun onDestroy() {
        preparation?.cancel()
        disposePlayer()
        super.onDestroy()
    }

    companion object {
        fun play(context: Context, item: LibraryItem, resume: Boolean = true) {
            context.startActivity(Intent(context, PlayerActivity::class.java).putExtra("item_id", item.id).putExtra("title", item.displayName).putExtra("resume", resume))
        }
        fun playStrm(context: Context, title: String, content: String) {
            context.startActivity(Intent(context, PlayerActivity::class.java).putExtra("title", title).putExtra("strm", content))
        }
        private fun playbackError(error: PlaybackException): String = when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "视频地址拒绝了请求，直链可能已过期或需要正确的请求头"
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "无法连接视频地址，请检查网络或 STRM 链接后重试"
            PlaybackException.ERROR_CODE_DECODING_FAILED, PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> "设备无法解码这个视频格式，可尝试由 Jellyfin 转码播放"
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED, PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED -> "无法识别视频内容，请确认 STRM 指向视频文件或 HLS 播放地址"
            else -> "播放失败，请重试或检查 Jellyfin 的播放与转码设置"
        }
    }
}
