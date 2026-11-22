package dev.yafin.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.yafin.AppGraph
import dev.yafin.data.ApiException
import dev.yafin.data.LibraryItem
import dev.yafin.data.defaultSortAscending
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class LoginState(val loading: Boolean = false, val error: String? = null)
data class HomeState(
    val loading: Boolean = true,
    val error: String? = null,
    val libraries: List<LibraryItem> = emptyList(),
    val resume: List<LibraryItem> = emptyList(),
    val movies: List<LibraryItem> = emptyList(),
    val series: List<LibraryItem> = emptyList(),
    val nextUp: List<LibraryItem> = emptyList(),
)
data class BrowseState(
    val items: List<LibraryItem> = emptyList(), val total: Int = 0,
    val loading: Boolean = false, val error: String? = null,
    val parentId: String = "", val sort: String = "SortName",
    val ascending: Boolean = defaultSortAscending(sort), val favorites: Boolean = false,
)
data class SearchState(val query: String = "", val items: List<LibraryItem> = emptyList(), val loading: Boolean = false, val error: String? = null)
data class DetailState(
    val item: LibraryItem? = null, val loading: Boolean = true, val error: String? = null,
    val seasons: List<LibraryItem> = emptyList(), val selectedSeason: String? = null,
    val episodes: List<LibraryItem> = emptyList(), val episodesLoading: Boolean = false,
    val episodeError: String? = null, val actionLoading: Boolean = false,
)

class AppViewModel(val graph: AppGraph) : ViewModel() {
    val session = graph.session
    val preferences = graph.preferences.state
    private val loginMutable = MutableStateFlow(LoginState())
    val login = loginMutable.asStateFlow()
    private val homeMutable = MutableStateFlow(HomeState())
    val home = homeMutable.asStateFlow()
    private val browseMutable = MutableStateFlow(BrowseState())
    val browse = browseMutable.asStateFlow()
    private val searchMutable = MutableStateFlow(SearchState())
    val search = searchMutable.asStateFlow()
    private val detailMutable = MutableStateFlow(DetailState())
    val detail = detailMutable.asStateFlow()
    private val noticeMutable = MutableStateFlow<String?>(null)
    val notice = noticeMutable.asStateFlow()
    private var homeJob: Job? = null
    private var browseJob: Job? = null
    private var detailJob: Job? = null
    private var seasonJob: Job? = null
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            session.collect { value ->
                homeJob?.cancel(); browseJob?.cancel(); detailJob?.cancel(); seasonJob?.cancel(); searchJob?.cancel()
                homeMutable.value = HomeState()
                browseMutable.value = BrowseState()
                detailMutable.value = DetailState()
                searchMutable.value = SearchState()
                if (value != null) refreshHome()
            }
        }
    }

    fun connect(server: String, username: String, password: String) {
        if (loginMutable.value.loading) return
        viewModelScope.launch {
            loginMutable.value = LoginState(loading = true)
            try { graph.connect(server, username, password); loginMutable.value = LoginState() }
            catch (error: Exception) { if (error is CancellationException) throw error; loginMutable.value = LoginState(error = userMessage(error)) }
        }
    }

    fun disconnect() { viewModelScope.launch { graph.disconnect(); loginMutable.value = LoginState() } }
    fun notify(message: String) { noticeMutable.value = message }
    fun clearNotice() { noticeMutable.value = null }

    fun refreshHome() {
        if (session.value == null) return
        homeJob?.cancel()
        homeJob = viewModelScope.launch {
            val api = graph.api()
            homeMutable.value = homeMutable.value.copy(loading = true, error = null)
            try {
                homeMutable.value = coroutineScope {
                    val libraries = async { api.libraries() }
                    val resume = async { api.resumeItems() }
                    val movies = async { api.latest("Movie") }
                    val series = async { api.latest("Series") }
                    val nextUp = async { api.nextUp() }
                    HomeState(false, null, libraries.await(), resume.await(), movies.await(), series.await(), nextUp.await())
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                homeMutable.value = homeMutable.value.copy(loading = false, error = userMessage(error))
            }
        }
    }

    fun refreshOnReturn() {
        refreshHome()
        val current = detailMutable.value
        val visibleItem = current.item ?: return
        viewModelScope.launch {
            try {
                val updated = graph.api().item(visibleItem.id)
                if (detailMutable.value.item?.id == updated.id) {
                    detailMutable.value = detailMutable.value.copy(item = updated)
                    if (updated.isSeries) detailMutable.value.selectedSeason?.let(::selectSeason)
                }
            } catch (error: Exception) { if (error is CancellationException) throw error }
        }
    }

    fun browse(
        parentId: String = "",
        sort: String = "SortName",
        favorites: Boolean = false,
        ascending: Boolean = defaultSortAscending(sort),
    ) {
        browseJob?.cancel()
        browseMutable.value = BrowseState(
            loading = true,
            parentId = parentId,
            sort = sort,
            ascending = ascending,
            favorites = favorites,
        )
        loadMore()
    }

    fun loadMore() {
        val current = browseMutable.value
        if (session.value == null || browseJob?.isActive == true || current.items.isNotEmpty() && current.items.size >= current.total) return
        browseJob = viewModelScope.launch {
            browseMutable.value = current.copy(loading = true, error = null)
            try {
                val page = graph.api().browse(current.parentId, current.items.size, current.sort, current.favorites, current.ascending)
                val combined = (current.items + page.items).distinctBy { it.id }
                browseMutable.value = current.copy(
                    loading = false, items = combined,
                    total = if (page.items.isEmpty()) combined.size else page.total.coerceAtLeast(combined.size),
                )
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                browseMutable.value = current.copy(loading = false, error = userMessage(error))
            }
        }
    }

    fun search(term: String) {
        searchJob?.cancel()
        searchMutable.value = SearchState(query = term, loading = term.isNotBlank())
        if (term.isBlank() || session.value == null) return
        searchJob = viewModelScope.launch {
            delay(350)
            try { searchMutable.value = SearchState(term, graph.api().search(term.trim()).items) }
            catch (error: Exception) { if (error is CancellationException) throw error; searchMutable.value = SearchState(term, error = userMessage(error)) }
        }
    }

    fun showDetail(id: String) {
        detailJob?.cancel(); seasonJob?.cancel()
        detailMutable.value = DetailState()
        detailJob = viewModelScope.launch {
            try {
                val api = graph.api()
                val item = api.item(id)
                val seasons = if (item.isSeries) api.seasons(id) else emptyList()
                detailMutable.value = DetailState(item = item, loading = false, seasons = seasons)
                if (seasons.isNotEmpty()) {
                    val resumeSeason = homeMutable.value.resume.firstOrNull { it.seriesId == id }?.seasonId
                        ?: homeMutable.value.nextUp.firstOrNull { it.seriesId == id }?.seasonId
                    selectSeason(seasons.firstOrNull { it.id == resumeSeason }?.id
                        ?: seasons.firstOrNull { (it.index ?: 0) > 0 }?.id ?: seasons.first().id)
                }
            } catch (error: Exception) { if (error is CancellationException) throw error; detailMutable.value = DetailState(loading = false, error = userMessage(error)) }
        }
    }

    fun selectSeason(seasonId: String) {
        val item = detailMutable.value.item ?: return
        seasonJob?.cancel()
        detailMutable.value = detailMutable.value.copy(selectedSeason = seasonId, episodes = emptyList(), episodesLoading = true, episodeError = null)
        seasonJob = viewModelScope.launch {
            try {
                val episodes = graph.api().episodes(item.id, seasonId)
                detailMutable.value = detailMutable.value.copy(episodes = episodes, episodesLoading = false)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                detailMutable.value = detailMutable.value.copy(episodesLoading = false, episodeError = userMessage(error))
            }
        }
    }

    fun toggleFavorite() = changeItem { item ->
        val favorite = !item.userData.favorite
        graph.api().setFavorite(item.id, favorite)
        item.copy(userData = item.userData.copy(favorite = favorite))
    }

    fun togglePlayed() = changeItem { item ->
        val played = !item.userData.played
        graph.api().setPlayed(item.id, played)
        item.copy(userData = item.userData.copy(played = played, positionTicks = 0))
    }

    private fun changeItem(action: suspend (LibraryItem) -> LibraryItem) {
        val current = detailMutable.value.item ?: return
        if (detailMutable.value.actionLoading) return
        viewModelScope.launch {
            detailMutable.value = detailMutable.value.copy(actionLoading = true)
            try {
                val updated = action(current)
                if (detailMutable.value.item?.id == updated.id) detailMutable.value = detailMutable.value.copy(item = updated, actionLoading = false)
                refreshHome()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                detailMutable.value = detailMutable.value.copy(actionLoading = false)
                notify(userMessage(error))
            }
        }
    }

    companion object {
        fun factory(graph: AppGraph): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = AppViewModel(graph) as T
        }
    }
}

fun userMessage(error: Throwable): String = when (error) {
    is ApiException -> error.message ?: "请求失败，请重试"
    is UnknownHostException -> "无法找到服务器，请检查地址和网络连接"
    is SocketTimeoutException -> "连接超时，请检查服务器和网络后重试"
    is SSLException -> "无法建立安全连接，请检查服务器证书或使用局域网地址"
    is IOException -> "网络连接失败，请检查地址和网络后重试"
    else -> "无法读取服务器数据，请检查 Jellyfin 版本后重试"
}
