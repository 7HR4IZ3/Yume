package app.thraize.yume.data

import app.thraize.yume.core.storage.JsonStore
import app.thraize.yume.domain.Anime
import app.thraize.yume.domain.AnimeFormat
import app.thraize.yume.domain.PlayRequest
import app.thraize.yume.domain.MediaSpec
import app.thraize.yume.domain.progressKeyOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun progress(key: String, anime: Int?, ep: Int?, pos: Long, dur: Long, at: Long, title: String = "T") =
    WatchProgress(key = key, animeId = anime, episode = ep, positionMs = pos, durationMs = dur, updatedAt = at, title = title)

private val blueLock = Anime(id = 137822, title = "BLUE LOCK", coverUrl = "https://x/c.jpg", episodes = 24, format = AnimeFormat.Tv)

class ProgressTest {
    @Test
    fun anEpisodeCountsAsWatchedPastNinetyPercent() {
        assertFalse(progress("a", 1, 1, 899, 1000, 0).watched)
        assertTrue(progress("a", 1, 1, 900, 1000, 0).watched)
        assertFalse(progress("a", 1, 1, 0, 0, 0).watched, "unknown duration is never watched")
    }

    @Test
    fun resumeSkipsTheFirstSecondsAndFinishedEpisodes() {
        assertEquals(0L, progress("a", 1, 1, 5_000, 1_400_000, 0).resumeAt(), "barely started: start over")
        assertEquals(600_000L, progress("a", 1, 1, 600_000, 1_400_000, 0).resumeAt())
        assertEquals(0L, progress("a", 1, 1, 1_390_000, 1_400_000, 0).resumeAt(), "finished: start over")
    }

    @Test
    fun progressKeysIdentifyAnEpisodeOrAFile() {
        assertEquals("a137822:e3", progressKeyOf(137822, 3, null))
        assertEquals("fabc", progressKeyOf(null, null, "abc"))
        assertNull(progressKeyOf(137822, null, null))
        assertEquals("a1:e2", PlayRequest(MediaSpec("https://x"), "t", animeId = 1, episode = 2).progressKey)
    }

    @Test
    fun continueWatchingShowsEachShowOnceAtItsLatestUnfinishedEpisode() {
        val all = listOf(
            progress("a1:e1", 1, 1, 600_000, 1_400_000, at = 10),
            progress("a1:e2", 1, 2, 300_000, 1_400_000, at = 30), // newer episode of the same show
            progress("a2:e1", 2, 1, 1_390_000, 1_400_000, at = 40), // finished: drops out
            progress("a3:e1", 3, 1, 5_000, 1_400_000, at = 50), // barely started: drops out
            progress("fx", null, null, 900_000, 1_400_000, at = 20), // a file on its own
        ).associateBy { it.key }

        val row = ProgressStore.continueWatching(all)
        assertEquals(listOf("a1:e2", "fx"), row.map { it.key })
    }
}

class LibraryTest {
    private fun TestScope.library(fs: FakeFileSystem = FakeFileSystem()): Pair<LibraryStore, FakeFileSystem> {
        val store = JsonStore(fs, "/data/library.json".toPath(), LibraryDoc.serializer(), LibraryDoc())
        return LibraryStore(DocStore(store, backgroundScope)) { 1234L } to fs
    }

    @Test
    fun addingKeepsASnapshotAndNeverDuplicates() = runTest {
        val (lib, _) = library()
        lib.add(blueLock, Shelf.Watching)
        lib.add(blueLock, Shelf.Completed) // a second add must not move or duplicate it
        val e = lib.value.entries.single()
        assertEquals(Shelf.Watching, e.shelf)
        assertEquals("BLUE LOCK", e.title)
        assertEquals(24, e.episodes)
        assertEquals(1234L, e.addedAt)
        assertTrue(lib.contains(137822))
    }

    @Test
    fun shelvesAndListsChange() = runTest {
        val (lib, _) = library()
        lib.add(blueLock)
        lib.setShelf(137822, Shelf.Completed)
        lib.createList("Sports")
        lib.createList("Sports") // duplicate ignored
        lib.createList("  ") // blank ignored
        lib.toggleList(137822, "Sports")
        assertEquals(Shelf.Completed, lib.entry(137822)!!.shelf)
        assertEquals(listOf("Sports"), lib.value.lists)
        assertEquals(setOf("Sports"), lib.entry(137822)!!.lists)

        lib.deleteList("Sports")
        assertTrue(lib.entry(137822)!!.lists.isEmpty(), "deleting a list takes it off every show")
        lib.remove(137822)
        assertFalse(lib.contains(137822))
    }

    @Test
    fun theDocumentSurvivesARestart() = runTest {
        val fs = FakeFileSystem()
        val path = "/data/library.json".toPath()
        val (lib, _) = library(fs)
        lib.add(blueLock, Shelf.Watching)
        // The write runs on the IO dispatcher; wait for it like a restart would.
        repeat(100) { if (!fs.exists(path)) withContext(Dispatchers.Default) { delay(20) } }
        assertTrue(fs.exists(path))

        val reopened = DocStore(JsonStore(fs, path, LibraryDoc.serializer(), LibraryDoc()), backgroundScope)
        assertEquals("BLUE LOCK", reopened.value.entries.single().title)
    }

    @Test
    fun aCorruptFileStartsFreshInsteadOfCrashing() = runTest {
        val fs = FakeFileSystem()
        val path = "/data/library.json".toPath()
        fs.createDirectories(path.parent!!)
        fs.write(path) { writeUtf8("{ not json") }
        val doc = DocStore(JsonStore(fs, path, LibraryDoc.serializer(), LibraryDoc()), backgroundScope)
        assertTrue(doc.value.entries.isEmpty())
    }
}

class HistoryTest {
    @Test
    fun searchesAreNewestFirstDeduplicatedAndCapped() = runTest {
        val h = HistoryStore(DocStore(JsonStore(FakeFileSystem(), "/d/h.json".toPath(), HistoryDoc.serializer(), HistoryDoc()), backgroundScope))
        (1..10).forEach { h.addSearch("query $it") }
        h.addSearch("Query 5") // same as an earlier one, ignoring case: moves to the front
        h.addSearch("a") // too short to keep
        assertEquals(8, h.value.searches.size)
        assertEquals("Query 5", h.value.searches.first())
        assertEquals(1, h.value.searches.count { it.equals("query 5", true) })
    }

    @Test
    fun recentlyViewedKeepsTheNewestTwentyOnce() = runTest {
        val h = HistoryStore(DocStore(JsonStore(FakeFileSystem(), "/d/h.json".toPath(), HistoryDoc.serializer(), HistoryDoc()), backgroundScope))
        (1..25).forEach { h.viewed(blueLock.copy(id = it, title = "T$it")) }
        h.viewed(blueLock.copy(id = 7, title = "T7"))
        assertEquals(20, h.value.viewed.size)
        assertEquals(7, h.value.viewed.first().animeId)
        assertEquals(1, h.value.viewed.count { it.animeId == 7 })
    }
}
