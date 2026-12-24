package app.thraize.yume.data

import app.thraize.yume.core.storage.JsonStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import okio.ForwardingFileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals

@Serializable
data class Counter(val n: Int = 0, val state: String = "start")

class DocStoreTest {
    @Test
    fun theLastChangeIsTheOneOnDiskEvenUnderConcurrentWrites() = runTest {
        withContext(Dispatchers.Default) {
            val scope = CoroutineScope(SupervisorJob())
            val fs = FakeFileSystem()
            val path = "/d/c.json".toPath()
            val doc = DocStore(JsonStore(fs, path, Counter.serializer(), Counter()), scope)
            // Many threads change it at once, then one final change: whatever the interleaving, that final one must land.
            (1..8).map { t -> launch { repeat(50) { doc.update { c -> c.copy(n = c.n + 1) } } } }.joinAll()
            doc.update { it.copy(state = "Done") }
            withTimeout(5_000) {
                while (true) {
                    val onDisk = runCatching { fs.read(path) { readUtf8() } }.getOrNull()
                    if (onDisk != null && "\"Done\"" in onDisk && "\"n\":400" in onDisk) break
                    delay(10)
                }
            }
            assertEquals(Counter(400, "Done"), doc.value)
            scope.cancel()
        }
    }

    @Test
    fun aBackToBackPairOfChangesLeavesTheSecondOnDisk() = runTest {
        // The shape of the bug on the phone: "subtitles saved" then "done", one right after the other.
        withContext(Dispatchers.Default) {
            val scope = CoroutineScope(SupervisorJob())
            repeat(200) { round ->
                val fs = FakeFileSystem()
                val path = "/d/c$round.json".toPath()
                val doc = DocStore(JsonStore(fs, path, Counter.serializer(), Counter()), scope)
                doc.update { it.copy(state = "Downloading") }
                doc.update { it.copy(state = "Done") }
                withTimeout(5_000) { while (runCatching { fs.read(path) { readUtf8() } }.getOrNull()?.contains("Done") != true) delay(2) }
            }
            scope.cancel()
        }
    }

    @Test
    fun aFailedWriteIsTriedAgainAndDoesNotEndSaving() = runTest {
        withContext(Dispatchers.Default) {
            val scope = CoroutineScope(SupervisorJob())
            val disk = FakeFileSystem()
            val path = "/d/c.json".toPath()
            val failures = MutableStateFlow(2)
            val flaky = object : ForwardingFileSystem(disk) {
                override fun atomicMove(source: Path, target: Path) {
                    if (failures.value > 0) { failures.value--; throw IOException("file is in use") }
                    super.atomicMove(source, target)
                }
            }
            val doc = DocStore(JsonStore(flaky, path, Counter.serializer(), Counter()), scope)
            doc.update { it.copy(state = "Done") }
            withTimeout(5_000) { while (runCatching { disk.read(path) { readUtf8() } }.getOrNull()?.contains("Done") != true) delay(5) }
            scope.cancel()
        }
    }
}
