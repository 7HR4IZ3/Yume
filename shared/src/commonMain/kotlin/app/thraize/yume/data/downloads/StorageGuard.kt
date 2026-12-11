package app.thraize.yume.data.downloads

import app.thraize.yume.data.ProgressStore
import app.thraize.yume.data.SettingsStore

/** Which saved episodes to drop to get back under a size limit. Pure, so it is tested. */
object StoragePlanner {
    /**
     * The watched episodes to delete, oldest first, until what is left fits in [capBytes]. Episodes not yet watched are never
     * touched, so the result can leave the total over the limit; that is the viewer's call to make.
     */
    fun evict(items: List<DownloadItem>, isWatched: (DownloadItem) -> Boolean, capBytes: Long): List<DownloadItem> {
        if (capBytes <= 0) return emptyList()
        var total = items.sumOf { it.bytes }
        if (total <= capBytes) return emptyList()
        val out = ArrayList<DownloadItem>()
        for (item in items.filter { it.state == DownloadState.Done && isWatched(it) }.sortedBy { it.createdAt }) {
            if (total <= capBytes) break
            out += item
            total -= item.bytes
        }
        return out
    }
}

/** Keeps the saved episodes inside the size limit the viewer set, and clears the watched ones on request. */
class StorageGuard(
    private val downloads: DownloadManager,
    private val progress: ProgressStore,
    private val settings: SettingsStore,
) {
    private fun watched(item: DownloadItem) = progress.get(item.animeId, item.episode, null)?.watched == true

    /** Deletes watched episodes, oldest first, while the saved total is over the limit. Returns how many it removed. */
    fun enforce(): Int {
        val cap = settings.value.storageCapGb * 1_000_000_000L
        val doomed = StoragePlanner.evict(downloads.items, ::watched, cap)
        doomed.forEach { downloads.delete(it.id) }
        return doomed.size
    }

    /** The saved episodes that have been watched, and the space they take. */
    fun watchedItems(): List<DownloadItem> = downloads.items.filter { it.state == DownloadState.Done && watched(it) }

    fun deleteWatched(): Int = watchedItems().also { list -> list.forEach { downloads.delete(it.id) } }.size
}
