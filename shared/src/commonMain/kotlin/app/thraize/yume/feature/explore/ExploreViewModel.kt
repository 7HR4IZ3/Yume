package app.thraize.yume.feature.explore

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.thraize.yume.data.AnimeRepository
import app.thraize.yume.data.HistoryStore
import app.thraize.yume.data.remote.MediaFilter
import app.thraize.yume.data.remote.MediaSort
import app.thraize.yume.domain.Anime
import app.thraize.yume.domain.AnimeFormat
import app.thraize.yume.domain.AnimeStatus
import app.thraize.yume.domain.Season
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the filter sheet edits. */
data class ExploreFilters(
    val genre: String? = null,
    val format: AnimeFormat? = null,
    val status: AnimeStatus? = null,
    val season: Season? = null,
    val year: Int? = null,
) {
    val count: Int get() = listOfNotNull(genre, format, status, season, year).size
    val isEmpty: Boolean get() = count == 0
}

data class ExploreUiState(
    val query: String = "",
    val sort: MediaSort = MediaSort.Popularity,
    val filters: ExploreFilters = ExploreFilters(),
    val items: List<Anime> = emptyList(),
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val error: Boolean = false,
    val hasNext: Boolean = true,
    val history: List<String> = emptyList(),
    val surprising: Boolean = false,
)

/** The sorts the chips offer. A search sorts by match until one is picked. */
val ExploreSorts = listOf(MediaSort.Popularity, MediaSort.Trending, MediaSort.Score, MediaSort.Newest, MediaSort.Title)

class ExploreViewModel(
    private val repo: AnimeRepository,
    private val history: HistoryStore,
) : ViewModel() {
    private val _state = MutableStateFlow(ExploreUiState(history = history.value.searches))
    val state: StateFlow<ExploreUiState> = _state

    private var page = 0
    private var job: Job? = null

    init {
        viewModelScope.launch { history.state.collect { h -> _state.update { it.copy(history = h.searches) } } }
        reload()
    }

    private fun currentFilter(s: ExploreUiState) = MediaFilter(
        search = s.query.trim().takeIf { it.length >= 2 },
        sort = s.sort,
        genre = s.filters.genre,
        format = s.filters.format,
        status = s.filters.status,
        season = s.filters.season,
        year = s.filters.year,
    )

    /** Typing waits for two letters and a pause before asking, so each keystroke does not cost a request. */
    fun setQuery(text: String) {
        _state.update { it.copy(query = text) }
        job?.cancel()
        job = viewModelScope.launch {
            delay(if (text.isBlank()) 0 else 600)
            load()
        }
    }

    fun setSort(sort: MediaSort) {
        _state.update { it.copy(sort = sort) }
        reload()
    }

    fun setFilters(filters: ExploreFilters) {
        _state.update { it.copy(filters = filters) }
        reload()
    }

    fun reload() {
        job?.cancel()
        job = viewModelScope.launch { load() }
    }

    private suspend fun load() {
        page = 0
        _state.update { it.copy(loading = true, error = false, loadingMore = false) }
        val filter = currentFilter(_state.value)
        try {
            val result = repo.browse(filter, 0)
            _state.update { it.copy(items = result.items, loading = false, hasNext = result.hasNext) }
            filter.search?.let { history.addSearch(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(items = emptyList(), loading = false, error = true, hasNext = false) }
        }
    }

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.loadingMore || !s.hasNext || s.error) return
        _state.update { it.copy(loadingMore = true) }
        job = viewModelScope.launch {
            try {
                val next = repo.browse(currentFilter(s), page + 1)
                page++
                _state.update { cur ->
                    val seen = cur.items.mapTo(HashSet()) { it.id }
                    cur.copy(items = cur.items + next.items.filter { it.id !in seen }, loadingMore = false, hasNext = next.hasNext)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loadingMore = false, hasNext = false) }
            }
        }
    }

    fun refresh() {
        repo.forgetCaches()
        reload()
    }

    /** Picks a random well-rated show and hands its id to [onFound]. */
    fun surprise(onFound: (Int) -> Unit) {
        if (_state.value.surprising) return
        _state.update { it.copy(surprising = true) }
        viewModelScope.launch {
            try {
                repo.surprise()?.let { onFound(it.id) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // nothing to open; the button simply becomes available again
            } finally {
                _state.update { it.copy(surprising = false) }
            }
        }
    }

    fun removeFromHistory(q: String) = history.removeSearch(q)
    fun clearHistory() = history.clearSearches()
}
