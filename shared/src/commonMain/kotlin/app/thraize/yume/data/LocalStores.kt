package app.thraize.yume.data

import app.thraize.yume.core.config.YumeConfig
import app.thraize.yume.domain.Anime
import app.thraize.yume.domain.AnimeFormat
import app.thraize.yume.domain.AnimeStatus
import app.thraize.yume.domain.LocalMedia
import app.thraize.yume.domain.progressKeyOf
import kotlinx.serialization.Serializable

// ---- Library ---------------------------------------------------------------

@Serializable
enum class Shelf(val label: String) {
    Watching("Watching"),
    PlanToWatch("Plan to watch"),
    Completed("Completed"),
}

/** A saved show. It keeps what a card needs, so the Library draws with no network. */
@Serializable
data class LibraryEntry(
    val animeId: Int,
    val title: String,
    val coverUrl: String? = null,
    val coverColor: String? = null,
    val episodes: Int? = null,
    val format: AnimeFormat = AnimeFormat.Unknown,
    val shelf: Shelf = Shelf.PlanToWatch,
    val addedAt: Long = 0,
    /** Names of the user's own lists this show is on. */
    val lists: Set<String> = emptySet(),
    /** Kept so the library can sort and filter with no network. Filled in when a show is added, and refreshed when its page opens. */
    val score: Double? = null,
    val status: AnimeStatus? = null,
)

@Serializable
data class LibraryDoc(val entries: List<LibraryEntry> = emptyList(), val lists: List<String> = emptyList())

class LibraryStore(private val doc: DocStore<LibraryDoc>, private val now: () -> Long) {
    val state get() = doc.state
    val value get() = doc.value

    fun replace(newDoc: LibraryDoc) = doc.update { newDoc }

    fun entry(animeId: Int): LibraryEntry? = value.entries.firstOrNull { it.animeId == animeId }
    fun contains(animeId: Int): Boolean = entry(animeId) != null

    fun add(anime: Anime, shelf: Shelf = Shelf.PlanToWatch) = doc.update { d ->
        if (d.entries.any { it.animeId == anime.id }) d else d.copy(
            entries = d.entries + LibraryEntry(
                animeId = anime.id, title = anime.title, coverUrl = anime.coverUrl, coverColor = anime.coverColor,
                episodes = anime.episodes, format = anime.format, shelf = shelf, addedAt = now(),
                score = anime.scoreOutOf10, status = anime.status,
            ),
        )
    }

    fun remove(animeId: Int) = doc.update { d -> d.copy(entries = d.entries.filterNot { it.animeId == animeId }) }

    /** Brings a saved show's score, status and episode count up to date with what its page just loaded. */
    fun refresh(anime: Anime) = doc.update { d ->
        if (d.entries.none { it.animeId == anime.id }) d else d.copy(entries = d.entries.map {
            if (it.animeId == anime.id) it.copy(score = anime.scoreOutOf10, status = anime.status, episodes = anime.episodes ?: it.episodes) else it
        })
    }

    fun setShelf(animeId: Int, shelf: Shelf) = doc.update { d ->
        d.copy(entries = d.entries.map { if (it.animeId == animeId) it.copy(shelf = shelf) else it })
    }

    fun createList(name: String) = doc.update { d ->
        val n = name.trim()
        if (n.isEmpty() || n in d.lists) d else d.copy(lists = d.lists + n)
    }

    fun deleteList(name: String) = doc.update { d ->
        d.copy(lists = d.lists - name, entries = d.entries.map { it.copy(lists = it.lists - name) })
    }

    fun toggleList(animeId: Int, name: String) = doc.update { d ->
        d.copy(entries = d.entries.map {
            if (it.animeId == animeId) it.copy(lists = if (name in it.lists) it.lists - name else it.lists + name) else it
        })
    }
}

// ---- Progress --------------------------------------------------------------

/** How far into one episode (or one imported file) the user got. */
@Serializable
data class WatchProgress(
    val key: String,
    val animeId: Int? = null,
    val episode: Int? = null,
    val localId: String? = null,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val updatedAt: Long = 0,
    val title: String = "",
    val subtitle: String? = null,
    val coverUrl: String? = null,
    val coverColor: String? = null,
) {
    val fraction: Float get() = if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
    val watched: Boolean get() = durationMs > 0 && positionMs >= durationMs * YumeConfig.WATCHED_FRACTION

    /** Where to resume: not at all when the user barely started or had all but finished it. */
    fun resumeAt(): Long = when {
        watched -> 0L
        positionMs < YumeConfig.RESUME_MIN_MS -> 0L
        else -> positionMs
    }
}

@Serializable
data class ProgressDoc(val items: Map<String, WatchProgress> = emptyMap())

class ProgressStore(private val doc: DocStore<ProgressDoc>) {
    val state get() = doc.state
    val value get() = doc.value

    fun get(animeId: Int?, episode: Int?, localId: String?): WatchProgress? =
        progressKeyOf(animeId, episode, localId)?.let { value.items[it] }

    fun replace(newDoc: ProgressDoc) = doc.update { newDoc }

    fun save(p: WatchProgress) = doc.update { d -> d.copy(items = d.items + (p.key to p)) }

    fun markWatched(p: WatchProgress, durationMs: Long) =
        save(p.copy(positionMs = durationMs, durationMs = durationMs))

    fun clear(key: String) = doc.update { d -> d.copy(items = d.items - key) }

    /** Episodes of [animeId] that count as watched. */
    fun watchedEpisodes(animeId: Int): Set<Int> =
        value.items.values.filter { it.animeId == animeId && it.watched }.mapNotNull { it.episode }.toSet()

    companion object {
        /**
         * The row Home shows: the most recently touched, unfinished item of each show or file. A finished episode drops
         * out, so the row is "pick up where you stopped".
         */
        fun continueWatching(all: Map<String, WatchProgress>, limit: Int = 12): List<WatchProgress> =
            all.values
                .filter { !it.watched && it.positionMs >= YumeConfig.RESUME_MIN_MS }
                .groupBy { it.animeId?.let { id -> "a$id" } ?: it.key }
                .map { (_, group) -> group.maxBy { it.updatedAt } }
                .sortedByDescending { it.updatedAt }
                .take(limit)
    }
}

// ---- Imported files --------------------------------------------------------

@Serializable
data class LocalMediaDoc(val items: List<LocalMedia> = emptyList())

class LocalMediaStore(private val doc: DocStore<LocalMediaDoc>) {
    val state get() = doc.state
    val value get() = doc.value

    fun add(item: LocalMedia) = doc.update { d -> d.copy(items = d.items.filterNot { it.id == item.id } + item) }
    fun remove(id: String) = doc.update { d -> d.copy(items = d.items.filterNot { it.id == id }) }
    fun rename(id: String, name: String) = doc.update { d -> d.copy(items = d.items.map { if (it.id == id) it.copy(name = name.trim().ifEmpty { it.name }) else it }) }
    fun link(id: String, animeId: Int?, episode: Int?) = doc.update { d ->
        d.copy(items = d.items.map { if (it.id == id) it.copy(animeId = animeId, episode = episode) else it })
    }

    /** The file linked to this episode, if the user attached one. */
    fun forEpisode(animeId: Int, episode: Int): LocalMedia? = value.items.firstOrNull { it.animeId == animeId && it.episode == episode }
}

// ---- History ---------------------------------------------------------------

@Serializable
data class HistoryDoc(
    val searches: List<String> = emptyList(),
    /** Recently opened shows, newest first. */
    val viewed: List<ViewedAnime> = emptyList(),
)

@Serializable
data class ViewedAnime(val animeId: Int, val title: String, val coverUrl: String? = null, val coverColor: String? = null)

class HistoryStore(private val doc: DocStore<HistoryDoc>) {
    val state get() = doc.state
    val value get() = doc.value

    fun replace(newDoc: HistoryDoc) = doc.update { newDoc }

    fun addSearch(query: String) = doc.update { d ->
        val q = query.trim()
        if (q.length < 2) d else d.copy(searches = (listOf(q) + d.searches.filterNot { it.equals(q, true) }).take(8))
    }

    fun removeSearch(query: String) = doc.update { d -> d.copy(searches = d.searches.filterNot { it.equals(query, true) }) }

    fun clearSearches() = doc.update { it.copy(searches = emptyList()) }

    fun viewed(anime: Anime) = doc.update { d ->
        val v = ViewedAnime(anime.id, anime.title, anime.coverUrl, anime.coverColor)
        d.copy(viewed = (listOf(v) + d.viewed.filterNot { it.animeId == anime.id }).take(20))
    }

    fun clearViewed() = doc.update { it.copy(viewed = emptyList()) }
}

// ---- Per-title player choices ----------------------------------------------

/** What the user chose while watching one show, remembered for that show (speed, subtitles, audio, sub or dub). */
@Serializable
data class TitlePrefs(
    val speed: Float? = null,
    val subtitleLanguage: String? = null,
    val subtitlesOn: Boolean? = null,
    val audioLanguage: String? = null,
    val mode: app.thraize.yume.domain.AudioMode? = null,
    val subtitleDelayMs: Long? = null,
)

@Serializable
data class TitlePrefsDoc(val items: Map<Int, TitlePrefs> = emptyMap())

class TitlePrefsStore(private val doc: DocStore<TitlePrefsDoc>) {
    val state get() = doc.state
    fun replace(newDoc: TitlePrefsDoc) = doc.update { newDoc }

    fun get(animeId: Int?): TitlePrefs = animeId?.let { doc.value.items[it] } ?: TitlePrefs()
    fun update(animeId: Int?, change: (TitlePrefs) -> TitlePrefs) {
        if (animeId == null) return
        doc.update { d -> d.copy(items = d.items + (animeId to change(d.items[animeId] ?: TitlePrefs()))) }
    }
}


// ---- Watch-later queue -----------------------------------------------------

/** A show waiting in the queue: enough to draw its row with no network. */
@Serializable
data class QueuedShow(val animeId: Int, val title: String, val coverUrl: String? = null, val coverColor: String? = null, val episodes: Int? = null)

@Serializable
data class QueueDoc(val items: List<QueuedShow> = emptyList())

/** The shows to watch next, in the order the viewer put them. */
class QueueStore(private val doc: DocStore<QueueDoc>) {
    val state get() = doc.state
    val value get() = doc.value

    fun contains(animeId: Int) = value.items.any { it.animeId == animeId }

    fun add(anime: Anime) = doc.update { d ->
        if (d.items.any { it.animeId == anime.id }) d
        else d.copy(items = d.items + QueuedShow(anime.id, anime.title, anime.coverUrl, anime.coverColor, anime.episodes))
    }

    fun remove(animeId: Int) = doc.update { d -> d.copy(items = d.items.filterNot { it.animeId == animeId }) }

    /** Moves a show one place earlier (-1) or later (+1). */
    fun move(animeId: Int, by: Int) = doc.update { d ->
        val i = d.items.indexOfFirst { it.animeId == animeId }
        val j = i + by
        if (i < 0 || j !in d.items.indices) d
        else d.copy(items = d.items.toMutableList().also { val x = it.removeAt(i); it.add(j, x) })
    }

    /** The show after [animeId] in the queue, or the first when it is not in it. */
    fun after(animeId: Int?): QueuedShow? {
        val items = value.items
        val i = items.indexOfFirst { it.animeId == animeId }
        return items.getOrNull(i + 1)
    }

    fun replace(newDoc: QueueDoc) = doc.update { newDoc }
}
