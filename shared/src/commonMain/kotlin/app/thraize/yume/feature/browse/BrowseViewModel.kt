package app.thraize.yume.feature.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.thraize.yume.core.nav.BrowseSpec
import app.thraize.yume.data.AnimeRepository
import app.thraize.yume.domain.Anime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BrowseUiState(
    val items: List<Anime> = emptyList(),
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val error: Boolean = false,
    val hasNext: Boolean = true,
)

/** One list that loads more as you scroll: a Home row, a genre, a search. */
class BrowseViewModel(private val spec: BrowseSpec, private val repo: AnimeRepository) : ViewModel() {
    private val _state = MutableStateFlow(BrowseUiState())
    val state: StateFlow<BrowseUiState> = _state

    private var page = 0
    private var job: Job? = null

    init { reload() }

    fun reload() {
        job?.cancel()
        page = 0
        _state.value = BrowseUiState()
        job = viewModelScope.launch {
            try {
                val first = repo.browse(spec, 0)
                _state.value = BrowseUiState(items = first.items, loading = false, hasNext = first.hasNext)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = BrowseUiState(loading = false, error = true, hasNext = false)
            }
        }
    }

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.loadingMore || !s.hasNext || s.error) return
        _state.update { it.copy(loadingMore = true) }
        job = viewModelScope.launch {
            try {
                val next = repo.browse(spec, page + 1)
                page++
                _state.update { cur ->
                    val seen = cur.items.mapTo(HashSet()) { it.id }
                    cur.copy(items = cur.items + next.items.filter { it.id !in seen }, loadingMore = false, hasNext = next.hasNext)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loadingMore = false, hasNext = false) } // keep what is shown; stop asking
            }
        }
    }

    fun refresh() {
        repo.forgetCaches()
        reload()
    }
}
