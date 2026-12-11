package app.thraize.yume.feature.home

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.thraize.yume.core.nav.BrowseSpec
import app.thraize.yume.core.ui.icons.YumeIcons
import app.thraize.yume.data.AnimeRepository
import app.thraize.yume.core.util.startOfDaySeconds
import app.thraize.yume.core.util.todayDate
import app.thraize.yume.domain.Anime
import app.thraize.yume.domain.ScheduleItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One row on Home. [spec] is where its arrow goes. */
data class Rail(val id: String, val icon: ImageVector, val label: String, val items: List<Anime>, val spec: BrowseSpec)

data class HomeUiState(
    /** Everything airing today. The screen keeps the shows in the library. */
    val today: List<ScheduleItem> = emptyList(),
    val loading: Boolean = true,
    val error: Boolean = false,
    val hero: List<Anime> = emptyList(),
    val rails: List<Rail> = emptyList(),
)

/** The genres AniList knows, in the order Home's chip strip shows them. */
val HomeGenres = listOf(
    "Action", "Adventure", "Comedy", "Drama", "Fantasy", "Horror", "Mahou Shoujo", "Mecha", "Music", "Mystery",
    "Psychological", "Romance", "Sci-Fi", "Slice of Life", "Sports", "Supernatural", "Thriller",
)

class HomeViewModel(private val repo: AnimeRepository) : ViewModel() {
    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state

    init { load() }

    /** Today's schedule, on its own so a slow or failing schedule never holds up the rest of Home. */
    private fun loadToday() {
        viewModelScope.launch {
            try {
                val items = repo.schedule(startOfDaySeconds(todayDate()), 1)
                _state.update { it.copy(today = items) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // the row just does not appear
            }
        }
    }

    fun load() {
        loadToday()
        _state.update { it.copy(loading = true, error = false) }
        viewModelScope.launch {
            try {
                val feed = repo.home()
                _state.value = HomeUiState(
                    today = _state.value.today,
                    loading = false,
                    hero = feed.trending.filter { it.coverUrl != null }.take(6),
                    rails = buildList {
                        if (feed.season.isNotEmpty()) add(Rail("season", YumeIcons.Sparkle, "This season", feed.season, BrowseSpec.ThisSeason))
                        if (feed.trending.isNotEmpty()) add(Rail("trending", YumeIcons.Flame, "Trending now", feed.trending, BrowseSpec.Trending))
                        if (feed.popular.isNotEmpty()) add(Rail("popular", YumeIcons.Heart, "All-time popular", feed.popular, BrowseSpec.Popular))
                        if (feed.topRated.isNotEmpty()) add(Rail("top", YumeIcons.Star, "Top rated", feed.topRated, BrowseSpec.TopRated))
                        if (feed.upcoming.isNotEmpty()) add(Rail("upcoming", YumeIcons.Clock, "Coming soon", feed.upcoming, BrowseSpec.Upcoming))
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = it.hero.isEmpty() && it.rails.isEmpty()) }
            }
        }
    }

    /** Pull to refresh: forget what is kept, then ask again. */
    fun refresh() {
        repo.forgetCaches()
        load()
    }
}
