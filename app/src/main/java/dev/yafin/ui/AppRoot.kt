package dev.yafin.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.yafin.data.HeroPosterMode
import dev.yafin.data.LibraryItem

@Composable
fun AppRoot(viewModel: AppViewModel, onPlay: (LibraryItem, Boolean) -> Unit, onOpenStrm: () -> Unit) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    val login by viewModel.login.collectAsStateWithLifecycle()
    val home by viewModel.home.collectAsStateWithLifecycle()
    val browse by viewModel.browse.collectAsStateWithLifecycle()
    val search by viewModel.search.collectAsStateWithLifecycle()
    val detail by viewModel.detail.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(notice) {
        notice?.let { snackbar.showSnackbar(it); viewModel.clearNotice() }
    }
    val connected = session
    if (connected == null) {
        Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
            LoginScreen(login, Modifier.padding(padding), viewModel::connect, onOpenStrm)
        }
    } else key(connected.serverUrl, connected.userId) {
        val api = remember(connected) { viewModel.graph.api(connected) }
        var tab by rememberSaveable { mutableStateOf("home") }
        var libraryId by rememberSaveable { mutableStateOf<String?>(null) }
        var libraryName by rememberSaveable { mutableStateOf("全部影片") }
        var favorites by rememberSaveable { mutableStateOf(false) }
        var detailId by rememberSaveable { mutableStateOf<String?>(null) }
        val openItem: (LibraryItem) -> Unit = { detailId = it.id }
        val openLibrary: (String, String, Boolean) -> Unit = { id, name, favorite ->
            libraryId = id; libraryName = name; favorites = favorite
        }
        BackHandler(enabled = detailId != null || libraryId != null || tab != "home") {
            when {
                detailId != null -> detailId = null
                libraryId != null -> libraryId = null
                else -> tab = "home"
            }
        }
        LaunchedEffect(detailId) { detailId?.let(viewModel::showDetail) }
        LaunchedEffect(libraryId, favorites) { libraryId?.let { viewModel.browse(it, favorites = favorites) } }
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (detailId == null && libraryId == null) Column {
                    HorizontalDivider(color = Divider, thickness = 0.5.dp)
                    NavigationBar(containerColor = Ink, tonalElevation = 0.dp) {
                        listOf("home" to "首页", "library" to "媒体库", "search" to "搜索", "settings" to "设置").forEach { (id, label) ->
                            val icon = when (id) { "home" -> Icons.Rounded.Home; "library" -> Icons.Rounded.VideoLibrary; "search" -> Icons.Rounded.Search; else -> Icons.Rounded.Settings }
                            NavigationBarItem(selected = tab == id, onClick = { tab = id }, icon = { Icon(icon, label) }, label = { Text(label, fontSize = 11.sp) },
                                colors = NavigationBarItemDefaults.colors(selectedIconColor = Accent, selectedTextColor = Accent,
                                    indicatorColor = Accent.copy(alpha = 0.10f), unselectedIconColor = Muted, unselectedTextColor = Muted))
                        }
                    }
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when {
                    detailId != null -> DetailScreen(detail, api, onBack = { detailId = null },
                        onRetry = { detailId?.let(viewModel::showDetail) }, onPlay = onPlay,
                        onSeason = viewModel::selectSeason, onFavorite = viewModel::toggleFavorite, onPlayed = viewModel::togglePlayed,
                        onRefreshMetadata = viewModel::refreshMetadata)
                    libraryId != null -> BrowserScreen(libraryName, browse, api,
                        onBack = { libraryId = null }, onItem = openItem, onMore = viewModel::loadMore,
                        onSort = { sort, ascending -> viewModel.browse(libraryId.orEmpty(), sort, favorites, ascending) })
                    tab == "library" -> LibraryScreen(home, api, openLibrary, viewModel::refreshHome)
                    tab == "search" -> SearchScreen(search, api, viewModel::search, openItem)
                    tab == "settings" -> SettingsScreen(connected, preferences, viewModel.graph.preferences::update, viewModel::disconnect, onOpenStrm)
                    else -> HomeScreen(home, HeroPosterMode.fromId(preferences.heroPosterMode), api, onItem = openItem, onPlay = onPlay, onRefresh = viewModel::refreshHome,
                        onLibrary = { id, name -> openLibrary(id, name, false) }, onSearch = { tab = "search" })
                }
            }
        }
    }
}

@Composable
fun LoginScreen(state: LoginState, modifier: Modifier = Modifier, onConnect: (String, String, String) -> Unit, onOpenStrm: () -> Unit) {
    var server by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    Box(modifier.fillMaxSize().background(Brush.radialGradient(listOf(LoginGlow, Ink), radius = 950f))) {
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Column(Modifier.widthIn(max = 480.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Brand(large = true)
                Spacer(Modifier.height(12.dp))
                Text("你的媒体，\n你的私人影院。", fontSize = 36.sp, lineHeight = 46.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
                Text("连接 Jellyfin，把喜欢的电影和剧集带在身边。", color = Muted, fontSize = 15.sp, lineHeight = 24.sp)
                Spacer(Modifier.height(8.dp))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel.copy(alpha = 0.85f)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("连接媒体库", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                    OutlinedTextField(server, { server = it }, Modifier.fillMaxWidth(), label = { Text("服务器地址") }, placeholder = { Text("http://192.168.1.10:8096") },
                        leadingIcon = { Icon(Icons.Rounded.Public, null) }, singleLine = true, enabled = !state.loading, shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next))
                    OutlinedTextField(username, { username = it }, Modifier.fillMaxWidth(), label = { Text("用户名") },
                        leadingIcon = { Icon(Icons.Rounded.PersonOutline, null) }, singleLine = true, enabled = !state.loading, shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next))
                    OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("密码") },
                        leadingIcon = { Icon(Icons.Rounded.Lock, null) }, singleLine = true, enabled = !state.loading, shape = RoundedCornerShape(12.dp),
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = { IconButton(onClick = { showPassword = !showPassword }) { Icon(if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (showPassword) "隐藏密码" else "显示密码") } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { if (!state.loading) onConnect(server, username, password) }))
                    if (state.error != null) Text(state.error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                    Button(onClick = { onConnect(server, username, password) }, Modifier.fillMaxWidth().height(50.dp),
                        enabled = !state.loading && server.isNotBlank() && username.isNotBlank(), shape = RoundedCornerShape(12.dp)) {
                        if (state.loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary) else Text("连接 Jellyfin", fontWeight = FontWeight.Bold)
                    }
                }
                TextButton(onClick = onOpenStrm, Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)) {
                    Icon(Icons.Rounded.FolderOpen, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("打开 STRM 文件")
                }
                Text("密码仅用于登录，不会保存在设备上。", Modifier.align(Alignment.CenterHorizontally), fontSize = 11.sp, color = Muted)
            }
        }
    }
}
