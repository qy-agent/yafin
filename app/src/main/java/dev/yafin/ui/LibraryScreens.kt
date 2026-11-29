package dev.yafin.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.yafin.data.HeroPosterMode
import dev.yafin.data.JellyfinApi
import dev.yafin.data.LibraryItem
import dev.yafin.data.defaultSortAscending
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.Locale

private const val HERO_ROTATE_INTERVAL_MS = 5_000L

@Composable
fun HomeScreen(
    state: HomeState, heroMode: HeroPosterMode, api: JellyfinApi,
    onItem: (LibraryItem) -> Unit, onPlay: (LibraryItem, Boolean) -> Unit,
    onRefresh: () -> Unit, onLibrary: (String, String) -> Unit, onSearch: () -> Unit,
) {
    val heroItems = remember(state.featured, state.movies, state.series, state.resume, heroMode) {
        if (state.featured.isNotEmpty()) state.featured
        else selectHeroPosters(emptyList(), state.movies, state.series, state.resume, heroMode)
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(26.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Brand(Modifier.weight(1f))
                IconButton(onClick = onRefresh, enabled = !state.loading) { Icon(Icons.Rounded.Refresh, "刷新媒体库", tint = Muted) }
                IconButton(onClick = onSearch) { Icon(Icons.Rounded.Search, "搜索") }
            }
        }
        if (state.loading && state.featured.isEmpty() && state.movies.isEmpty() && state.resume.isEmpty() && state.series.isEmpty()) {
            item { Loading() }
        } else {
            if (state.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) }
            if (state.error != null) item { EmptyState("暂时无法加载媒体库", state.error, retry = onRefresh) }
            if (heroItems.isNotEmpty()) item {
                HeroCarousel(heroItems, heroMode, api, onItem = onItem, onPlay = onPlay)
            }
            if (state.libraries.isNotEmpty()) item {
                LazyRow(contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    item { LibraryChip("全部影片") { onLibrary("", "全部影片") } }
                    items(state.libraries, key = { it.id }) { LibraryChip(it.name) { onLibrary(it.id, it.name) } }
                }
            }
            if (state.resume.isNotEmpty()) item { MediaShelf("继续观看", state.resume, api, true, onItem) }
            if (state.nextUp.isNotEmpty()) item { MediaShelf("接着看下一集", state.nextUp, api, true, onItem) }
            if (state.movies.isNotEmpty()) item { MediaShelf("最近添加的电影", state.movies, api, false, onItem) }
            if (state.series.isNotEmpty()) item { MediaShelf("最近添加的剧集", state.series, api, false, onItem) }
            if (heroItems.isEmpty() && state.error == null) item {
                EmptyState("这里还没有影片", "在 Jellyfin 中添加电影或剧集媒体库后，刷新即可看到。")
            }
        }
    }
}

@Composable
private fun HeroCarousel(
    items: List<LibraryItem>,
    heroMode: HeroPosterMode,
    api: JellyfinApi,
    onItem: (LibraryItem) -> Unit,
    onPlay: (LibraryItem, Boolean) -> Unit,
) {
    val pagerState = rememberPagerState(pageCount = { items.size })
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val rotationProgress = remember { mutableFloatStateOf(0f) }
    val itemKeys = remember(items) { items.map { it.id } }
    LaunchedEffect(itemKeys) {
        if (pagerState.currentPage != 0) pagerState.scrollToPage(0)
    }
    LaunchedEffect(pagerState, itemKeys, lifecycleOwner) {
        if (items.size > 1) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                val autoScrollScope = this
                snapshotFlow { pagerState.isScrollInProgress to pagerState.settledPage }.collectLatest { (isScrolling, _) ->
                    if (!isScrolling) {
                        rotationProgress.floatValue = 0f
                        val startedAtNanos = withFrameNanos { it }
                        val intervalNanos = HERO_ROTATE_INTERVAL_MS * 1_000_000L
                        var elapsedNanos = 0L
                        while (elapsedNanos < intervalNanos) {
                            elapsedNanos = withFrameNanos { it } - startedAtNanos
                            rotationProgress.floatValue = (elapsedNanos.toFloat() / intervalNanos.toFloat()).coerceIn(0f, 1f)
                        }
                        // Scroll changes cancel the timer, while the lifecycle owns the animation.
                        autoScrollScope.launch {
                            if (!pagerState.isScrollInProgress && pagerState.pageCount > 1) {
                                val nextPage = (pagerState.currentPage + 1) % pagerState.pageCount
                                pagerState.animateScrollToPage(nextPage)
                            }
                        }
                    }
                }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 24.dp),
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            val item = items[page]
            HeroCard(
                item = item,
                badge = if (item.resumeMs > 0) "继续你的故事" else heroMode.badge,
                pageLabel = if (items.size > 1) "${page + 1} / ${items.size}" else null,
                countdownRemaining = if (items.size > 1) { { 1f - rotationProgress.floatValue } } else null,
                api = api,
                onDetails = { onItem(item) },
                onPlay = { if (item.isSeries) onItem(item) else onPlay(item, item.resumeMs > 0) },
            )
        }
        if (items.size > 1) {
            Row(
                Modifier.fillMaxWidth().height(18.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(items.size) { index ->
                    val selected = pagerState.currentPage == index
                    val width by animateDpAsState(if (selected) 22.dp else 7.dp, label = "heroIndicatorWidth")
                    Box(
                        Modifier
                            .height(7.dp)
                            .width(width)
                            .clip(CircleShape)
                            .background(if (selected) Accent else Muted.copy(alpha = 0.35f))
                            .clickable { scope.launch { pagerState.animateScrollToPage(index) } },
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroCountdownPie(remaining: () -> Float, modifier: Modifier = Modifier) {
    val progressColor = Accent
    val trackColor = Muted.copy(alpha = 0.25f)
    Canvas(
        modifier.size(18.dp).semantics(mergeDescendants = true) {
            contentDescription = "下一张海报倒计时"
            progressBarRangeInfo = ProgressBarRangeInfo(remaining(), 0f..1f)
        },
    ) {
        val remainingFraction = remaining().coerceIn(0f, 1f)
        drawCircle(color = trackColor)
        drawArc(
            color = progressColor,
            startAngle = -90f + 360f * (1f - remainingFraction),
            sweepAngle = 360f * remainingFraction,
            useCenter = true,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeroCard(
    item: LibraryItem,
    badge: String,
    pageLabel: String?,
    countdownRemaining: (() -> Float)?,
    api: JellyfinApi,
    onDetails: () -> Unit,
    onPlay: () -> Unit,
) {
    Box(Modifier.fillMaxWidth().height(340.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onDetails)) {
        Artwork(api.imageUrl(item, backdrop = true, width = 1280), api.session, Modifier.fillMaxSize(), item.displayName)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Ink.copy(alpha = 0.06f), Ink.copy(alpha = 0.30f), Ink.copy(alpha = 0.95f)))))
        Row(
            Modifier.align(Alignment.TopStart).fillMaxWidth().padding(20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                badge,
                Modifier.clip(RoundedCornerShape(6.dp)).background(Ink.copy(alpha = 0.65f)).padding(horizontal = 10.dp, vertical = 6.dp),
                fontSize = 11.sp, fontWeight = FontWeight.Medium, color = Accent, letterSpacing = 1.sp,
            )
            if (pageLabel != null) {
                Text(
                    pageLabel,
                    Modifier.clip(RoundedCornerShape(6.dp)).background(Ink.copy(alpha = 0.65f)).padding(horizontal = 8.dp, vertical = 5.dp),
                    fontSize = 11.sp, fontWeight = FontWeight.Medium, color = Muted,
                )
            }
        }
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            if (item.rating != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Star, null, Modifier.size(15.dp), tint = Accent); Spacer(Modifier.width(5.dp))
                Text(String.format(Locale.US, "%.1f", item.rating), color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Text(item.displayName, fontSize = 30.sp, fontWeight = FontWeight.Bold, lineHeight = 36.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(metadata(item), color = Muted, fontSize = 12.sp, maxLines = 1)
            FlowRow(
                Modifier.fillMaxWidth().padding(end = if (countdownRemaining != null) 34.dp else 0.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PlayButton(if (item.resumeMs > 0) "继续观看" else if (item.isSeries) "查看剧集" else "播放影片", onClick = onPlay)
                OutlinedButton(onClick = onDetails, shape = RoundedCornerShape(12.dp), modifier = Modifier.height(48.dp)) { Text("详情") }
            }
        }
        if (countdownRemaining != null) HeroCountdownPie(
            remaining = countdownRemaining,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
        )
    }
}

@Composable
private fun LibraryChip(name: String, onClick: () -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(10.dp)).background(Panel).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Rounded.Folder, null, Modifier.size(17.dp), tint = Accent)
        Text(name, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun MediaShelf(title: String, items: List<LibraryItem>, api: JellyfinApi, landscape: Boolean, onItem: (LibraryItem) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("${items.size}", color = Muted, fontSize = 12.sp)
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(items, key = { it.id }) { item -> MediaCard(item, api, Modifier.width(if (landscape) 216.dp else 132.dp), landscape) { onItem(item) } }
        }
    }
}

@Composable
fun LibraryScreen(state: HomeState, api: JellyfinApi, onLibrary: (String, String, Boolean) -> Unit, onRefresh: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ScreenHeader("媒体库", api.session.serverName) { IconButton(onClick = onRefresh) { Icon(Icons.Rounded.Refresh, "刷新") } } }
        item { CollectionRow("全部影片", "浏览所有电影和剧集", Icons.Rounded.VideoLibrary) { onLibrary("", "全部影片", false) } }
        item { CollectionRow("我的收藏", "想再看一遍的故事", Icons.Rounded.Favorite) { onLibrary("", "我的收藏", true) } }
        if (state.loading && state.libraries.isEmpty()) item { Loading() }
        if (state.error != null) item { EmptyState("无法读取媒体库", state.error, retry = onRefresh) }
        items(state.libraries, key = { it.id }) { library ->
            CollectionRow(library.name, when (library.collectionType) { "movies" -> "电影"; "tvshows" -> "剧集"; else -> "视频媒体库" }, Icons.Rounded.Folder) {
                onLibrary(library.id, library.name, false)
            }
        }
    }
}

@Composable
private fun CollectionRow(name: String, description: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(Modifier.padding(horizontal = 24.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel).clickable(onClick = onClick).padding(20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Icon(icon, null, Modifier.size(30.dp), tint = Accent)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(description, fontSize = 12.sp, color = Muted)
        }
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(18.dp), tint = Muted)
    }
}

@Composable
fun BrowserScreen(
    title: String,
    state: BrowseState,
    api: JellyfinApi,
    onBack: () -> Unit,
    onItem: (LibraryItem) -> Unit,
    onMore: () -> Unit,
    onSort: (String, Boolean) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title, if (state.loading && state.items.isEmpty()) "正在读取媒体库" else "${state.total} 部影片", onBack)
        LazyRow(contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf("SortName" to "名称", "DateCreated" to "最近添加", "ProductionYear" to "年份"), key = { it.first }) { (value, label) ->
                val selected = state.sort == value
                FilterChip(
                    selected = selected,
                    onClick = {
                        val nextAscending = if (selected) !state.ascending else defaultSortAscending(value)
                        onSort(value, nextAscending)
                    },
                    label = { Text(label, fontSize = 12.sp) },
                )
            }
            item(key = "sort_order") {
                val directionLabel = if (state.ascending) "升序" else "降序"
                val directionIcon = if (state.ascending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward
                FilterChip(
                    selected = false,
                    onClick = { onSort(state.sort, !state.ascending) },
                    leadingIcon = { Icon(directionIcon, directionLabel, Modifier.size(16.dp)) },
                    label = { Text(directionLabel, fontSize = 12.sp) },
                )
            }
        }
        Box(Modifier.weight(1f)) {
            when {
                state.items.isEmpty() && state.loading -> Loading()
                state.items.isEmpty() && state.error != null -> EmptyState("无法加载影片", state.error, retry = onMore)
                state.items.isEmpty() -> EmptyState("这里还没有影片", if (state.favorites) "在影片详情页点一下收藏，它就会出现在这里。" else "这个媒体库中没有电影或剧集。")
                else -> MediaGrid(state.items, api, onItem, state.loading, state.error, state.items.size < state.total, onMore)
            }
        }
    }
}

@Composable
fun SearchScreen(state: SearchState, api: JellyfinApi, onSearch: (String) -> Unit, onItem: (LibraryItem) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("搜索", "找到你想看的故事")
        OutlinedTextField(state.query, onSearch, Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            placeholder = { Text("搜索电影、剧集") }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = { if (state.query.isNotEmpty()) IconButton(onClick = { onSearch("") }) { Icon(Icons.Rounded.Close, "清空搜索") } },
            singleLine = true, shape = RoundedCornerShape(14.dp), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search))
        Spacer(Modifier.height(12.dp))
        Box(Modifier.weight(1f)) {
            when {
                state.query.isBlank() -> EmptyState("好故事，随时找到", "输入片名或剧名，搜索你的 Jellyfin 媒体库。")
                state.loading -> Loading()
                state.error != null -> EmptyState("搜索暂时不可用", state.error, retry = { onSearch(state.query) })
                state.items.isEmpty() -> EmptyState("没有找到相关影片", "试试其他片名或关键词。")
                else -> MediaGrid(state.items, api, onItem)
            }
        }
    }
}

@Composable
private fun MediaGrid(
    items: List<LibraryItem>, api: JellyfinApi, onItem: (LibraryItem) -> Unit,
    loading: Boolean = false, error: String? = null, hasMore: Boolean = false, onMore: () -> Unit = {},
) {
    val grid = rememberLazyGridState()
    LaunchedEffect(items.size, loading, hasMore, error) {
        if (hasMore && !loading && error == null) snapshotFlow {
            val info = grid.layoutInfo
            info.visibleItemsInfo.lastOrNull()?.index?.let { it >= info.totalItemsCount - 8 } ?: false
        }.distinctUntilChanged().collect { nearEnd -> if (nearEnd) onMore() }
    }
    LazyVerticalGrid(columns = GridCells.Adaptive(128.dp), state = grid, modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        gridItems(items, key = { it.id }) { item -> MediaCard(item, api) { onItem(item) } }
        if (loading) item(span = { GridItemSpan(maxLineSpan) }) { Loading() }
        if (error != null) item(span = { GridItemSpan(maxLineSpan) }) { EmptyState("无法加载更多影片", error, retry = onMore) }
    }
}
