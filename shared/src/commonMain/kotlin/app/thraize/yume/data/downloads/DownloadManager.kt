package app.thraize.yume.data.downloads

import app.thraize.yume.core.crypto.aes128CbcDecrypt
import app.thraize.yume.core.storage.AppDirs
import app.thraize.yume.core.storage.FileUrls
import app.thraize.yume.core.storage.MediaUrlProvider
import app.thraize.yume.core.storage.fileUrl
import app.thraize.yume.data.DocStore
import app.thraize.yume.data.hls.HlsException
import app.thraize.yume.data.hls.HlsSegment
import app.thraize.yume.data.hls.MediaPlaylist
import app.thraize.yume.data.hls.ParsedPlaylist
import app.thraize.yume.data.hls.AudioRendition
import app.thraize.yume.data.hls.HlsVariant
import app.thraize.yume.data.hls.localMaster
import app.thraize.yume.data.hls.localPlaylist
import app.thraize.yume.data.hls.pickAudio
import app.thraize.yume.data.hls.parsePlaylist
import app.thraize.yume.domain.AudioMode
import app.thraize.yume.domain.MediaSpec
import app.thraize.yume.domain.PlayRequest
import app.thraize.yume.domain.SubtitleTrack
import app.thraize.yume.data.hls.pickVariant
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import okio.FileSystem
import okio.Path
import okio.buffer

/**
 * Saves episodes to the device, one at a time, in the background of the app process.
 *
 * A stream is saved as its decrypted segments plus a local playlist (`index.m3u8`) that any HLS player opens as it is,
 * so there is no remuxing and playing offline is the same code path as streaming. A plain file is saved with HTTP range
 * requests so it can resume. Segments already on disk are never fetched again, so a download that was paused, failed or
 * interrupted by the app closing continues from where it stopped.
 */
class DownloadManager(
    private val doc: DocStore<DownloadsDoc>,
    private val http: HttpClient,
    private val fs: FileSystem,
    private val dirs: AppDirs,
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val decrypt: (key: ByteArray, iv: ByteArray, data: ByteArray) -> ByteArray = ::aes128CbcDecrypt,
    private val segmentParallelism: Int = 3,
    private val retries: Int = 2,
    /** How a saved file is opened by the player: a loopback URL on iOS, a plain file URL where that works. */
    private val mediaUrl: MediaUrlProvider = FileUrls,
    /** True when downloads must wait for Wi-Fi, and when the connection is not Wi-Fi. Both default to "never wait". */
    private val wifiOnly: () -> Boolean = { false },
    private val isMetered: () -> Boolean = { false },
    /** Fetches a stream's segments; null uses [http] from inside the app. */
    private val fetcher: SegmentFetcher? = null,
) {
    private val _waitingForWifi = MutableStateFlow(false)

    /** True while a queued item is held back because the setting asks for Wi-Fi and the device is on mobile data. */
    val waitingForWifi: StateFlow<Boolean> = _waitingForWifi

    val state: StateFlow<DownloadsDoc> get() = doc.state
    val items: List<DownloadItem> get() = doc.value.items

    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())

    /** Live 0..1 progress of the item being saved, finer than what is written to disk. */
    val progress: StateFlow<Map<String, Float>> = _progress

    /** Wakes the one worker. A signal sent while it is finishing is kept, so an item queued at that moment is not left waiting. */
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var current: Pair<String, Job>? = null
    private val stateLock = Mutex()

    init {
        // What is on disk is the truth. An item whose files are all there is done, whatever state was last written (a write
        // can be lost when the app is closed at the wrong moment); anything else that was mid-download starts again
        // where it left off, without needing the network for what it already has.
        doc.update { d ->
            d.copy(items = d.items.map { item ->
                when {
                    item.state != DownloadState.Done && isComplete(item) -> item.copy(state = DownloadState.Done, error = null)
                    item.state == DownloadState.Downloading -> item.copy(state = DownloadState.Queued)
                    else -> item
                }
            })
        }
        scope.launch { for (signal in wake) runQueue() }
        kick()
    }

    /** Whether every file of [item] is on disk: its playable file and each segment or playlist it names. */
    private fun isComplete(item: DownloadItem): Boolean = try {
        val name = item.playable
        val dir = folderOf(item)
        when {
            name == null || !fs.exists(dir / name) -> false
            item.kind == DownloadKind.Mp4 -> (fs.metadata(dir / name).size ?: 0L) > 0 && !fs.exists(dir / "video.mp4.part")
            else -> referencedFiles(dir, name).all { fs.exists(dir / it) }
        }
    } catch (e: Exception) {
        false
    }

    private fun referencedFiles(dir: Path, playlist: String): List<String> {
        val out = mutableListOf<String>()
        for (raw in fs.read(dir / playlist) { readUtf8() }.lineSequence()) {
            val line = raw.trim()
            val ref = when {
                line.startsWith("#EXT-X-MEDIA:") -> Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.get(1)
                line.isNotEmpty() && !line.startsWith("#") -> line
                else -> null
            } ?: continue
            if (ref.endsWith(".m3u8")) out += referencedFiles(dir, ref) else out += ref
        }
        return out
    }

    fun item(id: String): DownloadItem? = items.firstOrNull { it.id == id }
    fun forEpisode(animeId: Int, episode: Int): List<DownloadItem> = items.filter { it.animeId == animeId && it.episode == episode }
    fun doneFor(animeId: Int, episode: Int): DownloadItem? = forEpisode(animeId, episode).firstOrNull { it.state == DownloadState.Done }
    fun totalBytes(): Long = items.sumOf { it.bytes }

    fun folderOf(item: DownloadItem): Path = dirs.media / item.folder

    /** The URL the player opens for a finished item, or null while it is not done. */
    suspend fun playUrl(item: DownloadItem): String? =
        item.playable?.takeIf { item.state == DownloadState.Done }?.let { mediaUrl.urlFor(folderOf(item) / it) }

    /** What the player should open for a finished item, or null when it is not done. */
    suspend fun playRequest(item: DownloadItem): PlayRequest? {
        val url = playUrl(item) ?: return null
        return PlayRequest(
            media = MediaSpec(url),
            title = item.title,
            subtitle = "Episode ${item.episode}" + (item.episodeTitle?.let { " · $it" } ?: ""),
            animeId = item.animeId,
            episode = item.episode,
            subtitles = item.savedSubtitles.map { SubtitleTrack(it.language, it.label, subtitleUrl(item, it), it.default) },
            skipTimes = item.skipTimes,
            mode = item.mode,
        )
    }

    /** Subtitles are read by the app itself, so they stay plain files. */
    fun subtitleUrl(item: DownloadItem, s: SavedSubtitle): String = fileUrl(folderOf(item) / s.fileName)

    fun enqueue(req: DownloadRequest): DownloadItem {
        val id = downloadIdOf(req.anime.id, req.episode, req.mode)
        item(id)?.let { existing ->
            if (existing.state == DownloadState.Failed || existing.state == DownloadState.Paused) retry(id)
            return item(id) ?: existing
        }
        val s = req.stream
        val created = DownloadItem(
            id = id,
            animeId = req.anime.id,
            episode = req.episode,
            title = req.anime.title,
            episodeTitle = req.episodeTitle,
            coverUrl = req.anime.coverUrl,
            coverColor = req.anime.coverColor,
            mode = req.mode,
            url = s.url,
            headers = s.headers,
            kind = if (s.hls) DownloadKind.Hls else DownloadKind.Mp4,
            maxHeight = req.maxHeight,
            audioLanguage = req.audioLanguage,
            subtitles = s.subtitles.filter { it.language in req.keepLanguages },
            skipTimes = s.skipTimes,
            createdAt = now(),
        )
        doc.update { it.copy(items = it.items + created) }
        kick()
        return created
    }

    fun pause(id: String) {
        update(id) { if (it.state == DownloadState.Queued || it.state == DownloadState.Downloading) it.copy(state = DownloadState.Paused) else it }
        if (current?.first == id) current?.second?.cancel()
    }

    fun resume(id: String) = retry(id)

    fun retry(id: String) {
        update(id) { if (it.state != DownloadState.Done) it.copy(state = DownloadState.Queued, error = null) else it }
        kick()
    }

    fun pauseAll() = items.filter { it.state == DownloadState.Queued || it.state == DownloadState.Downloading }.forEach { pause(it.id) }

    /** Removes the item and every file saved for it. */
    fun delete(id: String) {
        if (current?.first == id) current?.second?.cancel()
        doc.update { d -> d.copy(items = d.items.filterNot { it.id == id }) }
        _progress.update { it - id }
        item(id)?.let { runCatching { fs.deleteRecursively(folderOf(it)) } }
        runCatching { fs.deleteRecursively(dirs.media / "dl" / id) }
    }

    fun deleteAll() = items.map { it.id }.forEach(::delete)

    private fun update(id: String, f: (DownloadItem) -> DownloadItem) =
        doc.update { d -> d.copy(items = d.items.map { if (it.id == id) f(it) else it }) }

    private fun kick() {
        wake.trySend(Unit)
    }

    private suspend fun runQueue() {
        while (true) {
            val next = items.firstOrNull { it.state == DownloadState.Queued } ?: break
            if (wifiOnly() && isMetered()) {
                _waitingForWifi.value = true
                delay(4_000) // look again shortly: the connection may have changed
                continue
            }
            _waitingForWifi.value = false
            runItem(next.id)
        }
        _waitingForWifi.value = false
    }

    private suspend fun runItem(id: String) {
        update(id) { it.copy(state = DownloadState.Downloading, error = null) }
        try {
            coroutineScope {
                val job = async { download(id) }
                current = id to job
                try {
                    job.await()
                } finally {
                    current = null
                }
            }
            update(id) { if (it.state == DownloadState.Downloading) it.copy(state = DownloadState.Done) else it }
        } catch (e: CancellationException) {
            // The item was paused or deleted: leave its state as that call set it. If the worker itself is being cancelled, stop.
            if (!currentCoroutineContext().isActive) throw e
        } catch (e: Exception) {
            update(id) { it.copy(state = DownloadState.Failed, error = e.message ?: "Download failed") }
        }
        _progress.update { it - id }
    }

    // ---- the work ----

    private suspend fun download(id: String) {
        val item = item(id) ?: return
        val dir = folderOf(item)
        fs.createDirectories(dir)
        when (item.kind) {
            DownloadKind.Hls -> downloadHls(item, dir)
            DownloadKind.Mp4 -> downloadFile(item, dir)
        }
        downloadSubtitles(item, dir)
    }

    private suspend fun get(url: String, headers: Map<String, String>): HttpResponse {
        var last: Exception? = null
        repeat(retries + 1) { attempt ->
            try {
                val r = http.get(url) { headers.forEach { (k, v) -> header(k, v) } }
                if (r.status.value in 200..299) return r
                if (r.status.value in 400..499) throw HlsException("HTTP ${r.status.value} for ${url.substringBefore('?').takeLast(48)}")
                last = HlsException("HTTP ${r.status.value}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: HlsException) {
                throw e
            } catch (e: Exception) {
                last = e
            }
            delay(400L * (attempt + 1))
        }
        throw last ?: HlsException("Download failed")
    }

    private suspend fun downloadHls(item: DownloadItem, dir: Path) {
        var url = item.url
        var parsed = parsePlaylist(get(url, item.headers).bodyAsText(), url)
        var variant: HlsVariant? = null
        var audioTrack: AudioRendition? = null
        if (parsed is ParsedPlaylist.Master) {
            val master = parsed
            variant = pickVariant(master.variants, item.maxHeight)
            audioTrack = pickAudio(master.audio, variant, dub = item.mode == AudioMode.Dub, language = item.audioLanguage)
            url = variant.url
            parsed = parsePlaylist(get(url, item.headers).bodyAsText(), url)
        }
        val video: MediaPlaylist = (parsed as ParsedPlaylist.Media).playlist
        // Some streams keep their audio in a playlist of its own. A saved copy needs it, or it plays silent (and AVPlayer
        // stalls on a video-only playlist), so the chosen audio track is saved with the picture.
        val audio: MediaPlaylist? = audioTrack?.let { (parsePlaylist(get(it.url, item.headers).bodyAsText(), it.url) as ParsedPlaylist.Media).playlist }

        val videoNames = video.segments.indices.map { "seg-${(it + 1).toString().padStart(5, '0')}.ts" }
        val audioNames = audio?.segments?.indices?.map { "aud-${(it + 1).toString().padStart(5, '0')}.ts" }.orEmpty()
        val jobs = video.segments.mapIndexed { i, s -> s to videoNames[i] } + (audio?.segments?.mapIndexed { i, s -> s to audioNames[i] }.orEmpty())
        update(item.id) { it.copy(totalUnits = jobs.size) }

        val keys = HashMap<String, ByteArray>()
        for (uri in jobs.mapNotNull { it.first.key?.uri }.distinct()) {
            val k = get(uri, item.headers).bodyAsBytes()
            if (k.size != 16) throw HlsException("Encryption key is ${k.size} bytes, expected 16")
            keys[uri] = k
        }

        // Each segment arrives first as `<name>.raw` (exactly what the server sent), then is decrypted, or simply renamed, into
        // place. A raw file left by an earlier run (the system finished it while the app was away) is finished, not fetched again.
        fun rawOf(name: String) = dir / "$name.raw"
        fun finish(seg: HlsSegment, name: String): Long {
            val target = dir / name
            val raw = rawOf(name)
            val key = seg.key
            return if (key != null && seg.iv != null) {
                val data = decrypt(keys.getValue(key.uri), seg.iv, fs.read(raw) { readByteArray() })
                val tmp = dir / "$name.part"
                fs.write(tmp) { write(data) }
                fs.atomicMove(tmp, target)
                fs.delete(raw)
                data.size.toLong()
            } else {
                fs.atomicMove(raw, target)
                fs.metadata(target).size ?: 0L
            }
        }
        fun sizeOf(p: Path) = fs.metadataOrNull(p)?.size ?: 0L

        for ((seg, name) in jobs) if (!fs.exists(dir / name) && fs.exists(rawOf(name))) runCatching { finish(seg, name) }.onFailure { fs.delete(rawOf(name)) }
        val missing = jobs.filter { !fs.exists(dir / it.second) }
        var done = jobs.size - missing.size
        var bytes = jobs.filter { fs.exists(dir / it.second) }.sumOf { sizeOf(dir / it.second) }
        val counter = Mutex()
        _progress.update { it + (item.id to done.toFloat() / jobs.size) }
        update(item.id) { it.copy(doneUnits = done, bytes = bytes) }

        suspend fun saved(seg: HlsSegment, name: String) {
            val written = finish(seg, name)
            counter.withLock {
                done++
                bytes += written
                _progress.update { it + (item.id to done.toFloat() / jobs.size) }
                if (done % 8 == 0 || done == jobs.size) update(item.id) { it.copy(doneUnits = done, bytes = bytes) }
            }
        }

        val f = fetcher
        if (f != null) {
            val byTarget = missing.associateBy { rawOf(it.second) }
            f.fetchAll(item.id, missing.map { (seg, name) -> Fetch(seg.url, rawOf(name)) }, item.headers) { job ->
                byTarget[job.target]?.let { (seg, name) -> saved(seg, name) }
            }
        } else {
            val permits = Semaphore(segmentParallelism)
            coroutineScope {
                missing.map { (seg, name) ->
                    async {
                        permits.withPermit {
                            val data = get(seg.url, item.headers).bodyAsBytes()
                            val tmp = dir / "$name.raw.part"
                            fs.write(tmp) { write(data) }
                            fs.atomicMove(tmp, rawOf(name))
                            saved(seg, name)
                        }
                    }
                }.awaitAll()
            }
        }

        if (audio != null && audioTrack != null && variant != null) {
            fs.write(dir / "video.m3u8") { writeUtf8(localPlaylist(video, videoNames)) }
            fs.write(dir / "audio.m3u8") { writeUtf8(localPlaylist(audio, audioNames)) }
            fs.write(dir / "index.m3u8") { writeUtf8(localMaster(audioTrack, variant, "video.m3u8", "audio.m3u8")) }
        } else {
            fs.write(dir / "index.m3u8") { writeUtf8(localPlaylist(video, videoNames)) }
        }
        update(item.id) { it.copy(doneUnits = jobs.size, bytes = bytes, playable = "index.m3u8") }
    }

    private suspend fun downloadFile(item: DownloadItem, dir: Path) {
        val part = dir / "video.mp4.part"
        val target = dir / "video.mp4"
        var offset = if (fs.exists(part)) fs.metadata(part).size ?: 0L else 0L
        http.prepareGet(item.url) {
            item.headers.forEach { (k, v) -> header(k, v) }
            if (offset > 0) header(HttpHeaders.Range, "bytes=$offset-")
        }.execute { response ->
            val status = response.status
            if (status.value !in 200..299) throw HlsException("HTTP ${status.value}")
            val resumed = status == HttpStatusCode.PartialContent
            if (!resumed) offset = 0 // the server ignored the range: start the file over
            val length = response.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: 0L
            val total = if (length > 0) offset + length else 0L
            update(item.id) { it.copy(totalBytes = total, bytes = offset) }

            val channel = response.bodyAsChannel()
            val sink = if (resumed) fs.appendingSink(part) else fs.sink(part)
            val buffered = sink.buffer()
            val chunk = ByteArray(64 * 1024)
            var written = offset
            var lastReport = 0L
            try {
                while (true) {
                    val n = channel.readAvailable(chunk, 0, chunk.size)
                    if (n < 0) break
                    if (n == 0) continue
                    buffered.write(chunk, 0, n)
                    written += n
                    if (total > 0) _progress.update { it + (item.id to written.toFloat() / total) }
                    if (written - lastReport > 1_000_000) {
                        lastReport = written
                        update(item.id) { it.copy(bytes = written) }
                    }
                }
            } finally {
                buffered.close()
            }
            update(item.id) { it.copy(bytes = written, totalBytes = if (total > 0) total else written) }
        }
        fs.atomicMove(part, target)
        update(item.id) { it.copy(playable = "video.mp4") }
    }

    /** Subtitles are small and optional: one that fails to download must not fail the episode. */
    private suspend fun downloadSubtitles(item: DownloadItem, dir: Path) {
        val saved = mutableListOf<SavedSubtitle>()
        for ((i, s) in item.subtitles.withIndex()) {
            // Two tracks can share a language (English from two services), so the file name carries the position too.
            val name = "sub-$i-${s.language}.vtt"
            try {
                val target = dir / name
                if (!fs.exists(target)) {
                    val text = get(s.url, item.headers).bodyAsText()
                    fs.write(target) { writeUtf8(text) }
                }
                saved += SavedSubtitle(s.language, s.label, name, s.default)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // skipped
            }
        }
        update(item.id) { it.copy(savedSubtitles = saved) }
    }
}
