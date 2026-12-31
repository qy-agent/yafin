package dev.yafin.ui

import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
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
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = PagePadding, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Brand(Modifier.weight(1f))
            IconButton(onClick = onRefresh, enabled = !state.loading) { Icon(Icons.Rounded.Refresh, "刷新媒体库", tint = Muted) }
            IconButton(onClick = onSearch) { Icon(Icons.Rounded.Search, "搜索") }
        }
        val list = rememberLazyListState()
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
            if (state.loading && state.featured.isEmpty() && state.movies.isEmpty() && state.resume.isEmpty() && state.series.isEmpty()) {
                item(key = "loading", contentType = "loading") { Loading() }
            } else {
                if (state.loading) item(key = "refresh", contentType = "progress") { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = PagePadding)) }
                if (state.error != null) item(key = "error", contentType = "message") { EmptyState("暂时无法加载媒体库", state.error, retry = onRefresh) }
                if (heroItems.isNotEmpty()) item(key = "hero", contentType = "hero") {
                    HeroCarousel(heroItems, heroMode, api, onItem = onItem, onPlay = onPlay,
                        isVisible = { list.layoutInfo.visibleItemsInfo.any { it.key == "hero" } })
                }
                if (state.resume.isNotEmpty()) item(key = "resume", contentType = "landscape") { MediaShelf("继续观看", state.resume, api, true, onItem) }
                if (state.nextUp.isNotEmpty()) item(key = "nextUp", contentType = "landscape") { MediaShelf("下一集", state.nextUp, api, true, onItem) }
                if (state.movies.isNotEmpty()) item(key = "movies", contentType = "portrait") {
                    val library = state.libraries.filter { it.collectionType == "movies" }.singleOrNull()
                    MediaShelf("最近添加的电影", state.movies, api, false, onItem,
                        onMore = library?.let { { onLibrary(it.id, it.name) } })
                }
                if (state.series.isNotEmpty()) item(key = "series", contentType = "portrait") {
                    val library = state.libraries.filter { it.collectionType == "tvshows" }.singleOrNull()
                    MediaShelf("最近添加的剧集", state.series, api, false, onItem,
                        onMore = library?.let { { onLibrary(it.id, it.name) } })
                }
                if (heroItems.isEmpty() && state.error == null) item(key = "empty", contentType = "message") {
                    EmptyState("这里还没有影片", "在 Jellyfin 中添加电影或剧集媒体库后，刷新即可看到。")
                }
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
    isVisible: () -> Boolean,
) {
    val pagerState = rememberPagerState(pageCount = { items.size })
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val rotationProgress = remember { mutableFloatStateOf(0f) }
    val itemKeys = remember(items) { items.map { it.id } }
    val accessibility = LocalContext.current.getSystemService(AccessibilityManager::class.java)
    var touchExploration by remember(accessibility) { mutableStateOf(accessibility?.isTouchExplorationEnabled == true) }
    DisposableEffect(accessibility) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { touchExploration = it }
        accessibility?.addTouchExplorationStateChangeListener(listener)
        touchExploration = accessibility?.isTouchExplorationEnabled == true
        onDispose { accessibility?.removeTouchExplorationStateChangeListener(listener) }
    }
    var pressed by remember { mutableStateOf(false) }
    val visible by rememberUpdatedState(isVisible)
    LaunchedEffect(pagerState, itemKeys, lifecycleOwner) {
        if (items.size <= 1) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val autoScrollScope = this
            snapshotFlow {
                if (pressed || touchExploration || pagerState.isScrollInProgress || !visible()) null
                else pagerState.settledPage
            }.collectLatest { page ->
                rotationProgress.floatValue = 0f
                if (page == null) return@collectLatest
                val start = SystemClock.elapsedRealtime()
                do {
                    delay(50)
                    val elapsed = SystemClock.elapsedRealtime() - start
                    rotationProgress.floatValue = (elapsed.toFloat() / HERO_ROTATE_INTERVAL_MS).coerceAtMost(1f)
                } while (elapsed < HERO_ROTATE_INTERVAL_MS)
                // Keep the animation alive when its own scroll event cancels the countdown.
                autoScrollScope.launch {
                    if (!pressed && !touchExploration && visible() && !pagerState.isScrollInProgress &&
                        pagerState.currentPage == page && pagerState.pageCount > 1) {
                        pagerState.animateScrollToPage((page + 1) % pagerState.pageCount)
                    }
                }
            }
        }
    }
    Column(
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                pressed = true
                try {
                    while (awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }) Unit
                } finally {
                    pressed = false
                }
            }
        },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        HorizontalPager(
            state = pagerState,
            key = { items[it].id },
            contentPadding = PaddingValues(horizontal = PagePadding),
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            val item = items[page]
            HeroCard(
                item = item,
                badge = if (item.resumeMs > 0) "继续你的故事" else heroMode.badge,
                countdownRemaining = if (items.size > 1 && page == pagerState.currentPage) { { 1f - rotationProgress.floatValue } } else null,
                api = api,
                onDetails = { onItem(item) },
                onPlay = { if (item.isSeries) onItem(item) else onPlay(item, item.resumeMs > 0) },
            )
        }
        if (items.size > 1) {
            Row(
                Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(items.size) { index ->
                    val selected = pagerState.currentPage == index
                    val width by animateDpAsState(if (selected) 18.dp else 5.dp, label = "heroIndicatorWidth")
                    Box(
                        Modifier.size(48.dp).clip(CircleShape)
                            .semantics { contentDescription = "第 ${index + 1} / ${items.size} 页" }
                            .selectable(selected = selected, role = Role.Tab) { scope.launch { pagerState.animateScrollToPage(index) } },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.height(4.dp).width(width).clip(CircleShape)
                            .background(if (selected) Accent else Muted.copy(alpha = 0.25f)))
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroCountdownPie(remaining: () -> Float, modifier: Modifier = Modifier) {
    val progressColor = Color.White.copy(alpha = 0.85f)
    val trackColor = Color.White.copy(alpha = 0.25f)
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

@Composable
private fun HeroCard(
    item: LibraryItem,
    badge: String,
    countdownRemaining: (() -> Float)?,
    api: JellyfinApi,
    onDetails: () -> Unit,
    onPlay: () -> Unit,
) {
    Box(Modifier.fillMaxWidth().heightIn(min = 300.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onDetails)) {
        Artwork(api.imageUrl(item, backdrop = true, width = 1280), api.session, Modifier.matchParentSize(), contentDescription = null)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(ArtworkScrim.copy(alpha = 0.08f), ArtworkScrim.copy(alpha = 0.35f), ArtworkScrim.copy(alpha = 0.94f)))))
        Text(badge, Modifier.align(Alignment.TopStart).padding(16.dp).clip(RoundedCornerShape(6.dp))
            .background(ArtworkScrim.copy(alpha = 0.45f)).padding(horizontal = 10.dp, vertical = 6.dp),
            fontSize = 11.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = 0.9f))
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 110.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(item.displayName, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, lineHeight = 34.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (item.rating != null) {
                    Icon(Icons.Rounded.Star, null, Modifier.size(14.dp), tint = Color(0xFFFFD58A))
                    Text(String.format(Locale.US, "%.1f", item.rating), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Text("·", color = Color.White.copy(alpha = 0.65f))
                }
                Text(metadata(item), Modifier.weight(1f), color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.fillMaxWidth().padding(end = if (countdownRemaining != null) 26.dp else 0.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                PlayButton(if (item.resumeMs > 0) "继续观看" else if (item.isSeries) "查看剧集" else "播放影片",
                    modifier = Modifier.weight(1f, fill = false), onClick = onPlay)
                IconButton(onClick = onDetails) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "查看影片详情", tint = Color.White)
                }
            }
        }
        if (countdownRemaining != null) HeroCountdownPie(
            remaining = countdownRemaining,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
        )
    }
}

@Composable
private fun MediaShelf(title: String, items: List<LibraryItem>, api: JellyfinApi, landscape: Boolean, onItem: (LibraryItem) -> Unit, onMore: (() -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = PagePadding), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (onMore != null) TextButton(onClick = onMore, colors = ButtonDefaults.textButtonColors(contentColor = Muted)) {
                Text("全部", fontSize = 12.sp)
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(16.dp))
            }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = PagePadding), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(items, key = { it.id }) { item -> MediaCard(item, api, Modifier.width(if (landscape) 208.dp else 128.dp), landscape) { onItem(item) } }
        }
    }
}

@Composable
fun LibraryScreen(state: HomeState, api: JellyfinApi, onLibrary: (String, String, Boolean) -> Unit, onRefresh: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("媒体库", api.session.serverName) {
            IconButton(onClick = onRefresh, enabled = !state.loading) { Icon(Icons.Rounded.Refresh, "刷新媒体库", tint = Muted) }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp)) {
            item(key = "library:actions", contentType = "actions") {
                Column(Modifier.padding(horizontal = PagePadding).clip(RoundedCornerShape(16.dp)).background(Panel)) {
                    CollectionRow("全部影片", "浏览所有电影和剧集", Icons.Rounded.VideoLibrary) { onLibrary("", "全部影片", false) }
                    HorizontalDivider(Modifier.padding(horizontal = PagePadding), color = Divider, thickness = 0.5.dp)
                    CollectionRow("我的收藏", "收藏的电影和剧集", Icons.Rounded.Favorite) { onLibrary("", "我的收藏", true) }
                }
            }
            if (state.loading && state.libraries.isEmpty()) item(key = "library:loading", contentType = "loading") {
                Loading(Modifier.padding(top = 24.dp))
            }
            if (state.error != null) item(key = "library:error", contentType = "message") {
                EmptyState("无法读取媒体库", state.error, Modifier.padding(top = 24.dp), retry = onRefresh)
            }
            if (state.libraries.isNotEmpty()) {
                item(key = "library:title", contentType = "title") {
                    Text("服务器媒体库", Modifier.padding(start = PagePadding + 4.dp, top = 24.dp, bottom = 10.dp),
                        fontSize = 12.sp, color = Muted)
                }
                itemsIndexed(state.libraries, key = { _, library -> library.id }, contentType = { _, _ -> "library" }) { index, library ->
                    val top = if (index == 0) 16.dp else 0.dp
                    val bottom = if (index == state.libraries.lastIndex) 16.dp else 0.dp
                    Column(Modifier.padding(horizontal = PagePadding)
                        .clip(RoundedCornerShape(top, top, bottom, bottom)).background(Panel)) {
                        if (index > 0) HorizontalDivider(Modifier.padding(horizontal = PagePadding), color = Divider, thickness = 0.5.dp)
                        CollectionRow(library.name, when (library.collectionType) { "movies" -> "电影"; "tvshows" -> "剧集"; else -> "视频媒体库" }, Icons.Rounded.Folder) {
                            onLibrary(library.id, library.name, false)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionRow(name: String, description: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(PagePadding),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(icon, null, Modifier.size(24.dp), tint = Muted)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(name, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (description != name) Text(description, fontSize = 12.sp, color = Muted)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = Muted)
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
    var showSortMenu by remember { mutableStateOf(false) }
    val sortOptions = listOf("SortName" to "名称", "DateCreated" to "最近添加", "ProductionYear" to "年份")
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title, if (state.loading && state.items.isEmpty()) "正在读取媒体库" else "${state.total} 部影片", onBack)
        Row(Modifier.fillMaxWidth().padding(horizontal = PagePadding), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                TextButton(onClick = { showSortMenu = true }, colors = ButtonDefaults.textButtonColors(contentColor = Muted)) {
                    Icon(Icons.AutoMirrored.Rounded.Sort, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(sortOptions.firstOrNull { it.first == state.sort }?.second ?: "排序", fontSize = 13.sp)
                    Icon(Icons.Rounded.ExpandMore, null, Modifier.size(18.dp))
                }
                DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                    sortOptions.forEach { (value, label) ->
                        DropdownMenuItem(text = { Text(label) },
                            trailingIcon = { if (state.sort == value) Icon(Icons.Rounded.Check, null, tint = Accent) },
                            onClick = {
                                showSortMenu = false
                                onSort(value, if (state.sort == value) state.ascending else defaultSortAscending(value))
                            })
                    }
                }
            }
            TextButton(onClick = { onSort(state.sort, !state.ascending) }, colors = ButtonDefaults.textButtonColors(contentColor = Muted)) {
                Icon(if (state.ascending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward, null, Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (state.ascending) "升序" else "降序", fontSize = 12.sp)
            }
        }
        Box(Modifier.weight(1f)) {
            when {
                state.items.isEmpty() && state.loading -> Loading()
                state.items.isEmpty() && state.error != null -> EmptyState("无法加载影片", state.error, retry = onMore)
                state.items.isEmpty() -> EmptyState("这里还没有影片", if (state.favorites) "在影片详情页点一下收藏，它就会出现在这里。" else "这个媒体库中没有电影或剧集。")
                else -> MediaGrid(state.items, api, onItem, state.loading, state.error, state.nextOffset.takeIf { it < state.total }, onMore)
            }
        }
    }
}

@Composable
fun SearchScreen(state: SearchState, api: JellyfinApi, onSearch: (String) -> Unit, onItem: (LibraryItem) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("搜索")
        OutlinedTextField(state.query, onSearch, Modifier.fillMaxWidth().padding(horizontal = PagePadding, vertical = 12.dp),
            placeholder = { Text("搜索电影、剧集") }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = { if (state.query.isNotEmpty()) IconButton(onClick = { onSearch("") }) { Icon(Icons.Rounded.Close, "清空搜索") } },
            singleLine = true, shape = RoundedCornerShape(14.dp), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search))
        Box(Modifier.weight(1f)) {
            when {
                state.query.isBlank() -> EmptyState("好故事，随时找到", "输入片名或剧名，搜索你的 Jellyfin 媒体库。")
                state.loading && state.items.isEmpty() -> Loading()
                state.error != null -> EmptyState("搜索暂时不可用", state.error, retry = { onSearch(state.query) })
                state.items.isEmpty() -> EmptyState("没有找到相关影片", "试试其他片名或关键词。")
                else -> {
                    MediaGrid(state.items, api, onItem)
                    if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = PagePadding))
                }
            }
        }
    }
}

@Composable
private fun MediaGrid(
    items: List<LibraryItem>, api: JellyfinApi, onItem: (LibraryItem) -> Unit,
    loading: Boolean = false, error: String? = null, nextOffset: Int? = null, onMore: () -> Unit = {},
) {
    val grid = rememberLazyGridState()
    val itemCount by rememberUpdatedState(items.size)
    val pendingOffset by rememberUpdatedState(nextOffset.takeIf { !loading && error == null })
    val loadMore by rememberUpdatedState(onMore)
    LaunchedEffect(grid) {
        snapshotFlow {
            val offset = pendingOffset ?: return@snapshotFlow null
            val info = grid.layoutInfo
            // Wait for the grid to measure the new page before testing its end.
            if (info.totalItemsCount != itemCount) return@snapshotFlow null
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: return@snapshotFlow null
            offset.takeIf { last >= itemCount - 8 }
        }.filterNotNull().distinctUntilChanged().collect { loadMore() }
    }
    LazyVerticalGrid(columns = GridCells.Adaptive(104.dp), state = grid, modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = PagePadding, end = PagePadding, top = 12.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        gridItems(items, key = { it.id }) { item -> MediaCard(item, api) { onItem(item) } }
        if (loading) item(span = { GridItemSpan(maxLineSpan) }) { Loading() }
        if (error != null) item(span = { GridItemSpan(maxLineSpan) }) { EmptyState("无法加载更多影片", error, retry = onMore) }
    }
}
