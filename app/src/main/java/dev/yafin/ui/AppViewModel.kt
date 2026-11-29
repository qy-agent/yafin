package dev.yafin.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.yafin.AppGraph
import dev.yafin.data.ApiException
import dev.yafin.data.HeroPosterMode
import dev.yafin.data.LibraryItem
import dev.yafin.data.defaultSortAscending
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class LoginState(val loading: Boolean = false, val error: String? = null)
data class HomeState(
    val loading: Boolean = true,
    val error: String? = null,
    val libraries: List<LibraryItem> = emptyList(),
    val featured: List<LibraryItem> = emptyList(),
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
    val metadataRefreshLoading: Boolean = false, val metadataRefreshSubmitted: Boolean = false,
    val metadataRefreshError: String? = null,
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
    private var featuredJob: Job? = null
    private var browseJob: Job? = null
    private var detailJob: Job? = null
    private var seasonJob: Job? = null
    private var searchJob: Job? = null
    private var metadataRefreshJob: Job? = null

    init {
        viewModelScope.launch {
            session.collect { value ->
                homeJob?.cancel(); featuredJob?.cancel(); browseJob?.cancel(); detailJob?.cancel(); seasonJob?.cancel(); searchJob?.cancel(); metadataRefreshJob?.cancel()
                homeMutable.value = HomeState()
                browseMutable.value = BrowseState()
                detailMutable.value = DetailState()
                searchMutable.value = SearchState()
                if (value != null) refreshHome()
            }
        }
        viewModelScope.launch {
            preferences.map { it.heroPosterMode }.distinctUntilChanged().drop(1).collect {
                if (session.value != null) refreshFeatured()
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
        featuredJob?.cancel()
        homeJob = viewModelScope.launch {
            val api = graph.api()
            val heroMode = HeroPosterMode.fromId(preferences.value.heroPosterMode)
            homeMutable.value = homeMutable.value.copy(loading = true, error = null)
            try {
                homeMutable.value = coroutineScope {
                    val libraries = async { api.libraries() }
                    val featured = async {
                        try { api.featuredItems(random = heroMode == HeroPosterMode.RANDOM) }
                        catch (error: Exception) { if (error is CancellationException) throw error; emptyList() }
                    }
                    val resume = async { api.resumeItems() }
                    val movies = async { api.latest("Movie") }
                    val series = async { api.latest("Series") }
                    val nextUp = async { api.nextUp() }
                    val librariesList = libraries.await()
                    val resumeList = resume.await()
                    val moviesList = movies.await()
                    val seriesList = series.await()
                    val nextUpList = nextUp.await()
                    val posters = selectHeroPosters(featured.await(), moviesList, seriesList, resumeList, heroMode)
                    HomeState(false, null, librariesList, posters, resumeList, moviesList, seriesList, nextUpList)
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                homeMutable.value = homeMutable.value.copy(loading = false, error = userMessage(error))
            }
        }
    }

    private fun refreshFeatured() {
        if (session.value == null) return
        featuredJob?.cancel()
        featuredJob = viewModelScope.launch {
            val api = graph.api()
            val heroMode = HeroPosterMode.fromId(preferences.value.heroPosterMode)
            val remote = try {
                api.featuredItems(random = heroMode == HeroPosterMode.RANDOM)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                emptyList()
            }
            val current = homeMutable.value
            val posters = selectHeroPosters(remote, current.movies, current.series, current.resume, heroMode)
            homeMutable.value = current.copy(featured = posters)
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
        val previousSeason = detailMutable.value.takeIf { it.item?.id == id }?.selectedSeason
        detailJob?.cancel(); seasonJob?.cancel(); metadataRefreshJob?.cancel()
        detailMutable.value = DetailState()
        detailJob = viewModelScope.launch {
            try {
                val api = graph.api()
                val item = api.item(id)
                val seasons = if (item.isSeries) api.seasons(id) else emptyList()
                detailMutable.value = DetailState(item = item, loading = false, seasons = seasons)
                if (seasons.isNotEmpty()) {
                    val resumeSeason = previousSeason ?: homeMutable.value.resume.firstOrNull { it.seriesId == id }?.seasonId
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

    fun refreshMetadata(replaceMetadata: Boolean = false, replaceImages: Boolean = false) {
        val current = detailMutable.value
        val item = current.item ?: return
        val activeSession = session.value ?: return
        if (current.actionLoading || current.metadataRefreshLoading) return
        val api = graph.api(activeSession)
        detailMutable.value = current.copy(metadataRefreshLoading = true, metadataRefreshSubmitted = false, metadataRefreshError = null)
        metadataRefreshJob = viewModelScope.launch {
            try {
                api.refreshMetadata(item.id, replaceMetadata, replaceImages)
                if (session.value != activeSession || detailMutable.value.item?.id != item.id) return@launch
                detailMutable.value = detailMutable.value.copy(metadataRefreshLoading = false, metadataRefreshSubmitted = true)
                notify("刷新请求已提交，Jellyfin 正在后台处理")
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (session.value != activeSession || detailMutable.value.item?.id != item.id) return@launch
                detailMutable.value = detailMutable.value.copy(metadataRefreshLoading = false, metadataRefreshError = userMessage(error))
            }
        }
    }

    private fun changeItem(action: suspend (LibraryItem) -> LibraryItem) {
        val current = detailMutable.value.item ?: return
        if (detailMutable.value.actionLoading || detailMutable.value.metadataRefreshLoading) return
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

fun selectHeroPosters(
    featured: List<LibraryItem>,
    movies: List<LibraryItem>,
    series: List<LibraryItem>,
    resume: List<LibraryItem>,
    mode: HeroPosterMode,
    count: Int = HeroPosterMode.COUNT,
    random: Random = Random.Default,
): List<LibraryItem> {
    val primary = featured.distinctBy { it.id }
    if (primary.size >= count) return primary.take(count)
    val fallbackPool = when (mode) {
        HeroPosterMode.LATEST -> interleave(movies, series) + resume
        HeroPosterMode.RANDOM -> (movies + series + resume).distinctBy { it.id }.shuffled(random)
    }
    return (primary + fallbackPool).distinctBy { it.id }.take(count)
}

private fun interleave(first: List<LibraryItem>, second: List<LibraryItem>): List<LibraryItem> {
    val result = ArrayList<LibraryItem>(first.size + second.size)
    val max = maxOf(first.size, second.size)
    for (index in 0 until max) {
        if (index < first.size) result += first[index]
        if (index < second.size) result += second[index]
    }
    return result
}

fun userMessage(error: Throwable): String = when (error) {
    is ApiException -> error.message ?: "请求失败，请重试"
    is UnknownHostException -> "无法找到服务器，请检查地址和网络连接"
    is SocketTimeoutException -> "连接超时，请检查服务器和网络后重试"
    is SSLException -> "无法建立安全连接，请检查服务器证书或使用局域网地址"
    is IOException -> "网络连接失败，请检查地址和网络后重试"
    else -> "无法读取服务器数据，请检查 Jellyfin 版本后重试"
}
