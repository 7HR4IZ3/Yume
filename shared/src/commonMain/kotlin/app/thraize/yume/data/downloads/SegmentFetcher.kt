package app.thraize.yume.data.downloads

import okio.Path

/** One file to fetch: [url], saved whole to [target]. */
data class Fetch(val url: String, val target: Path)

/**
 * Fetches the many small files of a stream. The default (inside [DownloadManager]) uses the app's own HTTP client, which only
 * runs while the app does. A platform can supply one that hands the files to the system instead (iOS background sessions), so
 * an episode keeps coming in after the app is closed.
 */
interface SegmentFetcher {
    /**
     * Saves each of [jobs] to its target, calling [onSaved] (in the caller's coroutine) as each one lands. Jobs already in
     * flight from an earlier run are picked up rather than started again. Throws if a file still can't be fetched after a
     * few tries; cancelling stops what is still in flight.
     */
    suspend fun fetchAll(group: String, jobs: List<Fetch>, headers: Map<String, String>, onSaved: suspend (Fetch) -> Unit)
}
