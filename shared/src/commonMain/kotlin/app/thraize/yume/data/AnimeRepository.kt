package app.thraize.yume.data

import app.thraize.yume.core.config.YumeConfig
import app.thraize.yume.core.config.CacheTtl
import app.thraize.yume.core.nav.BrowseSpec
import app.thraize.yume.core.util.nextSeason
import app.thraize.yume.core.util.seasonYearOf
import app.thraize.yume.data.remote.AniListApi
import app.thraize.yume.data.remote.HomeFeed
import app.thraize.yume.data.remote.MediaFilter
import app.thraize.yume.data.remote.MediaSort
import app.thraize.yume.domain.Anime
import app.thraize.yume.domain.AnimeDetail
import app.thraize.yume.domain.AnimeStatus
import app.thraize.yume.domain.Paged
import app.thraize.yume.domain.ScheduleItem
import kotlinx.coroutines.withTimeout

/** What a calendar date is, so the repository can pick the current season without a clock of its own. */
fun interface DateProvider {
    /** `year` to `month` (1-12) of today. */
    fun today(): Pair<Int, Int>
}

/**
 * The one thing screens ask for catalog data. It decides the season, applies the "show 18+" setting, shares requests
 * between callers and keeps answers for a while so revisiting a screen costs nothing.
 */
class AnimeRepository(
    private val api: AniListApi,
    private val dates: DateProvider,
    /** True once the user opts in to 18+ titles in You. */
    private val allowAdult: () -> Boolean = { false },
) {
    private val adult: Boolean? get() = if (allowAdult()) null else false

    private val homeCache = TtlCache<String, HomeFeed>(CacheTtl.LIST)
    private val pageCache = TtlCache<String, Paged<Anime>>(CacheTtl.LIST)
    private val searchCache = TtlCache<String, Paged<Anime>>(CacheTtl.SEARCH)
    private val detailCache = TtlCache<Int, AnimeDetail>(CacheTtl.DETAIL)
    private val scheduleCache = TtlCache<String, List<ScheduleItem>>(CacheTtl.SCHEDULE)

    suspend fun home(): HomeFeed = homeCache.getOrLoad("home:$adult") {
        val (year, month) = dates.today()
        val (season, seasonYear) = seasonYearOf(month, year)
        val (next, nextYear) = nextSeason(season, seasonYear)
        withTimeout(YumeConfig.BROWSE_TIMEOUT_MS) { api.home(season, seasonYear, next, nextYear, adult) }
    }

    /** The filter a browse page uses. Pure, so it can be tested. */
    fun filterFor(spec: BrowseSpec): MediaFilter {
        val (year, month) = dates.today()
        val (season, seasonYear) = seasonYearOf(month, year)
        val (next, nextYear) = nextSeason(season, seasonYear)
        return when (spec) {
            BrowseSpec.Trending -> MediaFilter(sort = MediaSort.Trending, adult = adult)
            BrowseSpec.Popular -> MediaFilter(sort = MediaSort.Popularity, adult = adult)
            BrowseSpec.TopRated -> MediaFilter(sort = MediaSort.Score, adult = adult)
            BrowseSpec.ThisSeason -> MediaFilter(sort = MediaSort.Popularity, season = season, year = seasonYear, adult = adult)
            BrowseSpec.Upcoming -> MediaFilter(sort = MediaSort.Popularity, season = next, year = nextYear, status = AnimeStatus.Upcoming, adult = adult)
            is BrowseSpec.Genre -> MediaFilter(sort = MediaSort.Popularity, genre = spec.name, adult = adult)
            is BrowseSpec.Search -> MediaFilter(search = spec.query, adult = adult)
            is BrowseSpec.Fixed -> MediaFilter(adult = adult)
            is BrowseSpec.Mood -> (Moods.byKey(spec.key)?.filter ?: MediaFilter()).copy(adult = adult)
            is BrowseSpec.Similar -> MediaFilter(adult = adult)
        }
    }

    suspend fun browse(spec: BrowseSpec, page: Int): Paged<Anime> {
        if (spec is BrowseSpec.Fixed) return if (page == 0) Paged(spec.items, false) else Paged(emptyList(), false)
        if (spec is BrowseSpec.Similar) return if (page == 0) Paged(detail(spec.animeId).recommendations.filter { adult != false || !it.isAdult }, false) else Paged(emptyList(), false)
        return browse(filterFor(spec), page)
    }

    suspend fun browse(filter: MediaFilter, page: Int): Paged<Anime> {
        val key = "$filter#$page"
        val cache = if (filter.search.isNullOrBlank()) pageCache else searchCache
        return cache.getOrLoad(key) { withTimeout(YumeConfig.BROWSE_TIMEOUT_MS) { api.browse(filter.copy(adult = filter.adult ?: adult), page) } }
    }

    suspend fun detail(id: Int): AnimeDetail = detailCache.getOrLoad(id) {
        withTimeout(YumeConfig.DETAIL_TIMEOUT_MS) { api.detail(id) }
    }

    /** Episodes airing from [fromEpoch] for [days] days, soonest first. */
    suspend fun schedule(fromEpoch: Long, days: Int): List<ScheduleItem> {
        // Whole-hour buckets so two callers a minute apart share one answer.
        val bucket = fromEpoch / 3600
        return scheduleCache.getOrLoad("$bucket:$days:$adult") {
            withTimeout(YumeConfig.DETAIL_TIMEOUT_MS) { api.schedule(fromEpoch, fromEpoch + days * 86_400L) }
                .filter { adult != false || !it.anime.isAdult }
        }
    }

    /**
     * A random show from the top-rated lists: a random page of the top 480, then a random title on it (never an 18+ one
     * unless the user opted in). [random] is a parameter so the choice can be tested.
     */
    suspend fun surprise(random: kotlin.random.Random = kotlin.random.Random): Anime? {
        val page = random.nextInt(0, 20)
        val items = browse(filterFor(BrowseSpec.TopRated), page).items.ifEmpty { browse(filterFor(BrowseSpec.TopRated), 0).items }
        return items.randomOrNull(random)
    }

    /** Pull to refresh: forget everything so the next request asks AniList again. */
    fun forgetCaches() {
        homeCache.clear(); pageCache.clear(); searchCache.clear(); detailCache.clear(); scheduleCache.clear()
    }
}
