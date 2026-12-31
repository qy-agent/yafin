package dev.yafin.ui

import android.text.Html
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.yafin.data.JellyfinApi
import dev.yafin.data.LibraryItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

internal fun DetailState.currentEpisodes(): List<LibraryItem> {
    if (episodesLoading || selectedSeason == null) return emptyList()
    return episodes.filter { it.seasonId == selectedSeason }
}

internal fun playbackTarget(item: LibraryItem, episodes: List<LibraryItem>): LibraryItem? {
    if (!item.isSeries) return item
    return episodes.firstOrNull { it.resumeMs > 0 }
        ?: episodes.firstOrNull { !it.userData.played }
        ?: episodes.firstOrNull()
}

@Composable
fun DetailScreen(
    state: DetailState, api: JellyfinApi,
    onBack: () -> Unit, onRetry: () -> Unit, onPlay: (LibraryItem, Boolean) -> Unit,
    onSeason: (String) -> Unit, onFavorite: () -> Unit, onPlayed: () -> Unit,
    onRefreshMetadata: (Boolean, Boolean) -> Unit,
) {
    val item = state.item
    when {
        state.loading -> Column { ScreenHeader("影片详情", onBack = onBack); Loading() }
        item == null -> Column { ScreenHeader("影片详情", onBack = onBack); EmptyState("无法加载影片", state.error ?: "该影片已从媒体库中移除", retry = onRetry) }
        else -> {
            val episodes = remember(state.episodes, state.selectedSeason, state.episodesLoading) {
                state.currentEpisodes()
            }
            val playable = remember(item, episodes) { playbackTarget(item, episodes) }
            val actors = remember(item.people) { item.people.filter { it.type == "Actor" } }
            val overview by produceState("", item.overview) {
                value = ""
                val html = item.overview.orEmpty()
                if (html.isNotEmpty()) value = withContext(Dispatchers.Default) {
                    Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString().trim()
                }
            }
            var expanded by remember(item.id) { mutableStateOf(false) }
            var overviewOverflows by remember(overview) { mutableStateOf(false) }
            var showMetadataRefresh by rememberSaveable(item.id) { mutableStateOf(false) }
            var showActions by rememberSaveable(item.id) { mutableStateOf(false) }
            var episodesAscending by rememberSaveable(item.id) { mutableStateOf(true) }
            val displayedEpisodes = remember(episodes, episodesAscending) {
                if (episodesAscending) episodes else episodes.asReversed()
            }
            val actionsEnabled = !state.actionLoading && !state.metadataRefreshLoading
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Box(Modifier.fillMaxWidth().height(180.dp)) {
                            Artwork(api.imageUrl(item, backdrop = true, width = 1280), api.session, Modifier.fillMaxSize(), contentDescription = null)
                            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(ArtworkScrim.copy(alpha = 0.15f), Color.Transparent, Ink))))
                            IconButton(onClick = onBack, Modifier.align(Alignment.TopStart).padding(12.dp).clip(CircleShape).background(ArtworkScrim.copy(alpha = 0.55f))) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回", tint = Color.White)
                            }
                            Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                                IconButton(onClick = { showActions = true }, Modifier.clip(CircleShape).background(ArtworkScrim.copy(alpha = 0.55f))) {
                                    Icon(Icons.Rounded.MoreVert, "影片操作", tint = Color.White)
                                }
                                DropdownMenu(expanded = showActions, onDismissRequest = { showActions = false }) {
                                    if (playable != null && playable.resumeMs > 0) DropdownMenuItem(
                                        text = { Text("从头播放") }, leadingIcon = { Icon(Icons.Rounded.Replay, null) },
                                        onClick = { showActions = false; onPlay(playable, false) },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (item.userData.played) "标记为未看" else "标记看完") },
                                        leadingIcon = { Icon(if (item.userData.played) Icons.Rounded.CheckCircle else Icons.Rounded.CheckCircleOutline, null) },
                                        enabled = actionsEnabled, onClick = { showActions = false; onPlayed() },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("刷新元数据") }, leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                                        enabled = actionsEnabled, onClick = { showActions = false; showMetadataRefresh = true },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("重新加载详情") }, leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                                        enabled = actionsEnabled, onClick = { showActions = false; onRetry() },
                                    )
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(horizontal = PagePadding), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Artwork(api.imageUrl(item), api.session, Modifier.width(80.dp).height(120.dp).clip(RoundedCornerShape(10.dp)), contentDescription = null)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (item.isEpisode && !item.seriesName.isNullOrBlank()) Text(item.seriesName, fontSize = 12.sp, color = Muted)
                                Text(item.name, style = MaterialTheme.typography.headlineMedium)
                                Text(metadata(item), color = Muted, style = MaterialTheme.typography.bodySmall)
                                if (item.rating != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Icon(Icons.Rounded.Star, null, Modifier.size(14.dp), tint = Accent)
                                    Text(String.format(Locale.US, "%.1f", item.rating), fontWeight = FontWeight.Medium, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = PagePadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            PlayButton(label = when {
                                playable == null -> if (state.episodesLoading) "正在读取剧集" else "暂无可播放剧集"
                                item.isSeries -> if (playable.resumeMs > 0) "继续第 ${playable.index ?: 1} 集" else "播放第 ${playable.index ?: 1} 集"
                                playable.resumeMs > 0 -> "继续观看 · ${formatTime(playable.resumeMs)}"
                                else -> "播放影片"
                            }, modifier = Modifier.weight(1f), enabled = playable != null) { playable?.let { onPlay(it, true) } }
                            IconToggleButton(checked = item.userData.favorite, onCheckedChange = { onFavorite() }, enabled = actionsEnabled,
                                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(Panel)) {
                                Icon(if (item.userData.favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    if (item.userData.favorite) "取消收藏" else "收藏", tint = if (item.userData.favorite) Accent else Muted)
                            }
                        }
                        if (state.metadataRefreshLoading) Text("正在提交刷新请求…", color = Muted, fontSize = 12.sp)
                        if (state.metadataRefreshError != null) Text(state.metadataRefreshError, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                        if (state.metadataRefreshSubmitted) {
                            Text("刷新请求已提交，Jellyfin 正在后台处理。完成后可重新加载详情查看结果。", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
                            TextButton(onClick = onRetry, enabled = !state.actionLoading && !state.metadataRefreshLoading) { Text("重新加载详情") }
                        }
                        if (item.genres.isNotEmpty()) Text(item.genres.joinToString(" · "), color = Muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (overview.isNotEmpty()) item {
                    Column(Modifier.padding(horizontal = PagePadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("故事简介", style = MaterialTheme.typography.titleMedium)
                        Text(overview, color = Muted, fontSize = 14.sp, lineHeight = 24.sp, maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
                            onTextLayout = { if (!expanded) overviewOverflows = it.hasVisualOverflow })
                        if (overviewOverflows || expanded) TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "收起" else "展开简介", fontSize = 12.sp) }
                    }
                }
                if (item.isSeries) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = PagePadding),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("剧集", style = MaterialTheme.typography.titleMedium)
                                val orderLabel = if (episodesAscending) "正序" else "倒序"
                                val orderIcon = if (episodesAscending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward
                                TextButton(onClick = { episodesAscending = !episodesAscending }, colors = ButtonDefaults.textButtonColors(contentColor = Muted)) {
                                    Icon(orderIcon, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(orderLabel, fontSize = 12.sp)
                                }
                            }
                            LazyRow(contentPadding = PaddingValues(horizontal = PagePadding), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(state.seasons, key = { it.id }) { season -> FilterChip(selected = state.selectedSeason == season.id, onClick = { onSeason(season.id) }, label = { Text(season.name) }) }
                            }
                        }
                    }
                    if (state.episodesLoading) item { Loading() }
                    if (state.episodeError != null) item { EmptyState("无法加载剧集", state.episodeError, retry = { state.selectedSeason?.let(onSeason) }) }
                    if (!state.episodesLoading && state.episodeError == null && displayedEpisodes.isEmpty()) item { EmptyState("暂无剧集", "这部剧集还没有可播放的影片。") }
                    items(displayedEpisodes, key = { "episode:${it.id}" }) { episode -> EpisodeRow(episode, api) { onPlay(episode, true) } }
                }
                if (actors.isNotEmpty()) item {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("演员", Modifier.padding(horizontal = PagePadding), style = MaterialTheme.typography.titleMedium)
                        LazyRow(contentPadding = PaddingValues(horizontal = PagePadding), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            items(actors, key = { "${it.id}:${it.name}:${it.role}" }) { actor ->
                                Column(Modifier.width(86.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                    Artwork(api.personImageUrl(actor), api.session, Modifier.size(64.dp).clip(CircleShape), contentDescription = null, crossfade = false)
                                    Text(actor.name, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (!actor.role.isNullOrBlank()) Text(actor.role, fontSize = 11.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                val source = item.mediaSources.firstOrNull()
                if (source != null) item {
                    val video = source.streams.firstOrNull { it.type == "Video" }
                    val audio = source.streams.firstOrNull { it.type == "Audio" }
                    val info = listOfNotNull(video?.height?.let { "${it}p" }, source.container?.uppercase(), video?.codec?.uppercase(), audio?.codec?.uppercase()).joinToString(" · ")
                    if (info.isNotEmpty()) Text(info, Modifier.padding(horizontal = PagePadding), fontSize = 12.sp, color = Muted)
                }
            }
            if (showMetadataRefresh) MetadataRefreshDialog(item.name,
                onDismiss = { showMetadataRefresh = false },
                onSubmit = { replaceMetadata, replaceImages ->
                    showMetadataRefresh = false
                    onRefreshMetadata(replaceMetadata, replaceImages)
                })
        }
    }
}

@Composable
private fun MetadataRefreshDialog(title: String, onDismiss: () -> Unit, onSubmit: (Boolean, Boolean) -> Unit) {
    var replaceMetadata by rememberSaveable { mutableStateOf(false) }
    var replaceImages by rememberSaveable { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("刷新元数据") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, fontWeight = FontWeight.Medium)
                Column(Modifier.selectableGroup()) {
                    listOf(false, true).forEach { replace ->
                        Row(Modifier.fillMaxWidth().selectable(selected = replaceMetadata == replace, role = Role.RadioButton,
                            onClick = { replaceMetadata = replace }).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = replaceMetadata == replace, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(if (replace) "重新获取元数据" else "补全缺失信息", fontSize = 14.sp)
                                Text(if (replace) "替换现有的简介、演员等元数据" else "获取缺失的元数据和图片", color = Muted, fontSize = 12.sp)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().toggleable(value = replaceImages, role = Role.Checkbox,
                    onValueChange = { replaceImages = it }), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = replaceImages, onCheckedChange = null)
                    Spacer(Modifier.width(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("替换现有图片", fontSize = 14.sp)
                        Text("重新获取海报与背景图", color = Muted, fontSize = 12.sp)
                    }
                }
                Text("需要 Jellyfin 管理员权限。请求提交后由服务器在后台处理。", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
            }
        },
        confirmButton = { TextButton(onClick = { onSubmit(replaceMetadata, replaceImages) }) { Text("提交刷新") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun EpisodeRow(episode: LibraryItem, api: JellyfinApi, onClick: () -> Unit) {
    Row(Modifier.padding(horizontal = PagePadding).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Artwork(api.imageUrl(episode, backdrop = true, width = 320), api.session, Modifier.width(106.dp).height(62.dp).clip(RoundedCornerShape(8.dp)), contentDescription = null, crossfade = false)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${episode.index ?: ""}. ${episode.name}", fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(when { episode.userData.played -> "已看完"; episode.resumeMs > 0 -> "已看到 ${formatTime(episode.resumeMs)}"; else -> "${episode.durationMs / 60_000} 分钟" }, fontSize = 11.sp, color = if (episode.resumeMs > 0) Accent else Muted)
        }
        Icon(Icons.Rounded.PlayArrow, "播放", Modifier.size(22.dp), tint = Accent)
    }
}
