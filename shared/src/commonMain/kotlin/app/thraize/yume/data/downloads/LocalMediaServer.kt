package app.thraize.yume.data.downloads

import app.thraize.yume.core.storage.MediaUrlProvider
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.header
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

/**
 * Serves the saved episodes over `http://127.0.0.1`, only to this device. AVPlayer opens HLS from a URL it can fetch, but
 * not from a `file://` playlist (checked: the item never leaves "unknown"), and a saved episode is a folder of segments
 * plus playlists. Over loopback HTTP the identical files play normally. It honours byte ranges, serves nothing outside
 * [root], and listens on a port the system picks.
 */
class LocalMediaServer(private val fs: FileSystem, private val root: Path) : MediaUrlProvider {
    private val lock = Mutex()
    private var server: EmbeddedServer<*, *>? = null
    private var port = 0

    override suspend fun urlFor(file: Path): String {
        val relative = file.relativeTo(root).toString().split('/').joinToString("/") { encode(it) }
        return "${baseUrl()}/$relative"
    }

    suspend fun baseUrl(): String = lock.withLock {
        if (server == null) {
            val s = embeddedServer(CIO, port = 0, host = "127.0.0.1") {
                routing {
                    get("{path...}") {
                        val parts = call.parameters.getAll("path").orEmpty()
                        if (parts.isEmpty() || parts.any { it == ".." || it == "." || it.isEmpty() || '/' in it || '\\' in it }) {
                            return@get call.respond(HttpStatusCode.NotFound)
                        }
                        val file = parts.fold(root) { p, seg -> p / seg }
                        val size = withContext(Dispatchers.IO) { fs.metadataOrNull(file)?.takeIf { it.isRegularFile }?.size }
                            ?: return@get call.respond(HttpStatusCode.NotFound)
                        val type = contentTypeOf(file.name)
                        call.response.header(HttpHeaders.AcceptRanges, "bytes")
                        val range = parseRange(call.request.headers[HttpHeaders.Range], size)
                        if (range == null) {
                            val bytes = withContext(Dispatchers.IO) { fs.read(file) { readByteArray() } }
                            call.respondBytes(bytes, type)
                        } else {
                            val (from, to) = range
                            val bytes = withContext(Dispatchers.IO) {
                                val handle = fs.openReadOnly(file)
                                try {
                                    val out = okio.Buffer()
                                    val src = handle.source(from)
                                    try { src.read(out, to - from + 1) } finally { src.close() }
                                    out.readByteArray()
                                } finally {
                                    handle.close()
                                }
                            }
                            call.response.header(HttpHeaders.ContentRange, "bytes $from-${from + bytes.size - 1}/$size")
                            call.respondBytes(bytes, type, HttpStatusCode.PartialContent)
                        }
                    }
                }
            }
            s.start(wait = false)
            port = s.engine.resolvedConnectors().first().port
            server = s
        }
        "http://127.0.0.1:$port"
    }

    fun stop() {
        server?.stop(200, 500)
        server = null
        port = 0
    }

    companion object {
        /** At most this many bytes per response, so a request for a whole large file (`bytes=0-`) never loads all of it. */
        const val MAX_CHUNK = 4L * 1024 * 1024

        fun contentTypeOf(name: String): ContentType = when (name.substringAfterLast('.', "").lowercase()) {
            "m3u8" -> ContentType("application", "vnd.apple.mpegurl")
            "ts" -> ContentType("video", "mp2t")
            "mp4", "m4v" -> ContentType("video", "mp4")
            "vtt" -> ContentType("text", "vtt")
            else -> ContentType.Application.OctetStream
        }

        /** `bytes=a-b`, `bytes=a-` or `bytes=-n` as an inclusive (from, to) inside a file of [size]; null for no or unusable range. */
        fun parseRange(header: String?, size: Long): Pair<Long, Long>? {
            val spec = header?.trim()?.removePrefix("bytes=")?.takeIf { header.trim().startsWith("bytes=") && ',' !in it } ?: return null
            val from: Long
            var to: Long
            if (spec.startsWith("-")) {
                val n = spec.drop(1).toLongOrNull() ?: return null
                from = (size - n).coerceAtLeast(0); to = size - 1
            } else {
                from = spec.substringBefore('-').toLongOrNull() ?: return null
                to = spec.substringAfter('-', "").toLongOrNull() ?: (size - 1)
            }
            if (from >= size || from < 0) return null
            to = minOf(to, size - 1, from + MAX_CHUNK - 1)
            return if (to < from) null else from to to
        }

        private fun encode(s: String): String = buildString {
            for (b in s.encodeToByteArray()) {
                val c = b.toInt().toChar()
                if (b >= 0 && (c.isLetterOrDigit() || c in "-._~")) append(c) else append('%').append((b.toInt() and 0xFF).toString(16).uppercase().padStart(2, '0'))
            }
        }
    }
}
