package app.thraize.yume.core.storage

import app.thraize.yume.core.network.YumeJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import okio.FileSystem
import okio.Path

/** Platform-provided roots. `data` survives; `cache` may be wiped by the OS. */
class AppDirs(val data: Path, val cache: Path) {
    /** Videos the user brought in from the device, copied here so they keep playing if the original moves. */
    val media: Path = data / "media"
    val images: Path = cache / "images"
}

/** Process-wide scope for background work (persistence, downloads). */
class AppScope(val scope: CoroutineScope)

/**
 * A single JSON document on disk. Reads once at startup (small files), writes atomically
 * (temp file + move) so a crash mid-write can never leave a corrupt file behind.
 */
class JsonStore<T>(
    private val fs: FileSystem,
    private val path: Path,
    private val serializer: KSerializer<T>,
    private val default: T,
) {
    private val mutex = Mutex()

    fun readOrDefault(): T = try {
        if (fs.exists(path)) YumeJson.decodeFromString(serializer, fs.read(path) { readUtf8() }) else default
    } catch (e: Exception) {
        default // unreadable / schema drift: start fresh rather than crash on launch
    }

    suspend fun write(value: T) {
        val text = YumeJson.encodeToString(serializer, value)
        mutex.withLock {
            withContext(Dispatchers.IO) {
                path.parent?.let { fs.createDirectories(it) }
                val tmp = path.parent!! / "${path.name}.tmp"
                fs.write(tmp) { writeUtf8(text) }
                fs.atomicMove(tmp, path)
            }
        }
    }
}
