package dev.yafin.player

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import dev.yafin.ui.Accent
import dev.yafin.ui.Ink
import dev.yafin.ui.Muted
import dev.yafin.ui.OverlayAccent
import dev.yafin.ui.PlayButton
import dev.yafin.ui.formatTime
import java.util.Locale
import kotlinx.coroutines.delay

data class PlayerUiState(
    val title: String = "视频播放", val loading: Boolean = true, val buffering: Boolean = false,
    val playing: Boolean = false, val playWhenReady: Boolean = false, val ended: Boolean = false,
    val position: Long = 0, val duration: Long = 0, val seekable: Boolean = false,
    val speed: Float = 1f, val method: String = "", val message: String = "正在准备播放",
    val error: String? = null, val canTranscode: Boolean = false,
    val pipSupported: Boolean = false, val inPip: Boolean = false,
    val syncWarning: Boolean = false, val revision: Int = 0,
    val hdrMode: HdrMode = HdrMode.AUTO, val colorBadge: String? = null,
    val colorDetail: String = "当前画面：SDR", val displaySummary: String = "",
)

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    player: ExoPlayer?, state: PlayerUiState, plan: PlaybackPlan?,
    onBack: () -> Unit, onSeek: (Long) -> Unit, onRetry: () -> Unit,
    onTranscode: () -> Unit, onPip: () -> Unit, onSpeed: (Float) -> Unit,
    onHdrMode: (HdrMode) -> Unit, onPlayerView: (PlayerView?) -> Unit,
    onServerTrack: (Int, Int) -> Unit,
) {
    var visible by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var interaction by remember { mutableIntStateOf(0) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var scrubbing by remember { mutableStateOf<Float?>(null) }
    var flash by remember { mutableStateOf<String?>(null) }
    var flashCount by remember { mutableIntStateOf(0) }
    val latest by rememberUpdatedState(state)
    val seek by rememberUpdatedState(onSeek)
    val playerViewCallback by rememberUpdatedState(onPlayerView)
    LaunchedEffect(visible, state.playing, dialog, interaction, locked) {
        if (visible && state.playing && dialog == null && !locked) { delay(3500); visible = false }
    }
    LaunchedEffect(flashCount) { if (flash != null) { delay(800); flash = null } }
    LaunchedEffect(state.loading, state.error) { if (state.loading || state.error != null) { visible = true; dialog = null } }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { context -> PlayerView(context).apply {
            useController = false
            setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
            setShutterBackgroundColor(android.graphics.Color.BLACK)
            subtitleView?.setFractionalTextSize(0.05f)
            playerViewCallback(this)
        } }, update = {
            if (it.player !== player) it.player = player
            if (it.resizeMode != resizeMode) it.resizeMode = resizeMode
            playerViewCallback(it)
        }, modifier = Modifier.fillMaxSize(), onRelease = {
            it.player = null
            playerViewCallback(null)
        })
        if (!state.inPip) {
            Box(Modifier.fillMaxSize().pointerInput(player, locked) {
                detectTapGestures(onTap = { if (!locked) { visible = !visible; interaction++ } }, onDoubleTap = { point ->
                    if (!locked && latest.seekable) {
                        val forward = point.x >= size.width / 2
                        seek(latest.position + if (forward) 10_000 else -10_000)
                        flash = if (forward) "+10 秒" else "−10 秒"; flashCount++; interaction++
                    }
                })
            })
            if (visible && !locked) {
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent, Color.Black.copy(alpha = 0.85f)))))
                    Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") }
                        Column(Modifier.weight(1f).padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(state.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val subtitle = listOfNotNull(state.method.ifBlank { null }, state.colorBadge).joinToString(" · ")
                            Text(if (state.syncWarning) "进度同步暂时失败，正在重试" else subtitle, fontSize = 10.sp, color = if (state.syncWarning) Muted else OverlayAccent)
                        }
                        if (player != null && state.error == null) {
                            IconButton(onClick = { dialog = "subtitles"; interaction++ }) { Icon(Icons.Rounded.Subtitles, "字幕") }
                            IconButton(onClick = { dialog = "audio"; interaction++ }) { Icon(Icons.AutoMirrored.Rounded.VolumeUp, "音轨") }
                            if (state.pipSupported) IconButton(onClick = onPip) { Icon(Icons.Rounded.PictureInPictureAlt, "小窗播放") }
                        }
                    }
                    if (!state.loading && state.error == null && player != null) {
                        Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(34.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { onSeek(state.position - 10_000); interaction++ }, enabled = state.seekable, modifier = Modifier.size(52.dp)) { Icon(Icons.Rounded.Replay10, "后退十秒", Modifier.size(30.dp)) }
                            IconButton(onClick = {
                                if (state.ended) { onSeek(0); player.play() }
                                else if (state.playWhenReady) player.pause() else player.play()
                                interaction++
                            }, modifier = Modifier.size(68.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f))) {
                                Icon(if (state.playWhenReady && !state.ended) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    if (state.playWhenReady && !state.ended) "暂停" else "播放", Modifier.size(44.dp))
                            }
                            IconButton(onClick = { onSeek(state.position + 10_000); interaction++ }, enabled = state.seekable, modifier = Modifier.size(52.dp)) { Icon(Icons.Rounded.Forward10, "前进十秒", Modifier.size(30.dp)) }
                        }
                        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 26.dp, vertical = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(formatTime(scrubbing?.toLong() ?: state.position), fontSize = 11.sp)
                                Slider(value = (scrubbing ?: state.position.toFloat()).coerceIn(0f, state.duration.coerceAtLeast(1).toFloat()),
                                    onValueChange = { scrubbing = it; interaction++ }, onValueChangeFinished = { scrubbing?.let { onSeek(it.toLong()) }; scrubbing = null },
                                    valueRange = 0f..state.duration.coerceAtLeast(1).toFloat(), enabled = state.seekable && state.duration > 0, modifier = Modifier.weight(1f))
                                Text(if (state.duration > 0) formatTime(state.duration) else "直播", fontSize = 11.sp)
                            }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { dialog = "speed"; interaction++ }) { Text("${formatSpeed(state.speed)} 倍速", fontSize = 12.sp, color = Color.White) }
                                TextButton(onClick = {
                                    resizeMode = when (resizeMode) { AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM; AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL; else -> AspectRatioFrameLayout.RESIZE_MODE_FIT }
                                    interaction++
                                }) {
                                    Icon(Icons.Rounded.Fullscreen, null, Modifier.size(17.dp), tint = Color.White); Spacer(Modifier.width(5.dp))
                                    Text(when (resizeMode) { AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "裁剪"; AspectRatioFrameLayout.RESIZE_MODE_FILL -> "拉伸"; else -> "适应" }, fontSize = 12.sp, color = Color.White)
                                }
                                TextButton(onClick = { dialog = "hdr"; interaction++ }) {
                                    Text(state.colorBadge ?: "色彩", fontSize = 12.sp, color = Color.White)
                                }
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = { locked = true; visible = false }) { Icon(Icons.Rounded.LockOpen, "锁定控制", Modifier.size(20.dp)) }
                            }
                        }
                    }
                }
            }
            if (locked) IconButton(onClick = { locked = false; visible = true; interaction++ }, modifier = Modifier.align(Alignment.CenterEnd).padding(20.dp)
                .clip(CircleShape).background(Color.Black.copy(alpha = 0.5f))) { Icon(Icons.Rounded.Lock, "解锁控制", tint = Color.White) }
            if (flash != null) Text(flash.orEmpty(), Modifier.align(Alignment.Center).clip(RoundedCornerShape(10.dp)).background(Ink.copy(alpha = 0.9f)).padding(20.dp), fontWeight = FontWeight.Bold, fontSize = 18.sp)
            if (state.loading || state.buffering && !visible) Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 2.dp)
                if (state.loading) Text(state.message, color = Muted, fontSize = 12.sp)
            }
            if (state.error != null) Column(Modifier.align(Alignment.Center).widthIn(max = 460.dp).padding(28.dp).clip(RoundedCornerShape(18.dp)).background(Ink).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("暂时无法播放", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(state.error, color = Muted, fontSize = 13.sp, lineHeight = 21.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PlayButton("重试", onClick = onRetry)
                    if (state.canTranscode) TextButton(onClick = onTranscode) { Text("服务器转码") }
                }
            }
            when (dialog) {
                "speed" -> AlertDialog(onDismissRequest = { dialog = null }, title = { Text("播放速度") },
                    text = { Column(Modifier.verticalScroll(rememberScrollState())) { listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { speed ->
                        ChoiceRow("${formatSpeed(speed)} 倍", state.speed == speed) { onSpeed(speed); dialog = null; interaction++ }
                    } } }, confirmButton = { TextButton(onClick = { dialog = null }) { Text("完成") } })
                "hdr" -> AlertDialog(onDismissRequest = { dialog = null; interaction++ }, title = { Text("HDR 色彩模式") },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(state.colorDetail, fontSize = 12.sp, color = Accent)
                            if (state.displaySummary.isNotBlank()) Text(state.displaySummary, fontSize = 12.sp, color = Muted)
                            val toneMapSupported = Build.VERSION.SDK_INT >= 31
                            HdrMode.entries.forEach { mode ->
                                val enabled = mode != HdrMode.SDR_TONE_MAP || toneMapSupported
                                val label = if (!enabled) "${mode.label}（需要 Android 12+）" else mode.label
                                ChoiceRow(label, state.hdrMode == mode, enabled) {
                                    onHdrMode(mode); dialog = null; interaction++
                                }
                            }
                            Text(state.hdrMode.summary, fontSize = 11.sp, lineHeight = 17.sp, color = Muted)
                        }
                    }, confirmButton = { TextButton(onClick = { dialog = null; interaction++ }) { Text("完成") } })
                "audio", "subtitles" -> if (player != null) TrackDialog(player, plan, if (dialog == "audio") C.TRACK_TYPE_AUDIO else C.TRACK_TYPE_TEXT,
                    onDismiss = { dialog = null; interaction++ }, onServerTrack = onServerTrack)
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun TrackDialog(player: ExoPlayer, plan: PlaybackPlan?, type: Int, onDismiss: () -> Unit, onServerTrack: (Int, Int) -> Unit) {
    val groups = player.currentTracks.groups.filter { it.type == type }
    val remote = plan?.source?.streams.orEmpty().filter { it.type == if (type == C.TRACK_TYPE_AUDIO) "Audio" else "Subtitle" }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (type == C.TRACK_TYPE_TEXT) "字幕" else "音轨") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (type == C.TRACK_TYPE_TEXT) ChoiceRow("关闭字幕", player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)) {
                    if (plan?.method == PlayMethod.TRANSCODE || plan?.mode?.enableDirectPlay == false) onServerTrack(type, -1)
                    else player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(type, true).build()
                    onDismiss()
                }
                groups.forEach { group ->
                    (0 until group.length).forEach { index ->
                        val format = group.getTrackFormat(index)
                        val label = format.label ?: languageName(format.language) ?: "${if (type == C.TRACK_TYPE_AUDIO) "音轨" else "字幕"} ${index + 1}"
                        ChoiceRow(label + if (!group.isTrackSupported(index)) "（设备不支持）" else "", group.isTrackSelected(index), group.isTrackSupported(index)) {
                            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(type, false)
                                .clearOverridesOfType(type).setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index)).build()
                            onDismiss()
                        }
                    }
                }
                val serverChoices = remote.filter { plan?.method == PlayMethod.TRANSCODE || plan?.mode?.enableDirectPlay == false || type == C.TRACK_TYPE_TEXT && !it.isText && it.codec?.lowercase() !in setOf("srt", "subrip", "vtt", "webvtt", "ass", "ssa") }
                if (serverChoices.isNotEmpty()) {
                    Text("由 Jellyfin 切换", Modifier.padding(vertical = 12.dp), color = Muted, fontSize = 12.sp)
                    serverChoices.forEach { stream -> ChoiceRow(stream.displayTitle ?: stream.title ?: languageName(stream.language) ?: "${stream.type} ${stream.index}",
                        (if (type == C.TRACK_TYPE_AUDIO) plan?.source?.audioIndex else plan?.source?.subtitleIndex) == stream.index) { onServerTrack(type, stream.index); onDismiss() } }
                }
                if (groups.isEmpty() && serverChoices.isEmpty()) Text(if (type == C.TRACK_TYPE_TEXT) "没有可用字幕" else "没有可用音轨", color = Muted)
            }
        }, confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } })
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick, enabled = enabled)
        Text(label, fontSize = 14.sp, color = if (enabled) MaterialTheme.colorScheme.onSurface else Muted)
    }
}

private fun languageName(language: String?): String? = when (language) {
    null, "und", "" -> null
    "zh", "zho", "chi" -> "中文"
    "en", "eng" -> "英语"
    else -> Locale.forLanguageTag(language).getDisplayLanguage(Locale.SIMPLIFIED_CHINESE).ifBlank { language }
}

private fun formatSpeed(speed: Float): String = speed.toString().removeSuffix(".0")
