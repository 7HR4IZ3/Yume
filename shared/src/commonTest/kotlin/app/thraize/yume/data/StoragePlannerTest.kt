package app.thraize.yume.data

import app.thraize.yume.data.downloads.DownloadItem
import app.thraize.yume.data.downloads.DownloadState
import app.thraize.yume.data.downloads.StoragePlanner
import kotlin.test.Test
import kotlin.test.assertEquals

class StoragePlannerTest {
    private fun item(ep: Int, bytes: Long, at: Long, state: DownloadState = DownloadState.Done) =
        DownloadItem(id = "a1-e$ep", animeId = 1, episode = ep, title = "Show", url = "u", state = state, bytes = bytes, createdAt = at)

    private val items = listOf(item(1, 400, 1), item(2, 400, 2), item(3, 400, 3))

    @Test fun nothingWhenUnderTheLimit() {
        assertEquals(emptyList(), StoragePlanner.evict(items, { true }, 2_000))
        assertEquals(emptyList(), StoragePlanner.evict(items, { true }, 0))
    }

    @Test fun dropsOldestWatchedFirstUntilItFits() {
        val out = StoragePlanner.evict(items, { true }, 800)
        assertEquals(listOf("a1-e1"), out.map { it.id })
        assertEquals(listOf("a1-e1", "a1-e2"), StoragePlanner.evict(items, { true }, 500).map { it.id })
    }

    @Test fun neverTouchesUnwatchedEpisodes() {
        val out = StoragePlanner.evict(items, { it.episode == 2 }, 100)
        assertEquals(listOf("a1-e2"), out.map { it.id })
    }
}
