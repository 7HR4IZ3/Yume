package app.thraize.yume.core.nav

import app.thraize.yume.domain.Anime

/** What a browse page lists. Every one of them loads more as you scroll to the bottom. */
sealed interface BrowseSpec {
    val title: String

    data object Trending : BrowseSpec { override val title = "Trending" }
    data object Popular : BrowseSpec { override val title = "Popular" }
    data object TopRated : BrowseSpec { override val title = "Top rated" }
    data object ThisSeason : BrowseSpec { override val title = "This season" }
    data object Upcoming : BrowseSpec { override val title = "Coming soon" }

    /** One genre, most popular first. */
    data class Genre(val name: String) : BrowseSpec {
        override val title: String get() = name
    }

    /** A text search (what tapping a "People also watched" suggestion or a tag does). */
    data class Search(val query: String) : BrowseSpec {
        override val title: String get() = query
    }

    /** A feeling: a handful of ready-made filters such as "short and light" (see [app.thraize.yume.data.Moods]). */
    data class Mood(val key: String, override val title: String) : BrowseSpec

    /** What people who liked this show also watched. */
    data class Similar(val animeId: Int, val name: String) : BrowseSpec {
        override val title: String get() = "Because you liked $name"
    }

    /** A fixed list that was already loaded (relations, recommendations), shown as a page. */
    data class Fixed(val id: String, override val title: String, val items: List<Anime>) : BrowseSpec
}
