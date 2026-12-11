package app.thraize.yume.data

import app.thraize.yume.core.network.YumeJson
import kotlinx.serialization.Serializable

/** Everything worth keeping if the app is reinstalled or moved to another phone. Downloads are not in it: they are the device's files. */
@Serializable
data class Backup(
    val app: String = "yume",
    val version: Int = 1,
    val exportedAt: Long = 0,
    val library: LibraryDoc = LibraryDoc(),
    val progress: ProgressDoc = ProgressDoc(),
    val settings: Settings = Settings(),
    val history: HistoryDoc = HistoryDoc(),
    val titlePrefs: TitlePrefsDoc = TitlePrefsDoc(),
    val queue: QueueDoc = QueueDoc(),
)

class BackupException(message: String) : Exception(message)

class BackupManager(
    private val library: LibraryStore,
    private val progress: ProgressStore,
    private val settings: SettingsStore,
    private val history: HistoryStore,
    private val titlePrefs: TitlePrefsStore,
    private val queue: QueueStore,
    private val now: () -> Long,
) {
    fun export(): String = YumeJson.encodeToString(
        Backup.serializer(),
        Backup(exportedAt = now(), library = library.value, progress = progress.value, settings = settings.value, history = history.value, titlePrefs = titlePrefs.state.value, queue = queue.value),
    )

    /** Adds what a backup holds to what is here; see [merge] for how conflicts are settled. Returns how many shows came in. */
    fun restore(json: String): Int {
        val backup = try {
            YumeJson.decodeFromString(Backup.serializer(), json)
        } catch (e: Exception) {
            throw BackupException("That is not a Yume backup.")
        }
        if (backup.app != "yume") throw BackupException("That is not a Yume backup.")
        if (backup.version > 1) throw BackupException("That backup is from a newer version of the app.")
        val before = library.value.entries.size
        library.replace(merge(library.value, backup.library))
        progress.replace(merge(progress.value, backup.progress))
        history.replace(merge(history.value, backup.history))
        titlePrefs.replace(titlePrefs.state.value.copy(items = titlePrefs.state.value.items + backup.titlePrefs.items))
        queue.replace(QueueDoc(queue.value.items + backup.queue.items.filter { b -> queue.value.items.none { it.animeId == b.animeId } }))
        settings.update { backup.settings }
        return library.value.entries.size - before
    }

    companion object {
        /** Keeps every show on both sides (the one already here wins), and unions the lists. */
        fun merge(mine: LibraryDoc, theirs: LibraryDoc): LibraryDoc {
            val have = mine.entries.mapTo(HashSet()) { it.animeId }
            return LibraryDoc(
                entries = mine.entries + theirs.entries.filter { it.animeId !in have },
                lists = (mine.lists + theirs.lists).distinct(),
            )
        }

        /** For each episode the more recently watched record wins. */
        fun merge(mine: ProgressDoc, theirs: ProgressDoc): ProgressDoc {
            val out = mine.items.toMutableMap()
            for ((k, v) in theirs.items) if (out[k]?.let { it.updatedAt >= v.updatedAt } != true) out[k] = v
            return ProgressDoc(out)
        }

        fun merge(mine: HistoryDoc, theirs: HistoryDoc): HistoryDoc = HistoryDoc(
            searches = (mine.searches + theirs.searches).distinctBy { it.lowercase() }.take(8),
            viewed = (mine.viewed + theirs.viewed).distinctBy { it.animeId }.take(20),
        )
    }
}
