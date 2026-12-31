package dev.yafin.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.yafin.AppGraph
import dev.yafin.data.ApiException
import dev.yafin.data.HeroPosterMode
import dev.yafin.data.ItemPage
import dev.yafin.data.JellyfinApi
import dev.yafin.data.LibraryItem
import dev.yafin.data.defaultSortAscending
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.supervisorScope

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
    val nextOffset: Int = 0,
) {
    internal fun append(page: ItemPage): BrowseState {
        val combined = (items + page.items).distinctBy { it.id }
        return copy(
            loading = false, error = null, items = combined,
            nextOffset = nextOffset + page.items.size,
            total = if (page.items.isEmpty()) combined.size else page.total.coerceAtLeast(combined.size),
        )
    }
}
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
    val sessionReady = graph.sessionReady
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
    private val sessionJobs = SupervisorJob(viewModelScope.coroutineContext[Job])
    private val sessionScope = viewModelScope + sessionJobs
    private var loginJob: Job? = null
    private var returnJob: Job? = null
    private var lastHomeRefresh: Long? = null
    private var detailId: String? = null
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
                sessionJobs.cancelChildren()
                lastHomeRefresh = null
                detailId = null
                noticeMutable.value = null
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
        if (loginJob?.isActive == true || loginMutable.value.loading) return
        loginJob = viewModelScope.launch {
            loginMutable.value = LoginState(loading = true)
            try { graph.connect(server, username, password); loginMutable.value = LoginState() }
            catch (error: Exception) { if (error is CancellationException) throw error; loginMutable.value = LoginState(error = userMessage(error)) }
        }
    }

    fun disconnect() {
        loginJob?.cancel()
        loginMutable.value = LoginState()
        viewModelScope.launch { graph.disconnect() }
    }

    fun notify(message: String) { noticeMutable.value = message }
    fun clearNotice() { noticeMutable.value = null }

    fun refreshHome() {
        val active = session.value ?: return
        lastHomeRefresh = System.nanoTime()
        homeJob?.cancel()
        featuredJob?.cancel()
        homeJob = sessionScope.launch {
            val api = graph.api(active)
            val mode = preferences.value.heroPosterMode
            val heroMode = HeroPosterMode.fromId(mode)
            val previous = homeMutable.value
            homeMutable.value = previous.copy(loading = true, error = null)
            supervisorScope {
                val libraries = async { loadSection { api.libraries() } }
                val featured = async { loadSection { api.featuredItems(random = heroMode == HeroPosterMode.RANDOM) } }
                val resume = async { loadSection { api.resumeItems() } }
                val movies = async { loadSection { api.latest("Movie") } }
                val series = async { loadSection { api.latest("Series") } }
                val nextUp = async { loadSection { api.nextUp() } }
                val libraryResult = libraries.await()
                val resumeList = resume.await().getOrDefault(previous.resume)
                val moviesList = movies.await().getOrDefault(previous.movies)
                val seriesList = series.await().getOrDefault(previous.series)
                val nextUpList = nextUp.await().getOrDefault(previous.nextUp)
                val remote = featured.await().getOrDefault(emptyList())
                if (session.value !== active) return@supervisorScope
                val posters = if (preferences.value.heroPosterMode == mode) {
                    selectHeroPosters(remote, moviesList, seriesList, resumeList, heroMode)
                } else homeMutable.value.featured
                homeMutable.value = HomeState(
                    loading = false, error = libraryResult.exceptionOrNull()?.let(::userMessage),
                    libraries = libraryResult.getOrDefault(previous.libraries), featured = posters,
                    resume = resumeList, movies = moviesList, series = seriesList, nextUp = nextUpList,
                )
            }
        }
    }

    private suspend fun loadSection(fetch: suspend () -> List<LibraryItem>): Result<List<LibraryItem>> =
        try { Result.success(fetch()) }
        catch (error: Exception) {
            if (error is CancellationException) throw error
            Result.failure(error)
        }

    private fun refreshFeatured() {
        val active = session.value ?: return
        featuredJob?.cancel()
        featuredJob = sessionScope.launch {
            val mode = preferences.value.heroPosterMode
            val heroMode = HeroPosterMode.fromId(mode)
            val remote = loadSection {
                graph.api(active).featuredItems(random = heroMode == HeroPosterMode.RANDOM)
            }.getOrDefault(emptyList())
            if (session.value !== active || preferences.value.heroPosterMode != mode) return@launch
            val current = homeMutable.value
            val posters = selectHeroPosters(remote, current.movies, current.series, current.resume, heroMode)
            homeMutable.value = current.copy(featured = posters)
        }
    }

    fun refreshOnReturn(fromPlayback: Boolean = false) {
        val active = session.value ?: return
        val last = lastHomeRefresh
        if (fromPlayback || last == null || System.nanoTime() - last >= 3_000_000_000L) refreshHome()
        returnJob?.cancel()
        val id = detailMutable.value.item?.id ?: return
        if (detailMutable.value.actionLoading) return
        returnJob = sessionScope.launch {
            try {
                val updated = graph.api(active).item(id)
                if (session.value !== active || detailMutable.value.item?.id != id || updated.id != id) return@launch
                detailMutable.value = detailMutable.value.copy(item = updated)
                if (updated.isSeries) detailMutable.value.selectedSeason?.let(::selectSeason)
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
        val active = session.value ?: return
        val current = browseMutable.value
        if (browseJob?.isActive == true || current.nextOffset > 0 && current.nextOffset >= current.total) return
        browseJob = sessionScope.launch {
            browseMutable.value = current.copy(loading = true, error = null)
            try {
                val page = graph.api(active).browse(current.parentId, current.nextOffset, current.sort, current.favorites, current.ascending)
                if (session.value === active) browseMutable.value = browseMutable.value.append(page)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (session.value === active) browseMutable.value = browseMutable.value.copy(loading = false, error = userMessage(error))
            }
        }
    }

    fun search(term: String) {
        searchJob?.cancel()
        val active = session.value
        if (term.isBlank() || active == null) {
            searchMutable.value = SearchState(query = term)
            return
        }
        searchMutable.value = searchMutable.value.copy(query = term, loading = true, error = null)
        searchJob = sessionScope.launch {
            delay(350)
            try {
                val items = graph.api(active).search(term.trim()).items
                if (session.value === active && searchMutable.value.query == term) searchMutable.value = SearchState(term, items)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (session.value !== active || searchMutable.value.query != term) return@launch
                searchMutable.value = searchMutable.value.copy(loading = false, error = userMessage(error))
            }
        }
    }

    fun showDetail(id: String) {
        val active = session.value ?: return
        detailId = id
        returnJob?.cancel()
        val previousSeason = detailMutable.value.takeIf { it.item?.id == id }?.selectedSeason
        detailJob?.cancel(); seasonJob?.cancel(); metadataRefreshJob?.cancel()
        detailMutable.value = DetailState()
        detailJob = sessionScope.launch {
            try {
                val api = graph.api(active)
                val item = api.item(id)
                if (item.id != id) throw ApiException("服务器返回了错误的媒体条目")
                val seasons = if (item.isSeries) api.seasons(id) else emptyList()
                if (session.value !== active || detailId != id) return@launch
                detailMutable.value = DetailState(item = item, loading = false, seasons = seasons)
                if (seasons.isNotEmpty()) {
                    val resumeSeason = previousSeason ?: homeMutable.value.resume.firstOrNull { it.seriesId == id }?.seasonId
                        ?: homeMutable.value.nextUp.firstOrNull { it.seriesId == id }?.seasonId
                    selectSeason(seasons.firstOrNull { it.id == resumeSeason }?.id
                        ?: seasons.firstOrNull { (it.index ?: 0) > 0 }?.id ?: seasons.first().id)
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (session.value !== active || detailId != id) return@launch
                detailMutable.value = DetailState(loading = false, error = userMessage(error))
            }
        }
    }

    fun selectSeason(seasonId: String) {
        val active = session.value ?: return
        val item = detailMutable.value.item ?: return
        fun isCurrent() = session.value === active && detailMutable.value.item?.id == item.id &&
            detailMutable.value.selectedSeason == seasonId
        seasonJob?.cancel()
        detailMutable.value = detailMutable.value.copy(selectedSeason = seasonId, episodes = emptyList(), episodesLoading = true, episodeError = null)
        seasonJob = sessionScope.launch {
            try {
                val episodes = graph.api(active).episodes(item.id, seasonId)
                if (!isCurrent()) return@launch
                detailMutable.value = detailMutable.value.copy(episodes = episodes, episodesLoading = false)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (!isCurrent()) return@launch
                detailMutable.value = detailMutable.value.copy(episodesLoading = false, episodeError = userMessage(error))
            }
        }
    }

    fun toggleFavorite() = changeItem { item -> setFavorite(item.id, !item.userData.favorite) }

    fun togglePlayed() = changeItem { item -> setPlayed(item.id, !item.userData.played) }

    fun refreshMetadata(replaceMetadata: Boolean = false, replaceImages: Boolean = false) {
        val current = detailMutable.value
        val item = current.item ?: return
        val activeSession = session.value ?: return
        if (current.actionLoading || current.metadataRefreshLoading) return
        val api = graph.api(activeSession)
        detailMutable.value = current.copy(metadataRefreshLoading = true, metadataRefreshSubmitted = false, metadataRefreshError = null)
        metadataRefreshJob = sessionScope.launch {
            try {
                api.refreshMetadata(item.id, replaceMetadata, replaceImages)
                if (session.value !== activeSession || detailMutable.value.item?.id != item.id) return@launch
                detailMutable.value = detailMutable.value.copy(metadataRefreshLoading = false, metadataRefreshSubmitted = true)
                notify("刷新请求已提交，Jellyfin 正在后台处理")
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (session.value !== activeSession || detailMutable.value.item?.id != item.id) return@launch
                detailMutable.value = detailMutable.value.copy(metadataRefreshLoading = false, metadataRefreshError = userMessage(error))
            }
        }
    }

    private fun changeItem(action: suspend JellyfinApi.(LibraryItem) -> Unit) {
        val active = session.value ?: return
        val current = detailMutable.value.item ?: return
        if (detailMutable.value.actionLoading || detailMutable.value.metadataRefreshLoading) return
        returnJob?.cancel()
        sessionScope.launch {
            detailMutable.value = detailMutable.value.copy(actionLoading = true)
            try {
                val api = graph.api(active)
                api.action(current)
                val updated = api.item(current.id)
                if (session.value !== active) return@launch
                if (updated.id != current.id) throw ApiException("服务器返回了错误的媒体条目")
                syncItem(updated)
                refreshHome()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (session.value !== active || detailMutable.value.item?.id != current.id) return@launch
                detailMutable.value = detailMutable.value.copy(actionLoading = false)
                notify(userMessage(error))
            }
        }
    }

    private fun syncItem(updated: LibraryItem) {
        fun List<LibraryItem>.replaceItem() = map { if (it.id == updated.id) updated else it }
        val detail = detailMutable.value
        if (detail.item?.id == updated.id) detailMutable.value = detail.copy(item = updated, actionLoading = false)
        val home = homeMutable.value
        homeMutable.value = home.copy(
            libraries = home.libraries.replaceItem(), featured = home.featured.replaceItem(),
            resume = home.resume.replaceItem(), movies = home.movies.replaceItem(),
            series = home.series.replaceItem(), nextUp = home.nextUp.replaceItem(),
        )
        browseMutable.value = browseMutable.value.let { it.copy(items = it.items.replaceItem()) }
        searchMutable.value = searchMutable.value.let { it.copy(items = it.items.replaceItem()) }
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
    is SSLException -> "无法建立安全连接，请检查服务器证书是否有效且受信任"
    is IOException -> "网络连接失败，请检查地址和网络后重试"
    else -> "无法读取服务器数据，请检查 Jellyfin 版本后重试"
}
