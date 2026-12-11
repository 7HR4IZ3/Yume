package app.thraize.yume.data.remote.miruro

import app.thraize.yume.core.config.YumeConfig
import app.thraize.yume.core.network.RateLimiter
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException

/** The site could not be read: it is down, it refused us, or it is behind a challenge this app does not try to solve. */
class SourceException(message: String, val blocked: Boolean = false) : Exception(message)

/** Miruro's two pages: search and watch. Everything else is parsed from what they embed. */
class MiruroClient(
    private val http: HttpClient,
    private val limiter: RateLimiter,
    private val base: String = YumeConfig.MIRURO_BASE,
) {
    suspend fun search(query: String): List<MiruroShow> =
        MiruroParser.parseSearch(page("$base/search") { parameter("q", query) })

    /** The watch page of [episode] of the show [id]. It lists every episode and the sources of this one. */
    suspend fun watchPage(id: String, episode: Int): String = page("$base/watch/$id/x") { parameter("ep", episode) }

    private suspend fun page(url: String, configure: io.ktor.client.request.HttpRequestBuilder.() -> Unit): String {
        limiter.acquire()
        val response = try {
            http.get(url, configure)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw SourceException(e.message ?: "Network error")
        }
        val body = response.bodyAsText()
        // What ani-cli does too: a Cloudflare interstitial is reported, never worked around.
        if (body.contains("<title>Just a moment", ignoreCase = true)) throw SourceException("Blocked by Cloudflare", blocked = true)
        if (response.status.value !in 200..299) throw SourceException("HTTP ${response.status.value}", blocked = response.status.value == 403)
        return body
    }
}
