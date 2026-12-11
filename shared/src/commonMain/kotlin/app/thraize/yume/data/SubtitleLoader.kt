package app.thraize.yume.data

import app.thraize.yume.core.player.Cue
import app.thraize.yume.core.player.parseSubtitles
import app.thraize.yume.core.storage.pathOfFileUrl
import app.thraize.yume.domain.SubtitleTrack
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath

class SubtitleException(message: String) : Exception(message)

/** Loads a WebVTT track from the network or from a saved file, once per track. A track that cannot be read throws, and is not remembered. */
class SubtitleLoader(private val http: HttpClient, private val fs: FileSystem) {
    private val cache = TtlCache<String, List<Cue>>()

    suspend fun load(track: SubtitleTrack, headers: Map<String, String> = emptyMap()): List<Cue> = cache.getOrLoad(track.url) {
        val text = if (track.url.startsWith("file:")) {
            withContext(Dispatchers.IO) { fs.read(pathOfFileUrl(track.url).toPath()) { readUtf8() } }
        } else {
            val r = http.get(track.url) { headers.forEach { (k, v) -> header(k, v) } }
            if (r.status.value !in 200..299) throw SubtitleException("The server answered ${r.status.value}")
            r.bodyAsText()
        }
        parseSubtitles(text)
    }

    companion object {
        /** The track to show first: the user's language, else the one the source marks default, else English, else none. */
        fun choose(tracks: List<SubtitleTrack>, language: String): SubtitleTrack? =
            tracks.firstOrNull { it.language == language }
                ?: tracks.firstOrNull { it.default }
                ?: tracks.firstOrNull { it.language == "en" }
                ?: tracks.firstOrNull()
    }
}
