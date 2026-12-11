package app.thraize.yume.data

import app.thraize.yume.core.player.Cue
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.submitForm
import io.ktor.client.statement.bodyAsText
import io.ktor.http.parameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray

/** A language subtitles can be translated into: its code for the translation service and its name. */
data class TranslateLanguage(val code: String, val name: String)

/**
 * Translates subtitle lines with Google Translate's public web endpoint (the one its own web page uses; no account or key).
 * Lines are sent in batches, one per line, and come back in the same order. A batch whose lines don't come back one for one
 * is retried line by line, so timing never drifts. Results are kept for the session, so switching back and forth is instant.
 */
class SubtitleTranslator(private val http: HttpClient) {
    private val cache = HashMap<String, List<Cue>>()
    private val lock = Mutex()

    suspend fun translate(key: String, cues: List<Cue>, target: String): List<Cue> {
        val id = "$key|$target"
        lock.withLock { cache[id] }?.let { return it }
        val lines = cues.map { it.text.replace('\n', ' ').trim() }
        val batches = batch(lines)
        val permits = Semaphore(3)
        val out = coroutineScope {
            batches.map { b -> async { permits.withPermit { translateBatch(b, target) } } }.awaitAll().flatten()
        }
        val result = cues.mapIndexed { i, c -> c.copy(text = out.getOrNull(i)?.takeIf { it.isNotBlank() } ?: c.text) }
        lock.withLock { cache[id] = result }
        return result
    }

    private fun batch(lines: List<String>): List<List<String>> {
        val out = mutableListOf<List<String>>()
        var cur = mutableListOf<String>()
        var size = 0
        for (l in lines) {
            if (size + l.length > MAX_CHARS && cur.isNotEmpty()) { out += cur; cur = mutableListOf(); size = 0 }
            cur += l; size += l.length + 1
        }
        if (cur.isNotEmpty()) out += cur
        return out
    }

    private suspend fun translateBatch(lines: List<String>, target: String): List<String> {
        val got = request(lines.joinToString("\n"), target).split('\n').map { it.trim() }
        if (got.size == lines.size) return got
        // The service merged or split a line: do this batch one line at a time instead.
        return coroutineScope { lines.map { l -> async { if (l.isBlank()) l else request(l, target).replace('\n', ' ').trim() } }.awaitAll() }
    }

    private suspend fun request(text: String, target: String): String {
        var last: Exception? = null
        repeat(3) {
            try {
                val body = http.submitForm(
                    url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$target&dt=t",
                    formParameters = parameters { append("q", text) },
                ).bodyAsText()
                return parse(body)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                last = e
                kotlinx.coroutines.delay(500L * (it + 1))
            }
        }
        throw last ?: IllegalStateException("Translation failed")
    }

    companion object {
        private const val MAX_CHARS = 3_500

        /** The translated text of a response: the first item of each sentence in its first list, joined. */
        fun parse(body: String): String {
            val root = Json.parseToJsonElement(body).jsonArray
            val sentences = root.firstOrNull() as? JsonArray ?: return ""
            return sentences.joinToString("") { s -> ((s as? JsonArray)?.firstOrNull() as? JsonPrimitive)?.contentOrNull.orEmpty() }
        }

        val Languages = listOf(
            TranslateLanguage("en", "English"), TranslateLanguage("es", "Spanish"), TranslateLanguage("fr", "French"),
            TranslateLanguage("de", "German"), TranslateLanguage("pt", "Portuguese"), TranslateLanguage("it", "Italian"),
            TranslateLanguage("ru", "Russian"), TranslateLanguage("ar", "Arabic"), TranslateLanguage("hi", "Hindi"),
            TranslateLanguage("id", "Indonesian"), TranslateLanguage("tl", "Filipino"), TranslateLanguage("vi", "Vietnamese"),
            TranslateLanguage("th", "Thai"), TranslateLanguage("tr", "Turkish"), TranslateLanguage("pl", "Polish"),
            TranslateLanguage("nl", "Dutch"), TranslateLanguage("uk", "Ukrainian"), TranslateLanguage("ja", "Japanese"),
            TranslateLanguage("ko", "Korean"), TranslateLanguage("zh-CN", "Chinese (Simplified)"), TranslateLanguage("zh-TW", "Chinese (Traditional)"),
            TranslateLanguage("yo", "Yoruba"), TranslateLanguage("ha", "Hausa"), TranslateLanguage("sw", "Swahili"),
        )
    }
}
