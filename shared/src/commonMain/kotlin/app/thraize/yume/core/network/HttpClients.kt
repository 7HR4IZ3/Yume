package app.thraize.yume.core.network

import app.thraize.yume.core.config.YumeConfig
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.UserAgent
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

val YumeJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    explicitNulls = false
}

/** Client for AniList's GraphQL endpoint. */
fun createAniListClient(): HttpClient = HttpClient {
    install(ContentNegotiation) { json(YumeJson) }
    install(UserAgent) { agent = YumeConfig.USER_AGENT }
    install(HttpTimeout) {
        requestTimeoutMillis = 30_000
        connectTimeoutMillis = 15_000
    }
    defaultRequest { url(YumeConfig.ANILIST_API) }
    expectSuccess = false
}

/** Client for cover and banner images: deliberately bare (no auth, no extra headers). */
fun createImageClient(): HttpClient = HttpClient {
    install(UserAgent) { agent = YumeConfig.USER_AGENT }
    install(HttpTimeout) {
        requestTimeoutMillis = 60_000
        connectTimeoutMillis = 15_000
    }
    expectSuccess = false
}

/** Plain client for Miruro's HTML pages (they are read as text) and for its stream playlists. */
fun createMiruroClient(): HttpClient = HttpClient {
    install(UserAgent) { agent = YumeConfig.USER_AGENT }
    install(HttpTimeout) {
        requestTimeoutMillis = 30_000
        connectTimeoutMillis = 15_000
    }
    expectSuccess = false
}

/**
 * Client for saving episodes. A whole file can take many minutes, so there is no overall request timeout: only a stalled
 * connection (nothing arriving for a minute) gives up.
 */
fun createDownloadClient(): HttpClient = HttpClient {
    install(UserAgent) { agent = YumeConfig.USER_AGENT }
    install(HttpTimeout) {
        connectTimeoutMillis = 20_000
        socketTimeoutMillis = 60_000
        requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
    }
    expectSuccess = false
}
